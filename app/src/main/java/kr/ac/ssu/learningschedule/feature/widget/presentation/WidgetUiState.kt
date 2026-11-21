package kr.ac.ssu.learningschedule.feature.widget.presentation

import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsReadError

/**
 * M4.1~M4.2 기본 위젯 화면 상태.
 *
 * 현재 단계에서는 실제 개인 수업명·강의실·과제 제목을 화면에 노출하지 않고,
 * 인증·학기·캐시 준비 상태와 비민감 표시 설정 상태만 표현한다.
 * 전체 현재·다음 수업 및 7일 이내 마감 요약과 항목별 표시·숨김은 M4.3에서 구현한다.
 */
sealed interface WidgetUiState {
    val statusHeadline: String
    val guidanceText: String
    val displaySettingsSummaryText: String?
        get() = null
    val footerText: String?
        get() = null

    data object LoginRequired : WidgetUiState {
        override val statusHeadline: String = "로그인 필요"
        override val guidanceText: String =
            "앱에서 학교 계정으로 로그인하면 수업과 학습 일정을 확인할 수 있어요."
    }

    data object SemesterRequired : WidgetUiState {
        override val statusHeadline: String = "학기 선택 필요"
        override val guidanceText: String =
            "앱에서 조회할 학기를 선택하면 이 학기의 일정을 표시할 수 있어요."
    }

    data class NoData(
        val isSyncedEmpty: Boolean,
        val lastSyncedText: String? = null,
        val displaySettings: WidgetDisplaySettings = WidgetDisplaySettings.DEFAULT,
        val settingsReadError: WidgetSettingsReadError? = null
    ) : WidgetUiState {
        override val statusHeadline: String =
            if (isSyncedEmpty) "표시할 일정 없음" else "조회된 데이터 없음"
        override val guidanceText: String =
            if (isSyncedEmpty) {
                "선택한 학기에 표시할 수업이나 학습 일정이 없어요."
            } else {
                "아직 저장된 일정이 없어요. 앱에서 일정을 새로고침해 주세요."
            }
        override val displaySettingsSummaryText: String = buildDisplaySettingsSummary(
            settings = displaySettings,
            readError = settingsReadError
        )
        override val footerText: String? = lastSyncedText?.let { text -> "마지막 갱신 $text" }
    }

    data class ReadFailed(
        val kind: WidgetReadFailureKind
    ) : WidgetUiState {
        override val statusHeadline: String = when (kind) {
            WidgetReadFailureKind.SCOPE_MISMATCH -> "조회 범위 확인 필요"
            WidgetReadFailureKind.SYNC_FAILED_NO_CACHE -> "일정 갱신 실패"
            WidgetReadFailureKind.STORAGE_ERROR -> "데이터 읽기 실패"
        }
        override val guidanceText: String = when (kind) {
            WidgetReadFailureKind.SCOPE_MISMATCH ->
                "현재 계정 또는 학기 범위를 확인할 수 없어요. 앱에서 다시 확인해 주세요."
            WidgetReadFailureKind.SYNC_FAILED_NO_CACHE ->
                "최근 일정 조회에 실패했고 저장된 캐시가 없어요. 앱에서 다시 시도해 주세요."
            WidgetReadFailureKind.STORAGE_ERROR ->
                "저장된 일정을 읽는 중 문제가 발생했어요. 앱에서 다시 확인해 주세요."
        }
    }

    data class CacheAvailable(
        val hasTimetableCache: Boolean,
        val hasLearningCache: Boolean,
        val timetableSessionCount: Int,
        val learningItemCount: Int,
        val hasSyncWarning: Boolean,
        val lastSyncedText: String? = null,
        val displaySettings: WidgetDisplaySettings = WidgetDisplaySettings.DEFAULT,
        val settingsReadError: WidgetSettingsReadError? = null
    ) : WidgetUiState {
        override val statusHeadline: String =
            if (hasSyncWarning) "일부 정보 갱신 실패" else "일정 캐시 준비됨"
        override val guidanceText: String = buildReadinessGuidance(
            hasTimetableCache = hasTimetableCache,
            hasLearningCache = hasLearningCache,
            timetableSessionCount = timetableSessionCount,
            learningItemCount = learningItemCount
        )
        override val displaySettingsSummaryText: String = buildDisplaySettingsSummary(
            settings = displaySettings,
            readError = settingsReadError
        )
        override val footerText: String? = lastSyncedText?.let { text -> "마지막 갱신 $text" }

        override fun toString(): String =
            "CacheAvailable(hasTimetableCache=$hasTimetableCache, hasLearningCache=$hasLearningCache, redacted)"
    }
}

enum class WidgetReadFailureKind {
    SCOPE_MISMATCH,
    SYNC_FAILED_NO_CACHE,
    STORAGE_ERROR
}

private fun buildReadinessGuidance(
    hasTimetableCache: Boolean,
    hasLearningCache: Boolean,
    timetableSessionCount: Int,
    learningItemCount: Int
): String {
    val parts = mutableListOf<String>()
    if (hasTimetableCache) {
        parts.add("수업 일정 ${timetableSessionCount}건")
    }
    if (hasLearningCache) {
        parts.add("학습 항목 ${learningItemCount}건")
    }
    if (parts.isEmpty()) {
        return "선택한 학기의 저장된 일정 캐시에 접근할 수 있어요."
    }
    return "${parts.joinToString(" · ")} 캐시 확인됨"
}

private fun buildDisplaySettingsSummary(
    settings: WidgetDisplaySettings,
    readError: WidgetSettingsReadError?
): String {
    val categories = mutableListOf<String>()
    if (settings.showClasses) {
        categories.add("수업")
    }
    if (settings.showLearning) {
        categories.add("학습")
    }
    val base = "표시 항목: ${categories.joinToString(" · ")}"
    return when (readError) {
        WidgetSettingsReadError.CORRUPTED_RECOVERED -> "$base (설정 복구)"
        WidgetSettingsReadError.READ_FAILED -> "$base (기본값)"
        null -> base
    }
}
