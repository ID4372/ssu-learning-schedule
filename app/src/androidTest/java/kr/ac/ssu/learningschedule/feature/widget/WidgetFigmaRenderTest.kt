package kr.ac.ssu.learningschedule.feature.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.app.MainActivity
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthBarCalculator
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*
import kr.ac.ssu.learningschedule.feature.widget.domain.model.*
import kr.ac.ssu.learningschedule.feature.widget.presentation.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in native RemoteViews evidence, synthetic data only; no school/account/network dependency. */
@OptIn(ExperimentalGlanceApi::class)
@androidx.test.filters.SdkSuppress(minSdkVersion = 26)
class WidgetFigmaRenderTest {
    private val now = Instant.parse("2026-11-23T04:40:00Z")
    private val owner = "0123456789abcdef".repeat(4)
    private val scope = WidgetDeepLinkScope(owner, 20262, 2026, "2학기")
    private val classes = WidgetClassSectionUi(WidgetSectionAvailability.AVAILABLE,
        currentClasses = listOf(WidgetClassItemUi("컴퓨터비전", "13:30–14:45", "302호", WidgetClassTargetRef("capture", "current"))),
        nextClasses = listOf(WidgetClassItemUi("소프트웨어공학", "15:00–16:15", "301호", WidgetClassTargetRef("capture", "next"))))
    private fun item(id: Int, title: String, hours: Long): WidgetLearningItemUi {
        val evaluation = DeadlineHealthBarCalculator.evaluate(now.plusSeconds(hours * 3600), now)
        return WidgetLearningItemUi(10, "assignment:$id", title, "합성 과목", "과제",
            if (hours == 18L) "11/24 08:00" else "11/25 14:00", evaluation,
            if (hours == 18L) "18시간 남음" else "2일 남음", if (hours == 18L) "18시간" else "D-2")
    }
    private val hci = item(1, "HCI 사용자 평가", 48)
    private val cv = item(2, "CV 보고서", 18)
    private fun summary(tier: WidgetSizeTier) = WidgetUiState.Summary(tier, classes,
        WidgetLearningSectionUi(WidgetSectionAvailability.AVAILABLE,
            items = if (tier == WidgetSizeTier.MEDIUM) listOf(hci.copy(title = "HCI 보고서")) else listOf(hci, cv),
            hiddenCount = if (tier == WidgetSizeTier.LARGE) 1 else 0),
        false, lastSyncedText = "11/23 13:40", deepLinkScope = scope,
        shortDateHeaderText = "11/23 월", longDateHeaderText = "11월 23일")

    private data class Case(val name: String, val size: DpSize, val state: WidgetUiState? = null,
        val theme: AppThemePreference = AppThemePreference.LIGHT, val fontScale: Float = 1f,
        val expected: List<String> = emptyList(), val weekly: Boolean = false, val longRooms: Boolean = false)

