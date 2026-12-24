package com.tonmeister.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.model.GroupKind
import com.tonmeister.domain.model.Track
import com.tonmeister.ui.AppViewModel
import com.tonmeister.ui.R
import com.tonmeister.ui.SearchViewModel
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.common.MediaRow
import com.tonmeister.ui.common.SectionTitle
import com.tonmeister.ui.common.TrackRow

@Composable
fun SearchScreen(app: AppViewModel, onBack: () -> Unit, onOpen: (GroupKind, String) -> Unit, onTrackMenu: (Track) -> Unit, vm: SearchViewModel = hiltViewModel()) {
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val player by app.player.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    var opened by rememberSaveable { mutableStateOf(false) }
    // Solo al abrirla: al volver de un resultado el teclado no debe tapar la lista.
    LaunchedEffect(Unit) { if (!opened) { opened = true; focus.requestFocus() } }
    Column(Modifier.fillMaxSize().imePadding()) {
        OutlinedTextField(
            query, vm::setQuery, Modifier.fillMaxWidth().padding(16.dp).focusRequester(focus), singleLine = true,
            placeholder = { Text(stringResource(R.string.search_hint)) }, leadingIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } },
            trailingIcon = { if (query.isNotEmpty()) IconButton({ vm.setQuery("") }) { Icon(Icons.Outlined.Close, stringResource(R.string.close)) } },
        )
        val r = results ?: return@Column
        if (r.isEmpty) {
            EmptyState(stringResource(R.string.search_none, r.query))
            return@Column
        }
        LazyColumn {
            if (r.artists.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.tab_artists)) }
                items(r.artists, { "ar${it.id}" }) { ArtistRow(it) { onOpen(GroupKind.ARTIST, it.id.toString()) } }
            }
            if (r.albums.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.tab_albums)) }
                items(r.albums, { "al${it.id}" }) {
                    MediaRow(it.title, it.artist ?: stringResource(R.string.various_artists), it.artworkPath, { onOpen(GroupKind.ALBUM, it.id.toString()) })
                }
            }
            if (r.tracks.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.tab_tracks)) }
                itemsIndexed(r.tracks, { _, t -> t.id }) { i, t ->
                    TrackRow(t, player.current?.trackId == t.id, { app.player.play(r.tracks, i, shuffle = false) }, { onTrackMenu(t) })
                }
            }
        }
    }
}
