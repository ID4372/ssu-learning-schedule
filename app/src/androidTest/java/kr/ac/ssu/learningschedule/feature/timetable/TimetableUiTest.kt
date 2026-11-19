package kr.ac.ssu.learningschedule.feature.timetable

import androidx.compose.ui.test.*
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kr.ac.ssu.learningschedule.core.database.*
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.RoomTimetableCache
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.feature.account.SemesterUiHarness
import kr.ac.ssu.learningschedule.feature.account.data.integration.*
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.*
import kr.ac.ssu.learningschedule.feature.timetable.data.repository.TimetableRepositoryImpl
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class TimetableUiTest {
    @get:Rule val compose = createComposeRule()
    private val auth = AuthRepositoryImpl(object : AuthDataSource {
        override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) = completion(null)
        override fun logout(completion: (Boolean) -> Unit) = completion(true)
    })
    private val semesters = SemesterUiHarness(auth)
    private var completion: ((TimetableRemoteResult) -> Unit)? = null
    private var requested: kr.ac.ssu.learningschedule.core.domain.model.Semester? = null
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
    private val repository = TimetableRepositoryImpl(auth, semesters.repository,
        TimetableRemoteDataSource { semester, _, callback -> requested = semester; completion = callback }, semesters.scope,
        cache = RoomTimetableCache(database, SubjectStorageCoordinator(database)))
    private val model = TimetableViewModel(repository, semesters.repository, auth)
    @After fun close() { model.viewModelScope.cancel(); semesters.close(); database.close() }

    @Test fun explicitScopeIsSavedBeforeFetchingAndRowsDisappearAfterLogout() {
        launch()
        compose.onNodeWithText("u-SAINT 학년도 (4자리)").performScrollTo().performTextInput("2026")
        click("2학기"); click("이 학기에 연결해 저장")
        compose.waitUntil { completion != null }
        compose.runOnIdle {
            assertEquals("2학기", requested!!.term)
            assertEquals(2026, requested!!.academicYear)
            assertEquals(requested, semesters.store.value!!.semester)
            completion!!(TimetableRemoteResult(RemoteTimetable("2026학년도", "2학기", listOf(
                RemoteTimetableCell("TUESDAY", "2교시", "", "합성 수업", null, "09:00-10:15", "합성 강의실")))))
        }
        compose.waitUntil { model.uiState.value.rows.isNotEmpty() }
        compose.onNodeWithText("합성 수업", substring = true).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { auth.logout() }
        compose.onNodeWithText("합성 수업", substring = true).assertDoesNotExist()
    }

    @Test fun failedScopeSaveDoesNotFetchOrTreatUnknownScopeAsEmpty() {
        launch()
        compose.runOnIdle { semesters.store.fail = true }
        compose.onNodeWithText("u-SAINT 학년도 (4자리)").performScrollTo().performTextInput("2025")
        click("1학기"); click("이 학기에 연결해 저장")
        compose.onNodeWithText("조회 학기 연결 저장에 실패했습니다. 다시 시도해 주세요.").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertNull(completion); assertNull(semesters.store.value!!.semester) }
        compose.onNodeWithText("선택한 학기의 시간표 조회 결과가 0건입니다.").assertDoesNotExist()
    }

    @Test fun roomBackedRowsRemainDuringRefreshAndFailureThenNormalEmptyClearsRows() {
        launch()
        compose.onNodeWithText("u-SAINT 학년도 (4자리)").performScrollTo().performTextInput("2026")
        click("2학기"); click("이 학기에 연결해 저장")
        compose.waitUntil { completion != null }
        compose.runOnIdle {
            completion!!(TimetableRemoteResult(RemoteTimetable("2026", "2학기", listOf(
                RemoteTimetableCell("TUESDAY", "2교시", null, "합성 캐시", null, "09:00-10:15", null)))))
        }
        compose.waitUntil { repository.state.value.status == kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableStatus.READY }
        val success = repository.state.value.succeededAt
        compose.runOnIdle { model.refresh() }
        compose.waitUntil { model.uiState.value.loading }
        compose.onNodeWithText("합성 캐시", substring = true).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { completion!!(TimetableRemoteResult(failure = kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure.NETWORK)) }
        compose.waitUntil { repository.state.value.failure != null }
        compose.onNodeWithText("합성 캐시", substring = true).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(success, repository.state.value.succeededAt); model.refresh() }
        compose.waitUntil { model.uiState.value.loading }
        compose.runOnIdle { completion!!(TimetableRemoteResult(RemoteTimetable("2026", "2학기", emptyList()))) }
        compose.waitUntil { repository.state.value.status == kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableStatus.EMPTY }
        compose.onNodeWithText("합성 캐시", substring = true).assertDoesNotExist()
        compose.onNodeWithText("선택한 학기의 시간표 조회 결과가 0건입니다.").performScrollTo().assertIsDisplayed()
    }

    private fun launch() {
        compose.runOnIdle { auth.login("synthetic-A", "synthetic") }
        compose.waitUntil { semesters.callback != null }
        compose.runOnIdle { semesters.callback!!(SemesterListResult(listOf(SemesterOption(11, "합성 LMS 학기")))) }
        compose.runOnIdle { runBlocking { semesters.repository.select(SemesterOption(11, "합성 LMS 학기")) } }
        compose.setContent { SsuScheduleTheme { LiveTimetableScreen(model) } }
    }
    private fun click(text: String) {
        compose.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
    }
}
