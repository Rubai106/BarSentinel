package com.barsentinel.ui.components

import com.barsentinel.R
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.ui.navigation.Routes
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoMuted
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.LocalReducedMotion

private data class BottomItem(val route: String, @StringRes val labelRes: Int, val icon: ImageVector)

private val ITEMS = listOf(
    BottomItem(Routes.HOME, R.string.nav_home, Icons.Filled.Home),
    BottomItem(Routes.ENVELOPES, R.string.nav_plans, Icons.Filled.Email),
    BottomItem(Routes.BUDDY, R.string.nav_buddy, Icons.Filled.Group),
    BottomItem(Routes.VAULT, R.string.nav_vault, Icons.Filled.Lock),
    BottomItem(Routes.you(), R.string.nav_you, Icons.Filled.Person)
)

/**
 * Bento pill bottom bar: white bar, active tab filled teal with a white
 * label, inactive tabs plain. Five destinations: Home, Plans, Buddy,
 * Vault, You.
 */
@Composable
fun BarSentinelBottomBar(
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // The Scaffold places the bottom bar flush with the screen bottom and
    // expects the bar itself to handle the navigation-bar inset. Without
    // navigationBarsPadding the pill sits inside the gesture zone.
    // At 200% font scale the labels are wider than their item and overlap
    // the neighbours, so large text gets icons only. The icon keeps the
    // label as its content description for screen readers.
    val showLabels = LocalDensity.current.fontScale <= 1.3f
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(28.dp),
        color = BentoSurface,
        border = BorderStroke(1.dp, BentoBorder),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(6.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ITEMS.forEach { item ->
                // Destination patterns may carry an optional arg
                // ("you?expand={expand}"); compare base routes.
                val selected =
                    currentRoute.substringBefore('?') == item.route.substringBefore('?')
                val reducedMotion = LocalReducedMotion.current
                val containerColor by animateColorAsState(
                    targetValue = if (selected) BentoTeal else Color.Transparent,
                    animationSpec = if (reducedMotion) snap() else tween(durationMillis = 180),
                    label = "bottomBarContainer"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (selected) BentoOnTile else BentoMuted,
                    animationSpec = if (reducedMotion) snap() else tween(durationMillis = 180),
                    label = "bottomBarContent"
                )
                val label = stringResource(item.labelRes)
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        // mergeDescendants: icon + label read as ONE
                        // tab node, not separate stops.
                        .semantics(mergeDescendants = true) {
                            role = Role.Tab
                            this.selected = selected
                        },
                    shape = RoundedCornerShape(22.dp),
                    color = containerColor,
                    contentColor = contentColor,
                    onClick = { onNavigate(item.route) }
                ) {
                    Column(
                        modifier = Modifier
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = item.icon,
                            // The visible label already names the tab;
                            // describing the icon too would read it twice.
                            // Icon-only (large font) keeps the description.
                            contentDescription = if (showLabels) null else label,
                            modifier = Modifier.size(22.dp)
                        )
                        if (showLabels) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
