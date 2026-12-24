package com.tonmeister.domain.model

/** Pista con metadatos efectivos: la corrección del usuario, si existe, prevalece sobre la etiqueta original. */
data class Track(
    val id: Long,
    val uri: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val genre: String?,
    val year: Int?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val durationMs: Long,
    val format: AudioFormatInfo,
    val sizeBytes: Long,
    val folder: String,
    val artistId: Long?,
    val albumId: Long?,
    val artworkPath: String?,
    val favorite: Boolean,
    val hasOverride: Boolean,
)

data class AudioFormatInfo(
    val container: String?,
    val codec: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val bitDepth: Int?,
    val channels: Int?,
)

data class Artist(val id: Long, val name: String, val trackCount: Int, val albumCount: Int, val imagePath: String?)

data class Album(
    val id: Long,
    val title: String,
    val artist: String?,
    val year: Int?,
    val trackCount: Int,
    val artworkPath: String?,
)

data class Playlist(val id: Long, val name: String, val trackCount: Int, val artworkPath: String?)

/** Entrada concreta de una lista: una misma pista puede aparecer más de una vez. */
data class PlaylistEntry(val entryId: Long, val track: Track)

data class NamedGroup(val name: String, val trackCount: Int, val artworkPath: String?)

/** Agrupaciones que tienen pantalla propia e imagen personalizable. */
enum class GroupKind { ALBUM, ARTIST, GENRE, FOLDER, PLAYLIST }

enum class DuplicateReason { SAME_FILE_CONTENT, SAME_RECORDING }

data class DuplicateGroup(val reason: DuplicateReason, val tracks: List<Track>)
