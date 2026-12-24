package com.tonmeister.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.tonmeister.domain.model.Album
import com.tonmeister.domain.model.Artist
import com.tonmeister.domain.model.NamedGroup
import com.tonmeister.domain.model.Playlist
import kotlinx.coroutines.flow.Flow

private const val ALBUM_ORDER = "ORDER BY COALESCE(discNumber, 1), COALESCE(trackNumber, 9999), title COLLATE NOCASE"
private const val ARTIST_SELECT = """
    SELECT a.id, a.name, COUNT(t.id) AS trackCount, COUNT(DISTINCT t.albumId) AS albumCount, COALESCE(gw.path, w.path, MIN(t.artworkPath)) AS imagePath
    FROM artists a JOIN track_view t ON t.artistId = a.id
    LEFT JOIN artworks w ON w.id = a.artworkId
    LEFT JOIN group_artworks g ON g.kind = 'ARTIST' AND g.groupKey = CAST(a.id AS TEXT) LEFT JOIN artworks gw ON gw.id = g.artworkId"""
private const val ALBUM_SELECT = """
    SELECT a.id, a.title,
        COALESCE(a.albumArtist, CASE WHEN COUNT(DISTINCT t.artistId) = 1 THEN MIN(t.artist) END) AS artist,
        MIN(t.year) AS year, COUNT(t.id) AS trackCount, COALESCE(gw.path, w.path, MIN(t.artworkPath)) AS artworkPath
    FROM albums a JOIN track_view t ON t.albumId = a.id
    LEFT JOIN artworks w ON w.id = a.artworkId
    LEFT JOIN group_artworks g ON g.kind = 'ALBUM' AND g.groupKey = CAST(a.id AS TEXT) LEFT JOIN artworks gw ON gw.id = g.artworkId"""

@Dao
interface LibraryDao {
    @Query("SELECT * FROM track_view ORDER BY title COLLATE NOCASE")
    fun tracks(): Flow<List<TrackView>>

    @Query("SELECT * FROM track_view WHERE id = :id")
    fun track(id: Long): Flow<TrackView?>

    @Query("SELECT * FROM track_view WHERE id IN (:ids)")
    suspend fun tracksByIds(ids: List<Long>): List<TrackView>

    @Query("SELECT * FROM track_view WHERE artistId = :id ORDER BY album COLLATE NOCASE, COALESCE(discNumber, 1), COALESCE(trackNumber, 9999), title COLLATE NOCASE")
    fun tracksByArtist(id: Long): Flow<List<TrackView>>

    @Query("SELECT * FROM track_view WHERE albumId = :id $ALBUM_ORDER")
    fun tracksByAlbum(id: Long): Flow<List<TrackView>>

    @Query("SELECT * FROM track_view WHERE genre = :name ORDER BY title COLLATE NOCASE")
    fun tracksByGenre(name: String): Flow<List<TrackView>>

    @Query("SELECT * FROM track_view WHERE folder = :path ORDER BY path COLLATE NOCASE")
    fun tracksByFolder(path: String): Flow<List<TrackView>>

    @Query("$ARTIST_SELECT GROUP BY a.id ORDER BY a.name COLLATE NOCASE")
    fun artists(): Flow<List<Artist>>

    @Query("$ARTIST_SELECT WHERE a.id = :id GROUP BY a.id")
    fun artist(id: Long): Flow<Artist?>

    @Query("$ALBUM_SELECT GROUP BY a.id ORDER BY a.title COLLATE NOCASE")
    fun albums(): Flow<List<Album>>

    @Query("$ALBUM_SELECT WHERE a.id = :id GROUP BY a.id")
    fun album(id: Long): Flow<Album?>

    @Query("""SELECT v.genre AS name, COUNT(*) AS trackCount, COALESCE(gw.path, MIN(v.artworkPath)) AS artworkPath FROM track_view v
        LEFT JOIN group_artworks g ON g.kind = 'GENRE' AND g.groupKey = v.genre LEFT JOIN artworks gw ON gw.id = g.artworkId
        WHERE v.genre IS NOT NULL GROUP BY v.genre ORDER BY v.genre COLLATE NOCASE""")
    fun genres(): Flow<List<NamedGroup>>

