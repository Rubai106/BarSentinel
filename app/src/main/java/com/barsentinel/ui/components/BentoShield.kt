package com.barsentinel.ui.components

import com.barsentinel.ui.theme.BentoOnTile

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoTeal

/**
 * Flat Bento shield mark, drawn in code so the app needs no bitmap asset.
 * Decorative: the status text beside it carries the meaning.
 */
@Composable
fun BentoShield(
    modifier: Modifier = Modifier,
    containerColor: Color = BentoTeal,
    checkColor: Color = BentoMustard
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val shield = Path().apply {
            moveTo(w * 0.50f, h * 0.05f)
            lineTo(w * 0.83f, h * 0.17f)
            lineTo(w * 0.83f, h * 0.50f)
            cubicTo(w * 0.83f, h * 0.73f, w * 0.68f, h * 0.87f, w * 0.50f, h * 0.96f)
            cubicTo(w * 0.32f, h * 0.87f, w * 0.17f, h * 0.73f, w * 0.17f, h * 0.50f)
            lineTo(w * 0.17f, h * 0.17f)
            close()
        }
        drawPath(path = shield, color = containerColor)
        val inner = Path().apply {
            moveTo(w * 0.50f, h * 0.13f)
            lineTo(w * 0.75f, h * 0.23f)
            lineTo(w * 0.75f, h * 0.50f)
            cubicTo(w * 0.75f, h * 0.68f, w * 0.64f, h * 0.79f, w * 0.50f, h * 0.87f)
            cubicTo(w * 0.36f, h * 0.79f, w * 0.25f, h * 0.68f, w * 0.25f, h * 0.50f)
            lineTo(w * 0.25f, h * 0.23f)
            close()
        }
        drawPath(
            path = inner,
            color = BentoOnTile.copy(alpha = 0.35f),
            style = Stroke(width = w * 0.018f, join = StrokeJoin.Round)
        )
        val check = Path().apply {
            moveTo(w * 0.36f, h * 0.50f)
            lineTo(w * 0.46f, h * 0.60f)
            lineTo(w * 0.66f, h * 0.38f)
        }
        drawPath(
            path = check,
            color = checkColor,
            style = Stroke(
                width = w * 0.045f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}
