package com.barsentinel.ui.compile
import com.barsentinel.ui.tierLabel
import com.barsentinel.ui.intervalConflictLabel
import com.barsentinel.ui.precautionActionLabel
import com.barsentinel.ui.precautionTriggerLabel
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import com.barsentinel.ui.components.EyebrowLabel
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.domain.compiler.Company
import com.barsentinel.domain.compiler.EngagementCompiler
import com.barsentinel.domain.compiler.Precaution
import com.barsentinel.domain.compiler.PrecautionLevel
import com.barsentinel.domain.compiler.RiskTier
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.DisclosureRow
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted

/** One-tap dismissal reasons (spec §7). Dismissing is a recorded decision, never a silent skip. Dismissal reasons: the stored key with its display label. The key is what is recorded. */
private val DISMISSAL_REASONS = listOf(
    "Already handled" to R.string.precautions_dismiss_already,
    "Not relevant here" to R.string.precautions_dismiss_not_relevant,
    "I'll handle it differently" to R.string.precautions_dismiss_differently
)

/**
 * Precautions review (spec §11, §7): every precaution grouped by level,
 * each with the condition that triggered it and its rule ID. Required
 * precautions cannot be dismissed. Recommended and Consider items can be
 * dismissed with a one-tap reason. The what-would-change preview shows how
 * two common changes would alter the plan, before anything is saved.
 */
