package kr.ac.ssu.learningschedule.feature.learning

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.account.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.*
import kr.ac.ssu.learningschedule.feature.learning.presentation.detail.*
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.*
import kr.ac.ssu.learningschedule.app.home.presentation.homeLearningEntries
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LearningDetailTest {
    private val session = AuthSession("synthetic", 1)
    private val semester = SemesterSelectionState(session, SemesterOption(11, "합성 학기"), selectionGeneration = 1)
    private val context = SemesterRequestContext(session, 11, 1, "learning", 1)
    private val authState = AuthState(session = session)
    private val now = Instant.parse("2026-11-21T00:00:00Z")
    private fun entry(course: Int = 10, key: String? = "assignment:7", url: String? =
        "https://canvas.ssu.ac.kr/courses/$course/assignments/7", type: LearningItemType = LearningItemType.ASSIGNMENT) =
        LearningEntry(course, key, LearningItem(Subject("동명 과목"), "동명 항목", type, now, url))
    private fun snapshot(rows: List<LearningEntry>, status: LearningStatus = LearningStatus.READY,
        failure: LearningFailure? = null) = LearningState(context, status = status, entries = rows,
        failure = failure, succeededAt = 100, courseSucceededAt = mapOf(10 to 80))
    private fun current(state: LearningState, selection: SemesterSelectionState = semester,
        auth: AuthState = authState) = learningListState(state, selection, auth, LearningFilters(), now)
    private fun choice(key: String = "assignment:7", course: Int = 10) =
        LearningDetailSelection("opaque", session, 11, 1, LearningQuery.TODO, course, key, LearningOrigin.LEARNING)

    @Test fun sourceNamespacesAndCoursesSelectExactEntryDespiteEqualTitles() {
        val a = entry()
        val b = entry(20)
        val video = entry(key = "module-item:7", type = LearningItemType.VIDEO_LECTURE,
            url = "https://canvas.ssu.ac.kr/courses/10/modules/items/7")
        val component = entry(key = "component:7", type = LearningItemType.VIDEO_LECTURE)
        val state = current(snapshot(listOf(b, video, component, a)))
        assertSame(a, learningDetailState(state, choice()).entry)
        assertSame(b, learningDetailState(state, choice(course = 20)).entry)
        assertSame(video, learningDetailState(state, choice("module-item:7")).entry)
        assertSame(component, learningDetailState(state, choice("component:7")).entry)
        assertTrue(learningDetailState(state, choice("module-item:7")).link is LearningItemLink.Available)
    }

    @Test fun commonsVideoModuleLinkRequiresReadySnapshotAndCurrentScope() {
        val row = entry(key = "module-item:7", type = LearningItemType.VIDEO_LECTURE,
            url = "https://commons.ssu.ac.kr/em/example?token=synthetic")
        val selected = choice("module-item:7")
        val ready = learningDetailState(current(snapshot(listOf(row))), selected)
        assertEquals("https://canvas.ssu.ac.kr/courses/10/modules/items/7",
            (ready.link as LearningItemLink.Available).url)
        for (status in listOf(LearningStatus.LOADING, LearningStatus.PARTIAL, LearningStatus.FAILED)) {
            assertTrue(learningDetailState(current(snapshot(listOf(row), status)), selected).link is LearningItemLink.Unavailable)
        }
        assertTrue(learningDetailState(current(snapshot(listOf(row)),
            semester.copy(selectionGeneration = 2)), selected).link is LearningItemLink.Unavailable)
        assertTrue(learningDetailState(current(snapshot(listOf(row)), auth = AuthState()), selected)
            .link is LearningItemLink.Unavailable)
    }

    @Test fun duplicateMembershipUnknownChoiceAndScopeChangesNeverReturnAnItem() {
        val row = entry()
        assertNull(learningDetailState(current(snapshot(listOf(row, row))), choice()).entry)
        assertNull(learningDetailState(current(snapshot(listOf(row))), null).entry)
        val alternatives = listOf(semester.copy(selectionGeneration = 3), semester.copy(isSaving = true),
            semester.copy(selected = SemesterOption(22, "B")), semester.copy(selected = null),
            semester.copy(session = AuthSession("different", 2)))
        for (scope in alternatives) {
            val resolved = learningDetailState(current(snapshot(listOf(row)), scope), choice())
            assertNull(resolved.entry)
            assertTrue(resolved.link is LearningItemLink.Unavailable)
        }
        assertNull(learningDetailState(current(snapshot(listOf(row)), auth = AuthState()), choice()).entry)
    }

    @Test fun refreshSequenceIsNotIdentityAndUpdatedUrlIsResolvedAgain() {
        val row = entry(url = "https://canvas.ssu.ac.kr/courses/10/assignments/7")
        val state = LearningState(context.copy(scope = "learning-cache", sequence = 99), entries = listOf(row))
        assertSame(row, learningDetailState(current(state), choice()).entry)
        val changed = entry(url = "https://untrusted.example/courses/10/assignments/7")
        assertTrue(learningDetailState(current(snapshot(listOf(changed))), choice()).link is LearningItemLink.Unavailable)
        val comparison = LearningState(context, LearningQuery.SUBJECTS_COMPARISON, entries = listOf(row))
        assertNull(learningDetailState(current(comparison), choice()).entry)
    }

    @Test fun failureKeepsContentAndCourseClockButEmptySuccessDoesNotImplyCompletion() {
        val row = entry()
        for (status in listOf(LearningStatus.LOADING, LearningStatus.FAILED, LearningStatus.PARTIAL)) {
            val detail = learningDetailState(current(snapshot(listOf(row), status)), choice())
            assertSame(row, detail.entry)
            assertEquals(80L, detail.snapshot.courseSucceededAt[10])
            assertEquals(status != LearningStatus.LOADING, detail.canRefresh)
        }
        val empty = learningDetailState(current(snapshot(emptyList(), LearningStatus.EMPTY)), choice())
        assertNull(empty.entry)
        assertTrue(empty.message.contains("현재 조회 범위"))
        assertFalse(empty.message.contains("완료"))
        val failed = learningDetailState(current(snapshot(emptyList(), LearningStatus.FAILED, LearningFailure.NETWORK)), choice())
        assertTrue(failed.message.contains("갱신하지 못"))
    }

    @Test fun mapperAggregateConflictDisablesLaunchingWithoutHidingTheItem() {
        val row = entry()
        val state = LearningState(context, entries = listOf(row), duplicateItems = 1, rejectedItems = 1)
        val detail = learningDetailState(current(state), choice())
        assertSame(row, detail.entry)
        assertTrue(detail.link is LearningItemLink.Unavailable)
    }

    @Test fun authoritativeKeyValidationRejectsMissingSentinelsAndWrongNamespaces() {
        for (key in listOf(null, "", "assignment:0", "assignment:-1", "assignment:bad", "assignment:1:2", "component:7")) {
            assertFalse(validLearningIdentity(entry(key = key)))
        }
        assertFalse(validLearningIdentity(entry(course = 0)))
        assertTrue(validLearningIdentity(entry()))
        assertTrue(validLearningIdentity(entry(key = "component:7", type = LearningItemType.VIDEO_LECTURE)))
    }

    @Test fun urlPolicyPreservesOriginalOnlyWhenBoundToSourceCourseAndItem() {
        val resolver = ResolveLearningItemLinkUseCase()
        val row = entry()
        assertEquals(row.item.lmsItemUrl, (resolver(row) as LearningItemLink.Available).url)
        assertTrue(resolver(entry(url = "https://canvas.ssu.ac.kr:443/courses/10/assignments/7")) is LearningItemLink.Available)
        for (raw in listOf(null, "http://canvas.ssu.ac.kr/courses/10/assignments/7",
            "https://canvas.ssu.ac.kr.evil.example/courses/10/assignments/7",
            "https://evil@canvas.ssu.ac.kr/courses/10/assignments/7",
            "https://canvas.ssu.ac.kr:444/courses/10/assignments/7",
            "https://canvas.ssu.ac.kr/courses/20/assignments/7",
            "https://canvas.ssu.ac.kr/courses/10/assignments/8",
            "https://canvas.ssu.ac.kr/courses/10",
            "https://canvas.ssu.ac.kr/courses/10/assignments/7?access_token=synthetic",
            "https://canvas.ssu.ac.kr/courses/10/assignments/7#fragment",
            "https://canvas.ssu.ac.kr/courses/10/assignments/%37",
            "https://canvas.ssu.ac.kr/courses/10/assignments/../assignments/7",
            "https://canvas.ssu.ac.kr//courses/10/assignments/7",
            " https://canvas.ssu.ac.kr/courses/10/assignments/7",
            "https://canvas.ssu.ac.kr/courses/10/assignments/7\n",
            "https://canvas.ssu.ac.kr\\evil/courses/10/assignments/7",
            "/courses/10/assignments/7", "javascript:alert(1)", "intent://synthetic", "file:///synthetic")) {
            assertTrue("synthetic URL rejected", resolver(entry(url = raw)) is LearningItemLink.Unavailable)
        }
        assertTrue(resolver(null) is LearningItemLink.Unavailable)
        assertTrue(resolver(entry(key = null)) is LearningItemLink.Unavailable)
    }

    @Test fun missingItemUrlNeverFallsBackToSubjectUrlAndUnverifiedVideoIsBlocked() {
        val subject = Subject("합성 과목", lmsCourseUrl = "https://canvas.ssu.ac.kr/courses/10")
        val missing = LearningEntry(10, "assignment:7", LearningItem(subject, "합성 과제", LearningItemType.ASSIGNMENT))
        assertTrue(ResolveLearningItemLinkUseCase()(missing) is LearningItemLink.Unavailable)
        assertTrue(ResolveLearningItemLinkUseCase()(entry(type = LearningItemType.VIDEO_LECTURE, key = "component:7",
            url = "https://commons.ssu.ac.kr/synthetic")) is LearningItemLink.Unavailable)
    }

    @Test fun homePreviewUsesUnfilteredUpcomingSnapshotWithExplicitCapAndBoundary() {
        val base = entry()
        val rows = listOf(-1L, 0L, 10L, 20L, 30L).mapIndexed { index, seconds ->
            LearningEntry(10, "assignment:${index + 1}", base.item.copy(dueAt = now.plusSeconds(seconds)))
        } + LearningEntry(10, "assignment:9", base.item.copy(dueAt = null))
        val filtered = current(snapshot(rows)).copy(entries = emptyList(), type = LearningItemType.VIDEO_LECTURE)
        assertEquals(listOf("assignment:2", "assignment:3", "assignment:4"),
            homeLearningEntries(filtered, now).map { it.sourceKey })
    }

    @Test fun restoredTargetAbsentFromSuccessfulQueryShowsNotFoundInsteadOfLosingIntent() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val row = entry()
        val repository = FakeLearning(snapshot(listOf(row)))
        val list = LearningListViewModel(repository, FakeSemesters(semester), FakeAuth(authState))
        val saved = SavedStateHandle()
        val original = LearningDetailViewModel(list, saved)
        val recreated = LearningDetailViewModel(list, saved)
        try {
            runCurrent()
            original.select(row, LearningOrigin.HOME)
            repository.state.value = snapshot(emptyList(), LearningStatus.EMPTY)
            val token = requireNotNull(recreated.restore())
            assertNull(recreated.currentState(token).entry)
            assertTrue(recreated.currentState(token).message.contains("현재 조회 범위"))
        } finally {
            original.viewModelScope.cancel(); recreated.viewModelScope.cancel(); list.viewModelScope.cancel(); Dispatchers.resetMain()
        }
    }

    @Test fun modelRevalidatesClickSynchronouslyAndKeepsFiltersIndependent() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val row = entry()
        val repository = FakeLearning(snapshot(listOf(row)))
        val semesters = FakeSemesters(semester)
        val auth = FakeAuth(authState)
        val list = LearningListViewModel(repository, semesters, auth)
        val detail = LearningDetailViewModel(list)
        try {
            runCurrent()
            val token = requireNotNull(detail.select(row, LearningOrigin.HOME))
            list.selectType(LearningItemType.VIDEO_LECTURE); runCurrent()
            assertSame(row, detail.currentState(token).entry)
            assertTrue(detail.linkForClick(token) is LearningItemLink.Available)
            assertNull(detail.currentState("forged").entry)
            val replaced = entry()
            repository.state.value = snapshot(listOf(replaced))
            assertNull(detail.select(row, LearningOrigin.HOME))
            assertSame(replaced, detail.currentState(token).entry)
            semesters.state.value = semester.copy(selectionGeneration = 3)
            assertTrue(detail.linkForClick(token) is LearningItemLink.Unavailable) // before combine runs
            detail.restore()
            assertNull(detail.currentState(token).selection)
        } finally { detail.viewModelScope.cancel(); list.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun savedPurposeNeedsSameAuthenticatedOwnerAndTermAndExplicitClearRemovesIt() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val row = entry()
        val repository = FakeLearning(snapshot(listOf(row)))
        val semesters = FakeSemesters(semester)
        val auth = FakeAuth(authState)
        val list = LearningListViewModel(repository, semesters, auth)
        val saved = SavedStateHandle()
        val first = LearningDetailViewModel(list, saved)
        val recreated = LearningDetailViewModel(list, saved)
        try {
            runCurrent()
            val old = requireNotNull(first.select(row, LearningOrigin.LEARNING))
            val restored = requireNotNull(recreated.restore())
            assertNotEquals(old, restored)
            assertEquals(LearningOrigin.LEARNING, recreated.currentState(restored).selection?.origin)
            assertFalse(saved.keys().any { saved.get<Any>(it) == row.item.lmsItemUrl })
            auth.state.value = AuthState(failure = AuthFailure.EXPIRED)
            assertTrue(recreated.linkForClick(restored) is LearningItemLink.Unavailable)
            assertNull(recreated.restore())
            val newSession = AuthSession("synthetic", 3)
            auth.state.value = AuthState(session = newSession)
            semesters.state.value = semester.copy(session = newSession, selectionGeneration = 5)
            repository.state.value = LearningState(context.copy(session = newSession, selectionGeneration = 5), entries = listOf(row))
            val reauthenticated = requireNotNull(recreated.restore())
            assertNotEquals(restored, reauthenticated)
            assertSame(row, recreated.currentState(reauthenticated).entry)
            recreated.clear()
            assertTrue(saved.keys().isEmpty())
            assertNull(recreated.restore())
            first.select(row, LearningOrigin.HOME)
            val other = AuthSession("other", 4)
            auth.state.value = AuthState(session = other)
            semesters.state.value = semester.copy(session = other)
            assertNull(recreated.restore())
            assertTrue(saved.keys().isEmpty())
        } finally {
            first.viewModelScope.cancel(); recreated.viewModelScope.cancel(); list.viewModelScope.cancel(); Dispatchers.resetMain()
        }
    }

    private class FakeLearning(initial: LearningState) : LearningRepository {
        override val state = MutableStateFlow(initial)
        override suspend fun refresh(query: LearningQuery) = Unit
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
