package com.tonmeister.domain.lyrics

import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.metadata.TrackQuery
import com.tonmeister.domain.model.Track
import kotlinx.coroutines.flow.Flow

data class LyricLine(val timeMs: Long, val text: String)

enum class LyricsSource { EMBEDDED, LRCLIB, USER }

data class Lyrics(
    val plain: String?,
    val synced: List<LyricLine>,
    val instrumental: Boolean,
    val source: LyricsSource,
    /** Positivo: la letra aparece más tarde. */
    val offsetMs: Long,
    /** Falso si el usuario eligió una letra cuya coincidencia con la grabación es dudosa. */
    val verified: Boolean,
)

data class LyricsCandidate(
    val externalId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long?,
    val instrumental: Boolean,
    val plain: String?,
    val lrc: String?,
)

data class ScoredLyrics(val candidate: LyricsCandidate, val score: Double)

interface LyricsProvider {
    suspend fun search(query: TrackQuery): Remote<List<LyricsCandidate>>
}

sealed interface LyricsLookup {
    data object Found : LyricsLookup
    /** Hay resultados, pero ninguno coincide con seguridad: elige el usuario. */
    data class Ambiguous(val options: List<ScoredLyrics>) : LyricsLookup
    data object NotFound : LyricsLookup
    data class Failed(val reason: Remote.Reason) : LyricsLookup
}

interface LyricsRepository {
    fun lyrics(trackId: Long): Flow<Lyrics?>
    /** Usa primero las guardadas y las incorporadas al archivo; solo después consulta Internet. */
    suspend fun load(track: Track): LyricsLookup
    /** Consulta Internet aunque ya haya letra guardada; no la reemplaza sin elección del usuario. */
    suspend fun searchOnline(track: Track): LyricsLookup
    suspend fun choose(trackId: Long, option: ScoredLyrics)
    suspend fun setOffset(trackId: Long, offsetMs: Long)
    /** Acepta texto simple o LRC. */
    suspend fun saveManual(trackId: Long, text: String)
    suspend fun delete(trackId: Long)
}
