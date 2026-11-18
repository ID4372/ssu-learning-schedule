package kr.ac.ssu.learningschedule.core.domain.model

import java.time.DayOfWeek
import java.time.LocalTime

/**
 * 확정 도메인 모델 4/7 — 매주 반복되는 수업 시간표의 한 칸(`ClassSession`).
 *
 * ### 확정 업무 속성 ([도메인 모델 개발 기준본] 2절, 4절)
 * - [dayOfWeek]: 요일 (`java.time.DayOfWeek`)
 * - [classroom]: 강의실
 * - [startTime]: 시작 시각 (`java.time.LocalTime`)
 * - [endTime]: 종료 시각 (`java.time.LocalTime`)
 *
 * ### UML 연관 관계 표현 ([도메인 모델 개발 기준본] 3절)
 * - [subject]: `Subject "1" -- "0..*" ClassSession : 수업 일정`
 *   모든 반복 수업 일정은 반드시 정확히 하나의 수강 과목([Subject])에 속한다.
 *
 * ### 경계 및 불변 조건
 * - 특정 날짜의 수업 회차, 휴강·보강 이벤트가 아니라 **매주 반복되는 주간 시간표의 한 칸**이다.
 *   따라서 날짜(`LocalDate`) 속성이나 별도 `TimetableSlot` 클래스를 두지 않는다.
 * - 시작 시각([startTime])은 반드시 종료 시각([endTime])보다 앞서야 한다(`startTime < endTime`).
 *   현재 수업 판정 규칙(`startTime <= now < endTime`)과 정합성을 유지한다.
 * - `ClassSession -> Subject` 단방향 참조만 가지므로 순환 참조가 발생하지 않는다.
 */
data class ClassSession(
    val subject: Subject,
    val dayOfWeek: DayOfWeek,
    val classroom: String,
    val startTime: LocalTime,
    val endTime: LocalTime
) {
    init {
        require(classroom.isNotBlank()) {
            "강의실(classroom)은 비어 있을 수 없습니다. 원본 누락 시 '정보 없음' 등 명시적 안내 문자열을 사용해야 합니다."
        }
        require(startTime.isBefore(endTime)) {
            "수업 시작 시각($startTime)은 종료 시각($endTime)보다 앞서야 합니다."
        }
    }
}
