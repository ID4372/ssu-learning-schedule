package kr.ac.ssu.learningschedule.feature.timetable.data.repository

import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository
import kr.ac.ssu.learningschedule.feature.timetable.data.mapper.TimetableMapper
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.TimetableRemoteDataSource
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.TimetableRemoteResult
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*

class TimetableRepositoryImpl(
    private val auth: AuthRepository,
    private val semesters: SemesterRepository,
    private val source: TimetableRemoteDataSource,
    scope: CoroutineScope
) : TimetableRepository {
    private val mutableState = MutableStateFlow(TimetableState())
    override val state = mutableState.asStateFlow()

    init {
        scope.launch {
            combine(auth.state, semesters.state) { authentication, selection -> authentication to selection }
                .collect { (authentication, selection) ->
                    val context = mutableState.value.context
                    if (authentication.session == null || selection.session != authentication.session ||
                        context?.session != selection.session || context.termId != selection.selected?.lmsTermId ||
                        context.selectionGeneration != selection.selectionGeneration) {
                        mutableState.value = TimetableState()
                    }
                }
        }
    }

    override suspend fun refresh() {
        val context = semesters.beginRequest("timetable") ?: return
        val selected = semesters.state.value.selected?.semester
        var previous = TimetableState()
        val accepted = semesters.commitIfCurrent(context) {
            previous = mutableState.value.takeIf {
                it.context?.session == context.session && it.context.termId == context.termId &&
                    it.context.selectionGeneration == context.selectionGeneration
            } ?: TimetableState()
            mutableState.value = previous.copy(context = context,
                status = if (selected == null) TimetableStatus.NEEDS_SCOPE else TimetableStatus.LOADING, failure = null)
        }
        if (!accepted || selected == null) return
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
        semesters.commitIfCurrent(context) {
            var failure = result.failure
            val raw = result.timetable
            if (failure == null && raw == null) failure = TimetableFailure.SERVICE
            if (failure == null && raw != null && !TimetableMapper.matches(raw, selected)) {
                failure = TimetableFailure.SCOPE_MISMATCH
            }
            if (failure == TimetableFailure.EXPIRED) {
                mutableState.value = TimetableState()
                auth.expire(context.session.generation)
            } else if (failure != null) {
                mutableState.value = previous.copy(context = context, status = TimetableStatus.FAILED, failure = failure)
            } else {
                val snapshot = TimetableMapper.map(requireNotNull(raw), selected)
                mutableState.value = TimetableState(context,
                    if (snapshot.observations.isEmpty()) TimetableStatus.EMPTY else TimetableStatus.READY,
                    snapshot, succeededAt = Instant.now())
            }
        }
    }
}
