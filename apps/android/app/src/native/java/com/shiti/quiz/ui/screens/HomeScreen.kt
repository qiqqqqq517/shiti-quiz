package com.shiti.quiz.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import com.shiti.quiz.ui.components.shitiNoRippleClickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.BuildConfig
import com.shiti.quiz.R
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.state.HomeStudyEntry
import com.shiti.quiz.ui.components.GlassCard
import com.shiti.quiz.ui.components.IllustrationHeroCard
import com.shiti.quiz.ui.components.ShitiHeader
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiSpacing
import java.util.Calendar

@Composable
fun HomeScreen(
    onGoImport: () -> Unit,
    onGoPractice: () -> Unit,
    onContinuePractice: () -> Unit,
    onStartRandomPractice: () -> Unit,
    onGoExam: () -> Unit,
    onOpenBankList: () -> Unit,
    onRestoreBackup: () -> Unit,
    onOpenWrongBook: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenRecords: () -> Unit
) {
    val primaryEntry = QuizRepository.homeStudyEntry()
    val homeSectionGap = ShitiSpacing.Lg

    if (primaryEntry == HomeStudyEntry.IMPORT) {
        HomeEmptyLibraryContent(
            bankCount = QuizRepository.banks.size,
            recordCount = QuizRepository.studyRecords.size,
            onGoImport = onGoImport,
            onRestoreBackup = onRestoreBackup,
            onOpenBankList = onOpenBankList,
            onOpenRecords = onOpenRecords,
            onGoPractice = onGoPractice
        )
        return
    }

    val bankCount = QuizRepository.banks.size
    val practiceScopeTitle = if (QuizRepository.isGroupPracticeScope()) "当前练习范围" else "当前题库"
    val practiceScopeName = QuizRepository.currentPracticeScopeLabel()
    val practiceScopeSummary = QuizRepository.currentPracticeScopeSummary()
    val todayPracticeCount = QuizRepository.studyRecords
        .filter { record ->
            record.source in listOf("练习", "错题练习", "今日复习", "收藏练习") && isToday(record.timestamp)
        }
        .sumOf { record -> record.total }
    val smartReviewEnabled = QuizRepository.wrongBookSmartReviewEnabled
    val pendingReviewCount = if (smartReviewEnabled) {
        QuizRepository.todayWrongBookSmartReviewCount()
    } else {
        QuizRepository.wrongBookActiveCount()
    }
    val pendingReviewTitle = if (smartReviewEnabled) "今日待复习" else "待复习"

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val shortcutGridMinHeight = 224.dp * density.fontScale.coerceIn(1f, 1.2f)
        var compactHomeLayout by remember(maxHeight, shortcutGridMinHeight) { mutableStateOf(false) }
        val homeScrollState = rememberScrollState()
        val homeContentModifier = if (compactHomeLayout) {
            Modifier
                .fillMaxSize()
                .verticalScroll(homeScrollState)
        } else {
            Modifier.fillMaxSize()
        }
        Column(
            modifier = homeContentModifier
                .padding(
                    horizontal = ShitiDimens.PageHorizontalPadding,
                    vertical = ShitiDimens.PageVerticalPadding
                )
        ) {
            ShitiHeader(
                kicker = "拾题",
                title = "刷题",
                subtitle = ""
            )

            Spacer(Modifier.height(homeSectionGap))

            if (BuildConfig.LATEX_COMPARISON_ENABLED) {
                LatexComparisonCard(onGoPractice)
                Spacer(Modifier.height(homeSectionGap))
            }

            IllustrationHeroCard(
                title = "欢迎回来",
                subtitle = "继续练习、考试或查看学习记录。",
                imageRes = R.drawable.illus_home_welcome,
                modifier = Modifier.height(ShitiDimens.HeroCardHeight),
                imageSize = ShitiDimens.HeroImageSize
            )

            Spacer(Modifier.height(homeSectionGap))

            TodayStatusCard(
                scopeTitle = practiceScopeTitle,
                scopeName = practiceScopeName,
                scopeSummary = practiceScopeSummary,
                todayPracticeCount = todayPracticeCount,
                pendingReviewTitle = pendingReviewTitle,
                pendingReviewCount = pendingReviewCount,
                examButtonText = if (QuizRepository.isGroupPracticeScope()) "当前题库考试" else "模拟考试",
                primaryEntry = primaryEntry,
                onGoPractice = onGoPractice,
                onContinuePractice = onContinuePractice,
                onStartRandomPractice = onStartRandomPractice,
                onGoExam = onGoExam,
                onGoImport = onGoImport,
                onOpenBankList = onOpenBankList,
                onRestoreBackup = onRestoreBackup
            )

            Spacer(Modifier.height(homeSectionGap))

            HomeShortcutGrid(
                bankCount = bankCount,
                favoriteCount = QuizRepository.favoriteQuestions.size,
                wrongCount = QuizRepository.wrongBookEntriesForCurrentScope().size,
                recordCount = QuizRepository.studyRecords.size,
                onOpenBankList = onOpenBankList,
                onOpenWrongBook = onOpenWrongBook,
                onOpenFavorites = onOpenFavorites,
                onOpenRecords = onOpenRecords,
                modifier = if (compactHomeLayout) {
                    Modifier
                        .fillMaxWidth()
                        .height(shortcutGridMinHeight)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = homeSectionGap)
                        .onSizeChanged { size ->
                            val gridHeight = with(density) { size.height.toDp() }
                            if (gridHeight < shortcutGridMinHeight) {
                                compactHomeLayout = true
                            }
                        }
                }
            )

            if (compactHomeLayout) {
                Spacer(Modifier.height(homeSectionGap))
            }
        }
    }
}

