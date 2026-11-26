package kr.ac.ssu.learningschedule.feature.timetable

import io.github.chlwhdtn03.LmsApi
import io.github.chlwhdtn03.LmsLoginResult
import io.github.chlwhdtn03.LmsTermsResult
import io.github.chlwhdtn03.LmsTimetableResult
import io.github.chlwhdtn03.data.Lms.DayOfWeek as ApiDayOfWeek
import io.github.chlwhdtn03.data.Lms.Semester as ApiSemester
import io.github.chlwhdtn03.data.Lms.Timetable
import java.lang.reflect.InvocationTargetException
import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.integration.lms.LmsGateway
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthState
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository
import kr.ac.ssu.learningschedule.feature.timetable.data.mapper.TimetableMapper
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.LmsTimetableRemoteDataSource
import kr.ac.ssu.learningschedule.feature.timetable.data.repository.TimetableRepositoryImpl
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableStatus
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * LMS-API 시간표 요일 파서(D1~D4, 월~일, 복수 요일, 반복/겹침, 원본 행 누락) 및
 * 앱 원격/매퍼/저장소/캐시 회귀 검증 테스트.
 */
class LmsTimetableParserTest {

    private fun cornerFixture(selectorCells: Boolean = false, courseInPeriodColumn: Boolean = false,
        omitSaturdayCells: Boolean = false, explicitShiftedHeaders: Boolean = false): String {
        val titles = listOf("", "시간", "월", "화", "수", "목", "금", "토")
        val headers = titles.mapIndexed { index, title ->
            val column = if (explicitShiftedHeaders) "cc=\"$index\"" else ""
            "<th $column title=\"$title\">$title</th>"
        }.joinToString("")
        val counts = listOf(4, 4, 4, 2, 1, 0)
        val rows = (1..10).joinToString("") { period ->
            buildString {
                append("<tr>")
                if (selectorCells) append("<td cc=\"0\"><input type=\"checkbox\"></td>")
                val periodColumn = if (selectorCells) 1 else 0
                val periodText = if (courseInPeriodColumn) "Synthetic course<br>Synthetic instructor" else "$period 교시<br>(09:00-09:50)"
                append("<td cc=\"$periodColumn\">$periodText</td>")
                counts.forEachIndexed { day, count ->
                    if (omitSaturdayCells && day == 5) return@forEachIndexed
                    val column = day + periodColumn + 1
                    val text = if (period <= count) "Synthetic-$day-$period<br>Synthetic instructor<br>09:00-09:50<br>Synthetic room" else ""
                    append("<td cc=\"$column\">$text</td>")
                }
                append("</tr>")
            }
        }
        return wrapTable(headers, rows)
    }

    @Test fun verifiedBlankCornerPreservesAllFifteenSyntheticSessionsAndTheirDays() {
        val parsed = invokeParseTimetable(cornerFixture())
        assertEquals(15, parsed.items.size)
        val expected = mapOf(ApiDayOfWeek.MONDAY to 4, ApiDayOfWeek.TUESDAY to 4,
            ApiDayOfWeek.WEDNESDAY to 4, ApiDayOfWeek.THURSDAY to 2, ApiDayOfWeek.FRIDAY to 1)
        assertEquals(expected, parsed.items.groupingBy { it.dayOfWeek }.eachCount())
        for (cell in parsed.items) {
            val sourceDay = cell.subject.split('-')[1].toInt()
            assertEquals(ApiDayOfWeek.entries[sourceDay], cell.dayOfWeek)
        }
    }

    @Test fun blankCornerNeverShiftsARealSelectorColumnOrIncompleteGrid() {
        for (html in listOf(cornerFixture(selectorCells = true), cornerFixture(courseInPeriodColumn = true),
            cornerFixture(omitSaturdayCells = true), cornerFixture(explicitShiftedHeaders = true))) {
            assertParseFailsWithReason(html, "HEADER_COLUMN_MISMATCH")
        }
    }

    @Test fun singleQuotedAndSpacedTableAttributesPreserveDayAndSourceScope() {
        val parsed = invokeParseTimetable("""
            <label for = 'year[1]'>학년도</label><input value = '2026학년도' id = 'year[1]'>
            <label for = 'term[1]'>학기</label><input value = '2학기' id = 'term[1]'>
            <table ct = 'ST'><thead><tr>
            <th cc = '0' title = '시간'>시간</th><th cc = '1' title = '월'>월</th>
            </tr></thead><tbody><tr><td cc = '0'>1교시<br>09:00-09:50</td>
            <td cc = '1'>Synthetic course<br>Synthetic teacher<br>09:00-09:50<br>Synthetic room</td>
            </tr></tbody></table>
        """.trimIndent())
        assertEquals("2026학년도", parsed.year)
        assertEquals("2학기", parsed.semester)
        assertEquals(1, parsed.items.size)
        assertEquals(ApiDayOfWeek.MONDAY, parsed.items.single().dayOfWeek)
    }

