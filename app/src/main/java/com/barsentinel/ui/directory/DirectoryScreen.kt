package com.barsentinel.ui.directory

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.R
import com.barsentinel.domain.directory.DirectoryEntry
import com.barsentinel.domain.directory.DirectoryGroup
import com.barsentinel.domain.directory.EmergencyDirectory
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary

/**
 * Emergency resource directory: the verified numbers from
 * [EmergencyDirectory], grouped. Tapping a tile opens the phone dialler
 * with the number filled in (ACTION_DIAL, same as the SOS screen) —
 * the app never places a call by itself.
 */
@Composable
fun DirectoryScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    // The failure is shown under the tile that was tapped, where the
    // user is looking — not in a banner at the top of the list.
    var dialFailedForId by remember { mutableStateOf<String?>(null) }

    fun openDialler(entry: DirectoryEntry) {
        // ACTION_DIAL opens the dialler; it never calls by itself.
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${entry.number}"))
        runCatching { context.startActivity(dialIntent) }
            .onSuccess { dialFailedForId = null }
            .onFailure { dialFailedForId = entry.id }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground),
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.Filled.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                tint = TextPrimary,
            )
        }
        Column(
            modifier = Modifier
                // weight(1f), not fillMaxSize(): a fillMaxSize child of
                // this Column measures a full screen tall, so the bottom
                // of the list (below the back button) could never be
                // scrolled into view. widthIn/align come before the
                // scroll so the cap actually constrains the column.
                .weight(1f)
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(
                stringResource(R.string.directory_title),
                color = BentoInk,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.directory_intro),
                color = TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            EmergencyDirectory.grouped().forEach { (group, groupEntries) ->
                Spacer(modifier = Modifier.height(22.dp))
                Text(
                    groupLabel(group).uppercase(),
                    color = TextMuted,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp,
                )
                groupEntries.forEach { entry ->
                    Spacer(modifier = Modifier.height(10.dp))
                    DirectoryTile(
                        entry = entry,
                        onClick = { openDialler(entry) },
                    )
                    if (dialFailedForId == entry.id) {
                        Spacer(modifier = Modifier.height(8.dp))
                        BentoColumnCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = BentoMustardSoft,
                        ) {
                            Text(
                                stringResource(R.string.directory_no_dialler),
                                color = BentoInk,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectoryTile(
    entry: DirectoryEntry,
    onClick: () -> Unit,
) {
    // 999 is the focal tile: teal, never red — red is SOS only.
    val focal = entry.group == DirectoryGroup.EMERGENCY
    val containerColor = if (focal) BentoTeal else BentoSurface
    val nameColor = if (focal) BentoOnTile else BentoInk
    val descColor = if (focal) BentoOnTileMuted else TextSecondary
    BentoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        containerColor = containerColor,
        contentColor = nameColor,
    ) {
        BentoIconChip(
            icon = entryIcon(entry.id),
            containerColor = if (focal) BentoSurface else chipColor(entry.id),
            contentColor = if (focal) BentoTeal else BentoInk,
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entryName(entry.id),
                color = nameColor,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                entryDesc(entry.id),
                color = descColor,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
            )
            Spacer(modifier = Modifier.height(10.dp))
            // At large font scales the number and the Call pill no
            // longer fit side by side at 360dp, so the pill stacks
            // under the number instead of overflowing the tile.
            if (LocalDensity.current.fontScale > 1.3f) {
                Text(
                    entry.number,
                    color = nameColor,
                    fontSize = 28.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp,
                )
                Spacer(modifier = Modifier.height(8.dp))
                CallPill(focal = focal)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        entry.number,
                        color = nameColor,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    CallPill(focal = focal)
                }
            }
        }
    }
}

/** Visual affordance only — the whole tile is the tap target. */
@Composable
private fun CallPill(focal: Boolean) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (focal) BentoSurface else BentoTeal,
        contentColor = if (focal) BentoTeal else BentoOnTile,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Call,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                stringResource(R.string.directory_call),
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
private fun groupLabel(group: DirectoryGroup): String = when (group) {
    DirectoryGroup.EMERGENCY -> stringResource(R.string.directory_group_emergency)
    DirectoryGroup.HELPLINES -> stringResource(R.string.directory_group_helplines)
    DirectoryGroup.LEGAL_AID -> stringResource(R.string.directory_group_legal_aid)
}

@Composable
private fun entryName(id: String): String = when (id) {
    "national_emergency" -> stringResource(R.string.directory_national_emergency_name)
    "women_children_helpline" -> stringResource(R.string.directory_women_children_name)
    "child_helpline" -> stringResource(R.string.directory_child_name)
    "legal_aid_helpline" -> stringResource(R.string.directory_legal_aid_name)
    else -> id
}

@Composable
private fun entryDesc(id: String): String = when (id) {
    "national_emergency" -> stringResource(R.string.directory_national_emergency_desc)
    "women_children_helpline" -> stringResource(R.string.directory_women_children_desc)
    "child_helpline" -> stringResource(R.string.directory_child_desc)
    "legal_aid_helpline" -> stringResource(R.string.directory_legal_aid_desc)
    else -> ""
}

private fun entryIcon(id: String): ImageVector = when (id) {
    "national_emergency" -> Icons.Filled.Emergency
    "women_children_helpline" -> Icons.Filled.Shield
    "child_helpline" -> Icons.Filled.ChildCare
    "legal_aid_helpline" -> Icons.Filled.Gavel
    else -> Icons.Filled.Call
}

private fun chipColor(id: String): Color = when (id) {
    "women_children_helpline" -> BentoMustardSoft
    "legal_aid_helpline" -> BentoMustardSoft
    else -> BentoTealSoft
}
