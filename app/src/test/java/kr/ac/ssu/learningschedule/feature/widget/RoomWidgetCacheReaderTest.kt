package kr.ac.ssu.learningschedule.feature.widget

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.core.sync.SyncAttemptResult
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthState
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthStatus
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningFailure
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.CachedTimetable
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.widget.data.ReadOnlyLearningCacheSource
import kr.ac.ssu.learningschedule.feature.widget.data.ReadOnlyTimetableCacheSource
import kr.ac.ssu.learningschedule.feature.widget.data.RoomWidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheFailureReason
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RoomWidgetCacheReaderTest {

    @Test
    fun signedOutOrRestartedProcessReturnsUnauthenticatedWithoutTouchingCache() = runTest {
        val auth = FakeAuthRepository(AuthState(status = AuthStatus.SIGNED_OUT, session = null))
        val semester = FakeSemesterRepository(SemesterSelectionState())
        var timetableReadCount = 0
        var learningReadCount = 0
        val reader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource {
                timetableReadCount += 1
                sampleTimetable()
            },
            learningSource = FakeLearningSource {
                learningReadCount += 1
                sampleLearning()
            },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        val result = reader.readCurrentScope()

        assertEquals(WidgetCacheReadResult.Unauthenticated, result)
        assertEquals(0, timetableReadCount)
        assertEquals(0, learningReadCount)
    }

    @Test
    fun cleaningUpAuthStateReturnsUnauthenticatedWithoutTouchingCache() = runTest {
        val session = AuthSession(studentNumber = "20240001", generation = 2L)
        val auth = FakeAuthRepository(
            AuthState(status = AuthStatus.AUTHENTICATED, generation = 2L, session = session, isCleaningUp = true)
        )
        val semester = FakeSemesterRepository(
            SemesterSelectionState(session = session, selected = sampleSemesterOption())
        )
        var readCalled = false
        val reader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource { readCalled = true; sampleTimetable() },
            learningSource = FakeLearningSource { readCalled = true; sampleLearning() },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        assertEquals(WidgetCacheReadResult.Unauthenticated, reader.readCurrentScope())
        assertFalse(readCalled)
    }

    @Test
    fun missingOrUnselectableSemesterReturnsSemesterRequired() = runTest {
        val session = AuthSession(studentNumber = "20240001", generation = 1L)
        val auth = FakeAuthRepository(AuthState(AuthStatus.AUTHENTICATED, 1L, session))
        val semester = FakeSemesterRepository(
            SemesterSelectionState(session = session, selected = null)
        )
        val reader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource { null },
            learningSource = FakeLearningSource { null },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        assertEquals(WidgetCacheReadResult.SemesterRequired, reader.readCurrentScope())

        semester.mutableState.value = SemesterSelectionState(
            session = session,
            selected = SemesterOption(lmsTermId = 0, name = "잘못된 학기")
        )
        assertEquals(WidgetCacheReadResult.SemesterRequired, reader.readCurrentScope())
    }

    @Test
    fun mismatchedSemesterSessionReturnsScopeMismatchWithoutReadingCache() = runTest {
        val sessionA = AuthSession(studentNumber = "20240001", generation = 1L)
        val sessionB = AuthSession(studentNumber = "20240002", generation = 2L)
        val auth = FakeAuthRepository(AuthState(AuthStatus.AUTHENTICATED, 1L, sessionA))
        val semester = FakeSemesterRepository(
            SemesterSelectionState(session = sessionB, selected = sampleSemesterOption())
        )
        var readCalled = false
        val reader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource { readCalled = true; sampleTimetable() },
            learningSource = FakeLearningSource { readCalled = true; sampleLearning() },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        assertEquals(WidgetCacheReadResult.ScopeMismatch, reader.readCurrentScope())
        assertFalse(readCalled)
    }

    @Test
    fun semesterReadFailureReturnsReadFailure() = runTest {
        val session = AuthSession(studentNumber = "20240001", generation = 1L)
        val auth = FakeAuthRepository(AuthState(AuthStatus.AUTHENTICATED, 1L, session))
        val semester = FakeSemesterRepository(
            SemesterSelectionState(session = session, failure = SemesterFailure.READ)
        )
        val reader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource { null },
            learningSource = FakeLearningSource { null },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        assertEquals(
            WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.SEMESTER_READ_FAILED),
            reader.readCurrentScope()
        )
    }

    @Test
    fun storageAndIntegrityExceptionsAreDistinguishedAsReadFailures() = runTest {
        val session = AuthSession(studentNumber = "20240001", generation = 1L)
        val auth = FakeAuthRepository(AuthState(AuthStatus.AUTHENTICATED, 1L, session))
        val semester = FakeSemesterRepository(
            SemesterSelectionState(session = session, selected = sampleSemesterOption())
        )

        val ioFailReader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource { throw RuntimeException("disk error") },
            learningSource = FakeLearningSource { null },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        assertEquals(
            WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.STORAGE_READ_FAILED),
            ioFailReader.readCurrentScope()
        )

        val integrityFailReader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource { throw IllegalArgumentException("scope mismatch in db") },
            learningSource = FakeLearningSource { null },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        assertEquals(
            WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.DATA_INTEGRITY_FAILED),
            integrityFailReader.readCurrentScope()
        )
    }

    @Test
    fun distinguishesNotCachedFromSyncedEmptyAndSyncFailedNoCache() = runTest {
        val session = AuthSession(studentNumber = "20240001", generation = 1L)
        val auth = FakeAuthRepository(AuthState(AuthStatus.AUTHENTICATED, 1L, session))
        val semester = FakeSemesterRepository(
            SemesterSelectionState(session = session, selected = sampleSemesterOption())
        )

        val notCachedReader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource { null },
            learningSource = FakeLearningSource { null },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        val notCached = notCachedReader.readCurrentScope() as WidgetCacheReadResult.Empty
        assertFalse(notCached.isSyncedEmpty)

        val syncedAt = Instant.parse("2026-11-21T01:00:00Z")
        val syncedEmptyReader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource {
                CachedTimetable(
                    snapshot = TimetableSnapshot(Semester(2026, "2학기"), emptyList()),
                    succeededAt = syncedAt,
                    attemptedAt = syncedAt,
                    result = SyncAttemptResult.EMPTY
                )
            },
            learningSource = FakeLearningSource {
                LearningState(
                    query = LearningQuery.TODO,
                    status = LearningStatus.EMPTY,
                    entries = emptyList(),
                    succeededAt = syncedAt.toEpochMilli(),
                    attemptedAt = syncedAt.toEpochMilli()
                )
            },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        val syncedEmpty = syncedEmptyReader.readCurrentScope() as WidgetCacheReadResult.Empty
        assertTrue(syncedEmpty.isSyncedEmpty)
        assertEquals(syncedAt, syncedEmpty.lastSucceededAt)

        val failedNoCacheReader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource {
                CachedTimetable(
                    snapshot = null,
                    succeededAt = null,
                    attemptedAt = syncedAt,
                    result = SyncAttemptResult.FAILED,
                    failure = TimetableFailure.NETWORK
                )
            },
            learningSource = FakeLearningSource { null },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        assertEquals(
            WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.SYNC_FAILED_NO_CACHE),
            failedNoCacheReader.readCurrentScope()
        )
    }

    @Test
    fun returnsAvailableSnapshotForVerifiedScopeAndRedactsToString() = runTest {
        val session = AuthSession(studentNumber = "20249999", generation = 3L)
        val auth = FakeAuthRepository(AuthState(AuthStatus.AUTHENTICATED, 3L, session))
        val semester = FakeSemesterRepository(
            SemesterSelectionState(
                session = session,
                selected = sampleSemesterOption(),
                selectionGeneration = 5L
            )
        )
        var capturedTimetableScope: CacheScope? = null
        var capturedLearningScope: CacheScope? = null
        val reader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource { scope ->
                capturedTimetableScope = scope
                sampleTimetable()
            },
            learningSource = FakeLearningSource { scope ->
                capturedLearningScope = scope
                sampleLearning()
            },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        val result = reader.readCurrentScope() as WidgetCacheReadResult.Available
        val expectedOwner = CacheScope.ownerKey("20249999")

        assertEquals(expectedOwner, capturedTimetableScope?.owner)
        assertEquals(20262, capturedTimetableScope?.lmsTermId)
        assertEquals(2026, capturedTimetableScope?.academicYear)
        assertEquals("2학기", capturedTimetableScope?.term)
        assertEquals("timetable", capturedTimetableScope?.source)

        assertEquals(expectedOwner, capturedLearningScope?.owner)
        assertEquals(20262, capturedLearningScope?.lmsTermId)
        assertEquals("learning:TODO", capturedLearningScope?.source)

        assertEquals(WidgetTimetableCacheStatus.READY, result.snapshot.timetable.status)
        assertEquals(1, result.snapshot.timetable.sessionCount)
        assertEquals(WidgetLearningCacheStatus.READY, result.snapshot.learning.status)
        assertEquals(1, result.snapshot.learning.itemCount)
        assertFalse(result.snapshot.hasSyncWarning)

        val serialized = listOf(
            result.toString(),
            result.snapshot.toString(),
            result.snapshot.scope.toString(),
            result.snapshot.timetable.toString(),
            result.snapshot.learning.toString()
        ).joinToString(" ")
        assertFalse(serialized.contains("20249999"))
        assertFalse(serialized.contains("소프트웨어공학"))
        assertFalse(serialized.contains("정보과학관 21204"))
        assertFalse(serialized.contains("12주차 과제"))
    }

    @Test
    fun unboundTimetableSemesterStillReadsLearningCacheSafely() = runTest {
        val session = AuthSession(studentNumber = "20240001", generation = 1L)
        val auth = FakeAuthRepository(AuthState(AuthStatus.AUTHENTICATED, 1L, session))
        val semester = FakeSemesterRepository(
            SemesterSelectionState(
                session = session,
                selected = SemesterOption(lmsTermId = 20262, name = "2026-2", semester = null)
            )
        )
        var timetableReadCalled = false
        val reader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource { timetableReadCalled = true; sampleTimetable() },
            learningSource = FakeLearningSource { sampleLearning() },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        val result = reader.readCurrentScope() as WidgetCacheReadResult.Available

        assertFalse(timetableReadCalled)
        assertEquals(WidgetTimetableCacheStatus.SCOPE_UNBOUND, result.snapshot.timetable.status)
        assertEquals(WidgetLearningCacheStatus.READY, result.snapshot.learning.status)
        assertEquals(1, result.snapshot.learning.itemCount)
    }

    @Test
    fun concurrentLogoutDuringReadDiscardsCachedData() = runTest {
        val session = AuthSession(studentNumber = "20240001", generation = 1L)
        val auth = FakeAuthRepository(AuthState(AuthStatus.AUTHENTICATED, 1L, session))
        val semester = FakeSemesterRepository(
            SemesterSelectionState(session = session, selected = sampleSemesterOption())
        )
        val readStarted = CompletableDeferred<Unit>()
        val releaseRead = CompletableDeferred<Unit>()
        val reader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource {
                readStarted.complete(Unit)
                releaseRead.await()
                sampleTimetable()
            },
            learningSource = FakeLearningSource { sampleLearning() },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        val deferredResult = async { reader.readCurrentScope() }
        readStarted.await()
        auth.mutableState.value = AuthState(status = AuthStatus.SIGNED_OUT, generation = 2L, session = null)
        releaseRead.complete(Unit)
        advanceUntilIdle()

        assertEquals(WidgetCacheReadResult.Unauthenticated, deferredResult.await())
    }

    @Test
    fun concurrentSemesterSwitchDuringReadReturnsScopeMismatch() = runTest {
        val session = AuthSession(studentNumber = "20240001", generation = 1L)
        val auth = FakeAuthRepository(AuthState(AuthStatus.AUTHENTICATED, 1L, session))
        val semester = FakeSemesterRepository(
            SemesterSelectionState(
                session = session,
                selected = sampleSemesterOption(),
                selectionGeneration = 1L
            )
        )
        val readStarted = CompletableDeferred<Unit>()
        val releaseRead = CompletableDeferred<Unit>()
        val reader = RoomWidgetCacheReader(
            authRepository = auth,
            semesterRepository = semester,
            timetableSource = FakeTimetableSource {
                readStarted.complete(Unit)
                releaseRead.await()
                sampleTimetable()
            },
            learningSource = FakeLearningSource { sampleLearning() },
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        val deferredResult = async { reader.readCurrentScope() }
        readStarted.await()
        semester.mutableState.value = semester.mutableState.value.copy(selectionGeneration = 2L)
        releaseRead.complete(Unit)
        advanceUntilIdle()

        assertEquals(WidgetCacheReadResult.ScopeMismatch, deferredResult.await())
    }

    private fun sampleSemesterOption(): SemesterOption = SemesterOption(
        lmsTermId = 20262,
        name = "2026학년도 2학기",
        semester = Semester(academicYear = 2026, term = "2학기")
    )

    private fun sampleTimetable(): CachedTimetable {
        val subject = Subject(nameAndSection = "소프트웨어공학-01")
        val session = ClassSession(
            subject = subject,
            dayOfWeek = DayOfWeek.MONDAY,
            classroom = "정보과학관 21204",
            startTime = LocalTime.of(10, 30),
            endTime = LocalTime.of(11, 45)
        )
        val snapshot = TimetableSnapshot(
            semester = Semester(2026, "2학기", listOf(subject)),
            observations = listOf(
                TimetableObservation(
                    subject = subject,
                    name = subject.nameAndSection,
                    day = DayOfWeek.MONDAY,
                    period = "2",
                    periodTime = "10:30~11:45",
                    sourceTime = "월 10:30-11:45",
                    classroom = "정보과학관 21204",
                    session = session
                )
            )
        )
        val syncedAt = Instant.parse("2026-11-21T01:30:00Z")
        return CachedTimetable(
            snapshot = snapshot,
            succeededAt = syncedAt,
            attemptedAt = syncedAt,
            result = SyncAttemptResult.SUCCESS
        )
    }

    private fun sampleLearning(): LearningState {
        val subject = Subject(nameAndSection = "소프트웨어공학-01")
        val item = LearningItem(
            subject = subject,
            title = "12주차 과제",
            itemType = LearningItemType.ASSIGNMENT,
            dueAt = Instant.parse("2026-11-24T14:59:00Z")
        )
        val syncedAt = Instant.parse("2026-11-21T02:00:00Z").toEpochMilli()
        return LearningState(
            query = LearningQuery.TODO,
            status = LearningStatus.READY,
            entries = listOf(LearningEntry(courseId = 101, sourceKey = "assignment:501", item = item)),
            succeededAt = syncedAt,
            attemptedAt = syncedAt
        )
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
        override suspend fun refresh() = Unit
        override suspend fun select(option: SemesterOption) = Unit
        override suspend fun bindTimetableSemester(expected: SemesterSelectionState, semester: Semester) = Unit
        override suspend fun beginRequest(scope: String): SemesterRequestContext? = null
        override suspend fun commitIfCurrent(context: SemesterRequestContext, commit: suspend () -> Unit): Boolean = false
    }

    private class FakeTimetableSource(
        private val block: suspend (CacheScope) -> CachedTimetable?
    ) : ReadOnlyTimetableCacheSource {
        override suspend fun read(scope: CacheScope): CachedTimetable? = block(scope)
    }

    private class FakeLearningSource(
        private val block: suspend (CacheScope) -> LearningState?
    ) : ReadOnlyLearningCacheSource {
        override suspend fun read(scope: CacheScope): LearningState? = block(scope)
    }
}
