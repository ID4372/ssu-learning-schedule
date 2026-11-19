package kr.ac.ssu.learningschedule.feature.timetable.domain.usecase

import java.net.URI
import kr.ac.ssu.learningschedule.core.domain.model.Subject

sealed interface CourseLink {
    class Available internal constructor(val url: String) : CourseLink
    data class Unavailable(val reason: String) : CourseLink
}

/** Empty in production until the official course URL contract is verified.
 * An injected policy must approve the entire URI (including exact path), not only a host.
 * Query/fragment/user-info are deliberately excluded to prevent credential forwarding.
 */
class ResolveCourseLinkUseCase(private val verifiedContract: (URI) -> Boolean = { false }) {
    operator fun invoke(subject: Subject?): CourseLink {
        val raw = subject?.lmsCourseUrl
            ?: return CourseLink.Unavailable("LMS 강좌 주소가 확인되지 않아 바로가기를 사용할 수 없습니다.")
        val uri = runCatching { URI(raw) }.getOrNull()
        if (uri == null || !uri.isAbsolute || uri.scheme != "https" || uri.host.isNullOrBlank() ||
            uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
            uri.port !in listOf(-1, 443) || raw.any { it.isWhitespace() || it.isISOControl() }) {
            return CourseLink.Unavailable("안전한 HTTPS 강좌 주소가 아니어서 연결할 수 없습니다.")
        }
        if (!verifiedContract(uri)) return CourseLink.Unavailable("공식 LMS 강좌 URL 계약이 검증되지 않아 연결할 수 없습니다.")
        return CourseLink.Available(raw)
    }
}
