package com.tonmeister.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Copia del audio para dibujar el espectro. El hilo de audio solo escribe y nunca espera: sin observadores,
 * el coste es una comparación. Lee la señal, no la cambia ni la retrasa.
 *
 * Lo procesado se adelanta a lo que se oye tanto como dure el búfer de salida; por eso cada muestra conserva su
 * instante y [read] devuelve las que están sonando.
 */
class SpectrumTap(private val nanoTime: () -> Long = System::nanoTime) {
    private var users = 0
    @Volatile private var ring: FloatArray? = null
    @Volatile private var written = 0L
    @Volatile private var endUs = 0L
    @Volatile private var heardUs = Long.MIN_VALUE
    @Volatile private var heardAt = 0L
    /** Tras reducir: 192 kHz se analiza a 48 kHz, así la memoria no crece con la calidad. */
    @Volatile var sampleRate = 0; private set
    private var sourceRate = 0
    private var step = 1
    private var sum = 0.0
    private var summed = 0

    @Synchronized fun enable() { if (users++ == 0) { written = 0; ring = FloatArray(CAPACITY) } }
    @Synchronized fun disable() { if (--users == 0) ring = null }

    /** Instante de la primera muestra del siguiente [write]. */
    fun begin(timeUs: Long) { if (ring != null) endUs = timeUs }

    fun write(samples: DoubleArray, fromFrame: Int, toFrame: Int, channels: Int, rate: Int) {
        val out = ring ?: return
        if (rate != sourceRate) {
            sourceRate = rate
            step = (rate + MAX_RATE - 1) / MAX_RATE
            sampleRate = rate / step
            written = 0
            sum = 0.0
            summed = 0
        }
        var w = written
        var i = fromFrame * channels
        for (frame in fromFrame until toFrame) {
            var mono = 0.0
            for (c in 0 until channels) mono += samples[i++]
            sum += mono / channels
            if (++summed == step) {
                out[(w++ and MASK).toInt()] = (sum / step).toFloat()
                sum = 0.0
                summed = 0
            }
        }
        endUs += (toFrame - fromFrame) * 1_000_000L / rate
        written = w
    }

    /** Posición que está sonando, en la misma escala que [begin]. */
    fun heard(positionUs: Long) {
        if (ring == null || positionUs == heardUs) return
        heardUs = positionUs
        heardAt = nanoTime()
    }

    fun reset() {
        written = 0
        heardUs = Long.MIN_VALUE
    }

    /** Las últimas muestras oídas. Falso si no suena nada o todavía no hay suficientes. */
    fun read(out: FloatArray): Boolean {
        val from = ring ?: return false
        val elapsedUs = (nanoTime() - heardAt) / 1000
        if (heardUs == Long.MIN_VALUE || elapsedUs > STALE_US) return false
        val total = written
        val ahead = ((endUs - heardUs - elapsedUs) * sampleRate / 1_000_000).coerceAtLeast(0)
        val start = total - ahead - out.size
        // Lo más antiguo puede estar sobrescribiéndose: se deja un margen.
        if (start < 0 || total - start > CAPACITY - MARGIN) return false
        for (i in out.indices) out[i] = from[((start + i) and MASK).toInt()]
        return true
    }

    private companion object {
        const val CAPACITY = 1 shl 17
        const val MASK = CAPACITY - 1L
        const val MARGIN = 1 shl 14
        const val MAX_RATE = 48_000
        const val STALE_US = 250_000L
    }
}

