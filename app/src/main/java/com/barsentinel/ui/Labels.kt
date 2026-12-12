package com.barsentinel.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.barsentinel.R
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.EvidenceItemEntity
import com.barsentinel.domain.compiler.IntervalConflict
import com.barsentinel.domain.compiler.Precaution
import com.barsentinel.domain.compiler.ScenarioProblem
import com.barsentinel.domain.profile.ProfileValidationError
import com.barsentinel.domain.settings.SettingsValidationError
import java.util.Locale

/**
 * Display labels for the codes the app stores. Envelopes, timelines and
 * vault rows keep English enum names in Room; these helpers translate
 * them at the point they are shown, so a stored value never depends on
 * the locale it was saved in. Unknown values fall back to the stored
 * text itself, so nothing ever shows blank.
 */

/** "CLIENT_MEETING" -> "Client meeting" (or the Bangla label). */
@Composable
fun engagementLabel(raw: String): String = when (raw) {
    "COURT_HEARING" -> stringResource(R.string.engagement_court_hearing)
    "CLIENT_MEETING" -> stringResource(R.string.engagement_client_meeting)
    "HOME_VISIT" -> stringResource(R.string.engagement_home_visit)
    "CHAMBER_MEETING" -> stringResource(R.string.engagement_chamber_meeting)
    "SITE_VISIT" -> stringResource(R.string.engagement_site_visit)
    "OTHER" -> stringResource(R.string.engagement_other)
    else -> prettyStoredName(raw)
}

/** Envelope status code -> the pill label. */
@Composable
fun statusLabel(status: String): String = when (status) {
    "LIVE", "ACTIVE" -> stringResource(R.string.status_live)
    "PROPOSED" -> stringResource(R.string.status_proposed)
    "ESCALATING" -> stringResource(R.string.status_escalating)
    "EXPIRED" -> stringResource(R.string.status_expired)
    "CLOSED_SAFE" -> stringResource(R.string.status_closed_safe)
    "CLOSED_SOS" -> stringResource(R.string.status_closed_sos)
    else -> stringResource(R.string.status_draft)
}

/** Risk tier name ("STANDARD") -> the tier label. */
@Composable
fun tierLabel(tier: String): String = when (tier) {
    "STANDARD" -> stringResource(R.string.tier_standard)
    "ELEVATED" -> stringResource(R.string.tier_elevated)
    "HIGH" -> stringResource(R.string.tier_high)
    else -> prettyStoredName(tier)
}

/** Venue familiarity code ("FIRST_VISIT") -> the venue label. */
@Composable
fun venueLabel(raw: String): String = when (raw) {
    "OWN_CHAMBER" -> stringResource(R.string.venue_own_chamber)
    "KNOWN_VENUE" -> stringResource(R.string.venue_known)
    "FIRST_VISIT" -> stringResource(R.string.venue_first_visit)
    "OTHER_PREMISES" -> stringResource(R.string.venue_other_premises)
    else -> prettyStoredName(raw)
}

/** Vault item type ("PHOTO" / "NOTE" / "AUDIO" / "VIDEO") -> the type label. */
@Composable
fun evidenceTypeLabel(type: String): String = when (type) {
    "PHOTO" -> stringResource(R.string.vault_photo)
    "NOTE" -> stringResource(R.string.vault_note)
    "AUDIO" -> stringResource(R.string.vault_audio)
    "VIDEO" -> stringResource(R.string.vault_video)
    else -> prettyStoredName(type)
}

/** Timeline event type ("DRAFT_CREATED", "CHECKED_IN", …) -> the event label. */
@Composable
fun eventTypeLabel(type: String): String = when (type) {
    "DRAFT_CREATED" -> stringResource(R.string.event_draft_created)
    "PROPOSED" -> stringResource(R.string.event_proposed)
    "LIVE" -> stringResource(R.string.event_live)
    "CHECKED_IN" -> stringResource(R.string.event_checked_in)
    "CLOSED" -> stringResource(R.string.event_closed)
    "EXTENDED" -> stringResource(R.string.event_extended)
    "REVISED" -> stringResource(R.string.event_revised)
    "SOS" -> stringResource(R.string.event_sos)
    else -> prettyStoredName(type)
}

/** Precaution level name ("REQUIRED") -> the level label. */
@Composable
fun precautionLevelLabel(levelName: String): String = when (levelName) {
    "REQUIRED" -> stringResource(R.string.precautions_required)
    "RECOMMENDED" -> stringResource(R.string.precautions_recommended)
    "CONSIDER" -> stringResource(R.string.precautions_consider)
    else -> prettyStoredName(levelName)
}

/**
 * Incident category as stored: one of the form's English option keys
 * ("Intimidation", "Threat", …) or the free text typed for "Other".
 * Known keys translate; free text shows as typed.
 */
