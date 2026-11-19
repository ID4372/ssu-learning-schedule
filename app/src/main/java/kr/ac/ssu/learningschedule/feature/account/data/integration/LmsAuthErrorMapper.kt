package kr.ac.ssu.learningschedule.feature.account.data.integration

import kr.ac.ssu.learningschedule.core.integration.lms.LmsErrorClassifier
import kr.ac.ssu.learningschedule.core.integration.lms.LmsFailure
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

    fun fromMessage(message: String?): AuthFailure = map(LmsErrorClassifier.fromMessage(message))
    fun fromException(exception: Exception): AuthFailure = map(LmsErrorClassifier.fromException(exception))
    private fun map(failure: LmsFailure): AuthFailure = when (failure) {
        LmsFailure.NETWORK -> AuthFailure.NETWORK
        LmsFailure.EXPIRED -> AuthFailure.EXPIRED
        LmsFailure.REJECTED -> AuthFailure.REJECTED
        LmsFailure.SERVICE -> AuthFailure.SERVICE
    }
}