/** FFT con ventana de Hann agrupada en bandas logarítmicas y suavizada en el tiempo. No reserva memoria al analizar. */
class SpectrumAnalyzer(val bands: Int = 32) {
    private val re = FloatArray(SIZE)
    private val im = FloatArray(SIZE)
    private val window = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / SIZE)).toFloat() }
    private val cosine = FloatArray(SIZE / 2) { cos(2 * PI * it / SIZE).toFloat() }
    private val sine = FloatArray(SIZE / 2) { -sin(2 * PI * it / SIZE).toFloat() }
    private val reversed = IntArray(SIZE) { Integer.reverse(it) ushr (32 - Integer.numberOfTrailingZeros(SIZE)) }
    private val edges = DoubleArray(bands + 1) { LOW * (HIGH / LOW).pow(it.toDouble() / bands) }

    val levels = FloatArray(bands)
    private val power = DoubleArray(bands)
    /** Avisa de los excesos sostenidos. No depende de la sensibilidad, que solo cambia el dibujo. */
    val guide = BalanceGuide(edges)
    val isSilent get() = levels.all { it == 0f }

    /** [samples] de tamaño [SIZE]; null deja caer las barras. [sensitivity] de 0 a 1. */
    fun update(samples: FloatArray?, sampleRate: Int, sensitivity: Float, dtSeconds: Double) {
        if (samples != null) {
            transform(samples)
            for (b in 0 until bands) power[b] = energy(b, sampleRate)
            guide.add(power, dtSeconds.coerceAtMost(0.1))
        }
        val fall = exp(-dtSeconds / RELEASE_S).toFloat()
        val rise = 1 - exp(-dtSeconds / ATTACK_S).toFloat()
        for (b in 0 until bands) {
            val target = if (samples == null) 0f else level(b, sampleRate, sensitivity)
            val old = levels[b]
            val new = if (target > old) old + (target - old) * rise else max(target, old * fall)
            levels[b] = if (new < 0.002f) 0f else new
        }
    }

    private fun level(band: Int, sampleRate: Int, sensitivity: Float): Float {
        val hz = sampleRate.toDouble() / SIZE
        if (edges[band] >= sampleRate / 2) return 0f
        val center = kotlin.math.sqrt(edges[band] * edges[band + 1])
        // En graves una banda es más estrecha que la resolución: se interpola entre los dos puntos vecinos.
        val x = center / hz
        val k = x.toInt().coerceIn(1, SIZE / 2 - 2)
        var peak = magnitude(k) + (magnitude(k + 1) - magnitude(k)) * (x - k).coerceIn(0.0, 1.0)
        for (i in (edges[band] / hz).toInt() + 1..(edges[band + 1] / hz).toInt().coerceAtMost(SIZE / 2 - 1)) peak = max(peak, magnitude(i))
        val db = 20 * log10(peak + 1e-9)
        // La música pierde energía hacia los agudos: la pendiente reparte las barras de forma parecida al oído.
        val shown = db + TILT_DB * log2(center / 1000) + (sensitivity.coerceIn(0f, 1f) - 0.5) * 2 * SENSITIVITY_DB
        return ((shown + RANGE_DB) / RANGE_DB).coerceIn(0.0, 1.0).toFloat()
    }

    /** Energía de la banda: densidad media por su ancho, comparable entre bandas aunque en graves quepan en un solo punto. */
    private fun energy(band: Int, sampleRate: Int): Double {
        val hz = sampleRate.toDouble() / SIZE
        if (edges[band + 1] >= sampleRate / 2) return 0.0
        val first = (edges[band] / hz).toInt() + 1
        val last = (edges[band + 1] / hz).toInt()
        val density = if (last > first) (first..last).sumOf { square(it) } / (last - first + 1) else {
            val x = kotlin.math.sqrt(edges[band] * edges[band + 1]) / hz
            val k = x.toInt().coerceAtLeast(1)
            square(k) + (square(k + 1) - square(k)) * (x - k).coerceIn(0.0, 1.0)
        }
        return density * (edges[band + 1] - edges[band]) / hz
    }

    private fun square(k: Int) = magnitude(k).let { it * it }

    /** Amplitud: 1 para un seno a plena escala. */
    private fun magnitude(k: Int) = kotlin.math.hypot(re[k], im[k]) * 4.0 / SIZE

    private fun transform(samples: FloatArray) {
        for (i in 0 until SIZE) {
            re[reversed[i]] = samples[i] * window[i]
            im[i] = 0f
        }
        var half = 1
        while (half < SIZE) {
            val stride = SIZE / (2 * half)
            var start = 0
            while (start < SIZE) {
                for (j in 0 until half) {
                    val c = cosine[j * stride]
                    val s = sine[j * stride]
                    val a = start + j
                    val b = a + half
                    val x = re[b] * c - im[b] * s
                    val y = re[b] * s + im[b] * c
                    re[b] = re[a] - x
                    im[b] = im[a] - y
                    re[a] += x
                    im[a] += y
                }
                start += 2 * half
            }
            half *= 2
        }
    }

    companion object {
        const val SIZE = 2048
        private const val LOW = 40.0
        private const val HIGH = 16_000.0
        private const val RANGE_DB = 60.0
        private const val TILT_DB = 3.0
        private const val SENSITIVITY_DB = 18.0
        private const val ATTACK_S = 0.03
        private const val RELEASE_S = 0.22
    }
}
