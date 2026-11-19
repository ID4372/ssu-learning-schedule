package kr.ac.ssu.learningschedule.feature.account.domain.usecase

import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository

/** Auth invalidates access immediately; its cleanup barrier erases the selected semester.
 * Future cache/widget cleanup must join that same barrier rather than racing new logins.
 */
class LogoutUseCase(private val repository: AuthRepository) {
    operator fun invoke() {
        repository.logout()
    }
}
