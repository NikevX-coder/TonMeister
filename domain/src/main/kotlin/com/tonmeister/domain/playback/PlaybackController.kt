package com.tonmeister.domain.playback

import com.tonmeister.domain.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

enum class RepeatMode { OFF, ALL, ONE }

data class QueueItem(val trackId: Long, val title: String, val artist: String?, val artworkUri: String?)

data class PlaybackState(
    val connected: Boolean = false,
    val current: QueueItem? = null,
    val index: Int = -1,
    val queue: List<QueueItem> = emptyList(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val error: PlaybackError? = null,
)

/** [title] identifica la pista que falló: la cola puede haber avanzado cuando el usuario lee el aviso. */
data class PlaybackError(val kind: Kind, val title: String?, val sequence: Long) {
    enum class Kind { FILE_NOT_FOUND, NO_PERMISSION, UNSUPPORTED_FORMAT, CORRUPT_FILE, AUDIO_OUTPUT, UNKNOWN }
}

/** Único acceso de la interfaz al reproductor. No expone Media3. */
interface PlaybackController {
    val state: StateFlow<PlaybackState>

    /** Posición actual; solo sondea el motor mientras alguien la observa. */
    val positionMs: Flow<Long>

    fun play(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean? = null)
    fun addToQueue(tracks: List<Track>)
    fun playNext(tracks: List<Track>)
    fun togglePlay()
    fun stop()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun skipToIndex(index: Int)
    fun removeFromQueue(index: Int)
    fun moveInQueue(from: Int, to: Int)
    fun clearQueue()
    fun setShuffle(enabled: Boolean)
    fun setRepeat(mode: RepeatMode)
    fun dismissError()
}

data class SavedQueue(
    val trackIds: List<Long>,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: RepeatMode,
)

interface QueueStore {
    suspend fun load(): SavedQueue?
    suspend fun saveQueue(trackIds: List<Long>)
    suspend fun savePosition(index: Int, positionMs: Long)
    suspend fun saveModes(shuffle: Boolean, repeat: RepeatMode)
}
