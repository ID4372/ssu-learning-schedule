package kr.ac.ssu.learningschedule.feature.timetable.data.repository

import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.catch
import kr.ac.ssu.learningschedule.core.sync.*
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.*
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository
import kr.ac.ssu.learningschedule.feature.timetable.data.mapper.TimetableMapper
import kr.ac.ssu.learningschedule.feature.timetable.data.matching.*
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.CourseCatalogSource
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.UnavailableCourseCatalogSource
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.TimetableRemoteDataSource
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.TimetableRemoteResult
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*

class TimetableRepositoryImpl(
    private val auth: AuthRepository,
    private val semesters: SemesterRepository,
    private val source: TimetableRemoteDataSource,
    scope: CoroutineScope,
    private val courses: CourseCatalogSource = UnavailableCourseCatalogSource,
    private val cache: TimetableCache,
    private val onCacheCommitted: () -> Unit = {}
) : TimetableRepository {
    private val mutableState = MutableStateFlow(TimetableState())
    override val state = mutableState.asStateFlow()

    private data class CacheSelection(
        val session: AuthSession?,
        val selectionSession: AuthSession?,
        val selected: SemesterOption?,
        val generation: Long
    )

    private fun cacheScope(context: SemesterRequestContext, semester: Semester) = CacheScope(
        CacheScope.ownerKey(context.session.studentNumber), requireNotNull(context.termId),
        semester.academicYear, semester.term, context.scope)

    private fun isSelected(context: SemesterRequestContext, semester: Semester?): Boolean {
        val selection = semesters.state.value
        return auth.state.value.session == context.session && selection.session == context.session &&
            selection.selected?.lmsTermId == context.termId &&
            selection.selectionGeneration == context.selectionGeneration &&
            selection.selected?.semester == semester
    }

    private fun cachedState(context: SemesterRequestContext, cached: CachedTimetable?): TimetableState =
        TimetableState(context = context, snapshot = cached?.snapshot, succeededAt = cached?.succeededAt,
            attemptedAt = cached?.attemptedAt, attemptResult = cached?.result, failure = cached?.failure,
            status = when {
                cached == null -> TimetableStatus.NOT_LOADED
                cached.result == SyncAttemptResult.FAILED -> TimetableStatus.FAILED
                cached.result == SyncAttemptResult.EMPTY -> TimetableStatus.EMPTY
                else -> TimetableStatus.READY
            })

    init {
        scope.launch {
            combine(auth.state, semesters.state) { authentication, selection ->
                CacheSelection(authentication.session, selection.session, selection.selected, selection.selectionGeneration)
            }.distinctUntilChanged().collectLatest { (session, selectionSession, selected, generation) ->
                val visible = mutableState.value.context
                if (visible == null || visible.session != session || visible.termId != selected?.lmsTermId ||
                    visible.selectionGeneration != generation) mutableState.value = TimetableState()
                if (session == null || session != selectionSession || selected?.semester == null) return@collectLatest
                val context = SemesterRequestContext(session, selected.lmsTermId, generation, "timetable", 0)
                val semester = selected.semester
                cache.observe(cacheScope(context, semester)).catch { error ->
                    if (error is CancellationException) throw error
                    if (isSelected(context, semester)) mutableState.value = mutableState.value.copy(
                        context = context, status = TimetableStatus.FAILED, failure = TimetableFailure.STORAGE)
                }.collect {
                    if (!isSelected(context, semester)) return@collect
                    val observation = semesters.beginRequest("timetable-cache") ?: return@collect
                    semesters.commitIfCurrent(observation) {
                        if (!isSelected(context, semester)) return@commitIfCurrent
                        // Read again under the write barrier: a queued old emission cannot overwrite
                        // a newer transaction's direct publication or run alongside logout deletion.
                        try {
                            val cached = cache.read(cacheScope(context, semester))
                            if (!isSelected(context, semester)) return@commitIfCurrent
                            val current = mutableState.value
                            val restored = cachedState(current.context?.takeIf { isSelected(it, semester) } ?: context, cached)
                            mutableState.value = when {
                                current.failure == TimetableFailure.STORAGE -> current
                                current.status == TimetableStatus.LOADING -> restored.copy(status = TimetableStatus.LOADING, failure = null)
                                else -> restored.copy(diagnosticCode = current.diagnosticCode.takeIf {
                                    current.attemptedAt == restored.attemptedAt && current.failure == restored.failure
                                })
                            }
                        } catch (_: Exception) {
                            if (isSelected(context, semester)) mutableState.value = mutableState.value.copy(
                                context = context, status = TimetableStatus.FAILED, failure = TimetableFailure.STORAGE)
                        }
                    }
                }
            }
        }
    }

    override suspend fun refresh() {
        val context = semesters.beginRequest("timetable") ?: return
        val selected = semesters.state.value.selected?.semester
        var previous = TimetableState()
        val accepted = semesters.commitIfCurrent(context) {
            if (semesters.state.value.selected?.semester != selected) return@commitIfCurrent
            previous = mutableState.value.takeIf {
                it.context?.session == context.session && it.context.termId == context.termId &&
                    it.context.selectionGeneration == context.selectionGeneration
            } ?: TimetableState()
            if (selected != null && previous.snapshot == null) {
                try { previous = cachedState(context, cache.read(cacheScope(context, selected))) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) {
                    previous = TimetableState(context, TimetableStatus.FAILED, failure = TimetableFailure.STORAGE)
                }
            }
            if (!isSelected(context, selected)) return@commitIfCurrent
            mutableState.value = previous.copy(context = context,
                status = if (selected == null) TimetableStatus.NEEDS_SCOPE else TimetableStatus.LOADING, failure = null,
                diagnosticCode = null)
        }
        if (!accepted || selected == null) return
        val attemptedAt = Instant.now()
        val result = suspendCancellableCoroutine { continuation ->
            val once = AtomicBoolean()
            fun complete(value: TimetableRemoteResult) {
                if (once.compareAndSet(false, true)) continuation.resume(value)
            }
            try { source.fetch(selected, {
                val selection = semesters.state.value
                auth.state.value.session == context.session && selection.session == context.session &&
                    selection.selected?.lmsTermId == context.termId &&
                    selection.selectionGeneration == context.selectionGeneration
            }, ::complete) }
            catch (_: Exception) { complete(TimetableRemoteResult(failure = TimetableFailure.SERVICE)) }
        }
        // Both inputs belong to this exact request. Loading metadata never holds the selection
        // write lock; final acceptance reuses M1.2's generation and sequence barrier.
        if (!semesters.commitIfCurrent(context) {}) return
        val rawTimetable = result.timetable
        val catalog = if (result.failure == null && rawTimetable != null &&
            TimetableMapper.matches(rawTimetable, selected)) {
            try { courses.load(context) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { CourseCatalog(context, availability = CourseCatalogAvailability.FAILED) }
        } else null
        var cacheCommitted = false
        val committedCurrent = semesters.commitIfCurrent(context) {
            if (!isSelected(context, selected)) return@commitIfCurrent
            var failure = result.failure
            val raw = result.timetable
            if (failure == null && raw == null) failure = TimetableFailure.SERVICE
            if (failure == null && raw != null && !TimetableMapper.matches(raw, selected)) {
                failure = TimetableFailure.SCOPE_MISMATCH
            }
            if (catalog?.context == context && catalog.availability == CourseCatalogAvailability.EXPIRED) {
                failure = TimetableFailure.EXPIRED
            }
            if (failure == TimetableFailure.EXPIRED) {
                mutableState.value = TimetableState()
                auth.expire(context.session.generation)
            } else if (failure != null) {
                try {
                    cache.failure(cacheScope(context, selected), attemptedAt, failure)
                    if (isSelected(context, selected)) {
                        mutableState.value = previous.copy(context = context,
                            status = TimetableStatus.FAILED, failure = failure, attemptedAt = attemptedAt,
                            attemptResult = SyncAttemptResult.FAILED,
                            diagnosticCode = result.diagnosticCode)
                        cacheCommitted = true
                    }
                } catch (_: Exception) {
                    if (isSelected(context, selected)) mutableState.value = previous.copy(context = context,
                        status = TimetableStatus.FAILED, failure = TimetableFailure.STORAGE)
                }
            } else {
                val timetable = requireNotNull(raw)
                val snapshot = CourseMatchingMapper.apply(TimetableMapper.map(timetable, selected),
                    timetable.cells.map { TimetableCourseIdentity(it.name, it.professor) },
                    context, requireNotNull(catalog))
                try {
                    cache.replace(cacheScope(context, selected), snapshot, attemptedAt, Instant.now())
                    val saved = cache.read(cacheScope(context, selected))
                    if (isSelected(context, selected)) {
                        mutableState.value = cachedState(context, saved)
                        cacheCommitted = true
                    }
                } catch (_: Exception) {
                    // A failed/rolled-back transaction cannot publish network success.
                    if (isSelected(context, selected)) mutableState.value = previous.copy(context = context,
                        status = TimetableStatus.FAILED, failure = TimetableFailure.STORAGE)
                }
            }
        }
        if (committedCurrent && cacheCommitted) {
            onCacheCommitted()
        }
    }
}
