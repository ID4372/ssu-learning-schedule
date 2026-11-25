package kr.ac.ssu.learningschedule.app.sync

import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import kr.ac.ssu.learningschedule.core.datastore.SelectedSemesterStore
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.integration.lms.LmsSessionBoundary
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.core.sync.SyncAttemptResult
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterListResult
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.data.repository.SemesterRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthStatus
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
import kr.ac.ssu.learningschedule.feature.timetable.MemoryTimetableCache
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.CachedTimetable
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.RemoteTimetable
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.RemoteTimetableCell
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.TimetableRemoteDataSource
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.TimetableRemoteResult
import kr.ac.ssu.learningschedule.feature.timetable.data.repository.TimetableRepositoryImpl
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableStatus
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableViewModel
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshCoordinator
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshEventObserver
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshOutcome
import kr.ac.ssu.learningschedule.feature.widget.data.ReadOnlyLearningCacheSource
import kr.ac.ssu.learningschedule.feature.widget.data.ReadOnlyTimetableCacheSource
import kr.ac.ssu.learningschedule.feature.widget.data.RoomWidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetPeriodicRefreshScheduler
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshReason
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiState
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiStateMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

/**
 * M5.2 통합 동시성 스트레스 테스트:
 * 실제 AuthRepositoryImpl, SemesterRepositoryImpl, TimetableRepositoryImpl, LearningRepositoryImpl,
 * TimetableViewModel, LearningListViewModel, RoomWidgetCacheReader, WidgetRefreshCoordinator,
 * WidgetRefreshEventObserver를 하나의 통합 경계로 연결해 계정·학기·저장·로그아웃 경합을 검증한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthSemesterCacheStressTest {

    @get:Rule
    val globalTimeout: Timeout = Timeout.seconds(5)

    private val kst = ZoneId.of("Asia/Seoul")
    private val evalNow: Instant = ZonedDateTime.of(2026, 11, 24, 9, 30, 0, 0, kst).toInstant()
    private val termAId = 20262
    private val termBId = 20251
    private val termA = SemesterOption(termAId, "합성 2026-2", semester = Semester(2026, "2학기"))
    private val termB = SemesterOption(termBId, "합성 2025-1", semester = Semester(2025, "1학기"))

    // -------------------------------------------------------------------------
    // Scenario A: 계정 A → 로그아웃 → 계정 B
    // -------------------------------------------------------------------------

    @Test
    fun scenarioA_accountALogoutThenAccountB_isolatesStorageViewModelsAndWidget() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        try {
            runTest(dispatcher, timeout = 10.seconds) {
                val env = IntegratedStressEnvironment(backgroundScope, dispatcher)
                val timetableVm = TimetableViewModel(env.timetableRepository, env.semesterRepository, env.authRepository)
                val learningVm = LearningListViewModel(env.learningRepository, env.semesterRepository, env.authRepository)

                // 1. 합성 계정 A 로그인 및 학기 A 선택 → ViewModel이 자동으로 시간표·학습(TODO) 조회 시작
                env.loginAndSelect(this, "synthetic-A", termA)
                assertTrue("계정 A 시간표 조회가 시작되어야 한다.", env.timetableCalls.isNotEmpty())
                assertTrue("계정 A 학습 조회가 시작되어야 한다.", env.learningCalls.isNotEmpty())
                val delayedTimetableA = env.timetableCalls.last()
                val delayedLearningA = env.learningCalls.last()

                // 2. 응답을 보류한 상태에서 로그아웃 및 개인 데이터 정리 완료
                env.authRepository.logout()
                runCurrent()
                assertNull("로그아웃 직후 세션이 제거되어야 한다.", env.authRepository.state.value.session)
                assertFalse("개인 데이터 정리 장벽이 해제되어야 한다.", env.authRepository.state.value.isCleaningUp)
                assertNull("로그아웃 후 DataStore 선택 학기가 비워져야 한다.", env.semesterStore.storedOption)
                assertTrue("로그아웃 후 시간표 캐시가 비워져야 한다.", env.timetableCache.records.value.isEmpty())
                assertTrue("로그아웃 후 학습 캐시가 비워져야 한다.", env.learningCache.records.value.isEmpty())
                assertEquals(WidgetUiState.LoginRequired, env.renderedWidgetStates.last())

                // 3. 계정 B 로그인 (A의 학기 선택이 재사용되지 않아야 함)
                env.authRepository.login("synthetic-B", "synthetic-pw")
                runCurrent()
                assertEquals("synthetic-B", env.authRepository.state.value.session?.studentNumber)
                assertNull("계정 B는 계정 A의 학기 선택을 재사용하면 안 된다.", env.semesterRepository.state.value.selected)

                // 계정 B가 학기 A를 직접 선택 (동일 학기 ID라도 소유자가 다름)
                env.semesterRepository.select(termA)
                runCurrent()

                // 4. 보류해 두었던 A의 시간표·학습 응답을 뒤늦게 완료
                delayedTimetableA(syntheticTimetableResult("2026", "2학기", "계정A전용과목"))
                delayedLearningA(syntheticLearningResult(termId = termAId, title = "계정A전용과제"))
                runCurrent()
                // LearningRepositoryImpl의 Dispatchers.Default 준비가 혹시 실행되더라도 거부되는지 충분히 대기
                repeat(5) { yield(); runCurrent() }

                // 5. 검증: Room/캐시, ViewModel, 위젯, 마지막 성공 시각 모두 계정 A 데이터 미오염
                assertEquals(0, env.timetableCache.writeCount)
                assertEquals(0, env.learningCache.writeCount)
                assertTrue(env.timetableCache.records.value.isEmpty())
                assertTrue(env.learningCache.records.value.isEmpty())
                assertFalse(timetableVm.uiState.value.rows.any { row -> row.contains("계정A전용과목") })
                assertTrue(learningVm.uiState.value.entries.isEmpty())
                assertNull(env.timetableRepository.state.value.succeededAt)
                assertNull(env.learningRepository.state.value.succeededAt)

                val widgetForB = env.readWidgetState()
                assertTrue("계정 B 위젯은 A의 캐시가 아닌 NoData 상태여야 한다.", widgetForB is WidgetUiState.NoData)
                assertNull((widgetForB as WidgetUiState.NoData).lastSyncedText)

                timetableVm.viewModelScope.cancel()
                learningVm.viewModelScope.cancel()
                runCurrent()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    // -------------------------------------------------------------------------
    // Scenario B: 같은 계정 로그아웃 → 재로그인 (인증 세대 구분 및 캐시 미부활)
    // -------------------------------------------------------------------------

    @Test
    fun scenarioB_sameAccountLogoutAndRelogin_invalidatesOldGenerationAndDoesNotResurrectDeletedCache() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = IntegratedStressEnvironment(backgroundScope, dispatcher)

            // 1. 세대 1: 계정 A 로그인 → 초기 캐시 저장
            env.loginAndSelect(this, "synthetic-A", termA)
            val gen1 = requireNotNull(env.authRepository.state.value.session).generation
            val initTt = launch { env.timetableRepository.refresh() }
            val initLrn = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            env.timetableCalls.last()(syntheticTimetableResult("2026", "2학기", "세대1시간표"))
            env.learningCalls.last()(syntheticLearningResult(termAId, "세대1과제"))
            initTt.join()
            initLrn.join()
            runCurrent()
            assertEquals(1, env.timetableCache.records.value.size)
            assertEquals(1, env.learningCache.records.value.size)

            // 2. 세대 1의 추가 조회를 시작하고 보류
            val staleTtJob = launch { env.timetableRepository.refresh() }
            val staleLrnJob = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            val staleTtCallback = env.timetableCalls.last()
            val staleLrnCallback = env.learningCalls.last()

            // 3. 명시적 로그아웃 → 캐시 및 DataStore 삭제
            env.authRepository.logout()
            runCurrent()
            assertTrue(env.timetableCache.records.value.isEmpty())
            assertTrue(env.learningCache.records.value.isEmpty())
            assertNull(env.semesterStore.storedOption)

            // 4. 같은 학번으로 재로그인 (세대 2)
            env.authRepository.login("synthetic-A", "synthetic-pw")
            runCurrent()
            val gen2 = requireNotNull(env.authRepository.state.value.session).generation
            assertTrue("재로그인은 더 큰 인증 세대를 발급해야 한다.", gen2 > gen1)
            assertNull("명시적 로그아웃 후 재로그인에서 삭제된 학기가 부활하면 안 된다.", env.semesterRepository.state.value.selected)

            env.semesterRepository.select(termA)
            runCurrent()
            assertNull("삭제된 시간표 캐시가 부활하면 안 된다.", env.timetableRepository.state.value.snapshot)
            assertTrue("삭제된 학습 캐시가 부활하면 안 된다.", env.learningRepository.state.value.entries.isEmpty())

            // 5. 세대 1의 지연 응답 도착 → 동일 학번·동일 학기여도 인증 세대 불일치로 폐기
            val writesBeforeLate = env.timetableCache.writeCount to env.learningCache.writeCount
            staleTtCallback(syntheticTimetableResult("2026", "2학기", "세대1지연시간표"))
            staleLrnCallback(syntheticLearningResult(termAId, "세대1지연과제"))
            staleTtJob.join()
            staleLrnJob.join()
            runCurrent()
            assertEquals(writesBeforeLate, env.timetableCache.writeCount to env.learningCache.writeCount)
            assertNull(env.timetableRepository.state.value.snapshot)
            assertTrue(env.learningRepository.state.value.entries.isEmpty())

            // 6. 세대 2의 정상 조회는 성공적으로 반영됨
            val freshTt = launch { env.timetableRepository.refresh() }
            val freshLrn = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            env.timetableCalls.last()(syntheticTimetableResult("2026", "2학기", "세대2정상시간표"))
            env.learningCalls.last()(syntheticLearningResult(termAId, "세대2정상과제"))
            freshTt.join()
            freshLrn.join()
            runCurrent()
            assertEquals(TimetableStatus.READY, env.timetableRepository.state.value.status)
            assertEquals("세대2정상시간표", env.timetableRepository.state.value.snapshot?.observations?.single()?.name)
            assertEquals(LearningStatus.READY, env.learningRepository.state.value.status)
            assertEquals("세대2정상과제", env.learningRepository.state.value.entries.single().item.title)
        }

    // -------------------------------------------------------------------------
    // Scenario C: 학기 A → B → A 전환 (동일 학기 ID, 다른 selectionGeneration)
    // -------------------------------------------------------------------------

    @Test
    fun scenarioC_semesterAtoBtoA_distinguishesSelectionGenerationAcrossTimetableLearningAndWidget() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = IntegratedStressEnvironment(backgroundScope, dispatcher)

            // 1. 학기 A (gen 1) 선택 후 시간표·학습 조회 시작
            env.loginAndSelect(this, "synthetic-A", termA)
            val genA1 = env.semesterRepository.state.value.selectionGeneration
            val oldTtA = launch { env.timetableRepository.refresh() }
            val oldLrnA = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            val oldTtCallback = env.timetableCalls.last()
            val oldLrnCallback = env.learningCalls.last()

            // 2. 학기 B (gen 2)로 전환
            env.semesterRepository.select(termB)
            runCurrent()
            val genB = env.semesterRepository.state.value.selectionGeneration
            assertTrue(genB > genA1)

            // 3. 다시 학기 A (gen 3)로 전환 후 새로운 A 조회 시작
            env.semesterRepository.select(termA)
            runCurrent()
            val genA3 = env.semesterRepository.state.value.selectionGeneration
            assertTrue("A→B→A 전환은 새 selectionGeneration을 가져야 한다.", genA3 > genB)

            val newTtA = launch { env.timetableRepository.refresh() }
            val newLrnA = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            val newTtCallback = env.timetableCalls.last()
            val newLrnCallback = env.learningCalls.last()

            // 4. 첫 번째 학기 A (gen 1) 응답을 뒤늦게 완료하고, 새 학기 A (gen 3) 응답도 완료
            //    (withTimeout 가상 시간 자동 진행을 피하기 위해 둘 다 완료 후 join)
            oldTtCallback(syntheticTimetableResult("2026", "2학기", "구세대A시간표"))
            oldLrnCallback(syntheticLearningResult(termAId, "구세대A과제"))
            newTtCallback(syntheticTimetableResult("2026", "2학기", "신세대A시간표"))
            newLrnCallback(syntheticLearningResult(termAId, "신세대A과제"))
            oldTtA.join()
            oldLrnA.join()
            newTtA.join()
            newLrnA.join()
            runCurrent()

            assertEquals(1, env.timetableCache.writeCount)
            assertEquals(1, env.learningCache.writeCount)
            assertEquals("신세대A시간표", env.timetableRepository.state.value.snapshot?.observations?.single()?.name)
            assertEquals("신세대A과제", env.learningRepository.state.value.entries.single().item.title)

            val widgetState = env.readWidgetState() as WidgetUiState.Summary
            assertEquals("신세대A시간표", widgetState.classSection?.currentClasses?.single()?.subjectName)
            assertEquals("신세대A과제", widgetState.learningSection?.items?.single()?.title)
        }

    // -------------------------------------------------------------------------
    // Scenario D: 동일 범위 응답 순서 역전 (최신 캐시/성공 시각 보존, 이중 저장 방지)
    // -------------------------------------------------------------------------

    @Test
    fun scenarioD_sameScopeOutOfOrderResponses_preservesNewestCacheSucceededAtAndRejectsLateError() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = IntegratedStressEnvironment(backgroundScope, dispatcher)
            env.loginAndSelect(this, "synthetic-A", termA)

            // 1. 시간표 동일 범위 요청 1, 요청 2 발행
            val req1 = launch { env.timetableRepository.refresh() }
            runCurrent()
            val cb1 = env.timetableCalls.last()

            val req2 = launch { env.timetableRepository.refresh() }
            runCurrent()
            val cb2 = env.timetableCalls.last()

            // 2. 요청 2가 먼저 완료 (중복 콜백 호출 포함 → 이중 저장 방지)
            cb2(syntheticTimetableResult("2026", "2학기", "최신응답2"))
            cb2(syntheticTimetableResult("2026", "2학기", "중복응답2"))
            req2.join()
            runCurrent()
            val newestSucceededAt = requireNotNull(env.timetableRepository.state.value.succeededAt)
            assertEquals(1, env.timetableCache.writeCount)
            assertEquals("최신응답2", env.timetableRepository.state.value.snapshot?.observations?.single()?.name)

            // 3. 요청 1이 뒤늦게 구 응답으로 도착 → 무시
            cb1(syntheticTimetableResult("2026", "2학기", "지연응답1"))
            req1.join()
            runCurrent()
            assertEquals(1, env.timetableCache.writeCount)
            assertEquals("최신응답2", env.timetableRepository.state.value.snapshot?.observations?.single()?.name)
            assertEquals(newestSucceededAt, env.timetableRepository.state.value.succeededAt)

            // 4. 오래된 실패 응답이 최신 성공 상태를 오염시키지 않는지 검증
            val req3 = launch { env.timetableRepository.refresh() }
            runCurrent()
            val cb3 = env.timetableCalls.last()
            val req4 = launch { env.timetableRepository.refresh() }
            runCurrent()
            val cb4 = env.timetableCalls.last()

            cb4(syntheticTimetableResult("2026", "2학기", "최신응답4"))
            req4.join()
            runCurrent()
            val succeededAt4 = requireNotNull(env.timetableRepository.state.value.succeededAt)

            cb3(TimetableRemoteResult(failure = TimetableFailure.NETWORK))
            req3.join()
            runCurrent()
            assertEquals(TimetableStatus.READY, env.timetableRepository.state.value.status)
            assertNull(env.timetableRepository.state.value.failure)
            assertEquals("최신응답4", env.timetableRepository.state.value.snapshot?.observations?.single()?.name)
            assertEquals(succeededAt4, env.timetableRepository.state.value.succeededAt)
        }

    // -------------------------------------------------------------------------
    // Scenario E: Room 저장 직전 / 저장 도중 / 저장 완료 직후 로그아웃 경계
    // -------------------------------------------------------------------------

    @Test
    fun scenarioE1_logoutBeforeRoomWrite_blocksPersistenceAndKeepsWidgetLoginRequired() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = IntegratedStressEnvironment(backgroundScope, dispatcher)

            env.loginAndSelect(this, "synthetic-A", termA)
            val beforeWriteJob = launch { env.timetableRepository.refresh() }
            runCurrent()
            val beforeWriteCb = env.timetableCalls.last()
            env.authRepository.logout()
            runCurrent()
            beforeWriteCb(syntheticTimetableResult("2026", "2학기", "저장직전무효"))
            beforeWriteJob.join()
            runCurrent()
            assertEquals("저장 직전 로그아웃 시 Room 쓰기가 차단되어야 한다.", 0, env.timetableCache.writeCount)
            assertEquals(WidgetUiState.LoginRequired, env.renderedWidgetStates.last())
        }

    @Test
    fun scenarioE2_logoutDuringRoomWrite_serializesCleanupAndBlocksLoginOnCleanupFailure() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = IntegratedStressEnvironment(backgroundScope, dispatcher)

            env.loginAndSelect(this, "synthetic-A", termA)
            env.timetableCache.writeGate = CompletableDeferred()
            env.failCacheDelete = true
            val duringWriteJob = launch { env.timetableRepository.refresh() }
            runCurrent()
            env.timetableCalls.last()(syntheticTimetableResult("2026", "2학기", "저장도중무효"))
            runCurrent()
            assertTrue("Room 쓰기 트랜잭션 내부에 진입해야 한다.", env.timetableCache.entered.isCompleted)

            env.authRepository.logout()
            runCurrent()
            assertNull("로그아웃 즉시 인증 세션은 무효화되어야 한다.", env.authRepository.state.value.session)
            assertTrue(env.authRepository.state.value.isCleaningUp)
            assertFalse("진행 중 쓰기 완료 전에는 삭제가 앞지르지 않아야 한다.", env.events.contains("delete"))

            // 저장 재개 → 쓰기 후 삭제 시도 → 삭제 실패로 CLEANUP 차단 유지
            env.timetableCache.writeGate!!.complete(Unit)
            duringWriteJob.join()
            runCurrent()
            assertEquals(AuthFailure.CLEANUP, env.authRepository.state.value.failure)
            assertTrue(env.authRepository.state.value.isCleaningUp)
            env.authRepository.login("synthetic-B", "synthetic-pw")
            runCurrent()
            assertNull("정리 실패 상태에서는 새 계정의 로그인을 차단해야 한다.", env.authRepository.state.value.session)

            // 정리 재시도 성공 → 데이터 완전 삭제 및 새 로그인 허용
            env.failCacheDelete = false
            env.authRepository.logout()
            runCurrent()
            assertFalse(env.authRepository.state.value.isCleaningUp)
            assertTrue(env.timetableCache.records.value.isEmpty())
            assertEquals(WidgetUiState.LoginRequired, env.renderedWidgetStates.last())
        }

    @Test
    fun scenarioE3_logoutRightAfterRoomWrite_preventsWidgetFromShowingOldUserData() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = IntegratedStressEnvironment(backgroundScope, dispatcher)

            env.loginAndSelect(this, "synthetic-A", termA)
            val afterWriteLogoutHook = CompletableDeferred<Unit>()
            env.onBeforeWidgetNotifyFromTimetable = {
                // 저장 트랜잭션이 막 커밋된 직후, 위젯 갱신 통지 직전에 로그아웃 발생
                env.authRepository.logout()
                afterWriteLogoutHook.complete(Unit)
            }
            val afterWriteJob = launch { env.timetableRepository.refresh() }
            runCurrent()
            env.timetableCalls.last()(syntheticTimetableResult("2026", "2학기", "저장직후로그아웃"))
            afterWriteJob.join()
            runCurrent()

            assertTrue(afterWriteLogoutHook.isCompleted)
            assertTrue("저장 직후 로그아웃 정리로 캐시가 비워져야 한다.", env.timetableCache.records.value.isEmpty())
            assertEquals(
                "저장 직후 로그아웃이 발생하면 최종 위젯 상태는 반드시 LoginRequired여야 한다.",
                WidgetUiState.LoginRequired,
                env.renderedWidgetStates.last()
            )
        }

    // -------------------------------------------------------------------------
    // Section 5 추가 경계 조건들
    // -------------------------------------------------------------------------

    @Test
    fun edgeCase_logoutConcurrentWithSemesterSelectAndBind_neverLeavesStaleSelection() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = IntegratedStressEnvironment(backgroundScope, dispatcher)
            env.loginAndSelect(this, "synthetic-A", termA)

            // bindTimetableSemester 저장 도중 로그아웃
            env.semesterStore.writeGate = CompletableDeferred()
            val bindJob = launch {
                env.semesterRepository.bindTimetableSemester(
                    env.semesterRepository.state.value,
                    Semester(2026, "1학기")
                )
            }
            runCurrent()
            assertTrue(env.semesterRepository.state.value.isSaving)

            env.authRepository.logout()
            runCurrent()
            assertTrue(env.authRepository.state.value.isCleaningUp)

            env.semesterStore.writeGate!!.complete(Unit)
            bindJob.join()
            runCurrent()

            assertNull("bindTimetableSemester 중 로그아웃 후 DataStore는 비워져야 한다.", env.semesterStore.storedOption)
            assertNull("메모리 선택 상태도 비워져야 한다.", env.semesterRepository.state.value.selected)
            assertFalse(env.authRepository.state.value.isCleaningUp)
        }

    @Test
    fun edgeCase_consecutiveSameAccountLoginAttemptsAndSimultaneousExpireLogoutRace() {
        // 1. 같은 계정의 연속 로그인 시도 → 1회만 외부 호출
        val logins = mutableListOf<(AuthFailure?) -> Unit>()
        val cleanups = mutableListOf<(Boolean) -> Unit>()
        val source = object : AuthDataSource {
            override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) {
                logins += completion
            }
            override fun logout(completion: (Boolean) -> Unit) {
                cleanups += completion
            }
        }
        val auth = AuthRepositoryImpl(source)
        auth.login("synthetic-A", "pw")
        auth.login("synthetic-A", "pw")
        assertEquals(1, logins.size)
        logins.single()(null)
        assertEquals(AuthStatus.AUTHENTICATED, auth.state.value.status)
        auth.login("synthetic-A", "pw")
        assertEquals(1, logins.size)

        // 2. 인증 만료(expire)와 사용자 로그아웃(logout)이 거의 동시에 발생하는 멀티스레드 경합 50회
        repeat(50) {
            val raceCleanups = CopyOnWriteArrayList<(Boolean) -> Unit>()
            val raceAuth = AuthRepositoryImpl(object : AuthDataSource {
                override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) =
                    completion(null)
                override fun logout(completion: (Boolean) -> Unit) {
                    raceCleanups.add(completion)
                }
            })
            raceAuth.login("synthetic-A", "pw")
            val gen = requireNotNull(raceAuth.state.value.session).generation
            val barrier = CyclicBarrier(2)
            val t1 = thread { barrier.await(); raceAuth.expire(gen) }
            val t2 = thread { barrier.await(); raceAuth.logout() }
            t1.join(5000)
            t2.join(5000)
            assertFalse(t1.isAlive)
            assertFalse(t2.isAlive)
            assertEquals(AuthStatus.SIGNED_OUT, raceAuth.state.value.status)
            assertNull(raceAuth.state.value.session)
            assertTrue(raceAuth.state.value.isCleaningUp)
            assertEquals("동시 expire+logout에서도 외부 정리는 1회만 시작되어야 한다.", 1, raceCleanups.size)
            raceCleanups.single()(true)
            assertFalse(raceAuth.state.value.isCleaningUp)
        }
    }

    @Test
    fun edgeCase_delayedRoomFlowNotification_neverOverwritesNewerStateOrResurrectsAfterLogout() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = IntegratedStressEnvironment(backgroundScope, dispatcher)
            env.loginAndSelect(this, "synthetic-A", termA)

            // 1. 최신 시간표·학습 저장
            val ttJob = launch { env.timetableRepository.refresh() }
            val lrnJob = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            env.timetableCalls.last()(syntheticTimetableResult("2026", "2학기", "최신시간표"))
            env.learningCalls.last()(syntheticLearningResult(termAId, "최신과제"))
            ttJob.join()
            lrnJob.join()
            runCurrent()
            val latestTtSnapshot = env.timetableRepository.state.value.snapshot
            val latestLrnSucceededAt = env.learningRepository.state.value.succeededAt

            // 2. Room Flow가 뒤늦게 과거 알림을 발행해도 쓰기 장벽 안에서 최신 DB를 재조회해 상태를 유지함
            env.timetableCache.emitDelayedNotification(null)
            env.learningCache.emitDelayedNotification(
                LearningState(query = LearningQuery.TODO, status = LearningStatus.EMPTY, attemptedAt = 1L)
            )
            runCurrent()
            assertEquals(latestTtSnapshot, env.timetableRepository.state.value.snapshot)
            assertEquals("최신과제", env.learningRepository.state.value.entries.single().item.title)
            assertEquals(latestLrnSucceededAt, env.learningRepository.state.value.succeededAt)

            // 3. 로그아웃 이후 뒤늦은 Room Flow 알림 도착 → 절대 부활하지 않음
            env.authRepository.logout()
            runCurrent()
            env.timetableCache.emitDelayedNotification(
                CachedTimetable(latestTtSnapshot, evalNow, evalNow, SyncAttemptResult.SUCCESS)
            )
            env.learningCache.emitDelayedNotification(
                LearningState(query = LearningQuery.TODO, status = LearningStatus.READY, attemptedAt = 9999L)
            )
            runCurrent()
            assertNull(env.timetableRepository.state.value.snapshot)
            assertTrue(env.learningRepository.state.value.entries.isEmpty())
        }

    // -------------------------------------------------------------------------
    // Section 7: 알려진 위험 — (1) 로그아웃 정리 중 강제 종료, (2) 외부 LMS 콜백 장기 정체
    // -------------------------------------------------------------------------

    @Test
    fun knownRisk_processKillDuringLogoutCleanup_documentsIsolationAndOrphanedSameUserBoundary() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val sharedTimetableCache = ControlledTimetableCache()
            val sharedLearningCache = ControlledLearningCache()
            val sharedSemesterStore = ControlledSemesterStore()

            // 프로세스 1: 계정 A 로그인 → 시간표·학습 캐시 저장
            val process1 = IntegratedStressEnvironment(
                scope = backgroundScope,
                dispatcher = dispatcher,
                timetableCache = sharedTimetableCache,
                learningCache = sharedLearningCache,
                semesterStore = sharedSemesterStore
            )
            process1.loginAndSelect(this, "synthetic-A", termA)
            val ttJob = launch { process1.timetableRepository.refresh() }
            val lrnJob = launch { process1.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            process1.timetableCalls.last()(syntheticTimetableResult("2026", "2학기", "계정A캐시"))
            process1.learningCalls.last()(syntheticLearningResult(termAId, "계정A과제"))
            ttJob.join()
            lrnJob.join()
            runCurrent()

            // 로그아웃 정리 도중 프로세스 강제 종료 시뮬레이션: 디스크(Room/DataStore)가 지워지기 전에 프로세스 종료됨
            assertTrue(sharedTimetableCache.records.value.isNotEmpty())
            assertTrue(sharedLearningCache.records.value.isNotEmpty())
            assertNotNull(sharedSemesterStore.storedOption)

            // 프로세스 2: 새 프로세스 시작 (영속 cleanup 표식 없음)
            val process2 = IntegratedStressEnvironment(
                scope = backgroundScope,
                dispatcher = dispatcher,
                timetableCache = sharedTimetableCache,
                learningCache = sharedLearningCache,
                semesterStore = sharedSemesterStore
            )
            runCurrent()

            // 1) 미인증 위젯은 LoginRequired를 유지해 A의 개인정보를 노출하지 않음
            assertEquals(WidgetUiState.LoginRequired, process2.readWidgetState())

            // 2) [알려진 한계 확인] 영속 cleanup 표식이 없으므로, 강제 종료 직후 동일 계정 A가 재로그인하면
            //    정상 프로세스 재시작과 구분되지 않아 잔류 선택·캐시가 복원될 수 있음을 결정적으로 기록한다.
            val processSameUser = IntegratedStressEnvironment(
                scope = backgroundScope,
                dispatcher = dispatcher,
                timetableCache = sharedTimetableCache,
                learningCache = sharedLearningCache,
                semesterStore = sharedSemesterStore
            )
            processSameUser.authRepository.login("synthetic-A", "synthetic-pw")
            runCurrent()
            assertEquals(
                "영속 cleanup 장벽 미구현으로 강제 종료 후 동일 계정 재로그인 시 잔류 선택이 복원된다(M1.5 알려진 위험).",
                termA,
                processSameUser.semesterRepository.state.value.selected
            )

            // 3) 다른 계정 B 로그인 시 소유자 키 격리로 A의 DataStore/Room 데이터가 노출되지 않음
            process2.authRepository.login("synthetic-B", "synthetic-pw")
            runCurrent()
            assertNull("계정 B는 잔류한 계정 A의 학기 선택을 복원하지 않는다.", process2.semesterRepository.state.value.selected)
            process2.semesterRepository.select(termA)
            runCurrent()
            assertNull("계정 B는 잔류한 계정 A의 시간표 캐시를 읽지 않는다.", process2.timetableRepository.state.value.snapshot)
            assertTrue("계정 B는 잔류한 계정 A의 학습 캐시를 읽지 않는다.", process2.learningRepository.state.value.entries.isEmpty())
            assertTrue(process2.readWidgetState() is WidgetUiState.NoData)
        }

    @Test
    fun knownRisk_stalledExternalLmsCallback_holdsSessionMutexWhileInvalidatingQueuedReads() =
        runTest(timeout = 10.seconds) {
            val boundary = LmsSessionBoundary()
            val stalledExternalCallback = CompletableDeferred<Unit>()
            val events = mutableListOf<String>()
            val epochA = boundary.snapshot()

            // 1. 외부 LMS 콜백이 장기간 정체된 상태
            val stalledRead = launch {
                boundary.read(epochA, { events += "stale-1" }) {
                    events += "stalled-read-entered"
                    stalledExternalCallback.await()
                    events += "stalled-read-finished"
                }
            }
            runCurrent()

            // 2. 대기 중인 추가 read와 logout mutate 등록
            val queuedRead = launch {
                boundary.read(epochA, { events += "queued-read-rejected" }) {
                    events += "must-not-run"
                }
            }
            boundary.invalidate()
            val logoutMutate = launch {
                boundary.mutate { events += "logout-executed" }
            }
            runCurrent()

            // 정체 중에는 logout mutate가 Mutex를 획득하지 못함 (외부 라이브러리 비취소 한계)
            assertEquals(listOf("stalled-read-entered", "queued-read-rejected"), events)
            assertFalse(logoutMutate.isCompleted)

            // 3. 구 read는 이미 폐기됐지만 logout은 실제 콜백 완료 후에만 실행됨
            stalledExternalCallback.complete(Unit)
            stalledRead.join()
            queuedRead.join()
            logoutMutate.join()
            assertEquals(
                listOf("stalled-read-entered", "queued-read-rejected", "stalled-read-finished", "logout-executed"),
                events
            )
        }

    // -------------------------------------------------------------------------
    // Helpers & Integrated Fixture
    // -------------------------------------------------------------------------

    private fun syntheticTimetableResult(year: String, term: String, courseName: String): TimetableRemoteResult {
        return TimetableRemoteResult(
            RemoteTimetable(
                year = year,
                term = term,
                cells = listOf(
                    RemoteTimetableCell(
                        day = "TUESDAY",
                        period = "1",
                        periodTime = "09:00~10:15",
                        name = courseName,
                        professor = "합성교수",
                        time = "09:00-10:15",
                        classroom = "합성관 101"
                    )
                )
            )
        )
    }

    private fun syntheticLearningResult(termId: Int, title: String): LearningRemoteResult {
        val dueAtIso = ZonedDateTime.of(2026, 11, 26, 18, 0, 0, 0, kst).toInstant().toString()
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
                            assignmentId = 501,
                            moduleItemId = null,
                            componentId = null,
                            title = title,
                            url = "https://canvas.ssu.ac.kr/courses/101/assignments/501",
                            deadlines = LearningDeadlines(null, dueAtIso, null, null, null)
                        )
                    )
                )
            )
        )
    }

    private class ControlledTimetableCache : MemoryTimetableCache() {
        val extraNotifications = MutableSharedFlow<CachedTimetable?>(extraBufferCapacity = 8)
        var writeGate: CompletableDeferred<Unit>? = null
        val entered = CompletableDeferred<Unit>()
        var writeCount = 0

        override fun observe(scope: CacheScope): Flow<CachedTimetable?> =
            merge(super.observe(scope), extraNotifications)

        override suspend fun replace(
            scope: CacheScope,
            snapshot: TimetableSnapshot,
            attemptedAt: Instant,
            succeededAt: Instant
        ) {
            entered.complete(Unit)
            writeGate?.await()
            writeCount++
            super.replace(scope, snapshot, attemptedAt, succeededAt)
        }

        fun emitDelayedNotification(value: CachedTimetable?) {
            extraNotifications.tryEmit(value)
        }
    }

    private class ControlledLearningCache : LearningCache {
        val records = MutableStateFlow<Map<String, LearningState>>(emptyMap())
        val extraNotifications = MutableSharedFlow<LearningState?>(extraBufferCapacity = 8)
        var writeCount = 0

        override fun observe(scope: CacheScope): Flow<LearningState?> =
            merge(records.map { map -> map[scope.key] }, extraNotifications)

        override suspend fun read(scope: CacheScope): LearningState? = records.value[scope.key]

        override suspend fun save(
            scope: CacheScope,
            state: LearningState,
            completeCourses: Set<Int>,
            courseIds: Set<Int>,
            attemptedAt: Long,
            succeededAt: Long
        ) {
            writeCount++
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

        fun emitDelayedNotification(value: LearningState?) {
            extraNotifications.tryEmit(value)
        }
    }

    private class ControlledSemesterStore : SelectedSemesterStore {
        var owner: String? = null
        var storedOption: SemesterOption? = null
        var writeGate: CompletableDeferred<Unit>? = null

        override suspend fun read(studentNumber: String): SemesterOption? {
            return if (owner == studentNumber) storedOption else null
        }

        override suspend fun write(studentNumber: String, option: SemesterOption) {
            writeGate?.await()
            owner = studentNumber
            storedOption = option
        }

        override suspend fun clear() {
            owner = null
            storedOption = null
        }
    }

    private inner class IntegratedStressEnvironment(
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher,
        val timetableCache: ControlledTimetableCache = ControlledTimetableCache(),
        val learningCache: ControlledLearningCache = ControlledLearningCache(),
        val semesterStore: ControlledSemesterStore = ControlledSemesterStore()
    ) {
        val events = mutableListOf<String>()
        val renderedWidgetStates = mutableListOf<WidgetUiState>()
        val timetableCalls = mutableListOf<(TimetableRemoteResult) -> Unit>()
        val learningCalls = mutableListOf<(LearningRemoteResult) -> Unit>()
        var failCacheDelete = false
        var onBeforeWidgetNotifyFromTimetable: (() -> Unit)? = null
        private var logicalClock = 1_763_900_000_000L

        val authRepository: AuthRepositoryImpl
        val semesterRepository: SemesterRepositoryImpl
        val timetableRepository: TimetableRepositoryImpl
        val learningRepository: LearningRepositoryImpl
        val widgetCacheReader: RoomWidgetCacheReader
        val widgetCoordinator: WidgetRefreshCoordinator
        val widgetObserver: WidgetRefreshEventObserver

        init {
            authRepository = AuthRepositoryImpl(object : AuthDataSource {
                override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) =
                    completion(null)
                override fun logout(completion: (Boolean) -> Unit) = completion(true)
            }) { completion ->
                scope.launch {
                    val success = try {
                        semesterRepository.clearForLogout {
                            if (failCacheDelete) throw IOException("synthetic-delete-failure")
                            events += "delete"
                            timetableCache.records.value = emptyMap()
                            learningCache.records.value = emptyMap()
                        }
                        true
                    } catch (_: Exception) {
                        false
                    } finally {
                        widgetCoordinator.requestImmediateLogoutCleanup()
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
                store = semesterStore,
                scope = scope
            )

            widgetCacheReader = RoomWidgetCacheReader(
                authRepository = authRepository,
                semesterRepository = semesterRepository,
                timetableSource = object : ReadOnlyTimetableCacheSource {
                    override suspend fun read(scope: CacheScope) = timetableCache.read(scope)
                },
                learningSource = object : ReadOnlyLearningCacheSource {
                    override suspend fun read(scope: CacheScope) = learningCache.read(scope)
                },
                ioDispatcher = dispatcher
            )

            widgetCoordinator = WidgetRefreshCoordinator(
                executeRefresh = { _ ->
                    val state = readWidgetState()
                    renderedWidgetStates.add(state)
                    WidgetRefreshOutcome.SUCCEEDED
                },
                periodicScheduler = object : WidgetPeriodicRefreshScheduler {
                    override fun ensureScheduled() = Unit
                    override fun cancelIfUnused() = Unit
                },
                coordinatorScope = scope
            )

            widgetObserver = WidgetRefreshEventObserver(
                authRepository = authRepository,
                semesterRepository = semesterRepository,
                coordinator = widgetCoordinator,
                scope = scope
            )
            widgetObserver.start()

            timetableRepository = TimetableRepositoryImpl(
                auth = authRepository,
                semesters = semesterRepository,
                source = TimetableRemoteDataSource { _, _, completion -> timetableCalls += completion },
                scope = scope,
                cache = timetableCache,
                onCacheCommitted = {
                    onBeforeWidgetNotifyFromTimetable?.invoke()
                    widgetCoordinator.enqueueRefresh(WidgetRefreshReason.TIMETABLE_CACHE_UPDATED)
                }
            )

            learningRepository = LearningRepositoryImpl(
                auth = authRepository,
                semesters = semesterRepository,
                source = LearningRemoteDataSource { _, _, _, completion -> learningCalls += completion },
                scope = scope,
                cache = learningCache,
                now = { logicalClock += 1_000L; logicalClock },
                onCacheCommitted = {
                    widgetCoordinator.enqueueRefresh(WidgetRefreshReason.LEARNING_CACHE_UPDATED)
                }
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

        suspend fun readWidgetState(): WidgetUiState {
            val cacheResult = widgetCacheReader.readCurrentScope()
            return WidgetUiStateMapper.map(
                result = cacheResult,
                sizeTier = WidgetSizeTier.LARGE,
                now = evalNow
            )
        }
    }
}
