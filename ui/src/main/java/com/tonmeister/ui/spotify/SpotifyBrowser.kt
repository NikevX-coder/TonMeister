package com.tonmeister.ui.spotify

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.spotify.SpotifyCatalog
import com.tonmeister.domain.spotify.SpotifyItem
import com.tonmeister.domain.spotify.SpotifyItem.Kind
import com.tonmeister.domain.spotify.SpotifyPlayer
import com.tonmeister.ui.R
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.common.SearchClearance
import com.tonmeister.ui.common.SectionTitle
import com.tonmeister.ui.common.formatDuration
import com.tonmeister.ui.metadata.remoteMessage
import com.tonmeister.ui.player.Selector
import com.tonmeister.ui.theme.ItemTitle
import com.tonmeister.ui.theme.TechnicalText
import com.tonmeister.ui.theme.TmColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class SpotifyResults(
    val items: List<SpotifyItem> = emptyList(), val nextOffset: Int? = null, val loading: Boolean = false, val failure: Remote.Reason? = null,
)

/** Una lista que se puede pedir a Spotify. */
sealed interface SpotifyList {
    data class Search(val query: String, val kind: Kind) : SpotifyList
    data class Saved(val kind: Kind) : SpotifyList
    data class Inside(val parent: SpotifyItem) : SpotifyList
    data object Queue : SpotifyList
}

/** Listas de Spotify con paginación. Solo en memoria, y se olvidan al cambiar de cuenta. */
abstract class SpotifyBrowser(private val catalog: SpotifyCatalog, val spotify: SpotifyPlayer) : ViewModel() {
    private val _lists = MutableStateFlow(emptyMap<SpotifyList, SpotifyResults>())
    val lists = _lists.asStateFlow()
    private val jobs = HashMap<SpotifyList, Job>()

    /** Elementos abiertos, uno dentro de otro. */
    val path = MutableStateFlow(emptyList<SpotifyItem>())
    fun open(item: SpotifyItem) { path.value += item }
    fun up() { path.value = path.value.dropLast(1) }

    init {
        viewModelScope.launch {
            spotify.state.map { it.loggedIn to it.session }.distinctUntilChanged().drop(1).collect {
                jobs.values.forEach(Job::cancel)
                jobs.clear()
                path.value = emptyList()
                _lists.value = emptyMap()
            }
        }
        // Lo guardado o añadido desde la aplicación debe verse al volver a su lista.
        viewModelScope.launch {
            spotify.state.map { it.changes }.distinctUntilChanged().drop(1).collect {
                _lists.value = _lists.value.filterKeys { it != SpotifyList.Saved(Kind.TRACK) && (it as? SpotifyList.Inside)?.parent?.kind != Kind.PLAYLIST }
            }
        }
    }

    /** Pide la primera página si aún no se ha pedido. */
    fun ensure(list: SpotifyList) { if (list !in _lists.value) load(list, 0) }

    /** Vuelve a pedir la primera página sin vaciar antes lo que se ve. */
    fun refresh(list: SpotifyList) { jobs[list]?.cancel(); load(list, 0) }

    fun more(list: SpotifyList) {
        val r = _lists.value[list] ?: return
        if (!r.loading && r.failure == null) r.nextOffset?.let { load(list, it) }
    }

    fun retry(list: SpotifyList) = load(list, _lists.value[list]?.nextOffset ?: 0)

    private fun load(list: SpotifyList, offset: Int) {
        put(list) { it.copy(loading = true, failure = null) }
        jobs[list] = viewModelScope.launch {
            val page = when (list) {
                is SpotifyList.Search -> catalog.search(list.query, list.kind, offset)
                is SpotifyList.Saved -> catalog.saved(list.kind, offset)
                SpotifyList.Queue -> catalog.queue()
                is SpotifyList.Inside -> when (list.parent.kind) {
                    Kind.ARTIST -> catalog.artistAlbums(list.parent, offset)
                    Kind.PLAYLIST -> catalog.playlistTracks(list.parent, offset)
                    else -> catalog.albumTracks(list.parent, offset)
                }
            }
            put(list) {
                when (page) {
                    is Remote.Success -> SpotifyResults((if (offset == 0) emptyList() else it.items) + page.value.items, page.value.nextOffset)
                    is Remote.Failure -> it.copy(loading = false, failure = page.reason)
                    Remote.NotFound -> it.copy(loading = false, nextOffset = null)
                }
            }
        }
    }

