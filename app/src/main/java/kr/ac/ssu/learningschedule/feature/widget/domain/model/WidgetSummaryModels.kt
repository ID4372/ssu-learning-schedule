package kr.ac.ssu.learningschedule.feature.widget.domain.model

import java.time.Instant
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry

/**
 * 홈 화면 위젯 크기 구분별 기본 학습 항목 표시 상한.
 *
 * 수업과 학습을 함께 표시할 때는 현재·다음 수업 영역을 우선 확보하고
 * 남은 공간에 따라 실제 학습 항목 표시 개수를 상한보다 줄일 수 있다.
 */
enum class WidgetSizeTier(val maxLearningItems: Int) {
    SMALL(maxLearningItems = 1),
    MEDIUM(maxLearningItems = 2),
    LARGE(maxLearningItems = 4)
}

/**
 * 위젯 개별 섹션(수업·학습)의 캐시 사용 가능 상태.
 */
enum class WidgetSectionAvailability {
    AVAILABLE,
    NOT_CACHED,
    SYNC_FAILED_NO_CACHE,
    SCOPE_UNBOUND
}

/**
 * 위젯의 현재·다음 수업 요약 도메인 모델.
 *
 * 기존 `GetCurrentClassesUseCase`·`GetNextClassesUseCase`가 반환한 전체 결과를 보존하며,
 * 동시 진행 또는 동시 시작 수업이 여러 건이면 충돌 예외 상태를 명시적으로 유지한다.
 */
data class WidgetClassSectionSummary(
    val availability: WidgetSectionAvailability,
    val currentClasses: List<ClassSession> = emptyList(),
    val nextClasses: List<ClassSession> = emptyList(),
    val hasSyncWarning: Boolean = false,
    val lastSucceededAt: Instant? = null,
    val currentTargetRefs: List<WidgetClassTargetRef?> = emptyList(),
    val nextTargetRefs: List<WidgetClassTargetRef?> = emptyList()
) {
    val hasCurrentConflict: Boolean
        get() = currentClasses.size > 1

    val hasNextConflict: Boolean
        get() = nextClasses.size > 1

    val hasConflict: Boolean
        get() = hasCurrentConflict || hasNextConflict

    val hasActiveClasses: Boolean
        get() = currentClasses.isNotEmpty() || nextClasses.isNotEmpty()

    override fun toString(): String =
        "WidgetClassSectionSummary(availability=$availability, currentCount=${currentClasses.size}, nextCount=${nextClasses.size}, redacted)"
}

/**
 * 위젯의 7일(168시간) 이내 마감 임박 학습 요약 도메인 모델.
 *
 * `hiddenCount`는 현재 로그인 계정과 선택 학기의 유효한 168시간 이내 후보 전체 개수에서
 * 실제 표시한 개수를 뺀 값이며, 0 미만으로 내려가지 않는다.
 */
data class WidgetLearningSectionSummary(
    val availability: WidgetSectionAvailability,
    val visibleItems: List<LearningEntry> = emptyList(),
    val totalImminentCount: Int = 0,
    val appliedMaxItems: Int = 0,
    val hasSyncWarning: Boolean = false,
    val lastSucceededAt: Instant? = null
) {
    val hiddenCount: Int
        get() = (totalImminentCount - visibleItems.size).coerceAtLeast(0)

    override fun toString(): String =
        "WidgetLearningSectionSummary(availability=$availability, visibleCount=${visibleItems.size}, totalImminentCount=$totalImminentCount, redacted)"
}

/**
 * `BuildWidgetSummaryUseCase`가 계산한 위젯 요약 도메인 결과.
 */
sealed interface WidgetSummary {
    data object LoginRequired : WidgetSummary

    data object SemesterRequired : WidgetSummary

    data object ScopeMismatch : WidgetSummary

    data class ReadFailure(
        val reason: WidgetCacheFailureReason
    ) : WidgetSummary

    data class Empty(
        val isSyncedEmpty: Boolean,
        val lastSucceededAt: Instant?,
        val displaySettings: WidgetDisplaySettings,
        val settingsReadError: WidgetSettingsReadError?
    ) : WidgetSummary {
        override fun toString(): String =
            "WidgetSummary.Empty(isSyncedEmpty=$isSyncedEmpty, redacted)"
    }

    data class Ready(
        val sizeTier: WidgetSizeTier,
        val displaySettings: WidgetDisplaySettings,
        val settingsReadError: WidgetSettingsReadError?,
        val classSection: WidgetClassSectionSummary?,
        val learningSection: WidgetLearningSectionSummary?,
        val hasSyncWarning: Boolean,
        val lastSucceededAt: Instant?,
        val scope: WidgetVerifiedScope? = null
    ) : WidgetSummary {
        override fun toString(): String =
            "WidgetSummary.Ready(sizeTier=$sizeTier, hasSyncWarning=$hasSyncWarning, redacted)"
    }
}