@Composable
fun incidentCategoryLabel(category: String): String = when (category) {
    "Intimidation" -> stringResource(R.string.incident_intimidation)
    "Threat" -> stringResource(R.string.incident_threat)
    "Unsafe venue" -> stringResource(R.string.incident_unsafe_venue)
    "Verbal abuse" -> stringResource(R.string.incident_verbal_abuse)
    "Physical incident" -> stringResource(R.string.incident_physical)
    "Other" -> stringResource(R.string.incident_other)
    else -> category
}

/** A changed-field word from the invalidation diff ("engagement type", "venue", …). */
@Composable
fun changedFieldLabel(field: String): String = when (field) {
    "engagement type" -> stringResource(R.string.field_engagement_type)
    "venue" -> stringResource(R.string.field_venue)
    "time" -> stringResource(R.string.field_time)
    "duration" -> stringResource(R.string.field_duration)
    "company" -> stringResource(R.string.field_company)
    "counterparty" -> stringResource(R.string.field_counterparty)
    "travel" -> stringResource(R.string.field_travel)
    "connectivity" -> stringResource(R.string.field_connectivity)
    "buddy" -> stringResource(R.string.field_buddy)
    else -> field
}

/** Short label for where a vault item is attached, or that it is not attached yet. */
@Composable
fun vaultEnvelopeLabel(item: EvidenceItemEntity, envelopes: List<EnvelopeEntity>): String {
    if (item.envelopeId == "unfiled") return stringResource(R.string.vault_unfiled)
    val envelope = envelopes.firstOrNull { it.id == item.envelopeId }
    if (envelope == null) return stringResource(R.string.vault_envelope_short, item.envelopeId.take(8))
    return "${engagementLabel(envelope.type)} · ${envelope.areaLabel} · ${statusLabel(envelope.status)}"
}

/** Short label for an evidence item's envelope, without the envelope list. */
@Composable
fun evidenceEnvelopeLabel(envelopeId: String): String {
    if (envelopeId == "unfiled") return stringResource(R.string.vault_unfiled)
    return stringResource(R.string.vault_envelope_short, envelopeId.take(8))
}

/** "FIRST_VISIT" -> "First visit": the old English-only fallback for unknown codes. */
private fun prettyStoredName(raw: String): String {
    val words = raw.lowercase(Locale.getDefault()).split('_')
    return words.joinToString(" ") { word ->
        word.replaceFirstChar { it.uppercaseChar() }
    }
}

/**
 * A precaution's action wording, mapped from its rule ID. The compiler
 * returns IDs (plus args), never English; mapping by ID here also
 * repairs rows stored by older builds, whose action column holds English
 * text — the stored text is only a fallback for an unknown rule ID.
 */
@Composable
fun precautionActionLabel(precaution: Precaution): String = when (precaution.ruleId) {
    "R-01" -> stringResource(R.string.rule_r01_action)
    "R-02" -> stringResource(R.string.rule_r02_action)
    "R-03" -> stringResource(R.string.rule_r03_action)
    "R-04" -> stringResource(R.string.rule_r04_action)
    "R-05" -> stringResource(R.string.rule_r05_action)
    "R-06" -> stringResource(R.string.rule_r06_action)
    "R-07" -> stringResource(R.string.rule_r07_action)
    "R-08" -> stringResource(R.string.rule_r08_action)
    "R-09" -> stringResource(R.string.rule_r09_action)
    "R-10" -> stringResource(R.string.rule_r10_action)
    "R-11" -> stringResource(R.string.rule_r11_action)
    else -> precaution.action.ifBlank { precaution.ruleId }
}

/**
 * A precaution's trigger wording ("because …"), mapped from its rule ID
 * the same way as [precautionActionLabel]. R-08's connectivity comes
 * from the precaution's args; for a row stored by an older build (no
 * args, English trigger text) it is read back out of that text.
 */
@Composable
fun precautionTriggerLabel(precaution: Precaution): String = when (precaution.ruleId) {
    "R-01" -> stringResource(R.string.rule_r01_trigger)
    "R-02" -> stringResource(R.string.rule_r02_trigger)
    "R-03" -> stringResource(R.string.rule_r03_trigger)
    "R-04" -> stringResource(R.string.rule_r04_trigger)
    "R-05" -> stringResource(R.string.rule_r05_trigger)
    "R-06" -> stringResource(R.string.rule_r06_trigger)
    "R-07" -> stringResource(R.string.rule_r07_trigger)
    "R-08" -> when {
        precaution.args.firstOrNull() == "UNKNOWN" ||
            precaution.triggerText.contains("unknown", ignoreCase = true) ->
            stringResource(R.string.rule_r08_trigger_unknown)
        else -> stringResource(R.string.rule_r08_trigger_poor)
    }
    "R-09" -> stringResource(R.string.rule_r09_trigger)
    "R-10" -> stringResource(R.string.rule_r10_trigger)
    "R-11" -> stringResource(R.string.rule_r11_trigger)
    else -> precaution.triggerText
}

