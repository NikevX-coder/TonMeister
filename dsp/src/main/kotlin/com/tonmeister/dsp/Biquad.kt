package com.tonmeister.dsp

import com.tonmeister.domain.audio.FilterType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Coeficientes normalizados (a0 = 1) de una sección de segundo orden. */
class Coefficients(
    @JvmField val b0: Double,
    @JvmField val b1: Double,
    @JvmField val b2: Double,
    @JvmField val a1: Double,
    @JvmField val a2: Double,
) {
    val isStable: Boolean get() = kotlin.math.abs(a2) < 1 && kotlin.math.abs(a1) < 1 + a2
    val isIdentity: Boolean get() = b0 == 1.0 && b1 == 0.0 && b2 == 0.0 && a1 == 0.0 && a2 == 0.0

    fun magnitudeDb(frequency: Double, sampleRate: Double): Double {
        val w = 2 * PI * frequency / sampleRate
        val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
        val nr = b0 + b1 * c1 + b2 * c2; val ni = b1 * s1 + b2 * s2
        val dr = 1 + a1 * c1 + a2 * c2; val di = a1 * s1 + a2 * s2
        return 10 * log10(((nr * nr + ni * ni) / (dr * dr + di * di)).coerceAtLeast(1e-30))
    }

    companion object {
        val IDENTITY = Coefficients(1.0, 0.0, 0.0, 0.0, 0.0)

        /**
         * Ecuaciones de "Audio EQ Cookbook" (R. Bristow-Johnson).
         * Por encima de 0,475·fs la transformada bilineal comprime la banda hasta deformarla: se omite el filtro.
         */
        fun design(type: FilterType, sampleRate: Double, frequency: Double, gainDb: Double, q: Double): Coefficients {
            val usesGain = type == FilterType.PEAK || type == FilterType.LOW_SHELF || type == FilterType.HIGH_SHELF
            if (usesGain && gainDb == 0.0) return IDENTITY
            if (frequency >= sampleRate * 0.475) return IDENTITY
            val w = 2 * PI * frequency / sampleRate
            val cw = cos(w)
            val alpha = sin(w) / (2 * q)
            val a = 10.0.pow(gainDb / 40)
            val beta = 2 * sqrt(a) * alpha
            return when (type) {
                FilterType.PEAK -> normalized(1 + alpha * a, -2 * cw, 1 - alpha * a, 1 + alpha / a, -2 * cw, 1 - alpha / a)
                FilterType.LOW_SHELF -> normalized(
                    a * ((a + 1) - (a - 1) * cw + beta), 2 * a * ((a - 1) - (a + 1) * cw), a * ((a + 1) - (a - 1) * cw - beta),
                    (a + 1) + (a - 1) * cw + beta, -2 * ((a - 1) + (a + 1) * cw), (a + 1) + (a - 1) * cw - beta,
                )
                FilterType.HIGH_SHELF -> normalized(
                    a * ((a + 1) + (a - 1) * cw + beta), -2 * a * ((a - 1) + (a + 1) * cw), a * ((a + 1) + (a - 1) * cw - beta),
                    (a + 1) - (a - 1) * cw + beta, 2 * ((a - 1) - (a + 1) * cw), (a + 1) - (a - 1) * cw - beta,
                )
                FilterType.HIGH_PASS -> normalized((1 + cw) / 2, -(1 + cw), (1 + cw) / 2, 1 + alpha, -2 * cw, 1 - alpha)
                FilterType.LOW_PASS -> normalized((1 - cw) / 2, 1 - cw, (1 - cw) / 2, 1 + alpha, -2 * cw, 1 - alpha)
                FilterType.NOTCH -> normalized(1.0, -2 * cw, 1.0, 1 + alpha, -2 * cw, 1 - alpha)
            }
        }

        private fun normalized(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
            Coefficients(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }
}
