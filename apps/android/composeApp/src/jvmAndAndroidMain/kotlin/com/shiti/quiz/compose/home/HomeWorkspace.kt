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
    onRestoreBackup: (() -> Unit)?,
    onPractice: (String?) -> Unit,
    onReview: (StudyLaunch) -> Unit,
    onOpenFavorites: () -> Unit,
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
            ShitiPageHeader(kicker = "", title = "刷题首页")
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
    val dateFormat = remember(Locale.getDefault(), TimeZone.getDefault()) { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }
    val todayKey = dateFormat.format(Date(now))
    val todayCount = remember(snapshot, todayKey) { todayLearnedCount(records, now) }
    val defaultPracticeBankId = records.firstOrNull()?.bankId ?: banks.firstOrNull()?.id
    val questionCount = snapshot.totalQuestionCount

    ShitiLazyPage {
        item {
            if (questionCount == 0L) {
                ShitiEmptyState(
                    icon = ShitiIcons.LibraryBooks,
                    title = "还没有可练习的题目",
                    message = if (onRestoreBackup != null) "支持 Word、Excel、文本题库和拾题 JSON / ZIP 备份。" else "可以粘贴题目原文创建题库。",
                    action = {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(onClick = { onNavigate(AppPage.Import) }) {
                                Icon(ShitiIcons.ImportExport, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (banks.isEmpty()) "导入第一份题库" else "导入题目")
                            }
                            if (onRestoreBackup != null) {
                                OutlinedButton(onClick = onRestoreBackup) {
                                    Icon(ShitiIcons.History, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("从备份恢复")
                                }
                            }
                        }
                    }
                )
                return@item
            }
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
                                text = "刷题首页",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = if (showSummaryBadge) "${banks.size} 个题库" else "${banks.size} 个题库 · $questionCount 道题 · 今日已练 $todayCount 题",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        if (showSummaryBadge) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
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
                                        text = "$questionCount 题",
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
                    Button(onClick = onRandomPractice) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("直接开始")
                    }
                    snapshot.resumableProgress?.let { saved ->
                        FilledTonalButton(onClick = { onContinue(saved) }) { Text(saved.displayLabel) }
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
                    OutlinedButton(onClick = { onPractice(defaultPracticeBankId) }) {
                        Text("按范围练")
                    }
                    OutlinedButton(onClick = { onNavigate(AppPage.Exam) }) {
                        Icon(ShitiIcons.Timer, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("模拟考试")
                    }
                    OutlinedButton(onClick = { onNavigate(AppPage.Import) }) {
                        Icon(ShitiIcons.ImportExport, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("导入题库")
                    }
                }
            }
        }

        if (banks.isEmpty() && records.isEmpty() && snapshot.favoriteCount == 0 && snapshot.wrongCount == 0) return@ShitiLazyPage

        item {
            val metrics = listOf(
                HomeMetricItem("本地题库", "${banks.size} 个", "共 ${snapshot.totalQuestionCount} 道题", ShitiIcons.LibraryBooks, ShitiTone.Primary) { onNavigate(AppPage.Banks) },
                HomeMetricItem("待掌握错题", "${snapshot.wrongCount} 题", "进入错题本复习", Icons.Rounded.Warning, if (snapshot.wrongCount > 0) ShitiTone.Warning else ShitiTone.Neutral) { onNavigate(AppPage.Collections) },
                HomeMetricItem("重点收藏", "${snapshot.favoriteCount} 题", "集中巩固重点题", Icons.Rounded.Star, ShitiTone.Primary, onOpenFavorites),
                HomeMetricItem("今日已学", "$todayCount 题", if (smartReview) "今日待复习 ${dueRefs.size} 题" else "共 ${records.size} 条学习记录", ShitiIcons.History, ShitiTone.Success) { onNavigate(AppPage.Records) }
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val twoColumns = maxWidth < ShitiBreakpoints.TwoColumn
                if (twoColumns) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        metrics.chunked(2).forEach { row ->
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { item ->
                                    ShitiMetricCard(
                                        label = item.label,
                                        value = item.value,
                                        detail = item.detail,
                                        icon = item.icon,
                                        tone = item.tone,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                        onClick = item.onClick
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        metrics.forEach { item ->
                            ShitiMetricCard(
                                label = item.label,
                                value = item.value,
                                detail = item.detail,
                                icon = item.icon,
                                tone = item.tone,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                onClick = item.onClick
                            )
                        }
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
                val sideBySide = maxWidth >= ShitiBreakpoints.TwoColumn
                if (sideBySide) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        RecentBanksCard(banks, snapshot.questionCounts, onNavigate, onPractice, Modifier.weight(1f).fillMaxHeight())
                        RecentRecordsCard(records, onNavigate, Modifier.weight(1f).fillMaxHeight())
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

private data class HomeMetricItem(
    val label: String,
    val value: String,
    val detail: String,
    val icon: ImageVector,
    val tone: ShitiTone,
    val onClick: () -> Unit
)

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
            .defaultMinSize(minHeight = 44.dp)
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
