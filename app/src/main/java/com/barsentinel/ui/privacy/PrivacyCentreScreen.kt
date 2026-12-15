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
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WifiOff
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
import com.barsentinel.ui.components.FactRow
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
import com.barsentinel.ui.theme.TextPrimary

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
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 10.dp)) {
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
            Spacer(modifier = Modifier.height(16.dp))
            Section(
                title = stringResource(R.string.privacy_who),
                icon = Icons.Filled.Visibility,
                chipColor = BentoTealSoft,
                chipContentColor = BentoTeal
            ) {
                FactRow(Icons.Filled.Smartphone, stringResource(R.string.privacy_row_phone_t), subtitle = stringResource(R.string.privacy_row_phone_b), showDivider = true)
                FactRow(Icons.Filled.Group, stringResource(R.string.privacy_row_proposal_t), subtitle = stringResource(R.string.privacy_row_proposal_b), showDivider = true)
                FactRow(Icons.Filled.Sync, stringResource(R.string.privacy_row_mirror_t), subtitle = stringResource(R.string.privacy_row_mirror_b), showDivider = true)
                FactRow(Icons.Filled.VpnKey, stringResource(R.string.privacy_row_signin_t), subtitle = stringResource(R.string.privacy_row_signin_b), showDivider = true)
                FactRow(Icons.Filled.LocationOn, stringResource(R.string.privacy_row_location_t), subtitle = stringResource(R.string.privacy_row_location_b), showDivider = true)
                FactRow(Icons.Filled.Message, stringResource(R.string.privacy_row_sos_t), subtitle = stringResource(R.string.privacy_row_sos_b), showDivider = true)
                FactRow(Icons.Filled.Share, stringResource(R.string.privacy_row_exports_t), subtitle = stringResource(R.string.privacy_row_exports_b))
            }
            Spacer(modifier = Modifier.height(20.dp))
            Section(
                title = stringResource(R.string.privacy_location),
                icon = Icons.Filled.LocationOn,
                chipColor = BentoMustardSoft,
                chipContentColor = BentoMustardInk
            ) {
                FactRow(Icons.Filled.Sync, stringResource(R.string.privacy_loc_live_t), subtitle = stringResource(R.string.privacy_loc_live_b), showDivider = true)
                FactRow(Icons.Filled.Emergency, stringResource(R.string.privacy_loc_sos_t), subtitle = stringResource(R.string.privacy_loc_sos_b), showDivider = true)
                FactRow(Icons.Filled.Group, stringResource(R.string.privacy_loc_nearby_t), subtitle = stringResource(R.string.privacy_loc_nearby_b), showDivider = true)
                FactRow(Icons.Filled.Schedule, stringResource(R.string.privacy_loc_howlong_t), subtitle = stringResource(R.string.privacy_loc_howlong_b), showDivider = true)
                FactRow(Icons.Filled.Place, stringResource(R.string.privacy_map_t), subtitle = stringResource(R.string.privacy_map_b))
            }
            Spacer(modifier = Modifier.height(20.dp))
            Section(
                title = stringResource(R.string.privacy_cannot),
                icon = Icons.Filled.Block,
                chipColor = BentoSurface,
                chipContentColor = BentoBrick,
                containerColor = BentoBrickSoft
            ) {
                FactRow(Icons.Filled.Emergency, stringResource(R.string.privacy_cannot_response_t), subtitle = stringResource(R.string.privacy_cannot_response_b), showDivider = true)
                FactRow(Icons.Filled.WifiOff, stringResource(R.string.privacy_cannot_signal_t), subtitle = stringResource(R.string.privacy_cannot_signal_b), showDivider = true)
                FactRow(Icons.Filled.Link, stringResource(R.string.privacy_cannot_chain_t), subtitle = stringResource(R.string.privacy_cannot_chain_b), showDivider = true)
                FactRow(Icons.Filled.PersonOff, stringResource(R.string.privacy_cannot_identity_t), subtitle = stringResource(R.string.privacy_cannot_identity_b))
            }
            Spacer(modifier = Modifier.height(20.dp))
            Section(
                title = stringResource(R.string.privacy_permissions),
                icon = Icons.Filled.VpnKey,
                chipColor = BentoTealSoft,
                chipContentColor = BentoTeal
            ) {
                FactRow(Icons.Filled.PhotoCamera, stringResource(R.string.privacy_perm_camera_t), subtitle = stringResource(R.string.privacy_perm_camera_b), showDivider = true)
                FactRow(Icons.Filled.Mic, stringResource(R.string.privacy_perm_mic_t), subtitle = stringResource(R.string.privacy_perm_mic_b), showDivider = true)
                FactRow(Icons.Filled.LocationOn, stringResource(R.string.privacy_perm_location_t), subtitle = stringResource(R.string.privacy_perm_location_b), showDivider = true)
                FactRow(Icons.Filled.Sms, stringResource(R.string.privacy_perm_sms_t), subtitle = stringResource(R.string.privacy_perm_sms_b), showDivider = true)
                FactRow(Icons.Filled.Call, stringResource(R.string.privacy_perm_call_t), subtitle = stringResource(R.string.privacy_perm_call_b), showDivider = true)
                FactRow(Icons.Filled.Notifications, stringResource(R.string.privacy_perm_notify_t), subtitle = stringResource(R.string.privacy_perm_notify_b))
            }
            Spacer(modifier = Modifier.height(20.dp))
            Section(
                title = stringResource(R.string.privacy_data),
                icon = Icons.Filled.Folder,
                chipColor = BentoSurfaceMuted,
                chipContentColor = BentoInk
            ) {
                FactRow(Icons.Filled.Folder, stringResource(R.string.privacy_data_client_t), subtitle = stringResource(R.string.privacy_data_client_b), showDivider = true)
                FactRow(Icons.Filled.CloudOff, stringResource(R.string.privacy_data_backup_t), subtitle = stringResource(R.string.privacy_data_backup_b), showDivider = true)
                FactRow(Icons.Filled.Delete, stringResource(R.string.privacy_data_delete_t), subtitle = stringResource(R.string.privacy_data_delete_b))
            }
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
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}
