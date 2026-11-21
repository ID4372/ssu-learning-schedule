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
    val expired: Boolean = false
)

/** Revalidate on rendering as well as repository admission: old scope emissions never become rows. */
internal fun learningListState(
    result: LearningState,
    selection: SemesterSelectionState,
    authentication: AuthState,
    filters: LearningFilters,
    now: Instant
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
    val courses = visible.entries.distinctBy { it.courseId }
        .map { LearningCourseOption(it.courseId, it.item.subject.nameAndSection) }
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
    return LearningListUiState(selection, visible, courses, courseId, type,
        FilterAndSortLearningItemsUseCase()(unique, now, courseId, type), now, canQuery,
        authentication.failure == AuthFailure.EXPIRED || result.failure == LearningFailure.EXPIRED)
}

class LearningListViewModel(
    private val repository: LearningRepository,
    private val semesters: SemesterRepository,
    private val auth: AuthRepository
) : ViewModel() {
    private val filters = MutableStateFlow(LearningFilters())
    private val time = MutableStateFlow(Instant.now())
    private var refreshJob: Job? = null
    val uiState = combine(repository.state, semesters.state, auth.state, filters, time,
        ::learningListState).stateIn(viewModelScope, SharingStarted.Eagerly, LearningListUiState())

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
                if (selection.session != null && selection.session == authentication.session &&
                    selection.selected?.isSelectable == true && !selection.isSaving) {
                    Triple(selection.session, selection.selected.lmsTermId, selection.selectionGeneration)
                } else null
            }.distinctUntilChanged().collect { selected ->
                refreshJob?.cancel()
                refreshJob = null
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

    /** Synchronous guard also covers the frame before combine has consumed a semester change. */
    fun currentState(): LearningListUiState = learningListState(repository.state.value,
        semesters.state.value, auth.state.value, filters.value, time.value)

    fun updateTime(now: Instant) { time.value = now }

    fun refresh(query: LearningQuery = repository.state.value.query) {
        if (!currentState().canQuery || refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch { repository.refresh(query) }
    }
}
