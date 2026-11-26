package kr.ac.ssu.learningschedule.feature.timetable.domain.usecase

import java.net.URI
import kr.ac.ssu.learningschedule.core.domain.model.Subject

sealed interface CourseLink {
    class Available internal constructor(val url: String) : CourseLink
    data class Unavailable(val reason: String) : CourseLink
}

/** Official Canvas course links use /courses/{positive course ID}.
 * An injected policy must approve the entire URI (including exact path), not only a host.
 * Query/fragment/user-info are deliberately excluded to prevent credential forwarding.
 */
class ResolveCourseLinkUseCase(private val verifiedContract: (URI) -> Boolean = {
    it.host == "canvas.ssu.ac.kr" && it.rawPath.matches(Regex("/courses/[1-9][0-9]*"))
}) {
    /** Use only an ID from the current account/semester's LMS response, after explicit selection. */
    fun selectedCourse(courseId: Int): CourseLink = if (courseId > 0) {
        resolve("https://canvas.ssu.ac.kr/courses/$courseId")
    } else CourseLink.Unavailable("LMS 강좌 정보를 다시 확인해 주세요.")

    operator fun invoke(subject: Subject?): CourseLink = resolve(subject?.lmsCourseUrl)

    private fun resolve(url: String?): CourseLink {
        val raw = url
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
