package com.tonmeister.domain.metadata

import com.tonmeister.domain.model.GroupKind
import com.tonmeister.domain.model.Track
import kotlinx.coroutines.flow.Flow

enum class Provider(val id: String, val displayName: String, val site: String) {
    MUSICBRAINZ("musicbrainz", "MusicBrainz", "https://musicbrainz.org"),
    COVER_ART_ARCHIVE("coverartarchive", "Cover Art Archive", "https://coverartarchive.org"),
    LRCLIB("lrclib", "LRCLIB", "https://lrclib.net"),
    THEAUDIODB("theaudiodb", "TheAudioDB", "https://www.theaudiodb.com"),
}

/** Resultado de una consulta externa. Un fallo de red es un valor, no una excepción. */
sealed interface Remote<out T> {
    data class Success<T>(val value: T, val fromCache: Boolean = false) : Remote<T>
    data object NotFound : Remote<Nothing>
    data class Failure(val reason: Reason, val retryAfterSeconds: Long? = null) : Remote<Nothing>

    enum class Reason { DISABLED, OFFLINE, TIMEOUT, RATE_LIMITED, INVALID_RESPONSE, UNAVAILABLE, UNAUTHORIZED }
}

inline fun <T, R> Remote<T>.map(transform: (T) -> R): Remote<R> = when (this) {
    is Remote.Success -> Remote.Success(transform(value), fromCache)
    is Remote.Failure -> this
    Remote.NotFound -> Remote.NotFound
}

data class TrackQuery(val title: String, val artist: String?, val album: String?, val durationMs: Long) {
    companion object {
        fun of(t: Track) = TrackQuery(t.title, t.artist, t.album, t.durationMs)
    }
}

data class MetadataCandidate(
    val provider: Provider,
    val recordingId: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val year: Int?,
    val durationMs: Long?,
    val releaseId: String?,
    val disambiguation: String?,
)

data class ScoredCandidate(val candidate: MetadataCandidate, val score: Double)

interface MetadataProvider {
    suspend fun search(query: TrackQuery): Remote<List<MetadataCandidate>>
}

interface CoverProvider {
    suspend fun cover(releaseId: String): Remote<ByteArray>
}

interface ArtistImageProvider {
    suspend fun artistImage(artist: String): Remote<ByteArray>
}

/** Campos que el usuario puede corregir. Null = conservar la etiqueta original. */
data class MetadataEdit(
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val genre: String?,
    val year: Int?,
)

data class TrackMetadata(val original: MetadataEdit, val override: MetadataEdit?, val overrideSource: String?)

interface MetadataRepository {
    fun metadata(trackId: Long): Flow<TrackMetadata?>

    /** Candidatos ordenados por puntuación. No modifica nada: elegir corresponde al usuario. */
    suspend fun findCandidates(track: Track): Remote<List<ScoredCandidate>>

    /** Guarda la corrección en la base de datos. El archivo de audio no se modifica nunca. */
    suspend fun saveEdit(trackId: Long, edit: MetadataEdit)
    suspend fun applyCandidate(trackId: Long, candidate: MetadataCandidate)
    suspend fun revert(trackId: Long)

    suspend fun fetchCover(trackId: Long, releaseId: String): Remote<Unit>
    /** Falso si los datos no son una imagen válida. */
    suspend fun setCover(trackId: Long, image: ByteArray): Boolean

    /** [key] es el id, o el nombre en géneros y carpetas. */
    fun hasGroupImage(kind: GroupKind, key: String): Flow<Boolean>
    /** Null recupera la imagen predeterminada. Falso si los datos no son una imagen válida. */
    suspend fun setGroupImage(kind: GroupKind, key: String, image: ByteArray?): Boolean
    suspend fun fetchArtistImage(artistId: Long, name: String): Remote<Unit>
}

data class OnlineSettings(
    val musicBrainz: Boolean = false,
    val coverArt: Boolean = false,
    val lyrics: Boolean = false,
    val audioDb: Boolean = false,
    val hasAudioDbKey: Boolean = false,
)

interface OnlineSettingsRepository {
    val settings: Flow<OnlineSettings>
    suspend fun setEnabled(provider: Provider, enabled: Boolean)
    /** Se guarda cifrada con una clave de Android Keystore. Vacía o null la elimina. */
    suspend fun setAudioDbKey(key: String?)
    suspend fun clearCache()
}
