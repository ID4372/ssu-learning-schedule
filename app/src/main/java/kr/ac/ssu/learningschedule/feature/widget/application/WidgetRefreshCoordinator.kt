package kr.ac.ssu.learningschedule.feature.widget.application

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetPeriodicRefreshScheduler
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshReason
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshRequester

enum class WidgetRefreshOutcome {
    SUCCEEDED,
    FAILED
}

data class WidgetRefreshCoordinatorState(
    val lastReason: WidgetRefreshReason? = null,
    val lastOutcome: WidgetRefreshOutcome? = null,
    val completedRefreshCount: Long = 0L,
    val logoutCleanupCount: Long = 0L
)

/**
 * S09 홈 위젯의 이벤트 기반·주기 기반 갱신 요청과 WorkManager 주기 등록을 조정한다(모듈 16).
 *
 * - 동시에 몰리는 일반 갱신 요청(캐시 저장, 학기 변경, 설정 변경, 주기 재평가)은
 *   직렬화·병합해 완료 순서 역전과 중복 Glance 렌더링을 줄인다.
 * - 로그아웃 개인정보 제거 요청(`LOGOUT`)은 디바운스나 일반 대기로 지연하지 않고
 *   `NonCancellable` 경계에서 최우선 패스로 실행해, 진행 중이던 이전 갱신이 끝나더라도
 *   최종 화면이 비개인정보 상태(`LoginRequired`)로 수렴하도록 보장한다.
 * - 단, Android 런처가 이미 그린 RemoteViews를 언제 화면에서 교체하는지는 OS 정책에 따르므로
 *   예외 발생 시 실패 결과를 기록하되 앱이나 로그아웃 절차를 중단시키지 않는다.
 */
class WidgetRefreshCoordinator(
    private val executeRefresh: suspend (WidgetRefreshReason) -> WidgetRefreshOutcome,
    private val periodicScheduler: WidgetPeriodicRefreshScheduler,
    private val coordinatorScope: CoroutineScope
) : WidgetRefreshRequester {

    private val executionMutex = Mutex()
    private val pendingUrgentLogout = AtomicBoolean(false)
    private val pendingRegularRefresh = AtomicBoolean(false)
    private val lastRegularReason = AtomicReference(WidgetRefreshReason.APP_START)
    private val mutableState = MutableStateFlow(WidgetRefreshCoordinatorState())

    val state: StateFlow<WidgetRefreshCoordinatorState> = mutableState.asStateFlow()

    override suspend fun requestRefresh() {
        requestRefresh(WidgetRefreshReason.DISPLAY_SETTINGS_CHANGED)
    }

    suspend fun requestRefresh(reason: WidgetRefreshReason): WidgetRefreshOutcome {
        if (reason == WidgetRefreshReason.LOGOUT) {
            return requestImmediateLogoutCleanup()
        }
        lastRegularReason.set(reason)
        pendingRegularRefresh.set(true)
        return executionMutex.withLock {
            drainPendingRefreshes()
        }
    }

    /**
     * 로그아웃·세션 만료 시 호출하는 즉시 위젯 정리 경로.
     *
     * 호출자 코루틴이 취소되더라도 이미 시작된 로그아웃 위젯 정리가 중단되지 않도록
     * `NonCancellable` 문맥에서 직렬화 락에 합류해 반드시 로그아웃 패스를 완료한다.
     */
    suspend fun requestImmediateLogoutCleanup(): WidgetRefreshOutcome {
        pendingUrgentLogout.set(true)
        return withContext(NonCancellable) {
            executionMutex.withLock {
                drainPendingRefreshes()
            }
        }
    }

    /**
     * 비동기 이벤트 관찰자나 저장소 커밋 콜백에서 위젯 갱신을 요청할 때 사용한다.
     */
    fun enqueueRefresh(reason: WidgetRefreshReason) {
        if (reason == WidgetRefreshReason.LOGOUT) {
            pendingUrgentLogout.set(true)
        } else {
            lastRegularReason.set(reason)
            pendingRegularRefresh.set(true)
        }

        coordinatorScope.launch {
            if (reason == WidgetRefreshReason.LOGOUT) {
                withContext(NonCancellable) {
                    executionMutex.withLock {
                        drainPendingRefreshes()
                    }
                }
            } else {
                executionMutex.withLock {
                    drainPendingRefreshes()
                }
            }
        }
    }

    fun onWidgetsActive() {
        periodicScheduler.ensureScheduled()
    }

    fun onAllWidgetsRemoved() {
        periodicScheduler.cancelIfUnused()
    }

    private suspend fun drainPendingRefreshes(): WidgetRefreshOutcome {
        var latestOutcome = mutableState.value.lastOutcome ?: WidgetRefreshOutcome.SUCCEEDED
        while (true) {
            val runLogout = pendingUrgentLogout.getAndSet(false)
            val reason = if (runLogout) {
                // 로그아웃 직전에 쌓여 있던 이전 계정의 일반 갱신 예약은 무효화한다.
                pendingRegularRefresh.set(false)
                WidgetRefreshReason.LOGOUT
            } else if (pendingRegularRefresh.getAndSet(false)) {
                lastRegularReason.get()
            } else {
                break
            }

            latestOutcome = runSingleRefreshSafely(reason)
            val current = mutableState.value
            mutableState.value = WidgetRefreshCoordinatorState(
                lastReason = reason,
                lastOutcome = latestOutcome,
                completedRefreshCount = current.completedRefreshCount + 1L,
                logoutCleanupCount = if (reason == WidgetRefreshReason.LOGOUT) {
                    current.logoutCleanupCount + 1L
                } else {
                    current.logoutCleanupCount
                }
            )
        }
        return latestOutcome
    }

    private suspend fun runSingleRefreshSafely(reason: WidgetRefreshReason): WidgetRefreshOutcome {
        return try {
            executeRefresh(reason)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            WidgetRefreshOutcome.FAILED
        }
    }
}
