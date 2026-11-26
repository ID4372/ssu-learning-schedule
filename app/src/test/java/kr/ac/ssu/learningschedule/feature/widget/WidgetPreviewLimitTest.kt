package kr.ac.ssu.learningschedule.feature.widget

import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSectionAvailability
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetLearningItemUi
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetLearningSectionUi
import kr.ac.ssu.learningschedule.feature.widget.presentation.limitVisibleItems
import org.junit.Assert.*
import org.junit.Test

class WidgetPreviewLimitTest {
    private val section = WidgetLearningSectionUi(
        availability = WidgetSectionAvailability.AVAILABLE,
        items = (1..4).map { id ->
            WidgetLearningItemUi(id, "item-$id", "Deadline $id", "Course", "과제", "11/27 23:59")
        },
        totalImminentCount = 7,
        hiddenCount = 3
    )

    @Test fun compactPreviewPreservesOrderIdentityAndAllOmittedItems() {
        val preview = section.limitVisibleItems(2)
        assertEquals(section.items.take(2), preview.items)
        assertEquals(5, preview.hiddenCount)
        assertEquals(7, preview.totalImminentCount)
        assertEquals(7, preview.items.size + preview.hiddenCount)
        assertEquals(4, section.items.size)
        assertEquals(3, section.hiddenCount)
    }

    @Test fun limitingAgainDoesNotCountAnItemTwice() {
        val once = section.limitVisibleItems(2)
        assertEquals(once, once.limitVisibleItems(2))
        assertEquals(6, once.limitVisibleItems(1).hiddenCount)
    }

    @Test fun roomierPreviewDoesNotCreateEntriesOrLoseTheMoreCount() {
        assertEquals(section, section.limitVisibleItems(10))
        val empty = section.limitVisibleItems(0)
        assertTrue(empty.items.isEmpty())
        assertEquals(7, empty.hiddenCount)
    }
}
