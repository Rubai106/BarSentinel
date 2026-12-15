package com.barsentinel.domain.nearby

import com.barsentinel.domain.nearby.NearbyAdvocates.CoarseCell
import com.barsentinel.domain.nearby.NearbyAdvocates.DistanceBand
import com.barsentinel.domain.nearby.NearbyAdvocates.Listing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Nearby advocates tests. Pure Kotlin, no Android. The privacy shape
 * is pinned here: only coarse cell indices are published, distances
 * are bands, stale/self/far listings never show.
 */
class NearbyAdvocatesTest {

    // Dhaka, roughly Gulshan.
    private val dhakaLat = 23.7925
    private val dhakaLng = 90.4078
    private val now = 1_767_000_000_000L

    private fun listing(
        uid: String,
        lat: Double,
        lng: Double,
        updatedAt: Long = now,
        name: String = "Advocate $uid",
        phone: String? = null
    ): Listing = Listing(
        uid = uid,
        name = name,
        practiceAreas = "Civil",
        chamberArea = "Dhaka Judge Court",
        cell = NearbyAdvocates.coarseCell(lat, lng),
        phone = phone,
        updatedAtEpochMillis = updatedAt
    )

    // ---- Coarse grid ----

    @Test
    fun exactPositionRoundsToKilometreCell() {
        val cell = NearbyAdvocates.coarseCell(dhakaLat, dhakaLng)
        // The published centre is never the exact position, and is
        // within about a kilometre of it.
        val offsetKm = NearbyAdvocates.distanceKm(
            dhakaLat, dhakaLng, cell.centerLatitude, cell.centerLongitude
        )
        assertTrue(offsetKm < 1.0)
        assertFalse(cell.centerLatitude == dhakaLat && cell.centerLongitude == dhakaLng)
    }

    @Test
    fun nearbyPositionsShareACell() {
        // ~200 m apart: same coarse cell, so the listing cannot tell
        // the two positions apart.
        val a = NearbyAdvocates.coarseCell(23.7910, 90.4010)
        val b = NearbyAdvocates.coarseCell(23.7925, 90.4025)
        assertEquals(a, b)
    }

    @Test
    fun cellIndicesAreIntegersOnly() {
        val cell = NearbyAdvocates.coarseCell(dhakaLat, dhakaLng)
        assertEquals(2379L, cell.latIndex)
        assertEquals(9040L, cell.lngIndex)
    }

    // ---- Payload ----

    @Test
    fun payloadCarriesNoExactCoordinates() {
        val payload = NearbyAdvocates.listingPayload(
            name = "A. Rahman",
            practiceAreas = "Criminal",
            chamberArea = "CMM Court",
            cell = NearbyAdvocates.coarseCell(dhakaLat, dhakaLng),
            phone = null,
            updatedAtEpochMillis = now
        )
        assertTrue(NearbyAdvocates.LISTING_FIELDS.containsAll(payload.keys))
        assertFalse(payload.containsKey("lat"))
        assertFalse(payload.containsKey("lng"))
        assertFalse(payload.containsKey("latitude"))
        assertFalse(payload.containsKey("longitude"))
        // Phone omitted entirely when not shared.
        assertFalse(payload.containsKey(NearbyAdvocates.FIELD_PHONE))
    }

    @Test
    fun payloadIncludesPhoneOnlyWhenShared() {
        val payload = NearbyAdvocates.listingPayload(
            name = "A. Rahman",
            practiceAreas = "",
            chamberArea = "",
            cell = CoarseCell(2379, 9040),
            phone = " 01712345678 ",
            updatedAtEpochMillis = now
        )
        assertEquals("01712345678", payload[NearbyAdvocates.FIELD_PHONE])
    }

    // ---- Parsing ----

    @Test
    fun parseRoundTripsPayload() {
        val payload = NearbyAdvocates.listingPayload(
            name = "A. Rahman",
            practiceAreas = "Criminal, Civil",
            chamberArea = "CMM Court",
            cell = CoarseCell(2379, 9040),
            phone = "01712345678",
            updatedAtEpochMillis = now
        )
        val parsed = NearbyAdvocates.parseListing("uid-1", payload)
        assertEquals("A. Rahman", parsed?.name)
        assertEquals(CoarseCell(2379, 9040), parsed?.cell)
        assertEquals("01712345678", parsed?.phone)
    }

    @Test
    fun parseRejectsExactCoordinateFields() {
        val data = mapOf<String, Any?>(
            "name" to "A. Rahman",
            "cellLat" to 2379L,
            "cellLng" to 9040L,
            "lat" to dhakaLat,
            "updatedAt" to now
        )
        assertNull(NearbyAdvocates.parseListing("uid-1", data))
    }

