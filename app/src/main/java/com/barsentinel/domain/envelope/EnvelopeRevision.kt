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
    val createdAtEpochMillis: Long
)

/**
 * Builds the next version of an envelope from a revised compile.
 * Versions are never overwritten: the new version is [previous] with
 * version + 1 and status PROPOSED, the compiled fields (type, venue,
 * tier, interval, ruleset) taken from the new compile, and the
 * schedule, area, grace, buddy, second contact and owner carried over
 * unchanged. The new version is created now, so [now] becomes its
 * created-at time. A revised plan always needs re-acceptance: the
 * buddy accepted the previous version, not this one — that is recorded
 * as pending only (there is no server yet, so no buddy is notified).
 */
fun nextVersion(
    previous: EnvelopeVersionData,
    input: CompilerInput,
    result: CompileResult,
    now: Long
): EnvelopeVersionData = EnvelopeVersionData(
    id = previous.id,
    ownerId = previous.ownerId,
    version = previous.version + 1,
    status = "PROPOSED",
    type = input.engagementType.name,
    venueCategory = input.venueFamiliarity.name,
    areaLabel = previous.areaLabel,
    startEpochMillis = previous.startEpochMillis,
    expectedEndEpochMillis = previous.expectedEndEpochMillis,
    intervalMinutes = result.intervalMinutes,
    graceMinutes = previous.graceMinutes,
    tier = result.tier.name,
    rulesetVersion = result.rulesetVersion,
    buddyId = previous.buddyId,
    secondContactId = previous.secondContactId,
    createdAtEpochMillis = now
)
