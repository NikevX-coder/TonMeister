package com.tonmeister.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tonmeister.data.db.Migrations
import com.tonmeister.data.db.TonmeisterDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), TonmeisterDatabase::class.java)

    @Test fun de_la_version_1_a_la_actual_conserva_los_datos() {
        helper.createDatabase(NAME, 1).use { db ->
            db.execSQL(
                "INSERT INTO tracks (id, uri, source, path, fileName, folder, title, durationMs, sizeBytes, dateModified, dateAdded, available) " +
                    "VALUES (7, 'u', 'mediastore', 'primary/a.mp3', 'a', 'primary', 'Uno', 1000, 10, 1, 1, 1)",
            )
            db.execSQL("INSERT INTO favorites (trackId, addedAt) VALUES (7, 5)")
        }
        // Valida además que cada esquema resultante es idéntico al que espera Room.
        helper.runMigrationsAndValidate(NAME, 2, true, *Migrations.all).close()
        helper.runMigrationsAndValidate(NAME, 3, true, *Migrations.all).close()
        helper.runMigrationsAndValidate(NAME, 4, true, *Migrations.all).use { db ->
            db.query("SELECT title, favorite FROM track_view WHERE id = 7").use {
                assertTrue(it.moveToFirst())
                assertEquals("Uno", it.getString(0))
                assertEquals(1, it.getInt(1))
            }
            db.execSQL("INSERT INTO lyrics (trackId, plain, instrumental, source, offsetMs, verified, updatedAt) VALUES (7, 'la', 0, 'USER', 0, 1, 1)")
            db.query("SELECT COUNT(*) FROM group_artworks").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        }
    }

    private companion object { const val NAME = "migration-test.db" }
}
