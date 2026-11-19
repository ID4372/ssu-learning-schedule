package kr.ac.ssu.learningschedule.feature.account.data.integration

import java.io.IOException
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure

/** The deployed callback erases exception types. Unknown messages remain service failures. */
internal object LmsAuthErrorMapper {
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
