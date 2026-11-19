package kr.ac.ssu.learningschedule.feature.timetable

import io.github.chlwhdtn03.data.Lms.Subject as ApiSubject
import org.junit.Assert.*
import org.junit.Test
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.timetable.data.mapper.TimetableMapper
import kr.ac.ssu.learningschedule.feature.timetable.data.matching.*
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.*
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*

class CourseMatcherTest {
    private val context = SemesterRequestContext(AuthSession("synthetic-A", 1), 11, 1, "timetable", 1)
    // Hypothetical, source-verified shared key. No deployed TimetableCell provides this key.
    private val key = CourseMatchEvidence("synthetic-verified-offering", "offering-01")
    private val row = TimetableCourseIdentity("합성 과목", "합성 교수", "01", key)
    private val course = LmsCourseIdentity(101, 11, row.name, row.professor, "01", key,
        "https://lms.ssu.ac.kr/courses/101")

    private fun match(row: TimetableCourseIdentity = this.row, courses: List<LmsCourseIdentity> = listOf(course),
        scope: SemesterRequestContext = context) = CourseMatcher.match(context, row, CourseCatalog(scope, courses))

    private fun assertUnlinked(result: CourseMatcher.Resolution, status: CourseMatchStatus) {
        assertEquals(status, result.result.status)
        assertNull(result.course)
        assertNull(result.courseUrl)
    }

    @Test fun verifiedUniqueIdentityMatchesAndPreservesOnlyTheSuppliedUrl() {
        val result = match()
        assertEquals(CourseMatchStatus.MATCHED, result.result.status)
        assertEquals(course.courseUrl, result.courseUrl)
        assertTrue(CourseMatchReason.VERIFIED_SHARED_ID in result.result.reasons)
    }

    @Test fun identicalNamesAndAllAttributesWithoutSharedIdentityStillDoNotMatch() {
        assertUnlinked(match(row.copy(evidence = null), listOf(course.copy(evidence = null))), CourseMatchStatus.UNMATCHED)
        assertUnlinked(match(row.copy(evidence = null)), CourseMatchStatus.UNMATCHED)
        assertUnlinked(match(courses = listOf(course.copy(evidence = null))), CourseMatchStatus.UNMATCHED)
    }

    @Test fun differentSectionsOrProfessorsNeverMergeByNameAndContradictingProofIsInvalid() {
        for (other in listOf(course.copy(section = "02"), course.copy(professor = "다른 합성 교수"))) {
            assertUnlinked(match(row.copy(evidence = null), listOf(other)), CourseMatchStatus.UNMATCHED)
            assertUnlinked(match(courses = listOf(other)), CourseMatchStatus.INVALID)
        }
    }

    @Test fun missingProfessorOrSectionRecordsMissingEvidenceWithoutInventingIt() {
        for (missing in listOf(row.copy(professor = null), row.copy(section = null),
            row.copy(professor = "", section = ""))) {
            val result = match(missing.copy(evidence = null), listOf(course.copy(evidence = null)))
            assertUnlinked(result, CourseMatchStatus.UNMATCHED)
            assertTrue(result.result.reasons.contains(CourseMatchReason.MISSING_SHARED_ID))
        }
        val missing = match(row.copy(evidence = null), listOf(course.copy(professor = null, section = null)))
        assertTrue(CourseMatchReason.MISSING_SECTION in missing.result.reasons)
        assertTrue(CourseMatchReason.MISSING_PROFESSOR in missing.result.reasons)
        // Absence is not a conflict when an independent shared identifier actually exists.
        assertEquals(CourseMatchStatus.MATCHED, match(row.copy(professor = null, section = null)).result.status)
    }

    @Test fun multipleSameNamesAreAmbiguousRegardlessOfOrderAndNoFirstCandidateIsChosen() {
        val other = course.copy(id = 102, section = "02", evidence = null)
        for (values in listOf(listOf(course, other), listOf(other, course))) {
            val result = match(row.copy(evidence = null), values)
            assertUnlinked(result, CourseMatchStatus.AMBIGUOUS)
            assertEquals(2, result.result.candidateCount)
        }
    }

