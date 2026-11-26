package kr.ac.ssu.learningschedule.feature.learning

import io.github.chlwhdtn03.LmsSubjectsResult
import io.github.chlwhdtn03.data.Lms.Subject
import io.github.chlwhdtn03.data.Lms.TodoList
import kr.ac.ssu.learningschedule.core.integration.lms.LmsGateway
import kr.ac.ssu.learningschedule.feature.learning.data.mapper.LearningMapper
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LmsLearningRemoteDataSource
import kr.ac.ssu.learningschedule.feature.learning.presentation.detail.formatSubmissionMethod
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlin.time.ExperimentalTime::class)
class LearningMetadataTest {
    private val unusedGateway = java.lang.reflect.Proxy.newProxyInstance(
        LmsGateway::class.java.classLoader, arrayOf(LmsGateway::class.java)
    ) { _, _, _ -> error("No school requests in this test") } as LmsGateway

    private fun map(points: Double?, methods: List<String>?) = LearningMapper.map(
        LmsLearningRemoteDataSource(unusedGateway) { true }.fromApi(LmsSubjectsResult(
            success = true, subjects = listOf(Subject(10, 20, "Synthetic term", "Synthetic course", "", 0,
                listOf(TodoList(component_type = "assignment", assignment_id = 7, title = "Synthetic assignment",
                    points_possible = points, submission_types = methods, description = "Synthetic body")),
                emptyList(), emptyList(), emptyList(), emptyList()))
        )).courses
    ).entries.single()

    @Test fun realSourceMetadataReachesDetailEntryIncludingZeroPoints() {
        val entry = map(0.0, listOf("online_upload", "online_text_entry", "online_upload"))
        assertEquals(0.0, entry.pointsPossible!!, 0.0)
        assertEquals("online_upload, online_text_entry", entry.submissionMethod)
        assertEquals("Synthetic body", entry.description)
    }

    @Test fun missingAndInvalidPointsStayUnknownInsteadOfInventingZero() {
        for (points in listOf(null, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            val entry = map(points, listOf("", " "))
            assertNull(entry.pointsPossible)
            assertNull(entry.submissionMethod)
        }
    }

    @Test fun submissionMethodsAreShownAsReadableLabels() {
        assertEquals("파일 업로드 · 텍스트 입력", formatSubmissionMethod("online_upload, online_text_entry"))
        assertEquals("기타 방식 · LMS에서 확인", formatSubmissionMethod("unknown_type"))
        assertNull(formatSubmissionMethod(null))
        assertNull(formatSubmissionMethod(" "))
    }
}
