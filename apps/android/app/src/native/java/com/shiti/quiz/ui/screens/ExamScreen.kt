package com.shiti.quiz.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.shiti.quiz.ui.components.shitiNoRippleClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.state.ExamSummary
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.components.ActionPillButton
import com.shiti.quiz.ui.components.EmptyStateIllustration
import com.shiti.quiz.ui.components.GlassCard
import com.shiti.quiz.ui.components.QuestionInkToolbar
import com.shiti.quiz.ui.components.ShitiBrandHeroCard
import com.shiti.quiz.ui.components.ShitiProgressBar
import com.shiti.quiz.ui.components.ShitiScoreRing
import com.shiti.quiz.ui.components.rememberQuestionInkController
import com.shiti.quiz.ui.components.questionInkLayer
import com.shiti.quiz.ui.components.MetricGlassCard
import com.shiti.quiz.ui.components.ClozeAnswerInputs
import com.shiti.quiz.ui.components.MatchingAnswerInputs
import com.shiti.quiz.ui.components.MultiBlankAnswerInputs
import com.shiti.quiz.ui.components.NoticeCard
import com.shiti.quiz.ui.components.OrderingAnswerInputs
import com.shiti.quiz.ui.components.QuizOptionCard
import com.shiti.quiz.ui.components.QuestionImagesBlock
import com.shiti.quiz.ui.components.ReadingAnswerInputs
import com.shiti.quiz.ui.components.WordBankAnswerInputs
import com.shiti.quiz.ui.components.StatusChip
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiRadius
import com.shiti.quiz.ui.theme.ShitiSpacing
import com.shiti.quiz.ui.components.MathText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.math.abs

