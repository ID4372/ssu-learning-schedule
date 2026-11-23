package kr.ac.ssu.learningschedule.feature.learning.presentation.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.floor
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.platform.browser.ExternalLinkLauncher
import kr.ac.ssu.learningschedule.core.ui.PreparationContent
import kr.ac.ssu.learningschedule.feature.learning.data.mapper.LearningDeadlineResolver
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningDeadlineCandidates
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.LearningItemLink
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.formatLearningDeadlineKst

private val KST_ZONE: ZoneId = ZoneId.of("Asia/Seoul")
private val KST_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("uuuu년 M월 d일", Locale.KOREAN).withZone(KST_ZONE)
private val KST_TIME_HM_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withZone(KST_ZONE)
private val KST_TIME_HMS_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT).withZone(KST_ZONE)
private val KST_COMPACT_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MM/dd HH:mm", Locale.ROOT).withZone(KST_ZONE)
private val KST_FULL_HM_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT).withZone(KST_ZONE)

internal fun formatDetailDateKst(instant: Instant): String = KST_DATE_FORMATTER.format(instant)

internal fun formatDetailTimeKst(instant: Instant): String {
    val zoned = instant.atZone(KST_ZONE)
    val time = if (zoned.second == 0) {
        KST_TIME_HM_FORMATTER.format(instant)
    } else {
        KST_TIME_HMS_FORMATTER.format(instant)
    }
    return "$time KST"
}

internal fun formatDetailCompactKst(instant: Instant): String = KST_COMPACT_FORMATTER.format(instant)

internal fun formatDetailFullHmKst(instant: Instant): String = "${KST_FULL_HM_FORMATTER.format(instant)} KST"

internal fun formatPointsPossible(points: Double): String {
    return if (floor(points) == points) "${points.toLong()}점" else "${points}점"
}

/**
 * Distinct KST period/bound information resolved from raw source candidates.
 * Normal [LearningItem.dueAt] is never replaced by late/lock/submission bounds.
 */
internal data class LearningPeriodInfo(
    val unlockAt: Instant?,
    val lateAt: Instant?,
    val lockAt: Instant?
) {
    val hasAny: Boolean get() = unlockAt != null || lateAt != null || lockAt != null
}

internal fun resolveLearningPeriodInfo(
    dueAt: Instant?,
    candidates: LearningDeadlineCandidates
): LearningPeriodInfo {
    val unlock = LearningDeadlineResolver.parseExplicitOffset(candidates.unlockAt)
    val lock = LearningDeadlineResolver.parseExplicitOffset(candidates.lockAt)
    val rawLate = LearningDeadlineResolver.parseExplicitOffset(candidates.lateAt)
        ?: LearningDeadlineResolver.parseExplicitOffset(candidates.submissionDeadline)
    // Only surface a separate late bound when it actually differs from the normal due time.
    val late = rawLate?.takeIf { dueAt == null || it != dueAt }
    return LearningPeriodInfo(unlockAt = unlock, lateAt = late, lockAt = lock)
}

internal enum class DetailDeadlineBadge {
    OVERDUE, IMMINENT, UPCOMING, UNKNOWN
}

internal fun resolveDetailDeadlineBadge(dueAt: Instant?, now: Instant): DetailDeadlineBadge {
    if (dueAt == null) return DetailDeadlineBadge.UNKNOWN
    if (dueAt.isBefore(now)) return DetailDeadlineBadge.OVERDUE
    if (!dueAt.isAfter(now.plus(Duration.ofHours(24)))) return DetailDeadlineBadge.IMMINENT
    return DetailDeadlineBadge.UPCOMING
}

/**
 * S06 V3.1 Light/Dark palette aligned with finalized Figma exports (`beaf9cc`).
 * Kept local to S06 so `app/theme/` remains owned by S08 theme work.
 */
private data class LearningDetailPalette(
    val background: Color,
    val surface: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val onAccent: Color,
    val typeChipBg: Color,
    val typeChipText: Color,
    val dangerBg: Color,
    val dangerText: Color,
    val warningBg: Color,
    val warningText: Color,
    val safeBg: Color,
    val safeText: Color,
    val neutralBg: Color,
    val neutralText: Color,
    val disabledBg: Color,
    val disabledText: Color
)

