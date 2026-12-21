package com.shiti.quiz.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import com.shiti.quiz.ui.components.MathText
import com.shiti.quiz.ui.components.shitiPressScale
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiRadius
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FirstPage
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shiti.quiz.ai.AiSingleQuestionConversationMessage
import com.shiti.quiz.ai.AiSingleQuestionAnalysis
import com.shiti.quiz.ai.AndroidAiProfileStore
import com.shiti.quiz.ai.DefaultAiFeatureService
import com.shiti.quiz.ai.ShitiAiClient
import com.shiti.quiz.compose.ai.AiLearningCoachPanel
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.importer.assets.QuestionImageMarker
import com.shiti.quiz.importer.model.ClozeSupport
import com.shiti.quiz.importer.model.MatchingSupport
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.OrderingSupport
import com.shiti.quiz.core.study.AnswerTokenParser
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.WordBankSupport
import com.shiti.quiz.state.QuestionCheckResult
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.screens.practice.PracticeExitConfirmDialog
import com.shiti.quiz.ui.components.ActionPillButton
import com.shiti.quiz.ui.components.AiAnalysisFillPanel
import com.shiti.quiz.ui.components.GlassCard
import com.shiti.quiz.ui.components.QuestionInkToolbar
import com.shiti.quiz.ui.components.rememberQuestionInkController
import com.shiti.quiz.ui.components.questionInkLayer
import com.shiti.quiz.ui.components.MatchingAnswerInputs
import com.shiti.quiz.ui.components.MultiBlankAnswerEditor
import com.shiti.quiz.ui.components.ClozeAnswerInputs
import com.shiti.quiz.ui.components.ClozeAnswerEditor
import com.shiti.quiz.ui.components.CompositeSubQuestionsReviewEditor
import com.shiti.quiz.ui.components.MultiBlankAnswerInputs
import com.shiti.quiz.ui.components.NoticeCard
import com.shiti.quiz.ui.components.OrderingAnswerInputs
import com.shiti.quiz.ui.components.QuizOptionCard
import com.shiti.quiz.ui.components.QuizOptionResultStyle
import com.shiti.quiz.ui.components.QuestionImagesBlock
import com.shiti.quiz.ui.components.ReadingAnswerInputs
import com.shiti.quiz.ui.components.WordBankAnswerInputs
import com.shiti.quiz.ui.components.compositeExpectedAnswerText
import com.shiti.quiz.ui.components.QuizSessionExitIconButton
import com.shiti.quiz.ui.components.ShitiBrandHeroCard
import com.shiti.quiz.ui.components.ShitiHeader
import com.shiti.quiz.ui.components.ShitiProgressBar
import com.shiti.quiz.ui.components.ShitiScoreRing
import com.shiti.quiz.ui.components.StatusChip
import com.shiti.quiz.ui.theme.ShitiSpacing
import com.shiti.quiz.ui.text.LatexDisplayFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONTokener
import kotlin.math.abs

internal enum class PracticeSubmissionIntent { SUBMIT, VIEW_EXPLANATION }

