package kr.ac.ssu.learningschedule.app

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kr.ac.ssu.learningschedule.feature.account.data.integration.LmsAuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository

class SsuScheduleApplication : Application() {
    // One process-local session owner; recreation never creates a second LMS caller.
    val authRepository: AuthRepository by lazy {
        AuthRepositoryImpl(LmsAuthDataSource(::isNetworkAvailable))
    }

    private fun isNetworkAvailable(): Boolean {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
