package kr.ac.ssu.learningschedule.feature.widget.domain.model

import java.time.Instant
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot

/**
 * 위젯 캐시 조회 직전과 직후에 검증된 계정·학기 범위.
 *
 * 학번 원문이나 인증 자격 증명은 보관하지 않고, 기존 Room 캐시와 동일한
 * SHA-256 해시 소유자 키(`ownerKey`)만 유지한다.
 */
data class WidgetVerifiedScope(
    val ownerKey: String,
    val lmsTermId: Int,
    val academicYear: Int?,
    val term: String?,
    val selectionGeneration: Long,
    val authGeneration: Long = 0L
) {
    val hasTimetableSemester: Boolean
        get() = academicYear != null && !term.isNullOrBlank()

    override fun toString(): String = "WidgetVerifiedScope(redacted)"
}

enum class WidgetScopeValidation {
    VALID,
    UNAUTHENTICATED,
    SCOPE_CHANGED
}

enum class WidgetCacheFailureReason {
    SEMESTER_READ_FAILED,
    STORAGE_READ_FAILED,
    DATA_INTEGRITY_FAILED,
    SYNC_FAILED_NO_CACHE
}

enum class WidgetTimetableCacheStatus {
    SCOPE_UNBOUND,
    NOT_CACHED,
    READY,
    EMPTY,
    FAILED
}

/**
 * Room 시간표 캐시의 읽기 전용 스냅샷.
 *
 * `succeededAt`은 학교 원본 조회의 마지막 성공 시각이며,
 * 위젯 로컬 재평가 시각과 구분해 보존한다.
 */
data class WidgetTimetableCacheData(
    val status: WidgetTimetableCacheStatus,
    val snapshot: TimetableSnapshot? = null,
    val succeededAt: Instant? = null,
    val attemptedAt: Instant? = null
) {
    val hasCachedData: Boolean
        get() = snapshot != null && snapshot.observations.isNotEmpty()

    val sessionCount: Int
        get() {
            val currentSnapshot = snapshot ?: return 0
            var count = 0
            for (observation in currentSnapshot.observations) {
                if (observation.session != null) {
                    count += 1
                }
            }
            return count
        }

    override fun toString(): String = "WidgetTimetableCacheData(status=$status, redacted)"
}

enum class WidgetLearningCacheStatus {
    NOT_CACHED,
    READY,
    EMPTY,
    PARTIAL,
    FAILED
}

/**
 * Room 학습 캐시의 읽기 전용 스냅샷.
 */
data class WidgetLearningCacheData(
    val status: WidgetLearningCacheStatus,
    val state: LearningState? = null,
    val succeededAt: Instant? = null,
    val attemptedAt: Instant? = null
) {
    val hasCachedData: Boolean
        get() = state != null && state.entries.isNotEmpty()

    val itemCount: Int
        get() = state?.entries?.size ?: 0

    override fun toString(): String = "WidgetLearningCacheData(status=$status, redacted)"
}

/**
 * 검증된 계정·학기 범위에서 읽은 시간표·학습 캐시 묶음.
 *
 * M4.3의 `BuildWidgetSummaryUseCase`가 이 스냅샷을 입력으로 받아
 * 기존 06(현재·다음 수업)·09(학습 마감 정렬) 도메인 로직을 재사용할 수 있도록 설계한다.
 */
data class WidgetCacheSnapshot(
    val scope: WidgetVerifiedScope,
    val timetable: WidgetTimetableCacheData,
    val learning: WidgetLearningCacheData
) {
    val latestSucceededAt: Instant?
        get() {
            val timetableTime = timetable.succeededAt
            val learningTime = learning.succeededAt
            if (timetableTime == null) {
                return learningTime
            }
            if (learningTime == null) {
                return timetableTime
            }
            return if (timetableTime.isAfter(learningTime)) timetableTime else learningTime
        }

    val hasSyncWarning: Boolean
        get() = timetable.status == WidgetTimetableCacheStatus.FAILED ||
            learning.status == WidgetLearningCacheStatus.FAILED ||
            learning.status == WidgetLearningCacheStatus.PARTIAL

    override fun toString(): String = "WidgetCacheSnapshot(redacted)"
}

/**
 * 위젯의 Room 캐시 읽기 전용 경계 결과.
 *
 * 인증 부재, 학기 미선택, 범위 불일치, 읽기 실패, 데이터 없음, 유효 캐시 접근 가능을
 * 서로 다른 타입으로 명확히 분리한다.
 */
sealed interface WidgetCacheReadResult {
    data object Unauthenticated : WidgetCacheReadResult

    data object SemesterRequired : WidgetCacheReadResult

    data object ScopeMismatch : WidgetCacheReadResult

    data class ReadFailure(
        val reason: WidgetCacheFailureReason
    ) : WidgetCacheReadResult

    data class Empty(
        val scope: WidgetVerifiedScope,
        val isSyncedEmpty: Boolean,
        val lastSucceededAt: Instant?
    ) : WidgetCacheReadResult {
        override fun toString(): String =
            "WidgetCacheReadResult.Empty(isSyncedEmpty=$isSyncedEmpty, redacted)"
    }

    data class Available(
        val snapshot: WidgetCacheSnapshot
    ) : WidgetCacheReadResult {
        override fun toString(): String = "WidgetCacheReadResult.Available(redacted)"
    }
}
