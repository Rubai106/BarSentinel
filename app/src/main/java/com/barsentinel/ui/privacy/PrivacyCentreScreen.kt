package com.barsentinel.ui.privacy
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary

/**
 * Privacy centre (spec §9, §15). Shown before the first envelope and always
 * reachable. Every statement here must match the shipped system — if a
 * behaviour changes, this screen changes in the same release. What the app
 * cannot do is stated as plainly as what it can.
 */
@Composable
fun PrivacyCentreScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                // weight(1f), not fillMaxSize(): a fillMaxSize child of
                // this Column measures a full screen tall, so the bottom
                // (below the back button) could never be scrolled into
                // view. widthIn/align come before the scroll so the cap
                // actually constrains the column on wide screens.
                .weight(1f)
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.home_privacy),
                color = BentoInk,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(14.dp))
            // The plain-language promise, once, on the focal tile.
            BentoColumnCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = BentoTeal,
                contentColor = BentoOnTile
            ) {
                BentoIconChip(
                    icon = Icons.Filled.Shield,
                    containerColor = BentoSurface,
                    contentColor = BentoTeal
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    stringResource(R.string.privacy_intro),
                    color = BentoOnTile,
                    fontSize = 17.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Section(
                title = stringResource(R.string.privacy_who),
                icon = Icons.Filled.Visibility,
                chipColor = BentoTealSoft,
                chipContentColor = BentoTeal
            ) {
                Body(stringResource(R.string.privacy_who_1))
                Body(stringResource(R.string.privacy_who_2))
                Body(stringResource(R.string.privacy_who_3))
                Body(stringResource(R.string.privacy_who_4))
                Body(stringResource(R.string.privacy_who_5))
            }
            Section(
                title = stringResource(R.string.privacy_location),
                icon = Icons.Filled.LocationOn,
                chipColor = BentoMustardSoft,
                chipContentColor = BentoMustardInk
            ) {
                Body(stringResource(R.string.privacy_location_body))
            }
            Section(
                title = stringResource(R.string.privacy_cannot),
                icon = Icons.Filled.Block,
                chipColor = BentoSurface,
                chipContentColor = BentoBrick,
                containerColor = BentoBrickSoft
            ) {
                Body(stringResource(R.string.privacy_cannot_1))
                Body(stringResource(R.string.privacy_cannot_2))
                Body(stringResource(R.string.privacy_cannot_3))
                Body(stringResource(R.string.privacy_cannot_4))
            }
            Section(
                title = stringResource(R.string.privacy_permissions),
                icon = Icons.Filled.VpnKey,
                chipColor = BentoTealSoft,
                chipContentColor = BentoTeal
            ) {
                Body(stringResource(R.string.privacy_permissions_body))
            }
            Section(
                title = stringResource(R.string.privacy_data),
                icon = Icons.Filled.Folder,
                chipColor = BentoSurfaceMuted,
                chipContentColor = BentoInk
            ) {
                Body(stringResource(R.string.privacy_data_1))
                Body(stringResource(R.string.privacy_data_2))
                Body(stringResource(R.string.privacy_data_3))
                Body(stringResource(R.string.privacy_data_4))
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                stringResource(R.string.privacy_footer),
                color = TextMuted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun Section(
    title: String,
    icon: ImageVector,
    chipColor: Color,
    chipContentColor: Color,
    containerColor: Color = BentoSurface,
    content: @Composable () -> Unit
) {
    Spacer(modifier = Modifier.height(12.dp))
    BentoColumnCard(modifier = Modifier.fillMaxWidth(), containerColor = containerColor) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoIconChip(
                icon = icon,
                containerColor = chipColor,
                contentColor = chipContentColor
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                title,
                color = BentoInk,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        color = TextSecondary,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}
