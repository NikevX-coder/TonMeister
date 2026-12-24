package com.tonmeister.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.model.Track
import com.tonmeister.domain.playback.PlaybackState
import com.tonmeister.domain.playback.RepeatMode
import com.tonmeister.ui.AppViewModel
import com.tonmeister.ui.R
import com.tonmeister.ui.common.Artwork
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.common.ScreenHeader
import com.tonmeister.ui.common.describe
import com.tonmeister.ui.common.formatDuration
import com.tonmeister.ui.theme.TechnicalText
import com.tonmeister.ui.theme.TmColors

@Composable
fun MiniPlayer(app: AppViewModel, onOpen: () -> Unit) {
    val state by app.player.state.collectAsStateWithLifecycle()
    val current = state.current ?: return
    val position by app.player.positionMs.collectAsStateWithLifecycle(0L)
    val label = stringResource(R.string.open_player)
    Column(Modifier.fillMaxWidth().background(TmColors.Graphite).testTag("mini_player")) {
        LinearProgressIndicator(
            { if (state.durationMs > 0) (position.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f },
            Modifier.fillMaxWidth().height(2.dp), trackColor = TmColors.GraphiteHigh, drawStopIndicator = {}, gapSize = 0.dp,
        )
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = label, onClick = onOpen).padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(current.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    current.artist ?: stringResource(R.string.unknown_artist), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText,
                )
            }
            IconButton(app.player::togglePlay) {
                Icon(if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, stringResource(if (state.isPlaying) R.string.pause else R.string.play))
            }
            IconButton(app.player::next, enabled = state.hasNext) { Icon(Icons.Filled.SkipNext, stringResource(R.string.next)) }
        }
    }
}

/** Centro de la barra: portada de lo que suena, con su avance alrededor. */
@Composable
fun NowPlayingButton(app: AppViewModel, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val state by app.player.state.collectAsStateWithLifecycle()
    val position by app.player.positionMs.collectAsStateWithLifecycle(0L)
    val current = state.current
    val description = if (current == null) stringResource(R.string.nothing_playing) else stringResource(R.string.now_playing_title, current.title)
    val scale by animateFloatAsState(if (state.isPlaying) 1f else 0.9f, label = "now_playing")
    Box(
        modifier.size(60.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape).background(TmColors.Graphite)
            .selectable(selected, role = Role.Tab, onClick = onClick).testTag("now_playing_button").semantics { contentDescription = description },
        Alignment.Center,
    ) {
        if (current == null) Icon(painterResource(R.drawable.tm_monochrome), null, Modifier.size(30.dp), tint = TmColors.Silver)
        else {
            Artwork(current.artworkUri, Modifier.size(50.dp).clip(CircleShape))
            CircularProgressIndicator(
                { if (state.durationMs > 0) (position.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f },
                Modifier.fillMaxSize(), color = TmColors.Brass, strokeWidth = 3.dp, trackColor = TmColors.GraphiteHigh, gapSize = 0.dp,
            )
        }
    }
}

@Composable
fun NowPlayingScreen(
    app: AppViewModel,
    onBack: () -> Unit,
    onQueue: () -> Unit,
    onAudioLab: () -> Unit,
    onTrackMenu: (Track) -> Unit,
    extraActions: @Composable () -> Unit = {},
) {
    val state by app.player.state.collectAsStateWithLifecycle()
    val track by app.currentTrack.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().testTag("now_playing")) {
        ScreenHeader(stringResource(R.string.now_playing), onBack) {
            track?.let { t -> IconButton({ onTrackMenu(t) }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more_options)) } }
        }
        if (state.current == null) {
            EmptyState(stringResource(R.string.empty_list))
            return@Column
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), Arrangement.spacedBy(28.dp), Alignment.CenterVertically) {
                    Cover(state, Modifier.fillMaxHeight(0.92f).aspectRatio(1f))
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Details(app, state, track, onQueue, onAudioLab, extraActions) }
                }
            } else {
                val side: Dp = minOf(maxWidth - 48.dp, maxHeight * 0.47f)
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Cover(state, Modifier.size(side))
                    Spacer(Modifier.height(20.dp))
                    Column(Modifier.widthIn(max = 560.dp)) { Details(app, state, track, onQueue, onAudioLab, extraActions) }
                }
            }
        }
    }
}

@Composable
private fun Cover(state: PlaybackState, modifier: Modifier) =
    AnimatedContent(state.current?.artworkUri, modifier, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "cover") {
        Artwork(it, Modifier.fillMaxSize())
    }