    private fun invokeParseTimetable(html: String): Timetable {
        val field = LmsApi::class.java.getDeclaredField("timetableService")
        field.isAccessible = true
        val service = requireNotNull(field.get(LmsApi))
        val method = service.javaClass.getMethod("parseTimetable", String::class.java)
        return try {
            method.invoke(service, html) as Timetable
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }

    private fun assertParseFailsWithReason(html: String, expectedReason: String) {
        try {
            val result = invokeParseTimetable(html)
            fail("Expected TimetableParseException($expectedReason), but succeeded with ${result.items}")
        } catch (e: Throwable) {
            assertEquals("io.github.chlwhdtn03.data.Lms.TimetableParseException", e.javaClass.name)
            val reason = e.javaClass.getMethod("getReason").invoke(e)?.toString()
            assertEquals(expectedReason, reason)
        }
    }

    private fun wrapTable(
        headersHtml: String,
        bodyRowsHtml: String,
        prefixHtml: String = "",
        tableAttrs: String = """ct="ST"""",
    ): String = """
        <html><body>
        <label for="yr">학년도</label><input id="yr" value="2026학년도" />
        <label for="tm">학기</label><input id="tm" value="2학기" />
        $prefixHtml
        <table $tableAttrs>
            <thead><tr>$headersHtml</tr></thead>
            <tbody>$bodyRowsHtml</tbody>
        </table>
        </body></html>
    """.trimIndent()

    // --- D2: fromKoreanName 정상(월~일) 및 공백/잘못된/복수 요일 ---

    @Test
    fun d2_fromKoreanNameSupportsAllSevenDaysAndRejectsBlankInvalidOrMultiDay() {
        val fullNames = listOf(
            "월요일" to ApiDayOfWeek.MONDAY,
            "화요일" to ApiDayOfWeek.TUESDAY,
            "수요일" to ApiDayOfWeek.WEDNESDAY,
            "목요일" to ApiDayOfWeek.THURSDAY,
            "금요일" to ApiDayOfWeek.FRIDAY,
            "토요일" to ApiDayOfWeek.SATURDAY,
            "일요일" to ApiDayOfWeek.SUNDAY,
        )
        val shortNames = listOf(
            "월" to ApiDayOfWeek.MONDAY,
            "화" to ApiDayOfWeek.TUESDAY,
            "수" to ApiDayOfWeek.WEDNESDAY,
            "목" to ApiDayOfWeek.THURSDAY,
            "금" to ApiDayOfWeek.FRIDAY,
            "토" to ApiDayOfWeek.SATURDAY,
            "일" to ApiDayOfWeek.SUNDAY,
        )
        for ((input, expected) in fullNames + shortNames) {
            assertEquals("Expected $expected for '$input'", expected, ApiDayOfWeek.fromKoreanName(input))
            assertEquals("Expected $expected for padded '$input'", expected, ApiDayOfWeek.fromKoreanName("  $input  "))
        }

        val invalidInputs = listOf(
            "",
            "   ",
            "\t\n",
            "월요",
            "시간",
            "알 수 없음",
            "Friday",
            "FRI",
            "금(Fri)",
            "월/수",
            "월화",
            "월요일/수요일",
            "월요일, 수요일",
            "비고",
        )
        for (invalid in invalidInputs) {
            assertNull("Expected null for '$invalid'", ApiDayOfWeek.fromKoreanName(invalid))
        }
    }

    // --- 정상 월~일, 다중 요일 반복 수업, 겹침 ---

    @Test
    fun parsesAllSevenDaysRepeatedClassesAndOverlapsAccurately() {
        val headers = """
            <th role="columnheader" title="시간">시간</th>
            <th role="columnheader" title="월요일">월요일</th>
            <th role="columnheader" title="화요일">화요일</th>
            <th role="columnheader" title="수요일">수요일</th>
            <th role="columnheader" title="목요일">목요일</th>
            <th role="columnheader" title="금요일">금요일</th>
            <th role="columnheader" title="토요일">토요일</th>
            <th role="columnheader" title="일요일">일요일</th>
        """.trimIndent()
        val rows = """
            <tr>
                <td cc="0">1교시<br>(09:00-09:50)</td>
                <td cc="1">합성알고리즘<br>교수갑<br>09:00-10:15<br>정보관 101</td>
                <td cc="2">합성네트워크<br>교수을<br>09:00-10:15<br>정보관 102</td>
                <td cc="3">합성알고리즘<br>교수갑<br>09:00-10:15<br>정보관 101</td>
                <td cc="4">합성운영체제<br>교수병<br>09:00-10:15<br>정보관 103</td>
                <td cc="5">합성데이터베이스<br>교수정<br>09:00-10:15<br>정보관 104</td>
                <td cc="6">합성토요특강<br>교수무<br>10:00-12:00<br>형남관 201</td>
                <td cc="7">합성일요세미나<br>교수기<br>13:00-15:00<br>형남관 202</td>
            </tr>
            <tr>
                <td cc="0">2교시<br>(10:00-10:50)</td>
                <td cc="1">합성겹침수업<br>교수경<br>09:30-10:45<br>정보관 105</td>
            </tr>
        """.trimIndent()

        val parsed = invokeParseTimetable(wrapTable(headers, rows))
        assertEquals("2026학년도", parsed.year)
        assertEquals("2학기", parsed.semester)
        assertEquals(8, parsed.items.size)
        assertEquals(
            listOf(
                ApiDayOfWeek.MONDAY,
                ApiDayOfWeek.TUESDAY,
                ApiDayOfWeek.WEDNESDAY,
                ApiDayOfWeek.THURSDAY,
                ApiDayOfWeek.FRIDAY,
                ApiDayOfWeek.SATURDAY,
                ApiDayOfWeek.SUNDAY,
                ApiDayOfWeek.MONDAY,
            ),
            parsed.items.map { it.dayOfWeek }
        )

        val remote = LmsTimetableRemoteDataSource(NoopGateway) { true }
            .fromApi(LmsTimetableResult(success = true, timetable = parsed))
        assertNull(remote.failure)
        val snapshot = TimetableMapper.map(remote.timetable!!, Semester(2026, "2학기"))
        assertEquals(8, snapshot.observations.size)
        assertEquals(8, snapshot.observations.mapNotNull { it.session }.size)
        // 동일 과목 월/수 반복은 같은 Subject 객체로 그룹화, 다른 과목은 분리
        assertTrue(snapshot.observations[0].subject === snapshot.observations[2].subject)
        assertEquals(DayOfWeek.SUNDAY, snapshot.observations[6].session!!.dayOfWeek)
        assertEquals(LocalTime.of(13, 0), snapshot.observations[6].session!!.startTime)
    }

    // --- D1: 헤더 누락, 공백 헤더, cc >= 8 범위 초과, 미지원/복수 헤더 ---

    @Test
    fun d1_missingHeaderBlankHeaderAndOutOfRangeColumnNeverFallbackToMonday() {
        val row = """
            <tr>
                <td cc="0">1교시<br>(09:00-09:50)</td>
                <td cc="5">금요수업<br>교수갑<br>10:30-11:45<br>정보관 101</td>
            </tr>
        """.trimIndent()

        // 1) thead 전체 누락
        val noThead = """
            <html><body>
            <label for="yr">학년도</label><input id="yr" value="2026학년도" />
            <label for="tm">학기</label><input id="tm" value="2학기" />
            <table ct="ST"><tbody>$row</tbody></table>
            </body></html>
        """.trimIndent()
        assertParseFailsWithReason(noThead, "MISSING_HEADER")

        // 2) 금요일 헤더만 공백
        val blankFriday = wrapTable(
            """
                <th role="columnheader" title="시간">시간</th>
                <th role="columnheader" title="월요일">월요일</th>
                <th role="columnheader" title="화요일">화요일</th>
                <th role="columnheader" title="수요일">수요일</th>
                <th role="columnheader" title="목요일">목요일</th>
                <th role="columnheader">   </th>
            """.trimIndent(),
            row
        )
        assertParseFailsWithReason(blankFriday, "MISSING_HEADER")

        // 3) 범위 초과 cc="8"
        val outOfRange = wrapTable(
            """<th role="columnheader" title="시간">시간</th><th role="columnheader" title="월요일">월요일</th>""",
            """<tr><td cc="0">1교시<br>(09:00-09:50)</td><td cc="8">범위초과수업<br>교수갑<br>10:30-11:45<br>정보관 101</td></tr>"""
        )
        assertParseFailsWithReason(outOfRange, "MISSING_HEADER")
    }

    @Test
    fun d1_unsupportedEnglishMixedAndMultiDayHeadersFailExplicitly() {
        val row = """<tr><td cc="0">1교시<br>(09:00-09:50)</td><td cc="5">금요수업<br>교수갑<br>10:30-11:45<br>정보관 101</td></tr>"""

        for (badHeader in listOf("Friday", "금(Fri)", "월/수", "월요일/수요일")) {
            val html = wrapTable(
                """
                    <th role="columnheader" title="시간">시간</th>
                    <th role="columnheader" title="월요일">월요일</th>
                    <th role="columnheader" title="화요일">화요일</th>
                    <th role="columnheader" title="수요일">수요일</th>
                    <th role="columnheader" title="목요일">목요일</th>
                    <th role="columnheader" title="$badHeader">$badHeader</th>
                """.trimIndent(),
                row
            )
            assertParseFailsWithReason(html, "UNSUPPORTED_HEADER")
        }
    }

    // --- D3: 동일 <th role="columnheader"> indexOf 버그, 0번 열 role 누락, 선행 테이블, 숨김 열, 중복 헤더 ---

    @Test
    fun d3_identicalHeaderTagsWithoutTitleAndMissingRoleOnTimeColumnAndPrecedingTable() {
        val row = """
            <tr>
                <td cc="0">1교시<br>(09:00-09:50)</td>
                <td cc="1">월요수업<br>교수갑<br>09:00-10:15<br>정보관 101</td>
                <td cc="3">수요수업<br>교수을<br>09:00-10:15<br>정보관 102</td>
                <td cc="5">금요수업<br>교수병<br>09:00-10:15<br>정보관 103</td>
            </tr>
        """.trimIndent()

        // 1) 동일 여는 태그 <th role="columnheader"> (title 없음) -> indexOf 버그 수정 확인
        val identicalTags = wrapTable(
            """
                <th role="columnheader"><span ct="CP">시간</span></th>
                <th role="columnheader"><span ct="CP">월요일</span></th>
                <th role="columnheader"><span ct="CP">화요일</span></th>
                <th role="columnheader"><span ct="CP">수요일</span></th>
                <th role="columnheader"><span ct="CP">목요일</span></th>
                <th role="columnheader"><span ct="CP">금요일</span></th>
            """.trimIndent(),
            row
        )
        val parsedIdentical = invokeParseTimetable(identicalTags)
        assertEquals(
            listOf(ApiDayOfWeek.MONDAY, ApiDayOfWeek.WEDNESDAY, ApiDayOfWeek.FRIDAY),
            parsedIdentical.items.map { it.dayOfWeek }
        )

        // 2) 0번 열에 role="columnheader" 누락 -> +1 밀림 방지
        val missingRole0 = wrapTable(
            """
                <th>시간</th>
                <th role="columnheader" title="월요일">월요일</th>
                <th role="columnheader" title="화요일">화요일</th>
                <th role="columnheader" title="수요일">수요일</th>
                <th role="columnheader" title="목요일">목요일</th>
                <th role="columnheader" title="금요일">금요일</th>
            """.trimIndent(),
            row
        )
        val parsedMissingRole = invokeParseTimetable(missingRole0)
        assertEquals(
            listOf(ApiDayOfWeek.MONDAY, ApiDayOfWeek.WEDNESDAY, ApiDayOfWeek.FRIDAY),
            parsedMissingRole.items.map { it.dayOfWeek }
        )

        // 3) title="월요일" 부재 + 선행 테이블 존재 -> SmartTable(ct="ST") 절단으로 선행 헤더 혼입 차단
        val precedingTable = """
            <table><thead><tr>
                <th role="columnheader" title="번호">번호</th>
                <th role="columnheader" title="구분">구분</th>
            </tr></thead></table>
        """.trimIndent()
        val parsedPreceding = invokeParseTimetable(
            wrapTable(
                """
                    <th role="columnheader"><span ct="CP">시간</span></th>
                    <th role="columnheader"><span ct="CP">월요일</span></th>
                    <th role="columnheader"><span ct="CP">화요일</span></th>
                    <th role="columnheader"><span ct="CP">수요일</span></th>
                    <th role="columnheader"><span ct="CP">목요일</span></th>
                    <th role="columnheader"><span ct="CP">금요일</span></th>
                """.trimIndent(),
                row,
                prefixHtml = precedingTable
            )
        )
        assertEquals(
            listOf(ApiDayOfWeek.MONDAY, ApiDayOfWeek.WEDNESDAY, ApiDayOfWeek.FRIDAY),
            parsedPreceding.items.map { it.dayOfWeek }
        )
    }

    @Test
    fun d3_leadingSelectionColumnShiftAndDuplicateDayHeadersFailExplicitly() {
        val row = """<tr><td cc="0">1교시<br>(09:00-09:50)</td><td cc="2">수업<br>교수갑<br>10:30-11:45<br>정보관 101</td></tr>"""

        // 1) 선행 숨김/선택 열 존재
        val shifted = wrapTable(
            """
                <th role="columnheader" title="선택">선택</th>
                <th role="columnheader" title="시간">시간</th>
                <th role="columnheader" title="월요일">월요일</th>
                <th role="columnheader" title="화요일">화요일</th>
            """.trimIndent(),
            row
        )
        assertParseFailsWithReason(shifted, "HEADER_COLUMN_MISMATCH")

        // 2) 중복 요일 헤더
        val duplicate = wrapTable(
            """
                <th role="columnheader" title="시간">시간</th>
                <th role="columnheader" title="월요일">월요일</th>
                <th role="columnheader" title="월요일">월요일</th>
            """.trimIndent(),
            row
        )
        assertParseFailsWithReason(duplicate, "DUPLICATE_HEADER")
    }

    // --- R3: cc="0" 교시 셀 누락/공백 행의 침묵 탈락 방지 및 불완전 셀 보존 ---

    @Test
    fun r3_rowsWithoutPeriodCellOrWithIncompleteFieldsAreNotSilentlyDropped() {
        val headers = """
            <th role="columnheader" title="시간">시간</th>
            <th role="columnheader" title="월요일">월요일</th>
            <th role="columnheader" title="금요일">금요일</th>
        """.trimIndent()
        val rows = """
            <tr>
                <td cc="0">1교시<br>(09:00-09:50)</td>
                <td cc="1">정상월요수업<br>교수갑<br>09:00-10:15<br>정보관 101</td>
            </tr>
            <tr>
                <td cc="2">병합행금요수업<br>교수을<br>10:30-11:45<br>정보관 202</td>
            </tr>
            <tr>
                <td cc="0">   </td>
                <td cc="2">공백교시금요수업<br>교수병<br>미정<br>정보관 303</td>
            </tr>
            <tr>
                <td cc="0">   </td>
                <td cc="1" class="lsSTEmptyRow">비어있음</td>
            </tr>
        """.trimIndent()

        val parsed = invokeParseTimetable(wrapTable(headers, rows))
        assertEquals(3, parsed.items.size)
        assertEquals(ApiDayOfWeek.MONDAY, parsed.items[0].dayOfWeek)
        assertEquals("1교시", parsed.items[0].period)

        // cc="0" 누락 행: 침묵 탈락하지 않고 교시는 빈 문자열(비추정)로 보존
        assertEquals(ApiDayOfWeek.FRIDAY, parsed.items[1].dayOfWeek)
        assertEquals("병합행금요수업", parsed.items[1].subject)
        assertEquals("", parsed.items[1].period)
        assertEquals("", parsed.items[1].periodTime)

        // cc="0" 공백 + time="미정" 행: 파서에서 보존되고 앱 매퍼에서 session=null 불완전 관찰값으로 격리
        assertEquals(ApiDayOfWeek.FRIDAY, parsed.items[2].dayOfWeek)
        assertEquals("공백교시금요수업", parsed.items[2].subject)

        val remote = LmsTimetableRemoteDataSource(NoopGateway) { true }
            .fromApi(LmsTimetableResult(success = true, timetable = parsed))
        val snapshot = TimetableMapper.map(remote.timetable!!, Semester(2026, "2학기"))
        assertEquals(3, snapshot.observations.size)
        assertNotNull(snapshot.observations[0].session)
        assertNotNull(snapshot.observations[1].session)
        assertEquals(DayOfWeek.FRIDAY, snapshot.observations[1].session!!.dayOfWeek)
        assertNull(snapshot.observations[2].session)
        assertEquals(DayOfWeek.FRIDAY, snapshot.observations[2].day)
    }

    // --- D4 + 앱 저장소 회귀: 파싱 예외 시 기존 정상 캐시 보존 및 오염 데이터 차단 ---

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun d4_parseFailurePreservesExistingCacheAndNeverPersistsFallbackMonday() = runTest {
        val semester = Semester(2026, "2학기")
        val option = SemesterOption(50, "2026-2학기", "2026-09-01T00:00:00Z", "2026-12-20T00:00:00Z", semester)
        val session = AuthSession("20260001", 1L)
        val auth = FakeAuthRepository(session)
        val semesters = FakeSemesterRepository(session, option)
        val cache = MemoryTimetableCache()

        var nextHtml = wrapTable(
            """<th role="columnheader" title="시간">시간</th><th role="columnheader" title="금요일">금요일</th>""",
            """<tr><td cc="0">1교시<br>(09:00-09:50)</td><td cc="1">정상금요수업<br>교수갑<br>10:30-11:45<br>정보관 101</td></tr>"""
        )
        val gateway = object : LmsGateway {
            override fun login(id: String, password: String, completion: (LmsLoginResult) -> Unit) = error("unused")
            override fun logout(completion: (Boolean) -> Unit) = error("unused")
            override fun terms(completion: (LmsTermsResult) -> Unit) = error("unused")
            override fun timetable(
                year: String,
                term: ApiSemester,
                isAuthorized: () -> Boolean,
                completion: (LmsTimetableResult) -> Unit
            ) {
                val result = try {
                    LmsTimetableResult(success = true, timetable = invokeParseTimetable(nextHtml))
                } catch (t: Throwable) {
                    LmsTimetableResult(success = false, errorMessage = t.message)
                }
                completion(result)
            }
        }

        val repo = TimetableRepositoryImpl(
            auth = auth,
            semesters = semesters,
            source = LmsTimetableRemoteDataSource(gateway) { true },
            scope = backgroundScope,
            cache = cache
        )

        // 1차 정상 수집: 금요일 수업 저장
        repo.refresh()
        advanceUntilIdle()
        assertEquals(TimetableStatus.READY, repo.state.value.status)
        assertEquals(DayOfWeek.FRIDAY, repo.state.value.snapshot!!.observations.single().session!!.dayOfWeek)

        // 2차 비정상 헤더(영문 Friday) 수신: SERVICE 실패, 기존 금요일 캐시 보존, MONDAY 오염 없음
        nextHtml = wrapTable(
            """<th role="columnheader" title="Time">Time</th><th role="columnheader" title="Friday">Friday</th>""",
            """<tr><td cc="0">1교시<br>(09:00-09:50)</td><td cc="1">금요수업<br>교수갑<br>10:30-11:45<br>정보관 101</td></tr>"""
        )
        repo.refresh()
        advanceUntilIdle()
        assertEquals(TimetableStatus.FAILED, repo.state.value.status)
        assertEquals(TimetableFailure.SERVICE, repo.state.value.failure)
        assertEquals(DayOfWeek.FRIDAY, repo.state.value.snapshot!!.observations.single().session!!.dayOfWeek)
    }

    private object NoopGateway : LmsGateway {
        override fun login(id: String, password: String, completion: (LmsLoginResult) -> Unit) = error("unused")
        override fun logout(completion: (Boolean) -> Unit) = error("unused")
        override fun terms(completion: (LmsTermsResult) -> Unit) = error("unused")
        override fun timetable(year: String, term: ApiSemester, isAuthorized: () -> Boolean, completion: (LmsTimetableResult) -> Unit) = error("unused")
    }

    private class FakeAuthRepository(session: AuthSession) : AuthRepository {
        override val state = MutableStateFlow(AuthState(session = session))
        override fun login(studentNumber: String, password: String) = error("unused")
        override fun logout() {}
        override fun expire(expectedGeneration: Long) {}
    }

    private class FakeSemesterRepository(
        private val session: AuthSession,
        private val option: SemesterOption
    ) : SemesterRepository {
        override val state = MutableStateFlow(
            SemesterSelectionState(session = session, selected = option, selectionGeneration = 1L)
        )
        private var seq = 0L
        override suspend fun bindTimetableSemester(expected: SemesterSelectionState, semester: Semester) {}
        override suspend fun refresh() {}
        override suspend fun select(option: SemesterOption) {}
        override suspend fun beginRequest(scope: String): SemesterRequestContext =
            SemesterRequestContext(session, option.lmsTermId, 1L, scope, ++seq)
        override suspend fun commitIfCurrent(context: SemesterRequestContext, commit: suspend () -> Unit): Boolean {
            commit()
            return true
        }
    }
}
