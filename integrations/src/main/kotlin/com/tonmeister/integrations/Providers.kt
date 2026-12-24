package com.tonmeister.integrations

import com.tonmeister.domain.library.TextNormalizer
import com.tonmeister.domain.lyrics.LyricsCandidate
import com.tonmeister.domain.lyrics.LyricsProvider
import com.tonmeister.domain.metadata.ArtistImageProvider
import com.tonmeister.domain.metadata.CoverProvider
import com.tonmeister.domain.metadata.Matcher
import com.tonmeister.domain.metadata.MetadataCandidate
import com.tonmeister.domain.metadata.MetadataProvider
import com.tonmeister.domain.metadata.Provider
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.metadata.TrackQuery
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private fun key(vararg parts: String?) = parts.joinToString("|") { it?.let(TextNormalizer::key).orEmpty() }

/** https://musicbrainz.org/doc/MusicBrainz_API/Search — sin autenticación; máximo 1 petición por segundo. */
class MusicBrainzProvider(
    private val api: ApiClient,
    private val base: HttpUrl = "https://musicbrainz.org/ws/2/".toHttpUrl(),
    private val limiter: RateLimiter = RateLimiter(1_100),
) : MetadataProvider {
    @Serializable private class Response(val recordings: List<Recording> = emptyList())
    @Serializable private class Recording(
        val id: String,
        val title: String,
        val length: Long? = null,
        val disambiguation: String? = null,
        @SerialName("artist-credit") val credit: List<Credit> = emptyList(),
        val releases: List<Release> = emptyList(),
    )
    @Serializable private class Credit(val name: String, val joinphrase: String = "")
    @Serializable private class Release(
        val id: String,
        val title: String,
        val status: String? = null,
        val date: String? = null,
        @SerialName("artist-credit") val credit: List<Credit> = emptyList(),
        @SerialName("release-group") val group: Group? = null,
    )
    @Serializable private class Group(
        @SerialName("primary-type") val type: String? = null,
        @SerialName("secondary-types") val secondary: List<String> = emptyList(),
    )

    private fun List<Credit>.text() = joinToString("") { it.name + it.joinphrase }.ifBlank { null }

    override suspend fun search(query: TrackQuery): Remote<List<MetadataCandidate>> {
        val title = Matcher.parseTitle(query.title).base
        val lucene = buildString {
            append("recording:\"${escape(title)}\"")
            query.artist?.let { append(" AND artist:\"${escape(it)}\"") }
            // La segunda mitad siempre se cumple: el álbum sube el resultado, pero no excluye al resto.
            query.album?.let { append(" AND (release:\"${escape(it)}\"^2 OR recording:\"${escape(title)}\")") }
        }
        val url = base.newBuilder().addPathSegment("recording").addQueryParameter("query", lucene)
            .addQueryParameter("fmt", "json").addQueryParameter("limit", "25").build()
        val result = api.json(Provider.MUSICBRAINZ, limiter, url, key(title, query.artist, query.album)) { json, body ->
            json.decodeFromString<Response>(body)
        }
        return when (result) {
            is Remote.Success -> Remote.Success(result.value.recordings.map { it.toCandidate(query) }, result.fromCache)
                .let { if (it.value.isEmpty()) Remote.NotFound else it }
            is Remote.Failure -> result
            Remote.NotFound -> Remote.NotFound
        }
    }

    private fun Recording.toCandidate(query: TrackQuery): MetadataCandidate {
        // Edición más próxima al álbum del archivo; en empate, oficial, de estudio y la más antigua.
        val release = releases.sortedWith(
            compareByDescending<Release> { r -> query.album?.let { Matcher.similarity(TextNormalizer.key(it), TextNormalizer.key(r.title)) >= 0.8 } ?: false }
                .thenByDescending { it.status == "Official" }
                .thenByDescending { it.group?.type == "Album" && it.group.secondary.isEmpty() }
                .thenBy { it.date?.ifBlank { null } ?: "9999" },
        ).firstOrNull()
        return MetadataCandidate(
            Provider.MUSICBRAINZ, id, title, credit.text(), release?.title, release?.credit?.text() ?: credit.text(),
            release?.date?.take(4)?.toIntOrNull(), length, release?.id, disambiguation?.ifBlank { null },
        )
    }

    companion object {
        /** Dentro de una frase entre comillas, Lucene solo exige escapar la barra y las comillas. */
        fun escape(text: String) = text.replace("\\", "\\\\").replace("\"", "\\\"")
    }
}

