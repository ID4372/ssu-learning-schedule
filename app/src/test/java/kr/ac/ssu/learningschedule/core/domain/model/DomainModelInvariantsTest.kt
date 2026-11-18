package kr.ac.ssu.learningschedule.core.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * 확정 7개 도메인 클래스([Student], [Semester], [Subject], [ClassSession], [LearningItem], [NoticeCategory], [Notice])의
 * 생성, 다중성, 경계 사례, 불변식, 동일성·비순환 참조 정책을 검증하는 단위 테스트.
 */
class DomainModelInvariantsTest {

    @Test
    fun createsAllSevenDomainClassesAndPreservesAttributesAndAssociations() {
        val subject = Subject(
            nameAndSection = "소프트웨어공학 (01분반)",
            lmsCourseUrl = "https://canvas.ssu.ac.kr/courses/101"
        )
        val semester = Semester(
            academicYear = 2026,
            term = "2학기",
            subjects = listOf(subject)
        )
        val student = Student(
            studentNumber = "20260001",
            emailAddress = "student@soongsil.ac.kr",
            semesters = listOf(semester)
        )
        val classSession = ClassSession(
            subject = subject,
            dayOfWeek = DayOfWeek.TUESDAY,
            classroom = "정보과학관 21201",
            startTime = LocalTime.of(10, 30),
            endTime = LocalTime.of(11, 45)
        )
        val dueInstant = Instant.parse("2026-11-25T14:59:00Z")
        val learningItem = LearningItem(
            subject = subject,
            title = "M0.3 도메인 설계 과제",
            itemType = LearningItemType.ASSIGNMENT,
            dueAt = dueInstant,
            lmsItemUrl = "https://canvas.ssu.ac.kr/courses/101/assignments/501",
            classSession = classSession
        )
        val academicCategory = NoticeCategory(name = "학사")
        val notice = Notice(
            title = "2026학년도 2학기 기말고사 일정 안내",
            postedDate = LocalDate.of(2026, 11, 15),
            dueAt = dueInstant,
            source = "숭실대학교 학사공지",
            originalUrl = "https://scatch.ssu.ac.kr/notice/1001",
            categories = setOf(academicCategory)
        )

        assertEquals("20260001", student.studentNumber)
        assertEquals("student@soongsil.ac.kr", student.emailAddress)
        assertEquals(1, student.semesters.size)
        assertEquals(2026, semester.academicYear)
        assertEquals("2학기", semester.term)
        assertSame(subject, semester.subjects.single())
        assertEquals("소프트웨어공학 (01분반)", subject.nameAndSection)
        assertEquals("https://canvas.ssu.ac.kr/courses/101", subject.lmsCourseUrl)
        assertSame(subject, classSession.subject)
        assertEquals(DayOfWeek.TUESDAY, classSession.dayOfWeek)
        assertEquals("정보과학관 21201", classSession.classroom)
        assertEquals(LocalTime.of(10, 30), classSession.startTime)
        assertEquals(LocalTime.of(11, 45), classSession.endTime)
        assertSame(subject, learningItem.subject)
        assertEquals("M0.3 도메인 설계 과제", learningItem.title)
        assertEquals(LearningItemType.ASSIGNMENT, learningItem.itemType)
        assertEquals(dueInstant, learningItem.dueAt)
        assertEquals("https://canvas.ssu.ac.kr/courses/101/assignments/501", learningItem.lmsItemUrl)
        assertSame(classSession, learningItem.classSession)
        assertEquals("학사", academicCategory.name)
        assertEquals("2026학년도 2학기 기말고사 일정 안내", notice.title)
        assertEquals(LocalDate.of(2026, 11, 15), notice.postedDate)
        assertEquals(dueInstant, notice.dueAt)
        assertEquals("숭실대학교 학사공지", notice.source)
        assertEquals("https://scatch.ssu.ac.kr/notice/1001", notice.originalUrl)
        assertTrue(notice.categories.contains(academicCategory))
    }

    @Test
    fun studentRequiresAtLeastOneSemesterAndRejectsEmptySemesterList() {
        val semester1 = Semester(academicYear = 2026, term = "1학기")
        val semester2 = Semester(academicYear = 2026, term = "2학기")
        val studentWithMultipleSemesters = Student(
            studentNumber = "20260001",
            emailAddress = "student@soongsil.ac.kr",
            semesters = listOf(semester1, semester2)
        )
        assertEquals(2, studentWithMultipleSemesters.semesters.size)

        assertThrowsIllegalArgument {
            Student(
                studentNumber = "20260001",
                emailAddress = "student@soongsil.ac.kr",
                semesters = emptyList()
            )
        }
    }

