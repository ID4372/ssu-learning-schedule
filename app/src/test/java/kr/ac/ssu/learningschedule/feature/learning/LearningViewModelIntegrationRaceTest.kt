package kr.ac.ssu.learningschedule.feature.learning

import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kr.ac.ssu.learningschedule.core.datastore.SelectedSemesterStore
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterListResult
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.data.repository.SemesterRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.learning.data.cache.LearningCache
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningDeadlines
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteDataSource
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteResult
import kr.ac.ssu.learningschedule.feature.learning.data.remote.RemoteLearningCourse
import kr.ac.ssu.learningschedule.feature.learning.data.remote.RemoteLearningItem
import kr.ac.ssu.learningschedule.feature.learning.data.repository.LearningRepositoryImpl
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M5.2 실제 LearningRepositoryImpl + AuthRepositoryImpl + SemesterRepositoryImpl + LearningListViewModel
 * 통합 경합 스트레스 테스트.
 *
 * 기존 LearningQuerySwitchTest의 단일 대기 슬롯 및 순차 실행 정책이 실제 Repository·캐시 경계와
 * 결합될 때도 학기 전환·ViewModel 종료·반복 전환 스트레스에서 일관되게 유지되는지 검증한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LearningViewModelIntegrationRaceTest {

    private val termAId = 20262
    private val termBId = 20251
    private val termA = SemesterOption(termAId, "합성 2026-2")
    private val termB = SemesterOption(termBId, "합성 2025-1")

    @Test
    fun todoInFlightWithComparisonRequest_executesSequentiallyAgainstRealRepository() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher, timeout = 10.seconds) {
                val env = RealLearningEnvironment(backgroundScope)
                env.loginAndSelect(this, "synthetic-A", termA)
                val viewModel = LearningListViewModel(env.learningRepository, env.semesterRepository, env.authRepository)
                runCurrent()

                // 자동 TODO 조회가 진행 중인 상태에서 SUBJECTS_COMPARISON 요청
                assertEquals(1, env.calls.size)
                assertEquals(LearningQuery.TODO, env.calls.single().query)

                viewModel.refresh(LearningQuery.SUBJECTS_COMPARISON)
                runCurrent()
                assertEquals(
                    "진행 중 TODO가 끝나기 전에 병렬 호출을 시작하면 안 된다.",
                    1,
                    env.calls.size
                )
                assertEquals(LearningQuery.SUBJECTS_COMPARISON, viewModel.currentState().pendingQuery)

                // TODO 완료 → LearningRepositoryImpl의 Dispatchers.Default 매핑 완료 후 대기 COMPARISON 자동 실행
                env.calls[0].complete(learningResult(termAId, "TODO항목"))
                awaitCondition(this) { env.calls.size == 2 }
                assertEquals(LearningQuery.SUBJECTS_COMPARISON, env.calls[1].query)
                assertEquals(1, env.maxConcurrentCalls)

                env.calls[1].complete(learningResult(termAId, "비교항목"))
                awaitCondition(this) {
                    viewModel.currentState().snapshot.query == LearningQuery.SUBJECTS_COMPARISON &&
                        viewModel.currentState().snapshot.status == LearningStatus.READY
                }
                assertEquals("비교항목", viewModel.currentState().entries.single().item.title)
                assertNull(viewModel.currentState().pendingQuery)
                viewModel.viewModelScope.cancel()
                runCurrent()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun semesterSwitchWhileComparisonQueued_discardsPendingAndNeverWritesOldScope() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher, timeout = 10.seconds) {
                val env = RealLearningEnvironment(backgroundScope)
                env.loginAndSelect(this, "synthetic-A", termA)
                val viewModel = LearningListViewModel(env.learningRepository, env.semesterRepository, env.authRepository)
                runCurrent()

                // TODO 진행 중 COMPARISON 대기 등록
                viewModel.refresh(LearningQuery.SUBJECTS_COMPARISON)
                runCurrent()
                assertEquals(LearningQuery.SUBJECTS_COMPARISON, viewModel.currentState().pendingQuery)
                val oldTermACall = env.calls.single()

                // 대기 중 학기 B로 전환 → 대기 요청 폐기 + 학기 B 자동 TODO 시작
                env.semesterRepository.select(termB)
                runCurrent()
                assertNull("학기 전환 시 이전 학기의 대기 요청은 즉시 폐기되어야 한다.", viewModel.currentState().pendingQuery)
                assertEquals(2, env.calls.size)
                assertEquals(termBId, env.calls[1].termId)
                assertEquals(LearningQuery.TODO, env.calls[1].query)

                // 학기 A의 구 응답이 뒤늦게 도착해도 무시
                oldTermACall.complete(learningResult(termAId, "구학기A항목"))
                runCurrent()
                assertTrue(env.cache.records.value.isEmpty())

                // 학기 B 응답 완료 → 학기 B만 정상 저장
                env.calls[1].complete(learningResult(termBId, "신학기B항목"))
                awaitCondition(this) { env.cache.records.value.size == 1 }
                assertEquals("신학기B항목", viewModel.currentState().entries.single().item.title)
                viewModel.viewModelScope.cancel()
                runCurrent()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun viewModelClearedWhilePending_discardsQueuedRequestWithoutStartingIt() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher, timeout = 10.seconds) {
                val env = RealLearningEnvironment(backgroundScope)
                env.loginAndSelect(this, "synthetic-A", termA)
                val viewModel = LearningListViewModel(env.learningRepository, env.semesterRepository, env.authRepository)
                runCurrent()

                viewModel.refresh(LearningQuery.SUBJECTS_COMPARISON)
                runCurrent()
                assertEquals(1, env.calls.size)

                // ViewModel 종료(viewModelScope 취소) 후 기존 원격 콜백 완료 → 대기 요청이 시작되지 않아야 함
                viewModel.viewModelScope.cancel()
                runCurrent()
                env.calls[0].complete(learningResult(termAId, "취소전항목"))
                runCurrent()
                assertEquals("ViewModel 종료 후 대기 요청을 새로 시작하면 안 된다.", 1, env.calls.size)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun deterministicRepeatedStress_interleavedAccountAndSemesterSwitchesNeverLeakPreviousUser() =
        runTest(timeout = 15.seconds) {
            val env = RealLearningEnvironment(backgroundScope)
            repeat(20) { iteration ->
                val userA = "synthetic-A-$iteration"
                val userB = "synthetic-B-$iteration"

                env.loginAndSelect(this, userA, termA)
                val staleJob = launch { env.learningRepository.refresh(LearningQuery.TODO) }
                runCurrent()
                val staleCall = env.calls.last()

                env.authRepository.logout()
                runCurrent()

                env.loginAndSelect(this, userB, termB)
                val freshJob = launch { env.learningRepository.refresh(LearningQuery.TODO) }
                runCurrent()
                val freshCall = env.calls.last()

                // 구 계정 A 응답을 뒤늦게 완료한 뒤, 신 계정 B 응답도 완료 (withTimeout 가상 시간 진행 전 둘 다 응답)
                staleCall.complete(learningResult(termAId, "누출금지-$userA"))
                freshCall.complete(learningResult(termBId, "정상항목-$userB"))
                staleJob.join()
                freshJob.join()
                runCurrent()

                assertEquals(LearningStatus.READY, env.learningRepository.state.value.status)
                assertEquals("정상항목-$userB", env.learningRepository.state.value.entries.single().item.title)
                assertTrue(
                    "반복 #$iteration 에서 이전 계정 데이터가 캐시에 남아 있으면 안 된다.",
                    env.cache.records.value.values.none { state ->
                        state.entries.any { entry -> entry.item.title.contains(userA) }
                    }
                )

                env.authRepository.logout()
                runCurrent()
            }
        }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private suspend fun awaitCondition(testScope: TestScope, condition: () -> Boolean) {
        // Repository mapping runs on Dispatchers.Default, outside the test scheduler.
        // Thread.yield() in a fixed, tight loop can exhaust the attempt limit on CI
        // before that background mapping is scheduled, causing a false failure.
        var attempts = 0
        while (!condition() && attempts < 300) {
            testScope.runCurrent()
            if (condition()) return
            withContext(Dispatchers.Default) { delay(10) }
            attempts += 1
        }
        testScope.runCurrent()
        assertTrue("조건이 제한 횟수 안에 충족되지 않았습니다.", condition())
    }

    private fun learningResult(termId: Int, title: String): LearningRemoteResult {
        return LearningRemoteResult(
            courses = listOf(
                RemoteLearningCourse(
                    id = 101,
                    termId = termId,
                    name = "합성강좌",
                    permissionFailed = false,
                    items = listOf(
                        RemoteLearningItem(
                            type = "assignment",
                            assignmentId = 1,
                            moduleItemId = null,
                            componentId = null,
                            title = title,
                            url = "https://canvas.ssu.ac.kr/courses/101/assignments/1",
                            deadlines = LearningDeadlines(null, null, null, null, null)
                        )
                    )
                )
            )
        )
    }

    private class CapturedCall(
        val termId: Int,
        val query: LearningQuery,
        private val onComplete: (LearningRemoteResult) -> Unit
    ) {
        fun complete(result: LearningRemoteResult) = onComplete(result)
    }

    private class MemoryLearningCache : LearningCache {
        val records = MutableStateFlow<Map<String, LearningState>>(emptyMap())

        override fun observe(scope: CacheScope): Flow<LearningState?> = records.map { map -> map[scope.key] }

        override suspend fun read(scope: CacheScope): LearningState? = records.value[scope.key]

        override suspend fun save(
            scope: CacheScope,
            state: LearningState,
            completeCourses: Set<Int>,
            courseIds: Set<Int>,
            attemptedAt: Long,
            succeededAt: Long
        ) {
            val old = records.value[scope.key]
            val full = state.status == LearningStatus.READY || state.status == LearningStatus.EMPTY
            records.value = records.value + (scope.key to LearningState(
                query = state.query,
                status = state.status,
                entries = if (state.failure == null) state.entries else old?.entries.orEmpty(),
                failure = state.failure,
                succeededAt = if (full) succeededAt else old?.succeededAt,
                attemptedAt = attemptedAt
            ))
        }
    }

    private inner class RealLearningEnvironment(scope: CoroutineScope) {
        val cache = MemoryLearningCache()
        val calls = mutableListOf<CapturedCall>()
        var activeCalls = 0
        var maxConcurrentCalls = 0
        private var storedOption: SemesterOption? = null
        private var logicalClock = 1_763_900_000_000L

        val authRepository: AuthRepositoryImpl
        val semesterRepository: SemesterRepositoryImpl
        val learningRepository: LearningRepositoryImpl

        init {
            authRepository = AuthRepositoryImpl(object : AuthDataSource {
                override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) =
                    completion(null)
                override fun logout(completion: (Boolean) -> Unit) = completion(true)
            }) { completion ->
                scope.launch {
                    val success = try {
                        semesterRepository.clearForLogout {
                            cache.records.value = emptyMap()
                        }
                        true
                    } catch (_: Exception) {
                        false
                    }
                    completion(success)
                }
            }

            semesterRepository = SemesterRepositoryImpl(
                auth = authRepository,
                source = object : SemesterDataSource {
                    override fun getTerms(completion: (SemesterListResult) -> Unit) =
                        completion(SemesterListResult(listOf(termA, termB)))
                },
                store = object : SelectedSemesterStore {
                    override suspend fun read(studentNumber: String) = storedOption
                    override suspend fun write(studentNumber: String, option: SemesterOption) {
                        storedOption = option
                    }
                    override suspend fun clear() {
                        storedOption = null
                    }
                },
                scope = scope
            )

            learningRepository = LearningRepositoryImpl(
                auth = authRepository,
                semesters = semesterRepository,
                source = LearningRemoteDataSource { termId, query, _, completion ->
                    activeCalls += 1
                    if (activeCalls > maxConcurrentCalls) {
                        maxConcurrentCalls = activeCalls
                    }
                    calls += CapturedCall(termId, query) { result ->
                        activeCalls -= 1
                        completion(result)
                    }
                },
                scope = scope,
                cache = cache,
                now = { logicalClock += 1_000L; logicalClock }
            )
        }

        suspend fun loginAndSelect(testScope: TestScope, studentNumber: String, option: SemesterOption) {
            authRepository.login(studentNumber, "synthetic-pw")
            testScope.runCurrent()
            semesterRepository.refresh()
            testScope.runCurrent()
            semesterRepository.select(option)
            testScope.runCurrent()
        }
    }
}
