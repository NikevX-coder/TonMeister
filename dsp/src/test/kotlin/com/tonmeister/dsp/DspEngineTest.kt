package com.tonmeister.dsp

import com.tonmeister.domain.audio.AudioMode
import com.tonmeister.domain.audio.AudioSettings
import com.tonmeister.domain.audio.CompressorSettings
import com.tonmeister.domain.audio.FilterType
import com.tonmeister.domain.audio.ParametricBand
import com.tonmeister.domain.audio.PassFilter
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DspEngineTest {
    private val rates = listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000)
    private val advanced = AudioSettings(mode = AudioMode.ADVANCED)
    private fun graphic(index: Int, db: Double) = List(10) { if (it == index) db else 0.0 }

    private fun engine(s: AudioSettings, fs: Int = 48_000, ch: Int = 2) = DspEngine(fs, ch, FilterPlan.of(s, fs))

    private fun sine(fs: Int, f: Double, amp: Double, frames: Int, ch: Int = 2) =
        DoubleArray(frames * ch) { amp * sin(2 * PI * f * (it / ch) / fs) }

    private fun DspEngine.run(x: DoubleArray, block: Int = 1024) = x.copyOf().also { out ->
        val buffer = DoubleArray(block * channels)
        var i = 0
        while (i < out.size) {
            val n = minOf(buffer.size, out.size - i)
            out.copyInto(buffer, 0, i, i + n)
            process(buffer, n / channels)
            buffer.copyInto(out, i, 0, n)
            i += n
        }
    }

    /** Amplitud de [f] por correlación, en la segunda mitad (régimen permanente). */
    private fun amplitude(x: DoubleArray, fs: Int, f: Double, ch: Int = 2): Double {
        val frames = x.size / ch
        val period = fs / f
        val from = frames / 2
        val n = (((frames - from) / period).toInt() * period).toInt()
        var re = 0.0
        var im = 0.0
        for (i in 0 until n) {
            val w = 2 * PI * f * i / fs
            re += x[(from + i) * ch] * cos(w)
            im += x[(from + i) * ch] * sin(w)
        }
        return 2 * sqrt(re * re + im * im) / n
    }

    private fun gainDb(s: AudioSettings, fs: Int, f: Double): Double {
        val amp = 0.05
        return 20 * log10(amplitude(engine(s, fs).run(sine(fs, f, amp, fs)), fs, f) / amp)
    }

    @Test fun `EQ neutral y REFERENCE son exactos salvo el retardo`() {
        val r = Random(1)
        val x = DoubleArray(20_000) { (r.nextInt(65_536) - 32_768) / 32_768.0 }
        val loud = AudioSettings(mode = AudioMode.REFERENCE, preampDb = 12.0, graphicGainsDb = List(10) { 12.0 })
        for (s in listOf(AudioSettings(), loud)) {
            val e = engine(s)
            val y = e.run(x)
            val shift = e.latencyFrames * 2
            assertTrue(e.isTransparent)
            assertArrayEquals(x.copyOf(x.size - shift), y.copyOfRange(shift, y.size), 0.0)
        }
    }

    @Test fun `la ganancia medida de cada banda coincide con la pedida`() {
        for (fs in rates) for ((i, f) in AudioSettings.GRAPHIC_FREQUENCIES.withIndex()) for (db in listOf(6.0, -9.0)) {
            assertEquals("fs=$fs f=$f", db, gainDb(AudioSettings(graphicGainsDb = graphic(i, db)), fs, f), 0.05)
        }
    }

    @Test fun `la respuesta calculada coincide con la medida`() {
        val s = advanced.copy(
            preampDb = -3.0,
            graphicGainsDb = listOf(4.0, 2.0, 0.0, -3.0, 0.0, 1.0, 5.0, -2.0, 3.0, -4.0),
            bassBoostDb = 5.0,
            parametric = listOf(ParametricBand(frequency = 3150.0, gainDb = -6.0, q = 4.0), ParametricBand(type = FilterType.HIGH_SHELF, frequency = 9000.0, gainDb = 3.0, q = 0.7)),
            highPass = PassFilter(true, 30.0), lowPass = PassFilter(true, 17_000.0),
        )
        for (fs in listOf(44_100, 96_000)) for (f in listOf(40.0, 90.0, 440.0, 1000.0, 3150.0, 7000.0, 12_000.0)) {
            assertEquals("fs=$fs f=$f", EqResponse.responseDb(s, doubleArrayOf(f), fs)[0], gainDb(s, fs, f), 0.05)
        }
    }

    @Test fun `los filtros de corte atenuan 3 dB en su frecuencia y 12 dB por octava`() {
        val hp = advanced.copy(highPass = PassFilter(true, 200.0))
        val lp = advanced.copy(lowPass = PassFilter(true, 2000.0))
        assertEquals(-3.01, gainDb(hp, 96_000, 200.0), 0.05)
        assertEquals(-24.0, gainDb(hp, 96_000, 50.0), 0.3)
        assertEquals(-3.01, gainDb(lp, 96_000, 2000.0), 0.05)
        assertEquals(-24.0, gainDb(lp, 96_000, 8000.0), 0.6)
    }

    @Test fun `la preamplificacion aplica la ganancia exacta`() {
        assertEquals(6.0, gainDb(AudioSettings(preampDb = 6.0), 48_000, 1000.0), 1e-6)
        assertEquals(-12.0, gainDb(AudioSettings(preampDb = -12.0), 48_000, 1000.0), 1e-6)
    }

    @Test fun `todo el rango de parametros produce filtros estables`() {
        for (fs in rates + listOf(8_000, 22_050, 384_000)) for (type in FilterType.entries)
            for (f in listOf(20.0, 100.0, 1000.0, 10_000.0, 20_000.0)) for (q in listOf(0.1, 0.7, 12.0)) for (g in listOf(-12.0, 0.0, 12.0)) {
                assertTrue("$type fs=$fs f=$f q=$q g=$g", Coefficients.design(type, fs.toDouble(), f, g, q).isStable)
            }
    }

    @Test fun `el limitador nunca supera el techo`() {
        val r = Random(7)
        for (fs in listOf(44_100, 192_000)) {
            // Ruido con ráfagas y escalones: el caso peor para una ganancia anticipada.
            val x = DoubleArray(fs * 2) { i -> (r.nextDouble() * 2 - 1) * if ((i / 3000) % 2 == 0) 1.0 else 0.1 }
            val e = engine(AudioSettings(preampDb = 12.0, graphicGainsDb = List(10) { 6.0 }), fs)
            val y = e.run(x)
            assertTrue(y.maxOf { abs(it) } <= 10.0.pow(-0.3 / 20) + 1e-9)
            assertEquals(0, e.clipped)
            assertTrue(e.limiterGain < 0.5)
        }
    }

    @Test fun `el limitador no toca la señal por debajo del techo`() {
        val x = sine(48_000, 1000.0, 0.4, 48_000)
        val e = engine(AudioSettings(preampDb = 6.0))
        val y = e.run(x)
        assertEquals(1.0, e.limiterGain, 0.0)
        val shift = e.latencyFrames * 2
        val g = 10.0.pow(0.3)
        for (i in shift until y.size) assertEquals(x[i - shift] * g, y[i], 1e-12)
    }

    @Test fun `sin limitador el recorte se contiene y se cuenta`() {
        val e = engine(AudioSettings(preampDb = 12.0, limiterEnabled = false))
        val y = e.run(sine(48_000, 997.0, 0.9, 48_000))
        assertEquals(1.0, y.maxOf { abs(it) }, 0.0)
        assertTrue(e.clipped > 1000)
    }

    @Test fun `el compresor aplica la relacion configurada`() {
        val c = CompressorSettings(true, thresholdDb = -20.0, ratio = 4.0, attackMs = 1.0, releaseMs = 2000.0, kneeDb = 0.0)
        val x = sine(48_000, 1000.0, 10.0.pow(-8.0 / 20), 96_000)
        val y = engine(advanced.copy(compressor = c)).run(x)
        // 12 dB sobre el umbral con 4:1 dejan 3 dB: salida a −17 dBFS.
        assertEquals(-17.0, 20 * log10(amplitude(y, 48_000, 1000.0)), 0.3)
        val quiet = sine(48_000, 1000.0, 10.0.pow(-30.0 / 20), 48_000)
        assertEquals(-30.0, 20 * log10(amplitude(engine(advanced.copy(compressor = c)).run(quiet), 48_000, 1000.0)), 0.01)
    }

    @Test fun `la anchura estereo controla la señal lateral`() {
        val n = 9600
        val x = DoubleArray(n * 2) { if (it % 2 == 0) 0.5 * sin(it * 0.05) else -0.5 * sin((it - 1) * 0.05) }
        val mono = engine(advanced.copy(stereoWidth = 0.0)).run(x)
        assertTrue(mono.all { abs(it) < 1e-12 })
    }

    @Test fun `cambiar ajustes durante la reproduccion no produce chasquidos`() {
        val fs = 48_000
        val e = engine(AudioSettings(), fs)
        val x = sine(fs, 100.0, 0.2, fs * 2)
        val out = DoubleArray(x.size)
        val targets = listOf(
            AudioSettings(graphicGainsDb = List(10) { 6.0 }),
            advanced.copy(bassBoostDb = 9.0, highPass = PassFilter(true, 60.0)),
            AudioSettings(mode = AudioMode.REFERENCE),
            AudioSettings(preampDb = -12.0),
        )
        val block = DoubleArray(960)
        var k = 0
        for (i in x.indices step block.size) {
            if (i > 0 && i % (block.size * 40) == 0 && k < targets.size) e.submit(FilterPlan.of(targets[k++], fs))
            x.copyInto(block, 0, i, i + block.size)
            e.process(block, block.size / 2)
            block.copyInto(out, i)
        }
        assertEquals(targets.size, k)
        // Un seno de 100 Hz tiene curvatura mínima; un salto dispararía la segunda diferencia.
        val from = e.latencyFrames * 2 + 8
        val roughness = (from until out.size step 2).maxOf { abs(out[it] - 2 * out[it - 2] + out[it - 4]) }
        assertTrue("curvatura=$roughness", roughness < 0.004)
    }

    @Test fun `REFERENCE vuelve a ser exacto tras desactivar el procesamiento`() {
        val fs = 48_000
        val e = engine(advanced.copy(preampDb = 6.0, bassBoostDb = 6.0, compressor = CompressorSettings(true)), fs)
        e.run(sine(fs, 60.0, 0.9, fs))
        e.submit(FilterPlan.of(AudioSettings(mode = AudioMode.REFERENCE), fs))
        e.run(DoubleArray(fs * 2 * 6))
        assertTrue(e.isTransparent)
        val r = Random(3)
        val x = DoubleArray(9600) { (r.nextInt(65_536) - 32_768) / 32_768.0 }
        val y = e.run(x)
        val shift = e.latencyFrames * 2
        assertArrayEquals(x.copyOf(x.size - shift), y.copyOfRange(shift, y.size), 0.0)
    }

    @Test fun `NaN e infinitos no contaminan los filtros`() {
        val e = engine(AudioSettings(graphicGainsDb = List(10) { 6.0 }))
        val x = sine(48_000, 1000.0, 0.1, 4800)
        x[100] = Double.NaN
        x[200] = Double.POSITIVE_INFINITY
        assertTrue(e.run(x).all { it.isFinite() })
        assertFalse(e.isTransparent)
    }

    @Test fun `valores fuera de rango se corrigen`() {
        val s = AudioSettings(preampDb = Double.NaN, graphicGainsDb = listOf(99.0), parametric = List(20) { ParametricBand(q = 0.0, frequency = -5.0) }).sanitized()
        assertEquals(0.0, s.preampDb, 0.0)
        assertEquals(12.0, s.graphicGainsDb[0], 0.0)
        assertEquals(10, s.graphicGainsDb.size)
        assertEquals(AudioSettings.MAX_PARAMETRIC_BANDS, s.parametric.size)
        assertEquals(0.1, s.parametric[0].q, 0.0)
        assertEquals(20.0, s.parametric[0].frequency, 0.0)
    }

    @Test fun `el resultado no depende del tamaño de bloque`() {
        val s = advanced.copy(preampDb = 9.0, graphicGainsDb = List(10) { 3.0 }, compressor = CompressorSettings(true))
        val x = sine(48_000, 330.0, 0.6, 12_000)
        assertArrayEquals(engine(s).run(x, 4096), engine(s).run(x, 37), 1e-12)
    }

    @Test fun `coste con toda la cadena activa a 192 kHz`() {
        val s = advanced.copy(
            preampDb = 3.0, graphicGainsDb = List(10) { 3.0 }, parametric = List(8) { ParametricBand(gainDb = 2.0) }, bassBoostDb = 3.0,
            highPass = PassFilter(true, 25.0), lowPass = PassFilter(true, 18_000.0), stereoWidth = 1.2, compressor = CompressorSettings(true),
        )
        val x = sine(192_000, 440.0, 0.5, 192_000)
        val e = engine(s, 192_000)
        repeat(3) { e.run(x) }
        val t = System.nanoTime()
        repeat(5) { e.run(x) }
        val load = (System.nanoTime() - t) / 5e9
        println("DSP completo 192 kHz estéreo (JVM de escritorio): %.2f %% de un núcleo".format(load * 100))
        assertTrue("carga=$load", load < 0.5)
    }
}
