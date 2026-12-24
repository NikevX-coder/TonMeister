package com.tonmeister.integrations

import com.tonmeister.domain.metadata.Provider
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.metadata.TrackQuery
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class MemoryCache : ResponseCache {
    val entries = HashMap<String, ResponseCache.Entry>()
    override suspend fun get(provider: Provider, key: String) = entries[provider.id + key]
    override suspend fun put(provider: Provider, key: String, body: String?, ttlMs: Long) { entries[provider.id + key] = ResponseCache.Entry(body, false) }
    fun expire() = entries.replaceAll { _, e -> e.copy(expired = true) }
}

class ProvidersTest {
    private val server = MockWebServer()
    private val cache = MemoryCache()
    private lateinit var api: ApiClient
    private val query = TrackQuery("So What (Remastered)", "Miles \"M\" Davis", "Kind of Blue", 562_000)

    @Before fun start() {
        server.start()
        api = ApiClient(OkHttpClient.Builder().readTimeout(300, TimeUnit.MILLISECONDS).build(), ApiClient.userAgent("1.0", "https://example.org"), cache)
    }
    @After fun stop() = server.close()

    private fun reply(code: Int, body: String = "", vararg headers: Pair<String, String>) = server.enqueue(
        MockResponse.Builder().code(code).body(body).apply { headers.forEach { addHeader(it.first, it.second) } }.build(),
    )
    private fun musicBrainz() = MusicBrainzProvider(api, server.url("/ws/2/"), RateLimiter(0))
    private fun lrclib(limiter: RateLimiter = RateLimiter(0)) = LrclibProvider(api, server.url("/api/"), limiter)

    private val recording = """{"count":1,"recordings":[{"id":"r1","score":100,"title":"So What","length":562000,"disambiguation":"",
        "artist-credit":[{"name":"Miles Davis","joinphrase":" & "},{"name":"Bill Evans"}],
        "releases":[{"id":"x","title":"Best Of","status":"Official","date":"1950"},
        {"id":"rel","title":"Kind of Blue","status":"Official","date":"1959-08-17","release-group":{"primary-type":"Album"}}]}]}"""

    @Test fun `MusicBrainz construye la consulta y elige la edicion del album`() = runBlocking {
        reply(200, recording)
        val c = (musicBrainz().search(query) as Remote.Success).value.single()
        assertEquals("rel", c.releaseId)
        assertEquals(1959, c.year)
        assertEquals("Miles Davis & Bill Evans", c.artist)
        val request = server.takeRequest()
        assertEquals("Tonmeister/1.0 ( https://example.org )", request.headers["User-Agent"])
        assertEquals("recording:\"so what\" AND artist:\"Miles \\\"M\\\" Davis\" AND (release:\"Kind of Blue\"^2 OR recording:\"so what\")", request.url.queryParameter("query"))
        assertEquals("json", request.url.queryParameter("fmt"))
    }

    @Test fun `la segunda consulta sale de la cache`() = runBlocking {
        reply(200, recording)
        val p = musicBrainz()
        assertFalse((p.search(query) as Remote.Success).fromCache)
        assertTrue((p.search(query) as Remote.Success).fromCache)
        assertEquals(1, server.requestCount)
    }

    @Test fun `con la red caida usa la cache caducada`() = runBlocking {
        reply(200, recording)
        val p = musicBrainz()
        p.search(query)
        cache.expire()
        reply(500)
        assertTrue((p.search(query) as Remote.Success).fromCache)
        assertEquals(2, server.requestCount)
    }

    @Test fun `una respuesta invalida no se guarda`() = runBlocking {
        reply(200, "<html>mantenimiento</html>")
        assertEquals(Remote.Failure(Remote.Reason.INVALID_RESPONSE), musicBrainz().search(query))
        reply(200, """{"recordings":"no es una lista"}""")
        assertEquals(Remote.Failure(Remote.Reason.INVALID_RESPONSE), musicBrainz().search(query))
        assertTrue(cache.entries.isEmpty())
    }

    @Test fun `la cuota excedida bloquea sin insistir`() = runBlocking {
        reply(429, "{}", "Retry-After" to "30")
        val p = lrclib()
        assertEquals(Remote.Failure(Remote.Reason.RATE_LIMITED, 30), p.search(query))
        assertEquals(Remote.Reason.RATE_LIMITED, (p.search(query) as Remote.Failure).reason)
        assertEquals(1, server.requestCount)
        reply(503)
        assertEquals(Remote.Reason.RATE_LIMITED, (musicBrainz().search(query) as Remote.Failure).reason)
    }

