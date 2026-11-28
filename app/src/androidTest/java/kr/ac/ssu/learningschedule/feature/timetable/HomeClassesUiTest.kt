package kr.ac.ssu.learningschedule.feature.timetable

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.*
import java.util.concurrent.atomic.AtomicReference
import kr.ac.ssu.learningschedule.app.home.presentation.HomeClasses
import kr.ac.ssu.learningschedule.app.home.presentation.HomeClassCards
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.core.platform.browser.ExternalLinkLauncher
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.*
import kr.ac.ssu.learningschedule.feature.timetable.presentation.detail.ClassDetailScreen
import kr.ac.ssu.learningschedule.feature.timetable.presentation.detail.ClassCourseOption
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class HomeClassesUiTest {
    @get:Rule val compose = createComposeRule()
    private fun instant(time: String) = LocalDate.of(2026, 11, 16).atTime(LocalTime.parse(time))
        .atZone(TIMETABLE_ZONE).toInstant()
    private fun entry(id: String, start: String, end: String): TimetableEntry {
        val subject = Subject("합성 $id", "https://courses.example.test/course/$id")
        val session = ClassSession(subject, DayOfWeek.MONDAY, "R$id", LocalTime.parse(start), LocalTime.parse(end))
        return TimetableEntry(TimetableObservation(subject, subject.nameAndSection, session.dayOfWeek, null,
            null, null, session.classroom, session), TimetableClassKey(AuthSession("synthetic", 1), 11,
            1, 2026, "2학기", "snapshot", id))
    }
    private val entries = listOf(entry("A", "09:00", "11:00"), entry("D", "09:00", "10:30"),
        entry("B", "11:00", "12:00"), entry("C", "11:00", "13:00"))
    @Test fun multipleCurrentAndNextCardsReturnExactStorageKeys() {
        val clicked = mutableListOf<TimetableClassKey>()
        compose.setContent { Column { HomeClassCards(TimetableUiState(entries = entries, hasSnapshot = true), instant("09:00"), clicked::add) } }
        entries.forEach { entry ->
            compose.onNode(hasText(entry.title) and hasClickAction()).performClick()
        }
        assertEquals(entries.map { it.key }, clicked)
        compose.onNodeWithText("API 해석 시간표 기준 · 공식 u-SAINT 대조 필요").assertDoesNotExist()
    }
    @Test fun missingSnapshotDoesNotClaimNormalEmptyAndLogoutDropsCards() {
        val state = mutableStateOf(TimetableUiState(entries = entries, hasSnapshot = true))
        compose.setContent { Column { HomeClassCards(state.value, instant("09:00"), {}) } }
        compose.onNodeWithText("합성 A").assertExists()
        compose.runOnIdle { state.value = TimetableUiState() }
        compose.onNodeWithText("합성 A").assertDoesNotExist()
        compose.onNodeWithText("현재 수업 없음").assertDoesNotExist()
        compose.runOnIdle { state.value = TimetableUiState(hasSnapshot = true) }
        compose.onNodeWithText("현재 수업 없음").assertExists()
        compose.onNodeWithText("오늘 남은 수업 없음").assertExists()
    }
    private class Owner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }
    @Test fun activeScreenReevaluatesAtStartBoundaryWithoutRepositoryChange() {
        val time = AtomicReference(instant("08:59:59.900"))
        val clock = object : Clock() {
            override fun getZone(): ZoneId = ZoneOffset.UTC
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant(): Instant = time.get()
        }
        compose.setContent { Column { HomeClasses(TimetableUiState(entries = entries, hasSnapshot = true), {}, clock) } }
        compose.onNodeWithText("현재 수업 없음").assertExists()
        compose.runOnIdle { time.set(instant("09:00")) }
        compose.waitUntil { compose.onAllNodesWithText("합성 B").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("현재 수업 없음").assertDoesNotExist()
        compose.onNodeWithText("합성 A").assertExists()
    }
    @Test fun resumingRechecksClockAndBackgroundStopsTimer() {
        lateinit var owner: Owner
        val time = AtomicReference(instant("08:59"))
        val clock = object : Clock() {
            override fun getZone(): ZoneId = ZoneOffset.UTC
            override fun withZone(zone: ZoneId): Clock = this
            override fun instant(): Instant = time.get()
        }
        compose.runOnIdle { owner = Owner(); owner.registry.currentState = Lifecycle.State.RESUMED }
        compose.setContent { CompositionLocalProvider(LocalLifecycleOwner provides owner) {
            Column { HomeClasses(TimetableUiState(entries = entries, hasSnapshot = true), {}, clock) }
        } }
        compose.onNodeWithText("현재 수업 없음").assertExists()
        compose.runOnIdle { owner.registry.currentState = Lifecycle.State.CREATED; time.set(instant("11:00")) }
        compose.onNodeWithText("현재 수업 없음").assertExists()
        compose.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        compose.waitUntil { compose.onAllNodesWithText("오늘 남은 수업 없음").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("합성 B").assertExists()
        compose.onNodeWithText("합성 A").assertDoesNotExist()
        compose.runOnIdle { owner.registry.currentState = Lifecycle.State.DESTROYED }
    }
    @Test fun launchContractHasOnlyApprovedUrlAndFailureIsContained() {
        val link = ResolveCourseLinkUseCase { it.toString() == "https://courses.example.test/course/A" }(entries[0].observation.subject) as CourseLink.Available
        var captured: Intent? = null
        assertTrue(ExternalLinkLauncher { captured = it }.open(link.url))
        assertEquals(Intent.ACTION_VIEW, captured!!.action)
        assertEquals(link.url, captured!!.dataString)
        assertNull(captured!!.extras)
        assertNull(captured!!.clipData)
        assertTrue(captured!!.hasCategory(Intent.CATEGORY_BROWSABLE))
        assertFalse(ExternalLinkLauncher { throw ActivityNotFoundException() }.open(link.url))
        assertFalse(ExternalLinkLauncher { throw SecurityException() }.open(link.url))
    }
    @Test fun verifiedSyntheticDetailLaunchFailureShowsMessage() {
        val state = TimetableUiState(detailToken = "opaque", detail = entries[0])
        compose.setContent { ClassDetailScreen(state, "opaque", ResolveCourseLinkUseCase { true }, { false }) }
        compose.onNodeWithText("LMS 강좌 바로가기").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithText("외부 브라우저를 열 수 없습니다. 설치된 브라우저를 확인해 주세요.").performScrollTo().assertIsDisplayed()
    }
    @Test fun productionDetailWithUrlStillDisablesLink() {
        compose.setContent { ClassDetailScreen(TimetableUiState(detailToken = "opaque", detail = entries[0]), "opaque") }
        compose.onNodeWithText("LMS 강좌 바로가기").performScrollTo().assertIsNotEnabled()
    }
    @Test fun unmatchedCourseOffersManualChoiceWithoutOpeningByName() {
        val opened = mutableListOf<Int?>()
        compose.setContent {
            ClassDetailScreen(TimetableUiState(detailToken = "opaque", detail = entries[0]), "opaque",
                courseOptions = listOf(ClassCourseOption(1001, "합성 A"), ClassCourseOption(1002, "합성 A")),
                openCourse = { opened.add(it); true })
        }
        compose.onNodeWithText("분반 선택해서 열기").performScrollTo().performClick()
        assertTrue(opened.isEmpty())
        compose.onNodeWithText("합성 A · 강좌 번호 1002").performClick()
        compose.runOnIdle { assertEquals(listOf(1002), opened) }
        compose.onNodeWithText("LMS 강좌 바로가기").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(1002, 1002), opened) }
        compose.onNodeWithText("LMS 강좌 선택").assertDoesNotExist()
    }
    @Test fun noMatchingCourseRefreshesInsteadOfOpeningUnrelatedLmsHome() {
        var refreshed = false
        var opened = false
        compose.setContent {
            ClassDetailScreen(TimetableUiState(detailToken = "opaque", detail = entries[0]), "opaque",
                openCourse = { opened = true; true }, refreshCourses = { refreshed = true })
        }
        compose.onNodeWithText("LMS 강좌 다시 확인").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertTrue(refreshed); assertFalse(opened) }
    }
    @Test fun uniqueCourseOpensDirectlyWithoutASelectionDialog() {
        val opened = mutableListOf<Int?>()
        compose.setContent {
            ClassDetailScreen(TimetableUiState(detailToken = "opaque", detail = entries[0]), "opaque",
                courseOptions = listOf(ClassCourseOption(1001, "일치 강좌")),
                openCourse = { opened.add(it); true })
        }
        compose.onNodeWithText("LMS 강좌 바로가기").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(1001), opened) }
        compose.onNodeWithText("LMS 강좌 선택").assertDoesNotExist()
    }
}
