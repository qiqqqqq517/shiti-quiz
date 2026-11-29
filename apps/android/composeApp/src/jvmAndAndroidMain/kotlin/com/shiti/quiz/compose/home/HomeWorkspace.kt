package com.shiti.quiz.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.home.HomeSnapshot
import com.shiti.quiz.compose.home.todayLearnedCount
import com.shiti.quiz.compose.study.PracticeContinuation
import com.shiti.quiz.compose.study.StudyLaunch
import com.shiti.quiz.compose.ui.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilledTonalButton as FilledTonalButton
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeWorkspace(
    loadSnapshot: suspend () -> HomeSnapshot,
    revision: Int,
    onNavigate: (AppPage) -> Unit,
    onPractice: (String?) -> Unit,
    onReview: (StudyLaunch) -> Unit,
    onRandomPractice: () -> Unit,
    onContinue: (PracticeContinuation) -> Unit
) {
    var retry by remember(loadSnapshot) { mutableIntStateOf(0) }
    val result by key(loadSnapshot, revision, retry) {
        produceState<Result<HomeSnapshot>?>(null) {
            value = try {
                Result.success(withContext(Dispatchers.IO) { loadSnapshot() })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
    }
    val snapshot = result?.getOrNull()
    if (snapshot == null) {
        ShitiScrollablePage {
            ShitiPageHeader(kicker = "Home", title = "今天，也拾起一点进步", subtitle = "从一道题开始，把练习变成积累。")
            ShitiCard {
                if (result == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("正在读取学习概览…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    ShitiNoticeBanner("学习概览读取失败，请重试。", ShitiTone.Error)
                    OutlinedButton(onClick = { retry += 1 }) { Text("重新读取") }
                }
            }
        }
        return
    }
    val banks = snapshot.banks
    val records = snapshot.records
    val smartReview = snapshot.smartReview
    val dueRefs = snapshot.dueRefs
    val now = System.currentTimeMillis()
    val dateFormat = remember(Locale.getDefault(), TimeZone.getDefault()) { SimpleDateFormat("yyyy-MM-dd") }
    val todayKey = dateFormat.format(Date(now))
    val todayCount = remember(snapshot, todayKey) { todayLearnedCount(records, now) }
    val defaultPracticeBankId = records.firstOrNull()?.bankId ?: banks.firstOrNull()?.id

    ShitiLazyPage {
        item {
            ShitiCard(tone = ShitiTone.Primary, contentPadding = 22.dp) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val showSummaryBadge = maxWidth >= 540.dp
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "WELCOME BACK",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "今天，也拾起一点进步",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "从一道题开始，把练习变成积累。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        if (showSummaryBadge) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "累计题量",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${snapshot.totalQuestionCount} 题",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "今日已练 $todayCount 题",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRandomPractice,
                        enabled = snapshot.totalQuestionCount > 0L
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("直接开始")
                    }
                    snapshot.resumableProgress?.let { saved ->
                        FilledTonalButton(onClick = { onContinue(saved) }) { Text(saved.displayLabel) }
                    }
                    OutlinedButton(onClick = { onPractice(defaultPracticeBankId) }, enabled = snapshot.totalQuestionCount > 0L) {
                        Text("按范围练")
                    }
                    FilledTonalButton(
                        onClick = { onNavigate(AppPage.Exam) },
                        enabled = snapshot.totalQuestionCount > 0L
                    ) {
                        Icon(ShitiIcons.Timer, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("模拟考试")
                    }
                    if (smartReview) {
                        FilledTonalButton(
                            onClick = { onReview(StudyLaunch(dueRefs, "今日复习", source = "今日复习")) },
                            enabled = dueRefs.isNotEmpty()
                        ) {
                            Icon(ShitiIcons.Sparkles, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("今日复习 · ${dueRefs.size}")
                        }
                    }
                    OutlinedButton(onClick = { onNavigate(AppPage.Import) }) {
                        Icon(ShitiIcons.ImportExport, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("导入题库")
                    }
                }
            }
        }

        item {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val twoColumns = maxWidth < 720.dp
                if (twoColumns) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ShitiMetricCard(
                                label = "本地题库",
                                value = "${banks.size} 个",
                                detail = "共 ${snapshot.totalQuestionCount} 道题",
                                icon = ShitiIcons.LibraryBooks,
                                tone = ShitiTone.Primary,
                                modifier = Modifier.weight(1f),
                                onClick = { onNavigate(AppPage.Banks) }
                            )
                            ShitiMetricCard(
                                label = "待掌握错题",
                                value = "${snapshot.wrongCount} 题",
                                detail = "进入错题本复习",
                                icon = Icons.Rounded.Warning,
                                tone = if (snapshot.wrongCount > 0) ShitiTone.Warning else ShitiTone.Neutral,
                                modifier = Modifier.weight(1f),
                                onClick = { onNavigate(AppPage.Collections) }
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ShitiMetricCard(
                                label = "重点收藏",
                                value = "${snapshot.favoriteCount} 题",
                                detail = "集中巩固重点题",
                                icon = Icons.Rounded.Star,
                                tone = ShitiTone.Primary,
                                modifier = Modifier.weight(1f),
                                onClick = { onNavigate(AppPage.Collections) }
                            )
                            ShitiMetricCard(
                                label = "今日已学",
                                value = "$todayCount 题",
                                detail = if (smartReview) "今日待复习 ${dueRefs.size} 题" else "共 ${records.size} 条学习记录",
                                icon = ShitiIcons.History,
                                tone = ShitiTone.Success,
                                modifier = Modifier.weight(1f),
                                onClick = { onNavigate(AppPage.Records) }
                            )
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ShitiMetricCard(
                            label = "本地题库",
                            value = "${banks.size} 个",
                            detail = "共 ${snapshot.totalQuestionCount} 道题",
                            icon = ShitiIcons.LibraryBooks,
                            tone = ShitiTone.Primary,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(AppPage.Banks) }
                        )
                        ShitiMetricCard(
                            label = "待掌握错题",
                            value = "${snapshot.wrongCount} 题",
                            detail = "进入错题本复习",
                            icon = Icons.Rounded.Warning,
                            tone = if (snapshot.wrongCount > 0) ShitiTone.Warning else ShitiTone.Neutral,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(AppPage.Collections) }
                        )
                        ShitiMetricCard(
                            label = "重点收藏",
                            value = "${snapshot.favoriteCount} 题",
                            detail = "集中巩固重点题",
                            icon = Icons.Rounded.Star,
                            tone = ShitiTone.Primary,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(AppPage.Collections) }
                        )
                        ShitiMetricCard(
                            label = "今日已学",
                            value = "$todayCount 题",
                            detail = if (smartReview) "今日待复习 ${dueRefs.size} 题" else "共 ${records.size} 条学习记录",
                            icon = ShitiIcons.History,
                            tone = ShitiTone.Success,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(AppPage.Records) }
                        )
                    }
                }
            }
        }

        item {
            ShitiCard(contentPadding = 16.dp) {
                ShitiSectionHeader(title = "快捷入口", icon = ShitiIcons.Tune)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeQuickActionChip("复习错题", ShitiIcons.Bookmark) { onNavigate(AppPage.Collections) }
                    HomeQuickActionChip("搜索题目", Icons.Rounded.Search) { onNavigate(AppPage.Search) }
                    HomeQuickActionChip("文档识别", ShitiIcons.DocumentScan) { onNavigate(AppPage.Document) }
                    HomeQuickActionChip("云端备份", ShitiIcons.CloudUpload) { onNavigate(AppPage.Cloud) }
                    HomeQuickActionChip("设置与备份", Icons.Rounded.Settings) { onNavigate(AppPage.Settings) }
                }
            }
        }

        item {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val sideBySide = maxWidth >= 740.dp
                if (sideBySide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        RecentBanksCard(banks, snapshot.questionCounts, onNavigate, onPractice, Modifier.weight(1f))
                        RecentRecordsCard(records, onNavigate, Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        RecentBanksCard(banks, snapshot.questionCounts, onNavigate, onPractice, Modifier.fillMaxWidth())
                        RecentRecordsCard(records, onNavigate, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeQuickActionChip(label: String, icon: ImageVector, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressScale = rememberShitiPressScale(interactionSource, enabled = true)
    val bgColor = shitiAnimatedColor(
        if (hovered) lerp(scheme.surfaceContainerLow, scheme.primary, 0.06f) else scheme.surfaceContainerLow,
        label = "quick_chip_bg"
    )
    val borderColor = shitiAnimatedColor(
        if (hovered) scheme.primary.copy(alpha = 0.55f) else scheme.outlineVariant,
        label = "quick_chip_border"
    )
    Surface(
        modifier = Modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .hoverable(interactionSource)
            .shitiHandCursor()
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            ),
        shape = shape,
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}
