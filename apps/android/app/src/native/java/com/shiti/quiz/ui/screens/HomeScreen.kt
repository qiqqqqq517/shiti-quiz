package com.shiti.quiz.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import com.shiti.quiz.ui.components.shitiNoRippleClickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapHoriz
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shiti.quiz.BuildConfig
import com.shiti.quiz.R
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.state.HomeStudyEntry
import com.shiti.quiz.ui.components.GlassCard
import com.shiti.quiz.ui.components.ShitiBrandHeroCard
import com.shiti.quiz.ui.components.ShitiIconBadge
import com.shiti.quiz.ui.components.ShitiProgressBar
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiRadius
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
        val shortcutCardMinHeight = homeShortcutCardMinHeightDp(density.fontScale).dp
        val shortcutGridMinHeight = homeShortcutGridMinHeightDp(density.fontScale).dp
        var compactHomeLayout by remember(maxHeight, shortcutGridMinHeight, primaryEntry) { mutableStateOf(false) }
        val homeScrollState = rememberScrollState()
        val homeContentModifier = if (compactHomeLayout) {
            Modifier
                .fillMaxSize()
                .verticalScroll(homeScrollState)
        } else {
            Modifier.fillMaxSize()
        }
        val examButtonText = if (QuizRepository.isGroupPracticeScope()) "当前题库考试" else "模拟考试"

        Column(
            modifier = homeContentModifier
                .padding(
                    horizontal = ShitiDimens.PageHorizontalPadding,
                    vertical = ShitiDimens.PageVerticalPadding
                )
        ) {
            HomeGreetingHeader(
                bankCount = bankCount,
                onOpenBankList = onOpenBankList
            )

            Spacer(Modifier.height(ShitiSpacing.Md))

            if (BuildConfig.LATEX_COMPARISON_ENABLED) {
                LatexComparisonCard(onGoPractice)
                Spacer(Modifier.height(homeSectionGap))
            }

            HomeHeroDashboardCard(
                scopeTitle = practiceScopeTitle,
                scopeName = practiceScopeName,
                scopeSummary = practiceScopeSummary,
                todayPracticeCount = todayPracticeCount,
                pendingReviewTitle = pendingReviewTitle,
                pendingReviewCount = pendingReviewCount,
                primaryEntry = primaryEntry,
                onGoPractice = onGoPractice,
                onContinuePractice = onContinuePractice,
                onStartRandomPractice = onStartRandomPractice,
                onGoExam = onGoExam,
                onGoImport = onGoImport,
                onOpenBankList = onOpenBankList
            )

            Spacer(Modifier.height(ShitiSpacing.Md))

            HomeSecondaryActionStrip(
                primaryEntry = primaryEntry,
                examButtonText = examButtonText,
                onGoPractice = onGoPractice,
                onStartRandomPractice = onStartRandomPractice,
                onGoExam = onGoExam,
                onRestoreBackup = onRestoreBackup
            )

            Spacer(Modifier.height(ShitiSpacing.Md))

            HomeShortcutGrid(
                bankCount = bankCount,
                favoriteCount = QuizRepository.favoriteQuestions.size,
                wrongCount = QuizRepository.wrongBookEntriesForCurrentScope().size,
                recordCount = QuizRepository.studyRecords.size,
                onOpenBankList = onOpenBankList,
                onOpenWrongBook = onOpenWrongBook,
                onOpenFavorites = onOpenFavorites,
                onOpenRecords = onOpenRecords,
                fillHeight = !compactHomeLayout,
                cardMinHeight = shortcutCardMinHeight,
                modifier = if (compactHomeLayout) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = ShitiSpacing.Xs)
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
private fun HomeGreetingHeader(
    bankCount: Int,
    onOpenBankList: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(12.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(ShitiRadius.Pill)
                        )
                )
                Text(
                    text = "拾题",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = homeGreetingText(),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (bankCount > 0) {
            Surface(
                modifier = Modifier.shitiNoRippleClickable(onClick = onOpenBankList),
                shape = RoundedCornerShape(ShitiRadius.Pill),
                color = ShitiColors.CardSoft,
                border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LibraryBooks,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "$bankCount 份题库",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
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
            ),
        verticalArrangement = Arrangement.spacedBy(homeSectionGap)
    ) {
        HomeGreetingHeader(
            bankCount = bankCount,
            onOpenBankList = onOpenBankList
        )

        HomeEmptyLibraryCard(
            bankCount = bankCount,
            recordCount = recordCount,
            onGoImport = onGoImport,
            onRestoreBackup = onRestoreBackup,
            onOpenBankList = onOpenBankList,
            onOpenRecords = onOpenRecords
        )

        if (BuildConfig.LATEX_COMPARISON_ENABLED) {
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
    val showIllustration = QuizRepository.shitiModeEnabled
    val primaryBtnBg = if (ShitiColors.isDarkMode) MaterialTheme.colorScheme.primary else Color.White
    val primaryBtnContent = if (ShitiColors.isDarkMode) Color(0xFF101A2B) else ShitiColors.HeroBlueStart

    Column(verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)) {
        ShitiBrandHeroCard(contentPadding = ShitiSpacing.Xl) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ShitiSpacing.Md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "还没有可练习的题目",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ShitiColors.HeroTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (bankCount == 0) {
                            "支持 Word、Excel、TXT 和带文字层的 PDF。"
                        } else {
                            "当前题库还没有题目，可以继续导入，或从备份恢复。"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = ShitiColors.HeroTextSecondary
                    )
                }
                if (showIllustration) {
                    Box(
                        modifier = Modifier.size(92.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(82.dp)
                                .clip(CircleShape)
                                .background(ShitiColors.HeroOverlayGlass)
                        )
                        Image(
                            painter = painterResource(R.drawable.illus_home_welcome),
                            contentDescription = null,
                            modifier = Modifier.size(88.dp).alpha(0.96f),
                            contentScale = ContentScale.Fit
                        )
                    }
                }
            }
            Spacer(Modifier.height(ShitiSpacing.Lg))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 50.dp)
                    .shitiNoRippleClickable(onClick = onGoImport),
                shape = RoundedCornerShape(ShitiRadius.Pill),
                color = primaryBtnBg
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = primaryBtnContent,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = importLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = primaryBtnContent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        GlassCard(contentPadding = ShitiSpacing.Lg) {
            CompactHomeActionButton(
                icon = Icons.Rounded.Download,
                text = "从备份恢复",
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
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
}

@Composable
private fun HomeHeroDashboardCard(
    scopeTitle: String,
    scopeName: String,
    scopeSummary: String,
    todayPracticeCount: Int,
    pendingReviewTitle: String,
    pendingReviewCount: Int,
    primaryEntry: HomeStudyEntry,
    onGoPractice: () -> Unit,
    onContinuePractice: () -> Unit,
    onStartRandomPractice: () -> Unit,
    onGoExam: () -> Unit,
    onGoImport: () -> Unit,
    onOpenBankList: () -> Unit
) {
    val showIllustration = QuizRepository.shitiModeEnabled
    val primaryText = when (primaryEntry) {
        HomeStudyEntry.RETURN_EXAM -> "返回考试"
        HomeStudyEntry.CONTINUE_PRACTICE -> "继续上次"
        HomeStudyEntry.CONTINUE_SAVED -> "继续已存进度"
        HomeStudyEntry.DIRECT_START -> "直接开始"
        HomeStudyEntry.IMPORT -> "导入第一份题库"
        HomeStudyEntry.ADJUST_SCOPE -> "调整范围"
    }
    val onPrimaryClick = when (primaryEntry) {
        HomeStudyEntry.RETURN_EXAM -> onGoExam
        HomeStudyEntry.CONTINUE_PRACTICE, HomeStudyEntry.CONTINUE_SAVED -> onContinuePractice
        HomeStudyEntry.DIRECT_START -> onStartRandomPractice
        HomeStudyEntry.IMPORT -> onGoImport
        HomeStudyEntry.ADJUST_SCOPE -> onGoPractice
    }
    val primaryBtnBg = if (ShitiColors.isDarkMode) MaterialTheme.colorScheme.primary else Color.White
    val primaryBtnContent = if (ShitiColors.isDarkMode) Color(0xFF101A2B) else ShitiColors.HeroBlueStart
    val dailyGoal = 20f
    val dailyProgress = (todayPracticeCount / dailyGoal).coerceIn(0f, 1f)

    ShitiBrandHeroCard(contentPadding = ShitiSpacing.Lg) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ShitiSpacing.Md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(ShitiRadius.Pill),
                        color = ShitiColors.HeroOverlayGlass,
                        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.HeroOverlayBorder)
                    ) {
                        Text(
                            text = scopeTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = ShitiColors.HeroTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            maxLines = 1
                        )
                    }
                    Surface(
                        modifier = Modifier.shitiNoRippleClickable(onClick = onOpenBankList),
                        shape = RoundedCornerShape(ShitiRadius.Pill),
                        color = ShitiColors.HeroOverlayGlassStrong,
                        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.HeroOverlayBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                tint = ShitiColors.HeroTextPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "换题库",
                                style = MaterialTheme.typography.labelSmall,
                                color = ShitiColors.HeroTextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
                Text(
                    text = scopeName,
                    style = MaterialTheme.typography.titleLarge,
                    color = ShitiColors.HeroTextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = scopeSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = ShitiColors.HeroTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showIllustration) {
                val imageOffsetY = if (QuizRepository.cardAnimationEnabled) {
                    val density = LocalDensity.current
                    val floatDistancePx = with(density) { ShitiMotion.HeroFloatDistance.toPx() }
                    val heroFloat = rememberInfiniteTransition(label = "home_hero_float")
                    heroFloat.animateFloat(
                        initialValue = -floatDistancePx,
                        targetValue = floatDistancePx,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = ShitiMotion.HeroFloatMillis),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "home_hero_float_y"
                    ).value
                } else {
                    0f
                }
                Box(
                    modifier = Modifier.size(86.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .clip(CircleShape)
                            .background(ShitiColors.HeroOverlayGlass)
                    )
                    Image(
                        painter = painterResource(R.drawable.illus_home_welcome),
                        contentDescription = null,
                        modifier = Modifier
                            .size(86.dp)
                            .graphicsLayer { translationY = imageOffsetY }
                            .alpha(0.96f),
                        contentScale = ContentScale.Fit
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HeroGlassMetricTile(
                label = "今日练题",
                value = "$todayPracticeCount",
                unit = "题",
                modifier = Modifier.weight(1f)
            )
            HeroGlassMetricTile(
                label = pendingReviewTitle,
                value = "$pendingReviewCount",
                unit = "题",
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "今日目标进度",
                style = MaterialTheme.typography.labelSmall,
                color = ShitiColors.HeroTextSecondary
            )
            Text(
                text = "${todayPracticeCount.coerceAtLeast(0)} / ${dailyGoal.toInt()} 题",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = ShitiColors.HeroTextPrimary,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(5.dp))
        ShitiProgressBar(
            progress = dailyProgress,
            height = 5.dp,
            trackColor = Color.White.copy(alpha = 0.20f),
            fillStartColor = Color.White,
            fillEndColor = Color(0xFFD6E5FF)
        )

        Spacer(Modifier.height(14.dp))

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .shitiNoRippleClickable(onClick = onPrimaryClick),
            shape = RoundedCornerShape(ShitiRadius.Pill),
            color = primaryBtnBg
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = primaryBtnContent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = primaryText,
                    style = MaterialTheme.typography.titleSmall,
                    color = primaryBtnContent,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        if (primaryEntry == HomeStudyEntry.RETURN_EXAM) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "已答 ${QuizRepository.examAnsweredCount()} / ${QuizRepository.examQuestions.size} 题，返回后继续原考试。",
                style = MaterialTheme.typography.bodySmall,
                color = ShitiColors.HeroTextSecondary
            )
        }
    }
}