/** The interval conflict note, worded from its structured data. */
@Composable
fun intervalConflictLabel(conflict: IntervalConflict): String =
    if (conflict.overriddenRuleIds.isEmpty()) {
        stringResource(
            R.string.interval_conflict_default,
            conflict.intervalMinutes,
            conflict.winnerRuleId,
            conflict.baseIntervalMinutes
        )
    } else {
        stringResource(
            R.string.interval_conflict_rules,
            conflict.intervalMinutes,
            conflict.winnerRuleId,
            conflict.overriddenIntervalMinutes ?: conflict.baseIntervalMinutes,
            conflict.overriddenRuleIds.joinToString(", ")
        )
    }

/**
 * A vault item's stored access log ("Captured … — SOS audio; Viewed …"),
 * mapped segment by segment. The log is stored as English text written
 * at capture/view time; the timestamp part is kept as stored, the words
 * around it are shown in the advocate's language. Unknown segments show
 * as stored, so nothing ever disappears.
 */
@Composable
fun accessLogLabel(raw: String): String {
    val parts = raw.split("; ")
    val labelled = ArrayList<String>(parts.size)
    for (segment in parts) labelled.add(accessLogSegmentLabel(segment))
    return labelled.joinToString("; ")
}

@Composable
private fun accessLogSegmentLabel(segment: String): String = when {
    segment.startsWith("Captured ") && segment.endsWith(" — SOS audio") ->
        stringResource(
            R.string.access_captured_sos_audio,
            segment.removePrefix("Captured ").removeSuffix(" — SOS audio")
        )
    segment.startsWith("Captured ") && segment.endsWith(" — SOS video") ->
        stringResource(
            R.string.access_captured_sos_video,
            segment.removePrefix("Captured ").removeSuffix(" — SOS video")
        )
    segment.startsWith("Captured ") ->
        stringResource(R.string.access_captured, segment.removePrefix("Captured "))
    segment.startsWith("Viewed ") ->
        stringResource(R.string.access_viewed, segment.removePrefix("Viewed "))
    else -> segment
}

/** A Settings refusal code -> the message the screen shows. */
fun SettingsValidationError.toUiMessage(): UiMessage = UiMessage.Res(
    when (this) {
        SettingsValidationError.PHONE_MISSING -> R.string.validation_phone_missing
        SettingsValidationError.PHONE_HAS_LETTERS -> R.string.flows_phone_letters
        SettingsValidationError.PHONE_TOO_SHORT -> R.string.validation_phone_too_short
        SettingsValidationError.PHONE_TOO_LONG -> R.string.validation_phone_too_long
        SettingsValidationError.CONTACT_NAME_MISSING -> R.string.validation_contact_name_missing
        SettingsValidationError.CONTACT_NAME_TOO_LONG -> R.string.validation_contact_name_too_long
    }
)

/** A Profile refusal code -> the message the screen shows. */
fun ProfileValidationError.toUiMessage(): UiMessage = UiMessage.Res(
    when (this) {
        ProfileValidationError.NAME_MISSING -> R.string.validation_name_missing
        ProfileValidationError.NAME_TOO_LONG -> R.string.validation_name_too_long
        ProfileValidationError.PHONE_TOO_SHORT -> R.string.validation_phone_too_short
        ProfileValidationError.PHONE_TOO_LONG -> R.string.validation_phone_too_long
        ProfileValidationError.YEAR_NOT_FOUR_DIGITS -> R.string.validation_year_four_digits
        ProfileValidationError.YEAR_OUT_OF_RANGE -> R.string.validation_year_range
        ProfileValidationError.CHAMBER_TOO_LONG -> R.string.validation_chamber_too_long
        ProfileValidationError.PRACTICE_AREAS_TOO_LONG -> R.string.validation_practice_areas_too_long
    }
)

