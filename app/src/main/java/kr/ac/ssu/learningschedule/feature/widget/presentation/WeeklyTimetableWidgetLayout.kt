package kr.ac.ssu.learningschedule.feature.widget.presentation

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
