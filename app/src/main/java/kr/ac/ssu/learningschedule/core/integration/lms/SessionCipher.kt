package kr.ac.ssu.learningschedule.core.integration.lms

import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Versioned authenticated envelope. The AES key is supplied by Android Keystore in production. */
internal class SessionCipher {
    private val aad = "ssu.lms.session.v1".toByteArray(Charsets.UTF_8)
    fun encrypt(key: SecretKey, value: String): ByteArray {
        val plaintext = value.toByteArray(Charsets.UTF_8)
        require(plaintext.size <= MAX_BYTES - 64)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(aad)
        check(cipher.iv.size == 12)
        return cipher.iv + cipher.doFinal(plaintext)
    }

    fun decrypt(key: SecretKey, bytes: ByteArray): String {
        require(bytes.size in 29..MAX_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        cipher.updateAAD(aad)
        return cipher.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8)
    }

    companion object { const val MAX_BYTES = 1024 * 1024 }
}
