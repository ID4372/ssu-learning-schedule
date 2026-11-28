package kr.ac.ssu.learningschedule.feature.widget.presentation

/** Keep every hour in one view; spend spare height on hours that contain classes. */
internal fun weeklyTimetableHourHeights(height: Float, startHour: Int, endHour: Int,
    busyHours: Set<Int>): List<Float> {
    val count = (endHour - startHour).coerceAtLeast(1)
    val available = height.coerceAtLeast(0f)
    val minimum = minOf(13f, available / count)
    val busy = (startHour until endHour).filter { it in busyHours }.toSet()
    if (busy.isEmpty()) return List(count) { available / count }
    val extra = (available - minimum * count) / busy.size
    return (startHour until endHour).map { minimum + if (it in busy) extra else 0f }
}

internal fun weeklyTimetableMinuteOffset(startHour: Int, heights: List<Float>, minute: Int): Float {
    val elapsed = (minute - startHour * 60).coerceIn(0, heights.size * 60)
    val hour = elapsed / 60
    return heights.take(hour).sum() + if (hour < heights.size) heights[hour] * (elapsed % 60) / 60f else 0f
}

/** Expand with the actual launcher cell instead of capping the design-canvas row height. */
internal fun weeklyTimetableHourHeight(availableHeightDp: Float, chromeHeightDp: Float, hours: Int): Float =
    ((availableHeightDp - chromeHeightDp) / hours.coerceAtLeast(1)).coerceAtLeast(1f)

internal data class WeeklyTimetableBlockLayout(
    val titleMaxLines: Int,
    val titleHeightDp: Float,
    val classroomHeightDp: Float,
    val showClassroom: Boolean
)

/** Reserve the room line before allowing a second subject line. */
internal fun weeklyTimetableBlockLayout(
    heightDp: Float,
    expanded: Boolean,
    singleLane: Boolean,
    hasClassroom: Boolean
): WeeklyTimetableBlockLayout {
    val expandedText = expanded && heightDp >= 32f
    val titleLines = if (expandedText && singleLane && heightDp >= 44f) 2 else 1
    val titleHeight = if (titleLines == 2) 26f else if (expandedText) 14f else 12f
    val classroomHeight = if (expandedText) 13f else 12f
    val fitsClassroom = heightDp >= titleHeight + classroomHeight + 5f
    return WeeklyTimetableBlockLayout(titleLines, titleHeight, classroomHeight,
        showClassroom = hasClassroom && fitsClassroom)
}
