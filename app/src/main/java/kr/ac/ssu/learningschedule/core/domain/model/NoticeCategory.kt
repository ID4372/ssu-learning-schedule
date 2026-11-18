package kr.ac.ssu.learningschedule.core.domain.model

/**
 * 확정 도메인 모델 6/7 — 학교 공지의 분류(`NoticeCategory`).
 *
 * ### 확정 업무 속성 ([도메인 모델 개발 기준본] 2절)
 * - [name]: 분야명
 *
 * ### UML 연관 관계 및 경계 ([도메인 모델 개발 기준본] 3절, 4절)
 * - `NoticeCategory "1..*" -- "0..*" Notice : 분류` ([Notice.categories]에서 참조)
 * - 공지 분야는 조회 시 한 분야를 골라 필터링하는 기준이며, 사용자 선호로 영구 저장하지 않으므로
 *   `Student — NoticeCategory` 연관은 두지 않는다.
 * - 분야명은 분류 개념 자체를 식별하는 불변 값이므로 `data class` 값 동등성을 사용하며,
 *   `Notice` 컬렉션을 역참조하지 않아 순환 참조가 없다.
 */
data class NoticeCategory(
    val name: String
) {
    init {
        require(name.isNotBlank()) {
            "공지 분야명(name)은 비어 있을 수 없습니다."
        }
    }
}
