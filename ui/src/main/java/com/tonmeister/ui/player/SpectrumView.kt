package com.tonmeister.ui.player

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tonmeister.domain.audio.AudioSettings
import com.tonmeister.domain.player.BandExcess
import com.tonmeister.domain.player.SpectrumFrame
import com.tonmeister.ui.R
import com.tonmeister.ui.common.TmSlider
import com.tonmeister.ui.common.formatDb
import com.tonmeister.ui.common.formatHz
import com.tonmeister.ui.output.BypassNotice
import com.tonmeister.ui.theme.TechnicalText
import com.tonmeister.ui.theme.TmColors
import java.util.Locale

/** Caída del pico en cada análisis. */
private const val PEAK_FALL = 0.012f

/** Espectro de lo que suena, con los excesos sostenidos resaltados. [track] reinicia el análisis en cada canción. */
@Composable
internal fun Spectrum(vm: PlayerViewModel, saved: Float, track: Any?) {
    var sensitivity by remember(saved) { mutableFloatStateOf(saved) }
    val current by rememberUpdatedState(sensitivity)
    var frame by remember { mutableStateOf(SpectrumFrame(FloatArray(0))) }
    // Marca de pico de cada banda: sube con ella y cae despacio.
    var peaks by remember { mutableStateOf(FloatArray(0)) }
    val lifecycle = LocalLifecycleOwner.current
    // Fuera de la pantalla no se analiza nada.
    LaunchedEffect(lifecycle, track) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.spectrum.frames { current }.collect { new ->
        peaks = FloatArray(new.levels.size) { i -> maxOf(new.levels[i], (peaks.getOrElse(i) { 0f } - PEAK_FALL).coerceAtLeast(0f)) }
        frame = new
    } } }
    val label = stringResource(R.string.spectrum_sensitivity)
    Column(Modifier.fillMaxSize().testTag("view_spectrum")) {
        BypassNotice(Modifier.padding(bottom = 4.dp))
        Bars(frame, peaks, Modifier.fillMaxWidth().weight(1f))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
            Text("40 Hz", style = TechnicalText, color = TmColors.Muted)
            Text("16 kHz", style = TechnicalText, color = TmColors.Muted)
        }
        Guide(frame.excesses)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Tune, null, Modifier.size(18.dp), tint = TmColors.Muted)
            TmSlider(
                sensitivity, { sensitivity = it }, Modifier.weight(1f).padding(start = 12.dp).semantics { contentDescription = label },
                onFinished = { vm.setSensitivity(sensitivity) },
            )
        }
    }
}

@Composable
private fun Bars(frame: SpectrumFrame, peaks: FloatArray, modifier: Modifier) {
    val description = stringResource(R.string.spectrum_desc)
    val measurer = rememberTextMeasurer()
    Canvas(modifier.semantics { contentDescription = description }) {
        val bars = frame.levels
        if (bars.isEmpty()) return@Canvas
        val step = size.width / bars.size
        val width = step * 0.62f
        val floor = 2.dp.toPx()
        // La frecuencia va escrita sobre cada zona: el aviso no depende solo del color.
        var free = 0f
        frame.excesses.orEmpty().sortedBy { it.bars.first }.forEach { e ->
            val left = e.bars.first * step
            val zone = Size((e.bars.last - e.bars.first + 1) * step, size.height)
            drawRoundRect(TmColors.Alert.copy(alpha = 0.14f), Offset(left, 0f), zone, CornerRadius(6.dp.toPx()))
            val text = measurer.measure(formatHz(e.frequency), TechnicalText.copy(color = TmColors.Alert), maxLines = 1)
            val x = (left + zone.width / 2 - text.size.width / 2).coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f))
            if (x >= free) {
                drawText(text, topLeft = Offset(x, 4.dp.toPx()))
                free = x + text.size.width + 6.dp.toPx()
            }
        }
        bars.forEachIndexed { i, v ->
            val h = maxOf(floor, v * size.height)
            val marked = frame.excesses.orEmpty().any { i in it.bars }
            // Graves en cian y agudos en violeta.
            val color = if (marked) TmColors.Alert else lerp(TmColors.Accent, TmColors.Secondary, i / (bars.size - 1f).coerceAtLeast(1f))
            val x = i * step + (step - width) / 2
            drawRoundRect(color, Offset(x, size.height - h), Size(width, h), CornerRadius(width / 2))
            val peak = peaks.getOrElse(i) { 0f } * size.height
            if (peak > h + floor * 2) drawRoundRect(color.copy(alpha = 0.55f), Offset(x, size.height - peak), Size(width, floor), CornerRadius(floor))
        }
    }
}

/** Qué bajar en el ecualizador. Al pulsarla explica cómo se mide y da los valores para el modo Advanced. */
@Composable
private fun Guide(excesses: List<BandExcess>?) {
    var explaining by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.guide_title)) { explaining = true }.heightIn(min = 40.dp).padding(vertical = 4.dp).testTag("spectrum_guide"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (excesses.isNullOrEmpty()) Text(
                stringResource(if (excesses == null) R.string.guide_listening else R.string.guide_clear), style = MaterialTheme.typography.bodySmall, color = TmColors.Muted,
            )
            excesses.orEmpty().forEach { e ->
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(stringResource(character(e.frequency)), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = TmColors.Alert, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.guide_cut, formatDb(-e.cutDb), formatHz(AudioSettings.GRAPHIC_FREQUENCIES[e.graphicBand])), style = TechnicalText, color = TmColors.Soft, maxLines = 1)
                }
            }
        }
        Icon(Icons.Outlined.Info, null, Modifier.padding(start = 12.dp).size(18.dp), tint = TmColors.Muted)
    }
    if (explaining) AlertDialog(
        { explaining = false }, { TextButton({ explaining = false }) { Text(stringResource(R.string.close)) } }, title = { Text(stringResource(R.string.guide_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                excesses.orEmpty().forEach { e ->
                    Column {
                        Text(stringResource(character(e.frequency)), style = MaterialTheme.typography.titleMedium, color = TmColors.Alert)
                        Text(stringResource(R.string.guide_excess, formatHz(e.frequency), formatDb(e.excessDb)))
                        Text(stringResource(R.string.guide_graphic, formatDb(-e.cutDb), formatHz(AudioSettings.GRAPHIC_FREQUENCIES[e.graphicBand])))
                        Text(stringResource(R.string.guide_parametric, formatHz(e.frequency), formatDb(-e.cutDb), "%.1f".format(Locale.ROOT, e.q)))
                    }
                }
                Text(stringResource(R.string.guide_explained), style = MaterialTheme.typography.bodySmall, color = TmColors.Muted)
            }
        },
    )
}

/** Cómo suele describirse el exceso en cada zona. */
@StringRes
private fun character(hz: Double) = when {
    hz < 120 -> R.string.guide_boomy
    hz < 250 -> R.string.guide_heavy
    hz < 500 -> R.string.guide_muddy
    hz < 1_000 -> R.string.guide_boxy
    hz < 2_000 -> R.string.guide_nasal
    hz < 5_000 -> R.string.guide_harsh
    hz < 9_000 -> R.string.guide_sibilant
    else -> R.string.guide_hissy
}
