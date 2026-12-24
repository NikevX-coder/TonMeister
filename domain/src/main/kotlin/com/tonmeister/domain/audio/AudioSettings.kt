package com.tonmeister.domain.audio

enum class AudioMode { NORMAL, REFERENCE, ADVANCED }

enum class FilterType { PEAK, LOW_SHELF, HIGH_SHELF, HIGH_PASS, LOW_PASS, NOTCH }

data class ParametricBand(
    val enabled: Boolean = true,
    val type: FilterType = FilterType.PEAK,
    val frequency: Double = 1000.0,
    val gainDb: Double = 0.0,
    val q: Double = 1.0,
)

data class PassFilter(val enabled: Boolean = false, val frequency: Double, val q: Double = 0.7071)

data class CompressorSettings(
    val enabled: Boolean = false,
    val thresholdDb: Double = -18.0,
    val ratio: Double = 2.0,
    val attackMs: Double = 15.0,
    val releaseMs: Double = 180.0,
    val kneeDb: Double = 6.0,
    val makeupDb: Double = 0.0,
)

/** Configuración completa. Es inmutable: el hilo de audio recibe siempre una instantánea coherente. */
data class AudioSettings(
    val mode: AudioMode = AudioMode.NORMAL,
    val preampDb: Double = 0.0,
    val graphicGainsDb: List<Double> = List(GRAPHIC_FREQUENCIES.size) { 0.0 },
    val parametric: List<ParametricBand> = emptyList(),
    val highPass: PassFilter = PassFilter(frequency = 25.0),
    val lowPass: PassFilter = PassFilter(frequency = 18_000.0),
    val bassBoostDb: Double = 0.0,
    val stereoWidth: Double = 1.0,
    val compressor: CompressorSettings = CompressorSettings(),
    val limiterEnabled: Boolean = true,
) {
    /** Lleva cada valor a su rango; los perfiles guardados o futuros no pueden desestabilizar el motor. */
    fun sanitized() = copy(
        preampDb = preampDb.within(PREAMP_RANGE, 0.0),
        graphicGainsDb = List(GRAPHIC_FREQUENCIES.size) { graphicGainsDb.getOrElse(it) { 0.0 }.within(GAIN_RANGE, 0.0) },
        parametric = parametric.take(MAX_PARAMETRIC_BANDS).map {
            it.copy(
                frequency = it.frequency.within(FREQUENCY_RANGE, 1000.0),
                gainDb = it.gainDb.within(GAIN_RANGE, 0.0),
                q = it.q.within(Q_RANGE, 1.0),
            )
        },
        highPass = highPass.copy(frequency = highPass.frequency.within(FREQUENCY_RANGE, 25.0), q = highPass.q.within(Q_RANGE, 0.7071)),
        lowPass = lowPass.copy(frequency = lowPass.frequency.within(FREQUENCY_RANGE, 18_000.0), q = lowPass.q.within(Q_RANGE, 0.7071)),
        bassBoostDb = bassBoostDb.within(BASS_RANGE, 0.0),
        stereoWidth = stereoWidth.within(WIDTH_RANGE, 1.0),
        compressor = compressor.copy(
            thresholdDb = compressor.thresholdDb.within(-60.0..0.0, -18.0),
            ratio = compressor.ratio.within(1.0..20.0, 2.0),
            attackMs = compressor.attackMs.within(0.1..200.0, 15.0),
            releaseMs = compressor.releaseMs.within(10.0..2000.0, 180.0),
            kneeDb = compressor.kneeDb.within(0.0..24.0, 6.0),
            makeupDb = compressor.makeupDb.within(0.0..24.0, 0.0),
        ),
    )

    companion object {
        val GRAPHIC_FREQUENCIES = listOf(31.25, 62.5, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
        /** Q de una octava de ancho, la separación entre bandas. */
        const val GRAPHIC_Q = 1.414
        const val MAX_PARAMETRIC_BANDS = 8
        val GAIN_RANGE = -12.0..12.0
        val PREAMP_RANGE = -24.0..12.0
        val BASS_RANGE = 0.0..12.0
        val FREQUENCY_RANGE = 20.0..20_000.0
        val Q_RANGE = 0.1..12.0
        val WIDTH_RANGE = 0.0..2.0
    }
}

private fun Double.within(range: ClosedFloatingPointRange<Double>, default: Double) =
    if (isFinite()) coerceIn(range) else default
