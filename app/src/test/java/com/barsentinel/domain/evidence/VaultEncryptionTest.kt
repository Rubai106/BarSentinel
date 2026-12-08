package com.barsentinel.domain.evidence

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class VaultEncryptionTest {

    private fun testKey(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun `encrypt then decrypt returns the original text`() {
        val key = testKey()
        val plaintext = "BarSentinel vault note — test".toByteArray(Charsets.UTF_8)
        assertArrayEquals(plaintext, VaultEncryption.decrypt(VaultEncryption.encrypt(plaintext, key), key))
    }

    @Test
    fun `encrypt then decrypt returns the original binary bytes`() {
        val key = testKey()
        val plaintext = ByteArray(256) { it.toByte() } // 0..255, JPEG-like binary
        assertArrayEquals(plaintext, VaultEncryption.decrypt(VaultEncryption.encrypt(plaintext, key), key))
    }

    @Test
    fun `empty plaintext round-trips`() {
        val key = testKey()
        assertArrayEquals(ByteArray(0), VaultEncryption.decrypt(VaultEncryption.encrypt(ByteArray(0), key), key))
    }

    @Test
    fun `wrong key fails to decrypt`() {
        val envelope = VaultEncryption.encrypt("secret".toByteArray(Charsets.UTF_8), testKey())
        assertThrows(GeneralSecurityException::class.java) {
            VaultEncryption.decrypt(envelope, testKey())
        }
    }

    @Test
    fun `tampered ciphertext fails to decrypt`() {
        val key = testKey()
        val envelope = VaultEncryption.encrypt("secret".toByteArray(Charsets.UTF_8), key)
        // Flip a byte inside the ciphertext (last byte, part of the GCM tag).
        val tampered = envelope.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0x01).toByte() }
        assertThrows(GeneralSecurityException::class.java) {
            VaultEncryption.decrypt(tampered, key)
        }
    }

    @Test
    fun `tampered IV fails to decrypt`() {
        val key = testKey()
        val envelope = VaultEncryption.encrypt("secret".toByteArray(Charsets.UTF_8), key)
        // Flip a byte inside the IV (just after the 4-byte magic header).
        val tampered = envelope.copyOf().also { it[4] = (it[4].toInt() xor 0x01).toByte() }
        assertThrows(GeneralSecurityException::class.java) {
            VaultEncryption.decrypt(tampered, key)
        }
    }

    @Test
    fun `legacy plaintext file is detected as not encrypted`() {
        val jpegLike = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)
        val note = "plain note text".toByteArray(Charsets.UTF_8)
        assertFalse(VaultEncryption.isEncrypted(jpegLike))
        assertFalse(VaultEncryption.isEncrypted(note))
        assertFalse(VaultEncryption.isEncrypted(ByteArray(0)))
        assertFalse(VaultEncryption.isEncrypted(byteArrayOf(0x42, 0x53))) // partial magic only
    }

    @Test
    fun `encrypted file is detected by its header`() {
        val key = testKey()
        val envelope = VaultEncryption.encrypt("x".toByteArray(Charsets.UTF_8), key)
        assertTrue(VaultEncryption.isEncrypted(envelope))
    }

    @Test
    fun `envelope layout is magic plus IV plus ciphertext plus tag`() {
        val key = testKey()
        val plaintext = "hello".toByteArray(Charsets.UTF_8)
        val envelope = VaultEncryption.encrypt(plaintext, key)
        // 4 magic + 12 IV + 5 ciphertext + 16 GCM tag.
        assertEquals(4 + 12 + plaintext.size + 16, envelope.size)
        assertArrayEquals(VaultEncryption.MAGIC, envelope.copyOfRange(0, 4))
        assertEquals("BSV1", String(VaultEncryption.MAGIC, Charsets.US_ASCII))
    }

    @Test
    fun `same plaintext encrypts differently every time but both decrypt`() {
        val key = testKey()
        val plaintext = "same bytes".toByteArray(Charsets.UTF_8)
        val first = VaultEncryption.encrypt(plaintext, key)
        val second = VaultEncryption.encrypt(plaintext, key)
        assertFalse(first.contentEquals(second))
        assertArrayEquals(plaintext, VaultEncryption.decrypt(first, key))
        assertArrayEquals(plaintext, VaultEncryption.decrypt(second, key))
    }

    @Test
    fun `decrypt rejects input that is not an envelope`() {
        val key = testKey()
        assertThrows(IllegalArgumentException::class.java) {
            VaultEncryption.decrypt("plain note text".toByteArray(Charsets.UTF_8), key)
        }
        assertThrows(IllegalArgumentException::class.java) {
            VaultEncryption.decrypt(byteArrayOf(0x42, 0x53), key)
        }
    }

    @Test
    fun `decrypt rejects a truncated envelope`() {
        val key = testKey()
        val envelope = VaultEncryption.encrypt("secret".toByteArray(Charsets.UTF_8), key)
        assertThrows(IllegalArgumentException::class.java) {
            VaultEncryption.decrypt(envelope.copyOfRange(0, 10), key)
        }
    }
}
