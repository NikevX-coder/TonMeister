package com.tonmeister.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tonmeister.data.db.TonmeisterDatabase
import com.tonmeister.data.db.TrackEntity
import com.tonmeister.data.library.ArtworkStore
import com.tonmeister.data.library.LibraryRepositoryImpl
import com.tonmeister.data.library.PlaylistRepositoryImpl
import com.tonmeister.data.library.TrackLinker
import com.tonmeister.data.online.EmbeddedLyricsReader
import com.tonmeister.data.online.LyricsRepositoryImpl
import com.tonmeister.data.online.MetadataRepositoryImpl
import com.tonmeister.data.online.OnlineSettingsRepositoryImpl
import com.tonmeister.data.online.RoomResponseCache
import com.tonmeister.data.online.SecretBox
import com.tonmeister.data.online.SpotifyTokenStoreImpl
import com.tonmeister.data.prefs.PlayerPreferencesImpl
import com.tonmeister.data.prefs.QueueStoreImpl
import com.tonmeister.domain.player.MusicSource
import com.tonmeister.domain.player.PlayerPrefs
import com.tonmeister.domain.player.PlayerView
import com.tonmeister.domain.spotify.SpotifyTokens
import com.tonmeister.domain.lyrics.LyricsCandidate
import com.tonmeister.domain.lyrics.LyricsLookup
import com.tonmeister.domain.lyrics.LyricsProvider
import com.tonmeister.domain.lyrics.LyricsSource
import com.tonmeister.domain.metadata.ArtistImageProvider
import com.tonmeister.domain.metadata.CoverProvider
import com.tonmeister.domain.metadata.MetadataCandidate
import com.tonmeister.domain.metadata.MetadataEdit
import com.tonmeister.domain.metadata.MetadataProvider
import com.tonmeister.domain.metadata.Provider
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.metadata.TrackQuery
import com.tonmeister.domain.playback.RepeatMode
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Repositorios reales sobre una base en memoria; los proveedores de Internet son dobles de prueba. */
@RunWith(AndroidJUnit4::class)
class RepositoriesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, TonmeisterDatabase::class.java).build()
    private val prefsFile = File(context.cacheDir, "${UUID.randomUUID()}.preferences_pb")
    private val store = PreferenceDataStoreFactory.create { prefsFile }
    private val library = LibraryRepositoryImpl(db.library())
    private val playlists = PlaylistRepositoryImpl(db.playlists())
    private val linker = TrackLinker(db.scan())
    private val settings = OnlineSettingsRepositoryImpl(store, db.online(), SecretBox())

    private var calls = 0
    private var metadataReply: Remote<List<MetadataCandidate>> = Remote.NotFound
    private var lyricsReply: Remote<List<LyricsCandidate>> = Remote.NotFound
    private val metadata = MetadataRepositoryImpl(
        db, db.online(), linker, ArtworkStore(context, db.scan()), settings,
        object : MetadataProvider { override suspend fun search(query: TrackQuery) = metadataReply.also { calls++ } },
        object : CoverProvider { override suspend fun cover(releaseId: String) = Remote.Success("no es una imagen".encodeToByteArray()).also { calls++ } },
        object : ArtistImageProvider { override suspend fun artistImage(artist: String) = Remote.NotFound.also { calls++ } },
    )
    private val lyrics = LyricsRepositoryImpl(
        db.online(), EmbeddedLyricsReader(context), settings,
        object : LyricsProvider { override suspend fun search(query: TrackQuery) = lyricsReply.also { calls++ } },
    )

    @After fun close() {
        db.close()
        prefsFile.delete()
    }

    private suspend fun track(name: String, artist: String? = "Artista", album: String? = "Disco", folder: String = "f"): Long {
        val id = db.scan().insert(
            TrackEntity(
                uri = "file:///no/existe/$folder/$name", source = "mediastore", path = "$folder/$name", fileName = name, folder = folder,
                title = name, artist = artist, album = album, albumArtist = null, genre = "Rock", year = 1999, trackNumber = null, discNumber = null,
                durationMs = 200_000, container = null, codec = null, bitrate = null, sampleRate = null, bitDepth = null, channels = null,
                sizeBytes = 1, dateModified = 1, dateAdded = 1,
            ),
        )
        linker.relink(listOf(id))
        return id
    }

    private suspend fun get(id: Long) = library.track(id).first()!!

    @Test fun editar_reagrupa_la_pista_y_revertir_recupera_las_etiquetas() = runBlocking {
        val a = track("Uno")
        val b = track("Dos")
        val before = get(a)
        metadata.saveEdit(a, MetadataEdit("Uno", "Otro artista", "  ", null, "Rock", 1999))
        val edited = get(a)
        assertEquals("Otro artista", edited.artist)
        // Un campo vacío no borra la etiqueta: vuelve a la original.
        assertEquals("Disco", edited.album)
        assertNotEquals(before.artistId, edited.artistId)
        assertEquals(listOf("Artista", "Otro artista"), library.artists.first().map { it.name })
        assertNull(db.online().getOverride(a)!!.title)
        metadata.revert(a)
        assertEquals(before, get(a))
        assertEquals(listOf("Artista"), library.artists.first().map { it.name })
        assertEquals("Artista", get(b).artist)
    }

    @Test fun las_listas_conservan_orden_repeticiones_y_pistas_ausentes() = runBlocking {
        val ids = listOf(track("a"), track("b"), track("c"))
        val list = playlists.create("  Mi lista ")
        playlists.add(list, ids + ids[0])
        db.scan().setAvailable(listOf(ids[1]), false)
        suspend fun titles() = playlists.entries(list).first().map { it.track.title }
        assertEquals(listOf("a", "c", "a"), titles())
        playlists.move(list, 0, 1)
        assertEquals(listOf("c", "a", "a"), titles())
        db.scan().setAvailable(listOf(ids[1]), true)
        assertEquals(listOf("c", "b", "a", "a"), titles())
        playlists.removeEntry(playlists.entries(list).first()[2].entryId)
        assertEquals(listOf("c", "b", "a"), titles())
        assertEquals("Mi lista", playlists.playlist(list).first()!!.name)
        playlists.delete(list)
        assertEquals(3, library.tracks.first().size)
    }

    @Test fun historial_y_favoritos() = runBlocking {
        val ids = listOf(track("a"), track("b"))
        library.recordPlayback(ids[0], 10, 1)
        library.recordPlayback(ids[0], 20, 1)
        library.recordPlayback(ids[1], 30, 1)
        assertEquals(listOf("b", "a"), library.recentlyPlayed.first().map { it.title })
        assertEquals(listOf("a", "b"), library.mostPlayed.first().map { it.title })
        library.setFavorite(ids[1], true)
        assertTrue(get(ids[1]).favorite)
        library.setFavorite(ids[1], false)
        assertTrue(library.favorites.first().isEmpty())
        library.clearHistory()
        assertTrue(library.recentlyPlayed.first().isEmpty())
    }

    @Test fun la_cola_se_recupera_y_su_indice_se_ajusta() = runBlocking {
        val queue = QueueStoreImpl(store, db.queue())
        assertNull(queue.load())
        val ids = listOf(track("a"), track("b"))
        queue.saveQueue(ids + ids[0])
        queue.savePosition(2, 1_234)
        queue.saveModes(true, RepeatMode.ALL)
        with(queue.load()!!) {
            assertEquals(ids + ids[0], trackIds)
            assertEquals(listOf<Any>(2, 1_234L, true, RepeatMode.ALL), listOf(index, positionMs, shuffle, repeat))
        }
        queue.saveQueue(ids)
        assertEquals(1, queue.load()!!.index)
    }

    @Test fun con_los_servicios_apagados_no_se_consulta_nada() = runBlocking {
        val t = get(track("a"))
        assertEquals(Remote.Failure(Remote.Reason.DISABLED), metadata.findCandidates(t))
        assertEquals(Remote.Failure(Remote.Reason.DISABLED), metadata.fetchCover(t.id, "x"))
        assertEquals(Remote.Failure(Remote.Reason.DISABLED), metadata.fetchArtistImage(1, "x"))
        assertEquals(LyricsLookup.Failed(Remote.Reason.DISABLED), lyrics.load(t))
        assertEquals(LyricsLookup.Failed(Remote.Reason.DISABLED), lyrics.searchOnline(t))
        assertEquals(0, calls)
    }

    @Test fun los_candidatos_se_proponen_y_solo_se_aplican_al_elegir() = runBlocking {
        settings.setEnabled(Provider.MUSICBRAINZ, true)
        settings.setEnabled(Provider.COVER_ART_ARCHIVE, true)
        val t = get(track("Canción"))
        fun candidate(id: String, artist: String) =
            MetadataCandidate(Provider.MUSICBRAINZ, id, "Canción", artist, "Álbum real", artist, 1984, 200_000, "rel", null)
        metadataReply = Remote.Success(listOf(candidate("1", "Nada que ver"), candidate("2", "Artista")))
        val found = (metadata.findCandidates(t) as Remote.Success).value
        assertEquals("2", found.first().candidate.recordingId)
        assertEquals(t, get(t.id))
        metadata.applyCandidate(t.id, found.first().candidate)
        assertEquals(1984, get(t.id).year)
        assertEquals("musicbrainz", metadata.metadata(t.id).first()!!.overrideSource)
        assertEquals("Rock", get(t.id).genre)
        // Una respuesta que no es una imagen se rechaza y no deja portada.
        assertEquals(Remote.Failure(Remote.Reason.INVALID_RESPONSE), metadata.fetchCover(t.id, "rel"))
        assertNull(get(t.id).artworkPath)
        metadataReply = Remote.Failure(Remote.Reason.OFFLINE)
        assertEquals(metadataReply, metadata.findCandidates(t))
    }

    @Test fun la_letra_dudosa_la_elige_el_usuario() = runBlocking {
        settings.setEnabled(Provider.LRCLIB, true)
        val t = get(track("Canción"))
        fun option(id: String, artist: String, ms: Long) = LyricsCandidate(id, "Canción", artist, null, ms, false, "la", "[00:01.00]la\n[00:02.00]le")
        lyricsReply = Remote.Success(listOf(option("1", "Artista", 260_000)))
        val doubtful = lyrics.load(t) as LyricsLookup.Ambiguous
        assertNull(lyrics.lyrics(t.id).first())
        lyrics.choose(t.id, doubtful.options.single())
        assertFalse(lyrics.lyrics(t.id).first()!!.verified)
        lyrics.delete(t.id)

        lyricsReply = Remote.Success(listOf(option("1", "Artista", 260_000), option("2", "Artista", 200_500)))
        assertEquals(LyricsLookup.Found, lyrics.load(t))
        with(lyrics.lyrics(t.id).first()!!) {
            assertTrue(verified)
            assertEquals(LyricsSource.LRCLIB, source)
            assertEquals(2, synced.size)
        }
        val before = calls
        // Ya guardada: sirve sin conexión y sin repetir la consulta.
        lyricsReply = Remote.Failure(Remote.Reason.OFFLINE)
        assertEquals(LyricsLookup.Found, lyrics.load(t))
        assertEquals(before, calls)
        lyrics.setOffset(t.id, -250)
        assertEquals(-250L, lyrics.lyrics(t.id).first()!!.offsetMs)
        lyrics.saveManual(t.id, "texto\nsimple")
        assertEquals(LyricsSource.USER, lyrics.lyrics(t.id).first()!!.source)
    }

    @Test fun la_cache_distingue_caducado_y_recuerda_lo_no_encontrado() = runBlocking {
        val cache = RoomResponseCache(db.online())
        cache.put(Provider.LRCLIB, "k", null, 60_000)
        cache.put(Provider.MUSICBRAINZ, "k", "{}", -1)
        assertEquals(null to false, cache.get(Provider.LRCLIB, "k")!!.let { it.body to it.expired })
        assertEquals("{}" to true, cache.get(Provider.MUSICBRAINZ, "k")!!.let { it.body to it.expired })
        settings.clearCache()
        assertNull(cache.get(Provider.LRCLIB, "k"))
    }

    @Test fun la_clave_de_API_se_guarda_cifrada() = runBlocking {
        settings.setAudioDbKey(" clave-de-prueba ")
        assertTrue(settings.settings.first().hasAudioDbKey)
        assertEquals("clave-de-prueba", settings.audioDbKey())
        assertFalse("clave-de-prueba" in prefsFile.readBytes().decodeToString())
        val box = SecretBox()
        assertNotEquals(box.encrypt("x"), box.encrypt("x"))
        assertNull(box.decrypt("AAAA"))
        assertNull(box.decrypt(box.encrypt("x").reversed()))
        settings.setAudioDbKey(null)
        assertFalse(settings.settings.first().hasAudioDbKey)
    }

    @Test fun las_credenciales_de_Spotify_se_guardan_cifradas_y_se_borran(): Unit = runBlocking {
        val tokens = SpotifyTokenStoreImpl(store, SecretBox())
        assertFalse(tokens.loggedIn.first())
        tokens.save(SpotifyTokens("acceso-de-prueba", "refresco-de-prueba", 42))
        assertTrue(tokens.loggedIn.first())
        val saved = tokens.load()!!
        assertEquals(listOf("acceso-de-prueba", "refresco-de-prueba", 42L), listOf(saved.access, saved.refresh, saved.expiresAtMs))
        fun raw() = prefsFile.readBytes().decodeToString()
        assertFalse("de-prueba" in raw())
        tokens.save(null)
        assertFalse(tokens.loggedIn.first())
        assertNull(tokens.load())
        assertFalse("spotify" in raw())
    }

    @Test fun el_modo_la_fuente_y_la_sensibilidad_se_recuerdan(): Unit = runBlocking {
        val prefs = PlayerPreferencesImpl(store)
        assertEquals(PlayerPrefs(), prefs.prefs.first())
        prefs.setSource(MusicSource.SPOTIFY)
        prefs.setView(PlayerView.SPECTRUM)
        prefs.setSpectrumSensitivity(1.4f)
        assertEquals(PlayerPrefs(MusicSource.SPOTIFY, PlayerView.SPECTRUM, 1f), PlayerPreferencesImpl(store).prefs.first())
    }
}
