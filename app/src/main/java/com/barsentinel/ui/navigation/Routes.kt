package com.barsentinel.ui.navigation

/**
 * All 14 destinations from spec §11, plus Settings. Route strings are stable:
 * deep links and the demo script (docs/demo-script.md) refer to them.
 */
object Routes {
    const val HOME = "home"
    const val ENVELOPES = "envelopes"
    const val VAULT = "vault"
    const val MORE = "more"
    const val COMPILE = "compile"
    const val ENVELOPE_DETAIL = "envelope/{envelopeId}"
    const val INVALIDATION_DIFF = "invalidation/{envelopeId}"
    const val BUDDY_INCOMING = "buddy/incoming"
    const val BUDDY_WATCHING = "buddy/watching"
    /** SOS takes an optional envelope id: "sos" alone still matches (nullable arg). */
    const val SOS = "sos?envelopeId={envelopeId}"
    const val TIMELINE = "timeline/{envelopeId}"
    const val SCENARIO_TESTER = "scenarios"
    const val PRIVACY_CENTRE = "privacy"
    const val SETTINGS = "settings"
    const val INCIDENTS = "incidents"
    const val INCIDENT_FORM = "incident/form/{envelopeId}"
    const val INCIDENT_DETAIL = "incident/{envelopeId}"
    const val EVIDENCE_DETAIL = "vault/evidence/{evidenceId}"
    const val PROFILE = "profile"
    const val SOS_HISTORY = "sos_history"
    const val QR_CARD = "profile/qr"
    const val QR_SCAN = "profile/qr/scan"
    const val DIRECTORY = "directory"
    const val NEARBY = "nearby"
    const val VENUES = "venues"
    const val VENUE_DETAIL = "venue/{venueId}"
    const val VENUE_FORM = "venue/form/{venueId}"

    fun sos(envelopeId: String? = null) =
        if (envelopeId.isNullOrBlank()) "sos" else "sos?envelopeId=$envelopeId"
    fun envelopeDetail(envelopeId: String) = "envelope/$envelopeId"
    fun invalidationDiff(envelopeId: String) = "invalidation/$envelopeId"
    fun timeline(envelopeId: String) = "timeline/$envelopeId"
    fun incidentForm(envelopeId: String) = "incident/form/$envelopeId"
    fun incidentDetail(envelopeId: String) = "incident/$envelopeId"
    fun evidenceDetail(evidenceId: String) = "vault/evidence/$evidenceId"
    fun venueDetail(venueId: String) = "venue/$venueId"
    fun venueForm(venueId: String) = "venue/form/$venueId"

    /** Destinations that show the bottom navigation bar. */
    val bottomNavRoutes = setOf(HOME, ENVELOPES, VAULT, MORE)
}
