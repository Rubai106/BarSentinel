package com.barsentinel.data.evidence

import java.io.File

/**
 * Evidence file storage (Feature 3). Files live in the app's internal
 * storage directory (private to the app — no other app can read them),
 * under a caller-supplied directory. The caller passes
 * `context.filesDir.resolve("evidence")` as [dir].
 *
 * Pure JVM code — no Android imports, `java.io.File` parameters only —
 * so it runs as plain unit tests. Files here are stored as-is: this is
 * private internal storage, not encrypted storage, and nothing is
 * uploaded or backed up anywhere.
 */
object EvidenceStore {

    /** Writes [bytes] to `<dir>/<id>.<extension>`, creating [dir] if needed. */
    fun saveEvidenceFile(dir: File, id: String, bytes: ByteArray, extension: String): File {
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$id.$extension").apply { writeBytes(bytes) }
    }

    /** Reads the whole file back as bytes. */
    fun readBytes(file: File): ByteArray = file.readBytes()

    /** Deletes the file. Returns true if it was deleted. */
    fun delete(file: File): Boolean = file.delete()
}
