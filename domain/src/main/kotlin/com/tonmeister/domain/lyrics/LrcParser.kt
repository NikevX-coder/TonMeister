package com.tonmeister.domain.lyrics

/** Formato LRC: varias marcas por línea, [offset:] y marcas por palabra (<mm:ss.xx>), que se descartan. */
object LrcParser {
    private val stamp = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val offsetTag = Regex("^\\[offset:\\s*([+-]?\\d+)\\s*]", RegexOption.IGNORE_CASE)
    private val wordStamp = Regex("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>")

    fun parse(text: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        var offset = 0L
        for (raw in text.lineSequence()) {
            val line = raw.trim().removePrefix("\uFEFF")
            offsetTag.find(line)?.let { offset = it.groupValues[1].toLongOrNull() ?: 0 }
            val times = mutableListOf<Long>()
            var end = 0
            while (true) {
                val m = stamp.matchAt(line, end) ?: break
                val (min, sec, fraction) = m.destructured
                times += min.toLong() * 60_000 + sec.toLong() * 1000 + fraction.padEnd(3, '0').toLong()
                end = m.range.last + 1
            }
            if (times.isEmpty()) continue
            val content = wordStamp.replace(line.substring(end), "").trim()
            times.mapTo(lines) { LyricLine(it, content) }
        }
        // En LRC un offset positivo adelanta la letra.
        return lines.map { it.copy(timeMs = (it.timeMs - offset).coerceAtLeast(0)) }.sortedBy { it.timeMs }
    }

    fun isLrc(text: String): Boolean = text.lineSequence().count { stamp.matchesAt(it.trim(), 0) } >= 2

    /** Línea activa en [positionMs], o -1 antes de la primera. */
    fun activeIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) low = mid + 1 else high = mid
        }
        return low - 1
    }
}
