package kr.ac.ssu.learningschedule.feature.widget

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheFailureReason
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSectionAvailability
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSummary
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope
import kr.ac.ssu.learningschedule.feature.widget.domain.usecase.BuildWidgetSummaryUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildWidgetSummaryUseCaseTest {

    private val kst = ZoneId.of("Asia/Seoul")
    private val useCase = BuildWidgetSummaryUseCase()
    private val defaultScope = WidgetVerifiedScope(
        ownerKey = "hashed-owner",
        lmsTermId = 20262,
        academicYear = 2026,
        term = "2학기",
        selectionGeneration = 1L
    )

    @Test
    fun evaluatesCurrentAndNextClassBoundariesInKstAndIgnoresIncompleteObservations() {
        val subA = Subject("자료구조-01")
        val subB = Subject("알고리즘-01")
        val sessionA = ClassSession(subA, DayOfWeek.MONDAY, "정보관 101", LocalTime.of(9, 0), LocalTime.of(10, 30))
        val sessionB = ClassSession(subB, DayOfWeek.MONDAY, "정보관 202", LocalTime.of(10, 30), LocalTime.of(12, 0))
        val incomplete = TimetableObservation(
            subject = Subject("미확정과목"),
            name = "미확정과목",
            day = null,
            period = null,
            periodTime = null,
            sourceTime = null,
            classroom = null,
            session = null
        )
        val available = availableResult(
            timetable = WidgetTimetableCacheData(
                status = WidgetTimetableCacheStatus.READY,
                snapshot = TimetableSnapshot(
                    semester = Semester(2026, "2학기", listOf(subA, subB)),
                    observations = listOf(
                        observation(sessionA),
                        observation(sessionB),
                        incomplete
                    )
                ),
                succeededAt = kstInstant(2026, 11, 23, 8, 0)
            )
        )
        val classesOnly = WidgetDisplaySettingsSnapshot(WidgetDisplaySettings(showClasses = true, showLearning = false))

        // 08:59 -> 현재 없음, 다음 A
        val beforeStart = useCase(available, classesOnly, WidgetSizeTier.MEDIUM, kstInstant(2026, 11, 23, 8, 59)) as WidgetSummary.Ready
        assertTrue(beforeStart.classSection!!.currentClasses.isEmpty())
        assertEquals(listOf(sessionA), beforeStart.classSection!!.nextClasses)

        // 09:00 (시작 시각 포함) -> 현재 A, 다음 B
        val atStart = useCase(available, classesOnly, WidgetSizeTier.MEDIUM, kstInstant(2026, 11, 23, 9, 0)) as WidgetSummary.Ready
        assertEquals(listOf(sessionA), atStart.classSection!!.currentClasses)
        assertEquals(listOf(sessionB), atStart.classSection!!.nextClasses)

        // 10:30 (A 종료 시각 제외, B 시작 시각 포함) -> 현재 B, 다음 없음
        val atEndOfA = useCase(available, classesOnly, WidgetSizeTier.MEDIUM, kstInstant(2026, 11, 23, 10, 30)) as WidgetSummary.Ready
        assertEquals(listOf(sessionB), atEndOfA.classSection!!.currentClasses)
        assertTrue(atEndOfA.classSection!!.nextClasses.isEmpty())

        // 12:00 (B 종료 시각 제외) -> 현재 없음, 다음 없음
        val afterAll = useCase(available, classesOnly, WidgetSizeTier.MEDIUM, kstInstant(2026, 11, 23, 12, 0)) as WidgetSummary.Ready
        assertTrue(afterAll.classSection!!.currentClasses.isEmpty())
        assertTrue(afterAll.classSection!!.nextClasses.isEmpty())
    }

    @Test
    fun preservesAllOverlappingCurrentAndSimultaneousNextClassesAsConflicts() {
        val sub1 = Subject("운영체제-01")
        val sub2 = Subject("컴퓨터구조-01")
        val sub3 = Subject("네트워크-01")
        val sub4 = Subject("데이터베이스-01")
        val cur1 = ClassSession(sub1, DayOfWeek.TUESDAY, "형남 101", LocalTime.of(10, 0), LocalTime.of(11, 30))
        val cur2 = ClassSession(sub2, DayOfWeek.TUESDAY, "형남 102", LocalTime.of(10, 30), LocalTime.of(12, 0))
        val next1 = ClassSession(sub3, DayOfWeek.TUESDAY, "형남 201", LocalTime.of(13, 0), LocalTime.of(14, 0))
        val next2 = ClassSession(sub4, DayOfWeek.TUESDAY, "형남 202", LocalTime.of(13, 0), LocalTime.of(14, 30))

        val available = availableResult(
            timetable = WidgetTimetableCacheData(
                status = WidgetTimetableCacheStatus.READY,
                snapshot = TimetableSnapshot(
                    semester = Semester(2026, "2학기", listOf(sub1, sub2, sub3, sub4)),
                    observations = listOf(cur1, cur2, next1, next2).map(::observation)
                ),
                succeededAt = kstInstant(2026, 11, 24, 9, 0)
            )
        )

        val result = useCase(
            cacheResult = available,
            settingsSnapshot = WidgetDisplaySettingsSnapshot(WidgetDisplaySettings(showClasses = true, showLearning = false)),
            sizeTier = WidgetSizeTier.SMALL,
            now = kstInstant(2026, 11, 24, 10, 45)
        ) as WidgetSummary.Ready

        val classSection = result.classSection!!
        assertEquals(listOf(cur1, cur2), classSection.currentClasses)
        assertEquals(listOf(next1, next2), classSection.nextClasses)
        assertTrue(classSection.hasCurrentConflict)
        assertTrue(classSection.hasNextConflict)
        assertTrue(classSection.hasConflict)
    }

    @Test
    fun filtersLearningItemsToStrict168HourWindowAndReusesStableTieBreakOrder() {
        val now = Instant.parse("2026-11-21T03:00:00Z")
        val subjectA = Subject("소프트웨어공학-01")
        val subjectB = Subject("운영체제-01")

        val expired = learningEntry(1, "a:expired", subjectA, "지난 과제", LearningItemType.ASSIGNMENT, now.minusSeconds(1))
        val exactNow = learningEntry(1, "a:now", subjectA, "정확히 현재 마감", LearningItemType.ASSIGNMENT, now)
        val noDue = learningEntry(1, "a:nodue", subjectA, "마감일 없음", LearningItemType.VIDEO_LECTURE, null)
        val tieSecondCourse = learningEntry(20, "a:1", subjectB, "동률-과목20", LearningItemType.ASSIGNMENT, now.plusSeconds(3600))
        val tieFirstCourseB = learningEntry(10, "b:2", subjectA, "동률-과목10-키b", LearningItemType.VIDEO_LECTURE, now.plusSeconds(3600))
        val tieFirstCourseA = learningEntry(10, "a:1", subjectA, "동률-과목10-키a", LearningItemType.ASSIGNMENT, now.plusSeconds(3600))
        val exact168h = learningEntry(10, "v:168h", subjectA, "정확히 168시간 뒤 영상", LearningItemType.VIDEO_LECTURE, now.plusSeconds(168L * 3600L))
        val over168h = learningEntry(10, "a:over", subjectA, "168시간 초과 과제", LearningItemType.ASSIGNMENT, now.plusSeconds(168L * 3600L + 1L))

        val available = availableResult(
            learning = WidgetLearningCacheData(
                status = WidgetLearningCacheStatus.READY,
                state = LearningState(
                    query = LearningQuery.TODO,
                    status = LearningStatus.READY,
                    entries = listOf(expired, exactNow, noDue, tieSecondCourse, tieFirstCourseB, tieFirstCourseA, exact168h, over168h),
                    succeededAt = now.minusSeconds(600).toEpochMilli()
                ),
                succeededAt = now.minusSeconds(600)
            )
        )

        val result = useCase(
            cacheResult = available,
            settingsSnapshot = WidgetDisplaySettingsSnapshot(WidgetDisplaySettings(showClasses = false, showLearning = true)),
            sizeTier = WidgetSizeTier.LARGE,
            now = now
        ) as WidgetSummary.Ready

        val learning = result.learningSection!!
        assertEquals(4, learning.totalImminentCount)
        assertEquals(0, learning.hiddenCount)
        assertEquals(
            listOf("동률-과목10-키a", "동률-과목10-키b", "동률-과목20", "정확히 168시간 뒤 영상"),
            learning.visibleItems.map { it.item.title }
        )
    }

    @Test
    fun enforcesSizeTierLearningCapsAndHiddenCountsForLearningOnlyAndCombinedLayouts() {
        val now = kstInstant(2026, 11, 23, 9, 30) // 월요일 09:30
        val subject = Subject("자료구조-01")
        val currentSession = ClassSession(subject, DayOfWeek.MONDAY, "정보관 101", LocalTime.of(9, 0), LocalTime.of(10, 30))
        val entries = (1..6).map { index ->
            learningEntry(
                courseId = 100,
                sourceKey = "a:$index",
                subject = subject,
                title = "과제 $index",
                type = LearningItemType.ASSIGNMENT,
                dueAt = now.plusSeconds(index * 3600L)
            )
        }
        val available = availableResult(
            timetable = WidgetTimetableCacheData(
                status = WidgetTimetableCacheStatus.READY,
                snapshot = TimetableSnapshot(
                    semester = Semester(2026, "2학기", listOf(subject)),
                    observations = listOf(observation(currentSession))
                ),
                succeededAt = now.minusSeconds(300)
            ),
            learning = WidgetLearningCacheData(
                status = WidgetLearningCacheStatus.READY,
                state = LearningState(
                    query = LearningQuery.TODO,
                    status = LearningStatus.READY,
                    entries = entries,
                    succeededAt = now.minusSeconds(300).toEpochMilli()
                ),
                succeededAt = now.minusSeconds(300)
            )
        )

        // 학습만 활성화: 소형 1 / 중형 2 / 대형 4
        val learningOnly = WidgetDisplaySettingsSnapshot(WidgetDisplaySettings(showClasses = false, showLearning = true))
        val smallLearningOnly = useCase(available, learningOnly, WidgetSizeTier.SMALL, now) as WidgetSummary.Ready
        val mediumLearningOnly = useCase(available, learningOnly, WidgetSizeTier.MEDIUM, now) as WidgetSummary.Ready
        val largeLearningOnly = useCase(available, learningOnly, WidgetSizeTier.LARGE, now) as WidgetSummary.Ready

        assertNull(smallLearningOnly.classSection)
        assertEquals(1, smallLearningOnly.learningSection!!.visibleItems.size)
        assertEquals(5, smallLearningOnly.learningSection!!.hiddenCount)

        assertEquals(2, mediumLearningOnly.learningSection!!.visibleItems.size)
        assertEquals(4, mediumLearningOnly.learningSection!!.hiddenCount)

        assertEquals(4, largeLearningOnly.learningSection!!.visibleItems.size)
        assertEquals(2, largeLearningOnly.learningSection!!.hiddenCount)

        // 수업+학습 동시 활성화(활성 수업 존재): 수업 영역 우선 확보 후 학습 개수 축소 + '그 외 N개' 계산
        val bothEnabled = WidgetDisplaySettingsSnapshot(WidgetDisplaySettings(showClasses = true, showLearning = true))
        val smallBoth = useCase(available, bothEnabled, WidgetSizeTier.SMALL, now) as WidgetSummary.Ready
        val mediumBoth = useCase(available, bothEnabled, WidgetSizeTier.MEDIUM, now) as WidgetSummary.Ready
        val largeBoth = useCase(available, bothEnabled, WidgetSizeTier.LARGE, now) as WidgetSummary.Ready

        assertEquals(listOf(currentSession), smallBoth.classSection!!.currentClasses)
        assertEquals(0, smallBoth.learningSection!!.visibleItems.size)
        assertEquals(6, smallBoth.learningSection!!.hiddenCount)

        assertEquals(1, mediumBoth.learningSection!!.visibleItems.size)
        assertEquals(5, mediumBoth.learningSection!!.hiddenCount)

        assertEquals(3, largeBoth.learningSection!!.visibleItems.size)
        assertEquals(3, largeBoth.learningSection!!.hiddenCount)
    }

    @Test
    fun distinguishesPartialFailuresStaleCacheAndEnabledOnlyNotCachedOrFailedStates() {
        val originalSyncedAt = kstInstant(2026, 11, 21, 10, 30)
        val evaluationNow = kstInstant(2026, 11, 23, 9, 30)
        val subject = Subject("소프트웨어공학-01")
        val session = ClassSession(subject, DayOfWeek.MONDAY, "정보관 301", LocalTime.of(9, 0), LocalTime.of(10, 30))

        // 1. 시간표는 이전 캐시 유지된 FAILED, 학습은 캐시 없이 FAILED -> 수업은 이전 캐시+성공시각 유지, 경고 표시
        val partialFailure = availableResult(
            timetable = WidgetTimetableCacheData(
                status = WidgetTimetableCacheStatus.FAILED,
                snapshot = TimetableSnapshot(Semester(2026, "2학기", listOf(subject)), listOf(observation(session))),
                succeededAt = originalSyncedAt,
                attemptedAt = evaluationNow
            ),
            learning = WidgetLearningCacheData(
                status = WidgetLearningCacheStatus.FAILED,
                state = null,
                succeededAt = null,
                attemptedAt = evaluationNow
            )
        )
        val combined = useCase(
            cacheResult = partialFailure,
            settingsSnapshot = WidgetDisplaySettingsSnapshot(WidgetDisplaySettings(showClasses = true, showLearning = true)),
            sizeTier = WidgetSizeTier.MEDIUM,
            now = evaluationNow
        ) as WidgetSummary.Ready

        assertTrue(combined.hasSyncWarning)
        assertEquals(originalSyncedAt, combined.lastSucceededAt)
        assertEquals(listOf(session), combined.classSection!!.currentClasses)
        assertEquals(WidgetSectionAvailability.SYNC_FAILED_NO_CACHE, combined.learningSection!!.availability)

        // 2. 학습만 활성화했는데 학습 캐시 없이 실패 -> SYNC_FAILED_NO_CACHE
        val learningOnlyFailed = useCase(
            cacheResult = partialFailure,
            settingsSnapshot = WidgetDisplaySettingsSnapshot(WidgetDisplaySettings(showClasses = false, showLearning = true)),
            sizeTier = WidgetSizeTier.MEDIUM,
            now = evaluationNow
        )
        assertEquals(
            WidgetSummary.ReadFailure(WidgetCacheFailureReason.SYNC_FAILED_NO_CACHE),
            learningOnlyFailed
        )

        // 3. 학습만 활성화했는데 학습만 NOT_CACHED -> 초기 미조회(Empty, isSyncedEmpty = false)
        val learningNotCached = availableResult(
            timetable = WidgetTimetableCacheData(
                status = WidgetTimetableCacheStatus.READY,
                snapshot = TimetableSnapshot(Semester(2026, "2학기", listOf(subject)), listOf(observation(session))),
                succeededAt = originalSyncedAt
            ),
            learning = WidgetLearningCacheData(status = WidgetLearningCacheStatus.NOT_CACHED)
        )
        val emptyNotCached = useCase(
            cacheResult = learningNotCached,
            settingsSnapshot = WidgetDisplaySettingsSnapshot(WidgetDisplaySettings(showClasses = false, showLearning = true)),
            sizeTier = WidgetSizeTier.MEDIUM,
            now = evaluationNow
        ) as WidgetSummary.Empty
        assertFalse(emptyNotCached.isSyncedEmpty)
        assertNull(emptyNotCached.lastSucceededAt)
    }

    private fun availableResult(
        timetable: WidgetTimetableCacheData = WidgetTimetableCacheData(status = WidgetTimetableCacheStatus.NOT_CACHED),
        learning: WidgetLearningCacheData = WidgetLearningCacheData(status = WidgetLearningCacheStatus.NOT_CACHED)
    ): WidgetCacheReadResult.Available = WidgetCacheReadResult.Available(
        WidgetCacheSnapshot(
            scope = defaultScope,
            timetable = timetable,
            learning = learning
        )
    )

    private fun observation(session: ClassSession): TimetableObservation = TimetableObservation(
        subject = session.subject,
        name = session.subject.nameAndSection,
        day = session.dayOfWeek,
        period = "1",
        periodTime = "${session.startTime}~${session.endTime}",
        sourceTime = null,
        classroom = session.classroom,
        session = session
    )

    private fun learningEntry(
        courseId: Int,
        sourceKey: String?,
        subject: Subject,
        title: String,
        type: LearningItemType,
        dueAt: Instant?
    ): LearningEntry = LearningEntry(
        courseId = courseId,
        sourceKey = sourceKey,
        item = LearningItem(
            subject = subject,
            title = title,
            itemType = type,
            dueAt = dueAt
        )
    )

    private fun kstInstant(year: Int, month: Int, day: Int, hour: Int, minute: Int): Instant =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, kst).toInstant()
}
