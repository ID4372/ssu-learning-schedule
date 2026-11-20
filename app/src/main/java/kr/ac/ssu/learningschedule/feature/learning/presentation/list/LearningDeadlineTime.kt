package kr.ac.ssu.learningschedule.feature.learning.presentation.list

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val deadlineFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT)
    .withZone(ZoneId.of("Asia/Seoul"))

/** Explicit KST rendering shared by subsequent learning screens, independent of device zone. */
fun formatLearningDeadlineKst(dueAt: Instant): String = deadlineFormatter.format(dueAt) + " KST"
