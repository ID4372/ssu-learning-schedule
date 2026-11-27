package kr.ac.ssu.learningschedule.feature.widget.presentation

import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSectionAvailability

internal enum class SummaryWidgetVariant { STANDARD, LEARNING_ONLY, PREVIOUS_CACHE }

internal fun WidgetUiState.Summary.presentationVariant(): SummaryWidgetVariant = when {
    hasSyncWarning -> SummaryWidgetVariant.PREVIOUS_CACHE
    learningSection != null && (classSection == null ||
        classSection.availability == WidgetSectionAvailability.AVAILABLE &&
        classSection.currentClasses.isEmpty() && classSection.nextClasses.isEmpty()) -> SummaryWidgetVariant.LEARNING_ONLY
    else -> SummaryWidgetVariant.STANDARD
}

internal data class WidgetStatusPresentation(
    val headline: String,
    val supportingLines: List<String>,
    val actionLabel: String? = null,
    val footer: String? = null
)

internal fun widgetStatusPresentation(state: WidgetUiState, compact: Boolean): WidgetStatusPresentation = when (state) {
    WidgetUiState.LoginRequired -> WidgetStatusPresentation(
        if (compact) "로그인 필요" else "로그인이 필요해요",
        if (compact) listOf("앱에서 로그인해 주세요.") else
            listOf("앱에서 학교 계정으로 로그인하면", "수업과 학습 일정을 확인할 수 있어요."),
        actionLabel = "앱 열기"
    )
    WidgetUiState.SemesterRequired -> WidgetStatusPresentation(
        if (compact) "학기 선택 필요" else "학기를 선택해 주세요",
        if (compact) listOf("앱에서 학기를 선택해 주세요.") else
            listOf("앱에서 조회할 학기를 선택하면", "해당 학기 수업과 마감을 표시해요."),
        footer = if (compact) "개인 일정 비표시" else "개인 일정은 표시하지 않습니다."
    )
    is WidgetUiState.NoData -> WidgetStatusPresentation(
        state.statusHeadline,
        if (!state.isSyncedEmpty) listOf("앱에서 일정을 새로고침해 주세요.")
        else when {
            state.displaySettings.showClasses && state.displaySettings.showLearning ->
                listOf("현재·다음 수업이나", "7일 이내 학습 마감이 없어요.")
            state.displaySettings.showClasses -> listOf("현재·다음 수업이 없어요.")
            else -> listOf("7일 이내 학습 마감이 없어요.")
        },
        actionLabel = if (state.isSyncedEmpty) null else "앱 열기",
        footer = state.lastSyncedText?.let { "마지막 갱신 ${formatWidgetClock(it)}" }
    )
    else -> WidgetStatusPresentation(state.statusHeadline,
        listOf(if (compact) "앱에서 다시 확인해 주세요." else state.guidanceText), actionLabel = "앱 열기")
}

internal fun learningOnlyCapacity(tier: WidgetSizeTier, heightDp: Float, fontScale: Float): Int {
    if (tier == WidgetSizeTier.SMALL) return 1
    val scale = fontScale.coerceAtLeast(1f)
    val compact = tier == WidgetSizeTier.MEDIUM && heightDp < 170f
    val large = tier == WidgetSizeTier.LARGE
    val chrome = (if (large) 26f else if (compact) 20f else 24f) +
        (if (large) 16f else 14f) * scale + (if (large || compact) 8f else 18f) + 12f * scale + 8f
    val row = 26f * scale + if (large || compact) 13f else 17f
    val gap = if (large || compact) 6f else 8f
    return ((heightDp - chrome + gap) / (row + gap)).toInt().coerceIn(1, if (large) 4 else 2)
}

internal fun WidgetLearningSectionUi.learningOnlyPreview(
    tier: WidgetSizeTier, heightDp: Float = if (tier == WidgetSizeTier.LARGE) 260f else 170f,
    fontScale: Float = 1f
): WidgetLearningSectionUi = limitVisibleItems(learningOnlyCapacity(tier, heightDp, fontScale))

internal fun smallWidgetLearningLabel(section: WidgetLearningSectionUi?, shownItems: Int): String? {
    if (section == null || section.availability != WidgetSectionAvailability.AVAILABLE) return null
    val count = (section.items.size + section.hiddenCount - shownItems.coerceAtLeast(0)).coerceAtLeast(0)
    if (count == 0) return null
    return if (shownItems == 0) "마감 ${count}건 ›" else "그 외 ${count}건 ›"
}

internal fun formatWidgetClock(value: String): String =
    Regex("(?:^|\\s)((?:[01]\\d|2[0-3]):[0-5]\\d)(?::[0-5]\\d)?(?: KST)?$")
        .find(value)?.groupValues?.get(1) ?: value
