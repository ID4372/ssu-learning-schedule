package kr.ac.ssu.learningschedule.feature.timetable

import java.time.Instant
import kotlinx.coroutines.flow.*
import kr.ac.ssu.learningschedule.core.sync.*
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.*
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*

open class MemoryTimetableCache : TimetableCache {
    val records = MutableStateFlow<Map<String, CachedTimetable>>(emptyMap())
    override fun observe(scope: CacheScope) = records.map { it[scope.key] }
    override suspend fun read(scope: CacheScope) = records.value[scope.key]
    override suspend fun replace(scope: CacheScope, snapshot: TimetableSnapshot, attemptedAt: Instant, succeededAt: Instant) {
        records.value += scope.key to CachedTimetable(snapshot, succeededAt, attemptedAt,
            if (snapshot.observations.isEmpty()) SyncAttemptResult.EMPTY else SyncAttemptResult.SUCCESS)
    }
    override suspend fun failure(scope: CacheScope, attemptedAt: Instant, failure: TimetableFailure) {
        val previous = read(scope)
        records.value += scope.key to CachedTimetable(previous?.snapshot, previous?.succeededAt, attemptedAt,
            SyncAttemptResult.FAILED, failure)
    }
}
