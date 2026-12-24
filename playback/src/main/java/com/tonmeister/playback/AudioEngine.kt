package com.tonmeister.playback

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Format
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.tonmeister.domain.audio.AudioEngineMonitor
import com.tonmeister.domain.audio.AudioProfileRepository
import com.tonmeister.domain.audio.AudioSettings
import com.tonmeister.domain.audio.DspMeters
import com.tonmeister.domain.audio.OutputDevice
import com.tonmeister.domain.audio.OutputDiagnostics
import com.tonmeister.domain.audio.PcmFormat
import com.tonmeister.domain.player.BandExcess
import com.tonmeister.domain.player.SpectrumFrame
import com.tonmeister.domain.player.SpectrumMonitor
import com.tonmeister.dsp.BalanceGuide
import com.tonmeister.dsp.SpectrumAnalyzer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.log10
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Une los ajustes guardados con el procesador de audio y publica medidores y diagnóstico. */
@Singleton
class AudioEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profiles: AudioProfileRepository,
) : AudioEngineMonitor, SpectrumMonitor {
    val processor = DspAudioProcessor(AudioSettings())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val _diagnostics = MutableStateFlow(OutputDiagnostics())
    override val diagnostics = _diagnostics.asStateFlow()

    override val meters = flow {
        while (true) {
            val p = processor
            emit(
                DspMeters(
                    inputPeakDb = db(p.inputPeak), outputPeakDb = db(p.outputPeak),
                    limiterDb = db(p.limiterGain), compressorDb = p.compressorDb,
                    clippedSamples = p.clipped, cpuLoad = p.cpuLoad,
                ),
            )
            p.requestMeterReset()
            delay(80)
        }
    }

    override fun frames(sensitivity: () -> Float) = flow {
        val tap = processor.tap
        val analyzer = SpectrumAnalyzer()
        val samples = FloatArray(SpectrumAnalyzer.SIZE)
        tap.enable()
        try {
            var last = System.nanoTime()
            var guided = last
            var excesses: List<BandExcess>? = null
            emit(SpectrumFrame(analyzer.levels.copyOf()))
            while (true) {
                val sounding = tap.read(samples)
                val now = System.nanoTime()
                // En pausa, con las barras ya vacías, basta con mirar de vez en cuando si vuelve a sonar.
                if (!sounding && analyzer.isSilent) delay(IDLE_MS) else {
                    analyzer.update(samples.takeIf { sounding }, tap.sampleRate, sensitivity(), (now - last) * 1e-9)
                    // Es un promedio: basta con revisarlo dos veces por segundo.
                    if (now - guided > GUIDE_NS) {
                        guided = now
                        excesses = analyzer.guide.result(tap.sampleRate)?.map {
                            BandExcess(it.from..it.to, it.frequency, it.excessDb, it.cutDb, it.q, BalanceGuide.nearest(it.frequency, AudioSettings.GRAPHIC_FREQUENCIES))
                        }
                    }
                    emit(SpectrumFrame(analyzer.levels.copyOf(), excesses))
                    delay(FRAME_MS)
                }
                last = now
            }
        } finally {
            tap.disable()
        }
    }.flowOn(Dispatchers.Default)

    private companion object {
        const val FRAME_MS = 25L
        const val IDLE_MS = 200L
        const val GUIDE_NS = 500_000_000L
    }

    private fun db(linear: Double) = if (linear <= 1e-7) Double.NEGATIVE_INFINITY else 20 * log10(linear)

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch { profiles.settings.collect(processor::update) }
        audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = refreshDevice()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = refreshDevice()
        }, Handler(Looper.getMainLooper()))
    }

    fun renderersFactory(): DefaultRenderersFactory = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
            DspAudioSink(
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                    .build(),
                processor,
            )
    }.setEnableAudioFloatOutput(true)

    val analytics = object : AnalyticsListener {
        override fun onAudioInputFormatChanged(e: AnalyticsListener.EventTime, format: Format, reuse: DecoderReuseEvaluation?) {
            _diagnostics.update { it.copy(source = PcmFormat(format.sampleRate, format.sampleMimeType.orEmpty().removePrefix("audio/"), format.channelCount)) }
        }

        override fun onAudioDecoderInitialized(e: AnalyticsListener.EventTime, name: String, atMs: Long, durationMs: Long) {
            _diagnostics.update { it.copy(decoder = name) }
        }

        override fun onAudioTrackInitialized(e: AnalyticsListener.EventTime, config: AudioSink.AudioTrackConfig) {
            _diagnostics.update {
                it.copy(
                    track = PcmFormat(config.sampleRate, encodingName(config.encoding), Integer.bitCount(config.channelConfig)),
                    offload = config.offload, bufferBytes = config.bufferSize, underruns = 0,
                )
            }
            refreshDevice()
        }

        override fun onAudioUnderrun(e: AnalyticsListener.EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedMs: Long) {
            _diagnostics.update { it.copy(underruns = it.underruns + 1) }
        }
    }

    private fun refreshDevice() {
        val attributes = android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build()
        val device = audio.getAudioDevicesForAttributes(attributes).firstOrNull()
        _diagnostics.update {
            it.copy(device = device?.toDomain(), mixerSampleRate = audio.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull())
        }
    }

    private fun AudioDeviceInfo.toDomain() = OutputDevice(
        name = productName?.toString().orEmpty(),
        kind = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> OutputDevice.Kind.SPEAKER
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG -> OutputDevice.Kind.WIRED
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST -> OutputDevice.Kind.BLUETOOTH
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> OutputDevice.Kind.USB
            AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> OutputDevice.Kind.HDMI
            else -> OutputDevice.Kind.OTHER
        },
        sampleRates = sampleRates.sorted(),
        encodings = encodings.map(::encodingName).distinct(),
        bitPerfectRates = audio.getSupportedMixerAttributes(this)
            .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            .map { it.format.sampleRate }.distinct().sorted(),
    )

    private fun encodingName(encoding: Int) = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> "PCM 8 bit"
        AudioFormat.ENCODING_PCM_16BIT -> "PCM 16 bit"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24 bit"
        AudioFormat.ENCODING_PCM_32BIT -> "PCM 32 bit"
        AudioFormat.ENCODING_PCM_FLOAT -> "PCM 32 bit float"
        else -> "0x" + encoding.toString(16)
    }
}
