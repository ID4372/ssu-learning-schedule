package kr.ac.ssu.learningschedule.app

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kr.ac.ssu.learningschedule.feature.account.data.integration.LmsAuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kr.ac.ssu.learningschedule.core.datastore.DataStoreSelectedSemesterStore
import kr.ac.ssu.learningschedule.feature.account.data.repository.SemesterRepositoryImpl

private val Application.selectedSemesterDataStore by preferencesDataStore(name = "selected_semester")

class SsuScheduleApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lmsSource by lazy { LmsAuthDataSource(::isNetworkAvailable) }
    // One process-local session owner; recreation never creates a second LMS caller.
    val authRepository: AuthRepository by lazy {
        AuthRepositoryImpl(lmsSource) { completion ->
            applicationScope.launch {
                val success = try {
                    semesterRepository.clearForLogout()
                    true
                } catch (_: Exception) { false }
                completion(success)
            }
        }
    }

    val semesterRepository: SemesterRepositoryImpl by lazy {
        SemesterRepositoryImpl(
            authRepository, lmsSource, DataStoreSelectedSemesterStore(selectedSemesterDataStore), applicationScope
        )
    }

    private fun isNetworkAvailable(): Boolean {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
