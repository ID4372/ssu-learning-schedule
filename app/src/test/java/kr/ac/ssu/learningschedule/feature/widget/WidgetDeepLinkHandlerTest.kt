package kr.ac.ssu.learningschedule.feature.widget

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import kr.ac.ssu.learningschedule.app.navigation.WidgetDeepLinkHandler
import kr.ac.ssu.learningschedule.app.navigation.WidgetDeepLinkResolution
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningDeadlineCandidates
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningFailure
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListUiState
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableStorageIdentity
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableClassKey
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableEntry
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableUiState
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetClassTargetRef
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkRequest
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkScope
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkValidation
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSummary
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope
import kr.ac.ssu.learningschedule.feature.widget.domain.usecase.BuildWidgetSummaryUseCase
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiState
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiStateMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetDeepLinkHandlerTest {
    private val sessionA = AuthSession("20260001", 1L)
    private val sessionB = AuthSession("20269999", 2L)
    private val ownerKeyA = CacheScope.ownerKey(sessionA.studentNumber)
    private val ownerKeyB = CacheScope.ownerKey(sessionB.studentNumber)
    private val semester2026Spring = Semester(2026, "1학기")
    private val optionA = SemesterOption(lmsTermId = 101, name = "2026-1", semester = semester2026Spring)
    private val optionB = SemesterOption(lmsTermId = 202, name = "2026-2", semester = Semester(2026, "2학기"))
    private val selectionA = SemesterSelectionState(
        session = sessionA,
        selected = optionA,
        selectionGeneration = 3L
    )

    @Test
    fun buildWidgetSummaryAndMapperPropagateDistinctTargetRefsForSameNameAndConflictClasses() {
        val sameSubject = Subject("자료구조")
        val currentSession1 = ClassSession(sameSubject, DayOfWeek.MONDAY, "정보관 201", LocalTime.of(9, 0), LocalTime.of(10, 30))
        val currentSession2 = ClassSession(sameSubject, DayOfWeek.MONDAY, "정보관 202", LocalTime.of(9, 30), LocalTime.of(11, 0))
        val nextSession = ClassSession(sameSubject, DayOfWeek.MONDAY, "정보관 305", LocalTime.of(13, 0), LocalTime.of(14, 30))
        val snapshot = TimetableSnapshot(
            semester = Semester(2026, "1학기", listOf(sameSubject)),
            observations = listOf(
                TimetableObservation(sameSubject, "자료구조", DayOfWeek.MONDAY, "1,2", "09:00-10:30", "월 09:00-10:30", "정보관 201", currentSession1),
                TimetableObservation(sameSubject, "자료구조", DayOfWeek.MONDAY, "2,3", "09:30-11:00", "월 09:30-11:00", "정보관 202", currentSession2),
                TimetableObservation(sameSubject, "자료구조", DayOfWeek.MONDAY, "5,6", "13:00-14:30", "월 13:00-14:30", "정보관 305", nextSession)
            ),
            storageIdentity = TimetableStorageIdentity(
                snapshotId = "snap-uuid-1",
                observationIds = listOf("obs-cur-1", "obs-cur-2", "obs-next-1")
            )
        )
        val now = Instant.parse("2026-03-09T01:00:00Z") // Mon 10:00 KST
        val cacheResult = WidgetCacheReadResult.Available(
            WidgetCacheSnapshot(
                scope = WidgetVerifiedScope(
                    ownerKey = ownerKeyA,
                    lmsTermId = 101,
                    academicYear = 2026,
                    term = "1학기",
                    selectionGeneration = 3L
                ),
                timetable = WidgetTimetableCacheData(
                    status = WidgetTimetableCacheStatus.READY,
                    snapshot = snapshot,
                    succeededAt = now.minusSeconds(60)
                ),
                learning = WidgetLearningCacheData(
                    status = WidgetLearningCacheStatus.EMPTY,
                    state = LearningState(
                        query = LearningQuery.TODO,
                        status = LearningStatus.EMPTY,
                        entries = emptyList(),
                        succeededAt = now.minusSeconds(60).toEpochMilli()
                    ),
                    succeededAt = now.minusSeconds(60)
                )
            )
        )

        val summary = BuildWidgetSummaryUseCase()(
            cacheResult = cacheResult,
            settingsSnapshot = WidgetDisplaySettingsSnapshot(),
            sizeTier = WidgetSizeTier.MEDIUM,
            now = now
        ) as WidgetSummary.Ready

        val classSection = requireNotNull(summary.classSection)
        assertEquals(2, classSection.currentTargetRefs.size)
        assertEquals(WidgetClassTargetRef("snap-uuid-1", "obs-cur-1"), classSection.currentTargetRefs[0])
        assertEquals(WidgetClassTargetRef("snap-uuid-1", "obs-cur-2"), classSection.currentTargetRefs[1])
        assertEquals(listOf(WidgetClassTargetRef("snap-uuid-1", "obs-next-1")), classSection.nextTargetRefs)

        val uiState = WidgetUiStateMapper.mapSummary(summary) as WidgetUiState.Summary
        val uiClassSection = requireNotNull(uiState.classSection)
        assertEquals(ownerKeyA, uiState.deepLinkScope?.ownerKey)
        assertEquals(101, uiState.deepLinkScope?.lmsTermId)
        assertEquals(2026, uiState.deepLinkScope?.academicYear)
        assertEquals("1학기", uiState.deepLinkScope?.term)
        assertEquals(WidgetClassTargetRef("snap-uuid-1", "obs-cur-1"), uiClassSection.currentClasses[0].targetRef)
        assertEquals(WidgetClassTargetRef("snap-uuid-1", "obs-cur-2"), uiClassSection.currentClasses[1].targetRef)
        assertEquals(WidgetClassTargetRef("snap-uuid-1", "obs-next-1"), uiClassSection.nextClasses[0].targetRef)
        assertNotEquals(uiClassSection.currentClasses[0].targetRef, uiClassSection.nextClasses[0].targetRef)
    }

    @Test
    fun resolveClassDetailOpensCachedMatchEvenWhileLoading() {
        val key1 = sampleKey("snap-1", "obs-1")
        val key2 = sampleKey("snap-1", "obs-2")
        val timetableState = TimetableUiState(
            selection = selectionA,
            loading = true,
            hasSnapshot = true,
            entries = listOf(
                sampleTimetableEntry("자료구조", "정보관 201", key1),
                sampleTimetableEntry("자료구조", "정보관 305", key2)
            )
        )
        val request = WidgetDeepLinkRequest.ClassDetail(
            ownerKey = ownerKeyA,
            lmsTermId = 101,
            academicYear = 2026,
            term = "1학기",
            snapshotId = "snap-1",
            observationId = "obs-2",
            requestId = "req-1"
        )

        val resolution = WidgetDeepLinkHandler.resolve(
            request = request,
            selection = selectionA,
            timetableState = timetableState,
            learningState = LearningListUiState()
        )

        assertEquals(WidgetDeepLinkResolution.OpenClassDetail(key2), resolution)
    }

    @Test
    fun resolveLearningDetailDistinguishesSameTitleItemsByCourseIdAndSourceKey() {
        val entryA = sampleLearningEntry(courseId = 10, sourceKey = "assignment:1", title = "1주차 보고서", type = LearningItemType.ASSIGNMENT)
        val entryB = sampleLearningEntry(courseId = 20, sourceKey = "assignment:1", title = "1주차 보고서", type = LearningItemType.ASSIGNMENT)
        val videoEntry = sampleLearningEntry(courseId = 20, sourceKey = "module-item:77", title = "1주차 보고서", type = LearningItemType.VIDEO_LECTURE)
        val learningState = LearningListUiState(
            selection = selectionA,
            canQuery = true,
            snapshot = LearningState(
                context = SemesterRequestContext(sessionA, 101, 3L, "learning", 1L),
                query = LearningQuery.TODO,
                status = LearningStatus.LOADING,
                entries = listOf(entryA, entryB, videoEntry)
            )
        )

        val assignmentResolution = WidgetDeepLinkHandler.resolve(
            request = WidgetDeepLinkRequest.LearningDetail(ownerKeyA, 101, 20, "assignment:1", "req-a"),
            selection = selectionA,
            timetableState = TimetableUiState(),
            learningState = learningState
        )
        assertEquals(WidgetDeepLinkResolution.OpenLearningDetail(entryB), assignmentResolution)

        val videoResolution = WidgetDeepLinkHandler.resolve(
            request = WidgetDeepLinkRequest.LearningDetail(ownerKeyA, 101, 20, "module-item:77", "req-v"),
            selection = selectionA,
            timetableState = TimetableUiState(),
            learningState = learningState
        )
        assertEquals(WidgetDeepLinkResolution.OpenLearningDetail(videoEntry), videoResolution)
    }

    @Test
    fun resolveLearningListOpensS05WithoutWaitingForCache() {
        val request = WidgetDeepLinkRequest.LearningList(ownerKeyA, 101, "req-list")

        val resolution = WidgetDeepLinkHandler.resolve(
            request = request,
            selection = selectionA,
            timetableState = TimetableUiState(),
            learningState = LearningListUiState()
        )

        assertEquals(WidgetDeepLinkResolution.OpenLearningList, resolution)
    }

    @Test
    fun resolveRejectsAccountMismatchAndSemesterMismatchWithoutAutoSwitch() {
        val request = WidgetDeepLinkRequest.ClassDetail(
            ownerKey = ownerKeyA,
            lmsTermId = 101,
            academicYear = 2026,
            term = "1학기",
            snapshotId = "snap-1",
            observationId = "obs-1",
            requestId = "req-1"
        )

        val wrongAccountSelection = SemesterSelectionState(session = sessionB, selected = optionA)
        assertEquals(false, WidgetDeepLinkHandler.matchesAccountOwner(request, wrongAccountSelection))
        assertEquals(
            WidgetDeepLinkResolution.Rejected(WidgetDeepLinkHandler.ACCOUNT_MISMATCH_NOTICE),
            WidgetDeepLinkHandler.resolve(request, wrongAccountSelection, TimetableUiState(), LearningListUiState())
        )

        val wrongSemesterSelection = SemesterSelectionState(session = sessionA, selected = optionB)
        assertEquals(
            WidgetDeepLinkResolution.Rejected(WidgetDeepLinkHandler.SEMESTER_MISMATCH_NOTICE),
            WidgetDeepLinkHandler.resolve(request, wrongSemesterSelection, TimetableUiState(), LearningListUiState())
        )

        val unboundSemesterSelection = SemesterSelectionState(
            session = sessionA,
            selected = SemesterOption(lmsTermId = 101, name = "2026-1", semester = null)
        )
        assertEquals(
            WidgetDeepLinkResolution.Rejected(WidgetDeepLinkHandler.TIMETABLE_SEMESTER_UNBOUND_NOTICE),
            WidgetDeepLinkHandler.resolve(request, unboundSemesterSelection, TimetableUiState(), LearningListUiState())
        )
    }

    @Test
    fun resolveRequestsTodoRefreshWhenLearningCurrentlyShowsComparisonQuery() {
        val learningState = LearningListUiState(
            selection = selectionA,
            canQuery = true,
            snapshot = LearningState(
                context = SemesterRequestContext(sessionA, 101, 3L, "learning", 1L),
                query = LearningQuery.SUBJECTS_COMPARISON,
                status = LearningStatus.READY,
                entries = emptyList()
            )
        )
        val request = WidgetDeepLinkRequest.LearningDetail(ownerKeyA, 101, 10, "assignment:1", "req-comp")

        val resolution = WidgetDeepLinkHandler.resolve(
            request = request,
            selection = selectionA,
            timetableState = TimetableUiState(),
            learningState = learningState
        )

        assertEquals(WidgetDeepLinkResolution.RequestLearningTodoRefresh, resolution)
    }

    @Test
    fun resolveDistinguishesMissingItemFromUnloadedOrFailedCache() {
        val classRequest = WidgetDeepLinkRequest.ClassDetail(
            ownerKey = ownerKeyA,
            lmsTermId = 101,
            academicYear = 2026,
            term = "1학기",
            snapshotId = "snap-1",
            observationId = "obs-missing",
            requestId = "req-c"
        )
        val loadedTimetable = TimetableUiState(
            selection = selectionA,
            loading = false,
            hasSnapshot = true,
            message = "시간표 조회 완료",
            entries = listOf(sampleTimetableEntry("자료구조", "정보관 201", sampleKey("snap-1", "obs-other")))
        )
        assertEquals(
            WidgetDeepLinkResolution.FallbackToTimetable(WidgetDeepLinkHandler.CLASS_NOT_FOUND_NOTICE),
            WidgetDeepLinkHandler.resolve(classRequest, selectionA, loadedTimetable, LearningListUiState())
        )

        val failedTimetable = TimetableUiState(
            selection = selectionA,
            loading = false,
            hasSnapshot = false,
            message = "네트워크 연결을 확인한 뒤 다시 시도해 주세요."
        )
        assertEquals(
            WidgetDeepLinkResolution.FallbackToTimetable(WidgetDeepLinkHandler.CLASS_NOT_LOADED_NOTICE),
            WidgetDeepLinkHandler.resolve(classRequest, selectionA, failedTimetable, LearningListUiState())
        )

        val learningRequest = WidgetDeepLinkRequest.LearningDetail(ownerKeyA, 101, 10, "assignment:999", "req-l")
        val failedEmptyLearning = LearningListUiState(
            selection = selectionA,
            canQuery = true,
            snapshot = LearningState(
                context = SemesterRequestContext(sessionA, 101, 3L, "learning", 1L),
                query = LearningQuery.TODO,
                status = LearningStatus.FAILED,
                entries = emptyList(),
                failure = LearningFailure.NETWORK
            )
        )
        assertEquals(
            WidgetDeepLinkResolution.FallbackToLearning(WidgetDeepLinkHandler.LEARNING_NOT_LOADED_NOTICE),
            WidgetDeepLinkHandler.resolve(learningRequest, selectionA, TimetableUiState(), failedEmptyLearning)
        )

        val readyLearning = LearningListUiState(
            selection = selectionA,
            canQuery = true,
            snapshot = LearningState(
                context = SemesterRequestContext(sessionA, 101, 3L, "learning", 1L),
                query = LearningQuery.TODO,
                status = LearningStatus.READY,
                entries = listOf(sampleLearningEntry(10, "assignment:1", "다른 과제", LearningItemType.ASSIGNMENT))
            )
        )
        assertEquals(
            WidgetDeepLinkResolution.FallbackToLearning(WidgetDeepLinkHandler.LEARNING_NOT_FOUND_NOTICE),
            WidgetDeepLinkHandler.resolve(learningRequest, selectionA, TimetableUiState(), readyLearning)
        )
    }

    @Test
    fun validationRejectsMalformedInputsAndModelsRedactToString() {
        assertFalse(WidgetDeepLinkValidation.isValidOwnerKey("20260001"))
        assertTrue(WidgetDeepLinkValidation.isValidOwnerKey(ownerKeyA))
        assertFalse(WidgetDeepLinkValidation.isValidTermId(0))
        assertFalse(WidgetDeepLinkValidation.isValidAcademicYear(999))
        assertFalse(WidgetDeepLinkValidation.isValidTerm("계절학기"))
        assertFalse(WidgetDeepLinkValidation.isValidTechnicalId("../etc/passwd"))
        assertFalse(WidgetDeepLinkValidation.isValidCourseId(-1))
        assertFalse(WidgetDeepLinkValidation.isValidLearningSourceKey("https://lms.ssu.ac.kr/1"))
        assertFalse(WidgetDeepLinkValidation.isValidLearningSourceKey("assignment:0"))
        assertTrue(WidgetDeepLinkValidation.isValidLearningSourceKey("assignment:42"))
        assertTrue(WidgetDeepLinkValidation.isValidLearningSourceKey("module-item:7"))
        assertTrue(WidgetDeepLinkValidation.isValidLearningSourceKey("component:3"))

        val scope = WidgetDeepLinkScope(ownerKeyA, 101, 2026, "1학기")
        val target = WidgetClassTargetRef("snap-secret", "obs-secret")
        val req = WidgetDeepLinkRequest.ClassDetail(ownerKeyA, 101, 2026, "1학기", "snap-secret", "obs-secret", "req-1")
        assertFalse(scope.toString().contains(ownerKeyA))
        assertFalse(target.toString().contains("snap-secret"))
        assertFalse(req.toString().contains(ownerKeyA))
        assertFalse(req.toString().contains("obs-secret"))
        assertNotNull(ownerKeyB)
    }

    private fun sampleKey(snapshotId: String, observationId: String): TimetableClassKey {
        return TimetableClassKey(
            session = sessionA,
            termId = 101,
            generation = 3L,
            year = 2026,
            term = "1학기",
            snapshotId = snapshotId,
            observationId = observationId
        )
    }

    private fun sampleTimetableEntry(title: String, room: String, key: TimetableClassKey): TimetableEntry {
        val subject = Subject(title)
        val session = ClassSession(subject, DayOfWeek.MONDAY, room, LocalTime.of(9, 0), LocalTime.of(10, 30))
        val observation = TimetableObservation(
            subject = subject,
            name = title,
            day = DayOfWeek.MONDAY,
            period = "1,2",
            periodTime = "09:00-10:30",
            sourceTime = "월 09:00-10:30",
            classroom = room,
            session = session
        )
        return TimetableEntry(observation = observation, key = key)
    }

    private fun sampleLearningEntry(
        courseId: Int,
        sourceKey: String,
        title: String,
        type: LearningItemType
    ): LearningEntry {
        val subject = Subject("과목-$courseId")
        val dueAt = Instant.parse("2026-03-10T14:59:00Z")
        return LearningEntry(
            courseId = courseId,
            sourceKey = sourceKey,
            item = LearningItem(
                subject = subject,
                title = title,
                itemType = type,
                dueAt = dueAt,
                lmsItemUrl = null
            ),
            deadlines = LearningDeadlineCandidates(dueAt = dueAt.toString())
        )
    }
}
