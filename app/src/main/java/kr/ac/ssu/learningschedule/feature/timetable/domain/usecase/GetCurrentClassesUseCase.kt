package kr.ac.ssu.learningschedule.feature.timetable.domain.usecase

import java.time.Instant
import java.time.ZoneId
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession

val TIMETABLE_ZONE: ZoneId = ZoneId.of("Asia/Seoul")

/** Only restored weekly sessions participate; null observations are never inferred. */
class GetCurrentClassesUseCase {
    operator fun invoke(sessions: List<ClassSession?>, now: Instant): List<ClassSession> {
        val local = now.atZone(TIMETABLE_ZONE)
        return sessions.filterNotNull().filter {
            it.dayOfWeek == local.dayOfWeek &&
                !local.toLocalTime().isBefore(it.startTime) && local.toLocalTime().isBefore(it.endTime)
        }
    }
}
