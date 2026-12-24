package com.tonmeister.ui.lyrics

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tonmeister.domain.library.LibraryRepository
import com.tonmeister.domain.lyrics.LrcParser
import com.tonmeister.domain.lyrics.Lyrics
import com.tonmeister.domain.lyrics.LyricsLookup
import com.tonmeister.domain.lyrics.LyricsRepository
import com.tonmeister.domain.lyrics.LyricsSource
import com.tonmeister.domain.lyrics.ScoredLyrics
import com.tonmeister.domain.model.Track
import com.tonmeister.domain.playback.PlaybackController
import com.tonmeister.ui.R
import com.tonmeister.ui.common.EmptyState
import com.tonmeister.ui.common.MediaRow
import com.tonmeister.ui.common.ScreenHeader
import com.tonmeister.ui.common.formatDuration
import com.tonmeister.ui.metadata.remoteMessage
import com.tonmeister.ui.theme.TechnicalText
import com.tonmeister.ui.theme.TmColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LyricsViewModel @Inject constructor(
    val player: PlaybackController, library: LibraryRepository, private val repository: LyricsRepository,
) : ViewModel() {
    val track = player.state.map { it.current?.trackId }.distinctUntilChanged()
        .flatMapLatest { if (it == null) flowOf(null) else library.track(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val lyrics = track.flatMapLatest { t -> if (t == null) flowOf(null) else repository.lyrics(t.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null mientras busca. */
    private val _lookup = MutableStateFlow<LyricsLookup?>(null)
    val lookup = _lookup.asStateFlow()

    val activeLine = combine(lyrics, player.positionMs) { l, p -> if (l == null) -1 else LrcParser.activeIndex(l.synced, p - l.offsetMs) }
        .distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), -1)

    init {
        viewModelScope.launch { track.distinctUntilChangedBy { it?.id }.collectLatest { t -> if (t != null) find { repository.load(t) } } }
    }

    private suspend fun find(block: suspend () -> LyricsLookup) {
        _lookup.value = null
        _lookup.value = block()
    }

    fun searchOnline() = act { t -> find { repository.searchOnline(t) } }
    fun choose(option: ScoredLyrics) = act { t -> repository.choose(t.id, option); _lookup.value = LyricsLookup.Found }
    fun shift(ms: Long) = act { t -> lyrics.value?.let { repository.setOffset(t.id, it.offsetMs + ms) } }
    fun save(text: String) = act { t -> repository.saveManual(t.id, text); _lookup.value = LyricsLookup.Found }
    fun delete() = act { t -> repository.delete(t.id); _lookup.value = LyricsLookup.NotFound }
    private fun act(block: suspend (Track) -> Unit) { viewModelScope.launch { track.value?.let { block(it) } } }
}

@Composable
fun LyricsScreen(onBack: () -> Unit, vm: LyricsViewModel = hiltViewModel()) {
    val track by vm.track.collectAsStateWithLifecycle()
    val lyrics by vm.lyrics.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().testTag("lyrics")) {
        ScreenHeader(track?.title ?: stringResource(R.string.lyrics), onBack) {
            IconButton(vm::searchOnline) { Icon(Icons.Outlined.TravelExplore, stringResource(R.string.lyrics_search)) }
            IconButton({ editing = true }) { Icon(Icons.Outlined.Edit, stringResource(R.string.lyrics_edit)) }
            if (lyrics != null) IconButton(vm::delete) { Icon(Icons.Outlined.Delete, stringResource(R.string.lyrics_delete)) }
        }
        LyricsPanel(vm = vm)
    }
    if (editing) {
        var text by rememberSaveable { mutableStateOf(lyrics?.plain ?: "") }
        AlertDialog(
            { editing = false }, title = { Text(stringResource(R.string.lyrics_edit)) },
            text = { OutlinedTextField(text, { text = it }, Modifier.heightIn(max = 320.dp), label = { Text(stringResource(R.string.lyrics_edit_hint)) }) },
            confirmButton = { TextButton({ vm.save(text); editing = false }, enabled = text.isNotBlank()) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ editing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** La letra de lo que suena; la comparten la pantalla completa y la de reproducción. */
@Composable
fun LyricsPanel(modifier: Modifier = Modifier, vm: LyricsViewModel = hiltViewModel()) {
    val lyrics by vm.lyrics.collectAsStateWithLifecycle()
    val lookup by vm.lookup.collectAsStateWithLifecycle()
    Box(modifier.fillMaxSize()) {
        val l = lyrics
        val state = lookup
        when {
            state is LyricsLookup.Ambiguous -> Options(state.options, vm::choose)
            l != null && l.instrumental -> EmptyState(stringResource(R.string.lyrics_instrumental), stringResource(R.string.lyrics_from, sourceName(l.source)))
            l != null && l.synced.isNotEmpty() -> Synced(l, vm)
            l != null -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                Text(l.plain.orEmpty(), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium, lineHeight = 32.sp))
                Footer(l)
            }
            state == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            else -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.Center) {
                EmptyState(
                    stringResource(R.string.lyrics_none),
                    if (state is LyricsLookup.Failed) remoteMessage(state.reason) else stringResource(R.string.lyrics_none_hint),
                ) { TextButton(vm::searchOnline) { Text(stringResource(R.string.lyrics_search)) } }
            }
        }
    }
}

@Composable
private fun Synced(l: Lyrics, vm: LyricsViewModel) {
    val active by vm.activeLine.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    // La línea actual se ilumina con un resplandor muy contenido, si está activado.
    val lit = MaterialTheme.typography.headlineMedium.copy(shadow = if (TmColors.glow) Shadow(TmColors.Accent.copy(alpha = 0.55f), blurRadius = 22f) else null)
    LaunchedEffect(active) {
        // No arrebata el desplazamiento al usuario mientras explora la letra.
        if (active < 0 || list.isScrollInProgress) return@LaunchedEffect
        if (list.layoutInfo.visibleItemsInfo.none { it.index == active }) list.scrollToItem(active)
        val info = list.layoutInfo
        val item = info.visibleItemsInfo.find { it.index == active } ?: return@LaunchedEffect
        list.animateScrollBy(item.offset + item.size / 2f - info.viewportEndOffset * 0.4f, tween(420))
    }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(vertical = 40.dp)) {
            itemsIndexed(l.synced) { i, line ->
                val color by animateColorAsState(if (i == active) TmColors.Text else TmColors.Outline, tween(280), label = "line")
                Text(
                    line.text.ifEmpty { "♪" },
                    Modifier.fillMaxWidth().clickable { vm.player.seekTo(line.timeMs + l.offsetMs) }.padding(horizontal = 20.dp, vertical = 10.dp),
                    color = color, style = if (i == active) lit else MaterialTheme.typography.headlineMedium,
                )
            }
            item { Footer(l, Modifier.padding(horizontal = 20.dp)) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
            IconButton({ vm.shift(-250) }) { Icon(Icons.Outlined.Remove, stringResource(R.string.lyrics_earlier)) }
            Text(stringResource(R.string.lyrics_offset, "%+.2f s".format(Locale.ROOT, l.offsetMs / 1000.0)), style = TechnicalText, color = TmColors.Muted)
            IconButton({ vm.shift(250) }) { Icon(Icons.Outlined.Add, stringResource(R.string.lyrics_later)) }
        }
    }
}

@Composable
private fun sourceName(s: LyricsSource) = stringResource(
    when (s) { LyricsSource.EMBEDDED -> R.string.lyrics_embedded; LyricsSource.LRCLIB -> R.string.lyrics_lrclib; LyricsSource.USER -> R.string.lyrics_user },
)

@Composable
private fun Footer(l: Lyrics, modifier: Modifier = Modifier) = Column(modifier.padding(top = 24.dp)) {
    Text(stringResource(R.string.lyrics_from, sourceName(l.source)), style = MaterialTheme.typography.bodySmall, color = TmColors.Muted)
    if (!l.verified) Text(stringResource(R.string.lyrics_unverified), style = MaterialTheme.typography.bodySmall, color = TmColors.Accent)
}

@Composable
private fun Options(options: List<ScoredLyrics>, onChoose: (ScoredLyrics) -> Unit) = LazyColumn {
    item { Text(stringResource(R.string.lyrics_choose), Modifier.padding(16.dp), color = TmColors.Muted) }
    items(options, { it.candidate.externalId }) { o ->
        val c = o.candidate
        val kind = stringResource(if (c.instrumental) R.string.lyrics_kind_instrumental else if (c.lrc != null) R.string.lyrics_kind_synced else R.string.lyrics_kind_plain)
        MediaRow("${c.title} — ${c.artist}", listOfNotNull(kind, c.album, c.durationMs?.let(::formatDuration)).joinToString(" · "), null, { onChoose(o) }, trailing = "${(o.score * 100).toInt()} %")
    }
}
