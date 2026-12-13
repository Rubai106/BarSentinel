package com.barsentinel.data.evidence

import com.barsentinel.domain.evidence.VaultEncryption
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.util.UUID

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
        if (isChunked(stored)) {
            val provider = keyProvider
                ?: throw IllegalStateException(
                    "EvidenceStore: cannot read encrypted vault file ${file.name} — " +
                        "no vault key provider configured."
                )
            return decryptChunked(stored, provider())
        }
        if (!VaultEncryption.isEncrypted(stored)) return stored
        val provider = keyProvider
            ?: throw IllegalStateException(
                "EvidenceStore: cannot read encrypted vault file ${file.name} — " +
                    "no vault key provider configured. AppContainer must call configureKeyProvider."
            )
        return VaultEncryption.decrypt(stored, provider())
    }

    /**
     * Streaming save for large SOS recordings: copies + hashes the
     * source in 64KB chunks (never whole-file in memory), encrypting
     * chunk-by-chunk (BSV2: magic, then [int length][BSV1 envelope]
     * records). Returns the vault file and plaintext SHA-256 hex.
     * Without a key provider, streams plaintext (legacy fallback).
     */
    fun saveEvidenceFileStreaming(
        dir: File,
        id: String,
        source: File,
        extension: String
    ): Pair<File, String> {
        if (!dir.exists()) dir.mkdirs()
        val outFile = File(dir, "$id.$extension")
        // The vault camera writes straight into the evidence file,
        // so source and destination can be the same file: stream to
        // a temp file first, then move it over the plaintext, rather
        // than truncating the source before reading it.
        val sameFile = runCatching {
            source.canonicalPath == outFile.canonicalPath
        }.getOrDefault(false)
        val writeFile = if (sameFile) {
            File(dir, "$id.$extension.tmp-${UUID.randomUUID()}")
        } else {
            outFile
        }
        val digest = MessageDigest.getInstance("SHA-256")
        val provider = keyProvider
        try {
            FileInputStream(source).use { input ->
                DataOutputStream(FileOutputStream(writeFile)).use { output ->
                    if (provider != null) output.write(CHUNKED_MAGIC)
                    val buffer = ByteArray(CHUNK_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        val chunk = buffer.copyOf(read)
                        digest.update(chunk)
                        if (provider != null) {
                            val envelope = VaultEncryption.encrypt(chunk, provider())
                            output.writeInt(envelope.size)
                            output.write(envelope)
                        } else {
                            output.write(chunk)
                        }
                    }
                }
            }
            if (sameFile) {
                source.delete()
                if (!writeFile.renameTo(outFile)) {
                    // Same-directory rename should not fail; copy as
                    // a fallback so the encrypted file is not lost.
                    writeFile.inputStream().use { input ->
                        FileOutputStream(outFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                    writeFile.delete()
                }
            }
        } catch (error: Exception) {
            if (sameFile) writeFile.delete()
            throw error
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        return outFile to hash
    }

    /** Streaming SHA-256 of a plaintext file, chunk by chunk. */
    fun sha256HexStreaming(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(CHUNK_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun isChunked(bytes: ByteArray): Boolean =
        bytes.size >= CHUNKED_MAGIC.size &&
            CHUNKED_MAGIC.indices.all { bytes[it] == CHUNKED_MAGIC[it] }

    private fun decryptChunked(stored: ByteArray, key: SecretKey): ByteArray {
        val out = ByteArrayOutputStream()
        DataInputStream(stored.inputStream()).use { input ->
            val magic = ByteArray(CHUNKED_MAGIC.size)
            input.readFully(magic)
            while (input.available() > 0) {
                val length = input.readInt()
                require(length in 1..(CHUNK_BYTES + 1024)) { "Corrupt vault chunk" }
                val envelope = ByteArray(length)
                input.readFully(envelope)
                out.write(VaultEncryption.decrypt(envelope, key))
            }
        }
        return out.toByteArray()
    }

    private val CHUNKED_MAGIC: ByteArray = byteArrayOf(0x42, 0x53, 0x56, 0x32) // BSV2
    private const val CHUNK_BYTES = 64 * 1024

    /**
     * Streaming decrypt to [outFile] (audio/video/photo open): never
     * holds the whole plaintext in memory. Handles BSV2 chunked, BSV1
     * single-envelope (cipher-streamed, tag verified at the end) and
     * legacy plaintext. Returns the plaintext SHA-256 hex so the
     * caller can verify against the capture hash. On any failure the
     * partial output is deleted and the exception rethrown — a
     * tampered file never leaves unverified plaintext behind.
     */
    fun decryptToFile(file: File, outFile: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            FileInputStream(file).use { input ->
                val magic = ByteArray(CHUNKED_MAGIC.size)
                val magicRead = readFully(input, magic)
                FileOutputStream(outFile).use { output ->
                    fun emit(bytes: ByteArray, length: Int = bytes.size) {
                        if (length <= 0) return
                        digest.update(bytes, 0, length)
                        output.write(bytes, 0, length)
                    }
                    when {
                        magicRead == magic.size && isChunked(magic) -> {
                            val key = requireKey(file)
                            val data = DataInputStream(input)
                            while (true) {
                                val length = try {
                                    data.readInt()
                                } catch (_: java.io.EOFException) {
                                    break
                                }
                                require(length in 1..(CHUNK_BYTES + 1024)) {
                                    "Corrupt vault chunk"
                                }
                                val envelope = ByteArray(length)
                                data.readFully(envelope)
                                emit(VaultEncryption.decrypt(envelope, key))
                            }
                        }
                        magicRead == magic.size && VaultEncryption.isEncrypted(magic) -> {
                            val key = requireKey(file)
                            val iv = ByteArray(VaultEncryption.IV_BYTES)
                            require(readFully(input, iv) == iv.size) {
                                "Corrupt vault file"
                            }
                            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                            }
                            val buffer = ByteArray(CHUNK_BYTES)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                if (read > 0) cipher.update(buffer, 0, read)?.let { emit(it) }
                            }
                            // Verifies the GCM tag; throws on tampering.
                            emit(cipher.doFinal())
                        }
                        else -> {
                            // Legacy plaintext: the magic bytes are content.
                            if (magicRead > 0) emit(magic, magicRead)
                            val buffer = ByteArray(CHUNK_BYTES)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                if (read > 0) emit(buffer, read)
                            }
                        }
                    }
                }
            }
        } catch (error: Exception) {
            outFile.delete()
            throw error
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun requireKey(file: File): SecretKey =
        keyProvider?.invoke() ?: throw IllegalStateException(
            "EvidenceStore: cannot read encrypted vault file ${file.name} — " +
                "no vault key provider configured."
        )

    private fun readFully(input: FileInputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read < 0) break
            total += read
        }
        return total
    }

    /**
     * Deletes files in [dir] that no evidence row references (e.g. a
     * camera plaintext orphaned by a kill before its row was saved).
     * [knownFileNames] must cover every owner's rows, and only files
     * older than [minAgeMillis] are touched, so an in-flight capture
     * or SOS save (file written, row not yet inserted) is never swept.
     * Returns how many files were deleted.
     */
    fun sweepOrphans(
        dir: File,
        knownFileNames: Set<String>,
        minAgeMillis: Long,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Int {
        val files = dir.listFiles() ?: return 0
        var deleted = 0
        for (file in files) {
            if (!file.isFile) continue
            if (file.name in knownFileNames) continue
            if (nowEpochMillis - file.lastModified() < minAgeMillis) continue
            if (file.delete()) deleted++
        }
        return deleted
    }

    /** Deletes the file. Returns true if it was deleted. */
    fun delete(file: File): Boolean = file.delete()
}