/** A scenario case ID ("C01" … "V05") -> its label; unknown IDs show the stored label. */
@Composable
fun scenarioCaseLabel(id: String, fallback: String): String = when (id) {
    "C01" -> stringResource(R.string.scenario_case_c01)
    "C02" -> stringResource(R.string.scenario_case_c02)
    "C03" -> stringResource(R.string.scenario_case_c03)
    "C04" -> stringResource(R.string.scenario_case_c04)
    "C05" -> stringResource(R.string.scenario_case_c05)
    "C06" -> stringResource(R.string.scenario_case_c06)
    "H01" -> stringResource(R.string.scenario_case_h01)
    "H02" -> stringResource(R.string.scenario_case_h02)
    "H03" -> stringResource(R.string.scenario_case_h03)
    "H04" -> stringResource(R.string.scenario_case_h04)
    "H05" -> stringResource(R.string.scenario_case_h05)
    "H06" -> stringResource(R.string.scenario_case_h06)
    "D01" -> stringResource(R.string.scenario_case_d01)
    "D02" -> stringResource(R.string.scenario_case_d02)
    "D03" -> stringResource(R.string.scenario_case_d03)
    "D04" -> stringResource(R.string.scenario_case_d04)
    "N01" -> stringResource(R.string.scenario_case_n01)
    "N02" -> stringResource(R.string.scenario_case_n02)
    "N03" -> stringResource(R.string.scenario_case_n03)
    "N04" -> stringResource(R.string.scenario_case_n04)
    "P01" -> stringResource(R.string.scenario_case_p01)
    "P02" -> stringResource(R.string.scenario_case_p02)
    "P03" -> stringResource(R.string.scenario_case_p03)
    "P04" -> stringResource(R.string.scenario_case_p04)
    "P05" -> stringResource(R.string.scenario_case_p05)
    "T01" -> stringResource(R.string.scenario_case_t01)
    "T02" -> stringResource(R.string.scenario_case_t02)
    "T03" -> stringResource(R.string.scenario_case_t03)
    "V01" -> stringResource(R.string.scenario_case_v01)
    "V02" -> stringResource(R.string.scenario_case_v02)
    "V03" -> stringResource(R.string.scenario_case_v03)
    "V04" -> stringResource(R.string.scenario_case_v04)
    "V05" -> stringResource(R.string.scenario_case_v05)
    else -> fallback
}

/**
 * One scenario failure, worded from its problem code. Tier, level,
 * changed-field and yes/no arguments are themselves translated; rule IDs
 * and numbers pass through as they are.
 */
@Composable
fun scenarioProblemLabel(problem: ScenarioProblem): String {
    val args = problem.args
    fun arg(index: Int): String = args.getOrElse(index) { "" }
    val yes = stringResource(R.string.scenario_yes)
    val no = stringResource(R.string.scenario_no)
    fun yesNo(index: Int): String = if (arg(index) == "true") yes else no
    val fields0 = changedFieldsLabel(arg(0))
    val fields1 = changedFieldsLabel(arg(1))
    return when (problem.code) {
        ScenarioProblem.Code.RULES ->
            stringResource(R.string.scenario_problem_rules, arg(0), arg(1))
        ScenarioProblem.Code.TIER ->
            stringResource(R.string.scenario_problem_tier, tierLabel(arg(0)), tierLabel(arg(1)))
        ScenarioProblem.Code.INTERVAL ->
            stringResource(R.string.scenario_problem_interval, arg(0), arg(1))
        ScenarioProblem.Code.RULESET ->
            stringResource(R.string.scenario_problem_ruleset, arg(0), arg(1))
        ScenarioProblem.Code.MISSING_EXPLANATION ->
            stringResource(R.string.scenario_problem_missing_explanation, arg(0))
        ScenarioProblem.Code.LEVEL -> stringResource(
            R.string.scenario_problem_level,
            arg(0),
            precautionLevelLabel(arg(1)),
            precautionLevelLabel(arg(2))
        )
        ScenarioProblem.Code.RULE_ARGS ->
            stringResource(R.string.scenario_problem_rule_args, arg(0), arg(1), arg(2))
        ScenarioProblem.Code.CHANGED_FIELDS ->
            stringResource(R.string.scenario_problem_changed_fields, fields0, fields1)
        ScenarioProblem.Code.INVALIDATED ->
            stringResource(R.string.scenario_problem_invalidated, arg(0), arg(1))
        ScenarioProblem.Code.NEWLY_REQUIRED ->
            stringResource(R.string.scenario_problem_newly_required, arg(0), arg(1))
        ScenarioProblem.Code.UNCHANGED ->
            stringResource(R.string.scenario_problem_unchanged, arg(0), arg(1))
        ScenarioProblem.Code.MATERIAL ->
            stringResource(R.string.scenario_problem_material, yesNo(0), yesNo(1))
        ScenarioProblem.Code.TIER_CHANGED ->
            stringResource(R.string.scenario_problem_tier_changed, yesNo(0), yesNo(1))
        ScenarioProblem.Code.INTERVAL_CHANGED ->
            stringResource(R.string.scenario_problem_interval_changed, yesNo(0), yesNo(1))
    }
}

/** A stored changed-field list ("venue, company, …"), each word translated. */
@Composable
private fun changedFieldsLabel(raw: String): String {
    val parts = raw.split(", ")
    val labelled = ArrayList<String>(parts.size)
    for (part in parts) labelled.add(changedFieldLabel(part))
    return labelled.joinToString(", ")
}
