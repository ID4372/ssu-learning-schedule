package kr.ac.ssu.learningschedule.feature.account.data.integration

import kr.ac.ssu.learningschedule.core.integration.lms.LmsGateway
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterFailure
import kotlin.time.ExperimentalTime

/** Account mapping only; all calls share the process LMS gateway. */
class LmsAuthDataSource(private val isNetworkAvailable: () -> Boolean, private val gateway: LmsGateway) : AuthDataSource, SemesterDataSource {
    @OptIn(ExperimentalTime::class)
    override fun getTerms(completion: (SemesterListResult) -> Unit) {
        try {
            if (!isNetworkAvailable()) {
                completion(SemesterListResult(failure = SemesterFailure.NETWORK))
                return
            }
            gateway.terms { result ->
                if (result.success) {
                    completion(SemesterListResult(options = result.terms.map(LmsTermMapper::map)))
                } else {
                    completion(SemesterListResult(failure = LmsAuthErrorMapper.fromTermsMessage(result.errorMessage)))
                }
            }
        } catch (exception: Exception) {
            val failure = if (LmsAuthErrorMapper.fromException(exception) == AuthFailure.NETWORK) {
                SemesterFailure.NETWORK
            } else SemesterFailure.SERVICE
            completion(SemesterListResult(failure = failure))
        }
    }

    override fun restore(completion: (kr.ac.ssu.learningschedule.core.integration.lms.SessionRestoreResult) -> Unit) = gateway.restore(completion)

    override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) {
        try {
            if (!isNetworkAvailable()) {
                completion(AuthFailure.NETWORK)
                return
            }
            gateway.login(studentNumber, password) { result ->
                val failure = if (result.success) null else LmsAuthErrorMapper.fromMessage(result.errorMessage)
                completion(failure)
            }
        } catch (exception: Exception) {
            completion(LmsAuthErrorMapper.fromException(exception))
        }
    }

    override fun logout(completion: (Boolean) -> Unit) {
        try {
            gateway.logout(completion)
        } catch (_: Exception) {
            completion(false)
        }
    }
}