private val LightDetailPalette = LearningDetailPalette(
    background = Color(0xFFF6F8F9),
    surface = Color(0xFFFFFFFF),
    border = Color(0xFFDAE3E6),
    textPrimary = Color(0xFF182124),
    textSecondary = Color(0xFF46565C),
    accent = Color(0xFF006874),
    onAccent = Color(0xFFFFFFFF),
    typeChipBg = Color(0xFFD4F3F5),
    typeChipText = Color(0xFF00363D),
    dangerBg = Color(0xFFFDECEE),
    dangerText = Color(0xFF9A1B27),
    warningBg = Color(0xFFFFF4E0),
    warningText = Color(0xFF7A4F01),
    safeBg = Color(0xFFE6F5EC),
    safeText = Color(0xFF135D37),
    neutralBg = Color(0xFFEDF2F4),
    neutralText = Color(0xFF46565C),
    disabledBg = Color(0xFFDAE3E6),
    disabledText = Color(0xFF46565C)
)

private val DarkDetailPalette = LearningDetailPalette(
    background = Color(0xFF101719),
    surface = Color(0xFF182123),
    border = Color(0xFF334044),
    textPrimary = Color(0xFFE0E8EA),
    textSecondary = Color(0xFFB9C9CF),
    accent = Color(0xFF80D5DD),
    onAccent = Color(0xFF00363D),
    typeChipBg = Color(0xFF004F58),
    typeChipText = Color(0xFFD4F3F5),
    dangerBg = Color(0xFF472329),
    dangerText = Color(0xFFFFD3D6),
    warningBg = Color(0xFF46351A),
    warningText = Color(0xFFFFD79A),
    safeBg = Color(0xFF1B3B2B),
    safeText = Color(0xFFA7E7C4),
    neutralBg = Color(0xFF243034),
    neutralText = Color(0xFFB9C9CF),
    disabledBg = Color(0xFF243034),
    disabledText = Color(0xFF8A9BA1)
)

@Composable
private fun rememberDetailPalette(): LearningDetailPalette {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) DarkDetailPalette else LightDetailPalette
}

@Composable
internal fun LearningDetailScreen() {
    PreparationContent("로그인 후 이용 가능 · 선택된 학습 항목 데이터가 없습니다. 항목명·유형·마감일시 조회는 준비 중입니다. LMS 항목 주소가 없어 연결할 수 없습니다.")
}

@Composable
internal fun LearningDetailScreen(
    model: LearningDetailViewModel,
    token: String?,
    onList: () -> Unit,
    launchLink: ((String) -> Boolean)? = null
) {
    val observed by model.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Observe updates, but resolve from synchronous sources to cover scope changes between frames.
    val state = observed.let { model.currentState(token) }
    val palette = rememberDetailPalette()
    var linkLaunchFailed by remember(token, state.entry?.item?.lmsItemUrl, state.entry) {
        mutableStateOf(false)
    }
    var descriptionLinkFailed by remember(token, state.entry?.description) {
        mutableStateOf(false)
    }
    val openExternalUrl: (String) -> Boolean = { url ->
        launchLink?.invoke(url) ?: ExternalLinkLauncher(context).open(url)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .testTag("learning_detail"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        val entry = state.entry
        if (entry == null) {
            StatusBannerCard(
                message = state.message,
                palette = palette,
                isWarning = state.snapshot.status == LearningStatus.FAILED || state.selection == null
            )
        } else {
            // Show non-default status banners (loading, failed, partial, cache) compactly above content.
            if (state.snapshot.status in setOf(
                    LearningStatus.LOADING,
                    LearningStatus.FAILED,
                    LearningStatus.PARTIAL
                ) || state.snapshot.isFromCache
            ) {
                StatusBannerCard(
                    message = state.message,
                    palette = palette,
                    isWarning = state.snapshot.status == LearningStatus.FAILED ||
                        state.snapshot.status == LearningStatus.PARTIAL
                )
            }

            SummaryHeaderCard(
                entry = entry,
                semesterLabel = state.semesterLabel,
                palette = palette
            )

            // S08 integration seam: shared deadline health bar (powered by S08 DataStore policy)
            // can be inserted directly inside DeadlineInfoSection once S08 lands.
            DeadlineInfoSection(
                entry = entry,
                now = state.now,
                palette = palette
            )

            DescriptionSection(
                entry = entry,
                palette = palette,
                linkFailed = descriptionLinkFailed,
                onOpenSafeLink = { url ->
                    val safeUrl = sanitizeExternalDescriptionUrl(url)
                    if (safeUrl != null) {
                        descriptionLinkFailed = !openExternalUrl(safeUrl)
                    }
                }
            )

            OriginalSourceSection(
                link = state.link,
                launchFailed = linkLaunchFailed,
                palette = palette,
                onOpenClick = {
                    val latest = model.linkForClick(token)
                    if (latest is LearningItemLink.Available) {
                        linkLaunchFailed = !openExternalUrl(latest.url)
                    }
                }
            )

            DisclaimerFooterCard(
                courseSucceededAt = state.snapshot.courseSucceededAt[entry.courseId],
                palette = palette
            )
        }

        ActionFooter(
            canRefresh = state.canRefresh,
            palette = palette,
            onRefresh = { model.refresh(token) },
            onList = onList
        )
    }
}

@Composable
private fun StatusBannerCard(
    message: String,
    palette: LearningDetailPalette,
    isWarning: Boolean
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("learning_detail_status_banner"),
        shape = RoundedCornerShape(12.dp),
        color = if (isWarning) palette.warningBg else palette.neutralBg,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            color = if (isWarning) palette.warningText else palette.textSecondary,
            fontSize = 12.sp,
            lineHeight = 18.sp
        )
    }
}

