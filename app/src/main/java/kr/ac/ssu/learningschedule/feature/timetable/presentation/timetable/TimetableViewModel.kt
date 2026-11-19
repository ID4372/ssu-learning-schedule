package kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*

data class TimetableUiState(
    val selection: SemesterSelectionState = SemesterSelectionState(),
    val rows: List<String> = emptyList(),
    val message: String = "시간표 미조회",
    val scope: String? = null,
    val lastSuccess: String? = null,
    val loading: Boolean = false
)
class TimetableViewModel(
    private val repository: TimetableRepository,
    private val semesters: SemesterRepository,
    auth: AuthRepository
) : ViewModel() {
    val uiState = combine(repository.state, semesters.state, auth.state) { result, selection, authentication ->
        // Rendering revalidates independently of callback acceptance and the memory observer.
        if (authentication.session == null || selection.session != authentication.session) TimetableUiState()
        else {
            val valid = result.context?.let {
                it.session == authentication.session && it.termId == selection.selected?.lmsTermId &&
                    it.selectionGeneration == selection.selectionGeneration
            } == true
            val current = if (valid) result else TimetableState()
            val rows = current.snapshot?.observations.orEmpty().map {
                val day = it.day?.let { day -> listOf("월", "화", "수", "목", "금", "토", "일")[day.value - 1] } ?: "요일 정보 없음"
                val time = it.session?.let { session -> "${session.startTime}–${session.endTime}" }
                    ?: "시각 정보 불완전 (원본: ${it.sourceTime?.takeIf(String::isNotBlank) ?: "정보 없음"})"
                "${it.name ?: "과목명 정보 없음"} · $day · ${it.period?.takeIf(String::isNotBlank) ?: "교시 정보 없음"} · $time · ${it.classroom ?: "강의실 정보 없음"}"
            }
            val message = when {
                selection.failure == SemesterFailure.SAVE -> "조회 학기 연결 저장에 실패했습니다. 다시 시도해 주세요."
                current.failure == TimetableFailure.STORAGE -> "시간표 캐시를 읽거나 저장하지 못했습니다. 다시 시도해 주세요."
                current.failure == TimetableFailure.NETWORK -> "네트워크 연결을 확인한 뒤 다시 시도해 주세요."
                current.failure == TimetableFailure.SCOPE_MISMATCH -> "응답 학기가 요청과 다르거나 확인되지 않습니다. 시간표를 적용하지 않았습니다."
                current.failure != null -> "시간표 서비스 조회에 실패했습니다. 다시 시도해 주세요."
                current.status == TimetableStatus.LOADING -> "시간표 조회 중"
                current.status == TimetableStatus.EMPTY -> "선택한 학기의 시간표 조회 결과가 0건입니다."
                current.status == TimetableStatus.READY -> "시간표 조회 완료"
                selection.selected?.semester == null -> "선택한 LMS 학기에 대응하는 u-SAINT 학년도·학기를 확인해 저장해 주세요."
                else -> "시간표 미조회"
            }
            TimetableUiState(selection, rows, message,
                selection.selected?.semester?.let { "${it.academicYear}학년도 ${it.term}" },
                current.succeededAt?.toString(), current.status == TimetableStatus.LOADING)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TimetableUiState())

    init {
        viewModelScope.launch {
            semesters.state.map { Triple(it.session, it.selected, it.selectionGeneration) }.distinctUntilChanged()
                .collect { if (it.second != null) refresh() }
        }
    }
    fun refresh() { viewModelScope.launch { repository.refresh() } }
    fun bind(expected: SemesterSelectionState, year: String, term: String) {
        val number = year.toIntOrNull() ?: return
        if (!year.matches(Regex("[0-9]{4}")) || number !in 1000..9999 ||
            term !in listOf("1학기", "여름학기", "2학기", "겨울학기")) return
        viewModelScope.launch { semesters.bindTimetableSemester(expected, Semester(number, term)) }
    }
}
