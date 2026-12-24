package com.tonmeister.ui.library

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.model.Album
import com.tonmeister.domain.model.Artist
import com.tonmeister.domain.model.DuplicateReason
import com.tonmeister.domain.model.GroupKind
import com.tonmeister.domain.model.Track
import com.tonmeister.domain.player.MusicSource
import com.tonmeister.ui.AppViewModel
import com.tonmeister.ui.LibraryViewModel
import com.tonmeister.ui.R
import com.tonmeister.ui.common.Artwork
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.common.GroupImageSheet
import com.tonmeister.ui.common.GroupImageTarget
import com.tonmeister.ui.common.MediaRow
import com.tonmeister.ui.common.NameDialog
import com.tonmeister.ui.common.SearchClearance
import com.tonmeister.ui.common.TrackRow
import com.tonmeister.ui.common.rememberGroupImageTarget
import com.tonmeister.ui.player.PlayerViewModel
import com.tonmeister.ui.player.SourceSelector
import com.tonmeister.ui.spotify.SpotifyConnect
import com.tonmeister.ui.spotify.SpotifyLibrary
import com.tonmeister.ui.theme.ItemTitle
import com.tonmeister.ui.theme.TmColors
import kotlinx.coroutines.launch

private enum class LibraryTab(val label: Int) {
    TRACKS(R.string.tab_tracks), ALBUMS(R.string.tab_albums), ARTISTS(R.string.tab_artists), PLAYLISTS(R.string.tab_playlists),
    FAVORITES(R.string.tab_favorites), GENRES(R.string.tab_genres), FOLDERS(R.string.tab_folders), DUPLICATES(R.string.tab_duplicates),
}

@Composable
fun LibraryScreen(
    app: AppViewModel,
    player: PlayerViewModel,
    access: MusicAccess,
    onOpen: (GroupKind, String) -> Unit,
    onTrackMenu: (Track) -> Unit,
    vm: LibraryViewModel = hiltViewModel(),
) {
    val pager = rememberPagerState { LibraryTab.entries.size }
    val scope = rememberCoroutineScope()
    val scan by app.scan.collectAsStateWithLifecycle()
    var image by rememberGroupImageTarget()
    val bottom = PaddingValues(bottom = SearchClearance)
    val prefs by player.prefs.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        SourceSelector(player, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp))
        if (prefs?.source == MusicSource.SPOTIFY) return@Column SpotifyLibrary({ SpotifyConnect(player.spotify) })
        val filters = rememberLazyListState()
        LaunchedEffect(pager.currentPage) { filters.animateScrollToItem((pager.currentPage - 1).coerceAtLeast(0)) }
        LazyRow(Modifier.fillMaxWidth(), filters, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(LibraryTab.entries) { i, tab ->
                FilterChip(
                    pager.currentPage == i, { scope.launch { pager.animateScrollToPage(i) } }, { Text(stringResource(tab.label)) }, border = null,
                    colors = FilterChipDefaults.filterChipColors(labelColor = TmColors.GrayText, selectedContainerColor = TmColors.GraphiteHigh, selectedLabelColor = TmColors.Cyan),
                )
            }
        }
        ScanBanner(scan)
        val any by vm.tracks.collectAsStateWithLifecycle()
        if (!access.granted && !any.isNullOrEmpty()) PermissionNotice(access)
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            Box(Modifier.fillMaxSize()) {
                when (LibraryTab.entries[page]) {
                    LibraryTab.TRACKS -> {
                        val tracks by vm.tracks.collectAsStateWithLifecycle()
                        if (tracks?.isEmpty() == true && !access.granted) PermissionCard(access) else TrackList(tracks, app, onTrackMenu)
                    }
                    LibraryTab.FAVORITES -> {
                        val tracks by vm.favorites.collectAsStateWithLifecycle()
                        TrackList(tracks, app, onTrackMenu)
                    }
                    LibraryTab.ALBUMS -> {
                        val albums by vm.albums.collectAsStateWithLifecycle()
                        Content(albums) { AlbumGrid(it, { a -> image = GroupImageTarget(GroupKind.ALBUM, a.id.toString(), a.title) }) { a -> onOpen(GroupKind.ALBUM, a.id.toString()) } }
                    }
                    LibraryTab.ARTISTS -> {
                        val artists by vm.artists.collectAsStateWithLifecycle()
                        Content(artists) { list ->
                            TileGrid(list, { it.id }, { image = GroupImageTarget(GroupKind.ARTIST, it.id.toString(), it.name) }, { onOpen(GroupKind.ARTIST, it.id.toString()) }) { Tile(it.name, artistDetail(it), it.imagePath, GroupKind.ARTIST) }
                        }
                    }
                    LibraryTab.PLAYLISTS -> Playlists(app, { image = it }) { onOpen(GroupKind.PLAYLIST, it.toString()) }
                    LibraryTab.GENRES -> {
                        val genres by vm.genres.collectAsStateWithLifecycle()
                        Content(genres) { list ->
                            TileGrid(list, { it.name }, { image = GroupImageTarget(GroupKind.GENRE, it.name, it.name) }, { onOpen(GroupKind.GENRE, it.name) }) { Tile(it.name, tracksLabel(it.trackCount), it.artworkPath, GroupKind.GENRE) }
                        }
                    }
                    LibraryTab.FOLDERS -> {
                        val folders by vm.folders.collectAsStateWithLifecycle()
                        Content(folders) { list ->
                            LazyColumn(contentPadding = bottom) {
                                items(list, { it.name }) { f ->
                                    MediaRow(
                                        f.name.substringAfterLast('/').ifEmpty { stringResource(R.string.root_folder) },
                                        "${f.name} · ${tracksLabel(f.trackCount)}", f.artworkPath, { onOpen(GroupKind.FOLDER, f.name) }, icon = groupIcon(GroupKind.FOLDER),
                                        onMenu = { image = GroupImageTarget(GroupKind.FOLDER, f.name, f.name.substringAfterLast('/')) }, menuIcon = Icons.Outlined.Image, menuLabel = R.string.image_change,
                                    )
                                }
                            }
                        }
                    }
                    LibraryTab.DUPLICATES -> Duplicates(app, vm, onTrackMenu)
                }
            }
        }
    }
    image?.let { GroupImageSheet(it, { image = null }) }
}

