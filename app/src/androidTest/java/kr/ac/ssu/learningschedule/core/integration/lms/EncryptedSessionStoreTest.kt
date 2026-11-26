package kr.ac.ssu.learningschedule.core.integration.lms

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import org.junit.Assert.*
import org.junit.Test

/** Isolated fixture file/key: never reads or changes the user's real saved session. */
class EncryptedSessionStoreTest {
    @Test fun keystoreSessionSurvivesStoreRecreationRejectsTamperingAndClears() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val namespace = "synthetic-session-store-test"
        val file = File(context.noBackupFilesDir, "$namespace.bin")
        val store = EncryptedSessionStore(context, namespace)
        try {
            store.clear()
            store.write("synthetic-session-token")
            assertTrue(file.exists())
            assertFalse(file.readText(Charsets.ISO_8859_1).contains("synthetic-session-token"))
            assertEquals("synthetic-session-token", EncryptedSessionStore(context, namespace).read())
            val damaged = file.readBytes()
            damaged[damaged.lastIndex] = (damaged.last().toInt() xor 1).toByte()
            file.writeBytes(damaged)
            assertNull(EncryptedSessionStore(context, namespace).read())
            assertFalse(file.exists())
            store.write("synthetic-new-session")
            store.clear()
            assertNull(EncryptedSessionStore(context, namespace).read())
        } finally {
            store.clear()
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry("ssu.$namespace") }
        }
    }
}
