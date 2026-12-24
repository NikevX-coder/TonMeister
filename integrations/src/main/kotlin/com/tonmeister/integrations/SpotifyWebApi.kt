package com.tonmeister.integrations

import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.metadata.Remote.Reason
import com.tonmeister.domain.spotify.SpotifyCatalog
import com.tonmeister.domain.spotify.SpotifyItem
import com.tonmeister.domain.spotify.SpotifyItem.Kind
import com.tonmeister.domain.spotify.SpotifyPage
import com.tonmeister.domain.spotify.SpotifyTokenStore
import com.tonmeister.domain.spotify.SpotifyTokens
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Vacío [clientId]: la compilación no está registrada en Spotify y la fuente queda deshabilitada. */
data class SpotifyConfig(val clientId: String) {
    val configured get() = clientId.isNotBlank()

    companion object {
        /** También figura en el manifiesto de :spotify y debe registrarse igual en el panel de Spotify. */
        const val REDIRECT_URI = "tonmeister://spotify-callback"
    }
}

/** Prueba de que quien canjea el código es quien lo pidió. Sustituye al secreto de cliente, que una app no puede ocultar. */
class Pkce(val verifier: String = random(64)) {
    val challenge: String = encode(MessageDigest.getInstance("SHA-256").digest(verifier.encodeToByteArray()))