    @Test fun `GitHub solo ofrece versiones con APK del propio repositorio`() = runBlocking {
        val source = GitHubReleases(api, "o/r", server.url("/"), RateLimiter(0))
        fun release(tag: String, apk: String?, draft: Boolean = false) = """{"tag_name":"$tag","html_url":"https://github.com/o/r/releases/tag/$tag","body":null,"draft":$draft,
            "prerelease":true,"assets":[{"name":"notas.txt","size":1,"browser_download_url":"https://github.com/o/r/x"}""" +
            (apk?.let { """,{"name":"App.apk","size":9,"browser_download_url":"$it"}""" } ?: "") + "]}"
        reply(200, listOf(
            release("v0.2.0", "https://github.com/o/r/releases/download/v0.2.0/App.apk"), release("v0.9.0", "https://example.org/App.apk"),
            release("v0.8.0", null), release("v0.7.0", "https://github.com/o/r/a.apk", draft = true), release("nightly", "https://github.com/o/r/a.apk"),
        ).joinToString(",", "[", "]"))
        val r = (source.releases() as Remote.Success).value.single()
        assertEquals("0.2.0" to 9L, r.version.toString() to r.sizeBytes)
        assertEquals("/repos/o/r/releases?per_page=20", server.takeRequest().target)
        assertTrue(cache.entries.isEmpty())
        reply(404)
        assertEquals(Remote.NotFound, source.releases())
        reply(403)
        assertEquals(Remote.Failure(Remote.Reason.RATE_LIMITED), source.releases())
        reply(200, "<html>")
        assertEquals(Remote.Failure(Remote.Reason.INVALID_RESPONSE), source.releases())
    }

    @Test fun `una espera breve se reintenta una sola vez`() = runBlocking {
        reply(503, "", "Retry-After" to "1")
        reply(200, recording)
        assertTrue(musicBrainz().search(query) is Remote.Success)
        repeat(2) { reply(503, "", "Retry-After" to "1") }
        assertEquals(Remote.Failure(Remote.Reason.RATE_LIMITED, 1), musicBrainz().search(query.copy(title = "Otra")))
        assertEquals(4, server.requestCount)
    }

    @Test fun `tiempo de espera, servidor caido y sin conexion se distinguen`() = runBlocking {
        server.enqueue(MockResponse.Builder().headersDelay(2, TimeUnit.SECONDS).build())
        assertEquals(Remote.Failure(Remote.Reason.TIMEOUT), lrclib().search(query))
        reply(502)
        assertEquals(Remote.Failure(Remote.Reason.UNAVAILABLE), lrclib().search(query))
        val p = lrclib()
        server.close()
        assertEquals(Remote.Failure(Remote.Reason.OFFLINE), p.search(query))
    }

    @Test fun `LRCLIB descarta registros sin contenido`() = runBlocking {
        reply(200, """[{"id":1,"trackName":"So What","artistName":"Miles Davis","duration":562.4,"instrumental":true,"plainLyrics":null},
            {"id":2,"trackName":"So What","artistName":"X","instrumental":false},
            {"id":3,"trackName":"So What","artistName":"Y","plainLyrics":"la","syncedLyrics":"[00:01.00]la"}]""")
        val list = (lrclib().search(query) as Remote.Success).value
        assertEquals(listOf("1", "3"), list.map { it.externalId })
        assertEquals(562_400L, list[0].durationMs)
        assertEquals("/api/search", server.takeRequest().url.encodedPath)
        assertEquals(Remote.NotFound, lrclib().search(query.copy(artist = null)))
    }

    @Test fun `la portada valida el identificador y recibe la imagen`() = runBlocking {
        val p = CoverArtArchiveProvider(api, server.url("/"), RateLimiter(0))
        assertEquals(Remote.NotFound, p.cover("../../etc"))
        reply(200, "IMG")
        assertArrayEquals("IMG".encodeToByteArray(), (p.cover("76df3287-6cda-33eb-8e9a-044b5e15ffdd") as Remote.Success).value)
        assertEquals("/release/76df3287-6cda-33eb-8e9a-044b5e15ffdd/front-500", server.takeRequest().url.encodedPath)
        reply(404)
        assertEquals(Remote.NotFound, p.cover("76df3287-6cda-33eb-8e9a-044b5e15ffdd"))
    }

    @Test fun `TheAudioDB exige clave, no la guarda en cache y rechaza servidores ajenos`() = runBlocking {
        assertEquals(Remote.Failure(Remote.Reason.UNAUTHORIZED), TheAudioDbProvider(api, { null }, server.url("/")).artistImage("Coldplay"))
        val p = TheAudioDbProvider(api, { "SECRETA" }, server.url("/api/"), RateLimiter(0))
        reply(200, """{"artists":[{"strArtist":"Coldplay","strArtistThumb":"https://otro.example/x.jpg"}]}""")
        assertEquals(Remote.Failure(Remote.Reason.INVALID_RESPONSE), p.artistImage("Coldplay"))
        assertEquals("/api/SECRETA/search.php", server.takeRequest().url.encodedPath)
        assertTrue(cache.entries.keys.none { "SECRETA" in it })
        assertEquals(1, server.requestCount)
        reply(200, """{"artists":null}""")
        assertEquals(Remote.NotFound, p.artistImage("Nadie"))
    }

    @Test fun `el limitador espacia las peticiones`() = runTest {
        var clock = 0L
        val waits = mutableListOf<Long>()
        val limiter = RateLimiter(1_000, { clock }) { waits += it; clock += it }
        repeat(3) { limiter.acquire() }
        assertEquals(listOf(1_000L, 1_000L), waits)
        limiter.block(5)
        assertTrue(limiter.blockedSeconds()!! in 5..8)
    }
}
