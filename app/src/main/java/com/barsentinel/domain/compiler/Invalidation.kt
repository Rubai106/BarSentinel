package com.barsentinel.domain.compiler

/**
 * Context-change invalidation (spec §7). Editing venue, time, company
 * or connectivity re-runs the compiler against the stored original inputs.
 * The diff names the changed field for every affected precaution. A material
 * change returns the envelope to PROPOSE and requires re-confirmation and
 * re-acceptance of the new version. All versions are retained; nothing is
 * overwritten.
 *
 * Material means the accepted plan's terms actually moved: the risk tier
 * changed, the check-in interval changed, or a Required precaution was
 * added or removed. Precaution levels are fixed per rule id by the
 * compiler, so a level cannot change without the rule itself being added
 * or removed — the diff therefore does not need a separate level-change
 * check.
 *
 * The buddy is not edited in the revise flow — the stored buddy carries
 * over to the new version — so no screen triggers the [diff]
 * buddyChanged path (R-12) here; switching buddy on the plan screen
 * applies R-12 there instead (old acceptance void).
 *
 * Area and schedule are part of the accepted terms too (the buddy
 * agreed to watch that area until that end time), so an area or
 * schedule edit is material even when no compiler answer moved: the
 * revised plan needs re-acceptance and a fresh proposal carrying the
 * new area/end, because the old proposal document cannot be edited.
 */
object Invalidation {

    data class Diff(
        /** Field names that changed, in assessment order. */
        val changedFields: List<String>,
        /** Precautions from the original compile that no longer apply. */
        val invalidated: List<Precaution>,
        /** Precautions the new inputs require that the original did not. */
        val newlyRequired: List<Precaution>,
        /** Precautions present in both compiles. */
        val unchanged: List<Precaution>,
        /** True when the compiled risk tier differs. */
        val tierChanged: Boolean,
        /** True when the compiled check-in interval differs. */
        val intervalChanged: Boolean,
        /** True when a Required precaution is affected, the tier or the interval moved, or the buddy changed. */
        val isMaterial: Boolean,
        /** True when the envelope must return to PROPOSE for re-acceptance. */
        val reacceptanceRequired: Boolean
    )

    fun diff(
        original: CompilerInput,
        changed: CompilerInput,
        originalResult: CompileResult,
        buddyChanged: Boolean,
        baseIntervalMinutes: Int = EngagementCompiler.DEFAULT_INTERVAL_MINUTES,
        areaChanged: Boolean = false,
        scheduleChanged: Boolean = false
    ): Diff {
        val changedFields = mutableListOf<String>()
        if (original.engagementType != changed.engagementType) changedFields += "engagement type"
        if (original.venueFamiliarity != changed.venueFamiliarity) changedFields += "venue"
        if (original.finishesAfterDark != changed.finishesAfterDark) changedFields += "time"
        if (original.durationMinutes != changed.durationMinutes) changedFields += "duration"
        if (original.company != changed.company) changedFields += "company"
        if (original.counterparty != changed.counterparty) changedFields += "counterparty"
        if (original.travel != changed.travel) changedFields += "travel"
        if (original.connectivity != changed.connectivity) changedFields += "connectivity"
        if (buddyChanged) changedFields += "buddy"
        if (areaChanged) changedFields += "area"
        if (scheduleChanged) changedFields += "schedule"

        val newResult = EngagementCompiler.compile(changed, baseIntervalMinutes)
        val originalByRule = originalResult.precautions.associateBy { it.ruleId }
        val newByRule = newResult.precautions.associateBy { it.ruleId }

        val invalidated = originalResult.precautions.filter { it.ruleId !in newByRule }
        val newlyRequired = newResult.precautions.filter { it.ruleId !in originalByRule }.toMutableList()
        val unchanged = originalResult.precautions.filter { it.ruleId in newByRule }

        // R-11: company changed to alone after compilation → void the R-09
        // relaxation, re-apply the alone rules, require re-confirmation.
        if (original.company != Company.ALONE && changed.company == Company.ALONE) {
            newlyRequired += Precaution(
                ruleId = "R-11",
                level = PrecautionLevel.REQUIRED,
            )
        }

        // R-12: buddy changed after acceptance → acceptance void, back to Proposed.
        if (buddyChanged) {
            newlyRequired += Precaution(
                ruleId = "R-12",
                level = PrecautionLevel.REQUIRED,
            )
        }

        val material = buddyChanged || areaChanged || scheduleChanged ||
            originalResult.tier != newResult.tier ||
            originalResult.intervalMinutes != newResult.intervalMinutes ||
            invalidated.any { it.level == PrecautionLevel.REQUIRED } ||
            newlyRequired.any { it.level == PrecautionLevel.REQUIRED }

        return Diff(
            changedFields = changedFields,
            invalidated = invalidated,
            newlyRequired = newlyRequired.sortedBy { it.ruleId },
            unchanged = unchanged,
            tierChanged = originalResult.tier != newResult.tier,
            intervalChanged = originalResult.intervalMinutes != newResult.intervalMinutes,
            isMaterial = material,
            reacceptanceRequired = material
        )
    }
}
