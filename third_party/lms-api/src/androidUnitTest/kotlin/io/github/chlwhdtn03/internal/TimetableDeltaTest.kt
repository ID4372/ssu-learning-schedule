package io.github.chlwhdtn03.internal

import io.github.chlwhdtn03.data.Lms.DayOfWeek
import io.github.chlwhdtn03.data.Lms.Semester
import io.github.chlwhdtn03.data.Lms.TimetableDayParseFailureReason
import io.github.chlwhdtn03.data.Lms.TimetableParseException
import io.ktor.client.HttpClient
import org.junit.Assert.*
import org.junit.Test

class TimetableDeltaTest {
    private val head = """<thead><tr><th title="시간">시간</th><th title="금">금</th></tr></thead>"""
    private fun body(subject: String = "New synthetic class", id: String = "grid-body") =
        """<tbody id="$id"><tr><td cc="0">1교시<br>09:00-09:50</td><td cc="1">$subject<br>Teacher<br>09:00-09:50<br>Room</td></tr></tbody>"""
    private val previous get() = """
        <label for="year">학년도</label><input id="year" value="2026학년도">
        <label for="term">학기</label><input id="term" value="2학기">
        <table ct="ST" id="grid">$head${body("Old synthetic class")}</table>
    """.trimIndent()

    private fun withService(block: (TimetableService) -> Unit) {
        val client = HttpClient()
        try { block(TimetableService(WebDynproService(client, {}))) } finally { client.close() }
    }

    @Test fun identifiedTableDeltaUsesOldLabelsAndOnlyNewRows() = withService { service ->
        val table = service.parseTimetableResponse(previous, """<table ct="ST" id="grid">${body()}</table>""",
            "2026", Semester.entries.single { it.nameKor == "2학기" })
        assertEquals("New synthetic class", table.items.single().subject)
        assertEquals(DayOfWeek.FRIDAY, table.items.single().dayOfWeek)
        assertEquals("2026학년도", table.year)
        assertEquals("2학기", table.semester)
    }

    @Test fun identifiedBodyDeltaWorksInsideCdataWithoutOldCourses() = withService { service ->
        val table = service.parseTimetableResponse(previous, "<updates><![CDATA[${body()}]]></updates>")
        assertEquals("New synthetic class", table.items.single().subject)
        assertEquals(DayOfWeek.FRIDAY, table.items.single().dayOfWeek)
    }

    @Test fun changedScopeCannotBorrowOldYearAndTerm() = withService { service ->
        val table = service.parseTimetableResponse(previous, body(), "2025",
            Semester.entries.single { it.nameKor == "1학기" })
        assertEquals("", table.year)
        assertEquals("", table.semester)
    }

    @Test fun completeResponseHeadersRemainAuthoritative() = withService { service ->
        val freshHead = head.replace("금", "화")
        val table = service.parseTimetableResponse(previous,
            """<table ct="ST" id="grid">$freshHead${body()}</table>""")
        assertEquals(DayOfWeek.TUESDAY, table.items.single().dayOfWeek)
    }

    @Test fun unrelatedAbsentAndDuplicateIdsNeverBorrowHeaders() = withService { service ->
        for (response in listOf(
            """<table ct="ST" id="other">${body()}</table>""",
            """<table ct="ST">${body()}</table>""",
            body(id = "other-body"),
            """<table ct="ST" id="grid">${body()}</table><table ct="ST" id="grid">${body()}</table>""",
            body() + body(),
        )) {
            val failure = runCatching { service.parseTimetableResponse(previous, response) }.exceptionOrNull()
            assertTrue(failure is TimetableParseException)
            assertTrue((failure as TimetableParseException).reason in listOf(
                TimetableDayParseFailureReason.MISSING_HEADER, TimetableDayParseFailureReason.HEADER_COLUMN_MISMATCH))
        }
    }

    @Test fun explicitBlankHeaderAndOutOfRangeColumnsRemainFailures() = withService { service ->
        for (response in listOf(
            """<table ct="ST" id="grid"><thead><tr><th>시간</th><th></th></tr></thead>${body()}</table>""",
            """<table ct="ST" id="grid">${body().replace("cc=\"1\"", "cc=\"8\"")}</table>""",
        )) {
            assertTrue(runCatching { service.parseTimetableResponse(previous, response) }.exceptionOrNull()
                is TimetableParseException)
        }
    }

    @Test fun focusOnlyResponseFailsInsteadOfClearingCourses() = withService { service ->
        val failure = runCatching { service.parseTimetableResponse(previous, "<script>setFocus('x')</script>") }.exceptionOrNull()
        assertTrue(failure is TimetableParseException)
        assertEquals("D2-T0-H0-E0-B0-P2-I0-J0-C99-S0-R0-K0-W0-A0", (failure as TimetableParseException).diagnosticCode)
    }

    @Test fun diagnosticsDoNotContainHtmlCourseTextOrDomIds() = withService { service ->
        val secret = "PRIVATE_SYNTHETIC_ID"
        val failure = runCatching { service.parseTimetableResponse(previous.replace("grid", secret),
            """<table id="other">${body(secret)}</table>""") }.exceptionOrNull() as TimetableParseException
        assertEquals("D2-T1-H0-E0-B1-P2-I0-J0-C99-S0-R0-K0-W0-A0", failure.diagnosticCode)
        assertNull(failure.rawHeader)
        assertFalse(failure.message!!.contains(secret))
        assertFalse(failure.diagnosticCode!!.contains(secret))
    }
}
