package com.barsentinel.domain.evidence

import java.security.MessageDigest

/**
 * Evidence hashing (Feature 3, spec §10/§13). The SHA-256 of a captured
 * file's bytes is computed at capture, before the row is stored, so the
 * hash proves the file has not changed since it was captured.
 *
 * Pure JVM code — no Android dependency — so it runs as plain unit tests.
 * A hash proves integrity only: it does not prove the photo or note itself
 * is true. Encryption at rest is the vault store's job (AES-GCM, see
 * VaultEncryption/EvidenceStore); nothing is backed up.
 */
object EvidenceHash {

    /** Lowercase hex SHA-256 of [bytes]. */
    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** Short display form: the first 12 hex chars followed by an ellipsis. */
    fun shortHash(sha256: String): String =
        if (sha256.length <= 12) sha256 else sha256.take(12) + "…"
}