private enum class ExamGroupMode {
    RANDOM,
    CUSTOM
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExamScreen(
    onBackHome: () -> Unit,
    onGoPractice: () -> Unit,
    onOpenRecord: (String) -> Unit
) {
    val context = LocalContext.current
    val examScopeKey = QuizRepository.currentPracticeScopeKey()
    val examScopeLabel = QuizRepository.currentPracticeScopeLabel()
    val examScopeQuestions = QuizRepository.activePracticePoolQuestions()
    val examEligibleQuestions = examScopeQuestions.filter(QuizRepository::isQuestionScorableForExam)
    val typeAvailableCounts = QuizRepository.questionTypeCounts(examEligibleQuestions)
        .filterKeys { it in examTypeOrder }
    val availableExamTypes = remember(typeAvailableCounts) {
        examTypeOrder.filter { (typeAvailableCounts[it] ?: 0) > 0 }.toSet()
    }
    val availableExamCount = typeAvailableCounts.values.sum()
    val initialExamCountChoice = remember(
        examScopeKey,
        availableExamCount,
        QuizRepository.rememberExamSettingsEnabled,
        QuizRepository.preferredExamQuestionCountMode,
        QuizRepository.preferredExamCustomQuestionCount
    ) {
        if (QuizRepository.rememberExamSettingsEnabled) {
            resolveExamQuestionCount(
                mode = QuizRepository.preferredExamQuestionCountMode,
                customCount = QuizRepository.preferredExamCustomQuestionCount,
                availableCount = availableExamCount
            )
        } else {
            resolveExamQuestionCount(
                mode = if (availableExamCount >= 100) "100" else "custom",
                customCount = availableExamCount.coerceAtMost(100).coerceAtLeast(1),
                availableCount = availableExamCount
            )
        }
    }
    var selectedQuestionCount by remember(examScopeKey, initialExamCountChoice.count) {
        mutableIntStateOf(initialExamCountChoice.count)
    }
    var selectedQuestionCountMode by remember(examScopeKey, initialExamCountChoice.mode) {
        mutableStateOf(initialExamCountChoice.mode)
    }
    var selectedDurationMinutes by remember(
        examScopeKey,
        QuizRepository.rememberExamSettingsEnabled,
        QuizRepository.preferredExamDurationMinutes
    ) {
        mutableIntStateOf(if (QuizRepository.rememberExamSettingsEnabled) QuizRepository.preferredExamDurationMinutes else 30)
    }
    var groupMode by remember(examScopeKey, QuizRepository.rememberExamSettingsEnabled, QuizRepository.preferredExamGroupMode) {
        mutableStateOf(
            if (QuizRepository.rememberExamSettingsEnabled && QuizRepository.preferredExamGroupMode == "custom") {
                ExamGroupMode.CUSTOM
            } else {
                ExamGroupMode.RANDOM
            }
        )
    }
    var typeCountTexts by remember(examScopeKey, QuizRepository.rememberExamSettingsEnabled, typeAvailableCounts) {
        mutableStateOf(
            if (QuizRepository.rememberExamSettingsEnabled) {
                QuizRepository.preferredExamTypeCountTexts(typeAvailableCounts)
            } else {
                defaultTypeCountTextMap()
            }
        )
    }
    var typeScoreTexts by remember(examScopeKey, QuizRepository.rememberExamSettingsEnabled) {
        mutableStateOf(
            if (QuizRepository.rememberExamSettingsEnabled) {
                QuizRepository.preferredExamTypeScoreTexts()
            } else {
                defaultTypeScoreTextMap()
            }
        )
    }
    var showGroupSettings by remember { mutableStateOf(false) }
    var startError by remember { mutableStateOf("") }

    val examQuestion = QuizRepository.currentExamQuestion()
    val examSummary = QuizRepository.examSummary()

    if (QuizRepository.examQuestions.isNotEmpty() && !QuizRepository.examFinished && !QuizRepository.examSubmissionFailed) {
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, QuizRepository.examOptionShuffleSeed) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) QuizRepository.tickExam()
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(QuizRepository.examOptionShuffleSeed) {
            while (!QuizRepository.examFinished && !QuizRepository.examSubmissionFailed) {
                QuizRepository.tickExam()
                delay(1000)
            }
        }
    }

    val isActiveExamRunning = examQuestion != null && !QuizRepository.examFinished && !QuizRepository.examSubmissionFailed
    var examStatusExpanded by rememberSaveable(QuizRepository.examQuestions.size) { mutableStateOf(true) }
    val screenScrollState = rememberScrollState()
    ResetStudyQuestionScrollOnChange(
        scrollState = screenScrollState,
        position = StudyQuestionScrollPosition(
            sessionSeed = QuizRepository.examOptionShuffleSeed,
            questionKey = examQuestion?.id,
            index = QuizRepository.examIndex
        ),
        active = isActiveExamRunning,
        motionEnabled = QuizRepository.cardAnimationEnabled
    )

    Column(
        modifier = Modifier
            .verticalScroll(screenScrollState)
            .padding(
                horizontal = ShitiDimens.PageHorizontalPadding,
                vertical = ShitiDimens.PageVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Sm)) {
            Text(
                text = "模拟考试",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelLarge
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "考试模式",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isActiveExamRunning && examStatusExpanded) {
                    ExamCollapseTextPill(
                        text = "收起",
                        modifier = Modifier.defaultMinSize(minWidth = 56.dp, minHeight = 36.dp),
                        onClick = { examStatusExpanded = false }
                    )
                }
                ActionPillButton(
                    icon = Icons.Rounded.School,
                    text = "切换练习",
                    primary = false,
                    textMaxLines = 1,
                    onClick = onGoPractice
                )
            }
        }

        if (QuizRepository.examQuestions.isEmpty() && availableExamCount == 0) {
            EmptyStateIllustration(
                title = "还没有可用于考试的题目",
                message = "当前考试支持单选、多选、判断、完形填空和填空题。",
                action = { Spacer(Modifier.height(14.dp)) }
            )
            GlassCard {
                ActionPillButton(
                    icon = Icons.Rounded.Home,
                    text = "返回首页",
                    primary = true,
                    onClick = onBackHome
                )
            }
            return
        }

        if (QuizRepository.examQuestions.isEmpty() && !QuizRepository.examFinished) {
            if (startError.isNotBlank()) NoticeCard(startError, warning = true)
            ExamSetupPanel(
                bankName = examScopeLabel,
                totalQuestions = examEligibleQuestions.size,
                availableExamCount = availableExamCount,
                typeAvailableCounts = typeAvailableCounts,
                selectedQuestionCount = selectedQuestionCount.coerceAtMost(availableExamCount),
                selectedQuestionCountMode = selectedQuestionCountMode,
                onSelectQuestionCount = { count, mode ->
                    selectedQuestionCount = count
                    selectedQuestionCountMode = mode
                    QuizRepository.rememberExamSettings(
                        context = context,
                        questionCountMode = mode,
                        customQuestionCount = if (mode == "custom") count else selectedQuestionCount
                    )
                },
                selectedDurationMinutes = selectedDurationMinutes,
                onSelectDuration = { minutes ->
                    selectedDurationMinutes = minutes
                    QuizRepository.rememberExamSettings(context = context, durationMinutes = minutes)
                },
                groupMode = groupMode,
                onSelectGroupMode = { mode ->
                    groupMode = mode
                    QuizRepository.rememberExamSettings(context = context, groupMode = mode.preferenceKey())
                },
                typeCountTexts = typeCountTexts,
                typeScoreTexts = typeScoreTexts,
                showGroupSettings = showGroupSettings,
                onOpenGroupSettings = { showGroupSettings = true },
                onCloseGroupSettings = { showGroupSettings = false },
                onUpdateTypeCount = { type, value ->
                    val max = typeAvailableCounts[type] ?: 0
                    val clean = value.filter { it.isDigit() }.take(4)
                    val bounded = clean.toIntOrNull()?.coerceIn(0, max)?.toString() ?: clean
                    val updated = typeCountTexts + (type to bounded)
                    typeCountTexts = updated
                    QuizRepository.rememberExamSettings(context = context, typeCountTexts = updated)
                },
                onUpdateTypeScore = { type, value ->
                    val updated = typeScoreTexts + (type to value.filter { it.isDigit() || it == '.' }.take(4))
                    typeScoreTexts = updated
                    QuizRepository.rememberExamSettings(context = context, typeScoreTexts = updated)
                },
                onStartExam = {
                    QuizRepository.rememberExamSettings(
                        context = context,
                        questionCountMode = selectedQuestionCountMode,
                        customQuestionCount = selectedQuestionCount,
                        durationMinutes = selectedDurationMinutes,
                        groupMode = groupMode.preferenceKey(),
                        typeCountTexts = typeCountTexts,
                        typeScoreTexts = typeScoreTexts
                    )
                    if (groupMode == ExamGroupMode.RANDOM) {
                        val finalCount = selectedQuestionCount.coerceIn(1, availableExamCount)
                        val started = QuizRepository.startExam(
                            questionCount = finalCount,
                            durationMinutes = selectedDurationMinutes,
                            allowedTypes = availableExamTypes,
                            typeScores = emptyMap(),
                            randomize = true
                        )
                        startError = when {
                            started -> ""
                            QuizRepository.examStartPersistenceFailed -> "考试进度未能保存，本场尚未开始。请检查本地存储后重试开始考试。"
                            else -> "没有可用于考试的题目，请调整题库范围或题型。"
                        }
                    } else {
                        val typeCounts = examTypeOrder.associateWith { type ->
                            val max = typeAvailableCounts[type] ?: 0
                            typeCountTexts[type].orEmpty().toIntOrNull()?.coerceIn(0, max) ?: 0
                        }.filterValues { it > 0 }
                        val scoreMap = examTypeOrder.associateWith { type ->
                            typeScoreTexts[type].orEmpty().toDoubleOrNull()?.coerceAtLeast(0.0) ?: defaultTypeScore(type)
                        }
                        val started = QuizRepository.startExamByTypeCounts(
                            typeCounts = typeCounts,
                            durationMinutes = selectedDurationMinutes,
                            typeScores = scoreMap
                        )
                        startError = when {
                            started -> ""
                            QuizRepository.examStartPersistenceFailed -> "考试进度未能保存，本场尚未开始。请检查本地存储后重试开始考试。"
                            else -> "所选题型的题数为 0 或没有可考试题目，请调整各题型题数。"
                        }
                    }
                }
            )
            return
        }

        if (QuizRepository.examSubmissionFailed) {
            GlassCard {
                Text("答卷还未保存", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (QuizRepository.examRemainingSeconds == 0) "考试时间已到，作答已保留。请重试保存成绩。"
                    else "作答已保留。请重试保存成绩。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                ActionPillButton(
                    icon = Icons.Rounded.Refresh,
                    text = "重试保存",
                    primary = true,
                    onClick = { QuizRepository.submitExam() }
                )
            }
            return
        }

        if (!QuizRepository.examFinished && examQuestion != null) {
            ActiveExamPanel(
                examStatusExpanded = examStatusExpanded,
                onExamStatusExpandedChange = { examStatusExpanded = it }
            )
            return
        }

        FinishedExamPanel(
            examSummary = examSummary,
            recordId = QuizRepository.completedExamRecordId,
            onRestart = { QuizRepository.resetExam() },
            onOpenRecord = onOpenRecord,
            onBackHome = {
                if (QuizRepository.resetExam()) onBackHome()
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExamSetupPanel(
    bankName: String,
    totalQuestions: Int,
    availableExamCount: Int,
    typeAvailableCounts: Map<QuestionType, Int>,
    selectedQuestionCount: Int,
    selectedQuestionCountMode: String,
    onSelectQuestionCount: (Int, String) -> Unit,
    selectedDurationMinutes: Int,
    onSelectDuration: (Int) -> Unit,
    groupMode: ExamGroupMode,
    onSelectGroupMode: (ExamGroupMode) -> Unit,
    typeCountTexts: Map<QuestionType, String>,
    typeScoreTexts: Map<QuestionType, String>,
    showGroupSettings: Boolean,
    onOpenGroupSettings: () -> Unit,
    onCloseGroupSettings: () -> Unit,
    onUpdateTypeCount: (QuestionType, String) -> Unit,
    onUpdateTypeScore: (QuestionType, String) -> Unit,
    onStartExam: () -> Unit
) {
    var customDurationText by remember(selectedDurationMinutes) {
        mutableStateOf(selectedDurationMinutes.toString())
    }
    var showCustomCountDialog by remember { mutableStateOf(false) }
    var customQuestionCountText by remember(availableExamCount) {
        mutableStateOf(selectedQuestionCount.coerceIn(1, availableExamCount.coerceAtLeast(1)).toString())
    }
    val bankNameSize = when {
        bankName.length > 24 -> 14.sp
        bankName.length > 16 -> 16.sp
        else -> 18.sp
    }
    val customCounts = examTypeOrder.associateWith { type ->
        val max = typeAvailableCounts[type] ?: 0
        typeCountTexts[type].orEmpty().toIntOrNull()?.coerceIn(0, max) ?: 0
    }
    val customQuestionCount = customCounts.values.sum()
    val customTotalScore = customCounts.entries.sumOf { (type, count) ->
        count * (typeScoreTexts[type].orEmpty().toDoubleOrNull() ?: defaultTypeScore(type))
    }
    val groupSummary = if (groupMode == ExamGroupMode.RANDOM) {
        "自动从可考试题目中随机抽题，并把本场总分折算为 100 分。"
    } else {
        if (customQuestionCount == 0) "点击设置每种题型的题量和分值。" else "预计 $customQuestionCount 题 · ${customTotalScore.trimScoreText()} 分"
    }

    GlassCard {
        BoxWithConstraints {
            val compactHeader = maxWidth < 440.dp
            if (compactHeader) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "考试设置",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = bankName,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = bankNameSize),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "共 $totalQuestions 题 · 可考试 $availableExamCount 题",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ActionPillButton(
                        icon = Icons.Rounded.PlayArrow,
                        text = "开始考试",
                        primary = true,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        fillWidthContent = true,
                        onClick = onStartExam
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "考试设置",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = bankName,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = bankNameSize),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "共 $totalQuestions 题 · 可考试 $availableExamCount 题",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ActionPillButton(
                        icon = Icons.Rounded.PlayArrow,
                        text = "开始考试",
                        primary = true,
                        modifier = Modifier.heightIn(min = 46.dp),
                        onClick = onStartExam
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("题量", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val safeAvailable = availableExamCount.coerceAtLeast(1)
            ActionPillButton(
                icon = Icons.Rounded.Tune,
                text = "自定义",
                primary = selectedQuestionCountMode == "custom",
                onClick = {
                    customQuestionCountText = selectedQuestionCount.coerceIn(1, safeAvailable).toString()
                    showCustomCountDialog = true
                }
            )
            buildList {
                if (safeAvailable >= 50) add(Triple(50, "50 题", "50"))
                if (safeAvailable >= 100) add(Triple(100, "100 题", "100"))
                add(Triple(safeAvailable, "全部 $safeAvailable 题", "all"))
            }
                .distinctBy { it.first }
                .forEach { (count, label, mode) ->
                    ActionPillButton(
                        icon = Icons.Rounded.Tag,
                        text = label,
                        primary = selectedQuestionCountMode == mode,
                        onClick = { onSelectQuestionCount(count, mode) }
                    )
                }
        }

        Spacer(Modifier.height(14.dp))
        Text("时长", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(30, 60, 120).forEach { minutes ->
                ActionPillButton(
                    icon = Icons.Rounded.Timer,
                    text = "$minutes 分钟",
                    primary = selectedDurationMinutes == minutes,
                    onClick = {
                        customDurationText = minutes.toString()
                        onSelectDuration(minutes)
                    }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = customDurationText,
            onValueChange = { value ->
                val cleanValue = value.filter { it.isDigit() }.take(3)
                customDurationText = cleanValue
                cleanValue.toIntOrNull()?.coerceIn(1, 999)?.let(onSelectDuration)
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("自定义时间（分钟）") },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            )
        )

        Spacer(Modifier.height(14.dp))
        Text("组题方式", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionPillButton(
                icon = Icons.Rounded.Shuffle,
                text = "随机组题",
                primary = groupMode == ExamGroupMode.RANDOM,
                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                fillWidthContent = true,
                onClick = { onSelectGroupMode(ExamGroupMode.RANDOM) }
            )
            ActionPillButton(
                icon = Icons.Rounded.Tune,
                text = "自定义组题",
                primary = groupMode == ExamGroupMode.CUSTOM,
                modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                fillWidthContent = true,
                onClick = { onSelectGroupMode(ExamGroupMode.CUSTOM) }
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (groupMode == ExamGroupMode.RANDOM) "自动组题" else "自定义组题",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = groupSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (groupMode == ExamGroupMode.CUSTOM) {
                ActionPillButton(
                    icon = Icons.Rounded.Settings,
                    text = "设置",
                    primary = false,
                    modifier = Modifier.heightIn(min = 44.dp),
                    onClick = onOpenGroupSettings
                )
            }
        }
    }

    if (showCustomCountDialog) {
        CustomQuestionCountDialog(
            title = "自定义考试题量",
            value = customQuestionCountText,
            maxCount = availableExamCount.coerceAtLeast(1),
            onValueChange = { customQuestionCountText = it },
            onDismiss = { showCustomCountDialog = false },
            onConfirm = { count ->
                onSelectQuestionCount(count, "custom")
                showCustomCountDialog = false
            }
        )
    }

    if (showGroupSettings) {
        AlertDialog(
            onDismissRequest = onCloseGroupSettings,
            title = { Text("自定义组题") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "按题型设置抽取数量和每题分值。数量为 0 表示不考该题型。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        examTypeOrder.forEach { type ->
                            val available = typeAvailableCounts[type] ?: 0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(typeLabel(type), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                    Text("可用 $available 题", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                OutlinedTextField(
                                    value = typeCountTexts[type].orEmpty(),
                                    onValueChange = { onUpdateTypeCount(type, it) },
                                    modifier = Modifier.width(76.dp),
                                    singleLine = true,
                                    label = { Text("题") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next)
                                )
                                OutlinedTextField(
                                    value = typeScoreTexts[type].orEmpty().ifBlank { defaultTypeScore(type).trimScoreText() },
                                    onValueChange = { onUpdateTypeScore(type, it) },
                                    modifier = Modifier.width(76.dp),
                                    singleLine = true,
                                    label = { Text("分") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onCloseGroupSettings) { Text("完成") } },
            dismissButton = {
                TextButton(onClick = {
                    examTypeOrder.forEach { type ->
                        val available = typeAvailableCounts[type] ?: 0
                        onUpdateTypeCount(type, available.toString())
                    }
                }) { Text("填满") }
            }
        )
    }
}

@Composable
private fun ExamCollapseTextPill(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .shitiNoRippleClickable(onClick = onClick),
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = ShitiColors.CardWhite62,
        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 0.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = ShitiColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExamCollapsedStatusPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    urgent: Boolean = false,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(ShitiRadius.Pill)
    val shadowModifier = if (!ShitiColors.isDarkMode) {
        Modifier.shadow(
            elevation = 1.5.dp,
            shape = shape,
            clip = false,
            ambientColor = ShitiColors.CardShadow.copy(alpha = 0.08f),
            spotColor = ShitiColors.CardShadow.copy(alpha = 0.12f)
        )
    } else {
        Modifier
    }
    val bgColor = if (urgent) ShitiColors.StateDangerSoft else ShitiColors.CardSoft
    val borderColor = if (urgent) ShitiColors.StateDanger.copy(alpha = 0.45f) else ShitiColors.LineSoft
    val accentColor = if (urgent) ShitiColors.StateDanger else MaterialTheme.colorScheme.primary
    val textColor = if (urgent) ShitiColors.StateDanger else MaterialTheme.colorScheme.onSurface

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
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 0.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = text,
                modifier = Modifier.size(18.dp),
                tint = accentColor
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveExamPanel(
    examStatusExpanded: Boolean,
    onExamStatusExpandedChange: (Boolean) -> Unit
) {
    val examAutoNextScope = rememberCoroutineScope()
    val examQuestion = QuizRepository.currentExamQuestion() ?: return
    val questionType = examQuestion.type
    var showAnswerCard by remember { mutableStateOf(false) }
    var showSubmitConfirm by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    var exitSaveError by remember { mutableStateOf<String?>(null) }
    val answeredCount = QuizRepository.examAnsweredCount()
    val unansweredCount = QuizRepository.examQuestions.size - answeredCount
    val displayOptions = remember(
        examQuestion.id,
        examQuestion.options,
        QuizRepository.examOptionShuffleSessionEnabled,
        QuizRepository.examOptionShuffleSeed
    ) {
        examDisplayOptions(
            question = examQuestion,
            shuffleEnabled = QuizRepository.examOptionShuffleSessionEnabled,
            sessionSeed = QuizRepository.examOptionShuffleSeed
        )
    }

    val isTimeUrgent = QuizRepository.examRemainingSeconds in 1..300
    val examProgress = answeredCount.toFloat() / QuizRepository.examQuestions.size.coerceAtLeast(1).toFloat()

    Column(verticalArrangement = Arrangement.spacedBy(if (examStatusExpanded) 8.dp else 6.dp)) {
    if (examStatusExpanded) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = 14.dp,
                    containerColor = if (isTimeUrgent) ShitiColors.StateDangerSoft else ShitiColors.CardSoft,
                    borderColor = if (isTimeUrgent) ShitiColors.StateDanger.copy(alpha = 0.45f) else ShitiColors.LineSoft
                ) {
                    Text(
                        formatExamSeconds(QuizRepository.examRemainingSeconds),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isTimeUrgent) ShitiColors.StateDanger else MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (isTimeUrgent) "剩余时间 · 即将结束" else "剩余时间",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isTimeUrgent) ShitiColors.StateDanger else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                GlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = 14.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Text("已答题", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                        Text(answeredCount.toString(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.height(8.dp))
                    ActionPillButton(
                        icon = Icons.Rounded.GridView,
                        text = "答题卡",
                        primary = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 40.dp),
                        fillWidthContent = true,
                        onClick = { showAnswerCard = true }
                    )
                }
            }
            ShitiProgressBar(progress = examProgress, height = 4.dp)
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExamCollapsedStatusPill(
                    icon = Icons.Rounded.Timer,
                    text = formatExamSeconds(QuizRepository.examRemainingSeconds),
                    urgent = isTimeUrgent,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp),
                    onClick = { onExamStatusExpandedChange(true) }
                )
                ExamCollapsedStatusPill(
                    icon = Icons.Rounded.GridView,
                    text = "答题卡 $answeredCount/${QuizRepository.examQuestions.size}",
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp),
                    onClick = { showAnswerCard = true }
                )
            }
            ShitiProgressBar(progress = examProgress, height = 4.dp)
        }
    }

    val showInkOnDevice = LocalConfiguration.current.smallestScreenWidthDp >= 600 ||
        QuizRepository.phoneInkAnnotationsEnabled
    val inkBankId = QuizRepository.currentExamSourceBank()?.id
    val canWriteInk = showInkOnDevice && inkBankId != null
    val questionInk = rememberQuestionInkController(examQuestion, sessionKey = "exam:$inkBankId:${QuizRepository.examIndex}:${examQuestion.id}", sourceBankId = inkBankId) { strokes ->
        inkBankId?.let { QuizRepository.saveQuestionInkAnnotations(it, examQuestion, strokes) } == true
    }
    LaunchedEffect(canWriteInk, questionInk) {
        if (!canWriteInk) questionInk.changeEnabled(false)
    }
    val questionCardModifier = if (QuizRepository.swipeNavigationEnabled && !questionInk.enabled) {
        Modifier.questionSwipeNavigation(
            onSwipeLeft = { QuizRepository.nextExamQuestion() },
            onSwipeRight = { QuizRepository.previousExamQuestion() }
        )
    } else {
        Modifier
    }

    QuestionInkToolbar(questionInk, showForDevice = canWriteInk)
    GlassCard(modifier = questionCardModifier.questionInkLayer(questionInk, "")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusChip(
                "${QuizRepository.examIndex + 1} / ${QuizRepository.examQuestions.size}",
                selected = true
            )
            StatusChip(typeLabel(questionType))
            Spacer(Modifier.weight(1f))
            Text(
                text = "已答 $answeredCount 题",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(12.dp))
        MathText(
            text = examQuestion.question,
            modifier = Modifier.questionInkLayer(questionInk, "stem", writing = questionInk.partitionedMode),
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = QuizRepository.questionFontSizeSp().sp,
                lineHeight = QuizRepository.questionLineHeightSp().sp
            ),
            fontWeight = FontWeight.SemiBold
        )
        if (examQuestion.images.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "images", writing = questionInk.partitionedMode)) {
            QuestionImagesBlock(examQuestion.images, maxPreviewHeight = 360.dp, showMeta = true)
            }
        }
        Spacer(Modifier.height(14.dp))

        when (examQuestion.type) {
            QuestionType.CLOZE -> {
                Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "cloze", writing = questionInk.partitionedMode)) {
                ClozeAnswerInputs(
                    question = examQuestion,
                    values = QuizRepository.examAnswerAt(QuizRepository.examIndex),
                    enabled = !QuizRepository.examFinished,
                    showCorrect = QuizRepository.examFinished,
                    onAnswer = QuizRepository::updateExamClozeAnswer
                )
                }
            }
            QuestionType.WORD_BANK -> {
                Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "cloze", writing = questionInk.partitionedMode)) {
                WordBankAnswerInputs(
                    question = examQuestion,
                    values = QuizRepository.examAnswerAt(QuizRepository.examIndex),
                    enabled = !QuizRepository.examFinished,
                    showCorrect = QuizRepository.examFinished,
                    onAnswer = QuizRepository::updateExamWordBankAnswer
                )
                }
            }
            QuestionType.MATCHING -> {
                Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "cloze", writing = questionInk.partitionedMode)) {
                MatchingAnswerInputs(
                    question = examQuestion,
                    values = QuizRepository.examAnswerAt(QuizRepository.examIndex),
                    enabled = !QuizRepository.examFinished,
                    showCorrect = QuizRepository.examFinished,
                    onAnswer = QuizRepository::updateExamMatchingAnswer
                )
                }
            }
            QuestionType.ORDERING -> {
                Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "cloze", writing = questionInk.partitionedMode)) {
                OrderingAnswerInputs(
                    question = examQuestion,
                    values = QuizRepository.examAnswerAt(QuizRepository.examIndex),
                    enabled = !QuizRepository.examFinished,
                    showCorrect = QuizRepository.examFinished,
                    onToggle = QuizRepository::toggleExamOrderingAnswer
                )
                }
            }
            QuestionType.READING -> {
                Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "cloze", writing = questionInk.partitionedMode)) {
                ReadingAnswerInputs(
                    question = examQuestion,
                    values = QuizRepository.examAnswerAt(QuizRepository.examIndex),
                    enabled = !QuizRepository.examFinished,
                    showCorrect = QuizRepository.examFinished,
                    onSubAnswer = QuizRepository::updateExamReadingSubAnswer
                )
                }
            }
            QuestionType.SINGLE,
            QuestionType.MULTIPLE,
            QuestionType.INDEFINITE,
            QuestionType.JUDGE -> {
                val currentAnswer = QuizRepository.examAnswerAt(QuizRepository.examIndex)
                displayOptions.forEach { option ->
                    Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "option:${option.originalKey}", writing = questionInk.partitionedMode)) {
                    QuizOptionCard(
                        label = option.displayKey,
                        text = option.text,
                        selected = currentAnswer.any { answer ->
                            answer.trim().equals(option.originalKey, ignoreCase = true)
                        },
                        onClick = {
                            val answerQuestionId = examQuestion.id
                            val answerQuestionIndex = QuizRepository.examIndex
                            QuizRepository.toggleExamAnswer(
                                key = option.originalKey,
                                multiple = examQuestion.type in QuestionTypeSupport.multiChoiceTypes
                            )
                            val shouldAutoNext = QuizRepository.examAutoNextEnabled &&
                                (examQuestion.type == QuestionType.SINGLE || examQuestion.type == QuestionType.JUDGE) &&
                                answerQuestionIndex < QuizRepository.examQuestions.lastIndex
                            if (shouldAutoNext) {
                                examAutoNextScope.launch {
                                    delay(180)
                                    val stillOnAnsweredQuestion = QuizRepository.examIndex == answerQuestionIndex &&
                                        QuizRepository.currentExamQuestion()?.id == answerQuestionId
                                    if (stillOnAnsweredQuestion && !QuizRepository.examFinished) {
                                        QuizRepository.nextExamQuestion()
                                    }
                                }
                            }
                        }
                    )
                    }
                    Spacer(Modifier.height(if (QuizRepository.compactOptionsEnabled) 8.dp else 10.dp))
                }
            }

            QuestionType.BLANK -> {
                val currentAnswer = QuizRepository.examAnswerAt(QuizRepository.examIndex)
                if (MultiBlankSupport.hasStructuredAnswers(examQuestion)) {
                    MultiBlankAnswerInputs(
                        blankCount = examQuestion.blankAnswers.size,
                        values = currentAnswer,
                        enabled = true,
                        onValueChange = QuizRepository::updateExamBlankAnswer
                    )
                } else {
                    OutlinedTextField(
                        value = currentAnswer.firstOrNull().orEmpty(),
                        onValueChange = QuizRepository::updateExamTextAnswer,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("你的答案") },
                        placeholder = { Text("请输入填空内容") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Done
                        )
                    )
                }
            }

            QuestionType.SHORT -> {
                NoticeCard("这道题属于简答题。当前考试模式暂不自动判分。")
            }
        }

        if (showInkOnDevice && (questionInk.enabled || questionInk.strokes.any { it.anchor == "scratch" })) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text("手写草稿区", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = questionInk::cycleScratchHeight) { Text("高度 ${questionInk.scratchHeightDp}dp · 调整") }
            }
            val scratchShape = RoundedCornerShape(ShitiRadius.Md)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(questionInk.scratchHeightDp.dp)
                    .clip(scratchShape)
                    .background(ShitiColors.CardInnerSurface.copy(alpha = 0.55f), scratchShape)
                    .border(ShitiDimens.Hairline, MaterialTheme.colorScheme.outlineVariant, scratchShape)
                    .questionInkLayer(questionInk, "scratch")
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ActionPillButton(
                Icons.AutoMirrored.Rounded.ArrowBack,
                "上一题",
                primary = false,
                modifier = Modifier
                    .weight(1f)
                        .heightIn(min = 50.dp),
                fillWidthContent = true,
                onClick = { QuizRepository.previousExamQuestion() }
            )
            ActionPillButton(
                Icons.AutoMirrored.Rounded.ArrowForward,
                "下一题",
                primary = false,
                modifier = Modifier
                    .weight(1f)
                        .heightIn(min = 50.dp),
                fillWidthContent = true,
                onClick = { QuizRepository.nextExamQuestion() }
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ActionPillButton(
                Icons.AutoMirrored.Rounded.ExitToApp,
                "结束本场",
                primary = false,
                modifier = Modifier
                    .weight(1f)
                        .heightIn(min = 50.dp),
                fillWidthContent = true,
                onClick = { showExitConfirm = true }
            )
            ActionPillButton(
                Icons.Rounded.CheckCircle,
                "立即交卷",
                primary = true,
                modifier = Modifier
                    .weight(1f)
                        .heightIn(min = 50.dp),
                fillWidthContent = true,
                onClick = {
                    if (unansweredCount > 0) {
                        showSubmitConfirm = true
                    } else {
                        QuizRepository.submitExam()
                    }
                }
            )
        }
    }
    }

    if (showExitConfirm) {
        ConfirmExitExamDialog(
            saveError = exitSaveError,
            onDismiss = { showExitConfirm = false; exitSaveError = null },
            onConfirmExit = {
                if (QuizRepository.resetExam()) showExitConfirm = false
                else exitSaveError = "笔迹尚未保存，本场考试已保留。请重试，或继续考试后检查笔迹。"
            }
        )
    }

    if (showAnswerCard) {
        ExamAnswerCardDialog(
            onDismiss = { showAnswerCard = false },
            onJumpToQuestion = { index ->
                QuizRepository.jumpToExamQuestion(index)
                showAnswerCard = false
            },
            onSubmit = {
                showAnswerCard = false
                if (unansweredCount > 0) {
                    showSubmitConfirm = true
                } else {
                    QuizRepository.submitExam()
                }
            }
        )
    }

    if (showSubmitConfirm) {
        ConfirmSubmitExamDialog(
            unansweredCount = unansweredCount,
            onDismiss = { showSubmitConfirm = false },
            onGoAnswerCard = {
                showSubmitConfirm = false
                showAnswerCard = true
            },
            onConfirmSubmit = {
                showSubmitConfirm = false
                QuizRepository.submitExam()
            }
        )
    }
}


