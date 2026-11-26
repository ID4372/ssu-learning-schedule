package kr.ac.ssu.learningschedule.core.integration.lms

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock

/** Reads may overlap; login/logout wait for every actual library callback to finish. */
class LmsSessionBoundary {
    private val gate = Mutex()
    private val readers = Semaphore(4)
    private val epoch = AtomicLong()
    fun snapshot(): Long = epoch.get()
    fun invalidate() { epoch.incrementAndGet() }
    suspend fun <T> mutate(block: suspend () -> T): T = gate.withLock {
        var acquired = 0
        try {
            repeat(4) { readers.acquire(); acquired++ }
            block()
        } finally { repeat(acquired) { readers.release() } }
    }
    suspend fun <T> read(
        expected: Long,
        stale: () -> T,
        isAuthorized: () -> Boolean = { true },
        block: suspend () -> T
    ): T {
        // A waiting writer holds the gate, so new reads cannot starve logout.
        gate.withLock { readers.acquire() }
        return try {
            if (epoch.get() != expected || !isAuthorized()) stale() else block()
        } finally { readers.release() }
    }
}
