package com.barsentinel.data.evidence

import com.barsentinel.domain.evidence.VaultEncryption
import java.io.File
import javax.crypto.SecretKey

/**
 * Evidence file storage (Feature 3). Files live in the app's internal
 * storage directory (private to the app — no other app can read them),
 * under a caller-supplied directory. The caller passes
 * `context.filesDir.resolve("evidence")` as [dir].
 *
 * ENCRYPTION CHOICE (completion build, item 8 — audit gap #12):
 * vault files are now encrypted at rest with AES-GCM, the key held in
 * the Android Keystore. This was implemented by hand instead of using
 * androidx.security:security-crypto `EncryptedFile` (latest 1.1.0,
 * verified available on dl.google.com, Tink 1.8.0, minSdk fine) for
 * three reasons:
 *  1. `EncryptedFile` needs an Android `Context` to build, but this
 *     object's public API (`saveEvidenceFile(dir, id, bytes, extension)`,
 *     `readBytes(file)`, `delete(file)`) takes no Context and must stay
 *     exactly unchanged so existing callers — vault gallery/notes and
 *     the SOS audio recorder (item 3) — keep working with no changes.
 *  2. This file is deliberately pure JVM (no Android imports) so it
 *     runs as plain unit tests; `EncryptedFile` can only run on a
 *     device/emulator, which would have made the crypto untestable here.
 *  3. `EncryptedFile`'s on-disk format is Tink's own streaming-AEAD
 *     layout, so telling an encrypted file from a legacy plaintext one
 *     would still have needed a wrapper. The hand-rolled envelope
 *     (magic header "BSV1" + 12-byte random IV + ciphertext + 16-byte
 *     GCM tag — see [VaultEncryption]) gives the same AES-GCM
 *     guarantees with a header the reader can detect, and adds no
 *     dependency.
 * The Keystore key itself is provided by [VaultKeyProvider]; this file
 * only ever sees a `() -> SecretKey` lambda, so it stays pure JVM.
 *
 * WIRING (required — AppContainer, owned by the coordinator):
 * ```
 * EvidenceStore.configureKeyProvider { VaultKeyProvider.getOrCreateKey() }
 * ```
 * Until that runs, [saveEvidenceFile] falls back to writing plaintext
 * (and warns on stderr) so plain-JVM unit tests and any pre-wiring
 * caller keep working; in the shipped app AppContainer always wires
 * the provider at startup, so every real save is encrypted. A file
 * that IS encrypted can never be read without the provider configured.
 *
 * LEGACY FILES: files written before encryption carry no magic header
 * and are read back as plaintext exactly as before — no migration, no
 * re-encryption on read. They become encrypted only if re-saved (the
 * camera flow re-saves the photo after capture; see VaultScreen).
 *
 * HASH + ACCESS LOG: unchanged. The SHA-256 is computed on the
 * plaintext bytes at capture (before encryption) by the caller, and
 * the access log is a Room field untouched by this file.
 */
object EvidenceStore {

    /** Set once at startup by AppContainer; null until then. */
    private var keyProvider: (() -> SecretKey)? = null

    /**
     * Supplies the vault key. Called once from AppContainer with
     * `{ VaultKeyProvider.getOrCreateKey() }`. Safe to call again —
     * the latest provider wins.
     */
    fun configureKeyProvider(provider: () -> SecretKey) {
        keyProvider = provider
    }

    /** True once a key provider has been configured. */
    fun isEncryptionConfigured(): Boolean = keyProvider != null

    /**
     * Writes [bytes] to `<dir>/<id>.<extension>`, creating [dir] if
     * needed. With a key provider configured the bytes are stored as
     * an encrypted vault envelope; without one they are written as-is
     * (legacy/plaintext fallback — see the class comment).
     */
    fun saveEvidenceFile(dir: File, id: String, bytes: ByteArray, extension: String): File {
        if (!dir.exists()) dir.mkdirs()
        val stored = keyProvider?.let { VaultEncryption.encrypt(bytes, it()) }
            ?: run {
                System.err.println(
                    "EvidenceStore: no vault key provider configured — " +
                        "saving $id.$extension as UNENCRYPTED plaintext. " +
                        "AppContainer must call configureKeyProvider."
                )
                bytes
            }
        return File(dir, "$id.$extension").apply { writeBytes(stored) }
    }

    /**
     * Reads the whole file back as plaintext bytes. Encrypted files
     * are decrypted; legacy files without the magic header are
     * returned as-is. Throws if the file is encrypted but no key
     * provider is configured, or if the bytes were tampered with.
     */
    fun readBytes(file: File): ByteArray {
        val stored = file.readBytes()
        if (!VaultEncryption.isEncrypted(stored)) return stored
        val provider = keyProvider
            ?: throw IllegalStateException(
                "EvidenceStore: cannot read encrypted vault file ${file.name} — " +
                    "no vault key provider configured. AppContainer must call configureKeyProvider."
            )
        return VaultEncryption.decrypt(stored, provider())
    }

    /** Deletes the file. Returns true if it was deleted. */
    fun delete(file: File): Boolean = file.delete()
}