@Composable
private fun HomeEmptyLibraryContent(
    bankCount: Int,
    recordCount: Int,
    onGoImport: () -> Unit,
    onRestoreBackup: () -> Unit,
    onOpenBankList: () -> Unit,
    onOpenRecords: () -> Unit,
    onGoPractice: () -> Unit
) {
    val homeSectionGap = ShitiSpacing.Lg
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = ShitiDimens.PageHorizontalPadding,
                vertical = ShitiDimens.PageVerticalPadding
            )
    ) {
        ShitiHeader(
            kicker = "拾题",
            title = "刷题",
            subtitle = ""
        )

        Spacer(Modifier.height(homeSectionGap))

        HomeEmptyLibraryCard(
            bankCount = bankCount,
            recordCount = recordCount,
            onGoImport = onGoImport,
            onRestoreBackup = onRestoreBackup,
            onOpenBankList = onOpenBankList,
            onOpenRecords = onOpenRecords
        )

        if (BuildConfig.LATEX_COMPARISON_ENABLED) {
            Spacer(Modifier.height(homeSectionGap))
            LatexComparisonCard(onGoPractice)
        }
    }
}

@Composable
private fun HomeEmptyLibraryCard(
    bankCount: Int,
    recordCount: Int,
    onGoImport: () -> Unit,
    onRestoreBackup: () -> Unit,
    onOpenBankList: () -> Unit,
    onOpenRecords: () -> Unit
) {
    val importLabel = if (bankCount == 0) "导入第一份题库" else "导入题目"
    GlassCard(contentPadding = ShitiSpacing.Xl) {
        Text(
            text = "还没有可练习的题目",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (bankCount == 0) {
                "支持 Word、Excel、TXT 和带文字层的 PDF。"
            } else {
                "当前题库还没有题目，可以继续导入，或从之前的备份恢复。"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(ShitiSpacing.Lg))
        CompactHomeActionButton(
            icon = Icons.Rounded.Description,
            text = importLabel,
            primary = true,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
            onClick = onGoImport
        )
        Spacer(Modifier.height(10.dp))
        CompactHomeActionButton(
            icon = Icons.Rounded.Download,
            text = "从备份恢复",
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
            onClick = onRestoreBackup
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onOpenBankList) { Text("题库管理") }
            if (recordCount > 0) {
                TextButton(onClick = onOpenRecords) { Text("学习记录（$recordCount）") }
            }
        }
    }
}

