package kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable

import java.time.Instant
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.*

data class CurrentNextClasses(val current: List<TimetableEntry>, val next: List<TimetableEntry>)

fun currentNextClasses(entries: List<TimetableEntry>, now: Instant): CurrentNextClasses {
    val sessions = entries.map { it.observation.session }
    val current = GetCurrentClassesUseCase()(sessions, now)
    val next = GetNextClassesUseCase()(sessions, now)
    return CurrentNextClasses(
        entries.filter { row -> current.any { it === row.observation.session } },
        entries.filter { row -> next.any { it === row.observation.session } })
}

/** The next start/end today or KST midnight. Never polls every second. */
fun nextClassBoundary(entries: List<TimetableEntry>, now: Instant): Instant {
    val local = now.atZone(TIMETABLE_ZONE)
    val midnight = local.toLocalDate().plusDays(1).atStartOfDay(TIMETABLE_ZONE).toInstant()
    return entries.mapNotNull { it.observation.session }.filter { it.dayOfWeek == local.dayOfWeek }
        .flatMap { listOf(it.startTime, it.endTime) }
        .map { local.toLocalDate().atTime(it).atZone(TIMETABLE_ZONE).toInstant() }
        .filter { it > now }.minOrNull()?.let { minOf(it, midnight) } ?: midnight
}
