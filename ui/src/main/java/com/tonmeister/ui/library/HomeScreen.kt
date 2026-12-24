package com.tonmeister.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.library.ScanState
import com.tonmeister.domain.model.Track
import com.tonmeister.ui.AppViewModel
import com.tonmeister.ui.LibraryViewModel
import com.tonmeister.ui.R
import com.tonmeister.ui.common.Artwork
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.common.SectionTitle
import com.tonmeister.ui.theme.TmColors

/** Permiso de lectura de audio y cómo pedirlo. */
class MusicAccess(val granted: Boolean, val mustOpenSettings: Boolean, val request: () -> Unit, val pickFolder: () -> Unit)

@Composable
fun HomeScreen(app: AppViewModel, access: MusicAccess, onTrackMenu: (Track) -> Unit, vm: LibraryViewModel = hiltViewModel()) {
    val recent by vm.recentlyPlayed.collectAsStateWithLifecycle()
    val added by vm.recentlyAdded.collectAsStateWithLifecycle()
    val most by vm.mostPlayed.collectAsStateWithLifecycle()
    val scan by app.scan.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(start = 16.dp, top = 28.dp, bottom = 16.dp)) {
                Text(
                    stringResource(R.string.brand), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.displaySmall.copy(letterSpacing = 5.sp, fontSize = 27.sp),
                )
                Text(stringResource(R.string.tagline), style = MaterialTheme.typography.bodySmall, color = TmColors.Brass)
            }
        }
        item { ScanBanner(scan) }
        when {
            added == null -> item { Row(Modifier.fillMaxWidth().padding(48.dp), Arrangement.Center) { CircularProgressIndicator() } }
            added!!.isEmpty() && !access.granted -> item { PermissionCard(access) }
            added!!.isEmpty() && scan !is ScanState.Running -> item {
                EmptyState(stringResource(R.string.empty_library), stringResource(R.string.empty_library_hint)) {
                    TextButton(access.pickFolder) { Text(stringResource(R.string.perm_folder)) }
                }
            }
            else -> {
                if (!access.granted) item { PermissionNotice(access) }
                shelf(R.string.home_recent, recent, app, onTrackMenu)
                shelf(R.string.home_added, added, app, onTrackMenu)
                shelf(R.string.home_most, most, app, onTrackMenu)
            }
        }
    }
}

private fun LazyListScope.shelf(title: Int, tracks: List<Track>?, app: AppViewModel, onMenu: (Track) -> Unit) {
    if (tracks.isNullOrEmpty()) return
    item(key = title) {
        SectionTitle(stringResource(title))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
                Column(
                    Modifier.width(132.dp).combinedClickable(onLongClick = { onMenu(t) }) { app.player.play(tracks, i, shuffle = false) },
                ) {
                    Artwork(t.artworkPath, Modifier.size(132.dp))
                    Text(t.title, Modifier.padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        t.artist ?: stringResource(R.string.unknown_artist), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText,
                    )
                }
            }
        }
    }
}

@Composable
fun ScanBanner(scan: ScanState) {
    if (scan !is ScanState.Running) return
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            if (scan.total == 0) stringResource(R.string.scanning_start) else stringResource(R.string.scanning, scan.processed, scan.total),
            style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText,
        )
        val bar = Modifier.fillMaxWidth().padding(top = 8.dp)
        if (scan.total == 0) LinearProgressIndicator(bar) else LinearProgressIndicator({ scan.processed.toFloat() / scan.total }, bar)
    }
}

/** La biblioteca se conserva si el permiso se retira, pero sus archivos no se pueden abrir. */
@Composable
fun PermissionNotice(access: MusicAccess) = Row(
    Modifier.padding(16.dp).fillMaxWidth().background(TmColors.Graphite, MaterialTheme.shapes.medium).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(stringResource(R.string.perm_lost), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    TextButton(access.request) { Text(stringResource(if (access.mustOpenSettings) R.string.perm_settings else R.string.perm_grant)) }
}

@Composable
fun PermissionCard(access: MusicAccess) = EmptyState(stringResource(R.string.perm_title), stringResource(R.string.perm_body)) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Button(access.request) { Text(stringResource(if (access.mustOpenSettings) R.string.perm_settings else R.string.perm_grant)) }
        TextButton(access.pickFolder) { Text(stringResource(R.string.perm_folder)) }
    }
}