private data class ExamDisplayOption(
    val displayKey: String,
    val originalKey: String,
    val text: String
)

private fun examDisplayOptions(
    question: Question,
    shuffleEnabled: Boolean,
    sessionSeed: Long
): List<ExamDisplayOption> {
    val canShuffle = shuffleEnabled &&
        (question.type == QuestionType.SINGLE || question.type == QuestionType.MULTIPLE || question.type == QuestionType.INDEFINITE) &&
        question.options.size > 1
    val orderedOptions = if (canShuffle) {
        val seedSource = "${question.id}|${question.number}|${question.question}"
        val seed = sessionSeed xor seedSource.hashCode().toLong()
        question.options.toMutableList().also { options ->
            java.util.Collections.shuffle(options, java.util.Random(seed))
        }
    } else {
        question.options
    }
    return orderedOptions.mapIndexed { index, option ->
        ExamDisplayOption(
            displayKey = if (canShuffle) examDisplayKey(index) else option.key,
            originalKey = option.key,
            text = option.text
        )
    }
}

private fun examDisplayKey(index: Int): String {
    return if (index in 0..25) ('A'.code + index).toChar().toString() else (index + 1).toString()
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExamAnswerNumberChip(
    text: String,
    current: Boolean,
    answered: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(ShitiRadius.Pill)
    Surface(
        modifier = modifier.shitiNoRippleClickable(onClick = onClick),
        shape = shape,
        color = when {
            current -> MaterialTheme.colorScheme.primary
            answered -> ShitiColors.BrandPrimarySoft
            else -> ShitiColors.CardWhite86
        },
        border = BorderStroke(
            ShitiDimens.Hairline,
            when {
                current -> MaterialTheme.colorScheme.primary
                answered -> ShitiColors.LineSelected
                else -> ShitiColors.LineStrong
            }
        )
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (current) ShitiColors.TextOnBrand else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExamAnswerCardDialog(
    onDismiss: () -> Unit,
    onJumpToQuestion: (Int) -> Unit,
    onSubmit: () -> Unit
) {
    val total = QuizRepository.examQuestions.size
    val answered = QuizRepository.examAnsweredCount()
    val unanswered = total - answered

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("答题卡") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricGlassCard("已答", answered.toString(), "", Modifier.weight(1f))
                    MetricGlassCard("未答", unanswered.toString(), "", Modifier.weight(1f))
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExamLegendChip("当前", ShitiColors.LineSelected, MaterialTheme.colorScheme.primary)
                    ExamLegendChip("已答", ShitiColors.BrandPrimarySoft, MaterialTheme.colorScheme.primary)
                    ExamLegendChip("未答", ShitiColors.CardMuted, ShitiColors.TextSecondary)
                }
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuizRepository.examQuestions.chunked(5).forEachIndexed { rowIndex, rowQuestions ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            rowQuestions.forEachIndexed { columnIndex, question ->
                                val index = rowIndex * 5 + columnIndex
                                val answeredQuestion = QuizRepository.isExamQuestionAnswered(index)
                                val currentQuestion = index == QuizRepository.examIndex
                                ExamAnswerNumberChip(
                                    text = (index + 1).toString(),
                                    current = currentQuestion,
                                    answered = answeredQuestion,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp),
                                    onClick = { onJumpToQuestion(index) }
                                )
                            }
                            repeat(5 - rowQuestions.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSubmit) { Text("交卷") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("继续答题") }
        }
    )
}

