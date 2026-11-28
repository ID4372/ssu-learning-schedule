package kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable

import java.time.DayOfWeek
import java.time.LocalTime
import kotlin.math.floor
import kr.ac.ssu.learningschedule.core.domain.policy.TimetableDisplayHours
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*

/** Process-local selection, never a business ID or a route containing account data. */
data class TimetableClassKey(
    val session: AuthSession,
    val termId: Int,
    val generation: Long,
    val year: Int,
    val term: String,
    val snapshotId: String,
    val observationId: String
)

data class TimetableEntry(val observation: TimetableObservation, val key: TimetableClassKey?) {
    val title: String get() = observation.name?.takeIf(String::isNotBlank)
        ?: observation.subject?.nameAndSection ?: "과목명 정보 없음"
    val dayLabel: String get() = observation.session?.dayOfWeek?.koreanDay()
        ?: observation.day?.koreanDay() ?: "요일 정보 없음"
    val timeLabel: String get() = observation.session?.let { "${it.startTime}–${it.endTime}" }
        ?: "시각 정보 불완전 (원본: ${observation.sourceTime?.takeIf(String::isNotBlank) ?: "정보 없음"})"
    val roomLabel: String get() = observation.classroom?.takeIf(String::isNotBlank) ?: "정보 없음"
    val professorLabel: String? get() = observation.sourceFields?.professor?.takeIf(String::isNotBlank)
    val colorGroupKey: String get() = observation.subject?.nameAndSection?.trim()?.takeIf(String::isNotEmpty)
        ?: title.trim()
    val description: String get() = "$title · $dayLabel · $timeLabel · 강의실 $roomLabel"
}

fun DayOfWeek.koreanDay(): String = koreanShortDay() + "요일"

fun DayOfWeek.koreanShortDay(): String = listOf("월", "화", "수", "목", "금", "토", "일")[value - 1]

/** Deterministic per-snapshot color slot shared between S03 grid blocks and S04 class detail. */
fun subjectColorIndex(entries: List<TimetableEntry>, target: TimetableEntry, paletteSize: Int = 6): Int {
    if (paletteSize <= 0) return 0
    val orderedKeys = entries.map { it.colorGroupKey }.distinct()
    val index = orderedKeys.indexOf(target.colorGroupKey)
    return if (index >= 0) index % paletteSize else 0
}

/** Revalidate on every render, independently of repository observer scheduling. */
fun visibleTimetable(result: TimetableState, selection: SemesterSelectionState, session: AuthSession?): TimetableState {
    val context = result.context ?: return TimetableState()
    val semester = selection.selected?.semester
    val snapshot = result.snapshot
    val valid = session != null && selection.session == session && context.session == session &&
        context.termId == selection.selected?.lmsTermId && context.scope == "timetable" &&
        context.selectionGeneration == selection.selectionGeneration &&
        (snapshot == null || (snapshot.semester.academicYear == semester?.academicYear &&
            snapshot.semester.term == semester.term))
    return if (valid) result else TimetableState()
}

fun timetableEntries(state: TimetableState): List<TimetableEntry> {
    val snapshot = state.snapshot ?: return emptyList()
    val context = state.context
    val identity = snapshot.storageIdentity
    // An ambiguous/corrupt envelope must never open a different row.
    val validKeys = identity != null && identity.snapshotId.isNotBlank() &&
        identity.observationIds.none(String::isBlank) && identity.observationIds.size == snapshot.observations.size &&
        identity.observationIds.toSet().size == identity.observationIds.size
    return snapshot.observations.mapIndexed { index, row ->
        val key = if (validKeys && context?.termId != null) TimetableClassKey(
            context.session, context.termId, context.selectionGeneration,
            snapshot.semester.academicYear, snapshot.semester.term,
            requireNotNull(identity).snapshotId, identity.observationIds[index]) else null
        TimetableEntry(row, key)
    }
}

fun resolveTimetableEntry(key: TimetableClassKey, result: TimetableState,
    selection: SemesterSelectionState, session: AuthSession?): TimetableEntry? =
    timetableEntries(visibleTimetable(result, selection, session)).singleOrNull { it.key == key }

data class PositionedClass(val entry: TimetableEntry, val lane: Int, val start: Float, val end: Float,
    val sourceEntries: List<TimetableEntry> = listOf(entry))
data class TimetableDay(val day: DayOfWeek, val lanes: Int, val classes: List<PositionedClass>)
data class WeeklyTimetable(val startMinute: Int, val endMinute: Int, val days: List<TimetableDay>)

private fun LocalTime.minute(): Float = toSecondOfDay() / 60f + nano / 60_000_000_000f

/** Combine adjacent observations for display only. Original rows and their detail keys survive. */
internal fun consecutiveTimetableClasses(entries: List<TimetableEntry>): List<List<TimetableEntry>> {
    val groups = mutableListOf<MutableList<TimetableEntry>>()
    for (entry in entries.sortedBy { it.observation.session!!.startTime }) {
        val previous = groups.lastOrNull()?.lastOrNull()
        val before = previous?.observation?.session
        val current = requireNotNull(entry.observation.session)
        val gap = before?.let { current.startTime.minute() - it.endTime.minute() }
        if (previous != null && before != null && gap != null && gap in 0f..15f &&
            previous.title == entry.title && previous.observation.subject == entry.observation.subject &&
            previous.observation.classroom != null && previous.roomLabel == entry.roomLabel &&
            previous.professorLabel == entry.professorLabel && before.dayOfWeek == current.dayOfWeek) {
            groups.last().add(entry)
        } else groups.add(mutableListOf(entry))
    }
    return groups
}

/** Lanes represent actual overlaps. Visual padding never pushes a later class sideways. */
fun weeklyTimetable(entries: List<TimetableEntry>, minimumVisualMinutes: Map<TimetableEntry, Float> = emptyMap()): WeeklyTimetable? {
    val sessions = entries.filter { it.observation.session != null }
    if (sessions.isEmpty()) return null
    val days = DayOfWeek.entries.filter { day -> day.value <= 5 || sessions.any { it.observation.session!!.dayOfWeek == day } }
        .map { day ->
            val laneEnds = mutableListOf<Float>()
            val positioned = consecutiveTimetableClasses(sessions.filter { it.observation.session!!.dayOfWeek == day })
                .map { rows ->
                    val entry = rows.first()
                    val session = requireNotNull(entry.observation.session)
                    val start = session.startTime.minute()
                    val actualEnd = requireNotNull(rows.last().observation.session).endTime.minute()
                    val end = maxOf(actualEnd, start + maxOf(48f, minimumVisualMinutes[entry] ?: 48f))
                    var lane = laneEnds.indexOfFirst { it <= start }
                    if (lane == -1) { lane = laneEnds.size; laneEnds.add(actualEnd) } else laneEnds[lane] = actualEnd
                    PositionedClass(entry, lane, start, end, rows)
                }
            val bounded = positioned.mapIndexed { index, block ->
                val nextStart = positioned.drop(index + 1).firstOrNull { it.lane == block.lane }?.start
                block.copy(end = if (nextStart == null) block.end else minOf(block.end, nextStart))
            }
            TimetableDay(day, maxOf(1, laneEnds.size), bounded)
        }
    val start = minOf(TimetableDisplayHours.START * 60,
        floor(sessions.minOf { it.observation.session!!.startTime.minute() } / 60).toInt() * 60)
    val end = TimetableDisplayHours.END * 60
    return WeeklyTimetable(start, end, days)
}
