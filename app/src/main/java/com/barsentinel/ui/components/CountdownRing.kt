package com.barsentinel.ui.components

import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.LocalReducedMotion

/**
 * One giant number, one calm arc. [fractionLeft] is 1.0 at a fresh
 * check-in window, 0.0 at the deadline.
 */
@Composable
fun CountdownRing(
    minutesLeft: Int,
    fractionLeft: Float,
    modifier: Modifier = Modifier,
    size: Dp = 116.dp,
    progressColor: Color = BentoTeal,
    trackColor: Color = BentoBorder,
    contentColor: Color = BentoInk,
    mutedContentColor: Color = BentoMuted
) {
    val reducedMotion = LocalReducedMotion.current
    // At 200% font scale the number and label outgrow a fixed ring and
    // spill over the arc, so the ring grows with the text (capped, as
    // the SOS button does).
    val scaledSize = size * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    val animatedFraction by animateFloatAsState(
        targetValue = fractionLeft.coerceIn(0f, 1f),
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 350),
        label = "countdownFraction"
    )
    Box(modifier = modifier.size(scaledSize), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(scaledSize)) {
            val stroke = 9.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke)
            )
            drawArc(
                color = progressColor,
                startAngle = -90f,
                sweepAngle = 360f * animatedFraction,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = minutesLeft.toString(),
                color = contentColor,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = stringResource(R.string.countdown_min_left),
                color = mutedContentColor,
                fontSize = 11.sp,
                letterSpacing = 1.sp
            )
        }
    }
}
