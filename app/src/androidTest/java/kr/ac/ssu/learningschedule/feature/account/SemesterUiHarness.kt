package kr.ac.ssu.learningschedule.feature.account

import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import androidx.lifecycle.viewModelScope
import kr.ac.ssu.learningschedule.core.datastore.SelectedSemesterStore
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterListResult
import kr.ac.ssu.learningschedule.feature.account.data.repository.SemesterRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionViewModel

/** All semester I/O is synthetic. Auth UI tests never create a production LMS semester caller. */
internal class SemesterUiHarness(auth: AuthRepository, autoEmpty: Boolean = false) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store = Store()
    var callback: ((SemesterListResult) -> Unit)? = null
    val repository = SemesterRepositoryImpl(auth, object : SemesterDataSource {
        override fun getTerms(completion: (SemesterListResult) -> Unit) {
            callback = completion
            if (autoEmpty) completion(SemesterListResult())
        }
    }, store, scope)
    val model = SemesterSelectionViewModel(repository, auth)
    fun close() { scope.cancel(); model.viewModelScope.cancel() }

    class Store : SelectedSemesterStore {
        var value: SemesterOption? = null
        var owner: String? = null
        var fail = false
        var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        override suspend fun read(studentNumber: String) = if (studentNumber == owner) value else null
        override suspend fun write(studentNumber: String, option: SemesterOption) {
            gate?.await()
            if (fail) throw IOException()
            owner = studentNumber; value = option
        }
        override suspend fun clear() { owner = null; value = null }
    }
}
