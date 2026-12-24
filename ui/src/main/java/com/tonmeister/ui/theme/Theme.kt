package com.tonmeister.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tonmeister.ui.R

object TmColors {
    /** Obsidian Black. */
    val Black = Color(0xFF0B0E13)
    val BlackSoft = Color(0xFF10151D)
    val Graphite = Color(0xFF171E29)
    val GraphiteHigh = Color(0xFF242E3D)
    val Gray = Color(0xFF66758A)
    /** Para texto secundario: supera el contraste 4.5:1 también sobre grafito alto. */
    val GrayText = Color(0xFF9AA8BA)
    /** Titanium Silver. */
    val Silver = Color(0xFFDCE4ED)
    val White = Color(0xFFF5F8FB)
    /** Electric Cyan, el acento principal: acciones, selección y lo que suena. */
    val Cyan = Color(0xFF35C8F4)
    /** Spectral Violet: solo en la marca y en el espectro. */
    val Violet = Color(0xFF8B7CFF)
    /** Champagne Gold, puntual: distingue la calidad del archivo que suena. */
    val Gold = Color(0xFFC6A56A)
    val Alert = Color(0xFFFF7D73)
}

private val scheme = darkColorScheme(
    primary = TmColors.Cyan,
    onPrimary = TmColors.Black,
    primaryContainer = TmColors.GraphiteHigh,
    onPrimaryContainer = TmColors.White,
    secondary = TmColors.Silver,
    onSecondary = TmColors.Black,
    secondaryContainer = TmColors.GraphiteHigh,
    onSecondaryContainer = TmColors.Cyan,
    tertiary = TmColors.Violet,
    background = TmColors.Black,
    onBackground = TmColors.White,
    surface = TmColors.Black,
    onSurface = TmColors.White,
    surfaceVariant = TmColors.Graphite,
    onSurfaceVariant = TmColors.GrayText,
    surfaceContainerLowest = TmColors.Black,
    surfaceContainerLow = TmColors.BlackSoft,
    surfaceContainer = TmColors.BlackSoft,
    surfaceContainerHigh = TmColors.Graphite,
    surfaceContainerHighest = TmColors.GraphiteHigh,
    outline = TmColors.Gray,
    outlineVariant = TmColors.GraphiteHigh,
    error = TmColors.Alert,
    onError = TmColors.Black,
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
    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
}
