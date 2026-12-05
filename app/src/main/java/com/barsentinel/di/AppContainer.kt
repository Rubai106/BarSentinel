package com.barsentinel.di

import android.content.Context
import androidx.room.Room
import com.barsentinel.data.auth.AuthRepository
import com.barsentinel.data.auth.FirebaseAuthRepository
import com.barsentinel.data.local.BarSentinelDatabase
import com.barsentinel.data.local.ChainHeadAnchor

/**
 * Explicit construction root. Phase 1 needs only the database; repositories
 * and use-cases are added here as each phase lands, so construction stays
 * visible in one file instead of scattered across ViewModels.
 */
class AppContainer(context: Context) {

    val database: BarSentinelDatabase = Room.databaseBuilder(
        context.applicationContext,
        BarSentinelDatabase::class.java,
        BarSentinelDatabase.NAME
    ).build()

    val envelopeDao get() = database.envelopeDao()
    val compilerDao get() = database.compilerDao()
    val userDao get() = database.userDao()
    val timelineDao get() = database.timelineDao()
    val contactDao get() = database.contactDao()
    val evidenceDao get() = database.evidenceDao()
    val outboxDao get() = database.outboxDao()

    /**
     * Chain-head anchor: the (sequence, hash) of the last timeline event
     * per envelope, kept in SharedPreferences apart from the database so
     * the verifier can catch events cut off the end of a chain.
     */
    val chainHeadAnchor = ChainHeadAnchor(context)

    /**
     * Firebase phone auth (spec §14). Constructing it touches nothing
     * Firebase-related: if google-services.json is missing from the build,
     * the repository reports not-configured and every call fails with a
     * plain message instead of crashing.
     */
    val authRepository: AuthRepository = FirebaseAuthRepository(context)
}
