package com.barsentinel.data.local

import android.content.Context

/**
 * Chain-head anchor (audit fix, second round). After every timeline append,
 * [TimelineWriter] records the new head — the (sequence, hash) of the last
 * event — here, in SharedPreferences, a separate store from the Room
 * database file. The verifier checks the stored chain against this anchor
 * ([com.barsentinel.domain.timeline.TimelineChain.checkAnchor]): the hash
 * chain alone cannot detect events cut off the end, because the remaining
 * prefix still verifies.
 *
 * Honest limit, stated in the code so it is not oversold: the anchor is
 * on the same device, so someone who rewrites the database and this store
 * together can produce another internally valid chain. The anchor catches
 * truncation, partial writes and casual tampering; it is not proof against
 * a determined rewrite of the whole device. A signed export (Phase 6)
 * would be the next step, not this class.
 *
 * The anchor can lag the database (the app killed between writing the
 * event and recording the anchor); the check tolerates that. It can never
 * lead the database except by truncation or tampering, which is exactly
 * what it is there to catch.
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

    fun put(envelopeId: String, sequence: Long, hash: String) {
        prefs.edit()
            .putLong("$envelopeId:sequence", sequence)
            .putString("$envelopeId:hash", hash)
            .apply()
    }
}