@Composable
private fun ConfirmExitExamDialog(
    saveError: String?,
    onDismiss: () -> Unit,
    onConfirmExit: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("确定要退出吗？") },
        text = {
            Text(
                text = saveError ?: "结束本场后，本场考试进度和已选答案将不会保留。",
                style = MaterialTheme.typography.bodyMedium,
                color = if (saveError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirmExit) { Text("确定退出") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("继续考试") }
        }
    )
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ConfirmSubmitExamDialog(
    unansweredCount: Int,
    onDismiss: () -> Unit,
    onGoAnswerCard: () -> Unit,
    onConfirmSubmit: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("还有未答题") },
        text = {
            Text(
                text = "当前还有 $unansweredCount 道题未作答。确认交卷后，未答题会按错误处理。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirmSubmit) { Text("仍然交卷") }
        },
        dismissButton = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(onClick = onGoAnswerCard) { Text("查看答题卡") }
                TextButton(onClick = onDismiss) { Text("继续答题") }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FinishedExamPanel(
    examSummary: ExamSummary,
    recordId: String?,
    onRestart: () -> Unit,
    onOpenRecord: (String) -> Unit,
    onBackHome: () -> Unit
) {
    val accuracy = examAccuracy(examSummary)
    val ringColor = when {
        accuracy >= 80 -> Color(0xFF7CE8B5)
        accuracy >= 60 -> Color.White
        else -> Color(0xFFFFD17D)
    }
    val headlineResult = if (examSummary.totalScore > 0.0) {
        "${examSummary.earnedScore.trimScoreText()} / ${examSummary.totalScore.trimScoreText()} 分"
    } else {
        "正确率 $accuracy%"
    }
    val comment = when {
        accuracy >= 85 -> "成绩优秀，保持节奏稳步提升。"
        accuracy >= 60 -> "表现良好，建议复盘错题查漏补缺。"
        else -> "别灰心，回看错题解析进步很快。"
    }

    Column(verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)) {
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
                    Surface(
                        shape = RoundedCornerShape(ShitiRadius.Pill),
                        color = ShitiColors.HeroOverlayGlass,
                        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.HeroOverlayBorder)
                    ) {
                        Text(
                            text = if (examSummary.autoSubmitted) "到时自动交卷" else "模拟考试完成",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShitiColors.HeroTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = headlineResult,
                        style = MaterialTheme.typography.headlineMedium,
                        color = ShitiColors.HeroTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (examSummary.totalScore > 0.0) "按题型分值计算 · $comment" else comment,
                        style = MaterialTheme.typography.bodySmall,
                        color = ShitiColors.HeroTextSecondary
                    )
                }
                ShitiScoreRing(
                    fraction = accuracy / 100f,
                    centerValue = "$accuracy%",
                    centerLabel = "正确率",
                    size = 94.dp,
                    strokeWidth = 9.dp,
                    ringColor = ringColor
                )
            }
        }
        GlassCard(contentPadding = ShitiSpacing.Lg) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "总题数" to examSummary.total.toString(),
                    "已答" to examSummary.answered.toString(),
                    "答对" to examSummary.correct.toString()
                ).forEach { (label, valText) ->
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(ShitiRadius.Md),
                        color = ShitiColors.CardInnerSurface,
                        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = valText,
                                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = ShitiColors.TextSecondary
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionPillButton(Icons.Rounded.RestartAlt, "再来一场", primary = true, onClick = onRestart)
                ActionPillButton(
                    Icons.AutoMirrored.Rounded.ListAlt,
                    "查看详情",
                    primary = false,
                    enabled = recordId != null,
                    onClick = { recordId?.let(onOpenRecord) }
                )
                ActionPillButton(Icons.Rounded.Home, "返回首页", primary = false, onClick = onBackHome)
            }
        }
    }
}

