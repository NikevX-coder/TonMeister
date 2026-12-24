package com.tonmeister.player

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tonmeister.player.TestLibrary.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Lo que ven la pantalla de bloqueo, los auriculares y Bluetooth: la sesión publicada en Android. */
@RunWith(AndroidJUnit4::class)
class LockScreenTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val player = TestLibrary.app.player()
    private val tracks = TestLibrary.load()

    @Before fun reset() {
        player.clearQueue()
        await("vacío") { it.connected && it.queue.isEmpty() }
    }
    @After fun stop() = player.clearQueue()

    /** El permiso del sistema se adopta solo para la consulta: mientras dura, la aplicación no consigue empezar a reproducir. */
    private fun sessions(): List<MediaController> {
        val context = instrumentation.targetContext
        instrumentation.uiAutomation.adoptShellPermissionIdentity("android.permission.MEDIA_CONTENT_CONTROL")
        return try {
            (context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager).getActiveSessions(null).filter { it.packageName == context.packageName }
        } finally {
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }

    private fun <T> eventually(what: String, block: () -> T?): T {
        repeat(100) { block()?.let { return it }; Thread.sleep(100) }
        throw AssertionError("No llegó: $what")
    }

    private fun key(code: Int, c: MediaController) = listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { c.dispatchMediaButtonEvent(KeyEvent(it, code)) }

    @Test fun publica_datos_caratula_progreso_y_ordenes_en_una_sola_sesion() {
        player.play(listOf("Tono largo", "Tono MP3").map(tracks::getValue))
        await("suena") { it.isPlaying }
        val c = eventually("sesión") { sessions().firstOrNull() }
        val m = eventually("datos con carátula") { c.metadata?.takeIf { it.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) != null && it.getLong(MediaMetadata.METADATA_KEY_DURATION) > 0 } }
        val track = tracks.getValue("Tono largo")
        assertEquals(track.title, m.getString(MediaMetadata.METADATA_KEY_TITLE))
        assertEquals(track.artist, m.getString(MediaMetadata.METADATA_KEY_ARTIST))
        assertEquals(track.album, m.getString(MediaMetadata.METADATA_KEY_ALBUM))
        val art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
        assertTrue("Carátula de ${art.width}x${art.height}", minOf(art.width, art.height) >= 300)
        val s = eventually("estado") { c.playbackState?.takeIf { it.state == PlaybackState.STATE_PLAYING } }
        for (a in listOf(PlaybackState.ACTION_SEEK_TO, PlaybackState.ACTION_SKIP_TO_NEXT, PlaybackState.ACTION_SKIP_TO_PREVIOUS)) assertTrue("Orden $a", s.actions and a != 0L)
        assertEquals("Una única sesión", 1, sessions().size)
    }

    @Test fun los_botones_externos_mueven_el_reproductor() {
        player.play(listOf("Tono largo", "Tono MP3").map(tracks::getValue))
        await("suena") { it.isPlaying }
        val c = eventually("sesión") { sessions().firstOrNull() }
        key(KeyEvent.KEYCODE_MEDIA_PAUSE, c); await("pausa") { !it.isPlaying }
        key(KeyEvent.KEYCODE_MEDIA_PLAY, c); await("reanuda") { it.isPlaying }
        c.transportControls.seekTo(30_000)
        eventually("desplazamiento") { c.playbackState?.takeIf { it.position >= 30_000 } }
        key(KeyEvent.KEYCODE_MEDIA_NEXT, c); await("siguiente") { it.index == 1 }
        eventually("título nuevo") { c.metadata?.takeIf { it.getString(MediaMetadata.METADATA_KEY_TITLE) == "Tono MP3" } }
        key(KeyEvent.KEYCODE_MEDIA_PREVIOUS, c); await("anterior") { it.index == 0 }
    }
}
