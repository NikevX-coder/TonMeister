package com.tonmeister.ui.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tonmeister.ui.R
import com.tonmeister.ui.common.ScreenHeader
import com.tonmeister.ui.theme.TmColors

/** Muestra los widgets y pide a la pantalla de inicio que añada el elegido; Android confirma con el usuario. */
@Composable
fun WidgetsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { AppWidgetManager.getInstance(context) }
    val supported = remember { manager.isRequestPinAppWidgetSupported }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        ScreenHeader(stringResource(R.string.widgets_title), onBack)
        Text(
            stringResource(if (supported) R.string.widgets_note else R.string.widgets_unsupported),
            Modifier.padding(horizontal = 16.dp), color = TmColors.Muted, style = MaterialTheme.typography.bodyMedium,
        )
        listOf(
            R.string.widgets_paint to listOf(WidgetKind.BRUSH, WidgetKind.SPLASH, WidgetKind.DRIP),
            R.string.widgets_round to listOf(WidgetKind.DISC, WidgetKind.ORBIT, WidgetKind.CAPSULE),
        ).forEach { (title, kinds) ->
            Text(stringResource(title), Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp).semantics { heading() }, color = TmColors.Muted, style = MaterialTheme.typography.labelLarge)
            Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                kinds.forEach { kind ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(TmColors.PanelGlass)
                            .clickable(supported, stringResource(R.string.widget_add, stringResource(kind.label))) { manager.requestPinAppWidget(ComponentName(context, kind.provider), null, null) }
                            .padding(12.dp),
                        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                    ) {
                        Image(painterResource(kind.preview), null, Modifier.clip(MaterialTheme.shapes.medium).background(TmColors.Outline).padding(8.dp).width(128.dp).height(96.dp), contentScale = ContentScale.Fit)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(kind.label), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(kind.description), color = TmColors.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
