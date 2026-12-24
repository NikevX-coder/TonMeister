package com.tonmeister.integrations

import com.tonmeister.domain.metadata.Matcher
import com.tonmeister.domain.metadata.Provider
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.metadata.TrackQuery
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Test

/** Consulta los servicios reales con datos públicos. Se ejecuta solo con -Ptonmeister.live. */
class LiveProvidersTest {
    private val api = ApiClient(OkHttpClient(), ApiClient.userAgent("0.1.0", ""), object : ResponseCache {
        override suspend fun get(provider: Provider, key: String) = null
        override suspend fun put(provider: Provider, key: String, body: String?, ttlMs: Long) = Unit
    })
    private val query = TrackQuery("So What", "Miles Davis", "Kind of Blue", 562_000)

    private fun <T> Remote<T>.value(): T = (this as? Remote.Success)?.value ?: throw AssertionError("Respuesta: $this")

    @Test fun musicBrainz_y_su_portada() = runBlocking {
        val best = Matcher.rank(query, MusicBrainzProvider(api).search(query).value()).first()
        println("MusicBrainz: ${best.score} ${best.candidate}")
        assertTrue(best.score >= Matcher.CONFIDENT)
        val image = CoverArtArchiveProvider(api).cover(best.candidate.releaseId!!)
        println("Cover Art Archive: ${(image as? Remote.Success)?.value?.size ?: image} bytes")
        assertTrue(image is Remote.Success && image.value.size > 1_000 || image == Remote.NotFound)
    }

    @Test fun lrclib() = runBlocking {
        val list = LrclibProvider(api).search(query).value()
        println("LRCLIB: ${list.size} resultados")
        assertTrue(list.any { Matcher.score(query, it.title, it.artist, it.album, it.durationMs) >= Matcher.CONFIDENT })
    }
}
