package io.github.chlwhdtn03.internal

import io.github.chlwhdtn03.data.Lms.DayOfWeek
import io.github.chlwhdtn03.data.Lms.TimetableDayParseFailureReason
import io.github.chlwhdtn03.data.Lms.TimetableParseException
import io.ktor.client.HttpClient
import org.junit.Assert.*
import org.junit.Test

class TimetableOwnershipTest {
    private fun withService(block: (TimetableService) -> Unit) {
        val client = HttpClient()
        try { block(TimetableService(WebDynproService(client, {}))) } finally { client.close() }
    }

    private fun nestedTable(text: String = "decoration") =
        "<table><tbody><tr><td>$text</td></tr></tbody></table>"

    private fun actualTable(id: String = "ZCMW2102.ID_0001:VIW_MAIN.TABLE", duplicateColumns: Boolean = false): String {
        val header = listOf("시간", "월", "화", "수", "목", "금", "토").mapIndexed { index, label ->
            val column = if (duplicateColumns) "cc=\"0\"" else ""
            // Captions may contain nested spans and a non-day tooltip in LSData.
            "<th $column subct=\"HC\" title=\"\" lsdata=\"{7:'Tooltip'}\"><span ct=\"CP\"><span>$label</span></span></th>"
        }.joinToString("")
        val counts = listOf(4, 4, 4, 2, 1, 0)
        val rows = (1..10).joinToString("") { period ->
            "<tr rt=\"1\"><td cc=\"0\">$period 교시<br>09:00-09:50</td>" +
                counts.mapIndexed { day, count ->
                    val course = if (period <= count) nestedTable("Synthetic-$day-$period<br>Teacher<br>09:00-09:50<br>Room") else ""
                    "<td cc=\"${day + 1}\">$course</td>"
                }.joinToString("") + "</tr>"
        }
        return "<table ct=\"ST\" id=\"$id\"><tbody id=\"$id-contentTBody\"><tr rt=\"2\">$header</tr>$rows</tbody></table>"
    }

    private fun fullResponse(actual: String = actualTable()) = """
        <label for="year">학년도</label><input id="year" value="2026학년도">
        <label for="term">학기</label><input id="term" value="2학기">
        <table ct="ST" id="layout"><thead><tr><th></th></tr></thead>
        <tbody><tr><td cc="1">decoration</td></tr><tr><td>$actual</td></tr>
        <tr><td>${nestedTable()}${nestedTable()}${nestedTable()}</td></tr></tbody><tbody></tbody></table>
    """.trimIndent()

    @Test fun twentyTableResponseReadsOwnedSapHeaderAndAllFifteenCourses() = withService { service ->
        val html = fullResponse()
        assertEquals(20, htmlTags(html, "table").count())
        assertEquals(8, htmlTags(html, "th").count())
        assertEquals(1, htmlTags(html, "thead").count())
        assertEquals(21, htmlTags(html, "tbody").count())
        val previous = """<table ct="ST" id="layout"><tbody><tr><td>Loading</td></tr></tbody></table>"""
        val table = service.parseTimetableResponse(previous, html)
        assertEquals("2026학년도", table.year)
        assertEquals("2학기", table.semester)
        assertEquals(15, table.items.size)
        assertEquals(listOf(4, 4, 4, 2, 1, 0), DayOfWeek.entries.take(6).map { day -> table.items.count { it.dayOfWeek == day } })
        for (cell in table.items) {
            assertEquals(DayOfWeek.entries[cell.subject.split('-')[1].toInt()], cell.dayOfWeek)
            assertEquals("Teacher", cell.professor)
            assertEquals("09:00-09:50", cell.time)
            assertEquals("Room", cell.classroom)
        }
    }

    @Test fun uniqueSemanticSapTableWorksWithoutHardCodedControlId() = withService { service ->
        assertEquals(15, service.parseTimetable(fullResponse(actualTable("dynamic-grid"))).items.size)
    }

    @Test fun twoSemanticTimetablesAreAmbiguousInsteadOfSilentlyChoosingFirst() = withService { service ->
        val failure = runCatching { service.parseTimetable(actualTable("one") + actualTable("two")) }.exceptionOrNull()
        assertTrue(failure is TimetableParseException)
        assertEquals(TimetableDayParseFailureReason.HEADER_COLUMN_MISMATCH, (failure as TimetableParseException).reason)
    }

