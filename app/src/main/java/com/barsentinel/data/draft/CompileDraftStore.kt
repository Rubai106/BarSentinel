package com.barsentinel.data.draft

import android.content.Context
import android.content.SharedPreferences
import com.barsentinel.domain.compiler.Company
import com.barsentinel.domain.compiler.CompilerInput
import com.barsentinel.domain.compiler.Connectivity
import com.barsentinel.domain.compiler.Counterparty
import com.barsentinel.domain.compiler.EngagementType
import com.barsentinel.domain.compiler.Travel
import com.barsentinel.domain.compiler.VenueFamiliarity

/**
 * The wizard's partially answered form. Every field is nullable while the
 * user is still answering; [counterpartySet] distinguishes "prefer not to
 * say" (a deliberate null counterparty) from "not answered yet".
 */
data class DraftAnswers(
    val type: EngagementType? = null,
    val venue: VenueFamiliarity? = null,
    val afterDark: Boolean? = null,
    val durationMinutes: Int? = null,
    val company: Company? = null,
    val counterparty: Counterparty? = null,
    val counterpartySet: Boolean = false,
    val travel: Travel? = null,
    val connectivity: Connectivity? = null,
    /** Broad area label typed by the advocate; never a client address. */
    val areaLabel: String = "",
    /** Real schedule picked in the wizard; null until picked. */
    val startEpochMillis: Long? = null,
    val endEpochMillis: Long? = null
) {
    /** Area + a real, forward-running schedule are all present. */
    val hasSchedule: Boolean
        get() = areaLabel.isNotBlank() && startEpochMillis != null &&
            endEpochMillis != null && endEpochMillis > startEpochMillis

    /** True when every question has an answer (counterparty may be deliberately null). */
    val isComplete: Boolean
        get() = type != null && venue != null && afterDark != null && durationMinutes != null &&
            company != null && counterpartySet && travel != null && connectivity != null

    fun toCompilerInput(): CompilerInput? {
        if (!isComplete) return null
        return CompilerInput(
            engagementType = type!!,
            venueFamiliarity = venue!!,
            finishesAfterDark = afterDark!!,
            durationMinutes = durationMinutes!!,
            company = company!!,
            counterparty = counterparty,
            travel = travel!!,
            connectivity = connectivity!!
        )
    }

    companion object {
        fun from(input: CompilerInput) = DraftAnswers(
            type = input.engagementType,
            venue = input.venueFamiliarity,
            afterDark = input.finishesAfterDark,
            durationMinutes = input.durationMinutes,
            company = input.company,
            counterparty = input.counterparty,
            counterpartySet = true,
            travel = input.travel,
            connectivity = input.connectivity
        )
    }
}

/**
 * Which run a draft belongs to. Practice, real and revision drafts are
 * separate slots: a practice run never inherits (or overwrites) a real
 * plan's answers, and an abandoned revision never leaks its answers
 * into a fresh compile. A revision draft is additionally keyed by the
 * envelope being revised, so revising one plan cannot restore the
 * answers typed while revising another.
 */
enum class DraftKind { PRACTICE, REAL, REVISION }

/**
 * Everything autosaved for one wizard run: the answers, the review
 * page's dismissals, the designated second contact and the step the
 * advocate had reached, so process death mid-wizard loses none of it.
 * [stepName] is the wizard step's enum name; the store stays free of
 * UI types and the ViewModel maps it back.
 */
data class DraftSnapshot(
    val answers: DraftAnswers = DraftAnswers(),
    val dismissals: Map<String, String> = emptyMap(),
    val secondContactId: String? = null,
    val stepName: String? = null
) {
    /** True when the slot holds anything worth restoring or warning about. */
    val hasContent: Boolean
        get() = answers != DraftAnswers() || dismissals.isNotEmpty() ||
            secondContactId != null
}

/**
 * Draft autosave for the compile wizard (spec §11). Answers are written
 * to SharedPreferences on every change, so leaving the wizard — or the
 * app being killed — never loses them. This stores only the wizard's
 * own answers (no names, no case details); a slot is cleared once its
 * plan is saved to Room.
 *
 * Slots are keyed by [DraftKind] and by the signed-in account: loading
 * one kind (or one account) treats another kind's/account's draft as
 * absent and leaves it untouched — it is never cleared by a mismatched
 * load. Clearing removes only the named slot.
 */
class CompileDraftStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Key prefix for one slot, or null when the slot cannot be named:
     * nobody signed in, or a revision with no target envelope. A null
     * slot loads as absent and saves as a no-op rather than guessing
     * which run the answers belong to.
     */
    private fun slotPrefix(kind: DraftKind, revisionEnvelopeId: String?): String? {
        val ownerUid = DraftOwner.currentUid(appContext) ?: return null
        val base = "draft.${kind.name.lowercase()}.$ownerUid"
        return when (kind) {
            DraftKind.REVISION -> revisionEnvelopeId
                ?.takeIf { it.isNotBlank() }
                ?.let { "$base.$it." }
            else -> "$base."
        }
    }

    /**
     * Pre-scoping builds kept one unkeyed draft whose kind is unknowable
     * now. Attributing it to the wrong run (practice answers saved as a
     * real plan, or the reverse) is worse than losing it, so the legacy
     * keys are dropped on first access.
     */
    private fun dropLegacyDraft() {
        val legacy = LEGACY_KEYS.filter { prefs.contains(it) }
        if (legacy.isEmpty()) return
        prefs.edit().apply {
            legacy.forEach { remove(it) }
            apply()
        }
    }

    fun load(kind: DraftKind, revisionEnvelopeId: String? = null): DraftSnapshot {
        dropLegacyDraft()
        val prefix = slotPrefix(kind, revisionEnvelopeId) ?: return DraftSnapshot()
        return DraftSnapshot(
            answers = DraftAnswers(
                type = enumOrNull<EngagementType>(prefix + KEY_TYPE),
                venue = enumOrNull<VenueFamiliarity>(prefix + KEY_VENUE),
                afterDark = if (prefs.contains(prefix + KEY_AFTER_DARK)) {
                    prefs.getBoolean(prefix + KEY_AFTER_DARK, false)
                } else {
                    null
                },
                durationMinutes = if (prefs.contains(prefix + KEY_DURATION)) {
                    prefs.getInt(prefix + KEY_DURATION, 0)
                } else {
                    null
                },
                company = enumOrNull<Company>(prefix + KEY_COMPANY),
                counterparty = enumOrNull<Counterparty>(prefix + KEY_COUNTERPARTY),
                counterpartySet = prefs.getBoolean(prefix + KEY_COUNTERPARTY_SET, false),
                travel = enumOrNull<Travel>(prefix + KEY_TRAVEL),
                connectivity = enumOrNull<Connectivity>(prefix + KEY_CONNECTIVITY),
                areaLabel = prefs.getString(prefix + KEY_AREA, "") ?: "",
                startEpochMillis = if (prefs.contains(prefix + KEY_START)) {
                    prefs.getLong(prefix + KEY_START, 0L)
                } else {
                    null
                },
                endEpochMillis = if (prefs.contains(prefix + KEY_END)) {
                    prefs.getLong(prefix + KEY_END, 0L)
                } else {
                    null
                }
            ),
            dismissals = loadDismissals(prefix),
            secondContactId = prefs.getString(prefix + KEY_SECOND_CONTACT, null),
            stepName = prefs.getString(prefix + KEY_STEP, null)
        )
    }

    private fun loadDismissals(prefix: String): Map<String, String> {
        val raw = prefs.getString(prefix + KEY_DISMISSALS, null) ?: return emptyMap()
        return raw.split("\n").mapNotNull { line ->
            val sep = line.indexOf('\t')
            if (sep <= 0) null else line.substring(0, sep) to line.substring(sep + 1)
        }.toMap()
    }

    fun save(
        kind: DraftKind,
        answers: DraftAnswers,
        revisionEnvelopeId: String? = null
    ) {
        val prefix = slotPrefix(kind, revisionEnvelopeId) ?: return
        prefs.edit().apply {
            putAnswers(prefix, answers)
            apply()
        }
    }

    /** Dismissed precautions (rule id -> reason), autosaved with the draft. */
    fun saveDismissals(
        kind: DraftKind,
        dismissals: Map<String, String>,
        revisionEnvelopeId: String? = null
    ) {
        val prefix = slotPrefix(kind, revisionEnvelopeId) ?: return
        prefs.edit().apply {
            putDismissals(prefix, dismissals)
            apply()
        }
    }

    /** The designated R-05 second contact, autosaved with the draft. */
    fun saveSecondContact(
        kind: DraftKind,
        secondContactId: String?,
        revisionEnvelopeId: String? = null
    ) {
        val prefix = slotPrefix(kind, revisionEnvelopeId) ?: return
        prefs.edit().apply {
            putSecondContact(prefix, secondContactId)
            apply()
        }
    }

    /** The wizard step reached, autosaved so a restart resumes there. */
    fun saveStep(
        kind: DraftKind,
        stepName: String?,
        revisionEnvelopeId: String? = null
    ) {
        val prefix = slotPrefix(kind, revisionEnvelopeId) ?: return
        prefs.edit().apply {
            putStep(prefix, stepName)
            apply()
        }
    }

    /** Synchronous flush of the whole slot, called on step change. */
    fun saveAndFlush(
        kind: DraftKind,
        answers: DraftAnswers,
        dismissals: Map<String, String>,
        secondContactId: String? = null,
        stepName: String? = null,
        revisionEnvelopeId: String? = null
    ) {
        val prefix = slotPrefix(kind, revisionEnvelopeId) ?: return
        prefs.edit().apply {
            putAnswers(prefix, answers)
            putDismissals(prefix, dismissals)
            putSecondContact(prefix, secondContactId)
            putStep(prefix, stepName)
            commit()
        }
    }

    /** Removes only this kind's (and account's) slot; other slots stay. */
    fun clear(kind: DraftKind, revisionEnvelopeId: String? = null) {
        dropLegacyDraft()
        val prefix = slotPrefix(kind, revisionEnvelopeId) ?: return
        val keys = prefs.all.keys.filter { it.startsWith(prefix) }
        if (keys.isEmpty()) return
        prefs.edit().apply {
            keys.forEach { remove(it) }
            commit()
        }
    }

    private fun SharedPreferences.Editor.putAnswers(
        prefix: String,
        answers: DraftAnswers
    ) {
        putEnum(prefix + KEY_TYPE, answers.type)
        putEnum(prefix + KEY_VENUE, answers.venue)
        if (answers.afterDark != null) {
            putBoolean(prefix + KEY_AFTER_DARK, answers.afterDark)
        } else {
            remove(prefix + KEY_AFTER_DARK)
        }
        if (answers.durationMinutes != null) {
            putInt(prefix + KEY_DURATION, answers.durationMinutes)
        } else {
            remove(prefix + KEY_DURATION)
        }
        putEnum(prefix + KEY_COMPANY, answers.company)
        putEnum(prefix + KEY_COUNTERPARTY, answers.counterparty)
        putBoolean(prefix + KEY_COUNTERPARTY_SET, answers.counterpartySet)
        putEnum(prefix + KEY_TRAVEL, answers.travel)
        putEnum(prefix + KEY_CONNECTIVITY, answers.connectivity)
        putString(prefix + KEY_AREA, answers.areaLabel)
        if (answers.startEpochMillis != null) {
            putLong(prefix + KEY_START, answers.startEpochMillis)
        } else {
            remove(prefix + KEY_START)
        }
        if (answers.endEpochMillis != null) {
            putLong(prefix + KEY_END, answers.endEpochMillis)
        } else {
            remove(prefix + KEY_END)
        }
    }

    private fun SharedPreferences.Editor.putDismissals(
        prefix: String,
        dismissals: Map<String, String>
    ) {
        val raw = dismissals.entries.joinToString("\n") { (ruleId, reason) ->
            ruleId + "\t" + reason.replace("\n", " ").replace("\t", " ")
        }
        putString(prefix + KEY_DISMISSALS, raw)
    }

    private fun SharedPreferences.Editor.putSecondContact(
        prefix: String,
        secondContactId: String?
    ) {
        if (secondContactId != null) {
            putString(prefix + KEY_SECOND_CONTACT, secondContactId)
        } else {
            remove(prefix + KEY_SECOND_CONTACT)
        }
    }

    private fun SharedPreferences.Editor.putStep(prefix: String, stepName: String?) {
        if (stepName != null) {
            putString(prefix + KEY_STEP, stepName)
        } else {
            remove(prefix + KEY_STEP)
        }
    }

    private inline fun <reified T : Enum<T>> enumOrNull(key: String): T? {
        val name = prefs.getString(key, null) ?: return null
        return runCatching { enumValueOf<T>(name) }.getOrNull()
    }

    private fun <T : Enum<T>> SharedPreferences.Editor.putEnum(key: String, value: T?) {
        if (value != null) putString(key, value.name) else remove(key)
    }

    companion object {
        const val PREFS_NAME = "compile_draft"
        const val KEY_TYPE = "type"
        const val KEY_VENUE = "venue"
        const val KEY_AFTER_DARK = "after_dark"
        const val KEY_DURATION = "duration"
        const val KEY_COMPANY = "company"
        const val KEY_COUNTERPARTY = "counterparty"
        const val KEY_COUNTERPARTY_SET = "counterparty_set"
        const val KEY_TRAVEL = "travel"
        const val KEY_CONNECTIVITY = "connectivity"
        const val KEY_AREA = "area_label"
        const val KEY_START = "start_epoch_millis"
        const val KEY_END = "end_epoch_millis"
        const val KEY_DISMISSALS = "dismissals"
        const val KEY_SECOND_CONTACT = "second_contact_id"
        const val KEY_STEP = "step"

        /** Unkeyed keys written before drafts were scoped by kind/owner. */
        private val LEGACY_KEYS = listOf(
            KEY_TYPE, KEY_VENUE, KEY_AFTER_DARK, KEY_DURATION, KEY_COMPANY,
            KEY_COUNTERPARTY, KEY_COUNTERPARTY_SET, KEY_TRAVEL,
            KEY_CONNECTIVITY, KEY_AREA, KEY_START, KEY_END, KEY_DISMISSALS,
            DraftOwner.KEY_OWNER_UID
        )
    }
}
