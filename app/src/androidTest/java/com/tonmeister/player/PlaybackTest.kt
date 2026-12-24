package com.tonmeister.player

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tonmeister.domain.audio.AudioMode
import com.tonmeister.domain.audio.AudioSettings
import com.tonmeister.domain.playback.PlaybackError
import com.tonmeister.domain.playback.RepeatMode
import com.tonmeister.player.TestLibrary.await
import com.tonmeister.testing.TestMedia
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Aplicación, servicio y sesión multimedia reales. */
@RunWith(AndroidJUnit4::class)
class PlaybackTest {
    private val app = TestLibrary.app
    private val player = app.player()
    private val tracks = TestLibrary.load()
    private fun tracks(vararg titles: String) = titles.map(tracks::getValue)

    @Before fun reset() {
        player.setShuffle(false)
        player.setRepeat(RepeatMode.OFF)
        player.clearQueue()
        player.dismissError()
        await("reproductor vacío") { it.connected && it.queue.isEmpty() && !it.shuffle && it.repeat == RepeatMode.OFF && it.error == null }
    }

    @After fun stop() = player.clearQueue()

    @Test fun la_cola_avanza_retrocede_y_termina() {
        player.play(tracks("Tono MP3", "Tono FLAC 16/44", "Tono Vorbis"))
        await("suena la primera") { it.isPlaying && it.current?.title == "Tono MP3" }
        player.next()
        await("siguiente") { it.isPlaying && it.index == 1 }
        player.previous()
        await("anterior") { it.index == 0 }
        player.skipToIndex(1)
        await("cambio automático de pista") { it.index == 2 && it.isPlaying }
        val end = await("fin de la cola") { !it.isPlaying && !it.isBuffering && it.index == 2 }
        assertFalse(end.hasNext)
        player.togglePlay()
        await("tras terminar vuelve al principio") { it.isPlaying && it.index == 0 }
        player.togglePlay()
        await("pausa") { !it.isPlaying }
    }

    @Test fun repetir_una_y_repetir_todas() {
        player.setRepeat(RepeatMode.ONE)
        player.play(tracks("Tono Vorbis", "Tono AAC"))
        await("suena") { it.isPlaying }
        Thread.sleep(4_500)
        assertEquals(0, player.state.value.index)
        assertTrue(player.state.value.isPlaying)
        player.setRepeat(RepeatMode.ALL)
        await("segunda") { it.index == 1 }
        await("vuelve a la primera") { it.index == 0 && it.isPlaying }
    }

    @Test fun aleatorio_recorre_toda_la_cola_una_vez() {
        val list = tracks("Tono MP3", "Tono FLAC 16/44", "Tono AAC", "Tono Vorbis", "Tono largo")
        player.play(list, startIndex = -1, shuffle = true)
        val seen = mutableListOf(await("suena") { it.isPlaying && it.shuffle }.index)
        while (player.state.value.hasNext) {
            val last = seen.last()
            player.next()
            seen += await("otra pista") { it.index != last }.index
        }
        assertEquals(list.indices.toList(), seen.sorted())
    }

    @Test fun editar_la_cola() {
        fun titles() = player.state.value.queue.map { it.title.removePrefix("Tono ") }
        player.play(tracks("Tono largo", "Tono MP3"))
        await("suena") { it.isPlaying }
        player.playNext(tracks("Tono AAC"))
        player.addToQueue(tracks("Tono Vorbis"))
        await("cuatro") { it.queue.size == 4 }
        assertEquals(listOf("largo", "AAC", "MP3", "Vorbis"), titles())
        player.moveInQueue(3, 0)
        await("la actual se desplaza") { it.index == 1 && it.current?.title == "Tono largo" }
        player.removeFromQueue(2)
        await("tres") { it.queue.size == 3 }
        assertEquals(listOf("Vorbis", "largo", "MP3"), titles())
        assertTrue(player.state.value.isPlaying)
        player.seekTo(60_000)
        assertTrue(runBlocking { player.positionMs.first { it >= 60_000 } } < 70_000)
    }

