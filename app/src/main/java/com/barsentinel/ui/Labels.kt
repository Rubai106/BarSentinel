package com.barsentinel.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.barsentinel.R
import com.barsentinel.data.local.EnvelopeEntity
import com.barsentinel.data.local.EvidenceItemEntity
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

/** Vault item type ("PHOTO" / "NOTE") -> the type label. */
@Composable
fun evidenceTypeLabel(type: String): String = when (type) {
    "PHOTO" -> stringResource(R.string.vault_photo)
    "NOTE" -> stringResource(R.string.vault_note)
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