fun groupIcon(kind: GroupKind): ImageVector = when (kind) {
    GroupKind.ALBUM -> Icons.Outlined.Album
    GroupKind.ARTIST -> Icons.Outlined.Person
    GroupKind.GENRE -> Icons.Outlined.Tag
    GroupKind.FOLDER -> Icons.Outlined.Folder
    GroupKind.PLAYLIST -> Icons.AutoMirrored.Outlined.QueueMusic
}

@Composable
fun tracksLabel(n: Int) = pluralStringResource(R.plurals.n_tracks, n, n)

@Composable
fun <T> Content(items: List<T>?, empty: String = stringResource(R.string.empty_list), content: @Composable (List<T>) -> Unit) = when {
    items == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    items.isEmpty() -> EmptyState(empty)
    else -> content(items)
}

@Composable
fun PlayButtons(app: AppViewModel, tracks: List<Track>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
        OutlinedButton({ app.player.play(tracks, 0, shuffle = false) }, Modifier.weight(1f)) {
            Icon(Icons.Outlined.PlayArrow, null)
            Text(stringResource(R.string.play), Modifier.padding(start = 8.dp), maxLines = 1)
        }
        OutlinedButton({ app.player.play(tracks, -1, shuffle = true) }, Modifier.weight(1f)) {
            Icon(Icons.Outlined.Shuffle, null)
            Text(stringResource(R.string.shuffle), Modifier.padding(start = 8.dp), maxLines = 1)
        }
    }
}

@Composable
fun TrackList(tracks: List<Track>?, app: AppViewModel, onMenu: (Track) -> Unit) = Content(tracks) { list ->
    val state by app.player.state.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = SearchClearance)) {
        item { PlayButtons(app, list) }
        itemsIndexed(list, { _, t -> t.id }) { i, t ->
            TrackRow(t, state.current?.trackId == t.id, { app.player.play(list, i, shuffle = false) }, { onMenu(t) })
        }
    }
}

