package kr.ac.ssu.learningschedule.feature.widget.data

import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.learning.data.cache.LearningCache
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.CachedTimetable
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.TimetableCache

/**
 * 위젯이 시간표 캐시에 쓰기·삭제·원격 동기화 메서드를 호출할 수 없도록
 * 읽기 메서드만 노출하는 좁은 어댑터 계약.
 */
interface ReadOnlyTimetableCacheSource {
    suspend fun read(scope: CacheScope): CachedTimetable?
}

/**
 * 위젯이 학습 캐시에 쓰기·삭제·원격 동기화 메서드를 호출할 수 없도록
 * 읽기 메서드만 노출하는 좁은 어댑터 계약.
 */
interface ReadOnlyLearningCacheSource {
    suspend fun read(scope: CacheScope): LearningState?
}

/**
 * 기존 `TimetableCache` 구현(RoomTimetableCache)의 읽기 경로만 위임한다.
 */
class TimetableCacheReadOnlyAdapter(
    private val delegate: TimetableCache
) : ReadOnlyTimetableCacheSource {
    override suspend fun read(scope: CacheScope): CachedTimetable? {
        return delegate.read(scope)
    }
}

/**
 * 기존 `LearningCache` 구현(RoomLearningCache)의 읽기 경로만 위임한다.
 */
class LearningCacheReadOnlyAdapter(
    private val delegate: LearningCache
) : ReadOnlyLearningCacheSource {
    override suspend fun read(scope: CacheScope): LearningState? {
        return delegate.read(scope)
    }
}