@Composable
private fun Details(
    app: AppViewModel, state: PlaybackState, track: Track?, onQueue: () -> Unit, onAudioLab: () -> Unit, extraActions: @Composable () -> Unit,
) {
    val current = state.current ?: return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(current.title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(current.artist ?: stringResource(R.string.unknown_artist), style = MaterialTheme.typography.bodyLarge, color = TmColors.Silver, maxLines = 1, overflow = TextOverflow.Ellipsis)
            track?.album?.let { Text(it, color = TmColors.GrayText, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        track?.let { t ->
            IconButton({ app.toggleFavorite(t) }) {
                Icon(
                    if (t.favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    stringResource(if (t.favorite) R.string.favorite_remove else R.string.favorite_add),
                    tint = if (t.favorite) TmColors.Brass else TmColors.Silver,
                )
            }
        }
    }
    SeekBar(app, state)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        IconButton({ app.player.setShuffle(!state.shuffle) }) {
            Icon(Icons.Outlined.Shuffle, stringResource(if (state.shuffle) R.string.shuffle_on else R.string.shuffle), tint = if (state.shuffle) TmColors.Brass else TmColors.GrayText)
        }
        IconButton(app.player::previous, Modifier.size(56.dp)) { Icon(Icons.Filled.SkipPrevious, stringResource(R.string.previous), Modifier.size(36.dp)) }
        FilledIconButton(
            app.player::togglePlay, Modifier.size(72.dp), shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = TmColors.White, contentColor = TmColors.Black),
        ) {
            if (state.isBuffering) CircularProgressIndicator(Modifier.size(32.dp), color = TmColors.Black)
            else Icon(if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, stringResource(if (state.isPlaying) R.string.pause else R.string.play), Modifier.size(40.dp))
        }
        IconButton(app.player::next, Modifier.size(56.dp), enabled = state.hasNext) { Icon(Icons.Filled.SkipNext, stringResource(R.string.next), Modifier.size(36.dp)) }
        IconButton({ app.player.setRepeat(RepeatMode.entries[(state.repeat.ordinal + 1) % RepeatMode.entries.size]) }) {
            Icon(
                if (state.repeat == RepeatMode.ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
                stringResource(when (state.repeat) { RepeatMode.OFF -> R.string.repeat_off; RepeatMode.ALL -> R.string.repeat_all; RepeatMode.ONE -> R.string.repeat_one }),
                tint = if (state.repeat == RepeatMode.OFF) TmColors.GrayText else TmColors.Brass,
            )
        }
    }
    track?.format?.describe()?.takeIf { it.isNotEmpty() }?.let {
        Text(it, Modifier.fillMaxWidth().padding(vertical = 6.dp), style = TechnicalText, color = TmColors.Brass, textAlign = TextAlign.Center)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
        extraActions()
        IconButton(onAudioLab) { Icon(Icons.Outlined.GraphicEq, stringResource(R.string.nav_audio_lab), tint = TmColors.Silver) }
        IconButton(onQueue) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, stringResource(R.string.queue), tint = TmColors.Silver) }
    }
}

@Composable
private fun SeekBar(app: AppViewModel, state: PlaybackState) {
    val position by app.player.positionMs.collectAsStateWithLifecycle(0L)
    var dragging by remember(state.index) { mutableStateOf<Float?>(null) }
    var touching by remember(state.index) { mutableStateOf(false) }
    // Tras soltar, conserva el valor hasta que el reproductor lo alcanza; así la barra no retrocede.
    LaunchedEffect(position) { if (dragging != null && !touching) dragging = null }
    val shown = dragging?.toLong() ?: position
    val description = stringResource(R.string.position)
    val spoken = "${formatDuration(shown)} / ${formatDuration(state.durationMs)}"
    Slider(
        value = shown.toFloat().coerceIn(0f, state.durationMs.toFloat().coerceAtLeast(1f)),
        onValueChange = { touching = true; dragging = it },
        onValueChangeFinished = { dragging?.let { app.player.seekTo(it.toLong()) }; touching = false },
        valueRange = 0f..state.durationMs.toFloat().coerceAtLeast(1f), enabled = state.durationMs > 0,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = description; stateDescription = spoken },
    )
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(formatDuration(shown), style = TechnicalText, color = TmColors.GrayText)
        Text(formatDuration(state.durationMs), style = TechnicalText, color = TmColors.GrayText)
    }
}

@Composable
fun QueueScreen(app: AppViewModel, onBack: () -> Unit) {
    val state by app.player.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { if (state.index > 2) list.scrollToItem(state.index - 2) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.queue), onBack) {
            if (state.queue.isNotEmpty()) TextButton(app.player::clearQueue) { Text(stringResource(R.string.clear_queue)) }
        }
        if (state.queue.isEmpty()) EmptyState(stringResource(R.string.empty_list))
        LazyColumn(state = list) {
            itemsIndexed(state.queue) { i, item ->
                Row(
                    Modifier.fillMaxWidth().clickable { app.player.skipToIndex(i) }.heightIn(min = 60.dp).padding(start = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(44.dp)) { Artwork(item.artworkUri, Modifier.fillMaxSize()) }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (i == state.index) TmColors.Brass else TmColors.White)
                        Text(item.artist ?: stringResource(R.string.unknown_artist), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText)
                    }
                    IconButton({ app.player.moveInQueue(i, i - 1) }, enabled = i > 0) { Icon(Icons.Outlined.ArrowUpward, stringResource(R.string.move_up), Modifier.size(20.dp)) }
                    IconButton({ app.player.moveInQueue(i, i + 1) }, enabled = i < state.queue.lastIndex) { Icon(Icons.Outlined.ArrowDownward, stringResource(R.string.move_down), Modifier.size(20.dp)) }
                    IconButton({ app.player.removeFromQueue(i) }) { Icon(Icons.Outlined.Close, stringResource(R.string.remove_from_queue), Modifier.size(20.dp)) }
                }
            }
        }
    }
}
