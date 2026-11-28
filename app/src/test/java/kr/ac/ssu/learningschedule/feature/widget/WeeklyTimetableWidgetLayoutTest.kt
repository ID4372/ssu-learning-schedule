package kr.ac.ssu.learningschedule.feature.widget

import kr.ac.ssu.learningschedule.feature.widget.presentation.weeklyTimetableBlockLayout
import kr.ac.ssu.learningschedule.feature.widget.presentation.weeklyTimetableHourHeight
import kr.ac.ssu.learningschedule.feature.widget.presentation.weeklyTimetableHourHeights
import kr.ac.ssu.learningschedule.feature.widget.presentation.weeklyTimetableMinuteOffset
import org.junit.Assert.*
import org.junit.Test

class WeeklyTimetableWidgetLayoutTest {
    @Test fun emptyHoursStayVisibleWhileBusyHoursGetMoreRoomWithinOneView() {
        val heights = weeklyTimetableHourHeights(300f, 9, 24, setOf(9, 10, 13, 14))
        assertEquals(15, heights.size)
        assertEquals(300f, heights.sum(), 0.001f)
        assertTrue(heights.all { it >= 13f })
        assertTrue(heights[0] > heights[2])
        assertEquals(300f, weeklyTimetableMinuteOffset(9, heights, 24 * 60), 0.001f)
        assertEquals(heights[0] / 2, weeklyTimetableMinuteOffset(9, heights, 9 * 60 + 30), 0.001f)
    }
    @Test fun tallLauncherCellExpandsEveryHourInsteadOfLeavingTheBottomEmpty() {
        val reference = weeklyTimetableHourHeight(430f, 130f, 10)
        val tall = weeklyTimetableHourHeight(650f, 130f, 10)
        assertEquals(30f, reference, 0.001f)
        assertEquals(52f, tall, 0.001f)
        assertEquals(650f, tall * 10 + 130f, 0.001f)
    }

    @Test fun smallerCellDoesNotOverflowBecauseOfAMinimumHourHeight() {
        val height = weeklyTimetableHourHeight(350f, 130f, 10)
        assertEquals(22f, height, 0.001f)
        assertEquals(350f, height * 10 + 130f, 0.001f)
    }

    @Test fun shortClassCanKeepBothItsSubjectAndRoom() {
        val layout = weeklyTimetableBlockLayout(30f, true, true, true)
        assertTrue(layout.showClassroom)
        assertEquals(1, layout.titleMaxLines)
        assertTrue(layout.titleHeightDp + layout.classroomHeightDp + 5f <= 30f)
    }

    @Test fun tallerClassAllowsTwoSubjectLinesWithoutCoveringItsRoom() {
        val layout = weeklyTimetableBlockLayout(44f, true, true, true)
        assertTrue(layout.showClassroom)
        assertEquals(2, layout.titleMaxLines)
        assertTrue(layout.titleHeightDp + layout.classroomHeightDp + 5f <= 44f)
    }

    @Test fun MissingRoomAndVeryShortBlocksDoNotReserveAnInvisibleRoomLine() {
        assertFalse(weeklyTimetableBlockLayout(100f, true, true, false).showClassroom)
        assertFalse(weeklyTimetableBlockLayout(20f, true, true, true).showClassroom)
        assertEquals(1, weeklyTimetableBlockLayout(50f, true, false, true).titleMaxLines)
    }
}
