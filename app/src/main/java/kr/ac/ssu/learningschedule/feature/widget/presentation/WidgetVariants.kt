package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.annotation.SuppressLint
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkRequest
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSectionAvailability
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier

@Composable
internal fun widgetOpenAppAction(): Action? {
    val context = LocalContext.current
    return context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }?.let(WidgetActionFactory::createGlanceAction)
}

// Glance has no Compose UI LocalConfiguration; configuration is read from its update context.
@SuppressLint("LocalContextConfigurationRead")
@Composable
internal fun StatusWidgetContent(state: WidgetUiState, palette: WidgetV3Palette, sizeTier: WidgetSizeTier) {
    val fontScale = LocalContext.current.resources.configuration.fontScale.coerceAtLeast(1f)
    val small = sizeTier == WidgetSizeTier.SMALL || LocalSize.current.height.value / fontScale < 160f
    val copy = widgetStatusPresentation(state, small)
    val openApp = widgetOpenAppAction()
    WidgetFrame(palette, 16.dp) {
        Column(
            GlanceModifier.fillMaxSize().padding(
                horizontal = if (small) 8.dp else 14.dp,
                vertical = if (small) 8.dp else 16.dp
            ).let { if (openApp != null) it.clickable(openApp) else it }
        ) {
            Text(if (small) WIDGET_SMALL_HEADER_TITLE else WIDGET_HEADER_TITLE,
                style = TextStyle(color = palette.primary, fontSize = if (small) 10.sp else 12.sp,
                    fontWeight = FontWeight.Bold), maxLines = 1)
            Spacer(GlanceModifier.height(if (small) 4.dp else 10.dp))
            Text(copy.headline, style = TextStyle(color = palette.textPrimary,
                fontSize = if (small) 11.sp else 14.sp, fontWeight = FontWeight.Bold), maxLines = if (small) 2 else 1)
            Spacer(GlanceModifier.height(if (small) 3.dp else 10.dp))
            Column {
                copy.supportingLines.forEachIndexed { index, line ->
                    if (index > 0) Spacer(GlanceModifier.height(10.dp))
                    Text(line, style = TextStyle(color = palette.textSecondary,
                        fontSize = if (small) 8.sp else if (state == WidgetUiState.LoginRequired) 10.sp else 11.sp),
                        maxLines = if (small) 2 else 3)
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            if (copy.actionLabel != null && openApp != null) {
                Spacer(GlanceModifier.height(if (small) 3.dp else 10.dp))
                Box(GlanceModifier.fillMaxWidth().height(if (small) 22.dp else 34.dp)
                    .background(palette.classCardSurface).cornerRadius(9.dp).clickable(openApp),
                    contentAlignment = Alignment.Center) {
                    Text(copy.actionLabel, style = TextStyle(color = palette.classCardTitle,
                        fontSize = if (small) 9.sp else 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                }
            } else if (copy.footer != null) {
                Spacer(GlanceModifier.height(if (small) 3.dp else 10.dp))
                Text(copy.footer, style = TextStyle(color = palette.textMuted,
                    fontSize = if (small) 8.sp else 9.sp), maxLines = 1)
            }
        }
    }
}

// Glance rebuilds RemoteViews with the current configuration on the next widget update.
@SuppressLint("LocalContextConfigurationRead")
@Composable
internal fun LearningOnlyWidgetContent(
    state: WidgetUiState.Summary,
    palette: WidgetV3Palette,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    val large = state.sizeTier == WidgetSizeTier.LARGE
    val height = LocalSize.current.height.value
    val compact = !large && height < 170f
    val section = state.learningSection?.learningOnlyPreview(state.sizeTier, height,
        LocalContext.current.resources.configuration.fontScale) ?: return
    WidgetFrame(palette, if (large) 17.dp else 16.dp) {
        Column(GlanceModifier.fillMaxSize().padding(
            horizontal = if (large) 13.dp else 11.dp, vertical = if (compact) 9.dp else 11.dp)) {
            Text("마감 임박 학습", style = TextStyle(color = palette.primary,
                fontSize = if (large) 13.sp else 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Spacer(GlanceModifier.height(if (large || compact) 8.dp else 10.dp))
            Column(GlanceModifier.fillMaxWidth()) {
                if (section.availability != WidgetSectionAvailability.AVAILABLE) {
                    Text(section.unavailableMessage ?: "학습 정보를 확인할 수 없어요.",
                        style = TextStyle(color = palette.textSecondary, fontSize = 11.sp), maxLines = 3)
                } else if (section.items.isEmpty()) {
                    Text("7일 이내 학습 마감이 없어요.",
                        style = TextStyle(color = palette.textSecondary, fontSize = 11.sp), maxLines = 2)
                } else {
                    section.items.forEachIndexed { index, item ->
                        if (index > 0) Spacer(GlanceModifier.height(6.dp))
                        val action = WidgetActionFactory.buildLearningDetailRequest(
                            state.deepLinkScope, item, "${widgetInstanceKey}_only_${index}")?.let(actionBuilder)
                        Column(GlanceModifier.fillMaxWidth().let { if (action != null) it.clickable(action) else it }) {
                            Text(item.title, style = TextStyle(color = palette.textPrimary,
                                fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                            Spacer(GlanceModifier.height(3.dp))
                            val remaining = item.remainingLabel
                            Text(if (remaining != null) "$remaining · ${item.dueAtText}" else item.dueAtText,
                                style = TextStyle(color = palette.deadlineTextColor(
                                    item.deadlineHealth?.status ?: DeadlineHealthStatus.SAFE), fontSize = 10.sp), maxLines = 1)
                            Spacer(GlanceModifier.height(3.dp))
                            WidgetDeadlineHealthBar(item.deadlineHealth, palette, height = 7.dp)
                        }
                    }
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.height(5.dp))
            WidgetLearningFooter(state, section, palette, widgetInstanceKey, actionBuilder)
        }
    }
}

@Composable
internal fun WidgetLearningFooter(
    state: WidgetUiState.Summary,
    section: WidgetLearningSectionUi?,
    palette: WidgetV3Palette,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?,
    alwaysShowList: Boolean = true,
    originalTime: Boolean = false
) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val label = section?.hiddenCountText?.let { "$it ›" }
            ?: if (alwaysShowList) "전체 학습 일정 ›" else null
        if (label != null) {
            val action = WidgetActionFactory.buildLearningListRequest(state.deepLinkScope,
                "${widgetInstanceKey}_more")?.let(actionBuilder)
            Text(label, modifier = GlanceModifier.defaultWeight().let { if (action != null) it.clickable(action) else it },
                style = TextStyle(color = palette.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        } else if (!originalTime) {
            Spacer(GlanceModifier.defaultWeight())
        }
        state.lastSyncedText?.let { time ->
            Text("${if (originalTime) "원본 갱신" else "갱신"} ${formatWidgetClock(time)}",
                style = TextStyle(color = palette.textMuted, fontSize = 9.sp), maxLines = 1)
        }
    }
}

@Composable
internal fun SmallWidgetFooter(
    state: WidgetUiState.Summary,
    palette: WidgetV3Palette,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?,
    learningItemsShown: Int
) {
    val label = smallWidgetLearningLabel(state.learningSection, learningItemsShown)
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (label != null) {
            val action = WidgetActionFactory.buildLearningListRequest(state.deepLinkScope,
                "${widgetInstanceKey}_small_more")?.let(actionBuilder)
            Text(label, modifier = GlanceModifier.defaultWeight().let { if (action != null) it.clickable(action) else it },
                style = TextStyle(color = palette.primary, fontSize = 8.sp), maxLines = 1)
        }
        state.lastSyncedText?.let { time ->
            Text("${if (label == null) "갱신 " else ""}${formatWidgetClock(time)}",
                style = TextStyle(color = palette.textMuted, fontSize = 8.sp), maxLines = 1)
        }
    }
}

@Composable
internal fun CachedSummaryWidgetContent(
    state: WidgetUiState.Summary,
    palette: WidgetV3Palette,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    val small = state.sizeTier == WidgetSizeTier.SMALL
    WidgetFrame(palette, if (state.sizeTier == WidgetSizeTier.LARGE) 17.dp else 16.dp) {
        Column(GlanceModifier.fillMaxSize().padding(
            horizontal = if (small) 8.dp else 11.dp, vertical = if (small) 8.dp else 12.dp)) {
            Text(if (small) WIDGET_SMALL_HEADER_TITLE else WIDGET_HEADER_TITLE,
                style = TextStyle(color = palette.primary, fontSize = if (small) 10.sp else 12.sp,
                    fontWeight = FontWeight.Bold), maxLines = 1)
            Spacer(GlanceModifier.height(if (small) 4.dp else 9.dp))
            Box(GlanceModifier.background(palette.errorContainer).cornerRadius(7.dp)
                .padding(horizontal = 7.dp, vertical = if (small) 2.dp else 4.dp)) {
                Text("일부 갱신 실패", style = TextStyle(color = palette.error,
                    fontSize = 9.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
            if (!small) {
                Spacer(GlanceModifier.height(9.dp))
                Text("이전 저장 일정이에요", style = TextStyle(color = palette.textPrimary,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
            Spacer(GlanceModifier.height(if (small) 4.dp else 9.dp))
            Column(GlanceModifier.fillMaxWidth()) {
                val classes = state.classSection
                val current = classes?.currentClasses?.firstOrNull()
                val next = classes?.nextClasses?.firstOrNull()
                val item = (current ?: next).takeIf { classes?.availability == WidgetSectionAvailability.AVAILABLE }
                if (classes?.availability == WidgetSectionAvailability.AVAILABLE && item != null) {
                    val conflict = if (current != null) classes.currentConflictText else classes.nextConflictText
                    val request = if (conflict != null) WidgetActionFactory.buildTimetableRequest(
                        state.deepLinkScope, "${widgetInstanceKey}_cached_conflict") else
                        WidgetActionFactory.buildClassDetailRequest(state.deepLinkScope,
                            item, "${widgetInstanceKey}_cached_class")
                    val action = request?.let(actionBuilder)
                    Text(if (conflict != null) conflict else "${if (current != null) "현재" else "다음"} · ${item.subjectName} ${item.timeRangeText}",
                        modifier = GlanceModifier.fillMaxWidth().let { if (action != null) it.clickable(action) else it },
                        style = TextStyle(color = if (conflict != null) palette.error else palette.textPrimary,
                            fontSize = if (small) 9.sp else 10.sp), maxLines = 1)
                }
                val learning = state.learningSection
                val first = learning?.items?.firstOrNull().takeIf { learning?.availability == WidgetSectionAvailability.AVAILABLE }
                if (learning?.availability == WidgetSectionAvailability.AVAILABLE && first != null) {
                    if (item != null) Spacer(GlanceModifier.height(if (small) 3.dp else 9.dp))
                    val action = WidgetActionFactory.buildLearningDetailRequest(state.deepLinkScope,
                        first, "${widgetInstanceKey}_cached_learning")?.let(actionBuilder)
                    Text("${first.title} · ${first.remainingLabel ?: first.dueAtText}",
                        modifier = GlanceModifier.fillMaxWidth().let { if (action != null) it.clickable(action) else it },
                        style = TextStyle(color = palette.textPrimary, fontSize = if (small) 9.sp else 10.sp), maxLines = 1)
                }
                if (classes?.unavailableMessage != null && item == null) {
                    Text(classes.unavailableMessage, style = TextStyle(color = palette.textSecondary, fontSize = 10.sp), maxLines = 1)
                }
                if (learning?.unavailableMessage != null && first == null && item == null) {
                    Text(learning.unavailableMessage, style = TextStyle(color = palette.textSecondary, fontSize = 10.sp), maxLines = 1)
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            state.lastSyncedText?.let {
                Spacer(GlanceModifier.height(if (small) 3.dp else 6.dp))
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val learning = state.learningSection
                    val more = smallWidgetLearningLabel(learning,
                        if (learning?.availability == WidgetSectionAvailability.AVAILABLE && learning.items.isNotEmpty()) 1 else 0)
                    if (more != null) {
                        val action = WidgetActionFactory.buildLearningListRequest(state.deepLinkScope,
                            "${widgetInstanceKey}_cached_more")?.let(actionBuilder)
                        Text(more, modifier = GlanceModifier.defaultWeight().let { if (action != null) it.clickable(action) else it },
                            style = TextStyle(color = palette.primary, fontSize = if (small) 8.sp else 10.sp), maxLines = 1)
                    }
                    Text("${if (small && more != null) "성공" else "마지막 성공"} ${if (small) formatWidgetClock(it) else it}",
                        style = TextStyle(color = palette.textMuted, fontSize = if (small) 8.sp else 9.sp), maxLines = 1)
                }
            }
        }
    }
}
