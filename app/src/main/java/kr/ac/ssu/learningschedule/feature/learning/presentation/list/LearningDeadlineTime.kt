package kr.ac.ssu.learningschedule.feature.learning.presentation.list

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val kstZone = ZoneId.of("Asia/Seoul")

private val deadlineFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT)
    .withZone(kstZone)

private val shortDeadlineFormatter = DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.ROOT)
    .withZone(kstZone)

/** Korean local time without a repeated zone label, shared by subsequent learning screens, independent of device zone. */
fun formatLearningDeadlineKst(dueAt: Instant): String = deadlineFormatter.format(dueAt)

/** Compact readable KST deadline for S05 list cards (e.g. `11/23 22:00`). */
fun formatLearningDeadlineShortKst(dueAt: Instant): String = shortDeadlineFormatter.format(dueAt)

/** Honest remaining-time label for upcoming deadlines; empty for null or negative durations. */
fun formatRemainingTimeLabel(remaining: Duration?): String {
    if (remaining == null || remaining.isNegative) return ""
    if (remaining.isZero) return "0분 남음"
    val totalMinutes = remaining.toMinutes()
    if (totalMinutes < 1L) return "1분 미만 남음"
    val totalHours = remaining.toHours()
    if (totalHours < 1L) return "${totalMinutes}분 남음"
    if (totalHours < 24L || (totalHours == 24L && totalMinutes == 24L * 60L)) {
        return "${totalHours}시간 남음"
    }
    return "${remaining.toDays()}일 남음"
}
