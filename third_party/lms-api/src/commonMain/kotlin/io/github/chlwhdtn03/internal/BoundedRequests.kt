package io.github.chlwhdtn03.internal

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Keep source order and structured cancellation while limiting school-server load. */
internal suspend fun <T, R> List<T>.mapRequests(
    concurrency: Int = 3,
    transform: suspend (T) -> R
): List<R> = coroutineScope {
    val permits = Semaphore(concurrency)
    map { value -> async { permits.withPermit { transform(value) } } }.awaitAll()
}
