package kr.ac.ssu.learningschedule.app.startup

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class LaunchSplashGateTest {
    @Test fun coldLauncherPlaysOnceAndReturningDoesNotReplay() {
        val gate = LaunchSplashGate()
        assertTrue(gate.shouldPlay(true, false, true))
        assertFalse(gate.shouldPlay(true, false, true))
    }
    @Test fun widgetStartIsImmediateAndLaterLauncherDoesNotIntroduceItAgain() {
        val gate = LaunchSplashGate()
        assertFalse(gate.shouldPlay(false, false, true))
        assertFalse(gate.shouldPlay(true, false, true))
    }
    @Test fun restoredActivityDoesNotReplayAnIntroduction() {
        val gate = LaunchSplashGate()
        assertFalse(gate.shouldPlay(true, true, true))
        assertFalse(gate.shouldPlay(true, false, true))
    }
    @Test fun disabledMotionSkipsTheWholeIntroduction() {
        val gate = LaunchSplashGate()
        assertFalse(gate.shouldPlay(true, false, false))
        assertFalse(gate.shouldPlay(true, false, true))
    }
    @Test fun concurrentActivityCreationCannotClaimTwoIntroductions() {
        val gate = LaunchSplashGate()
        val executor = Executors.newFixedThreadPool(8)
        val ready = CountDownLatch(1)
        try {
            val calls = (1..24).map { executor.submit<Boolean> { ready.await(); gate.shouldPlay(true, false, true) } }
            ready.countDown()
            assertEquals(1, calls.count { it.get(2, TimeUnit.SECONDS) })
        } finally { executor.shutdownNow() }
    }
}