    @Test fun sharedProofDisambiguatesNamesButCollidingProofStaysAmbiguous() {
        assertEquals(CourseMatchStatus.MATCHED,
            match(courses = listOf(course, course.copy(id = 102, section = "02", evidence = null))).result.status)
        assertUnlinked(match(courses = listOf(course, course.copy(id = 102))), CourseMatchStatus.AMBIGUOUS)
    }

    @Test fun timetableOnlyAndLmsOnlyCoursesDoNotCreateOrRemoveSessions() {
        assertUnlinked(match(courses = emptyList()), CourseMatchStatus.UNMATCHED)
        val source = timetable()
        val snapshot = TimetableMapper.map(source, Semester(2026, "2학기"))
        val mapped = CourseMatchingMapper.apply(snapshot, List(2) { row.copy(evidence = null) }, context,
            CourseCatalog(context, listOf(course.copy(name = "LMS에만 있는 합성 과목", evidence = null))))
        assertEquals(2, mapped.observations.size)
        assertEquals(2, mapped.observations.count { it.session != null })
        assertEquals(1, mapped.semester.subjects.size)
        for (observation in mapped.observations) {
            assertEquals(CourseMatchStatus.UNMATCHED, observation.courseMatch!!.status)
            assertNull(observation.subject!!.lmsCourseUrl)
        }
    }

    @Test fun mondayAndWednesdayKeepBothSessionsAndShareOneProvenSubject() {
        val snapshot = TimetableMapper.map(timetable(), Semester(2026, "2학기"))
        val mapped = CourseMatchingMapper.apply(snapshot, listOf(row, row), context, CourseCatalog(context, listOf(course)))
        val monday = mapped.observations[0].session!!
        val wednesday = mapped.observations[1].session!!
        assertSame(monday.subject, wednesday.subject)
        assertNotEquals(monday.dayOfWeek, wednesday.dayOfWeek)
        assertEquals(2, mapped.observations.size)
        assertEquals(course.courseUrl, monday.subject.lmsCourseUrl)
    }

    @Test fun provisionalGroupingCannotSpreadVerifiedLinkToUnprovenSession() {
        val snapshot = TimetableMapper.map(timetable(), Semester(2026, "2학기"))
        val mapped = CourseMatchingMapper.apply(snapshot, listOf(row, row.copy(evidence = null)),
            context, CourseCatalog(context, listOf(course)))
        assertEquals(course.courseUrl, mapped.observations[0].subject!!.lmsCourseUrl)
        assertNull(mapped.observations[1].subject!!.lmsCourseUrl)
        assertNotSame(mapped.observations[0].subject, mapped.observations[1].subject)
    }

    @Test fun reapplyingUncertainOrWrongRowEvidenceClearsExistingLinksAndKeepsSessions() {
        val snapshot = TimetableMapper.map(timetable(), Semester(2026, "2학기"))
        val linked = CourseMatchingMapper.apply(snapshot, listOf(row, row), context, CourseCatalog(context, listOf(course)))
        val unlinked = CourseMatchingMapper.apply(linked,
            listOf(row.copy(evidence = null), row.copy(name = "다른 합성 과목")), context,
            CourseCatalog(context, listOf(course)))
        assertEquals(2, unlinked.observations.count { it.session != null })
        assertTrue(unlinked.observations.all { it.subject!!.lmsCourseUrl == null })
        assertEquals(CourseMatchStatus.INVALID, unlinked.observations[1].courseMatch!!.status)
    }

