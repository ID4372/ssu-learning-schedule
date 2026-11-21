package kr.ac.ssu.learningschedule.feature.widget.application

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthState
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthStatus
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshReason

/**
 * 인증 상태와 선택 학기 상태 전이를 관찰해 [WidgetRefreshCoordinator]에 위젯 갱신을 요청한다.
 *
 * - 로그아웃·세션 만료(`SIGNED_OUT` 또는 `isCleaningUp`) 전이는 즉시 `LOGOUT`으로 전달한다.
 * - 계정 전환, 로그인 후 유효 학기 확인, 선택 학기 적용 완료(저장 완료 후 세대 증가)를
 *   구분해 요청하며, 저장 중(`isSaving`)·복원 중(`isRestoring`) 중간 상태는 건너뛴다.
 */
class WidgetRefreshEventObserver(
    private val authRepository: AuthRepository,
    private val semesterRepository: SemesterRepository,
    private val coordinator: WidgetRefreshCoordinator,
    private val scope: CoroutineScope
) {
    private val started = AtomicBoolean(false)
    private var observationJob: Job? = null

    fun start() {
        if (!started.compareAndSet(false, true)) {
            return
        }
        observationJob = scope.launch {
            var previous: ObservedScope? = null
            var lastStableScope: ObservedScope? = null
            combine(authRepository.state, semesterRepository.state) { authState, semesterState ->
                toObservedScope(authState, semesterState)
            }.distinctUntilChanged().collect { current ->
                val reason = classifyTransition(
                    previous = previous,
                    lastStable = lastStableScope,
                    current = current
                )
                previous = current
                if (current.session == null) {
                    lastStableScope = null
                } else if (current.isScopeStable) {
                    lastStableScope = current
                }
                if (reason != null) {
                    coordinator.enqueueRefresh(reason)
                }
            }
        }
    }

    fun stop() {
        observationJob?.cancel()
        observationJob = null
        started.set(false)
    }

    private fun toObservedScope(
        authState: AuthState,
        semesterState: SemesterSelectionState
    ): ObservedScope {
        val verifiedSession = if (
            authState.status == AuthStatus.AUTHENTICATED &&
            !authState.isCleaningUp &&
            authState.session != null &&
            authState.session.studentNumber.isNotBlank()
        ) {
            authState.session
        } else {
            null
        }

        val isScopeStable = verifiedSession != null &&
            semesterState.session == verifiedSession &&
            !semesterState.isRestoring &&
            !semesterState.isSaving

        val stableSemester = if (isScopeStable) {
            semesterState.selected?.takeIf { option -> option.isSelectable }
        } else {
            null
        }

        return ObservedScope(
            session = verifiedSession,
            isCleaningUp = authState.isCleaningUp,
            isScopeStable = isScopeStable,
            selectedSemester = stableSemester,
            selectionGeneration = if (isScopeStable) semesterState.selectionGeneration else 0L
        )
    }

    private fun classifyTransition(
        previous: ObservedScope?,
        lastStable: ObservedScope?,
        current: ObservedScope
    ): WidgetRefreshReason? {
        if (previous == null) {
            return null
        }

        // 인증 해제 또는 로그아웃 정리 진입은 항상 최우선 즉시 정리 경로로 연결한다.
        if (current.session == null) {
            return if (previous.session != null || (!previous.isCleaningUp && current.isCleaningUp)) {
                WidgetRefreshReason.LOGOUT
            } else {
                null
            }
        }

        // 저장·복원 중인 중간 상태에서는 아직 커밋되지 않은 학기 전환에 반응하지 않는다.
        if (!current.isScopeStable) {
            return null
        }

        if (lastStable == null) {
            return WidgetRefreshReason.LOGIN_OR_SCOPE_READY
        }

        if (lastStable.session != current.session) {
            return WidgetRefreshReason.ACCOUNT_CHANGED
        }

        if (lastStable.selectedSemester != current.selectedSemester ||
            lastStable.selectionGeneration != current.selectionGeneration
        ) {
            return WidgetRefreshReason.SEMESTER_CHANGED
        }

        return null
    }

    private data class ObservedScope(
        val session: AuthSession?,
        val isCleaningUp: Boolean,
        val isScopeStable: Boolean,
        val selectedSemester: SemesterOption?,
        val selectionGeneration: Long
    )
}
