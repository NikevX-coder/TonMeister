package com.tonmeister.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.metadata.Remote
import com.tonmeister.domain.model.GroupKind
import com.tonmeister.domain.model.Track
import com.tonmeister.ui.AppViewModel
import com.tonmeister.ui.DetailViewModel
import com.tonmeister.ui.R
import com.tonmeister.ui.common.Artwork
import com.tonmeister.ui.common.ConfirmDialog
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.common.GroupImageSheet
import com.tonmeister.ui.common.GroupImageTarget
import com.tonmeister.ui.common.NameDialog
import com.tonmeister.ui.common.PlaylistPicker
import com.tonmeister.ui.common.ScreenHeader
import com.tonmeister.ui.common.SheetAction
import com.tonmeister.ui.common.TrackRow
import com.tonmeister.ui.common.TrackSheet
import com.tonmeister.ui.common.formatDuration
import com.tonmeister.ui.common.rememberGroupImageTarget
import com.tonmeister.ui.metadata.remoteMessage
import com.tonmeister.ui.theme.TmColors

private enum class DetailDialog { RENAME, DELETE, ADD }

@Composable
fun DetailScreen(
    app: AppViewModel,
    onBack: () -> Unit,
    onOpen: (GroupKind, String) -> Unit,
    onTrackMenu: (Track) -> Unit,
    vm: DetailViewModel = hiltViewModel(),
) {
    val content by vm.content.collectAsStateWithLifecycle()
    val player by app.player.state.collectAsStateWithLifecycle()
    val canFetchPhoto by vm.canFetchPhoto.collectAsStateWithLifecycle()
    val photo by vm.photoResult.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<DetailDialog?>(null) }
    var entryMenu by remember { mutableStateOf<Int?>(null) }
    var image by rememberGroupImageTarget()
    val c = content
    if (c == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ScreenHeader(c.title, onBack) {
                if (vm.kind == GroupKind.PLAYLIST) {
                    IconButton({ dialog = DetailDialog.RENAME }) { Icon(Icons.Outlined.Edit, stringResource(R.string.playlist_rename)) }
                    IconButton({ dialog = DetailDialog.DELETE }) { Icon(Icons.Outlined.Delete, stringResource(R.string.playlist_delete)) }
                } else {
                    if (canFetchPhoto) IconButton({ vm.fetchPhoto() }) { Icon(Icons.Outlined.AddAPhoto, stringResource(R.string.artist_photo)) }
                    IconButton({ dialog = DetailDialog.ADD }) { Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, stringResource(R.string.add_to_playlist)) }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(132.dp).clickable(onClickLabel = stringResource(R.string.image_change)) { image = GroupImageTarget(vm.kind, vm.arg, c.title) }) {
                    Artwork(c.artwork, Modifier.fillMaxSize(), groupIcon(vm.kind))
                    Icon(
                        Icons.Outlined.PhotoCamera, stringResource(R.string.image_change), tint = TmColors.White,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(TmColors.Black.copy(alpha = 0.7f), CircleShape).padding(6.dp).size(18.dp),
                    )
                }
                Column(Modifier.padding(start = 16.dp)) {
                    c.subtitle?.takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    Text(
                        "${tracksLabel(c.tracks.size)} · ${formatDuration(c.tracks.sumOf { it.durationMs })}",
                        style = MaterialTheme.typography.bodyMedium, color = TmColors.GrayText,
                    )
                }
            }
        }
        (photo as? Remote.Failure)?.let { f -> item { Text(remoteMessage(f.reason), Modifier.padding(horizontal = 16.dp), color = TmColors.GrayText) } }
        if (c.tracks.isEmpty()) item { EmptyState(stringResource(R.string.empty_list)) } else item { PlayButtons(app, c.tracks) }
        itemsIndexed(c.tracks, { i, t -> c.entryIds?.get(i) ?: t.id }) { i, t ->
            TrackRow(t, player.current?.trackId == t.id, { app.player.play(c.tracks, i, shuffle = false) }, {
                if (c.entryIds != null) entryMenu = i else onTrackMenu(t)
            }, Modifier.animateItem())
        }
    }
    entryMenu?.takeIf { it in c.tracks.indices }?.let { i ->
        val dismiss = { entryMenu = null }
        TrackSheet(app, c.tracks[i], dismiss, { onOpen(GroupKind.ALBUM, it.toString()) }, { onOpen(GroupKind.ARTIST, it.toString()) }) {
            if (i > 0) SheetAction(Icons.Outlined.ArrowUpward, stringResource(R.string.move_up)) { vm.move(i, i - 1); dismiss() }
            if (i < c.tracks.lastIndex) SheetAction(Icons.Outlined.ArrowDownward, stringResource(R.string.move_down)) { vm.move(i, i + 1); dismiss() }
            SheetAction(Icons.Outlined.RemoveCircleOutline, stringResource(R.string.playlist_remove)) { vm.removeEntry(c.entryIds!![i]); dismiss() }
        }
    }
    image?.let { GroupImageSheet(it, { image = null }) }
    when (dialog) {
        DetailDialog.RENAME -> NameDialog(stringResource(R.string.playlist_rename), stringResource(R.string.playlist_name), c.title, { dialog = null }) {
            vm.rename(it)
            dialog = null
        }
        DetailDialog.DELETE -> ConfirmDialog(stringResource(R.string.playlist_delete_confirm, c.title), stringResource(R.string.delete), { dialog = null }) {
            vm.delete()
            onBack()
        }
        DetailDialog.ADD -> PlaylistPicker(app, c.tracks) { dialog = null }
        null -> Unit
    }
}
