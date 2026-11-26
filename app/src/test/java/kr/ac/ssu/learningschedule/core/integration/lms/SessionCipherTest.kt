package kr.ac.ssu.learningschedule.core.integration.lms

import javax.crypto.KeyGenerator
import org.junit.Assert.*
import org.junit.Test

class SessionCipherTest {
    private fun key() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test fun snapshotRoundTripsWithFreshNonceAndNoPlaintextOnDisk() {
        val key = key()
        val cipher = SessionCipher()
        val value = "synthetic-cookie-and-token"
        val first = cipher.encrypt(key, value)
        val second = cipher.encrypt(key, value)
        assertEquals(value, cipher.decrypt(key, first))
        assertEquals(value, cipher.decrypt(key, second))
        assertFalse(first.contentEquals(second))
        assertFalse(first.toString(Charsets.ISO_8859_1).contains(value))
    }

    @Test fun tamperedNoncePayloadTagAndWrongKeyCannotRestore() {
        val key = key()
        val cipher = SessionCipher()
        val encrypted = cipher.encrypt(key, "synthetic-session")
        for (index in listOf(0, 12, encrypted.lastIndex)) {
            val tampered = encrypted.copyOf()
            tampered[index] = (tampered[index].toInt() xor 1).toByte()
            assertTrue(runCatching { cipher.decrypt(key, tampered) }.isFailure)
        }
        assertTrue(runCatching { cipher.decrypt(key(), encrypted) }.isFailure)
        assertTrue(runCatching { cipher.decrypt(key, ByteArray(12)) }.isFailure)
    }
}
