package com.tonmeister.ui.output

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.MediaRouter2
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CastConnected
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Speaker
import androidx.compose.material.icons.outlined.SpeakerGroup
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tonmeister.domain.audio.AudioEngineMonitor
import com.tonmeister.domain.audio.OutputDevice
import com.tonmeister.domain.playback.AudioOutputs
import com.tonmeister.domain.playback.NetworkOutputError
import com.tonmeister.domain.playback.NetworkOutputs
import com.tonmeister.ui.R
import com.tonmeister.ui.common.TmSlider
import com.tonmeister.ui.settings.Item
import com.tonmeister.ui.theme.TmColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class OutputViewModel @Inject constructor(val outputs: AudioOutputs, monitor: AudioEngineMonitor) : ViewModel() {
    val diagnostics = monitor.diagnostics
}

/** Elige dónde suena la música. [network] a falso, con Spotify, deja solo las salidas que gestiona Android. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutputSheet(network: Boolean, onDismiss: () -> Unit, vm: OutputViewModel = hiltViewModel()) {
    val s by vm.outputs.state.collectAsStateWithLifecycle()
    val device = vm.diagnostics.collectAsStateWithLifecycle().value.device
    val context = LocalContext.current
    if (network) DisposableEffect(Unit) {
        vm.outputs.search()
        onDispose { vm.outputs.stopSearch() }
    }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = TmColors.Bar) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp).testTag("output_sheet")) {
            Text(stringResource(R.string.out_title), Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            val here = !network || s.active == null
            Item(
                if (device?.kind == OutputDevice.Kind.BLUETOOTH) Icons.Outlined.Bluetooth else Icons.Outlined.Smartphone, stringResource(R.string.out_here),
                device?.name?.takeIf { here }, trailing = if (here) { { Chosen() } } else null,
                onClick = if (here) null else { { vm.outputs.select(null) } },
            )
            Heading(R.string.out_bluetooth)
            Item(Icons.Outlined.SpeakerGroup, stringResource(R.string.out_switch), stringResource(R.string.out_switch_desc)) { showSwitcher(context) }
            Item(Icons.Outlined.Bluetooth, stringResource(R.string.out_pair), stringResource(R.string.out_pair_desc)) { openBluetooth(context) }
            var steps by remember { mutableStateOf(false) }
            Item(Icons.Outlined.Info, stringResource(R.string.out_alexa), if (steps) stringResource(R.string.out_alexa_steps) else null) { steps = !steps }
            if (network) Network(s, vm.outputs) else Note(R.string.out_spotify)
        }
    }
}

@Composable
private fun Network(s: NetworkOutputs, outputs: AudioOutputs) {
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Heading(R.string.out_network) }
        if (s.searching) CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), strokeWidth = 2.dp)
        else IconButton(outputs::search) { Icon(Icons.Outlined.Refresh, stringResource(R.string.out_search_again)) }
    }
    s.found.forEach { o ->
        val active = o.id == s.active?.id
        Item(
            Icons.Outlined.Speaker, o.name, if (o.id == s.connecting?.id) stringResource(R.string.out_connecting) else o.model,
            trailing = if (active) { { Chosen() } } else null, onClick = if (active) null else { { outputs.select(o) } },
        )
        if (active) s.volume?.let { Volume(it, outputs) }
    }
    if (s.found.isEmpty()) Note(if (s.searching) R.string.out_searching else R.string.out_none)
    when (s.error) {
        NetworkOutputError.NO_NETWORK -> R.string.out_err_network
        NetworkOutputError.UNREACHABLE -> R.string.out_err_unreachable
        NetworkOutputError.LOST -> R.string.out_err_lost
        null -> null
    }?.let { Text(stringResource(it), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = TmColors.Alert, style = MaterialTheme.typography.bodyMedium) }
    Note(R.string.out_network_note)
}

@Composable
private fun Volume(value: Int, outputs: AudioOutputs) {
    var shown by remember(value) { mutableStateOf(value.toFloat()) }
    val label = stringResource(R.string.out_volume)
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Outlined.VolumeUp, null, Modifier.size(20.dp), tint = TmColors.Muted)
        TmSlider(
            shown, { shown = it }, Modifier.weight(1f).padding(start = 12.dp).semantics { contentDescription = label }, 0f..100f,
            onFinished = { outputs.setVolume(shown.toInt()) },
        )
    }
}

@Composable
private fun Chosen() = Icon(Icons.Outlined.CheckCircle, stringResource(R.string.out_chosen), tint = TmColors.Accent)

@Composable
private fun Heading(text: Int) = Text(stringResource(text), Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp).semantics { heading() }, color = TmColors.Muted, style = MaterialTheme.typography.labelLarge)

@Composable
private fun Note(text: Int) = Text(stringResource(text), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = TmColors.Muted)

/** Botón de la cabecera del reproductor. */
@Composable
fun OutputButton(network: Boolean, vm: OutputViewModel = hiltViewModel()) {
    val s by vm.outputs.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val remote = network && s.active != null
    IconButton({ open = true }) {
        Icon(if (remote) Icons.Outlined.CastConnected else Icons.Outlined.SpeakerGroup, stringResource(R.string.out_title), tint = if (remote) TmColors.Accent else TmColors.Text)
    }
    if (open) OutputSheet(network, { open = false }, vm)
}

/** Solo mientras suena en un equipo de la red: dice en cuál y permite cambiarlo. */
@Composable
fun ActiveOutput(vm: OutputViewModel = hiltViewModel()) {
    val s by vm.outputs.state.collectAsStateWithLifecycle()
    val active = s.active ?: return
    var open by remember { mutableStateOf(false) }
    TextButton({ open = true }) {
        Icon(Icons.Outlined.CastConnected, null, Modifier.size(18.dp))
        Text(stringResource(R.string.out_playing_on, active.name), Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (open) OutputSheet(true, { open = false }, vm)
}

/** El equipo decodifica el archivo por su cuenta: ni el ecualizador ni el espectro lo alcanzan. */
@Composable
fun BypassNotice(modifier: Modifier = Modifier, vm: OutputViewModel = hiltViewModel()) {
    val s by vm.outputs.state.collectAsStateWithLifecycle()
    s.active?.let { Text(stringResource(R.string.out_bypass, it.name), modifier, style = MaterialTheme.typography.bodySmall, color = TmColors.Detail) }
}

/** El selector de Android muestra altavoces y auriculares ya vinculados. Si no existe, abre los ajustes. */
private fun showSwitcher(context: Context) {
    if (!MediaRouter2.getInstance(context).showSystemOutputSwitcher()) openBluetooth(context)
}

private fun openBluetooth(context: Context) = try {
    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
} catch (_: ActivityNotFoundException) {
    context.startActivity(Intent(Settings.ACTION_SETTINGS))
}
