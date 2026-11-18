package kr.ac.ssu.learningschedule.core.domain.model

/**
 * 확정 도메인 모델 1/7 — 학생(`Student`).
 *
 * ### 확정 업무 속성 ([도메인 모델 개발 기준본] 2절)
 * - [studentNumber]: 학번
 * - [emailAddress]: 이메일 주소
 *
 * ### UML 연관 관계 표현 ([도메인 모델 개발 기준본] 3절)
 * - [semesters]: `Student "1" -- "1..*" Semester : 보유`
 *   대상 학생은 학기를 하나 이상 보유해야 한다.
 *
 * ### 경계 및 동등성·동일성 정책
 * - 비밀번호, 인증 토큰/쿠키, 관심 공지 분야 선호는 이 클래스의 속성이 아니며 추가하지 않는다.
 * - `data class`로 정의하고 생성 시 보유 학기 목록이 비지 않았는지 검증한다. 목록의 방어적 복사는 수행하지 않으므로, 호출자는 외부에서 변경되는 컬렉션을 공유하지 않아야 한다.
 * - 연관 방향은 `Student -> Semester -> Subject` 단방향 계층으로 구성하여 순환 참조(`equals`/`hashCode`/`toString` 무한 재귀)가 발생하지 않는다.
 */
data class Student(
    val studentNumber: String,
    val emailAddress: String,
    val semesters: List<Semester>
) {
    init {
        require(studentNumber.isNotBlank()) {
            "학생 학번(studentNumber)은 비어 있을 수 없습니다."
        }
        require(emailAddress.isNotBlank()) {
            "학생 이메일 주소(emailAddress)는 비어 있을 수 없습니다."
        }
        require(semesters.isNotEmpty()) {
            "Student — Semester 다중성(1..*)에 따라 학생은 최소 1개 이상의 학기를 보유해야 합니다."
        }
    }
}