    @Test
    fun semesterAllowsBothEmptySubjectListAndMultipleSubjects() {
        val emptySemester = Semester(
            academicYear = 2026,
            term = "여름학기",
            subjects = emptyList()
        )
        assertTrue(emptySemester.subjects.isEmpty())

        val subject1 = Subject(nameAndSection = "운영체제 (01분반)")
        val subject2 = Subject(nameAndSection = "컴퓨터네트워크 (02분반)")
        val populatedSemester = Semester(
            academicYear = 2026,
            term = "2학기",
            subjects = listOf(subject1, subject2)
        )
        assertEquals(2, populatedSemester.subjects.size)
    }

    @Test
    fun classSessionRequiresStartTimeStrictlyBeforeEndTime() {
        val subject = Subject(nameAndSection = "알고리즘 (01분반)")

        assertThrowsIllegalArgument {
            ClassSession(
                subject = subject,
                dayOfWeek = DayOfWeek.MONDAY,
                classroom = "정보과학관 21202",
                startTime = LocalTime.of(13, 0),
                endTime = LocalTime.of(13, 0)
            )
        }

        assertThrowsIllegalArgument {
            ClassSession(
                subject = subject,
                dayOfWeek = DayOfWeek.MONDAY,
                classroom = "정보과학관 21202",
                startTime = LocalTime.of(14, 0),
                endTime = LocalTime.of(13, 0)
            )
        }
    }

    @Test
    fun learningItemAllowsClassSessionFromSameSubjectInstanceAndRejectsDifferentSubjectInstance() {
        val subjectA = Subject(nameAndSection = "소프트웨어공학 (01분반)")
        val subjectB = Subject(nameAndSection = "데이터베이스 (01분반)")
        // 과목명/분반 문자열과 URL이 우연히 동일한 별개 Subject 인스턴스
        val duplicateNamedSubjectA = Subject(nameAndSection = "소프트웨어공학 (01분반)")

        assertNotEquals(subjectA, duplicateNamedSubjectA)

        val sessionOfSubjectA = ClassSession(
            subject = subjectA,
            dayOfWeek = DayOfWeek.WEDNESDAY,
            classroom = "정보과학관 21301",
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(10, 15)
        )
        val sessionOfSubjectB = ClassSession(
            subject = subjectB,
            dayOfWeek = DayOfWeek.THURSDAY,
            classroom = "정보과학관 21302",
            startTime = LocalTime.of(10, 30),
            endTime = LocalTime.of(11, 45)
        )
        val sessionOfDuplicateNamedSubject = ClassSession(
            subject = duplicateNamedSubjectA,
            dayOfWeek = DayOfWeek.WEDNESDAY,
            classroom = "정보과학관 21301",
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(10, 15)
        )

        val validLinkedItem = LearningItem(
            subject = subjectA,
            title = "3주차 강의 영상",
            itemType = LearningItemType.VIDEO_LECTURE,
            classSession = sessionOfSubjectA
        )
        assertSame(subjectA, validLinkedItem.subject)
        assertSame(sessionOfSubjectA, validLinkedItem.classSession)

        // 서로 다른 과목의 수업 일정과 연결 시도 시 거부
        assertThrowsIllegalArgument {
            LearningItem(
                subject = subjectA,
                title = "잘못 연결된 과제",
                itemType = LearningItemType.ASSIGNMENT,
                classSession = sessionOfSubjectB
            )
        }

        // 단순 값(이름/URL)만 같고 실제 과목 인스턴스가 다른 수업 일정과 연결 시도 시에도 거부
        assertThrowsIllegalArgument {
            LearningItem(
                subject = subjectA,
                title = "동명 타 과목 인스턴스에 잘못 연결된 과제",
                itemType = LearningItemType.ASSIGNMENT,
                classSession = sessionOfDuplicateNamedSubject
            )
        }
    }

    @Test
    fun noticeRequiresAtLeastOneCategoryAndAllowsMultipleCategories() {
        val categoryAcademic = NoticeCategory(name = "학사")
        val categoryScholarship = NoticeCategory(name = "장학")

        val multiCategoryNotice = Notice(
            title = "학사 및 장학 공동 안내",
            postedDate = LocalDate.of(2026, 11, 10),
            dueAt = null,
            source = "숭실대학교 공지사항",
            originalUrl = "https://scatch.ssu.ac.kr/notice/2002",
            categories = setOf(categoryAcademic, categoryScholarship)
        )
        assertEquals(2, multiCategoryNotice.categories.size)

        assertThrowsIllegalArgument {
            Notice(
                title = "분류 없는 잘못된 공지",
                postedDate = LocalDate.of(2026, 11, 10),
                dueAt = null,
                source = "숭실대학교 공지사항",
                originalUrl = "https://scatch.ssu.ac.kr/notice/2003",
                categories = emptySet()
            )
        }
    }