@Composable
private fun HeroGlassMetricTile(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = ShitiColors.HeroOverlayGlass,
        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.HeroOverlayBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ShitiColors.HeroTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                    color = ShitiColors.HeroTextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = ShitiColors.HeroTextSecondary,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun HomeSecondaryActionStrip(
    primaryEntry: HomeStudyEntry,
    examButtonText: String,
    onGoPractice: () -> Unit,
    onStartRandomPractice: () -> Unit,
    onGoExam: () -> Unit,
    onRestoreBackup: () -> Unit
) {
    val actionButtonMinHeight = 46.dp
    when (primaryEntry) {
        HomeStudyEntry.RETURN_EXAM -> Unit
        HomeStudyEntry.IMPORT -> {
            CompactHomeActionButton(
                icon = Icons.Rounded.Download,
                text = "从备份恢复",
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = actionButtonMinHeight),
                onClick = onRestoreBackup
            )
        }
        HomeStudyEntry.CONTINUE_PRACTICE, HomeStudyEntry.CONTINUE_SAVED -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CompactHomeActionButton(
                        icon = Icons.Rounded.PlayArrow,
                        text = "直接开始",
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = actionButtonMinHeight),
                        onClick = onStartRandomPractice
                    )
                    CompactHomeActionButton(
                        icon = Icons.Rounded.PlayArrow,
                        text = "按范围练",
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = actionButtonMinHeight),
                        onClick = onGoPractice
                    )
                }
                CompactHomeActionButton(
                    icon = Icons.Rounded.Timer,
                    text = examButtonText,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = actionButtonMinHeight),
                    onClick = onGoExam
                )
            }
        }
        else -> {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CompactHomeActionButton(
                    icon = Icons.Rounded.PlayArrow,
                    text = "按范围练",
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = actionButtonMinHeight),
                    onClick = onGoPractice
                )
                CompactHomeActionButton(
                    icon = Icons.Rounded.Timer,
                    text = examButtonText,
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
    val shape = RoundedCornerShape(ShitiRadius.Pill)
    val bgColor by animateColorAsState(
        targetValue = if (primary) MaterialTheme.colorScheme.primary else ShitiColors.CardSoft,
        animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0),
        label = "home_action_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (primary) MaterialTheme.colorScheme.primary else ShitiColors.LineSoft,
        animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0),
        label = "home_action_border"
    )
    val contentColor = if (primary) ShitiColors.TextOnBrand else MaterialTheme.colorScheme.onSurface
    val iconColor = if (primary) ShitiColors.TextOnBrand else MaterialTheme.colorScheme.primary
    val shadowModifier = if (!ShitiColors.isDarkMode) {
        Modifier.shadow(
            elevation = if (primary) 3.dp else 1.5.dp,
            shape = shape,
            clip = false,
            ambientColor = if (primary) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else ShitiColors.CardShadow.copy(alpha = 0.06f),
            spotColor = if (primary) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f) else ShitiColors.CardShadow.copy(alpha = 0.10f)
        )
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .then(shadowModifier)
            .shitiNoRippleClickable(onClick = onClick),
        shape = shape,
        color = bgColor,
        border = BorderStroke(ShitiDimens.Hairline, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 46.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = text,
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

internal fun homeShortcutCardMinHeightDp(fontScale: Float): Float {
    val safeScale = fontScale.coerceAtLeast(1f)
    // 24dp 垂直内边距(12*2) + 38dp 图标徽章 + 10dp 图标与数值最小间距 + 2dp 数值与标题间距 + 6dp 字体绘制安全余量
    // 文本行高：headlineMedium(30sp) + titleSmall(20sp) = 50sp
    return 80f + 50f * safeScale
}

internal fun homeShortcutGridMinHeightDp(fontScale: Float): Float {
    return homeShortcutCardMinHeightDp(fontScale) * 2f + 10f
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
    fillHeight: Boolean,
    cardMinHeight: Dp,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = if (fillHeight) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HomeShortcutCard(
                icon = Icons.Rounded.Warning,
                iconTint = ShitiColors.StateDanger,
                iconBadgeColor = ShitiColors.IconBadgeDanger,
                label = "错题本",
                value = wrongCount.toString(),
                desc = "复习错题",
                fillHeight = fillHeight,
                minHeight = cardMinHeight,
                modifier = if (fillHeight) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f),
                onClick = onOpenWrongBook
            )
            HomeShortcutCard(
                icon = Icons.Rounded.Star,
                iconTint = ShitiColors.StateWarning,
                iconBadgeColor = ShitiColors.IconBadgeWarm,
                label = "收藏夹",
                value = favoriteCount.toString(),
                desc = "查看收藏",
                fillHeight = fillHeight,
                minHeight = cardMinHeight,
                modifier = if (fillHeight) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f),
                onClick = onOpenFavorites
            )
        }
        Row(
            modifier = if (fillHeight) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HomeShortcutCard(
                icon = Icons.Rounded.AutoStories,
                iconTint = MaterialTheme.colorScheme.primary,
                iconBadgeColor = ShitiColors.IconBadgePrimary,
                label = "题库管理",
                value = bankCount.toString(),
                desc = "管理题库",
                fillHeight = fillHeight,
                minHeight = cardMinHeight,
                modifier = if (fillHeight) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f),
                onClick = onOpenBankList
            )
            HomeShortcutCard(
                icon = Icons.Rounded.Timer,
                iconTint = ShitiColors.StateSuccess,
                iconBadgeColor = ShitiColors.IconBadgeSuccess,
                label = "学习记录",
                value = recordCount.toString(),
                desc = "查看记录",
                fillHeight = fillHeight,
                minHeight = cardMinHeight,
                modifier = if (fillHeight) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f),
                onClick = onOpenRecords
            )
        }
    }
}

