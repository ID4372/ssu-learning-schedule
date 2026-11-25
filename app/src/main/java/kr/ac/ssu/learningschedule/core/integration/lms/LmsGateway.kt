package kr.ac.ssu.learningschedule.core.integration.lms

import io.github.chlwhdtn03.LmsApi
import io.github.chlwhdtn03.LmsLoginResult
import io.github.chlwhdtn03.LmsTermsResult
import io.github.chlwhdtn03.LmsTimetableResult
import io.github.chlwhdtn03.LmsSubjectsResult
import io.github.chlwhdtn03.data.Lms.Term
import io.github.chlwhdtn03.data.Lms.Semester
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.time.ExperimentalTime
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Application singleton: every production LMS operation uses this session boundary. */
@OptIn(ExperimentalTime::class)
interface LmsGateway {
    fun restore(completion: (SessionRestoreResult) -> Unit) { completion(SessionRestoreResult()) }
    fun login(id: String, password: String, completion: (LmsLoginResult) -> Unit)
    fun logout(completion: (Boolean) -> Unit)
    fun terms(completion: (LmsTermsResult) -> Unit)
    fun timetable(year: String, term: Semester, isAuthorized: () -> Boolean, completion: (LmsTimetableResult) -> Unit)
    fun learning(term: Term, compareSubjects: Boolean, isAuthorized: () -> Boolean,
        completion: (LmsSubjectsResult) -> Unit) {
        completion(LmsSubjectsResult(success = false))
    }
}

@OptIn(ExperimentalTime::class)
class DefaultLmsGateway(private val scope: CoroutineScope,
    private val sessionStore: SessionStore = NoSessionStore) : LmsGateway {
    private val boundary = LmsSessionBoundary()

    override fun restore(completion: (SessionRestoreResult) -> Unit) {
        boundary.invalidate()
        scope.launch(Dispatchers.IO) {
            val identity = boundary.mutate {
                try {
                    val stored = sessionStore.read()
                    val restored = stored?.let { LmsApi.restoreSession(it) }
                    if (stored != null && restored == null) sessionStore.clear()
                    SessionRestoreResult(identity = restored)
                } catch (error: Exception) {
                    if (error is java.io.IOException || error is kotlinx.coroutines.TimeoutCancellationException) {
                        SessionRestoreResult(retryable = true)
                    } else {
                        runCatching { sessionStore.clear() }
                        SessionRestoreResult()
                    }
                }
            }
            completion(identity)
        }
    }

    override fun login(id: String, password: String, completion: (LmsLoginResult) -> Unit) {
        boundary.invalidate()
        scope.launch {
            val result = boundary.mutate {
                try {
                    sessionStore.clear()
                    val login = awaitCallback<LmsLoginResult> { LmsApi.loginLMS(id, password, it) }
                    if (login.success) withContext(Dispatchers.IO) { sessionStore.write(LmsApi.exportSession()) }
                    login
                }
                catch (e: Exception) { LmsLoginResult(success = false, errorMessage = safeError(e)) }
            }
            completion(result)
        }
    }

    override fun logout(completion: (Boolean) -> Unit) {
        // Invalidate queued reads immediately, before waiting for an in-flight operation.
        boundary.invalidate()
        scope.launch {
            val success = boundary.mutate {
                try {
                    withContext(Dispatchers.IO) { sessionStore.clear() }
                    awaitCallback<Unit> { done -> LmsApi.logout { done(Unit) } }
                    true
                }
                catch (_: Exception) { false }
            }
            completion(success)
        }
    }

    override fun terms(completion: (LmsTermsResult) -> Unit) {
        val epoch = boundary.snapshot()
        scope.launch {
            val result = boundary.read(epoch, { LmsTermsResult(success = false) }) {
                try { awaitCallback<LmsTermsResult> { LmsApi.getTerms(it) } }
                catch (e: Exception) { LmsTermsResult(success = false, errorMessage = safeError(e)) }
            }
            completion(result)
        }
    }

    override fun timetable(year: String, term: Semester, isAuthorized: () -> Boolean, completion: (LmsTimetableResult) -> Unit) {
        val epoch = boundary.snapshot()
        scope.launch {
            val result = boundary.read(epoch, { LmsTimetableResult(success = false) }, isAuthorized) {
                try { awaitCallback<LmsTimetableResult> { LmsApi.getTimetable(year, term, it) } }
                catch (e: Exception) { LmsTimetableResult(success = false, errorMessage = safeError(e)) }
            }
            completion(if (epoch == boundary.snapshot() && isAuthorized()) result
                else LmsTimetableResult(success = false))
        }
    }

    override fun learning(term: Term, compareSubjects: Boolean, isAuthorized: () -> Boolean,
        completion: (LmsSubjectsResult) -> Unit) {
        val epoch = boundary.snapshot()
        scope.launch {
            val result = boundary.read(epoch, { LmsSubjectsResult(success = false) }, isAuthorized) {
                try {
                    withContext(Dispatchers.IO) {
                        awaitCallback<LmsSubjectsResult> { done ->
                            if (compareSubjects) LmsApi.getSubjects(term, completion = done)
                            else LmsApi.getLearningTodoList(term, completion = done)
                        }
                    }
                } catch (e: Exception) {
                    LmsSubjectsResult(success = false, errorMessage = safeError(e))
                }
            }
            // Never forward a prior account/term payload after its uncancellable call returns.
            withContext(Dispatchers.Default) {
                completion(if (epoch == boundary.snapshot() && isAuthorized()) result
                    else LmsSubjectsResult(success = false))
            }
        }
    }

    private fun safeError(exception: Exception): String? =
        if (exception is java.io.IOException) "Network is unreachable" else null

    // Not cancellable: releasing the boundary before a callback would allow session mutation
    // while the uncancellable third-party operation is still using global cookies.
    private suspend fun <T> awaitCallback(start: ((T) -> Unit) -> Unit): T = suspendCoroutine { continuation ->
        val once = AtomicBoolean()
        start { value -> if (once.compareAndSet(false, true)) continuation.resume(value) }
    }
}
