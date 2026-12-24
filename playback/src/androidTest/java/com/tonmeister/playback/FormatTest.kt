package com.tonmeister.playback

import android.content.Context
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.test.platform.app.InstrumentationRegistry
import com.tonmeister.domain.audio.AudioMode
import com.tonmeister.domain.audio.AudioSettings
import com.tonmeister.domain.audio.FilterType
import com.tonmeister.domain.audio.ParametricBand
import com.tonmeister.testing.TestMedia
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Reproduce cada formato con ExoPlayer y el DSP reales, y mide lo que llega a la salida de audio. */
@RunWith(Parameterized::class)
class FormatTest(private val file: String, private val hz: Double, private val rate: Int, private val lossless: Boolean) {
    /** Anota exactamente lo que la salida de audio acepta después del DSP. */
    private class Capture(sink: AudioSink) : ForwardingAudioSink(sink) {
        val bytes = ByteArrayOutputStream()
        var rate = 0; var channels = 0; var encoding = 0
        val framesByRate = linkedMapOf<Int, Int>()
        override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
            super.configure(audioSinkConfig)
            with(audioSinkConfig.format) { rate = sampleRate; channels = channelCount; encoding = pcmEncoding }
        }
        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            val before = buffer.duplicate()
            val done = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            val b = ByteArray(buffer.position() - before.position())
            before.get(b)
            bytes.write(b)
            framesByRate.merge(rate, b.size / channels / if (encoding == C.ENCODING_PCM_16BIT) 2 else 4, Int::plus)
            return done
        }
        val frames get() = bytes.size() / channels / if (encoding == C.ENCODING_PCM_16BIT) 2 else 4
        fun left(): DoubleArray {
            val b = ByteBuffer.wrap(bytes.toByteArray()).order(ByteOrder.nativeOrder())
            return DoubleArray(frames) { if (encoding == C.ENCODING_PCM_16BIT) b.getShort(it * channels * 2) / 32_768.0 else b.getFloat(it * channels * 4).toDouble() }
        }
    }

    private class Result(val capture: Capture, val error: PlaybackException?, val supported: Boolean)

    private fun play(settings: AudioSettings, spectrum: Boolean = false, files: List<String> = listOf(file)): Result {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val done = CountDownLatch(1)
        var error: PlaybackException? = null
        var supported = true
        lateinit var player: ExoPlayer
        lateinit var capture: Capture
        instrumentation.runOnMainSync {
            val renderers = object : DefaultRenderersFactory(instrumentation.context) {
                override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
                    DspAudioSink(
                        Capture(DefaultAudioSink.Builder(context).setEnableFloatOutput(enableFloatOutput).build()).also { capture = it },
                        DspAudioProcessor(settings).also { if (spectrum) it.tap.enable() },
                    )
            }.setEnableAudioFloatOutput(true)
            player = ExoPlayer.Builder(instrumentation.context, renderers).build()
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) done.countDown() }
                override fun onPlayerError(e: PlaybackException) { error = e; done.countDown() }
                override fun onTracksChanged(tracks: Tracks) {
                    if (!tracks.isEmpty && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO)) { supported = false; done.countDown() }
                }
            })
            player.setMediaItems(files.map { MediaItem.fromUri("asset:///audio/$it") })
            player.prepare()
            player.play()
        }
        val finished = done.await(25, TimeUnit.SECONDS)
        instrumentation.runOnMainSync { player.release() }
        assertTrue("$file no terminó: ${if (capture.channels > 0) capture.frames else 0} muestras", finished)
        return Result(capture, error, supported)
    }

    /** Amplitud de una frecuencia (DFT de un solo punto con ventana de Hann). */
    private fun level(x: DoubleArray, rate: Int, hz: Double): Double {
        val from = x.size / 3
        val n = rate
        var re = 0.0; var im = 0.0; var sum = 0.0
        for (i in 0 until n) {
            val w = 0.5 - 0.5 * cos(2 * PI * i / n)
            re += w * x[from + i] * cos(2 * PI * hz * i / rate)
            im += w * x[from + i] * sin(2 * PI * hz * i / rate)
            sum += w
        }
        return 2 * hypot(re, im) / sum
    }

    @Test fun se_decodifica_y_el_ecualizador_aplica_la_ganancia_pedida() {
        val r = play(AudioSettings(AudioMode.ADVANCED, parametric = listOf(ParametricBand(true, FilterType.PEAK, hz, 6.0, 1.0))))
        assumeTrue("Este dispositivo no tiene decodificador para $file", r.supported)
        assertNull(r.error)
        assertEquals(rate, r.capture.rate)
        val x = r.capture.left()
        val gain = 20 * log10(level(x, rate, hz) / 0.25)
        val other = 20 * log10(level(x, rate, hz * 1.5) / 0.25)
        Log.i("FormatTest", "$file ${r.capture.rate} Hz enc=${r.capture.encoding} frames=${x.size} gain=%.2f dB fuera=%.1f dB".format(gain, other))
        assertEquals(6.0, gain, if (lossless) 0.05 else 0.5)
        assertTrue("Señal ajena al tono: $other dB", other < -50)
        if (lossless) assertEquals(3 * rate, x.size)
    }

    @Test fun reference_entrega_el_PCM_original_sin_cambios() {
        assumeTrue(file == "wav_16_44.wav")
        val wav = TestMedia.asset(file)
        // También con el espectro analizando: solo lee.
        for (spectrum in listOf(false, true)) {
            val r = play(AudioSettings(mode = AudioMode.REFERENCE), spectrum)
            assertArrayEquals(wav.copyOfRange(wav.size - 3 * rate * 4, wav.size), r.capture.bytes.toByteArray())
        }
    }

    /** La cola del limitador de cada pista sale antes de reconfigurar la salida para la siguiente. */
    @Test fun el_cambio_de_pista_no_pierde_ni_agrega_muestras() {
        assumeTrue(file == "flac_16_44.flac")
        val r = play(AudioSettings(preampDb = -3.0), files = listOf(file, "duplicado.flac", "wav_24_48.wav", "wav_16_44.wav"))
        assertNull(r.error)
        assertEquals(mapOf(44_100 to 3 * 3 * 44_100, 48_000 to 3 * 48_000), r.capture.framesByRate)
    }

    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun files() = listOf(
            arrayOf<Any>("mp3.mp3", 440.0, 44_100, false),
            arrayOf<Any>("flac_16_44.flac", 330.0, 44_100, true),
            arrayOf<Any>("flac_24_96.flac", 495.0, 96_000, true),
            arrayOf<Any>("flac_24_192.flac", 660.0, 192_000, true),
            arrayOf<Any>("aac.m4a", 523.0, 48_000, false),
            arrayOf<Any>("alac.m4a", 587.0, 44_100, true),
            arrayOf<Any>("adts.aac", 600.0, 44_100, false),
            arrayOf<Any>("vorbis.ogg", 659.0, 44_100, false),
            arrayOf<Any>("opus.opus", 698.0, 48_000, false),
            arrayOf<Any>("wav_16_44.wav", 784.0, 44_100, true),
            arrayOf<Any>("wav_24_48.wav", 880.0, 48_000, true),
        )
    }
}
