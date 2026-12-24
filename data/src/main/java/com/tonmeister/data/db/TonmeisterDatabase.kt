package com.tonmeister.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        TrackEntity::class, ArtistEntity::class, AlbumEntity::class, ArtworkEntity::class,
        MetadataOverrideEntity::class, FavoriteEntity::class, PlaybackHistoryEntity::class,
        PlaylistEntity::class, PlaylistTrackEntity::class, QueueItemEntity::class,
        AudioProfileEntity::class, AudioBandEntity::class,
        LyricsEntity::class, ProviderCacheEntity::class, GroupArtworkEntity::class,
    ],
    views = [TrackView::class],
    version = 4,
)
abstract class TonmeisterDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
    abstract fun scan(): ScanDao
    abstract fun playlists(): PlaylistDao
    abstract fun queue(): QueueDao
    abstract fun audioProfiles(): AudioProfileDao
    abstract fun online(): OnlineDao
}
