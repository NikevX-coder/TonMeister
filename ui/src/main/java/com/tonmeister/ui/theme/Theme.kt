package com.tonmeister.ui.theme

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.tonmeister.domain.appearance.Appearance
import com.tonmeister.domain.appearance.Backdrop
import com.tonmeister.domain.appearance.Palette
import com.tonmeister.ui.R

/**
 * Colores del tema elegido. Se leen como estado de Compose: al cambiar de tema se redibuja lo que los usa, sin reiniciar nada.
 * Los nombres dicen su función; el valor lo decide [Palette], que garantiza el contraste.
 */
object TmColors {
    private class Look(val palette: Palette, val backdrop: Backdrop, val transparency: Float, val glow: Boolean)
    private var look by mutableStateOf(Look(Palette.default, Backdrop.SOLID, 0f, true))

    internal fun use(a: Appearance) { look = Look(Palette.of(a.theme), a.backdrop, a.transparency, a.glow) }

    internal val palette get() = look.palette
    val backdrop get() = look.backdrop
    /** Halo de la portada y resplandor de la letra. */
    val glow get() = look.glow

    val Background get() = Color(palette.background)
    /** Barras y hojas inferiores. */
    val Bar get() = Color(palette.bar)
    val Panel get() = Color(palette.panel)
    val PanelHigh get() = Color(palette.panelHigh)
    /** Los mismos, con la transparencia elegida: para lo que descansa sobre el fondo, no para hojas ni diálogos. */
    val BarGlass get() = Bar.copy(alpha = 1f - look.transparency)
    val PanelGlass get() = Panel.copy(alpha = 1f - look.transparency)
    val Outline get() = Color(palette.outline)
    /** Texto secundario: supera el contraste 4.5:1 también sobre [PanelHigh]. */
    val Muted get() = Color(palette.muted)
    val Soft get() = Color(palette.soft)
    val Text get() = Color(palette.text)
    /** Acciones, selección y lo que suena. */
    val Accent get() = Color(palette.accent)
    val OnAccent get() = Color(palette.onAccent)
    /** Solo en la marca y en el espectro. */
    val Secondary get() = Color(palette.secondary)
    /** Puntual: distingue la calidad del archivo que suena. */
    val Detail get() = Color(palette.detail)
    val Alert get() = Color(palette.alert)
}

private fun scheme(p: Palette) = (if (p.light) lightColorScheme() else darkColorScheme()).copy(
    primary = Color(p.accent),
    onPrimary = Color(p.onAccent),
    primaryContainer = Color(p.panelHigh),
    onPrimaryContainer = Color(p.text),
    secondary = Color(p.soft),
    onSecondary = Color(p.background),
    secondaryContainer = Color(p.panelHigh),
    onSecondaryContainer = Color(p.accent),
    tertiary = Color(p.secondary),
    background = Color(p.background),
    onBackground = Color(p.text),
    surface = Color(p.background),
    onSurface = Color(p.text),
    surfaceVariant = Color(p.panel),
    onSurfaceVariant = Color(p.muted),
    surfaceContainerLowest = Color(p.background),
    surfaceContainerLow = Color(p.bar),
    surfaceContainer = Color(p.bar),
    surfaceContainerHigh = Color(p.panel),
    surfaceContainerHighest = Color(p.panelHigh),
    inverseSurface = Color(p.text),
    inverseOnSurface = Color(p.background),
    outline = Color(p.outline),
    outlineVariant = Color(p.panelHigh),
    error = Color(p.alert),
    onError = Color(p.background),
)

/** Manrope variable (licencia OFL, docs/licenses). Un solo archivo da todos los pesos. */
@OptIn(ExperimentalTextApi::class)
private val manrope = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
        Font(R.font.manrope, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    },
)

private fun style(weight: FontWeight, size: Int, line: Int) =
    TextStyle(fontFamily = manrope, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

/** Títulos y canciones en SemiBold, navegación y botones en Medium, y el resto en Regular. */
private val typography = Typography(
    displayLarge = style(FontWeight.SemiBold, 57, 64),
    displayMedium = style(FontWeight.SemiBold, 45, 52),
    displaySmall = style(FontWeight.SemiBold, 32, 38),
    headlineLarge = style(FontWeight.SemiBold, 30, 36),
    headlineMedium = style(FontWeight.SemiBold, 25, 32),
    headlineSmall = style(FontWeight.SemiBold, 21, 28),
    titleLarge = style(FontWeight.SemiBold, 19, 26),
    titleMedium = style(FontWeight.SemiBold, 16, 22),
    titleSmall = style(FontWeight.Medium, 14, 20),
    bodyLarge = style(FontWeight.Normal, 16, 24),
    bodyMedium = style(FontWeight.Normal, 14, 20),
    bodySmall = style(FontWeight.Normal, 12, 16),
    labelLarge = style(FontWeight.Medium, 14, 20),
    labelMedium = style(FontWeight.Medium, 12, 16),
    labelSmall = style(FontWeight.Medium, 11, 14),
)

/** Nombre de una canción o elemento en rejillas y estantes. */
val ItemTitle = style(FontWeight.SemiBold, 14, 20)

/** Cifras técnicas: de ancho fijo para que los valores no bailen al cambiar. */
val TechnicalText = style(FontWeight.Medium, 12, 16).copy(fontFeatureSettings = "tnum")

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun TonmeisterTheme(content: @Composable () -> Unit) {
    val palette = TmColors.palette
    val activity = LocalActivity.current
    val view = LocalView.current
    // Los iconos del sistema deben contrastar con el tema.
    if (activity != null) SideEffect {
        WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = palette.light
            isAppearanceLightNavigationBars = palette.light
        }
    }
    MaterialTheme(colorScheme = remember(palette) { scheme(palette) }, typography = typography, shapes = shapes, content = content)
}
