package io.github.chlwhdtn03.internal

import kotlinx.serialization.Serializable
import io.ktor.http.Url
import io.ktor.http.parseServerSetCookieHeader

/** Opaque export for an encrypted, non-backed-up application store. Never log. */
@Serializable
internal class StoredLmsSession(
    val version: Int = 1,
    val identity: String,
    val bearer: String,
    val savedAt: Long,
    val cookies: List<StoredLmsCookie>
) {
    override fun toString() = "StoredLmsSession(redacted)"
}

@Serializable
internal class StoredLmsCookie(val origin: String, val header: String) {
    override fun toString() = "StoredLmsCookie(redacted)"
}

internal val SESSION_ORIGINS = listOf(
    "https://canvas.ssu.ac.kr/", "https://lms.ssu.ac.kr/",
    "https://smartid.ssu.ac.kr/", "https://saint.ssu.ac.kr/", "https://ecc.ssu.ac.kr:8443/"
)

internal fun StoredLmsSession.isUsable(now: Long): Boolean =
    version == 1 && identity.matches(Regex("[A-Za-z0-9_-]{1,128}")) && bearer.isNotBlank() &&
        savedAt >= 0 && savedAt <= now && now - savedAt < 12 * 60 * 60 * 1000L &&
        cookies.isNotEmpty() && cookies.size <= 256 && cookies.all { saved ->
            saved.origin in SESSION_ORIGINS && runCatching {
                val origin = Url(saved.origin)
                val cookie = parseServerSetCookieHeader(saved.header)
                val domain = cookie.domain?.trimStart('.') ?: origin.host
                cookie.name.isNotBlank() && (domain == origin.host || domain == "ssu.ac.kr")
            }.getOrDefault(false)
        }
