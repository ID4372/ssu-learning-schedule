package kr.ac.ssu.learningschedule.feature.widget.presentation

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheFailureReason
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetClassSectionSummary
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetClassTargetRef
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkScope
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningSectionSummary
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSectionAvailability
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSummary
import kr.ac.ssu.learningschedule.feature.widget.domain.usecase.BuildWidgetSummaryUseCase

/**
 * 읽기 전용 캐시 조회 결과와 표시 설정 스냅샷을 위젯 UI 상태로 변환한다.
 *
 * 요약 후보 선정·수업 판단·학습 정렬·개수 제한은 [BuildWidgetSummaryUseCase]에 위임하고,
 * 이 매퍼는 한국 표준시(`Asia/Seoul`) 포맷과 표시 문자열 변환만 담당한다.
 * 원본 마지막 성공 시각(`Instant`)은 로컬 재평가 시각(`now`)으로 대체하지 않는다.
 */
object WidgetUiStateMapper {
    private val kstZone: ZoneId = ZoneId.of("Asia/Seoul")
    private val kstDateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MM/dd HH:mm")
    private val classTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val defaultBuildWidgetSummary: BuildWidgetSummaryUseCase = BuildWidgetSummaryUseCase()

    fun map(
        result: WidgetCacheReadResult,
        settingsSnapshot: WidgetDisplaySettingsSnapshot = WidgetDisplaySettingsSnapshot(),
        sizeTier: WidgetSizeTier = WidgetSizeTier.MEDIUM,
        now: Instant = Instant.now(),
        buildWidgetSummary: BuildWidgetSummaryUseCase = defaultBuildWidgetSummary
    ): WidgetUiState {
        val summary = buildWidgetSummary(
            cacheResult = result,
            settingsSnapshot = settingsSnapshot,
            sizeTier = sizeTier,
            now = now
        )
        return mapSummary(summary)
    }

    fun mapSummary(summary: WidgetSummary): WidgetUiState {
        return when (summary) {
            WidgetSummary.LoginRequired -> WidgetUiState.LoginRequired
            WidgetSummary.SemesterRequired -> WidgetUiState.SemesterRequired
            WidgetSummary.ScopeMismatch -> WidgetUiState.ReadFailed(
                kind = WidgetReadFailureKind.SCOPE_MISMATCH
            )
            is WidgetSummary.ReadFailure -> mapFailure(summary.reason)
            is WidgetSummary.Empty -> WidgetUiState.NoData(
                isSyncedEmpty = summary.isSyncedEmpty,
                lastSyncedText = formatKstTimestamp(summary.lastSucceededAt),
                displaySettings = summary.displaySettings,
                settingsReadError = summary.settingsReadError
            )
            is WidgetSummary.Ready -> WidgetUiState.Summary(
                sizeTier = summary.sizeTier,
                classSection = summary.classSection?.let(::mapClassSection),
                learningSection = summary.learningSection?.let(::mapLearningSection),
                hasSyncWarning = summary.hasSyncWarning,
                lastSyncedText = formatKstTimestamp(summary.lastSucceededAt),
                displaySettings = summary.displaySettings,
                settingsReadError = summary.settingsReadError,
                deepLinkScope = summary.scope?.let { verified ->
                    WidgetDeepLinkScope(
                        ownerKey = verified.ownerKey,
                        lmsTermId = verified.lmsTermId,
                        academicYear = verified.academicYear,
                        term = verified.term
                    )
                }
            )
        }
    }

    private fun mapClassSection(section: WidgetClassSectionSummary): WidgetClassSectionUi {
        val unavailableMessage = when (section.availability) {
            WidgetSectionAvailability.AVAILABLE -> null
            WidgetSectionAvailability.NOT_CACHED -> "수업 일정 미조회 · 앱에서 새로고침해 주세요."
            WidgetSectionAvailability.SYNC_FAILED_NO_CACHE -> "수업 일정 갱신 실패 · 저장된 캐시 없음"
            WidgetSectionAvailability.SCOPE_UNBOUND -> "선택한 학기의 시간표 범위가 아직 연결되지 않았어요."
        }
        return WidgetClassSectionUi(
            availability = section.availability,
            currentClasses = section.currentClasses.mapIndexed { index, session ->
                mapClassItem(session, section.currentTargetRefs.getOrNull(index))
            },
            nextClasses = section.nextClasses.mapIndexed { index, session ->
                mapClassItem(session, section.nextTargetRefs.getOrNull(index))
            },
            hasCurrentConflict = section.hasCurrentConflict,
            hasNextConflict = section.hasNextConflict,
            unavailableMessage = unavailableMessage
        )
    }

    private fun mapClassItem(
        session: ClassSession,
        targetRef: WidgetClassTargetRef?
    ): WidgetClassItemUi {
        val start = session.startTime.format(classTimeFormatter)
        val end = session.endTime.format(classTimeFormatter)
        return WidgetClassItemUi(
            subjectName = session.subject.nameAndSection,
            timeRangeText = "$start~$end",
            classroom = session.classroom,
            targetRef = targetRef
        )
    }

    private fun mapLearningSection(section: WidgetLearningSectionSummary): WidgetLearningSectionUi {
        val unavailableMessage = when (section.availability) {
            WidgetSectionAvailability.AVAILABLE -> null
            WidgetSectionAvailability.NOT_CACHED -> "학습 일정 미조회 · 앱에서 새로고침해 주세요."
            WidgetSectionAvailability.SYNC_FAILED_NO_CACHE -> "학습 일정 갱신 실패 · 저장된 캐시 없음"
            WidgetSectionAvailability.SCOPE_UNBOUND -> "선택한 학기의 학습 범위를 확인할 수 없어요."
        }
        return WidgetLearningSectionUi(
            availability = section.availability,
            items = section.visibleItems.mapNotNull(::mapLearningItem),
            totalImminentCount = section.totalImminentCount,
            hiddenCount = section.hiddenCount,
            hasSyncWarning = section.hasSyncWarning,
            unavailableMessage = unavailableMessage
        )
    }

    private fun mapLearningItem(entry: LearningEntry): WidgetLearningItemUi? {
        val dueText = formatKstTimestamp(entry.item.dueAt) ?: return null
        val typeLabel = when (entry.item.itemType) {
            LearningItemType.ASSIGNMENT -> "과제"
            LearningItemType.VIDEO_LECTURE -> "영상"
        }
        return WidgetLearningItemUi(
            courseId = entry.courseId,
            sourceKey = entry.sourceKey,
            title = entry.item.title,
            subjectName = entry.item.subject.nameAndSection,
            typeLabel = typeLabel,
            dueAtText = dueText
        )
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
        return instant.atZone(kstZone).format(kstDateTimeFormatter)
    }
}