internal fun shouldScheduleInstantPracticeAutoNext(
    intent: PracticeSubmissionIntent,
    correct: Boolean,
    batchPractice: Boolean,
    reciteMode: Boolean,
    autoNextEnabled: Boolean,
    hasNextQuestion: Boolean
): Boolean = intent == PracticeSubmissionIntent.SUBMIT &&
    correct && !batchPractice && !reciteMode && autoNextEnabled && hasNextQuestion

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun PracticeScreen(
    onGoExam: () -> Unit = {},
    onOpenRecords: () -> Unit = {},
    onOpenQuickEdit: () -> Unit = {}
) {
    val context = LocalContext.current
    val aiProfileStore = remember(context) { AndroidAiProfileStore(context) }
    val aiFeatureService = remember { DefaultAiFeatureService() }
    val practiceScopeKey = QuizRepository.currentPracticeScopeKey()
    val practiceScopeLabel = QuizRepository.currentPracticeScopeLabel()
    val practiceScopeSummary = QuizRepository.currentPracticeScopeSummary()
    val autoNextScope = rememberCoroutineScope()
    var pendingAutoNextJob by remember { mutableStateOf<Job?>(null) }
    var practiceInteractionVersion by remember { mutableIntStateOf(0) }
    fun cancelPendingPracticeAutoNext() {
        practiceInteractionVersion++
        pendingAutoNextJob?.cancel()
        pendingAutoNextJob = null
    }
    val singleQuestionAiSessions = remember(QuizRepository.practiceOptionShuffleSeed) {
        mutableStateMapOf<String, SingleQuestionAiSessionState>()
    }
    val missingAnswerAiReferences = remember(QuizRepository.practiceOptionShuffleSeed) {
        mutableStateMapOf<String, MissingAnswerAiReferenceState>()
    }
    val practiceQuestions = QuizRepository.activePracticeQuestions()
    val question = QuizRepository.currentPracticeQuestion()
    val result = QuizRepository.practiceLastResult
    val isReciteMode = QuizRepository.practiceReciteModeEnabled
    val slashedVersion = QuizRepository.slashedQuestions.joinToString("|") { "${it.bankId}:${it.questionKey}" }
    val practiceCandidateQuestions = remember(practiceScopeKey, QuizRepository.banks.toList(), slashedVersion) {
        QuizRepository.activePracticePoolQuestions()
    }
    val availableCounts = remember(practiceCandidateQuestions) {
        QuizRepository.questionTypeCounts(practiceCandidateQuestions)
    }
    val availableTypes = practiceTypeOrder.filter { (availableCounts[it] ?: 0) > 0 }
    val defaultPracticeTypes = remember(availableTypes) {
        availableTypes
            .filter { it in QuizRepository.objectiveQuestionTypes() }
            .toSet()
            .ifEmpty { availableTypes.toSet() }
            .ifEmpty { QuizRepository.objectiveQuestionTypes() }
    }
    val rememberedPracticeTypes = remember(
        practiceScopeKey,
        availableTypes,
        QuizRepository.rememberPracticeSettingsEnabled
    ) {
        if (QuizRepository.rememberPracticeSettingsEnabled) {
            QuizRepository.preferredPracticeTypes().filter { it in availableTypes }.toSet()
        } else {
            emptySet()
        }
    }
    val initialPracticeTypes = rememberedPracticeTypes.ifEmpty { defaultPracticeTypes }
    val initialAvailableCount = remember(practiceScopeKey, practiceCandidateQuestions, initialPracticeTypes) {
        practiceCandidateQuestions.count { it.type in initialPracticeTypes }
    }
    val questionCountInitializationKey = practiceQuestionCountInitializationKey(
        practiceScopeKey,
        initialAvailableCount,
        QuizRepository.rememberPracticeSettingsEnabled,
        QuizRepository.preferredPracticeQuestionCountMode
    )
    val initialQuestionCountMode = remember(
        questionCountInitializationKey
    ) {
        if (QuizRepository.rememberPracticeSettingsEnabled) {
            normalizeVisiblePracticeCountMode(QuizRepository.preferredPracticeQuestionCountMode, initialAvailableCount)
        } else {
            "custom"
        }
    }
    var selectedQuestionCount by remember(questionCountInitializationKey, initialQuestionCountMode) {
        mutableIntStateOf(
            resolvePracticeQuestionCount(
                mode = initialQuestionCountMode,
                customCount = QuizRepository.preferredPracticeCustomQuestionCount,
                availableCount = initialAvailableCount
            )
        )
    }
    var selectedQuestionCountMode by remember(questionCountInitializationKey, initialQuestionCountMode) {
        mutableStateOf(initialQuestionCountMode)
    }
    var selectedTypes by remember(practiceScopeKey, initialPracticeTypes) { mutableStateOf(initialPracticeTypes) }
    var practiceOrderMode by rememberSaveable(practiceScopeKey) {
        mutableStateOf(
            if (QuizRepository.rememberPracticeSettingsEnabled) {
                QuizRepository.preferredPracticeOrderMode
            } else {
                QuizRepository.PRACTICE_ORDER_RANDOM
            }
        )
    }
    var sequentialStartMode by rememberSaveable(practiceScopeKey) {
        mutableStateOf(QuizRepository.SEQUENTIAL_START_LAST)
    }
    var sequentialCustomStartNumber by rememberSaveable(practiceScopeKey) {
        mutableIntStateOf(1)
    }
    var selectedPracticeMode by rememberSaveable(practiceScopeKey, QuizRepository.preferredPracticeMode) {
        mutableStateOf(QuizRepository.preferredPracticeMode)
    }
    var selectedBatchGroupSizeMode by rememberSaveable(practiceScopeKey, QuizRepository.preferredPracticeBatchSizeMode) {
        mutableStateOf(QuizRepository.preferredPracticeBatchSizeMode)
    }
    var selectedBatchGroupSize by remember(practiceScopeKey, selectedBatchGroupSizeMode, selectedQuestionCount) {
        mutableIntStateOf(
            QuizRepository.resolvePracticeBatchGroupSize(
                mode = selectedBatchGroupSizeMode,
                customSize = QuizRepository.preferredPracticeBatchCustomSize
            ).coerceIn(1, selectedQuestionCount.coerceAtLeast(1))
        )
    }

    val effectiveSelectedTypes = selectedTypes.ifEmpty { defaultPracticeTypes }
    val selectedAvailable = remember(availableCounts, effectiveSelectedTypes) {
        availableCounts.entries.sumOf { (type, count) -> if (type in effectiveSelectedTypes) count else 0 }
    }
    val setupReciteMode = QuizRepository.practiceReciteModeEnabled
    val isSequentialSetup = practiceOrderMode == QuizRepository.PRACTICE_ORDER_SEQUENTIAL && QuizRepository.practiceQuestions.isEmpty()
    val sequentialProgressStartNumber = if (isSequentialSetup) {
        QuizRepository.sequentialPracticeProgressIndex(allowedTypes = effectiveSelectedTypes, reciteMode = setupReciteMode) + 1
    } else 1
    val sequentialRangePreview = if (isSequentialSetup) {
        QuizRepository.sequentialPracticeRangePreview(
            questionCount = selectedQuestionCount,
            allowedTypes = effectiveSelectedTypes,
            startMode = sequentialStartMode,
            customStartNumber = sequentialCustomStartNumber,
            bank = null,
            reciteMode = setupReciteMode
        )
    } else null
    val sequentialRangeText = sequentialRangePreview?.let { (start, end) ->
        val range = if (start == end) "本次范围：第 ${start} 题" else "本次范围：第 ${start} - ${end} 题"
        if (setupReciteMode) "背题进度：第 ${sequentialProgressStartNumber} 题 · $range" else range
    }
    val startPracticeWithSettings = {
        val safeTypes = selectedTypes.ifEmpty { QuizRepository.objectiveQuestionTypes() }
        val available = QuizRepository.activePracticePoolQuestions().count { it.type in safeTypes }
        if (available > 0) {
            val count = selectedQuestionCount.coerceIn(1, available)
            QuizRepository.rememberPracticeSettings(
                context = context,
                questionCountMode = selectedQuestionCountMode,
                customQuestionCount = if (selectedQuestionCountMode == "custom") count else null,
                orderMode = practiceOrderMode,
                types = safeTypes,
                practiceMode = selectedPracticeMode,
                batchSizeMode = selectedBatchGroupSizeMode,
                customBatchSize = if (selectedBatchGroupSizeMode == "custom") selectedBatchGroupSize.coerceIn(1, count) else null
            )
            if (practiceOrderMode == QuizRepository.PRACTICE_ORDER_SEQUENTIAL) {
                QuizRepository.startSequentialPracticeSession(
                    questionCount = count,
                    allowedTypes = safeTypes,
                    startMode = sequentialStartMode,
                    customStartNumber = sequentialCustomStartNumber,
                    practiceMode = if (QuizRepository.practiceReciteModeEnabled) QuizRepository.PRACTICE_MODE_INSTANT else selectedPracticeMode,
                    batchGroupSize = selectedBatchGroupSize.coerceIn(1, count)
                )
            } else {
                QuizRepository.startPracticeSession(
                    questionCount = count,
                    allowedTypes = safeTypes,
                    sourceLabel = practiceScopeLabel,
                    randomize = true,
                    practiceMode = if (QuizRepository.practiceReciteModeEnabled) QuizRepository.PRACTICE_MODE_INSTANT else selectedPracticeMode,
                    batchGroupSize = selectedBatchGroupSize.coerceIn(1, count)
                )
            }
        }
    }

    val isPracticeRunning = QuizRepository.practiceQuestions.isNotEmpty()
    var wasPracticeRunning by remember { mutableStateOf(isPracticeRunning) }
    LaunchedEffect(isPracticeRunning) {
        if (wasPracticeRunning && !isPracticeRunning) {
            sequentialStartMode = QuizRepository.SEQUENTIAL_START_LAST
        }
        wasPracticeRunning = isPracticeRunning
    }
    var isPracticeProgressExpanded by rememberSaveable(QuizRepository.practiceOptionShuffleSeed) { mutableStateOf(false) }
    var showPracticeAnswerSheet by rememberSaveable(QuizRepository.practiceOptionShuffleSeed) { mutableStateOf(false) }
    val practiceAnsweredCount = QuizRepository.practiceAnsweredCount()
    val practiceAutoScoredAnsweredCount = QuizRepository.practiceAutoScoredAnsweredCount()
    val practiceCorrectCount = QuizRepository.practiceCorrectCount()
    val screenScrollState = rememberScrollState()
    ResetStudyQuestionScrollOnChange(
        scrollState = screenScrollState,
        position = StudyQuestionScrollPosition(
            sessionSeed = QuizRepository.practiceOptionShuffleSeed,
            questionKey = QuizRepository.currentPracticeSessionKey(),
            index = QuizRepository.practiceIndex
        ),
        active = isPracticeRunning,
        motionEnabled = QuizRepository.cardAnimationEnabled
    )
    var practiceViewportHeightPx by remember { mutableIntStateOf(0) }
    var practiceSetupTopHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val practiceSetupPanelMinHeight = if (
        !isPracticeRunning && practiceViewportHeightPx > 0 && practiceSetupTopHeightPx > 0
    ) {
        with(density) {
            (practiceViewportHeightPx - practiceSetupTopHeightPx).toDp()
                .minus(ShitiDimens.PageVerticalPadding)
                .minus(ShitiSpacing.Xxl)
                .minus(ShitiSpacing.Md)
                .coerceAtLeast(0.dp)
        }
    } else {
        0.dp
    }
    LaunchedEffect(isPracticeRunning, practiceScopeKey) {
        if (!isPracticeRunning) {
            screenScrollState.scrollTo(0)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { practiceViewportHeightPx = it.height }
            .verticalScroll(screenScrollState)
            .imePadding()
            .navigationBarsPadding()
            .padding(
                start = ShitiDimens.PageHorizontalPadding,
                top = ShitiDimens.PageVerticalPadding,
                end = ShitiDimens.PageHorizontalPadding,
                bottom = ShitiSpacing.Xxl
            ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        if (!isPracticeRunning) {
            Row(
                modifier = Modifier.fillMaxWidth().onSizeChanged { practiceSetupTopHeightPx = it.height },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "练习模式",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold
                )
                ActionPillButton(
                    icon = Icons.Rounded.Timer,
                    text = "切换考试",
                    primary = false,
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = onGoExam
                )
            }
        }

        if (practiceCandidateQuestions.isEmpty()) {
            GlassCard {
                NoticeCard("还没有可练习题目。请先在导入页创建题库。")
            }
            return
        }

        if (QuizRepository.practiceQuestions.isEmpty()) {
            PracticeSetupPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = practiceSetupPanelMinHeight),
                bankName = practiceScopeLabel,
                scopeSummary = practiceScopeSummary,
                totalQuestions = practiceCandidateQuestions.size,
                availableCounts = availableCounts,
                selectedTypes = effectiveSelectedTypes,
                selectedQuestionCount = selectedQuestionCount.coerceAtMost(selectedAvailable.coerceAtLeast(1)),
                selectedQuestionCountMode = selectedQuestionCountMode,
                practiceOrderMode = practiceOrderMode,
                sequentialStartMode = sequentialStartMode,
                sequentialProgressStartNumber = sequentialProgressStartNumber,
                sequentialCustomStartNumber = sequentialCustomStartNumber,
                sequentialRangeText = sequentialRangeText,
                selectedPracticeMode = selectedPracticeMode,
                selectedBatchGroupSize = selectedBatchGroupSize.coerceIn(1, selectedQuestionCount.coerceAtLeast(1)),
                selectedBatchGroupSizeMode = selectedBatchGroupSizeMode,
                showInlineAnswerSettings = QuizRepository.practiceInlineAnswerSettingsEnabled,
                onSelectPracticeMode = { mode ->
                    selectedPracticeMode = mode
                    QuizRepository.rememberPracticeSettings(context, practiceMode = mode)
                },
                onSelectPracticeOrderMode = { mode ->
                    practiceOrderMode = mode
                    QuizRepository.rememberPracticeSettings(context, orderMode = mode)
                },
                onSelectSequentialStartMode = { mode ->
                    sequentialStartMode = mode
                },
                onSelectSequentialCustomStart = { startNumber ->
                    sequentialCustomStartNumber = startNumber.coerceAtLeast(1)
                    sequentialStartMode = QuizRepository.SEQUENTIAL_START_CUSTOM
                },
                onToggleType = { type ->
                    val currentTypes = selectedTypes.ifEmpty { defaultPracticeTypes }
                    val updated = if (currentTypes.contains(type)) {
                        if (currentTypes.size <= 1) currentTypes else currentTypes - type
                    } else {
                        currentTypes + type
                    }
                    selectedTypes = updated
                    val newAvailable = availableCounts.entries.sumOf { (itemType, count) -> if (itemType in updated) count else 0 }
                    var savedCountMode = selectedQuestionCountMode
                    var savedCustomCount: Int? = null
                    if (newAvailable > 0) {
                        val resolvedCount = resolvePracticeQuestionCount(
                            mode = selectedQuestionCountMode,
                            customCount = selectedQuestionCount,
                            availableCount = newAvailable
                        )
                        if (resolvedCount != selectedQuestionCount) {
                            selectedQuestionCount = resolvedCount
                        }
                        if (resolvedCount > newAvailable) {
                            selectedQuestionCountMode = "custom"
                            savedCountMode = "custom"
                            savedCustomCount = resolvedCount
                        }
                    }
                    QuizRepository.rememberPracticeSettings(
                        context = context,
                        questionCountMode = savedCountMode,
                        customQuestionCount = savedCustomCount,
                        types = updated
                    )
                },
                onSelectQuestionCount = { count, mode ->
                    selectedQuestionCount = count
                    selectedQuestionCountMode = mode
                    if (selectedBatchGroupSize > count) {
                        selectedBatchGroupSize = count.coerceAtLeast(1)
                        selectedBatchGroupSizeMode = "custom"
                    }
                    QuizRepository.rememberPracticeSettings(
                        context = context,
                        questionCountMode = mode,
                        customQuestionCount = if (mode == "custom") count else null,
                        batchSizeMode = selectedBatchGroupSizeMode,
                        customBatchSize = if (selectedBatchGroupSizeMode == "custom") selectedBatchGroupSize else null
                    )
                },
                onSelectBatchGroupSize = { count, mode ->
                    selectedBatchGroupSize = count.coerceIn(1, selectedQuestionCount.coerceAtLeast(1))
                    selectedBatchGroupSizeMode = mode
                    QuizRepository.rememberPracticeSettings(
                        context = context,
                        batchSizeMode = mode,
                        customBatchSize = if (mode == "custom") selectedBatchGroupSize else null
                    )
                },
                onStartPractice = startPracticeWithSettings
            )
            return
        }

        if (question == null) {
            GlassCard { NoticeCard("当前练习没有可显示的题目，请重新开始练习。") }
            return
        }

        val currentSessionKey = QuizRepository.currentPracticeSessionKey().orEmpty()
        val explanationBringIntoViewRequester = remember(currentSessionKey) { BringIntoViewRequester() }
        var explanationScrollRequest by remember(
            currentSessionKey,
            QuizRepository.practiceOptionShuffleSeed
        ) { mutableIntStateOf(0) }
        LaunchedEffect(currentSessionKey, QuizRepository.practiceOptionShuffleSeed) {
            cancelPendingPracticeAutoNext()
        }
        val savedResult = QuizRepository.practiceAnswerResults[currentSessionKey]
        val effectiveResult = result ?: savedResult?.let { saved ->
            val fraction = when {
                saved.correct -> 1.0
                saved.autoScored -> saved.maxScore?.takeIf { it > 0.0 }?.let { (saved.earnedScore ?: 0.0) / it }
                    ?: QuizRepository.evaluateQuestion(question, saved.userAnswer).scoreFraction
                else -> 0.0
            }
            QuestionCheckResult(
                question = question,
                userAnswer = saved.userAnswer,
                userBlankAnswers = saved.userBlankAnswers,
                correct = saved.correct,
                answerText = saved.answerText,
                autoScored = saved.autoScored,
                scoreFraction = fraction
            )
        }
        val isSubmitted = effectiveResult != null
        val isBatchPractice = QuizRepository.practiceMode == QuizRepository.PRACTICE_MODE_BATCH
        val isUnlimitedRandomPractice = QuizRepository.isUnlimitedRandomPractice()
        val isBatchSubmitted = isBatchPractice && QuizRepository.practiceBatchSubmitted
        val isBatchBeforeSubmit = isBatchPractice && !QuizRepository.practiceBatchSubmitted
        val batchGroupStart = if (isBatchPractice) QuizRepository.practiceCurrentBatchStartIndex() else 0
        val batchGroupEnd = if (isBatchPractice) QuizRepository.practiceCurrentBatchEndIndex() else practiceQuestions.lastIndex
        val batchGroupIndexes = if (isBatchPractice) QuizRepository.practiceCurrentBatchIndexes() else practiceQuestions.indices.toList()
        val batchGroupTotal = if (isBatchPractice) QuizRepository.practiceCurrentBatchTotal() else practiceQuestions.size
        val batchGroupNumber = if (isBatchPractice) QuizRepository.practiceBatchGroupNumber() else 0
        val batchGroupCount = if (isBatchPractice) QuizRepository.practiceBatchGroupCount() else 0
        val hasNextKnownQuestion = isUnlimitedRandomPractice || QuizRepository.practiceIndex < practiceQuestions.lastIndex
        val canGoNext = if (isReciteMode) {
            if (isBatchPractice) QuizRepository.practiceIndex < batchGroupEnd else hasNextKnownQuestion
        } else if (isBatchPractice) {
            QuizRepository.practiceIndex < batchGroupEnd
        } else {
            hasNextKnownQuestion &&
                (isBatchBeforeSubmit || !QuizRepository.practiceNextRequiresResult || isSubmitted)
        }
        val displayedSelection = if (isReciteMode) emptyList() else effectiveResult?.userAnswer ?: QuizRepository.selectedAnswer
        val displayOptions = remember(
            currentSessionKey,
            question.options,
            QuizRepository.practiceOptionShuffleEnabled,
            QuizRepository.practiceOptionShuffleSeed
        ) {
            practiceDisplayOptions(question, QuizRepository.practiceOptionShuffleEnabled, QuizRepository.practiceOptionShuffleSeed, currentSessionKey)
        }
        val displayAnswerMap = remember(displayOptions) {
            displayOptions.associate { option -> option.originalKey.trim().uppercase() to option.displayKey }
        }
        val isCurrentQuestionFavorited = QuizRepository.isCurrentPracticeQuestionFavorited()
        val batchDraftAnsweredCount = QuizRepository.practiceDraftAnsweredCount()
        var showBatchSubmitConfirm by rememberSaveable(practiceQuestions.size, QuizRepository.practiceBatchSubmitted, batchGroupStart) { mutableStateOf(false) }
        var batchMissingAnswerAiRunning by rememberSaveable(practiceQuestions.size, QuizRepository.practiceBatchSubmitted, batchGroupStart) { mutableStateOf(false) }
        var showExitPracticeConfirm by rememberSaveable(practiceQuestions.size) { mutableStateOf(false) }
        var exitSaveError by remember { mutableStateOf<String?>(null) }
        var showUnsubmittedCompleteConfirm by rememberSaveable(practiceQuestions.size) { mutableStateOf(false) }
        var isUnsubmittedReviewMode by rememberSaveable(practiceQuestions.size) { mutableStateOf(false) }

        BackHandler(
            enabled = !showExitPracticeConfirm && !showBatchSubmitConfirm && !showPracticeAnswerSheet && !showUnsubmittedCompleteConfirm
        ) {
            cancelPendingPracticeAutoNext()
            showExitPracticeConfirm = true
        }

        var batchReviewWrongOnly by rememberSaveable(practiceQuestions.size, QuizRepository.practiceBatchSubmitted, batchGroupStart) { mutableStateOf(false) }
        val batchWrongIndexes = if (isBatchSubmitted) QuizRepository.practiceWrongQuestionIndexes() else emptyList()
        if (!isBatchSubmitted && batchReviewWrongOnly) batchReviewWrongOnly = false
        if (batchReviewWrongOnly && batchWrongIndexes.isEmpty()) batchReviewWrongOnly = false
        val batchReviewIndexes = if (isBatchSubmitted && batchReviewWrongOnly) batchWrongIndexes else if (isBatchPractice) batchGroupIndexes else practiceQuestions.indices.toList()
        val currentReviewPosition = batchReviewIndexes.indexOf(QuizRepository.practiceIndex)
        val goPreviousPractice = {
            cancelPendingPracticeAutoNext()
            if (isBatchSubmitted && batchReviewWrongOnly) {
                if (currentReviewPosition > 0) QuizRepository.goToPracticeQuestion(batchReviewIndexes[currentReviewPosition - 1])
            } else {
                QuizRepository.previousQuestion()
            }
        }
        val goNextPractice = {
            cancelPendingPracticeAutoNext()
            if (isBatchSubmitted && batchReviewWrongOnly) {
                if (currentReviewPosition >= 0 && currentReviewPosition < batchReviewIndexes.lastIndex) {
                    QuizRepository.goToPracticeQuestion(batchReviewIndexes[currentReviewPosition + 1])
                }
            } else {
                QuizRepository.nextQuestion()
            }
        }
        val canGoPreviousPractice = if (isBatchSubmitted && batchReviewWrongOnly) currentReviewPosition > 0 else if (isBatchPractice) QuizRepository.practiceIndex > batchGroupStart else QuizRepository.practiceIndex > 0
        val canGoNextPractice = if (isBatchSubmitted && batchReviewWrongOnly) {
            currentReviewPosition >= 0 && currentReviewPosition < batchReviewIndexes.lastIndex
        } else {
            canGoNext
        }
        val canStartNextBatchGroup = isBatchSubmitted && QuizRepository.canStartNextPracticeBatchGroup()
        val unsubmittedIndexes = if (!isBatchPractice && !isReciteMode) QuizRepository.practiceUnsubmittedQuestionIndexes() else emptyList()
        val unsubmittedCount = unsubmittedIndexes.size
        val isAtLastInstantQuestion = !isUnlimitedRandomPractice && !isBatchPractice && !isReciteMode && QuizRepository.practiceIndex >= practiceQuestions.lastIndex
        val shouldOfferUnsubmittedCompletion = isAtLastInstantQuestion && unsubmittedCount > 0
        val isResolvingUnsubmitted = isUnsubmittedReviewMode && unsubmittedCount > 0
        val firstUnsubmittedIndex = unsubmittedIndexes.firstOrNull { it != QuizRepository.practiceIndex }
            ?: unsubmittedIndexes.firstOrNull()
        val nextUnsubmittedIndex = unsubmittedIndexes.firstOrNull { it > QuizRepository.practiceIndex }
            ?: unsubmittedIndexes.firstOrNull { it < QuizRepository.practiceIndex }
        val startUnsubmittedReview = {
            cancelPendingPracticeAutoNext()
            isUnsubmittedReviewMode = true
            firstUnsubmittedIndex?.let(QuizRepository::goToPracticeQuestion)
        }
        val goToNextUnsubmittedQuestion = {
            cancelPendingPracticeAutoNext()
            nextUnsubmittedIndex?.let(QuizRepository::goToPracticeQuestion)
        }
        val advancePractice: () -> Unit = {
            when {
                isResolvingUnsubmitted -> goToNextUnsubmittedQuestion()
                shouldOfferUnsubmittedCompletion -> startUnsubmittedReview()
                else -> goNextPractice()
            }
        }
        val canAdvance = when {
            isResolvingUnsubmitted -> nextUnsubmittedIndex != null
            shouldOfferUnsubmittedCompletion -> firstUnsubmittedIndex != null && firstUnsubmittedIndex != QuizRepository.practiceIndex
            else -> canGoNextPractice
        }
        val advanceLabel = when {
            isResolvingUnsubmitted -> "下一道未提交"
            shouldOfferUnsubmittedCompletion -> "补答未提交"
            else -> "下一题"
        }
        val scheduleInstantAutoNextAfterSubmit: (
            String,
            Int,
            Boolean,
            PracticeSubmissionIntent
        ) -> Unit = { autoNextQuestionId, autoNextIndex, correct, intent ->
            if (shouldScheduleInstantPracticeAutoNext(
                    intent = intent,
                    correct = correct,
                    batchPractice = isBatchPractice,
                    reciteMode = isReciteMode,
                    autoNextEnabled = QuizRepository.practiceAutoNextEnabled,
                    hasNextQuestion = isUnlimitedRandomPractice || autoNextIndex < practiceQuestions.lastIndex
                ) && !showPracticeAnswerSheet && !showExitPracticeConfirm
            ) {
                pendingAutoNextJob?.cancel()
                val scheduledInteractionVersion = practiceInteractionVersion
                pendingAutoNextJob = autoNextScope.launch {
                    delay(320)
                    if (practiceInteractionVersion == scheduledInteractionVersion &&
                        QuizRepository.practiceAutoNextEnabled && !showPracticeAnswerSheet && !showExitPracticeConfirm &&
                        !showBatchSubmitConfirm && !showUnsubmittedCompleteConfirm &&
                        QuizRepository.practiceIndex == autoNextIndex &&
                        QuizRepository.currentPracticeSessionKey() == autoNextQuestionId
                    ) {
                        QuizRepository.nextQuestion()
                    }
                }
            }
        }
        val scheduleBatchAutoNextAfterSelect: (String, Int) -> Unit = { autoNextQuestionId, autoNextIndex ->
            if (isBatchBeforeSubmit &&
                !isReciteMode &&
                !showPracticeAnswerSheet &&
                QuizRepository.practiceBatchAutoNextEnabled &&
                autoNextIndex < batchGroupEnd
            ) {
                pendingAutoNextJob?.cancel()
                val scheduledInteractionVersion = practiceInteractionVersion
                pendingAutoNextJob = autoNextScope.launch {
                    delay(180)
                    if (practiceInteractionVersion == scheduledInteractionVersion &&
                        !showPracticeAnswerSheet && !showExitPracticeConfirm &&
                        !showBatchSubmitConfirm && !showUnsubmittedCompleteConfirm &&
                        QuizRepository.practiceIndex == autoNextIndex &&
                        QuizRepository.currentPracticeSessionKey() == autoNextQuestionId
                    ) {
                        QuizRepository.nextQuestion()
                    }
                }
            }
        }
        val hasLocalReferenceAnswer = practiceQuestionHasUsableReferenceAnswer(question)
        val missingAnswerAiContextIssue = if (QuizRepository.aiMissingAnswerReferenceEnabled && !hasLocalReferenceAnswer) {
            practiceTemporaryAiContextIssue(question)
        } else null
        val currentMissingAnswerAiState = missingAnswerAiContextIssue?.let { issue ->
                MissingAnswerAiReferenceState(
                    status = MissingAnswerAiReferenceStatus.REVIEW,
                    message = "$issue 本题不会采用 AI 临时答案自动判错。"
                )
            }
            ?: missingAnswerAiReferences[currentSessionKey]
            ?: MissingAnswerAiReferenceState()
        val currentTemporaryAiDisplayAnswer = currentMissingAnswerAiState
            .takeIf { it.status == MissingAnswerAiReferenceStatus.READY && it.referenceAnswer.isNotEmpty() }
            ?.let { state ->
                when (question.type) {
                    QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE,
                    QuestionType.WORD_BANK, QuestionType.MATCHING -> practiceAnswersForDisplay(state.referenceAnswer, displayAnswerMap).joinToString(" / ")
                    QuestionType.ORDERING -> practiceAnswersForDisplay(state.referenceAnswer, displayAnswerMap).joinToString(" → ")
                    QuestionType.JUDGE -> practiceTemporaryAiReferenceDisplayAnswer(question, state.analysis ?: return@let state.displayAnswer, state.referenceAnswer)
                    else -> state.displayAnswer
                }
            }
            .orEmpty()
        val effectiveCorrectAnswersForDisplay = currentMissingAnswerAiState
            .takeIf { it.status == MissingAnswerAiReferenceStatus.READY && it.referenceAnswer.isNotEmpty() }
            ?.let { state -> optionCorrectAnswersForDisplay(question.copy(answer = state.referenceAnswer)) }
            ?: optionCorrectAnswersForDisplay(question)
        val shouldUseMissingAnswerAi = QuizRepository.aiMissingAnswerReferenceEnabled &&
            !hasLocalReferenceAnswer && missingAnswerAiContextIssue == null
        val finishCurrentPracticeSubmission: (
            List<String>?,
            String?,
            PracticeSubmissionIntent
        ) -> QuestionCheckResult? = { temporaryAnswer, temporaryAnswerText, intent ->
            cancelPendingPracticeAutoNext()
            val autoNextQuestionId = currentSessionKey
            val autoNextIndex = QuizRepository.practiceIndex
            val wasResolvingUnsubmitted = isResolvingUnsubmitted
            val submitted = QuizRepository.submitPracticeQuestion(
                temporaryReferenceAnswer = temporaryAnswer,
                temporaryReferenceAnswerText = temporaryAnswerText
            )
            if (submitted != null) {
                if (wasResolvingUnsubmitted) {
                    if (QuizRepository.practiceUnsubmittedQuestionIndexes().isEmpty()) {
                        isUnsubmittedReviewMode = false
                        isPracticeProgressExpanded = true
                        if (intent == PracticeSubmissionIntent.SUBMIT) {
                            autoNextScope.launch { screenScrollState.scrollTo(0) }
                        }
                    }
                } else if (intent == PracticeSubmissionIntent.SUBMIT) {
                    scheduleInstantAutoNextAfterSubmit(autoNextQuestionId, autoNextIndex, submitted.correct, intent)
                }
                if (intent == PracticeSubmissionIntent.VIEW_EXPLANATION) {
                    explanationScrollRequest++
                }
            }
            submitted
        }
        val submitCurrentPracticeQuestion: (PracticeSubmissionIntent) -> Unit = submit@{ intent ->
            if (!shouldUseMissingAnswerAi) {
                finishCurrentPracticeSubmission(null, null, intent)
                return@submit
            }

            val contextIssue = practiceTemporaryAiContextIssue(question)
            if (contextIssue != null) {
                missingAnswerAiReferences[currentSessionKey] = MissingAnswerAiReferenceState(
                    status = MissingAnswerAiReferenceStatus.REVIEW,
                    message = "$contextIssue 本题不会采用 AI 临时答案自动判错。"
                )
                finishCurrentPracticeSubmission(null, null, intent)
                return@submit
            }

            val cached = missingAnswerAiReferences[currentSessionKey]
            if (cached?.status == MissingAnswerAiReferenceStatus.READY && cached.referenceAnswer.isNotEmpty()) {
                finishCurrentPracticeSubmission(cached.referenceAnswer, cached.displayAnswer, intent)
                return@submit
            }
            if (cached?.status == MissingAnswerAiReferenceStatus.LOADING) return@submit
            if (cached?.status == MissingAnswerAiReferenceStatus.REVIEW || cached?.status == MissingAnswerAiReferenceStatus.ERROR) {
                finishCurrentPracticeSubmission(null, null, intent)
                return@submit
            }

            if (!QuizRepository.isAiConfigured()) {
                missingAnswerAiReferences[currentSessionKey] = MissingAnswerAiReferenceState(
                    status = MissingAnswerAiReferenceStatus.ERROR,
                    message = "AI 尚未配置，本题已按“无可靠标准答案”提交，不会自动判错。"
                )
                finishCurrentPracticeSubmission(null, null, intent)
                return@submit
            }

            val requestSessionKey = currentSessionKey
            val requestQuestion = question
            val requestUserAnswer = displayedSelection
            missingAnswerAiReferences[requestSessionKey] = MissingAnswerAiReferenceState(
                status = MissingAnswerAiReferenceStatus.LOADING,
                message = "正在获取 AI 临时参考答案…"
            )
            autoNextScope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        ShitiAiClient.analyzeSingleQuestion(
                            apiBaseUrl = QuizRepository.aiApiBaseUrl,
                            apiKey = QuizRepository.aiApiKey,
                            modelName = QuizRepository.aiModelName,
                            question = requestQuestion,
                            userAnswer = requestUserAnswer,
                            timeoutSeconds = QuizRepository.aiTimeoutSeconds
                        )
                    }
                }
                result.onSuccess { analysis ->
                    val parsedReference = practiceTemporaryAiReferenceAnswer(requestQuestion, analysis)
                    if (parsedReference.isNotEmpty()) {
                        val displayAnswer = practiceTemporaryAiReferenceDisplayAnswer(requestQuestion, analysis, parsedReference)
                        missingAnswerAiReferences[requestSessionKey] = MissingAnswerAiReferenceState(
                            status = MissingAnswerAiReferenceStatus.READY,
                            referenceAnswer = parsedReference,
                            displayAnswer = displayAnswer,
                            analysis = analysis,
                            message = "本题使用 AI 临时参考答案判定；结果不会写回题库或错题本。"
                        )
                        if (QuizRepository.currentPracticeSessionKey() == requestSessionKey) {
                            finishCurrentPracticeSubmission(parsedReference, displayAnswer, intent)
                        }
                    } else {
                        val message = buildString {
                            append("AI 未给出足够可靠的参考答案，本题不会自动判错。")
                            analysis.warning.trim().takeIf { it.isNotBlank() }?.let { append(" ").append(it) }
                        }
                        missingAnswerAiReferences[requestSessionKey] = MissingAnswerAiReferenceState(
                            status = MissingAnswerAiReferenceStatus.REVIEW,
                            analysis = analysis,
                            displayAnswer = analysis.suggestedAnswer.trim(),
                            message = message
                        )
                        if (QuizRepository.currentPracticeSessionKey() == requestSessionKey) {
                            finishCurrentPracticeSubmission(null, null, intent)
                        }
                    }
                }.onFailure { error ->
                    missingAnswerAiReferences[requestSessionKey] = MissingAnswerAiReferenceState(
                        status = MissingAnswerAiReferenceStatus.ERROR,
                        message = "AI 临时参考答案获取失败：${error.message ?: "请检查接口配置或网络。"} 本题不会自动判错。"
                    )
                    if (QuizRepository.currentPracticeSessionKey() == requestSessionKey) {
                        finishCurrentPracticeSubmission(null, null, intent)
                    }
                }
            }
        }
        val openPracticeExplanation: () -> Unit = {
            cancelPendingPracticeAutoNext()
            if (isSubmitted) {
                explanationScrollRequest++
            } else {
                submitCurrentPracticeQuestion(PracticeSubmissionIntent.VIEW_EXPLANATION)
            }
        }
        LaunchedEffect(currentSessionKey, explanationScrollRequest, isSubmitted) {
            if (explanationScrollRequest > 0 && isSubmitted) {
                withFrameNanos { }
                explanationBringIntoViewRequester.bringIntoView()
            }
        }
        val submitPracticeBatchWithMissingAnswerAi: () -> Unit = batchSubmit@{
            if (batchMissingAnswerAiRunning) return@batchSubmit
            val missingTargets = batchGroupIndexes.mapNotNull { index ->
                val targetQuestion = practiceQuestions.getOrNull(index) ?: return@mapNotNull null
                val sessionKey = QuizRepository.practiceSessionKeyAt(index) ?: return@mapNotNull null
                if (practiceQuestionHasUsableReferenceAnswer(targetQuestion)) null else Triple(index, sessionKey, targetQuestion)
            }
            if (!QuizRepository.aiMissingAnswerReferenceEnabled || missingTargets.isEmpty()) {
                QuizRepository.submitPracticeBatch()
                return@batchSubmit
            }
            if (!QuizRepository.isAiConfigured()) {
                missingTargets.forEach { (_, sessionKey, _) ->
                    missingAnswerAiReferences[sessionKey] = MissingAnswerAiReferenceState(
                        status = MissingAnswerAiReferenceStatus.ERROR,
                        message = "AI 尚未配置，本题将按“无可靠标准答案”提交，不会自动判错。"
                    )
                }
                QuizRepository.submitPracticeBatch()
                return@batchSubmit
            }

            val batchSessionIdentity = batchGroupIndexes.mapNotNull(QuizRepository::practiceSessionKeyAt)
            batchMissingAnswerAiRunning = true
            autoNextScope.launch {
                val referenceAnswers = mutableMapOf<String, List<String>>()
                val referenceTexts = mutableMapOf<String, String>()
                try {
                    for ((_, sessionKey, targetQuestion) in missingTargets) {
                        val contextIssue = practiceTemporaryAiContextIssue(targetQuestion)
                        if (contextIssue != null) {
                            missingAnswerAiReferences[sessionKey] = MissingAnswerAiReferenceState(
                                status = MissingAnswerAiReferenceStatus.REVIEW,
                                message = "$contextIssue 本题不会采用 AI 临时答案自动判错。"
                            )
                            continue
                        }
                        val cached = missingAnswerAiReferences[sessionKey]
                        if (cached?.status == MissingAnswerAiReferenceStatus.READY && cached.referenceAnswer.isNotEmpty()) {
                            referenceAnswers[sessionKey] = cached.referenceAnswer
                            cached.displayAnswer.takeIf { it.isNotBlank() }?.let { referenceTexts[sessionKey] = it }
                            continue
                        }
                        missingAnswerAiReferences[sessionKey] = MissingAnswerAiReferenceState(
                            status = MissingAnswerAiReferenceStatus.LOADING,
                            message = "正在获取 AI 临时参考答案…"
                        )
                        val userAnswer = QuizRepository.practiceDraftAnswers[sessionKey].orEmpty()
                        val aiResult = runCatching {
                            withContext(Dispatchers.IO) {
                                ShitiAiClient.analyzeSingleQuestion(
                                    apiBaseUrl = QuizRepository.aiApiBaseUrl,
                                    apiKey = QuizRepository.aiApiKey,
                                    modelName = QuizRepository.aiModelName,
                                    question = targetQuestion,
                                    userAnswer = userAnswer,
                                    timeoutSeconds = QuizRepository.aiTimeoutSeconds
                                )
                            }
                        }
                        aiResult.onSuccess { analysis ->
                            val parsed = practiceTemporaryAiReferenceAnswer(targetQuestion, analysis)
                            if (parsed.isNotEmpty()) {
                                val display = practiceTemporaryAiReferenceDisplayAnswer(targetQuestion, analysis, parsed)
                                referenceAnswers[sessionKey] = parsed
                                referenceTexts[sessionKey] = display
                                missingAnswerAiReferences[sessionKey] = MissingAnswerAiReferenceState(
                                    status = MissingAnswerAiReferenceStatus.READY,
                                    referenceAnswer = parsed,
                                    displayAnswer = display,
                                    analysis = analysis,
                                    message = "本题使用 AI 临时参考答案判定；结果不会写回题库或错题本。"
                                )
                            } else {
                                missingAnswerAiReferences[sessionKey] = MissingAnswerAiReferenceState(
                                    status = MissingAnswerAiReferenceStatus.REVIEW,
                                    displayAnswer = analysis.suggestedAnswer.trim(),
                                    analysis = analysis,
                                    message = "AI 未给出足够可靠的参考答案，本题不会自动判错。${analysis.warning.trim().takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()}"
                                )
                            }
                        }.onFailure { error ->
                            missingAnswerAiReferences[sessionKey] = MissingAnswerAiReferenceState(
                                status = MissingAnswerAiReferenceStatus.ERROR,
                                message = "AI 临时参考答案获取失败：${error.message ?: "请检查接口配置或网络。"} 本题不会自动判错。"
                            )
                        }
                    }
                    val activeBatchIdentity = QuizRepository.practiceCurrentBatchIndexes().mapNotNull(QuizRepository::practiceSessionKeyAt)
                    if (!QuizRepository.practiceBatchSubmitted && activeBatchIdentity == batchSessionIdentity) {
                        QuizRepository.submitPracticeBatch(
                            temporaryReferenceAnswers = referenceAnswers,
                            temporaryReferenceAnswerTexts = referenceTexts
                        )
                    }
                } finally {
                    batchMissingAnswerAiRunning = false
                }
            }
        }

        val isPracticeComplete = !isReciteMode &&
            !isUnlimitedRandomPractice &&
            practiceQuestions.isNotEmpty() &&
            if (isBatchPractice) QuizRepository.isAllPracticeBatchGroupsSubmitted() else QuizRepository.practiceAnsweredCount() >= practiceQuestions.size
        val canShowSingleQuestionAiAnalysis = QuizRepository.aiSingleQuestionAnalysisEnabled &&
            (isReciteMode || effectiveResult != null)
        val singleQuestionAiSession = singleQuestionAiSessions[currentSessionKey] ?: SingleQuestionAiSessionState()
        var showSingleQuestionAiReanalyzeConfirm by remember(currentSessionKey) { mutableStateOf(false) }
        var showSingleQuestionAiSaveConfirm by remember(currentSessionKey) { mutableStateOf(false) }
        var showLearningCoach by remember(currentSessionKey, QuizRepository.practiceOptionShuffleSeed) { mutableStateOf(false) }
        val updateSingleQuestionAiSession: ((SingleQuestionAiSessionState) -> SingleQuestionAiSessionState) -> Unit = { transform ->
            val currentState = singleQuestionAiSessions[currentSessionKey] ?: SingleQuestionAiSessionState()
            singleQuestionAiSessions[currentSessionKey] = transform(currentState)
        }
        val runSingleQuestionAiAnalysis: () -> Unit = {
            val currentAiState = singleQuestionAiSessions[currentSessionKey] ?: SingleQuestionAiSessionState()
            val contextIssue = practiceTemporaryAiContextIssue(question)
            if (contextIssue != null) {
                updateSingleQuestionAiSession { state -> state.copy(error = contextIssue) }
            } else if (!QuizRepository.isAiConfigured()) {
                updateSingleQuestionAiSession { state ->
                    state.copy(error = "请先在 我的 → AI 设置 中填写 API 地址、API Key 和模型名称。")
                }
            } else if (currentAiState.loadingAction == null) {
                updateSingleQuestionAiSession { state ->
                    state.copy(
                        loadingAction = SingleQuestionAiLoadingAction.ANALYZE,
                        error = null,
                        saveNotice = null
                    )
                }
                autoNextScope.launch {
                    val requestUserAnswer = effectiveResult?.userAnswer ?: displayedSelection
                    val aiQuestion = practiceQuestionForDisplay(question, displayOptions)
                    val aiUserAnswer = practiceAnswersForDisplay(requestUserAnswer, displayAnswerMap)
                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            ShitiAiClient.analyzeSingleQuestion(
                                apiBaseUrl = QuizRepository.aiApiBaseUrl,
                                apiKey = QuizRepository.aiApiKey,
                                modelName = QuizRepository.aiModelName,
                                question = aiQuestion,
                                userAnswer = aiUserAnswer,
                                timeoutSeconds = QuizRepository.aiTimeoutSeconds
                            )
                        }
                    }
                    result.onSuccess { analysis ->
                        updateSingleQuestionAiSession { state ->
                            state.copy(
                                initialAnalysis = analysis,
                                analysis = analysis,
                                messages = emptyList(),
                                followUpExpanded = false,
                                followUpText = "",
                                loadingAction = null,
                                error = null,
                                saveNotice = null
                            )
                        }
                    }.onFailure { error ->
                        updateSingleQuestionAiSession { state ->
                            state.copy(
                                loadingAction = null,
                                error = "AI补解析失败：${error.message ?: "请检查接口配置或网络。"}"
                            )
                        }
                    }
                }
            }
        }
        val sendSingleQuestionAiFollowUp: () -> Unit = {
            val currentAiState = singleQuestionAiSessions[currentSessionKey] ?: SingleQuestionAiSessionState()
            val followUp = currentAiState.followUpText.trim()
            val currentAnalysis = currentAiState.analysis
            val initialAnalysis = currentAiState.initialAnalysis ?: currentAnalysis
            when {
                currentAnalysis == null || initialAnalysis == null -> {
                    updateSingleQuestionAiSession { state -> state.copy(error = "请先生成本题的 AI 解析。") }
                }
                followUp.isBlank() -> {
                    updateSingleQuestionAiSession { state -> state.copy(error = "请输入追问内容。") }
                }
                !QuizRepository.isAiConfigured() -> {
                    updateSingleQuestionAiSession { state ->
                        state.copy(error = "请先在 我的 → AI 设置 中填写 API 地址、API Key 和模型名称。")
                    }
                }
                practiceTemporaryAiContextIssue(question) != null -> {
                    updateSingleQuestionAiSession { state ->
                        state.copy(error = practiceTemporaryAiContextIssue(question))
                    }
                }
                currentAiState.loadingAction == null -> {
                    updateSingleQuestionAiSession { state ->
                        state.copy(
                            loadingAction = SingleQuestionAiLoadingAction.FOLLOW_UP,
                            error = null,
                            saveNotice = null
                        )
                    }
                    autoNextScope.launch {
                        val requestUserAnswer = effectiveResult?.userAnswer ?: displayedSelection
                        val aiQuestion = practiceQuestionForDisplay(question, displayOptions)
                        val aiUserAnswer = practiceAnswersForDisplay(requestUserAnswer, displayAnswerMap)
                        val conversation = currentAiState.messages.map { message ->
                            AiSingleQuestionConversationMessage(
                                role = if (message.isUser) "user" else "assistant",
                                content = message.content
                            )
                        }
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                ShitiAiClient.followUpSingleQuestion(
                                    apiBaseUrl = QuizRepository.aiApiBaseUrl,
                                    apiKey = QuizRepository.aiApiKey,
                                    modelName = QuizRepository.aiModelName,
                                    question = aiQuestion,
                                    userAnswer = aiUserAnswer,
                                    initialAnalysis = initialAnalysis,
                                    currentAnalysisDraft = currentAnalysis.analysis,
                                    conversation = conversation,
                                    followUp = followUp,
                                    timeoutSeconds = QuizRepository.aiTimeoutSeconds
                                )
                            }
                        }
                        result.onSuccess { followUpResult ->
                            updateSingleQuestionAiSession { state ->
                                val activeAnalysis = state.analysis ?: currentAnalysis
                                state.copy(
                                    analysis = activeAnalysis.copy(
                                        analysis = followUpResult.revisedAnalysis,
                                        confidence = followUpResult.confidence,
                                        needsReview = activeAnalysis.needsReview || followUpResult.needsReview,
                                        warning = mergeAiWarnings(activeAnalysis.warning, followUpResult.warning)
                                    ),
                                    messages = state.messages + listOf(
                                        SingleQuestionAiChatMessage(isUser = true, content = followUp),
                                        SingleQuestionAiChatMessage(isUser = false, content = followUpResult.reply)
                                    ),
                                    followUpText = "",
                                    loadingAction = null,
                                    error = null,
                                    saveNotice = null
                                )
                            }
                        }.onFailure { error ->
                            updateSingleQuestionAiSession { state ->
                                state.copy(
                                    loadingAction = null,
                                    error = "追问失败：${error.message ?: "请检查接口配置或网络。"}"
                                )
                            }
                        }
                    }
                }
            }
        }
        val saveSingleQuestionAiAnalysis: () -> Unit = {
            val currentAiState = singleQuestionAiSessions[currentSessionKey] ?: SingleQuestionAiSessionState()
            val analysisDraft = currentAiState.analysis?.analysis.orEmpty().trim()
            val analysisForStorage = practiceAnalysisForStorage(analysisDraft, displayOptions).trim()
            if (analysisDraft.isBlank()) {
                updateSingleQuestionAiSession { state -> state.copy(error = "没有可保存的 AI 解析。") }
            } else if (QuizRepository.updateCurrentPracticeQuestionAnalysis(analysisForStorage)) {
                updateSingleQuestionAiSession { state ->
                    state.copy(
                        error = null,
                        saveNotice = "AI解析已保存到题库，当前答题结果保持不变。"
                    )
                }
            } else {
                updateSingleQuestionAiSession { state ->
                    state.copy(error = "保存失败：解析尚未保存，请检查本地存储或源题库后重试。", saveNotice = null)
                }
            }
        }

        val showInkOnDevice = LocalConfiguration.current.smallestScreenWidthDp >= 600 ||
            QuizRepository.phoneInkAnnotationsEnabled
        val inkBankId = QuizRepository.currentPracticeInkBankId()
        val canWriteInk = showInkOnDevice && inkBankId != null
        val questionInk = rememberQuestionInkController(question, sessionKey = "practice:$inkBankId:$currentSessionKey", sourceBankId = inkBankId) { strokes ->
            inkBankId?.let { QuizRepository.saveQuestionInkAnnotations(it, question, strokes) } == true
        }
        LaunchedEffect(canWriteInk, questionInk) {
            if (!canWriteInk) questionInk.changeEnabled(false)
        }
        val questionCardModifier = if (QuizRepository.swipeNavigationEnabled && !questionInk.enabled) {
            Modifier.questionSwipeNavigation(
                onSwipeLeft = { if (canAdvance) advancePractice() },
                onSwipeRight = { if (canGoPreviousPractice) goPreviousPractice() }
            )
        } else {
            Modifier
        }

        Column(verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)) {
            PracticeProgressCard(
                total = if (isBatchPractice) batchGroupTotal else practiceQuestions.size,
                answered = if (isBatchBeforeSubmit) batchDraftAnsweredCount else if (isBatchSubmitted) QuizRepository.practiceCurrentBatchSubmittedCount() else practiceAnsweredCount,
                scoredAnswered = if (isBatchSubmitted) QuizRepository.practiceCurrentBatchAutoScoredSubmittedCount() else practiceAutoScoredAnsweredCount,
                correct = if (isBatchSubmitted) QuizRepository.practiceCurrentBatchCorrectCount() else practiceCorrectCount,
                batchBeforeSubmit = isBatchBeforeSubmit,
                batchSubmitted = isBatchSubmitted,
                batchGroupNumber = batchGroupNumber,
                batchGroupCount = batchGroupCount,
                wrongCount = batchWrongIndexes.size,
                wrongOnly = batchReviewWrongOnly,
                expanded = isPracticeProgressExpanded,
                reciteMode = isReciteMode,
                reciteIndex = QuizRepository.practiceIndex + 1,
                onToggleWrongOnly = if (isBatchSubmitted && !isReciteMode) {
                    {
                        cancelPendingPracticeAutoNext()
                        if (batchReviewWrongOnly) {
                            batchReviewWrongOnly = false
                        } else if (batchWrongIndexes.isNotEmpty()) {
                            batchReviewWrongOnly = true
                            if (QuizRepository.practiceIndex !in batchWrongIndexes) {
                                QuizRepository.goToPracticeQuestion(batchWrongIndexes.first())
                            }
                        }
                    }
                } else null,
                onToggle = { isPracticeProgressExpanded = false }
            )

            QuestionInkToolbar(questionInk, showForDevice = canWriteInk)
            GlassCard(modifier = questionCardModifier.questionInkLayer(questionInk, "")) {
            val practiceQuestionStatusText = when {
                QuizRepository.isUnlimitedRandomPractice() -> "已答 ${QuizRepository.practiceAnsweredCount()} 题"
                isBatchPractice -> "第 $batchGroupNumber 组 · ${QuizRepository.practiceIndex - batchGroupStart + 1} / $batchGroupTotal"
                else -> "${QuizRepository.practiceIndex + 1} / ${practiceQuestions.size}"
            }
            if (!QuizRepository.isUnlimitedRandomPractice()) {
                val totalForProgress = if (isBatchPractice) batchGroupTotal.coerceAtLeast(1) else practiceQuestions.size.coerceAtLeast(1)
                val currentForProgress = if (isBatchPractice) {
                    (QuizRepository.practiceIndex - batchGroupStart + 1).coerceIn(0, totalForProgress)
                } else {
                    (QuizRepository.practiceIndex + 1).coerceIn(0, totalForProgress)
                }
                ShitiProgressBar(
                    progress = currentForProgress.toFloat() / totalForProgress.toFloat(),
                    height = 4.dp
                )
                Spacer(Modifier.height(10.dp))
            }
            var showQuestionMenu by remember(currentSessionKey) { mutableStateOf(false) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(ShitiRadius.Pill),
                        color = ShitiColors.BrandPrimarySoft,
                        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSelected.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = typeLabel(question.type),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            maxLines = 1
                        )
                    }
                    Text(
                        text = buildString {
                            append(practiceQuestionStatusText)
                            if (isReciteMode) append(" · 背题")
                            if (isBatchSubmitted && batchReviewWrongOnly) append(" · 只看错题")
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FavoriteQuestionIconButton(favorited = isCurrentQuestionFavorited) {
                    cancelPendingPracticeAutoNext()
                    QuizRepository.toggleCurrentPracticeFavorite(context)
                }
                Box {
                    IconButton(onClick = {
                        cancelPendingPracticeAutoNext()
                        showQuestionMenu = true
                    }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "更多练习操作")
                    }
                    DropdownMenu(
                        expanded = showQuestionMenu,
                        onDismissRequest = { showQuestionMenu = false },
                        shape = RoundedCornerShape(ShitiRadius.Md),
                        containerColor = ShitiColors.DialogSurface
                    ) {
                        if (!isReciteMode) {
                            DropdownMenuItem(
                                text = { Text("答题卡") },
                                leadingIcon = { Icon(Icons.Rounded.GridView, contentDescription = null) },
                                onClick = {
                                    showQuestionMenu = false
                                    showPracticeAnswerSheet = true
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("练习统计") },
                            leadingIcon = { Icon(Icons.Rounded.Insights, contentDescription = null) },
                            onClick = {
                                showQuestionMenu = false
                                isPracticeProgressExpanded = true
                                autoNextScope.launch { screenScrollState.scrollTo(0) }
                            }
                        )
                        if (!isReciteMode && (!isBatchBeforeSubmit || canGoNextPractice) && canGoPreviousPractice) {
                            DropdownMenuItem(
                                text = { Text("上一题") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) },
                                onClick = {
                                    showQuestionMenu = false
                                    goPreviousPractice()
                                }
                            )
                        }
                        if (!isBatchPractice && !isReciteMode && !isSubmitted && canGoNextPractice && !isResolvingUnsubmitted) {
                            DropdownMenuItem(
                                text = { Text("暂跳此题") },
                                leadingIcon = { Icon(Icons.Rounded.SkipNext, contentDescription = null) },
                                onClick = {
                                    showQuestionMenu = false
                                    goNextPractice()
                                }
                            )
                        }
                        if (QuizRepository.practiceQuickEditEnabled) {
                            DropdownMenuItem(
                                text = { Text("快速编辑当前题目") },
                                leadingIcon = { Icon(Icons.Rounded.EditNote, contentDescription = null) },
                                onClick = {
                                    showQuestionMenu = false
                                    onOpenQuickEdit()
                                }
                            )
                        }
                        if (QuizRepository.canSlashCurrentPracticeQuestion()) {
                            DropdownMenuItem(
                                text = { Text("斩题") },
                                leadingIcon = { Icon(Icons.Rounded.DoneAll, contentDescription = null) },
                                onClick = {
                                    showQuestionMenu = false
                                    QuizRepository.slashCurrentPracticeQuestion(context)
                                }
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            // 无障碍朗读仍使用纯文本结果；题目本体交给 MathRichText 做真正的公式排版
            val questionText = LatexDisplayFormatter.format(question.question)
            val questionProgressText = if (QuizRepository.isUnlimitedRandomPractice()) {
                "已答 ${QuizRepository.practiceAnsweredCount()} 题，当前第 ${QuizRepository.practiceIndex + 1} 题"
            } else if (isBatchPractice) {
                "第 $batchGroupNumber 组，第 ${QuizRepository.practiceIndex - batchGroupStart + 1} / $batchGroupTotal 题"
            } else {
                "第 ${QuizRepository.practiceIndex + 1} / ${practiceQuestions.size} 题"
            }
            MathText(
                text = question.question,
                modifier = (if (QuizRepository.screenReaderAssistEnabled) {
                    Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = "$questionProgressText，${typeLabel(question.type)}。$questionText"
                    }
                } else {
                    Modifier
                }).questionInkLayer(questionInk, "stem", writing = questionInk.partitionedMode),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = QuizRepository.questionFontSizeSp().sp,
                    lineHeight = QuizRepository.questionLineHeightSp().sp
                ),
                fontWeight = FontWeight.SemiBold
            )
            if (question.images.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "images", writing = questionInk.partitionedMode)) {
                QuestionImagesBlock(question.images, maxPreviewHeight = 360.dp, showMeta = true)
                }
            }
            Spacer(Modifier.height(12.dp))

            when (question.type) {
                QuestionType.CLOZE -> {
                    Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "cloze", writing = questionInk.partitionedMode)) {
                    ClozeAnswerInputs(
                        question = question,
                        values = displayedSelection,
                        enabled = !isSubmitted && !isBatchSubmitted && !isReciteMode,
                        showCorrect = isSubmitted || isBatchSubmitted || isReciteMode,
                        onAnswer = QuizRepository::updatePracticeClozeAnswer
                    )
                    }
                }
                QuestionType.WORD_BANK -> {
                    Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "cloze", writing = questionInk.partitionedMode)) {
                    WordBankAnswerInputs(
                        question = question,
                        values = displayedSelection,
                        enabled = !isSubmitted && !isBatchSubmitted && !isReciteMode,
                        showCorrect = isSubmitted || isBatchSubmitted || isReciteMode,
                        onAnswer = QuizRepository::updatePracticeWordBankAnswer
                    )
                    }
                }
                QuestionType.MATCHING -> {
                    Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "cloze", writing = questionInk.partitionedMode)) {
                    MatchingAnswerInputs(
                        question = question,
                        values = displayedSelection,
                        enabled = !isSubmitted && !isBatchSubmitted && !isReciteMode,
                        showCorrect = isSubmitted || isBatchSubmitted || isReciteMode,
                        onAnswer = QuizRepository::updatePracticeMatchingAnswer
                    )
                    }
                }
                QuestionType.ORDERING -> {
                    Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "cloze", writing = questionInk.partitionedMode)) {
                    OrderingAnswerInputs(
                        question = question,
                        values = displayedSelection,
                        enabled = !isSubmitted && !isBatchSubmitted && !isReciteMode,
                        showCorrect = isSubmitted || isBatchSubmitted || isReciteMode,
                        onToggle = QuizRepository::togglePracticeOrderingAnswer
                    )
                    }
                }
                QuestionType.READING -> {
                    Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "cloze", writing = questionInk.partitionedMode)) {
                    ReadingAnswerInputs(
                        question = question,
                        values = displayedSelection,
                        enabled = !isSubmitted && !isBatchSubmitted && !isReciteMode,
                        showCorrect = isSubmitted || isBatchSubmitted || isReciteMode,
                        onSubAnswer = QuizRepository::updatePracticeReadingSubAnswer
                    )
                    }
                }
                QuestionType.SINGLE,
                QuestionType.MULTIPLE,
                QuestionType.INDEFINITE,
                QuestionType.JUDGE -> {
                    displayOptions.forEachIndexed { index, option ->
                        if (index > 0) Spacer(Modifier.height(if (QuizRepository.compactOptionsEnabled) 4.dp else 8.dp))
                        Box(modifier = Modifier.fillMaxWidth().questionInkLayer(questionInk, "option:${option.originalKey}", writing = questionInk.partitionedMode)) {
                        QuizOptionCard(
                            label = option.displayKey,
                            text = option.text,
                            selected = displayedSelection.any { it.trim().equals(option.originalKey, ignoreCase = true) },
                            resultStyle = practiceOptionResultStyle(
                                optionKey = option.originalKey,
                                correctAnswers = effectiveCorrectAnswersForDisplay,
                                result = effectiveResult,
                                revealAnswer = isReciteMode
                            ),
                            onClick = {
                                if (!isSubmitted && !isReciteMode) {
                                    val isInstantAutoSubmitQuestion = question.type == QuestionType.SINGLE || question.type == QuestionType.JUDGE
                                    val shouldAutoSubmitInstant = !isBatchPractice &&
                                        QuizRepository.practiceAutoSubmitEnabled &&
                                        isInstantAutoSubmitQuestion
                                    val shouldBatchAutoNext = isBatchBeforeSubmit &&
                                        QuizRepository.practiceBatchAutoNextEnabled &&
                                        isInstantAutoSubmitQuestion
                                    QuizRepository.toggleAnswer(
                                        key = option.originalKey,
                                        multiple = question.type in QuestionTypeSupport.multiChoiceTypes
                                    )
                                    if (shouldAutoSubmitInstant) {
                                        submitCurrentPracticeQuestion(PracticeSubmissionIntent.SUBMIT)
                                    } else if (shouldBatchAutoNext) {
                                        scheduleBatchAutoNextAfterSelect(currentSessionKey, QuizRepository.practiceIndex)
                                    }
                                }
                            }
                        )
                        }
                    }
                }

                QuestionType.BLANK -> {
                    if (isReciteMode) {
                        NoticeCard("背题模式下直接查看参考答案和解析。")
                    } else if (MultiBlankSupport.hasStructuredAnswers(question)) {
                        MultiBlankAnswerInputs(
                            blankCount = question.blankAnswers.size,
                            values = displayedSelection,
                            enabled = !isSubmitted && !isBatchSubmitted,
                            onValueChange = QuizRepository::updatePracticeBlankAnswer
                        )
                    } else {
                        SubjectiveAnswerEditor(
                            type = question.type,
                            value = displayedSelection.firstOrNull().orEmpty(),
                            enabled = !isSubmitted && !isBatchSubmitted,
                            onValueChange = { QuizRepository.updatePracticeTextAnswer(it) }
                        )
                    }
                }

                QuestionType.SHORT -> {
                    if (isReciteMode) {
                        NoticeCard("背题模式下直接查看参考答案和解析。")
                    } else {
                        SubjectiveAnswerEditor(
                            type = question.type,
                            value = displayedSelection.firstOrNull().orEmpty(),
                            enabled = !isSubmitted && !isBatchSubmitted,
                            onValueChange = { QuizRepository.updatePracticeTextAnswer(it) }
                        )
                    }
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
            Spacer(Modifier.height(10.dp))
            val requestBatchSubmit: () -> Unit = {
                cancelPendingPracticeAutoNext()
                if (batchDraftAnsweredCount < batchGroupTotal) {
                    showBatchSubmitConfirm = true
                } else {
                    submitPracticeBatchWithMissingAnswerAi()
                }
            }
            val goToNextGroupOrFinish: () -> Unit = {
                cancelPendingPracticeAutoNext()
                if (canStartNextBatchGroup) {
                    QuizRepository.startNextPracticeBatchGroup()
                    batchReviewWrongOnly = false
                    isPracticeProgressExpanded = true
                } else {
                    QuizRepository.completePracticeSession()
                }
            }
            val submitSingle = !isReciteMode && !isBatchPractice && !isSubmitted
            val submitGroupHere = isBatchBeforeSubmit && !canGoNextPractice
            val batchSubmitLabel = if (batchMissingAnswerAiRunning) "正在获取 AI 参考" else "提交本组"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val button = Modifier.weight(1f).heightIn(min = 48.dp)
                when {
                    isReciteMode || submitGroupHere -> ActionPillButton(
                        Icons.AutoMirrored.Rounded.ArrowBack, "上一题",
                        primary = false, modifier = button, fillWidthContent = true,
                        enabled = canGoPreviousPractice, onClick = { goPreviousPractice() }
                    )
                    isBatchBeforeSubmit -> ActionPillButton(
                        Icons.Rounded.CheckCircle, batchSubmitLabel,
                        primary = false, modifier = button, fillWidthContent = true,
                        enabled = !batchMissingAnswerAiRunning, onClick = requestBatchSubmit
                    )
                    else -> ActionPillButton(
                        Icons.Rounded.Lightbulb, if (isSubmitted || isBatchSubmitted) "查看解析" else "提交并看解析",
                        primary = false, modifier = button, fillWidthContent = true,
                        enabled = currentMissingAnswerAiState.status != MissingAnswerAiReferenceStatus.LOADING,
                        onClick = openPracticeExplanation
                    )
                }
                when {
                    submitSingle -> ActionPillButton(
                        Icons.Rounded.CheckCircle, "提交答案", modifier = button, fillWidthContent = true,
                        enabled = currentMissingAnswerAiState.status != MissingAnswerAiReferenceStatus.LOADING,
                        onClick = {
                            cancelPendingPracticeAutoNext()
                            submitCurrentPracticeQuestion(PracticeSubmissionIntent.SUBMIT)
                        }
                    )
                    submitGroupHere -> ActionPillButton(
                        Icons.Rounded.CheckCircle, batchSubmitLabel, modifier = button, fillWidthContent = true,
                        enabled = !batchMissingAnswerAiRunning, onClick = requestBatchSubmit
                    )
                    canAdvance -> ActionPillButton(
                        Icons.AutoMirrored.Rounded.ArrowForward, advanceLabel,
                        modifier = button, fillWidthContent = true, onClick = advancePractice
                    )
                    isBatchSubmitted -> ActionPillButton(
                        Icons.Rounded.CheckCircle, if (canStartNextBatchGroup) "进入下一组" else "完成练习",
                        modifier = button, fillWidthContent = true, onClick = goToNextGroupOrFinish
                    )
                    isReciteMode || isPracticeComplete -> ActionPillButton(
                        Icons.Rounded.CheckCircle, if (isReciteMode) "结束背题" else "完成练习",
                        modifier = button, fillWidthContent = true,
                        onClick = {
                            cancelPendingPracticeAutoNext()
                            showExitPracticeConfirm = true
                        }
                    )
                }
            }
            if (shouldUseMissingAnswerAi || currentMissingAnswerAiState.status != MissingAnswerAiReferenceStatus.IDLE) {
                Spacer(Modifier.height(10.dp))
                MissingAnswerAiReferenceCard(
                    currentMissingAnswerAiState.copy(
                        displayAnswer = currentTemporaryAiDisplayAnswer.ifBlank { currentMissingAnswerAiState.displayAnswer }
                    )
                )
            }

            if (submitSingle && canAdvance && (shouldOfferUnsubmittedCompletion || isResolvingUnsubmitted)) {
                TextButton(onClick = advancePractice) { Text("$advanceLabel（$unsubmittedCount）") }
            }
            if (shouldOfferUnsubmittedCompletion || isResolvingUnsubmitted) {
                Spacer(Modifier.height(10.dp))
                ActionPillButton(
                    Icons.Rounded.CheckCircle,
                    "完成练习",
                    primary = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                    fillWidthContent = true,
                    onClick = {
                        cancelPendingPracticeAutoNext()
                        showUnsubmittedCompleteConfirm = true
                    }
                )
            }

            if (isBatchSubmitted && canAdvance) {
                TextButton(onClick = goToNextGroupOrFinish) {
                    Text(if (canStartNextBatchGroup) "进入下一组" else "完成练习")
                }
            }

            if (showUnsubmittedCompleteConfirm) {
                UnsubmittedPracticeConfirmDialog(
                    unansweredCount = unsubmittedCount,
                    onDismiss = { showUnsubmittedCompleteConfirm = false },
                    onReturnToAnswer = {
                        showUnsubmittedCompleteConfirm = false
                        startUnsubmittedReview()
                    },
                    onComplete = {
                        QuizRepository.submitUnansweredPracticeQuestionsAsBlank()
                        showUnsubmittedCompleteConfirm = false
                        isUnsubmittedReviewMode = false
                        isPracticeProgressExpanded = true
                        autoNextScope.launch { screenScrollState.scrollTo(0) }
                    }
                )
            }

            if (showExitPracticeConfirm) {
                PracticeExitConfirmDialog(
                    canSaveProgress = !isPracticeComplete && QuizRepository.canSaveSequentialProgressOnPracticeExit(),
                    reciteMode = isReciteMode,
                    isUnlimitedRandomPractice = isUnlimitedRandomPractice,
                    saveError = exitSaveError,
                    onDismiss = { showExitPracticeConfirm = false; exitSaveError = null },
                    onDirectExit = {
                        val saved = if (isPracticeComplete) {
                            QuizRepository.completePracticeSession()
                        } else {
                            QuizRepository.endPracticeSession()
                        }
                        if (saved) showExitPracticeConfirm = false
                        else exitSaveError = "笔迹尚未保存，当前练习已保留。请重试，或取消后返回检查笔迹。"
                    },
                    onSaveAndExit = {
                        if (QuizRepository.endPracticeSessionSavingSequentialProgress()) showExitPracticeConfirm = false
                        else exitSaveError = "笔迹尚未保存，当前练习已保留。请重试，或取消后返回检查笔迹。"
                    }
                )
            }

            if (isReciteMode || effectiveResult != null) {
                val temporaryAiAnswerText = currentTemporaryAiDisplayAnswer.takeIf { it.isNotBlank() }
                val answerText = temporaryAiAnswerText ?: when (question.type) {
                    QuestionType.SINGLE,
                    QuestionType.MULTIPLE,
                    QuestionType.INDEFINITE -> practiceAnswersForDisplay(question.answer, displayAnswerMap)
                        .joinToString(" / ")
                        .ifBlank { "未识别答案" }
                    else -> effectiveResult?.answerText ?: compositeExpectedAnswerText(question)
                }
                Spacer(Modifier.height(14.dp))
                val answerLabel = when {
                    temporaryAiAnswerText != null -> "AI 临时参考答案"
                    question.type == QuestionType.SHORT -> "参考答案"
                    else -> "正确答案"
                }
                val answerAccentColor = when {
                    isReciteMode -> MaterialTheme.colorScheme.primary
                    effectiveResult?.autoScored == true && effectiveResult.correct -> ShitiColors.StateSuccess
                    effectiveResult?.autoScored == true && !effectiveResult.correct -> ShitiColors.StateDanger
                    else -> MaterialTheme.colorScheme.primary
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(explanationBringIntoViewRequester),
                    shape = RoundedCornerShape(ShitiRadius.Md),
                    color = ShitiColors.CardInnerSurface,
                    border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = answerLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = ShitiColors.TextSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (!isReciteMode && effectiveResult != null) {
                                if (effectiveResult.autoScored) {
                                    AnswerResultCapsule(
                                        correct = effectiveResult.correct,
                                        scoreFraction = effectiveResult.scoreFraction
                                    )
                                } else {
                                    SubjectiveSubmittedCapsule(
                                        label = if (!hasLocalReferenceAnswer && question.type != QuestionType.SHORT) "已提交 · 无可靠标准答案" else "已提交作答"
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .width(3.dp)
                                    .heightIn(min = 20.dp)
                                    .background(answerAccentColor, RoundedCornerShape(ShitiRadius.Pill))
                            )
                            MathText(
                                text = answerText,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleSmall.copy(lineHeight = 22.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        HorizontalDivider(color = ShitiColors.DividerSubtle)
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lightbulb,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "题目解析",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            MathText(
                                text = question.analysis.takeIf { it.isNotBlank() }
                                    ?.let { practiceAnalysisForDisplay(it, displayOptions) }
                                    ?.let(::formatAnalysisForDisplay)
                                    ?: "暂无解析",
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (canShowSingleQuestionAiAnalysis) {
                    Spacer(Modifier.height(12.dp))
                    SingleQuestionAiAnalysisPanel(
                        session = singleQuestionAiSession,
                        currentBankAnalysis = practiceAnalysisForDisplay(question.analysis, displayOptions),
                        onAnalyze = {
                            cancelPendingPracticeAutoNext()
                            if (singleQuestionAiSession.analysis != null || singleQuestionAiSession.messages.isNotEmpty()) {
                                showSingleQuestionAiReanalyzeConfirm = true
                            } else {
                                runSingleQuestionAiAnalysis()
                            }
                        },
                        onToggleFollowUp = {
                            cancelPendingPracticeAutoNext()
                            updateSingleQuestionAiSession { state ->
                                state.copy(
                                    followUpExpanded = !state.followUpExpanded,
                                    error = null,
                                    saveNotice = null
                                )
                            }
                        },
                        onFollowUpTextChange = { value ->
                            cancelPendingPracticeAutoNext()
                            updateSingleQuestionAiSession { state -> state.copy(followUpText = value, error = null) }
                        },
                        onSendFollowUp = {
                            cancelPendingPracticeAutoNext()
                            sendSingleQuestionAiFollowUp()
                        },
                        onSave = {
                            cancelPendingPracticeAutoNext()
                            val aiAnalysis = singleQuestionAiSession.analysis
                            val requiresConfirmation = question.analysis.isNotBlank() ||
                                aiAnalysis?.matchesLocalAnswer == false ||
                                aiAnalysis?.needsReview == true
                            if (requiresConfirmation) {
                                showSingleQuestionAiSaveConfirm = true
                            } else {
                                saveSingleQuestionAiAnalysis()
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            ActionPillButton(
                icon = Icons.Rounded.AutoAwesome,
                text = if (showLearningCoach) "收起 AI 学习辅导" else "AI 提示与学习辅导",
                primary = false,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                fillWidthContent = true,
                onClick = {
                    cancelPendingPracticeAutoNext()
                    showLearningCoach = !showLearningCoach
                }
            )
            if (showLearningCoach) {
                Spacer(Modifier.height(12.dp))
                val sourceBankId = QuizRepository.currentPracticeSourceBank()?.id
                key(currentSessionKey, QuizRepository.practiceOptionShuffleSeed) {
                    AiLearningCoachPanel(
                        question = practiceQuestionForDisplay(question, displayOptions),
                        userAnswer = practiceAnswersForDisplay(effectiveResult?.userAnswer ?: displayedSelection, displayAnswerMap),
                        answerRevealed = isReciteMode || effectiveResult != null,
                        profileStore = aiProfileStore,
                        service = aiFeatureService,
                        onSaveVariants = { variants ->
                            sourceBankId != null && QuizRepository.saveAiVariantBank(context, sourceBankId, variants)
                        }
                    )
                }
            }

            if (showSingleQuestionAiReanalyzeConfirm) {
                AlertDialog(
                    onDismissRequest = { showSingleQuestionAiReanalyzeConfirm = false },
                    title = { Text("重新生成AI解析？") },
                    text = {
                        Text("重新生成成功后会清空当前题目的追问记录，但不会修改已经保存到题库的解析。")
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showSingleQuestionAiReanalyzeConfirm = false
                                runSingleQuestionAiAnalysis()
                            }
                        ) {
                            Text("重新生成")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showSingleQuestionAiReanalyzeConfirm = false }) {
                            Text("取消")
                        }
                    }
                )
            }

            if (showSingleQuestionAiSaveConfirm) {
                val aiAnalysis = singleQuestionAiSession.analysis
                val confirmMessage = buildString {
                    if (aiAnalysis?.matchesLocalAnswer == false || aiAnalysis?.needsReview == true) {
                        append("AI判断与题库答案可能不一致，或当前结果需要人工确认。\n\n")
                    }
                    if (question.analysis.isNotBlank()) {
                        append("当前题目已有解析，保存后将使用AI解析草稿覆盖原解析。\n\n")
                    }
                    append("本次操作只更新本题解析，不会修改题库答案，也不会清除当前答题结果。")
                }
                AlertDialog(
                    onDismissRequest = { showSingleQuestionAiSaveConfirm = false },
                    title = { Text("确认保存AI解析？") },
                    text = { Text(confirmMessage) },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showSingleQuestionAiSaveConfirm = false
                                saveSingleQuestionAiAnalysis()
                            }
                        ) {
                            Text(if (question.analysis.isNotBlank()) "确认覆盖" else "确认保存")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showSingleQuestionAiSaveConfirm = false }) {
                            Text("取消")
                        }
                    }
                )
            }

            if (showBatchSubmitConfirm) {
                BatchSubmitConfirmDialog(
                    unansweredCount = (batchGroupTotal - batchDraftAnsweredCount).coerceAtLeast(0),
                    onDismiss = { showBatchSubmitConfirm = false },
                    onConfirm = {
                        submitPracticeBatchWithMissingAnswerAi()
                        showBatchSubmitConfirm = false
                    }
                )
            }

            if (showPracticeAnswerSheet && !isReciteMode) {
                val answerSheetIndexes = if (isBatchPractice) batchGroupIndexes else practiceQuestions.indices.toList()
                val firstRestrictedUnsubmittedIndex = if (!isBatchPractice && QuizRepository.practiceNextRequiresResult) {
                    answerSheetIndexes.firstOrNull { index ->
                        val sessionKey = QuizRepository.practiceSessionKeyAt(index)
                        sessionKey == null || !QuizRepository.practiceAnswerResults.containsKey(sessionKey)
                    }
                } else {
                    null
                }
                val answerSheetEntries = answerSheetIndexes.map { index ->
                    val sessionKey = QuizRepository.practiceSessionKeyAt(index)
                    val submittedResult = sessionKey?.let { key -> QuizRepository.practiceAnswerResults[key] }
                    val canJump = when {
                        isBatchPractice -> true
                        !QuizRepository.practiceNextRequiresResult -> true
                        submittedResult != null -> true
                        firstRestrictedUnsubmittedIndex == null -> true
                        index <= firstRestrictedUnsubmittedIndex -> true
                        index == QuizRepository.practiceIndex -> true
                        else -> false
                    }
                    val status = when {
                        !canJump -> PracticeAnswerSheetStatus.LOCKED
                        isBatchBeforeSubmit && QuizRepository.isPracticeDraftAnswered(index) -> PracticeAnswerSheetStatus.ANSWERED
                        isBatchBeforeSubmit -> PracticeAnswerSheetStatus.UNANSWERED
                        submittedResult == null -> PracticeAnswerSheetStatus.UNANSWERED
                        !submittedResult.autoScored -> PracticeAnswerSheetStatus.PENDING_REVIEW
                        submittedResult.correct -> PracticeAnswerSheetStatus.CORRECT
                        else -> PracticeAnswerSheetStatus.INCORRECT
                    }
                    PracticeAnswerSheetEntry(
                        index = index,
                        number = if (isBatchPractice) index - answerSheetIndexes.first() + 1 else index + 1,
                        current = index == QuizRepository.practiceIndex,
                        status = status,
                        enabled = canJump
                    )
                }
                PracticeAnswerSheetDialog(
                    entries = answerSheetEntries,
                    batchBeforeSubmit = isBatchBeforeSubmit,
                    batchSubmitted = isBatchSubmitted,
                    batchGroupNumber = batchGroupNumber,
                    batchGroupCount = batchGroupCount,
                    onJump = { index ->
                        cancelPendingPracticeAutoNext()
                        if (isBatchSubmitted && batchReviewWrongOnly && index !in batchWrongIndexes) {
                            batchReviewWrongOnly = false
                        }
                        val sameQuestion = index == QuizRepository.practiceIndex
                        QuizRepository.goToPracticeQuestion(index)
                        showPracticeAnswerSheet = false
                        if (sameQuestion) autoNextScope.launch { screenScrollState.scrollTo(0) }
                    },
                    onDismiss = { showPracticeAnswerSheet = false }
                )
            }
        }

        if (isPracticeComplete) {
            PracticeCompletionCard(
                total = practiceQuestions.size,
                answered = QuizRepository.practiceAnsweredCount(),
                scoredAnswered = QuizRepository.practiceAutoScoredAnsweredCount(),
                correct = QuizRepository.practiceCorrectCount(),
                onRestart = {
                    if (QuizRepository.completePracticeSession()) startPracticeWithSettings()
                },
                onOpenRecords = {
                    if (QuizRepository.completePracticeSession()) onOpenRecords()
                },
                onExit = { QuizRepository.completePracticeSession() }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isReciteMode) Arrangement.End else Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isReciteMode) {
                PracticeAnswerSheetShortcut(
                    onClick = {
                        cancelPendingPracticeAutoNext()
                        showPracticeAnswerSheet = true
                    }
                )
            }
            QuizSessionExitIconButton(
                contentDescription = if (isUnlimitedRandomPractice) "结束练习" else "退出练习",
                onClick = {
                    cancelPendingPracticeAutoNext()
                    showExitPracticeConfirm = true
                }
            )
        }
    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PracticeQuickEditScreen(
    onBack: () -> Unit
) {
    val question = QuizRepository.currentPracticeQuestionForEditing()
    val currentSessionKey = QuizRepository.currentPracticeSessionKey().orEmpty()

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = ShitiDimens.PageHorizontalPadding,
                vertical = ShitiDimens.PageVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Lg)
    ) {
        ShitiHeader(
            kicker = "快速编辑",
            title = "快速编辑题目",
            subtitle = "修正当前练习题后，可直接返回继续刷题。"
        )

        if (question == null) {
            GlassCard { NoticeCard("当前没有可编辑的练习题。") }
            ActionPillButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                text = "返回练习",
                primary = false,
                modifier = Modifier.height(44.dp),
                onClick = onBack
            )
            return
        }

        var questionText by remember(currentSessionKey) { mutableStateOf(question.question) }
        val initialAnswerText = when (question.type) {
            QuestionType.ORDERING -> question.answer.joinToString(" → ")
            QuestionType.SHORT -> question.answer.joinToString("\n\n")
            else -> question.answer.joinToString(" / ")
        }
        var answerText by remember(currentSessionKey) { mutableStateOf(initialAnswerText) }
        var blankAnswerDrafts by remember(currentSessionKey) { mutableStateOf(question.blankAnswers) }
        var clozeItemDrafts by remember(currentSessionKey) { mutableStateOf(question.clozeItems) }
        var subQuestionDrafts by remember(currentSessionKey) { mutableStateOf(question.subQuestions) }
        var analysisText by remember(currentSessionKey) { mutableStateOf(question.analysis) }
        val initialOptions = remember(question) { initialQuickEditOptions(question) }
        var optionDrafts by remember(currentSessionKey) { mutableStateOf(initialOptions) }
        var savedNotice by remember(currentSessionKey) { mutableStateOf("") }
        val isObjective = question.type in setOf(
            QuestionType.SINGLE,
            QuestionType.MULTIPLE,
            QuestionType.INDEFINITE,
            QuestionType.JUDGE,
            QuestionType.WORD_BANK,
            QuestionType.MATCHING,
            QuestionType.ORDERING
        )
        val isStructuredBlank = question.type == QuestionType.BLANK && blankAnswerDrafts.isNotEmpty()
        val detectedBlankCount = MultiBlankSupport.countExplicitBlanks(questionText)

        fun currentQuickEditQuestion(): Question = question.copy(
            question = if (questionText == question.question) questionText else questionText.trim(),
            options = if (isObjective) optionDrafts.map { it.copy(text = it.text.trim()) } else question.options,
            answer = when {
                question.type == QuestionType.CLOZE -> clozeItemDrafts.map { it.answer }
                question.type == QuestionType.READING -> subQuestionDrafts.map { ReadingSupport.encodeSubAnswer(it.answer) }
                question.type == QuestionType.MATCHING && subQuestionDrafts.isNotEmpty() ->
                    subQuestionDrafts.map { it.answer.firstOrNull().orEmpty().trim().uppercase() }
                isStructuredBlank -> MultiBlankSupport.compatibilityAnswer(blankAnswerDrafts)
                answerText == initialAnswerText -> question.answer
                else -> parseQuickEditAnswer(answerText, question.type, optionDrafts)
            },
            blankAnswers = if (isStructuredBlank) blankAnswerDrafts else emptyList(),
            clozeItems = clozeItemDrafts,
            subQuestions = subQuestionDrafts,
            analysis = analysisText.trim()
        )

        GlassCard {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusChip("第 ${question.number.ifBlank { "-" }} 题")
                StatusChip(typeLabel(question.type))
                StatusChip("保留题型")
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = questionText,
                onValueChange = {
                    questionText = it
                    savedNotice = ""
                },
                label = { Text("题干") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default)
            )

            if (question.images.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                NoticeCard("图片题图暂不在快速编辑中修改，保存后会继续保留原题图片。")
            }

            if (isObjective) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "选项",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                optionDrafts.forEachIndexed { index, option ->
                    OutlinedTextField(
                        value = option.text,
                        onValueChange = { value ->
                            optionDrafts = optionDrafts.toMutableList().also { drafts ->
                                drafts[index] = option.copy(text = value)
                            }
                            savedNotice = ""
                        },
                        label = { Text("选项 ${option.key}") },
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ActionPillButton(
                        icon = Icons.Rounded.Add,
                        text = "新增选项",
                        primary = false,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp),
                        fillWidthContent = true,
                        onClick = {
                            nextQuickEditOptionKey(optionDrafts)?.let { key ->
                                optionDrafts = optionDrafts + Option(key = key, text = "")
                                savedNotice = ""
                            }
                        }
                    )
                    ActionPillButton(
                        icon = Icons.Rounded.DeleteOutline,
                        text = "删除最后",
                        primary = false,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp),
                        fillWidthContent = true,
                        enabled = optionDrafts.size > minimumOptionCount(question.type),
                        onClick = {
                            if (optionDrafts.size > minimumOptionCount(question.type)) {
                                optionDrafts = optionDrafts.dropLast(1)
                                savedNotice = ""
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            if (question.type == QuestionType.CLOZE) {
                ClozeAnswerEditor(currentQuickEditQuestion()) { clozeItemDrafts = it.clozeItems; savedNotice = "" }
            } else if (question.type == QuestionType.READING ||
                (question.type == QuestionType.MATCHING && subQuestionDrafts.isNotEmpty())) {
                CompositeSubQuestionsReviewEditor(currentQuickEditQuestion()) { subQuestionDrafts = it.subQuestions; if (question.type == QuestionType.MATCHING) answerText = it.answer.joinToString(" "); savedNotice = "" }
            } else if (isStructuredBlank) {
                MultiBlankAnswerEditor(
                    blankAnswers = blankAnswerDrafts,
                    detectedBlankCount = detectedBlankCount,
                    onChange = {
                        blankAnswerDrafts = it
                        answerText = MultiBlankSupport.compatibilityAnswer(it).firstOrNull().orEmpty()
                        savedNotice = ""
                    },
                    onDisable = {
                        answerText = MultiBlankSupport.compatibilityAnswer(blankAnswerDrafts).firstOrNull().orEmpty()
                        blankAnswerDrafts = emptyList()
                        savedNotice = "已退出多空模式，保存后按旧版整体答案处理。"
                    }
                )
            } else {
                val quickAnswerLabel = when (question.type) {
                    QuestionType.ORDERING -> "排序答案，例如 C→A→D→B"
                    QuestionType.WORD_BANK -> "选词答案，例如 C / A / E"
                    QuestionType.INDEFINITE -> "不定项答案，例如 A / B / C"
                    else -> if (isObjective) "答案，例如 A 或 A/B" else "参考答案"
                }
                OutlinedTextField(
                    value = answerText,
                    onValueChange = {
                        answerText = it
                        savedNotice = ""
                    },
                    label = { Text(quickAnswerLabel) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = when {
                        isObjective -> 1
                        question.type == QuestionType.SHORT -> 6
                        else -> 2
                    },
                    maxLines = if (question.type == QuestionType.SHORT) 16 else Int.MAX_VALUE,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = if (question.type == QuestionType.SHORT) ImeAction.Default else ImeAction.Next
                    )
                )
                if (question.type == QuestionType.BLANK && detectedBlankCount > 1) {
                    Spacer(Modifier.height(8.dp))
                    ActionPillButton(
                        icon = Icons.Rounded.Add,
                        text = "启用多空答案",
                        primary = false,
                        onClick = {
                            blankAnswerDrafts = MultiBlankSupport.initialGroups(questionText, parseQuickEditAnswer(answerText, question.type, emptyList()))
                            savedNotice = "请按题空顺序填写每一空答案。"
                        }
                    )
                }
            }
            if (question.type == QuestionType.MATCHING && subQuestionDrafts.isEmpty()) {
                CompositeSubQuestionsReviewEditor(currentQuickEditQuestion()) { subQuestionDrafts = it.subQuestions; if (question.type == QuestionType.MATCHING) answerText = it.answer.joinToString(" "); savedNotice = "" }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = analysisText,
                onValueChange = {
                    analysisText = it
                    savedNotice = ""
                },
                label = { Text("解析") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default)
            )
            Spacer(Modifier.height(10.dp))
            AiAnalysisFillPanel(
                question = currentQuickEditQuestion(),
                currentAnalysis = analysisText,
                onApplyAnalysis = { value ->
                    analysisText = value
                    savedNotice = "AI 建议解析已写入编辑框，保存后才会更新题库。"
                }
            )

            if (savedNotice.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                NoticeCard(savedNotice)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ActionPillButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                text = "取消",
                primary = false,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                fillWidthContent = true,
                onClick = onBack
            )
            ActionPillButton(
                icon = Icons.Rounded.CheckCircle,
                text = "保存修改",
                primary = questionText.isNotBlank(),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
                fillWidthContent = true,
                enabled = questionText.isNotBlank(),
                onClick = {
                    val hasEmptyOption = isObjective && optionDrafts.any { it.text.trim().isBlank() }
                    if (hasEmptyOption) {
                        savedNotice = "保存失败：选项内容不能为空，请补全或移除空选项。"
                    } else {
                        val updatedQuestion = currentQuickEditQuestion()
                        val validation = validateQuestionEditorDraft(updatedQuestion)
                        if (validation != null) {
                            savedNotice = "保存失败：$validation"
                        } else if (QuizRepository.updateCurrentPracticeQuestion(updatedQuestion)) {
                            savedNotice = "已保存修改；已提交题将在下次练习生效，本次答题结果保持不变。"
                            onBack()
                        } else {
                            savedNotice = "保存失败：修改尚未保存，请检查本地存储并确认当前题仍可编辑后重试。"
                        }
                    }
                }
            )
        }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PracticeSetupPanel(
    modifier: Modifier = Modifier,
    bankName: String,
    scopeSummary: String,
    totalQuestions: Int,
    availableCounts: Map<QuestionType, Int>,
    selectedTypes: Set<QuestionType>,
    selectedQuestionCount: Int,
    selectedQuestionCountMode: String,
    practiceOrderMode: String,
    sequentialStartMode: String,
    sequentialProgressStartNumber: Int,
    sequentialCustomStartNumber: Int,
    sequentialRangeText: String?,
    selectedPracticeMode: String,
    selectedBatchGroupSize: Int,
    selectedBatchGroupSizeMode: String,
    showInlineAnswerSettings: Boolean,
    onSelectPracticeMode: (String) -> Unit,
    onSelectPracticeOrderMode: (String) -> Unit,
    onSelectSequentialStartMode: (String) -> Unit,
    onSelectSequentialCustomStart: (Int) -> Unit,
    onToggleType: (QuestionType) -> Unit,
    onSelectQuestionCount: (Int, String) -> Unit,
    onSelectBatchGroupSize: (Int, String) -> Unit,
    onStartPractice: () -> Unit
) {
    val selectedAvailable = availableCounts.entries.sumOf { (type, count) -> if (type in selectedTypes) count else 0 }
    var showCustomCountDialog by remember { mutableStateOf(false) }
    var customQuestionCountText by remember(selectedAvailable) {
        mutableStateOf(selectedQuestionCount.coerceIn(1, selectedAvailable.coerceAtLeast(1)).toString())
    }
    var showCustomBatchGroupDialog by remember { mutableStateOf(false) }
    var customBatchGroupText by remember(selectedQuestionCount) {
        mutableStateOf(selectedBatchGroupSize.coerceIn(1, selectedQuestionCount.coerceAtLeast(1)).toString())
    }
    var showCustomSequentialStartDialog by remember { mutableStateOf(false) }
    var customSequentialStartText by remember(sequentialCustomStartNumber, selectedAvailable) {
        mutableStateOf(sequentialCustomStartNumber.coerceIn(1, selectedAvailable.coerceAtLeast(1)).toString())
    }

    GlassCard(modifier = modifier) {
        BoxWithConstraints {
            val compactSetupHeader = maxWidth < 440.dp
            if (compactSetupHeader) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = bankName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = scopeSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ActionPillButton(
                        icon = Icons.Rounded.PlayArrow,
                        text = "开始练习",
                        enabled = selectedAvailable > 0,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        fillWidthContent = true,
                        onClick = onStartPractice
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
                            text = bankName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = scopeSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ActionPillButton(
                        icon = Icons.Rounded.PlayArrow,
                        text = "开始练习",
                        enabled = selectedAvailable > 0,
                        modifier = Modifier.heightIn(min = 48.dp),
                        onClick = onStartPractice
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        Text("练习范围", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(7.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionPillButton(
                icon = Icons.Rounded.Shuffle,
                text = "随机抽题",
                primary = practiceOrderMode == QuizRepository.PRACTICE_ORDER_RANDOM,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
                fillWidthContent = true,
                onClick = { onSelectPracticeOrderMode(QuizRepository.PRACTICE_ORDER_RANDOM) }
            )
            ActionPillButton(
                icon = Icons.Rounded.FormatListNumbered,
                text = "顺序刷题",
                primary = practiceOrderMode == QuizRepository.PRACTICE_ORDER_SEQUENTIAL,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
                fillWidthContent = true,
                onClick = { onSelectPracticeOrderMode(QuizRepository.PRACTICE_ORDER_SEQUENTIAL) }
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (practiceOrderMode == QuizRepository.PRACTICE_ORDER_RANDOM) "从已选题型中随机抽题。" else "按当前题库顺序从指定起点取题。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (practiceOrderMode == QuizRepository.PRACTICE_ORDER_SEQUENTIAL) {
            Spacer(Modifier.height(10.dp))
            Text("顺序起点", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionPillButton(
                    icon = Icons.Rounded.PlayArrow,
                    text = "继续上次",
                    primary = sequentialStartMode == QuizRepository.SEQUENTIAL_START_LAST,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    fillWidthContent = true,
                    onClick = { onSelectSequentialStartMode(QuizRepository.SEQUENTIAL_START_LAST) }
                )
                ActionPillButton(
                    icon = Icons.Rounded.FirstPage,
                    text = "从头开始",
                    primary = sequentialStartMode == QuizRepository.SEQUENTIAL_START_FIRST,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    fillWidthContent = true,
                    onClick = { onSelectSequentialStartMode(QuizRepository.SEQUENTIAL_START_FIRST) }
                )
                ActionPillButton(
                    icon = Icons.Rounded.EditNote,
                    text = "自选题号",
                    primary = sequentialStartMode == QuizRepository.SEQUENTIAL_START_CUSTOM,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    fillWidthContent = true,
                    onClick = {
                        customSequentialStartText = sequentialCustomStartNumber.coerceIn(1, selectedAvailable.coerceAtLeast(1)).toString()
                        showCustomSequentialStartDialog = true
                    }
                )
            }
            sequentialRangeText?.let { range ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = range,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        if (showInlineAnswerSettings) {
            Text("答题方式", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionPillButton(
                    icon = Icons.Rounded.Bolt,
                    text = "即时反馈",
                    primary = selectedPracticeMode == QuizRepository.PRACTICE_MODE_INSTANT,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    fillWidthContent = true,
                    onClick = { onSelectPracticeMode(QuizRepository.PRACTICE_MODE_INSTANT) }
                )
                ActionPillButton(
                    icon = Icons.Rounded.Layers,
                    text = "批量做题",
                    primary = selectedPracticeMode == QuizRepository.PRACTICE_MODE_BATCH,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    fillWidthContent = true,
                    onClick = { onSelectPracticeMode(QuizRepository.PRACTICE_MODE_BATCH) }
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (selectedPracticeMode == QuizRepository.PRACTICE_MODE_BATCH) "按每组题数连续做题，提交本组后统一看解析。" else "每题提交后立即查看结果和解析。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (selectedPracticeMode == QuizRepository.PRACTICE_MODE_BATCH) {
                Spacer(Modifier.height(10.dp))
                Text("每组题数", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(7.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    val safeMaxGroupSize = selectedQuestionCount.coerceAtLeast(1)
                    ActionPillButton(
                        icon = Icons.Rounded.Tag,
                        text = "10题",
                        primary = selectedBatchGroupSizeMode == "10",
                        modifier = Modifier.heightIn(min = 48.dp),
                        enabled = safeMaxGroupSize >= 10,
                        onClick = { onSelectBatchGroupSize(10.coerceAtMost(safeMaxGroupSize), "10") }
                    )
                    ActionPillButton(
                        icon = Icons.Rounded.Tag,
                        text = "20题",
                        primary = selectedBatchGroupSizeMode == "20",
                        modifier = Modifier.heightIn(min = 48.dp),
                        enabled = safeMaxGroupSize >= 20,
                        onClick = { onSelectBatchGroupSize(20.coerceAtMost(safeMaxGroupSize), "20") }
                    )
                    ActionPillButton(
                        icon = Icons.Rounded.Tune,
                        text = "自定义",
                        primary = selectedBatchGroupSizeMode == "custom",
                        modifier = Modifier.heightIn(min = 48.dp),
                        onClick = {
                            customBatchGroupText = selectedBatchGroupSize.coerceIn(1, safeMaxGroupSize).toString()
                            showCustomBatchGroupDialog = true
                        }
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "当前每组 ${selectedBatchGroupSize.coerceIn(1, selectedQuestionCount.coerceAtLeast(1))} 题，提交本组后再进入下一组。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(10.dp))
        }
        Text("题型", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        val visibleTypes = practiceTypeOrder.filter { (availableCounts[it] ?: 0) > 0 }
        val objectiveVisibleTypes = visibleTypes.filter { it in QuizRepository.objectiveQuestionTypes() }
        if (visibleTypes.size == objectiveVisibleTypes.size && visibleTypes.size in 2..3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                visibleTypes.forEach { type ->
                    ActionPillButton(
                        icon = Icons.Rounded.CheckCircle,
                        text = "${compactTypeLabel(type)} ${availableCounts[type] ?: 0}",
                        primary = type in selectedTypes,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        fillWidthContent = true,
                        onClick = { onToggleType(type) }
                    )
                }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                visibleTypes.forEach { type ->
                    ActionPillButton(
                        icon = Icons.Rounded.CheckCircle,
                        text = "${compactTypeLabel(type)} ${availableCounts[type] ?: 0}",
                        primary = type in selectedTypes,
                        modifier = Modifier.heightIn(min = 48.dp),
                        onClick = { onToggleType(type) }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("题量", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = "可用 $selectedAvailable 题",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        if (selectedAvailable > 0) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                val safeAvailable = selectedAvailable
                val halfCount = (safeAvailable / 2).coerceAtLeast(1)
                ActionPillButton(
                    icon = Icons.Rounded.Tune,
                    text = "自定义",
                    primary = selectedQuestionCountMode == "custom",
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = {
                        customQuestionCountText = selectedQuestionCount.coerceIn(1, safeAvailable).toString()
                        showCustomCountDialog = true
                    }
                )
                buildList {
                    if (safeAvailable >= 50) add(Triple(50, "50 题", "50"))
                    if (safeAvailable >= 100) add(Triple(100, "100 题", "100"))
                    if (safeAvailable > 1) add(Triple(halfCount, "一半 $halfCount 题", "half"))
                    add(Triple(safeAvailable, "全部 $safeAvailable 题", "all"))
                }
                    .distinctBy { it.first }
                    .forEach { (count, label, mode) ->
                        ActionPillButton(
                            icon = Icons.Rounded.Tag,
                            text = label,
                            primary = selectedQuestionCountMode == mode,
                            modifier = Modifier.heightIn(min = 48.dp),
                            onClick = { onSelectQuestionCount(count, mode) }
                        )
                    }
            }
        }
        if (selectedAvailable <= 0) {
            Spacer(Modifier.height(10.dp))
            val emptyTip = if (totalQuestions > 0) {
                "当前筛选范围内没有可练习题目。若题目已被斩题，可到题库详情的斩题本恢复后继续练习。"
            } else {
                "当前筛选没有可练习题目，请至少选择一种有题目的题型。"
            }
            NoticeCard(emptyTip, warning = true)
        }
    }

    if (showCustomSequentialStartDialog) {
        CustomQuestionCountDialog(
            title = "自选顺序起点",
            value = customSequentialStartText,
            maxCount = selectedAvailable.coerceAtLeast(1),
            onValueChange = { customSequentialStartText = it },
            onDismiss = { showCustomSequentialStartDialog = false },
            onConfirm = { startNumber ->
                onSelectSequentialCustomStart(startNumber)
                showCustomSequentialStartDialog = false
            }
        )
    }
    if (showCustomCountDialog) {
        CustomQuestionCountDialog(
            title = "自定义练习题量",
            value = customQuestionCountText,
            maxCount = selectedAvailable.coerceAtLeast(1),
            onValueChange = { customQuestionCountText = it },
            onDismiss = { showCustomCountDialog = false },
            onConfirm = { count ->
                onSelectQuestionCount(count, "custom")
                showCustomCountDialog = false
            }
        )
    }
    if (showCustomBatchGroupDialog) {
        CustomQuestionCountDialog(
            title = "自定义每组题数",
            value = customBatchGroupText,
            maxCount = selectedQuestionCount.coerceAtLeast(1),
            onValueChange = { customBatchGroupText = it },
            onDismiss = { showCustomBatchGroupDialog = false },
            onConfirm = { count ->
                onSelectBatchGroupSize(count, "custom")
                showCustomBatchGroupDialog = false
            }
        )
    }
}

@Composable
private fun FavoriteQuestionIconButton(
    favorited: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val starScale by animateFloatAsState(
        targetValue = if (favorited) 1.14f else 1f,
        animationSpec = if (QuizRepository.cardAnimationEnabled) {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        } else {
            tween(0)
        },
        label = "favorite_star_scale"
    )
    Box(
        modifier = Modifier
            .size(44.dp)
            .shitiPressScale(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.size(36.dp),
            shape = CircleShape,
            color = if (favorited) ShitiColors.IconBadgeWarm else ShitiColors.CardInnerSurface,
            border = BorderStroke(
                ShitiDimens.Hairline,
                if (favorited) ShitiColors.StateWarning.copy(alpha = 0.35f) else ShitiColors.LineSoft
            )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (favorited) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (favorited) "取消收藏当前题目" else "收藏当前题目",
                    tint = if (favorited) ShitiColors.StateWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer {
                            scaleX = starScale
                            scaleY = starScale
                        }
                )
            }
        }
    }
}

@Composable
private fun Modifier.practiceNoRipplePillClick(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier {
    val shape = RoundedCornerShape(ShitiRadius.Pill)
    return this
        .clip(shape)
        .clickable(
            enabled = enabled,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        )
}

@Composable
private fun PracticeCompletionCard(
    total: Int,
    answered: Int,
    scoredAnswered: Int,
    correct: Int,
    onRestart: () -> Unit,
    onOpenRecords: () -> Unit,
    onExit: () -> Unit
) {
    val accuracyPercent = if (scoredAnswered > 0) correct * 100 / scoredAnswered else 0
    val ringFraction = if (scoredAnswered > 0) correct.toFloat() / scoredAnswered.toFloat() else 0f
    val encouragement = when {
        scoredAnswered == 0 -> "已完成本轮全部作答，可继续查看记录。"
        accuracyPercent >= 85 -> "发挥非常出色，继续保持好状态！"
        accuracyPercent >= 60 -> "稳步推进中，复盘错题会提升更快。"
        else -> "先巩固核心知识点，再来一轮会更顺。"
    }
    val ringColor = when {
        scoredAnswered == 0 -> Color.White.copy(alpha = 0.72f)
        accuracyPercent >= 80 -> Color(0xFF7CE8B5)
        accuracyPercent >= 60 -> Color.White
        else -> Color(0xFFFFD17D)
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
                            text = "练习结算",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShitiColors.HeroTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "本轮练习完成",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ShitiColors.HeroTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = encouragement,
                        style = MaterialTheme.typography.bodySmall,
                        color = ShitiColors.HeroTextSecondary
                    )
                }
                ShitiScoreRing(
                    fraction = ringFraction,
                    centerValue = if (scoredAnswered > 0) "$accuracyPercent%" else "—",
                    centerLabel = if (scoredAnswered > 0) "正确率" else "未判分",
                    size = 90.dp,
                    strokeWidth = 8.dp,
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
                    "已提交" to "$answered / $total",
                    "答对" to "$correct",
                    "判分题数" to "$scoredAnswered"
                ).forEach { (label, valText) ->
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(ShitiRadius.Md),
                        color = ShitiColors.CardInnerSurface,
                        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = valText,
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = ShitiColors.TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            ActionPillButton(
                icon = Icons.Rounded.RestartAlt, text = "再练一组",
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                fillWidthContent = true, onClick = onRestart
            )
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = onOpenRecords) { Text("查看记录") }
                TextButton(onClick = onExit) { Text("返回设置") }
            }
        }
    }
}


private fun practiceOptionResultStyle(
    optionKey: String,
    correctAnswers: List<String>,
    result: QuestionCheckResult?,
    revealAnswer: Boolean = false
): QuizOptionResultStyle {
    if (result == null && !revealAnswer) return QuizOptionResultStyle.Neutral
    val normalizedKey = optionKey.trim().uppercase()
    val isCorrectAnswer = correctAnswers.any { it.trim().uppercase() == normalizedKey }
    val isUserSelected = result?.userAnswer.orEmpty().any { it.trim().uppercase() == normalizedKey }
    return when {
        isCorrectAnswer -> QuizOptionResultStyle.Correct
        isUserSelected -> QuizOptionResultStyle.Wrong
        else -> QuizOptionResultStyle.Neutral
    }
}

@Composable
private fun SubjectiveAnswerEditor(
    type: QuestionType,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit
) {
    val isShortAnswer = type == QuestionType.SHORT
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = if (isShortAnswer) 132.dp else 58.dp),
            label = { Text(if (isShortAnswer) "你的作答" else "你的答案") },
            placeholder = { Text(if (isShortAnswer) "写下你的作答，提交后对照参考答案。" else "请输入填空内容") },
            singleLine = !isShortAnswer,
            minLines = if (isShortAnswer) 4 else 1,
            maxLines = if (isShortAnswer) 8 else 1,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = if (isShortAnswer) ImeAction.Default else ImeAction.Done
            )
        )
        Text(
            text = if (isShortAnswer) "简答题提交后只展示参考答案和解析，不自动判分。" else "填空题提交后会与参考答案自动比对。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SubjectiveSubmittedCapsule(label: String = "已提交作答") {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = label
            if (QuizRepository.screenReaderAssistEnabled) liveRegion = LiveRegionMode.Polite
        },
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = ShitiColors.BrandPrimarySoft.copy(alpha = if (ShitiColors.isDarkMode) 0.82f else 0.72f),
        border = BorderStroke(ShitiDimens.Hairline, accent.copy(alpha = 0.34f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.EditNote,
                contentDescription = label,
                modifier = Modifier.size(15.dp),
                tint = accent
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
        }
    }
}

@Composable
private fun AnswerResultCapsule(
    correct: Boolean,
    scoreFraction: Double = if (correct) 1.0 else 0.0
) {
    val partial = !correct && scoreFraction > 0.0
    val accent = when {
        correct -> ShitiColors.StateSuccess
        partial -> ShitiColors.TextWarning
        else -> ShitiColors.StateDanger
    }
    val background = when {
        correct -> ShitiColors.StateSuccessSoft
        partial -> ShitiColors.StateWarningSoft
        else -> ShitiColors.StateDangerSoft
    }
    val text = when {
        correct -> "回答正确"
        partial -> "部分答对 · ${(scoreFraction * 100).toInt()}%"
        else -> "回答错误"
    }
    Surface(
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = text
            if (QuizRepository.screenReaderAssistEnabled) liveRegion = LiveRegionMode.Polite
        },
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = background.copy(alpha = if (ShitiColors.isDarkMode) 0.9f else 0.76f),
        border = BorderStroke(ShitiDimens.Hairline, accent.copy(alpha = 0.42f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (correct) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = text,
                    modifier = Modifier.size(15.dp),
                    tint = accent
                )
            } else if (partial) {
                Text(
                    text = "◐",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            } else {
                Text(
                    text = "×",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }
            Spacer(Modifier.width(5.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = accent
            )
        }
    }
}

@Composable
private fun PracticeProgressCard(
    total: Int,
    answered: Int,
    scoredAnswered: Int,
    correct: Int,
    batchBeforeSubmit: Boolean,
    batchSubmitted: Boolean,
    batchGroupNumber: Int,
    batchGroupCount: Int,
    wrongCount: Int,
    wrongOnly: Boolean,
    expanded: Boolean,
    reciteMode: Boolean = false,
    reciteIndex: Int = 0,
    onToggleWrongOnly: (() -> Unit)?,
    onToggle: () -> Unit
) {
    val accuracy = if (scoredAnswered == 0) 0 else correct * 100 / scoredAnswered
    val motionEnabled = QuizRepository.cardAnimationEnabled
    AnimatedVisibility(
        visible = expanded,
        enter = if (motionEnabled) fadeIn(tween(ShitiMotion.OptionColorMillis)) + expandVertically(tween(ShitiMotion.ExpandMillis, easing = ShitiMotion.EaseOut)) else EnterTransition.None,
        exit = if (motionEnabled) fadeOut(tween(ShitiMotion.PageFadeOutMillis)) + shrinkVertically(tween(ShitiMotion.OptionColorMillis)) else ExitTransition.None
    ) {
        GlassCard {
            val title = when {
                reciteMode -> "背题进度"
                batchSubmitted -> "批量复盘 · 第 $batchGroupNumber / $batchGroupCount 组"
                batchBeforeSubmit -> "批量做题 · 第 $batchGroupNumber / $batchGroupCount 组"
                else -> "练习统计"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title, modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold
                )
                PracticePanelCapsule(text = "收起", onClick = onToggle)
            }
            val detail = when {
                reciteMode -> "当前第 ${reciteIndex.coerceIn(1, total.coerceAtLeast(1))} / $total 题"
                batchBeforeSubmit -> "本组已答 $answered / $total 题"
                scoredAnswered == 0 -> "已提交 $answered 题 · 暂无可计算的正确率"
                else -> "已提交 $answered / $total 题 · 判分 $scoredAnswered 题 · 正确率 $accuracy%"
            }
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (onToggleWrongOnly != null) {
                Spacer(Modifier.height(4.dp))
                PracticePanelCapsule(
                    text = if (wrongOnly) "看全部" else "只看错题",
                    enabled = wrongCount > 0,
                    onClick = onToggleWrongOnly
                )
            }
        }
    }
}

@Composable
private fun PracticePanelCapsule(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .defaultMinSize(minHeight = 32.dp)
            .practiceNoRipplePillClick(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = if (enabled) ShitiColors.CardWhite86 else ShitiColors.CardMuted,
        border = BorderStroke(ShitiDimens.Hairline, if (enabled) ShitiColors.LineStrong else ShitiColors.LineSoft)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else ShitiColors.TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun PracticeAnswerSheetShortcut(
    onClick: () -> Unit
) {
    val shadowModifier = if (!ShitiColors.isDarkMode) {
        Modifier.shadow(
            elevation = 1.5.dp,
            shape = CircleShape,
            clip = false,
            ambientColor = ShitiColors.CardShadow.copy(alpha = 0.08f),
            spotColor = ShitiColors.CardShadow.copy(alpha = 0.12f)
        )
    } else {
        Modifier
    }
    Surface(
        modifier = Modifier
            .size(46.dp)
            .then(shadowModifier)
            .semantics { contentDescription = "打开答题卡" }
            .practiceNoRipplePillClick(onClick = onClick),
        shape = CircleShape,
        color = ShitiColors.CardSoft,
        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineStrong)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ListAlt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun Modifier.questionSwipeNavigation(
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit
): Modifier {
    val thresholdPx = with(LocalDensity.current) { 62.dp.toPx() }
    val maxOffsetPx = with(LocalDensity.current) { 34.dp.toPx() }
    val swipeOffset = remember { Animatable(0f) }
    val swipeScope = rememberCoroutineScope()
    var dragAmount by remember { mutableStateOf(0f) }
    val dragState = rememberDraggableState { dragDelta ->
        dragAmount += dragDelta
        val visualOffset = (dragAmount * 0.42f).coerceIn(-maxOffsetPx, maxOffsetPx)
        swipeScope.launch { swipeOffset.snapTo(visualOffset) }
    }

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
            alpha = 1f - offsetFraction * 0.05f
        }
        .draggable(
            state = dragState,
            orientation = Orientation.Horizontal,
            onDragStarted = {
                dragAmount = 0f
                swipeScope.launch { swipeOffset.stop() }
            },
            onDragStopped = {
                when {
                    dragAmount <= -thresholdPx -> onSwipeLeft()
                    dragAmount >= thresholdPx -> onSwipeRight()
                }
                dragAmount = 0f
                resetSwipeOffset()
            }
        )
}


private enum class PracticeAnswerSheetStatus {
    UNANSWERED,
    ANSWERED,
    CORRECT,
    INCORRECT,
    PENDING_REVIEW,
    LOCKED
}

private data class PracticeAnswerSheetEntry(
    val index: Int,
    val number: Int,
    val current: Boolean,
    val status: PracticeAnswerSheetStatus,
    val enabled: Boolean
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PracticeAnswerSheetDialog(
    entries: List<PracticeAnswerSheetEntry>,
    batchBeforeSubmit: Boolean,
    batchSubmitted: Boolean,
    batchGroupNumber: Int,
    batchGroupCount: Int,
    onJump: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val answeredCount = entries.count {
        it.status == PracticeAnswerSheetStatus.ANSWERED ||
            it.status == PracticeAnswerSheetStatus.CORRECT ||
            it.status == PracticeAnswerSheetStatus.INCORRECT ||
            it.status == PracticeAnswerSheetStatus.PENDING_REVIEW
    }
    val correctCount = entries.count { it.status == PracticeAnswerSheetStatus.CORRECT }
    val incorrectCount = entries.count { it.status == PracticeAnswerSheetStatus.INCORRECT }
    val pendingCount = entries.count { it.status == PracticeAnswerSheetStatus.PENDING_REVIEW }
    val lockedCount = entries.count { it.status == PracticeAnswerSheetStatus.LOCKED }
    val title = when {
        batchBeforeSubmit -> "第 $batchGroupNumber / $batchGroupCount 组答题卡"
        batchSubmitted -> "第 $batchGroupNumber / $batchGroupCount 组复盘答题卡"
        else -> "练习答题卡"
    }
    val summary = if (batchBeforeSubmit) {
        "已答 $answeredCount / ${entries.size}"
    } else {
        buildString {
            append("已提交 $answeredCount / ${entries.size} · 正确 $correctCount · 错误 $incorrectCount")
            if (pendingCount > 0) append(" · 待自评 $pendingCount")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    PracticeAnswerSheetLegendChip(text = "当前", current = true)
                    if (batchBeforeSubmit) {
                        PracticeAnswerSheetLegendChip(text = "已答", status = PracticeAnswerSheetStatus.ANSWERED)
                        PracticeAnswerSheetLegendChip(text = "未答", status = PracticeAnswerSheetStatus.UNANSWERED)
                    } else {
                        PracticeAnswerSheetLegendChip(text = "正确", status = PracticeAnswerSheetStatus.CORRECT)
                        PracticeAnswerSheetLegendChip(text = "错误", status = PracticeAnswerSheetStatus.INCORRECT)
                        if (pendingCount > 0) {
                            PracticeAnswerSheetLegendChip(text = "待自评", status = PracticeAnswerSheetStatus.PENDING_REVIEW)
                        }
                        PracticeAnswerSheetLegendChip(text = "未答", status = PracticeAnswerSheetStatus.UNANSWERED)
                    }
                    if (lockedCount > 0) {
                        PracticeAnswerSheetLegendChip(text = "锁定", status = PracticeAnswerSheetStatus.LOCKED)
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    entries.chunked(5).forEach { rowEntries ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            rowEntries.forEach { entry ->
                                PracticeAnswerSheetNumberChip(
                                    entry = entry,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onJump(entry.index) }
                                )
                            }
                            repeat(5 - rowEntries.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (lockedCount > 0) {
                    Text(
                        text = "已开启顺序练习限制，灰色题号暂不可跳转。",
                        style = MaterialTheme.typography.labelSmall,
                        color = ShitiColors.TextSecondary
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun PracticeAnswerSheetLegendChip(
    text: String,
    current: Boolean = false,
    status: PracticeAnswerSheetStatus = PracticeAnswerSheetStatus.UNANSWERED
) {
    val background = when {
        current -> ShitiColors.BrandPrimarySoft
        status == PracticeAnswerSheetStatus.CORRECT -> ShitiColors.StateSuccessSoft
        status == PracticeAnswerSheetStatus.INCORRECT -> ShitiColors.StateDangerSoft
        status == PracticeAnswerSheetStatus.PENDING_REVIEW -> ShitiColors.StateWarningSoft
        status == PracticeAnswerSheetStatus.ANSWERED -> ShitiColors.CardWhite86
        else -> ShitiColors.CardMuted
    }
    val borderColor = when {
        current -> ShitiColors.LineSelected
        status == PracticeAnswerSheetStatus.CORRECT -> ShitiColors.StateSuccess
        status == PracticeAnswerSheetStatus.INCORRECT -> ShitiColors.StateDanger
        status == PracticeAnswerSheetStatus.PENDING_REVIEW -> ShitiColors.StateWarning
        status == PracticeAnswerSheetStatus.ANSWERED -> ShitiColors.LineStrong
        else -> ShitiColors.LineSoft
    }
    val textColor = when {
        current -> MaterialTheme.colorScheme.primary
        status == PracticeAnswerSheetStatus.CORRECT -> ShitiColors.StateSuccess
        status == PracticeAnswerSheetStatus.INCORRECT -> ShitiColors.StateDanger
        status == PracticeAnswerSheetStatus.PENDING_REVIEW -> ShitiColors.TextWarning
        status == PracticeAnswerSheetStatus.LOCKED -> ShitiColors.TextTertiary
        else -> ShitiColors.TextSecondary
    }
    Surface(
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = background,
        border = BorderStroke(ShitiDimens.Hairline, borderColor)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
private fun PracticeAnswerSheetNumberChip(
    entry: PracticeAnswerSheetEntry,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val background = when {
        entry.current -> ShitiColors.BrandPrimarySoft
        entry.status == PracticeAnswerSheetStatus.CORRECT -> ShitiColors.StateSuccessSoft
        entry.status == PracticeAnswerSheetStatus.INCORRECT -> ShitiColors.StateDangerSoft
        entry.status == PracticeAnswerSheetStatus.PENDING_REVIEW -> ShitiColors.StateWarningSoft
        entry.status == PracticeAnswerSheetStatus.ANSWERED -> ShitiColors.CardWhite86
        else -> ShitiColors.CardMuted
    }
    val borderColor = when {
        entry.current -> ShitiColors.LineSelected
        entry.status == PracticeAnswerSheetStatus.CORRECT -> ShitiColors.StateSuccess
        entry.status == PracticeAnswerSheetStatus.INCORRECT -> ShitiColors.StateDanger
        entry.status == PracticeAnswerSheetStatus.PENDING_REVIEW -> ShitiColors.StateWarning
        entry.status == PracticeAnswerSheetStatus.ANSWERED -> ShitiColors.LineStrong
        else -> ShitiColors.LineSoft
    }
    val textColor = when {
        entry.current -> MaterialTheme.colorScheme.primary
        entry.status == PracticeAnswerSheetStatus.CORRECT -> ShitiColors.StateSuccess
        entry.status == PracticeAnswerSheetStatus.INCORRECT -> ShitiColors.StateDanger
        entry.status == PracticeAnswerSheetStatus.PENDING_REVIEW -> ShitiColors.TextWarning
        entry.status == PracticeAnswerSheetStatus.LOCKED -> ShitiColors.TextTertiary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val stateLabel = when (entry.status) {
        PracticeAnswerSheetStatus.UNANSWERED -> "未答"
        PracticeAnswerSheetStatus.ANSWERED -> "已答"
        PracticeAnswerSheetStatus.CORRECT -> "正确"
        PracticeAnswerSheetStatus.INCORRECT -> "错误"
        PracticeAnswerSheetStatus.PENDING_REVIEW -> "待自评"
        PracticeAnswerSheetStatus.LOCKED -> "暂不可跳转"
    }
    val description = buildString {
        append("第 ${entry.number} 题，")
        if (entry.current) append("当前题，")
        append(stateLabel)
    }
    Surface(
        modifier = modifier
            .heightIn(min = 40.dp)
            .alpha(if (entry.enabled) 1f else 0.56f)
            .semantics { contentDescription = description }
            .practiceNoRipplePillClick(enabled = entry.enabled, onClick = onClick),
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = background,
        border = BorderStroke(ShitiDimens.Hairline, borderColor)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = entry.number.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = textColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun UnsubmittedPracticeConfirmDialog(
    unansweredCount: Int,
    onDismiss: () -> Unit,
    onReturnToAnswer: () -> Unit,
    onComplete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("还有 $unansweredCount 题未提交") },
        text = { Text("可以返回补答，或将未提交题按未作答处理后完成练习。") },
        confirmButton = {
            TextButton(onClick = onComplete) {
                Text("按未作答处理并完成")
            }
        },
        dismissButton = {
            TextButton(onClick = onReturnToAnswer) {
                Text("返回补答")
            }
        }
    )
}

@Composable
private fun BatchSubmitConfirmDialog(
    unansweredCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("提交本组？") },
        text = {
            Text(
                text = if (unansweredCount > 0) {
                    "还有 $unansweredCount 题未作答，提交后会按错误处理。确定仍然提交吗？"
                } else {
                    "提交后将统一判分，并进入解析复盘。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("提交") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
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

internal fun normalizeVisiblePracticeCountMode(mode: String, availableCount: Int): String {
    return when {
        mode == "50" && availableCount >= 50 -> "50"
        mode == "100" && availableCount >= 100 -> "100"
        mode == "half" -> "half"
        mode == "all" -> "all"
        else -> "custom"
    }
}

internal data class PracticeQuestionCountInitializationKey(
    val practiceScopeKey: String,
    val initialAvailableCount: Int,
    val rememberSettingsEnabled: Boolean
)

internal fun practiceQuestionCountInitializationKey(
    practiceScopeKey: String,
    initialAvailableCount: Int,
    rememberSettingsEnabled: Boolean,
    @Suppress("UNUSED_PARAMETER") preferredMode: String
): PracticeQuestionCountInitializationKey {
    return PracticeQuestionCountInitializationKey(
        practiceScopeKey = practiceScopeKey,
        initialAvailableCount = initialAvailableCount,
        rememberSettingsEnabled = rememberSettingsEnabled
    )
}

internal fun resolvePracticeQuestionCount(
    mode: String,
    customCount: Int,
    availableCount: Int
): Int {
    val safeAvailable = availableCount.coerceAtLeast(1)
    return when (mode) {
        "50" -> 50.coerceAtMost(safeAvailable)
        "100" -> 100.coerceAtMost(safeAvailable)
        "half" -> (safeAvailable / 2).coerceAtLeast(1)
        "all" -> safeAvailable
        else -> customCount.coerceIn(1, safeAvailable)
    }
}

internal fun practiceQuestionHasUsableReferenceAnswer(question: Question): Boolean {
    return when (question.type) {
        QuestionType.CLOZE -> ClozeSupport.hasCompleteReference(question)
        QuestionType.WORD_BANK -> WordBankSupport.hasCompleteReference(question)
        QuestionType.MATCHING -> MatchingSupport.hasCompleteReference(question)
        QuestionType.ORDERING -> OrderingSupport.hasCompleteReference(question)
        QuestionType.READING -> ReadingSupport.hasCompleteAutoReference(question)
        QuestionType.BLANK -> {
            val explicitCount = MultiBlankSupport.countExplicitBlanks(question.question)
            if (MultiBlankSupport.hasStructuredAnswers(question)) {
                val expectedCount = explicitCount.takeIf { it > 0 } ?: question.blankAnswers.size
                expectedCount > 0 && question.blankAnswers.size == expectedCount &&
                    question.blankAnswers.all { group -> group.any(String::isNotBlank) }
            } else if (explicitCount > 1) {
                val positionalAnswers = when {
                    question.answer.size == explicitCount -> question.answer
                    question.answer.size == 1 -> MultiBlankSupport.splitReliableParts(question.answer.single(), explicitCount)
                    else -> null
                }
                positionalAnswers?.size == explicitCount && positionalAnswers.all(String::isNotBlank)
            } else {
                question.answer.any(String::isNotBlank)
            }
        }
        else -> question.answer.any { it.isNotBlank() }
    }
}

internal fun practiceTemporaryAiReferenceAnswer(
    question: Question,
    analysis: AiSingleQuestionAnalysis
): List<String> {
    if (analysis.questionId != question.id || analysis.needsReview ||
        analysis.confidence.trim().uppercase() !in setOf("HIGH", "MEDIUM") ||
        practiceTemporaryAiContextIssue(question) != null) return emptyList()
    val raw = analysis.suggestedAnswer.trim()
    if (raw.isBlank() || raw.equals("无法判断", ignoreCase = true)) return emptyList()
    return when (question.type) {
        QuestionType.SINGLE -> {
            if (!validTemporaryAnswerOptions(question.options)) return emptyList()
            val parsed = AnswerTokenParser.parseSlotAnswers(raw, question.options.map { it.key }).distinct()
            parsed.takeIf { it.size == 1 } ?: emptyList()
        }
        QuestionType.MULTIPLE,
        QuestionType.INDEFINITE -> if (validTemporaryAnswerOptions(question.options)) {
            AnswerTokenParser.parseSlotAnswers(raw, question.options.map { it.key }).distinct()
        } else emptyList()
        QuestionType.WORD_BANK -> parseSlotAnswerSequence(raw, question.options.map { it.key })
            .takeIf { it.size == WordBankSupport.slotCount(question) }.orEmpty()
        QuestionType.MATCHING -> parseSlotAnswerSequence(raw, question.options.map { it.key })
            .takeIf { it.size == MatchingSupport.itemCount(question) }.orEmpty()
        QuestionType.ORDERING -> AnswerTokenParser.parseSlotAnswers(raw, question.options.map { it.key })
            .takeIf { it.size >= 2 && it.distinct().size == it.size }.orEmpty()
        QuestionType.JUDGE -> {
            AnswerTokenParser.parseJudgeAnswer(raw).takeIf { it.size == 1 }
                ?: emptyList()
        }
        QuestionType.CLOZE -> {
            val items = question.clozeItems
            if (items.isEmpty() || items.any { item -> !validTemporaryAnswerOptions(item.options) }) emptyList()
            else AnswerTokenParser.parseSlotAnswers(raw, items.flatMap { it.options }.map { it.key }.distinct())
                .takeIf { answers ->
                    answers.size == items.size && items.withIndex().all { (index, item) ->
                        item.options.any { it.key.equals(answers[index], ignoreCase = true) }
                    }
                }.orEmpty()
        }
        QuestionType.READING -> parsePracticeReadingTemporaryReference(question, raw)
        // 结构化多空答案可能暂时只有 [emptyList()]。AI 此时仍可返回整段参考答案，
        // 按题干空位拆开后交给 AnswerEvaluator 的临时逐空比较路径，不能静默丢弃结果。
        QuestionType.BLANK -> {
            val count = MultiBlankSupport.countExplicitBlanks(question.question).takeIf { it > 0 }
                ?: question.blankAnswers.size
            if (count > 1) MultiBlankSupport.splitReliableParts(raw, count).orEmpty() else listOf(raw)
        }
        QuestionType.SHORT -> listOf(raw)
    }
}

internal fun practiceTemporaryAiContextIssue(question: Question): String? {
    val texts = buildList {
        add(question.question)
        add(question.analysis)
        addAll(question.answer)
        addAll(question.blankAnswers.flatten())
        question.options.forEach { add(it.text) }
        question.clozeItems.forEach { item ->
            add(item.answer)
            add(item.analysis)
            item.options.forEach { add(it.text) }
        }
        question.subQuestions.forEach { sub ->
            add(sub.question)
            add(sub.analysis)
            addAll(sub.answer)
            addAll(sub.blankAnswers.flatten())
            sub.options.forEach { add(it.text) }
        }
    }
    val imageReference = Regex("""<img\b|!\[[^\]]*]\(\s*[^)]+\)""", RegexOption.IGNORE_CASE)
    return when {
        question.images.isNotEmpty() -> "题目包含图片，当前 AI 不能读取图片内容。请补充图片中的文字和条件。"
        texts.any { QuestionImageMarker.contains(it) || imageReference.containsMatchIn(it) } ->
            "题目文字中含有图片引用，当前 AI 不能读取图片内容。请补充图片中的文字和条件。"
        else -> null
    }
}

private fun validTemporaryAnswerOptions(options: List<Option>): Boolean {
    val keys = options.map { it.key.trim().uppercase() }
    return keys.size >= 2 && keys.distinct().size == keys.size &&
        keys.all { it.matches(Regex("[A-Z]")) } && options.all { it.text.isNotBlank() }
}

private fun parsePracticeReadingTemporaryReference(question: Question, raw: String): List<String> {
    if (question.subQuestions.isEmpty() || question.subQuestions.size > 64) return emptyList()
    val answers = parseStrictTemporaryAnswerArray(raw) ?: return emptyList()
    if (answers.size != question.subQuestions.size) return emptyList()
    val supportedSubTypes = setOf(
        QuestionType.SINGLE,
        QuestionType.MULTIPLE,
        QuestionType.INDEFINITE,
        QuestionType.JUDGE,
        QuestionType.ORDERING
    )
    if (question.subQuestions.any { sub ->
            val validOptions = (sub.type == QuestionType.JUDGE && sub.options.isEmpty()) ||
                validTemporaryAnswerOptions(sub.options)
            sub.type !in supportedSubTypes || sub.question.isBlank() || !validOptions
        }) return emptyList()
    return answers.takeIf {
        AnswerEvaluator.evaluate(question, emptyList(), temporaryReferenceAnswer = it).autoScored
    }.orEmpty()
}

private fun parseStrictTemporaryAnswerArray(raw: String): List<String>? = runCatching {
    // JSONTokener also accepts JavaScript extensions (single quotes, unquoted values,
    // trailing commas). Temporary grading requires a complete JSON string array.
    val jsonString = """"(?:[^"\\\x00-\x1f]|\\(?:["\\/bfnrt]|u[0-9a-fA-F]{4}))*""""
    if (!Regex("""\[\s*$jsonString(?:\s*,\s*$jsonString)*\s*]""").matches(raw)) return null
    val tokenizer = JSONTokener(raw)
    val value = tokenizer.nextValue() as? JSONArray ?: return null
    if (tokenizer.nextClean() != '\u0000' || value.length() !in 1..64) return null
    List(value.length()) { index ->
        val item = value.opt(index) as? String ?: return null
        item.takeIf(String::isNotBlank) ?: return null
    }
}.getOrNull()

private fun practiceTemporaryAiReferenceDisplayAnswer(
    question: Question,
    analysis: AiSingleQuestionAnalysis,
    parsedReference: List<String>
): String {
    val raw = analysis.suggestedAnswer.trim()
    return when (question.type) {
        QuestionType.SINGLE,
        QuestionType.MULTIPLE,
        QuestionType.INDEFINITE,
        QuestionType.WORD_BANK,
        QuestionType.MATCHING -> parsedReference.joinToString(" / ")
        QuestionType.CLOZE -> question.clozeItems.mapIndexed { index, item ->
            "第${item.number}空：${parsedReference.getOrNull(index).orEmpty()}"
        }.joinToString("；")
        QuestionType.READING -> question.subQuestions.mapIndexed { index, sub ->
            "第${sub.number.ifBlank { (index + 1).toString() }}小题：${parsedReference.getOrNull(index).orEmpty()}"
        }.joinToString("；")
        QuestionType.ORDERING -> parsedReference.joinToString(" → ")
        QuestionType.JUDGE -> parsedReference.joinToString(" / ") { value ->
            when (value.trim().uppercase()) {
                "A", "正确", "对", "是", "TRUE", "T", "√" -> "正确"
                "B", "错误", "错", "否", "FALSE", "F", "×", "X" -> "错误"
                else -> value
            }
        }
        else -> raw.ifBlank { parsedReference.joinToString(" / ") }
    }
}

@Composable
private fun MissingAnswerAiReferenceCard(state: MissingAnswerAiReferenceState) {
    val isWarning = state.status == MissingAnswerAiReferenceStatus.REVIEW || state.status == MissingAnswerAiReferenceStatus.ERROR
    val title = when (state.status) {
        MissingAnswerAiReferenceStatus.IDLE -> "AI 临时参考答案"
        MissingAnswerAiReferenceStatus.LOADING -> "正在获取 AI 临时参考答案"
        MissingAnswerAiReferenceStatus.READY -> "已采用 AI 临时参考答案"
        MissingAnswerAiReferenceStatus.REVIEW -> "AI 结果需要人工确认"
        MissingAnswerAiReferenceStatus.ERROR -> "AI 临时参考不可用"
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = listOf(title, state.displayAnswer, state.message).filter { it.isNotBlank() }.joinToString("。")
                if (QuizRepository.screenReaderAssistEnabled) liveRegion = LiveRegionMode.Polite
            },
        shape = RoundedCornerShape(16.dp),
        color = if (isWarning) ShitiColors.StateDangerSoft.copy(alpha = 0.45f) else ShitiColors.BrandPrimarySoft.copy(alpha = 0.5f),
        border = BorderStroke(
            ShitiDimens.Hairline,
            if (isWarning) ShitiColors.StateDanger.copy(alpha = 0.28f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            state.displayAnswer.takeIf { it.isNotBlank() }?.let { answer ->
                MathText(
                    text = "参考：$answer",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = state.message.ifBlank {
                    if (state.status == MissingAnswerAiReferenceStatus.IDLE) {
                        "题库未提供答案。提交后可临时调用 AI；结果只用于本次练习，不会写回题库。"
                    } else {
                        "AI 结果仅供参考。"
                    }
                },
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = if (isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private enum class MissingAnswerAiReferenceStatus {
    IDLE,
    LOADING,
    READY,
    REVIEW,
    ERROR
}

private data class MissingAnswerAiReferenceState(
    val status: MissingAnswerAiReferenceStatus = MissingAnswerAiReferenceStatus.IDLE,
    val referenceAnswer: List<String> = emptyList(),
    val displayAnswer: String = "",
    val analysis: AiSingleQuestionAnalysis? = null,
    val message: String = ""
)

private enum class SingleQuestionAiLoadingAction {
    ANALYZE,
    FOLLOW_UP
}

private data class SingleQuestionAiChatMessage(
    val isUser: Boolean,
    val content: String
)

private data class SingleQuestionAiSessionState(
    val initialAnalysis: AiSingleQuestionAnalysis? = null,
    val analysis: AiSingleQuestionAnalysis? = null,
    val messages: List<SingleQuestionAiChatMessage> = emptyList(),
    val followUpExpanded: Boolean = false,
    val followUpText: String = "",
    val loadingAction: SingleQuestionAiLoadingAction? = null,
    val error: String? = null,
    val saveNotice: String? = null
)

@Composable
private fun SingleQuestionAiAnalysisPanel(
    session: SingleQuestionAiSessionState,
    currentBankAnalysis: String,
    onAnalyze: () -> Unit,
    onToggleFollowUp: () -> Unit,
    onFollowUpTextChange: (String) -> Unit,
    onSendFollowUp: () -> Unit,
    onSave: () -> Unit
) {
    val analysis = session.analysis
    val isLoading = session.loadingAction != null
    val isSaved = analysis?.analysis
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?.let { it == currentBankAnalysis.trim() }
        ?: false

    @OptIn(ExperimentalLayoutApi::class)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionPillButton(
                icon = Icons.Rounded.AutoAwesome,
                text = if (session.loadingAction == SingleQuestionAiLoadingAction.ANALYZE) "生成中" else "AI补解析",
                primary = analysis == null,
                enabled = !isLoading,
                modifier = Modifier.heightIn(min = 44.dp),
                onClick = onAnalyze
            )
            ActionPillButton(
                icon = Icons.Rounded.EditNote,
                text = if (session.loadingAction == SingleQuestionAiLoadingAction.FOLLOW_UP) "追问中" else "追问",
                primary = false,
                enabled = analysis != null && !isLoading,
                modifier = Modifier.heightIn(min = 44.dp),
                onClick = onToggleFollowUp
            )
            ActionPillButton(
                icon = if (isSaved) Icons.Rounded.CheckCircle else Icons.Rounded.Save,
                text = if (isSaved) "已保存" else "保存到题库",
                primary = analysis != null && !isSaved,
                enabled = analysis?.analysis?.isNotBlank() == true && !isLoading && !isSaved,
                modifier = Modifier.heightIn(min = 44.dp),
                onClick = onSave
            )
        }

        when (session.loadingAction) {
            SingleQuestionAiLoadingAction.ANALYZE -> NoticeCard("AI 正在生成本题解析，请稍候。", warning = false)
            SingleQuestionAiLoadingAction.FOLLOW_UP -> NoticeCard("AI 正在结合原题和对话继续回答，请稍候。", warning = false)
            null -> Unit
        }
        session.error?.takeIf { it.isNotBlank() }?.let { message ->
            NoticeCard(message, warning = true)
        }
        session.saveNotice?.takeIf { it.isNotBlank() }?.let { message ->
            NoticeCard(message, warning = false)
        }
        analysis?.let { result ->
            SingleQuestionAiResultCard(result)
        }
        if (session.messages.isNotEmpty()) {
            SingleQuestionAiConversationCard(session.messages)
        }
        if (session.followUpExpanded && analysis != null) {
            OutlinedTextField(
                value = session.followUpText,
                onValueChange = onFollowUpTextChange,
                label = { Text("继续追问这道题") },
                placeholder = { Text("例如：为什么C选项不对？") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 5,
                enabled = !isLoading,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default)
            )
            ActionPillButton(
                icon = Icons.AutoMirrored.Rounded.Send,
                text = "发送追问",
                primary = session.followUpText.isNotBlank(),
                enabled = session.followUpText.isNotBlank() && !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                fillWidthContent = true,
                onClick = onSendFollowUp
            )
        }
    }
}

@Composable
private fun SingleQuestionAiConversationCard(messages: List<SingleQuestionAiChatMessage>) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ShitiColors.CardWhite68,
        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "追问记录",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            messages.forEach { message ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (message.isUser) "你" else "AI",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (message.isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = if (message.isUser) ShitiColors.BrandPrimarySoft else ShitiColors.CardWhite78
                    ) {
                        MathText(
                            text = formatAnalysisForDisplay(message.content),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SingleQuestionAiResultCard(result: AiSingleQuestionAnalysis) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ShitiColors.CardWhite68,
        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AI解析草稿",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                StatusChip(text = aiConfidenceLabel(result.confidence))
            }
            Text(
                text = "参考答案：${result.suggestedAnswer}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            result.matchesLocalAnswer?.let { matched ->
                Text(
                    text = if (matched) "与题库答案：一致" else "与题库答案：可能不一致，建议人工确认",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (matched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
            if (result.needsReview) {
                Text(
                    text = "需要人工确认",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold
                )
            }
            MathText(
                text = formatAnalysisForDisplay(result.analysis),
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            result.warning.takeIf { it.isNotBlank() }?.let { warning ->
                Text(
                    text = "提示：$warning",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Text(
                text = "保存时只更新本题解析，不会修改题库答案。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun mergeAiWarnings(existing: String, incoming: String): String {
    return listOf(existing.trim(), incoming.trim())
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString("；")
}

private fun aiConfidenceLabel(confidence: String): String {
    return when (confidence.trim().uppercase()) {
        "HIGH" -> "可信度 高"
        "LOW" -> "可信度 低"
        else -> "可信度 中"
    }
}

private fun formatAnalysisForDisplay(analysis: String): String {
    return analysis.trim()
        .replace(Regex("\\s*(?=([A-HＡ-Ｈ])项[，,：:])"), "\n")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
}

private data class PracticeDisplayOption(
    val displayKey: String,
    val originalKey: String,
    val text: String
)

private fun practiceDisplayOptions(
    question: Question,
    shuffleEnabled: Boolean,
    sessionSeed: Long,
    sessionKey: String
): List<PracticeDisplayOption> {
    val canShuffle = shuffleEnabled &&
        (question.type == QuestionType.SINGLE || question.type == QuestionType.MULTIPLE || question.type == QuestionType.INDEFINITE) &&
        question.options.size > 1
    val orderedOptions = if (canShuffle) {
        val seedSource = "$sessionKey|${question.number}|${question.question}"
        val seed = sessionSeed xor seedSource.hashCode().toLong()
        question.options.toMutableList().also { options ->
            java.util.Collections.shuffle(options, java.util.Random(seed))
        }
    } else {
        question.options
    }
    return orderedOptions.mapIndexed { index, option ->
        PracticeDisplayOption(
            displayKey = if (canShuffle) practiceDisplayKey(index) else option.key,
            originalKey = option.key,
            text = option.text
        )
    }
}

private fun practiceDisplayKey(index: Int): String {
    return if (index in 0..25) ('A'.code + index).toChar().toString() else (index + 1).toString()
}

private fun practiceAnswersForDisplay(
    answers: List<String>,
    originalToDisplay: Map<String, String>
): List<String> {
    return answers.map { answer ->
        val normalized = answer.trim().uppercase()
        originalToDisplay[normalized] ?: answer
    }
}

private fun optionCorrectAnswersForDisplay(question: Question): List<String> {
    if (question.type != QuestionType.JUDGE) return question.answer
    return question.answer.mapNotNull { answer ->
        when (answer.trim().uppercase()) {
            "正确", "对", "是", "TRUE", "T", "√", "A" -> "A"
            "错误", "错", "否", "FALSE", "F", "×", "X", "B" -> "B"
            else -> null
        }
    }.distinct()
}

private fun practiceQuestionForDisplay(
    question: Question,
    displayOptions: List<PracticeDisplayOption>
): Question {
    if (question.type !in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE)) return question
    val originalToDisplay = displayOptions.associate { it.originalKey.trim().uppercase() to it.displayKey }
    return question.copy(
        options = displayOptions.map { Option(key = it.displayKey, text = it.text) },
        answer = practiceAnswersForDisplay(question.answer, originalToDisplay),
        analysis = practiceAnalysisForDisplay(question.analysis, displayOptions)
    )
}

private fun practiceAnalysisForDisplay(
    analysis: String,
    displayOptions: List<PracticeDisplayOption>
): String {
    val originalToDisplay = displayOptions.associate { option ->
        normalizeAnalysisOptionKey(option.originalKey) to option.displayKey
    }
    return remapAnalysisOptionReferences(analysis, originalToDisplay)
}

private fun practiceAnalysisForStorage(
    analysis: String,
    displayOptions: List<PracticeDisplayOption>
): String {
    val displayToOriginal = displayOptions.associate { option ->
        normalizeAnalysisOptionKey(option.displayKey) to option.originalKey
    }
    return remapAnalysisOptionReferences(analysis, displayToOriginal)
}

private fun remapAnalysisOptionReferences(
    analysis: String,
    keyMap: Map<String, String>
): String {
    if (analysis.isBlank() || keyMap.isEmpty() || keyMap.all { (source, target) -> source == normalizeAnalysisOptionKey(target) }) {
        return analysis
    }

    val placeholders = linkedMapOf<String, String>()
    var placeholderIndex = 0
    fun mapped(rawKey: String): String {
        val target = keyMap[normalizeAnalysisOptionKey(rawKey)] ?: return rawKey
        val token = "\uE000${placeholderIndex++}\uE001"
        placeholders[token] = target
        return token
    }

    var text = analysis
    text = Regex("(?<![A-Za-z0-9_])([A-HＡ-Ｈ])(\\s*(?:项|选项))").replace(text) { match ->
        mapped(match.groupValues[1]) + match.groupValues[2]
    }
    text = Regex("(选项\\s*)([A-HＡ-Ｈ])(?![A-Za-z0-9_])").replace(text) { match ->
        match.groupValues[1] + mapped(match.groupValues[2])
    }
    text = Regex("([（(]\\s*)([A-HＡ-Ｈ])(\\s*[）)])").replace(text) { match ->
        match.groupValues[1] + mapped(match.groupValues[2]) + match.groupValues[3]
    }
    text = Regex("((?:正确答案|答案|应选|选择|选)\\s*(?:为|是|：|:)?\\s*)([A-HＡ-Ｈ])(?![A-Za-z0-9_])").replace(text) { match ->
        match.groupValues[1] + mapped(match.groupValues[2])
    }
    text = Regex("(?<![A-Za-z0-9_])([A-HＡ-Ｈ])(\\s*(?:项)?\\s*(?:不正确|不符合|正确|错误|符合))").replace(text) { match ->
        mapped(match.groupValues[1]) + match.groupValues[2]
    }
    text = Regex("(?m)(^\\s*)([A-HＡ-Ｈ])(\\s*[.．、:：])").replace(text) { match ->
        match.groupValues[1] + mapped(match.groupValues[2]) + match.groupValues[3]
    }
    placeholders.forEach { (token, target) -> text = text.replace(token, target) }
    return text
}

private fun normalizeAnalysisOptionKey(rawKey: String): String {
    val key = rawKey.trim()
    if (key.length != 1) return key.uppercase()
    val char = key[0]
    return when (char) {
        in 'Ａ'..'Ｈ' -> ('A'.code + (char.code - 'Ａ'.code)).toChar().toString()
        else -> char.uppercaseChar().toString()
    }
}

private val practiceTypeOrder = QuestionType.entries


private fun initialQuickEditOptions(question: Question): List<Option> {
    if (question.options.isNotEmpty()) return question.options
    return when (question.type) {
        QuestionType.JUDGE -> listOf(
            Option("A", "正确"),
            Option("B", "错误")
        )
        QuestionType.SINGLE,
        QuestionType.MULTIPLE,
        QuestionType.INDEFINITE,
        QuestionType.WORD_BANK,
        QuestionType.MATCHING,
        QuestionType.ORDERING -> listOf("A", "B", "C", "D").map { key -> Option(key, "") }
        else -> emptyList()
    }
}

private fun minimumOptionCount(type: QuestionType): Int = when (type) {
    QuestionType.JUDGE,
    QuestionType.SINGLE,
    QuestionType.MULTIPLE,
    QuestionType.INDEFINITE,
    QuestionType.WORD_BANK,
    QuestionType.MATCHING,
    QuestionType.ORDERING -> 2
    else -> 0
}

private fun nextQuickEditOptionKey(options: List<Option>): String? {
    val used = options.map { it.key.uppercase() }.toSet()
    return ('A'..'Z').firstOrNull { it.toString() !in used }?.toString()
}

internal fun parseQuickEditAnswer(raw: String, type: QuestionType, options: List<Option>): List<String> {
    val trimmed = if (type == QuestionType.SHORT) normalizeQuickEditMultilineText(raw) else raw.trim()
    if (trimmed.isBlank()) return emptyList()
    return when (type) {
        QuestionType.ORDERING -> AnswerTokenParser.parseOrderedSequence(trimmed, options.map { it.key })
        QuestionType.WORD_BANK, QuestionType.MATCHING -> parseSlotAnswerSequence(trimmed, options.map { it.key })
        QuestionType.SINGLE,
        QuestionType.MULTIPLE,
        QuestionType.INDEFINITE,
        QuestionType.JUDGE -> parseBankEditorAnswer(trimmed, type, options)
        QuestionType.BLANK,
        QuestionType.CLOZE,
        QuestionType.READING,
        QuestionType.SHORT -> listOf(trimmed)
    }
}


private fun normalizeQuickEditMultilineText(value: String): String {
    val normalized = value.replace("\r\n", "\n").replace('\r', '\n')
    if ('\n' !in normalized && '\t' !in normalized && "```" !in normalized) return normalized.trim()
    val rows = normalized.split('\n').toMutableList()
    while (rows.isNotEmpty() && rows.first().isBlank()) rows.removeAt(0)
    while (rows.isNotEmpty() && rows.last().isBlank()) rows.removeAt(rows.lastIndex)
    return rows.joinToString("\n")
}


private fun compactTypeLabel(type: QuestionType): String = QuestionTypeSupport.compactLabel(type)

private fun typeLabel(type: QuestionType): String = QuestionTypeSupport.label(type)
