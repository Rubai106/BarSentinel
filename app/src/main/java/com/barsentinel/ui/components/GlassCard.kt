package com.barsentinel.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.barsentinel.ui.theme.GlassBorder
import com.barsentinel.ui.theme.GlassHighlight
import com.barsentinel.ui.theme.GlassSurface
import com.barsentinel.ui.theme.BarSentinelShapes

/**
 * The Moonlitt glass card: translucent surface, hairline border, 26dp radius,
 * and a bright line along the top inside edge — the light edge that makes
 * the frost read as glass instead of a flat dark card (approved mockup,
 * Dec 2026). The line is drawn on the card itself, so sizing and click
 * handling are exactly as before. Content is a [RowScope] by default
 * because most cards are icon + text + chevron.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) {
    val row: @Composable () -> Unit = {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            content = content
        )
    }
    if (onClick != null) {
        Surface(
            modifier = modifier.glassHighlight(),
            shape = BarSentinelShapes.large,
            color = GlassSurface,
            border = BorderStroke(1.dp, GlassBorder),
            onClick = onClick,
            content = row
        )
    } else {
        Surface(
            modifier = modifier.glassHighlight(),
            shape = BarSentinelShapes.large,
            color = GlassSurface,
            border = BorderStroke(1.dp, GlassBorder),
            content = row
        )
    }
}

/** Column variant of [GlassCard] for stacked content. */
@Composable
fun GlassColumnCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.glassHighlight(),
        shape = BarSentinelShapes.large,
        color = GlassSurface,
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            content = content
        )
    }
}

/**
 * Draws the light edge: a 1dp bright line just inside the top of the
 * card, stopping 20dp short of each side so it follows the card's curve.
 * It sits in the card's top padding, so it never overlaps the content.
 */
private fun Modifier.glassHighlight(): Modifier = this.drawWithContent {
    drawContent()
    val y = 2.dp.toPx()
    val x0 = 20.dp.toPx()
    val x1 = size.width - 20.dp.toPx()
    if (x1 > x0) {
        drawLine(
            color = GlassHighlight,
            start = Offset(x0, y),
            end = Offset(x1, y),
            strokeWidth = 1.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
