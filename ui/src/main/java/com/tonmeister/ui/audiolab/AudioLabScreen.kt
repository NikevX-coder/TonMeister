package com.tonmeister.ui.audiolab

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.audio.AudioMode
import com.tonmeister.domain.audio.AudioProfile
import com.tonmeister.domain.audio.AudioSettings
import com.tonmeister.domain.audio.DspMeters
import com.tonmeister.domain.audio.FilterType
import com.tonmeister.domain.audio.OutputDevice
import com.tonmeister.domain.audio.OutputDiagnostics
import com.tonmeister.domain.audio.ParametricBand
import com.tonmeister.domain.audio.PassFilter
import com.tonmeister.domain.audio.PcmFormat
import com.tonmeister.ui.R
import com.tonmeister.ui.common.ConfirmDialog
import com.tonmeister.ui.common.DataLine
import com.tonmeister.ui.common.NameDialog
import com.tonmeister.ui.common.ScreenHeader
import com.tonmeister.ui.common.codecName
import com.tonmeister.ui.common.formatDb
import com.tonmeister.ui.common.formatHz
import com.tonmeister.ui.common.formatRate
import com.tonmeister.ui.theme.TechnicalText
import com.tonmeister.ui.theme.TmColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private val GRAB_RADIUS = 26.dp

private fun Double.step(size: Double) = (this / size).roundToInt() * size

