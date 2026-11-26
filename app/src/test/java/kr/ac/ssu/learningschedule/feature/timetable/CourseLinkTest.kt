package kr.ac.ssu.learningschedule.feature.timetable

import org.junit.Assert.*
import org.junit.Test
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.*

class CourseLinkTest {
    private val resolver = ResolveCourseLinkUseCase { it.host == "courses.example.test" && it.rawPath in listOf("/course/1", "/course/2") }
    private fun resolve(url: String?) = resolver(Subject("동명", url))
    @Test fun absentIsUnavailable() { assertTrue(resolve(null) is CourseLink.Unavailable) }
    @Test fun malformedRelativeAndForbiddenSchemes() {
        listOf("/course/1", "//courses.example.test/course/1", "https://", "https://bad host/",
            "javascript:alert(1)", "file:///course/1", "content://course/1", "intent://course/1",
            "http://courses.example.test/course/1").forEach { assertTrue(resolve(it) is CourseLink.Unavailable) }
    }
    @Test fun verifiedSyntheticHttpsAndExactSubject() {
        val first = resolver(Subject("동명", "https://courses.example.test/course/1")) as CourseLink.Available
        val second = resolver(Subject("동명", "https://courses.example.test/course/2")) as CourseLink.Available
        assertEquals("https://courses.example.test/course/1", first.url)
        assertEquals("https://courses.example.test/course/2", second.url)
    }
    @Test fun credentialsQueryFragmentAndUnverifiedPathsNeverPass() {
        listOf("https://password@courses.example.test/course/1", "https://courses.example.test/course/1?token=synthetic",
            "https://courses.example.test/course/1#cookie=synthetic", "https://courses.example.test/course/1?password=synthetic",
            "https://courses.example.test/token/synthetic", "https://courses.example.test:8443/course/1",
            "https://courses.example.test.evil.test/course/1").forEach { assertTrue(resolve(it) is CourseLink.Unavailable) }
    }
    @Test fun productionPolicyRejectsUnverifiedHost() {
        assertTrue(ResolveCourseLinkUseCase()(Subject("동명", "https://courses.example.test/course/1")) is CourseLink.Unavailable)
    }
    @Test fun officialCanvasCourseAndSelectedPositiveIdAreAllowed() {
        val production = ResolveCourseLinkUseCase()
        assertEquals("https://canvas.ssu.ac.kr/courses/1001",
            (production.selectedCourse(1001) as CourseLink.Available).url)
        assertTrue(production(Subject("과목", "https://canvas.ssu.ac.kr/courses/1001")) is CourseLink.Available)
        assertTrue(production.selectedCourse(0) is CourseLink.Unavailable)
        assertTrue(production.selectedCourse(-1) is CourseLink.Unavailable)
    }
    @Test fun officialHostDoesNotAllowOtherPathsOrForwardCredentials() {
        val production = ResolveCourseLinkUseCase()
        listOf("http://canvas.ssu.ac.kr/courses/1001", "https://lms.ssu.ac.kr/courses/1001",
            "https://canvas.ssu.ac.kr.evil.test/courses/1001", "https://canvas.ssu.ac.kr/courses/0",
            "https://canvas.ssu.ac.kr/courses/01", "https://canvas.ssu.ac.kr/courses/1001/assignments/7",
            "https://canvas.ssu.ac.kr/courses/%31", "https://canvas.ssu.ac.kr/courses/1001?token=x",
            "https://canvas.ssu.ac.kr/courses/1001#x", "https://x@canvas.ssu.ac.kr/courses/1001",
            "https://canvas.ssu.ac.kr:8443/courses/1001").forEach {
            assertTrue(it, production(Subject("과목", it)) is CourseLink.Unavailable)
        }
    }
}
