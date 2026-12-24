package com.tonmeister.player

import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.playback.RepeatMode
import com.tonmeister.domain.player.MusicSource
import com.tonmeister.domain.spotify.SpotifyCatalog
import com.tonmeister.domain.spotify.SpotifyItem
import com.tonmeister.domain.spotify.SpotifyItem.Kind
import com.tonmeister.domain.spotify.SpotifyLink
import com.tonmeister.domain.spotify.SpotifyPage
import com.tonmeister.domain.spotify.SpotifyPlayback
import com.tonmeister.domain.spotify.SpotifyPlayer
import com.tonmeister.domain.spotify.SpotifyState
import com.tonmeister.domain.spotify.SpotifyTrack
import com.tonmeister.ui.R
import com.tonmeister.ui.nav.TopDestination
import com.tonmeister.ui.spotify.SpotifyActionsViewModel
import com.tonmeister.ui.spotify.SpotifyHome
import com.tonmeister.ui.spotify.SpotifyLibrary
import com.tonmeister.ui.spotify.SpotifyLibraryViewModel
import com.tonmeister.ui.spotify.SpotifyPane
import com.tonmeister.ui.spotify.SpotifyQueueScreen
import com.tonmeister.ui.spotify.SpotifyTrackSheet
import com.tonmeister.ui.theme.TonmeisterTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Biblioteca de Spotify con una cuenta simulada: no usa la red ni la aplicación de Spotify. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SpotifyLibraryTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val calls = mutableListOf<String>()

    private inner class Player(premium: Boolean = true) : SpotifyPlayer {
        override val state = MutableStateFlow(SpotifyState(configured = true, installed = true, loggedIn = true, link = SpotifyLink.CONNECTED, onDemand = premium))
        override val positionMs = flowOf(0L)
        override fun login() { calls += "login"; state.value = state.value.copy(session = state.value.session + 1) }
        override fun logout() = Unit
        override fun attach() = Unit
        override fun detach() = Unit
        override fun retry() = Unit
        override fun play(uri: String) { calls += "play $uri" }
        override fun playFrom(context: String, position: Int) { calls += "from $context $position" }
        override fun togglePlay() = Unit
        override fun next() = Unit
        override fun previous() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun setShuffle(on: Boolean) { calls += "shuffle $on"; playing { it.copy(shuffle = on) } }
        override fun setRepeat(mode: RepeatMode) { calls += "repeat $mode"; playing { it.copy(repeat = mode) } }
        override fun setSaved(saved: Boolean) { calls += "saved $saved"; playing { it.copy(track = it.track.copy(saved = saved)) } }
        override fun addToQueue(uri: String) { calls += "queue $uri" }
        override fun libraryChanged() { state.value = state.value.copy(changes = state.value.changes + 1) }
        fun playing(change: (SpotifyPlayback) -> SpotifyPlayback) { state.value = state.value.copy(playback = change(state.value.playback ?: sounding)) }
        override fun openInSpotify(uri: String?) { calls += "open $uri" }
        override fun dismissError() = Unit
    }

    private val sounding = SpotifyPlayback(
        SpotifyTrack(
            "spotify:track:s", "La que suena", "Artista", "Disco", 215_000, null,
            SpotifyItem(Kind.ALBUM, "al", "spotify:album:al", "Disco", null, null), SpotifyItem(Kind.ARTIST, "ar", "spotify:artist:ar", "Artista", null, null), saved = false,
        ),
        isPlaying = true, canSkipNext = true, canSkipPrevious = true, canSeek = true, canShuffle = true, canRepeatAll = true, canRepeatOne = true,
    )

    private class Catalog(var permitted: Boolean = true) : SpotifyCatalog {
        private fun item(kind: Kind, id: String, title: String, by: String, position: Int? = null) =
            SpotifyItem(kind, id, "spotify:${kind.name.lowercase()}:$id", title, by, null, if (kind == Kind.TRACK) 215_000 else null, position)
        private fun page(vararg items: SpotifyItem, next: Int? = null) = Remote.Success(SpotifyPage(items.toList(), next))
        override suspend fun search(query: String, kind: Kind, offset: Int) = page()
        override suspend fun artistAlbums(artist: SpotifyItem, offset: Int) = page()
        override suspend fun albumTracks(album: SpotifyItem, offset: Int) = page(item(Kind.TRACK, "a1", "Canción del álbum", "Artista", 0))
        override suspend fun saved(kind: Kind, offset: Int): Remote<SpotifyPage> = when {
            !permitted -> Remote.Failure(Remote.Reason.UNAUTHORIZED)
            kind == Kind.PLAYLIST -> page(item(kind, "p1", "Noche tranquila", "Mi cuenta"), item(kind, "p2", "Lista ajena", "Otra cuenta"))
            kind == Kind.ALBUM -> page(item(kind, "al", "Álbum guardado", "Artista · 1998"))
            offset == 0 -> page(item(kind, "t1", "Primera canción", "Artista · Disco"), next = 50)
            else -> page(item(kind, "t2", "Canción de la segunda página", "Artista · Disco"))
        }
        val added = mutableListOf<String>()
        override suspend fun queue(): Remote<SpotifyPage> = if (permitted) page(item(Kind.TRACK, "q", "La siguiente", "Artista")) else Remote.Failure(Remote.Reason.UNAUTHORIZED)
        override suspend fun addToPlaylist(playlist: SpotifyItem, trackUri: String): Remote<Unit> =
            if (playlist.id == "p2") Remote.Failure(Remote.Reason.UNAUTHORIZED) else Remote.Success(Unit).also { added += "${playlist.id} $trackUri" }
        override suspend fun playlistTracks(playlist: SpotifyItem, offset: Int): Remote<SpotifyPage> =
            if (playlist.id == "p2") Remote.Failure(Remote.Reason.UNAUTHORIZED) else page(item(Kind.TRACK, "x", "Dentro de la lista", "Artista", 4))
    }

    private fun s(@StringRes id: Int) = ui.activity.getString(id)
    private fun wait(m: SemanticsMatcher) = ui.waitUntilAtLeastOneExists(m, 10_000)
    private fun click(m: SemanticsMatcher) { wait(m); ui.onAllNodes(m).onFirst().performClick() }
    private fun show(content: @Composable () -> Unit) = ui.runOnUiThread {
        ui.activity.setContent { TonmeisterTheme { Surface(Modifier.safeDrawingPadding()) { content() } } }
    }

    @After fun restore() = runBlocking { TestLibrary.app.playerPrefs().setSource(MusicSource.LOCAL) }

    @Test fun playlists_canciones_y_albumes() {
        val vm = SpotifyLibraryViewModel(Catalog(), Player())
        show { SpotifyLibrary({}, vm) }
        click(hasText("Noche tranquila"))
        click(hasText("Dentro de la lista"))
        click(hasContentDescription(s(R.string.back)))
        click(hasText(s(R.string.tab_tracks)) and isSelectable())
        wait(hasText("Canción de la segunda página"))
        click(hasText("Primera canción"))
        click(hasText(s(R.string.tab_albums)) and isSelectable())
        click(hasText("Álbum guardado"))
        wait(hasText("Canción del álbum"))
        assertEquals(listOf("from spotify:playlist:p1 4", "play spotify:track:t1"), calls)
    }

    @Test fun una_cuenta_sin_premium_abre_la_cancion_en_spotify() {
        val vm = SpotifyLibraryViewModel(Catalog(), Player(premium = false))
        show { SpotifyLibrary({}, vm) }
        click(hasText(s(R.string.tab_tracks)) and isSelectable())
        click(hasText("Primera canción"))
        assertEquals(listOf("open spotify:track:t1"), calls)
    }

    @Test fun pide_permiso_una_vez_y_despues_carga() {
        val catalog = Catalog(permitted = false)
        val vm = SpotifyLibraryViewModel(catalog, Player())
        show { SpotifyLibrary({}, vm) }
        wait(hasText(s(R.string.spotify_permission)))
        catalog.permitted = true
        click(hasText(s(R.string.spotify_permission_action)))
        wait(hasText("Noche tranquila"))
        assertEquals(listOf("login"), calls)
    }

    @Test fun explica_que_una_playlist_ajena_no_se_puede_leer() {
        val vm = SpotifyLibraryViewModel(Catalog(), Player())
        show { SpotifyHome({}, vm) }
        click(hasText("Lista ajena"))
        wait(hasText(s(R.string.spotify_playlist_closed)))
        click(hasContentDescription(s(R.string.spotify_open)))
        assertEquals(listOf("open spotify:playlist:p2"), calls)
    }

    @Test fun el_reproductor_tiene_los_mandos_del_local_y_no_los_botones_retirados() {
        val player = Player().apply { playing { it } }
        show { SpotifyPane(player) }
        click(hasContentDescription(s(R.string.shuffle)))
        click(hasContentDescription(s(R.string.repeat_off)))
        click(hasContentDescription(s(R.string.repeat_all)))
        click(hasContentDescription(s(R.string.favorite_add)))
        wait(hasContentDescription(s(R.string.favorite_remove)))
        wait(hasContentDescription(s(R.string.position)))
        assertEquals(listOf("shuffle true", "repeat ALL", "repeat ONE", "saved true"), calls)
        ui.onNode(hasText(s(R.string.spotify_search))).assertDoesNotExist()
        ui.onNode(hasText(s(R.string.spotify_open))).assertDoesNotExist()
    }

    @Test fun el_menu_anade_a_la_cola_y_a_una_playlist_y_abre_el_album() {
        val player = Player().apply { playing { it } }
        val catalog = Catalog()
        val vm = SpotifyActionsViewModel(catalog, player)
        var open by mutableStateOf(true)
        val t = sounding.track
        show { if (open) SpotifyTrackSheet(t.item, t.uri, t.title, t.artist, { open = false }, listOfNotNull(t.albumItem, t.artistItem), { calls += "detail ${it.uri}" }, vm) }
        click(hasText(s(R.string.add_to_queue)))
        ui.waitUntil(5_000) { !open }
        open = true
        click(hasText(s(R.string.go_album)))
        ui.waitUntil(5_000) { !open }
        open = true
        click(hasText(s(R.string.spotify_add_to_playlist)))
        click(hasText("Lista ajena"))
        wait(hasText(s(R.string.spotify_add_failed)))
        click(hasText("Noche tranquila"))
        ui.waitUntil(5_000) { !open }
        assertEquals(listOf("queue spotify:track:s", "detail spotify:album:al"), calls)
        assertEquals(listOf("p1 spotify:track:s"), catalog.added)
        assertEquals(1, player.state.value.changes)
    }

    @Test fun la_cola_se_ve_y_pide_permiso_si_falta() {
        val catalog = Catalog(permitted = false)
        val vm = SpotifyActionsViewModel(catalog, Player().apply { playing { it } })
        show { SpotifyQueueScreen({}, vm) }
        wait(hasText(s(R.string.spotify_permission)))
        catalog.permitted = true
        click(hasText(s(R.string.spotify_permission_action)))
        wait(hasText("La siguiente"))
    }

    @Test fun el_acceso_rapido_es_comun_a_inicio_y_biblioteca() {
        fun source(id: Int) = hasText(s(id)) and isSelectable()
        click(source(R.string.source_spotify))
        click(hasText(s(TopDestination.LIBRARY.label)) and isSelectable())
        ui.waitUntilDoesNotExist(hasText(s(R.string.tab_folders)), 10_000)
        click(hasContentDescription(s(R.string.nav_search)))
        wait(hasTestTag("spotify_search"))
        click(hasContentDescription(s(R.string.back)))
        click(source(R.string.source_local))
        wait(hasText(s(R.string.tab_albums)) and hasClickAction())
        ui.onNode(source(R.string.source_local)).assertIsDisplayed()
    }
}
