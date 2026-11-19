package kr.ac.ssu.learningschedule.feature.timetable.domain.usecase

import java.time.Instant
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession

class GetNextClassesUseCase {
    operator fun invoke(sessions: List<ClassSession?>, now: Instant): List<ClassSession> {
        val local = now.atZone(TIMETABLE_ZONE)
        val future = sessions.filterNotNull().filter {
            it.dayOfWeek == local.dayOfWeek && it.startTime.isAfter(local.toLocalTime())
        }
        val first = future.minOfOrNull { it.startTime } ?: return emptyList()
        return future.filter { it.startTime == first }
    }
}
