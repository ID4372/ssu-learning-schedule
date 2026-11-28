package kr.ac.ssu.learningschedule.feature.learning

import androidx.lifecycle.viewModelScope
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthBarCalculator
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthStatus
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.account.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LearningListPresentationTest {
    private val now = Instant.parse("2026-11-21T00:00:00Z")
    private val session = AuthSession("synthetic", 1)
    private val selection = SemesterSelectionState(session, SemesterOption(11, "합성 학기 A"), selectionGeneration = 1)
    private val auth = AuthState(session = session)
    private val context = SemesterRequestContext(session, 11, 1, "learning", 1)
    private fun row(course: Int, key: String?, type: LearningItemType = LearningItemType.ASSIGNMENT,
        due: Instant? = now, title: String = "동일 제목") = LearningEntry(course, key,
        LearningItem(Subject("합성 과목 $course"), title, type, dueAt = due))
    private val rows = listOf(row(10, "assignment:1"), row(10, "module-item:1", LearningItemType.VIDEO_LECTURE),
        row(20, "assignment:1"), row(20, "module-item:1", LearningItemType.VIDEO_LECTURE))
    private fun filters(course: Int? = null, type: LearningItemType? = null) =
        LearningFilters(session, 11, 1, course, type)
    private fun snapshot(entries: List<LearningEntry> = rows, status: LearningStatus = LearningStatus.READY,
        failure: LearningFailure? = null) = LearningState(context, status = status, entries = entries,
        failure = failure, succeededAt = 1000, attemptedAt = 2000, courseSucceededAt = mapOf(10 to 1000))

    @Test fun coursesWithoutAssignmentsRemainInTheScopedCatalog() {
        val source = LearningState(context, status = LearningStatus.EMPTY,
            courseCatalog = listOf(LearningCourseSummary(77, "마감 없는 강좌")))
        val state = learningListState(source, selection, auth, filters(), now)
        assertEquals(listOf(77), state.courses.map { it.id })
        assertTrue(state.entries.isEmpty())
        assertTrue(learningListState(source, selection.copy(selectionGeneration = 2), auth, filters(), now).courses.isEmpty())
    }

    @Test fun allNineCourseAndTypeCombinationsIntersectWithoutMutatingSource() {
        val source = snapshot()
        for (course in listOf(null, 10, 20)) {
            for (type in listOf(null, LearningItemType.ASSIGNMENT, LearningItemType.VIDEO_LECTURE)) {
                val state = learningListState(source, selection, auth, filters(course, type), now)
                assertEquals(rows.filter { (course == null || it.courseId == course) &&
                    (type == null || it.item.itemType == type) }, state.entries)
                assertSame(source, state.snapshot)
                assertEquals(2, state.courses.size)
            }
        }
    }

    @Test fun sortDelegatesToM23AndOnlyAuthoritativeDuplicateIdentitiesCollapse() {
        val unknown = row(10, "assignment:5", due = null)
        val expired = row(10, "assignment:4", due = now.minusSeconds(1))
        val later = row(10, "assignment:3", due = now.plusSeconds(60))
        val edge = row(10, "assignment:2")
        val anonymous = row(10, null)
        val source = snapshot(listOf(unknown, expired, later, edge, edge, anonymous, anonymous))
        val state = learningListState(source, selection, auth, filters(), now)
        assertEquals(listOf(anonymous, anonymous, edge, later, expired, unknown), state.entries)
        assertEquals(7, source.entries.size)
        assertEquals("2026-11-21 09:00:00", formatLearningDeadlineKst(now))
    }

    @Test fun loadingEmptyFilterEmptyPartialAndEveryFailureStayDistinctAndKeepMetadata() {
        for (status in LearningStatus.entries) {
            val source = snapshot(status = status)
            val state = learningListState(source, selection, auth, filters(), now)
            assertEquals(status, state.snapshot.status)
            assertEquals(1000L, state.snapshot.succeededAt)
            assertEquals(4, state.entries.size)
        }
        val empty = learningListState(snapshot(emptyList(), LearningStatus.EMPTY), selection, auth, filters(), now)
        assertTrue(learningStatusMessage(empty).contains("정상 0건"))
        for (failure in LearningFailure.entries.filter { it != LearningFailure.EXPIRED }) {
            val state = learningListState(snapshot(status = LearningStatus.FAILED, failure = failure),
                selection, auth, filters(), now)
            assertEquals(failure, state.snapshot.failure)
            assertEquals(4, state.entries.size)
            assertFalse(learningStatusMessage(state).contains("정상 0건"))
        }
        val filtered = learningListState(snapshot(listOf(rows.first())), selection, auth,
            filters(10, LearningItemType.VIDEO_LECTURE), now)
        assertTrue(filtered.entries.isEmpty())
        assertTrue(filtered.snapshot.entries.isNotEmpty())
    }

    @Test fun wrongSemesterOldGenerationSavingLogoutAndDifferentAccountCannotRenderRows() {
        val source = snapshot()
        val alternatives = listOf(selection.copy(selected = SemesterOption(22, "B"), selectionGeneration = 2),
            selection.copy(selectionGeneration = 3), selection.copy(isSaving = true), selection.copy(selected = null),
            selection.copy(session = AuthSession("other", 2)))
        for (other in alternatives) {
            val state = learningListState(source, other, auth, filters(10), now)
            assertTrue(state.entries.isEmpty())
            assertNull(state.snapshot.succeededAt)
            assertNull(state.courseId)
        }
        assertTrue(learningListState(source, selection, AuthState(), filters(), now).entries.isEmpty())
        val expired = learningListState(source, selection, AuthState(failure = AuthFailure.EXPIRED), filters(), now)
        assertTrue(expired.expired)
        assertTrue(learningStatusMessage(expired).contains("다시 로그인"))
    }

    @Test fun modelFiltersAreLocalAndRemovedCourseDoesNotReappearAsSelection() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = FakeLearning(snapshot())
        val semesters = FakeSemesters(selection)
        val authentication = FakeAuth(auth)
        val model = LearningListViewModel(repository, semesters, authentication)
        try {
            runCurrent()
            assertEquals(1, repository.calls)
            for (course in listOf(null, 10, 20)) {
                for (type in listOf(null, LearningItemType.ASSIGNMENT, LearningItemType.VIDEO_LECTURE)) {
                    model.selectCourse(course); model.selectType(type); runCurrent()
                }
            }
            assertEquals(1, repository.calls)
            model.selectCourse(20); runCurrent()
            repository.state.value = snapshot(rows.filter { it.courseId == 10 }); runCurrent()
            assertNull(model.currentState().courseId)
            repository.state.value = snapshot(); runCurrent()
            assertNull(model.currentState().courseId)
            semesters.state.value = selection.copy(selected = SemesterOption(22, "B"), selectionGeneration = 2)
            assertTrue(model.currentState().entries.isEmpty()) // before scheduled combine runs
            runCurrent()
            assertNull(model.currentState().type)
            assertEquals(2, repository.calls)
            semesters.state.value = selection.copy(selectionGeneration = 3); runCurrent()
            assertTrue(model.currentState().entries.isEmpty())
            assertEquals(3, repository.calls)
            authentication.state.value = AuthState(); runCurrent()
            assertTrue(model.currentState().entries.isEmpty())
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun shortKstDeadlineAndRemainingTimeLabelsHandleAllBoundaries() {
        // 2026-11-21T00:00:00Z == 2026-11-21 09:00 KST
        assertEquals("11/21 09:00", formatLearningDeadlineShortKst(now))
        // Midnight rollover into next day in KST: 2026-11-21T15:30:00Z == 2026-11-22 00:30 KST
        assertEquals("11/22 00:30", formatLearningDeadlineShortKst(Instant.parse("2026-11-21T15:30:00Z")))

        assertEquals("", formatRemainingTimeLabel(null))
        assertEquals("", formatRemainingTimeLabel(Duration.ofSeconds(-1)))
        assertEquals("0분 남음", formatRemainingTimeLabel(Duration.ZERO))
        assertEquals("1분 미만 남음", formatRemainingTimeLabel(Duration.ofSeconds(30)))
        assertEquals("45분 남음", formatRemainingTimeLabel(Duration.ofMinutes(45)))
        assertEquals("8시간 남음", formatRemainingTimeLabel(Duration.ofHours(8)))
        assertEquals("24시간 남음", formatRemainingTimeLabel(Duration.ofHours(24)))
        assertEquals("1일 남음", formatRemainingTimeLabel(Duration.ofHours(24).plusMinutes(1)))
        assertEquals("2일 남음", formatRemainingTimeLabel(Duration.ofHours(48)))
        assertEquals("3일 남음", formatRemainingTimeLabel(Duration.ofHours(72)))
        assertEquals("7일 남음", formatRemainingTimeLabel(Duration.ofHours(168)))
    }

    @Test fun deadlineHealthBarBoundariesAndCustomPolicyDoNotAlterLearningQueryScope() {
        val defaultPolicy = DeadlineHealthBarPolicy.DEFAULT
        val atZero = DeadlineHealthBarCalculator.evaluate(now, now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.URGENT, atZero.status)
        assertEquals(0f, atZero.remainingRatio!!, 0.0001f)
        assertTrue(atZero.shouldRenderBar)

        val at24h = DeadlineHealthBarCalculator.evaluate(now.plus(Duration.ofHours(24)), now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.URGENT, at24h.status)
        assertEquals(24f / 168f, at24h.remainingRatio!!, 0.001f)

        val over24h = DeadlineHealthBarCalculator.evaluate(now.plus(Duration.ofHours(24)).plusSeconds(1), now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.WARNING, over24h.status)

        val at72h = DeadlineHealthBarCalculator.evaluate(now.plus(Duration.ofHours(72)), now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.WARNING, at72h.status)
        assertEquals(72f / 168f, at72h.remainingRatio!!, 0.001f)

        val over72h = DeadlineHealthBarCalculator.evaluate(now.plus(Duration.ofHours(72)).plusSeconds(1), now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.SAFE, over72h.status)

        val at168h = DeadlineHealthBarCalculator.evaluate(now.plus(Duration.ofHours(168)), now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.SAFE, at168h.status)
        assertEquals(1f, at168h.remainingRatio!!, 0.0001f)

        val pastDue = DeadlineHealthBarCalculator.evaluate(now.minusSeconds(1), now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.PAST_DUE, pastDue.status)

        val noDeadline = DeadlineHealthBarCalculator.evaluate(null, now, defaultPolicy)
        assertEquals(DeadlineHealthStatus.NO_DEADLINE, noDeadline.status)
        assertFalse(noDeadline.shouldRenderBar)
        assertNull(noDeadline.remainingRatio)

        // Custom S08 policy (e.g. 12h / 48h / 240h) changes status & ratio immediately
        val customPolicy = DeadlineHealthBarPolicy(urgentThresholdHours = 12, warningThresholdHours = 48, maxDurationHours = 240)
        val at18hCustom = DeadlineHealthBarCalculator.evaluate(now.plus(Duration.ofHours(18)), now, customPolicy)
        assertEquals(DeadlineHealthStatus.WARNING, at18hCustom.status)
        assertEquals(18f / 240f, at18hCustom.remainingRatio!!, 0.001f)

        // Entries beyond 168h remain present in learningListState regardless of health bar maxDurationHours
        val farFuture = row(10, "assignment:99", due = now.plus(Duration.ofHours(300)), title = "장기 프로젝트")
        val state = learningListState(snapshot(listOf(farFuture)), selection, auth, filters(), now)
        assertEquals(1, state.entries.size)
        assertEquals("장기 프로젝트", state.entries.single().item.title)
    }

    @Test fun duplicateTitlesWithDistinctKeysOrCoursesAreNeverCollapsed() {
        val a = row(10, "assignment:1", title = "동일 제목 보고서")
        val b = row(10, "assignment:2", title = "동일 제목 보고서")
        val c = row(20, "assignment:1", title = "동일 제목 보고서")
        val state = learningListState(snapshot(listOf(a, b, c)), selection, auth, filters(), now)
        assertEquals(3, state.entries.size)
    }

    private class FakeLearning(initial: LearningState) : LearningRepository {
        override val state = MutableStateFlow(initial)
        var calls = 0
        override suspend fun refresh(query: LearningQuery) { calls++ }
    }
    private class FakeAuth(initial: AuthState) : AuthRepository {
        override val state = MutableStateFlow(initial)
        override fun login(studentNumber: String, password: String) = Unit
        override fun logout() = Unit
        override fun expire(expectedGeneration: Long) = Unit
    }
    private class FakeSemesters(initial: SemesterSelectionState) : SemesterRepository {
        override val state = MutableStateFlow(initial)
        override suspend fun refresh() = Unit
        override suspend fun select(option: SemesterOption) = Unit
        override suspend fun bindTimetableSemester(expected: SemesterSelectionState, semester: Semester) = Unit
        override suspend fun beginRequest(scope: String): SemesterRequestContext? = null
        override suspend fun commitIfCurrent(context: SemesterRequestContext, commit: suspend () -> Unit) = false
    }
}
