package com.tonmeister.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.model.Track
import com.tonmeister.ui.AppViewModel
import com.tonmeister.ui.R
import com.tonmeister.ui.theme.TmColors

@Composable
fun SheetAction(icon: ImageVector, text: String, onClick: () -> Unit) = ListItem(
    headlineContent = { Text(text) },
    leadingContent = { Icon(icon, null, tint = TmColors.Silver) },
    modifier = Modifier.clickable(onClick = onClick),
    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackSheet(
    app: AppViewModel,
    track: Track,
    onDismiss: () -> Unit,
    onAlbum: (Long) -> Unit,
    onArtist: (Long) -> Unit,
    extra: @Composable () -> Unit = {},
) {
    var choosing by remember { mutableStateOf(false) }
    if (choosing) {
        PlaylistPicker(app, listOf(track), onDismiss)
        return
    }
    fun act(block: () -> Unit): () -> Unit = { block(); onDismiss() }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = TmColors.BlackSoft) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            MediaRow(track.title, track.format.describe(), track.artworkPath, onClick = {})
            HorizontalDivider()
            SheetAction(Icons.AutoMirrored.Outlined.PlaylistPlay, stringResource(R.string.play_next), act { app.player.playNext(listOf(track)) })
            SheetAction(Icons.AutoMirrored.Outlined.QueueMusic, stringResource(R.string.add_to_queue), act { app.player.addToQueue(listOf(track)) })
            SheetAction(Icons.AutoMirrored.Outlined.PlaylistAdd, stringResource(R.string.add_to_playlist)) { choosing = true }
            SheetAction(
                if (track.favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                stringResource(if (track.favorite) R.string.favorite_remove else R.string.favorite_add), act { app.toggleFavorite(track) },
            )
            track.albumId?.let { SheetAction(Icons.Outlined.Album, stringResource(R.string.go_album), act { onAlbum(it) }) }
            track.artistId?.let { SheetAction(Icons.Outlined.Person, stringResource(R.string.go_artist), act { onArtist(it) }) }
            extra()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistPicker(app: AppViewModel, tracks: List<Track>, onDismiss: () -> Unit) {
    val playlists by app.playlists.collectAsStateWithLifecycle()
    var naming by remember { mutableStateOf(false) }
    if (naming) {
        NameDialog(stringResource(R.string.playlist_new), stringResource(R.string.playlist_name), onDismiss = onDismiss) {
            app.createPlaylist(it, tracks)
            onDismiss()
        }
        return
    }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = TmColors.BlackSoft) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            SheetAction(Icons.Outlined.Add, stringResource(R.string.playlist_new)) { naming = true }
            playlists.orEmpty().forEach { p ->
                SheetAction(Icons.AutoMirrored.Outlined.QueueMusic, p.name) {
                    app.addToPlaylist(p.id, tracks)
                    onDismiss()
                }
            }
        }
    }
}
