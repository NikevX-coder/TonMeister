package com.tonmeister.ui.appearance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tonmeister.domain.appearance.Backdrop
import com.tonmeister.ui.theme.TmColors

/** Fondo de toda la interfaz. [cover] es siempre de la biblioteca local: las portadas de Spotify no se pueden alterar. */
@Composable
internal fun AppBackdrop(cover: Any?) = Box(Modifier.fillMaxSize().background(TmColors.Background)) {
    when (if (TmColors.backdrop == Backdrop.COVER && cover == null) Backdrop.GRADIENT else TmColors.backdrop) {
        Backdrop.SOLID -> Unit
        Backdrop.GRADIENT -> Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.radialGradient(listOf(TmColors.Accent.copy(alpha = 0.16f), Color.Transparent), Offset(size.width * 0.1f, 0f), size.maxDimension * 0.7f))
            drawRect(Brush.radialGradient(listOf(TmColors.Secondary.copy(alpha = 0.14f), Color.Transparent), Offset(size.width, size.height), size.maxDimension * 0.7f))
        })
        Backdrop.COVER -> {
            // Se lee en pequeño: va a quedar desenfocada.
            val request = ImageRequest.Builder(LocalContext.current).data(cover).size(160).crossfade(true).build()
            AsyncImage(request, null, Modifier.fillMaxSize().blur(48.dp, BlurredEdgeTreatment.Rectangle), contentScale = ContentScale.Crop)
            // El velo mantiene el contraste del texto con cualquier portada.
            Box(Modifier.fillMaxSize().background(TmColors.Background.copy(alpha = if (TmColors.palette.light) 0.9f else 0.84f)))
        }
    }
}
