package com.tonmeister.dsp

import kotlin.math.abs

/**
 * Cadena en coma flotante de 64 bits:
 * preamplificación → 21 secciones biquad → anchura estéreo → compresor → limitador con anticipación.
 *
 * [process] no reserva memoria. [submit] puede llamarse desde cualquier hilo; el cambio se aplica en el
 * siguiente bloque interpolando los coeficientes. El conjunto de coeficientes estables de segundo orden es
 * convexo, así que todos los puntos intermedios también son estables.
 *
 * Un filtro no se interpola hacia la identidad (1,0,0,0,0): cerca de 0 Hz casi todo el cambio ocurriría en el
 * primer paso y se oiría un chasquido. Se enciende y apaga con los polos fijos y numerador = denominador, que
 * también es ganancia unidad, y solo se retira cuando su residuo se ha extinguido.
 */
class DspEngine(val sampleRate: Int, val channels: Int, initial: FilterPlan) {
    @Volatile private var pending: FilterPlan? = null
    private var plan = initial

    private val sectionCount = FilterPlan.SECTIONS
    private val current = DoubleArray(sectionCount * 5)
    private val step = DoubleArray(sectionCount * 5)
    private val target = DoubleArray(sectionCount * 5)
    /** Forma directa I: x1, x2, y1, y2 por canal. Al guardar señal, y no sumas parciales, tolera coeficientes variables. */
    private val state = DoubleArray(sectionCount * channels * 4)
    private val draining = BooleanArray(sectionCount)
    private var drainingCount = 0
    private val sectionActive = BooleanArray(sectionCount)
    private var gain = initial.gain
    private var gainStep = 0.0
    private var width = initial.width
    private var widthStep = 0.0
    private var rampLeft = 0
    private var chunkPos = 0
    private val rampFrames = (sampleRate * RAMP_MS / 1000).coerceAtLeast(CHUNK)

    private val compressor = Compressor(sampleRate)
    private val limiter = Limiter(sampleRate)

    /** Retardo constante, también en modo transparente, para que cambiar de modo no produzca un salto. */
    val latencyFrames: Int = limiter.lookahead - 1
    private val delay = DoubleArray(latencyFrames.coerceAtLeast(1) * channels)
    private var delayPos = 0

    // Medidores acumulados hasta que se leen. Los escribe solo el hilo de audio.
    var inputPeak = 0.0; private set
    var outputPeak = 0.0; private set
    var limiterGain = 1.0; private set
    var compressorDb = 0.0; private set
    var clipped = 0L; private set

    /** Verdadero si la salida reproduce la entrada bit a bit, solo retrasada. */
    val isTransparent: Boolean
        get() = plan.transparent && rampLeft == 0 && drainingCount == 0 && !compressor.active && limiterIdle

    private var limiterIdle = true

    init {
        require(channels in 1..8)
        writeTargets(initial, current)
        for (i in 0 until sectionCount) sectionActive[i] = !initial.sections[i].isIdentity
        compressor.configure(initial.compressor)
        compressor.reset()
    }

    fun submit(plan: FilterPlan) {
        require(plan.sampleRate == sampleRate)
        pending = plan
    }

    fun reset() {
        pending?.let { plan = it; pending = null }
        writeTargets(plan, current)
        for (i in 0 until sectionCount) sectionActive[i] = !plan.sections[i].isIdentity
        gain = plan.gain
        width = plan.width
        rampLeft = 0
        draining.fill(false)
        drainingCount = 0
        state.fill(0.0)
        delay.fill(0.0)
        delayPos = 0
        chunkPos = 0
        compressor.configure(plan.compressor)
        compressor.reset()
        limiter.reset()
        limiterIdle = true
        clipped = 0
        resetMeters()
    }

    fun resetMeters() {
        inputPeak = 0.0
        outputPeak = 0.0
        limiterGain = 1.0
        compressorDb = 0.0
    }

    private fun writeTargets(p: FilterPlan, out: DoubleArray) {
        for (i in 0 until sectionCount) {
            val c = p.sections[i]
            val o = i * 5
            out[o] = c.b0; out[o + 1] = c.b1; out[o + 2] = c.b2; out[o + 3] = c.a1; out[o + 4] = c.a2
        }
    }

    private fun startRamp(next: FilterPlan) {
        plan = next
        rampLeft = rampFrames / CHUNK
        drainingCount = 0
        for (i in 0 until sectionCount) {
            val c = next.sections[i]
            val o = i * 5
            draining[i] = false
            if (c.isIdentity) {
                if (!sectionActive[i]) continue
                // Apagado: conserva los polos actuales y lleva el numerador hasta igualarlos.
                target[o] = 1.0; target[o + 1] = current[o + 3]; target[o + 2] = current[o + 4]
                target[o + 3] = current[o + 3]; target[o + 4] = current[o + 4]
                draining[i] = true
                drainingCount++
            } else {
                target[o] = c.b0; target[o + 1] = c.b1; target[o + 2] = c.b2; target[o + 3] = c.a1; target[o + 4] = c.a2
                if (!sectionActive[i]) {
                    // Encendido: parte de ganancia unidad con los polos definitivos.
                    current[o] = 1.0; current[o + 1] = c.a1; current[o + 2] = c.a2; current[o + 3] = c.a1; current[o + 4] = c.a2
                    sectionActive[i] = true
                }
            }
            for (k in o until o + 5) step[k] = (target[k] - current[k]) / rampLeft
        }
        gainStep = (next.gain - gain) / rampLeft
        widthStep = (next.width - width) / rampLeft
        compressor.configure(next.compressor)
    }

