package kr.ac.ssu.learningschedule.feature.widget.domain.usecase

import java.time.Duration
import java.time.Instant
import java.util.IdentityHashMap
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.FilterAndSortLearningItemsUseCase
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.GetCurrentClassesUseCase
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.GetNextClassesUseCase
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheFailureReason
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetClassSectionSummary
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetClassTargetRef
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningSectionSummary
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSectionAvailability
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSummary
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope

/**
 * 홈 위젯(S09)에 표시할 수업·학습 일정 요약을 조합하는 도메인 유스케이스(모듈 15 / 17).
 *
 * - 현재·다음 수업 판단은 기존 [GetCurrentClassesUseCase], [GetNextClassesUseCase]를 그대로 재사용한다.
 * - 학습 정렬은 기존 [FilterAndSortLearningItemsUseCase]를 재사용하고,
 *   위젯 전용 마감 임박 기준(`now < dueAt <= now + 168시간`)만 추가 적용한다.
 * - S08 표시 설정(`showClasses`, `showLearning`)과 위젯 크기별 표시 상한(1/2/4개)을 적용한다.
 * - 원본 마지막 성공 시각을 로컬 재계산 시각(`now`)으로 대체하지 않는다.
 */
class BuildWidgetSummaryUseCase(
    private val getCurrentClasses: GetCurrentClassesUseCase = GetCurrentClassesUseCase(),
    private val getNextClasses: GetNextClassesUseCase = GetNextClassesUseCase(),
    private val filterAndSortLearningItems: FilterAndSortLearningItemsUseCase = FilterAndSortLearningItemsUseCase()
) {

    operator fun invoke(
        cacheResult: WidgetCacheReadResult,
        settingsSnapshot: WidgetDisplaySettingsSnapshot = WidgetDisplaySettingsSnapshot(),
        sizeTier: WidgetSizeTier = WidgetSizeTier.MEDIUM,
        now: Instant
    ): WidgetSummary {
        return when (cacheResult) {
            WidgetCacheReadResult.Unauthenticated -> WidgetSummary.LoginRequired
            WidgetCacheReadResult.SemesterRequired -> WidgetSummary.SemesterRequired
            WidgetCacheReadResult.ScopeMismatch -> WidgetSummary.ScopeMismatch
            is WidgetCacheReadResult.ReadFailure -> WidgetSummary.ReadFailure(cacheResult.reason)
            is WidgetCacheReadResult.Empty -> WidgetSummary.Empty(
                isSyncedEmpty = cacheResult.isSyncedEmpty,
                lastSucceededAt = cacheResult.lastSucceededAt,
                displaySettings = settingsSnapshot.settings,
                settingsReadError = settingsSnapshot.readError
            )
            is WidgetCacheReadResult.Available -> buildAvailableSummary(
                scope = cacheResult.snapshot.scope,
                timetable = cacheResult.snapshot.timetable,
                learning = cacheResult.snapshot.learning,
                settingsSnapshot = settingsSnapshot,
                sizeTier = sizeTier,
                now = now
            )
        }
    }

    private fun buildAvailableSummary(
        scope: WidgetVerifiedScope,
        timetable: WidgetTimetableCacheData,
        learning: WidgetLearningCacheData,
        settingsSnapshot: WidgetDisplaySettingsSnapshot,
        sizeTier: WidgetSizeTier,
        now: Instant
    ): WidgetSummary {
        val settings = settingsSnapshot.settings
        val classSection = if (settings.showClasses) {
            buildClassSection(timetable = timetable, now = now)
        } else {
            null
        }

        val learningCap = resolveLearningItemCap(
            sizeTier = sizeTier,
            settings = settings,
            classSection = classSection
        )
        val learningSection = if (settings.showLearning) {
            buildLearningSection(
                learning = learning,
                now = now,
                maxItems = learningCap
            )
        } else {
            null
        }

        val enabledAvailabilities = listOfNotNull(
            classSection?.availability,
            learningSection?.availability
        )
        if (enabledAvailabilities.isNotEmpty() &&
            enabledAvailabilities.all { it == WidgetSectionAvailability.NOT_CACHED }
        ) {
            return WidgetSummary.Empty(
                isSyncedEmpty = false,
                lastSucceededAt = null,
                displaySettings = settings,
                settingsReadError = settingsSnapshot.readError
            )
        }
        if (enabledAvailabilities.isNotEmpty() &&
            enabledAvailabilities.all { it == WidgetSectionAvailability.SYNC_FAILED_NO_CACHE }
        ) {
            return WidgetSummary.ReadFailure(WidgetCacheFailureReason.SYNC_FAILED_NO_CACHE)
        }

        val hasSyncWarning = (classSection?.hasSyncWarning == true) ||
            (learningSection?.hasSyncWarning == true) ||
            (classSection?.availability == WidgetSectionAvailability.SYNC_FAILED_NO_CACHE) ||
            (learningSection?.availability == WidgetSectionAvailability.SYNC_FAILED_NO_CACHE)

        val latestSucceededAt = maxInstant(
            classSection?.lastSucceededAt,
            learningSection?.lastSucceededAt
        )

        return WidgetSummary.Ready(
            sizeTier = sizeTier,
            displaySettings = settings,
            settingsReadError = settingsSnapshot.readError,
            classSection = classSection,
            learningSection = learningSection,
            hasSyncWarning = hasSyncWarning,
            lastSucceededAt = latestSucceededAt,
            scope = scope
        )
    }

    private fun buildClassSection(
        timetable: WidgetTimetableCacheData,
        now: Instant
    ): WidgetClassSectionSummary {
        return when (timetable.status) {
            WidgetTimetableCacheStatus.SCOPE_UNBOUND -> WidgetClassSectionSummary(
                availability = WidgetSectionAvailability.SCOPE_UNBOUND
            )
            WidgetTimetableCacheStatus.NOT_CACHED -> WidgetClassSectionSummary(
                availability = WidgetSectionAvailability.NOT_CACHED
            )
            WidgetTimetableCacheStatus.FAILED -> {
                val cachedSnapshot = timetable.snapshot
                if (cachedSnapshot == null) {
                    WidgetClassSectionSummary(
                        availability = WidgetSectionAvailability.SYNC_FAILED_NO_CACHE,
                        hasSyncWarning = true
                    )
                } else {
                    summarizeClassSnapshot(
                        snapshot = cachedSnapshot,
                        now = now,
                        hasSyncWarning = true,
                        lastSucceededAt = timetable.succeededAt
                    )
                }
            }
            WidgetTimetableCacheStatus.EMPTY,
            WidgetTimetableCacheStatus.READY -> {
                val cachedSnapshot = timetable.snapshot
                if (cachedSnapshot == null) {
                    WidgetClassSectionSummary(
                        availability = WidgetSectionAvailability.AVAILABLE,
                        hasSyncWarning = false,
                        lastSucceededAt = timetable.succeededAt
                    )
                } else {
                    summarizeClassSnapshot(
                        snapshot = cachedSnapshot,
                        now = now,
                        hasSyncWarning = false,
                        lastSucceededAt = timetable.succeededAt
                    )
                }
            }
        }
    }

    private fun summarizeClassSnapshot(
        snapshot: TimetableSnapshot,
        now: Instant,
        hasSyncWarning: Boolean,
        lastSucceededAt: Instant?
    ): WidgetClassSectionSummary {
        val sessions = snapshot.observations.map { observation -> observation.session }
        val currentClasses = getCurrentClasses(sessions, now)
        val nextClasses = getNextClasses(sessions, now)
        val targetMap = buildSessionTargetRefMap(snapshot)
        return WidgetClassSectionSummary(
            availability = WidgetSectionAvailability.AVAILABLE,
            currentClasses = currentClasses,
            nextClasses = nextClasses,
            hasSyncWarning = hasSyncWarning,
            lastSucceededAt = lastSucceededAt,
            currentTargetRefs = currentClasses.map { session -> targetMap[session] },
            nextTargetRefs = nextClasses.map { session -> targetMap[session] }
        )
    }

    /**
     * `TimetableSnapshot.storageIdentity`의 불투명 UUID(`snapshotId`, `observationId`)를
     * 각 `ClassSession` 인스턴스 참조에 매핑한다.
     *
     * 식별자 목록이 불완전하거나 동일 인스턴스가 중복 매핑된 경우에는 추측하지 않고 `null`로 둔다.
     */
    private fun buildSessionTargetRefMap(
        snapshot: TimetableSnapshot
    ): IdentityHashMap<ClassSession, WidgetClassTargetRef?> {
        val result = IdentityHashMap<ClassSession, WidgetClassTargetRef?>()
        val identity = snapshot.storageIdentity ?: return result
        val snapshotId = identity.snapshotId
        val observationIds = identity.observationIds
        if (snapshotId.isBlank() ||
            observationIds.size != snapshot.observations.size ||
            observationIds.any(String::isBlank) ||
            observationIds.toSet().size != observationIds.size
        ) {
            return result
        }

        for (index in snapshot.observations.indices) {
            val session = snapshot.observations[index].session ?: continue
            if (result.containsKey(session)) {
                // 동일 인스턴스가 둘 이상의 관찰값에 연결되면 모호하므로 딥링크 대상에서 제외한다.
                result[session] = null
            } else {
                result[session] = WidgetClassTargetRef(
                    snapshotId = snapshotId,
                    observationId = observationIds[index]
                )
            }
        }
        return result
    }

    private fun buildLearningSection(
        learning: WidgetLearningCacheData,
        now: Instant,
        maxItems: Int
    ): WidgetLearningSectionSummary {
        return when (learning.status) {
            WidgetLearningCacheStatus.NOT_CACHED -> WidgetLearningSectionSummary(
                availability = WidgetSectionAvailability.NOT_CACHED,
                appliedMaxItems = maxItems
            )
            WidgetLearningCacheStatus.FAILED -> {
                val cachedState = learning.state
                if (cachedState == null || (!learning.hasCachedData && learning.succeededAt == null)) {
                    WidgetLearningSectionSummary(
                        availability = WidgetSectionAvailability.SYNC_FAILED_NO_CACHE,
                        appliedMaxItems = maxItems,
                        hasSyncWarning = true
                    )
                } else {
                    summarizeLearningEntries(
                        entries = cachedState.entries,
                        now = now,
                        maxItems = maxItems,
                        hasSyncWarning = true,
                        lastSucceededAt = learning.succeededAt
                    )
                }
            }
            WidgetLearningCacheStatus.PARTIAL -> summarizeLearningEntries(
                entries = learning.state?.entries.orEmpty(),
                now = now,
                maxItems = maxItems,
                hasSyncWarning = true,
                lastSucceededAt = learning.succeededAt
            )
            WidgetLearningCacheStatus.EMPTY,
            WidgetLearningCacheStatus.READY -> summarizeLearningEntries(
                entries = learning.state?.entries.orEmpty(),
                now = now,
                maxItems = maxItems,
                hasSyncWarning = false,
                lastSucceededAt = learning.succeededAt
            )
        }
    }

    private fun summarizeLearningEntries(
        entries: List<kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry>,
        now: Instant,
        maxItems: Int,
        hasSyncWarning: Boolean,
        lastSucceededAt: Instant?
    ): WidgetLearningSectionSummary {
        val horizon = now.plus(IMMINENT_WINDOW)
        val sorted = filterAndSortLearningItems(entries = entries, now = now)
        val imminentCandidates = sorted.filter { entry ->
            val dueAt = entry.item.dueAt ?: return@filter false
            dueAt.isAfter(now) && !dueAt.isAfter(horizon)
        }
        val visibleItems = if (maxItems <= 0) {
            emptyList()
        } else {
            imminentCandidates.take(maxItems)
        }
        return WidgetLearningSectionSummary(
            availability = WidgetSectionAvailability.AVAILABLE,
            visibleItems = visibleItems,
            totalImminentCount = imminentCandidates.size,
            appliedMaxItems = maxItems,
            hasSyncWarning = hasSyncWarning,
            lastSucceededAt = lastSucceededAt
        )
    }

    /**
     * 수업과 학습을 함께 표시할 때 현재·다음 수업 영역을 우선 확보하고,
     * 남은 공간에 맞춰 학습 항목 표시 개수를 크기별 기본 상한(1/2/4개)보다 축소한다.
     */
    private fun resolveLearningItemCap(
        sizeTier: WidgetSizeTier,
        settings: WidgetDisplaySettings,
        classSection: WidgetClassSectionSummary?
    ): Int {
        if (!settings.showLearning) {
            return 0
        }
        if (!settings.showClasses) {
            return sizeTier.maxLearningItems
        }

        val hasActiveClasses = classSection?.hasActiveClasses == true
        val hasClassConflict = classSection?.hasConflict == true
        return when (sizeTier) {
            WidgetSizeTier.SMALL -> if (hasActiveClasses || hasClassConflict) 0 else 1
            WidgetSizeTier.MEDIUM -> if (hasActiveClasses || hasClassConflict) 1 else 2
            WidgetSizeTier.LARGE -> when {
                hasClassConflict -> 2
                hasActiveClasses -> 3
                else -> 4
            }
        }
    }

    private fun maxInstant(first: Instant?, second: Instant?): Instant? {
        if (first == null) return second
        if (second == null) return first
        return if (first.isAfter(second)) first else second
    }

    companion object {
        val IMMINENT_WINDOW: Duration = Duration.ofHours(168)
    }
}
