package com.tonmeister.data.db

import androidx.room.DatabaseView
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Etiquetas originales del archivo. Las correcciones viven en [MetadataOverrideEntity]. */
@Entity(
    tableName = "tracks",
    foreignKeys = [
        ForeignKey(ArtistEntity::class, ["id"], ["artistId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(AlbumEntity::class, ["id"], ["albumId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(ArtworkEntity::class, ["id"], ["artworkId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [
        Index("uri", unique = true), Index("path"), Index("artistId"), Index("albumId"),
        Index("artworkId"), Index("folder"), Index("available"),
    ],
)
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val source: String,
    /** Volumen y ruta relativa; evita indexar dos veces un archivo visible por MediaStore y por SAF. */
    val path: String,
    val fileName: String,
    val folder: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val genre: String?,
    val year: Int?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val durationMs: Long,
    val container: String?,
    val codec: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val bitDepth: Int?,
    val channels: Int?,
    val sizeBytes: Long,
    val dateModified: Long,
    val dateAdded: Long,
    /** Falso si el archivo desapareció. Se conserva la fila para no perder favoritos ni listas. */
    val available: Boolean = true,
    val artistId: Long? = null,
    val albumId: Long? = null,
    val artworkId: Long? = null,
)

@Entity(
    tableName = "artists",
    foreignKeys = [ForeignKey(ArtworkEntity::class, ["id"], ["artworkId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("nameKey", unique = true), Index("artworkId")],
)
data class ArtistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val nameKey: String,
    val artworkId: Long? = null,
)

@Entity(
    tableName = "albums",
    foreignKeys = [ForeignKey(ArtworkEntity::class, ["id"], ["artworkId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("albumKey", unique = true), Index("artworkId")],
)
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val albumArtist: String?,
    val albumKey: String,
    val artworkId: Long? = null,
)

/** La imagen se guarda en disco; aquí solo su ruta y su huella para no duplicarla. */
@Entity(tableName = "artworks", indices = [Index("sha256", unique = true)])
data class ArtworkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sha256: String,
    val path: String,
    val width: Int,
    val height: Int,
    val source: String,
    val createdAt: Long,
)

/** Imagen elegida por el usuario para un álbum, artista, género, carpeta o lista. */
@Entity(
    tableName = "group_artworks",
    primaryKeys = ["kind", "groupKey"],
    foreignKeys = [ForeignKey(ArtworkEntity::class, ["id"], ["artworkId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("artworkId")],
)
data class GroupArtworkEntity(val kind: String, val groupKey: String, val artworkId: Long)

@Entity(
    tableName = "metadata_overrides",
    foreignKeys = [
        ForeignKey(TrackEntity::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ArtworkEntity::class, ["id"], ["artworkId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("artworkId")],
)
data class MetadataOverrideEntity(
    @PrimaryKey val trackId: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val genre: String?,
    val year: Int?,
    val artworkId: Long?,
    /** "user" o el identificador del proveedor elegido por el usuario. */
    val source: String,
    val externalId: String?,
    val updatedAt: Long,
)

@Entity(
    tableName = "favorites",
    foreignKeys = [ForeignKey(TrackEntity::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE)],
)
data class FavoriteEntity(@PrimaryKey val trackId: Long, val addedAt: Long)

@Entity(
    tableName = "playback_history",
    foreignKeys = [ForeignKey(TrackEntity::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("trackId"), Index("playedAt")],
)
data class PlaybackHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val playedAt: Long,
    val listenedMs: Long,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "playlist_tracks",
    foreignKeys = [
        ForeignKey(PlaylistEntity::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(TrackEntity::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("playlistId", "position"), Index("trackId")],
)
data class PlaylistTrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val trackId: Long,
    val position: Int,
)

@Entity(
    tableName = "queue_items",
    foreignKeys = [ForeignKey(TrackEntity::class, ["id"], ["trackId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("trackId")],
)
data class QueueItemEntity(@PrimaryKey val position: Int, val trackId: Long)

/** Metadatos efectivos de las pistas disponibles. */
@DatabaseView(
    viewName = "track_view",
    value = """
    SELECT t.id, t.uri, t.folder, t.path,
        COALESCE(o.title, t.title, t.fileName) AS title,
        COALESCE(o.artist, t.artist) AS artist,
        COALESCE(o.album, t.album) AS album,
        COALESCE(o.albumArtist, t.albumArtist) AS albumArtist,
        COALESCE(o.genre, t.genre) AS genre,
        COALESCE(o.year, t.year) AS year,
        t.trackNumber, t.discNumber, t.durationMs, t.container, t.codec, t.bitrate, t.sampleRate,
        t.bitDepth, t.channels, t.sizeBytes, t.dateAdded, t.artistId, t.albumId,
        COALESCE(oa.path, ga.path, ta.path, aa.path) AS artworkPath,
        f.trackId IS NOT NULL AS favorite,
        o.trackId IS NOT NULL AS hasOverride
    FROM tracks t
    LEFT JOIN metadata_overrides o ON o.trackId = t.id
    LEFT JOIN favorites f ON f.trackId = t.id
    LEFT JOIN albums al ON al.id = t.albumId
    LEFT JOIN artworks oa ON oa.id = o.artworkId
    LEFT JOIN artworks ta ON ta.id = t.artworkId
    LEFT JOIN artworks aa ON aa.id = al.artworkId
    LEFT JOIN group_artworks g ON g.kind = 'ALBUM' AND g.groupKey = CAST(t.albumId AS TEXT)
    LEFT JOIN artworks ga ON ga.id = g.artworkId
    WHERE t.available = 1
    """,
)
data class TrackView(
    val id: Long,
    val uri: String,
    val folder: String,
    val path: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val genre: String?,
    val year: Int?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val durationMs: Long,
    val container: String?,
    val codec: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val bitDepth: Int?,
    val channels: Int?,
    val sizeBytes: Long,
    val dateAdded: Long,
    val artistId: Long?,
    val albumId: Long?,
    val artworkPath: String?,
    val favorite: Boolean,
    val hasOverride: Boolean,
)

data class PlaylistEntryRow(val entryId: Long, @Embedded val track: TrackView)

data class ScanRow(
    val id: Long,
    val uri: String,
    val source: String,
    val path: String,
    val sizeBytes: Long,
    val dateModified: Long,
    val dateAdded: Long,
    val available: Boolean,
)

/** Datos mínimos para recalcular a qué artista y álbum pertenece una pista. */
data class LinkRow(
    val id: Long,
    val folder: String,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val artworkId: Long?,
)
