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
        assertEquals("D3-T0-H0-E0-B0-P2-I0-J0-C99-S0-R0-K0-W0-A0", (failure as TimetableParseException).diagnosticCode?.substringBefore('~'))
    }

    @Test fun diagnosticsDoNotContainHtmlCourseTextOrDomIds() = withService { service ->
        val secret = "PRIVATE_SYNTHETIC_ID"
        val failure = runCatching { service.parseTimetableResponse(previous.replace("grid", secret),
            """<table id="other">${body(secret)}</table>""") }.exceptionOrNull() as TimetableParseException
        assertEquals("D3-T1-H0-E0-B1-P2-I0-J0-C99-S0-R0-K0-W0-A0", failure.diagnosticCode?.substringBefore('~'))
        assertNull(failure.rawHeader)
        assertFalse(failure.message!!.contains(secret))
        assertFalse(failure.diagnosticCode!!.contains(secret))
    }

    @Test fun completeFreshResponseIsIndependentOfAmbiguousInitialPlaceholder() = withService { service ->
        val placeholder = """<table ct="ST"><tbody><tr><td>Loading</td></tr></tbody></table>""".repeat(2)
        val table = service.parseTimetableResponse(placeholder, previous.replace("Old synthetic class", "Fresh synthetic class"))
        assertEquals("Fresh synthetic class", table.items.single().subject)
        assertEquals(DayOfWeek.FRIDAY, table.items.single().dayOfWeek)
        assertEquals("2026학년도", table.year)
        assertEquals("2학기", table.semester)
    }

    @Test fun diagnosticIncludesUnclosedStructureAndKnownLabelsWithoutPrivateValues() = withService { service ->
        val secret = "PRIVATE_SYNTHETIC_ACCOUNT_COURSE_ID"
        val response = """<table ct="ST" id="$secret"><thead><tr><th title="월요일">월요일</th></tr></thead>
            <tbody><tr><td cc="1">$secret"""
        val failure = runCatching { service.parseTimetableResponse(previous, response) }.exceptionOrNull() as TimetableParseException
        val report = requireNotNull(failure.diagnosticCode)
        assertTrue(report.contains("~t0.99.0.1.0.2.1"))
        assertTrue(report.contains("~h0.0.1.0.98.2.2.2.0.1"))
        assertFalse(report.contains(secret))
        assertFalse(report.contains("월요일"))
        assertFalse(report.contains("<"))
        assertFalse(report.contains("id="))
        assertNull(failure.rawHeader)
    }

    @Test fun diagnosticDetailsAreBoundedAcrossLargeAmbiguousPages() = withService { service ->
        val secret = "PRIVATE_SYNTHETIC_COURSE"
        val response = (1..80).joinToString("") {
            """<table ct="ST" id="$secret$it"><thead><tr><th>시간</th><th>월</th></tr></thead>${body(secret)}</table>"""
        }
        val failure = runCatching { service.parseTimetableResponse(previous, response) }.exceptionOrNull() as TimetableParseException
        val report = requireNotNull(failure.diagnosticCode)
        assertEquals(40, Regex("~t").findAll(report).count())
        assertEquals(64, Regex("~h").findAll(report).count())
        assertTrue(report.length <= 4096)
        assertFalse(report.contains(secret))
        assertTrue(report.contains("-H99-"))
    }
}
