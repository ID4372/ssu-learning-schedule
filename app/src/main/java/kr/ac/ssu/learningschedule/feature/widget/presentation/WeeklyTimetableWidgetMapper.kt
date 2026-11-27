package kr.ac.ssu.learningschedule.feature.widget.presentation

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kr.ac.ssu.learningschedule.core.domain.policy.TimetableDisplayHours
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheFailureReason
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetClassTargetRef
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkScope
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheStatus

/**
 * 읽기 전용 Room 시간표 캐시를 주간 시간표 위젯 V3.1 UI 상태로 변환한다.
 *
 * - S03 `WeeklyTimetablePresentation`과 동일한 과목색 그룹 키(`subject.nameAndSection` 우선) 및
 *   등장 순번 기반 6색 모듈러 규칙을 적용한다.
 * - 월~금 5열 · 실제 수업을 포함하도록 시간축을 확장한다. 토·일 수업·시간 미정 수업은
 *   데이터에서 제거하지 않고 안내 카운트와 전체 시간표(S03) 이동 경로로 보존한다.
 * - 겹치는 수업은 요일 내 레인(lane)을 분리해 터치 대상이 가려지지 않도록 유지한다.
 */
object WeeklyTimetableWidgetMapper {
    const val GRID_START_HOUR: Int = TimetableDisplayHours.START
    const val GRID_END_HOUR: Int = TimetableDisplayHours.END
    private const val MIN_VISUAL_DURATION_MINUTES: Int = 30
    private const val SUBJECT_PALETTE_SIZE: Int = 6

