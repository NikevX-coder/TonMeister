package com.tonmeister.ui.common

import com.tonmeister.domain.model.AudioFormatInfo
import java.util.Locale
import kotlin.math.abs

fun formatDuration(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

fun formatRate(hz: Int): String {
    val k = hz / 1000.0
    return (if (hz % 1000 == 0) "%.0f kHz" else if (hz % 100 == 0) "%.1f kHz" else "%.3f kHz").format(Locale.ROOT, k)
}

fun formatHz(hz: Double): String = when {
    hz < 100 && hz % 1 != 0.0 -> "%.0f Hz".format(Locale.ROOT, hz)
    hz < 1000 -> "%.0f Hz".format(Locale.ROOT, hz)
    hz < 10_000 -> "%.2f kHz".format(Locale.ROOT, hz / 1000).replace(Regex("\\.?0+ kHz"), " kHz")
    else -> "%.1f kHz".format(Locale.ROOT, hz / 1000).replace(".0 kHz", " kHz")
}

/** Con signo explícito y sin "-0.0". */
fun formatDb(db: Double): String = when {
    db == Double.NEGATIVE_INFINITY -> "−∞ dB"
    abs(db) < 0.05 -> "0.0 dB"
    else -> (if (db > 0) "+" else "−") + "%.1f dB".format(Locale.ROOT, abs(db))
}

fun codecName(mime: String?): String? = when (mime?.removePrefix("audio/")) {
    null, "" -> null
    "mpeg" -> "MP3"
    "mpeg-L2" -> "MP2"
    "flac" -> "FLAC"
    "mp4a-latm" -> "AAC"
    "alac" -> "ALAC"
    "vorbis" -> "Vorbis"
    "opus" -> "Opus"
    "raw" -> "PCM"
    else -> mime.removePrefix("audio/").uppercase(Locale.ROOT)
}

/** La profundidad de bits solo describe códecs sin pérdida; en MP3 o AAC no existe. */
fun AudioFormatInfo.describe(): String = listOfNotNull(
    codecName(codec),
    bitDepth?.takeIf { codecName(codec) in setOf("FLAC", "ALAC", "PCM") }?.let { "$it bit" },
    sampleRate?.let(::formatRate),
    bitrate?.let { "${it / 1000} kbps" },
    when (channels) { null -> null; 1 -> "Mono"; 2 -> "Estéreo"; else -> "$channels ch" },
).joinToString("  ·  ")
