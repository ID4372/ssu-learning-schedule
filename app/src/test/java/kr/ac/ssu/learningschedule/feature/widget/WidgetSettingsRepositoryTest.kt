package kr.ac.ssu.learningschedule.feature.widget

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.edit
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import okio.FileSystem
import okio.Path.Companion.toPath
import kr.ac.ssu.learningschedule.core.datastore.DataStoreSelectedSemesterStore
import kr.ac.ssu.learningschedule.core.datastore.DataStoreWidgetPreferencesStore
import kr.ac.ssu.learningschedule.core.datastore.WidgetPreferencesCorruptionTracker
import kr.ac.ssu.learningschedule.core.datastore.WidgetPreferencesReadResult
import kr.ac.ssu.learningschedule.core.datastore.WidgetPreferencesStore
import kr.ac.ssu.learningschedule.core.datastore.WidgetPreferencesWriteResult
import kr.ac.ssu.learningschedule.core.datastore.widgetPreferencesCorruptionHandler
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterListResult
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.data.repository.SemesterRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.widget.data.repository.WidgetSettingsRepositoryImpl
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplayOption
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsReadError
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsSaveResult
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshRequester
import kr.ac.ssu.learningschedule.feature.widget.domain.usecase.SaveWidgetDisplaySettingsUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class WidgetSettingsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultSettingsEnableBothClassesAndLearning() = runBlocking {
        val file = newDataStoreFile("default")
        val job = SupervisorJob()
        try {
            val dataStore = createRealDataStore(file, job)
            val repository = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(dataStore))

            val snapshot = repository.readSettings()
            assertEquals(WidgetDisplaySettings(showClasses = true, showLearning = true), snapshot.settings)
            assertNull(snapshot.readError)
            assertEquals(snapshot, repository.observeSettings().first())
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun classesOnlyAndLearningOnlyCanBeSavedAndRestoredAcrossRepositoryRecreation() = runBlocking {
        val file = newDataStoreFile("recreate")
        val firstJob = SupervisorJob()
        val secondJob = SupervisorJob()
        val thirdJob = SupervisorJob()
        try {
            val firstDataStore = createRealDataStore(file, firstJob)
            val firstRepo = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(firstDataStore))

            val classesOnly = firstRepo.setOptionEnabled(WidgetDisplayOption.LEARNING, false)
            assertEquals(
                WidgetSettingsSaveResult.Saved(WidgetDisplaySettings(showClasses = true, showLearning = false)),
                classesOnly
            )
            // 비민감 표시 키 2개만 저장되고 개인정보 키는 저장되지 않는다.
            val storedKeys = firstDataStore.data.first().asMap().keys.map { key -> key.name }.toSet()
            assertEquals(setOf("show_classes", "show_learning"), storedKeys)
            firstJob.cancelAndJoin()

            val secondDataStore = createRealDataStore(file, secondJob)
            val secondRepo = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(secondDataStore))
            assertEquals(
                WidgetDisplaySettings(showClasses = true, showLearning = false),
                secondRepo.readSettings().settings
            )

            val learningOnly = secondRepo.save(showClasses = false, showLearning = true)
            assertEquals(
                WidgetSettingsSaveResult.Saved(WidgetDisplaySettings(showClasses = false, showLearning = true)),
                learningOnly
            )
            secondJob.cancelAndJoin()

            val thirdDataStore = createRealDataStore(file, thirdJob)
            val thirdRepo = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(thirdDataStore))
            val restored = thirdRepo.readSettings()
            assertEquals(WidgetDisplaySettings(showClasses = false, showLearning = true), restored.settings)
            assertNull(restored.readError)
        } finally {
            firstJob.cancelAndJoin()
            secondJob.cancelAndJoin()
            thirdJob.cancelAndJoin()
        }
    }

    @Test
    fun disablingBothOptionsIsRejectedAtRepositoryAndUseCaseLevels() = runBlocking {
        val file = newDataStoreFile("min-one")
        val job = SupervisorJob()
        try {
            val dataStore = createRealDataStore(file, job)
            val repository = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(dataStore))
            var refreshCount = 0
            val useCase = SaveWidgetDisplaySettingsUseCase(
                repository = repository,
                refreshRequester = WidgetRefreshRequester { refreshCount += 1 }
            )

            // 수업만 활성화한 상태에서 마지막 활성 항목(수업) 해제를 시도한다.
            val disableLearning = useCase.setOptionEnabled(WidgetDisplayOption.LEARNING, false)
            assertTrue(disableLearning is WidgetSettingsSaveResult.Saved)
            assertEquals(1, refreshCount)

            val disableLastClass = useCase.setOptionEnabled(WidgetDisplayOption.CLASSES, false)
            assertEquals(
                WidgetSettingsSaveResult.MinimumOneRequired(
                    WidgetDisplaySettings(showClasses = true, showLearning = false)
                ),
                disableLastClass
            )
            assertEquals(1, refreshCount)

            val saveBothFalseDirect = repository.save(showClasses = false, showLearning = false)
            assertEquals(
                WidgetSettingsSaveResult.MinimumOneRequired(
                    WidgetDisplaySettings(showClasses = true, showLearning = false)
                ),
                saveBothFalseDirect
            )

            val saveBothFalseUseCase = useCase(showClasses = false, showLearning = false)
            assertEquals(
                WidgetSettingsSaveResult.MinimumOneRequired(
                    WidgetDisplaySettings(showClasses = true, showLearning = false)
                ),
                saveBothFalseUseCase
            )
            assertEquals(1, refreshCount)
            assertEquals(
                WidgetDisplaySettings(showClasses = true, showLearning = false),
                repository.readSettings().settings
            )
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun concurrentOppositeDisablesNeverPersistBothFalse() = runBlocking {
        val file = newDataStoreFile("concurrent")
        val job = SupervisorJob()
        try {
            val dataStore = createRealDataStore(file, job)
            val repository = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(dataStore))

            val results = listOf(
                async(Dispatchers.Default) {
                    repository.setOptionEnabled(WidgetDisplayOption.CLASSES, false)
                },
                async(Dispatchers.Default) {
                    repository.setOptionEnabled(WidgetDisplayOption.LEARNING, false)
                }
            ).awaitAll()

            val savedCount = results.count { result -> result is WidgetSettingsSaveResult.Saved }
            val rejectedCount = results.count { result -> result is WidgetSettingsSaveResult.MinimumOneRequired }
            assertEquals(1, savedCount)
            assertEquals(1, rejectedCount)

            val finalSettings = repository.readSettings().settings
            assertTrue(finalSettings.showClasses || finalSettings.showLearning)
            assertFalse(finalSettings.showClasses && finalSettings.showLearning)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun rapidSequentialChangesKeepFinalValidStateAndRefreshCountConsistent() = runBlocking {
        val file = newDataStoreFile("rapid")
        val job = SupervisorJob()
        try {
            val dataStore = createRealDataStore(file, job)
            val repository = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(dataStore))
            var refreshCount = 0
            val useCase = SaveWidgetDisplaySettingsUseCase(
                repository = repository,
                refreshRequester = WidgetRefreshRequester { refreshCount += 1 }
            )

            assertTrue(useCase.setOptionEnabled(WidgetDisplayOption.CLASSES, false) is WidgetSettingsSaveResult.Saved)
            assertTrue(useCase.setOptionEnabled(WidgetDisplayOption.LEARNING, false) is WidgetSettingsSaveResult.MinimumOneRequired)
            assertTrue(useCase.setOptionEnabled(WidgetDisplayOption.CLASSES, true) is WidgetSettingsSaveResult.Saved)
            assertTrue(useCase.setOptionEnabled(WidgetDisplayOption.LEARNING, false) is WidgetSettingsSaveResult.Saved)
            assertTrue(useCase.setOptionEnabled(WidgetDisplayOption.CLASSES, false) is WidgetSettingsSaveResult.MinimumOneRequired)

            assertEquals(3, refreshCount)
            assertEquals(
                WidgetDisplaySettings(showClasses = true, showLearning = false),
                repository.readSettings().settings
            )
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun widgetSettingsSurviveLogoutAndSelectedSemesterChangesAndClear() = runBlocking {
        val semesterFile = newDataStoreFile("selected_semester")
        val widgetFile = newDataStoreFile("widget_display_settings")
        val ioJob = SupervisorJob()
        val repoScope = CoroutineScope(ioJob + Dispatchers.Default)
        try {
            val semesterDataStore = createRealDataStore(semesterFile, ioJob)
            val widgetDataStore = createRealDataStore(widgetFile, ioJob)
            val semesterStore = DataStoreSelectedSemesterStore(semesterDataStore)
            val widgetRepository = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(widgetDataStore))

            // 1. 위젯 설정을 '학습만 표시'로 저장
            assertEquals(
                WidgetSettingsSaveResult.Saved(WidgetDisplaySettings(showClasses = false, showLearning = true)),
                widgetRepository.save(showClasses = false, showLearning = true)
            )

            // 2. 실제 AuthRepositoryImpl + SemesterRepositoryImpl 흐름에서 학기 선택·변경·로그아웃 실행
            val termA = SemesterOption(20261, "2026-1", semester = Semester(2026, "1학기"))
            val termB = SemesterOption(20262, "2026-2", semester = Semester(2026, "2학기"))
            val termCallbackReady = CompletableDeferred<(SemesterListResult) -> Unit>()
            val semesterSource = object : SemesterDataSource {
                override fun getTerms(completion: (SemesterListResult) -> Unit) {
                    termCallbackReady.complete(completion)
                }
            }
            lateinit var semesterRepository: SemesterRepositoryImpl
            val authRepository = AuthRepositoryImpl(
                object : AuthDataSource {
                    override fun login(
                        studentNumber: String,
                        password: String,
                        completion: (AuthFailure?) -> Unit
                    ) = completion(null)

                    override fun logout(completion: (Boolean) -> Unit) = completion(true)
                }
            ) { completion ->
                repoScope.launch {
                    val cleaned = try {
                        semesterRepository.clearForLogout()
                        true
                    } catch (_: Exception) {
                        false
                    }
                    completion(cleaned)
                }
            }
            semesterRepository = SemesterRepositoryImpl(
                auth = authRepository,
                source = semesterSource,
                store = semesterStore,
                scope = repoScope
            )

            authRepository.login("20240001", "synthetic-password")
            val callback = withTimeout(5_000) { termCallbackReady.await() }
            callback(SemesterListResult(listOf(termA, termB)))
            withTimeout(5_000) {
                semesterRepository.state.first { state -> state.options.size == 2 }
            }

            // 학기 A 선택 → 학기 B 변경 (내부적으로 DataStoreSelectedSemesterStore.write -> preferences.clear() 호출)
            semesterRepository.select(termA)
            assertEquals(termA, semesterStore.read("20240001"))
            assertEquals(
                WidgetDisplaySettings(showClasses = false, showLearning = true),
                widgetRepository.readSettings().settings
            )

            semesterRepository.select(termB)
            assertEquals(termB, semesterStore.read("20240001"))
            assertEquals(
                WidgetDisplaySettings(showClasses = false, showLearning = true),
                widgetRepository.readSettings().settings
            )

            // 로그아웃 수행 (내부적으로 DataStoreSelectedSemesterStore.clear() 호출)
            authRepository.logout()
            withTimeout(5_000) {
                authRepository.state.first { state -> !state.isCleaningUp && state.session == null }
            }
            assertNull(semesterStore.read("20240001"))
            assertNull(semesterRepository.state.value.selected)

            // 로그아웃 이후에도 비민감 위젯 설정은 그대로 유지된다.
            val afterLogout = widgetRepository.readSettings()
            assertEquals(WidgetDisplaySettings(showClasses = false, showLearning = true), afterLogout.settings)
            assertNull(afterLogout.readError)
        } finally {
            ioJob.cancelAndJoin()
        }
    }

    @Test
    fun corruptedDataStoreFileRecoversToDefaultWithoutHidingErrorAndAllowsSubsequentSave() = runBlocking {
        val file = newDataStoreFile("corrupted")
        file.writeBytes(byteArrayOf(0x00, 0x7F, -0x01, 0x13, 0x42, -0x55))
        val job = SupervisorJob()
        try {
            val tracker = WidgetPreferencesCorruptionTracker()
            val dataStore = createRealDataStore(
                file = file,
                job = job,
                corruptionHandler = widgetPreferencesCorruptionHandler(tracker)
            )
            val repository = WidgetSettingsRepositoryImpl(
                DataStoreWidgetPreferencesStore(
                    dataStore = dataStore,
                    corruptionTracker = tracker
                )
            )

            val recovered = repository.readSettings()
            assertEquals(WidgetDisplaySettings.DEFAULT, recovered.settings)
            assertEquals(WidgetSettingsReadError.CORRUPTED_RECOVERED, recovered.readError)

            val saved = repository.setOptionEnabled(WidgetDisplayOption.LEARNING, false)
            assertEquals(
                WidgetSettingsSaveResult.Saved(WidgetDisplaySettings(showClasses = true, showLearning = false)),
                saved
            )
            val afterSave = repository.readSettings()
            assertEquals(WidgetDisplaySettings(showClasses = true, showLearning = false), afterSave.settings)
            assertNull(afterSave.readError)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun logicallyInvalidBothFalsePreferencesFallbackToDefaultWithCorruptionError() = runBlocking {
        val file = newDataStoreFile("logical-corrupt")
        val job = SupervisorJob()
        try {
            val dataStore = createRealDataStore(file, job)
            // 외부 손상이나 비정상 기록으로 두 키가 모두 false인 파일을 가정한다.
            dataStore.edit { preferences ->
                preferences[DataStoreWidgetPreferencesStore.SHOW_CLASSES_KEY] = false
                preferences[DataStoreWidgetPreferencesStore.SHOW_LEARNING_KEY] = false
            }

            val repository = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(dataStore))
            val readSnapshot = repository.readSettings()
            assertEquals(WidgetDisplaySettings.DEFAULT, readSnapshot.settings)
            assertEquals(WidgetSettingsReadError.CORRUPTED_RECOVERED, readSnapshot.readError)

            // 이후 개별 옵션 변경 시 안전 기본값(true, true) 기준으로 정상 복구 저장된다.
            val saved = repository.setOptionEnabled(WidgetDisplayOption.CLASSES, false)
            assertEquals(
                WidgetSettingsSaveResult.Saved(WidgetDisplaySettings(showClasses = false, showLearning = true)),
                saved
            )
            assertNull(repository.readSettings().readError)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun ioAndCorruptionExceptionsSurfaceReadAndWriteFailuresSafely() = runBlocking {
        val ioFailingDataStore = FailingDataStore(IOException("disk read error"))
        val ioRepo = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(ioFailingDataStore))

        val ioRead = ioRepo.readSettings()
        assertEquals(WidgetDisplaySettings.DEFAULT, ioRead.settings)
        assertEquals(WidgetSettingsReadError.READ_FAILED, ioRead.readError)
        assertEquals(WidgetSettingsReadError.READ_FAILED, ioRepo.observeSettings().first().readError)

        val ioWrite = ioRepo.save(showClasses = true, showLearning = false)
        assertTrue(ioWrite is WidgetSettingsSaveResult.SaveFailed)
        assertEquals(
            WidgetSettingsReadError.READ_FAILED,
            (ioWrite as WidgetSettingsSaveResult.SaveFailed).readError
        )

        val corruptDataStore = FailingDataStore(CorruptionException("broken protobuf"))
        val corruptRepo = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(corruptDataStore))
        val corruptRead = corruptRepo.readSettings()
        assertEquals(WidgetDisplaySettings.DEFAULT, corruptRead.settings)
        assertEquals(WidgetSettingsReadError.CORRUPTED_RECOVERED, corruptRead.readError)
    }

    @Test
    fun refreshFailureAfterDurableSaveDoesNotRevertSavedSettings() = runBlocking {
        val file = newDataStoreFile("refresh-failure")
        val job = SupervisorJob()
        try {
            val dataStore = createRealDataStore(file, job)
            val repository = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(dataStore))
            var attemptedRefresh = 0
            val useCase = SaveWidgetDisplaySettingsUseCase(
                repository = repository,
                refreshRequester = WidgetRefreshRequester {
                    attemptedRefresh += 1
                    throw IllegalStateException("Glance update transient error")
                }
            )

            val result = useCase.setOptionEnabled(WidgetDisplayOption.CLASSES, false)
            assertEquals(
                WidgetSettingsSaveResult.Saved(WidgetDisplaySettings(showClasses = false, showLearning = true)),
                result
            )
            assertEquals(1, attemptedRefresh)
            assertEquals(
                WidgetDisplaySettings(showClasses = false, showLearning = true),
                repository.readSettings().settings
            )
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun serializedMutexInRepositoryProtectsFakeStoreConcurrency() = runTest {
        val fakeStore = GatedFakePreferencesStore()
        val repository = WidgetSettingsRepositoryImpl(fakeStore)

        val gate = CompletableDeferred<Unit>()
        fakeStore.writeGate = gate

        val first = async { repository.setOptionEnabled(WidgetDisplayOption.CLASSES, false) }
        runCurrent()
        val second = async { repository.setOptionEnabled(WidgetDisplayOption.LEARNING, false) }
        runCurrent()

        gate.complete(Unit)
        val firstResult = first.await()
        val secondResult = second.await()

        assertEquals(
            WidgetSettingsSaveResult.Saved(WidgetDisplaySettings(showClasses = false, showLearning = true)),
            firstResult
        )
        assertEquals(
            WidgetSettingsSaveResult.MinimumOneRequired(WidgetDisplaySettings(showClasses = false, showLearning = true)),
            secondResult
        )
    }

    private fun newDataStoreFile(prefix: String): File {
        return File(tempFolder.root, "$prefix-${System.nanoTime()}.preferences_pb")
    }

    private fun createRealDataStore(
        file: File,
        job: kotlinx.coroutines.Job,
        corruptionHandler: ReplaceFileCorruptionHandler<Preferences>? = null
    ): DataStore<Preferences> {
        // Windows JVM 로컬 단위 테스트에서는 Android FileStorage의 File.renameTo가 기존 파일 덮어쓰기에 실패한다.
        // OkioStorage + PreferencesSerializer는 Java NIO atomicMove(REPLACE_EXISTING)로 실제 Preferences 파일을 검증한다.
        return DataStoreFactory.create(
            storage = OkioStorage(
                fileSystem = FileSystem.SYSTEM,
                serializer = PreferencesSerializer,
                producePath = { file.absolutePath.toPath() }
            ),
            corruptionHandler = corruptionHandler,
            scope = CoroutineScope(job + Dispatchers.IO)
        )
    }

    private class FailingDataStore(
        private val failure: Throwable
    ) : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw failure }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            throw failure
        }
    }

    private class GatedFakePreferencesStore : WidgetPreferencesStore {
        private val state = MutableStateFlow<WidgetPreferencesReadResult>(
            WidgetPreferencesReadResult.Loaded(WidgetDisplaySettings.DEFAULT)
        )
        var current: WidgetDisplaySettings = WidgetDisplaySettings.DEFAULT
        var writeGate: CompletableDeferred<Unit>? = null

        override val data: Flow<WidgetPreferencesReadResult> = state

        override suspend fun read(): WidgetPreferencesReadResult = state.value

        override suspend fun write(settings: WidgetDisplaySettings): WidgetPreferencesWriteResult {
            writeGate?.await()
            current = settings
            state.value = WidgetPreferencesReadResult.Loaded(settings)
            return WidgetPreferencesWriteResult.Saved(settings)
        }

        override suspend fun updateOption(
            option: WidgetDisplayOption,
            enabled: Boolean
        ): WidgetPreferencesWriteResult {
            writeGate?.await()
            val nextClasses = if (option == WidgetDisplayOption.CLASSES) enabled else current.showClasses
            val nextLearning = if (option == WidgetDisplayOption.LEARNING) enabled else current.showLearning
            if (!nextClasses && !nextLearning) {
                return WidgetPreferencesWriteResult.MinimumOneRequired(current)
            }
            val next = WidgetDisplaySettings(nextClasses, nextLearning)
            current = next
            state.value = WidgetPreferencesReadResult.Loaded(next)
            return WidgetPreferencesWriteResult.Saved(next)
        }
    }
}
