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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.model.Track
import com.tonmeister.domain.playback.PlaybackState
import com.tonmeister.domain.playback.RepeatMode
import com.tonmeister.domain.player.MusicSource
import com.tonmeister.domain.player.PlayerPrefs
import com.tonmeister.domain.player.PlayerView
import com.tonmeister.domain.spotify.SpotifyItem
import com.tonmeister.ui.AppViewModel
import com.tonmeister.ui.R
import com.tonmeister.ui.common.Artwork
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.common.ScreenHeader
import com.tonmeister.ui.common.TmSlider
import com.tonmeister.ui.common.describe
import com.tonmeister.ui.common.formatDuration
import com.tonmeister.ui.output.ActiveOutput
import com.tonmeister.ui.output.OutputButton
import com.tonmeister.ui.spotify.SpotifyPane
import com.tonmeister.ui.spotify.SpotifyTrackSheet
import com.tonmeister.ui.theme.TechnicalText
import com.tonmeister.ui.theme.TmColors

/** Lo que suena en la fuente elegida, para la barra inferior. */
private class Sounding(
    val title: String, val artist: String?, val artwork: Any?, val playing: Boolean, val hasNext: Boolean, val progress: () -> Float,
    val toggle: () -> Unit, val next: () -> Unit, val spotify: Boolean,
)

@Composable
private fun sounding(app: AppViewModel, vm: PlayerViewModel): Sounding? {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val remote by vm.spotify.state.collectAsStateWithLifecycle()
    val playback = remote.playback
    if (prefs?.source == MusicSource.SPOTIFY && playback != null) {
        val position by vm.spotify.positionMs.collectAsStateWithLifecycle(0L)
        val t = playback.track
        return Sounding(t.title, t.artist, null, playback.isPlaying, remote.controls.next, { fraction(position, t.durationMs) }, vm.spotify::togglePlay, vm.spotify::next, spotify = true)
    }
    val state by app.player.state.collectAsStateWithLifecycle()
    val position by app.player.positionMs.collectAsStateWithLifecycle(0L)
    val c = state.current ?: return null
    return Sounding(c.title, c.artist, c.artworkUri, state.isPlaying, state.hasNext, { fraction(position, state.durationMs) }, app.player::togglePlay, app.player::next, spotify = false)
}

private fun fraction(position: Long, duration: Long) = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

@Composable
fun MiniPlayer(app: AppViewModel, vm: PlayerViewModel, onOpen: () -> Unit) {
    val s = sounding(app, vm) ?: return
    val label = stringResource(R.string.open_player)
    Column(Modifier.fillMaxWidth().background(TmColors.PanelGlass).testTag("mini_player")) {
        LinearProgressIndicator(s.progress, Modifier.fillMaxWidth().height(2.dp), trackColor = TmColors.PanelHigh, drawStopIndicator = {}, gapSize = 0.dp)
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = label, onClick = onOpen).padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(s.artist ?: stringResource(R.string.unknown_artist), if (s.spotify) stringResource(R.string.source_spotify) else null).joinToString(" · "),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = TmColors.Muted,
                )
            }
            IconButton(s.toggle) { Icon(if (s.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, stringResource(if (s.playing) R.string.pause else R.string.play)) }
            IconButton(s.next, enabled = s.hasNext) { Icon(Icons.Filled.SkipNext, stringResource(R.string.next)) }
        }
    }
}

/** Centro de la barra: portada de lo que suena, con su avance alrededor. Las de Spotify no se pueden recortar: usa la marca. */
@Composable
fun NowPlayingButton(app: AppViewModel, vm: PlayerViewModel, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val s = sounding(app, vm)
    val description = if (s == null) stringResource(R.string.nothing_playing) else stringResource(R.string.now_playing_title, s.title)
    val scale by animateFloatAsState(if (s?.playing == true) 1f else 0.9f, label = "now_playing")
    Box(
        modifier.size(60.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape).background(TmColors.Panel)
            .selectable(selected, role = Role.Tab, onClick = onClick).testTag("now_playing_button").semantics { contentDescription = description },
        Alignment.Center,
    ) {
        if (s == null || s.spotify) Icon(painterResource(R.drawable.tm_monochrome), null, Modifier.size(30.dp), tint = TmColors.Soft)
        else Artwork(s.artwork, Modifier.size(50.dp).clip(CircleShape))
        if (s != null) CircularProgressIndicator(s.progress, Modifier.fillMaxSize(), color = TmColors.Accent, strokeWidth = 3.dp, trackColor = TmColors.PanelHigh, gapSize = 0.dp)
    }
}

