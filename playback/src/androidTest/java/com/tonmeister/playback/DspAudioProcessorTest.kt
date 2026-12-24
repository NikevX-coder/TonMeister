package com.tonmeister.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tonmeister.domain.audio.AudioMode
import com.tonmeister.domain.audio.AudioSettings
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DspAudioProcessorTest {
    private fun run(p: AudioProcessor, format: AudioFormat, input: ByteArray, blockFrames: Int = 1_000): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun drain() { val o = p.output; val b = ByteArray(o.remaining()); o.get(b); out.write(b) }
        p.configure(format)
        p.flush(AudioProcessor.StreamMetadata.DEFAULT)
        input.toList().chunked(blockFrames * format.bytesPerFrame).forEach { block ->
            p.queueInput(ByteBuffer.allocateDirect(block.size).order(ByteOrder.nativeOrder()).put(block.toByteArray()).apply { flip() })
            drain()
        }
        p.queueEndOfStream()
        repeat(4) { drain() }
        assertTrue(p.isEnded)
        return out.toByteArray()
    }

    private fun pcm16(samples: Int, value: (Int) -> Double): ByteArray =
        ByteBuffer.allocate(samples * 2).order(ByteOrder.nativeOrder()).apply { repeat(samples) { putShort((value(it) * 32_767).toInt().toShort()) } }.array()

    @Test fun reference_entrega_los_mismos_bits_y_la_misma_duracion() {
        val r = Random(1)
        val input = pcm16(2 * 5_001) { r.nextDouble(-1.0, 1.0) }
        for (block in listOf(64, 1_000, 5_001)) {
            assertArrayEquals(input, run(DspAudioProcessor(AudioSettings(mode = AudioMode.REFERENCE)), AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT), input, block))
        }
    }

    @Test fun con_procesamiento_conserva_la_cantidad_de_muestras() {
        val input = pcm16(2 * 4_321) { 0.2 * sin(it * 0.05) }
        val p = DspAudioProcessor(AudioSettings(preampDb = -3.0))
        assertEquals(input.size, run(p, AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT), input).size)
        // El mismo procesador sirve para la pista siguiente.
        assertEquals(input.size, run(p, AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT), input).size)
    }

    @Test fun veinticuatro_bits_se_convierten_sin_perdida() {
        val values = intArrayOf(0, 1, -1, 8_388_607, -8_388_608, 123_456, -654_321, 2)
        val input = ByteArray(values.size * 3) { i -> (values[i / 3] shr (8 * (i % 3))).toByte() }
        val out = ByteBuffer.wrap(run(DspAudioProcessor(AudioSettings(mode = AudioMode.REFERENCE)), AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT), input)).order(ByteOrder.nativeOrder())
        values.forEach { assertEquals(it / 8_388_608f, out.getFloat(), 0f) }
        assertFalse(out.hasRemaining())
    }

    @Test fun al_cambiar_de_frecuencia_de_muestreo_el_filtro_se_recalcula() {
        val p = DspAudioProcessor(AudioSettings(graphicGainsDb = List(10) { if (it == 5) 6.0 else 0.0 }))
        for (rate in listOf(44_100, 192_000, 48_000)) {
            val out = ByteBuffer.wrap(run(p, AudioFormat(rate, 1, C.ENCODING_PCM_16BIT), pcm16(rate) { 0.2 * sin(2 * PI * 1_000 * it / rate) })).order(ByteOrder.nativeOrder())
            var peak = 0.0
            for (i in rate / 2 until rate) peak = maxOf(peak, abs(out.getShort(i * 2) / 32_768.0))
            assertEquals("$rate Hz", 6.0, 20 * log10(peak / 0.2), 0.1)
        }
    }

    @Test fun un_formato_no_admitido_se_deja_pasar_sin_procesar() {
        val p = DspAudioProcessor(AudioSettings())
        p.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_8BIT))
        p.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertFalse(p.isActive)
    }
}
