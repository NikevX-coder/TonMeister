package com.tonmeister.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object TmColors {
    val Black = Color(0xFF080808)
    val BlackSoft = Color(0xFF121212)
    val Graphite = Color(0xFF1D1D1D)
    val GraphiteHigh = Color(0xFF2A2A2A)
    val Gray = Color(0xFF777777)
    /** Gris para texto pequeño: #777777 no alcanza contraste 4.5:1 sobre grafito. */
    val GrayText = Color(0xFF9A9A9A)
    val Silver = Color(0xFFC4C4C4)
    val White = Color(0xFFF5F5F5)
    /** Acento único: latón, como la serigrafía de un amplificador clásico. */
    val Brass = Color(0xFFC8A96A)
    val Alert = Color(0xFFD9695F)
}

private val scheme = darkColorScheme(
    primary = TmColors.Brass,
    onPrimary = TmColors.Black,
    primaryContainer = TmColors.GraphiteHigh,
    onPrimaryContainer = TmColors.White,
    secondary = TmColors.Silver,
    onSecondary = TmColors.Black,
    secondaryContainer = TmColors.GraphiteHigh,
    onSecondaryContainer = TmColors.White,
    tertiary = TmColors.Silver,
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

private val typography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.Serif, fontSize = 32.sp, lineHeight = 38.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontSize = 26.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Serif, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Serif, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

/** Cifras técnicas: ancho fijo para que los valores no bailen al cambiar. */
val TechnicalText = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

@Composable
fun TonmeisterTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
}
