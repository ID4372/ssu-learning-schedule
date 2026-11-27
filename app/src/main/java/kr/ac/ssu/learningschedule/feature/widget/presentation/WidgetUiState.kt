package kr.ac.ssu.learningschedule.feature.widget.presentation

import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthEvaluation
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetClassTargetRef
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkScope
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSectionAvailability
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsReadError
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier

/**
 * S09 홈 화면 위젯의 화면 상태(M4.3).
 *
 * 인증·학기·오류·빈 상태와 실제 현재·다음 수업 및 7일(168시간) 이내 마감 임박 학습 요약을 표현한다.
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

    data class Summary(
        val sizeTier: WidgetSizeTier,
        val classSection: WidgetClassSectionUi?,
        val learningSection: WidgetLearningSectionUi?,
        val hasSyncWarning: Boolean,
        val lastSyncedText: String? = null,
        val displaySettings: WidgetDisplaySettings = WidgetDisplaySettings.DEFAULT,
        val settingsReadError: WidgetSettingsReadError? = null,
        val deepLinkScope: WidgetDeepLinkScope? = null,
        val shortDateHeaderText: String? = null,
        val longDateHeaderText: String? = null,
        val themePreference: AppThemePreference = AppThemePreference.SYSTEM,
        val deadlinePolicy: DeadlineHealthBarPolicy = DeadlineHealthBarPolicy.DEFAULT
    ) : WidgetUiState {
        override val statusHeadline: String = when {
            hasSyncWarning -> "일부 정보 갱신 실패"
            displaySettings.showClasses && displaySettings.showLearning -> "오늘 수업 · 마감 임박"
            displaySettings.showClasses -> "오늘 수업"
            else -> "마감 임박 학습"
        }

        override val guidanceText: String = when {
            hasSyncWarning -> "일부 범위의 최신 조회에 실패해 저장된 이전 일정을 표시하고 있어요."
            else -> buildDisplaySettingsSummary(displaySettings, settingsReadError)
        }

        override val displaySettingsSummaryText: String = buildDisplaySettingsSummary(
            settings = displaySettings,
            readError = settingsReadError
        )

        val staleCacheNoticeText: String?
            get() = if (hasSyncWarning) {
                "이전 저장 일정 표시 · 오래된 정보일 수 있어요"
            } else {
                null
            }

        override val footerText: String? = lastSyncedText?.let { text -> "마지막 갱신 $text" }

        override fun toString(): String =
            "Summary(sizeTier=$sizeTier, hasClassSection=${classSection != null}, hasLearningSection=${learningSection != null}, hasSyncWarning=$hasSyncWarning, redacted)"
    }
}

data class WidgetClassItemUi(
    val subjectName: String,
    val timeRangeText: String,
    val classroom: String,
    val targetRef: WidgetClassTargetRef? = null
) {
    override fun toString(): String = "WidgetClassItemUi(redacted)"
}

data class WidgetClassSectionUi(
    val availability: WidgetSectionAvailability,
    val currentClasses: List<WidgetClassItemUi> = emptyList(),
    val nextClasses: List<WidgetClassItemUi> = emptyList(),
    val hasCurrentConflict: Boolean = false,
    val hasNextConflict: Boolean = false,
    val unavailableMessage: String? = null
) {
    val hasConflict: Boolean
        get() = hasCurrentConflict || hasNextConflict

    val currentConflictText: String?
        get() = if (hasCurrentConflict) "시간표 충돌 · 동시 수업 ${currentClasses.size}건" else null

    val nextConflictText: String?
        get() = if (hasNextConflict) "시간표 충돌 · 동시 시작 ${nextClasses.size}건" else null

    override fun toString(): String =
        "WidgetClassSectionUi(availability=$availability, currentCount=${currentClasses.size}, nextCount=${nextClasses.size}, redacted)"
}

/**
 * 위젯 학습 항목 1건의 표시 모델.
 *
 * `courseId`·`sourceKey`는 M4.5 S06 상세 딥링크 연결 준비를 위해 유지하며,
 * 로그 문자열에는 노출하지 않는다.
 */
data class WidgetLearningItemUi(
    val courseId: Int,
    val sourceKey: String?,
    val title: String,
    val subjectName: String,
    val typeLabel: String,
    val dueAtText: String,
    val deadlineHealth: DeadlineHealthEvaluation? = null,
    val remainingLabel: String? = null,
    val compactRemainingLabel: String? = null
) {
    override fun toString(): String = "WidgetLearningItemUi(redacted)"
}

data class WidgetLearningSectionUi(
    val availability: WidgetSectionAvailability,
    val items: List<WidgetLearningItemUi> = emptyList(),
    val totalImminentCount: Int = 0,
    val hiddenCount: Int = 0,
    val hasSyncWarning: Boolean = false,
    val unavailableMessage: String? = null
) {
    val hiddenCountText: String?
        get() = if (hiddenCount > 0) "그 외 ${hiddenCount}건" else null

    val hasMoreItems: Boolean
        get() = hiddenCount > 0

    override fun toString(): String =
        "WidgetLearningSectionUi(availability=$availability, visibleCount=${items.size}, hiddenCount=$hiddenCount, redacted)"
}

enum class WidgetReadFailureKind {
    SCOPE_MISMATCH,
    SYNC_FAILED_NO_CACHE,
    STORAGE_ERROR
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

/** Clip only the widget preview; every omitted item remains represented in the more count. */
internal fun WidgetLearningSectionUi.limitVisibleItems(limit: Int): WidgetLearningSectionUi {
    require(limit >= 0)
    val visibleItems = items.take(limit)
    return copy(items = visibleItems, hiddenCount = hiddenCount + items.size - visibleItems.size)
}
