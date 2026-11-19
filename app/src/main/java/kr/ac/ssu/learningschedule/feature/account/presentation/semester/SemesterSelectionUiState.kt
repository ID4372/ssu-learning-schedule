package kr.ac.ssu.learningschedule.feature.account.presentation.semester

import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState

data class SemesterSelectionUiState(val selection: SemesterSelectionState = SemesterSelectionState()) {
    val message: String? get() = when (selection.failure) {
        SemesterFailure.NETWORK -> "네트워크 연결을 확인한 뒤 다시 시도해 주세요."
        SemesterFailure.EXPIRED -> "인증이 만료되었습니다. 다시 로그인해 주세요."
        SemesterFailure.SERVICE -> "학교 서버 응답을 확인할 수 없습니다. 다시 시도해 주세요."
        SemesterFailure.READ -> "저장된 학기를 읽지 못했습니다. 다시 시도해 주세요."
        SemesterFailure.SAVE -> "학기 저장에 실패했습니다. 기존 학기를 유지합니다. 적용을 다시 시도해 주세요."
        SemesterFailure.INVALID_SELECTION -> "선택 가능한 학기를 다시 확인해 주세요."
        null -> null
    }
}
