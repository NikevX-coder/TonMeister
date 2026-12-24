package com.tonmeister.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tonmeister.domain.library.LibraryRepository
import com.tonmeister.domain.library.LibraryScanner
import com.tonmeister.domain.library.PlaylistRepository
import com.tonmeister.domain.library.TextNormalizer
import com.tonmeister.domain.metadata.MetadataRepository
import com.tonmeister.domain.metadata.OnlineSettingsRepository
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.model.Album
import com.tonmeister.domain.model.Artist
import com.tonmeister.domain.model.GroupKind
import com.tonmeister.domain.model.Track
import com.tonmeister.domain.playback.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Null mientras carga; una lista vacía significa que de verdad no hay elementos. */
private fun <T> Flow<T>.loading(vm: ViewModel) = stateIn(vm.viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

/** Estado del reproductor y acciones sobre pistas, compartido por todas las pantallas. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppViewModel @Inject constructor(
    val player: PlaybackController,
    private val library: LibraryRepository,
    private val playlistRepo: PlaylistRepository,
    private val scanner: LibraryScanner,
) : ViewModel() {
    val scan = scanner.state
    val playlists = playlistRepo.playlists.loading(this)
    val currentTrack = player.state.map { it.current?.trackId }.distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else library.track(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun rescan(full: Boolean = false) = scanner.requestScan(full)
    /** Falso si el proveedor de archivos no concede acceso permanente. */
    suspend fun addFolder(uri: String): Boolean = try {
        scanner.addFolder(uri)
        true
    } catch (_: SecurityException) {
        false
    }
    fun toggleFavorite(track: Track) = viewModelScope.launch { library.setFavorite(track.id, !track.favorite) }
    fun addToPlaylist(playlistId: Long, tracks: List<Track>) = viewModelScope.launch { playlistRepo.add(playlistId, tracks.map { it.id }) }
    fun createPlaylist(name: String, tracks: List<Track> = emptyList()) = viewModelScope.launch {
        val id = playlistRepo.create(name)
        if (tracks.isNotEmpty()) playlistRepo.add(id, tracks.map { it.id })
    }
}

@HiltViewModel
class LibraryViewModel @Inject constructor(library: LibraryRepository) : ViewModel() {
    val tracks = library.tracks.loading(this)
    val artists = library.artists.loading(this)
    val albums = library.albums.loading(this)
    val genres = library.genres.loading(this)
    val folders = library.folders.loading(this)
    val favorites = library.favorites.loading(this)
    val duplicates = library.duplicates.loading(this)
    val recentlyPlayed = library.recentlyPlayed.loading(this)
    val recentlyAdded = library.recentlyAdded.loading(this)
    val mostPlayed = library.mostPlayed.loading(this)
}

data class SearchResults(val query: String, val tracks: List<Track>, val albums: List<Album>, val artists: List<Artist>) {
    val isEmpty get() = tracks.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(library: LibraryRepository, private val saved: SavedStateHandle) : ViewModel() {
    val query = saved.getStateFlow("q", "")
    fun setQuery(text: String) { saved["q"] = text }

    private val index = library.tracks.map { list ->
        list.map { it to TextNormalizer.key(listOfNotNull(it.title, it.artist, it.album, it.albumArtist, it.genre).joinToString(" ")) }
    }

    /** Todas las palabras deben aparecer, en cualquier orden y sin distinguir acentos. */
    val results = combine(query.debounce(120), index, library.albums, library.artists) { q, tracks, albums, artists ->
        val words = TextNormalizer.key(q).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return@combine null
        fun matches(key: String) = words.all { it in key }
        SearchResults(
            q.trim(),
            tracks.filter { matches(it.second) }.map { it.first }.take(200),
            albums.filter { matches(TextNormalizer.key("${it.title} ${it.artist.orEmpty()}")) }.take(20),
            artists.filter { matches(TextNormalizer.key(it.name)) }.take(20),
        )
    }.flowOn(Dispatchers.Default).loading(this)
}

/** [entryIds] solo existe en las listas de reproducción, donde una pista puede repetirse. */
data class DetailContent(
    val title: String,
    val subtitle: String?,
    val artwork: String?,
    val tracks: List<Track>,
    val entryIds: List<Long>? = null,
)

@HiltViewModel
class DetailViewModel @Inject constructor(
    saved: SavedStateHandle,
    library: LibraryRepository,
    private val playlists: PlaylistRepository,
    private val metadata: MetadataRepository,
    online: OnlineSettingsRepository,
) : ViewModel() {
    val kind = GroupKind.valueOf(checkNotNull(saved["kind"]))
    val arg: String = checkNotNull(saved["arg"])
    private val id get() = arg.toLong()

    val content = when (kind) {
        GroupKind.ALBUM -> combine(library.album(id), library.tracksByAlbum(id)) { a, t ->
            DetailContent(a?.title.orEmpty(), listOfNotNull(a?.artist, a?.year?.toString()).joinToString(" · "), a?.artworkPath, t)
        }
        GroupKind.ARTIST -> combine(library.artist(id), library.tracksByArtist(id)) { a, t ->
            DetailContent(a?.name.orEmpty(), null, a?.imagePath, t)
        }
        GroupKind.GENRE -> combine(library.genres, library.tracksByGenre(arg)) { g, t -> DetailContent(arg, null, g.find { it.name == arg }?.artworkPath, t) }
        GroupKind.FOLDER -> combine(library.folders, library.tracksByFolder(arg)) { f, t ->
            DetailContent(arg.substringAfterLast('/'), arg, f.find { it.name == arg }?.artworkPath, t)
        }
        GroupKind.PLAYLIST -> combine(playlists.playlist(id), playlists.entries(id)) { p, e ->
            DetailContent(p?.name.orEmpty(), null, p?.artworkPath, e.map { it.track }, e.map { it.entryId })
        }
    }.loading(this)

    val canFetchPhoto = online.settings.map { kind == GroupKind.ARTIST && it.audioDb && it.hasAudioDbKey }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val photoResult = MutableStateFlow<Remote<Unit>?>(null)
    fun fetchPhoto() = viewModelScope.launch { content.value?.let { photoResult.value = metadata.fetchArtistImage(id, it.title) } }

    fun rename(name: String) = viewModelScope.launch { playlists.rename(id, name) }
    fun delete() = viewModelScope.launch { playlists.delete(id) }
    fun removeEntry(entryId: Long) = viewModelScope.launch { playlists.removeEntry(entryId) }
    fun move(from: Int, to: Int) = viewModelScope.launch { playlists.move(id, from, to) }
}
