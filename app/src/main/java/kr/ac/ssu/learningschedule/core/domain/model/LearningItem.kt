package kr.ac.ssu.learningschedule.core.domain.model

import java.time.Instant

/**
 * [LearningItem]의 확정 속성인 `항목 유형(과제·영상)`을 표현하는 값 타입.
 *
 * [도메인 모델 개발 기준본] 2절 및 5절에 따라 학습 항목 종류는 과제와 동영상 강의 2종으로만 확정하며,
 * 별도의 강의 자료 유형은 포함하지 않는다.
 */
enum class LearningItemType {
    ASSIGNMENT,
    VIDEO_LECTURE
}

/**
 * 확정 도메인 모델 5/7 — 과제 또는 동영상 강의 학습 항목(`LearningItem`).
 *
 * ### 확정 업무 속성 ([도메인 모델 개발 기준본] 2절)
 * - [title]: 항목명
 * - [itemType]: 항목 유형(과제·영상)
 * - [dueAt]: 마감 일시 `[0..1]` (선택적, 없을 경우 `null`)
 * - [lmsItemUrl]: LMS 항목 주소 `[0..1]` (선택적, 없을 경우 `null`)
 *
 * ### UML 연관 관계 표현 및 불변 조건 ([도메인 모델 개발 기준본] 3절)
 * - [subject]: `Subject "1" -- "0..*" LearningItem : 학습 항목 제공`
 *   모든 학습 항목은 특정 수업 시간대 연결 여부와 무관하게 **항상 정확히 하나의 [Subject]에 속한다**.
 * - [classSession]: `ClassSession "0..1" -- "0..*" LearningItem : 선택적 연관`
 *   출처에서 관련 반복 수업 일정이 실제로 확인된 경우에만 최대 하나의 [ClassSession]과 연결한다.
 *   주차 번호·마감일·제목 등을 근거 없이 추정해 연결하지 않는다.
 * - **동일 과목 불변 조건:** 연결된 [classSession]이 존재할 경우, 해당 [ClassSession]의 소속 과목([ClassSession.subject])과
 *   이 학습 항목의 소속 과목([subject])은 **반드시 동일한 과목 인스턴스(`===`)** 여야 한다.
 *   단순 문자열 값 동등성만으로 서로 다른 과목 인스턴스를 잘못 연결하는 것을 차단한다.
 *
 * ### 경계 정책
 * - 과제 제출 완료나 영상 시청 완료 상태 속성은 확정 모델 범위에 포함하지 않는다.
 * - `LearningItem -> Subject` 및 `LearningItem -> ClassSession -> Subject`의 비순환 단방향 그래프(DAG)로 구성되어 순환 참조가 없다.
 */
data class LearningItem(
    val subject: Subject,
    val title: String,
    val itemType: LearningItemType,
    val dueAt: Instant? = null,
    val lmsItemUrl: String? = null,
    val classSession: ClassSession? = null
) {
    init {
        require(title.isNotBlank()) {
            "학습 항목명(title)은 비어 있을 수 없습니다."
        }
        if (lmsItemUrl != null) {
            require(lmsItemUrl.isNotBlank()) {
                "LMS 항목 주소(lmsItemUrl)가 제공된 경우 공백 문자열일 수 없습니다."
            }
        }
        if (classSession != null) {
            require(classSession.subject === subject) {
                "연결된 ClassSession의 소속 Subject와 LearningItem의 소속 Subject는 동일한 과목 인스턴스여야 합니다."
            }
        }
    }
}
