package kr.ac.ssu.learningschedule.core.integration.lms

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Only ciphertext is written, in noBackupFilesDir. Passwords never enter this store. */
class EncryptedSessionStore(context: Context, namespace: String = "lms-session-v1") : SessionStore {
    init { require(namespace.matches(Regex("[a-z0-9-]+"))) }
    private val file = AtomicFile(File(context.noBackupFilesDir, "$namespace.bin"))
    private val alias = "ssu.$namespace"
    private val cipher = SessionCipher()

    private fun key(): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    @Synchronized override fun read(): String? {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        return try {
            require(file.baseFile.length() <= SessionCipher.MAX_BYTES)
            val bytes = file.readFully()
            cipher.decrypt(key(), bytes)
        } catch (_: Exception) {
            clear()
            null
        }
    }

    @Synchronized override fun write(value: String) {
        val bytes = cipher.encrypt(key(), value)
        val output = file.startWrite()
        try {
            output.write(bytes)
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
    }

    @Synchronized override fun clear() {
        file.delete()
        check(!file.baseFile.exists())
        check(!File(file.baseFile.path + ".bak").exists())
        check(!File(file.baseFile.path + ".new").exists())
    }
}