@Composable
private fun SummaryHeaderCard(
    entry: LearningEntry,
    semesterLabel: String?,
    palette: LearningDetailPalette
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = entry.item.subject.nameAndSection,
                    modifier = Modifier.weight(1f),
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.typeChipBg
                ) {
                    Text(
                        text = if (entry.item.itemType == LearningItemType.ASSIGNMENT) "과제" else "영상 강의",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        color = palette.typeChipText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Text(
                text = entry.item.title,
                color = palette.textPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 30.sp
            )

            HorizontalDivider(thickness = 1.dp, color = palette.border)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!semesterLabel.isNullOrBlank()) {
                    Text(
                        text = semesterLabel,
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
                entry.item.classSession?.let { session ->
                    Text(
                        text = "연관 반복 수업: ${session.dayOfWeek} ${session.startTime}–${session.endTime}",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DeadlineInfoSection(
    entry: LearningEntry,
    now: Instant,
    palette: LearningDetailPalette
) {
    val dueAt = entry.item.dueAt
    val period = remember(dueAt, entry.deadlines) {
        resolveLearningPeriodInfo(dueAt, entry.deadlines)
    }
    val badge = remember(dueAt, now) {
        resolveDetailDeadlineBadge(dueAt, now)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "마감 및 제출 정보",
            modifier = Modifier.semantics { heading() },
            color = palette.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 26.sp
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("learning_detail_deadline_card"),
            shape = RoundedCornerShape(16.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (dueAt != null) {
                            Text(
                                text = "마감 · ${formatDetailDateKst(dueAt)}",
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                            Text(
                                text = formatDetailTimeKst(dueAt),
                                color = palette.textPrimary,
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 30.sp
                            )
                        } else {
                            Text(
                                text = "마감일 정보 없음",
                                color = palette.textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 24.sp
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    DeadlineStatusChip(badge = badge, palette = palette)
                }

                HorizontalDivider(thickness = 1.dp, color = palette.border)

                if (period.hasAny) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val rangeEnd = period.lockAt ?: period.lateAt
                        if (period.unlockAt != null && rangeEnd != null) {
                            Text(
                                text = "이용 가능 · ${formatDetailCompactKst(period.unlockAt)} ~ ${formatDetailCompactKst(rangeEnd)} (KST)",
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        } else if (period.unlockAt != null) {
                            Text(
                                text = "공개 시작 · ${formatDetailFullHmKst(period.unlockAt)}",
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }
                        if (period.lateAt != null) {
                            Text(
                                text = "지각 제출 마감 · ${formatDetailFullHmKst(period.lateAt)}",
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }
                        if (period.lockAt != null) {
                            Text(
                                text = "${formatDetailCompactKst(period.lockAt)} 이후 잠김 (KST)",
                                color = palette.dangerText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                lineHeight = 18.sp
                            )
                        }
                    }
                } else {
                    Text(
                        text = "이용 기간·잠금 정보 없음",
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        }

        // Metadata card: points & submission method (shown honestly; "정보 없음" when source omits them).
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("learning_detail_metadata_card"),
            shape = RoundedCornerShape(12.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "배점",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                    val pointsText = entry.pointsPossible?.let(::formatPointsPossible) ?: "정보 없음"
                    Text(
                        text = pointsText,
                        color = if (entry.pointsPossible != null) palette.textPrimary else palette.textSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 22.sp
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "제출 방식",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                    val method = entry.submissionMethod?.takeIf { it.isNotBlank() }
                    Text(
                        text = method ?: "정보 없음",
                        color = if (method != null) palette.textPrimary else palette.textSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 22.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DeadlineStatusChip(
    badge: DetailDeadlineBadge,
    palette: LearningDetailPalette
) {
    val (label, bg, fg) = when (badge) {
        DetailDeadlineBadge.OVERDUE -> Triple("마감 지남", palette.dangerBg, palette.dangerText)
        DetailDeadlineBadge.IMMINENT -> Triple("마감 임박", palette.warningBg, palette.warningText)
        DetailDeadlineBadge.UPCOMING -> Triple("마감 예정", palette.safeBg, palette.safeText)
        DetailDeadlineBadge.UNKNOWN -> Triple("마감 미확정", palette.neutralBg, palette.neutralText)
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun DescriptionSection(
    entry: LearningEntry,
    palette: LearningDetailPalette,
    linkFailed: Boolean,
    onOpenSafeLink: (String) -> Unit
) {
    val sanitized = remember(entry.description) {
        sanitizeLearningDescription(entry.description)
    }
    val sectionTitle = if (entry.item.itemType == LearningItemType.ASSIGNMENT) {
        "과제 상세 안내"
    } else {
        "학습 상세 안내"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = sectionTitle,
                modifier = Modifier.semantics { heading() },
                color = palette.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 26.sp
            )
            Text(
                text = "LMS 본문",
                color = palette.textSecondary,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("learning_detail_description_card"),
            shape = RoundedCornerShape(16.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (sanitized.isEmpty) {
                    Text(
                        text = "등록된 상세 안내문이 없습니다.",
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 20.sp
                    )
                    Text(
                        text = "LMS 원본에 본문이 비어 있거나 아직 제공되지 않았을 수 있어요.",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                } else {
                    sanitized.blocks.forEach { block ->
                        DescriptionBlockView(
                            block = block,
                            palette = palette,
                            onOpenSafeLink = onOpenSafeLink
                        )
                    }
                    if (linkFailed) {
                        Text(
                            text = "외부 브라우저를 열 수 없습니다. 설치된 브라우저를 확인한 뒤 다시 시도해 주세요.",
                            color = palette.dangerText,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 4.dp),
                        thickness = 1.dp,
                        color = palette.border
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "문단 · 글머리표 · 번호 · 링크 지원",
                            color = palette.textSecondary,
                            fontSize = 10.sp,
                            lineHeight = 15.sp
                        )
                        Text(
                            text = "실제 LMS 본문은 HTML 안전 처리 후 표시",
                            color = palette.textSecondary,
                            fontSize = 10.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DescriptionBlockView(
    block: DescriptionBlock,
    palette: LearningDetailPalette,
    onOpenSafeLink: (String) -> Unit
) {
    when (block) {
        is DescriptionBlock.Heading -> {
            val fontSize = when (block.level) {
                1, 2 -> 15.sp
                else -> 13.sp
            }
            Text(
                text = buildDescriptionAnnotatedString(
                    inlines = block.inlines,
                    palette = palette,
                    defaultBold = true,
                    onOpenSafeLink = onOpenSafeLink
                ),
                color = palette.textPrimary,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                lineHeight = 22.sp
            )
        }
        is DescriptionBlock.Paragraph -> {
            Text(
                text = buildDescriptionAnnotatedString(
                    inlines = block.inlines,
                    palette = palette,
                    defaultBold = false,
                    onOpenSafeLink = onOpenSafeLink
                ),
                color = palette.textPrimary,
                fontSize = 13.sp,
                lineHeight = 21.sp
            )
        }
        is DescriptionBlock.ListItem -> {
            val indentDp = (block.depth * 14).dp
            val marker = if (block.ordered) {
                "${block.index}."
            } else {
                when (block.depth) {
                    0 -> "•"
                    1 -> "◦"
                    else -> "▪"
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = indentDp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = marker,
                    modifier = Modifier.padding(end = 8.dp),
                    color = palette.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 20.sp
                )
                Text(
                    text = buildDescriptionAnnotatedString(
                        inlines = block.inlines,
                        palette = palette,
                        defaultBold = false,
                        onOpenSafeLink = onOpenSafeLink
                    ),
                    modifier = Modifier.weight(1f),
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
            }
        }
        is DescriptionBlock.Quote -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(palette.border, RoundedCornerShape(2.dp))
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = buildDescriptionAnnotatedString(
                        inlines = block.inlines,
                        palette = palette,
                        defaultBold = false,
                        onOpenSafeLink = onOpenSafeLink
                    ),
                    modifier = Modifier.weight(1f),
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 19.sp
                )
            }
        }
        DescriptionBlock.Divider -> {
            HorizontalDivider(thickness = 1.dp, color = palette.border)
        }
    }
}

private fun buildDescriptionAnnotatedString(
    inlines: List<DescriptionInline>,
    palette: LearningDetailPalette,
    defaultBold: Boolean,
    onOpenSafeLink: (String) -> Unit
): AnnotatedString = buildAnnotatedString {
    for (inline in inlines) {
        when (inline) {
            is DescriptionInline.LineBreak -> append('\n')
            is DescriptionInline.Text -> {
                val decorations = buildList {
                    if (inline.underline) add(TextDecoration.Underline)
                    if (inline.strikethrough) add(TextDecoration.LineThrough)
                }
                withStyle(
                    SpanStyle(
                        fontWeight = if (defaultBold || inline.bold) FontWeight.Bold else null,
                        fontStyle = if (inline.italic) FontStyle.Italic else null,
                        textDecoration = if (decorations.isNotEmpty()) {
                            TextDecoration.combine(decorations)
                        } else null,
                        fontFamily = if (inline.code) FontFamily.Monospace else null,
                        background = if (inline.code) palette.neutralBg else Color.Unspecified
                    )
                ) {
                    append(inline.text)
                }
            }
            is DescriptionInline.Link -> {
                val linkStyle = SpanStyle(
                    color = palette.accent,
                    fontWeight = if (defaultBold || inline.bold) FontWeight.Bold else FontWeight.Medium,
                    fontStyle = if (inline.italic) FontStyle.Italic else null,
                    textDecoration = TextDecoration.Underline
                )
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "safe_description_url",
                        styles = TextLinkStyles(style = linkStyle),
                        linkInteractionListener = { onOpenSafeLink(inline.url) }
                    )
                ) {
                    append(inline.text)
                }
            }
        }
    }
}

@Composable
private fun OriginalSourceSection(
    link: LearningItemLink,
    launchFailed: Boolean,
    palette: LearningDetailPalette,
    onOpenClick: () -> Unit
) {
    val isAvailable = link is LearningItemLink.Available

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "원본 확인",
            modifier = Modifier.semantics { heading() },
            color = palette.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 26.sp
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("learning_detail_source_card"),
            shape = RoundedCornerShape(16.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "학교 LMS",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 20.sp
                    )
                    Text(
                        text = if (isAvailable) "원문 보기" else "연결 불가",
                        color = if (isAvailable) palette.accent else palette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 16.sp
                    )
                }

                Button(
                    enabled = isAvailable,
                    onClick = onOpenClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("learning_detail_open_lms_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent,
                        disabledContainerColor = palette.disabledBg,
                        disabledContentColor = palette.disabledText
                    )
                ) {
                    Text(
                        text = "LMS에서 항목 열기",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (link is LearningItemLink.Unavailable) {
                    Text(
                        text = link.reason,
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }

                if (launchFailed) {
                    Text(
                        text = "외부 브라우저를 열 수 없습니다. 설치된 브라우저를 확인한 뒤 다시 시도해 주세요.",
                        color = palette.dangerText,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }

                Text(
                    text = "제출은 LMS 원본에서 진행해 주세요. 외부 브라우저에서는 LMS 로그인이 다시 필요할 수 있습니다.",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun DisclaimerFooterCard(
    courseSucceededAt: Long?,
    palette: LearningDetailPalette
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "제출·채점 상태는 이 화면에서 단정하지 않아요.",
                color = palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 18.sp
            )
            Text(
                text = "본문은 원본 조회 시점에 따라 바뀔 수 있어요.",
                color = palette.textSecondary,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Text(
                text = "배점·제출 방식은 조회 가능한 경우에만 표시",
                color = palette.textSecondary,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Text(
                text = "과목 마지막 조회 성공: ${
                    courseSucceededAt?.let { formatLearningDeadlineKst(Instant.ofEpochMilli(it)) } ?: "기록 없음"
                }",
                color = palette.textSecondary,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun ActionFooter(
    canRefresh: Boolean,
    palette: LearningDetailPalette,
    onRefresh: () -> Unit,
    onList: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            enabled = canRefresh,
            onClick = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, palette.border)
        ) {
            Text(
                text = "학습 항목 다시 조회",
                color = if (canRefresh) palette.textPrimary else palette.disabledText,
                fontSize = 14.sp
            )
        }
        TextButton(
            onClick = onList,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Text(
                text = "학습 일정 목록으로",
                color = palette.accent,
                fontSize = 14.sp
            )
        }
    }
}
