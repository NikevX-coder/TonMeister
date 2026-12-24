package com.tonmeister.ui.spotify

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.spotify.SpotifyItem
import com.tonmeister.domain.spotify.SpotifyItem.Kind
import com.tonmeister.ui.R
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.common.ScreenHeader
import com.tonmeister.ui.common.SheetAction
import com.tonmeister.ui.theme.TmColors
import kotlinx.coroutines.delay

/**
 * Menú de una canción de Spotify. [item] es null si lo que suena no es una canción; [related], su álbum y su artista.
 * Las normas de Spotify exigen que sus títulos y portadas lleven siempre un enlace a su aplicación: por eso está aquí.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpotifyTrackSheet(
    item: SpotifyItem?, uri: String, title: String, subtitle: String?, onDismiss: () -> Unit,
    related: List<SpotifyItem> = emptyList(), onOpen: (SpotifyItem) -> Unit = {}, vm: SpotifyActionsViewModel = hiltViewModel(),
) {
    val state by vm.spotify.state.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    fun act(block: () -> Unit): () -> Unit = { onDismiss(); block() }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = TmColors.BlackSoft) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().testTag("spotify_menu")) {
            Text(title, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            HorizontalDivider(Modifier.padding(top = 12.dp))
            if (choosing && item != null) return@Column Playlists(vm, item, onDismiss)
            if (item != null) {
                if (state.controls.choose) SheetAction(Icons.AutoMirrored.Outlined.QueueMusic, stringResource(R.string.add_to_queue), act { vm.spotify.addToQueue(item.uri) })
                SheetAction(Icons.AutoMirrored.Outlined.PlaylistAdd, stringResource(R.string.spotify_add_to_playlist)) { vm.clear(); choosing = true }
            }
            related.forEach {
                val album = it.kind == Kind.ALBUM
                SheetAction(if (album) Icons.Outlined.Album else Icons.Outlined.Person, stringResource(if (album) R.string.go_album else R.string.go_artist), act { onOpen(it) })
            }
            SheetAction(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.spotify_open), act { vm.spotify.openInSpotify(uri) })
        }
    }
}

@Composable
private fun Playlists(vm: SpotifyActionsViewModel, item: SpotifyItem, onDone: () -> Unit) {
    val list = SpotifyList.Saved(Kind.PLAYLIST)
    val lists by vm.lists.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    LaunchedEffect(lists[list] == null) { vm.ensure(list) }
    val r = lists[list] ?: SpotifyResults(loading = true)
    LaunchedEffect(r.nextOffset) { vm.more(list) }
    if (failed) {
        Text(stringResource(R.string.spotify_add_failed), Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.Alert)
        TextButton(vm.spotify::login, Modifier.padding(horizontal = 4.dp)) { Text(stringResource(R.string.spotify_permission_action)) }
    }
    r.items.forEach { p -> SheetAction(Icons.AutoMirrored.Outlined.QueueMusic, p.title) { vm.add(p, item.uri, onDone) } }
    val failure = r.failure
    if (r.loading) Loading() else if (failure != null) Failure(vm, list, failure) else if (r.items.isEmpty()) EmptyState(stringResource(R.string.empty_list))
}

@Composable
private fun Loading() = Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp) }

/** Lo siguiente en Spotify. Solo se puede leer: ordenar o quitar se hace en su aplicación. */
@Composable
fun SpotifyQueueScreen(onBack: () -> Unit, vm: SpotifyActionsViewModel = hiltViewModel()) {
    val state by vm.spotify.state.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()
    val track = state.playback?.track?.uri
    val shuffle = state.playback?.shuffle
    LaunchedEffect(lists[SpotifyList.Queue] == null) { vm.ensure(SpotifyList.Queue) }
    LaunchedEffect(track, shuffle) {
        if (vm.lists.value[SpotifyList.Queue] == null) return@LaunchedEffect
        // Su servidor tarda un instante en conocer el cambio.
        delay(800)
        vm.refresh(SpotifyList.Queue)
    }
    val r = lists[SpotifyList.Queue] ?: SpotifyResults(loading = true)
    Column(Modifier.fillMaxSize().testTag("spotify_queue")) {
        ScreenHeader(stringResource(R.string.queue), onBack)
        Text(stringResource(R.string.spotify_queue_hint), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText)
        val failure = r.failure
        LazyColumn(Modifier.weight(1f)) {
            if (r.items.isEmpty()) item {
                if (r.loading) Loading() else if (failure != null) Failure(vm, SpotifyList.Queue, failure) else EmptyState(stringResource(R.string.empty_list))
            }
            itemsIndexed(r.items, { i, it -> "$i${it.uri}" }) { _, item -> ResultRow(item, current = false) }
        }
    }
}
