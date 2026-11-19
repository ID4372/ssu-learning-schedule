package kr.ac.ssu.learningschedule.feature.account.domain.usecase

import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository

class LoginUseCase(private val repository: AuthRepository) {
    operator fun invoke(studentNumber: String, password: String) {
        repository.login(studentNumber, password)
    }
}
