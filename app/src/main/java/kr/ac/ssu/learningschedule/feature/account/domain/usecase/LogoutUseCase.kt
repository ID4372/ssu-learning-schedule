package kr.ac.ssu.learningschedule.feature.account.domain.usecase

import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository

/** Cache/widget cleanup must be connected here when their modules exist (see verification 07). */
class LogoutUseCase(private val repository: AuthRepository) {
    operator fun invoke() {
        repository.logout()
    }
}
