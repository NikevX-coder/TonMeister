package com.tonmeister.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.tonmeister.domain.model.Track
import com.tonmeister.ui.R
import com.tonmeister.ui.theme.TechnicalText
import com.tonmeister.ui.theme.TmColors

@Composable
fun Artwork(model: Any?, modifier: Modifier = Modifier, icon: ImageVector = Icons.Outlined.Album) {
    val placeholder: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().background(TmColors.Graphite), Alignment.Center) {
            Icon(icon, null, Modifier.fillMaxSize(0.42f), tint = TmColors.Gray)
        }
    }
    Box(modifier.clip(MaterialTheme.shapes.small)) {
        if (model == null) placeholder()
        else SubcomposeAsyncImage(
            model, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            loading = { placeholder() }, error = { placeholder() },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaRow(
    title: String,
    subtitle: String,
    artwork: Any?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.Album,
    highlighted: Boolean = false,
    trailing: String? = null,
    onMenu: (() -> Unit)? = null,
    menuIcon: ImageVector = Icons.Outlined.MoreVert,
    menuLabel: Int = R.string.more_options,
) {
    Row(
        modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onMenu)
            .heightIn(min = 64.dp).padding(start = 16.dp, end = if (onMenu == null) 16.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(artwork, Modifier.size(48.dp), icon)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(
                title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium,
                color = if (highlighted) TmColors.Cyan else TmColors.White,
            )
            Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = TmColors.GrayText)
        }
        if (trailing != null) Text(trailing, style = TechnicalText, color = TmColors.GrayText)
        if (onMenu != null) IconButton(onMenu) { Icon(menuIcon, stringResource(menuLabel), tint = TmColors.GrayText) }
    }
}

@Composable
fun TrackRow(track: Track, current: Boolean, onClick: () -> Unit, onMenu: () -> Unit, modifier: Modifier = Modifier) = MediaRow(
    title = track.title,
    subtitle = listOfNotNull(track.artist ?: stringResource(R.string.unknown_artist), track.album).joinToString(" · "),
    artwork = track.artworkPath, onClick = onClick, modifier = modifier, highlighted = current,
    trailing = track.durationMs.takeIf { it > 0 }?.let(::formatDuration), onMenu = onMenu,
)

/** Espacio final de las listas situadas bajo el botón flotante de búsqueda. */
val SearchClearance = 88.dp

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.padding(horizontal = 16.dp, vertical = 12.dp).semantics { heading() },
    style = MaterialTheme.typography.titleLarge,
)

@Composable
fun ScreenHeader(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
        Text(
            title, Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.headlineSmall,
        )
        actions()
    }
}

@Composable
fun EmptyState(title: String, hint: String? = null, action: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (hint != null) {
            Spacer(Modifier.height(8.dp))
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = TmColors.GrayText, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        action()
    }
}

@Composable
fun NameDialog(title: String, label: String, initial: String = "", onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it.take(80) }, label = { Text(label) }, singleLine = true) },
        confirmButton = { TextButton({ onConfirm(text.trim()) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ConfirmDialog(message: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    text = { Text(message) },
    confirmButton = { TextButton({ onConfirm(); onDismiss() }) { Text(confirm, color = TmColors.Alert) } },
    dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
)

@Composable
fun DataLine(label: String, value: String, valueWidth: Dp = 220.dp) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = TmColors.GrayText)
        Text(value, Modifier.width(valueWidth), style = TechnicalText, color = TmColors.Silver, textAlign = TextAlign.End)
    }
}

/** Control deslizante fino, común a la reproducción, el espectro y Audio Lab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TmSlider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier, range: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true, onFinished: (() -> Unit)? = null,
) = Slider(
    value = value, onValueChange = onValueChange, modifier = modifier, enabled = enabled, valueRange = range, onValueChangeFinished = onFinished,
    thumb = { Box(Modifier.size(16.dp).background(if (enabled) TmColors.Cyan else TmColors.Gray, CircleShape)) },
    track = { SliderDefaults.Track(it, Modifier.height(4.dp), enabled = enabled, drawStopIndicator = null, thumbTrackGapSize = 0.dp) },
)
