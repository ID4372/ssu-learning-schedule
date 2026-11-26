package kr.ac.ssu.learningschedule.core.integration.lms

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LmsSessionBoundaryTest {
    @Test fun authorizationIsRecheckedAfterWaitingForBoundary() = runTest {
        val boundary = LmsSessionBoundary()
        val gate = CompletableDeferred<Unit>()
        var authorized = true
        var result = "pending"
        launch { boundary.mutate { gate.await() } }
        runCurrent()
        launch {
            result = boundary.read(boundary.snapshot(), { "stale" }, { authorized }) {
                error("Revoked request must not access the school session")
            }
        }
        runCurrent()
        authorized = false
        gate.complete(Unit); runCurrent()
        assertEquals("stale", result)
    }

    @Test fun logoutAndNewLoginWaitForActualReadCompletionAndRejectQueuedOldReads() = runTest {
        val boundary = LmsSessionBoundary()
        val epochA = boundary.snapshot()
        val gate = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        launch { boundary.read(epochA, { error("unexpected") }) { events += "read A"; gate.await(); events += "read finished" } }
        runCurrent()
        launch { boundary.read(epochA, { events += "stale" }) { events += "must not run" } }
        boundary.invalidate()
        launch { boundary.mutate { events += "logout A" } }
        launch { boundary.mutate { events += "login B" } }
        runCurrent()
        assertEquals(listOf("read A", "stale"), events)
        gate.complete(Unit); runCurrent()
        assertEquals(listOf("read A", "stale", "read finished", "logout A", "login B"), events)
        boundary.read(boundary.snapshot(), { error("unexpected") }) { events += "read B" }
        assertEquals("read B", events.last())
    }

    @Test fun timetableDoesNotWaitForLearningButLogoutWaitsForBoth() = runTest {
        val boundary = LmsSessionBoundary()
        val learning = CompletableDeferred<Unit>()
        val timetable = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        launch { boundary.read(boundary.snapshot(), {}) { events += "learning"; learning.await() } }
        launch { boundary.read(boundary.snapshot(), {}) { events += "timetable"; timetable.await() } }
        runCurrent()
        assertEquals(listOf("learning", "timetable"), events)
        boundary.invalidate()
        launch { boundary.mutate { events += "logout" } }
        runCurrent()
        learning.complete(Unit); runCurrent()
        assertFalse(events.contains("logout"))
        timetable.complete(Unit); runCurrent()
        assertEquals("logout", events.last())
    }

    @Test fun cancellingWaitingWriterDoesNotLeakReadPermits() = runTest {
        val boundary = LmsSessionBoundary()
        val complete = CompletableDeferred<Unit>()
        launch { boundary.read(boundary.snapshot(), {}) { complete.await() } }
        runCurrent()
        val writer = launch { boundary.mutate { error("Writer should be cancelled") } }
        runCurrent(); writer.cancel(); runCurrent()
        complete.complete(Unit); runCurrent()
        boundary.mutate { }
        val readers = (1..4).map { launch { boundary.read(boundary.snapshot(), {}) { } } }
        readers.forEach { it.join() }
    }
}
