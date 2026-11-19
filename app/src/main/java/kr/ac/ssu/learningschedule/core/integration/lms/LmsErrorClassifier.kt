package kr.ac.ssu.learningschedule.core.integration.lms

import java.io.IOException

enum class LmsFailure { NETWORK, EXPIRED, REJECTED, SERVICE }

/** Fixed deployed messages only. Never retain or log a response body or exception message. */
object LmsErrorClassifier {
    fun fromMessage(message: String?): LmsFailure {
        if (message == "아이디 또는 비밀번호가 일치하지 않습니다.") return LmsFailure.REJECTED
        if (message == "LMS 로그인이 되어있지 않습니다.") return LmsFailure.EXPIRED
        val prefixes = listOf(
            "Unable to resolve host", "Failed to connect to", "failed to connect to",
            "Request timeout has expired", "Socket timeout has expired", "Connect timeout has expired"
        )
        if (message in listOf("Network is unreachable", "Connection refused", "Connection reset", "Read timed out") ||
            prefixes.any { message?.startsWith(it) == true }) return LmsFailure.NETWORK
        return LmsFailure.SERVICE
    }
    fun fromException(exception: Exception): LmsFailure =
        if (exception is IOException) LmsFailure.NETWORK else LmsFailure.SERVICE
}