@Composable
fun PrecautionsReviewScreen(
    state: CompileUiState,
    onDismiss: (String, String) -> Unit,
    onRestore: (String) -> Unit,
    onSave: () -> Unit,
    onSelectSecondContact: (String?) -> Unit = {},
    onEditAnswers: () -> Unit,
    onExit: () -> Unit,
    onSendToBuddy: (String) -> Unit
) {
    val result = state.result
    val input = state.answers.toCompilerInput()

    Column(
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(bottom = 32.dp)
    ) {
        if (state.revisionMetadataLoading) {
            // The envelope being revised is still loading; compile and
            // save wait for its interval, practice-ness and second
            // contact instead of running on guessed values.
            LoadingRow(stringResource(R.string.invalidation_loading))
            return@Column
        }

        if (result == null || input == null) {
            MessageRow(icon = Icons.Filled.Shield, title = stringResource(R.string.precautions_no_plan))
            Spacer(modifier = Modifier.height(16.dp))
            BentoButton(
                text = stringResource(R.string.precautions_back_to_questions),
                onClick = onEditAnswers,
                containerColor = BentoMustard,
                contentColor = BentoMustardInk
            )
            return@Column
        }

        TierCard(result.tier, result.intervalMinutes)

        if (result.conflictNotes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            var conflictText = ""
            for (note in result.conflictNotes) {
                if (conflictText.isNotEmpty()) conflictText += "\n"
                conflictText += intervalConflictLabel(note)
            }
            MessageRow(
                icon = Icons.Filled.WarningAmber,
                title = conflictText
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        if (result.precautions.isEmpty()) {
            MessageRow(
                icon = Icons.Filled.CheckCircle,
                title = stringResource(R.string.precautions_none),
                body = stringResource(R.string.precautions_none_hint),
                containerColor = BentoTealSoft,
                contentColor = BentoInk
            )
        } else {
            PrecautionGroup(
                title = stringResource(R.string.precautions_required),
                note = stringResource(R.string.precautions_required_note),
                precautions = result.precautions.filter { it.level == PrecautionLevel.REQUIRED },
                dismissals = state.dismissals,
                isPractice = state.isPractice,
                dismissible = false,
                onDismiss = onDismiss,
                onRestore = onRestore
            )
            PrecautionGroup(
                title = stringResource(R.string.precautions_recommended),
                note = stringResource(R.string.precautions_recommended_note),
                precautions = result.precautions.filter { it.level == PrecautionLevel.RECOMMENDED },
                dismissals = state.dismissals,
                isPractice = state.isPractice,
                dismissible = true,
                onDismiss = onDismiss,
                onRestore = onRestore
            )
            PrecautionGroup(
                title = stringResource(R.string.precautions_consider),
                note = null,
                precautions = result.precautions.filter { it.level == PrecautionLevel.CONSIDER },
                dismissals = state.dismissals,
                isPractice = state.isPractice,
                dismissible = true,
                onDismiss = onDismiss,
                onRestore = onRestore
            )
        }

        // R-05 second contact: collected here, from existing trusted
        // contacts, because the precaution requires a designated
        // person — save stays blocked until one is chosen. A practice
        // plan designates nobody, so the picker is replaced by the
        // plain note; the precaution itself stays listed above.
        if (state.isPractice &&
            result.precautions.any { it.ruleId == "R-05" }
        ) {
            DisclosureRow(
                icon = Icons.Filled.Info,
                text = stringResource(R.string.practice_second_contact_note),
                containerColor = BentoMustardSoft,
                contentColor = BentoInk
            )
            Spacer(modifier = Modifier.height(20.dp))
        } else if (result.precautions.any { it.ruleId == "R-05" }) {
            BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoIconChip(icon = Icons.Filled.Group)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.second_contact_title),
                        color = TextPrimary,
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    stringResource(R.string.second_contact_hint),
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 17.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (state.contacts.isEmpty()) {
                    DisclosureRow(
                        icon = Icons.Filled.WarningAmber,
                        text = stringResource(R.string.second_contact_none),
                        containerColor = BentoBrickSoft,
                        contentColor = BentoInk
                    )
                } else {
                    state.contacts.forEach { contact ->
                        val selected = state.secondContactId == contact.id
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) BentoTealSoft else BentoSurfaceMuted,
                            contentColor = BentoInk,
                            onClick = { onSelectSecondContact(contact.id) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Name and phone together: two trusted
                            // contacts can share a name, and designating
                            // the wrong one must not look identical.
                            Column(
                                modifier = Modifier.padding(
                                    horizontal = 16.dp, vertical = 12.dp
                                )
                            ) {
                                Text(
                                    if (selected) {
                                        stringResource(
                                            R.string.second_contact_selected,
                                            contact.name
                                        )
                                    } else {
                                        contact.name
                                    },
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (contact.phone.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        contact.phone,
                                        color = TextSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }

        WhatWouldChangePreview(
            input = input,
            current = result.precautions.map { it.ruleId },
            baseIntervalMinutes = state.baseIntervalMinutes
        )


        Spacer(modifier = Modifier.height(16.dp))
        when {
            state.savedEnvelopeId != null -> {
                BentoColumnCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = BentoTeal,
                    contentColor = BentoOnTile
                ) {
                    if (state.savedRevisionVersion != null) {
                        Text(
                            stringResource(
                                if (state.isPractice) {
                                    R.string.practice_revised_saved
                                } else {
                                    R.string.precautions_revised_saved
                                },
                                state.savedRevisionVersion
                            ),
                            color = BentoOnTile,
                            fontSize = 16.sp,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            stringResource(
                                if (state.isPractice) {
                                    R.string.practice_revised_not_sent
                                } else {
                                    R.string.envelope_not_sent_yet
                                }
                            ),
                            color = BentoOnTileMuted,
                            fontSize = 14.sp, lineHeight = 20.sp
                        )
                    } else {
                        Text(
                            stringResource(
                                if (state.isPractice) {
                                    R.string.practice_saved
                                } else {
                                    R.string.precautions_draft_saved
                                }
                            ),
                            color = BentoOnTile,
                            fontSize = 16.sp,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            stringResource(
                                if (state.isPractice) {
                                    R.string.practice_saved_not_sent
                                } else {
                                    R.string.envelope_not_sent_yet
                                }
                            ),
                            color = BentoOnTileMuted,
                            fontSize = 14.sp, lineHeight = 20.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                BentoButton(
                    text = stringResource(
                        when {
                            state.isPractice -> R.string.practice_send
                            state.savedRevisionVersion != null ->
                                R.string.envelope_send_revised_plan
                            else -> R.string.envelope_detail_send_to_buddy
                        }
                    ),
                    onClick = {
                        state.savedEnvelopeId?.let { onSendToBuddy(it) }
                    },
                    containerColor = BentoMustard,
                    contentColor = BentoMustardInk
                )
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(
                    onClick = onExit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        stringResource(R.string.precautions_back_home),
                        color = TextMuted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            else -> {
                if (state.revisionBlocked) {
MessageRow(
                        icon = Icons.Filled.WarningAmber,
                        title = stringResource(R.string.flows_revision_blocked),
                        containerColor = BentoBrickSoft,
                        contentColor = BentoBrick
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                if (state.scheduleError != null || state.scheduleStartInPast) {
MessageRow(
                        icon = Icons.Filled.WarningAmber,
                        title = stringResource(
                            if (state.scheduleError == null &&
                                state.scheduleStartInPast
                            ) {
                                R.string.schedule_start_in_past
                            } else {
                                R.string.flows_schedule_required
                            }
                        ),
                        containerColor = BentoBrickSoft,
                        contentColor = BentoBrick
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                BentoButton(
                    text = if (state.isSaving) stringResource(R.string.common_saving) else stringResource(R.string.precautions_save_plan),
                    enabled = !state.isSaving && !state.revisionBlocked &&
                        !state.revisionMetadataLoading &&
                        !state.secondContactRequired &&
                        state.scheduleError == null &&
                        !state.scheduleStartInPast,
                    onClick = onSave,
                    containerColor = BentoMustard,
                    contentColor = BentoMustardInk
                )
                if (state.saveFailed) {
                    Spacer(modifier = Modifier.height(8.dp))
MessageRow(
                        icon = Icons.Filled.WarningAmber,
                        title = stringResource(R.string.precautions_save_failed),
                        containerColor = BentoBrickSoft,
                        contentColor = BentoBrick
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(
                    onClick = onEditAnswers,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        stringResource(R.string.precautions_change_answers),
                        color = TextMuted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun TierCard(tier: RiskTier, intervalMinutes: Int) {
    val label = when (tier) {
        RiskTier.STANDARD -> stringResource(R.string.tier_standard)
        RiskTier.ELEVATED -> stringResource(R.string.tier_elevated)
        RiskTier.HIGH -> stringResource(R.string.tier_high)
    }
    val explanation = if (tier == RiskTier.HIGH) stringResource(R.string.tier_high_desc) else null
    // Summary focal tile: tier and check-in rhythm in one teal block.
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoTeal,
        contentColor = BentoOnTile
    ) {
        Text(stringResource(R.string.precautions_risk_tier, label), color = BentoOnTile, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.ExtraBold)
        if (explanation != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(explanation, color = BentoOnTileMuted, fontSize = 14.sp, lineHeight = 20.sp)
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoIconChip(icon = Icons.Filled.Schedule, containerColor = BentoSurface, contentColor = BentoTeal)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                stringResource(R.string.precautions_checkin_label),
                color = BentoOnTile,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                stringResource(R.string.common_minutes, intervalMinutes),
                color = BentoOnTile,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Shield, contentDescription = null, tint = BentoMustard, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                stringResource(R.string.precautions_tier_disclaimer),
                color = BentoOnTileMuted,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun PrecautionGroup(
    title: String,
    note: String?,
    precautions: List<Precaution>,
    dismissals: Map<String, String>,
    isPractice: Boolean,
    dismissible: Boolean,
    onDismiss: (String, String) -> Unit,
    onRestore: (String) -> Unit
) {
    if (precautions.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        EyebrowLabel(title, modifier = Modifier.weight(1f))
        if (note != null) {
            Spacer(modifier = Modifier.width(8.dp))
            BentoPill(
                text = note,
                containerColor = BentoMustardSoft,
                contentColor = BentoMustardInk,
                // Cap: a long note at 200% font ellipsises in the
                // pill instead of crushing the group heading.
                modifier = Modifier.widthIn(max = 190.dp),
                showDot = false
            )
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        precautions.forEach { precaution ->
            PrecautionCard(
                precaution = precaution,
                dismissalReason = dismissals[precaution.ruleId],
                isPractice = isPractice,
                dismissible = dismissible,
                onDismiss = onDismiss,
                onRestore = onRestore
            )
        }
    }
    Spacer(modifier = Modifier.height(20.dp))
}

@Composable
private fun PrecautionCard(
    precaution: Precaution,
    dismissalReason: String?,
    isPractice: Boolean,
    dismissible: Boolean,
    onDismiss: (String, String) -> Unit,
    onRestore: (String) -> Unit
) {
    var choosingReason by remember { mutableStateOf(false) }
    // Required items sit in brick-soft and cannot be dismissed; the rest
    // stay on white. The rule pill carries the level colour, so the group
    // heading above is the only place the level is named.
    val containerColor = when (precaution.level) {
        PrecautionLevel.REQUIRED -> BentoBrickSoft
        else -> BentoSurface
    }
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = containerColor,
        contentColor = BentoInk
    ) {
        BentoPill(
            text = precaution.ruleId,
            containerColor = when (precaution.level) {
                PrecautionLevel.REQUIRED -> BentoBrick
                PrecautionLevel.RECOMMENDED -> BentoMustard
                PrecautionLevel.CONSIDER -> BentoSlate
            },
            contentColor = when (precaution.level) {
                PrecautionLevel.RECOMMENDED -> BentoMustardInk
                else -> BentoOnTile
            },
            showDot = false
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(precautionActionLabel(precaution), color = TextPrimary, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        Text(stringResource(R.string.precautions_because, precautionTriggerLabel(precaution)), color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp)
        if (isPractice) {
            // Honest practice annotation: precautions that need a real
            // buddy, a notified contact or location escrow cannot be
            // satisfied by a practice run — nobody is contacted and no
            // location leaves this phone. The precaution stays listed
            // so the rehearsal still shows the real plan's terms.
            val practiceNote = when (precaution.ruleId) {
                "R-07" -> R.string.practice_precaution_escrow_note
                "R-01", "R-03", "R-09" ->
                    R.string.practice_precaution_buddy_note
                else -> null
            }
            if (practiceNote != null) {
                Spacer(modifier = Modifier.height(8.dp))
                DisclosureRow(
                    icon = Icons.Filled.Info,
                    text = stringResource(practiceNote),
                    containerColor = BentoMustardSoft,
                    contentColor = BentoInk
                )
            }
        }
        when {
            dismissalReason != null -> {
                Spacer(modifier = Modifier.height(8.dp))
                BentoPill(
                    text = stringResource(R.string.precautions_dismissed, dismissalReasonLabel(dismissalReason)),
                    containerColor = BentoSurfaceMuted,
                    contentColor = BentoInk,
                    showDot = false
                )
                TextButton(
                    onClick = { onRestore(precaution.ruleId) },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        stringResource(R.string.precautions_undo_dismissal),
                        color = BentoTeal,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            dismissible && choosingReason -> {
                Spacer(modifier = Modifier.height(8.dp))
                EyebrowLabel(stringResource(R.string.precautions_why_dismiss))
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    DISMISSAL_REASONS.forEach { (reason, reasonRes) ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = BentoTealSoft,
                            contentColor = BentoInk,
                            onClick = { onDismiss(precaution.ruleId, reason) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                stringResource(reasonRes),
                                color = TextPrimary,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
                TextButton(
                    onClick = { choosingReason = false },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        stringResource(R.string.precautions_keep_it),
                        color = TextMuted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            dismissible -> {
                TextButton(
                    onClick = { choosingReason = true },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        stringResource(R.string.precautions_dismiss_with_reason),
                        color = TextMuted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun WhatWouldChangePreview(
    input: com.barsentinel.domain.compiler.CompilerInput,
    current: List<String>,
    baseIntervalMinutes: Int
) {
    var previewAfterDark by remember(input) { mutableStateOf(input.finishesAfterDark) }
    var previewAlone by remember(input) { mutableStateOf(input.company == Company.ALONE) }

    val previewInput = input.copy(
        finishesAfterDark = previewAfterDark,
        company = when {
            previewAlone -> Company.ALONE
            input.company == Company.ALONE -> Company.WITH_COLLEAGUE
            else -> input.company
        }
    )
    val changed = previewInput != input
    val previewResult = if (changed) {
        EngagementCompiler.compile(previewInput, baseIntervalMinutes)
    } else {
        null
    }
    val added = previewResult?.precautions?.map { it.ruleId }.orEmpty() - current.toSet()
    val removed = current - previewResult?.precautions?.map { it.ruleId }.orEmpty().toSet()

    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoSlate,
        contentColor = BentoOnTile
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.precautions_what_would_change),
                color = BentoOnTile,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f)
            )
            BentoPill(
                text = stringResource(R.string.precautions_preview_only),
                containerColor = BentoMustardSoft,
                contentColor = BentoMustardInk,
                showDot = false
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            stringResource(R.string.precautions_what_would_change_hint),
            color = BentoOnTile.copy(alpha = 0.8f),
            fontSize = 13.sp,
            lineHeight = 17.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        PreviewToggle(
            label = stringResource(R.string.compile_after_dark),
            checked = previewAfterDark,
            onCheckedChange = { previewAfterDark = it }
        )
        Spacer(modifier = Modifier.height(8.dp))
        PreviewToggle(
            label = stringResource(R.string.precautions_preview_alone),
            checked = previewAlone,
            onCheckedChange = { previewAlone = it }
        )
        if (changed && previewResult != null) {
            Spacer(modifier = Modifier.height(12.dp))
            if (added.isEmpty() && removed.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoIconChip(icon = Icons.Filled.Info, containerColor = BentoSurface, contentColor = BentoSlate)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        stringResource(
                            R.string.precautions_preview_no_change,
                            tierLabel(previewResult.tier.name),
                            previewResult.intervalMinutes
                        ),
                        color = BentoOnTile,
                        fontSize = 14.sp, lineHeight = 20.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                if (added.isNotEmpty()) {
                    BentoPill(
                        text = stringResource(R.string.precautions_would_add),
                        containerColor = BentoMustardSoft,
                        contentColor = BentoMustardInk,
                        showDot = false
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    previewResult.precautions.filter { it.ruleId in added }.forEach { precaution ->
                        PreviewChangeRow(
                            dotColor = BentoMustard,
                            text = stringResource(R.string.precautions_would_add_item, precaution.ruleId, precautionActionLabel(precaution)),
                            textColor = BentoOnTile
                        )
                    }
                }
                if (removed.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    BentoPill(
                        text = stringResource(R.string.precautions_would_remove),
                        containerColor = BentoBrickSoft,
                        contentColor = BentoBrick,
                        showDot = false
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    removed.forEach { ruleId ->
                        PreviewChangeRow(
                            dotColor = BentoBrickSoft,
                            text = stringResource(R.string.precautions_would_remove_item, ruleId),
                            textColor = BentoOnTileMuted
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BentoIconChip(icon = Icons.Filled.Schedule, containerColor = BentoSurface, contentColor = BentoSlate)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        stringResource(
                            R.string.precautions_tier_would_be,
                            tierLabel(previewResult.tier.name),
                            previewResult.intervalMinutes
                        ),
                        color = BentoOnTileMuted,
                        fontSize = 13.sp, lineHeight = 17.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BentoIconChip(icon = Icons.Filled.CheckCircle, containerColor = BentoSurface, contentColor = BentoTeal)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    stringResource(R.string.precautions_matches),
                    color = BentoOnTileMuted,
                    fontSize = 13.sp, lineHeight = 17.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/** A stored dismissal reason key -> its display label; unknown keys show as stored. */
@Composable
private fun dismissalReasonLabel(reason: String): String = when (reason) {
    "Already handled" -> stringResource(R.string.precautions_dismiss_already)
    "Not relevant here" -> stringResource(R.string.precautions_dismiss_not_relevant)
    "I'll handle it differently" -> stringResource(R.string.precautions_dismiss_differently)
    else -> reason
}

@Composable
private fun PreviewToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = BentoOnTile, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            // Name the switch with its visible label so a screen
            // reader does not announce a bare on/off toggle.
            modifier = Modifier.semantics { contentDescription = label },
            colors = SwitchDefaults.colors(
                checkedThumbColor = BentoOnTile,
                checkedTrackColor = BentoMustard,
                uncheckedThumbColor = BentoSurfaceMuted,
                uncheckedTrackColor = BentoOnTile.copy(alpha = 0.25f),
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

/** One would-change line in the preview tile: coloured dot, then the text. */
@Composable
private fun PreviewChangeRow(dotColor: Color, text: String, textColor: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 3.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(dotColor, CircleShape)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            color = textColor,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f)
        )
    }
}