@Composable
private fun HomeShortcutCard(
    icon: ImageVector,
    iconTint: Color,
    iconBadgeColor: Color,
    label: String,
    value: String,
    desc: String,
    fillHeight: Boolean,
    minHeight: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(ShitiRadius.Lg)
    val shadowModifier = if (!ShitiColors.isDarkMode) {
        Modifier.shadow(
            elevation = ShitiDimens.CardElevationLight,
            shape = shape,
            clip = false,
            ambientColor = ShitiColors.CardShadow.copy(alpha = 0.08f),
            spotColor = ShitiColors.CardShadow.copy(alpha = 0.12f)
        )
    } else {
        Modifier
    }
    Surface(
        modifier = modifier
            .then(shadowModifier)
            .shitiNoRippleClickable(onClick = onClick),
        shape = shape,
        color = ShitiColors.CardSoft,
        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
    ) {
        Box(modifier = if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    color = iconTint.copy(alpha = if (ShitiColors.isDarkMode) 0.12f else 0.08f),
                    radius = size.minDimension * 0.48f,
                    center = Offset(size.width * 0.94f, size.height * 0.92f)
                )
            }
            Column(
                modifier = (if (fillHeight) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = minHeight)
                }).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShitiIconBadge(
                        icon = icon,
                        tint = iconTint,
                        containerColor = iconBadgeColor,
                        size = 38.dp,
                        iconSize = 19.dp,
                        cornerRadius = 12.dp
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = ShitiColors.TextTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private fun homeGreetingText(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..8 -> "早上好"
        in 9..11 -> "上午好"
        in 12..13 -> "中午好"
        in 14..17 -> "下午好"
        else -> "晚上好"
    }
}

private fun isToday(timestamp: Long): Boolean {
    if (timestamp <= 0L) return false
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }
    return now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
}
