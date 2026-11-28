package kr.ac.ssu.learningschedule.feature.learning.presentation.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.FilterAndSortLearningItemsUseCase

data class LearningFilters(
    val session: AuthSession? = null,
    val termId: Int? = null,
    val generation: Long = 0,
    val courseId: Int? = null,
    val type: LearningItemType? = null
)

data class LearningCourseOption(val id: Int, val name: String)

data class LearningListUiState(
    val selection: SemesterSelectionState = SemesterSelectionState(),
    val snapshot: LearningState = LearningState(),
    val courses: List<LearningCourseOption> = emptyList(),
    val courseId: Int? = null,
    val type: LearningItemType? = null,
    val entries: List<LearningEntry> = emptyList(),
    val now: Instant = Instant.EPOCH,
    val canQuery: Boolean = false,
    val expired: Boolean = false,
    val pendingQuery: LearningQuery? = null
)

/** Revalidate on rendering as well as repository admission: old scope emissions never become rows. */
internal fun learningListState(
    result: LearningState,
    selection: SemesterSelectionState,
    authentication: AuthState,
    filters: LearningFilters,
    now: Instant,
    pendingQuery: LearningQuery? = null
): LearningListUiState {
    val session = authentication.session
    val canQuery = session != null && session == selection.session &&
        selection.selected?.isSelectable == true && !selection.isSaving
    val context = result.context
    val visible = if (canQuery && context?.session == session &&
        context.termId == selection.selected.lmsTermId &&
        context.selectionGeneration == selection.selectionGeneration && result.failure != LearningFailure.EXPIRED) {
        result
    } else LearningState()
    val courses = (visible.courseCatalog.map { LearningCourseOption(it.id, it.name) } +
        visible.entries.map { LearningCourseOption(it.courseId, it.item.subject.nameAndSection) })
        .filter { it.id > 0 }.distinctBy { it.id }
        .sortedWith(compareBy(LearningCourseOption::name, LearningCourseOption::id))
    val sameSelection = canQuery && filters.session == session &&
        filters.termId == selection.selected.lmsTermId && filters.generation == selection.selectionGeneration
    val courseId = filters.courseId.takeIf { sameSelection && courses.any { course -> course.id == it } }
    val type = filters.type.takeIf { sameSelection }
    // Only authoritative source identities are collapsed. Equal titles are not item identities.
    val seen = mutableSetOf<Pair<Int, String>>()
    val unique = visible.entries.filter { entry ->
        val key = entry.sourceKey
        key == null || seen.add(entry.courseId to key)
    }
    val expired = authentication.failure == AuthFailure.EXPIRED || result.failure == LearningFailure.EXPIRED
    return LearningListUiState(selection, visible, courses, courseId, type,
        FilterAndSortLearningItemsUseCase()(unique, now, courseId, type), now, canQuery,
        expired, pendingQuery.takeIf { canQuery && !expired })
}

private data class QueryScope(
    val session: AuthSession,
    val termId: Int,
    val generation: Long
)

private data class ActiveRequest(
    val scope: QueryScope,
    val query: LearningQuery
)

private data class PendingRequest(
    val scope: QueryScope,
    val query: LearningQuery
)

