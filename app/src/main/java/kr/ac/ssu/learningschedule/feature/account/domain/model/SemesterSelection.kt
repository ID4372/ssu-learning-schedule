package kr.ac.ssu.learningschedule.feature.account.domain.model

import kr.ac.ssu.learningschedule.core.domain.model.Semester

/** LMS reference/app setting, not an eighth business model. No guessed academic year. */
data class SemesterOption(
    val lmsTermId: Int?,
    val name: String?,
    val startsAt: String? = null,
    val endsAt: String? = null,
    val semester: Semester? = null
) {
    val isSelectable: Boolean get() = lmsTermId != null && lmsTermId > 0
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: "학기 이름 정보 없음"
    override fun toString(): String = "SemesterOption(redacted)"
}

enum class SemesterFailure { NETWORK, EXPIRED, SERVICE, READ, SAVE, INVALID_SELECTION }
enum class SemesterListStatus { NOT_LOADED, LOADING, READY, EMPTY, FAILED }

data class SemesterSelectionState(
    val session: AuthSession? = null,
    val selected: SemesterOption? = null,
    val options: List<SemesterOption> = emptyList(),
    val listStatus: SemesterListStatus = SemesterListStatus.NOT_LOADED,
    val failure: SemesterFailure? = null,
    val isRestoring: Boolean = false,
    val isSaving: Boolean = false,
    val selectionGeneration: Long = 0
)

/** Include every generation even when the LMS ID returns to A in A → B → A. */
data class SemesterRequestContext(
    val session: AuthSession,
    val termId: Int?,
    val selectionGeneration: Long,
    val scope: String,
    val sequence: Long
)
