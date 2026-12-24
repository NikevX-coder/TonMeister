package com.tonmeister.playback

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/**
 * Aplica [dsp] antes de entregar el PCM a [sink].
 *
 * No se usa DefaultAudioSink.Builder.setAudioProcessors: Media3 omite esos procesadores cuando la salida es de
 * coma flotante, es decir, justo con FLAC y con el audio de 24 bits.
 */
class DspAudioSink(sink: AudioSink, private val dsp: DspAudioProcessor) : ForwardingAudioSink(sink) {
    private var pending: AudioSinkConfig? = null
    private var sampleRate = 0
    /** Hay audio de la configuración actual dentro del DSP. */
    private var started = false
    private var ended = false
    private var output: ByteBuffer? = null
    private var outputTimeUs = 0L
    private var nextTimeUs = 0L

    override fun configure(audioSinkConfig: AudioSinkConfig) {
        // Con una pista anterior en curso, primero debe salir su cola: se aplica al llegar el siguiente bloque.
        if (started) pending = audioSinkConfig else apply(audioSinkConfig)
    }

    private fun apply(config: AudioSinkConfig) {
        pending = null
        val format = config.format
        val output = if (format.sampleMimeType == MimeTypes.AUDIO_RAW) {
            dsp.configure(AudioProcessor.AudioFormat(format.sampleRate, format.channelCount, format.pcmEncoding))
        } else {
            dsp.reset()
            AudioProcessor.AudioFormat.NOT_SET
        }
        super.configure(if (dsp.isActive) config.with(format.buildUpon().setPcmEncoding(output.encoding).build()) else config)
        sampleRate = format.sampleRate
        restart()
    }

    private fun AudioSinkConfig.with(format: Format): AudioSinkConfig {
        @Suppress("DEPRECATION")
        return AudioSinkConfig.Builder(format).setPreferredBufferSizeOverride(preferredBufferSizeOverride)
            .setOutputChannelMapping(outputChannelMapping).setTimeline(timeline).setMediaPeriodId(mediaPeriodId).build()
    }

    private fun restart() {
        dsp.flush(AudioProcessor.StreamMetadata.DEFAULT)
        output = null
        started = false
        ended = false
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        pending?.let {
            if (!drain()) return false
            try {
                apply(it)
            } catch (e: AudioSink.ConfigurationException) {
                throw AudioSink.InitializationException("Formato no admitido por la salida", 0, it.format, false, e)
            }
        }
        if (!dsp.isActive) return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (ended) restart()
        if (output == null) {
            if (!buffer.hasRemaining()) return true
            val frames = buffer.remaining() / dsp.inputBytesPerFrame
            // La primera muestra de salida corresponde a la primera de entrada; después se arrastra el retardo del limitador.
            outputTimeUs = if (started) presentationTimeUs - dsp.latencyUs else presentationTimeUs
            nextTimeUs = presentationTimeUs + frames * 1_000_000L / sampleRate
            dsp.tap.begin(outputTimeUs)
            dsp.queueInput(buffer)
            started = true
            output = dsp.output
        }
        return writeOutput()
    }

    /** La salida puede aceptar solo una parte: el mismo bloque se vuelve a ofrecer hasta agotarlo. */
    private fun writeOutput(): Boolean {
        val out = output ?: return true
        if (out.hasRemaining() && !super.handleBuffer(out, outputTimeUs, 1)) return false
        output = null
        return true
    }

    /** Entrega lo pendiente y la cola del limitador. Falso si la salida todavía no lo acepta todo. */
    private fun drain(): Boolean {
        if (!dsp.isActive || !started) return true
        if (!writeOutput()) return false
        if (!ended) {
            ended = true
            dsp.queueEndOfStream()
            outputTimeUs = nextTimeUs - dsp.latencyUs
            output = dsp.output
        }
        return writeOutput()
    }

    override fun playToEndOfStream() {
        if (drain()) super.playToEndOfStream()
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long = super.getCurrentPositionUs(sourceEnded).also {
        if (it != AudioSink.CURRENT_POSITION_NOT_SET) dsp.tap.heard(it)
    }

    override fun isEnded() = output == null && super.isEnded()

    override fun hasPendingData() = output?.hasRemaining() == true || super.hasPendingData()

    override fun flush() {
        pending?.let {
            started = false
            apply(it)
        }
        super.flush()
        dsp.tap.reset()
        restart()
    }

    override fun reset() {
        super.reset()
        pending = null
        dsp.reset()
        output = null
        started = false
        ended = false
    }
}