    private fun advanceRamp() {
        rampLeft--
        for (i in 0 until sectionCount) {
            if (!sectionActive[i]) continue
            for (k in i * 5 until i * 5 + 5) current[k] = if (rampLeft == 0) target[k] else current[k] + step[k]
        }
        gain = if (rampLeft == 0) plan.gain else gain + gainStep
        width = if (rampLeft == 0) plan.width else width + widthStep
    }

    /** Retira los filtros apagados cuya salida ya coincide con su entrada. */
    private fun finishDraining() {
        for (i in 0 until sectionCount) {
            if (!draining[i]) continue
            var residue = 0.0
            for (z in i * channels * 4 until (i + 1) * channels * 4 step 4) {
                residue = maxOf(residue, abs(state[z] - state[z + 2]), abs(state[z + 1] - state[z + 3]))
            }
            if (residue > RESIDUE) continue
            draining[i] = false
            drainingCount--
            sectionActive[i] = false
        }
    }

    /** Procesa [frames] cuadros intercalados de [buffer] en su sitio. */
    fun process(buffer: DoubleArray, frames: Int) {
        pending?.let { pending = null; startRamp(it) }
        var start = 0
        while (start < frames) {
            if (chunkPos == 0 && rampLeft > 0) advanceRamp()
            val n = minOf(CHUNK - chunkPos, frames - start)
            chunk(buffer, start * channels, n)
            if (drainingCount > 0 && rampLeft == 0) finishDraining()
            chunkPos = (chunkPos + n) % CHUNK
            start += n
        }
    }

    private fun chunk(x: DoubleArray, offset: Int, frames: Int) {
        val end = offset + frames * channels
        var peak = inputPeak
        for (i in offset until end) {
            // Un decodificador defectuoso puede entregar NaN y dejar los filtros mudos para siempre.
            if (!x[i].isFinite()) x[i] = 0.0
            val a = abs(x[i])
            if (a > peak) peak = a
        }
        inputPeak = peak

        if (gain != 1.0) for (i in offset until end) x[i] *= gain
        for (s in 0 until sectionCount) if (sectionActive[s]) biquad(x, offset, end, s) else remember(x, end, s, frames)
        if (channels == 2 && width != 1.0) {
            var i = offset
            while (i < end) {
                val mid = (x[i] + x[i + 1]) * 0.5
                val side = (x[i] - x[i + 1]) * 0.5 * width
                x[i] = mid + side
                x[i + 1] = mid - side
                i += 2
            }
        }
        dynamics(x, offset, end)
    }

    private fun biquad(x: DoubleArray, offset: Int, end: Int, section: Int) {
        val o = section * 5
        val b0 = current[o]; val b1 = current[o + 1]; val b2 = current[o + 2]
        val a1 = current[o + 3]; val a2 = current[o + 4]
        for (ch in 0 until channels) {
            val z = (section * channels + ch) * 4
            var x1 = state[z]; var x2 = state[z + 1]
            var y1 = state[z + 2]; var y2 = state[z + 3]
            var i = offset + ch
            while (i < end) {
                val input = x[i]
                val out = b0 * input + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1; x1 = input
                y2 = y1; y1 = out
                x[i] = out
                i += channels
            }
            state[z] = x1; state[z + 1] = x2
            // Corta los valores subnormales, muy lentos en algunos procesadores.
            state[z + 2] = if (abs(y1) < 1e-25) 0.0 else y1
            state[z + 3] = if (abs(y2) < 1e-25) 0.0 else y2
        }
    }

    /** Una sección inactiva guarda las últimas muestras, para encenderse sin transitorio. */
    private fun remember(x: DoubleArray, end: Int, section: Int, frames: Int) {
        for (ch in 0 until channels) {
            val z = (section * channels + ch) * 4
            val last = x[end - channels + ch]
            val previous = if (frames > 1) x[end - 2 * channels + ch] else state[z]
            state[z] = last; state[z + 1] = previous
            state[z + 2] = last; state[z + 3] = previous
        }
    }

    private fun dynamics(x: DoubleArray, offset: Int, end: Int) {
        val limit = plan.limiter
        // En modo transparente no se recorta: una fuente en coma flotante puede superar 1,0 legítimamente.
        val clip = !plan.transparent
        var idle = true
        var i = offset
        while (i < end) {
            var peak = 0.0
            for (c in 0 until channels) {
                val a = abs(x[i + c])
                if (a > peak) peak = a
            }
            if (compressor.active) {
                val g = compressor.gain(peak)
                if (g != 1.0) for (c in 0 until channels) x[i + c] *= g
                peak *= g
                if (compressor.reductionDb < compressorDb) compressorDb = compressor.reductionDb
            }
            val g = limiter.gain(peak, limit)
            if (g < limiterGain) limiterGain = g
            if (g != 1.0) idle = false
            for (c in 0 until channels) {
                val d = delayPos + c
                var out = delay[d]
                delay[d] = x[i + c]
                if (g != 1.0) out *= g
                if (clip) {
                    if (out > 1.0) { out = 1.0; clipped++ } else if (out < -1.0) { out = -1.0; clipped++ }
                }
                x[i + c] = out
                val a = abs(out)
                if (a > outputPeak) outputPeak = a
            }
            delayPos += channels
            if (delayPos >= delay.size) delayPos = 0
            i += channels
        }
        limiterIdle = idle
    }

    companion object {
        /** Los coeficientes se actualizan cada 32 cuadros mientras dura una transición. */
        const val CHUNK = 32
        const val RAMP_MS = 50
        /** −160 dBFS: por debajo de la resolución de 24 bits. */
        private const val RESIDUE = 1e-8
    }
}