    @Query("""SELECT v.folder AS name, COUNT(*) AS trackCount, COALESCE(gw.path, MIN(v.artworkPath)) AS artworkPath FROM track_view v
        LEFT JOIN group_artworks g ON g.kind = 'FOLDER' AND g.groupKey = v.folder LEFT JOIN artworks gw ON gw.id = g.artworkId
        GROUP BY v.folder ORDER BY v.folder COLLATE NOCASE""")
    fun folders(): Flow<List<NamedGroup>>

    @Query("SELECT v.* FROM track_view v JOIN favorites f ON f.trackId = v.id ORDER BY f.addedAt DESC")
    fun favorites(): Flow<List<TrackView>>

    @Query("SELECT v.* FROM track_view v JOIN (SELECT trackId, MAX(playedAt) AS lastPlayed FROM playback_history GROUP BY trackId) h ON h.trackId = v.id ORDER BY h.lastPlayed DESC LIMIT :limit")
    fun recentlyPlayed(limit: Int): Flow<List<TrackView>>

    @Query("SELECT v.* FROM track_view v JOIN (SELECT trackId, COUNT(*) AS plays, MAX(playedAt) AS lastPlayed FROM playback_history GROUP BY trackId) h ON h.trackId = v.id ORDER BY h.plays DESC, h.lastPlayed DESC LIMIT :limit")
    fun mostPlayed(limit: Int): Flow<List<TrackView>>

    @Query("SELECT * FROM track_view ORDER BY dateAdded DESC, id DESC LIMIT :limit")
    fun recentlyAdded(limit: Int): Flow<List<TrackView>>

    @Upsert
    suspend fun setGroupArtwork(image: GroupArtworkEntity)

    @Query("DELETE FROM group_artworks WHERE kind = :kind AND groupKey = :key")
    suspend fun removeGroupArtwork(kind: String, key: String)

    @Query("SELECT EXISTS(SELECT 1 FROM group_artworks WHERE kind = :kind AND groupKey = :key)")
    fun hasGroupArtwork(kind: String, key: String): Flow<Boolean>

    @Upsert
    suspend fun addFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE trackId = :trackId")
    suspend fun removeFavorite(trackId: Long)

    @Insert
    suspend fun insertHistory(entry: PlaybackHistoryEntity)

    @Query("DELETE FROM playback_history")
    suspend fun clearHistory()
}

@Dao
interface ScanDao {
    @Query("SELECT id, uri, source, path, sizeBytes, dateModified, dateAdded, available FROM tracks")
    suspend fun index(): List<ScanRow>

    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun get(id: Long): TrackEntity?

    @Insert
    suspend fun insert(track: TrackEntity): Long

    @Update
    suspend fun update(track: TrackEntity)

    @Query("UPDATE tracks SET available = :available WHERE id IN (:ids)")
    suspend fun setAvailable(ids: List<Long>, available: Boolean)

    @Query("""SELECT t.id, t.folder, COALESCE(o.artist, t.artist) AS artist, COALESCE(o.album, t.album) AS album,
        COALESCE(o.albumArtist, t.albumArtist) AS albumArtist, COALESCE(o.artworkId, t.artworkId) AS artworkId
        FROM tracks t LEFT JOIN metadata_overrides o ON o.trackId = t.id WHERE t.id IN (:ids)""")
    suspend fun linkRows(ids: List<Long>): List<LinkRow>

    @Query("SELECT id FROM artists WHERE nameKey = :key")
    suspend fun artistId(key: String): Long?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArtist(artist: ArtistEntity): Long

    @Query("SELECT * FROM albums WHERE albumKey = :key")
    suspend fun album(key: String): AlbumEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlbum(album: AlbumEntity): Long

    @Query("UPDATE albums SET artworkId = :artworkId WHERE id = :albumId")
    suspend fun setAlbumArtwork(albumId: Long, artworkId: Long?)

    @Query("UPDATE artists SET artworkId = :artworkId WHERE id = :artistId")
    suspend fun setArtistArtwork(artistId: Long, artworkId: Long?)

    @Query("UPDATE tracks SET artistId = :artistId, albumId = :albumId WHERE id = :trackId")
    suspend fun link(trackId: Long, artistId: Long?, albumId: Long?)

