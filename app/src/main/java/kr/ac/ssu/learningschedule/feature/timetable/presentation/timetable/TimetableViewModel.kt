package kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.UUID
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
    val loading: Boolean = false,
    val entries: List<TimetableEntry> = emptyList(),
    val detailToken: String? = null,
    val detail: TimetableEntry? = null,
    val hasSnapshot: Boolean = false,
    val diagnosticReport: String? = null
)
class TimetableViewModel(
    private val repository: TimetableRepository,
    private val semesters: SemesterRepository,
    private val auth: AuthRepository
) : ViewModel() {
    private data class Selection(val token: String, val key: TimetableClassKey)
    private val selectedClass = MutableStateFlow<Selection?>(null)
    val uiState = combine(repository.state, semesters.state, auth.state, selectedClass) { result, selection, authentication, selected ->
        // Rendering revalidates independently of callback acceptance and the memory observer.
        if (authentication.session == null || selection.session != authentication.session) TimetableUiState()
        else {
            val current = visibleTimetable(result, selection, authentication.session)
            val entries = timetableEntries(current)
            val rows = entries.map { it.description }
            val message = when {
                selection.failure == SemesterFailure.SAVE -> "조회 학기 연결 저장에 실패했습니다. 다시 시도해 주세요."
                current.failure == TimetableFailure.STORAGE -> "시간표 캐시를 읽거나 저장하지 못했습니다. 다시 시도해 주세요."
                current.failure == TimetableFailure.PARSE_MISSING_HEADER -> "시간표 해석 오류: 요일 정보가 없습니다."
                current.failure == TimetableFailure.PARSE_UNSUPPORTED_HEADER -> "시간표 해석 오류: 요일 표기를 확인할 수 없습니다."
                current.failure == TimetableFailure.PARSE_DUPLICATE_HEADER -> "시간표 해석 오류: 요일 정보가 중복되어 있습니다."
                current.failure == TimetableFailure.PARSE_HEADER_COLUMN_MISMATCH -> "시간표 해석 오류: 시간·요일 열 위치가 맞지 않습니다."
                current.failure == TimetableFailure.PARSE -> "학교 시간표 형식을 해석하지 못했습니다. 다시 시도해 주세요."
                current.failure == TimetableFailure.SESSION -> "학교 시간표 조회 화면을 준비하지 못했습니다. 잠시 후 다시 시도해 주세요."
                current.failure == TimetableFailure.TIMEOUT -> "학교 시간표 응답이 지연되고 있습니다. 잠시 후 다시 시도해 주세요."
                current.failure == TimetableFailure.NETWORK -> "네트워크 연결을 확인한 뒤 다시 시도해 주세요."
                current.failure == TimetableFailure.SCOPE_MISMATCH -> "응답 학기가 요청과 다르거나 확인되지 않습니다. 시간표를 적용하지 않았습니다."
                current.failure != null -> "시간표 서비스 조회에 실패했습니다. 다시 시도해 주세요."
                current.status == TimetableStatus.LOADING -> "시간표 조회 중"
                current.status == TimetableStatus.EMPTY -> "선택한 학기의 시간표 조회 결과가 0건입니다."
                current.status == TimetableStatus.READY -> "시간표 조회 완료"
                selection.selected?.semester == null -> "선택한 LMS 학기에 대응하는 u-SAINT 학년도·학기를 확인해 저장해 주세요."
                else -> "시간표 미조회"
            }
            val diagnostic = current.diagnosticCode?.takeIf { kr.ac.ssu.learningschedule.BuildConfig.DEBUG &&
                current.failure?.name?.startsWith("PARSE") == true }
                ?.let { safeTimetableDiagnostic(it) }
            TimetableUiState(selection, rows, message + (diagnostic?.let { "\n진단 코드: ${it.substringBefore('~')}" } ?: ""),
                selection.selected?.semester?.let { "${it.academicYear}학년도 ${it.term}" },
                current.succeededAt?.toString(), current.status == TimetableStatus.LOADING,
                entries, selected?.token, selected?.let {
                    resolveTimetableEntry(it.key, result, selection, authentication.session)
                }, current.snapshot != null, diagnosticReport = diagnostic)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TimetableUiState())

    init {
        viewModelScope.launch {
            semesters.state.map { Triple(it.session, it.selected, it.selectionGeneration) }.distinctUntilChanged()
                .collect { if (it.second != null) refresh() }
        }
    }
    /** Only the opaque token enters Navigation. Process recreation safely requires reselection. */
    fun selectClass(key: TimetableClassKey): String? {
        if (resolveTimetableEntry(key, repository.state.value, semesters.state.value, auth.state.value.session) == null) return null
        val token = UUID.randomUUID().toString()
        selectedClass.value = Selection(token, key)
        return token
    }

    /** Recheck source state when an external-link click arrives before the next UI emission. */
    fun isCurrentDetail(token: String?): Boolean {
        val selected = selectedClass.value ?: return false
        return token != null && selected.token == token &&
            resolveTimetableEntry(selected.key, repository.state.value, semesters.state.value,
                auth.state.value.session) != null
    }

    fun refresh() { viewModelScope.launch { repository.refresh() } }
    fun bind(expected: SemesterSelectionState, year: String, term: String) {
        val number = year.toIntOrNull() ?: return
        if (!year.matches(Regex("[0-9]{4}")) || number !in 1000..9999 ||
            term !in listOf("1학기", "여름학기", "2학기", "겨울학기")) return
        viewModelScope.launch { semesters.bindTimetableSemester(expected, Semester(number, term)) }
    }
}