@Composable
fun AudioLabScreen(vm: AudioLabViewModel = hiltViewModel()) {
    val loaded by vm.settings.collectAsStateWithLifecycle()
    val s = loaded ?: return
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val activeId by vm.activeId.collectAsStateWithLifecycle()
    val response by vm.response.collectAsStateWithLifecycle()
    var saving by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<AudioProfile?>(null) }
    val processing = s.mode != AudioMode.REFERENCE
    val advanced = s.mode == AudioMode.ADVANCED

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp).testTag("audio_lab")) {
        ScreenHeader(stringResource(R.string.nav_audio_lab)) {
            IconButton({ vm.update(AudioSettings(mode = s.mode)) }) { Icon(Icons.Outlined.RestartAlt, stringResource(R.string.lab_reset)) }
            IconButton({ saving = true }) { Icon(Icons.Outlined.Save, stringResource(R.string.lab_save_profile)) }
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            AudioMode.entries.forEachIndexed { i, m ->
                SegmentedButton(s.mode == m, { vm.update(s.copy(mode = m)) }, SegmentedButtonDefaults.itemShape(i, AudioMode.entries.size), icon = {}) {
                    Text(stringResource(when (m) { AudioMode.NORMAL -> R.string.mode_normal; AudioMode.REFERENCE -> R.string.mode_reference; AudioMode.ADVANCED -> R.string.mode_advanced }), maxLines = 1)
                }
            }
        }
        Text(
            stringResource(when (s.mode) { AudioMode.NORMAL -> R.string.mode_normal_desc; AudioMode.REFERENCE -> R.string.mode_reference_desc; AudioMode.ADVANCED -> R.string.mode_advanced_desc }),
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText,
        )
        ResponseGraph(response, processing)
        response?.takeIf { processing && it.maxDb > 0.05 }?.let { r ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(R.string.lab_peak_gain, formatDb(r.maxDb)), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText)
                TextButton({ vm.update(s.copy(preampDb = Math.floor((s.preampDb - r.maxDb) * 10) / 10)) }) { Text(stringResource(R.string.lab_fix_headroom)) }
            }
        }

        Section(R.string.lab_presets) {
            Text(
                stringResource(R.string.lab_active, profiles.find { it.id == activeId }?.name ?: stringResource(R.string.lab_custom)),
                style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText,
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                profiles.forEach { p ->
                    FilterChip(
                        p.id == activeId, { vm.apply(p) }, { Text(p.name) },
                        trailingIcon = if (p.builtIn) null else {
                            { IconButton({ deleting = p }) { Icon(Icons.Outlined.Close, stringResource(R.string.lab_delete_profile, p.name)) } }
                        },
                    )
                }
            }
        }
        Section(R.string.lab_preamp) {
            ValueSlider(R.string.lab_preamp, s.preampDb, AudioSettings.PREAMP_RANGE, ::formatDb, processing) { vm.update(s.copy(preampDb = it.step(0.1))) }
        }
        Section(R.string.lab_graphic) {
            Row(Modifier.fillMaxWidth().alpha(if (processing) 1f else 0.4f)) {
                AudioSettings.GRAPHIC_FREQUENCIES.forEachIndexed { i, f ->
                    BandSlider(f, s.graphicGainsDb[i], processing, Modifier.weight(1f)) { g ->
                        vm.update(s.copy(graphicGainsDb = s.graphicGainsDb.toMutableList().also { it[i] = g }))
                    }
                }
            }
            Text(stringResource(R.string.lab_graphic_hint), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText)
        }
        Section(R.string.lab_parametric) {
            s.parametric.forEachIndexed { i, band ->
                ParametricEditor(
                    i, band, advanced,
                    { b -> vm.update(s.copy(parametric = s.parametric.toMutableList().also { it[i] = b })) },
                    { vm.update(s.copy(parametric = s.parametric.filterIndexed { k, _ -> k != i })) },
                )
            }
            TextButton({ vm.update(s.copy(parametric = s.parametric + ParametricBand())) }, enabled = advanced && s.parametric.size < AudioSettings.MAX_PARAMETRIC_BANDS) {
                Icon(Icons.Outlined.Add, null)
                Text(stringResource(R.string.lab_add_band), Modifier.padding(start = 8.dp))
            }
        }
        Section(R.string.lab_filters) {
            PassEditor(R.string.type_high_pass, s.highPass, advanced) { vm.update(s.copy(highPass = it)) }
            PassEditor(R.string.type_low_pass, s.lowPass, advanced) { vm.update(s.copy(lowPass = it)) }
            ValueSlider(R.string.lab_bass, s.bassBoostDb, AudioSettings.BASS_RANGE, ::formatDb, advanced) { vm.update(s.copy(bassBoostDb = it.step(0.5))) }
            ValueSlider(R.string.lab_width, s.stereoWidth, AudioSettings.WIDTH_RANGE, { "${(it * 100).roundToInt()} %" }, advanced) { vm.update(s.copy(stereoWidth = it.step(0.05))) }
            val c = s.compressor
            ToggleLine(R.string.lab_compressor, null, c.enabled, advanced) { vm.update(s.copy(compressor = c.copy(enabled = it))) }
            if (c.enabled) {
                fun set(n: com.tonmeister.domain.audio.CompressorSettings) = vm.update(s.copy(compressor = n))
                ValueSlider(R.string.lab_threshold, c.thresholdDb, -60.0..0.0, ::formatDb, advanced) { set(c.copy(thresholdDb = it.step(0.5))) }
                ValueSlider(R.string.lab_ratio, c.ratio, 1.0..20.0, { "%.1f:1".format(Locale.ROOT, it) }, advanced) { set(c.copy(ratio = it.step(0.1))) }
                ValueSlider(R.string.lab_attack, c.attackMs, 0.1..200.0, { "%.1f ms".format(Locale.ROOT, it) }, advanced, log = true) { set(c.copy(attackMs = it)) }
                ValueSlider(R.string.lab_release, c.releaseMs, 10.0..2000.0, { "%.0f ms".format(Locale.ROOT, it) }, advanced, log = true) { set(c.copy(releaseMs = it)) }
                ValueSlider(R.string.lab_makeup, c.makeupDb, 0.0..24.0, ::formatDb, advanced) { set(c.copy(makeupDb = it.step(0.5))) }
            }
            ToggleLine(R.string.lab_limiter, R.string.lab_limiter_desc, s.limiterEnabled, processing) { vm.update(s.copy(limiterEnabled = it)) }
        }
        Section(R.string.lab_meters) {
            val meters by vm.meters.collectAsStateWithLifecycle(DspMeters())
            Meters(meters)
        }
        val diagnostics by vm.diagnostics.collectAsStateWithLifecycle()
        Section(R.string.lab_output) { OutputInfo(diagnostics) }
    }
    if (saving) NameDialog(
        stringResource(R.string.lab_save_profile), stringResource(R.string.lab_profile_name),
        profiles.find { it.id == activeId && !it.builtIn }?.name.orEmpty(), { saving = false },
    ) { vm.save(it); saving = false }
    deleting?.let { p -> ConfirmDialog(stringResource(R.string.lab_delete_profile, p.name), stringResource(R.string.delete), { deleting = null }) { vm.delete(p) } }
}

