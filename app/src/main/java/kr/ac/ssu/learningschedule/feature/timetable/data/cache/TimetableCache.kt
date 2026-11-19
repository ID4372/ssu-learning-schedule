package kr.ac.ssu.learningschedule.feature.timetable.data.cache

import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.core.sync.SyncAttemptResult
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*

/** Infrastructure seam: JVM tests can suspend/fail storage without mocking Android SQLite. */
interface TimetableCache {
    fun observe(scope: CacheScope): Flow<CachedTimetable?>
    suspend fun read(scope: CacheScope): CachedTimetable?
    suspend fun replace(scope: CacheScope, snapshot: TimetableSnapshot, attemptedAt: Instant, succeededAt: Instant)
    suspend fun failure(scope: CacheScope, attemptedAt: Instant, failure: TimetableFailure)
}

data class CachedTimetable(val snapshot: TimetableSnapshot?, val succeededAt: Instant?,
    val attemptedAt: Instant, val result: SyncAttemptResult, val failure: TimetableFailure? = null)
