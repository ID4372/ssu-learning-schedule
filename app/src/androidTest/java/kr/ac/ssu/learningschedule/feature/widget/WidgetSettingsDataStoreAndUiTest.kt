package kr.ac.ssu.learningschedule.feature.widget

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.app.navigation.AppNavHost
import kr.ac.ssu.learningschedule.app.settings.presentation.SettingsViewModel
import kr.ac.ssu.learningschedule.app.settings.presentation.WIDGET_CLASSES_SWITCH_DESCRIPTION
import kr.ac.ssu.learningschedule.app.settings.presentation.WIDGET_LEARNING_SWITCH_DESCRIPTION
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.core.datastore.DataStoreSelectedSemesterStore
import kr.ac.ssu.learningschedule.core.datastore.DataStoreWidgetPreferencesStore
import kr.ac.ssu.learningschedule.core.datastore.WidgetPreferencesCorruptionTracker
import kr.ac.ssu.learningschedule.core.datastore.widgetPreferencesCorruptionHandler
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.feature.account.SemesterUiHarness
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterListResult
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginViewModel
import kr.ac.ssu.learningschedule.feature.widget.data.repository.WidgetSettingsRepositoryImpl
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplayOption
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsReadError
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsSaveResult
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshRequester
import kr.ac.ssu.learningschedule.feature.widget.domain.usecase.SaveWidgetDisplaySettingsUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetSettingsDataStoreAndUiTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun realWidgetDataStorePersistsAcrossReopenSurvivesSemesterClearAndRecoversCorruption() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val semesterFile = File(context.cacheDir, "test-semester-${System.nanoTime()}.preferences_pb")
        val widgetFile = File(context.cacheDir, "test-widget-settings-${System.nanoTime()}.preferences_pb")
        val corruptedFile = File(context.cacheDir, "test-widget-corrupt-${System.nanoTime()}.preferences_pb")
        val firstJob = SupervisorJob()
        val secondJob = SupervisorJob()
        val corruptJob = SupervisorJob()
        try {
            val semesterStore = DataStoreSelectedSemesterStore(
                PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(firstJob + Dispatchers.IO),
                    produceFile = { semesterFile }
                )
            )
            val firstWidgetRepo = WidgetSettingsRepositoryImpl(
                DataStoreWidgetPreferencesStore(
                    PreferenceDataStoreFactory.create(
                        scope = CoroutineScope(firstJob + Dispatchers.IO),
                        produceFile = { widgetFile }
                    )
                )
            )

            assertEquals(WidgetDisplaySettings.DEFAULT, firstWidgetRepo.readSettings().settings)
            assertEquals(
                WidgetSettingsSaveResult.Saved(WidgetDisplaySettings(showClasses = true, showLearning = false)),
                firstWidgetRepo.setOptionEnabled(WidgetDisplayOption.LEARNING, false)
            )

            // 학기 저장·초기화가 별도 파일의 위젯 설정을 지우지 않는지 검증한다.
            val term = SemesterOption(20262, "2026-2", semester = Semester(2026, "2학기"))
            semesterStore.write("synthetic-A", term)
            semesterStore.clear()
            assertNull(semesterStore.read("synthetic-A"))
            assertEquals(
                WidgetDisplaySettings(showClasses = true, showLearning = false),
                firstWidgetRepo.readSettings().settings
            )
            firstJob.cancelAndJoin()

            // DataStore 재생성(앱 재시작 시뮬레이션) 후 설정 복원 확인.
            val reopenedRepo = WidgetSettingsRepositoryImpl(
                DataStoreWidgetPreferencesStore(
                    PreferenceDataStoreFactory.create(
                        scope = CoroutineScope(secondJob + Dispatchers.IO),
                        produceFile = { widgetFile }
                    )
                )
            )
            val reopened = reopenedRepo.readSettings()
            assertEquals(WidgetDisplaySettings(showClasses = true, showLearning = false), reopened.settings)
            assertNull(reopened.readError)

            // 손상된 DataStore 파일 복구 및 오류 비은닉 확인.
            corruptedFile.writeBytes(byteArrayOf(0x01, -0x02, 0x7F, 0x55, -0x10))
            val tracker = WidgetPreferencesCorruptionTracker()
            val corruptedRepo = WidgetSettingsRepositoryImpl(
                DataStoreWidgetPreferencesStore(
                    dataStore = PreferenceDataStoreFactory.create(
                        corruptionHandler = widgetPreferencesCorruptionHandler(tracker),
                        scope = CoroutineScope(corruptJob + Dispatchers.IO),
                        produceFile = { corruptedFile }
                    ),
                    corruptionTracker = tracker
                )
            )
            val recovered = corruptedRepo.readSettings()
            assertEquals(WidgetDisplaySettings.DEFAULT, recovered.settings)
            assertEquals(WidgetSettingsReadError.CORRUPTED_RECOVERED, recovered.readError)
        } finally {
            firstJob.cancelAndJoin()
            secondJob.cancelAndJoin()
            corruptJob.cancelAndJoin()
            semesterFile.delete()
            widgetFile.delete()
            corruptedFile.delete()
        }
    }

    @Test
    fun settingsScreenTogglesSaveImmediatelyPreventBothOffAndPersistAcrossReentryAndLogout() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val widgetFile = File(context.cacheDir, "ui-widget-settings-${System.nanoTime()}.preferences_pb")
        val dataStoreJob = SupervisorJob()
        val refreshCount = AtomicInteger(0)

        val termA = SemesterOption(11, "합성 학기 A")
        val termB = SemesterOption(22, "합성 학기 B")
        lateinit var semesters: SemesterUiHarness
        val auth = AuthRepositoryImpl(object : AuthDataSource {
            override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) =
                completion(null)

            override fun logout(completion: (Boolean) -> Unit) = completion(true)
        }) { completion ->
            semesters.scope.launch {
                semesters.repository.clearForLogout()
                completion(true)
            }
        }
        val loginViewModel = LoginViewModel(auth)
        semesters = SemesterUiHarness(auth)

        val widgetDataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(dataStoreJob + Dispatchers.IO),
            produceFile = { widgetFile }
        )
        val widgetRepository = WidgetSettingsRepositoryImpl(DataStoreWidgetPreferencesStore(widgetDataStore))
        val saveUseCase = SaveWidgetDisplaySettingsUseCase(
            repository = widgetRepository,
            refreshRequester = WidgetRefreshRequester { refreshCount.incrementAndGet() }
        )
        val settingsViewModel = SettingsViewModel(widgetRepository, saveUseCase)

        try {
            compose.runOnIdle { auth.login("synthetic-A", "synthetic-password") }
            compose.setContent {
                SsuScheduleTheme {
                    AppNavHost(
                        isPreviewEnabled = false,
                        loginViewModel = loginViewModel,
                        semesterViewModel = semesters.model,
                        settingsViewModel = settingsViewModel
                    )
                }
            }
            compose.waitUntil(timeoutMillis = 5_000) { semesters.callback != null }
            compose.runOnIdle { requireNotNull(semesters.callback).invoke(SemesterListResult(listOf(termA, termB))) }
            compose.waitForIdle()

            // 초기 학기 A 선택 후 설정 화면(S08) 진입
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))[0]
                .performScrollTo()
                .performClick()
            click("학기 적용")
            click("설정")

            val classesSwitch = compose.onNodeWithContentDescription(WIDGET_CLASSES_SWITCH_DESCRIPTION)
            val learningSwitch = compose.onNodeWithContentDescription(WIDGET_LEARNING_SWITCH_DESCRIPTION)

            compose.waitUntil(timeoutMillis = 5_000) { settingsViewModel.uiState.value.isLoaded }
            classesSwitch.performScrollTo().assertIsDisplayed().assertIsOn()
            learningSwitch.performScrollTo().assertIsDisplayed().assertIsOn()

            // 1. 수업 일정 표시 OFF -> 즉시 저장 + 위젯 갱신 요청 + 학습 토글이 마지막 활성 항목으로 표시
            classesSwitch.performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000) {
                !settingsViewModel.uiState.value.isSaving && !settingsViewModel.uiState.value.showClasses
            }
            classesSwitch.assertIsOff()
            learningSwitch.assertIsOn()
            learningSwitch.assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "켜짐, 마지막 활성 항목")
            )
            assertEquals(1, refreshCount.get())

            // 2. 마지막 활성 항목(학습) 해제 시도 -> 차단, 검증 오류 표시, 추가 갱신 요청 없음
            learningSwitch.performScrollTo().performClick()
            compose.waitForIdle()
            learningSwitch.assertIsOn()
            classesSwitch.assertIsOff()
            compose.onNodeWithText("위젯 표시 항목은 최소 한 종류 이상 선택해야 합니다.")
                .performScrollTo()
                .assertIsDisplayed()
            assertEquals(1, refreshCount.get())

            // 3. 수업 ON -> 학습 OFF(수업만 활성화)
            classesSwitch.performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000) {
                !settingsViewModel.uiState.value.isSaving && settingsViewModel.uiState.value.showClasses
            }
            learningSwitch.performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000) {
                !settingsViewModel.uiState.value.isSaving && !settingsViewModel.uiState.value.showLearning
            }
            classesSwitch.assertIsOn()
            learningSwitch.assertIsOff()
            assertEquals(3, refreshCount.get())

            // 4. S08 이탈 후 재진입 및 학기 변경 후에도 위젯 설정 유지
            click("뒤로")
            click("설정")
            classesSwitch.performScrollTo().assertIsOn()
            learningSwitch.performScrollTo().assertIsOff()

            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))[1]
                .performScrollTo()
                .performClick()
            click("학기 적용")
            compose.onNodeWithText("현재 선택 학기: ${termB.displayName}").performScrollTo().assertIsDisplayed()
            classesSwitch.performScrollTo().assertIsOn()
            learningSwitch.performScrollTo().assertIsOff()

            // 5. 로그아웃 후 선택 학기는 삭제되지만 비민감 위젯 설정은 유지된다.
            click("로그아웃")
            compose.onNodeWithText("학번").assertIsDisplayed()
            compose.runOnIdle { assertNull(semesters.store.value) }

            val persistedAfterLogout = runBlocking { widgetRepository.readSettings() }
            assertEquals(
                WidgetDisplaySettings(showClasses = true, showLearning = false),
                persistedAfterLogout.settings
            )
            assertNull(persistedAfterLogout.readError)

            // 6. 재로그인 후 학기 선택 → 설정 화면 재진입 시 기존 위젯 설정 복원
            compose.runOnIdle { auth.login("synthetic-B", "synthetic-password") }
            compose.waitUntil(timeoutMillis = 5_000) { semesters.callback != null }
            compose.runOnIdle { requireNotNull(semesters.callback).invoke(SemesterListResult(listOf(termA))) }
            compose.waitForIdle()
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))[0]
                .performScrollTo()
                .performClick()
            click("학기 적용")
            click("설정")
            classesSwitch.performScrollTo().assertIsOn()
            learningSwitch.performScrollTo().assertIsOff()
            assertTrue(refreshCount.get() >= 3)
        } finally {
            settingsViewModel.viewModelScope.cancel()
            semesters.close()
            loginViewModel.viewModelScope.cancel()
            runBlocking { dataStoreJob.cancelAndJoin() }
            widgetFile.delete()
        }
    }

    private fun click(text: String) {
        val node = compose.onNode(hasText(text) and hasClickAction())
        if (text != "설정" && text != "뒤로") {
            node.performScrollTo()
        }
        node.performClick()
        compose.waitForIdle()
    }
}