/** Cuadrícula común a álbumes, artistas, géneros y playlists. Una pulsación larga cambia la imagen. */
@Composable
fun <T> TileGrid(
    list: List<T>, key: (T) -> Any, onImage: (T) -> Unit, onClick: (T) -> Unit, header: (@Composable () -> Unit)? = null, tile: @Composable (T) -> Unit,
) = LazyVerticalGrid(
    GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = SearchClearance),
    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
) {
    if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
    items(list, key) { t ->
        Box(Modifier.combinedClickable(onLongClickLabel = stringResource(R.string.image_change), onLongClick = { onImage(t) }) { onClick(t) }) { tile(t) }
    }
}

@Composable
fun Tile(title: String, detail: String, image: Any?, kind: GroupKind) = Column(Modifier.fillMaxWidth()) {
    Artwork(image, Modifier.fillMaxWidth().aspectRatio(1f), groupIcon(kind))
    Text(title, Modifier.padding(top = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = ItemTitle)
    Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText)
}

@Composable
fun AlbumGrid(albums: List<Album>, onImage: (Album) -> Unit, onClick: (Album) -> Unit) = TileGrid(albums, { it.id }, onImage, onClick) { a ->
    Tile(a.title, listOfNotNull(a.artist ?: stringResource(R.string.various_artists), a.year?.toString()).joinToString(" · "), a.artworkPath, GroupKind.ALBUM)
}

@Composable
private fun artistDetail(artist: Artist) = listOfNotNull(
    artist.albumCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.n_albums, it, it) }, tracksLabel(artist.trackCount),
).joinToString(" · ")

@Composable
fun ArtistRow(artist: Artist, onImage: (() -> Unit)? = null, onClick: () -> Unit) = MediaRow(
    artist.name, artistDetail(artist),
    artist.imagePath, onClick, icon = groupIcon(GroupKind.ARTIST), onMenu = onImage, menuIcon = Icons.Outlined.Image, menuLabel = R.string.image_change,
)

@Composable
private fun Playlists(app: AppViewModel, onImage: (GroupImageTarget) -> Unit, onOpen: (Long) -> Unit) {
    val playlists by app.playlists.collectAsStateWithLifecycle()
    var naming by remember { mutableStateOf(false) }
    TileGrid(
        playlists.orEmpty(), { it.id }, { onImage(GroupImageTarget(GroupKind.PLAYLIST, it.id.toString(), it.name)) }, { onOpen(it.id) },
        header = {
            Row {
                TextButton({ naming = true }) {
                    Icon(Icons.Outlined.Add, null)
                    Text(stringResource(R.string.playlist_new), Modifier.padding(start = 8.dp))
                }
            }
        },
    ) { Tile(it.name, tracksLabel(it.trackCount), it.artworkPath, GroupKind.PLAYLIST) }
    if (naming) NameDialog(stringResource(R.string.playlist_new), stringResource(R.string.playlist_name), onDismiss = { naming = false }) {
        app.createPlaylist(it)
        naming = false
    }
}

@Composable
private fun Duplicates(app: AppViewModel, vm: LibraryViewModel, onMenu: (Track) -> Unit) {
    val groups by vm.duplicates.collectAsStateWithLifecycle()
    Content(groups, stringResource(R.string.dup_none)) { list ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = SearchClearance)) {
            list.forEachIndexed { g, group ->
                item(key = "g$g") {
                    Text(
                        stringResource(if (group.reason == DuplicateReason.SAME_FILE_CONTENT) R.string.dup_exact else R.string.dup_recording),
                        Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp), color = TmColors.Cyan, style = MaterialTheme.typography.labelLarge,
                    )
                }
                itemsIndexed(group.tracks, { _, t -> "$g-${t.id}" }) { i, t ->
                    MediaRow(t.title, t.folder, t.artworkPath, { app.player.play(group.tracks, i, shuffle = false) }, onMenu = { onMenu(t) })
                }
            }
        }
    }
}