    companion object {
        fun random(bytes: Int): String = encode(ByteArray(bytes).also(SecureRandom()::nextBytes))
        private fun encode(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    }
}

/**
 * https://developer.spotify.com/documentation/web-api — PKCE y consultas de catálogo.
 * Las respuestas no se guardan: Spotify solo admite conservar sus datos de forma temporal.
 */
class SpotifyWebApi(
    private val api: ApiClient,
    private val config: SpotifyConfig,
    private val store: SpotifyTokenStore,
    private val base: HttpUrl = "https://api.spotify.com/v1/".toHttpUrl(),
    private val accounts: HttpUrl = "https://accounts.spotify.com/api/token".toHttpUrl(),
    private val limiter: RateLimiter = RateLimiter(200),
    private val now: () -> Long = System::currentTimeMillis,
) : SpotifyCatalog {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val refreshing = Mutex()

    @Serializable private class Token(
        @SerialName("access_token") val access: String,
        @SerialName("refresh_token") val refresh: String? = null,
        @SerialName("expires_in") val expiresIn: Long = 3600,
    )
    @Serializable private class Image(val url: String, val width: Int? = null)
    @Serializable private class Named(val name: String)
    @Serializable private class Entry(
        val id: String? = null, val uri: String, val name: String,
        @SerialName("duration_ms") val durationMs: Long? = null,
        val artists: List<Named> = emptyList(), val album: Album? = null, val images: List<Image>? = null,
        @SerialName("release_date") val releaseDate: String? = null,
        val type: String? = null, val owner: Owner? = null,
    )
    @Serializable private class Owner(@SerialName("display_name") val name: String? = null)
    /** Las listas de la cuenta envuelven cada elemento junto a su fecha. */
    @Serializable private class Saved(val track: Entry? = null, val item: Entry? = null, val album: Entry? = null)
    @Serializable private class SavedPaging(val items: List<Saved?> = emptyList(), val next: String? = null) {
        fun unwrap() = Paging(items.map { it?.item ?: it?.track ?: it?.album }, next)
    }
    @Serializable private class Album(val name: String, val images: List<Image>? = null)
    @Serializable private class Paging(val items: List<Entry?> = emptyList(), val next: String? = null)
    @Serializable private class Queue(val queue: List<Entry?> = emptyList())
    @Serializable private class Added(val uris: List<String>)
    @Serializable private class Results(val tracks: Paging? = null, val artists: Paging? = null, val albums: Paging? = null)

    /** Canjea el código de autorización. */
    suspend fun login(code: String, pkce: Pkce): Remote<Unit> = token(
        null, "grant_type" to "authorization_code", "code" to code, "redirect_uri" to SpotifyConfig.REDIRECT_URI, "code_verifier" to pkce.verifier,
    ).map { }

    override suspend fun search(query: String, kind: Kind, offset: Int): Remote<SpotifyPage> {
        val url = base.newBuilder().addPathSegment("search").addQueryParameter("q", query.take(MAX_QUERY))
            .addQueryParameter("type", kind.name.lowercase()).addQueryParameter("limit", "$SEARCH_LIMIT")
            .addQueryParameter("offset", "$offset").build()
        return get(url) { body ->
            val r = json.decodeFromString<Results>(body)
            val page = when (kind) { Kind.TRACK -> r.tracks; Kind.ARTIST -> r.artists; Kind.ALBUM -> r.albums; Kind.PLAYLIST -> null } ?: Paging()
            page.toDomain(kind, offset).let { if ((it.nextOffset ?: 0) + SEARCH_LIMIT > MAX_OFFSET) it.copy(nextOffset = null) else it }
        }
    }

    override suspend fun artistAlbums(artist: SpotifyItem, offset: Int) =
        get(related("artists", artist, "albums", offset)) { json.decodeFromString<Paging>(it).toDomain(Kind.ALBUM, offset) }

    /** Aquí Spotify no repite la portada: es la del álbum. */
    override suspend fun albumTracks(album: SpotifyItem, offset: Int) = get(related("albums", album, "tracks", offset)) { body ->
        json.decodeFromString<Paging>(body).toDomain(Kind.TRACK, offset).let { p -> p.copy(items = p.items.map { it.copy(imageUrl = album.imageUrl) }) }
    }

    override suspend fun saved(kind: Kind, offset: Int): Remote<SpotifyPage> {
        val what = when (kind) { Kind.TRACK -> "tracks"; Kind.ALBUM -> "albums"; Kind.PLAYLIST -> "playlists"; Kind.ARTIST -> error("No admitido") }
        val url = base.newBuilder().addPathSegment("me").addPathSegment(what).addQueryParameter("limit", "$SAVED_LIMIT").addQueryParameter("offset", "$offset").build()
        return get(url) { (if (kind == Kind.PLAYLIST) json.decodeFromString<Paging>(it) else json.decodeFromString<SavedPaging>(it).unwrap()).toDomain(kind, offset) }
    }

    override suspend fun playlistTracks(playlist: SpotifyItem, offset: Int) =
        get(related("playlists", playlist, "items", offset)) { json.decodeFromString<SavedPaging>(it).unwrap().toDomain(Kind.TRACK, offset) }

    override suspend fun queue() = get(base.newBuilder().addPathSegment("me").addPathSegment("player").addPathSegment("queue").build()) {
        Paging(json.decodeFromString<Queue>(it).queue).toDomain(Kind.TRACK, 0)
    }

    override suspend fun addToPlaylist(playlist: SpotifyItem, trackUri: String): Remote<Unit> {
        val url = base.newBuilder().addPathSegment("playlists").addPathSegment(playlist.id).addPathSegment("items").build()
        val body = json.encodeToString(Added(listOf(trackUri))).toRequestBody("application/json".toMediaType())
        return authorized { Request.Builder().url(url).post(body) }.map { }
    }

    private fun related(type: String, item: SpotifyItem, what: String, offset: Int) =
        base.newBuilder().addPathSegment(type).addPathSegment(item.id).addPathSegment(what).addQueryParameter("offset", "$offset").build()

    private fun Paging.toDomain(kind: Kind, offset: Int) = SpotifyPage(
        items.mapIndexedNotNull { i, e ->
            // Los archivos locales no tienen id, y una playlist puede incluir pódcast.
            val id = e?.id ?: return@mapIndexedNotNull null
            if (kind == Kind.TRACK && e.type != null && e.type != "track") return@mapIndexedNotNull null
            val artists = e.artists.joinToString(", ") { it.name }.ifEmpty { null }
            SpotifyItem(
                kind, id, e.uri, e.name,
                subtitle = when (kind) {
                    Kind.TRACK -> listOfNotNull(artists, e.album?.name)
                    Kind.ALBUM -> listOfNotNull(artists, e.releaseDate?.take(4))
                    Kind.PLAYLIST -> listOfNotNull(e.owner?.name)
                    Kind.ARTIST -> emptyList()
                }.joinToString(" · ").ifEmpty { null },
                // La menor que se ve nítida en una lista; todas son la misma imagen a distinto tamaño.
                imageUrl = (e.images ?: e.album?.images).orEmpty().filter { it.url.startsWith("https://") }
                    .let { l -> l.filter { (it.width ?: 0) >= THUMBNAIL }.minByOrNull { it.width!! } ?: l.firstOrNull() }?.url,
                durationMs = e.durationMs,
                position = offset + i,
            )
        },
        nextOffset = if (next != null && items.isNotEmpty()) offset + items.size else null,
    )

    private suspend fun get(url: HttpUrl, parse: (String) -> SpotifyPage): Remote<SpotifyPage> =
        authorized { Request.Builder().url(url) }.map { parse(it.decodeToString()) }

    private suspend fun authorized(request: () -> Request.Builder): Remote<ByteArray> {
        val token = when (val t = accessToken()) { is Remote.Success -> t.value; is Remote.Failure -> return t; Remote.NotFound -> return Remote.NotFound }
        var result = call(request(), token)
        // Un token puede anularse antes de caducar: se renueva y se repite una sola vez.
        if (result is Remote.Failure && result.reason == Reason.UNAUTHORIZED) {
            result = when (val t = accessToken(rejected = token)) { is Remote.Success -> call(request(), t.value); is Remote.Failure -> t; Remote.NotFound -> result }
        }
        return result
    }

    private suspend fun call(request: Request.Builder, token: String) =
        api.send(limiter, request.header("Authorization", "Bearer $token"))

    private suspend fun accessToken(rejected: String? = null): Remote<String> = refreshing.withLock {
        val saved = store.load() ?: return Remote.Failure(Reason.UNAUTHORIZED)
        if (saved.access != rejected && saved.expiresAtMs > now() + MARGIN_MS) return Remote.Success(saved.access)
        val refresh = saved.refresh ?: return expired()
        val r = token(refresh, "grant_type" to "refresh_token", "refresh_token" to refresh)
        // 400: el permiso caducó o el usuario lo retiró. Un fallo de red, en cambio, no cierra la sesión.
        if (r is Remote.Failure && (r.reason == Reason.INVALID_RESPONSE || r.reason == Reason.UNAUTHORIZED)) expired() else r.map { it.access }
    }

    private suspend fun expired(): Remote<String> {
        store.save(null)
        return Remote.Failure(Reason.UNAUTHORIZED)
    }

    private suspend fun token(oldRefresh: String?, vararg fields: Pair<String, String>): Remote<SpotifyTokens> {
        val form = FormBody.Builder().add("client_id", config.clientId).apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        val r = api.send(limiter, Request.Builder().url(accounts).post(form)).map {
            val t = json.decodeFromString<Token>(it.decodeToString())
            // Spotify puede no devolver uno nuevo: sigue valiendo el anterior.
            SpotifyTokens(t.access, t.refresh ?: oldRefresh, now() + t.expiresIn * 1000)
        }
        if (r is Remote.Success) store.save(r.value)
        return r
    }

    private inline fun <T, R> Remote<T>.map(block: (T) -> R): Remote<R> = when (this) {
        is Remote.Success -> try {
            Remote.Success(block(value))
        } catch (_: SerializationException) {
            Remote.Failure(Reason.INVALID_RESPONSE)
        }
        is Remote.Failure -> this
        Remote.NotFound -> Remote.NotFound
    }

    private companion object {
        /** Máximo que Spotify admite desde febrero de 2026. */
        const val SEARCH_LIMIT = 10
        const val SAVED_LIMIT = 50
        const val MAX_OFFSET = 1000
        const val MAX_QUERY = 250
        const val THUMBNAIL = 160
        const val MARGIN_MS = 60_000L
    }
}