    @Test fun el_espectro_sigue_a_lo_que_suena_y_se_vacia_en_pausa() = runBlocking {
        player.play(tracks("Tono largo"))
        await("suena") { it.isPlaying }
        val bars = withTimeout(8_000) { app.spectrum().frames { 0.5f }.first { it.levels.max() > 0.5f } }.levels
        assertTrue("Un tono puro levanta pocas barras: ${bars.toList()}", bars.count { it > 0.5f } <= bars.size / 3)
        assertTrue(player.state.value.isPlaying)
        player.togglePlay()
        await("pausa") { !it.isPlaying }
        withTimeout(8_000) { app.spectrum().frames { 0.5f }.first { f -> f.levels.all { it == 0f } } }
        Unit
    }

    @Test fun la_guia_senala_el_exceso_de_lo_que_suena() = runBlocking {
        player.play(tracks("Tono largo"))
        await("suena") { it.isPlaying }
        val frame = withTimeout(20_000) { app.spectrum().frames { 0.5f }.first { !it.excesses.isNullOrEmpty() } }
        val loudest = frame.levels.indices.maxBy { frame.levels[it] }
        assertTrue("Barra $loudest, avisos ${frame.excesses}", loudest in frame.excesses!!.first().bars)
    }

    @Test fun un_archivo_danado_se_avisa_y_se_salta() {
        player.play(tracks("corrupto", "Tono Vorbis"))
        val s = await("salta a la siguiente con aviso") { it.error != null && it.isPlaying && it.index == 1 }
        assertEquals("corrupto", s.error!!.title)
        assertEquals(PlaybackError.Kind.CORRUPT_FILE, s.error!!.kind)
    }

    @Test fun un_archivo_borrado_se_avisa_y_se_salta() {
        val uri = TestMedia.insert("mp3.mp3", "efimero.mp3")
        val gone = runBlocking {
            app.scanner().scan(false)
            app.library().tracksByFolder(TestMedia.FOLDER).first().single { it.uri == uri.toString() }
        }
        TestMedia.delete(uri)
        player.play(listOf(gone) + tracks("Tono Vorbis"))
        val s = await("salta el archivo ausente") { it.error != null && it.isPlaying && it.index == 1 }
        assertEquals(PlaybackError.Kind.FILE_NOT_FOUND, s.error!!.kind)
    }

    /** ALAC depende del dispositivo: o suena, o se avisa. Nunca avanza en silencio. */
    @Test fun un_formato_sin_decodificador_se_avisa() {
        player.play(tracks("Tono ALAC", "Tono Vorbis"))
        val s = await("suena o avisa") { it.isPlaying || it.error != null }
        if (s.error != null) {
            assertEquals(PlaybackError.Kind.UNSUPPORTED_FORMAT, s.error!!.kind)
            await("salta") { it.index == 1 && it.isPlaying }
        } else {
            assertEquals("alac", app.monitor().diagnostics.value.source!!.encoding)
        }
    }

    @Test fun el_diagnostico_sigue_el_cambio_de_frecuencia_y_de_modo() {
        val original = runBlocking { app.audio().settings.first() }
        try {
            player.play(tracks("Tono FLAC 16/44", "Tono FLAC 24/192"))
            await("suena") { it.isPlaying }
            assertEquals(44_100, app.monitor().diagnostics.value.source!!.sampleRate)
            runBlocking { app.audio().update(AudioSettings(mode = AudioMode.REFERENCE)) }
            player.next()
            await("192 kHz") { it.index == 1 && it.isPlaying }
            val d = runBlocking { app.monitor().diagnostics.first { it.track?.sampleRate == 192_000 } }
            assertEquals("PCM 32 bit float", d.track!!.encoding)
            await("termina sin error") { !it.isPlaying && !it.isBuffering }
            assertEquals(null, player.state.value.error)
        } finally {
            runBlocking { app.audio().update(original) }
        }
    }
}
