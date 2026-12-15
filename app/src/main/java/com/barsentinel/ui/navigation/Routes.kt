package com.barsentinel.ui.navigation

/**
 * Destinations after the SOS-first redesign: four bottom-bar tabs
 * (Home, Circle, Records, You), the SOS and Watch-me screens reached
 * in one tap from Home, and the detail screens reached from the tabs.
 * The old Plans/Buddy/Vault tabs and the compile wizard are gone from
 * navigation; their content lives under Circle (buddy + contacts) and
 * Records (vault, SOS history, incidents, saved places).
 */
object Routes {
    const val HOME = "home"
    const val CIRCLE = "circle"
    const val RECORDS = "records"
    /** Optional expand arg: "you?expand=contacts" opens trusted contacts. */
    const val YOU = "you?expand={expand}"
    /** Watch-me check-in timer: start a timer, or see the running one. */
    const val WATCH = "watch"
    /** SOS takes an optional envelope id: "sos" alone still matches (nullable arg). */
    const val SOS = "sos?envelopeId={envelopeId}"
    /** Evidence vault, reached from Records (no longer a tab). */
    const val RECORDS_VAULT = "records/vault"
    const val ENVELOPE_DETAIL = "envelope/{envelopeId}"
    const val TIMELINE = "timeline/{envelopeId}"
    const val PRIVACY_CENTRE = "privacy"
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

    fun you(expand: String? = null) =
        if (expand.isNullOrBlank()) "you" else "you?expand=$expand"
    fun sos(envelopeId: String? = null) =
        if (envelopeId.isNullOrBlank()) "sos" else "sos?envelopeId=$envelopeId"
    fun envelopeDetail(envelopeId: String) = "envelope/$envelopeId"
    fun timeline(envelopeId: String) = "timeline/$envelopeId"
    fun incidentForm(envelopeId: String) = "incident/form/$envelopeId"
    fun incidentDetail(envelopeId: String) = "incident/$envelopeId"
    fun evidenceDetail(evidenceId: String) = "vault/evidence/$evidenceId"
    fun venueDetail(venueId: String) = "venue/$venueId"
    fun venueForm(venueId: String) = "venue/form/$venueId"

    /** Destinations that show the bottom navigation bar. */
    val bottomNavRoutes = setOf(HOME, CIRCLE, RECORDS, YOU)

    /** Tabs that also pin the full-width SOS bar above the bottom bar. */
    val pinnedSosRoutes = setOf(CIRCLE, RECORDS, YOU)
}
