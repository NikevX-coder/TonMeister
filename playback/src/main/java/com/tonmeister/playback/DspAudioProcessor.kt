package com.tonmeister.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import com.tonmeister.domain.audio.AudioSettings
import com.tonmeister.dsp.DspEngine
import com.tonmeister.dsp.FilterPlan
import com.tonmeister.dsp.SpectrumTap
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Inserta el motor DSP en la cadena de Media3, antes de la conversión final a la profundidad de salida.
 * Entrada de 16 bits → salida de 16 bits; entrada de 24/32 bits o flotante → salida flotante.
 */
class DspAudioProcessor(initial: AudioSettings) : BaseAudioProcessor() {
    @Volatile private var settings = initial
    @Volatile private var engine: DspEngine? = null
    /** Copia de solo lectura para el espectro. */
    val tap = SpectrumTap()
    private var scratch = DoubleArray(0)
    private var skipFrames = 0
    private var random = 0x2545F491

    // Lecturas para los medidores; escribe solo el hilo de audio.
    @Volatile var inputPeak = 0.0; private set
    @Volatile var outputPeak = 0.0; private set
    @Volatile var limiterGain = 1.0; private set
    @Volatile var compressorDb = 0.0; private set
    @Volatile var clipped = 0L; private set
    @Volatile var cpuLoad = 0.0; private set
    @Volatile private var meterReset = false

    val inputBytesPerFrame: Int get() = inputAudioFormat.bytesPerFrame
    val latencyUs: Long get() = engine?.let { it.latencyFrames * 1_000_000L / it.sampleRate } ?: 0

    fun requestMeterReset() { meterReset = true }

    /** El plan se calcula en el hilo que llama; el de audio solo recoge el resultado. */
    @Synchronized
    fun update(new: AudioSettings) {
        settings = new
        engine?.let { it.submit(FilterPlan.of(new, it.sampleRate)) }
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.channelCount !in 1..8) return AudioFormat.NOT_SET
        val output = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> C.ENCODING_PCM_16BIT
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> C.ENCODING_PCM_FLOAT
            // PCM de 8 bits y big-endian: se reproducen sin DSP, con la conversión propia de Media3.
            else -> return AudioFormat.NOT_SET
        }
        return AudioFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, output)
    }

    @Synchronized
    override fun onFlush(streamMetadata: StreamMetadata) {
        val format = inputAudioFormat
        if (format == AudioFormat.NOT_SET || !isActive) {
            engine = null
            return
        }
        val current = engine
        if (current == null || current.sampleRate != format.sampleRate || current.channels != format.channelCount) {
            engine = DspEngine(format.sampleRate, format.channelCount, FilterPlan.of(settings, format.sampleRate))
        } else {
            current.reset()
        }
        skipFrames = engine!!.latencyFrames
    }

    @Synchronized
    override fun onReset() {
        engine = null
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val frames = inputBuffer.remaining() / inputAudioFormat.bytesPerFrame
        val samples = frames * inputAudioFormat.channelCount
        if (scratch.size < samples) scratch = DoubleArray(samples)
        read(inputBuffer.order(ByteOrder.nativeOrder()), samples)
        processAndEmit(frames)
    }

    /** Vacía el retardo del limitador para que la pista conserve exactamente su número de muestras. */
    override fun onQueueEndOfStream() {
        val e = engine ?: return
        val frames = e.latencyFrames
        if (frames == 0 || hasPendingOutput()) return
        val samples = frames * e.channels
        if (scratch.size < samples) scratch = DoubleArray(samples)
        scratch.fill(0.0, 0, samples)
        processAndEmit(frames)
    }

    private fun processAndEmit(frames: Int) {
        val e = engine ?: return
        if (meterReset) {
            meterReset = false
            e.resetMeters()
        }
        val start = System.nanoTime()
        e.process(scratch, frames)
        val elapsed = System.nanoTime() - start
        inputPeak = e.inputPeak
        outputPeak = e.outputPeak
        limiterGain = e.limiterGain
        compressorDb = e.compressorDb
        clipped = e.clipped
        cpuLoad += 0.1 * (elapsed * 1e-9 * e.sampleRate / frames - cpuLoad)

        val skipped = minOf(skipFrames, frames)
        skipFrames -= skipped
        tap.write(scratch, skipped, frames, e.channels, e.sampleRate)
        write(skipped * e.channels, frames * e.channels, dither = !e.isTransparent)
    }

    private fun read(input: ByteBuffer, samples: Int) {
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> for (i in 0 until samples) scratch[i] = input.getShort() / 32_768.0
            C.ENCODING_PCM_24BIT -> for (i in 0 until samples) {
                val low = input.get().toInt() and 0xFF
                val mid = input.get().toInt() and 0xFF
                scratch[i] = ((input.get().toInt() shl 16) or (mid shl 8) or low) / 8_388_608.0
            }
            C.ENCODING_PCM_32BIT -> for (i in 0 until samples) scratch[i] = input.getInt() / 2_147_483_648.0
            else -> for (i in 0 until samples) scratch[i] = input.getFloat().toDouble()
        }
    }

    private fun write(from: Int, to: Int, dither: Boolean) {
        val pcm16 = outputAudioFormat.encoding == C.ENCODING_PCM_16BIT
        val out = replaceOutputBuffer((to - from) * if (pcm16) 2 else 4)
        if (!pcm16) {
            for (i in from until to) out.putFloat(scratch[i].toFloat())
        } else if (dither) {
            // Ruido triangular de ±1 LSB: decorrelaciona el error de volver a 16 bits.
            for (i in from until to) {
                val v = Math.rint(scratch[i] * 32_768.0 + noise() + noise())
                out.putShort(v.coerceIn(-32_768.0, 32_767.0).toInt().toShort())
            }
        } else {
            for (i in from until to) out.putShort(Math.rint(scratch[i] * 32_768.0).coerceIn(-32_768.0, 32_767.0).toInt().toShort())
        }
        out.flip()
    }

    /** Uniforme en [-0,5, 0,5); xorshift, sin reservas de memoria. */
    private fun noise(): Double {
        random = random xor (random shl 13)
        random = random xor (random ushr 17)
        random = random xor (random shl 5)
        return random * (1.0 / 4_294_967_296.0)
    }
}