    @Test
    fun allowsNullForOptionalPropertiesSuchAsUrlsDueAtAndClassSession() {
        val subjectWithoutUrl = Subject(
            nameAndSection = "교양세미나 (01분반)",
            lmsCourseUrl = null
        )
        val unlinkedLearningItem = LearningItem(
            subject = subjectWithoutUrl,
            title = "학기말 텀프로젝트",
            itemType = LearningItemType.ASSIGNMENT,
            dueAt = null,
            lmsItemUrl = null,
            classSession = null
        )
        val noticeWithoutDueAt = Notice(
            title = "도서관 열람실 운영 시간 안내",
            postedDate = LocalDate.of(2026, 11, 1),
            dueAt = null,
            source = "중앙도서관",
            originalUrl = "https://scatch.ssu.ac.kr/notice/3001",
            categories = setOf(NoticeCategory(name = "일반"))
        )

        assertNull(subjectWithoutUrl.lmsCourseUrl)
        assertNull(unlinkedLearningItem.dueAt)
        assertNull(unlinkedLearningItem.lmsItemUrl)
        assertNull(unlinkedLearningItem.classSession)
        assertNull(noticeWithoutDueAt.dueAt)
    }

    @Test
    fun rejectsBlankStringsOrNonPositiveAcademicYearForRequiredAttributes() {
        val validSubject = Subject(nameAndSection = "프로그래밍기초")
        val validSemester = Semester(academicYear = 2026, term = "2학기")

        assertThrowsIllegalArgument {
            Student(studentNumber = " ", emailAddress = "a@ssu.ac.kr", semesters = listOf(validSemester))
        }
        assertThrowsIllegalArgument {
            Student(studentNumber = "20260001", emailAddress = " ", semesters = listOf(validSemester))
        }
        assertThrowsIllegalArgument {
            Semester(academicYear = 0, term = "2학기")
        }
        assertThrowsIllegalArgument {
            Semester(academicYear = 2026, term = "   ")
        }
        assertThrowsIllegalArgument {
            Subject(nameAndSection = "")
        }
        assertThrowsIllegalArgument {
            Subject(nameAndSection = "프로그래밍기초", lmsCourseUrl = "   ")
        }
        assertThrowsIllegalArgument {
            ClassSession(
                subject = validSubject,
                dayOfWeek = DayOfWeek.FRIDAY,
                classroom = "  ",
                startTime = LocalTime.of(9, 0),
                endTime = LocalTime.of(10, 0)
            )
        }
        assertThrowsIllegalArgument {
            LearningItem(
                subject = validSubject,
                title = "  ",
                itemType = LearningItemType.ASSIGNMENT
            )
        }
        assertThrowsIllegalArgument {
            LearningItem(
                subject = validSubject,
                title = "과제 1",
                itemType = LearningItemType.ASSIGNMENT,
                lmsItemUrl = " "
            )
        }
        assertThrowsIllegalArgument {
            NoticeCategory(name = " ")
        }
        assertThrowsIllegalArgument {
            Notice(
                title = " ",
                postedDate = LocalDate.of(2026, 11, 1),
                source = "학사",
                originalUrl = "https://scatch.ssu.ac.kr/notice/1",
                categories = setOf(NoticeCategory("학사"))
            )
        }
    }

    @Test
    fun domainGraphHasNoCircularReferencesInEqualsHashCodeOrToString() {
        val subject = Subject(nameAndSection = "컴퓨터구조 (01분반)")
        val semester = Semester(academicYear = 2026, term = "2학기", subjects = listOf(subject))
        val student = Student(
            studentNumber = "20260001",
            emailAddress = "student@soongsil.ac.kr",
            semesters = listOf(semester)
        )
        val session = ClassSession(
            subject = subject,
            dayOfWeek = DayOfWeek.MONDAY,
            classroom = "정보과학관 21101",
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(10, 15)
        )
        val item = LearningItem(
            subject = subject,
            title = "1주차 강의 영상",
            itemType = LearningItemType.VIDEO_LECTURE,
            classSession = session
        )
        val category = NoticeCategory(name = "학사")
        val notice = Notice(
            title = "수강신청 안내",
            postedDate = LocalDate.of(2026, 8, 1),
            source = "학사팀",
            originalUrl = "https://scatch.ssu.ac.kr/notice/10",
            categories = setOf(category)
        )

        assertTrue(student.toString().contains("20260001"))
        assertTrue(semester.toString().contains("2026"))
        assertTrue(subject.toString().contains("컴퓨터구조"))
        assertTrue(session.toString().contains("MONDAY"))
        assertTrue(item.toString().contains("VIDEO_LECTURE"))
        assertTrue(category.toString().contains("학사"))
        assertTrue(notice.toString().contains("수강신청 안내"))

        assertEquals(student.hashCode(), student.copy().hashCode())
        assertEquals(item.hashCode(), item.copy().hashCode())
        assertEquals(notice.hashCode(), notice.copy().hashCode())
    }

    private fun assertThrowsIllegalArgument(block: () -> Unit) {
        try {
            block()
            fail("IllegalArgumentException이 발생해야 하지만 예외가 발생하지 않았습니다.")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().isNotBlank())
        }
    }
}