    private fun put(list: SpotifyList, change: (SpotifyResults) -> SpotifyResults) {
        _lists.value += list to change(_lists.value[list] ?: SpotifyResults())
    }
}

@OptIn(FlowPreview::class)
@HiltViewModel
class SpotifySearchViewModel @Inject constructor(catalog: SpotifyCatalog, spotify: SpotifyPlayer) : SpotifyBrowser(catalog, spotify) {
    val query = MutableStateFlow("")
    val kind = MutableStateFlow(Kind.TRACK)
    val settled = query.debounce(500).map { it.trim() }.distinctUntilChanged()
}

@HiltViewModel
class SpotifyLibraryViewModel @Inject constructor(catalog: SpotifyCatalog, spotify: SpotifyPlayer) : SpotifyBrowser(catalog, spotify) {
    val kind = MutableStateFlow(Kind.PLAYLIST)
}

/** Lo que se puede hacer con una canción: ver la cola y añadirla a una playlist. */
@HiltViewModel
class SpotifyActionsViewModel @Inject constructor(private val catalog: SpotifyCatalog, spotify: SpotifyPlayer) : SpotifyBrowser(catalog, spotify) {
    private val _failed = MutableStateFlow(false)
    val failed = _failed.asStateFlow()
    fun clear() { _failed.value = false }

    fun add(playlist: SpotifyItem, trackUri: String, onDone: () -> Unit) = viewModelScope.launch {
        _failed.value = false
        if (catalog.addToPlaylist(playlist, trackUri) is Remote.Success) {
            spotify.libraryChanged()
            onDone()
        } else _failed.value = true
    }
}

@HiltViewModel
class SpotifyDetailViewModel @Inject constructor(catalog: SpotifyCatalog, spotify: SpotifyPlayer) : SpotifyBrowser(catalog, spotify)

/** Álbum o artista abierto desde el reproductor. */
@Composable
fun SpotifyDetailScreen(item: SpotifyItem, onBack: () -> Unit, vm: SpotifyDetailViewModel = hiltViewModel()) {
    val path by vm.path.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().testTag("spotify_detail")) { Opened(vm, path.lastOrNull() ?: item, if (path.isEmpty()) onBack else vm::up) }
}

@Composable
fun SpotifySearchScreen(onBack: () -> Unit, vm: SpotifySearchViewModel = hiltViewModel()) {
    val path by vm.path.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().imePadding().testTag("spotify_search")) {
        if (path.isNotEmpty()) return@Column Opened(vm, path.last())
        val query by vm.query.collectAsStateWithLifecycle()
        val settled by vm.settled.collectAsStateWithLifecycle("")
        val kind by vm.kind.collectAsStateWithLifecycle()
        OutlinedTextField(
            query, { vm.query.value = it }, Modifier.fillMaxWidth().padding(16.dp), singleLine = true, placeholder = { Text(stringResource(R.string.spotify_search)) },
            leadingIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } },
            trailingIcon = { if (query.isNotEmpty()) IconButton({ vm.query.value = "" }) { Icon(Icons.Outlined.Close, stringResource(R.string.close)) } },
        )
        Selector(
            listOf(Kind.TRACK to R.string.tab_tracks, Kind.ARTIST to R.string.tab_artists, Kind.ALBUM to R.string.tab_albums),
            kind, { vm.kind.value = it }, Modifier.padding(horizontal = 16.dp),
        )
        if (settled.isNotEmpty()) Listing(vm, SpotifyList.Search(settled, kind))
    }
}

