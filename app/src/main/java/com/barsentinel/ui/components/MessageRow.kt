package com.barsentinel.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextMuted

/**
 * Shared message / empty / error card: icon chip, title, optional body
 * and optional action (chip + 12dp + 14/20 text).
 */
@Composable
fun MessageRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    containerColor: Color = BentoMustardSoft,
    contentColor: Color = BentoMustardInk
) {
    BentoColumnCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = containerColor,
        contentColor = contentColor
    ) {
        BentoIconChip(
            icon = icon,
            containerColor = BentoSurface,
            contentColor = contentColor
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            color = contentColor,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = if (body == null) FontWeight.Normal else FontWeight.Bold
        )
        if (body != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = body,
                color = contentColor,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(
                onClick = onAction,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = actionLabel,
                    color = contentColor,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Empty-state alias for [MessageRow] with the mustard empty palette. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    MessageRow(
        icon = icon,
        title = title,
        modifier = modifier,
        body = body,
        actionLabel = actionLabel,
        onAction = onAction
    )
}

/** Shared loading row: spinner plus label, never bare text. */
@Composable
fun LoadingRow(
    label: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            color = BentoTeal,
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.5.dp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            color = TextMuted,
            fontSize = 14.sp,
            lineHeight = 20.sp
        )
    }
}

/**
 * Soft disclosure card: icon chip beside one necessary statement.
 * Used instead of plain paragraphs for privacy/honesty notes.
 */
@Composable
fun DisclosureRow(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = BentoTealSoft,
    contentColor: Color = BentoInk
) {
    BentoCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = containerColor,
        contentColor = contentColor
    ) {
        BentoIconChip(
            icon = icon,
            containerColor = BentoSurface,
            contentColor = contentColor
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = text,
            color = contentColor,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * You-style labelled fact row: icon chip, title, optional value and
 * subtitle, optional divider underneath. For grouped value cards.
 */
@Composable
fun FactRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    subtitle: String? = null,
    showDivider: Boolean = false,
    onClick: (() -> Unit)? = null,
    valueColor: Color = TextMuted
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BentoIconChip(icon = icon)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = BentoInk,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        color = TextMuted,
                        fontSize = 13.sp,
                        lineHeight = 17.sp
                    )
                }
            }
            if (value != null) {
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = value,
                    color = valueColor,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    // Cap: a long value wraps/ellipsises instead of
                    // crushing the title beside it.
                    modifier = Modifier.widthIn(max = 160.dp)
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                color = BentoBorder,
                modifier = Modifier.padding(start = 52.dp)
            )
        }
    }
}

/** 11sp uppercase eyebrow section label. */
@Composable
fun EyebrowLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = TextMuted
) {
    Text(
        text = text.uppercase(),
        color = color,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.8.sp,
        modifier = modifier
    )
}
