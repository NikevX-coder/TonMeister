package com.tonmeister.dsp

import com.tonmeister.domain.audio.AudioMode
import com.tonmeister.domain.audio.AudioSettings
import com.tonmeister.domain.audio.CompressorSettings
import com.tonmeister.domain.audio.FilterType
import com.tonmeister.domain.audio.ResponseCalculator
import kotlin.math.pow

/**
 * Ajustes traducidos a coeficientes para una frecuencia de muestreo. Se calcula fuera del hilo de audio.
 * Cada filtro ocupa siempre la misma sección, para que al cambiar un control solo varíe la suya.
 */
class FilterPlan private constructor(
    val sampleRate: Int,
    val transparent: Boolean,
    val gain: Double,
    val width: Double,
    val sections: Array<Coefficients>,
    val compressor: CompressorSettings?,
    val limiter: Boolean,
) {
    companion object {
        private const val PARAMETRIC_START = 13
        const val SECTIONS = PARAMETRIC_START + AudioSettings.MAX_PARAMETRIC_BANDS
        const val BASS_BOOST_HZ = 90.0

        fun of(raw: AudioSettings, sampleRate: Int): FilterPlan {
            val s = raw.sanitized()
            val fs = sampleRate.toDouble()
            val sections = Array(SECTIONS) { Coefficients.IDENTITY }
            if (s.mode == AudioMode.REFERENCE) {
                return FilterPlan(sampleRate, true, 1.0, 1.0, sections, null, limiter = false)
            }
            AudioSettings.GRAPHIC_FREQUENCIES.forEachIndexed { i, f ->
                sections[3 + i] = Coefficients.design(FilterType.PEAK, fs, f, s.graphicGainsDb[i], AudioSettings.GRAPHIC_Q)
            }
            val advanced = s.mode == AudioMode.ADVANCED
            if (advanced) {
                if (s.highPass.enabled) sections[0] = Coefficients.design(FilterType.HIGH_PASS, fs, s.highPass.frequency, 0.0, s.highPass.q)
                if (s.lowPass.enabled) sections[1] = Coefficients.design(FilterType.LOW_PASS, fs, s.lowPass.frequency, 0.0, s.lowPass.q)
                sections[2] = Coefficients.design(FilterType.LOW_SHELF, fs, BASS_BOOST_HZ, s.bassBoostDb, 0.7071)
                s.parametric.forEachIndexed { i, b ->
                    if (b.enabled) sections[PARAMETRIC_START + i] = Coefficients.design(b.type, fs, b.frequency, b.gainDb, b.q)
                }
            }
            val gain = 10.0.pow(s.preampDb / 20)
            val width = if (advanced) s.stereoWidth else 1.0
            val compressor = s.compressor.takeIf { advanced && it.enabled }
            val neutral = gain == 1.0 && width == 1.0 && compressor == null && sections.all { it.isIdentity }
            // Con todo neutro el limitador tampoco actúa: la señal original ya cabe en la escala.
            return FilterPlan(sampleRate, neutral, gain, width, sections, compressor, s.limiterEnabled && !neutral)
        }
    }
}

object EqResponse : ResponseCalculator {
    /** Incluye preamplificación y filtros; no incluye compresor, limitador ni anchura estéreo. */
    override fun responseDb(settings: AudioSettings, frequencies: DoubleArray, sampleRate: Int): DoubleArray {
        val plan = FilterPlan.of(settings, sampleRate)
        val gainDb = if (plan.transparent) 0.0 else settings.sanitized().preampDb
        val active = plan.sections.filterNot { it.isIdentity }
        return DoubleArray(frequencies.size) { i -> gainDb + active.sumOf { it.magnitudeDb(frequencies[i], sampleRate.toDouble()) } }
    }
}