@Composable
fun NowPlayingScreen(
    app: AppViewModel,
    vm: PlayerViewModel,
    onBack: () -> Unit,
    onQueue: () -> Unit,
    onAudioLab: () -> Unit,
    onTrackMenu: (Track) -> Unit,
    onSpotifyQueue: () -> Unit,
    onSpotifyOpen: (SpotifyItem) -> Unit,
    extraActions: @Composable () -> Unit = {},
) {
    val track by app.currentTrack.collectAsStateWithLifecycle()
    val saved by vm.prefs.collectAsStateWithLifecycle()
    val remote by vm.spotify.state.collectAsStateWithLifecycle()
    var remoteMenu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().testTag("now_playing")) {
        val prefs = saved
        // Con poca altura, el selector sube a la cabecera para que los mandos sigan a la vista.
        val wide = LocalWindowInfo.current.containerSize.run { width > height }
        val sources: @Composable (Modifier) -> Unit = { m ->
            if (prefs != null) SourceSelector(vm, m)
        }
        ScreenHeader(stringResource(R.string.now_playing), onBack) {
            if (wide) sources(Modifier.width(300.dp))
            if (prefs != null) OutputButton(network = prefs.source == MusicSource.LOCAL)
            if (prefs?.source == MusicSource.LOCAL) IconButton(onQueue) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, stringResource(R.string.queue)) }
            track?.takeIf { prefs?.source == MusicSource.LOCAL }?.let { t -> IconButton({ onTrackMenu(t) }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more_options)) } }
            if (prefs?.source == MusicSource.SPOTIFY && remote.playback != null) {
                if (remote.controls.choose) IconButton(onSpotifyQueue) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, stringResource(R.string.queue)) }
                IconButton({ remoteMenu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more_options)) }
            }
        }
        if (prefs == null) return@Column
        if (!wide) sources(Modifier.padding(horizontal = 24.dp))
        AnimatedContent(prefs.source, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "source") { source ->
            when (source) {
                MusicSource.LOCAL -> Local(app, vm, prefs, track, onAudioLab, extraActions)
                MusicSource.SPOTIFY -> SpotifyPane(vm.spotify)
            }
        }
    }
    val sounding = remote.playback?.track
    if (remoteMenu && sounding != null) SpotifyTrackSheet(
        sounding.item, sounding.uri, sounding.title, sounding.artist, { remoteMenu = false }, listOfNotNull(sounding.albumItem, sounding.artistItem), onSpotifyOpen,
    )
}

@Composable
private fun Local(
    app: AppViewModel, vm: PlayerViewModel, prefs: PlayerPrefs, track: Track?, onAudioLab: () -> Unit, extraActions: @Composable () -> Unit,
) {
    val state by app.player.state.collectAsStateWithLifecycle()
    if (state.current == null) return EmptyState(stringResource(R.string.empty_list))
    val views: @Composable () -> Unit = {
        Selector(
            listOf(PlayerView.COVER to R.string.view_cover, PlayerView.LYRICS to R.string.view_lyrics, PlayerView.SPECTRUM to R.string.view_spectrum),
            prefs.view, { vm.setView(it) }, Modifier.padding(vertical = 8.dp),
        )
    }
    // La letra y el espectro aprovechan todo el ancho; la portada sigue siendo cuadrada.
    PlayerLayout(square = prefs.view == PlayerView.COVER, { Visual(vm, prefs, state, it) }) { Details(app, state, track, onAudioLab, views, extraActions) }
}

/** Reparto común a las dos fuentes: imagen arriba y mandos debajo, o al lado en horizontal. */
@Composable
internal fun PlayerLayout(square: Boolean, visual: @Composable (Modifier) -> Unit, details: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    if (maxWidth > maxHeight) {
        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), Arrangement.spacedBy(28.dp), Alignment.CenterVertically) {
            visual(Modifier.fillMaxHeight(0.94f).aspectRatio(1f))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { details() }
        }
    } else {
        val side: Dp = minOf(maxWidth - 48.dp, maxHeight * 0.5f)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            visual(if (square) Modifier.size(side) else Modifier.fillMaxWidth().height(side))
            Column(Modifier.widthIn(max = 560.dp).padding(top = 16.dp)) { details() }
        }
    }
}

