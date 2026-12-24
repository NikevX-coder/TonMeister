package com.tonmeister.domain.library

import com.tonmeister.domain.model.DuplicateGroup
import com.tonmeister.domain.model.DuplicateReason
import com.tonmeister.domain.model.Track
import kotlin.math.abs

/**
 * Señala candidatos; nunca borra ni oculta nada.
 * - SAME_FILE_CONTENT: igual tamaño, duración y formato.
 * - SAME_RECORDING: igual título y artista, con duración a menos de [TOLERANCE_MS].
 */
object DuplicateFinder {
    const val TOLERANCE_MS = 2_000L

    fun find(tracks: List<Track>): List<DuplicateGroup> {
        val exact = tracks.filter { it.sizeBytes > 0 && it.durationMs > 0 }
            .groupBy { Triple(it.sizeBytes, it.durationMs, it.format.codec) }
            .values.filter { it.size > 1 }
        val exactSets = exact.map { g -> g.mapTo(HashSet()) { it.id } }

        val recordings = tracks.filter { it.artist != null && it.durationMs > 0 }
            .groupBy { TextNormalizer.key(it.title) to TextNormalizer.key(it.artist!!) }
            .values.flatMap(::clusterByDuration)
            .filter { g -> g.size > 1 && exactSets.none { s -> g.all { it.id in s } } }

        return exact.map { DuplicateGroup(DuplicateReason.SAME_FILE_CONTENT, it) } +
            recordings.map { DuplicateGroup(DuplicateReason.SAME_RECORDING, it) }
    }

    private fun clusterByDuration(group: List<Track>): List<List<Track>> {
        val out = mutableListOf<MutableList<Track>>()
        for (t in group.sortedBy { it.durationMs }) {
            val last = out.lastOrNull()
            if (last != null && abs(t.durationMs - last.first().durationMs) <= TOLERANCE_MS) last += t
            else out += mutableListOf(t)
        }
        return out
    }
}
