package com.barsentinel.ui.navigation

/**
 * All 24 destinations: the five bottom-bar tabs (Home, Plans, Buddy,
 * Vault, You) and the screens reached from them. Route strings are
 * stable: deep links and the demo script (docs/demo-script.md)
 * refer to them.
 */
object Routes {
    const val HOME = "home"
    /** Labelled "Plans" in the bottom bar; route name kept stable. */
    const val ENVELOPES = "envelopes"
    const val BUDDY = "buddy"
    const val VAULT = "vault"
    /** Optional expand arg: "you?expand=contacts" opens trusted contacts. */
    const val YOU = "you?expand={expand}"
    /** Optional practice arg: "compile?practice=true" starts a practice run. */
    const val COMPILE = "compile?practice={practice}"
    const val ENVELOPE_DETAIL = "envelope/{envelopeId}"
    const val INVALIDATION_DIFF = "invalidation/{envelopeId}"
    /** SOS takes an optional envelope id: "sos" alone still matches (nullable arg). */
    const val SOS = "sos?envelopeId={envelopeId}"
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

    fun compile(practice: Boolean = false) =
        if (practice) "compile?practice=true" else "compile"
    fun you(expand: String? = null) =
        if (expand.isNullOrBlank()) "you" else "you?expand=$expand"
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
    val bottomNavRoutes = setOf(HOME, ENVELOPES, BUDDY, VAULT, YOU)
}
