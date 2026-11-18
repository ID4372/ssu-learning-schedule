package kr.ac.ssu.learningschedule.core.domain.model

/**
 * 확정 도메인 모델 2/7 — 학생의 학기 단위(`Semester`).
 *
 * ### 확정 업무 속성 ([도메인 모델 개발 기준본] 2절)
 * - [academicYear]: 학년도 (예: 2026)
 * - [term]: 학기 (예: "1학기", "2학기" 등 원본 학기 구분명)
 *
 * ### UML 연관 관계 표현 ([도메인 모델 개발 기준본] 3절)
 * - [subjects]: `Semester "1" -- "0..*" Subject : 포함`
 *   수강 과목 하나는 한 학기에 속하며, 과목이 0개인 학기도 허용한다.
 *
 * ### 경계 및 동등성·동일성 정책
 * - 현재 앱에서 선택된 학기 여부(`isSelected` 등)는 DataStore 설정 상태이며 도메인 속성으로 추가하지 않는다.
 * - `Semester -> Subject` 단방향 참조만 유지하고 `Subject`가 `Semester`를 역참조하지 않으므로 순환 참조가 없다.
 */
data class Semester(
    val academicYear: Int,
    val term: String,
    val subjects: List<Subject> = emptyList()
) {
    init {
        require(academicYear > 0) {
            "학년도(academicYear)는 양수여야 합니다: $academicYear"
        }
        require(term.isNotBlank()) {
            "학기(term)는 비어 있을 수 없습니다."
        }
    }
}
