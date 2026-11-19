package kr.ac.ssu.learningschedule.core.integration

import io.github.chlwhdtn03.LmsApi
import io.github.chlwhdtn03.LmsLoginResult

/** Opt-in compile probe only. No authentication state, credentials, or network requests. */
internal object LmsApiCompatibilityProbe {
    val login: (String, String, (LmsLoginResult) -> Unit) -> Unit = LmsApi::loginLMS
    val logout: (() -> Unit) -> Unit = LmsApi::logout
}
