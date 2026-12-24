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
import com.tonmeister.domain.library.FolderFilter
import com.tonmeister.domain.library.ScanState
import com.tonmeister.domain.library.ScanSummary
import com.tonmeister.domain.model.DuplicateReason
import com.tonmeister.domain.model.GroupKind
import com.tonmeister.data.library.GroupImages
import com.tonmeister.data.library.PlaylistRepositoryImpl
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

    @Test fun solo_las_carpetas_elegidas_forman_la_biblioteca() = runBlocking {
        TestMedia.insert("mp3.mp3")
        scan()
        val id = mine().getValue("Tono MP3").id
        library.setFavorite(id, true)
        assertEquals(1, scanner().detectedFolders()[TestMedia.FOLDER])

        folders.setFilter(FolderFilter(true, setOf("primary/Otra")))
        scan()
        assertTrue(library.tracks.first().isEmpty())
        // Sigue detectada, para poder volver a elegirla.
        assertEquals(1, scanner().detectedFolders()[TestMedia.FOLDER])

        folders.setFilter(FolderFilter(true, setOf(TestMedia.FOLDER)))
        scan()
        assertEquals(setOf(TestMedia.FOLDER), library.tracks.first().map { it.folder }.toSet())
        assertEquals(id, mine().getValue("Tono MP3").id)
        assertTrue(mine().getValue("Tono MP3").favorite)
    }

    @Test fun imagen_predeterminada_y_elegida_de_cada_grupo() = runBlocking {
        listOf("mp3.mp3", "wav_16_44.wav").forEach(TestMedia::insert)
        scan()
        val t = mine().getValue("Tono MP3")
        val metadata = GroupImages(db, ArtworkStore(context, db.scan()))
        val playlists = PlaylistRepositoryImpl(db.playlists())
        val list = playlists.create("Lista").also { playlists.add(it, listOf(t.id)) }
        suspend fun images() = mapOf(
            GroupKind.ARTIST to library.artist(t.artistId!!).first()!!.imagePath, GroupKind.ALBUM to library.album(t.albumId!!).first()!!.artworkPath,
            GroupKind.FOLDER to library.folders.first().single { it.name == TestMedia.FOLDER }.artworkPath,
            GroupKind.PLAYLIST to playlists.playlist(list).first()!!.artworkPath,
        )
        // Sin elegir nada, cada grupo toma la portada de uno de sus discos.
        val all = library.tracks.first()
        val own = mapOf(
            GroupKind.ARTIST to all.filter { it.artistId == t.artistId }, GroupKind.ALBUM to all.filter { it.albumId == t.albumId },
            GroupKind.FOLDER to all.filter { it.folder == TestMedia.FOLDER }, GroupKind.PLAYLIST to listOf(t),
        ).mapValues { (_, list) -> list.mapNotNull { it.artworkPath } }
        val before = images()
        before.forEach { (kind, path) -> assertTrue("$kind", path != null && path in own.getValue(kind)) }

        val png = ByteArrayOutputStream().also { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val keys = mapOf(GroupKind.ARTIST to t.artistId.toString(), GroupKind.ALBUM to t.albumId.toString(), GroupKind.FOLDER to TestMedia.FOLDER, GroupKind.PLAYLIST to list.toString())
        assertFalse(metadata.set(GroupKind.FOLDER, TestMedia.FOLDER, "texto".encodeToByteArray()))
        keys.forEach { (kind, key) -> assertTrue(metadata.set(kind, key, png)) }
        images().forEach { (kind, path) -> assertNotEquals("$kind", before[kind], path) }
        // La portada elegida para el álbum también llega a sus pistas.
        assertEquals(images()[GroupKind.ALBUM], mine().getValue("Tono MP3").artworkPath)

        keys.forEach { (kind, key) -> assertTrue(metadata.set(kind, key, null)); assertFalse(metadata.has(kind, key).first()) }
        assertEquals(before, images())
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
