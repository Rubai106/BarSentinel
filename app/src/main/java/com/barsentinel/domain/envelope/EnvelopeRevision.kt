package com.barsentinel.domain.envelope

import com.barsentinel.domain.compiler.CompileResult
import com.barsentinel.domain.compiler.CompilerInput

/**
 * One envelope version, as plain data (spec §7, §13). This is the
 * Room-free shape the revision logic works with: the ViewModel maps
 * between [EnvelopeVersionData] and EnvelopeEntity at the boundary, so
 * this file stays pure Kotlin with no Android or Room imports and its
 * tests run on plain kotlinc.
 *
 * String fields (status, type, venueCategory, tier, rulesetVersion)
 * carry the same values the entity stores: status is one of
 * DRAFT/PROPOSED/LIVE/..., type and venueCategory are enum names,
 * tier is a RiskTier name.
 */
data class EnvelopeVersionData(
    val id: String,
    val ownerId: String,
    val version: Int,
    val status: String,
    val type: String,
    val venueCategory: String,
    val areaLabel: String,
    val startEpochMillis: Long,
    val expectedEndEpochMillis: Long,
    val intervalMinutes: Int,
    val graceMinutes: Int,
    val tier: String,
    val rulesetVersion: String,
    val buddyId: String?,
    val secondContactId: String?,
    val createdAtEpochMillis: Long,
    /** Practice plans stay practice across revisions; never converted either way. */
    val isPractice: Boolean = false
)

/**
 * Builds the next version of an envelope from a revised compile.
 * Versions are never overwritten: the new version is [previous] with
 * version + 1, the compiled fields (type, venue, tier, interval,
 * ruleset) taken from the new compile, and grace, buddy and owner
 * carried over unchanged. Area, schedule and second contact default
 * to the previous version's and are overridden only when the revision
 * actually edited them.
 *
 * [status] is the caller's materiality decision, not always PROPOSED:
 * a DRAFT revision stays DRAFT, a non-material LIVE revision stays
 * LIVE (the buddy's accepted terms did not move), and only a material
 * revision of a PROPOSED/LIVE plan returns to PROPOSED for
 * re-acceptance. The new version is created now, so [now] becomes its
 * created-at time.
 */
fun nextVersion(
    previous: EnvelopeVersionData,
    input: CompilerInput,
    result: CompileResult,
    now: Long,
    status: String = "PROPOSED",
    areaLabel: String = previous.areaLabel,
    startEpochMillis: Long = previous.startEpochMillis,
    expectedEndEpochMillis: Long = previous.expectedEndEpochMillis,
    secondContactId: String? = previous.secondContactId
): EnvelopeVersionData = EnvelopeVersionData(
    id = previous.id,
    ownerId = previous.ownerId,
    version = previous.version + 1,
    status = status,
    type = input.engagementType.name,
    venueCategory = input.venueFamiliarity.name,
    areaLabel = areaLabel,
    startEpochMillis = startEpochMillis,
    expectedEndEpochMillis = expectedEndEpochMillis,
    intervalMinutes = result.intervalMinutes,
    graceMinutes = previous.graceMinutes,
    tier = result.tier.name,
    rulesetVersion = result.rulesetVersion,
    buddyId = previous.buddyId,
    secondContactId = secondContactId,
    createdAtEpochMillis = now,
    isPractice = previous.isPractice
)
