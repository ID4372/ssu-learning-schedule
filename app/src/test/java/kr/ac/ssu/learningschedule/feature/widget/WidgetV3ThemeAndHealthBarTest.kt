package kr.ac.ssu.learningschedule.feature.widget

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kr.ac.ssu.learningschedule.app.navigation.WidgetDeepLinkHandler
import kr.ac.ssu.learningschedule.app.navigation.WidgetDeepLinkResolution
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppUserPreferences
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthBarCalculator
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthStatus
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListUiState
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableUiState
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkRequest
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkScope
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope
import kr.ac.ssu.learningschedule.feature.widget.presentation.SsuScheduleWidgetReceiver
import kr.ac.ssu.learningschedule.feature.widget.presentation.SsuWeeklyTimetableWidgetReceiver
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetActionFactory
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetInstanceChecker
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetThemeResolver
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiState
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiStateMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetV3ThemeAndHealthBarTest {

    private val kst = ZoneId.of("Asia/Seoul")

    @Test
    fun summaryWidgetReflectsS08DeadlinePolicyWhileKeeping168HourQueryWindowIndependent() {
        val now = ZonedDateTime.of(2026, 11, 23, 12, 0, 0, 0, kst).toInstant()
        val subject = Subject("HCI")
        // 30시간 남음, 100시간 남음, 200시간 남음(168시간 위젯 조회 범위 초과)
        val entry30h = LearningEntry(
            courseId = 1,
            sourceKey = "assignment:1",
            item = LearningItem(subject, "사용자 평가", LearningItemType.ASSIGNMENT, dueAt = now.plusSeconds(30L * 3600L))
        )
        val entry100h = LearningEntry(
            courseId = 1,
            sourceKey = "assignment:2",
            item = LearningItem(subject, "최종 발표", LearningItemType.ASSIGNMENT, dueAt = now.plusSeconds(100L * 3600L))
        )
        val entry200h = LearningEntry(
            courseId = 1,
            sourceKey = "assignment:3",
            item = LearningItem(subject, "기말 프로젝트", LearningItemType.ASSIGNMENT, dueAt = now.plusSeconds(200L * 3600L))
        )

        val scope = WidgetVerifiedScope(
            ownerKey = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            lmsTermId = 20262,
            academicYear = 2026,
            term = "2학기",
            selectionGeneration = 1L
        )
        val cacheResult = WidgetCacheReadResult.Available(
            WidgetCacheSnapshot(
                scope = scope,
                timetable = WidgetTimetableCacheData(status = WidgetTimetableCacheStatus.NOT_CACHED),
                learning = WidgetLearningCacheData(
                    status = WidgetLearningCacheStatus.READY,
                    state = LearningState(
                        query = LearningQuery.TODO,
                        status = LearningStatus.READY,
                        entries = listOf(entry30h, entry100h, entry200h),
                        succeededAt = now.minusSeconds(600).toEpochMilli()
                    ),
                    succeededAt = now.minusSeconds(600)
                )
            )
        )

        // 사용자 설정: 임박 36시간, 주의 120시간, 최대 체력바 기간 336시간(14일)
        val customPolicy = DeadlineHealthBarPolicy(
            urgentThresholdHours = 36,
            warningThresholdHours = 120,
            maxDurationHours = 336
        )
        val customPrefs = AppUserPreferences(
            themePreference = AppThemePreference.DARK,
            deadlineHealthBarPolicy = customPolicy
        )
        val summary = WidgetUiStateMapper.map(
            result = cacheResult,
            settingsSnapshot = WidgetDisplaySettingsSnapshot(WidgetDisplaySettings(showClasses = false, showLearning = true)),
            sizeTier = WidgetSizeTier.LARGE,
            now = now,
            appPreferences = customPrefs
        ) as WidgetUiState.Summary

        assertEquals(AppThemePreference.DARK, summary.themePreference)
        assertEquals(customPolicy, summary.deadlinePolicy)

        // 최대 체력바 기간이 336시간이어도 위젯 조회 범위는 168시간을 유지해 200시간 항목은 제외된다.
        val items = summary.learningSection!!.items
        assertEquals(2, items.size)
        assertEquals(DeadlineHealthStatus.URGENT, items[0].deadlineHealth?.status)
        assertEquals(30f / 336f, items[0].deadlineHealth?.remainingRatio ?: 0f, 0.001f)
        assertEquals("1일 남음", items[0].remainingLabel)
        assertEquals("D-1", items[0].compactRemainingLabel)

        assertEquals(DeadlineHealthStatus.WARNING, items[1].deadlineHealth?.status)
        assertEquals(100f / 336f, items[1].deadlineHealth?.remainingRatio ?: 0f, 0.001f)
    }

    @Test
    fun noDeadlineAndPastDueNeverFormatAsUpcomingLabelsAndThemesResolveAllModes() {
        val now = Instant.parse("2026-11-23T05:00:00Z")
        val noDeadline = DeadlineHealthBarCalculator.evaluate(dueAt = null, now = now)
        val pastDue = DeadlineHealthBarCalculator.evaluate(dueAt = now.minusSeconds(60), now = now)

        assertNull(WidgetThemeResolver.formatRemainingLabel(noDeadline))
        assertNull(WidgetThemeResolver.formatRemainingLabel(pastDue))
        assertFalse(noDeadline.shouldRenderBar)

        for (pref in AppThemePreference.entries) {
            val palette = WidgetThemeResolver.resolve(pref)
            assertEquals(pref, palette.themePreference)
            assertEquals(6, palette.subjectTones.size)
            assertNotNull(palette.subjectTone(0))
            assertNotNull(palette.subjectTone(7))
        }
    }

    @Test
    fun deletingOneWidgetTypeKeepsPeriodicRefreshActiveWhileOtherTypeRemainsInstalled() {
        // 둘 다 설치 -> true
        assertTrue(
            hasWidgets(summaryIds = intArrayOf(1), timetableIds = intArrayOf(2))
        )
        // 요약 위젯 삭제, 주간 시간표 위젯 유지 -> true (주기 작업 해제 금지)
        assertTrue(
            hasWidgets(summaryIds = intArrayOf(), timetableIds = intArrayOf(2))
        )
        // 주간 시간표 위젯 삭제, 요약 위젯 유지 -> true (주기 작업 해제 금지)
        assertTrue(
            hasWidgets(summaryIds = intArrayOf(1), timetableIds = intArrayOf())
        )
        // 둘 다 모두 삭제 -> false (주기 작업 해제 허용)
        assertFalse(
            hasWidgets(summaryIds = intArrayOf(), timetableIds = intArrayOf())
        )
    }

    @Test
    fun timetableDeepLinkRequestValidatesScopeResolvesToS03AndRedactsToString() {
        val sessionA = AuthSession("20260001", 1L)
        val sessionB = AuthSession("20269999", 2L)
        val ownerA = CacheScope.ownerKey(sessionA.studentNumber)
        val scope = WidgetDeepLinkScope(ownerA, 20262, 2026, "2학기")

        val request = WidgetActionFactory.buildTimetableRequest(scope, "tt_1")
        assertNotNull(request)
        val validReq = requireNotNull(request)
        assertFalse(validReq.toString().contains(ownerA))

        val optionA = SemesterOption(20262, "2026-2", semester = Semester(2026, "2학기"))
        val optionOther = SemesterOption(20261, "2026-1", semester = Semester(2026, "1학기"))
        val selectionA = SemesterSelectionState(session = sessionA, selected = optionA, selectionGeneration = 1L)

        assertEquals(
            WidgetDeepLinkResolution.OpenTimetable,
            WidgetDeepLinkHandler.resolve(validReq, selectionA, TimetableUiState(), LearningListUiState())
        )

        // 계정 불일치 차단
        val wrongUser = SemesterSelectionState(session = sessionB, selected = optionA, selectionGeneration = 1L)
        assertEquals(
            WidgetDeepLinkResolution.Rejected(WidgetDeepLinkHandler.ACCOUNT_MISMATCH_NOTICE),
            WidgetDeepLinkHandler.resolve(validReq, wrongUser, TimetableUiState(), LearningListUiState())
        )

        // 학기 불일치 차단
        val wrongSemester = SemesterSelectionState(session = sessionA, selected = optionOther, selectionGeneration = 2L)
        assertEquals(
            WidgetDeepLinkResolution.Rejected(WidgetDeepLinkHandler.SEMESTER_MISMATCH_NOTICE),
            WidgetDeepLinkHandler.resolve(validReq, wrongSemester, TimetableUiState(), LearningListUiState())
        )
    }

    private fun hasWidgets(summaryIds: IntArray, timetableIds: IntArray): Boolean {
        val dummyContext = object : android.content.ContextWrapper(null) {}
        return WidgetInstanceChecker.hasAnyInstalledWidgets(dummyContext) { _, receiverClass ->
            when (receiverClass) {
                SsuScheduleWidgetReceiver::class.java -> summaryIds
                SsuWeeklyTimetableWidgetReceiver::class.java -> timetableIds
                else -> IntArray(0)
            }
        }
    }
}
