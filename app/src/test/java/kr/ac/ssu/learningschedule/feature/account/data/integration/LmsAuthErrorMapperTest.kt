package kr.ac.ssu.learningschedule.feature.account.data.integration

import java.io.IOException
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import org.junit.Assert.assertEquals
import org.junit.Test

class LmsAuthErrorMapperTest {
    @Test fun offlineSourceReturnsNetworkWithoutCallingLms() {
        var result: AuthFailure? = null
        LmsAuthDataSource({ false }, kr.ac.ssu.learningschedule.core.integration.lms.DefaultLmsGateway(
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined))).login("synthetic-student", "synthetic-password") { result = it }
        assertEquals(AuthFailure.NETWORK, result)
    }
    @Test fun deployedInvalidCredentialsMessageMapsToRejected() {
        assertEquals(AuthFailure.REJECTED, LmsAuthErrorMapper.fromMessage("아이디 또는 비밀번호가 일치하지 않습니다."))
    }
    @Test fun deployedLoggedOutMessageMapsToExpired() {
        assertEquals(AuthFailure.EXPIRED, LmsAuthErrorMapper.fromMessage("LMS 로그인이 되어있지 않습니다."))
    }
    @Test fun knownTransportMessagesMapToNetwork() {
        for (message in listOf("Unable to resolve host synthetic.invalid", "Request timeout has expired", "Read timed out")) {
            assertEquals(AuthFailure.NETWORK, LmsAuthErrorMapper.fromMessage(message))
        }
        assertEquals(AuthFailure.NETWORK, LmsAuthErrorMapper.fromException(IOException()))
    }
    @Test fun unknownOrAmbiguousMessagesRemainServiceFailures() {
        for (message in listOf(null, "", "synthetic-private-body", "401", "invalid password")) {
            assertEquals(AuthFailure.SERVICE, LmsAuthErrorMapper.fromMessage(message))
        }
    }
}
