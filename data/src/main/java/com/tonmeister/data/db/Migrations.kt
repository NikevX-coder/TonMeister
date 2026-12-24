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

    val all = arrayOf(V1_V2, V2_V3)
}
