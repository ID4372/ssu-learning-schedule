package kr.ac.ssu.learningschedule.feature.widget.data

import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.core.sync.SyncAttemptResult
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthState
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthStatus
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository
import kr.ac.ssu.learningschedule.feature.learning.data.cache.LearningIdentity
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.CachedTimetable
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheFailureReason
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetScopeValidation
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetCacheReader

/**
 * 기존 단일 `AppDatabase`의 시간표·학습 Room 캐시를 읽기 전용으로 조회하는 구현체.
 *
 * 조회 전후에 현재 프로세스의 인증 세션과 선택 학기 세대를 모두 검증한다.
 * - Room 캐시 존재 여부나 저장된 학기 값만으로 로그인 상태를 추정하지 않는다.
 * - IO 디스패처에서 비동기로 읽어 UI 메인 스레드를 차단하지 않는다.
 * - 읽기 도중 로그아웃이나 학기 전환이 일어나면 결과를 폐기한다.
 */
class RoomWidgetCacheReader(
    private val authRepository: AuthRepository,
    private val semesterRepository: SemesterRepository,
    private val timetableSource: ReadOnlyTimetableCacheSource,
    private val learningSource: ReadOnlyLearningCacheSource,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : WidgetCacheReader {

    override suspend fun readCurrentScope(): WidgetCacheReadResult {
        val preCheck = verifyScopeBeforeRead()
        if (preCheck !is PreCheckOutcome.Verified) {
            return preCheck.failureResult
        }

        val verifiedScope = preCheck.scope
        val expectedSession = preCheck.session
        val expectedSelection = preCheck.selectedOption

        val rawRead = try {
            withContext(ioDispatcher) {
                readCachesOffMain(verifiedScope)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IllegalArgumentException) {
            return WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.DATA_INTEGRITY_FAILED)
        } catch (_: IllegalStateException) {
            return WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.DATA_INTEGRITY_FAILED)
        } catch (_: Exception) {
            return WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.STORAGE_READ_FAILED)
        }

        // 읽기 도중 로그아웃·계정 전환·학기 변경이 발생했으면 조회 결과를 즉시 폐기한다.
        val postCheckFailure = verifyScopeAfterRead(
            expectedSession = expectedSession,
            expectedSelection = expectedSelection,
            expectedGeneration = verifiedScope.selectionGeneration
        )
        if (postCheckFailure != null) {
            return postCheckFailure
        }

        return classifyReadResult(
            scope = verifiedScope,
            timetable = rawRead.timetable,
            learning = rawRead.learning
        )
    }

    override fun isScopeStillValid(scope: WidgetVerifiedScope): WidgetScopeValidation {
        val currentSession = extractVerifiedSession(authRepository.state.value)
            ?: return WidgetScopeValidation.UNAUTHENTICATED

        if (CacheScope.ownerKey(currentSession.studentNumber) != scope.ownerKey) {
            return WidgetScopeValidation.UNAUTHENTICATED
        }
        if (scope.authGeneration != 0L && currentSession.generation != scope.authGeneration) {
            return WidgetScopeValidation.UNAUTHENTICATED
        }

        val currentSemester = semesterRepository.state.value
        if (currentSemester.failure == SemesterFailure.READ ||
            currentSemester.isRestoring ||
            currentSemester.isSaving ||
            currentSemester.session != currentSession
        ) {
            return WidgetScopeValidation.SCOPE_CHANGED
        }

        val selected = currentSemester.selected ?: return WidgetScopeValidation.SCOPE_CHANGED
        if (!selected.isSelectable ||
            selected.lmsTermId != scope.lmsTermId ||
            currentSemester.selectionGeneration != scope.selectionGeneration ||
            selected.semester?.academicYear != scope.academicYear ||
            selected.semester?.term != scope.term
        ) {
            return WidgetScopeValidation.SCOPE_CHANGED
        }
        return WidgetScopeValidation.VALID
    }

    private fun verifyScopeBeforeRead(): PreCheckOutcome {
        val authState = authRepository.state.value
        val session = extractVerifiedSession(authState)
            ?: return PreCheckOutcome.Rejected(WidgetCacheReadResult.Unauthenticated)

        val semesterState = semesterRepository.state.value
        if (semesterState.failure == SemesterFailure.READ) {
            return PreCheckOutcome.Rejected(
                WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.SEMESTER_READ_FAILED)
            )
        }
        if (semesterState.isRestoring || semesterState.isSaving) {
            return PreCheckOutcome.Rejected(WidgetCacheReadResult.ScopeMismatch)
        }
        if (semesterState.session != session) {
            return PreCheckOutcome.Rejected(WidgetCacheReadResult.ScopeMismatch)
        }

        val selected = semesterState.selected
        val lmsTermId = selected?.lmsTermId
        if (selected == null || !selected.isSelectable || lmsTermId == null) {
            return PreCheckOutcome.Rejected(WidgetCacheReadResult.SemesterRequired)
        }

        val verifiedScope = WidgetVerifiedScope(
            ownerKey = CacheScope.ownerKey(session.studentNumber),
            lmsTermId = lmsTermId,
            academicYear = selected.semester?.academicYear,
            term = selected.semester?.term,
            selectionGeneration = semesterState.selectionGeneration,
            authGeneration = session.generation
        )
        return PreCheckOutcome.Verified(
            scope = verifiedScope,
            session = session,
            selectedOption = selected
        )
    }

    private fun verifyScopeAfterRead(
        expectedSession: AuthSession,
        expectedSelection: SemesterOption,
        expectedGeneration: Long
    ): WidgetCacheReadResult? {
        val currentSession = extractVerifiedSession(authRepository.state.value)
        if (currentSession == null || currentSession != expectedSession) {
            return WidgetCacheReadResult.Unauthenticated
        }

        val currentSemester = semesterRepository.state.value
        if (currentSemester.failure == SemesterFailure.READ) {
            return WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.SEMESTER_READ_FAILED)
        }
        if (currentSemester.isRestoring || currentSemester.isSaving) {
            return WidgetCacheReadResult.ScopeMismatch
        }
        if (currentSemester.session != expectedSession) {
            return WidgetCacheReadResult.ScopeMismatch
        }
        if (currentSemester.selectionGeneration != expectedGeneration) {
            return WidgetCacheReadResult.ScopeMismatch
        }
        if (currentSemester.selected != expectedSelection) {
            return WidgetCacheReadResult.ScopeMismatch
        }
        return null
    }

    private fun extractVerifiedSession(authState: AuthState): AuthSession? {
        if (authState.status != AuthStatus.AUTHENTICATED) {
            return null
        }
        if (authState.isCleaningUp) {
            return null
        }
        val session = authState.session ?: return null
        if (session.studentNumber.isBlank()) {
            return null
        }
        return session
    }

    private suspend fun readCachesOffMain(scope: WidgetVerifiedScope): RawCachePair {
        val timetableData = readTimetableCache(scope)
        val learningData = readLearningCache(scope)
        return RawCachePair(timetable = timetableData, learning = learningData)
    }

    private suspend fun readTimetableCache(scope: WidgetVerifiedScope): WidgetTimetableCacheData {
        val academicYear = scope.academicYear
        val term = scope.term
        if (academicYear == null || term.isNullOrBlank()) {
            return WidgetTimetableCacheData(status = WidgetTimetableCacheStatus.SCOPE_UNBOUND)
        }

        val timetableScope = CacheScope(
            owner = scope.ownerKey,
            lmsTermId = scope.lmsTermId,
            academicYear = academicYear,
            term = term,
            source = TIMETABLE_SOURCE
        )
        val cached = timetableSource.read(timetableScope)
            ?: return WidgetTimetableCacheData(status = WidgetTimetableCacheStatus.NOT_CACHED)

        return mapTimetableCacheData(cached)
    }

    private suspend fun readLearningCache(scope: WidgetVerifiedScope): WidgetLearningCacheData {
        val learningScope = LearningIdentity.scope(
            owner = scope.ownerKey,
            termId = scope.lmsTermId,
            query = LearningQuery.TODO
        )
        val cached = learningSource.read(learningScope)
            ?: return WidgetLearningCacheData(status = WidgetLearningCacheStatus.NOT_CACHED)

        return mapLearningCacheData(cached)
    }

    private fun mapTimetableCacheData(cached: CachedTimetable): WidgetTimetableCacheData {
        val status = when (cached.result) {
            SyncAttemptResult.SUCCESS -> WidgetTimetableCacheStatus.READY
            SyncAttemptResult.EMPTY -> WidgetTimetableCacheStatus.EMPTY
            SyncAttemptResult.FAILED -> WidgetTimetableCacheStatus.FAILED
            SyncAttemptResult.PARTIAL -> WidgetTimetableCacheStatus.READY
        }
        return WidgetTimetableCacheData(
            status = status,
            snapshot = cached.snapshot,
            succeededAt = cached.succeededAt,
            attemptedAt = cached.attemptedAt
        )
    }

    private fun mapLearningCacheData(cached: LearningState): WidgetLearningCacheData {
        val status = when (cached.status) {
            LearningStatus.READY -> WidgetLearningCacheStatus.READY
            LearningStatus.EMPTY -> WidgetLearningCacheStatus.EMPTY
            LearningStatus.PARTIAL -> WidgetLearningCacheStatus.PARTIAL
            LearningStatus.FAILED -> WidgetLearningCacheStatus.FAILED
            LearningStatus.NOT_LOADED,
            LearningStatus.LOADING -> WidgetLearningCacheStatus.NOT_CACHED
        }
        return WidgetLearningCacheData(
            status = status,
            state = cached,
            succeededAt = cached.succeededAt?.let { epochMillis -> Instant.ofEpochMilli(epochMillis) },
            attemptedAt = cached.attemptedAt?.let { epochMillis -> Instant.ofEpochMilli(epochMillis) }
        )
    }

    private fun classifyReadResult(
        scope: WidgetVerifiedScope,
        timetable: WidgetTimetableCacheData,
        learning: WidgetLearningCacheData
    ): WidgetCacheReadResult {
        val snapshot = WidgetCacheSnapshot(
            scope = scope,
            timetable = timetable,
            learning = learning
        )

        if (timetable.hasCachedData || learning.hasCachedData) {
            return WidgetCacheReadResult.Available(snapshot)
        }

        val hasAnySyncFailure = timetable.status == WidgetTimetableCacheStatus.FAILED ||
            learning.status == WidgetLearningCacheStatus.FAILED
        if (hasAnySyncFailure) {
            return WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.SYNC_FAILED_NO_CACHE)
        }

        val isSyncedEmpty = timetable.status == WidgetTimetableCacheStatus.EMPTY ||
            learning.status == WidgetLearningCacheStatus.EMPTY
        return WidgetCacheReadResult.Empty(
            scope = scope,
            isSyncedEmpty = isSyncedEmpty,
            lastSucceededAt = snapshot.latestSucceededAt
        )
    }

    private data class RawCachePair(
        val timetable: WidgetTimetableCacheData,
        val learning: WidgetLearningCacheData
    )

    private sealed interface PreCheckOutcome {
        val failureResult: WidgetCacheReadResult
            get() = WidgetCacheReadResult.Unauthenticated

        data class Verified(
            val scope: WidgetVerifiedScope,
            val session: AuthSession,
            val selectedOption: SemesterOption
        ) : PreCheckOutcome

        data class Rejected(
            override val failureResult: WidgetCacheReadResult
        ) : PreCheckOutcome
    }

    private companion object {
        const val TIMETABLE_SOURCE = "timetable"
    }
}