/** Biblioteca de la cuenta: playlists, canciones y álbumes guardados. */
@Composable
fun SpotifyLibrary(onConnect: @Composable () -> Unit, vm: SpotifyLibraryViewModel = hiltViewModel()) {
    val state by vm.spotify.state.collectAsStateWithLifecycle()
    val path by vm.path.collectAsStateWithLifecycle()
    val kind by vm.kind.collectAsStateWithLifecycle()
    if (!state.loggedIn) return onConnect()
    Column(Modifier.fillMaxSize().testTag("spotify_library")) {
        if (path.isNotEmpty()) return@Column Opened(vm, path.last())
        Selector(
            listOf(Kind.PLAYLIST to R.string.spotify_playlists, Kind.TRACK to R.string.tab_tracks, Kind.ALBUM to R.string.tab_albums),
            kind, { vm.kind.value = it }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        Listing(vm, SpotifyList.Saved(kind))
    }
}

/** Resumen de la cuenta para Inicio. */
@Composable
fun SpotifyHome(onConnect: @Composable () -> Unit, vm: SpotifyLibraryViewModel = hiltViewModel()) {
    val state by vm.spotify.state.collectAsStateWithLifecycle()
    val path by vm.path.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()
    if (!state.loggedIn) return onConnect()
    if (path.isNotEmpty()) return Column(Modifier.fillMaxSize()) { Opened(vm, path.last()) }
    val shelves = listOf(Kind.PLAYLIST to R.string.spotify_playlists, Kind.TRACK to R.string.spotify_liked, Kind.ALBUM to R.string.tab_albums)
    val select = selection(vm, null)
    Column(Modifier.fillMaxSize().testTag("spotify_home").verticalScroll(rememberScrollState()).padding(bottom = SearchClearance)) {
        val failed = shelves.firstNotNullOfOrNull { (k, _) -> lists[SpotifyList.Saved(k)]?.takeIf { it.failure != null && it.items.isEmpty() }?.let { k to it.failure!! } }
        if (failed != null) Failure(vm, SpotifyList.Saved(failed.first), failed.second)
        shelves.forEach { (kind, title) ->
            val list = SpotifyList.Saved(kind)
            LaunchedEffect(list, lists[list] == null) { vm.ensure(list) }
            val r = lists[list] ?: SpotifyResults(loading = true)
            if (r.items.isEmpty() && !r.loading) return@forEach
            SectionTitle(stringResource(title))
            if (r.items.isEmpty()) Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp) }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                itemsIndexed(r.items, { i, it -> "$i${it.uri}" }) { i, item ->
                    if (i == r.items.lastIndex) LaunchedEffect(r.nextOffset) { vm.more(list) }
                    CoverTile(item, Modifier.size(176.dp), Modifier.width(176.dp)) { select(item) }
                }
            }
        }
        if (failed == null) Attribution(state.controls.choose)
    }
}

/** Abre un grupo o reproduce una canción; sin permiso para elegirla, la abre en Spotify. */
@Composable
private fun selection(vm: SpotifyBrowser, parent: SpotifyItem?): (SpotifyItem) -> Unit {
    val state by vm.spotify.state.collectAsStateWithLifecycle()
    val choose = state.controls.choose
    return { item ->
        val position = item.position
        when {
            item.kind != Kind.TRACK -> vm.open(item)
            !choose -> vm.spotify.openInSpotify(item.uri)
            parent != null && position != null -> vm.spotify.playFrom(parent.uri, position)
            else -> vm.spotify.play(item.uri)
        }
    }
}

@Composable
private fun Attribution(choose: Boolean) = Text(
    stringResource(if (choose) R.string.spotify_attribution else R.string.spotify_attribution_open),
    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText,
)

@Composable
private fun Opened(vm: SpotifyBrowser, parent: SpotifyItem, onUp: () -> Unit = vm::up) {
    val state by vm.spotify.state.collectAsStateWithLifecycle()
    BackHandler(onBack = onUp)
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onUp) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
        Text(parent.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (state.controls.choose) IconButton({ vm.spotify.play(parent.uri) }) { Icon(Icons.Filled.PlayArrow, stringResource(R.string.play)) }
        IconButton({ vm.spotify.openInSpotify(parent.uri) }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.spotify_open)) }
    }
    Listing(vm, SpotifyList.Inside(parent))
}

