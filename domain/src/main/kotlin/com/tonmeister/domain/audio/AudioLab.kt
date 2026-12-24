package com.tonmeister.domain.audio

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class AudioProfile(val id: Long, val name: String, val builtIn: Boolean, val settings: AudioSettings)

/** Ajustes vigentes y perfiles. [active] es null cuando los ajustes ya no coinciden con ningún perfil. */
interface AudioProfileRepository {
    val settings: Flow<AudioSettings>
    val profiles: Flow<List<AudioProfile>>
    val activeProfileId: Flow<Long?>

    suspend fun update(settings: AudioSettings)
    suspend fun apply(profile: AudioProfile)
    /** Sobrescribe un perfil propio con el mismo nombre; nunca uno de fábrica. */
    suspend fun saveAs(name: String): AudioProfile
    suspend fun delete(id: Long)
}

data class OutputDevice(
    val name: String,
    val kind: Kind,
    /** Vacío: el dispositivo no declara sus frecuencias, lo que no implica que las admita todas. */
    val sampleRates: List<Int>,
    val encodings: List<String>,
    /** Frecuencias que el sistema ofrece en modo mezclador bit-perfect (solo USB, Android 14+). */
    val bitPerfectRates: List<Int>,
) {
    enum class Kind { SPEAKER, WIRED, BLUETOOTH, USB, HDMI, OTHER }
}

data class PcmFormat(val sampleRate: Int, val encoding: String, val channels: Int)

/** Lo que el motor y Android informan; no demuestra lo que llega al conversor D/A. */
data class OutputDiagnostics(
    val device: OutputDevice? = null,
    val source: PcmFormat? = null,
    val decoder: String? = null,
    val track: PcmFormat? = null,
    val offload: Boolean = false,
    val bufferBytes: Int? = null,
    val mixerSampleRate: Int? = null,
    val underruns: Int = 0,
) {
    /** El mezclador remuestrea si su frecuencia difiere de la del AudioTrack. Null si falta un dato. */
    val systemResampling: Boolean?
        get() = track?.let { t -> mixerSampleRate?.let { it != t.sampleRate } }
}

data class DspMeters(
    /** Picos desde la lectura anterior, en dBFS. */
    val inputPeakDb: Double = Double.NEGATIVE_INFINITY,
    val outputPeakDb: Double = Double.NEGATIVE_INFINITY,
    /** Reducción máxima del limitador y del compresor, en dB (valor negativo o cero). */
    val limiterDb: Double = 0.0,
    val compressorDb: Double = 0.0,
    /** Muestras recortadas por superar 0 dBFS con el limitador apagado. */
    val clippedSamples: Long = 0,
    /** Tiempo de proceso respecto a la duración del audio procesado, 0..1. */
    val cpuLoad: Double = 0.0,
)

interface AudioEngineMonitor {
    val diagnostics: StateFlow<OutputDiagnostics>
    /** Solo mide mientras alguien observa. */
    val meters: Flow<DspMeters>
}

/** Respuesta en frecuencia teórica del ecualizador, para dibujarla y calcular el margen. */
interface ResponseCalculator {
    fun responseDb(settings: AudioSettings, frequencies: DoubleArray, sampleRate: Int): DoubleArray
}
