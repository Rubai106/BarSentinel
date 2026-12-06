package com.barsentinel.domain.evidence

import com.barsentinel.data.evidence.EvidenceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class EvidenceHashTest {

    @Test
    fun `empty input has the known SHA-256`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            EvidenceHash.sha256Hex(ByteArray(0))
        )
    }

    @Test
    fun `abc has the known SHA-256`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            EvidenceHash.sha256Hex("abc".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun `different bytes give different hashes`() {
        assertNotEquals(
            EvidenceHash.sha256Hex("abc".toByteArray(Charsets.UTF_8)),
            EvidenceHash.sha256Hex("abd".toByteArray(Charsets.UTF_8))
        )
        assertNotEquals(
            EvidenceHash.sha256Hex(ByteArray(0)),
            EvidenceHash.sha256Hex(byteArrayOf(0))
        )
    }

    @Test
    fun `hash is lowercase hex of length 64`() {
        val hash = EvidenceHash.sha256Hex("hello".toByteArray(Charsets.UTF_8))
        assertEquals(64, hash.length)
        assertEquals(hash, hash.lowercase())
        assertTrue(hash.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `shortHash keeps the first 12 chars plus ellipsis`() {
        assertEquals(
            "ba7816bf8f01…",
            EvidenceHash.shortHash("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        )
    }

    @Test
    fun `shortHash leaves a short string alone`() {
        assertEquals("abc", EvidenceHash.shortHash("abc"))
    }
}

class EvidenceStoreTest {

    @Test
    fun `save writes bytes and read returns them`() {
        val dir = Files.createTempDirectory("evidence-test").toFile()
        try {
            val bytes = "hello evidence".toByteArray(Charsets.UTF_8)
            val file = EvidenceStore.saveEvidenceFile(dir, "item-1", bytes, "txt")
            assertEquals("item-1.txt", file.name)
            assertTrue(file.exists())
            assertEquals("hello evidence", String(EvidenceStore.readBytes(file), Charsets.UTF_8))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `save creates a missing directory`() {
        val dir = File(Files.createTempDirectory("evidence-test").toFile(), "nested/evidence")
        try {
            val file = EvidenceStore.saveEvidenceFile(dir, "item-2", byteArrayOf(1, 2, 3), "jpg")
            assertTrue(file.exists())
        } finally {
            dir.parentFile?.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun `delete removes the file`() {
        val dir = Files.createTempDirectory("evidence-test").toFile()
        try {
            val file = EvidenceStore.saveEvidenceFile(dir, "item-3", byteArrayOf(9), "txt")
            assertTrue(EvidenceStore.delete(file))
            assertTrue(!file.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
