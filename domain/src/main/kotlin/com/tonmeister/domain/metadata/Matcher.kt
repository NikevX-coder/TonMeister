package com.tonmeister.domain.metadata

import com.tonmeister.domain.library.TextNormalizer
import kotlin.math.abs

/**
 * Puntúa candidatos entre 0 y 1 comparando título, artista, álbum, duración y versión.
 * El título por sí solo nunca basta: sin artista ni duración coincidentes no se alcanza [CONFIDENT].
 */
object Matcher {
    const val CONFIDENT = 0.88
    const val PLAUSIBLE = 0.55
    /** Distancia mínima con el segundo candidato para no pedir al usuario que elija. */
    const val MARGIN = 0.05

    /** Palabras que distinguen una grabación de otra con el mismo título. */
    private val versionWords = setOf(
        "live", "remix", "mix", "acoustic", "demo", "instrumental", "karaoke", "cover", "edit", "extended", "unplugged",
        "vivo", "directo", "acustico", "acustica",
    )
    /** Indican edición, no otra interpretación. */
    private val editionWords = setOf("remaster", "remastered", "remasterizado", "remasterizada", "deluxe", "mono", "stereo", "version", "bonus", "anniversary", "edition")
    private val featuring = Regex("\\s*[(\\[]?\\b(feat|ft|featuring)\\b\\.?\\s.*$", RegexOption.IGNORE_CASE)
    private val bracket = Regex("[(\\[]([^)\\]]*)[)\\]]")
    private val dashSuffix = Regex("\\s[-–—]\\s(.+)$")
    private val year = Regex("^(19|20)\\d{2}$")

    data class Title(val base: String, val versions: Set<String>)

    fun parseTitle(raw: String): Title {
        val versions = hashSetOf<String>()
        fun isQualifier(text: String): Boolean {
            val words = TextNormalizer.key(text).split(' ')
            val found = words.filter { it in versionWords }
            versions += found.map { canonical(it) }
            return found.isNotEmpty() || words.any { it in editionWords }
        }
        val noFeat = featuring.replace(raw, "")
        var text = bracket.replace(noFeat) { if (isQualifier(it.groupValues[1])) " " else it.value }
        dashSuffix.find(text)?.let { if (isQualifier(it.groupValues[1])) text = text.removeRange(it.range) }
        return Title(TextNormalizer.key(text).ifEmpty { TextNormalizer.key(raw) }, versions)
    }

    private fun canonical(word: String) = when (word) {
        "vivo", "directo" -> "live"
        "acustico", "acustica", "unplugged" -> "acoustic"
        "mix" -> "remix"
        else -> word
    }

    fun score(query: TrackQuery, c: MetadataCandidate): Double =
        score(query, c.title, c.artist, c.album, c.durationMs, c.disambiguation)

    fun score(query: TrackQuery, title: String, artist: String?, album: String?, durationMs: Long?, disambiguation: String? = null): Double {
        val a = parseTitle(query.title)
        val b = parseTitle(title)
        val versionsB = b.versions + parseTitle("x (${disambiguation.orEmpty()})").versions
        val titleScore = similarity(a.base, b.base)
        if (titleScore < 0.5) return titleScore * 0.5

        val artistScore = when {
            query.artist == null || artist == null -> 0.4
            else -> artistSimilarity(query.artist, artist)
        }
        val durationScore = durationScore(query.durationMs, durationMs)
        var total = 0.40 * titleScore + 0.35 * artistScore + 0.25 * durationScore
        if (query.album != null && album != null) {
            // El álbum confirma, pero una recopilación con la misma grabación no la descarta.
            total += 0.05 * (similarity(parseTitle(query.album).base, parseTitle(album).base) - 0.5)
        }
        if (a.versions != versionsB) total -= 0.15
        if (artistScore < 0.4) total = minOf(total, PLAUSIBLE - 0.01)
        return total.coerceIn(0.0, 1.0)
    }

    private fun durationScore(a: Long, b: Long?): Double {
        if (a <= 0 || b == null || b <= 0) return 0.4
        val seconds = abs(a - b) / 1000.0
        return when {
            seconds <= 2 -> 1.0
            seconds >= 15 -> 0.0
            else -> 1 - (seconds - 2) / 13
        }
    }

    private fun artistSimilarity(a: String, b: String): Double {
        val x = TextNormalizer.key(featuring.replace(a, "")).removePrefix("the ")
        val y = TextNormalizer.key(featuring.replace(b, "")).removePrefix("the ")
        // "Simon & Garfunkel" frente a "Garfunkel": contenido por palabras completas, coincidencia parcial.
        val contained = " $x ".contains(" $y ") || " $y ".contains(" $x ")
        return maxOf(similarity(x, y), if (contained) 0.8 else 0.0)
    }

    /** Similitud de Levenshtein normalizada, 0..1. */
    fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
            }
            val t = previous
            previous = current
            current = t
        }
        return 1 - previous[b.length].toDouble() / maxOf(a.length, b.length)
    }

    fun rank(query: TrackQuery, candidates: List<MetadataCandidate>): List<ScoredCandidate> =
        candidates.map { ScoredCandidate(it, score(query, it)) }.filter { it.score >= PLAUSIBLE }.sortedByDescending { it.score }

    fun isConfident(ranked: List<Double>): Boolean =
        ranked.isNotEmpty() && ranked[0] >= CONFIDENT && (ranked.size == 1 || ranked[0] - ranked[1] >= MARGIN)
}