@Composable
private fun Section(title: Int, content: @Composable () -> Unit) {
    HorizontalDivider(Modifier.padding(top = 18.dp), color = TmColors.GraphiteHigh)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text(stringResource(title), Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleLarge)
        content()
    }
}

@Composable
private fun ResponseGraph(curve: ResponseCurve?, enabled: Boolean) {
    val description = stringResource(R.string.lab_response)
    Canvas(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(150.dp).background(TmColors.BlackSoft, MaterialTheme.shapes.small)
            .semantics { contentDescription = description },
    ) {
        val range = 24f
        fun y(db: Double) = size.height / 2 - (db.toFloat().coerceIn(-range, range) / range) * size.height / 2
        fun x(hz: Double) = (log10(hz / 20) / 3).toFloat() * size.width
        for (db in listOf(-12.0, 0.0, 12.0)) drawLine(if (db == 0.0) TmColors.Gray else TmColors.GraphiteHigh, Offset(0f, y(db)), Offset(size.width, y(db)), 1.dp.toPx())
        for (hz in listOf(100.0, 1000.0, 10_000.0)) drawLine(TmColors.GraphiteHigh, Offset(x(hz), 0f), Offset(x(hz), size.height), 1.dp.toPx())
        val db = curve?.db ?: return@Canvas
        val path = Path()
        db.forEachIndexed { i, v ->
            val px = i / (db.size - 1f) * size.width
            if (i == 0) path.moveTo(px, y(v)) else path.lineTo(px, y(v))
        }
        drawPath(path, if (enabled) TmColors.Brass else TmColors.Gray, style = Stroke(2.dp.toPx()))
    }
    // Cada etiqueta queda centrada bajo su línea; las de los extremos, dentro del marco.
    Layout(
        { listOf("20", "100", "1k", "10k", "20k").forEach { Text(it, style = TechnicalText.copy(fontSize = 10.sp), color = TmColors.GrayText) } },
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) { items, constraints ->
        val placed = items.map { it.measure(Constraints()) }
        layout(constraints.maxWidth, placed.maxOf { it.height }) {
            listOf(20.0, 100.0, 1_000.0, 10_000.0, 20_000.0).zip(placed) { hz, p ->
                val x = (log10(hz / 20) / 3 * constraints.maxWidth).toInt() - p.width / 2
                if (hz != 10_000.0 || constraints.maxWidth / 10 > p.width) p.place(x.coerceIn(0, constraints.maxWidth - p.width), 0)
            }
        }
    }
}

/** Fader vertical. Arrastre relativo: tocar la banda sin moverla no altera su valor. */
@Composable
private fun BandSlider(frequency: Double, gain: Double, enabled: Boolean, modifier: Modifier, onChange: (Double) -> Unit) {
    val range = AudioSettings.GAIN_RANGE
    val value by rememberUpdatedState(gain)
    val change by rememberUpdatedState(onChange)
    val label = stringResource(R.string.lab_band, formatHz(frequency))
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (gain == 0.0) "0.0" else "%+.1f".format(Locale.ROOT, gain), style = TechnicalText.copy(fontSize = 10.sp), color = if (gain == 0.0) TmColors.GrayText else TmColors.Brass, maxLines = 1)
        Canvas(
            Modifier.fillMaxWidth().height(170.dp).padding(vertical = 6.dp)
                .semantics {
                    contentDescription = label
                    stateDescription = formatDb(gain)
                    progressBarRangeInfo = ProgressBarRangeInfo(gain.toFloat(), -12f..12f)
                    if (enabled) setProgress { change(it.toDouble().step(0.5).coerceIn(range)); true } else disabled()
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // Solo el mando inicia el ajuste: desplazar la pantalla sobre los faders no debe moverlos.
                        val knobY = size.height * (0.5f - (value / 24).toFloat())
                        if (abs(down.position.y - knobY) > GRAB_RADIUS.toPx()) return@awaitEachGesture
                        val start = value
                        var moved = 0f
                        fun drag(delta: Float) {
                            moved += delta
                            change((start - moved / size.height * 24).step(0.1).coerceIn(range))
                        }
                        val slop = awaitVerticalTouchSlopOrCancellation(down.id) { event, over -> event.consume(); drag(over) }
                            ?: return@awaitEachGesture
                        verticalDrag(slop.id) { event -> drag(event.positionChange().y); event.consume() }
                    }
                }
                .pointerInput(enabled) { if (enabled) detectTapGestures(onDoubleTap = { change(0.0) }) },
        ) {
            val cx = size.width / 2
            val knob = Size(minOf(size.width * 0.72f, 30.dp.toPx()), 12.dp.toPx())
            val travel = size.height - knob.height
            fun y(db: Double) = knob.height / 2 + travel * (0.5f - (db / 24).toFloat())
            drawLine(TmColors.GraphiteHigh, Offset(cx, knob.height / 2), Offset(cx, size.height - knob.height / 2), 3.dp.toPx())
            drawLine(TmColors.Gray, Offset(cx - knob.width / 2, y(0.0)), Offset(cx + knob.width / 2, y(0.0)), 1.dp.toPx())
            drawLine(TmColors.Brass, Offset(cx, y(0.0)), Offset(cx, y(gain)), 3.dp.toPx())
            val top = Offset(cx - knob.width / 2, y(gain) - knob.height / 2)
            drawRoundRect(TmColors.Silver, top, knob, CornerRadius(2.dp.toPx()))
            drawLine(TmColors.Black, Offset(top.x + 3.dp.toPx(), y(gain)), Offset(top.x + knob.width - 3.dp.toPx(), y(gain)), 1.5.dp.toPx())
        }
        Text(formatHz(frequency).replace(" kHz", "k").replace(" Hz", ""), style = TechnicalText.copy(fontSize = 10.sp), color = TmColors.GrayText, maxLines = 1)
    }
}