    @Test fun everyRequestDimensionAndPerCourseTermMustAgree() {
        val scopes = listOf(context.copy(termId = 22), context.copy(selectionGeneration = 2),
            context.copy(session = AuthSession("synthetic-B", 1)),
            context.copy(session = AuthSession("synthetic-A", 2)), context.copy(scope = "other"), context.copy(sequence = 2))
        for (scope in scopes) assertUnlinked(match(scope = scope), CourseMatchStatus.INVALID)
        assertUnlinked(match(courses = listOf(course.copy(termId = 22))), CourseMatchStatus.INVALID)
        assertUnlinked(match(courses = listOf(course.copy(termId = null))), CourseMatchStatus.INVALID)
    }

    @Test fun missingDuplicateAndMismatchedIdsAreNeverRepaired() {
        for (id in listOf(null, 0, -1)) {
            assertUnlinked(match(courses = listOf(course.copy(id = id))), CourseMatchStatus.INVALID)
        }
        assertUnlinked(match(courses = listOf(course, course)), CourseMatchStatus.INVALID)
        assertUnlinked(match(courses = listOf(course.copy(evidence = key.copy(value = "other")))), CourseMatchStatus.UNMATCHED)
        assertUnlinked(match(row.copy(evidence = key.copy(namespace = ""))), CourseMatchStatus.INVALID)
        assertUnlinked(match(courses = listOf(course.copy(evidence = key.copy(value = "")))), CourseMatchStatus.INVALID)
    }

    @Test fun invalidNamesAreExplicitAndUnavailableCatalogIsNotAnEmptySuccess() {
        for (name in listOf(null, "", " ")) {
            assertUnlinked(match(row.copy(name = name)), CourseMatchStatus.INVALID)
            assertUnlinked(match(courses = listOf(course.copy(name = name))), CourseMatchStatus.INVALID)
        }
        val result = CourseMatcher.match(context, row, CourseCatalog(context,
            availability = CourseCatalogAvailability.UNAVAILABLE))
        assertUnlinked(result, CourseMatchStatus.UNMATCHED)
        assertTrue(CourseMatchReason.CATALOG_UNAVAILABLE in result.result.reasons)
    }

    @Test fun missingOrUnsafeUrlsDoNotUndoIdentityButNeverAttachALink() {
        val urls = listOf(null, "", " https://lms.ssu.ac.kr/courses/101", "/courses/101", "javascript:alert(1)",
            "http://lms.ssu.ac.kr/courses/101", "https://other.invalid/courses/101",
            "https://lms.ssu.ac.kr/courses/102", "https://lms.ssu.ac.kr/courses/101?token=synthetic",
            "https://synthetic@lms.ssu.ac.kr/courses/101", "https://lms.ssu.ac.kr/courses/101#synthetic",
            "https://lms.ssu.ac.kr:443/courses/101", "https://lms.ssu.ac.kr/courses/%31%30%31")
        for (url in urls) {
            val result = match(courses = listOf(course.copy(courseUrl = url)))
            assertEquals(CourseMatchStatus.MATCHED, result.result.status)
            assertNull(result.courseUrl)
        }
        assertNull(match(row.copy(evidence = null)).courseUrl)
    }

    @Test fun deployedLmsDtoDoesNotAcquireInventedFields() {
        val api = ApiSubject(101, 11, "합성 학기", "합성 과목", "합성 교수", 3,
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        val mapped = LmsCourseIdentityMapper.fromApi(api)
        assertEquals(101, mapped.id)
        assertEquals(11, mapped.termId)
        assertEquals(api.professor, mapped.professor)
        assertNull(mapped.section)
        assertNull(mapped.evidence)
        assertNull(mapped.courseUrl)
    }

    private fun timetable(): RemoteTimetable = RemoteTimetable("2026", "2학기", listOf(
        RemoteTimetableCell("MONDAY", "1", null, row.name, row.professor, "09:00-10:00", "합성 강의실"),
        RemoteTimetableCell("WEDNESDAY", "1", null, row.name, row.professor, "09:00-10:00", "합성 강의실")))
}