    @Query("SELECT * FROM artworks WHERE sha256 = :sha")
    suspend fun artwork(sha: String): ArtworkEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArtwork(artwork: ArtworkEntity): Long
}

@Dao
interface PlaylistDao {
    @Query("""SELECT p.id, p.name, COUNT(v.id) AS trackCount, COALESCE(gw.path, MIN(v.artworkPath)) AS artworkPath FROM playlists p
        LEFT JOIN playlist_tracks pt ON pt.playlistId = p.id LEFT JOIN track_view v ON v.id = pt.trackId
        LEFT JOIN group_artworks g ON g.kind = 'PLAYLIST' AND g.groupKey = CAST(p.id AS TEXT) LEFT JOIN artworks gw ON gw.id = g.artworkId
        GROUP BY p.id ORDER BY p.name COLLATE NOCASE""")
    fun playlists(): Flow<List<Playlist>>

    @Query("""SELECT p.id, p.name, COUNT(v.id) AS trackCount, COALESCE(gw.path, MIN(v.artworkPath)) AS artworkPath FROM playlists p
        LEFT JOIN playlist_tracks pt ON pt.playlistId = p.id LEFT JOIN track_view v ON v.id = pt.trackId
        LEFT JOIN group_artworks g ON g.kind = 'PLAYLIST' AND g.groupKey = CAST(p.id AS TEXT) LEFT JOIN artworks gw ON gw.id = g.artworkId
        WHERE p.id = :id GROUP BY p.id""")
    fun playlist(id: Long): Flow<Playlist?>

    @Query("SELECT pt.id AS entryId, v.* FROM playlist_tracks pt JOIN track_view v ON v.id = pt.trackId WHERE pt.playlistId = :id ORDER BY pt.position")
    fun entries(id: Long): Flow<List<PlaylistEntryRow>>

    @Insert
    suspend fun create(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: Long, name: String, now: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deleteList(id: Long)

    @Query("DELETE FROM group_artworks WHERE kind = 'PLAYLIST' AND groupKey = CAST(:id AS TEXT)")
    suspend fun deleteImage(id: Long)

    @Transaction
    suspend fun delete(id: Long) {
        deleteList(id)
        deleteImage(id)
    }

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :id")
    suspend fun nextPosition(id: Long): Int

    @Insert
    suspend fun insertAll(entries: List<PlaylistTrackEntity>)

    @Query("DELETE FROM playlist_tracks WHERE id = :entryId")
    suspend fun removeEntry(entryId: Long)

    @Query("""SELECT pt.* FROM playlist_tracks pt JOIN tracks t ON t.id = pt.trackId
        WHERE pt.playlistId = :id AND t.available = 1 ORDER BY pt.position""")
    suspend fun visibleEntries(id: Long): List<PlaylistTrackEntity>

    @Update
    suspend fun updateAll(entries: List<PlaylistTrackEntity>)

    @Transaction
    suspend fun append(playlistId: Long, trackIds: List<Long>) {
        val start = nextPosition(playlistId)
        insertAll(trackIds.mapIndexed { i, t -> PlaylistTrackEntity(playlistId = playlistId, trackId = t, position = start + i) })
    }

    /** Reordena las visibles reutilizando sus posiciones: las no disponibles conservan la suya. */
    @Transaction
    suspend fun move(playlistId: Long, from: Int, to: Int) {
        val current = visibleEntries(playlistId)
        if (from !in current.indices || to !in current.indices || from == to) return
        val slots = current.map { it.position }
        val moved = current.toMutableList().apply { add(to, removeAt(from)) }
        updateAll(moved.mapIndexed { i, e -> e.copy(position = slots[i]) })
    }
}

@Dao
interface QueueDao {
    @Query("SELECT trackId FROM queue_items ORDER BY position")
    suspend fun load(): List<Long>

    @Query("DELETE FROM queue_items")
    suspend fun clear()

    @Insert
    suspend fun insert(items: List<QueueItemEntity>)

    @Transaction
    suspend fun replace(ids: List<Long>) {
        clear()
        insert(ids.mapIndexed { i, id -> QueueItemEntity(i, id) })
    }
}
