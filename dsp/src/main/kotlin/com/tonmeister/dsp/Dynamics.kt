package com.tonmeister.dsp

import com.tonmeister.domain.audio.CompressorSettings
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow

/** Compresor de pico con detección común a los canales, para no desplazar la imagen estéreo. */
internal class Compressor(private val sampleRate: Int) {
    private var envelopeDb = 0.0
    private var threshold = 0.0
    private var slope = 0.0
    private var knee = 0.0
    private var makeup = 0.0
    private var attack = 0.0
    private var release = 0.0
    var active = false
        private set

    fun configure(s: CompressorSettings?) {
        // Al apagarlo se mantiene activo con relación 1:1 hasta que la reducción vuelve a cero, sin saltos.
        if (s == null) {
            slope = 0.0
            makeup = 0.0
            return
        }
        active = true
        threshold = s.thresholdDb
        slope = 1 - 1 / s.ratio
        knee = s.kneeDb
        makeup = s.makeupDb
        attack = coefficient(s.attackMs)
        release = coefficient(s.releaseMs)
    }

    private fun coefficient(ms: Double) = exp(-1.0 / (ms * 0.001 * sampleRate))

    /** Reducción estática en dB (≥ 0) para un nivel dado. */
    private fun reduction(levelDb: Double): Double {
        val over = levelDb - threshold
        return when {
            2 * over <= -knee -> 0.0
            2 * over < knee -> slope * (over + knee / 2).pow(2) / (2 * knee)
            else -> slope * over
        }
    }

    private var smoothedMakeup = 0.0

    fun gain(peak: Double): Double {
        val target = if (slope == 0.0 || peak < 1e-6) 0.0 else reduction(20 * log10(peak))
        val k = if (target > envelopeDb) attack else release
        envelopeDb = target + k * (envelopeDb - target)
        smoothedMakeup = makeup + release * (smoothedMakeup - makeup)
        if (slope == 0.0 && envelopeDb < 1e-4 && smoothedMakeup < 1e-4) {
            envelopeDb = 0.0
            smoothedMakeup = 0.0
            active = false
            return 1.0
        }
        return 10.0.pow((smoothedMakeup - envelopeDb) / 20)
    }

    val reductionDb: Double get() = -envelopeDb

    fun reset() {
        envelopeDb = 0.0
        smoothedMakeup = makeup
        if (slope == 0.0) active = false
    }
}

/**
 * Limitador de pico de muestra con anticipación. La ganancia exigida se retiene con un mínimo móvil y se
 * suaviza con una media móvil de la misma longitud, de modo que ninguna muestra supera [CEILING].
 * No mide picos entre muestras: el conversor D/A puede reconstruir valores algo mayores.
 */
internal class Limiter(sampleRate: Int) {
    val lookahead = (sampleRate * LOOKAHEAD_MS / 1000).toInt().coerceAtLeast(8)
    private val releaseCoefficient = exp(-1.0 / (RELEASE_MS * 0.001 * sampleRate))

    // Cola monótona del mínimo móvil, en memoria reservada de antemano.
    private val queueValue = DoubleArray(lookahead + 1)
    private val queueTime = LongArray(lookahead + 1)
    private var head = 0
    private var size = 0
    private var time = 0L

    private val window = DoubleArray(lookahead)
    private var windowPos = 0
    private var sum = 0.0
    private var held = 1.0

    init { reset() }

    fun reset() {
        head = 0
        size = 0
        time = 0
        window.fill(1.0)
        windowPos = 0
        sum = lookahead.toDouble()
        held = 1.0
    }

    /** Recibe el pico de la muestra entrante y devuelve la ganancia para la que sale [lookahead] - 1 después. */
    fun gain(peak: Double, enabled: Boolean): Double {
        val required = if (enabled && peak > CEILING) CEILING / peak else 1.0
        val capacity = queueValue.size
        while (size > 0 && queueValue[(head + size - 1) % capacity] >= required) size--
        val tail = (head + size) % capacity
        queueValue[tail] = required
        queueTime[tail] = time
        size++
        while (queueTime[head] <= time - lookahead) {
            head = (head + 1) % capacity
            size--
        }
        time++
        val minimum = queueValue[head]
        held = if (minimum < held) minimum else minimum + releaseCoefficient * (held - minimum)
        if (held > 1 - 1e-9) held = 1.0

        sum += held - window[windowPos]
        window[windowPos] = held
        if (++windowPos == lookahead) {
            windowPos = 0
            // Rehace la suma una vez por vuelta: evita que se acumule el error de redondeo.
            sum = 0.0
            for (v in window) sum += v
        }
        return if (sum >= lookahead) 1.0 else sum / lookahead
    }

    companion object {
        const val LOOKAHEAD_MS = 2.0
        const val RELEASE_MS = 80.0
        /** −0,3 dBFS. */
        val CEILING = 10.0.pow(-0.3 / 20)
    }
}
