package com.tonmeister.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BalanceGuideTest {
    private val rate = 48_000

    /** Señal con el reparto habitual de la música más [boost] dB por frecuencia, analizada durante [seconds]. */
    private fun analyze(analyzer: SpectrumAnalyzer = SpectrumAnalyzer(), seconds: Double = 8.0, level: Double = 0.02, boost: (Double) -> Double = { 0.0 }): SpectrumAnalyzer {
        val random = Random(7)
        val parts = generateSequence(30.0) { it * 2.0.pow(1 / 24.0) }.takeWhile { it < 18_000 }.map {
            Triple(2 * PI * it / rate, level * 10.0.pow((BalanceGuide.typicalDb(it) + boost(it)) / 20), random.nextDouble(2 * PI))
        }.toList()
        val samples = FloatArray(SpectrumAnalyzer.SIZE)
        repeat((seconds / 0.1).toInt()) { n ->
            val start = n * 4801
            for (i in samples.indices) samples[i] = parts.sumOf { (w, a, p) -> a * sin(w * (start + i) + p) }.toFloat()
            analyzer.update(samples, rate, 0.5f, 0.1)
        }
        return analyzer
    }

    @Test fun `una mezcla equilibrada no recibe avisos y necesita unos segundos`() {
        assertNull(analyze(seconds = 3.0).guide.result(rate))
        assertEquals(emptyList<BalanceExcess>(), analyze().guide.result(rate))
        assertEquals("El volumen no importa", emptyList<BalanceExcess>(), analyze(level = 0.002).guide.result(rate))
    }

    @Test fun `senala el exceso en su frecuencia y propone bajarlo sin aplanarlo`() {
        for (hz in listOf(100.0, 315.0, 3000.0)) {
            val found = analyze { f -> if (abs(log2(f / hz)) < 0.4) 9.0 else 0.0 }.guide.result(rate)!!
            assertEquals("$hz: $found", 1, found.size)
            assertTrue("$hz: $found", abs(log2(found[0].frequency / hz)) < 0.5)
            assertTrue("$hz: $found", found[0].excessDb in 7.0..12.0 && found[0].cutDb in 3.0..6.0 && found[0].q in 0.7..4.0)
        }
    }

    @Test fun `al corregir el exceso el aviso desaparece`() {
        val a = analyze { f -> if (f in 250.0..450.0) 9.0 else 0.0 }
        assertEquals(1, a.guide.result(rate)!!.size)
        assertEquals(emptyList<BalanceExcess>(), analyze(a, seconds = 25.0) { f -> if (f in 250.0..450.0) 3.0 else 0.0 }.guide.result(rate))
    }

    @Test fun `la falta de graves o agudos y el silencio no son excesos`() {
        assertEquals(emptyList<BalanceExcess>(), analyze { f -> if (f < 90 || f > 9000) -30.0 else 0.0 }.guide.result(rate))
        assertNull(SpectrumAnalyzer().apply { repeat(200) { update(FloatArray(SpectrumAnalyzer.SIZE), rate, 0.5f, 0.1) } }.guide.result(rate))
    }

    @Test fun `elige la banda mas proxima del ecualizador`() {
        val bands = listOf(31.25, 62.5, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
        assertEquals(listOf(3, 4, 7, 9), listOf(300.0, 400.0, 3000.0, 15_000.0).map { BalanceGuide.nearest(it, bands) })
    }
}
