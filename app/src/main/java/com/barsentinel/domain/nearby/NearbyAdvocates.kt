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
    const val MAX_DISTANCE_KM = 20.0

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
        WITHIN_1_KM,
        KM_1_TO_5,
        KM_5_TO_20
    }

    /** A listing plus its locally computed distance, ready to show. */
    data class NearbyResult(
        val listing: Listing,
        val distanceKm: Double,
        val band: DistanceBand
    )

    fun bandFor(distanceKm: Double): DistanceBand? = when {
        distanceKm < 1.0 -> DistanceBand.WITHIN_1_KM
        distanceKm < 5.0 -> DistanceBand.KM_1_TO_5
        distanceKm <= MAX_DISTANCE_KM -> DistanceBand.KM_5_TO_20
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
        val payload = mutableMapOf<String, Any>(
            FIELD_NAME to name.trim(),
            FIELD_PRACTICE_AREAS to practiceAreas.trim(),
            FIELD_CHAMBER_AREA to chamberArea.trim(),
            FIELD_CELL_LAT to cell.latIndex,
            FIELD_CELL_LNG to cell.lngIndex,
            FIELD_UPDATED_AT to updatedAtEpochMillis
        )
        val trimmedPhone = phone?.trim().orEmpty()
        if (trimmedPhone.isNotEmpty()) {
            payload[FIELD_PHONE] = trimmedPhone
        }
        return payload
    }

    /**
     * Parses one listing document. Anything malformed — missing name,
     * non-integer cell, implausible cell, unknown fields — is rejected
     * (null) rather than shown: a listing the app cannot vouch for the
     * shape of never reaches the screen.
     */
    fun parseListing(uid: String, data: Map<String, Any?>): Listing? {
        if (uid.isBlank()) return null
        if (!LISTING_FIELDS.containsAll(data.keys)) return null
        val name = (data[FIELD_NAME] as? String)?.trim().orEmpty()
        if (name.isEmpty()) return null
        val cellLat = (data[FIELD_CELL_LAT] as? Number)?.toLong() ?: return null
        val cellLng = (data[FIELD_CELL_LNG] as? Number)?.toLong() ?: return null
        // Cell indices must land on Earth: latitude -90..90, longitude
        // -180..180 at 0.01° per cell.
        if (cellLat !in -9_000L..9_000L || cellLng !in -18_000L..18_000L) return null
        val updatedAt = (data[FIELD_UPDATED_AT] as? Number)?.toLong() ?: return null
        if (updatedAt <= 0L) return null
        val phone = (data[FIELD_PHONE] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        return Listing(
            uid = uid,
            name = name,
            practiceAreas = (data[FIELD_PRACTICE_AREAS] as? String)?.trim().orEmpty(),
            chamberArea = (data[FIELD_CHAMBER_AREA] as? String)?.trim().orEmpty(),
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
        .filter { listing -> nowEpochMillis - listing.updatedAtEpochMillis <= STALE_AFTER_MILLIS }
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