@Composable
private fun Listing(vm: SpotifyBrowser, list: SpotifyList) {
    val lists by vm.lists.collectAsStateWithLifecycle()
    val state by vm.spotify.state.collectAsStateWithLifecycle()
    LaunchedEffect(list, lists[list] == null) { vm.ensure(list) }
    val r = lists[list] ?: SpotifyResults(loading = true)
    val parent = (list as? SpotifyList.Inside)?.parent
    val select = selection(vm, parent)
    var menu by remember { mutableStateOf<SpotifyItem?>(null) }
    menu?.let { t -> SpotifyTrackSheet(t, t.uri, t.title, t.subtitle, { menu = null }) }
    Column(Modifier.fillMaxSize()) {
        Attribution(state.controls.choose)
        val grid = r.items.firstOrNull()?.kind.let { it == Kind.PLAYLIST || it == Kind.ALBUM }
        LazyVerticalGrid(
            if (grid) GridCells.Adaptive(150.dp) else GridCells.Fixed(1), Modifier.weight(1f),
            contentPadding = PaddingValues(start = if (grid) 16.dp else 0.dp, end = if (grid) 16.dp else 0.dp, bottom = SearchClearance),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(if (grid) 20.dp else 0.dp),
        ) {
            itemsIndexed(r.items, { i, it -> "$i${it.uri}" }) { i, item ->
                if (i == r.items.lastIndex) LaunchedEffect(r.nextOffset) { vm.more(list) }
                if (grid) CoverTile(item, Modifier.fillMaxWidth().aspectRatio(1f)) { select(item) }
                else ResultRow(item, state.playback?.track?.uri == item.uri, if (item.kind == Kind.TRACK) ({ menu = item }) else null) { select(item) }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                val failure = r.failure
                when {
                    r.loading -> Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp) }
                    failure != null -> Failure(vm, list, failure)
                    r.items.isEmpty() && parent?.kind == Kind.PLAYLIST -> EmptyState(stringResource(R.string.spotify_playlist_closed), stringResource(R.string.spotify_playlist_closed_hint))
                    r.items.isEmpty() -> EmptyState(stringResource(if (list is SpotifyList.Search) R.string.spotify_no_results else R.string.empty_list))
                }
            }
        }
    }
}

@Composable
internal fun Failure(vm: SpotifyBrowser, list: SpotifyList, reason: Remote.Reason) = when {
    reason != Remote.Reason.UNAUTHORIZED -> EmptyState(remoteMessage(reason)) { TextButton({ vm.retry(list) }) { Text(stringResource(R.string.spotify_retry)) } }
    list is SpotifyList.Inside && list.parent.kind == Kind.PLAYLIST -> EmptyState(stringResource(R.string.spotify_playlist_closed), stringResource(R.string.spotify_playlist_closed_hint))
    // Las cuentas conectadas antes de existir esta sección no concedieron el permiso para leerla.
    list is SpotifyList.Saved || list is SpotifyList.Queue -> EmptyState(stringResource(R.string.spotify_permission), stringResource(R.string.spotify_permission_hint)) {
        TextButton(vm.spotify::login) { Text(stringResource(R.string.spotify_permission_action)) }
    }
    else -> EmptyState(stringResource(R.string.spotify_err_not_authorized)) { TextButton(vm.spotify::login) { Text(stringResource(R.string.spotify_connect)) } }
}

@Composable
private fun Cover(item: SpotifyItem, modifier: Modifier) = AsyncImage(
    // Solo en memoria: Spotify no permite conservar sus imágenes. Entera, sin recortes.
    ImageRequest.Builder(LocalContext.current).data(item.imageUrl).diskCachePolicy(CachePolicy.DISABLED).build(),
    null, modifier.clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Fit,
)

@Composable
private fun CoverTile(item: SpotifyItem, cover: Modifier, modifier: Modifier = Modifier, onClick: () -> Unit) = Column(modifier.clickable(onClick = onClick)) {
    Cover(item, cover)
    Text(item.title, Modifier.padding(top = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = ItemTitle)
    item.subtitle?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText) }
}

@Composable
internal fun ResultRow(item: SpotifyItem, current: Boolean, onMore: (() -> Unit)? = null, onClick: (() -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Cover(item, Modifier.size(48.dp))
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, color = if (current) TmColors.Cyan else TmColors.White)
        item.subtitle?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText) }
    }
    item.durationMs?.let { Text(formatDuration(it), style = TechnicalText, color = TmColors.GrayText) }
    if (onMore != null) IconButton(onMore) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more_options), tint = TmColors.GrayText) }
}
