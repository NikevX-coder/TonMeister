package com.tonmeister.ui.library

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.library.ScanState
import com.tonmeister.domain.model.Track
import com.tonmeister.domain.player.MusicSource
import com.tonmeister.ui.AppViewModel
import com.tonmeister.ui.LibraryViewModel
import com.tonmeister.ui.R
import com.tonmeister.ui.common.Artwork
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.common.SearchClearance
import com.tonmeister.ui.common.SectionTitle
import com.tonmeister.ui.common.Wordmark
import com.tonmeister.ui.player.PlayerViewModel
import com.tonmeister.ui.player.SourceSelector
import com.tonmeister.ui.spotify.SpotifyConnect
import com.tonmeister.ui.spotify.SpotifyHome
import com.tonmeister.ui.theme.ItemTitle
import com.tonmeister.ui.theme.TmColors

/** Permiso de lectura de audio y cómo pedirlo. */
class MusicAccess(val granted: Boolean, val mustOpenSettings: Boolean, val request: () -> Unit, val pickFolder: () -> Unit)

@Composable
fun HomeScreen(app: AppViewModel, player: PlayerViewModel, access: MusicAccess, onTrackMenu: (Track) -> Unit, vm: LibraryViewModel = hiltViewModel()) {
    val recent by vm.recentlyPlayed.collectAsStateWithLifecycle()
    val added by vm.recentlyAdded.collectAsStateWithLifecycle()
    val most by vm.mostPlayed.collectAsStateWithLifecycle()
    val scan by app.scan.collectAsStateWithLifecycle()
    val prefs by player.prefs.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        HomeHeader(player)
        Crossfade(prefs?.source, animationSpec = tween(260), label = "source") { source ->
            when (source) {
                MusicSource.SPOTIFY -> SpotifyHome({ SpotifyConnect(player.spotify) })
                MusicSource.LOCAL -> LocalHome(app, access, recent, added, most, scan, onTrackMenu)
                null -> Unit
            }
        }
    }
}

@Composable
private fun LocalHome(
    app: AppViewModel, access: MusicAccess, recent: List<Track>?, added: List<Track>?, most: List<Track>?, scan: ScanState, onTrackMenu: (Track) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = SearchClearance)) {
        item { ScanBanner(scan) }
        when {
            added == null -> item { Row(Modifier.fillMaxWidth().padding(48.dp), Arrangement.Center) { CircularProgressIndicator() } }
            added.isEmpty() && !access.granted -> item { PermissionCard(access) }
            added.isEmpty() && scan !is ScanState.Running -> item {
                EmptyState(stringResource(R.string.empty_library), stringResource(R.string.empty_library_hint)) {
                    TextButton(access.pickFolder) { Text(stringResource(R.string.perm_folder)) }
                }
            }
            else -> {
                if (!access.granted) item { PermissionNotice(access) }
                val lead = recent?.takeIf { it.isNotEmpty() } ?: added
                item(key = "lead") { Lead(if (recent.isNullOrEmpty()) R.string.home_new else R.string.home_resume, lead, app, onTrackMenu) }
                if (!recent.isNullOrEmpty()) shelf(R.string.home_recent, recent.drop(1), app, onTrackMenu)
                shelf(R.string.home_added, added, app, onTrackMenu)
                ranking(most, app, onTrackMenu)
            }
        }
    }
}

@Composable
private fun HomeHeader(player: PlayerViewModel) = BoxWithConstraints(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
    if (maxWidth > 560.dp) Row(verticalAlignment = Alignment.CenterVertically) {
        Wordmark(Modifier.weight(1f))
        SourceSelector(player, Modifier.width(300.dp))
    } else Column {
        Wordmark()
        SourceSelector(player, Modifier.padding(top = 16.dp))
    }
}

/** Apertura de Inicio: una canción con su portada en grande. Toda la lista queda en la cola. */
@Composable
private fun Lead(label: Int, tracks: List<Track>, app: AppViewModel, onMenu: (Track) -> Unit) {
    val t = tracks.first()
    val play = { app.player.play(tracks, 0, shuffle = false) }
    val words: @Composable (Modifier) -> Unit = { m ->
        Row(m, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = TmColors.Cyan)
                Text(t.title, Modifier.padding(top = 2.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineLarge)
                Text(
                    listOfNotNull(t.artist ?: stringResource(R.string.unknown_artist), t.album).joinToString(" · "), Modifier.padding(top = 4.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = TmColors.GrayText,
                )
            }
            FilledIconButton(play, Modifier.padding(start = 16.dp).size(56.dp)) { Icon(Icons.Filled.PlayArrow, stringResource(R.string.play), Modifier.size(30.dp)) }
        }
    }
    BoxWithConstraints(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        val open = Modifier.clip(MaterialTheme.shapes.large).combinedClickable(onLongClick = { onMenu(t) }, onClick = play)
        if (maxWidth > 560.dp) Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(t.artworkPath, open.size(220.dp))
            words(Modifier.weight(1f).padding(start = 24.dp, end = 80.dp))
        } else Column {
            Artwork(t.artworkPath, open.fillMaxWidth().aspectRatio(1f))
            words(Modifier.padding(top = 16.dp))
        }
    }
}

/** Lo más escuchado, en su orden. */
private fun LazyListScope.ranking(tracks: List<Track>?, app: AppViewModel, onMenu: (Track) -> Unit) {
    if (tracks.isNullOrEmpty()) return
    item(key = R.string.home_most) { SectionTitle(stringResource(R.string.home_most)) }
    itemsIndexed(tracks.take(5), key = { _, t -> "most${t.id}" }) { i, t ->
        Row(
            Modifier.fillMaxWidth().combinedClickable(onLongClick = { onMenu(t) }) { app.player.play(tracks, i, shuffle = false) }.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${i + 1}", Modifier.width(40.dp), style = MaterialTheme.typography.headlineLarge, color = TmColors.Gray)
            Artwork(t.artworkPath, Modifier.size(64.dp))
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Text(t.artist ?: stringResource(R.string.unknown_artist), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText)
            }
        }
    }
}

private fun LazyListScope.shelf(title: Int, tracks: List<Track>?, app: AppViewModel, onMenu: (Track) -> Unit) {
    if (tracks.isNullOrEmpty()) return
    item(key = title) {
        SectionTitle(stringResource(title))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
                Column(
                    Modifier.width(176.dp).combinedClickable(onLongClick = { onMenu(t) }) { app.player.play(tracks, i, shuffle = false) },
                ) {
                    Artwork(t.artworkPath, Modifier.size(176.dp))
                    Text(t.title, Modifier.padding(top = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = ItemTitle)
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