    @Test fun captureActualWidgetLayoutsAndVerifyVisibleContent() = runBlocking {
        assumeTrue("Pass renderWidgets=true for the explicit widget visual review",
            InstrumentationRegistry.getArguments().getString("renderWidgets") == "true")
        assumeTrue(Build.VERSION.SDK_INT >= 26)
        val small = summary(WidgetSizeTier.SMALL).copy(learningSection = null)
        val medium = summary(WidgetSizeTier.MEDIUM)
        val large = summary(WidgetSizeTier.LARGE)
        val learning = medium.copy(classSection = null,
            learningSection = WidgetLearningSectionUi(WidgetSectionAvailability.AVAILABLE,
                items = listOf(cv.copy(title = "컴퓨터비전 보고서"), hci), hiddenCount = 1))
        val cached = medium.copy(hasSyncWarning = true,
            learningSection = WidgetLearningSectionUi(WidgetSectionAvailability.AVAILABLE, items = listOf(hci)))
        val cases = mutableListOf<Case>()
        for (theme in listOf(AppThemePreference.LIGHT, AppThemePreference.DARK)) {
            val suffix = theme.name.lowercase()
            cases += Case("small-$suffix", DpSize(110.dp, 110.dp), small, theme,
                expected = listOf("컴퓨터비전", "302호", "갱신 13:40"))
            cases += Case("medium-$suffix", DpSize(220.dp, 170.dp), medium, theme,
                expected = listOf("현재 · 컴퓨터비전", "다음 · 소프트웨어공학", "마감 · HCI 보고서", "원본 갱신 13:40"))
            cases += Case("large-$suffix", DpSize(280.dp, 260.dp), large, theme,
                expected = listOf("오늘의 수업", "다음 · 소프트웨어공학", "HCI 사용자 평가", "CV 보고서", "그 외 1건 ›"))
            cases += Case("weekly-$suffix", DpSize(370.dp, 430.dp), theme = theme, weekly = true,
                expected = listOf("주간 시간표", "302호", "실습실", "19", "20", "21", "22", "23", "시간표 열기 ›"))
        }
        cases += Case("learning-only-medium", DpSize(220.dp, 170.dp), learning,
            expected = listOf("마감 임박 학습", "컴퓨터비전 보고서", "18시간 남음 · 11/24 08:00", "그 외 1건 ›"))
        cases += Case("learning-only-small", DpSize(110.dp, 110.dp),
            learning.copy(sizeTier = WidgetSizeTier.SMALL,
                learningSection = learning.learningSection!!.copy(items = listOf(cv), hiddenCount = 0)),
            expected = listOf("마감 임박", "CV 보고서", "18시간 남음"))
        cases += Case("login-required", DpSize(220.dp, 170.dp), WidgetUiState.LoginRequired,
            expected = listOf("로그인이 필요해요", "앱 열기"))
        cases += Case("semester-required", DpSize(220.dp, 170.dp), WidgetUiState.SemesterRequired,
            expected = listOf("학기를 선택해 주세요", "개인 일정은 표시하지 않습니다."))
        cases += Case("no-upcoming", DpSize(220.dp, 170.dp), WidgetUiState.NoData(true, "11/23 13:40"),
            expected = listOf("표시할 일정 없음", "마지막 갱신 13:40"))
        cases += Case("previous-cache", DpSize(220.dp, 170.dp), cached,
            expected = listOf("일부 갱신 실패", "이전 저장 일정이에요", "마지막 성공 11/23 13:40"))
        cases += Case("actual-medium-210x160", DpSize(210.dp, 160.dp), medium,
            expected = listOf("다음 · 소프트웨어공학", "마감 · HCI 보고서", "원본 갱신 13:40"))
        cases += Case("actual-large-260x240", DpSize(260.dp, 240.dp), large,
            expected = listOf("CV 보고서", "그 외 1건 ›"))
        cases += Case("learning-font-150", DpSize(220.dp, 170.dp), learning, fontScale = 1.5f,
            expected = listOf("컴퓨터비전 보고서", "그 외 2건 ›"))
        cases += Case("weekly-tall", DpSize(370.dp, 650.dp), weekly = true,
            expected = listOf("주간 시간표", "19", "20", "21", "22", "23", "시간표 열기 ›"))

        cases += Case("weekly-long-room", DpSize(370.dp, 430.dp), weekly = true, longRooms = true,
            expected = listOf("정보과학관\n215호", "19", "23"))
        cases += Case("weekly-long-room-tall", DpSize(370.dp, 650.dp), weekly = true, longRooms = true,
            expected = listOf("정보과학관\n215호", "19", "23"))

        cases += Case("weekly-long-room-compact", DpSize(180.dp, 180.dp), weekly = true, longRooms = true,
            expected = listOf("정보과학관\n215호", "그 외 1개 수업 · 시간표 열기 ›"))

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val base = instrumentation.targetContext
        val folder = File(base.getExternalFilesDir(null), "widget-figma-review").apply { mkdirs() }
        val issues = mutableListOf<String>()
        val activity = instrumentation.startActivitySync(Intent(base, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
        for (case in cases) {
            val config = Configuration(base.resources.configuration).apply {
                densityDpi = 320
                fontScale = case.fontScale
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (case.theme == AppThemePreference.DARK) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            val context = base.createConfigurationContext(config)
            val widget = SnapshotWidget {
                val palette = if (case.weekly) WidgetThemeResolver.resolveTimetable(case.theme) else WidgetThemeResolver.resolve(case.theme)
                val local = LocalContext.current
                val builder: (WidgetDeepLinkRequest) -> androidx.glance.action.Action? = { request ->
                    WidgetActionFactory.createGlanceAction(WidgetActionFactory.createLaunchIntent(local, MainActivity::class.java, request))
                }
                GlanceTheme(colors = palette.glanceColorProviders()) {
                    if (case.weekly) {
                        SsuWeeklyTimetableWidgetContent(weekly(LocalSize.current, case.theme, case.longRooms),
                            LocalSize.current.height.value, palette, actionBuilder = builder)
                    } else {
                        val state = case.state!!
                        SsuScheduleWidgetContent(if (state is WidgetUiState.Summary)
                            state.copy(sizeTier = WidgetSizeBuckets.classify(LocalSize.current)) else state,
                            actionBuilder = builder, themePreference = case.theme)
                    }
                }
            }
            val views = widget.compose(context = context, size = case.size)
            var rendered: View? = null
            var renderedTexts: List<TextView> = emptyList()
            instrumentation.runOnMainSync {
                val parent = FrameLayout(context)
                val view = views.apply(context, parent)
                val density = context.resources.displayMetrics.density
                val width = (case.size.width.value * density).toInt()
                val height = (case.size.height.value * density).toInt()
                parent.addView(view, FrameLayout.LayoutParams(width, height))
                activity.setContentView(parent)
                rendered = view
                view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                view.layout(0, 0, width, height)
                val texts = mutableListOf<TextView>()
                fun visit(node: View) {
                    if (node is TextView && node.visibility == View.VISIBLE && node.text.isNotBlank()) texts += node
                    if (node is ViewGroup) for (index in 0 until node.childCount) visit(node.getChildAt(index))
                }
                visit(view)
                renderedTexts = texts
                val found = texts.map { it.text.toString() }
                for (expected in case.expected) if (expected !in found) issues += "${case.name}: missing $expected"
                for (text in texts) {
                    val bounds = Rect(0, 0, text.width, text.height)
                    (view as ViewGroup).offsetDescendantRectToMyCoords(text, bounds)
                    if (bounds.top < -1 || bounds.bottom > height + 1) issues += "${case.name}: clipped ${text.text} $bounds/$height"
                    val layout = text.layout
                    if (text.text.toString().replace('\n', ' ') == "정보과학관 215호" && layout != null) {
                        if (layout.lineCount < 2) issues += "${case.name}: classroom did not wrap"
                        if ((0 until layout.lineCount).any { layout.getEllipsisCount(it) > 0 }) {
                            issues += "${case.name}: classroom ellipsized"
                        }
                        if (layout.getLineEnd(layout.lineCount - 1) < text.text.length) {
                            issues += "${case.name}: classroom tail missing"
                        }
                    }
                    if (layout != null && layout.lineCount > 0 &&
                        layout.getLineBottom(layout.lineCount - 1) > text.height - text.totalPaddingTop - text.totalPaddingBottom + 1) {
                        issues += "${case.name}: text line clipped ${text.text}"
                    }
                }
                if (case.state == WidgetUiState.LoginRequired) {
                    val button = texts.singleOrNull { it.text.toString() == "앱 열기" }
                    if (button == null) issues += "login: no recovery button"
                }
                if (case.state == WidgetUiState.LoginRequired || case.state == WidgetUiState.SemesterRequired) {
                    if (found.any { it.contains("컴퓨터비전") }) issues += "${case.name}: personal data in unauthenticated state"
                }
            }
            // PixelCopy includes Android's actual hardware outline clipping/corner radii.
            // Software View.draw(Canvas(bitmap)) does not, and would produce square cards.
            val frameReady = CountDownLatch(1)
            instrumentation.runOnMainSync {
                rendered!!.postOnAnimation { rendered!!.postOnAnimation { frameReady.countDown() } }
            }
            check(frameReady.await(5, TimeUnit.SECONDS)) { "No rendered frame for ${case.name}" }
            val copied = CountDownLatch(1)
            var result = -1
            val bitmap = Bitmap.createBitmap(rendered!!.width, rendered!!.height, Bitmap.Config.ARGB_8888)
            instrumentation.runOnMainSync {
                for (text in renderedTexts) {
                    val visible = Rect()
                    if (!text.getGlobalVisibleRect(visible) || visible.height() < text.height - 1) {
                        issues += "${case.name}: ancestor clips ${text.text}: ${visible.height()}/${text.height}"
                    }
                }
                val location = IntArray(2)
                rendered!!.getLocationInWindow(location)
                PixelCopy.request(activity.window,
                    Rect(location[0], location[1], location[0] + bitmap.width, location[1] + bitmap.height),
                    bitmap, { status -> result = status; copied.countDown() }, Handler(Looper.getMainLooper()))
            }
            check(copied.await(5, TimeUnit.SECONDS) && result == PixelCopy.SUCCESS) { "PixelCopy ${case.name}: $result" }
            File(folder, "${case.name}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
        File(folder, "issues.txt").writeText(issues.joinToString("\n"))
        assertTrue(issues.joinToString("\n"), issues.isEmpty())
    }

    private class SnapshotWidget(val content: @Composable () -> Unit) : GlanceAppWidget() {
        override val sizeMode = SizeMode.Exact
        override suspend fun provideGlance(context: Context, id: GlanceId) { provideContent { content() } }
    }

    private fun weekly(size: DpSize, theme: AppThemePreference, longRooms: Boolean = false): WeeklyTimetableWidgetUiState {
        val cv = Subject("컴퓨터비전")
        val hci = Subject("HCI")
        val unity = Subject("Unity VR")
        val subjects = listOf(cv, hci, unity, Subject("소프트웨어공학"), Subject("미디어아트"), Subject("미디어제작"))
        fun observation(subject: Subject, day: DayOfWeek, start: String, end: String, room: String): TimetableObservation {
            val session = ClassSession(subject, day, room, LocalTime.parse(start), LocalTime.parse(end))
            return TimetableObservation(subject, subject.nameAndSection, day, null, null, start, room, session)
        }
        val observations = listOf(
            observation(cv, DayOfWeek.MONDAY, "09:00", "10:30", if (longRooms) "정보과학관 215호" else "302호"),
            observation(hci, DayOfWeek.TUESDAY, "10:30", "12:00", "201호"),
            observation(unity, DayOfWeek.WEDNESDAY, "09:00", "10:30", "실습실"),
            observation(cv, DayOfWeek.THURSDAY, "11:00", "12:30", if (longRooms) "정보과학관 215호" else "302호"),
            observation(subjects[3], DayOfWeek.TUESDAY, "13:30", "15:00", "301호"),
            observation(subjects[4], DayOfWeek.MONDAY, "15:00", "16:30", "실습실"),
            observation(subjects[5], DayOfWeek.FRIDAY, "13:00", "14:30", "작업실"))
        val snapshot = TimetableSnapshot(Semester(2026, "2학기", subjects), observations,
            TimetableStorageIdentity("capture", observations.indices.map { "row-$it" }))
        return WeeklyTimetableWidgetMapper.map(WidgetCacheReadResult.Available(WidgetCacheSnapshot(
            WidgetVerifiedScope(owner, 20262, 2026, "2학기", 1),
            WidgetTimetableCacheData(WidgetTimetableCacheStatus.READY, snapshot, now),
            WidgetLearningCacheData(WidgetLearningCacheStatus.NOT_CACHED))),
            sizeTier = WeeklyTimetableSizeBuckets.classify(size), now = now, themePreference = theme)
    }
}
