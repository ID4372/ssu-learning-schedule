package kr.ac.ssu.learningschedule.feature.account.data.integration

import java.io.IOException
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterFailure

/** The deployed callback erases exception types. Unknown messages remain service failures. */
internal object LmsAuthErrorMapper {
    fun fromTermsMessage(message: String?): SemesterFailure {
        // Verified 1.6.13 prefixes only; suffix may contain private response bodies.
        if (message?.startsWith("LMS 학기 조회 실패 (401):") == true ||
            message?.startsWith("LMS 학기 조회 실패 (403):") == true || fromMessage(message) == AuthFailure.EXPIRED) {
            return SemesterFailure.EXPIRED
        }
        return if (fromMessage(message) == AuthFailure.NETWORK) SemesterFailure.NETWORK else SemesterFailure.SERVICE
    }

    fun fromMessage(message: String?): AuthFailure {
        if (message == "아이디 또는 비밀번호가 일치하지 않습니다.") {
            return AuthFailure.REJECTED
        }
        if (message == "LMS 로그인이 되어있지 않습니다.") {
            return AuthFailure.EXPIRED
        }
        // Fixed transport prefixes only: never return the message (it may contain private data).
        val networkPrefixes = listOf(
            "Unable to resolve host", "Failed to connect to", "failed to connect to",
            "Request timeout has expired", "Socket timeout has expired", "Connect timeout has expired"
        )
        if (message == "Network is unreachable" || message == "Connection refused" ||
            message == "Connection reset" || message == "Read timed out" ||
            networkPrefixes.any { prefix -> message?.startsWith(prefix) == true }) {
            return AuthFailure.NETWORK
        }
        return AuthFailure.SERVICE
    }

    fun fromException(exception: Exception): AuthFailure {
        return if (exception is IOException) AuthFailure.NETWORK else AuthFailure.SERVICE
    }
}
