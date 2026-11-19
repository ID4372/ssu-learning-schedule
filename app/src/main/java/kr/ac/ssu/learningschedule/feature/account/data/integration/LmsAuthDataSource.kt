package kr.ac.ssu.learningschedule.feature.account.data.integration

import io.github.chlwhdtn03.LmsApi
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure

/** Sole LMS caller for M1.1. The application owns a single repository using this source. */
class LmsAuthDataSource(private val isNetworkAvailable: () -> Boolean) : AuthDataSource {
    override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) {
        try {
            if (!isNetworkAvailable()) {
                completion(AuthFailure.NETWORK)
                return
            }
            LmsApi.loginLMS(studentNumber, password) { result ->
                val failure = if (result.success) null else LmsAuthErrorMapper.fromMessage(result.errorMessage)
                completion(failure)
            }
        } catch (exception: Exception) {
            completion(LmsAuthErrorMapper.fromException(exception))
        }
    }

    override fun logout(completion: (Boolean) -> Unit) {
        try {
            LmsApi.logout { completion(true) }
        } catch (_: Exception) {
            completion(false)
        }
    }
}
