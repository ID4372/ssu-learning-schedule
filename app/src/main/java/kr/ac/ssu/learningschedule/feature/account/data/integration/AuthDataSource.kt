package kr.ac.ssu.learningschedule.feature.account.data.integration

import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure

/** Callbacks contain sanitized classifications only, never upstream messages or credentials. */
interface AuthDataSource {
    fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit)
    fun logout(completion: (Boolean) -> Unit)
}