/** https://musicbrainz.org/doc/Cover_Art_Archive/API — sin autenticación; miniaturas de 250, 500 y 1200 px. */
class CoverArtArchiveProvider(
    private val api: ApiClient,
    private val base: HttpUrl = "https://coverartarchive.org/".toHttpUrl(),
    private val limiter: RateLimiter = RateLimiter(1_000),
) : CoverProvider {
    override suspend fun cover(releaseId: String): Remote<ByteArray> {
        if (!mbid.matches(releaseId)) return Remote.NotFound
        return api.bytes(limiter, base.newBuilder().addPathSegments("release/$releaseId/front-500").build())
    }

    private companion object {
        val mbid = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
    }
}

/** https://lrclib.net/docs — sin autenticación; exige identificarse y respetar Retry-After. */
class LrclibProvider(
    private val api: ApiClient,
    private val base: HttpUrl = "https://lrclib.net/api/".toHttpUrl(),
    private val limiter: RateLimiter = RateLimiter(500),
) : LyricsProvider {
    @Serializable private class Item(
        val id: Long,
        val trackName: String,
        val artistName: String,
        val albumName: String? = null,
        val duration: Double? = null,
        val instrumental: Boolean = false,
        val plainLyrics: String? = null,
        val syncedLyrics: String? = null,
    )

    override suspend fun search(query: TrackQuery): Remote<List<LyricsCandidate>> {
        val artist = query.artist ?: return Remote.NotFound
        val title = Matcher.parseTitle(query.title).base
        val url = base.newBuilder().addPathSegment("search").addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist).build()
        val result = api.json(Provider.LRCLIB, limiter, url, key(title, artist)) { json, body -> json.decodeFromString<List<Item>>(body) }
        return when (result) {
            is Remote.Success -> result.value
                .filter { it.instrumental || !it.plainLyrics.isNullOrBlank() || !it.syncedLyrics.isNullOrBlank() }
                .map {
                    LyricsCandidate(
                        it.id.toString(), it.trackName, it.artistName, it.albumName, it.duration?.let { s -> (s * 1000).toLong() },
                        it.instrumental, it.plainLyrics, it.syncedLyrics,
                    )
                }.let { if (it.isEmpty()) Remote.NotFound else Remote.Success(it, result.fromCache) }
            is Remote.Failure -> result
            Remote.NotFound -> Remote.NotFound
        }
    }
}

/**
 * https://www.theaudiodb.com/free_music_api — clave en la ruta; 30 peticiones por minuto en el nivel gratuito.
 * Sus condiciones exigen citar la fuente y ser suscriptor para publicar en una tienda, así que la clave la aporta
 * el usuario y la aplicación no incluye ninguna.
 */
class TheAudioDbProvider(
    private val api: ApiClient,
    private val apiKey: suspend () -> String?,
    private val base: HttpUrl = "https://www.theaudiodb.com/api/v1/json/".toHttpUrl(),
    private val limiter: RateLimiter = RateLimiter(2_100),
    private val imageHost: (HttpUrl) -> Boolean = { it.isHttps && (it.host == "theaudiodb.com" || it.host.endsWith(".theaudiodb.com")) },
) : ArtistImageProvider {
    @Serializable private class Response(val artists: List<Artist>? = null)
    @Serializable private class Artist(val strArtist: String, val strArtistThumb: String? = null)

    override suspend fun artistImage(artist: String): Remote<ByteArray> {
        val key = apiKey()?.takeIf { it.isNotBlank() } ?: return Remote.Failure(Remote.Reason.UNAUTHORIZED)
        val url = base.newBuilder().addPathSegment(key).addPathSegment("search.php").addQueryParameter("s", artist).build()
        val result = api.json(Provider.THEAUDIODB, limiter, url, key(artist)) { json, body -> json.decodeFromString<Response>(body) }
        val found = when (result) {
            is Remote.Success -> result.value.artists.orEmpty()
            is Remote.Failure -> return result
            Remote.NotFound -> return Remote.NotFound
        }
        val image = found.firstOrNull { Matcher.similarity(TextNormalizer.key(it.strArtist), TextNormalizer.key(artist)) >= 0.9 }
            ?.strArtistThumb?.toHttpUrlOrNull() ?: return Remote.NotFound
        // La respuesta no puede dirigir la descarga a un servidor ajeno al proveedor.
        if (!imageHost(image)) return Remote.Failure(Remote.Reason.INVALID_RESPONSE)
        return api.bytes(limiter, image.newBuilder().addPathSegment("medium").build())
    }
}
