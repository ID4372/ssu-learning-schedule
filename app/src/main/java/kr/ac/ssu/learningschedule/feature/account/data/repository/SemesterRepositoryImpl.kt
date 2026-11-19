package kr.ac.ssu.learningschedule.feature.account.data.repository

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kr.ac.ssu.learningschedule.core.datastore.SelectedSemesterStore
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterListResult
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterListStatus
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository

/** Process-owned: view recreation cannot cancel a committed setting or reverse write order. */
class SemesterRepositoryImpl(
    private val auth: AuthRepository,
    private val source: SemesterDataSource,
    private val store: SelectedSemesterStore,
    scope: CoroutineScope
) : SemesterRepository {
    private val writes = Mutex()
    private val mutableState = MutableStateFlow(SemesterSelectionState())
    override val state = mutableState.asStateFlow()
    private val requests = mutableMapOf<String, Long>()
    private var sequence = 0L

    init {
        scope.launch {
            auth.state.collectLatest { authentication ->
                val session = authentication.session
                writes.withLock {
                    if (session == null) {
                        mutableState.value = SemesterSelectionState()
                        requests.clear()
                    } else if (mutableState.value.session != session && auth.state.value.session == session) {
                        restore(session)
                    }
                }
                if (session != null && auth.state.value.session == session) refresh()
            }
        }
    }

    private suspend fun restore(session: AuthSession) {
        requests.clear()
        mutableState.value = SemesterSelectionState(session = session, isRestoring = true)
        val restored = try {
            store.read(session.studentNumber)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (auth.state.value.session == session) {
                mutableState.value = SemesterSelectionState(session = session, failure = SemesterFailure.READ)
            }
            return
        }
        if (auth.state.value.session == session) {
            mutableState.value = SemesterSelectionState(session = session, selected = restored)
        }
    }

    override suspend fun refresh() {
        val context = writes.withLock {
            val session = auth.state.value.session ?: return
            if (mutableState.value.session != session) restore(session)
            if (mutableState.value.failure == SemesterFailure.READ) {
                restore(session)
                if (mutableState.value.failure == SemesterFailure.READ) return
            }
            if (auth.state.value.session != session) return
            val request = newRequest(TERMS_SCOPE) ?: return
            mutableState.value = mutableState.value.copy(listStatus = SemesterListStatus.LOADING, failure = null)
            request
        }
        val result = awaitTerms()
        writes.withLock {
            if (!isCurrent(context)) return
            if (result.failure == SemesterFailure.EXPIRED) {
                auth.expire(context.session.generation)
                mutableState.value = SemesterSelectionState()
                return
            }
            val options = removeAmbiguousIds(result.options)
            mutableState.value = mutableState.value.copy(
                options = if (result.failure == null) options else emptyList(),
                listStatus = when {
                    result.failure != null -> SemesterListStatus.FAILED
                    options.isEmpty() -> SemesterListStatus.EMPTY
                    else -> SemesterListStatus.READY
                },
                failure = result.failure
            )
        }
    }

    private suspend fun awaitTerms(): SemesterListResult = suspendCancellableCoroutine { continuation ->
        // LMS has no cancellation handle. Resume is cancellable; the atomic gate rejects duplicates.
        val completed = AtomicBoolean(false)
        fun complete(result: SemesterListResult) {
            if (completed.compareAndSet(false, true)) continuation.resume(result)
        }
        try {
            source.getTerms(::complete)
        } catch (_: Exception) {
            complete(SemesterListResult(failure = SemesterFailure.SERVICE))
        }
    }

    override suspend fun select(option: SemesterOption) {
        // Once writing begins, cancellation must not split disk commit from memory publication.
        // Logout invalidates auth synchronously and then joins this same write barrier.
        val requestedSession = auth.state.value.session ?: return
        withContext(NonCancellable) {
            writes.withLock {
                val current = mutableState.value
                if (auth.state.value.session != requestedSession || current.session != requestedSession) return@withLock
                if (!option.isSelectable || option !in current.options || current.failure == SemesterFailure.READ) {
                    mutableState.value = current.copy(failure = SemesterFailure.INVALID_SELECTION)
                    return@withLock
                }
                mutableState.value = current.copy(isSaving = true, failure = null)
                try {
                    store.write(requestedSession.studentNumber, option)
                } catch (_: Exception) {
                    mutableState.value = if (auth.state.value.session == requestedSession) {
                        current.copy(failure = SemesterFailure.SAVE)
                    } else SemesterSelectionState()
                    return@withLock
                }
                if (auth.state.value.session != requestedSession) {
                    // Auth cleanup will retry if this erase fails; it blocks the next login.
                    mutableState.value = SemesterSelectionState()
                    return@withLock
                }
                requests.clear()
                mutableState.value = current.copy(
                    selected = option, selectionGeneration = current.selectionGeneration + 1,
                    isSaving = false, failure = null,
                    listStatus = if (current.options.isEmpty()) SemesterListStatus.EMPTY else SemesterListStatus.READY
                )
            }
        }
    }

    /** Explicit user-confirmed LMS term to u-SAINT scope. No name/date inference. */
    override suspend fun bindTimetableSemester(
        expected: SemesterSelectionState,
        semester: Semester
    ) = withContext(NonCancellable) {
        writes.withLock {
            val current = mutableState.value
            if (current.session == null || auth.state.value.session != current.session ||
                expected.session != current.session || expected.selectionGeneration != current.selectionGeneration ||
                expected.selected != current.selected || current.isSaving) return@withLock
            val selected = current.selected ?: return@withLock
            if (semester.academicYear !in 1000..9999 ||
                semester.term !in listOf("1학기", "여름학기", "2학기", "겨울학기")) return@withLock
            val updated = selected.copy(semester = semester.copy(subjects = emptyList()))
            mutableState.value = current.copy(isSaving = true, failure = null)
            try { store.write(current.session.studentNumber, updated) }
            catch (_: Exception) {
                mutableState.value = if (auth.state.value.session == current.session) {
                    current.copy(failure = SemesterFailure.SAVE)
                } else SemesterSelectionState()
                return@withLock
            }
            if (auth.state.value.session != current.session) {
                mutableState.value = SemesterSelectionState()
                return@withLock
            }
            requests.clear()
            mutableState.value = current.copy(selected = updated,
                selectionGeneration = current.selectionGeneration + 1, failure = null)
        }
    }

    /** Called by the existing authentication cleanup barrier, before new logins are allowed. */
    suspend fun clearForLogout(clearCache: suspend () -> Unit = {}) = withContext(NonCancellable) {
        writes.withLock {
            mutableState.value = SemesterSelectionState()
            requests.clear()
            clearCache()
            store.clear()
        }
    }

    override suspend fun beginRequest(scope: String): SemesterRequestContext? = writes.withLock { newRequest(scope) }

    private fun newRequest(scope: String): SemesterRequestContext? {
        val current = mutableState.value
        val session = auth.state.value.session ?: return null
        if (current.session != session) return null
        if (scope != TERMS_SCOPE && current.selected == null) return null
        sequence += 1
        requests[scope] = sequence
        return SemesterRequestContext(session, current.selected?.lmsTermId, current.selectionGeneration, scope, sequence)
    }

    private fun isCurrent(context: SemesterRequestContext): Boolean {
        val current = mutableState.value
        return auth.state.value.session == context.session && current.session == context.session &&
            current.selected?.lmsTermId == context.termId &&
            current.selectionGeneration == context.selectionGeneration && requests[context.scope] == context.sequence
    }

    override suspend fun commitIfCurrent(context: SemesterRequestContext, commit: suspend () -> Unit): Boolean =
        withContext(NonCancellable) {
            writes.withLock {
                if (!isCurrent(context)) return@withLock false
                commit()
                // Logout can invalidate auth during a suspending commit. Its deletion waits here.
                isCurrent(context)
            }
        }

    private fun removeAmbiguousIds(options: List<SemesterOption>): List<SemesterOption> {
        val counts = options.filter { it.isSelectable }.groupingBy { it.lmsTermId }.eachCount()
        return options.map { option ->
            if (option.isSelectable && counts[option.lmsTermId] != 1) option.copy(lmsTermId = null) else option
        }
    }

    private companion object { const val TERMS_SCOPE = "semester-list" }
}
