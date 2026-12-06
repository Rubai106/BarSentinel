package com.barsentinel.ui.compile
import com.barsentinel.ui.tierLabel
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.domain.compiler.Company
import com.barsentinel.domain.compiler.EngagementCompiler
import com.barsentinel.domain.compiler.Precaution
import com.barsentinel.domain.compiler.PrecautionLevel
import com.barsentinel.domain.compiler.RiskTier
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.components.GoldButton
import com.barsentinel.ui.theme.BarSentinelShapes
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.GlassBorder
import com.barsentinel.ui.theme.GlassSurface
import com.barsentinel.ui.theme.Gold
import com.barsentinel.ui.theme.GoldBorder
import com.barsentinel.ui.theme.GoldGlass
import com.barsentinel.ui.theme.Success
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary

/** One-tap dismissal reasons (spec §7). Dismissing is a recorded decision, never a silent skip. */
/** Dismissal reasons: the stored key with its display label. The key is what is recorded. */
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
    onEditAnswers: () -> Unit,
    onExit: () -> Unit
) {
    val result = state.result
    val input = state.answers.toCompilerInput()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(bottom = 24.dp)
    ) {
        if (result == null || input == null) {
            Text(
                stringResource(R.string.precautions_no_plan),
                color = TextSecondary,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            GoldButton(text = stringResource(R.string.precautions_back_to_questions), onClick = onEditAnswers)
            return@Column
        }

        TierCard(result.tier, result.intervalMinutes)

        if (result.conflictNotes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            result.conflictNotes.forEach { note ->
                Text(note, color = TextMuted, fontSize = 13.sp)
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        if (result.precautions.isEmpty()) {
            GlassColumnCard {
                Text(
                    stringResource(R.string.precautions_none),
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    stringResource(R.string.precautions_none_hint),
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            }
        } else {
            PrecautionGroup(
                title = stringResource(R.string.precautions_required),
                note = stringResource(R.string.precautions_required_note),
                precautions = result.precautions.filter { it.level == PrecautionLevel.REQUIRED },
                dismissals = state.dismissals,
                dismissible = false,
                onDismiss = onDismiss,
                onRestore = onRestore
            )
            PrecautionGroup(
                title = stringResource(R.string.precautions_recommended),
                note = stringResource(R.string.precautions_recommended_note),
                precautions = result.precautions.filter { it.level == PrecautionLevel.RECOMMENDED },
                dismissals = state.dismissals,
                dismissible = true,
                onDismiss = onDismiss,
                onRestore = onRestore
            )
            PrecautionGroup(
                title = stringResource(R.string.precautions_consider),
                note = stringResource(R.string.precautions_consider_note),
                precautions = result.precautions.filter { it.level == PrecautionLevel.CONSIDER },
                dismissals = state.dismissals,
                dismissible = true,
                onDismiss = onDismiss,
                onRestore = onRestore
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
        WhatWouldChangePreview(
            input = input,
            current = result.precautions.map { it.ruleId },
            baseIntervalMinutes = state.baseIntervalMinutes
        )

        Spacer(modifier = Modifier.height(24.dp))
        Text(
            stringResource(R.string.precautions_ruleset, result.rulesetVersion),
            color = TextFaint,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(16.dp))
        when {
            state.savedEnvelopeId != null -> {
                GlassColumnCard {
                    if (state.savedRevisionVersion != null) {
                        Text(
                            stringResource(R.string.precautions_revised_saved, state.savedRevisionVersion),
                            color = Success,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.precautions_reacceptance_pending),
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                    } else {
                        Text(
                            stringResource(R.string.precautions_draft_saved),
                            color = Success,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.precautions_draft_saved_hint),
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                GoldButton(text = stringResource(R.string.precautions_back_home), onClick = onExit)
            }
            else -> {
                GoldButton(
                    text = if (state.isSaving) stringResource(R.string.common_saving) else stringResource(R.string.precautions_save_plan),
                    enabled = !state.isSaving,
                    onClick = onSave
                )
                if (state.saveFailed) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.precautions_save_failed),
                        color = Danger,
                        fontSize = 13.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onEditAnswers, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.precautions_change_answers), color = TextMuted, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun TierCard(tier: RiskTier, intervalMinutes: Int) {
    val (label, explanation) = when (tier) {
        RiskTier.STANDARD -> stringResource(R.string.tier_standard) to stringResource(R.string.tier_standard_desc)
        RiskTier.ELEVATED -> stringResource(R.string.tier_elevated) to stringResource(R.string.tier_elevated_desc)
        RiskTier.HIGH -> stringResource(R.string.tier_high) to stringResource(R.string.tier_high_desc)
    }
    GlassColumnCard {
        Text(stringResource(R.string.precautions_risk_tier, label), color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(modifier = Modifier.height(4.dp))
        Text(explanation, color = TextSecondary, fontSize = 14.sp)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            stringResource(R.string.precautions_checkin_every, intervalMinutes),
            color = TextMuted,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun PrecautionGroup(
    title: String,
    note: String,
    precautions: List<Precaution>,
    dismissals: Map<String, String>,
    dismissible: Boolean,
    onDismiss: (String, String) -> Unit,
    onRestore: (String) -> Unit
) {
    if (precautions.isEmpty()) return
    Text(title, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    Spacer(modifier = Modifier.height(4.dp))
    Text(note, color = TextMuted, fontSize = 13.sp)
    Spacer(modifier = Modifier.height(10.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        precautions.forEach { precaution ->
            PrecautionCard(
                precaution = precaution,
                dismissalReason = dismissals[precaution.ruleId],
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
    dismissible: Boolean,
    onDismiss: (String, String) -> Unit,
    onRestore: (String) -> Unit
) {
    var choosingReason by remember { mutableStateOf(false) }
    GlassColumnCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = BarSentinelShapes.small,
                color = GoldGlass,
                border = BorderStroke(1.dp, GoldBorder)
            ) {
                Text(
                    precaution.ruleId,
                    color = Gold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (!dismissible) {
                Text(stringResource(R.string.precautions_required), color = TextMuted, fontSize = 12.sp)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(precaution.action, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(4.dp))
        Text(stringResource(R.string.precautions_because, precaution.triggerText), color = TextSecondary, fontSize = 14.sp)
        when {
            dismissalReason != null -> {
                Spacer(modifier = Modifier.height(8.dp))
                Text(stringResource(R.string.precautions_dismissed, dismissalReasonLabel(dismissalReason)), color = TextMuted, fontSize = 13.sp)
                TextButton(onClick = { onRestore(precaution.ruleId) }) {
                    Text(stringResource(R.string.precautions_undo_dismissal), color = Gold, fontSize = 13.sp)
                }
            }
            dismissible && choosingReason -> {
                Spacer(modifier = Modifier.height(8.dp))
                Text(stringResource(R.string.precautions_why_dismiss), color = TextMuted, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DISMISSAL_REASONS.forEach { (reason, reasonRes) ->
                        TextButton(onClick = { onDismiss(precaution.ruleId, reason) }) {
                            Text(stringResource(reasonRes), color = TextPrimary, fontSize = 14.sp)
                        }
                    }
                }
                TextButton(onClick = { choosingReason = false }) {
                    Text(stringResource(R.string.precautions_keep_it), color = TextMuted, fontSize = 13.sp)
                }
            }
            dismissible -> {
                TextButton(onClick = { choosingReason = true }) {
                    Text(stringResource(R.string.precautions_dismiss_with_reason), color = TextMuted, fontSize = 13.sp)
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

    Text(
        stringResource(R.string.precautions_what_would_change),
        color = TextPrimary,
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        stringResource(R.string.precautions_what_would_change_hint),
        color = TextMuted,
        fontSize = 13.sp
    )
    Spacer(modifier = Modifier.height(10.dp))
    GlassColumnCard {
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
                Text(
                    stringResource(
                        R.string.precautions_preview_no_change,
                        tierLabel(previewResult.tier.name),
                        previewResult.intervalMinutes
                    ),
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            } else {
                if (added.isNotEmpty()) {
                    Text(stringResource(R.string.precautions_would_add), color = TextSecondary, fontSize = 14.sp)
                    previewResult.precautions.filter { it.ruleId in added }.forEach { precaution ->
                        Text(stringResource(R.string.precautions_would_add_item, precaution.ruleId, precaution.action), color = TextPrimary, fontSize = 14.sp)
                    }
                }
                if (removed.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(stringResource(R.string.precautions_would_remove), color = TextSecondary, fontSize = 14.sp)
                    removed.forEach { ruleId ->
                        Text(stringResource(R.string.precautions_would_remove_item, ruleId), color = TextMuted, fontSize = 14.sp)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    stringResource(
                    R.string.precautions_tier_would_be,
                    tierLabel(previewResult.tier.name),
                    previewResult.intervalMinutes
                ),
                    color = TextMuted,
                    fontSize = 13.sp
                )
            }
        } else {
            Spacer(modifier = Modifier.height(8.dp))
            Text(stringResource(R.string.precautions_matches), color = TextFaint, fontSize = 13.sp)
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
        Text(label, color = TextPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Gold,
                checkedTrackColor = GoldGlass,
                uncheckedThumbColor = TextMuted,
                uncheckedTrackColor = GlassSurface
            )
        )
    }
}
