package com.tonmeister.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Cada migración es aditiva. El esquema de cada versión está en data/schemas. */
object Migrations {
    /** Perfiles de audio y sus bandas. */
    val V1_V2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `audio_profiles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                    "`mode` TEXT NOT NULL, `preampDb` REAL NOT NULL, `highPassEnabled` INTEGER NOT NULL, `highPassHz` REAL NOT NULL, " +
                    "`highPassQ` REAL NOT NULL, `lowPassEnabled` INTEGER NOT NULL, `lowPassHz` REAL NOT NULL, `lowPassQ` REAL NOT NULL, " +
                    "`bassBoostDb` REAL NOT NULL, `stereoWidth` REAL NOT NULL, `compressorEnabled` INTEGER NOT NULL, " +
                    "`compressorThresholdDb` REAL NOT NULL, `compressorRatio` REAL NOT NULL, `compressorAttackMs` REAL NOT NULL, " +
                    "`compressorReleaseMs` REAL NOT NULL, `compressorKneeDb` REAL NOT NULL, `compressorMakeupDb` REAL NOT NULL, " +
                    "`limiterEnabled` INTEGER NOT NULL)",
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_audio_profiles_name` ON `audio_profiles` (`name`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `audio_bands` (`profileId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `position` INTEGER NOT NULL, " +
                    "`enabled` INTEGER NOT NULL, `type` TEXT NOT NULL, `frequency` REAL NOT NULL, `gainDb` REAL NOT NULL, `q` REAL NOT NULL, " +
                    "PRIMARY KEY(`profileId`, `kind`, `position`), " +
                    "FOREIGN KEY(`profileId`) REFERENCES `audio_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
        }
    }

    /** Letras y caché de proveedores. */
    val V2_V3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `lyrics` (`trackId` INTEGER NOT NULL, `plain` TEXT, `lrc` TEXT, `instrumental` INTEGER NOT NULL, " +
                    "`source` TEXT NOT NULL, `externalId` TEXT, `offsetMs` INTEGER NOT NULL, `verified` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`trackId`), " +
                    "FOREIGN KEY(`trackId`) REFERENCES `tracks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `provider_cache` (`provider` TEXT NOT NULL, `cacheKey` TEXT NOT NULL, `body` TEXT, " +
                    "`expiresAt` INTEGER NOT NULL, PRIMARY KEY(`provider`, `cacheKey`))",
            )
        }
    }

    /** Imágenes de grupo. La vista cambia para que la portada elegida de un álbum llegue a sus pistas. */
    val V3_V4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `group_artworks` (`kind` TEXT NOT NULL, `groupKey` TEXT NOT NULL, `artworkId` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`kind`, `groupKey`), " +
                    "FOREIGN KEY(`artworkId`) REFERENCES `artworks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_group_artworks_artworkId` ON `group_artworks` (`artworkId`)")
            db.execSQL("DROP VIEW IF EXISTS `track_view`")
            db.execSQL("CREATE VIEW `track_view` AS " + VIEW_V4.trim())
        }
    }

    /** Copia congelada: no debe seguir los cambios futuros de [TrackView]. */
    private const val VIEW_V4 = """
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
    """

    val all = arrayOf(V1_V2, V2_V3, V3_V4)
}