/** Título, artista y álbum, con el botón de favorito si se conoce su estado. */
@Composable
internal fun PlayerHeading(title: String, subtitle: String, technical: String?, favorite: Boolean?, onFavorite: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(subtitle, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge, color = TmColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!technical.isNullOrEmpty()) Text(technical, Modifier.padding(top = 4.dp), style = TechnicalText, color = TmColors.Detail, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (favorite != null) IconButton(onFavorite) {
        Icon(
            if (favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add),
            tint = if (favorite) TmColors.Accent else TmColors.Soft,
        )
    }
}

/** Aleatorio, anterior, reproducir, siguiente y repetir. */
@Composable
internal fun Transport(
    playing: Boolean, busy: Boolean, shuffle: Boolean, repeat: RepeatMode,
    onToggle: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit, onShuffle: () -> Unit, onRepeat: () -> Unit,
    canPrevious: Boolean = true, canNext: Boolean = true, canShuffle: Boolean = true, canRepeat: Boolean = true,
) = Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    @Composable fun tint(on: Boolean, enabled: Boolean) = if (!enabled) TmColors.Outline.copy(alpha = 0.5f) else if (on) TmColors.Accent else TmColors.Muted
    IconButton(onShuffle, enabled = canShuffle) {
        Icon(Icons.Outlined.Shuffle, stringResource(if (shuffle) R.string.shuffle_on else R.string.shuffle), tint = tint(shuffle, canShuffle))
    }
    IconButton(onPrevious, Modifier.size(56.dp), enabled = canPrevious) { Icon(Icons.Filled.SkipPrevious, stringResource(R.string.previous), Modifier.size(36.dp)) }
    PlayButton(playing, busy, onToggle)
    IconButton(onNext, Modifier.size(56.dp), enabled = canNext) { Icon(Icons.Filled.SkipNext, stringResource(R.string.next), Modifier.size(36.dp)) }
    IconButton(onRepeat, enabled = canRepeat) {
        Icon(
            if (repeat == RepeatMode.ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
            stringResource(when (repeat) { RepeatMode.OFF -> R.string.repeat_off; RepeatMode.ALL -> R.string.repeat_all; RepeatMode.ONE -> R.string.repeat_one }),
            tint = tint(repeat != RepeatMode.OFF, canRepeat),
        )
    }
}

@Composable
private fun Details(
    app: AppViewModel, state: PlaybackState, track: Track?, onAudioLab: () -> Unit,
    views: @Composable () -> Unit, extraActions: @Composable () -> Unit,
) {
    val current = state.current ?: return
    PlayerHeading(
        current.title, listOfNotNull(current.artist ?: stringResource(R.string.unknown_artist), track?.album).joinToString(" · "), track?.format?.describe(), track?.favorite,
    ) { track?.let(app::toggleFavorite) }
    ActiveOutput()
    val position by app.player.positionMs.collectAsStateWithLifecycle(0L)
    SeekBar(state.index, position, state.durationMs, onSeek = app.player::seekTo)
    Transport(
        state.isPlaying, state.isBuffering, state.shuffle, state.repeat, app.player::togglePlay, app.player::previous, app.player::next,
        { app.player.setShuffle(!state.shuffle) }, { app.player.setRepeat(RepeatMode.entries[(state.repeat.ordinal + 1) % RepeatMode.entries.size]) }, canNext = state.hasNext,
    )
    views()
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
        extraActions()
        IconButton(onAudioLab) { Icon(Icons.Outlined.GraphicEq, stringResource(R.string.nav_audio_lab), tint = TmColors.Soft) }
    }
}

@Composable
internal fun PlayButton(playing: Boolean, busy: Boolean, onClick: () -> Unit) = FilledIconButton(
    onClick, Modifier.size(72.dp), shape = CircleShape,
    colors = IconButtonDefaults.filledIconButtonColors(containerColor = TmColors.Accent, contentColor = TmColors.OnAccent),
) {
    if (busy) CircularProgressIndicator(Modifier.size(32.dp), color = TmColors.OnAccent)
    else Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, stringResource(if (playing) R.string.pause else R.string.play), Modifier.size(40.dp))
}

/** [item] identifica lo que suena: al cambiar, se abandona el arrastre en curso. */
@Composable
internal fun SeekBar(item: Any, position: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var dragging by remember(item) { mutableStateOf<Float?>(null) }
    var touching by remember(item) { mutableStateOf(false) }
    // Tras soltar, conserva el valor hasta que el reproductor lo alcanza; así la barra no retrocede.
    LaunchedEffect(position) { if (dragging != null && !touching) dragging = null }
    val shown = dragging?.toLong() ?: position
    val description = stringResource(R.string.position)
    val spoken = "${formatDuration(shown)} / ${formatDuration(durationMs)}"
    TmSlider(
        shown.toFloat().coerceIn(0f, durationMs.toFloat().coerceAtLeast(1f)), { touching = true; dragging = it },
        Modifier.fillMaxWidth().semantics { contentDescription = description; stateDescription = spoken },
        range = 0f..durationMs.toFloat().coerceAtLeast(1f), enabled = durationMs > 0,
        onFinished = { dragging?.let { onSeek(it.toLong()) }; touching = false },
    )
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(formatDuration(shown), style = TechnicalText, color = TmColors.Muted)
        Text(formatDuration(durationMs), style = TechnicalText, color = TmColors.Muted)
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
                        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, color = if (i == state.index) TmColors.Accent else TmColors.Text)
                        Text(item.artist ?: stringResource(R.string.unknown_artist), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = TmColors.Muted)
                    }
                    IconButton({ app.player.moveInQueue(i, i - 1) }, enabled = i > 0) { Icon(Icons.Outlined.ArrowUpward, stringResource(R.string.move_up), Modifier.size(20.dp)) }
                    IconButton({ app.player.moveInQueue(i, i + 1) }, enabled = i < state.queue.lastIndex) { Icon(Icons.Outlined.ArrowDownward, stringResource(R.string.move_down), Modifier.size(20.dp)) }
                    IconButton({ app.player.removeFromQueue(i) }) { Icon(Icons.Outlined.Close, stringResource(R.string.remove_from_queue), Modifier.size(20.dp)) }
                }
            }
        }
    }
}
