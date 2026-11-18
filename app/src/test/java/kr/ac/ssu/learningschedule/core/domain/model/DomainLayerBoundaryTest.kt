package kr.ac.ssu.learningschedule.core.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier

/**
 * 도메인 계층(`core/domain/model`)이 확정된 7개 클래스와 속성만 유지하고,
 * Android 프레임워크나 외부 라이브러리(Room, DataStore, Glance, LMS-API 등)에 의존하지 않는지 검증한다.
 */
class DomainLayerBoundaryTest {

    @Test
    fun confirmedSevenDomainClassesContainOnlyApprovedPropertiesWithoutArbitraryIdsOrFlags() {
        assertDeclaredFieldNames(
            clazz = Student::class.java,
            expectedFields = setOf("studentNumber", "emailAddress", "semesters")
        )
        assertDeclaredFieldNames(
            clazz = Semester::class.java,
            expectedFields = setOf("academicYear", "term", "subjects")
        )
        assertDeclaredFieldNames(
            clazz = Subject::class.java,
            expectedFields = setOf("nameAndSection", "lmsCourseUrl")
        )
        assertDeclaredFieldNames(
            clazz = ClassSession::class.java,
            expectedFields = setOf("subject", "dayOfWeek", "classroom", "startTime", "endTime")
        )
        assertDeclaredFieldNames(
            clazz = LearningItem::class.java,
            expectedFields = setOf("subject", "title", "itemType", "dueAt", "lmsItemUrl", "classSession")
        )
        assertDeclaredFieldNames(
            clazz = NoticeCategory::class.java,
            expectedFields = setOf("name")
        )
        assertDeclaredFieldNames(
            clazz = Notice::class.java,
            expectedFields = setOf("title", "postedDate", "dueAt", "source", "originalUrl", "categories")
        )
        assertEquals(
            setOf("ASSIGNMENT", "VIDEO_LECTURE"),
            LearningItemType.entries.map { entry -> entry.name }.toSet()
        )
    }

    @Test
    fun domainModelSourceFilesDoNotImportAndroidFrameworkOrExternalInfrastructurePackages() {
        val domainDir = resolveDomainModelDirectory()
        assertTrue("도메인 모델 소스 디렉터리를 찾을 수 없습니다: ${domainDir.absolutePath}", domainDir.isDirectory)

        val kotlinFiles = domainDir.listFiles { file -> file.isFile && file.name.endsWith(".kt") }
            ?.sortedBy { file -> file.name }
            .orEmpty()

        assertEquals(
            setOf(
                "ClassSession.kt",
                "LearningItem.kt",
                "Notice.kt",
                "NoticeCategory.kt",
                "Semester.kt",
                "Student.kt",
                "Subject.kt"
            ),
            kotlinFiles.map { file -> file.name }.toSet()
        )

        val forbiddenImportPrefixes = listOf(
            "import android.",
            "import androidx.",
            "import com.google.",
            "import io.github.chlwhdtn03.",
            "import poc.",
            "import kr.ac.ssu.learningschedule.app.",
            "import kr.ac.ssu.learningschedule.feature.",
            "import kr.ac.ssu.learningschedule.core.database.",
            "import kr.ac.ssu.learningschedule.core.datastore.",
            "import kr.ac.ssu.learningschedule.core.integration.",
            "import kr.ac.ssu.learningschedule.core.platform.",
            "import kr.ac.ssu.learningschedule.core.security.",
            "import kr.ac.ssu.learningschedule.core.sync."
        )

        for (file in kotlinFiles) {
            val lines = file.readLines()
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.startsWith("import ")) {
                    for (forbiddenPrefix in forbiddenImportPrefixes) {
                        assertFalse(
                            "${file.name}에 허용되지 않는 외부/하위 계층 의존성이 있습니다: $trimmed",
                            trimmed.startsWith(forbiddenPrefix)
                        )
                    }
                }
            }
        }
    }

    private fun assertDeclaredFieldNames(clazz: Class<*>, expectedFields: Set<String>) {
        val actualInstanceFields = clazz.declaredFields
            .filter { field -> !Modifier.isStatic(field.modifiers) && !field.isSynthetic }
            .map { field -> field.name }
            .toSet()

        assertEquals(
            "${clazz.simpleName}의 프로퍼티 목록이 확정 도메인 모델 기준본과 다릅니다.",
            expectedFields,
            actualInstanceFields
        )
    }

    private fun resolveDomainModelDirectory(): File {
        val relativePath = "src/main/java/kr/ac/ssu/learningschedule/core/domain/model"
        val candidateFromModuleDir = File(relativePath)
        if (candidateFromModuleDir.isDirectory) {
            return candidateFromModuleDir
        }
        return File("app/$relativePath")
    }
}