@Composable
private fun ExamLegendChip(text: String, bgColor: Color, dotColor: Color) {
    Surface(
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = bgColor,
        border = BorderStroke(1.dp, ShitiColors.LineSoft)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(8.dp).background(dotColor, androidx.compose.foundation.shape.CircleShape))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun Modifier.questionSwipeNavigation(
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit
): Modifier {
    val thresholdPx = with(LocalDensity.current) { 80.dp.toPx() }
    val maxOffsetPx = with(LocalDensity.current) { 28.dp.toPx() }
    val swipeOffset = remember { Animatable(0f) }
    val swipeScope = rememberCoroutineScope()

    fun resetSwipeOffset() {
        swipeScope.launch {
            swipeOffset.animateTo(
                0f,
                animationSpec = if (QuizRepository.cardAnimationEnabled) {
                    spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
                } else {
                    tween(durationMillis = 0)
                }
            )
        }
    }

    val offsetFraction = if (maxOffsetPx > 0f) {
        (abs(swipeOffset.value) / maxOffsetPx).coerceIn(0f, 1f)
    } else {
        0f
    }

    return this
        .graphicsLayer {
            translationX = swipeOffset.value
            alpha = 1f - offsetFraction * 0.04f
        }
        .pointerInput(onSwipeLeft, onSwipeRight, thresholdPx, maxOffsetPx) {
            var dragAmount = 0f
            detectHorizontalDragGestures(
                onDragStart = {
                    dragAmount = 0f
                    swipeScope.launch { swipeOffset.stop() }
                },
                onHorizontalDrag = { _, dragDelta ->
                    dragAmount += dragDelta
                    val visualOffset = (dragAmount * 0.34f).coerceIn(-maxOffsetPx, maxOffsetPx)
                    swipeScope.launch { swipeOffset.snapTo(visualOffset) }
                },
                onDragCancel = {
                    dragAmount = 0f
                    resetSwipeOffset()
                },
                onDragEnd = {
                    when {
                        dragAmount <= -thresholdPx -> onSwipeLeft()
                        dragAmount >= thresholdPx -> onSwipeRight()
                    }
                    dragAmount = 0f
                    resetSwipeOffset()
                }
            )
        }
}

@Composable
private fun CustomQuestionCountDialog(
    title: String,
    value: String,
    maxCount: Int,
    onValueChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "请输入 1～$maxCount 之间的题数。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { onValueChange(it.filter { ch -> ch.isDigit() }.take(4)) },
                    singleLine = true,
                    label = { Text("题量") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val count = value.toIntOrNull()?.coerceIn(1, maxCount) ?: 1
                    onConfirm(count)
                }
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

private data class ExamQuestionCountChoice(
    val count: Int,
    val mode: String
)

private fun resolveExamQuestionCount(
    mode: String,
    customCount: Int,
    availableCount: Int
): ExamQuestionCountChoice {
    val safeAvailable = availableCount.coerceAtLeast(1)
    return when (mode) {
        "50" -> if (safeAvailable >= 50) {
            ExamQuestionCountChoice(50, "50")
        } else {
            ExamQuestionCountChoice(customCount.coerceIn(1, safeAvailable), "custom")
        }
        "100" -> if (safeAvailable >= 100) {
            ExamQuestionCountChoice(100, "100")
        } else {
            ExamQuestionCountChoice(customCount.coerceIn(1, safeAvailable), "custom")
        }
        "all" -> ExamQuestionCountChoice(safeAvailable, "all")
        else -> ExamQuestionCountChoice(customCount.coerceIn(1, safeAvailable), "custom")
    }
}

private fun ExamGroupMode.preferenceKey(): String {
    return if (this == ExamGroupMode.CUSTOM) "custom" else "random"
}

private val examTypeOrder = QuestionType.entries.filter { it != QuestionType.SHORT }

private fun defaultTypeCountTextMap(): Map<QuestionType, String> = examTypeOrder.associateWith { "0" }

private fun defaultTypeScoreTextMap(): Map<QuestionType, String> = examTypeOrder.associateWith {
    defaultTypeScore(it).trimScoreText()
}

private fun defaultTypeScore(type: QuestionType): Double = QuestionTypeSupport.defaultExamScore(type)

private fun Double.trimScoreText(): String {
    return if (this % 1.0 == 0.0) this.toInt().toString() else "%.2f".format(this).trimEnd('0').trimEnd('.')
}

private fun formatExamSeconds(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%02d:%02d".format(minutes, seconds)
}

private fun examAccuracy(summary: ExamSummary): Int {
    if (summary.total == 0) return 0
    return summary.correct * 100 / summary.total
}

private fun typeLabel(type: QuestionType): String = QuestionTypeSupport.label(type)
