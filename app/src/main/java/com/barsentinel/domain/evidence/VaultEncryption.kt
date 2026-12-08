package com.barsentinel.domain.evidence

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Vault encryption core (completion build, item 8 — audit gap #12:
 * vault files were stored unencrypted in internal storage).
 *
 * Pure Kotlin/JVM — no Android imports — so the crypto core runs as
 * plain unit tests. The Android Keystore key itself lives in the thin
 * wrapper [com.barsentinel.data.evidence.VaultKeyProvider]; this file
 * only ever sees a [SecretKey] handed to it.
 *
 * Envelope format (concatenated fields, no multi-byte integers):
 * ```
 * MAGIC  (4 bytes, ASCII "BSV1")
 * IV     (12 random bytes, fresh per file)
 * CIPHERTEXT || GCM TAG (16-byte tag appended by the JCE provider)
 * ```
 * Total length is therefore `4 + 12 + plaintext.size + 16`. The magic
 * header is what lets a reader tell an encrypted file from a legacy
 * plaintext one: files without the header are legacy and are read
 * as-is (see [com.barsentinel.data.evidence.EvidenceStore]).
 *
 * The SHA-256 in [EvidenceHash] is unaffected: it is computed on the
 * plaintext bytes at capture, before this encryption runs.
 */
object VaultEncryption {

    /** Magic header marking an encrypted vault file: ASCII "BSV1". */
    val MAGIC: ByteArray = byteArrayOf(0x42, 0x53, 0x56, 0x31)

    /** GCM nonce length in bytes. A fresh random IV is used per file. */
    const val IV_BYTES = 12

    private const val GCM_TAG_BITS = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    /** True when [bytes] start with the vault magic header. */
    fun isEncrypted(bytes: ByteArray): Boolean {
        if (bytes.size < MAGIC.size) return false
        return MAGIC.indices.all { bytes[it] == MAGIC[it] }
    }

    /**
     * Encrypts [plaintext] under [key] and returns the envelope
     * (magic + IV + ciphertext + tag). The same plaintext encrypts
     * differently on every call because the IV is random.
     */
    fun encrypt(plaintext: ByteArray, key: SecretKey): ByteArray {
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        }
        return MAGIC + iv + cipher.doFinal(plaintext)
    }

    /**
     * Decrypts an envelope produced by [encrypt] and returns the
     * plaintext. Throws [GeneralSecurityException] (in practice
     * `AEADBadTagException`) when the ciphertext was tampered with or
     * the wrong key is used, and [IllegalArgumentException] when the
     * input is not a vault envelope at all — callers must check
     * [isEncrypted] first and treat non-envelopes as legacy plaintext.
     */
    @Throws(GeneralSecurityException::class)
    fun decrypt(envelope: ByteArray, key: SecretKey): ByteArray {
        require(envelope.size >= MAGIC.size + IV_BYTES) {
            "Not a BarSentinel vault envelope: too short"
        }
        require(isEncrypted(envelope)) {
            "Not a BarSentinel vault envelope: bad magic header"
        }
        val iv = envelope.copyOfRange(MAGIC.size, MAGIC.size + IV_BYTES)
        val ciphertext = envelope.copyOfRange(MAGIC.size + IV_BYTES, envelope.size)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        }
        return cipher.doFinal(ciphertext)
    }
}
