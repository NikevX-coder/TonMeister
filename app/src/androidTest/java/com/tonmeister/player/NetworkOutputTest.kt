package com.tonmeister.player

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tonmeister.dlna.FakeRenderer
import com.tonmeister.domain.playback.NetworkOutputError
import com.tonmeister.domain.playback.NetworkOutputs
import com.tonmeister.domain.playback.PlaybackError
import com.tonmeister.domain.playback.RepeatMode
import com.tonmeister.player.TestLibrary.await
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Búsqueda en la red, servicio y sesión reales contra un equipo DLNA simulado en el propio dispositivo. */
@RunWith(AndroidJUnit4::class)
class NetworkOutputTest {
    private val app = TestLibrary.app
    private val player = app.player()
    private val outputs = app.outputs()
    private val tracks = TestLibrary.load()
    private val fake = FakeRenderer(FakeRenderer.lan(), announce = true)
    private fun tracks(vararg titles: String) = titles.map(tracks::getValue)

    private fun output(what: String, condition: (NetworkOutputs) -> Boolean): NetworkOutputs =
        runBlocking { withTimeoutOrNull(12_000) { outputs.state.first(condition) } } ?: throw AssertionError("No ocurrió: $what. ${outputs.state.value}")
    private fun until(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 12_000_000_000
        while (!condition()) { if (System.nanoTime() > end) throw AssertionError("No ocurrió: $what. ${fake.state} ${fake.actions} ${player.state.value}"); Thread.sleep(50) }
    }
    private fun position() = runBlocking { player.positionMs.first() }

    private fun connect() {
        outputs.search()
        val found = output("equipo encontrado") { s -> s.found.any { it.name == FakeRenderer.NAME } }.found.first { it.name == FakeRenderer.NAME }
        outputs.select(found)
        output("conectado") { it.active?.id == found.id }
    }

    @Before fun reset() {
        outputs.select(null)
        player.setShuffle(false)
        player.setRepeat(RepeatMode.OFF)
        player.clearQueue()
        player.dismissError()
        await("reproductor vacío") { it.connected && it.queue.isEmpty() && it.repeat == RepeatMode.OFF && it.error == null }
    }

    @After fun stop() {
        outputs.stopSearch()
        outputs.select(null)
        player.clearQueue()
        await("vacío") { it.queue.isEmpty() }
        fake.close()
    }

    @Test fun la_reproduccion_va_al_equipo_y_vuelve_por_donde_iba() {
        player.play(tracks("Tono largo", "Tono MP3"))
        await("suena aquí") { it.isPlaying }
        player.seekTo(30_000)
        until("salto") { position() >= 30_000 }
        connect()
        until("suena allí desde el mismo punto") { fake.state == "PLAYING" && fake.positionMs in 30_000..45_000 }
        assertEquals("Tono largo", fake.title)
        assertEquals(tracks.getValue("Tono largo").sizeBytes, fake.downloaded.toLong())
        await("la sesión lo refleja") { it.isPlaying && it.queue.size == 2 && it.durationMs > 80_000 }
        assertTrue("posición ${position()} / ${fake.positionMs}", kotlin.math.abs(position() - fake.positionMs) < 2_500)

        player.seekTo(60_000)
        until("salto en el equipo") { fake.positionMs in 60_000..70_000 }
        player.togglePlay()
        until("pausa") { fake.state == "PAUSED_PLAYBACK" && !player.state.value.isPlaying }
        player.togglePlay()
        until("sigue") { fake.state == "PLAYING" && player.state.value.isPlaying }

        outputs.select(null)
        until("el equipo calla") { fake.state == "STOPPED" }
        await("suena aquí de nuevo") { it.isPlaying && it.index == 0 }
        assertTrue("posición ${position()}", position() in 58_000..75_000)
    }

    @Test fun la_cola_avanza_sola_en_el_equipo_y_termina() {
        connect()
        player.play(tracks("Tono MP3", "Tono FLAC 16/44"))
        until("primera") { fake.title == "Tono MP3" && fake.state == "PLAYING" }
        until("segunda") { fake.title == "Tono FLAC 16/44" && fake.state == "PLAYING" }
        await("índice") { it.index == 1 }
        await("fin de la cola") { !it.isPlaying && !it.isBuffering }
        player.previous()
        until("se puede volver a empezar") { player.togglePlayIfPaused(); fake.state == "PLAYING" }
    }

    private fun com.tonmeister.domain.playback.PlaybackController.togglePlayIfPaused() { if (!state.value.isPlaying && !state.value.isBuffering) { togglePlay(); Thread.sleep(1_000) } }

    @Test fun los_mandos_del_equipo_y_su_volumen_se_reflejan() {
        connect()
        assertEquals(30, output("volumen") { it.volume != null }.volume)
        outputs.setVolume(55)
        until("volumen cambiado") { fake.volume == 55 && outputs.state.value.volume == 55 }
        player.play(tracks("Tono largo"))
        await("suena") { it.isPlaying }
        until("suena allí") { fake.state == "PLAYING" }
        Thread.sleep(2_000)
        fake.press("PAUSED_PLAYBACK")
        await("pausa desde el equipo") { !it.isPlaying && !it.isBuffering }
        fake.press("PLAYING")
        await("reanudado desde el equipo") { it.isPlaying }
    }

    @Test fun un_formato_que_el_equipo_no_admite_se_explica() {
        connect()
        player.play(tracks("Tono Vorbis"))
        val s = await("aviso") { it.error != null }
        assertEquals(PlaybackError.Kind.UNSUPPORTED_FORMAT, s.error!!.kind)
        assertEquals("Tono Vorbis", s.error!!.title)
        assertTrue("SetAVTransportURI" !in fake.actions)
    }

    @Test fun si_el_equipo_desaparece_se_vuelve_en_pausa() {
        player.play(tracks("Tono largo"))
        await("suena") { it.isPlaying }
        connect()
        until("suena allí") { fake.state == "PLAYING" }
        fake.close()
        output("perdido") { it.active == null && it.error == NetworkOutputError.LOST }
        await("en pausa aquí") { !it.isPlaying && it.queue.size == 1 }
        Thread.sleep(1_000)
        assertTrue(!player.state.value.isPlaying)
    }
}