@Composable
private fun TodayStatusCard(
    scopeTitle: String,
    scopeName: String,
    scopeSummary: String,
    todayPracticeCount: Int,
    pendingReviewTitle: String,
    pendingReviewCount: Int,
    examButtonText: String,
    primaryEntry: HomeStudyEntry,
    onGoPractice: () -> Unit,
    onContinuePractice: () -> Unit,
    onStartRandomPractice: () -> Unit,
    onGoExam: () -> Unit,
    onGoImport: () -> Unit,
    onOpenBankList: () -> Unit,
    onRestoreBackup: () -> Unit
) {
    val currentBankMinHeight = 60.dp
    val metricCardMinHeight = 56.dp
    val actionButtonMinHeight = 46.dp

    GlassCard(contentPadding = ShitiSpacing.Lg) {
        Text(
            text = "今日学习状态",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        MiniStatusCard(
            title = scopeTitle,
            value = "$scopeName · $scopeSummary",
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = currentBankMinHeight)
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniStatusCard(
                title = "今日练题",
                value = "${todayPracticeCount} 题",
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = metricCardMinHeight)
            )
            MiniStatusCard(
                title = pendingReviewTitle,
                value = "${pendingReviewCount} 题",
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = metricCardMinHeight)
            )
        }
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = onOpenBankList) { Text("换题库") }
        val primaryText = when (primaryEntry) {
            HomeStudyEntry.RETURN_EXAM -> "返回考试"
            HomeStudyEntry.CONTINUE_PRACTICE -> "继续上次"
            HomeStudyEntry.CONTINUE_SAVED -> "继续已存进度"
            HomeStudyEntry.DIRECT_START -> "直接开始"
            HomeStudyEntry.IMPORT -> "导入第一份题库"
            HomeStudyEntry.ADJUST_SCOPE -> "调整范围"
        }
        CompactHomeActionButton(
            icon = Icons.Rounded.PlayArrow,
            text = primaryText,
            primary = true,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = actionButtonMinHeight),
            onClick = when (primaryEntry) {
                HomeStudyEntry.RETURN_EXAM -> onGoExam
                HomeStudyEntry.CONTINUE_PRACTICE, HomeStudyEntry.CONTINUE_SAVED -> onContinuePractice
                HomeStudyEntry.DIRECT_START -> onStartRandomPractice
                HomeStudyEntry.IMPORT -> onGoImport
                HomeStudyEntry.ADJUST_SCOPE -> onGoPractice
            }
        )
        if (primaryEntry == HomeStudyEntry.RETURN_EXAM) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "已答 ${QuizRepository.examAnsweredCount()} / ${QuizRepository.examQuestions.size} 题，返回后继续原考试。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else if (primaryEntry == HomeStudyEntry.IMPORT) {
            TextButton(onClick = onRestoreBackup) { Text("从备份恢复") }
        } else if (primaryEntry == HomeStudyEntry.CONTINUE_PRACTICE || primaryEntry == HomeStudyEntry.CONTINUE_SAVED) {
            Spacer(Modifier.height(10.dp))
            CompactHomeActionButton(
                icon = Icons.Rounded.PlayArrow, text = "直接开始",
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = actionButtonMinHeight),
                onClick = onStartRandomPractice
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CompactHomeActionButton(
                    icon = Icons.Rounded.PlayArrow, text = "按范围练",
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = actionButtonMinHeight),
                    onClick = onGoPractice
                )
                CompactHomeActionButton(
                    icon = Icons.Rounded.Timer, text = examButtonText,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = actionButtonMinHeight),
                    onClick = onGoExam
                )
            }
        } else {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CompactHomeActionButton(
                    icon = Icons.Rounded.PlayArrow, text = "按范围练",
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = actionButtonMinHeight),
                    onClick = onGoPractice
                )
                CompactHomeActionButton(
                    icon = Icons.Rounded.Timer, text = examButtonText,
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = actionButtonMinHeight),
                    onClick = onGoExam
                )
            }
        }
    }
}

@Composable
private fun CompactHomeActionButton(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    val motionEnabled = QuizRepository.cardAnimationEnabled
    val bgColor by animateColorAsState(
        targetValue = if (primary) ShitiColors.BrandPrimarySoft else ShitiColors.CardWhite86,
        animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0),
        label = "home_action_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (primary) ShitiColors.LineSelected else ShitiColors.LineStrong,
        animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0),
        label = "home_action_border"
    )
    Surface(
        modifier = modifier.shitiNoRippleClickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = bgColor,
        border = BorderStroke(ShitiDimens.Hairline, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 46.dp)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

@Composable
private fun MiniStatusCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = ShitiColors.CardWhite62,
        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HomeShortcutGrid(
    bankCount: Int,
    favoriteCount: Int,
    wrongCount: Int,
    recordCount: Int,
    onOpenBankList: () -> Unit,
    onOpenWrongBook: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenRecords: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HomeShortcutCard(
                icon = Icons.Rounded.Warning,
                label = "错题本",
                value = wrongCount.toString(),
                desc = "复习错题",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onClick = onOpenWrongBook
            )
            HomeShortcutCard(
                icon = Icons.Rounded.Star,
                label = "收藏夹",
                value = favoriteCount.toString(),
                desc = "查看收藏",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onClick = onOpenFavorites
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HomeShortcutCard(
                icon = Icons.Rounded.AutoStories,
                label = "题库管理",
                value = bankCount.toString(),
                desc = "管理题库",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onClick = onOpenBankList
            )
            HomeShortcutCard(
                icon = Icons.Rounded.Timer,
                label = "学习记录",
                value = recordCount.toString(),
                desc = "查看记录",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                onClick = onOpenRecords
            )
        }
    }
}

@Composable
private fun HomeShortcutCard(
    icon: ImageVector,
    label: String,
    value: String,
    desc: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .shitiNoRippleClickable(onClick = onClick),
        shape = RoundedCornerShape(26.dp),
        color = ShitiColors.CardWhite72,
        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun isToday(timestamp: Long): Boolean {
    if (timestamp <= 0L) return false
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }
    return now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
}
