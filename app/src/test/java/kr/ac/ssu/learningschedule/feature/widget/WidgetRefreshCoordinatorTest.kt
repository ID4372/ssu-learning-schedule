package kr.ac.ssu.learningschedule.feature.widget

import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthState
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthStatus
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository
import kr.ac.ssu.learningschedule.feature.learning.data.cache.LearningCache
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteDataSource
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteResult
import kr.ac.ssu.learningschedule.feature.learning.data.remote.RemoteLearningCourse
import kr.ac.ssu.learningschedule.feature.learning.data.repository.LearningRepositoryImpl
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.timetable.MemoryTimetableCache
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.RemoteTimetable
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.RemoteTimetableCell
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.TimetableRemoteDataSource
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.TimetableRemoteResult
import kr.ac.ssu.learningschedule.feature.timetable.data.repository.TimetableRepositoryImpl
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshCoordinator
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshEventObserver
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshOutcome
import kr.ac.ssu.learningschedule.feature.widget.data.ReadOnlyLearningCacheSource
import kr.ac.ssu.learningschedule.feature.widget.data.ReadOnlyTimetableCacheSource
import kr.ac.ssu.learningschedule.feature.widget.data.RoomWidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetScopeValidation
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetPeriodicRefreshScheduler
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshReason
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiState
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiStateMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WidgetRefreshCoordinatorTest {

    private val kst = ZoneId.of("Asia/Seoul")

    @Test
    fun coalescesBurstyRegularRefreshesAndPrioritizesImmediateLogoutWithoutCancellationAbort() = runTest {
        val gate = CompletableDeferred<Unit>()
        val executedReasons = mutableListOf<WidgetRefreshReason>()
        val scheduler = RecordingScheduler()

        val coordinator = WidgetRefreshCoordinator(
            executeRefresh = { reason ->
                executedReasons.add(reason)
                if (executedReasons.size == 1) {
                    gate.await()
                }
                WidgetRefreshOutcome.SUCCEEDED
            },
            periodicScheduler = scheduler,
            coordinatorScope = backgroundScope
        )

        // 첫 번째 일반 갱신이 진행 중일 때 연속 일반 이벤트가 몰리면 하나로 병합된다.
        val firstJob = async { coordinator.requestRefresh(WidgetRefreshReason.TIMETABLE_CACHE_UPDATED) }
        runCurrent()
        coordinator.enqueueRefresh(WidgetRefreshReason.LEARNING_CACHE_UPDATED)
        coordinator.enqueueRefresh(WidgetRefreshReason.DISPLAY_SETTINGS_CHANGED)
        runCurrent()

        // 로그아웃 정리는 이전 일반 예약을 무효화하고 호출자 취소에도 중단되지 않는다.
        val logoutJob = launch { coordinator.requestImmediateLogoutCleanup() }
        runCurrent()
        logoutJob.cancel()

        gate.complete(Unit)
        firstJob.await()
        advanceUntilIdle()

        assertEquals(
            listOf(WidgetRefreshReason.TIMETABLE_CACHE_UPDATED, WidgetRefreshReason.LOGOUT),
            executedReasons
        )
        assertEquals(WidgetRefreshReason.LOGOUT, coordinator.state.value.lastReason)
        assertEquals(1L, coordinator.state.value.logoutCleanupCount)

        // 주기 스케줄러 활성/해제 위임 검증
        coordinator.onWidgetsActive()
        coordinator.onWidgetsActive()
        coordinator.onAllWidgetsRemoved()
        assertEquals(2, scheduler.ensureCalls)
        assertEquals(1, scheduler.cancelCalls)
    }

    @Test
    fun refreshFailureIsCapturedWithoutCrashingLogoutOrCoordinator() = runTest {
        val coordinator = WidgetRefreshCoordinator(
            executeRefresh = { throw IllegalStateException("Launcher unavailable") },
            periodicScheduler = RecordingScheduler(),
            coordinatorScope = backgroundScope
        )

        val outcome = coordinator.requestImmediateLogoutCleanup()
        assertEquals(WidgetRefreshOutcome.FAILED, outcome)
        assertEquals(WidgetRefreshOutcome.FAILED, coordinator.state.value.lastOutcome)
        assertEquals(1L, coordinator.state.value.logoutCleanupCount)
    }

    @Test
    fun eventObserverDispatchesLoginSemesterChangeAccountSwitchAndImmediateLogout() = runTest {
        val auth = FakeAuthRepository(AuthState(status = AuthStatus.SIGNED_OUT))
        val semester = FakeSemesterRepository(SemesterSelectionState())
        val reasons = mutableListOf<WidgetRefreshReason>()
        val coordinator = WidgetRefreshCoordinator(
            executeRefresh = { reason ->
                reasons.add(reason)
                WidgetRefreshOutcome.SUCCEEDED
            },
            periodicScheduler = RecordingScheduler(),
            coordinatorScope = backgroundScope
        )
        val observer = WidgetRefreshEventObserver(
            authRepository = auth,
            semesterRepository = semester,
            coordinator = coordinator,
            scope = backgroundScope
        )
        observer.start()
        runCurrent()

        val termA = SemesterOption(20261, "2026-1", semester = Semester(2026, "1학기"))
        val termB = SemesterOption(20262, "2026-2", semester = Semester(2026, "2학기"))
        val sessionA = AuthSession("20240001", 1L)

        // 1. 로그인 + 복원 중(isRestoring)은 건너뛰고, 안정 학기 확정 시 LOGIN_OR_SCOPE_READY 발행
        auth.mutableState.value = AuthState(AuthStatus.AUTHENTICATED, 1L, sessionA)
        semester.mutableState.value = SemesterSelectionState(session = sessionA, isRestoring = true)
        runCurrent()
        assertTrue(reasons.isEmpty())

        semester.mutableState.value = SemesterSelectionState(
            session = sessionA,
            selected = termA,
            selectionGeneration = 1L
        )
        runCurrent()
        assertEquals(listOf(WidgetRefreshReason.LOGIN_OR_SCOPE_READY), reasons)

        // 2. 학기 저장 중(isSaving=true)은 건너뛰고 저장 완료 후 세대 증가 시 SEMESTER_CHANGED 발행
        semester.mutableState.value = semester.mutableState.value.copy(isSaving = true)
        runCurrent()
        assertEquals(1, reasons.size)

        semester.mutableState.value = SemesterSelectionState(
            session = sessionA,
            selected = termB,
            selectionGeneration = 2L
        )
        runCurrent()
        assertEquals(WidgetRefreshReason.SEMESTER_CHANGED, reasons.last())

        // 3. 학기 A → B → A 전환도 세대(selectionGeneration=3L) 변경으로 갱신 트리거
        semester.mutableState.value = SemesterSelectionState(
            session = sessionA,
            selected = termA,
            selectionGeneration = 3L
        )
        runCurrent()
        assertEquals(3, reasons.size)
        assertEquals(WidgetRefreshReason.SEMESTER_CHANGED, reasons.last())

        // 4. 로그아웃 정리 진입 시 즉시 LOGOUT 발행
        auth.mutableState.value = AuthState(status = AuthStatus.SIGNED_OUT, generation = 2L, isCleaningUp = true)
        runCurrent()
        assertEquals(WidgetRefreshReason.LOGOUT, reasons.last())

        // 5. 계정 B 로그인 후 학기 선택 시 LOGIN_OR_SCOPE_READY 발행
        val sessionB = AuthSession("20240002", 3L)
        auth.mutableState.value = AuthState(AuthStatus.AUTHENTICATED, 3L, sessionB)
        semester.mutableState.value = SemesterSelectionState(
            session = sessionB,
            selected = termB,
            selectionGeneration = 4L
        )
        runCurrent()
        assertEquals(WidgetRefreshReason.LOGIN_OR_SCOPE_READY, reasons.last())

        observer.stop()
    }

    @Test
    fun timetableAndLearningRepositoriesNotifyWidgetOnlyAfterValidCacheCommit() = runTest {
        val sessionA = AuthSession("20240001", 1L)
        val semester20262 = Semester(2026, "2학기")
        val term20262 = SemesterOption(20262, "2026-2", semester = semester20262)
        val auth = FakeAuthRepository(AuthState(AuthStatus.AUTHENTICATED, 1L, sessionA))
        val semesters = FakeSemesterRepository(
            SemesterSelectionState(session = sessionA, selected = term20262, selectionGeneration = 1L)
        )

        var timetableCommits = 0
        val timetableCache = FailableTimetableCache()
        val timetableSource = TimetableRemoteDataSource { _, _, completion ->
            completion(
                TimetableRemoteResult(
                    timetable = RemoteTimetable(
                        year = "2026",
                        term = "2학기",
                        cells = listOf(
                            RemoteTimetableCell(
                                day = "TUESDAY",
                                period = "1",
                                periodTime = "09:00~10:15",
                                name = "소프트웨어공학",
                                professor = "홍길동",
                                time = "화 09:00-10:15",
                                classroom = "정보관 301"
                            )
                        )
                    )
                )
            )
        }
        val timetableRepo = TimetableRepositoryImpl(
            auth = auth,
            semesters = semesters,
            source = timetableSource,
            scope = backgroundScope,
            cache = timetableCache,
            onCacheCommitted = { timetableCommits += 1 }
        )

        timetableRepo.refresh()
        assertEquals(1, timetableCommits)

        // 저장소 예외(롤백) 시에는 위젯 갱신을 요청하지 않는다.
        timetableCache.failWrite = true
        timetableRepo.refresh()
        assertEquals(1, timetableCommits)

        // 학습 캐시는 위젯 대상 쿼리(TODO) 저장 성공 시에만 알림, SUBJECTS_COMPARISON이나 저장 실패는 제외한다.
        var learningCommits = 0
        val learningCache = FakeLearningCache()
        val learningSource = LearningRemoteDataSource { _, _, _, completion ->
            completion(
                LearningRemoteResult(
                    courses = listOf(
                        RemoteLearningCourse(
                            id = 101,
                            termId = 20262,
                            name = "소프트웨어공학",
                            permissionFailed = false,
                            items = emptyList()
                        )
                    )
                )
            )
        }
        val learningRepo = LearningRepositoryImpl(
            auth = auth,
            semesters = semesters,
            source = learningSource,
            scope = backgroundScope,
            cache = learningCache,
            onCacheCommitted = { learningCommits += 1 }
        )

        learningRepo.refresh(LearningQuery.TODO)
        assertEquals(1, learningCommits)

        learningRepo.refresh(LearningQuery.SUBJECTS_COMPARISON)
        assertEquals(1, learningCommits)

        learningCache.failSave = true
        learningRepo.refresh(LearningQuery.TODO)
        assertEquals(1, learningCommits)
    }

    @Test
    fun preApplyScopeRevalidationRejectsLogoutReloginAccountSwitchAndAtoBtoAGenerationChange() = runTest {
        val sessionA1 = AuthSession("20240001", 1L)
        val termA = SemesterOption(20261, "2026-1", semester = Semester(2026, "1학기"))
        val termB = SemesterOption(20262, "2026-2", semester = Semester(2026, "2학기"))

        val auth = FakeAuthRepository(AuthState(AuthStatus.AUTHENTICATED, 1L, sessionA1))
        val semester = FakeSemesterRepository(
            SemesterSelectionState(session = sessionA1, selected = termA, selectionGeneration = 1L)
        )
        val reader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = object : ReadOnlyTimetableCacheSource {
                override suspend fun read(scope: CacheScope) = null
            },
            learningSource = object : ReadOnlyLearningCacheSource {
                override suspend fun read(scope: CacheScope) = null
            },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        val initialRead = reader.readCurrentScope() as WidgetCacheReadResult.Empty
        val capturedScope = initialRead.scope
        assertEquals(WidgetScopeValidation.VALID, reader.isScopeStillValid(capturedScope))

        // 1. 학기 A → B → A 전환 시 같은 학기 ID라도 selectionGeneration이 바뀌어 이전 스냅샷은 무효화된다.
        semester.mutableState.value = SemesterSelectionState(session = sessionA1, selected = termB, selectionGeneration = 2L)
        assertEquals(WidgetScopeValidation.SCOPE_CHANGED, reader.isScopeStillValid(capturedScope))
        semester.mutableState.value = SemesterSelectionState(session = sessionA1, selected = termA, selectionGeneration = 3L)
        assertEquals(WidgetScopeValidation.SCOPE_CHANGED, reader.isScopeStillValid(capturedScope))

        // 2. 로그아웃 직후 재로그인(동일 계정, 새 authGeneration)에도 이전 세션 스냅샷은 UNAUTHENTICATED로 거부된다.
        val sessionA2 = AuthSession("20240001", 2L)
        auth.mutableState.value = AuthState(AuthStatus.AUTHENTICATED, 2L, sessionA2)
        semester.mutableState.value = SemesterSelectionState(session = sessionA2, selected = termA, selectionGeneration = 1L)
        assertEquals(WidgetScopeValidation.UNAUTHENTICATED, reader.isScopeStillValid(capturedScope))

        // 3. 다른 계정 전환 및 로그아웃 시 즉시 UNAUTHENTICATED 반환.
        val sessionB = AuthSession("20240002", 3L)
        auth.mutableState.value = AuthState(AuthStatus.AUTHENTICATED, 3L, sessionB)
        assertEquals(WidgetScopeValidation.UNAUTHENTICATED, reader.isScopeStillValid(capturedScope))

        auth.mutableState.value = AuthState(status = AuthStatus.SIGNED_OUT, generation = 4L, session = null)
        assertEquals(WidgetScopeValidation.UNAUTHENTICATED, reader.isScopeStillValid(capturedScope))
    }

    @Test
    fun partialFailureAndDelayedReevaluationPreserveOriginalSucceededAtAndShowStaleNotice() {
        val scope = WidgetVerifiedScope(
            ownerKey = "hashed-owner",
            lmsTermId = 20262,
            academicYear = 2026,
            term = "2학기",
            selectionGeneration = 1L,
            authGeneration = 1L
        )
        val originalSyncedAt = Instant.parse("2026-11-21T01:00:00Z") // KST 11/21 10:00
        val subject = Subject("운영체제-01")
        val firstClass = ClassSession(subject, DayOfWeek.TUESDAY, "정보관 301", LocalTime.of(9, 0), LocalTime.of(10, 15))
        val secondClass = ClassSession(subject, DayOfWeek.TUESDAY, "정보관 302", LocalTime.of(11, 0), LocalTime.of(12, 15))
        val timetableSnapshot = TimetableSnapshot(
            semester = Semester(2026, "2학기", listOf(subject)),
            observations = listOf(
                TimetableObservation(subject, subject.nameAndSection, DayOfWeek.TUESDAY, "1", null, null, "정보관 301", firstClass),
                TimetableObservation(subject, subject.nameAndSection, DayOfWeek.TUESDAY, "3", null, null, "정보관 302", secondClass)
            )
        )

        // 시간표 성공 + 학습 실패(이전 학습 캐시 없음) → 시간표 유지, 일부 실패 + 오래된 정보 안내, 원본 성공 시각 유지
        val snapshotPartial = WidgetCacheSnapshot(
            scope = scope,
            timetable = WidgetTimetableCacheData(
                status = WidgetTimetableCacheStatus.READY,
                snapshot = timetableSnapshot,
                succeededAt = originalSyncedAt
            ),
            learning = WidgetLearningCacheData(
                status = WidgetLearningCacheStatus.FAILED,
                state = null,
                succeededAt = null
            )
        )

        // OS Doze 등으로 주기 재평가가 45분 지연된 시각(화요일 10:30 KST)에 실행되어도
        // 현재/다음 수업만 새 시각으로 재계산되고, 마지막 갱신 시각은 여전히 원본 성공 시각(11/21 10:00)을 유지한다.
        val delayedWorkerEvalNow = ZonedDateTime.of(2026, 11, 24, 10, 30, 0, 0, kst).toInstant()
        val summary = WidgetUiStateMapper.map(
            result = WidgetCacheReadResult.Available(snapshotPartial),
            sizeTier = WidgetSizeTier.MEDIUM,
            now = delayedWorkerEvalNow
        ) as WidgetUiState.Summary

        assertTrue(summary.hasSyncWarning)
        assertNotNull(summary.staleCacheNoticeText)
        assertEquals("마지막 갱신 11/21 10:00", summary.footerText)
        val classSection = requireNotNull(summary.classSection)
        assertTrue(classSection.currentClasses.isEmpty())
        assertEquals("11:00~12:15", classSection.nextClasses.single().timeRangeText)

        // 반대로 학습 성공 + 시간표 실패(이전 시간표 캐시 유지)에서도 정상 학습과 이전 시간표·원본 성공 시각 유지
        val dueAt = ZonedDateTime.of(2026, 11, 26, 18, 0, 0, 0, kst).toInstant()
        val learningSyncedAt = Instant.parse("2026-11-22T03:00:00Z") // KST 11/22 12:00
        val reversePartial = WidgetCacheSnapshot(
            scope = scope,
            timetable = WidgetTimetableCacheData(
                status = WidgetTimetableCacheStatus.FAILED,
                snapshot = timetableSnapshot,
                succeededAt = originalSyncedAt
            ),
            learning = WidgetLearningCacheData(
                status = WidgetLearningCacheStatus.READY,
                state = LearningState(
                    query = LearningQuery.TODO,
                    status = LearningStatus.READY,
                    entries = listOf(
                        LearningEntry(
                            courseId = 10,
                            sourceKey = "assignment:1",
                            item = LearningItem(subject, "프로세스 스케줄링 과제", LearningItemType.ASSIGNMENT, dueAt = dueAt)
                        )
                    ),
                    succeededAt = learningSyncedAt.toEpochMilli()
                ),
                succeededAt = learningSyncedAt
            )
        )

        // 복수 위젯 크기(SMALL/MEDIUM/LARGE)에서 동일 캐시로 일관되게 매핑되고 원본 성공 시각을 보존한다.
        for (tier in WidgetSizeTier.entries) {
            val rendered = WidgetUiStateMapper.map(
                result = WidgetCacheReadResult.Available(reversePartial),
                sizeTier = tier,
                now = delayedWorkerEvalNow
            ) as WidgetUiState.Summary
            assertTrue(rendered.hasSyncWarning)
            assertNotNull(rendered.staleCacheNoticeText)
            assertEquals("마지막 갱신 11/22 12:00", rendered.footerText)
            assertNotNull(rendered.classSection)
            assertNotNull(rendered.learningSection)
        }
    }

    @Test
    fun widgetWorkerAndApplicationPackagesDoNotDependOnSchoolNetworkAdapters() {
        val relative = "src/main/java/kr/ac/ssu/learningschedule/feature/widget"
        val widgetDir = if (File(relative).isDirectory) File(relative) else File("app/$relative")
        val workerFiles = File(widgetDir, "worker").listFiles { file -> file.name.endsWith(".kt") }.orEmpty()
        assertTrue(workerFiles.isNotEmpty())

        val forbidden = listOf(
            "import kr.ac.ssu.learningschedule.core.integration.",
            "import io.github.chlwhdtn03.",
            "import kr.ac.ssu.learningschedule.feature.timetable.data.remote.",
            "import kr.ac.ssu.learningschedule.feature.learning.data.remote.",
            "import kr.ac.ssu.learningschedule.feature.notice.",
            "import kr.ac.ssu.learningschedule.app."
        )
        for (file in workerFiles) {
            for (line in file.readLines()) {
                val trimmed = line.trim()
                if (!trimmed.startsWith("import ")) continue
                for (prefix in forbidden) {
                    assertFalse("Worker 파일 ${file.name}에 금지된 네트워크/앱 의존성이 있습니다: $trimmed", trimmed.startsWith(prefix))
                }
            }
        }
    }

    private class RecordingScheduler : WidgetPeriodicRefreshScheduler {
        var ensureCalls: Int = 0
        var cancelCalls: Int = 0

        override fun ensureScheduled() {
            ensureCalls += 1
        }

        override fun cancelIfUnused() {
            cancelCalls += 1
        }
    }

    private class FakeAuthRepository(initial: AuthState) : AuthRepository {
        val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<AuthState> = mutableState
        override fun login(studentNumber: String, password: String) = Unit
        override fun logout() = Unit
        override fun expire(expectedGeneration: Long) = Unit
    }

    private class FakeSemesterRepository(initial: SemesterSelectionState) : SemesterRepository {
        val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<SemesterSelectionState> = mutableState
        private var sequence = 0L

        override suspend fun refresh() = Unit
        override suspend fun select(option: SemesterOption) = Unit
        override suspend fun bindTimetableSemester(expected: SemesterSelectionState, semester: Semester) = Unit

        override suspend fun beginRequest(scope: String): SemesterRequestContext? {
            val current = mutableState.value
            val session = current.session ?: return null
            sequence += 1L
            return SemesterRequestContext(session, current.selected?.lmsTermId, current.selectionGeneration, scope, sequence)
        }

        override suspend fun commitIfCurrent(
            context: SemesterRequestContext,
            commit: suspend () -> Unit
        ): Boolean {
            val current = mutableState.value
            if (current.session != context.session ||
                current.selected?.lmsTermId != context.termId ||
                current.selectionGeneration != context.selectionGeneration
            ) {
                return false
            }
            commit()
            return mutableState.value.session == context.session &&
                mutableState.value.selectionGeneration == context.selectionGeneration
        }
    }

    private class FailableTimetableCache : MemoryTimetableCache() {
        var failWrite: Boolean = false

        override suspend fun replace(
            scope: CacheScope,
            snapshot: TimetableSnapshot,
            attemptedAt: Instant,
            succeededAt: Instant
        ) {
            if (failWrite) {
                throw IllegalStateException("storage failed")
            }
            super.replace(scope, snapshot, attemptedAt, succeededAt)
        }
    }

    private class FakeLearningCache : LearningCache {
        private val stored = mutableMapOf<CacheScope, LearningState>()
        var failSave: Boolean = false

        override fun observe(scope: CacheScope): Flow<LearningState?> = MutableStateFlow(stored[scope])

        override suspend fun read(scope: CacheScope): LearningState? = stored[scope]

        override suspend fun save(
            scope: CacheScope,
            state: LearningState,
            completeCourses: Set<Int>,
            courseIds: Set<Int>,
            attemptedAt: Long,
            succeededAt: Long
        ) {
            if (failSave) {
                throw IllegalStateException("storage failed")
            }
            stored[scope] = LearningState(
                context = state.context,
                query = state.query,
                status = state.status,
                entries = state.entries,
                failure = state.failure,
                attemptedAt = attemptedAt,
                succeededAt = if (state.status == LearningStatus.FAILED) stored[scope]?.succeededAt else succeededAt
            )
        }
    }
}