    @Test
    fun parseRejectsMalformedListings() {
        val base = mapOf<String, Any?>(
            "name" to "A. Rahman",
            "cellLat" to 2379L,
            "cellLng" to 9040L,
            "updatedAt" to now
        )
        assertNull(NearbyAdvocates.parseListing("", base))
        assertNull(NearbyAdvocates.parseListing("uid", base + ("name" to "  ")))
        assertNull(NearbyAdvocates.parseListing("uid", base - "cellLat"))
        assertNull(NearbyAdvocates.parseListing("uid", base + ("cellLat" to 99_999L)))
        assertNull(NearbyAdvocates.parseListing("uid", base + ("updatedAt" to 0L)))
    }

    // ---- Bands ----

    @Test
    fun distanceBandsAtBoundaries() {
        assertEquals(DistanceBand.WITHIN_2_KM, NearbyAdvocates.bandFor(0.0))
        assertEquals(DistanceBand.WITHIN_2_KM, NearbyAdvocates.bandFor(1.99))
        assertEquals(DistanceBand.KM_2_TO_5, NearbyAdvocates.bandFor(2.0))
        assertEquals(DistanceBand.KM_2_TO_5, NearbyAdvocates.bandFor(4.99))
        assertEquals(DistanceBand.KM_5_TO_10, NearbyAdvocates.bandFor(5.0))
        assertEquals(DistanceBand.KM_5_TO_10, NearbyAdvocates.bandFor(10.0))
        assertNull(NearbyAdvocates.bandFor(10.01))
    }

    // ---- Search filtering ----

    @Test
    fun selfIsExcluded() {
        val results = NearbyAdvocates.nearbyResults(
            listings = listOf(listing("me", dhakaLat, dhakaLng)),
            ownUid = "me",
            ownLatitude = dhakaLat,
            ownLongitude = dhakaLng,
            nowEpochMillis = now
        )
        assertTrue(results.isEmpty())
    }

    @Test
    fun staleListingsAreHidden() {
        val stale = listing(
            "stale", dhakaLat, dhakaLng,
            updatedAt = now - NearbyAdvocates.STALE_AFTER_MILLIS - 1
        )
        val fresh = listing(
            "fresh", dhakaLat, dhakaLng,
            updatedAt = now - NearbyAdvocates.STALE_AFTER_MILLIS
        )
        val results = NearbyAdvocates.nearbyResults(
            listOf(stale, fresh), "me", dhakaLat, dhakaLng, now
        )
        assertEquals(listOf("fresh"), results.map { it.listing.uid })
    }

    @Test
    fun farListingsAreHidden() {
        // Chattogram is ~215 km from Dhaka: not nearby.
        val far = listing("far", 22.3569, 91.7832)
        val results = NearbyAdvocates.nearbyResults(
            listOf(far), "me", dhakaLat, dhakaLng, now
        )
        assertTrue(results.isEmpty())
    }

    @Test
    fun resultsAreClosestFirstWithBands() {
        val sameArea = listing("same", dhakaLat, dhakaLng)
        // ~3 km north.
        val threeKm = listing("three", dhakaLat + 0.027, dhakaLng)
        // ~7 km north.
        val sevenKm = listing("seven", dhakaLat + 0.063, dhakaLng)
        val results = NearbyAdvocates.nearbyResults(
            listOf(sevenKm, threeKm, sameArea), "me", dhakaLat, dhakaLng, now
        )
        assertEquals(listOf("same", "three", "seven"), results.map { it.listing.uid })
        assertEquals(DistanceBand.WITHIN_2_KM, results[0].band)
        assertEquals(DistanceBand.KM_2_TO_5, results[1].band)
        assertEquals(DistanceBand.KM_5_TO_10, results[2].band)
    }

    @Test
    fun futureDatedPayloadBreaksCapsAndIsNamed() {
        val payload = NearbyAdvocates.listingPayload(
            name = "A. Rahman", practiceAreas = "", chamberArea = "",
            cell = CoarseCell(2379, 9040), phone = null,
            updatedAtEpochMillis = now + 60L * 60L * 1000L
        )
        assertTrue(NearbyAdvocates.isFutureDated(payload, now))
        assertFalse(NearbyAdvocates.payloadRespectsCaps(payload, now))
        // Inside the rules' 5-minute skew it is publishable.
        val skewed = NearbyAdvocates.listingPayload(
            name = "A. Rahman", practiceAreas = "", chamberArea = "",
            cell = CoarseCell(2379, 9040), phone = null,
            updatedAtEpochMillis = now + 4L * 60L * 1000L
        )
        assertFalse(NearbyAdvocates.isFutureDated(skewed, now))
        assertTrue(NearbyAdvocates.payloadRespectsCaps(skewed, now))
    }

    @Test
    fun emptyInputStaysEmpty() {
        // No fake lawyers: nothing published, nothing shown.
        val results = NearbyAdvocates.nearbyResults(
            emptyList(), "me", dhakaLat, dhakaLng, now
        )
        assertTrue(results.isEmpty())
    }
}
