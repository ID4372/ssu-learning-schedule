package kr.ac.ssu.learningschedule.feature.learning.domain.usecase

import java.net.URI
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry

sealed interface LearningItemLink {
    class Available internal constructor(val url: String) : LearningItemLink {
        override fun toString() = "LearningItemLink.Available(redacted)"
    }
    data class Unavailable(val reason: String) : LearningItemLink
}

/** Validate the supplied original URL; never synthesize one or fall back to a course home.
 * Canvas assignment paths are bound to both source identifiers. Unknown video/Commons
 * formats remain unavailable until their view_url contract is verified with a real sample.
 */
class ResolveLearningItemLinkUseCase {
    operator fun invoke(entry: LearningEntry?): LearningItemLink {
        val raw = entry?.item?.lmsItemUrl
        if (raw.isNullOrBlank()) return LearningItemLink.Unavailable("LMS 항목 주소가 없어 연결할 수 없습니다.")
        val uri = runCatching { URI(raw) }.getOrNull()
        if (uri == null || uri.scheme != "https" || uri.host != "canvas.ssu.ac.kr" ||
            uri.rawUserInfo != null || uri.port !in listOf(-1, 443) ||
            uri.rawQuery != null || uri.rawFragment != null ||
            raw.any { it.isWhitespace() || it.isISOControl() } || raw.contains('\\')) {
            return LearningItemLink.Unavailable("안전한 LMS 항목 주소가 확인되지 않아 연결할 수 없습니다.")
        }
        val source = entry.sourceKey?.split(':')
        val id = source?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
        if (entry.courseId <= 0 || source?.size != 2 || id == null) {
            return LearningItemLink.Unavailable("항목 식별 정보가 없어 연결할 수 없습니다.")
        }
        val expected = when {
            entry.item.itemType == LearningItemType.ASSIGNMENT && source[0] == "assignment" ->
                "/courses/${entry.courseId}/assignments/$id"
            entry.item.itemType == LearningItemType.VIDEO_LECTURE && source[0] == "module-item" ->
                "/courses/${entry.courseId}/modules/items/$id"
            else -> null
        }
        if (expected == null || uri.rawPath != expected) {
            return LearningItemLink.Unavailable("LMS 원문 주소 형식이 확인되지 않아 연결할 수 없습니다.")
        }
        return LearningItemLink.Available(raw)
    }
}
