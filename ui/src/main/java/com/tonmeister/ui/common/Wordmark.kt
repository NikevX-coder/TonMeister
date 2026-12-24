package com.tonmeister.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tonmeister.ui.R
import com.tonmeister.ui.theme.TmColors

/** Logotipo horizontal (docs/brand/tonmeister-wordmark-v2.svg). */
@Composable
fun Wordmark(modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Image(painterResource(R.drawable.tm_mark), null, Modifier.size(52.dp))
    Column(Modifier.padding(start = 14.dp).weight(1f, fill = false)) {
        BasicText(
            stringResource(R.string.brand), Modifier.semantics { heading() }, maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.titleLarge.copy(color = TmColors.Silver, letterSpacing = .16.em, lineHeight = TextUnit.Unspecified),
            autoSize = TextAutoSize.StepBased(14.sp, 24.sp, .5.sp),
        )
        BasicText(
            stringResource(R.string.tagline).uppercase(), Modifier.padding(top = 4.dp), maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.labelMedium.copy(color = TmColors.GrayText, letterSpacing = .08.em, lineHeight = TextUnit.Unspecified),
            autoSize = TextAutoSize.StepBased(8.sp, 11.sp, .25.sp),
        )
    }
}
