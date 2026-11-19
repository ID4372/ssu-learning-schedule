package kr.ac.ssu.learningschedule.feature.account

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chlwhdtn03.LmsApi
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Actual released AAR initialization and local logout only; never invokes school login. */
@RunWith(AndroidJUnit4::class)
class LmsRuntimeSmokeTest {
    @Test fun releasedLibraryInitializesAndClearsItsLocalSession() {
        val completion = CountDownLatch(1)
        LmsApi.logout { completion.countDown() }
        assertTrue("Local library logout callback timed out", completion.await(15, TimeUnit.SECONDS))
        assertFalse(LmsApi.isLoggined)
    }
}
