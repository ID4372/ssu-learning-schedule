package kr.ac.ssu.learningschedule.feature.learning

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.account.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.data.remote.*
import kr.ac.ssu.learningschedule.feature.learning.data.repository.LearningRepositoryImpl
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.presentation.detail.*
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LearningQuerySwitchTest {
    private val sessionA = AuthSession("synthetic-A", 1)
    private val sessionB = AuthSession("synthetic-B", 2)
    private val termA = SemesterOption(11, "합성 학기 A")
    private val termB = SemesterOption(22, "합성 학기 B")
    private val selectionA1 = SemesterSelectionState(sessionA, termA, selectionGeneration = 1)
    private val authA = AuthState(AuthStatus.AUTHENTICATED, 1, sessionA)

    private fun context(
        session: AuthSession = sessionA,
        termId: Int = 11,
        generation: Long = 1,
        sequence: Long = 1
    ) = SemesterRequestContext(session, termId, generation, "learning", sequence)

    private fun entry(course: Int = 10, key: String = "assignment:1", title: String = "합성 과제") =
        LearningEntry(
            course,
            key,
            LearningItem(
                Subject("합성 과목 $course"),
                title,
                LearningItemType.ASSIGNMENT,
                Instant.parse("2026-11-30T00:00:00Z"),
                "https://canvas.ssu.ac.kr/courses/$course/assignments/1"
            )
        )

    private class GateCall(val query: LearningQuery, val gate: CompletableDeferred<Unit> = CompletableDeferred())

    private class ControlledLearningRepository(
        private val semesters: FakeSemesters,
        private val auth: FakeAuth,
        initial: LearningState = LearningState()
    ) : LearningRepository {
        override val state = MutableStateFlow(initial)
        val started = mutableListOf<GateCall>()
        var activeCount = 0
        var maxConcurrent = 0
        private var seq = 0L
        var nextResult: (LearningQuery, SemesterRequestContext) -> LearningState = { query, ctx ->
            LearningState(ctx, query, LearningStatus.READY, listOf(
                LearningEntry(
                    10,
                    "assignment:1",
                    LearningItem(Subject("합성 과목"), "항목-$query", LearningItemType.ASSIGNMENT)
                )
            ))
        }

        override suspend fun refresh(query: LearningQuery) {
            val session = auth.state.value.session ?: return
            val sel = semesters.state.value
            val termId = sel.selected?.lmsTermId ?: return
            val ctx = SemesterRequestContext(session, termId, sel.selectionGeneration, "learning", ++seq)
            val call = GateCall(query)
            started += call
            activeCount++
            if (activeCount > maxConcurrent) maxConcurrent = activeCount
            state.value = LearningState(ctx, query, LearningStatus.LOADING)
            try {
                call.gate.await()
                if (auth.state.value.session == session &&
                    semesters.state.value.session == session &&
                    semesters.state.value.selected?.lmsTermId == termId &&
                    semesters.state.value.selectionGeneration == sel.selectionGeneration
                ) {
                    state.value = nextResult(query, ctx)
                }
            } finally {
                activeCount--
            }
        }
    }

    private class FakeAuth(initial: AuthState) : AuthRepository {
        override val state = MutableStateFlow(initial)
        override fun login(studentNumber: String, password: String) = Unit
        override fun logout() { state.value = AuthState() }
        override fun expire(expectedGeneration: Long) {
            if (state.value.session?.generation == expectedGeneration) {
                state.value = AuthState(failure = AuthFailure.EXPIRED)
            }
        }
    }

    private class FakeSemesters(
        initial: SemesterSelectionState,
        private val auth: FakeAuth? = null
    ) : SemesterRepository {
        override val state = MutableStateFlow(initial)
        private var sequence = 0L
        override suspend fun refresh() = Unit
        override suspend fun select(option: SemesterOption) {
            state.value = state.value.copy(
                selected = option,
                selectionGeneration = state.value.selectionGeneration + 1
            )
        }
        override suspend fun bindTimetableSemester(expected: SemesterSelectionState, semester: Semester) = Unit
        override suspend fun beginRequest(scope: String): SemesterRequestContext? {
            val session = auth?.state?.value?.session ?: state.value.session ?: return null
            val sel = state.value
            if (sel.session != session || sel.isSaving || sel.selected?.isSelectable != true) return null
            return SemesterRequestContext(session, sel.selected.lmsTermId, sel.selectionGeneration, scope, ++sequence)
        }
        override suspend fun commitIfCurrent(context: SemesterRequestContext, commit: suspend () -> Unit): Boolean {
            val session = auth?.state?.value?.session ?: state.value.session
            val sel = state.value
            if (session != context.session || sel.session != context.session ||
                sel.selected?.lmsTermId != context.termId ||
                sel.selectionGeneration != context.selectionGeneration ||
                context.sequence != sequence || sel.isSaving
            ) return false
            commit()
            return true
        }
    }

    @Test fun comparisonRequestedDuringTodoRunsAfterTodoCompletes() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            assertEquals(listOf(LearningQuery.TODO), repo.started.map { it.query })

            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()
            // Must not run in parallel with in-flight TODO; UI exposes pending query
            assertEquals(1, repo.started.size)
            assertEquals(1, repo.maxConcurrent)
            assertEquals(LearningQuery.SUBJECTS_COMPARISON, model.currentState().pendingQuery)
            assertTrue(learningStatusMessage(model.currentState()).contains("추가 강좌 비교 조회 대기 중"))

            repo.started[0].gate.complete(Unit)
            runCurrent()
            assertEquals(
                listOf(LearningQuery.TODO, LearningQuery.SUBJECTS_COMPARISON),
                repo.started.map { it.query }
            )
            assertNull(model.currentState().pendingQuery)
            assertEquals(1, repo.maxConcurrent)

            repo.started[1].gate.complete(Unit)
            runCurrent()
            assertEquals(LearningQuery.SUBJECTS_COMPARISON, model.currentState().snapshot.query)
            assertEquals(LearningStatus.READY, model.currentState().snapshot.status)
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun todoRequestedDuringComparisonRunsAfterComparisonCompletes() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            repo.started[0].gate.complete(Unit)
            runCurrent()

            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()
            assertEquals(LearningQuery.SUBJECTS_COMPARISON, repo.started.last().query)

            model.refresh(LearningQuery.TODO)
            runCurrent()
            assertEquals(2, repo.started.size)

            repo.started[1].gate.complete(Unit)
            runCurrent()
            assertEquals(
                listOf(LearningQuery.TODO, LearningQuery.SUBJECTS_COMPARISON, LearningQuery.TODO),
                repo.started.map { it.query }
            )
            repo.started[2].gate.complete(Unit)
            runCurrent()
            assertEquals(LearningQuery.TODO, model.currentState().snapshot.query)
            assertEquals(1, repo.maxConcurrent)
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun duplicateSameQueryDuringInFlightDoesNotReexecute() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            model.refresh(LearningQuery.TODO)
            model.refresh(LearningQuery.TODO)
            runCurrent()
            repo.started[0].gate.complete(Unit)
            runCurrent()
            assertEquals(listOf(LearningQuery.TODO), repo.started.map { it.query })

            // Also duplicate pending requests coalesce to one execution
            model.refresh(LearningQuery.TODO)
            runCurrent()
            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()
            repo.started[1].gate.complete(Unit)
            runCurrent()
            assertEquals(3, repo.started.size)
            repo.started[2].gate.complete(Unit)
            runCurrent()
            assertEquals(
                listOf(LearningQuery.TODO, LearningQuery.TODO, LearningQuery.SUBJECTS_COMPARISON),
                repo.started.map { it.query }
            )
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun rapidTodoToComparisonToTodoCancelsPendingComparisonWithoutDuplicateTodo() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            assertEquals(listOf(LearningQuery.TODO), repo.started.map { it.query })

            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            model.refresh(LearningQuery.TODO)
            runCurrent()

            repo.started[0].gate.complete(Unit)
            runCurrent()
            assertEquals(listOf(LearningQuery.TODO), repo.started.map { it.query })
            assertEquals(LearningQuery.TODO, model.currentState().snapshot.query)
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun rapidComparisonToTodoToComparisonToTodoRunsFinalTodoOnce() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            repo.started[0].gate.complete(Unit)
            runCurrent()

            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()
            model.refresh(LearningQuery.TODO)
            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            model.refresh(LearningQuery.TODO)
            runCurrent()

            repo.started[1].gate.complete(Unit)
            runCurrent()
            assertEquals(
                listOf(LearningQuery.TODO, LearningQuery.SUBJECTS_COMPARISON, LearningQuery.TODO),
                repo.started.map { it.query }
            )
            repo.started[2].gate.complete(Unit)
            runCurrent()
            assertEquals(LearningQuery.TODO, model.currentState().snapshot.query)
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun logoutDuringInFlightDiscardsPendingQuery() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()

            auth.logout()
            runCurrent()
            repo.started[0].gate.complete(Unit)
            runCurrent()

            assertEquals(listOf(LearningQuery.TODO), repo.started.map { it.query })
            assertFalse(model.currentState().canQuery)
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun accountSwitchDuringInFlightDiscardsOldPendingQuery() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()

            auth.state.value = AuthState(AuthStatus.AUTHENTICATED, 2, sessionB)
            semesters.state.value = SemesterSelectionState(sessionB, termA, selectionGeneration = 1)
            runCurrent()
            repo.started[0].gate.complete(Unit)
            runCurrent()

            // Account A's pending COMPARISON must NOT run; Account B starts fresh TODO.
            assertEquals(listOf(LearningQuery.TODO, LearningQuery.TODO), repo.started.map { it.query })
            repo.started[1].gate.complete(Unit)
            runCurrent()
            assertEquals(sessionB, model.currentState().snapshot.context?.session)
            assertEquals(LearningQuery.TODO, model.currentState().snapshot.query)
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun semesterChangeDuringInFlightDiscardsOldPendingQuery() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()

            semesters.select(termB)
            runCurrent()
            repo.started[0].gate.complete(Unit)
            runCurrent()

            assertEquals(listOf(LearningQuery.TODO, LearningQuery.TODO), repo.started.map { it.query })
            repo.started[1].gate.complete(Unit)
            runCurrent()
            assertEquals(termB.lmsTermId, model.currentState().snapshot.context?.termId)
            assertEquals(LearningQuery.TODO, model.currentState().snapshot.query)
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun semesterAtoBtoADiscardsOldGenerationPendingQuery() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()

            semesters.select(termB)
            semesters.select(termA)
            runCurrent()
            repo.started[0].gate.complete(Unit)
            runCurrent()

            // Old generation's SUBJECTS_COMPARISON must never execute in generation 3.
            assertEquals(listOf(LearningQuery.TODO, LearningQuery.TODO), repo.started.map { it.query })
            repo.started[1].gate.complete(Unit)
            runCurrent()
            assertEquals(3L, model.currentState().snapshot.context?.selectionGeneration)
            assertEquals(LearningQuery.TODO, model.currentState().snapshot.query)
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun authExpirationDuringPendingQueryDiscardsPendingRequest() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()

            auth.expire(sessionA.generation)
            runCurrent()
            repo.started[0].gate.complete(Unit)
            runCurrent()

            assertEquals(listOf(LearningQuery.TODO), repo.started.map { it.query })
            assertTrue(model.currentState().expired)
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun inFlightFailureStillExecutesValidPendingQuery() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        repo.nextResult = { query, ctx ->
            if (query == LearningQuery.TODO) {
                LearningState(ctx, query, LearningStatus.FAILED, failure = LearningFailure.NETWORK)
            } else {
                LearningState(ctx, query, LearningStatus.READY, listOf(entry(title = "비교 성공")))
            }
        }
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()

            repo.started[0].gate.complete(Unit)
            runCurrent()
            assertEquals(
                listOf(LearningQuery.TODO, LearningQuery.SUBJECTS_COMPARISON),
                repo.started.map { it.query }
            )
            repo.started[1].gate.complete(Unit)
            runCurrent()
            assertEquals(LearningQuery.SUBJECTS_COMPARISON, model.currentState().snapshot.query)
            assertEquals(LearningStatus.READY, model.currentState().snapshot.status)
            assertEquals("비교 성공", model.currentState().entries.single().item.title)
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun latePreviousResultCannotOverwriteActiveOrCompletedPendingQuery() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val callbacks = mutableListOf<Pair<LearningQuery, (LearningRemoteResult) -> Unit>>()
        val source = LearningRemoteDataSource { _, query, _, completion ->
            callbacks += query to completion
        }
        val repo = LearningRepositoryImpl(auth, semesters, source, backgroundScope, timeoutMillis = 1_000)
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            assertEquals(listOf(LearningQuery.TODO), callbacks.map { it.first })

            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()
            assertEquals(1, callbacks.size)

            // In-flight TODO times out; prepare() runs on Dispatchers.Default, then pending SUBJECTS_COMPARISON starts
            advanceTimeBy(1_001)
            runCurrent()
            while (callbacks.size < 2) {
                kotlinx.coroutines.yield()
                runCurrent()
            }
            assertEquals(
                listOf(LearningQuery.TODO, LearningQuery.SUBJECTS_COMPARISON),
                callbacks.map { it.first }
            )

            // Complete SUBJECTS_COMPARISON first
            callbacks[1].second(
                LearningRemoteResult(
                    listOf(
                        RemoteLearningCourse(
                            10, 11, "합성 과목", false,
                            listOf(
                                RemoteLearningItem(
                                    "assignment", 7, null, null, "비교 결과 과제", null,
                                    LearningDeadlines(null, null, null, null, null)
                                )
                            )
                        )
                    )
                )
            )
            // Dispatchers.Default mapping runs on real pool; wait deterministically via runCurrent/yield
            while (repo.state.value.status == LearningStatus.LOADING) {
                kotlinx.coroutines.yield()
                runCurrent()
            }
            assertEquals(LearningQuery.SUBJECTS_COMPARISON, model.currentState().snapshot.query)
            assertEquals("비교 결과 과제", model.currentState().entries.single().item.title)

            // Late TODO callback arrives after SUBJECTS_COMPARISON completed
            callbacks[0].second(
                LearningRemoteResult(
                    listOf(
                        RemoteLearningCourse(
                            10, 11, "합성 과목", false,
                            listOf(
                                RemoteLearningItem(
                                    "assignment", 9, null, null, "지연 도착 이전 과제", null,
                                    LearningDeadlines(null, null, null, null, null)
                                )
                            )
                        )
                    )
                )
            )
            runCurrent()
            assertEquals(LearningQuery.SUBJECTS_COMPARISON, model.currentState().snapshot.query)
            assertEquals("비교 결과 과제", model.currentState().entries.single().item.title)
        } finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun viewModelCancellationDiscardsPendingQueryWithoutStartingIt() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        val model = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            model.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()

            model.viewModelScope.cancel()
            runCurrent()
            repo.started[0].gate.complete(Unit)
            runCurrent()

            assertEquals(listOf(LearningQuery.TODO), repo.started.map { it.query })
        } finally { Dispatchers.resetMain() }
    }

    @Test fun reauthRestoreComparisonDuringAutoTodoRunsAfterTodoAndRestoresDetail() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val target = entry(course = 10, key = "assignment:1", title = "복원 대상 과제")
        val repo = ControlledLearningRepository(semesters, auth)
        repo.nextResult = { query, ctx ->
            if (query == LearningQuery.SUBJECTS_COMPARISON) {
                LearningState(ctx, query, LearningStatus.READY, listOf(target))
            } else {
                LearningState(ctx, query, LearningStatus.EMPTY)
            }
        }
        val list = LearningListViewModel(repo, semesters, auth)
        val saved = SavedStateHandle()
        val detail = LearningDetailViewModel(list, saved)
        try {
            runCurrent()
            repo.started[0].gate.complete(Unit)
            runCurrent()

            // Select an item from SUBJECTS_COMPARISON
            list.refresh(LearningQuery.SUBJECTS_COMPARISON)
            runCurrent()
            repo.started[1].gate.complete(Unit)
            runCurrent()
            assertNotNull(detail.select(target, LearningOrigin.LEARNING))

            // Expire session and re-authenticate with same account
            auth.expire(sessionA.generation)
            runCurrent()
            val reauthSession = AuthSession("synthetic-A", 3)
            auth.state.value = AuthState(AuthStatus.AUTHENTICATED, 3, reauthSession)
            semesters.state.value = SemesterSelectionState(reauthSession, termA, selectionGeneration = 2)
            runCurrent()

            // Auto TODO is now in flight; user taps "선택한 항목 조회 후 복구"
            assertEquals(LearningQuery.TODO, repo.started.last().query)
            assertEquals(LearningQuery.SUBJECTS_COMPARISON, detail.pendingQuery())
            detail.refreshPending()
            runCurrent()

            // Finish auto TODO -> queued SUBJECTS_COMPARISON must run next
            repo.started[2].gate.complete(Unit)
            runCurrent()
            assertEquals(LearningQuery.SUBJECTS_COMPARISON, repo.started.last().query)
            repo.started[3].gate.complete(Unit)
            runCurrent()

            val restoredToken = requireNotNull(detail.restore())
            assertEquals("복원 대상 과제", detail.currentState(restoredToken).entry?.item?.title)
        } finally {
            detail.viewModelScope.cancel()
            list.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test fun pendingQueryFeedbackClearsSynchronouslyOnScopeChangeAndDetailShowsQueuedState() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val auth = FakeAuth(authA)
        val semesters = FakeSemesters(selectionA1, auth)
        val repo = ControlledLearningRepository(semesters, auth)
        val list = LearningListViewModel(repo, semesters, auth)
        try {
            runCurrent()
            list.refresh(LearningQuery.SUBJECTS_COMPARISON)
            assertEquals(LearningQuery.SUBJECTS_COMPARISON, list.currentState().pendingQuery)
            assertTrue(learningStatusMessage(list.currentState()).contains("추가 강좌 비교 조회 대기 중"))

            val detailChoice = LearningDetailSelection(
                "tok", sessionA, 11, 1, LearningQuery.SUBJECTS_COMPARISON,
                10, "assignment:1", LearningOrigin.LEARNING
            )
            val detailWhilePending = learningDetailState(list.currentState(), detailChoice)
            assertTrue(detailWhilePending.message.contains("추가 강좌 비교 조회 대기 중"))
            assertFalse(detailWhilePending.canRefresh)

            // Synchronous semester change hides pendingQuery immediately before combine runs
            semesters.state.value = selectionA1.copy(selected = termB, selectionGeneration = 2)
            assertNull(list.currentState().pendingQuery)
        } finally { list.viewModelScope.cancel(); Dispatchers.resetMain() }
    }
}
