package kr.ac.ssu.learningschedule.feature.widget

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kr.ac.ssu.learningschedule.core.datastore.SelectedSemesterStore
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.core.sync.SyncAttemptResult
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterListResult
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.data.repository.SemesterRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.learning.data.cache.LearningCache
import kr.ac.ssu.learningschedule.feature.learning.data.cache.LearningIdentity
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningDeadlines
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteDataSource
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteResult
import kr.ac.ssu.learningschedule.feature.learning.data.remote.RemoteLearningCourse
import kr.ac.ssu.learningschedule.feature.learning.data.remote.RemoteLearningItem
import kr.ac.ssu.learningschedule.feature.learning.data.repository.LearningRepositoryImpl
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningFailure
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.timetable.MemoryTimetableCache
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.RemoteTimetable
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.RemoteTimetableCell
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.TimetableRemoteDataSource
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.TimetableRemoteResult
import kr.ac.ssu.learningschedule.feature.timetable.data.repository.TimetableRepositoryImpl
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableStatus
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshCoordinator
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshEventObserver
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshOutcome
import kr.ac.ssu.learningschedule.feature.widget.data.ReadOnlyLearningCacheSource
import kr.ac.ssu.learningschedule.feature.widget.data.ReadOnlyTimetableCacheSource
import kr.ac.ssu.learningschedule.feature.widget.data.RoomWidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetScopeValidation
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSectionAvailability
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetPeriodicRefreshScheduler
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshReason
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetReadFailureKind
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiState
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiStateMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M5.2 위젯·부분 성공·실패 경합 스트레스 테스트:
 * - 시나리오 F: 위젯 주기 Worker 실행 중 로그아웃 (우선순위, 개인정보 비노출, 학교 네트워크 무호출)
 * - 시나리오 G: 부분 성공·정상 0건·실패·인증 만료 직후 성공 응답 도착 경합
 * - 추가 경계: 위젯 갱신과 시간표 캐시 교체 동시 실행, 다수 위젯 인스턴스 갱신 이벤트 겹침
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WidgetLogoutAndCacheRaceStressTest {

    private val kst = ZoneId.of("Asia/Seoul")
    private val evalNow: Instant = ZonedDateTime.of(2026, 11, 24, 9, 30, 0, 0, kst).toInstant()
    private val dueAtIso: String = ZonedDateTime.of(2026, 11, 26, 18, 0, 0, 0, kst).toInstant().toString()
    private val termAId = 20262
    private val termA = SemesterOption(termAId, "합성 2026-2", semester = Semester(2026, "2학기"))

    // -------------------------------------------------------------------------
    // Scenario F: 위젯 Worker 실행 중 로그아웃
    // -------------------------------------------------------------------------

    @Test
    fun scenarioF_widgetWorkerRunningDuringLogout_keepsLoginRequiredAndMakesZeroNetworkCalls() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = WidgetRaceEnvironment(backgroundScope, dispatcher)
            env.loginAndSelect(this, "synthetic-A", termA)

            // 1. 기존 사용자 캐시 준비
            val ttInit = launch { env.timetableRepository.refresh() }
            val lrnInit = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            env.timetableCalls.last()(timetableResult("운영체제-01"))
            env.learningCalls.last()(learningResult(termAId, 101, "합성과제-1"))
            ttInit.join()
            lrnInit.join()
            runCurrent()
            assertTrue(env.renderedStates.last() is WidgetUiState.Summary)

            val networkCallsBeforeWorker = env.timetableCalls.size + env.learningCalls.size

            // 2. 위젯 주기 갱신(PERIODIC_RECONCILE) 시작 후 캐시 읽기 중 보류
            env.cacheReadGate = CompletableDeferred()
            val workerJob = async {
                env.widgetCoordinator.requestRefresh(WidgetRefreshReason.PERIODIC_RECONCILE)
            }
            runCurrent()
            assertTrue("위젯 주기 갱신이 캐시 읽기 단계에 진입해야 한다.", env.cacheReadEntered.isCompleted)

            // 3. 갱신 도중 로그아웃 발생 + 다수의 일반 갱신 이벤트 겹침
            env.authRepository.logout()
            env.widgetCoordinator.enqueueRefresh(WidgetRefreshReason.DISPLAY_SETTINGS_CHANGED)
            env.widgetCoordinator.enqueueRefresh(WidgetRefreshReason.TIMETABLE_CACHE_UPDATED)
            runCurrent()

            // 4. 보류된 주기 갱신 해제
            env.cacheReadGate!!.complete(Unit)
            workerJob.await()
            runCurrent()

            // 5. 검증: 최종 상태는 LoginRequired, 이전 개인정보 미재표시, 학교 네트워크 호출 0건
            assertEquals(WidgetUiState.LoginRequired, env.renderedStates.last())
            assertEquals(WidgetRefreshReason.LOGOUT, env.widgetCoordinator.state.value.lastReason)
            assertTrue(env.widgetCoordinator.state.value.logoutCleanupCount >= 1L)
            assertEquals(
                "위젯 Worker/갱신은 학교 서버에 새 네트워크 요청을 보내면 안 된다.",
                networkCallsBeforeWorker,
                env.timetableCalls.size + env.learningCalls.size
            )

            // 읽기 직후·렌더링 직전(isScopeStillValid)에도 로그아웃이 반영되어 차단됨
            assertEquals(WidgetUiState.LoginRequired, env.readCurrentWidgetState())
        }

    @Test
    fun scenarioF_postReadPreApplyLogout_rejectsStaleWidgetSnapshotBeforeGlanceRender() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = WidgetRaceEnvironment(backgroundScope, dispatcher)
            env.loginAndSelect(this, "synthetic-A", termA)

            val ttInit = launch { env.timetableRepository.refresh() }
            runCurrent()
            env.timetableCalls.last()(timetableResult("알고리즘-01"))
            ttInit.join()
            runCurrent()

            // 캐시 읽기는 성공했으나 Glance 적용 직전 로그아웃이 발생한 경계
            val readBeforeLogout = env.widgetCacheReader.readCurrentScope() as WidgetCacheReadResult.Available
            env.authRepository.logout()
            runCurrent()

            assertEquals(
                WidgetScopeValidation.UNAUTHENTICATED,
                env.widgetCacheReader.isScopeStillValid(readBeforeLogout.snapshot.scope)
            )
        }

    // -------------------------------------------------------------------------
    // Scenario G: 부분 성공·정상 0건·실패·인증 만료 직후 성공 응답 도착 경합
    // -------------------------------------------------------------------------

    @Test
    fun scenarioG_timetableSuccessWithLearningFailure_andReversePartialState_preserveSucceededAt() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = WidgetRaceEnvironment(backgroundScope, dispatcher)
            env.loginAndSelect(this, "synthetic-A", termA)

            // [조합 1] 시간표 성공 + 학습 실패 (이전 학습 캐시 없음)
            val tt1 = launch { env.timetableRepository.refresh() }
            val lrn1 = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            env.timetableCalls.last()(timetableResult("네트워크-01"))
            env.learningCalls.last()(LearningRemoteResult(failure = LearningFailure.NETWORK))
            tt1.join()
            lrn1.join()
            runCurrent()

            val summary1 = env.readCurrentWidgetState() as WidgetUiState.Summary
            assertTrue("학습 실패는 hasSyncWarning으로 표시되어야 한다.", summary1.hasSyncWarning)
            assertEquals(WidgetSectionAvailability.AVAILABLE, summary1.classSection?.availability)
            assertEquals(WidgetSectionAvailability.SYNC_FAILED_NO_CACHE, summary1.learningSection?.availability)
            assertNotNull("시간표 성공 시각은 유지되어야 한다.", summary1.lastSyncedText)

            val preservedTimetableSucceededAt = requireNotNull(env.timetableRepository.state.value.succeededAt)

            // [조합 2] 시간표 실패(이전 캐시 유지) + 학습 성공
            val tt2 = launch { env.timetableRepository.refresh() }
            val lrn2 = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            env.timetableCalls.last()(TimetableRemoteResult(failure = TimetableFailure.SERVICE))
            env.learningCalls.last()(learningResult(termAId, 201, "합성과제-성공"))
            tt2.join()
            lrn2.join()
            runCurrent()

            assertEquals(TimetableStatus.FAILED, env.timetableRepository.state.value.status)
            assertEquals(
                "시간표 실패 시 이전 성공 시각이 보존되어야 한다.",
                preservedTimetableSucceededAt,
                env.timetableRepository.state.value.succeededAt
            )
            assertEquals("네트워크-01", env.timetableRepository.state.value.snapshot?.observations?.single()?.name)
            assertEquals(LearningStatus.READY, env.learningRepository.state.value.status)

            val summary2 = env.readCurrentWidgetState() as WidgetUiState.Summary
            assertTrue(summary2.hasSyncWarning)
            assertEquals("네트워크-01", summary2.classSection?.currentClasses?.single()?.subjectName)
            assertEquals("합성과제-성공", summary2.learningSection?.items?.single()?.title)
        }

    @Test
    fun scenarioG_normalEmptyDistinguishedFromFailure_andPartialCourseFailureDoesNotMasqueradeAsReady() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = WidgetRaceEnvironment(backgroundScope, dispatcher)
            env.loginAndSelect(this, "synthetic-A", termA)

            // 1. 초기 실패(캐시 없음) → Widget은 SYNC_FAILED_NO_CACHE
            val failTt = launch { env.timetableRepository.refresh() }
            val failLrn = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            env.timetableCalls.last()(TimetableRemoteResult(failure = TimetableFailure.NETWORK))
            env.learningCalls.last()(LearningRemoteResult(failure = LearningFailure.NETWORK))
            failTt.join()
            failLrn.join()
            runCurrent()
            val failedWidget = env.readCurrentWidgetState() as WidgetUiState.ReadFailed
            assertEquals(WidgetReadFailureKind.SYNC_FAILED_NO_CACHE, failedWidget.kind)

            // 2. 정상 0건(EMPTY) → 실패와 구별되고 성공 시각 갱신, 다른 조회 범위(SUBJECTS_COMPARISON) 보존
            val compInit = launch { env.learningRepository.refresh(LearningQuery.SUBJECTS_COMPARISON) }
            runCurrent()
            env.learningCalls.last()(learningResult(termAId, 301, "비교범위과제"))
            compInit.join()
            runCurrent()

            val emptyTt = launch { env.timetableRepository.refresh() }
            val emptyLrn = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            env.timetableCalls.last()(TimetableRemoteResult(RemoteTimetable("2026", "2학기", emptyList())))
            env.learningCalls.last()(LearningRemoteResult(emptyList()))
            emptyTt.join()
            emptyLrn.join()
            runCurrent()

            assertEquals(TimetableStatus.EMPTY, env.timetableRepository.state.value.status)
            assertEquals(SyncAttemptResult.EMPTY, env.timetableRepository.state.value.attemptResult)
            assertNotNull(env.timetableRepository.state.value.succeededAt)
            assertEquals(LearningStatus.EMPTY, env.learningRepository.state.value.status)
            assertNotNull(env.learningRepository.state.value.succeededAt)

            val emptyWidget = env.readCurrentWidgetState() as WidgetUiState.NoData
            assertTrue("정상 0건은 isSyncedEmpty=true로 네트워크 실패와 구별되어야 한다.", emptyWidget.isSyncedEmpty)
            assertNotNull(emptyWidget.lastSyncedText)

            // TODO 0건이 SUBJECTS_COMPARISON 범위의 데이터를 삭제하지 않았는지 확인
            val compScope = LearningIdentity.scope(
                CacheScope.ownerKey("synthetic-A"),
                termAId,
                LearningQuery.SUBJECTS_COMPARISON
            )
            assertEquals(1, env.learningCache.read(compScope)?.entries?.size)

            // 3. 학습 일부 강좌 권한 실패 → PARTIAL 유지(전체 READY 둔갑 금지) + 기존 성공 시각 보존
            val todoFullSucceededAt = requireNotNull(env.learningRepository.state.value.succeededAt)
            val partialJob = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            env.learningCalls.last()(
                LearningRemoteResult(
                    courses = listOf(
                        RemoteLearningCourse(
                            id = 401,
                            termId = termAId,
                            name = "성공강좌",
                            permissionFailed = false,
                            items = listOf(
                                RemoteLearningItem(
                                    type = "assignment",
                                    assignmentId = 1,
                                    moduleItemId = null,
                                    componentId = null,
                                    title = "정상과제",
                                    url = "https://canvas.ssu.ac.kr/courses/401/assignments/1",
                                    deadlines = LearningDeadlines(null, dueAtIso, null, null, null)
                                )
                            )
                        ),
                        RemoteLearningCourse(
                            id = 402,
                            termId = termAId,
                            name = "실패강좌",
                            permissionFailed = true,
                            items = emptyList()
                        )
                    )
                )
            )
            partialJob.join()
            runCurrent()

            assertEquals(
                "일부 강좌 실패는 전체 READY가 아니라 PARTIAL이어야 한다.",
                LearningStatus.PARTIAL,
                env.learningRepository.state.value.status
            )
            assertEquals(1, env.learningRepository.state.value.permissionFailedCourses)
            assertEquals(
                "부분 실패는 전체 마지막 성공 시각을 덮어쓰지 않아야 한다.",
                todoFullSucceededAt,
                env.learningRepository.state.value.succeededAt
            )
        }

    @Test
    fun scenarioG_successResponseArrivingRightAfterAuthExpiration_isRejectedEverywhere() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = WidgetRaceEnvironment(backgroundScope, dispatcher)
            env.loginAndSelect(this, "synthetic-A", termA)

            // 시간표·학습 요청 동시 진행
            val ttJob = launch { env.timetableRepository.refresh() }
            val lrnJob = launch { env.learningRepository.refresh(LearningQuery.TODO) }
            runCurrent()
            val ttCb = env.timetableCalls.last()
            val lrnCb = env.learningCalls.last()

            // 학습 요청이 EXPIRED를 수신해 즉시 인증 만료 발생
            lrnCb(LearningRemoteResult(failure = LearningFailure.EXPIRED))
            lrnJob.join()
            runCurrent()
            assertEquals(AuthFailure.EXPIRED, env.authRepository.state.value.failure)
            assertNull(env.authRepository.state.value.session)

            // 인증 만료 직후 시간표 성공 응답이 도착해도 저장·표시·위젯 반영 모두 차단
            ttCb(timetableResult("만료직후지연시간표"))
            ttJob.join()
            runCurrent()

            assertTrue(env.timetableCache.records.value.isEmpty())
            assertNull(env.timetableRepository.state.value.snapshot)
            assertEquals(WidgetUiState.LoginRequired, env.renderedStates.last())
        }

    // -------------------------------------------------------------------------
    // Section 5: 위젯 갱신과 시간표 캐시 교체 동시 실행 & 다수 위젯 인스턴스 이벤트 겹침
    // -------------------------------------------------------------------------

    @Test
    fun edgeCase_concurrentWidgetRefreshAndTimetableReplacement_convergesToLatestAndCoalescesBursts() =
        runTest(timeout = 10.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val env = WidgetRaceEnvironment(backgroundScope, dispatcher)
            env.loginAndSelect(this, "synthetic-A", termA)

            // 초기 시간표 저장
            val first = launch { env.timetableRepository.refresh() }
            runCurrent()
            env.timetableCalls.last()(timetableResult("이전수업-01"))
            first.join()
            runCurrent()

            val refreshCountBefore = env.refreshExecutions.get()

            // 위젯 갱신이 진행 중인 상태에서 시간표 캐시 교체 + 다수 위젯 인스턴스 갱신 이벤트가 겹침
            env.cacheReadGate = CompletableDeferred()
            val inFlightWidget = async {
                env.widgetCoordinator.requestRefresh(WidgetRefreshReason.PERIODIC_RECONCILE)
            }
            runCurrent()
            assertTrue(env.cacheReadEntered.isCompleted)

            // 동시 시간표 교체 완료 → onCacheCommitted가 위젯 갱신 예약
            val replaceJob = launch { env.timetableRepository.refresh() }
            runCurrent()
            env.timetableCalls.last()(timetableResult("교체된최신수업-02"))
            replaceJob.join()
            runCurrent()

            // 다수 위젯 인스턴스(소형/중형/대형)에서 중복 이벤트 5회 연쇄 발생
            repeat(5) {
                env.widgetCoordinator.enqueueRefresh(WidgetRefreshReason.DISPLAY_SETTINGS_CHANGED)
            }
            runCurrent()

            // 진행 중 위젯 갱신 해제 → 병합된 후속 1회 패스가 최신 교체 시간표로 수렴
            env.cacheReadGate!!.complete(Unit)
            inFlightWidget.await()
            runCurrent()

            val finalSummary = env.renderedStates.last() as WidgetUiState.Summary
            assertEquals("교체된최신수업-02", finalSummary.classSection?.currentClasses?.single()?.subjectName)
            val totalAddedExecutions = env.refreshExecutions.get() - refreshCountBefore
            assertTrue(
                "겹친 6건 이상의 일반 갱신 이벤트는 2회 이하로 병합되어야 한다(실제: $totalAddedExecutions).",
                totalAddedExecutions <= 2
            )
        }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun timetableResult(courseName: String): TimetableRemoteResult {
        return TimetableRemoteResult(
            RemoteTimetable(
                year = "2026",
                term = "2학기",
                cells = listOf(
                    RemoteTimetableCell(
                        day = "TUESDAY",
                        period = "1",
                        periodTime = "09:00~10:15",
                        name = courseName,
                        professor = "합성교수",
                        time = "09:00-10:15",
                        classroom = "합성관 201"
                    )
                )
            )
        )
    }

    private fun learningResult(termId: Int, courseId: Int, title: String): LearningRemoteResult {
        return LearningRemoteResult(
            courses = listOf(
                RemoteLearningCourse(
                    id = courseId,
                    termId = termId,
                    name = "합성강좌-$courseId",
                    permissionFailed = false,
                    items = listOf(
                        RemoteLearningItem(
                            type = "assignment",
                            assignmentId = 1,
                            moduleItemId = null,
                            componentId = null,
                            title = title,
                            url = "https://canvas.ssu.ac.kr/courses/$courseId/assignments/1",
                            deadlines = LearningDeadlines(null, dueAtIso, null, null, null)
                        )
                    )
                )
            )
        )
    }

    private class SimpleLearningCache : LearningCache {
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
                permissionFailedCourses = state.permissionFailedCourses,
                succeededAt = if (full) succeededAt else old?.succeededAt,
                attemptedAt = attemptedAt
            ))
        }
    }

    private inner class WidgetRaceEnvironment(
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher
    ) {
        val timetableCache = MemoryTimetableCache()
        val learningCache = SimpleLearningCache()
        val timetableCalls = mutableListOf<(TimetableRemoteResult) -> Unit>()
        val learningCalls = mutableListOf<(LearningRemoteResult) -> Unit>()
        val renderedStates = mutableListOf<WidgetUiState>()
        val refreshExecutions = AtomicInteger(0)
        var cacheReadGate: CompletableDeferred<Unit>? = null
        val cacheReadEntered = CompletableDeferred<Unit>()
        private var storedSemester: SemesterOption? = null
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
                        completion(SemesterListResult(listOf(termA)))
                },
                store = object : SelectedSemesterStore {
                    override suspend fun read(studentNumber: String) = storedSemester
                    override suspend fun write(studentNumber: String, option: SemesterOption) {
                        storedSemester = option
                    }
                    override suspend fun clear() {
                        storedSemester = null
                    }
                },
                scope = scope
            )

            widgetCacheReader = RoomWidgetCacheReader(
                authRepository = authRepository,
                semesterRepository = semesterRepository,
                timetableSource = object : ReadOnlyTimetableCacheSource {
                    override suspend fun read(scope: CacheScope) =
                        cacheReadGate?.let { gate ->
                            cacheReadEntered.complete(Unit)
                            gate.await()
                            timetableCache.read(scope)
                        } ?: timetableCache.read(scope)
                },
                learningSource = object : ReadOnlyLearningCacheSource {
                    override suspend fun read(scope: CacheScope) = learningCache.read(scope)
                },
                ioDispatcher = dispatcher
            )

            widgetCoordinator = WidgetRefreshCoordinator(
                executeRefresh = { _ ->
                    refreshExecutions.incrementAndGet()
                    val ui = readCurrentWidgetState()
                    renderedStates.add(ui)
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

        suspend fun readCurrentWidgetState(): WidgetUiState {
            val result = widgetCacheReader.readCurrentScope()
            return WidgetUiStateMapper.map(result = result, sizeTier = WidgetSizeTier.LARGE, now = evalNow)
        }
    }
}
