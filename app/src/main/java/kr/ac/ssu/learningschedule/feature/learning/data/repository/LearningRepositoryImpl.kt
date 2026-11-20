package kr.ac.ssu.learningschedule.feature.learning.data.repository

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository
import kr.ac.ssu.learningschedule.feature.learning.data.mapper.LearningMapper
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteDataSource
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteResult
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*

/** Session-local results only. Room subject relationships belong to M2.2. */
class LearningRepositoryImpl(
    private val auth: AuthRepository,
    private val semesters: SemesterRepository,
    private val source: LearningRemoteDataSource,
    scope: CoroutineScope,
    private val timeoutMillis: Long = 300_000
) : LearningRepository {
    private val mutableState = MutableStateFlow(LearningState())
    private val admission = Mutex()
    override val state = mutableState.asStateFlow()

    init {
        scope.launch {
            combine(auth.state, semesters.state) { authentication, selection ->
                Triple(authentication.session, selection.session,
                    selection.selected?.lmsTermId to selection.selectionGeneration)
            }.distinctUntilChanged().collect {
                val context = mutableState.value.context
                if (context != null && !isSelected(context)) mutableState.value = LearningState()
            }
        }
    }

    private fun isSelected(context: SemesterRequestContext): Boolean {
        val selected = semesters.state.value
        return auth.state.value.session == context.session && selected.session == context.session &&
            selected.selected?.lmsTermId == context.termId &&
            selected.selectionGeneration == context.selectionGeneration && !selected.isSaving
    }

    override suspend fun refresh(query: LearningQuery) {
        var previous = LearningState()
        val context = admission.withLock {
            val current = mutableState.value
            if (current.status == LearningStatus.LOADING && current.query == query &&
                current.context?.let(::isSelected) == true) return@withLock null
            val request = semesters.beginRequest("learning") ?: return@withLock null
            if (request.termId == null || request.termId <= 0) return@withLock null
            if (!semesters.commitIfCurrent(request) {
                previous = mutableState.value.takeIf { it.context?.let(::isSelected) == true } ?: LearningState()
                mutableState.value = LearningState(request, query, LearningStatus.LOADING, previous.entries)
            }) return@withLock null
            request
        } ?: return
        val waiting = AtomicBoolean(true)
        val result = try {
            withTimeout(timeoutMillis) {
                suspendCancellableCoroutine { continuation ->
                    val once = AtomicBoolean()
                    fun complete(value: LearningRemoteResult) {
                        if (once.compareAndSet(false, true) && continuation.isActive) continuation.resume(value)
                    }
                    try { source.fetch(requireNotNull(context.termId), query, {
                        waiting.get() && isSelected(context) && mutableState.value.context == context
                    }, ::complete) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { complete(LearningRemoteResult(failure = LearningFailure.SERVICE)) }
                }
            }
        } catch (_: TimeoutCancellationException) {
            LearningRemoteResult(failure = LearningFailure.TIMEOUT)
        } catch (cancelled: CancellationException) {
            semesters.commitIfCurrent(context) { mutableState.value = previous }
            throw cancelled
        } finally {
            // A timed-out/cancelled request queued behind another library call must not start later.
            waiting.set(false)
        }
        val next = try {
            withContext(Dispatchers.Default) { prepare(context, query, result, previous) }
        } catch (cancelled: CancellationException) {
            semesters.commitIfCurrent(context) { mutableState.value = previous }
            throw cancelled
        }
        semesters.commitIfCurrent(context) {
            if (!isSelected(context)) return@commitIfCurrent
            if (next.failure == LearningFailure.EXPIRED) {
                mutableState.value = LearningState()
                auth.expire(context.session.generation)
            } else mutableState.value = next
        }
    }

    /** CPU work never holds the account/semester write barrier or the main thread. */
    private fun prepare(context: SemesterRequestContext, query: LearningQuery,
        result: LearningRemoteResult, previous: LearningState): LearningState {
        val failure = result.failure ?: if (result.courses.any { it.termId != context.termId }) {
            LearningFailure.SCOPE_MISMATCH
        } else null
        return if (failure != null) {
            LearningState(context, query, LearningStatus.FAILED,
                previous.entries, failure)
        } else {
            val mapped = LearningMapper.map(result.courses)
            val status = when {
                mapped.permissionFailedCourses > 0 || mapped.rejectedItems > 0 -> LearningStatus.PARTIAL
                mapped.entries.isEmpty() -> LearningStatus.EMPTY
                else -> LearningStatus.READY
            }
            val failedCourses = result.courses.filter { it.permissionFailed }.map { it.id }.toSet()
            val fetchedKeys = mapped.entries.map { it.courseId to it.sourceKey }.toSet()
            val fetchedCourses = mapped.entries.map { it.courseId }.toSet()
            val retained = previous.entries.filter {
                it.courseId in failedCourses && if (it.sourceKey != null) {
                    (it.courseId to it.sourceKey) !in fetchedKeys
                } else it.courseId !in fetchedCourses
            }
            LearningState(context, query, status, mapped.entries + retained,
                permissionFailedCourses = mapped.permissionFailedCourses,
                rejectedItems = mapped.rejectedItems, duplicateItems = mapped.duplicateItems)
        }
    }
}