@Composable
private fun ValueSlider(
    label: Int, value: Double, range: ClosedFloatingPointRange<Double>, format: (Double) -> String, enabled: Boolean, log: Boolean = false, onChange: (Double) -> Unit,
) {
    val name = stringResource(label)
    fun toUnit(v: Double) = if (log) log10(v / range.start) / log10(range.endInclusive / range.start) else (v - range.start) / (range.endInclusive - range.start)
    fun fromUnit(u: Double) = if (log) range.start * (range.endInclusive / range.start).pow(u) else range.start + u * (range.endInclusive - range.start)
    Column(Modifier.alpha(if (enabled) 1f else 0.4f)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(name, color = TmColors.Silver)
            Text(format(value), style = TechnicalText, color = TmColors.Brass)
        }
        Slider(
            toUnit(value).toFloat().coerceIn(0f, 1f), { onChange(fromUnit(it.toDouble()).coerceIn(range)) }, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = name; stateDescription = format(value) },
        )
    }
}

@Composable
private fun ToggleLine(label: Int, detail: Int?, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val name = stringResource(label)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).alpha(if (enabled) 1f else 0.4f), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name)
            detail?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText) }
        }
        Switch(checked, onChange, Modifier.semantics { contentDescription = name }, enabled = enabled)
    }
}

@Composable
private fun PassEditor(label: Int, f: PassFilter, enabled: Boolean, onChange: (PassFilter) -> Unit) {
    ToggleLine(label, null, f.enabled, enabled) { onChange(f.copy(enabled = it)) }
    if (f.enabled) ValueSlider(R.string.lab_frequency, f.frequency, AudioSettings.FREQUENCY_RANGE, ::formatHz, enabled, log = true) { onChange(f.copy(frequency = it)) }
}

private fun typeLabel(t: FilterType) = when (t) {
    FilterType.PEAK -> R.string.type_peak
    FilterType.LOW_SHELF -> R.string.type_low_shelf
    FilterType.HIGH_SHELF -> R.string.type_high_shelf
    FilterType.HIGH_PASS -> R.string.type_high_pass
    FilterType.LOW_PASS -> R.string.type_low_pass
    FilterType.NOTCH -> R.string.type_notch
}

