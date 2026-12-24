package com.tonmeister.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.tonmeister.domain.playback.PlaybackState
import com.tonmeister.domain.player.MusicSource
import com.tonmeister.domain.player.PlayerPrefs
import com.tonmeister.domain.player.PlayerView
import com.tonmeister.ui.R
import com.tonmeister.ui.common.Artwork
import com.tonmeister.ui.common.TmSlider
import com.tonmeister.ui.lyrics.LyricsPanel
import com.tonmeister.ui.theme.TechnicalText
import com.tonmeister.ui.theme.TmColors

/** Selector sobrio, común a la fuente musical y a los modos de visualización. */
@Composable
fun <T> Selector(options: List<Pair<T, Int>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) =
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (value, label) ->
            SegmentedButton(
                value == selected, { onSelect(value) }, SegmentedButtonDefaults.itemShape(i, options.size, MaterialTheme.shapes.small), icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = TmColors.GraphiteHigh, activeContentColor = TmColors.Cyan, activeBorderColor = Color.Transparent,
                    inactiveContainerColor = TmColors.Graphite, inactiveContentColor = TmColors.GrayText, inactiveBorderColor = Color.Transparent,
                ),
            ) { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }

/** Cambio rápido entre la biblioteca local y Spotify, común a Inicio, Biblioteca y el reproductor. */
@Composable
fun SourceSelector(vm: PlayerViewModel, modifier: Modifier = Modifier) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    Selector(listOf(MusicSource.LOCAL to R.string.source_local, MusicSource.SPOTIFY to R.string.source_spotify), prefs?.source, { it?.let(vm::setSource) }, modifier)
}

/** Área de la reproducción local que ocupa la portada, la letra o el espectro. */
@Composable
internal fun Visual(vm: PlayerViewModel, prefs: PlayerPrefs, state: PlaybackState, modifier: Modifier) =
    AnimatedContent(
        prefs.view, modifier,
        transitionSpec = { (fadeIn(tween(320)) + scaleIn(tween(320), 0.97f)) togetherWith fadeOut(tween(180)) },
        contentAlignment = Alignment.Center, label = "view",
    ) { view ->
        when (view) {
            PlayerView.COVER -> Cover(state)
            PlayerView.LYRICS -> LyricsPanel(Modifier.testTag("view_lyrics"))
            PlayerView.SPECTRUM -> Spectrum(vm, prefs.spectrumSensitivity)
        }
    }

/** Portada con un halo y un acercamiento muy lentos. Se detienen en pausa y si el sistema desactiva las animaciones. */
@Composable
private fun Cover(state: PlaybackState) {
    val amount = animateFloatAsState(if (state.isPlaying) 1f else 0f, tween(900), label = "ambient")
    val alive by remember { derivedStateOf { amount.value > 0f } }
    val phase: State<Float> = if (alive) {
        rememberInfiniteTransition(label = "ambient").animateFloat(
            0f, 1f, infiniteRepeatable(tween(9_000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "phase",
        )
    } else remember { mutableFloatStateOf(0f) }
    Box(
        Modifier.fillMaxSize().testTag("view_cover").drawBehind {
            val glow = amount.value * (0.05f + 0.06f * phase.value)
            if (glow > 0f) drawCircle(
                Brush.radialGradient(listOf(TmColors.Cyan.copy(alpha = glow), Color.Transparent), radius = size.minDimension * 0.72f),
                radius = size.minDimension * 0.72f,
            )
        },
        Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.large)) {
            AnimatedContent(state.current?.artworkUri, transitionSpec = { fadeIn(tween(500)) togetherWith fadeOut(tween(500)) }, label = "cover") {
                Artwork(it, Modifier.fillMaxSize().graphicsLayer {
                    val s = 1f + 0.035f * phase.value * amount.value
                    scaleX = s
                    scaleY = s
                })
            }
        }
    }
}

/** Caída del pico en cada análisis. */
private const val PEAK_FALL = 0.012f

@Composable
private fun Spectrum(vm: PlayerViewModel, saved: Float) {
    var sensitivity by remember(saved) { mutableFloatStateOf(saved) }
    val current by rememberUpdatedState(sensitivity)
    var levels by remember { mutableStateOf(FloatArray(0)) }
    // Marca de pico de cada banda: sube con ella y cae despacio.
    var peaks by remember { mutableStateOf(FloatArray(0)) }
    val lifecycle = LocalLifecycleOwner.current
    // Fuera de la pantalla no se analiza nada.
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.spectrum.frames { current }.collect { new ->
        peaks = FloatArray(new.size) { i -> maxOf(new[i], (peaks.getOrElse(i) { 0f } - PEAK_FALL).coerceAtLeast(0f)) }
        levels = new
    } } }
    val description = stringResource(R.string.spectrum_desc)
    val label = stringResource(R.string.spectrum_sensitivity)
    Column(Modifier.fillMaxSize().testTag("view_spectrum")) {
        Canvas(Modifier.fillMaxWidth().weight(1f).semantics { contentDescription = description }) {
            val bars = levels
            if (bars.isEmpty()) return@Canvas
            val step = size.width / bars.size
            val width = step * 0.62f
            val floor = 2.dp.toPx()
            bars.forEachIndexed { i, v ->
                val h = maxOf(floor, v * size.height)
                // Graves en cian y agudos en violeta.
                val color = lerp(TmColors.Cyan, TmColors.Violet, i / (bars.size - 1f).coerceAtLeast(1f))
                val x = i * step + (step - width) / 2
                drawRoundRect(color, Offset(x, size.height - h), Size(width, h), CornerRadius(width / 2))
                val peak = peaks.getOrElse(i) { 0f } * size.height
                if (peak > h + floor * 2) drawRoundRect(color.copy(alpha = 0.55f), Offset(x, size.height - peak), Size(width, floor), CornerRadius(floor))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
            Text("40 Hz", style = TechnicalText, color = TmColors.GrayText)
            Text("16 kHz", style = TechnicalText, color = TmColors.GrayText)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Tune, null, Modifier.size(18.dp), tint = TmColors.GrayText)
            TmSlider(
                sensitivity, { sensitivity = it }, Modifier.weight(1f).padding(start = 12.dp).semantics { contentDescription = label },
                onFinished = { vm.setSensitivity(sensitivity) },
            )
        }
    }
}
