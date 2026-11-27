package kr.ac.ssu.learningschedule.feature.learning

import org.junit.Assert.*
import org.junit.Test
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.feature.learning.data.mapper.LearningMapper
import kr.ac.ssu.learningschedule.feature.learning.data.remote.*
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.*

class LearningVideoLinkTest {
    private val resolver = ResolveLearningItemLinkUseCase()
    private fun video(url: String?, course: Int = 10, key: String? = "module-item:7") =
        LearningEntry(course, key, LearningItem(Subject("합성 과목"), "합성 영상",
            LearningItemType.VIDEO_LECTURE, null, url))

    @Test fun commonsPlaybackUrlOpensBoundCanvasModuleWithoutForwardingPlaybackParameters() {
        val original = "https://commons.ssu.ac.kr/em/example?access_token=synthetic&return_url=https%3A%2F%2Fexample.test#player"
        val link = resolver(video(original)) as LearningItemLink.Available
        assertEquals("https://canvas.ssu.ac.kr/courses/10/modules/items/7", link.url)
        assertFalse(link.url.contains("synthetic"))
        assertFalse(link.url.contains("commons"))
        assertFalse(link.url.contains('?'))
        assertFalse(link.url.contains('#'))
    }

    @Test fun realMapperPreservesModuleIdentityForCommonsPlaybackLink() {
        val mapped = LearningMapper.map(listOf(RemoteLearningCourse(12, 11, "합성 과목", false,
            listOf(RemoteLearningItem("commons", null, 999, 45, "합성 영상",
                "https://commons.ssu.ac.kr/em/example?mode=viewer",
                LearningDeadlines(null, null, null, null, null)))))).entries.single()
        assertEquals("module-item:45", mapped.sourceKey)
        assertEquals("https://canvas.ssu.ac.kr/courses/12/modules/items/45",
            (resolver(mapped) as LearningItemLink.Available).url)
    }

    @Test fun missingModuleIdentityDoesNotGuessFromComponentOrPlaybackUrl() {
        val url = "https://commons.ssu.ac.kr/em/example?module_item_id=7"
        for (key in listOf(null, "component:7", "assignment:7", "module-item:0", "module-item:-1", "module-item:7:8")) {
            assertTrue(resolver(video(url, key = key)) is LearningItemLink.Unavailable)
        }
        assertTrue(resolver(video(url, course = 0)) is LearningItemLink.Unavailable)
        assertTrue(resolver(video(null)) is LearningItemLink.Unavailable)
    }

    @Test fun unsafeAndUnverifiedOriginsRemainBlocked() {
        for (url in listOf("http://commons.ssu.ac.kr/em/example", "https://commons.ssu.ac.kr.evil.test/em/example",
            "https://evil.test/em/example", "https://user@commons.ssu.ac.kr/em/example",
            "https://commons.ssu.ac.kr:8443/em/example", "https://commons.ssu.ac.kr\\evil/em/example",
            " https://commons.ssu.ac.kr/em/example", "/em/example")) {
            assertTrue(resolver(video(url)) is LearningItemLink.Unavailable)
        }
    }

    @Test fun canvasItemMustStillMatchSourceCourseAndModuleExactly() {
        assertEquals("https://canvas.ssu.ac.kr/courses/10/modules/items/7",
            (resolver(video("https://canvas.ssu.ac.kr/courses/10/modules/items/7")) as LearningItemLink.Available).url)
        for (url in listOf("https://canvas.ssu.ac.kr/courses/20/modules/items/7",
            "https://canvas.ssu.ac.kr/courses/10/modules/items/8",
            "https://canvas.ssu.ac.kr/courses/10/modules/items/7?redirect=example",
            "https://canvas.ssu.ac.kr/courses/10/modules/items/%37")) {
            assertTrue(resolver(video(url)) is LearningItemLink.Unavailable)
        }
    }
}
