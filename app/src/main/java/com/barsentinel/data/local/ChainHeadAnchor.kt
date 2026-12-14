package com.barsentinel.data.local

import android.content.Context

/**
 * Chain-head anchor (audit fix, second round). The (sequence, hash) of
 * the last event of an envelope, kept in SharedPreferences, a separate
 * store from the Room database file. The verifier checks the stored
 * chain against this anchor
 * ([com.barsentinel.domain.timeline.TimelineChain.checkAnchor]): the hash
 * chain alone cannot detect events cut off the end, because the remaining
 * prefix still verifies.
 *
 * Consistency rule (third audit): the anchor is written ONLY after the
 * Room transaction that appended the event has committed — never inside
 * it. SharedPreferences is not part of a Room transaction, so an anchor
 * written mid-transaction could point at an event that was rolled back.
 * The writer ([TimelineWriter]) never touches the anchor; callers record
 * it from the returned event once the transaction commits.
 *
 * A lagging anchor is expected (the app killed between committing an
 * event and recording the anchor) and is safe only because the verifier
 * reconciles it: after a chain verifies, the anchor is advanced to the
 * verified head ([com.barsentinel.domain.timeline.TimelineChain.reconciledAnchor]).
 * Without that, a later deletion of the newest events would still match
 * the stale anchor. A missing anchor is expected too — records written
 * before anchors existed, and records whose first anchor write was lost
 * to a kill between the commit and the write — and the verifier records
 * the first anchor from the verified head instead of treating it as a
 * failure. The anchor is never moved on a broken or mismatched chain,
 * and never moves backwards.
 *
 * Honest limit, stated in the code so it is not oversold: the anchor is
 * on the same device, so someone who rewrites the database and this store
 * together can produce another internally valid chain. The anchor catches
 * truncation, partial writes and casual tampering; it is not proof against
 * a determined rewrite of the whole device. A signed export (Phase 6)
 * would be the next step, not this class.
 */
class ChainHeadAnchor(context: Context) {

    data class Head(val sequence: Long, val hash: String)

    private val prefs = context.getSharedPreferences("barsentinel_chain_heads", Context.MODE_PRIVATE)

    fun get(envelopeId: String): Head? {
        if (!prefs.contains("$envelopeId:sequence") || !prefs.contains("$envelopeId:hash")) return null
        val hash = prefs.getString("$envelopeId:hash", null) ?: return null
        return Head(
            sequence = prefs.getLong("$envelopeId:sequence", 0L),
            hash = hash
        )
    }

    /**
     * Records a head durably (commit, not apply: an anchor lost to a
     * kill right after the Room commit would weaken truncation
     * detection) and monotonically — the anchor never moves backwards,
     * and an equal sequence with a different hash never overwrites.
     */
    @Synchronized
    fun put(envelopeId: String, sequence: Long, hash: String) {
        val existing = get(envelopeId)
        if (existing != null &&
            (sequence < existing.sequence ||
                (sequence == existing.sequence && hash != existing.hash))
        ) {
            return
        }
        prefs.edit()
            .putLong("$envelopeId:sequence", sequence)
            .putString("$envelopeId:hash", hash)
            .commit()
    }

    /**
     * Deletes one envelope's head — used when a practice plan is
     * deleted whole (events included), so no anchor is left pointing
     * at a chain that no longer exists.
     */
    fun remove(envelopeId: String) {
        prefs.edit()
            .remove("$envelopeId:sequence")
            .remove("$envelopeId:hash")
            .commit()
    }

    /** Deletes every stored head — used by Settings "Delete my data" so no anchor survives a wipe. */
    fun clearAll() {
        prefs.edit().clear().commit()
    }
}