@Composable
private fun ParametricEditor(index: Int, b: ParametricBand, enabled: Boolean, onChange: (ParametricBand) -> Unit, onRemove: () -> Unit) {
    val name = stringResource(R.string.lab_band_n, index + 1)
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).background(TmColors.BlackSoft, MaterialTheme.shapes.small).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(b.enabled, { onChange(b.copy(enabled = it)) }, Modifier.semantics { contentDescription = name }, enabled = enabled)
            IconButton(onRemove, enabled = enabled) { Icon(Icons.Outlined.Close, stringResource(R.string.lab_remove_band, index + 1)) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
            FilterType.entries.forEach { t -> FilterChip(b.type == t, { onChange(b.copy(type = t)) }, { Text(stringResource(typeLabel(t))) }, enabled = enabled) }
        }
        val active = enabled && b.enabled
        ValueSlider(R.string.lab_frequency, b.frequency, AudioSettings.FREQUENCY_RANGE, ::formatHz, active, log = true) { onChange(b.copy(frequency = it)) }
        if (b.type == FilterType.PEAK || b.type == FilterType.LOW_SHELF || b.type == FilterType.HIGH_SHELF) {
            ValueSlider(R.string.lab_gain, b.gainDb, AudioSettings.GAIN_RANGE, ::formatDb, active) { onChange(b.copy(gainDb = it.step(0.1))) }
        }
        ValueSlider(R.string.lab_q, b.q, AudioSettings.Q_RANGE, { "%.2f".format(Locale.ROOT, it) }, active, log = true) { onChange(b.copy(q = it)) }
    }
}

@Composable
private fun Meters(m: DspMeters) {
    LevelBar(R.string.lab_in, m.inputPeakDb)
    LevelBar(R.string.lab_out, m.outputPeakDb)
    DataLine(stringResource(R.string.lab_reduction), formatDb(m.limiterDb))
    DataLine(stringResource(R.string.lab_comp_reduction), formatDb(m.compressorDb))
    DataLine(stringResource(R.string.lab_clipped), m.clippedSamples.toString())
    DataLine(stringResource(R.string.lab_cpu), "%.1f %%".format(Locale.ROOT, m.cpuLoad * 100))
}

@Composable
private fun LevelBar(label: Int, db: Double) {
    DataLine(stringResource(label), if (db == Double.NEGATIVE_INFINITY) "−∞ dBFS" else "%.1f dBFS".format(Locale.ROOT, db))
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        drawRect(TmColors.Graphite)
        val k = ((db.coerceAtLeast(-60.0) + 60) / 60).toFloat().coerceIn(0f, 1f)
        drawRect(if (db > -0.2) TmColors.Alert else TmColors.Silver, size = Size(size.width * k, size.height))
    }
}

@Composable
private fun OutputInfo(d: OutputDiagnostics) {
    if (d.track == null) {
        Text(stringResource(R.string.lab_idle), color = TmColors.GrayText)
        return
    }
    fun PcmFormat.text() = "$encoding · ${formatRate(sampleRate)} · $channels ch"
    d.device?.let { v ->
        val kind = stringResource(
            when (v.kind) {
                OutputDevice.Kind.SPEAKER -> R.string.kind_speaker; OutputDevice.Kind.WIRED -> R.string.kind_wired
                OutputDevice.Kind.BLUETOOTH -> R.string.kind_bluetooth; OutputDevice.Kind.USB -> R.string.kind_usb
                OutputDevice.Kind.HDMI -> R.string.kind_hdmi; OutputDevice.Kind.OTHER -> R.string.kind_other
            },
        )
        DataLine(stringResource(R.string.lab_device), "$kind · ${v.name}")
    }
    d.source?.let { DataLine(stringResource(R.string.lab_source_format), "${codecName("audio/" + it.encoding)} · ${formatRate(it.sampleRate)} · ${it.channels} ch") }
    d.decoder?.let { DataLine(stringResource(R.string.lab_source), it) }
    d.track?.let { DataLine(stringResource(R.string.lab_track_format), it.text()) }
    d.mixerSampleRate?.let { DataLine(stringResource(R.string.lab_mixer), formatRate(it)) }
    d.systemResampling?.let { DataLine(stringResource(R.string.lab_resampling), stringResource(if (it) R.string.lab_resampling_yes else R.string.lab_resampling_no)) }
    d.device?.let { v ->
        DataLine(stringResource(R.string.lab_rates), v.sampleRates.joinToString(", ", transform = ::formatRate).ifEmpty { stringResource(R.string.lab_rates_none) })
        DataLine(stringResource(R.string.lab_bitperfect), v.bitPerfectRates.joinToString(", ", transform = ::formatRate).ifEmpty { stringResource(R.string.lab_bitperfect_none) })
    }
    DataLine(stringResource(R.string.lab_underruns), d.underruns.toString())
}
