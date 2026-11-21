package kr.ac.ssu.learningschedule.feature.widget.domain.repository

import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetScopeValidation
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope

/**
 * 위젯이 기존 시간표·학습 Room 캐시를 읽기 전용으로 조회하는 도메인 계약.
 *
 * 구현체는 외부 학교 서버(LMS/u-SAINT)에 접근하거나 캐시를 수정하지 않으며,
 * 현재 프로세스의 인증 상태와 선택 학기가 확인된 범위만 읽는다.
 */
interface WidgetCacheReader {
    suspend fun readCurrentScope(): WidgetCacheReadResult

    /**
     * 이미 읽은 스냅샷의 [scope]가 Glance 렌더링 적용 직전에도 현재 인증 세션 및
     * 선택 학기 세대와 일치하는지 동기적으로 재확인한다.
     *
     * 기본 구현은 하위 호환 테스트 더블을 위해 유효로 간주하며,
     * 실제 구현체(`RoomWidgetCacheReader`)는 현재 인증·학기 상태를 즉시 검증한다.
     */
    fun isScopeStillValid(scope: WidgetVerifiedScope): WidgetScopeValidation {
        return WidgetScopeValidation.VALID
    }
}
