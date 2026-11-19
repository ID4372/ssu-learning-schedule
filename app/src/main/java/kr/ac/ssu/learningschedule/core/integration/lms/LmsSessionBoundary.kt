package kr.ac.ssu.learningschedule.core.integration.lms

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Hold until the actual library completion, even if a screen stops waiting. */
class LmsSessionBoundary {
    private val mutex = Mutex()
    private val epoch = AtomicLong()
    fun snapshot(): Long = epoch.get()
    fun invalidate() { epoch.incrementAndGet() }
    suspend fun <T> mutate(block: suspend () -> T): T = mutex.withLock { block() }
    suspend fun <T> read(
        expected: Long,
        stale: () -> T,
        isAuthorized: () -> Boolean = { true },
        block: suspend () -> T
    ): T = mutex.withLock {
        if (epoch.get() != expected || !isAuthorized()) stale() else block()
    }
}
