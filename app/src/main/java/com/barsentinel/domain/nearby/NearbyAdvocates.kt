package com.barsentinel.domain.nearby

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Nearby advocates (SHAREit-style discovery), pure Kotlin rules.
 *
 * Privacy shape, non-negotiable: a published listing NEVER carries
 * exact coordinates. The advocate's position is rounded to a coarse
 * grid cell of [CELL_DEGREES] (0.01°, about 1.1 km of latitude and
 * about 1.0 km of longitude at Dhaka's latitude) and only the integer
 * cell indices leave the phone. Searchers compute distance on their
 * own phone, from their own exact position (which is never uploaded
 * for a search) to the centre of the listing's cell, and see only a
 * distance band — never a precise distance or position.
 *
 * Listings are opt-in, self-declared (name and practice details come
 * from the advocate's own profile, checked by no one), hidden once
 * stale ([STALE_AFTER_MILLIS]), and shown only within
 * [MAX_DISTANCE_KM]. There are no seeded or sample listings, ever:
 * an empty result is shown as empty.
 */
object NearbyAdvocates {

    /** Grid cell size in degrees: ~1.1 km. Coarse on purpose. */
    const val CELL_DEGREES = 0.01

    /** A listing not refreshed within a day stops being shown. */
    const val STALE_AFTER_MILLIS = 24L * 60L * 60L * 1000L

    /** "Nearby" means within this radius; farther listings are hidden. */
    const val MAX_DISTANCE_KM = 10.0

    /**
     * Field caps, exactly the Firestore rules' caps for
     * `discoverable/{uid}`. A payload that respects these can only be
     * refused for the rules themselves, never for its shape — so the
     * screen can tell the two apart instead of blaming unpublished
     * rules for a too-long name.
     */
    const val NAME_MAX_LENGTH = 80
    const val CHAMBER_MAX_LENGTH = 120
    const val PRACTICE_MAX_LENGTH = 200
    const val PHONE_MAX_LENGTH = 20

    /** Clock skew tolerated on a listing's updatedAt before it is future-dated. */
    const val FUTURE_SKEW_MILLIS = 10L * 60L * 1000L

    const val FIELD_NAME = "name"
    const val FIELD_PRACTICE_AREAS = "practiceAreas"
    const val FIELD_CHAMBER_AREA = "chamberArea"
    const val FIELD_CELL_LAT = "cellLat"
    const val FIELD_CELL_LNG = "cellLng"
    const val FIELD_PHONE = "phone"
    const val FIELD_UPDATED_AT = "updatedAt"

    /** Every field a listing document may contain. Nothing else. */
    val LISTING_FIELDS = setOf(
        FIELD_NAME,
        FIELD_PRACTICE_AREAS,
        FIELD_CHAMBER_AREA,
        FIELD_CELL_LAT,
        FIELD_CELL_LNG,
        FIELD_PHONE,
        FIELD_UPDATED_AT
    )

    /** A coarse grid cell. Indices only — this is all that is published. */
    data class CoarseCell(val latIndex: Long, val lngIndex: Long) {
        /** Centre of the cell, for local distance maths only. */
        val centerLatitude: Double get() = (latIndex + 0.5) * CELL_DEGREES
        val centerLongitude: Double get() = (lngIndex + 0.5) * CELL_DEGREES
    }

    /** Rounds an exact position down to its coarse cell. */
    fun coarseCell(latitude: Double, longitude: Double): CoarseCell = CoarseCell(
        latIndex = floor(latitude / CELL_DEGREES).toLong(),
        lngIndex = floor(longitude / CELL_DEGREES).toLong()
    )

    /** One published listing, as read back from Firestore. */
    data class Listing(
        val uid: String,
        val name: String,
        val practiceAreas: String,
        val chamberArea: String,
        val cell: CoarseCell,
        /** Present only when the advocate chose to show their number. */
        val phone: String?,
        val updatedAtEpochMillis: Long
    )

    /** How far away a listing is shown as being. Bands, never metres. */
    enum class DistanceBand {
        WITHIN_2_KM,
        KM_2_TO_5,
        KM_5_TO_10
    }

    /** A listing plus its locally computed distance, ready to show. */
    data class NearbyResult(
        val listing: Listing,
        val distanceKm: Double,
        val band: DistanceBand
    )

    fun bandFor(distanceKm: Double): DistanceBand? = when {
        distanceKm < 2.0 -> DistanceBand.WITHIN_2_KM
        distanceKm < 5.0 -> DistanceBand.KM_2_TO_5
        distanceKm <= MAX_DISTANCE_KM -> DistanceBand.KM_5_TO_10
        else -> null
    }

    /** Great-circle distance in kilometres. */
    fun distanceKm(
        fromLatitude: Double,
        fromLongitude: Double,
        toLatitude: Double,
        toLongitude: Double
    ): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(toLatitude - fromLatitude)
        val dLng = Math.toRadians(toLongitude - fromLongitude)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(fromLatitude)) *
            cos(Math.toRadians(toLatitude)) *
            sin(dLng / 2).pow(2)
        return 2 * earthRadiusKm * asin(sqrt(a).coerceIn(0.0, 1.0))
    }

    /**
     * The Firestore document for a listing. The phone field is present
     * only when [phone] is given — turning "show my number" off
     * rewrites the document without it. No exact-coordinate field
     * exists in this payload, by construction.
     */
    fun listingPayload(
        name: String,
        practiceAreas: String,
        chamberArea: String,
        cell: CoarseCell,
        phone: String?,
        updatedAtEpochMillis: Long
    ): Map<String, Any> {
        // Truncated to the rules caps as a backstop: the screen blocks
        // publishing with a message naming the too-long field, so this
        // only ever bites a caller that skipped that check — and even
        // then the write cannot fail validation and be misreported as
        // unpublished rules.
        val payload = mutableMapOf<String, Any>(
            FIELD_NAME to name.trim().take(NAME_MAX_LENGTH),
            FIELD_PRACTICE_AREAS to practiceAreas.trim().take(PRACTICE_MAX_LENGTH),
            FIELD_CHAMBER_AREA to chamberArea.trim().take(CHAMBER_MAX_LENGTH),
            FIELD_CELL_LAT to cell.latIndex,
            FIELD_CELL_LNG to cell.lngIndex,
            FIELD_UPDATED_AT to updatedAtEpochMillis
        )
        val trimmedPhone = phone?.trim().orEmpty()
        if (trimmedPhone.isNotEmpty()) {
            payload[FIELD_PHONE] = trimmedPhone.take(PHONE_MAX_LENGTH)
        }
        return payload
    }

    /**
     * Which field of a would-be listing breaks the rules caps, or null
     * when the listing is publishable. The screen names this field so
     * the advocate can shorten it in Profile.
     */
    fun tooLongField(name: String, practiceAreas: String, chamberArea: String): String? = when {
        name.trim().length > NAME_MAX_LENGTH -> FIELD_NAME
        chamberArea.trim().length > CHAMBER_MAX_LENGTH -> FIELD_CHAMBER_AREA
        practiceAreas.trim().length > PRACTICE_MAX_LENGTH -> FIELD_PRACTICE_AREAS
        else -> null
    }

    /**
     * Whether a payload already respects every rules constraint this
     * client can check. When it does and Firestore still answers
     * PERMISSION_DENIED, the rules are the problem; when it does not,
     * the payload is.
     */
    /**
     * True when a payload's updatedAt is future-dated beyond the
     * rules' 5-minute skew allowance against [nowEpochMillis]. The
     * rules compare against server time, so a phone clock ahead of
     * the server is refused PERMISSION_DENIED — that refusal is a
     * clock problem, never "rules not published", and is named so.
     */
    fun isFutureDated(
        payload: Map<String, Any>,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val updatedAt = integralValue(payload[FIELD_UPDATED_AT]) ?: return false
        return updatedAt > nowEpochMillis + RULES_FUTURE_SKEW_MILLIS
    }

    /** The rules' future-dating allowance for a listing's updatedAt. */
    const val RULES_FUTURE_SKEW_MILLIS = 5L * 60L * 1000L

    fun payloadRespectsCaps(
        payload: Map<String, Any>,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!LISTING_FIELDS.containsAll(payload.keys)) return false
        val name = payload[FIELD_NAME] as? String ?: return false
        if (name.isEmpty() || name.length > NAME_MAX_LENGTH) return false
        val practice = payload[FIELD_PRACTICE_AREAS]
        if (practice != null && (practice !is String || practice.length > PRACTICE_MAX_LENGTH)) {
            return false
        }
        val chamber = payload[FIELD_CHAMBER_AREA]
        if (chamber != null && (chamber !is String || chamber.length > CHAMBER_MAX_LENGTH)) {
            return false
        }
        val phone = payload[FIELD_PHONE]
        if (phone != null && (phone !is String || phone.length > PHONE_MAX_LENGTH)) return false
        val cellLat = integralValue(payload[FIELD_CELL_LAT]) ?: return false
        val cellLng = integralValue(payload[FIELD_CELL_LNG]) ?: return false
        if (cellLat !in -9_000L..9_000L || cellLng !in -18_000L..18_000L) return false
        val updatedAt = integralValue(payload[FIELD_UPDATED_AT]) ?: return false
        return updatedAt > 0L &&
            updatedAt <= nowEpochMillis + RULES_FUTURE_SKEW_MILLIS
    }

    /**
     * A phone number reduced to what may go into a tel:/smsto: URI —
     * an optional leading + and digits, nothing else — or null when
     * the stored value is not phone-like. Listing data is written by
     * other clients, so nothing from it reaches a URI unsanitised.
     */
    fun dialablePhone(phone: String): String? {
        val trimmed = phone.trim()
        if (trimmed.isEmpty() || trimmed.length > PHONE_MAX_LENGTH) return null
        if (!trimmed.all { it.isDigit() || it in "+-() " }) return null
        if (trimmed.count { it == '+' } > 1 ||
            ('+' in trimmed && !trimmed.startsWith("+"))
        ) {
            return null
        }
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length !in 7..15) return null
        return if (trimmed.startsWith("+")) "+$digits" else digits
    }

    /** The exact integer a Firestore number holds, or null if it has a fraction. */
    private fun integralValue(value: Any?): Long? = when (value) {
        is Long -> value
        is Int -> value.toLong()
        is Short -> value.toLong()
        is Byte -> value.toLong()
        is Double ->
            if (value.isFinite() && value == Math.floor(value) &&
                value >= Long.MIN_VALUE.toDouble() && value < 9223372036854775808.0
            ) {
                value.toLong()
            } else {
                null
            }
        is Float -> integralValue(value.toDouble())
        else -> null
    }

    /**
     * Parses one listing document. Anything malformed — missing name,
     * non-integer cell, implausible cell, unknown fields — is rejected
     * (null) rather than shown: a listing the app cannot vouch for the
     * shape of never reaches the screen.
     */
    fun parseListing(
        uid: String,
        data: Map<String, Any?>,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Listing? {
        if (uid.isBlank()) return null
        if (!LISTING_FIELDS.containsAll(data.keys)) return null
        val name = (data[FIELD_NAME] as? String)?.trim().orEmpty()
        if (name.isEmpty() || name.length > NAME_MAX_LENGTH) return null
        // Non-integer cells are rejected, never truncated into a
        // neighbouring cell the advocate did not publish.
        val cellLat = integralValue(data[FIELD_CELL_LAT]) ?: return null
        val cellLng = integralValue(data[FIELD_CELL_LNG]) ?: return null
        // Cell indices must land on Earth: latitude -90..90, longitude
        // -180..180 at 0.01° per cell.
        if (cellLat !in -9_000L..9_000L || cellLng !in -18_000L..18_000L) return null
        val updatedAt = integralValue(data[FIELD_UPDATED_AT]) ?: return null
        if (updatedAt <= 0L) return null
        // A future-dated listing would stay "fresh" for as long as its
        // author chose; only ordinary clock skew is tolerated.
        if (updatedAt > nowEpochMillis + FUTURE_SKEW_MILLIS) return null
        val practiceRaw = data[FIELD_PRACTICE_AREAS]
        if (practiceRaw != null && practiceRaw !is String) return null
        val practiceAreas = (practiceRaw as? String)?.trim().orEmpty()
        if (practiceAreas.length > PRACTICE_MAX_LENGTH) return null
        val chamberRaw = data[FIELD_CHAMBER_AREA]
        if (chamberRaw != null && chamberRaw !is String) return null
        val chamberArea = (chamberRaw as? String)?.trim().orEmpty()
        if (chamberArea.length > CHAMBER_MAX_LENGTH) return null
        val phoneRaw = data[FIELD_PHONE]
        if (phoneRaw != null && phoneRaw !is String) return null
        val phone = (phoneRaw as? String)?.trim()?.takeIf { it.isNotEmpty() }
        // A shared number must be phone-like before it is shown or
        // dialled; anything else drops the whole listing.
        if (phone != null && dialablePhone(phone) == null) return null
        return Listing(
            uid = uid,
            name = name,
            practiceAreas = practiceAreas,
            chamberArea = chamberArea,
            cell = CoarseCell(cellLat, cellLng),
            phone = phone,
            updatedAtEpochMillis = updatedAt
        )
    }

    /**
     * The nearby list for one search: other advocates only, fresh
     * listings only, within [MAX_DISTANCE_KM], closest first (name
     * breaks ties so the order is stable).
     */
    fun nearbyResults(
        listings: List<Listing>,
        ownUid: String,
        ownLatitude: Double,
        ownLongitude: Double,
        nowEpochMillis: Long
    ): List<NearbyResult> = listings
        .filter { listing -> listing.uid != ownUid }
        .filter { listing ->
            val age = nowEpochMillis - listing.updatedAtEpochMillis
            age in -FUTURE_SKEW_MILLIS..STALE_AFTER_MILLIS
        }
        .mapNotNull { listing ->
            val distance = distanceKm(
                ownLatitude,
                ownLongitude,
                listing.cell.centerLatitude,
                listing.cell.centerLongitude
            )
            val band = bandFor(distance) ?: return@mapNotNull null
            NearbyResult(listing, distance, band)
        }
        .sortedWith(compareBy<NearbyResult> { it.distanceKm }.thenBy { it.listing.name.lowercase() })
}