    private val kstZone: ZoneId = ZoneId.of("Asia/Seoul")
    private val classTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val weekdays: List<DayOfWeek> = listOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY
    )

    fun map(
        result: WidgetCacheReadResult,
        sizeTier: WeeklyTimetableSizeTier = WeeklyTimetableSizeTier.EXPANDED,
        now: Instant = Instant.now(),
        themePreference: AppThemePreference = AppThemePreference.SYSTEM
    ): WeeklyTimetableWidgetUiState {
        return when (result) {
            WidgetCacheReadResult.Unauthenticated ->
                WeeklyTimetableWidgetUiState.LoginRequired(themePreference = themePreference)
            WidgetCacheReadResult.SemesterRequired ->
                WeeklyTimetableWidgetUiState.SemesterRequired(themePreference = themePreference)
            WidgetCacheReadResult.ScopeMismatch ->
                WeeklyTimetableWidgetUiState.ReadFailed(
                    kind = WidgetReadFailureKind.SCOPE_MISMATCH,
                    themePreference = themePreference
                )
            is WidgetCacheReadResult.ReadFailure ->
                WeeklyTimetableWidgetUiState.ReadFailed(
                    kind = mapFailureKind(result.reason),
                    themePreference = themePreference
                )
            is WidgetCacheReadResult.Empty ->
                WeeklyTimetableWidgetUiState.NoData(
                    isSyncedEmpty = result.isSyncedEmpty,
                    lastSyncedText = WidgetUiStateMapper.formatKstTimestamp(result.lastSucceededAt),
                    deepLinkScope = result.scope.toDeepLinkScope(),
                    themePreference = themePreference
                )
            is WidgetCacheReadResult.Available -> mapAvailable(
                available = result,
                sizeTier = sizeTier,
                now = now,
                themePreference = themePreference
            )
        }
    }

    private fun mapAvailable(
        available: WidgetCacheReadResult.Available,
        sizeTier: WeeklyTimetableSizeTier,
        now: Instant,
        themePreference: AppThemePreference
    ): WeeklyTimetableWidgetUiState {
        val scope = available.snapshot.scope
        val deepLinkScope = scope.toDeepLinkScope()
        val timetable = available.snapshot.timetable

        return when (timetable.status) {
            WidgetTimetableCacheStatus.SCOPE_UNBOUND ->
                WeeklyTimetableWidgetUiState.ReadFailed(
                    kind = WidgetReadFailureKind.SCOPE_MISMATCH,
                    deepLinkScope = deepLinkScope,
                    themePreference = themePreference
                )
            WidgetTimetableCacheStatus.NOT_CACHED ->
                WeeklyTimetableWidgetUiState.NoData(
                    isSyncedEmpty = false,
                    lastSyncedText = WidgetUiStateMapper.formatKstTimestamp(timetable.succeededAt),
                    deepLinkScope = deepLinkScope,
                    themePreference = themePreference
                )
            WidgetTimetableCacheStatus.FAILED -> {
                val cachedSnapshot = timetable.snapshot
                if (cachedSnapshot == null || !timetable.hasCachedData) {
                    WeeklyTimetableWidgetUiState.ReadFailed(
                        kind = WidgetReadFailureKind.SYNC_FAILED_NO_CACHE,
                        deepLinkScope = deepLinkScope,
                        themePreference = themePreference
                    )
                } else {
                    buildReadyState(
                        snapshot = cachedSnapshot,
                        deepLinkScope = deepLinkScope,
                        sizeTier = sizeTier,
                        now = now,
                        hasSyncWarning = true,
                        lastSucceededAt = timetable.succeededAt,
                        themePreference = themePreference
                    )
                }
            }
            WidgetTimetableCacheStatus.EMPTY ->
                WeeklyTimetableWidgetUiState.NoData(
                    isSyncedEmpty = true,
                    lastSyncedText = WidgetUiStateMapper.formatKstTimestamp(timetable.succeededAt),
                    deepLinkScope = deepLinkScope,
                    themePreference = themePreference
                )
            WidgetTimetableCacheStatus.READY -> {
                val cachedSnapshot = timetable.snapshot
                if (cachedSnapshot == null || cachedSnapshot.observations.isEmpty()) {
                    WeeklyTimetableWidgetUiState.NoData(
                        isSyncedEmpty = true,
                        lastSyncedText = WidgetUiStateMapper.formatKstTimestamp(timetable.succeededAt),
                        deepLinkScope = deepLinkScope,
                        themePreference = themePreference
                    )
                } else {
                    buildReadyState(
                        snapshot = cachedSnapshot,
                        deepLinkScope = deepLinkScope,
                        sizeTier = sizeTier,
                        now = now,
                        hasSyncWarning = false,
                        lastSucceededAt = timetable.succeededAt,
                        themePreference = themePreference
                    )
                }
            }
        }
    }

    private fun buildReadyState(
        snapshot: TimetableSnapshot,
        deepLinkScope: WidgetDeepLinkScope,
        sizeTier: WeeklyTimetableSizeTier,
        now: Instant,
        hasSyncWarning: Boolean,
        lastSucceededAt: Instant?,
        themePreference: AppThemePreference
    ): WeeklyTimetableWidgetUiState.Ready {
        val today = now.atZone(kstZone).dayOfWeek
        val orderedColorKeys = snapshot.observations.map(::colorGroupKey).distinct()
        val targetRefs = buildObservationTargetRefs(snapshot)
        val weekdaySessions = snapshot.observations.mapNotNull { it.session }
            .filter { it.dayOfWeek in weekdays && it.endTime > it.startTime }
        val startHour = minOf(GRID_START_HOUR,
            weekdaySessions.minOfOrNull { it.startTime.hour } ?: GRID_START_HOUR)
        val endHour = GRID_END_HOUR
        val gridStartMinute = startHour * 60
        val gridEndMinute = endHour * 60

        val weekdayRawBlocks = mutableMapOf<DayOfWeek, MutableList<RawClassBlock>>()
        for (day in weekdays) {
            weekdayRawBlocks[day] = mutableListOf()
        }
        val todayRawBlocks = mutableListOf<RawClassBlock>()
        var weekendClassCount = 0
        val outOfRangeClassCount = 0
        var incompleteObservationCount = 0

        snapshot.observations.forEachIndexed { index, observation ->
            val session = observation.session
            if (session == null) {
                incompleteObservationCount += 1
                return@forEachIndexed
            }

            val startMinute = session.startTime.toMinuteOfDay()
            val endMinute = session.endTime.toMinuteOfDay()
            if (endMinute <= startMinute) {
                incompleteObservationCount += 1
                return@forEachIndexed
            }

            val colorSlot = resolveColorSlot(orderedColorKeys, observation)
            val subjectName = observation.name?.takeIf(String::isNotBlank)
                ?: session.subject.nameAndSection.takeIf(String::isNotBlank)
                ?: "과목명 없음"
            val classroom = observation.classroom?.takeIf(String::isNotBlank)
                ?: session.classroom.takeIf(String::isNotBlank)
                ?: ""
            val timeRangeText = "${session.startTime.format(classTimeFormatter)}–${session.endTime.format(classTimeFormatter)}"

            val rawBlock = RawClassBlock(
                subjectName = subjectName,
                timeRangeText = timeRangeText,
                classroom = classroom,
                dayOfWeek = session.dayOfWeek,
                startMinute = startMinute,
                endMinute = endMinute,
                colorSlot = colorSlot,
                targetRef = targetRefs.getOrNull(index)
            )

            if (session.dayOfWeek == today) {
                todayRawBlocks.add(rawBlock)
            }

            if (session.dayOfWeek == DayOfWeek.SATURDAY || session.dayOfWeek == DayOfWeek.SUNDAY) {
                weekendClassCount += 1
                return@forEachIndexed
            }

            weekdayRawBlocks[session.dayOfWeek]?.add(rawBlock)
        }

        val weekdayColumns = weekdays.map { day ->
            val sorted = weekdayRawBlocks[day].orEmpty().sortedWith(
                compareBy<RawClassBlock> { it.startMinute }.thenBy { it.endMinute }
            )
            val allocated = allocateLanes(sorted, gridStartMinute, gridEndMinute)
            WeeklyTimetableDayColumnUi(
                dayOfWeek = day,
                shortLabel = day.koreanShortLabel(),
                isToday = day == today,
                laneCount = allocated.laneCount,
                blocks = allocated.blocks
            )
        }

        val todayClasses = todayRawBlocks
            .sortedWith(compareBy<RawClassBlock> { it.startMinute }.thenBy { it.endMinute })
            .map { raw ->
                WeeklyTimetableBlockUi(
                    subjectName = raw.subjectName,
                    timeRangeText = raw.timeRangeText,
                    classroom = raw.classroom,
                    dayOfWeek = raw.dayOfWeek,
                    startMinute = raw.startMinute,
                    endMinute = raw.endMinute,
                    clampedStartMinute = raw.startMinute,
                    clampedEndMinute = raw.endMinute,
                    lane = 0,
                    colorSlot = raw.colorSlot,
                    targetRef = raw.targetRef
                )
            }

        val semesterBadgeText = "${snapshot.semester.academicYear}학년도 ${snapshot.semester.term}"
        val todayHighlightText = if (today == DayOfWeek.SATURDAY || today == DayOfWeek.SUNDAY) {
            "오늘 · ${today.koreanFullLabel()}"
        } else {
            "오늘 · ${today.koreanFullLabel()} 강조"
        }

        return WeeklyTimetableWidgetUiState.Ready(
            sizeTier = sizeTier,
            semesterBadgeText = semesterBadgeText,
            todayDayOfWeek = today,
            todayHighlightText = todayHighlightText,
            startHour = startHour,
            endHour = endHour,
            weekdayColumns = weekdayColumns,
            todayClasses = todayClasses,
            weekendClassCount = weekendClassCount,
            outOfRangeClassCount = outOfRangeClassCount,
            incompleteObservationCount = incompleteObservationCount,
            hasSyncWarning = hasSyncWarning,
            lastSyncedText = WidgetUiStateMapper.formatKstTimestamp(lastSucceededAt),
            deepLinkScope = deepLinkScope,
            themePreference = themePreference
        )
    }

    /**
     * S03 `WeeklyTimetablePresentation.kt`의 `colorGroupKey` 규칙을 그대로 따른다.
     */
    internal fun colorGroupKey(observation: TimetableObservation): String {
        val fromSubject = observation.subject?.nameAndSection?.trim()?.takeIf(String::isNotEmpty)
        if (fromSubject != null) return fromSubject
        val fromName = observation.name?.trim()?.takeIf(String::isNotEmpty)
        return fromName ?: "과목명 정보 없음"
    }

    private fun resolveColorSlot(
        orderedKeys: List<String>,
        observation: TimetableObservation
    ): Int {
        val index = orderedKeys.indexOf(colorGroupKey(observation))
        return if (index >= 0) index % SUBJECT_PALETTE_SIZE else 0
    }

    private fun buildObservationTargetRefs(snapshot: TimetableSnapshot): List<WidgetClassTargetRef?> {
        val identity = snapshot.storageIdentity ?: return List(snapshot.observations.size) { null }
        val snapshotId = identity.snapshotId
        val observationIds = identity.observationIds
        if (snapshotId.isBlank() ||
            observationIds.size != snapshot.observations.size ||
            observationIds.any(String::isBlank) ||
            observationIds.toSet().size != observationIds.size
        ) {
            return List(snapshot.observations.size) { null }
        }
        return observationIds.map { observationId ->
            WidgetClassTargetRef(snapshotId = snapshotId, observationId = observationId)
        }
    }

    private fun allocateLanes(rawBlocks: List<RawClassBlock>, gridStartMinute: Int, gridEndMinute: Int): LaneAllocationResult {
        if (rawBlocks.isEmpty()) {
            return LaneAllocationResult(laneCount = 1, blocks = emptyList())
        }
        val laneEnds = mutableListOf<Int>()
        val result = mutableListOf<WeeklyTimetableBlockUi>()
        for (raw in rawBlocks) {
            val clampedStart = raw.startMinute.coerceIn(gridStartMinute, gridEndMinute - 1)
            val clampedEnd = maxOf(
                raw.endMinute.coerceIn(gridStartMinute, gridEndMinute),
                (clampedStart + MIN_VISUAL_DURATION_MINUTES).coerceAtMost(gridEndMinute)
            )
            var lane = laneEnds.indexOfFirst { it <= clampedStart }
            if (lane == -1) {
                lane = laneEnds.size
                laneEnds.add(clampedEnd)
            } else {
                laneEnds[lane] = clampedEnd
            }
            result.add(
                WeeklyTimetableBlockUi(
                    subjectName = raw.subjectName,
                    timeRangeText = raw.timeRangeText,
                    classroom = raw.classroom,
                    dayOfWeek = raw.dayOfWeek,
                    startMinute = raw.startMinute,
                    endMinute = raw.endMinute,
                    clampedStartMinute = clampedStart,
                    clampedEndMinute = clampedEnd,
                    lane = lane,
                    colorSlot = raw.colorSlot,
                    targetRef = raw.targetRef
                )
            )
        }
        return LaneAllocationResult(laneCount = maxOf(1, laneEnds.size), blocks = result)
    }

    private fun mapFailureKind(reason: WidgetCacheFailureReason): WidgetReadFailureKind {
        return when (reason) {
            WidgetCacheFailureReason.SYNC_FAILED_NO_CACHE -> WidgetReadFailureKind.SYNC_FAILED_NO_CACHE
            WidgetCacheFailureReason.SEMESTER_READ_FAILED,
            WidgetCacheFailureReason.STORAGE_READ_FAILED,
            WidgetCacheFailureReason.DATA_INTEGRITY_FAILED -> WidgetReadFailureKind.STORAGE_ERROR
        }
    }

    private fun LocalTime.toMinuteOfDay(): Int = hour * 60 + minute

    private fun DayOfWeek.koreanShortLabel(): String = when (this) {
        DayOfWeek.MONDAY -> "월"
        DayOfWeek.TUESDAY -> "화"
        DayOfWeek.WEDNESDAY -> "수"
        DayOfWeek.THURSDAY -> "목"
        DayOfWeek.FRIDAY -> "금"
        DayOfWeek.SATURDAY -> "토"
        DayOfWeek.SUNDAY -> "일"
    }

    private fun DayOfWeek.koreanFullLabel(): String = "${koreanShortLabel()}요일"

    private fun kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope.toDeepLinkScope(): WidgetDeepLinkScope {
        return WidgetDeepLinkScope(
            ownerKey = ownerKey,
            lmsTermId = lmsTermId,
            academicYear = academicYear,
            term = term
        )
    }

    private data class RawClassBlock(
        val subjectName: String,
        val timeRangeText: String,
        val classroom: String,
        val dayOfWeek: DayOfWeek,
        val startMinute: Int,
        val endMinute: Int,
        val colorSlot: Int,
        val targetRef: WidgetClassTargetRef?
    )

    private data class LaneAllocationResult(
        val laneCount: Int,
        val blocks: List<WeeklyTimetableBlockUi>
    )
}
