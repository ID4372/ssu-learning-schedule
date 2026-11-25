package kr.ac.ssu.learningschedule.feature.account

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.ssu.learningschedule.feature.account.data.repository.SharedPreferencesPendingLogoutCheckpoint
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Android persistence check: no synthetic account IDs, cookies, or credentials are written. */
@RunWith(AndroidJUnit4::class)
class PendingLogoutCheckpointAndroidTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val preferences = context.getSharedPreferences(
        "m52_logout_checkpoint_instrumentation", Context.MODE_PRIVATE
    )

    @After
    fun cleanUp() {
        preferences.edit().clear().commit()
    }

    @Test
    fun markerSurvivesCheckpointRecreationAndClearsAfterCompletion() {
        preferences.edit().clear().commit()
        val first = SharedPreferencesPendingLogoutCheckpoint(preferences)
        assertFalse(first.isPending())
        assertTrue(first.markPending())

        val afterRecreation = SharedPreferencesPendingLogoutCheckpoint(
            context.getSharedPreferences("m52_logout_checkpoint_instrumentation", Context.MODE_PRIVATE)
        )
        assertTrue(afterRecreation.isPending())
        assertTrue(afterRecreation.clearPending())
        assertFalse(first.isPending())
        assertTrue(preferences.all.isEmpty())
    }
}