class LearningListViewModel(
    private val repository: LearningRepository,
    private val semesters: SemesterRepository,
    private val auth: AuthRepository
) : ViewModel() {
    private val filters = MutableStateFlow(LearningFilters())
    private val time = MutableStateFlow(Instant.now())
    private val pending = MutableStateFlow<PendingRequest?>(null)
    private var refreshJob: Job? = null
    private var activeRequest: ActiveRequest? = null
    val uiState = combine(
        combine(repository.state, semesters.state, auth.state, ::Triple),
        filters,
        time,
        pending
    ) { (result, selection, authentication), currentFilters, now, queued ->
        val scope = currentScope(selection, authentication, result)
        val visiblePending = queued?.takeIf { scope != null && it.scope == scope }?.query
        learningListState(result, selection, authentication, currentFilters, now, visiblePending)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LearningListUiState())

    init {
        viewModelScope.launch {
            combine(repository.state, semesters.state, auth.state) { result, selection, authentication ->
                learningListState(result, selection, authentication, filters.value, time.value)
            }.collect { current ->
                // Persist the normalized choice so a disappeared course cannot silently reselect later.
                filters.value = LearningFilters(current.selection.session,
                    current.selection.selected?.lmsTermId, current.selection.selectionGeneration,
                    current.courseId, current.type)
            }
        }
        viewModelScope.launch {
            combine(semesters.state, auth.state) { selection, authentication ->
                currentScope(selection, authentication, LearningState())
            }.distinctUntilChanged().collect { selected ->
                pending.value = null
                refreshJob?.cancel()
                refreshJob = null
                activeRequest = null
                if (selected != null) refresh(LearningQuery.TODO)
            }
        }
    }

    fun selectCourse(id: Int?) {
        val current = currentState()
        if (id != null && current.courses.none { it.id == id }) return
        filters.value = currentFilters(current).copy(courseId = id)
    }

    fun selectType(type: LearningItemType?) {
        filters.value = currentFilters(currentState()).copy(type = type)
    }

    private fun currentFilters(current: LearningListUiState) = LearningFilters(
        current.selection.session, current.selection.selected?.lmsTermId,
        current.selection.selectionGeneration, current.courseId, current.type)

    private fun currentScope(
        selection: SemesterSelectionState = semesters.state.value,
        authentication: AuthState = auth.state.value,
        result: LearningState = repository.state.value
    ): QueryScope? {
        val session = authentication.session ?: return null
        if (authentication.failure == AuthFailure.EXPIRED) return null
        if (result.failure == LearningFailure.EXPIRED &&
            (result.context == null || result.context.session == session)) return null
        if (session != selection.session) return null
        val selected = selection.selected ?: return null
        val termId = selected.lmsTermId ?: return null
        if (!selected.isSelectable || selection.isSaving) return null
        return QueryScope(session, termId, selection.selectionGeneration)
    }

    /** Synchronous guard also covers the frame before combine has consumed a semester change. */
    fun currentState(): LearningListUiState {
        val result = repository.state.value
        val selection = semesters.state.value
        val authentication = auth.state.value
        val scope = currentScope(selection, authentication, result)
        val visiblePending = pending.value?.takeIf { scope != null && it.scope == scope }?.query
        return learningListState(result, selection, authentication, filters.value, time.value, visiblePending)
    }

    fun updateTime(now: Instant) { time.value = now }

    /**
     * Preserve a distinct valid query while another request for the same scope is in flight,
     * running only the latest intent sequentially after the current call finishes so the shared
     * LMS session boundary is never bypassed or called concurrently.
     */
    fun refresh(query: LearningQuery = repository.state.value.query) {
        val scope = currentScope() ?: return
        val active = activeRequest
        if (refreshJob?.isActive == true) {
            if (active != null && active.scope == scope) {
                pending.value = if (query == active.query) null else PendingRequest(scope, query)
                return
            }
            pending.value = null
            refreshJob?.cancel()
            refreshJob = null
            activeRequest = null
        }
        pending.value = null
        startRefresh(scope, query)
    }

    private fun startRefresh(initialScope: QueryScope, initialQuery: LearningQuery) {
        activeRequest = ActiveRequest(initialScope, initialQuery)
        refreshJob = viewModelScope.launch {
            val myJob = coroutineContext[Job]
            var nextScope = initialScope
            var nextQuery = initialQuery
            try {
                while (true) {
                    activeRequest = ActiveRequest(nextScope, nextQuery)
                    repository.refresh(nextQuery)
                    if (refreshJob !== myJob) break
                    val queued = pending.value
                    pending.value = null
                    val liveScope = currentScope()
                    if (queued == null || liveScope == null || queued.scope != liveScope ||
                        queued.scope != nextScope) {
                        break
                    }
                    nextScope = liveScope
                    nextQuery = queued.query
                }
            } finally {
                if (refreshJob === myJob) {
                    activeRequest = null
                    refreshJob = null
                    if (pending.value?.scope == nextScope) {
                        pending.value = null
                    }
                }
            }
        }
    }
}
