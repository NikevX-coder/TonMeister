package com.tonmeister.dsp

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Exceso sostenido entre las bandas [from] y [to] del espectro. [frequency] es su punto más alto; [cutDb], lo que
 * conviene bajar; [q], el ancho del filtro que lo cubre.
 */
data class BalanceExcess(val from: Int, val to: Int, val frequency: Double, val excessDb: Double, val cutDb: Double, val q: Double)

/**
 * Compara el promedio de lo que suena con el reparto habitual de energía en la música grabada y señala lo que sobresale.
 * Es una orientación: no conoce los altavoces ni la intención de la mezcla. No señala lo que falta, porque un
 * instrumento sin graves o sin agudos es normal y realzarlos puede saturar.
 */
class BalanceGuide(private val edges: DoubleArray) {
    private val bands = edges.size - 1
    private val centers = DoubleArray(bands) { sqrt(edges[it] * edges[it + 1]) }
    private val typical = DoubleArray(bands) { typicalDb(centers[it]) }
    private val power = DoubleArray(bands)
    private val flagged = BooleanArray(bands)
    private val excess = DoubleArray(bands)
    private var heard = 0.0

    /** [bandPower] es la energía de cada banda en este instante. Los silencios no cuentan. */
    fun add(bandPower: DoubleArray, dtSeconds: Double) {
        if (dtSeconds <= 0 || bandPower.sum() < SILENCE) return
        heard += dtSeconds
        // Al principio, media de todo lo oído; después, solo de lo reciente, para que se noten los cambios de ecualización.
        val weight = maxOf(dtSeconds / heard, 1 - exp(-dtSeconds / MEMORY_S)).coerceAtMost(1.0)
        for (b in 0 until bands) power[b] += (bandPower[b] - power[b]) * weight
    }

    /** De mayor a menor exceso. Null mientras no haya música suficiente. */
    fun result(sampleRate: Int): List<BalanceExcess>? {
        if (heard < MINIMUM_S) return null
        val usable = centers.count { it < sampleRate * 0.45 }
        for (b in 0 until usable) excess[b] = 10 * log10(power[b] + 1e-15) - typical[b]
        // El nivel general no importa: cada banda se mide respecto a la mediana.
        val median = excess.copyOf(usable).apply { sort() }[usable / 2]
        for (b in 0 until bands) {
            excess[b] -= median
            val limit = if (centers[b] < 80 || centers[b] > 8_000) EDGE_DB else LIMIT_DB
            // Margen para que una banda en el límite no parpadee.
            flagged[b] = b < usable && excess[b] > if (flagged[b]) limit - 1.5 else limit
        }
        val found = mutableListOf<BalanceExcess>()
        var b = 0
        while (b < bands) {
            if (!flagged[b]) { b++; continue }
            val from = b
            while (b + 1 < bands && flagged[b + 1]) b++
            val top = (from..b).maxBy { excess[it] }
            val octaves = log2(edges[b + 1] / edges[from])
            val q = sqrt(2.0.pow(octaves)) / (2.0.pow(octaves) - 1)
            found += BalanceExcess(
                from, b, centers[top], excess[top], (round((excess[top] - KEPT_DB) * 2) / 2).coerceIn(1.0, MAX_CUT_DB), (round(q * 10) / 10).coerceIn(0.5, 6.0),
            )
            b++
        }
        return found.sortedByDescending { it.excessDb }.take(MAX_FOUND)
    }

    companion object {
        /** Octavas y nivel aproximado de una grabación equilibrada, en dB respecto a 125 Hz. */
        private val CURVE = listOf(31.25 to -8.0, 62.5 to -1.0, 125.0 to 0.0, 250.0 to -2.0, 500.0 to -4.0, 1000.0 to -6.0, 2000.0 to -8.0, 4000.0 to -10.5, 8000.0 to -14.5, 16_000.0 to -22.0)

        internal fun typicalDb(hz: Double): Double {
            val x = log2(hz / CURVE[0].first).coerceIn(0.0, CURVE.size - 1.0)
            val i = x.toInt().coerceAtMost(CURVE.size - 2)
            return CURVE[i].second + (CURVE[i + 1].second - CURVE[i].second) * (x - i)
        }

        /** Índice de la banda más próxima en escala musical. */
        fun nearest(hz: Double, among: List<Double>) = among.indices.minBy { abs(log2(among[it] / hz)) }

        private const val SILENCE = 1e-7
        private const val MEMORY_S = 10.0
        private const val MINIMUM_S = 6.0
        private const val LIMIT_DB = 6.0
        private const val EDGE_DB = 8.0
        /** Parte del exceso que se respeta: corregirlo todo aplanaría la mezcla. */
        private const val KEPT_DB = 3.0
        private const val MAX_CUT_DB = 6.0
        private const val MAX_FOUND = 3
    }
}
