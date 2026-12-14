package com.barsentinel.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.R
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.TextPrimary

/**
 * The practice marker, identical on every practice surface: a mustard
 * PRACTICE pill. Mustard is the accent colour, never red — red stays
 * reserved for SOS and destructive actions.
 */
@Composable
fun PracticePill(modifier: Modifier = Modifier) {
    BentoPill(
        text = stringResource(R.string.practice_badge),
        containerColor = BentoMustard,
        contentColor = BentoMustardInk,
        modifier = modifier,
        showDot = false
    )
}

/**
 * The practice disclosure banner: pill plus the one honest line every
 * practice surface carries, with an optional second line for what
 * this surface does differently (wizard, SOS recipients). A mustard
 * soft tile, so it reads as a label on the plan, not an alarm.
 */
@Composable
fun PracticeBanner(
    modifier: Modifier = Modifier,
    detail: String? = null
) {
    BentoColumnCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = BentoMustardSoft,
        contentColor = TextPrimary
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PracticePill()
            Spacer(modifier = Modifier.width(10.dp))
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = BentoMustardInk,
                modifier = Modifier.padding(vertical = 2.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.practice_disclosure),
            color = TextPrimary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Bold
        )
        if (detail != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = detail,
                color = TextPrimary,
                fontSize = 13.sp,
                lineHeight = 17.sp
            )
        }
    }
}

