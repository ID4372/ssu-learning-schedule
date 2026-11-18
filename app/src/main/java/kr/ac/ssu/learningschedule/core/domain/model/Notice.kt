package kr.ac.ssu.learningschedule.core.domain.model

import java.time.Instant
import java.time.LocalDate

/**
 * 확정 도메인 모델 7/7 — 학교 공지(`Notice`).
 *
 * ### 확정 업무 속성 ([도메인 모델 개발 기준본] 2절)
 * - [title]: 제목
 * - [postedDate]: 게시일 (`java.time.LocalDate`)
 * - [dueAt]: 마감 일시 `[0..1]` (선택적, 명시적 마감일이 없을 경우 `null`)
 * - [source]: 출처
 * - [originalUrl]: 원문 주소
 *
 * ### UML 연관 관계 표현 및 불변 조건 ([도메인 모델 개발 기준본] 3절)
 * - [categories]: `NoticeCategory "1..*" -- "0..*" Notice : 분류`
 *   공지 하나는 반드시 1개 이상의 공지 분야([NoticeCategory])에 속하며, 복수 분야 분류도 허용한다.
 *
 * ### 경계 정책
 * - 출처에서 명시적 마감 일시를 제공하지 않는 경우 [dueAt]은 `null`로 유지하며,
 *   게시일([postedDate])을 마감 일시로 임의 대체하지 않는다.
 * - `Notice -> Set<NoticeCategory>` 단방향 참조만 유지하므로 순환 참조가 발생하지 않는다.
 */
data class Notice(
    val title: String,
    val postedDate: LocalDate,
    val dueAt: Instant? = null,
    val source: String,
    val originalUrl: String,
    val categories: Set<NoticeCategory>
) {
    init {
        require(title.isNotBlank()) {
            "공지 제목(title)은 비어 있을 수 없습니다."
        }
        require(source.isNotBlank()) {
            "공지 출처(source)는 비어 있을 수 없습니다."
        }
        require(originalUrl.isNotBlank()) {
            "공지 원문 주소(originalUrl)는 비어 있을 수 없습니다."
        }
        require(categories.isNotEmpty()) {
            "NoticeCategory — Notice 다중성(1..*)에 따라 공지는 최소 1개 이상의 분야에 속해야 합니다."
        }
    }
}
