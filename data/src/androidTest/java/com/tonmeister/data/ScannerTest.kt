package com.tonmeister.data

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tonmeister.data.db.TonmeisterDatabase
import com.tonmeister.data.library.ArtworkStore
import com.tonmeister.data.library.LibraryRepositoryImpl
import com.tonmeister.data.library.LibraryScannerImpl
import com.tonmeister.data.library.MediaStoreSource
import com.tonmeister.data.library.SafSource
import com.tonmeister.data.library.TagReader
import com.tonmeister.data.library.TrackLinker
import com.tonmeister.data.online.EmbeddedLyricsReader
import com.tonmeister.data.prefs.FolderPreferences
import com.tonmeister.domain.library.ScanState
import com.tonmeister.domain.library.ScanSummary
import com.tonmeister.domain.model.DuplicateReason
import com.tonmeister.testing.TestMedia
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Escáner real contra el MediaStore del dispositivo, con archivos sintéticos. */
@RunWith(AndroidJUnit4::class)
class ScannerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, TonmeisterDatabase::class.java).build()
    private val prefsFile = File(context.cacheDir, "${UUID.randomUUID()}.preferences_pb")
    private val folders = FolderPreferences(PreferenceDataStoreFactory.create { prefsFile })
    private val library = LibraryRepositoryImpl(db.library())

    private fun scanner(c: Context = context) = LibraryScannerImpl(
        c, db, MediaStoreSource(c), SafSource(c), TagReader(context), ArtworkStore(context, db.scan()), TrackLinker(db.scan()), folders,
    )

    private suspend fun scan(full: Boolean = false) = (scanner().scan(full) as ScanState.Finished).summary
    private suspend fun mine() = library.tracksByFolder(TestMedia.FOLDER).first().associateBy { it.title }

    @Before fun prepare() {
        TestMedia.grantAudioPermission()
        TestMedia.clear()
    }

    @After fun clean() {
        TestMedia.clear()
        db.close()
        prefsFile.delete()
    }

    @Test fun ciclo_de_vida_de_un_archivo() = runBlocking {
        val base = scan().added
        val mp3 = TestMedia.insert("mp3.mp3")
        val broken = TestMedia.insert("corrupto.flac")
        with(scan()) {
            assertEquals(2 to base, added to unchanged)
            assertEquals(1, unreadable)
        }
        val track = mine().getValue("Tono MP3")
        assertEquals("Laboratorio Uno" to "Señales de prueba", track.artist to track.album)
        assertEquals("audio/mpeg" to 44_100, track.format.codec to track.format.sampleRate)
        assertTrue(File(track.artworkPath!!).exists())
        // Un archivo dañado se muestra con su nombre: no se oculta ni detiene el escaneo.
        assertTrue("corrupto" in mine())
        library.setFavorite(track.id, true)

        assertEquals(ScanSummary(0, 0, base + 2, 0, 0, 0), scan())

        TestMedia.delete(mp3)
        TestMedia.delete(broken)
        assertEquals(2, scan().unavailable)
        assertTrue(mine().isEmpty())

        // Al reaparecer en la misma ruta recupera su identidad aunque MediaStore le dé otro id.
        TestMedia.insert("mp3.mp3")
        assertEquals(0, scan().added)
        val back = mine().getValue("Tono MP3")
        assertEquals(track.id, back.id)
        assertTrue(back.favorite)
        assertEquals(base + 1, scan(full = true).updated)
    }

    @Test fun formatos_y_duplicados() = runBlocking {
        listOf("flac_16_44.flac", "duplicado.flac", "flac_24_192.flac", "aac.m4a", "alac.m4a", "opus.opus", "vorbis.ogg", "wav_24_48.wav").forEach(TestMedia::insert)
        scan()
        val t = mine()
        fun format(title: String) = t.getValue(title).format.let { Triple(it.codec, it.sampleRate, it.channels) }
        assertEquals(Triple("audio/flac", 192_000, 2), format("Tono FLAC 24/192"))
        assertEquals(24, t.getValue("Tono FLAC 24/192").format.bitDepth)
        assertEquals(Triple("audio/mp4a-latm", 48_000, 2), format("Tono AAC"))
        assertEquals(Triple("audio/alac", 44_100, 2), format("Tono ALAC"))
        assertEquals(Triple("audio/opus", 48_000, 2), format("Tono Opus"))
        assertEquals(Triple("audio/vorbis", 44_100, 2), format("Tono Vorbis"))
        assertEquals(Triple("audio/raw", 48_000, 2), format("wav_24_48"))
        t.values.forEach { assertTrue("${it.title}: ${it.durationMs}", it.durationMs in 2_900..3_150) }
        val group = library.duplicates.first().single { g -> g.tracks.all { it.folder == TestMedia.FOLDER } }
        assertEquals(DuplicateReason.SAME_FILE_CONTENT, group.reason)
        assertEquals(2, group.tracks.size)
        val lyrics = EmbeddedLyricsReader(context)
        assertTrue(lyrics.read(t.getValue("Tono FLAC 16/44").uri)!!.contains("Segunda línea"))
        assertNull(lyrics.read(t.getValue("Tono AAC").uri))
    }

    @Test fun permiso_revocado_no_borra_la_biblioteca() = runBlocking {
        TestMedia.insert("mp3.mp3")
        scan()
        val denied = object : ContextWrapper(context) {
            override fun checkSelfPermission(permission: String) = PackageManager.PERMISSION_DENIED
        }
        assertEquals(ScanState.PermissionRequired, scanner(denied).scan(false))
        assertEquals(1, mine().size)
    }

    @Test fun una_carpeta_sin_acceso_se_informa() = runBlocking {
        folders.add("content://com.android.externalstorage.documents/tree/primary%3AMusic")
        assertEquals(1, scan().inaccessibleFolders)
    }
}
