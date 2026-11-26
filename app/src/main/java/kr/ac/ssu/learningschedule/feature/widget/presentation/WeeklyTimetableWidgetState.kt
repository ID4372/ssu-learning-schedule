package kr.ac.ssu.learningschedule.feature.widget.presentation

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetClassTargetRef
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkScope

/**
 * 주간 시간표 홈 위젯(V3.1)의 크기별 표시 단계.
 *
 * 370×430dp는 Figma V3.1 시안 기준 치수이며 런처가 고정 크기를 보장하지 않으므로
 * 크기 축소 시 글씨·블록이 무리하게 겹치지 않도록 단계적으로 레이아웃을 전환한다.
 */
enum class WeeklyTimetableSizeTier {
    /** 5열 격자가 과도하게 좁아지는 소형 크기: 오늘 수업 요약 + 전체 시간표 이동 대체 레이아웃 */
    COMPACT,
    /** 중간 크기: 5열 09~19시 압축 격자(과목명 우선) */
    MEDIUM,
    /** 기준 크기(340×380dp 이상): V3.1 전체 5열 09~19시 격자(과목명·시간·강의실 단계 표시) */
    EXPANDED
}

object WeeklyTimetableSizeBuckets {
    val COMPACT = DpSize(180.dp, 180.dp)
    val MEDIUM = DpSize(260.dp, 260.dp)
    val EXPANDED = DpSize(340.dp, 380.dp)
    // Retain the smaller fallback and add the exact Figma canvas as a responsive size.
    val FIGMA_REFERENCE = DpSize(370.dp, 430.dp)
    val ALL: Set<DpSize> = setOf(COMPACT, MEDIUM, EXPANDED, FIGMA_REFERENCE)

    fun classify(size: DpSize): WeeklyTimetableSizeTier = classify(size.width.value, size.height.value)

    fun classify(widthDp: Float, heightDp: Float): WeeklyTimetableSizeTier {
        return when {
            widthDp >= 320f && heightDp >= 350f -> WeeklyTimetableSizeTier.EXPANDED
            widthDp >= 240f && heightDp >= 230f -> WeeklyTimetableSizeTier.MEDIUM
            else -> WeeklyTimetableSizeTier.COMPACT
        }
    }
}

/**
 * 주간 시간표 위젯의 단일 수업 블록 UI 모델.
 *
 * 실제 수업 시작·종료 시각([startMinute], [endMinute])을 보존하면서
 * 09:00~19:00 격자 내 비례 배치 범위([clampedStartMinute], [clampedEndMinute])와
 * S03과 일관된 과목 색상 슬롯([colorSlot])을 함께 유지한다.
 */
data class WeeklyTimetableBlockUi(
    val subjectName: String,
    val timeRangeText: String,
    val classroom: String,
    val dayOfWeek: DayOfWeek,
    val startMinute: Int,
    val endMinute: Int,
    val clampedStartMinute: Int,
    val clampedEndMinute: Int,
    val lane: Int,
    val colorSlot: Int,
    val targetRef: WidgetClassTargetRef? = null
) {
    val visualDurationMinutes: Int
        get() = (clampedEndMinute - clampedStartMinute).coerceAtLeast(15)

    override fun toString(): String =
        "WeeklyTimetableBlockUi(day=$dayOfWeek, lane=$lane, colorSlot=$colorSlot, redacted)"
}

data class WeeklyTimetableDayColumnUi(
    val dayOfWeek: DayOfWeek,
    val shortLabel: String,
    val isToday: Boolean,
    val laneCount: Int,
    val blocks: List<WeeklyTimetableBlockUi>
) {
    override fun toString(): String =
        "WeeklyTimetableDayColumnUi(day=$dayOfWeek, isToday=$isToday, lanes=$laneCount, blocks=${blocks.size})"
}

sealed interface WeeklyTimetableWidgetUiState {
    val statusHeadline: String
    val guidanceText: String
    val themePreference: AppThemePreference
    val footerText: String?
        get() = null

    data class LoginRequired(
        override val themePreference: AppThemePreference = AppThemePreference.SYSTEM
    ) : WeeklyTimetableWidgetUiState {
        override val statusHeadline: String = "로그인 필요"
        override val guidanceText: String =
            "앱에서 학교 계정으로 로그인하면 주간 시간표를 확인할 수 있어요."
    }

