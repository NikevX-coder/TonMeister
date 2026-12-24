package com.tonmeister.ui.appearance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Flare
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tonmeister.domain.appearance.AppTheme
import com.tonmeister.domain.appearance.Appearance
import com.tonmeister.domain.appearance.AppearanceRepository
import com.tonmeister.domain.appearance.Backdrop
import com.tonmeister.domain.appearance.Palette
import com.tonmeister.domain.appearance.Themes
import com.tonmeister.ui.R
import com.tonmeister.ui.common.ConfirmDialog
import com.tonmeister.ui.common.ScreenHeader
import com.tonmeister.ui.common.TmSlider
import com.tonmeister.ui.player.Selector
import com.tonmeister.ui.settings.Item
import com.tonmeister.ui.settings.Panel
import com.tonmeister.ui.theme.TechnicalText
import com.tonmeister.ui.theme.TmColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AppearanceViewModel @Inject constructor(private val repository: AppearanceRepository) : ViewModel() {
    /** Null hasta leer lo guardado. Aplica cada cambio a toda la interfaz. */
    val appearance = repository.appearance.onEach(TmColors::use).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun update(change: (Appearance) -> Appearance) = viewModelScope.launch { repository.update(change) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(onBack: () -> Unit, onEdit: (String?) -> Unit, vm: AppearanceViewModel = hiltViewModel()) {
    val saved by vm.appearance.collectAsStateWithLifecycle()
    val a = saved ?: return
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp).testTag("appearance")) {
        ScreenHeader(stringResource(R.string.look_title), onBack)
        Panel(R.string.look_themes) { ThemeGrid(Themes.all, a, vm) }
        Panel(R.string.look_mine) {
            if (a.custom.isNotEmpty()) ThemeGrid(a.custom, a, vm, onEdit)
            if (a.custom.size < Appearance.MAX_CUSTOM) Item(Icons.Outlined.Add, stringResource(R.string.look_new), stringResource(R.string.look_new_desc, a.theme.name)) { onEdit(null) }
        }
        Panel(R.string.look_background) {
            Selector(
                listOf(Backdrop.SOLID to R.string.look_solid, Backdrop.GRADIENT to R.string.look_gradient, Backdrop.COVER to R.string.look_cover),
                a.backdrop, { b -> vm.update { it.copy(backdrop = b) } }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Hint(when (a.backdrop) { Backdrop.SOLID -> R.string.look_solid_desc; Backdrop.GRADIENT -> R.string.look_gradient_desc; Backdrop.COVER -> R.string.look_cover_desc })
            Transparency(a, vm)
            Item(Icons.Outlined.Flare, stringResource(R.string.look_glow), stringResource(R.string.look_glow_desc), trailing = {
                val label = stringResource(R.string.look_glow)
                Switch(a.glow, { on -> vm.update { it.copy(glow = on) } }, Modifier.semantics { contentDescription = label })
            }) { vm.update { it.copy(glow = !it.glow) } }
        }
    }
}

@Composable
private fun Hint(text: Int) = Text(stringResource(text), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.Muted)

@Composable
private fun Transparency(a: Appearance, vm: AppearanceViewModel) {
    var value by remember(a.transparency) { mutableStateOf(a.transparency) }
    val label = stringResource(R.string.look_transparency)
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(label)
            val percent = (value * 100).roundToInt()
            Text(if (percent == 0) stringResource(R.string.look_opaque) else "$percent %", style = TechnicalText, color = TmColors.Muted)
        }
        TmSlider(
            value, { value = (it * 20).roundToInt() / 20f }, Modifier.fillMaxWidth().semantics { contentDescription = label }, 0f..Appearance.MAX_TRANSPARENCY,
            onFinished = { vm.update { it.copy(transparency = value) } },
        )
    }
    Hint(R.string.look_transparency_desc)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemeGrid(themes: List<AppTheme>, a: Appearance, vm: AppearanceViewModel, onEdit: ((String) -> Unit)? = null) = FlowRow(
    Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp),
) {
    themes.forEach { t ->
        val chosen = t.id == a.theme.id
        Column(
            Modifier.width(100.dp).clip(MaterialTheme.shapes.medium).selectable(chosen, role = Role.RadioButton) { vm.update { it.copy(selected = t.id) } }.padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Swatch(remember(t) { Palette.of(t) }, chosen)
            Text(t.name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (chosen) TmColors.Accent else TmColors.Text)
            if (onEdit != null) IconButton({ onEdit(t.id) }) { Icon(Icons.Outlined.Edit, stringResource(R.string.look_edit_named, t.name), Modifier.size(20.dp), tint = TmColors.Soft) }
        }
    }
}

