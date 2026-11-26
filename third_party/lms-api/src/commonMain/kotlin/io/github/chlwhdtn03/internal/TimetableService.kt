package io.github.chlwhdtn03.internal

import io.github.chlwhdtn03.data.Lms.DayOfWeek
import io.github.chlwhdtn03.data.Lms.Semester
import io.github.chlwhdtn03.data.Lms.Timetable
import io.github.chlwhdtn03.data.Lms.TimetableCell
import io.github.chlwhdtn03.data.Lms.TimetableDayParseFailureReason
import io.github.chlwhdtn03.data.Lms.TimetableParseException
import io.github.chlwhdtn03.decodeHtmlEntities
import io.github.chlwhdtn03.stripHtmlTags

/** 시간표 조회 요청 생성과 HTML 파싱을 담당합니다. */
internal class TimetableService(
    private val webDynpro: WebDynproService,
) {
    suspend fun getTimetable(year: String?, semester: Semester?): Timetable {
        var context = webDynpro.openSession(TIMETABLE_URL, APP_NAME)
        val currentHtml = context.html

        val yearControlId = controlIdForLabel(currentHtml, "학년도")
            ?: htmlTags(currentHtml, "input").mapNotNull { it.htmlAttribute("id") }
                .firstOrNull { it.endsWith(":VIW_MAIN.PERYR") }
            ?: DEFAULT_YEAR_CONTROL_ID
        val semesterControlId = controlIdForLabel(currentHtml, "학기")
            ?: htmlTags(currentHtml, "input").mapNotNull { it.htmlAttribute("id") }
                .firstOrNull { it.endsWith(":VIW_MAIN.PERID") }
            ?: DEFAULT_SEMESTER_CONTROL_ID
        val searchButtonId = htmlTags(currentHtml, "(?:div|button)")
            .filter { it.htmlAttribute("ct") == "B" }.mapNotNull { it.htmlAttribute("id") }
            .firstOrNull { it.endsWith(":VIW_MAIN.BTN_SEARCH") }
            ?: Regex(
            """<(?:div|button)\b[^>]*\bid="([^"]+)"[^>]*ct="B"[^>]*>(?:(?!<(?:div|button)\b).)*?조회""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        ).find(currentHtml)?.groupValues?.get(1)
            ?: Regex("""id="([^"]+:VIW_MAIN\.BTN_SEARCH)"""")
                .find(currentHtml)?.groupValues?.get(1)
            ?: DEFAULT_SEARCH_BUTTON_ID

        val buttonEvent =
            "Button_Press~E002Id~E004$searchButtonId~E003~E002ClientAction~E004submit" +
                "~E005ResponseData~E004delta~E003~E002~E003"
        val focusInfo = webDynpro.escape("""{"sFocussedId":"$searchButtonId"}""")
        val formRequest =
            "Form_Request~E002Id~E004sap.client.SsrClient.form~E005Async~E004false" +
                "~E005FocusInfo~E004$focusInfo~E005Hash~E004~E005DomChanged~E004false" +
                "~E005IsDirty~E004false~E003~E002ResponseData~E004delta~E003~E002~E003"
        val events = if (year != null && semester != null) {
            val yearEvent =
                "ComboBox_Select~E002Id~E004$yearControlId~E005Key~E004$year" +
                    "~E005ByEnter~E004false~E003~E002ClientAction~E004submit" +
                    "~E005ResponseData~E004delta~E003~E002~E003"
            val semesterEvent =
                "ComboBox_Select~E002Id~E004$semesterControlId~E005Key~E004${semester.code}" +
                    "~E005ByEnter~E004false~E003~E002ClientAction~E004submit" +
                    "~E005ResponseData~E004delta~E003~E002~E003"
            listOf(yearEvent, semesterEvent, buttonEvent, formRequest)
        } else {
            listOf(buttonEvent, formRequest)
        }

        context = webDynpro.submitEvents(
            context = context,
            eventQueue = events.joinToString("~E001"),
        )
        return parseTimetableResponse(currentHtml, context.html, year, semester)
    }

    /** A delta may replace only a table body. Reuse labels only through an exact DOM identity;
     * never reuse old course rows or assume that column 1 means Monday.
     */
    internal fun parseTimetableResponse(previousHtml: String, responseHtml: String,
        requestedYear: String? = null, requestedSemester: Semester? = null): Timetable {
        try {
            return parseResponse(previousHtml, responseHtml, requestedYear, requestedSemester)
        } catch (failure: TimetableParseException) {
            fun count(html: String, tag: String) = htmlTags(html, tag).count().coerceAtMost(99)
            val previous = extractTimetableHtml(previousHtml)
            val tableId = htmlTags(previous, "table").firstOrNull()?.htmlAttribute("id")
            val bodyId = htmlTags(previous, "tbody").firstOrNull()?.htmlAttribute("id")
            val sameTable = htmlTags(responseHtml, "table").count { !tableId.isNullOrBlank() && it.htmlAttribute("id") == tableId }.coerceAtMost(99)
            val sameBody = htmlTags(responseHtml, "tbody").count { !bodyId.isNullOrBlank() && it.htmlAttribute("id") == bodyId }.coerceAtMost(99)
            // Fixed labels and bounded counts only: no HTML, identities, subject text or hashes.
            val code = "D1-T${count(responseHtml, "table")}-H${count(responseHtml, "th")}" +
                "-E${count(responseHtml, "thead")}-B${count(responseHtml, "tbody")}" +
                "-P${count(previous, "th")}-I$sameTable-J$sameBody" +
                "-C${failure.columnIndex.takeIf { it in 0..9 } ?: 99}"
            throw TimetableParseException(failure.reason, failure.columnIndex, null,
                "시간표 형식을 해석하지 못했습니다.", diagnosticCode = code)
        }
    }

    private fun parseResponse(previousHtml: String, responseHtml: String,
        requestedYear: String?, requestedSemester: Semester?): Timetable {
        val previous = extractTimetableHtml(previousHtml)
        fun parseMerged(html: String): Timetable {
            val parsed = parseTimetable(html)
            val oldYear = selectedControlValue(previousHtml, "학년도")
            val oldTerm = selectedControlValue(previousHtml, "학기")
            // Retain unchanged controls only if they already match the requested scope.
            // A request for a different year/term cannot borrow the old page's scope.
            val scopeMatches = (requestedYear == null || oldYear in listOf(requestedYear, "${requestedYear}학년도")) &&
                (requestedSemester == null || oldTerm == requestedSemester.nameKor)
            return if (scopeMatches) parsed.copy(year = parsed.year.ifBlank { oldYear },
                semester = parsed.semester.ifBlank { oldTerm }) else parsed
        }
        val previousHead = Regex("""<thead\b[^>]*>[\s\S]*?</thead>""", RegexOption.IGNORE_CASE)
            .find(previous)?.value ?: return parseTimetable(responseHtml)
        val tableId = htmlTags(previous, "table").firstOrNull()?.htmlAttribute("id")
        val bodyId = htmlTags(previous, "tbody").firstOrNull()?.htmlAttribute("id")
        val candidates = Regex("""<table\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(responseHtml)
            .filter { !tableId.isNullOrBlank() && it.value.htmlAttribute("id") == tableId }.toList()
        if (candidates.size == 1) {
            val start = candidates.single().range.first
            val end = findTableEnd(responseHtml, start)
            val table = responseHtml.substring(start, end)
            // An explicit response header, including a blank one, is authoritative.
            if (!Regex("""<(?:thead|th)\b""", RegexOption.IGNORE_CASE).containsMatchIn(table)) {
                val openingEnd = table.indexOf('>') + 1
                return parseMerged(responseHtml.replaceRange(start, end,
                    table.substring(0, openingEnd) + previousHead + table.substring(openingEnd)))
            }
            return parseTimetable(responseHtml)
        }
        // SAP can send the identified tbody without its parent table at all.
        if (candidates.isEmpty() && !bodyId.isNullOrBlank() && !htmlTags(responseHtml, "table").any()) {
            val bodies = Regex("""<tbody\b[^>]*>[\s\S]*?</tbody>""", RegexOption.IGNORE_CASE)
                .findAll(responseHtml).filter {
                    it.value.substringBefore('>').htmlAttribute("id") == bodyId
                }.toList()
            if (bodies.size == 1 && !Regex("""<(?:thead|th)\b""", RegexOption.IGNORE_CASE)
                    .containsMatchIn(bodies.single().value)) {
                // Parse only this update, so unrelated tables cannot contribute course rows.
                return parseMerged("<table ct=\"ST\">$previousHead${bodies.single().value}</table>")
            }
        }
        return parseTimetable(responseHtml)
    }

    fun parseTimetable(html: String): Timetable {
        var year = selectedControlValue(html, "학년도")
        var semester = selectedControlValue(html, "학기")
        if (year.isBlank()) year = htmlTags(html, "input").mapNotNull { it.htmlAttribute("value") }
            .firstOrNull { it.matches(Regex("[1-9][0-9]{3}학년도")) }.orEmpty()
        if (semester.isBlank()) semester = htmlTags(html, "input").mapNotNull { it.htmlAttribute("value") }
            .firstOrNull { it in listOf("1학기", "2학기", "여름학기", "겨울학기") }.orEmpty()

        val tableContent = extractTimetableHtml(html)
        val headersByColumn = extractHeadersByColumn(tableContent)
        if (headersByColumn.isEmpty()) {
            throw TimetableParseException(
                reason = TimetableDayParseFailureReason.MISSING_HEADER,
                columnIndex = -1,
                rawHeader = null,
                message = "시간표 요일 헤더가 누락되었습니다.",
            )
        }

        val bodyStart = tableContent.indexOf("<tbody", ignoreCase = true)
        val body = if (bodyStart != -1) tableContent.substring(bodyStart) else tableContent
        val rowRegex = Regex("""<tr\b[^>]*>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
        val cellRegex = Regex(
            """<td\b([^>]*)>([\s\S]*?)</td>""",
            RegexOption.IGNORE_CASE,
        )
        val cells = mutableListOf<TimetableCell>()

        for (rowMatch in rowRegex.findAll(body)) {
            val rowCells = cellRegex.findAll(rowMatch.groupValues[1]).mapNotNull { cell ->
                cell.groupValues[1].htmlAttribute("cc")?.toIntOrNull()?.let { it to cell.groupValues[2] }
            }.toList()
            if (rowCells.isEmpty()) continue

            val periodText = rowCells.firstOrNull { it.first == 0 }
                ?.second?.stripHtmlTags().orEmpty()
            val periodParts = if (periodText.isBlank()) emptyList() else periodText.split("\n")
            val periodName = periodParts.getOrNull(0).orEmpty()
            val periodTime = periodParts.getOrNull(1).orEmpty()

            for (cellMatch in rowCells) {
                val columnIndex = cellMatch.first
                if (columnIndex == 0) continue

                val cellHtml = cellMatch.second
                if (
                    cellHtml.contains("lsSTEmptyRow") ||
                    cellHtml.contains("비어있음") ||
                    cellHtml.contains("비어 임")
                ) {
                    continue
                }
                val cellText = cellHtml.stripHtmlTags()
                if (cellText.isBlank()) continue
                val lines = cellText.split("\n")
                val subject = lines.getOrNull(0).orEmpty()
                if (subject.isBlank()) continue

                val resolvedDay = resolveDayOfWeek(headersByColumn, columnIndex)

                cells += TimetableCell(
                    dayOfWeek = resolvedDay,
                    period = periodName,
                    periodTime = periodTime,
                    subject = subject,
                    professor = lines.getOrNull(1).orEmpty(),
                    time = lines.getOrNull(2).orEmpty(),
                    classroom = lines.getOrNull(3).orEmpty(),
                )
            }
        }
        return Timetable(year = year, semester = semester, items = cells)
    }

    private fun extractTimetableHtml(html: String): String {
        val tables = Regex("""<table\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(html).toList()
        val monday = Regex("""<th\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(html)
            .firstOrNull { it.value.htmlAttribute("title") in listOf("월", "월요일") }
        val target = if (monday != null) {
            tables.lastOrNull { it.range.first < monday.range.first && it.value.htmlAttribute("ct") == "ST" }
                ?: tables.lastOrNull { it.range.first < monday.range.first }
        } else tables.firstOrNull { it.value.htmlAttribute("ct") == "ST" }
        if (target != null) return html.substring(target.range.first, findTableEnd(html, target.range.first))
        return html
    }

    private fun extractHeadersByColumn(tableContent: String): Map<Int, String> {
        val theadMatch = Regex("""<thead\b[^>]*>([\s\S]*?)</thead>""", RegexOption.IGNORE_CASE)
            .find(tableContent)
        val headerScope = theadMatch?.groupValues?.get(1)
            ?: Regex("""<tr\b[^>]*>(?:(?!</tr)[\s\S])*?<th\b[\s\S]*?</tr>""", RegexOption.IGNORE_CASE)
                .find(tableContent)?.value
            ?: return emptyMap()

        val headerPattern = Regex("""<th\b[^>]*>""", RegexOption.IGNORE_CASE)
        val dataPattern = Regex("""7:'([^']+)'""")
        val textPattern = Regex(
            """<span[^>]*ct="CP"[^>]*>([^<]+)</span>""",
            RegexOption.IGNORE_CASE,
        )

        val headers = headerPattern.findAll(headerScope).map { match ->
            val headerTag = match.value

            val titleValue = headerTag.htmlAttribute("title")?.trim()
            val headerText = if (!titleValue.isNullOrEmpty()) {
                titleValue
            } else {
                val start = match.range.first
                val closeTag = headerScope.indexOf("</th>", start, ignoreCase = true)
                val nextHeader = headerScope.indexOf("<th", match.range.last + 1, ignoreCase = true)
                val end = listOf(closeTag, nextHeader).filter { it != -1 }.minOrNull() ?: headerScope.length
                val fullContent = headerScope.substring(start, end)
                dataPattern.find(fullContent)?.groupValues?.get(1)?.decodeHtmlEntities()?.trim()
                    ?: textPattern.find(fullContent)?.groupValues?.get(1)?.decodeHtmlEntities()?.trim()
                    ?: fullContent.substringAfter(">", "").stripHtmlTags()
            }
            HeaderCell(headerTag.htmlAttribute("cc"), headerText)
        }.toList()
        val aligned = if (hasVerifiedCornerHeader(headers, tableContent)) headers.drop(1) else headers
        val result = linkedMapOf<Int, String>()
        aligned.forEachIndexed { index, header -> result[header.column?.toIntOrNull() ?: index] = header.text }
        return result
    }

    private class HeaderCell(val column: String?, val text: String)

    /** Remove a presentation corner only when the complete body proves that cc=0 is time.
     * Never shift real selector cells, explicit columns, incomplete grids or unknown weekdays.
     */
    private fun hasVerifiedCornerHeader(headers: List<HeaderCell>, table: String): Boolean {
        if (headers.size !in 3..9 || headers.any { it.column != null } ||
            headers[0].text.isNotBlank() || headers[1].text !in TIME_HEADER_LABELS) return false
        val days = headers.drop(2).map { DayOfWeek.fromKoreanName(it.text) }
        if (days != DayOfWeek.entries.take(days.size)) return false
        val bodyStart = table.indexOf("<tbody", ignoreCase = true)
        val body = if (bodyStart >= 0) table.substring(bodyStart) else table
        val cells = Regex("""<td\b([^>]*)>([\s\S]*?)</td>""", RegexOption.IGNORE_CASE)
            .findAll(body).mapNotNull { match ->
                match.groupValues[1].htmlAttribute("cc")?.toIntOrNull()?.let { it to match.groupValues[2] }
            }.toList()
        if (cells.map { it.first }.toSet() != (0 until headers.size - 1).toSet()) return false
        val periods = cells.filter { it.first == 0 }.map {
            it.second.stripHtmlTags().replace('\u00a0', ' ').trim()
        }.filter { it.isNotEmpty() }
        val periodFormat = Regex("""(?:\d{1,2}\s*(?:교시|[A-Za-z])?\s*)?(?:\(?\d{1,2}:\d{2}[\d\s:()~\-–—]*\)?)?""")
        return periods.isNotEmpty() && periods.all { periodFormat.matches(it) }
    }

    private fun resolveDayOfWeek(headersByColumn: Map<Int, String>, columnIndex: Int): DayOfWeek {
        // Detect leading hidden/selection column shift (e.g., col 0="선택", col 1="시간").
        val col0Header = headersByColumn[0]?.trim().orEmpty()
        val timeHeaderCol = headersByColumn.entries.firstOrNull { (col, text) ->
            col > 0 && text.trim() in TIME_HEADER_LABELS
        }?.key
        if (timeHeaderCol != null && col0Header !in TIME_HEADER_LABELS) {
            throw TimetableParseException(
                reason = TimetableDayParseFailureReason.HEADER_COLUMN_MISMATCH,
                columnIndex = columnIndex,
                rawHeader = headersByColumn[columnIndex],
                message = "시간표 열 헤더가 밀려 있습니다(시간 열=$timeHeaderCol, 0번 열='$col0Header').",
            )
        }

        val rawHeader = headersByColumn[columnIndex]?.trim()
        if (rawHeader.isNullOrEmpty()) {
            throw TimetableParseException(
                reason = TimetableDayParseFailureReason.MISSING_HEADER,
                columnIndex = columnIndex,
                rawHeader = rawHeader,
                message = "시간표 요일 헤더가 누락되었습니다(열=$columnIndex).",
            )
        }

        val resolved = DayOfWeek.fromKoreanName(rawHeader)
            ?: throw TimetableParseException(
                reason = TimetableDayParseFailureReason.UNSUPPORTED_HEADER,
                columnIndex = columnIndex,
                rawHeader = rawHeader,
                message = "지원하지 않는 시간표 요일 헤더입니다(열=$columnIndex, 헤더='$rawHeader').",
            )

        val duplicateColumns = headersByColumn.entries
            .filter { (col, text) -> col > 0 && DayOfWeek.fromKoreanName(text) == resolved }
            .map { it.key }
        if (duplicateColumns.size > 1) {
            throw TimetableParseException(
                reason = TimetableDayParseFailureReason.DUPLICATE_HEADER,
                columnIndex = columnIndex,
                rawHeader = rawHeader,
                message = "중복된 시간표 요일 헤더가 감지되었습니다(요일=$resolved, 열=$duplicateColumns).",
            )
        }

        return resolved
    }

    private fun findTableEnd(html: String, tableStart: Int): Int {
        var openCount = 0
        for (match in Regex("""</?table\b""", RegexOption.IGNORE_CASE).findAll(html, tableStart)) {
            if (match.value.startsWith("</", ignoreCase = true)) {
                openCount--
                if (openCount == 0) {
                    return match.range.last + 1
                }
            } else {
                openCount++
            }
        }
        return html.length
    }

    private companion object {
        const val APP_NAME = "ZCMW2102"
        const val ECC_BASE_URL = "https://ecc.ssu.ac.kr:8443"
        const val TIMETABLE_URL = "$ECC_BASE_URL/sap/bc/webdynpro/SAP/$APP_NAME"
        const val DEFAULT_YEAR_CONTROL_ID =
            "ZCMW_PERIOD_RE.ID_0DC742680F42DA9747594D1AE51A0C69:VIW_MAIN.PERYR"
        const val DEFAULT_SEMESTER_CONTROL_ID =
            "ZCMW_PERIOD_RE.ID_0DC742680F42DA9747594D1AE51A0C69:VIW_MAIN.PERID"
        const val DEFAULT_SEARCH_BUTTON_ID = "ZCMW2102.ID_0001:VIW_MAIN.BTN_SEARCH"
        val TIME_HEADER_LABELS = setOf("시간", "교시", "Time")
    }
}
