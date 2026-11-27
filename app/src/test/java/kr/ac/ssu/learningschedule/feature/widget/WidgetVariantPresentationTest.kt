package kr.ac.ssu.learningschedule.feature.widget

import org.junit.Assert.*
import org.junit.Test
import kr.ac.ssu.learningschedule.feature.widget.domain.model.*
import kr.ac.ssu.learningschedule.feature.widget.presentation.*

class WidgetVariantPresentationTest {
    private val rows = (1..5).map {
        WidgetLearningItemUi(it, "assignment:$it", "합성 항목 $it", "합성 과목", "과제", "11/24 08:00")
    }
    private val learning = WidgetLearningSectionUi(WidgetSectionAvailability.AVAILABLE,
        items = rows, totalImminentCount = 7, hiddenCount = 2)
    private fun summary(classes: WidgetClassSectionUi? = null, warning: Boolean = false) =
        WidgetUiState.Summary(WidgetSizeTier.MEDIUM, classes, learning, warning)

    @Test fun disabledClassesAndNoUpcomingClassesUseTheFullLearningVariant() {
        assertEquals(SummaryWidgetVariant.LEARNING_ONLY, summary().presentationVariant())
        assertEquals(SummaryWidgetVariant.LEARNING_ONLY,
            summary(WidgetClassSectionUi(WidgetSectionAvailability.AVAILABLE)).presentationVariant())
        assertEquals(SummaryWidgetVariant.STANDARD,
            summary(WidgetClassSectionUi(WidgetSectionAvailability.AVAILABLE,
                currentClasses = listOf(WidgetClassItemUi("합성 수업", "13:30–14:45", "302호")))).presentationVariant())
    }

    @Test fun staleResultsGetADistinctCachePresentationWithoutHidingReadFailures() {
        assertEquals(SummaryWidgetVariant.PREVIOUS_CACHE, summary(warning = true).presentationVariant())
        assertEquals(SummaryWidgetVariant.STANDARD,
            summary(WidgetClassSectionUi(WidgetSectionAvailability.SYNC_FAILED_NO_CACHE,
                unavailableMessage = "읽기 실패")).presentationVariant())
    }

    @Test fun loginAndSemesterStatesProvideTheDesignedRecoveryAndPrivacyMessages() {
        val login = widgetStatusPresentation(WidgetUiState.LoginRequired, false)
        assertEquals("로그인이 필요해요", login.headline)
        assertEquals("앱 열기", login.actionLabel)
        assertEquals(2, login.supportingLines.size)
        val semester = widgetStatusPresentation(WidgetUiState.SemesterRequired, false)
        assertEquals("학기를 선택해 주세요", semester.headline)
        assertEquals("개인 일정은 표시하지 않습니다.", semester.footer)
        assertNull(semester.actionLabel)
    }

    @Test fun notLoadedAndFailedStatesNeverClaimNormalEmptyOrSuccessfulRefresh() {
        val notLoaded = widgetStatusPresentation(WidgetUiState.NoData(false), false)
        assertEquals("조회된 데이터 없음", notLoaded.headline)
        assertEquals("앱 열기", notLoaded.actionLabel)
        assertNull(notLoaded.footer)
        val failed = widgetStatusPresentation(WidgetUiState.ReadFailed(WidgetReadFailureKind.STORAGE_ERROR), false)
        assertEquals("데이터 읽기 실패", failed.headline)
        assertEquals("앱 열기", failed.actionLabel)
        assertNull(failed.footer)
    }

    @Test fun emptyCopyRespectsTheEnabledSectionsAndKeepsTheRealSuccessTime() {
        val classes = widgetStatusPresentation(WidgetUiState.NoData(true, "11/23 13:40",
            WidgetDisplaySettings(showClasses = true, showLearning = false)), false)
        assertEquals(listOf("현재·다음 수업이 없어요."), classes.supportingLines)
        assertEquals("마지막 갱신 13:40", classes.footer)
        val learning = widgetStatusPresentation(WidgetUiState.NoData(true,
            displaySettings = WidgetDisplaySettings(showClasses = false, showLearning = true)), false)
        assertEquals(listOf("7일 이내 학습 마감이 없어요."), learning.supportingLines)
    }

    @Test fun learningOnlyVariantsPreserveOrderAndEveryOmittedItemCount() {
        for ((tier, limit) in listOf(WidgetSizeTier.SMALL to 1, WidgetSizeTier.MEDIUM to 2, WidgetSizeTier.LARGE to 4)) {
            val preview = learning.learningOnlyPreview(tier)
            assertEquals(rows.take(limit), preview.items)
            assertEquals(7, preview.items.size + preview.hiddenCount)
            assertEquals("그 외 ${7 - limit}건", preview.hiddenCountText)
        }
        assertEquals(rows, learning.items)
        assertEquals(2, learning.hiddenCount)
    }

    @Test fun largerFontsReduceRowsWhileTheMoreCountStillIncludesEveryDeadline() {
        assertEquals(2, learningOnlyCapacity(WidgetSizeTier.MEDIUM, 170f, 1f))
        assertEquals(2, learningOnlyCapacity(WidgetSizeTier.MEDIUM, 150f, 1f))
        assertEquals(1, learningOnlyCapacity(WidgetSizeTier.MEDIUM, 170f, 1.5f))
        val preview = learning.learningOnlyPreview(WidgetSizeTier.LARGE, 260f, 1.5f)
        assertEquals(3, preview.items.size)
        assertEquals(7, preview.items.size + preview.hiddenCount)
    }

    @Test fun smallWidgetMoreActionCountsAllDeadlinesWhenTheClassHasPriority() {
        assertEquals("마감 7건 ›", smallWidgetLearningLabel(learning, 0))
        assertEquals("그 외 6건 ›", smallWidgetLearningLabel(learning, 1))
        assertNull(smallWidgetLearningLabel(null, 0))
        assertNull(smallWidgetLearningLabel(learning.copy(availability = WidgetSectionAvailability.SYNC_FAILED_NO_CACHE), 0))
        assertNull(smallWidgetLearningLabel(learning.copy(items = emptyList(), hiddenCount = 0), 0))
    }

    @Test fun clockFormattingDoesNotInventMissingTimestampsOrKeepTheKstSuffix() {
        assertEquals("13:40", formatWidgetClock("11/23 13:40"))
        assertEquals("13:40", formatWidgetClock("2026-11-23 13:40 KST"))
        assertEquals("13:40", formatWidgetClock("13:40"))
        assertEquals("시각 없음", formatWidgetClock("시각 없음"))
    }
}