/** Miniatura del tema: su fondo, un panel con dos líneas de texto y el acento. */
@Composable
private fun Swatch(p: Palette, chosen: Boolean) = Column(
    Modifier.fillMaxWidth().height(64.dp).clip(MaterialTheme.shapes.small).background(Color(p.background))
        .border(if (chosen) 2.dp else 1.dp, if (chosen) TmColors.Accent else TmColors.Outline.copy(alpha = 0.5f), MaterialTheme.shapes.small).padding(8.dp),
    Arrangement.SpaceBetween,
) {
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraSmall).background(Color(p.panel)).padding(6.dp), Arrangement.spacedBy(4.dp)) {
        Box(Modifier.width(44.dp).height(3.dp).background(Color(p.text), CircleShape))
        Box(Modifier.width(28.dp).height(3.dp).background(Color(p.muted), CircleShape))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        listOf(p.accent, p.secondary, p.detail).forEach { Box(Modifier.size(10.dp).background(Color(it), CircleShape)) }
    }
}

private val PARTS = listOf(R.string.look_part_background, R.string.look_part_panel, R.string.look_part_accent, R.string.look_part_secondary, R.string.look_part_detail)

/** [id] null crea un tema a partir del que está en uso. */
@Composable
fun ThemeEditorScreen(id: String?, onBack: () -> Unit, vm: AppearanceViewModel = hiltViewModel()) {
    val saved by vm.appearance.collectAsStateWithLifecycle()
    val a = saved ?: return
    val source = rememberSaveable(id) { (a.custom.find { it.id == id } ?: a.theme).run { arrayListOf(background, panel, accent, secondary, detail) } }
    val initial = stringResource(R.string.look_default_name)
    var name by rememberSaveable { mutableStateOf(a.custom.find { it.id == id }?.name ?: initial) }
    var colors by rememberSaveable { mutableStateOf(source) }
    var part by rememberSaveable { mutableIntStateOf(2) }
    var deleting by remember { mutableStateOf(false) }
    fun theme(newId: String) = AppTheme(newId, name.trim(), colors[0], colors[1], colors[2], colors[3], colors[4])
    fun set(color: Int) { colors = ArrayList(colors).also { it[part] = color } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp).testTag("theme_editor")) {
        ScreenHeader(stringResource(if (id == null) R.string.look_new else R.string.look_edit), onBack) {
            if (id != null) IconButton({ deleting = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
            TextButton({ val t = theme(id ?: (AppTheme.CUSTOM + UUID.randomUUID())); vm.update { it.with(t) }; onBack() }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) }
        }
        Preview(Palette.of(theme("propio-vista")))
        OutlinedTextField(
            name, { name = it.take(Appearance.MAX_NAME) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), label = { Text(stringResource(R.string.look_name)) },
            singleLine = true, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            PARTS.forEachIndexed { i, label ->
                Column(
                    Modifier.weight(1f).clip(MaterialTheme.shapes.small).selectable(i == part, role = Role.RadioButton) { part = i }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(40.dp).border(2.dp, if (i == part) TmColors.Accent else Color.Transparent, CircleShape).padding(4.dp).background(Color(colors[i]), CircleShape).border(1.dp, TmColors.Outline, CircleShape))
                    Text(stringResource(label), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1, color = if (i == part) TmColors.Accent else TmColors.Muted)
                }
            }
        }
        ColorPicker(part, colors[part], ::set)
        Hint(R.string.look_contrast)
    }
    if (deleting && id != null) ConfirmDialog(stringResource(R.string.look_delete_confirm, name), stringResource(R.string.delete), { deleting = false }) { vm.update { it.without(id) }; onBack() }
}

