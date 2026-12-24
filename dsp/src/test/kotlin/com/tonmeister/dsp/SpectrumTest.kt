package com.tonmeister.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumTest {
    private fun tone(hz: Double, rate: Int, amplitude: Double = 0.1) =
        FloatArray(SpectrumAnalyzer.SIZE) { (amplitude * sin(2 * PI * hz * it / rate)).toFloat() }

    private fun bandOf(hz: Double, bands: Int) = (ln(hz / 40) / ln(16_000.0 / 40) * bands).toInt()

    @Test fun `cada tono sube la barra de su frecuencia`() {
        for (rate in listOf(44_100, 48_000)) for (hz in listOf(60.0, 250.0, 1000.0, 4000.0, 12_000.0)) {
            val a = SpectrumAnalyzer()
            repeat(20) { a.update(tone(hz, rate, 0.25), rate, 0.5f, 0.025) }
            val top = a.levels.indices.maxBy { a.levels[it] }
            assertTrue("$hz Hz a $rate: barra $top", abs(top - bandOf(hz, a.bands)) <= 1)
            assertTrue(a.levels[top] > 0.5f)
        }
    }

    @Test fun `la sensibilidad cambia la altura y el silencio la vacia poco a poco`() {
        fun peak(s: Float) = SpectrumAnalyzer().apply { repeat(20) { update(tone(1000.0, 48_000, 0.01), 48_000, s, 0.025) } }.levels.max()
        assertTrue(peak(0f) < peak(0.5f) && peak(0.5f) < peak(1f))

        val a = SpectrumAnalyzer()
        repeat(20) { a.update(tone(1000.0, 48_000), 48_000, 0.5f, 0.025) }
        val before = a.levels.max()
        a.update(null, 48_000, 0.5f, 0.025)
        assertTrue(a.levels.max() in before * 0.8f..before * 0.95f)
        repeat(100) { a.update(null, 48_000, 0.5f, 0.025) }
        assertTrue(a.isSilent)
    }

    @Test fun `la toma devuelve lo que se oye y no lo ultimo procesado`() {
        var now = 0L
        val tap = SpectrumTap { now }
        val block = DoubleArray(48_000 * 2) { (it / 2) / 48_000.0 }
        val original = block.copyOf()
        val out = FloatArray(480)
        tap.write(block, 0, 48_000, 2, 48_000)
        assertFalse("Sin observadores no guarda nada", tap.read(out))

        tap.enable()
        tap.begin(5_000_000)
        tap.write(block, 0, 48_000, 2, 48_000)
        tap.heard(5_500_000)
        assertTrue(tap.read(out))
        assertEquals(0.5, out.last().toDouble(), 1e-3)
        now += 100_000_000
        assertTrue(tap.read(out))
        assertEquals(0.6, out.last().toDouble(), 1e-3)
        now += 300_000_000
        assertFalse("En pausa la posición deja de avanzar", tap.read(out))
        assertArrayEquals("La señal no se modifica", original, block, 0.0)
        tap.disable()
        assertFalse(tap.read(out))
    }

    @Test fun `la alta resolucion se reduce sin perder la escala de tiempo`() {
        val tap = SpectrumTap { 0 }
        tap.enable()
        tap.begin(0)
        val block = DoubleArray(19_200) { it / 192_000.0 }
        for (n in 0 until 10) tap.write(DoubleArray(block.size) { block[it] + n * 0.1 }, 0, block.size, 1, 192_000)
        assertEquals(48_000, tap.sampleRate)
        tap.heard(800_000)
        val out = FloatArray(1000)
        assertTrue(tap.read(out))
        assertEquals(0.8, out.last().toDouble(), 1e-3)
    }
}