    @Test fun duplicateExplicitColumnsCannotOverwriteDayLabels() = withService { service ->
        val failure = runCatching { service.parseTimetable(fullResponse(actualTable(duplicateColumns = true))) }.exceptionOrNull()
        assertTrue(failure is TimetableParseException)
        assertEquals(TimetableDayParseFailureReason.HEADER_COLUMN_MISMATCH, (failure as TimetableParseException).reason)
    }

    @Test fun captionMetadataTdHeadersAndSortingDecorationPreserveAllWeekdays() = withService { service ->
        val original = actualTable()
        val metadata = Regex("""<span ct="CP"><span>([^<]+)</span></span>""").replace(original) {
            "<span ct=\"CP\" lsdata=\"{0:'Tooltip',1:'${it.groupValues[1]}',7:'NONE'}\"></span>"
        }
        val tdHeaders = original.replace("<th ", "<td ").replace("</th>", "</td>")
        val decoration = original.replace("</span></span></th>", "</span></span><span>Sort</span></th>")
        for (html in listOf(metadata, tdHeaders, decoration)) {
            val table = service.parseTimetable(fullResponse(html))
            assertEquals(15, table.items.size)
            assertEquals(DayOfWeek.FRIDAY, table.items.single { it.subject == "Synthetic-4-1" }.dayOfWeek)
        }
    }

    @Test fun contradictoryDayTitlesFailInsteadOfChangingWeekdays() = withService { service ->
        val original = actualTable()
        val conflict = original.replace("title=\"\" lsdata=\"{7:'Tooltip'}\"><span ct=\"CP\"><span>월",
            "title=\"화\" lsdata=\"{7:'Tooltip'}\"><span ct=\"CP\"><span>월")
        for (html in listOf(conflict)) {
            assertNotEquals(original, html)
            val failure = runCatching { service.parseTimetable(fullResponse(html)) }.exceptionOrNull()
            assertTrue(failure is TimetableParseException)
            assertEquals(TimetableDayParseFailureReason.HEADER_COLUMN_MISMATCH, (failure as TimetableParseException).reason)
        }
    }

    @Test fun omittedTbodyEndTagsKeepAllTwentyTablesAndFifteenCourses() = withService { service ->
        val html = fullResponse(actualTable("dynamic-grid")).replace("</tbody>", "")
        assertEquals(20, htmlTags(html, "table").count())
        assertEquals(8, htmlTags(html, "th").count())
        assertEquals(21, htmlTags(html, "tbody").count())
        assertEquals(20, timetableHtmlTables(html).count { it.closed })
        assertFifteenCourses(service, html)
    }

    @Test fun optionalCellRowAndSectionEndingsPreserveNestedCourseBoundaries() = withService { service ->
        val original = fullResponse(actualTable("dynamic-grid"))
        for (omitted in listOf(listOf("td"), listOf("th", "td", "tr"), listOf("tbody", "thead", "th", "td", "tr"))) {
            val html = omitted.fold(original) { value, tag -> value.replace("</$tag>", "") }
            assertFifteenCourses(service, html)
        }
    }

    @Test fun missingMandatoryTableEndIsStillRejected() = withService { service ->
        val html = actualTable("dynamic-grid").removeSuffix("</table>")
        assertTrue(runCatching { service.parseTimetable(html) }.exceptionOrNull() is TimetableParseException)
    }

    private fun assertFifteenCourses(service: TimetableService, html: String) {
        val table = service.parseTimetable(html)
        assertEquals(15, table.items.size)
        assertEquals(listOf(4, 4, 4, 2, 1, 0), DayOfWeek.entries.take(6).map { day -> table.items.count { it.dayOfWeek == day } })
        for (cell in table.items) {
            assertEquals(DayOfWeek.entries[cell.subject.split('-')[1].toInt()], cell.dayOfWeek)
            assertEquals("Teacher", cell.professor)
            assertEquals("09:00-09:50", cell.time)
            assertEquals("Room", cell.classroom)
        }
    }
}