    data class SemesterRequired(
        override val themePreference: AppThemePreference = AppThemePreference.SYSTEM
    ) : WeeklyTimetableWidgetUiState {
        override val statusHeadline: String = "학기 선택 필요"
        override val guidanceText: String =
            "앱에서 조회할 학기를 선택하면 이 학기의 주간 시간표를 표시할 수 있어요."
    }

    data class NoData(
        val isSyncedEmpty: Boolean,
        val lastSyncedText: String? = null,
        val deepLinkScope: WidgetDeepLinkScope? = null,
        override val themePreference: AppThemePreference = AppThemePreference.SYSTEM
    ) : WeeklyTimetableWidgetUiState {
        override val statusHeadline: String =
            if (isSyncedEmpty) "등록된 수업 없음" else "시간표 미조회"
        override val guidanceText: String =
            if (isSyncedEmpty) {
                "선택한 학기에 표시할 주간 반복 수업이 없어요."
            } else {
                "아직 저장된 시간표가 없어요. 앱에서 시간표를 새로고침해 주세요."
            }
        override val footerText: String? = lastSyncedText?.let { "마지막 갱신 $it" }
    }

    data class ReadFailed(
        val kind: WidgetReadFailureKind,
        val deepLinkScope: WidgetDeepLinkScope? = null,
        override val themePreference: AppThemePreference = AppThemePreference.SYSTEM
    ) : WeeklyTimetableWidgetUiState {
        override val statusHeadline: String = when (kind) {
            WidgetReadFailureKind.SCOPE_MISMATCH -> "조회 범위 확인 필요"
            WidgetReadFailureKind.SYNC_FAILED_NO_CACHE -> "시간표 갱신 실패"
            WidgetReadFailureKind.STORAGE_ERROR -> "데이터 읽기 실패"
        }
        override val guidanceText: String = when (kind) {
            WidgetReadFailureKind.SCOPE_MISMATCH ->
                "현재 계정 또는 학기 범위를 확인할 수 없어요. 앱에서 다시 확인해 주세요."
            WidgetReadFailureKind.SYNC_FAILED_NO_CACHE ->
                "최근 시간표 조회에 실패했고 저장된 캐시가 없어요. 앱에서 다시 시도해 주세요."
            WidgetReadFailureKind.STORAGE_ERROR ->
                "저장된 시간표를 읽는 중 문제가 발생했어요. 앱에서 다시 확인해 주세요."
        }
    }

    data class Ready(
        val sizeTier: WeeklyTimetableSizeTier,
        val semesterBadgeText: String?,
        val todayDayOfWeek: DayOfWeek,
        val todayHighlightText: String,
        val startHour: Int,
        val endHour: Int,
        val weekdayColumns: List<WeeklyTimetableDayColumnUi>,
        val todayClasses: List<WeeklyTimetableBlockUi>,
        val weekendClassCount: Int,
        val outOfRangeClassCount: Int,
        val incompleteObservationCount: Int,
        val hasSyncWarning: Boolean,
        val lastSyncedText: String? = null,
        val deepLinkScope: WidgetDeepLinkScope? = null,
        override val themePreference: AppThemePreference = AppThemePreference.SYSTEM
    ) : WeeklyTimetableWidgetUiState {
        override val statusHeadline: String = "주간 시간표"
        override val guidanceText: String = "이번 학기 · 주간 반복 수업"
        override val footerText: String? = lastSyncedText?.let { "갱신 $it" }

        val extraTimetableNotice: String?
            get() = when {
                weekendClassCount > 0 -> "주말 수업 ${weekendClassCount}건 · 전체 시간표 보기"
                outOfRangeClassCount > 0 -> "09~19시 외 수업 ${outOfRangeClassCount}건 · 전체 시간표 보기"
                incompleteObservationCount > 0 -> "시간 미정 수업 ${incompleteObservationCount}건 · 전체 시간표 보기"
                else -> null
            }

        override fun toString(): String =
            "WeeklyTimetableWidgetUiState.Ready(sizeTier=$sizeTier, today=$todayDayOfWeek, weekend=$weekendClassCount, outOfRange=$outOfRangeClassCount, hasSyncWarning=$hasSyncWarning, redacted)"
    }
}
