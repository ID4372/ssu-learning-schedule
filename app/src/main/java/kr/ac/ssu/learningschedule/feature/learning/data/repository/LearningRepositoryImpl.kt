package kr.ac.ssu.learningschedule.feature.learning.data.repository

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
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
import kr.ac.ssu.learningschedule.feature.learning.data.cache.*
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.learning.data.mapper.LearningMapper
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteDataSource
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteResult
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*

/** Network mapping runs off main; persistence shares the existing logout/semester write barrier. */
class LearningRepositoryImpl(
    private val auth: AuthRepository,
    private val semesters: SemesterRepository,
    private val source: LearningRemoteDataSource,
    scope: CoroutineScope,
    private val timeoutMillis: Long = 300_000,
    private val cache: LearningCache? = null,
    private val now: () -> Long = System::currentTimeMillis,
    private val mappingDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onCacheCommitted: () -> Unit = {}
) : LearningRepository {
    private val mutableState = MutableStateFlow(LearningState())
    private val admission = Mutex()
    private val selectedQuery = MutableStateFlow(LearningQuery.TODO)
    override val state = mutableState.asStateFlow()

    init {
        scope.launch {
            combine(auth.state, semesters.state, selectedQuery) { authentication, selection, query ->
                val session = authentication.session
                if (session == null || session != selection.session || selection.isSaving ||
                    selection.selected?.lmsTermId == null) null else
                    SemesterRequestContext(session, selection.selected.lmsTermId,
                        selection.selectionGeneration, "learning-cache", 0) to query
            }.distinctUntilChanged().collectLatest { selected ->
                val visible = mutableState.value.context
                if (visible != null && !isSelected(visible)) mutableState.value = LearningState()
                if (selected == null || cache == null) return@collectLatest
                val (context, query) = selected
                try {
                    cache.observe(cacheScope(context, query)).collect {
                        if (!isSelected(context)) return@collect
                        val current = mutableState.value
                        if (current.status == LearningStatus.LOADING) return@collect
                        val observation = semesters.beginRequest("learning-cache") ?: return@collect
                        semesters.commitIfCurrent(observation) {
                            val stored = cache.read(cacheScope(context, query)) ?: return@commitIfCurrent
                            val latest = mutableState.value
                            if (!isSelected(context) || selectedQuery.value != query ||
                                latest.status == LearningStatus.LOADING) return@commitIfCurrent
                            // Do not replay our own transaction over ephemeral, unidentifiable entries.
                            if (latest.context?.let(::isSelected) == true && latest.query == query &&
                                latest.attemptedAt != null &&
                                latest.attemptedAt >= (stored.attemptedAt ?: Long.MIN_VALUE)) return@commitIfCurrent
                            mutableState.value = contextualize(stored, context)
                        }
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) {
                    if (isSelected(context) && selectedQuery.value == query) {
                        val previous = mutableState.value.takeIf { it.context?.let(::isSelected) == true && it.query == query }
                            ?: LearningState()
                        mutableState.value = LearningState(context, query, LearningStatus.FAILED,
                            previous.entries, LearningFailure.STORAGE, succeededAt = previous.succeededAt,
                            attemptedAt = previous.attemptedAt, courseSucceededAt = previous.courseSucceededAt, courseCatalog = previous.courseCatalog)
                    }
                }
            }
        }
    }

    private fun cacheScope(context: SemesterRequestContext, query: LearningQuery) =
        LearningIdentity.scope(CacheScope.ownerKey(context.session.studentNumber), requireNotNull(context.termId), query)

    private fun contextualize(value: LearningState, context: SemesterRequestContext,
        ephemeral: List<LearningEntry> = emptyList()) = LearningState(context, value.query, value.status,
        value.entries + ephemeral, value.failure, value.permissionFailedCourses, value.rejectedItems,
        value.duplicateItems, succeededAt = value.succeededAt, attemptedAt = value.attemptedAt,
        courseSucceededAt = value.courseSucceededAt, isFromCache = true, courseCatalog = value.courseCatalog)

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
                selectedQuery.value = query
                previous = mutableState.value.takeIf { it.context?.let(::isSelected) == true && it.query == query }
                    ?: LearningState()
                if (cache != null) {
                    try { previous = cache.read(cacheScope(request, query))?.let { contextualize(it, request) } ?: previous }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) {
                        if (isSelected(request)) mutableState.value = LearningState(request, query,
                            LearningStatus.FAILED, previous.entries, LearningFailure.STORAGE,
                            succeededAt = previous.succeededAt, attemptedAt = previous.attemptedAt,
                            courseSucceededAt = previous.courseSucceededAt, courseCatalog = previous.courseCatalog)
                        return@commitIfCurrent
                    }
                }
                if (!isSelected(request)) return@commitIfCurrent
                mutableState.value = LearningState(request, query, LearningStatus.LOADING, previous.entries,
                    succeededAt = previous.succeededAt, attemptedAt = previous.attemptedAt,
                    courseSucceededAt = previous.courseSucceededAt, courseCatalog = previous.courseCatalog)
            }) return@withLock null
            request
        } ?: return
        if (mutableState.value.status != LearningStatus.LOADING || mutableState.value.context != context) return
        val attemptedAt = now()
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
        val prepared = try {
            withContext(mappingDispatcher) { prepare(context, query, result, previous) }
        } catch (cancelled: CancellationException) {
            semesters.commitIfCurrent(context) { mutableState.value = previous }
            throw cancelled
        }
        val next = prepared.state
        var cacheCommitted = false
        val committedCurrent = semesters.commitIfCurrent(context) {
            if (!isSelected(context)) return@commitIfCurrent
            if (next.failure == LearningFailure.EXPIRED) {
                mutableState.value = LearningState()
                auth.expire(context.session.generation)
            } else {
                try {
                    if (cache == null) {
                        mutableState.value = next
                    } else {
                        val fresh = LearningState(context, query, next.status, prepared.entries, next.failure, courseCatalog = next.courseCatalog)
                        cache.save(cacheScope(context, query), fresh, prepared.completeCourses, prepared.courseIds, attemptedAt, now())
                        val saved = requireNotNull(cache.read(cacheScope(context, query)))
                        if (isSelected(context)) {
                            val restored = contextualize(saved, context,
                                next.entries.filter { it.sourceKey == null })
                            mutableState.value = LearningState(context, query, restored.status, restored.entries,
                                restored.failure, next.permissionFailedCourses, next.rejectedItems,
                                next.duplicateItems, succeededAt = restored.succeededAt,
                                attemptedAt = restored.attemptedAt, courseSucceededAt = restored.courseSucceededAt, courseCatalog = restored.courseCatalog)
                            cacheCommitted = query == LearningQuery.TODO
                        }
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) {
                    if (isSelected(context)) mutableState.value = LearningState(context, query,
                        LearningStatus.FAILED, previous.entries, LearningFailure.STORAGE,
                        succeededAt = previous.succeededAt, attemptedAt = attemptedAt,
                        courseSucceededAt = previous.courseSucceededAt, courseCatalog = previous.courseCatalog)
                }
            }
        }
        if (committedCurrent && cacheCommitted) {
            onCacheCommitted()
        }
    }

    /** CPU work never holds the account/semester write barrier or the main thread. */
    private class Prepared(val state: LearningState, val entries: List<LearningEntry> = emptyList(),
        val completeCourses: Set<Int> = emptySet(), val courseIds: Set<Int> = emptySet())

    private fun prepare(context: SemesterRequestContext, query: LearningQuery,
        result: LearningRemoteResult, previous: LearningState): Prepared {
        val failure = result.failure ?: if (result.courses.any { it.termId != context.termId }) {
            LearningFailure.SCOPE_MISMATCH
        } else null
        return if (failure != null) {
            Prepared(LearningState(context, query, LearningStatus.FAILED,
                previous.entries, failure, courseCatalog = previous.courseCatalog))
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
            val completeCourses = result.courses.groupBy { it.id }.filter { (id, rows) ->
                id > 0 && rows.none { it.permissionFailed } && LearningMapper.map(rows).rejectedItems == 0
            }.keys
            Prepared(LearningState(context, query, status, mapped.entries + retained,
                permissionFailedCourses = mapped.permissionFailedCourses,
                rejectedItems = mapped.rejectedItems, duplicateItems = mapped.duplicateItems,
                courseCatalog = result.courses.filter { it.id > 0 && it.name.isNotBlank() }
                    .groupBy { it.id }.values.filter { rows -> rows.map { it.name to it.professor }.distinct().size == 1 }
                    .map { rows -> rows.first().let { LearningCourseSummary(it.id, it.name, it.professor) } }),
                mapped.entries, completeCourses, result.courses.filter { it.id > 0 }.map { it.id }.toSet())
        }
    }
}
