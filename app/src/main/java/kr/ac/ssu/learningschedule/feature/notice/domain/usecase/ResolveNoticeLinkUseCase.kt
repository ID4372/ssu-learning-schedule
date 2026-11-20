package kr.ac.ssu.learningschedule.feature.notice.domain.usecase

import java.net.URI

sealed interface NoticeLink {
    class Available internal constructor(val url: String) : NoticeLink
    data class Unavailable(val reason: String) : NoticeLink
}

/** Preserve the exact source link, including the public notice query; never upgrade HTTP. */
class ResolveNoticeLinkUseCase {
    operator fun invoke(raw: String?): NoticeLink {
        if (raw.isNullOrBlank()) return NoticeLink.Unavailable("공지 원문 주소가 없습니다.")
        val uri = runCatching { URI(raw) }.getOrNull()
        if (uri == null || uri.scheme != "https" || uri.host?.lowercase() != "scatch.ssu.ac.kr" ||
            uri.rawUserInfo != null || uri.port !in listOf(-1, 443) ||
            raw.any { it.isWhitespace() || it.isISOControl() } || raw.contains('\\')) {
            return NoticeLink.Unavailable("안전한 HTTPS 공지 원문 주소가 아니어서 연결할 수 없습니다.")
        }
        return NoticeLink.Available(raw)
    }
}
