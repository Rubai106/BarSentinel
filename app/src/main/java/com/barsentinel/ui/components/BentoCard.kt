package com.barsentinel.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.ui.theme.BarSentinelShapes
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.LocalReducedMotion

/**
 * The Bento tile: one flat colour block, 24dp corners, quiet press depth.
 * Content is a [RowScope] by default because most tiles are icon + text.
 */
@Composable
fun BentoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = BentoSurface,
    contentColor: Color = BentoInk,
    content: @Composable RowScope.() -> Unit
) {
    BentoSurface(
        modifier = modifier,
        onClick = onClick,
        containerColor = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/** Column variant of [BentoCard] for stacked tile content. */
@Composable
fun BentoColumnCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = BentoSurface,
    contentColor: Color = BentoInk,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    BentoSurface(
        modifier = modifier,
        onClick = onClick,
        containerColor = containerColor,
        contentColor = contentColor
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
private fun BentoSurface(
    modifier: Modifier,
    onClick: (() -> Unit)?,
    containerColor: Color,
    contentColor: Color,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.99f else 1f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 140),
        label = "bentoTileScale"
    )
    val shadow by animateDpAsState(
        targetValue = if (pressed && onClick != null) 5.dp else 2.dp,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 140),
        label = "bentoTileShadow"
    )
    val border = if (containerColor == BentoSurface || containerColor == BentoSurfaceMuted) {
        BorderStroke(1.dp, BentoBorder)
    } else {
        null
    }
    val tileModifier = modifier.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
    if (onClick != null) {
        Surface(
            modifier = tileModifier,
            shape = BarSentinelShapes.large,
            color = containerColor,
            contentColor = contentColor,
            border = border,
            shadowElevation = shadow,
            onClick = onClick,
            interactionSource = interactionSource,
            content = content
        )
    } else {
        Surface(
            modifier = tileModifier,
            shape = BarSentinelShapes.large,
            color = containerColor,
            contentColor = contentColor,
            border = border,
            shadowElevation = 2.dp,
            content = content
        )
    }
}

/** Small status pill: mustard LIVE, pale PROPOSED, slate CLOSED. */
@Composable
fun BentoPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    showDot: Boolean = true
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(contentColor, CircleShape)
                )
                Box(modifier = Modifier.size(6.dp))
            }
            Text(
                text = text.uppercase(),
                fontSize = 10.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Rounded square icon chip used inside grouped white tiles. */
@Composable
fun BentoIconChip(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    containerColor: Color = BentoTealSoft,
    contentColor: Color = BentoInk,
    contentDescription: String? = null
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .background(containerColor, RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(21.dp)
        )
    }
}
