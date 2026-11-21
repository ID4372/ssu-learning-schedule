package kr.ac.ssu.learningschedule.feature.widget.domain.repository

import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult

/**
 * 위젯이 기존 시간표·학습 Room 캐시를 읽기 전용으로 조회하는 도메인 계약.
 *
 * 구현체는 외부 학교 서버(LMS/u-SAINT)에 접근하거나 캐시를 수정하지 않으며,
 * 현재 프로세스의 인증 상태와 선택 학기가 확인된 범위만 읽는다.
 */
interface WidgetCacheReader {
    suspend fun readCurrentScope(): WidgetCacheReadResult
}
