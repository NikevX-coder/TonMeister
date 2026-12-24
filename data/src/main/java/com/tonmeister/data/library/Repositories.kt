package com.tonmeister.data.library

import com.tonmeister.data.db.FavoriteEntity
import com.tonmeister.data.db.LibraryDao
import com.tonmeister.data.db.PlaybackHistoryEntity
import com.tonmeister.data.db.PlaylistDao
import com.tonmeister.data.db.PlaylistEntity
import com.tonmeister.data.db.TrackView
import com.tonmeister.domain.library.DuplicateFinder
import com.tonmeister.domain.library.LibraryRepository
import com.tonmeister.domain.library.PlaylistRepository
import com.tonmeister.domain.model.AudioFormatInfo
import com.tonmeister.domain.model.PlaylistEntry
import com.tonmeister.domain.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

fun TrackView.toDomain() = Track(
    id = id, uri = uri, title = title, artist = artist, album = album, albumArtist = albumArtist, genre = genre,
    year = year, trackNumber = trackNumber, discNumber = discNumber, durationMs = durationMs,
    format = AudioFormatInfo(container, codec, bitrate, sampleRate, bitDepth, channels),
    sizeBytes = sizeBytes, folder = folder, artistId = artistId, albumId = albumId, artworkPath = artworkPath,
    favorite = favorite, hasOverride = hasOverride,
)

private fun Flow<List<TrackView>>.toDomain() = map { list -> list.map(TrackView::toDomain) }.flowOn(Dispatchers.Default)

@Singleton
class LibraryRepositoryImpl @Inject constructor(private val dao: LibraryDao) : LibraryRepository {
    override val tracks = dao.tracks().toDomain()
    override val artists = dao.artists()
    override val albums = dao.albums()
    override val genres = dao.genres()
    override val folders = dao.folders()
    override val favorites = dao.favorites().toDomain()
    override val recentlyPlayed = dao.recentlyPlayed(LIMIT).toDomain()
    override val recentlyAdded = dao.recentlyAdded(LIMIT).toDomain()
    override val mostPlayed = dao.mostPlayed(LIMIT).toDomain()
    override val duplicates = tracks.map(DuplicateFinder::find).flowOn(Dispatchers.Default)

    override fun track(id: Long) = dao.track(id).map { it?.toDomain() }
    override fun artist(id: Long) = dao.artist(id)
    override fun album(id: Long) = dao.album(id)
    override fun tracksByArtist(id: Long) = dao.tracksByArtist(id).toDomain()
    override fun tracksByAlbum(id: Long) = dao.tracksByAlbum(id).toDomain()
    override fun tracksByGenre(name: String) = dao.tracksByGenre(name).toDomain()
    override fun tracksByFolder(path: String) = dao.tracksByFolder(path).toDomain()

    override suspend fun tracksByIds(ids: List<Long>): List<Track> {
        val byId = ids.distinct().chunked(500).flatMap { dao.tracksByIds(it) }.associateBy { it.id }
        return ids.mapNotNull { byId[it]?.toDomain() }
    }

    override suspend fun setFavorite(trackId: Long, favorite: Boolean) =
        if (favorite) dao.addFavorite(FavoriteEntity(trackId, System.currentTimeMillis())) else dao.removeFavorite(trackId)

    override suspend fun recordPlayback(trackId: Long, playedAt: Long, listenedMs: Long) =
        dao.insertHistory(PlaybackHistoryEntity(trackId = trackId, playedAt = playedAt, listenedMs = listenedMs))

    override suspend fun clearHistory() = dao.clearHistory()

    private companion object {
        const val LIMIT = 50
    }
}

@Singleton
class PlaylistRepositoryImpl @Inject constructor(private val dao: PlaylistDao) : PlaylistRepository {
    override val playlists = dao.playlists()
    override fun playlist(id: Long) = dao.playlist(id)
    override fun entries(playlistId: Long) =
        dao.entries(playlistId).map { rows -> rows.map { PlaylistEntry(it.entryId, it.track.toDomain()) } }

    override suspend fun create(name: String): Long {
        val now = System.currentTimeMillis()
        return dao.create(PlaylistEntity(name = name.trim(), createdAt = now, updatedAt = now))
    }

    override suspend fun rename(id: Long, name: String) = dao.rename(id, name.trim(), System.currentTimeMillis())
    override suspend fun delete(id: Long) = dao.delete(id)
    override suspend fun add(playlistId: Long, trackIds: List<Long>) = dao.append(playlistId, trackIds)
    override suspend fun removeEntry(entryId: Long) = dao.removeEntry(entryId)
    override suspend fun move(playlistId: Long, from: Int, to: Int) = dao.move(playlistId, from, to)
}
