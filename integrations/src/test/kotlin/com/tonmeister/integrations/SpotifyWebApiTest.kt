package com.tonmeister.integrations

import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.metadata.Remote.Reason
import com.tonmeister.domain.spotify.SpotifyItem
import com.tonmeister.domain.spotify.SpotifyItem.Kind
import com.tonmeister.domain.spotify.SpotifyTokenStore
import com.tonmeister.domain.spotify.SpotifyTokens
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SpotifyWebApiTest {
    private class Store(initial: SpotifyTokens?) : SpotifyTokenStore {
        val value = MutableStateFlow(initial)
        override val loggedIn = value.map { it != null }
        override suspend fun load() = value.value
        override suspend fun save(tokens: SpotifyTokens?) { value.value = tokens }
    }

    private val server = MockWebServer()
    private lateinit var api: ApiClient
    private val now = 1_000_000_000L
    private val valid = SpotifyTokens("acceso", "refresco", now + 3_600_000)

    @Before fun start() {
        server.start()
        val cache = object : ResponseCache {
            override suspend fun get(provider: com.tonmeister.domain.metadata.Provider, key: String) = error("Spotify no usa la caché")
            override suspend fun put(provider: com.tonmeister.domain.metadata.Provider, key: String, body: String?, ttlMs: Long) = error("Spotify no usa la caché")
        }
        api = ApiClient(OkHttpClient.Builder().readTimeout(300, TimeUnit.MILLISECONDS).build(), "prueba", cache)
    }
    @After fun stop() = server.close()

    private fun reply(code: Int, body: String = "") = server.enqueue(MockResponse.Builder().code(code).body(body).build())
    private fun web(store: Store) = SpotifyWebApi(api, SpotifyConfig("cliente"), store, server.url("/v1/"), server.url("/token"), RateLimiter(0)) { now }

    private val tracks = """{"tracks":{"next":"https://api.spotify.com/x","items":[null,{"id":"t1","uri":"spotify:track:t1","name":"So What","duration_ms":562000,
        "artists":[{"name":"Miles Davis"},{"name":"Bill Evans"}],"album":{"name":"Kind of Blue","images":[
        {"url":"https://i.scdn.co/640","width":640},{"url":"https://i.scdn.co/300","width":300},{"url":"https://i.scdn.co/64","width":64}]}}]}}"""

    @Test fun `PKCE cumple el ejemplo de la RFC 7636`() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk").challenge)
        assertTrue(Pkce().verifier.length in 43..128)
        assertFalse(Pkce().verifier == Pkce().verifier)
    }

    @Test fun `el codigo se canjea sin secreto de cliente`() = runBlocking {
        reply(200, """{"access_token":"a","refresh_token":"r","expires_in":3600,"token_type":"Bearer"}""")
        val store = Store(null)
        val pkce = Pkce()
        assertTrue(web(store).login("codigo", pkce) is Remote.Success)
        val saved = store.value.value!!
        assertEquals(listOf("a", "r", now + 3_600_000), listOf(saved.access, saved.refresh, saved.expiresAtMs))
        assertFalse("El registro no muestra credenciales", "a" == saved.toString() || "r=" in saved.toString())
        val body = server.takeRequest().body!!.utf8()
        for (part in listOf("grant_type=authorization_code", "code=codigo", "client_id=cliente", "code_verifier=${pkce.verifier}", "redirect_uri=tonmeister%3A%2F%2Fspotify-callback")) assertTrue(part, part in body)
        assertFalse("secret" in body)
    }

    @Test fun `la busqueda devuelve pistas con portada y pagina siguiente`() = runBlocking {
        reply(200, tracks)
        val page = (web(Store(valid)).search("so what", Kind.TRACK) as Remote.Success).value
        val t = page.items.single()
        assertEquals(listOf("So What", "Miles Davis, Bill Evans · Kind of Blue", "https://i.scdn.co/300", 562_000L), listOf(t.title, t.subtitle, t.imageUrl, t.durationMs))
        assertEquals(2, page.nextOffset)
        val r = server.takeRequest()
        assertEquals("Bearer acceso", r.headers["Authorization"])
        assertEquals(listOf("so what", "track", "10"), listOf("q", "type", "limit").map { r.url.queryParameter(it) })
    }

    @Test fun `las pistas de un album heredan su portada`() = runBlocking {
        reply(200, """{"items":[{"id":"t","uri":"spotify:track:t","name":"Uno","artists":[{"name":"A"}]}],"next":null}""")
        val album = SpotifyItem(Kind.ALBUM, "al", "spotify:album:al", "Disco", null, "https://i.scdn.co/a")
        val page = (web(Store(valid)).albumTracks(album) as Remote.Success).value
        assertEquals("https://i.scdn.co/a", page.items.single().imageUrl)
        assertNull(page.nextOffset)
        assertEquals("/v1/albums/al/tracks", server.takeRequest().url.encodedPath)
    }

    @Test fun `un token caducado se renueva y conserva el de refresco`() = runBlocking {
        reply(200, """{"access_token":"nuevo","expires_in":3600}""")
        reply(200, tracks)
        val store = Store(valid.copy(expiresAtMs = now - 1))
        assertTrue(web(store).search("x", Kind.TRACK) is Remote.Success)
        assertTrue("grant_type=refresh_token" in server.takeRequest().body!!.utf8())
        assertEquals("Bearer nuevo", server.takeRequest().headers["Authorization"])
        assertEquals("refresco", store.value.value!!.refresh)
    }

    @Test fun `un token rechazado se renueva una sola vez`() = runBlocking {
        reply(401); reply(200, """{"access_token":"nuevo"}"""); reply(401)
        assertEquals(Reason.UNAUTHORIZED, (web(Store(valid)).search("x", Kind.TRACK) as Remote.Failure).reason)
        assertEquals(3, server.requestCount)
    }

    @Test fun `el permiso retirado cierra la sesion y un fallo de red no`() = runBlocking {
        val revoked = Store(valid.copy(expiresAtMs = 0))
        reply(400, """{"error":"invalid_grant"}""")
        assertEquals(Reason.UNAUTHORIZED, (web(revoked).search("x", Kind.TRACK) as Remote.Failure).reason)
        assertNull(revoked.value.value)

        val offline = Store(valid.copy(expiresAtMs = 0))
        repeat(2) { reply(503) }
        assertTrue(web(offline).search("x", Kind.TRACK) is Remote.Failure)
        assertTrue(offline.value.value != null)
    }

    @Test fun `sin cuenta no se consulta nada y una respuesta rota no falla`() = runBlocking {
        assertEquals(Reason.UNAUTHORIZED, (web(Store(null)).search("x", Kind.TRACK) as Remote.Failure).reason)
        assertEquals(0, server.requestCount)
        reply(200, "<html>")
        assertEquals(Reason.INVALID_RESPONSE, (web(Store(valid)).search("x", Kind.TRACK) as Remote.Failure).reason)
    }

    @Test fun `la biblioteca de la cuenta se lee por secciones`() = runBlocking {
        val web = web(Store(valid))
        reply(200, """{"next":null,"items":[{"added_at":"x","track":{"id":"t","uri":"spotify:track:t","name":"Uno","type":"track","artists":[{"name":"A"}],"album":{"name":"Disco"}}}]}""")
        assertEquals("A · Disco", (web.saved(Kind.TRACK) as Remote.Success).value.items.single().subtitle)
        reply(200, """{"next":"x","items":[{"id":"p","uri":"spotify:playlist:p","name":"Mía","images":null,"owner":{"display_name":"Yo"},"items":{"total":3},"tracks":{"total":3}}]}""")
        val p = (web.saved(Kind.PLAYLIST, 50) as Remote.Success).value
        assertEquals(listOf(Kind.PLAYLIST, "Mía", "Yo", 51), listOf(p.items[0].kind, p.items[0].title, p.items[0].subtitle, p.nextOffset))
        reply(200, """{"next":null,"items":[{"album":{"id":"a","uri":"spotify:album:a","name":"Disco","release_date":"1959-08-17","artists":[{"name":"A"}]}}]}""")
        assertEquals("A · 1959", (web.saved(Kind.ALBUM) as Remote.Success).value.items.single().subtitle)
        assertEquals(listOf("/v1/me/tracks", "/v1/me/playlists", "/v1/me/albums"), List(3) { server.takeRequest().url.encodedPath })
    }

    @Test fun `una playlist omite archivos locales y podcast sin perder las posiciones`() = runBlocking {
        reply(200, """{"next":null,"items":[{"item":{"id":null,"uri":"spotify:local:x","name":"Local","type":"track"}},{"item":null},
            {"item":{"id":"e","uri":"spotify:episode:e","name":"Pódcast","type":"episode"}},{"item":{"id":"t","uri":"spotify:track:t","name":"Uno","type":"track"}}]}""")
        val list = SpotifyItem(Kind.PLAYLIST, "p", "spotify:playlist:p", "Mía", null, null)
        val t = (web(Store(valid)).playlistTracks(list) as Remote.Success).value.items.single()
        assertEquals(listOf("Uno", 3), listOf(t.title, t.position))
        assertEquals("/v1/playlists/p/items", server.takeRequest().url.encodedPath)
    }

    @Test fun `la cola se lee y anadir a una playlist envia solo la cancion`() = runBlocking {
        val web = web(Store(valid))
        reply(200, """{"currently_playing":{"id":"n","uri":"spotify:track:n","name":"Ahora","type":"track"},"queue":[{"id":"t","uri":"spotify:track:t","name":"Luego","type":"track"},
            {"id":"e","uri":"spotify:episode:e","name":"Pódcast","type":"episode"}]}""")
        assertEquals(listOf("Luego"), (web.queue() as Remote.Success).value.items.map { it.title })
        assertEquals("/v1/me/player/queue", server.takeRequest().url.encodedPath)

        val list = SpotifyItem(Kind.PLAYLIST, "p", "spotify:playlist:p", "Mía", null, null)
        reply(201, """{"snapshot_id":"x"}""")
        assertTrue(web.addToPlaylist(list, "spotify:track:t") is Remote.Success)
        val sent = server.takeRequest()
        assertEquals(listOf("POST", "/v1/playlists/p/items", """{"uris":["spotify:track:t"]}"""), listOf(sent.method, sent.url.encodedPath, sent.body?.utf8()))
        repeat(2) { reply(403) }
        assertEquals(Reason.UNAUTHORIZED, (web.addToPlaylist(list, "spotify:track:t") as Remote.Failure).reason)
    }
}
