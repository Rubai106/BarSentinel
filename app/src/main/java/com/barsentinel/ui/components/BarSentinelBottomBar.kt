package com.barsentinel.ui.components
import com.barsentinel.R
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.ui.navigation.Routes
import com.barsentinel.ui.theme.GlassBorder
import com.barsentinel.ui.theme.GlassSurfaceStrong
import com.barsentinel.ui.theme.Gold
import com.barsentinel.ui.theme.TextMuted

private data class BottomItem(val route: String, @StringRes val labelRes: Int, val icon: ImageVector)

private val ITEMS = listOf(
    BottomItem(Routes.HOME, R.string.nav_home, Icons.Filled.Home),
    BottomItem(Routes.ENVELOPES, R.string.nav_envelopes, Icons.Filled.Email),
    BottomItem(Routes.VAULT, R.string.nav_vault, Icons.Filled.Lock),
    BottomItem(Routes.MORE, R.string.nav_more, Icons.Filled.MoreHoriz)
)

/**
 * Floating pill bottom bar, as in the approved mockup. Only the four
 * advocate destinations; the buddy view is reached through envelopes.
 */
@Composable
fun BarSentinelBottomBar(
    currentRoute: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // The Scaffold places the bottom bar flush with the screen bottom and
    // expects the bar itself to handle the navigation-bar inset (M3 docs:
    // "the scaffold expects topBar/bottomBar to handle insets instead").
    // Without navigationBarsPadding the pill sits inside the gesture zone,
    // its bottom edge touching the gesture handle. Scaffold content padding
    // grows with the bar, so content stays clear of it.
    // At 200% font scale the labels ("Envelopes" at 21sp) are wider than
    // their item and overlap the neighbours — NavigationBarItem measures
    // labels with loose constraints and does not ellipsize — so large text
    // gets icons only. The icon keeps the label as its content description,
    // so screen readers still announce the destination.
    val showLabels = LocalDensity.current.fontScale <= 1.3f
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 12.dp),
        shape = RoundedCornerShape(50),
        color = GlassSurfaceStrong,
        border = BorderStroke(1.dp, GlassBorder),
        tonalElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ITEMS.forEach { item ->
                val selected = currentRoute == item.route
                NavigationBarItem(
                    selected = selected,
                    onClick = { onNavigate(item.route) },
                    icon = { Icon(item.icon, contentDescription = stringResource(item.labelRes)) },
                    label = if (showLabels) {
                        { Text(stringResource(item.labelRes), fontSize = 10.5.sp) }
                    } else {
                        null
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Gold,
                        selectedTextColor = Gold,
                        unselectedIconColor = TextMuted,
                        unselectedTextColor = TextMuted,
                        indicatorColor = Color.Transparent
                    )
                )
            }
        }
    }
}
