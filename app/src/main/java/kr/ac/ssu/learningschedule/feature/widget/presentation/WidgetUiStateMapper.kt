package kr.ac.ssu.learningschedule.feature.widget.presentation

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheFailureReason
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot

/**
 * 읽기 전용 캐시 조회 결과와 위젯 표시 설정 스냅샷을 기본 위젯 상태로 변환한다.
 *
 * 원본 마지막 성공 시각(`Instant`)은 항상 한국 표준시(`Asia/Seoul`) 기준으로 포맷하며,
 * 로컬 재평가 시각으로 대체하지 않는다.
 * 미인증 상태(`Unauthenticated`)에서는 표시 설정 값과 무관하게 `LoginRequired`만 반환한다.
 */
object WidgetUiStateMapper {
    private val kstZone: ZoneId = ZoneId.of("Asia/Seoul")
    private val kstFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MM/dd HH:mm")

    fun map(
        result: WidgetCacheReadResult,
        settingsSnapshot: WidgetDisplaySettingsSnapshot = WidgetDisplaySettingsSnapshot()
    ): WidgetUiState {
        return when (result) {
            WidgetCacheReadResult.Unauthenticated -> WidgetUiState.LoginRequired
            WidgetCacheReadResult.SemesterRequired -> WidgetUiState.SemesterRequired
            WidgetCacheReadResult.ScopeMismatch -> WidgetUiState.ReadFailed(
                kind = WidgetReadFailureKind.SCOPE_MISMATCH
            )
            is WidgetCacheReadResult.ReadFailure -> mapFailure(result.reason)
            is WidgetCacheReadResult.Empty -> WidgetUiState.NoData(
                isSyncedEmpty = result.isSyncedEmpty,
                lastSyncedText = formatKstTimestamp(result.lastSucceededAt),
                displaySettings = settingsSnapshot.settings,
                settingsReadError = settingsSnapshot.readError
            )
            is WidgetCacheReadResult.Available -> {
                val snapshot = result.snapshot
                WidgetUiState.CacheAvailable(
                    hasTimetableCache = snapshot.timetable.hasCachedData,
                    hasLearningCache = snapshot.learning.hasCachedData,
                    timetableSessionCount = snapshot.timetable.sessionCount,
                    learningItemCount = snapshot.learning.itemCount,
                    hasSyncWarning = snapshot.hasSyncWarning,
                    lastSyncedText = formatKstTimestamp(snapshot.latestSucceededAt),
                    displaySettings = settingsSnapshot.settings,
                    settingsReadError = settingsSnapshot.readError
                )
            }
        }
    }

    private fun mapFailure(reason: WidgetCacheFailureReason): WidgetUiState.ReadFailed {
        val kind = when (reason) {
            WidgetCacheFailureReason.SYNC_FAILED_NO_CACHE -> WidgetReadFailureKind.SYNC_FAILED_NO_CACHE
            WidgetCacheFailureReason.SEMESTER_READ_FAILED,
            WidgetCacheFailureReason.STORAGE_READ_FAILED,
            WidgetCacheFailureReason.DATA_INTEGRITY_FAILED -> WidgetReadFailureKind.STORAGE_ERROR
        }
        return WidgetUiState.ReadFailed(kind = kind)
    }

    fun formatKstTimestamp(instant: Instant?): String? {
        if (instant == null) {
            return null
        }
        return instant.atZone(kstZone).format(kstFormatter)
    }
}
