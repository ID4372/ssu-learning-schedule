package kr.ac.ssu.learningschedule.core.domain.model

/**
 * 확정 도메인 모델 3/7 — 학생 개인의 해당 학기 수강 과목(`Subject`).
 *
 * ### 확정 업무 속성 ([도메인 모델 개발 기준본] 2절)
 * - [nameAndSection]: 과목명/분반
 * - [lmsCourseUrl]: LMS 강좌 주소 `[0..1]` (선택적, 없을 경우 `null`)
 *
 * ### UML 연관 관계 및 동일성 정책 ([도메인 모델 개발 기준본] 3절)
 * - `Semester "1" -- "0..*" Subject : 포함` ([Semester.subjects]에서 표현)
 * - `Subject "1" -- "0..*" ClassSession : 수업 일정` ([ClassSession.subject]에서 소속 과목 참조)
 * - `Subject "1" -- "0..*" LearningItem : 학습 항목 제공` ([LearningItem.subject]에서 소속 과목 참조)
 * - 확정되지 않은 임의의 기술 식별자(`id` 등)를 도메인 속성에 추가하지 않는다.
 * - 대신, 과목명/분반 문자열과 LMS 강좌 주소가 우연히 동일한 별개 과목 인스턴스가 같은 과목으로 오판되지 않도록
 *   일반 `class`(참조 동일성 `equals`/`hashCode` 기본 정책)로 정의한다.
 *   이를 통해 `ClassSession`과 `LearningItem`의 동일 과목 불변식(`classSession.subject === subject`)을
 *   임의 ID 추가 없이 안전하게 보장하며, `ClassSession`/`LearningItem`으로의 역방향 컬렉션 참조를 두지 않아 순환 참조가 없다.
 */
class Subject(
    val nameAndSection: String,
    val lmsCourseUrl: String? = null
) {
    init {
        require(nameAndSection.isNotBlank()) {
            "과목명/분반(nameAndSection)은 비어 있을 수 없습니다."
        }
        if (lmsCourseUrl != null) {
            require(lmsCourseUrl.isNotBlank()) {
                "LMS 강좌 주소(lmsCourseUrl)가 제공된 경우 공백 문자열일 수 없습니다."
            }
        }
    }

    override fun toString(): String {
        return "Subject(nameAndSection=$nameAndSection, lmsCourseUrl=$lmsCourseUrl)"
    }
}