/** Tono, saturación y brillo, o el código del color. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorPicker(part: Int, color: Int, onColor: (Int) -> Unit) {
    // Se conserva aparte del color: un gris no recuerda su tono.
    var hsv by remember(part) { mutableStateOf(hsv(color)) }
    var code by remember(part) { mutableStateOf(hex(color)) }
    fun change(index: Int, value: Float) {
        hsv = hsv.copyOf().also { it[index] = value }
        val c = android.graphics.Color.HSVToColor(hsv)
        code = hex(c)
        onColor(c)
    }
    fun tone(h: Float, s: Float, v: Float) = Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        listOf(
            Triple(R.string.look_hue, 360f, List(7) { tone(it * 60f, 1f, 1f) }),
            Triple(R.string.look_saturation, 1f, listOf(tone(hsv[0], 0f, hsv[2]), tone(hsv[0], 1f, hsv[2]))),
            Triple(R.string.look_brightness, 1f, listOf(Color.Black, tone(hsv[0], hsv[1], 1f))),
        ).forEachIndexed { i, (label, max, track) ->
            val text = stringResource(label)
            Text(text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, color = TmColors.Muted)
            Slider(
                hsv[i], { change(i, it) }, Modifier.fillMaxWidth().semantics { contentDescription = text }, valueRange = 0f..max,
                thumb = { Box(Modifier.size(24.dp).background(TmColors.Text, CircleShape).padding(3.dp).background(Color(color), CircleShape)) },
                track = { Box(Modifier.fillMaxWidth().height(12.dp).background(Brush.horizontalGradient(track), CircleShape).border(1.dp, TmColors.Outline.copy(alpha = 0.6f), CircleShape)) },
            )
        }
        val parsed = parse(code)
        OutlinedTextField(
            code, { new ->
                code = new.take(7).uppercase()
                parse(code)?.let { hsv = hsv(it); onColor(it) }
            },
            Modifier.padding(top = 8.dp).width(180.dp).testTag("theme_code"), label = { Text(stringResource(R.string.look_code)) }, singleLine = true, isError = parsed == null,
            leadingIcon = { Icon(Icons.Outlined.Palette, null, Modifier.size(20.dp)) },
        )
    }
}

private fun hsv(color: Int) = FloatArray(3).also { android.graphics.Color.colorToHSV(color, it) }
private fun hex(color: Int) = "#%06X".format(color and 0xFFFFFF)
private fun parse(code: String) = code.trim().removePrefix("#").takeIf { c -> c.length == 6 && c.all { it in '0'..'9' || it in 'A'..'F' } }?.let { it.toInt(16) or (0xFF shl 24) }

/** El tema en una muestra del reproductor, antes de guardarlo. */
@Composable
private fun Preview(p: Palette) = Column(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(MaterialTheme.shapes.large).background(Color(p.background)).border(1.dp, Color(p.outline).copy(alpha = 0.5f), MaterialTheme.shapes.large).padding(16.dp),
    Arrangement.spacedBy(12.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.look_sample_title), style = MaterialTheme.typography.titleLarge, color = Color(p.text))
            Text(stringResource(R.string.look_sample_artist), style = MaterialTheme.typography.bodyMedium, color = Color(p.muted))
            Text("FLAC · 24 bit · 96 kHz", Modifier.padding(top = 2.dp), style = TechnicalText, color = Color(p.detail))
        }
        Box(Modifier.size(48.dp).background(Color(p.accent), CircleShape), Alignment.Center) { Icon(Icons.Filled.PlayArrow, null, tint = Color(p.onAccent)) }
    }
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(Color(p.panel)).padding(12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(stringResource(R.string.look_sample_panel), style = MaterialTheme.typography.bodyMedium, color = Color(p.text))
        Row(Modifier.height(24.dp), Arrangement.spacedBy(4.dp), Alignment.Bottom) {
            listOf(10, 18, 24, 15, 20, 8).forEachIndexed { i, h -> Box(Modifier.width(6.dp).height(h.dp).background(Color(if (i < 3) p.accent else p.secondary), CircleShape)) }
        }
    }
}
