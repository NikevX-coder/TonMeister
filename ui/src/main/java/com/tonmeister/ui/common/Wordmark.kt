package com.tonmeister.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tonmeister.ui.R

private val silver = Brush.horizontalGradient(
    0f to Color(0xFF77797A), .25f to Color(0xFFF4F3EE), .55f to Color(0xFFAEB1B2), .8f to Color(0xFFF8F7F1), 1f to Color(0xFF8A8D8F),
)
private val gold = Brush.horizontalGradient(0f to Color(0xFF6F4A1E), .5f to Color(0xFFE4BD78), 1f to Color(0xFF8A602B))

/** Logotipo horizontal (docs/brand/tonmeister-wordmark.svg). El texto usa la letra del sistema: Android no incluye Montserrat. */
@Composable
fun Wordmark(modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Image(painterResource(R.drawable.tm_bars), null, Modifier.height(56.dp))
    Column(Modifier.padding(start = 16.dp).weight(1f, fill = false)) {
        BasicText(
            stringResource(R.string.brand), Modifier.semantics { heading() }, maxLines = 1, softWrap = false,
            style = TextStyle(silver, fontWeight = FontWeight.Medium, letterSpacing = .15.em),
            autoSize = TextAutoSize.StepBased(14.sp, 26.sp, .5.sp),
        )
        Spacer(Modifier.padding(vertical = 5.dp).fillMaxWidth().height(1.dp).background(gold))
        BasicText(
            stringResource(R.string.tagline).uppercase(), maxLines = 1, softWrap = false,
            style = TextStyle(Color(0xFFB9B9B5), letterSpacing = .08.em),
            autoSize = TextAutoSize.StepBased(8.sp, 12.sp, .25.sp),
        )
    }
}
