package com.shiti.quiz.compose.study

import com.shiti.quiz.core.study.AnswerTokenParser
import com.shiti.quiz.core.study.PracticeBatchLimits

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilledTonalButton as FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiFeatureService
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.ai.DefaultAiFeatureService
import com.shiti.quiz.compose.ai.AiSingleQuestionPanel
import com.shiti.quiz.compose.media.LocalQuestionInkDraft
import com.shiti.quiz.compose.media.QuestionInkDraftCache
import com.shiti.quiz.compose.ui.LocalShitiMotionEnabled
import com.shiti.quiz.compose.ui.LocalShitiReadingTypography
import com.shiti.quiz.compose.ui.ShitiBreakpoints
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiEmptyState
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiMotionSpec
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiPageHeader
import com.shiti.quiz.compose.ui.ShitiScrollablePage
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.compose.ui.rememberShitiPressScale
import com.shiti.quiz.compose.ui.shitiAnimatedColor
import com.shiti.quiz.compose.ui.shitiHandCursor
import com.shiti.quiz.compose.ui.shitiTonePalette
import com.shiti.quiz.compose.text.QuestionText as Text
import com.shiti.quiz.application.ExamSettlementResult
import com.shiti.quiz.application.SubmitExam
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.compose.state.rememberWorkspaceLoad
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import java.util.UUID

private data class SessionProgress(val key: String, val start: Int, val next: Int, val recite: Boolean)

/**
 * A finished auto-submitted exam can still hold dirty ink when the CAS save failed.
 * Navigation and window close must stay blocked until that ink is flushed.
 */
internal fun studySessionActiveForNavigation(exam: Boolean, finished: Boolean, pendingInkSave: Boolean): Boolean =
    pendingInkSave || (!exam && !finished)

@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun SharedStudyPage(
    catalog: QuestionBankStore,
    store: StudyStore,
    submitExam: SubmitExam,
    initialBankId: String? = null,
    exam: Boolean = false,
    launch: StudyLaunch? = null,
    aiProfileStore: AiProfileStore? = null,
    aiService: AiFeatureService = DefaultAiFeatureService(),
    onDataChanged: () -> Unit = {},
    questionMedia: @Composable (Question, (Question) -> Unit) -> Unit = { _, _ -> },
    onSessionStateChanged: (Boolean) -> Unit = {},
    sessionCloseRequest: Int = 0,
    onSessionCloseCompleted: () -> Unit = {},
    dataRevision: Int = 0,
    unlimitedRandom: Boolean = false,
    continuation: PracticeContinuation? = null
) {
    var localRevision by remember { mutableIntStateOf(0) }
    val workspace = rememberWorkspaceLoad(
        // Store facades may be recreated by the caller; the page owns the session lifetime.
        scope = Triple(exam, launch, initialBankId),
        revision = dataRevision to localRevision
    ) {
        withContext(Dispatchers.IO) {
            loadStudyWorkspace(
                readBanks = { catalog.banks().map { bank ->
                    ContinuationBank(bank.id, bank.name, bank.groupName, catalog.bankQuestions(bank.id))
                } },
                readSlashed = { store.slashed().mapTo(mutableSetOf()) { it.bankId to it.questionKey } },
                readPracticed = store::practicedQuestionKeys,
                readProgress = store::progressSnapshot,
                readSetup = { initialScope, scopes, prefer -> loadStudySetup(store, initialScope, exam, scopes, prefer) },
                initialBankId = initialBankId, launch = launch,
                readFavorites = store::favoriteKeys, readSetting = store::setting
            )
        }
    }
    val snapshot = workspace.value
    if (snapshot == null) {
        ShitiScrollablePage {
            ShitiPageHeader(if (exam) "Exam" else "Practice", if (exam) "模拟考试" else "刷题练习")
            ShitiNoticeBanner(
                if (workspace.loading) "正在加载学习题库…" else "学习题库加载失败，请重试。",
                if (workspace.loading) ShitiTone.Primary else ShitiTone.Error
            )
            if (!workspace.loading) Button(onClick = { localRevision++ }) { Text("重试") }
        }
        return
    }
    val sources = snapshot.sources
    val continuationBanks = snapshot.banks
    val slashedRefs = snapshot.slashed
    var setup by remember(exam, launch, initialBankId) { mutableStateOf(snapshot.setup) }
    var session by remember(exam, launch, unlimitedRandom) { mutableStateOf<StudySession?>(null) }
    var randomOwner by remember(exam, launch, unlimitedRandom) { mutableStateOf<RandomPracticeOwner?>(null) }
    var randomSummary by remember(exam, launch, unlimitedRandom) { mutableStateOf<RandomPracticeSummary?>(null) }
    var pendingPartialRecord by remember(session?.id) { mutableStateOf<com.shiti.quiz.core.study.StudyRecord?>(null) }
    var showSummaryOnExit by remember { mutableStateOf(false) }
    var pendingAutoAdvance by remember(exam, launch) { mutableStateOf<StudyAutoAdvanceRequest?>(null) }
    val inkDrafts = remember(session?.id) { QuestionInkDraftCache() }
    var pendingInkSave by remember(session?.id) { mutableStateOf(false) }
    var progress by remember(exam, launch) { mutableStateOf<SessionProgress?>(null) }
    var continuationMetadata by remember { mutableStateOf<PracticeContinuation?>(null) }
    var notice by remember { mutableStateOf("") }
    var finishConfirm by remember { mutableStateOf(false) }
    var exitFailure by remember { mutableStateOf<String?>(null) }
    var answerSheet by remember { mutableStateOf(false) }
    var editQuestion by remember { mutableStateOf<Question?>(null) }
    var clock by remember { mutableStateOf(System.nanoTime()) }
    var favoriteRevision by remember { mutableIntStateOf(0) }
    val callback by rememberUpdatedState(onSessionStateChanged)
    val changed by rememberUpdatedState(onDataChanged)
    val latestSession by rememberUpdatedState(session)
    val latestProgress by rememberUpdatedState(progress)
    val initialCloseRequest = remember { sessionCloseRequest }
    val exitedSessionIds = remember { mutableSetOf<String>() }
    fun refresh() { localRevision++; favoriteRevision++; changed() }
    fun runAction(action: () -> Unit) {
        runCatching(action).onFailure { notice = it.message ?: "操作未完成，请重试。" }
    }
    fun resolveCurrent(ref: StudyQuestionRef): StudyQuestionRef? {
        if ((ref.bankId to ref.question.id) in slashedRefs) return null
        val latest = catalog.bankQuestions(ref.bankId).firstOrNull { it.id == ref.question.id } ?: return null
        return ref.copy(question = latest)
    }
    fun saveSessionProgress(active: StudySession, completing: Boolean = false) {
        val currentProgress = progress ?: return
        val target = resolveSequentialProgressIndex(
            session = active,
            startIndex = currentProgress.start,
            fullNextIndex = currentProgress.next,
            completing = completing
        )
        continuationMetadata?.let { metadata ->
            store.saveProgressWithMetadata(
                currentProgress.key,
                target,
                currentProgress.recite,
                PRACTICE_CONTINUATION_KEY,
                metadata.copy(nextIndex = target, savedAt = System.currentTimeMillis()).encode()
            )
        } ?: store.saveProgress(currentProgress.key, target, currentProgress.recite)
    }
    fun moveTo(index: Int) {
        runAction {
            val active = session ?: return@runAction
            val extended = if (active.unlimitedRandom && index > active.refs.lastIndex && !active.locked) {
                randomOwner?.extendThrough(active, index, ::resolveCurrent) ?: active
            } else active
            val next = extended.jump(index)
            saveSessionProgress(next)
            session = next
            pendingAutoAdvance = null
        }
    }
    fun submitAt(index: Int, persistProgress: Boolean = true) {
        val previous = session ?: return
        if (previous.locked || previous.mode == StudyMode.EXAM || previous.mode == StudyMode.RECITE ||
            index !in previous.refs.indices || index in previous.results) return
        var submitted = previous
        store.practiceTransaction {
            submitted = previous.submitAt(index) { ref, answers -> store.recordSubmission(ref, answers, previous.source) }
            if (submitted !== previous && persistProgress) saveSessionProgress(submitted)
        }
        if (submitted === previous) return
        session = submitted
        StudyAutoAdvanceRequest.afterSubmission(
            previous,
            submitted,
            index,
            store.setting("practice_auto_next_enabled", "false") == "true"
        )?.let { pendingAutoAdvance = it }
        refresh()
    }
    fun answerCurrent(values: List<String>) {
        runAction {
            val active = session ?: return@runAction
            session = active.withAnswer(active.index, values)
            if (!exam && active.mode == StudyMode.INSTANT &&
                active.current.question.type in setOf(QuestionType.SINGLE, QuestionType.JUDGE) &&
                store.setting("practice_auto_submit_enabled", "true") == "true"
            ) submitAt(active.index)
            val autoNext = if (exam) store.setting("exam_auto_next_enabled", "false") == "true"
            else active.mode == StudyMode.BATCH && store.setting("practice_batch_auto_next_enabled", "false") == "true"
            if (session?.shouldAdvanceOnAnswer(autoNext) == true) moveTo(active.index + 1)
        }
    }
    fun flushPendingInk(): Boolean {
        var saved = true
        inkDrafts.dirtyDrafts().forEach { (key, draft) ->
            val (bankId, questionId) = key
            val ref = session?.refs?.firstOrNull { it.bankId == bankId && it.question.id == questionId }
            if (ref == null) { saved = false; return@forEach }
            val proposed = ref.question.copy(inkStrokes = draft.strokes)
            if (catalog.updateQuestionIfUnchanged(bankId, ref.question, proposed)) {
                draft.markSaved()
                session = session?.replaceQuestion(bankId, proposed)
            } else {
                draft.saveFailed("笔迹尚未保存：题目已被其他操作修改，请返回题目重试。")
                saved = false
            }
        }
        pendingInkSave = !saved
        return saved
    }
    fun exitPracticeHalfway(onCompleted: () -> Unit = {}, onFailed: (String) -> Unit = {}) {
        pendingAutoAdvance = null
        runCatching {
            val active = session ?: return@runCatching
            if (!flushPendingInk()) {
                notice = "存在未保存的笔迹，请返回题目重试保存后再退出。"
                onFailed(notice)
                return@runCatching
            }
            val latest = session ?: active
            val proposedRecord = latest.buildPartialPracticeRecord()
            val record = if (proposedRecord == null) null else pendingPartialRecord
                ?.takeIf { it.questionResults == proposedRecord.questionResults }
                ?: proposedRecord.copy(id = "${latest.id}_partial").also { pendingPartialRecord = it }
            store.practiceTransaction {
                saveSessionProgress(latest, completing = false)
                record?.let {
                    if (!store.saveRecord(it) && store.recordById(it.id) == null) {
                        error("学习记录保存失败，请重试。")
                    }
                }
            }
            if (latest.unlimitedRandom && showSummaryOnExit) {
                val favorites = store.favoriteKeys()
                randomSummary = latest.toRandomPracticeSummary(latest.refs.filter { (it.bankId to it.question.id) in favorites })
            }
            showSummaryOnExit = false
            val hadProgress = progress != null
            exitedSessionIds += latest.id
            session = null
            progress = null
            if (!exam && launch == null) setup = setup.copy(start = "last")
            notice = when {
                hadProgress && latest.results.isNotEmpty() -> "已保存做题进度与本次作答记录。"
                hadProgress -> "已保存当前做题进度。"
                latest.results.isNotEmpty() -> "已保存本次作答记录。"
                else -> ""
            }
            refresh()
            onCompleted()
        }.onFailure {
            notice = it.message ?: "保存未完成，请重试。"
            onFailed(notice)
        }
    }
    fun settle(auto: Boolean = false) {
        pendingAutoAdvance = null
        runAction {
            val inkSaved = flushPendingInk()
            if (!inkSaved && !auto) {
                notice = "存在未保存的笔迹，请返回题目重试保存后再完成。"
                return@runAction
            }
            var active = session ?: return@runAction
            val isExam = active.mode == StudyMode.EXAM
            if (!isExam) {
                store.practiceTransaction {
                    active.refs.indices.forEach { index ->
                        active = active.submitAt(index) { ref, answers -> store.recordSubmission(ref, answers, active.source) }
                    }
                    active = active.prepareFinish(autoSubmitted = auto)
                    active = active.settle { record -> store.saveRecord(record) || store.recordById(record.id) != null }
                    if (active.finished) {
                        saveSessionProgress(
                            active,
                            completing = active.mode != StudyMode.RECITE || active.index >= active.refs.lastIndex
                        )
                    }
                }
            } else {
                active = active.prepareFinish(autoSubmitted = auto)
                active = active.settle { record ->
                    val saved = if (active.mode == StudyMode.EXAM) {
                        when (submitExam(record, draftKey = null)) {
                            is ExamSettlementResult.Saved, is ExamSettlementResult.AlreadySaved -> true
                            ExamSettlementResult.StorageFailure -> false
                        }
                    } else store.saveRecord(record)
                    saved || store.recordById(record.id) != null
                }
            }
            if (active.finished) {
                session = active
                notice = if (inkSaved) "学习记录已保存。"
                else "学习记录已保存，但仍有笔迹未能写入题库；请回到对应题目重试保存。"
                refresh()
            } else {
                session = active
                notice = if (isExam) "保存未完成，当前答案已锁定。请点击重试保存。"
                else "保存未完成，请点击重试保存。"
            }
        }
    }
    fun replaceCurrent(proposed: Question) {
        runCatching {
            val active = session ?: return@runCatching
            val ref = active.current
            check(catalog.updateQuestionIfUnchanged(ref.bankId, ref.question, proposed.copy(id = ref.question.id))) {
                "题目已被其他操作修改，请重新打开后重试。"
            }
            val updated = catalog.bankQuestions(ref.bankId).first { it.id == ref.question.id }
            session = active.replaceQuestion(ref.bankId, updated)
            refresh()
        }.onFailure { notice = it.message ?: "题目保存失败。" }.getOrThrow()
    }
    LaunchedEffect(unlimitedRandom, continuation) {
        runAction {
            if (unlimitedRandom) {
                val practiced = snapshot.practiced
                val source = launch?.refs ?: studyScopeSources(sources, setup.scope)
                val selectedPool = selectStudyQuestions(
                    source,
                    StudySelectionConfig(allowedTypes = setup.types, exam = false),
                    slashedKeys = slashedRefs.mapTo(mutableSetOf()) { (bankId, questionId) -> "$bankId#$questionId" }
                ).refs
                check(selectedPool.isNotEmpty()) { "没有可练习的题目，请先导入题库或调整范围、题型或已斩题。" }
                val mode = setup.mode.takeIf { it != StudyMode.EXAM } ?: StudyMode.INSTANT
                val batch = PracticeBatchLimits.parse(setup.batchSize)
                val owner = RandomPracticeOwner(
                    pool = selectedPool,
                    firstRoundPriority = if (setup.preferUnseen) {
                        selectedPool.filter { studyQuestionKey(it) !in practiced }.toSet()
                    } else emptySet()
                )
                randomOwner = owner
                val initialRefs = owner.initialRefs(mode, batch, ::resolveCurrent)
                check(initialRefs.isNotEmpty()) { "没有可练习的题目，请调整范围或题型。" }
                val scopeLabel = when {
                    setup.scope.startsWith("BANK:") -> selectedPool.firstOrNull()?.bankName ?: "题库"
                    setup.scope.startsWith("GROUP:") -> setup.scope.removePrefix("GROUP:")
                    else -> "全部题库"
                }
                session = StudySession.createUnlimitedRandom(initialRefs, mode, scopeLabel, batch, setup.scores.mapValues { it.value.toDoubleOrNull() ?: 0.0 })
                session?.let(owner::remember)
            } else if (continuation != null) {
                val restored = continuation.createSession(continuationBanks, slashedRefs)
                check(restored != null) { "上次范围已发生变化，当前无法续练；请按范围重新开始。" }
                val pool = continuation.sources(continuationBanks, slashedRefs)
                val key = studyProgressKey(pool, continuation.scope, continuation.types)
                continuationMetadata = continuation
                session = restored
                progress = SessionProgress(key, continuation.nextIndex, continuation.nextIndex + restored.refs.size, continuation.mode == StudyMode.RECITE)
            }
        }
    }
    LaunchedEffect(session?.id, session?.finished, pendingInkSave) {
        callback(studySessionActiveForNavigation(exam, session?.finished ?: true, pendingInkSave))
    }
    DisposableEffect(Unit) {
        onDispose {
            callback(false)
            val currentSession = latestSession
            val currentProgress = latestProgress
            if (currentSession != null && studySessionActiveForNavigation(exam, currentSession.finished, pendingInkSave) && currentSession.id !in exitedSessionIds) {
                runCatching {
                    // Navigation and window disposal both use this path. Persist the same
                    // partial record as the explicit "暂存退出" action before leaving.
                    flushPendingInk()
                    val proposedRecord = currentSession.buildPartialPracticeRecord()
                    val record = proposedRecord?.let { proposed ->
                        pendingPartialRecord?.takeIf { it.questionResults == proposed.questionResults }
                            ?: proposed.copy(id = "${currentSession.id}_partial")
                    }
                    if (currentProgress != null || record != null) {
                        store.practiceTransaction {
                            saveSessionProgress(currentSession, completing = false)
                            record?.let { store.saveRecord(it) }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(sessionCloseRequest) {
        if (sessionCloseRequest <= initialCloseRequest) return@LaunchedEffect
        if (session != null && studySessionActiveForNavigation(exam, session?.finished ?: true, pendingInkSave)) {
            if (pendingInkSave && !flushPendingInk()) {
                exitFailure = "存在未保存的笔迹，请返回题目重试保存后再退出。"
                return@LaunchedEffect
            }
            if (session?.finished == true) {
                session = null
                progress = null
                onSessionCloseCompleted()
            } else if (exam) {
                // The desktop close dialog explicitly discards an unfinished exam.
                session = null
                progress = null
                onSessionCloseCompleted()
            } else exitPracticeHalfway(onSessionCloseCompleted, onFailed = { exitFailure = it })
        } else onSessionCloseCompleted()
    }
    exitFailure?.let { message ->
        AlertDialog(
            onDismissRequest = { exitFailure = null },
            title = { Text("保存未完成，尚未退出") },
            text = { Text("$message\n当前学习仍保留在窗口中，可返回处理后再次退出。") },
            confirmButton = {
                TextButton(onClick = {
                    exitFailure = null
                    exitPracticeHalfway(onSessionCloseCompleted, onFailed = { exitFailure = it })
                }) { Text("重试保存并退出") }
            },
            dismissButton = { TextButton(onClick = { exitFailure = null }) { Text("返回学习") } }
        )
    }
    LaunchedEffect(session?.id, session?.locked) {
        while (session?.mode == StudyMode.EXAM && session?.locked == false) {
            clock = System.nanoTime()
            if (session?.remainingSeconds(clock) == 0) { settle(auto = true); break }
            delay(400)
        }
    }
    LaunchedEffect(pendingAutoAdvance, session?.id) {
        val request = pendingAutoAdvance ?: return@LaunchedEffect
        delay(650)
        if (pendingAutoAdvance == request) {
            pendingAutoAdvance = null
            if (request.isApplicableTo(session) && !answerSheet && !finishConfirm && editQuestion == null &&
                store.setting("practice_auto_next_enabled", "false") == "true"
            ) moveTo(request.index + 1)
        }
    }

    val motionEnabled = LocalShitiMotionEnabled.current
    val scrollState = rememberScrollState()
    val shortcutFocus = remember { FocusRequester() }
    var answerInputFocused by remember(session?.id, session?.index) { mutableStateOf(false) }
    var aiPanelFocused by remember(session?.id, session?.index) { mutableStateOf(false) }
    LaunchedEffect(session?.id, session?.index) {
        if (motionEnabled) scrollState.animateScrollTo(0, tween(ShitiMotionSpec.ExpandMillis, easing = ShitiMotionSpec.EaseOut))
        else scrollState.scrollTo(0)
    }
    LaunchedEffect(session?.id) {
        if (session != null) shortcutFocus.requestFocus()
    }
    fun handleShortcut(shortcut: StudyShortcut): Boolean {
        if (shortcut == StudyShortcut.Dismiss) {
            when {
                answerSheet -> answerSheet = false
                finishConfirm -> finishConfirm = false
                editQuestion != null -> editQuestion = null
                exitFailure != null -> exitFailure = null
                else -> return false
            }
            return true
        }
        if (answerInputFocused || aiPanelFocused || answerSheet || finishConfirm || editQuestion != null || exitFailure != null) return false
        val active = session ?: return false
        when (shortcut) {
            StudyShortcut.Previous -> if (active.canGoPrevious()) runAction { moveTo(active.index - 1) } else return false
            StudyShortcut.Next -> if (active.canGoNext(snapshot.preferences.nextRequiresResult))
                runAction { moveTo(active.index + 1) } else return false
            StudyShortcut.Submit -> if (active.mode == StudyMode.INSTANT && !active.locked &&
                active.index !in active.results && active.isAnswered(active.index)) runAction { submitAt(active.index) } else return false
            is StudyShortcut.OptionIndex, is StudyShortcut.OptionKey -> {
                val values = active.shortcutAnswer(
                    shortcut,
                    (if (exam) snapshot.preferences.examOptionShuffle else snapshot.preferences.practiceOptionShuffle),
                    (active.id + studyQuestionKey(active.current)).hashCode()
                ) ?: return false
                answerCurrent(values)
            }
            StudyShortcut.Dismiss -> return false
        }
        return true
    }

    ShitiScrollablePage(
        scrollState = scrollState,
        // Focused controls consume their keys before page shortcuts handle the remainder.
        modifier = Modifier.testTag("study_page").onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) false
            else studyShortcut(event.key)?.let(::handleShortcut) ?: false
        }.focusRequester(shortcutFocus).focusable()
    ) {
        if (workspace.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (workspace.error != null) {
            ShitiNoticeBanner("学习数据刷新失败，当前作答仍保留。", ShitiTone.Error)
            TextButton(onClick = { localRevision++ }) { Text("重试刷新") }
        }
        val active = session
        ShitiPageHeader(
            kicker = if (exam) "Exam" else "Practice",
            title = if (exam) "模拟考试" else "刷题练习",
            subtitle = if (active == null) "选择范围、题型与组题参数后开始学习。" else "${active.scopeLabel} · ${active.mode.label}",
            actions = {
                if (active != null && exam && !active.finished) {
                    val remaining = active.remainingSeconds(clock)
                    ShitiStatusBadge(
                        text = "剩余 ${remaining / 60}:${(remaining % 60).toString().padStart(2, '0')}",
                        tone = if (remaining < 180) ShitiTone.Error else ShitiTone.Primary,
                        icon = ShitiIcons.Timer
                    )
                }
            }
        )
        AnimatedVisibility(
            visible = notice.isNotBlank(),
            enter = if (motionEnabled) fadeIn(tween(ShitiMotionSpec.ColorMillis)) + expandVertically(tween(ShitiMotionSpec.ExpandMillis, easing = ShitiMotionSpec.EaseOut)) else EnterTransition.None,
            exit = if (motionEnabled) fadeOut(tween(ShitiMotionSpec.PageExitMillis)) + shrinkVertically(tween(ShitiMotionSpec.ColorMillis)) else ExitTransition.None
        ) {
            val tone = when {
                notice.contains("失败") || notice.contains("未保存") || notice.contains("没有") || notice.contains("不足") || notice.contains("错误") -> ShitiTone.Error
                notice.contains("已保存") -> ShitiTone.Success
                else -> ShitiTone.Primary
            }
            ShitiNoticeBanner(notice, tone)
        }

        val summary = randomSummary
        if (active == null && summary != null) {
            fun reviewSummary(refs: List<StudyQuestionRef>) {
                runAction {
                    val available = refs.mapNotNull(::resolveCurrent).distinctBy(::studyQuestionKey)
                    check(available.isNotEmpty()) { "这些题目已删除或已斩，请返回刷题重新选择。" }
                    session = StudySession.create(available, summary.mode, summary.scopeLabel,
                        batchSize = summary.batchSize, typeScores = summary.typeScores, scopeType = summary.scopeType)
                    randomOwner = null
                    randomSummary = null
                    continuationMetadata = null
                    progress = null
                    notice = ""
                }
            }
            RandomPracticeSummaryPanel(summary,
                onRetryWrong = { reviewSummary(summary.wrongRefs) },
                onFillUnanswered = { reviewSummary(summary.unansweredRefs) },
                onReturn = { randomSummary = null; notice = "" })
        } else if (active == null) {
            val source = remember(sources, launch, setup.scope) { launch?.refs ?: studyScopeSources(sources, setup.scope) }
            val slashed = snapshot.slashedKeys
            val pool = remember(source, setup.types, exam, slashed) {
                selectStudyQuestions(source, StudySelectionConfig(allowedTypes = setup.types, exam = exam), slashed).refs
            }
            val progressKey = remember(sources, slashed, setup.scope, setup.types) {
                studyProgressKey(sources.filter { studyQuestionKey(it) !in slashed }, setup.scope, setup.types)
            }
            val savedProgress = if (launch != null) 0 else
                (if (setup.mode == StudyMode.RECITE) snapshot.reciteProgress else snapshot.practiceProgress)[progressKey]
                    ?.coerceAtMost((pool.size - 1).coerceAtLeast(0)) ?: 0
            if (sources.isEmpty() && launch == null) {
                ShitiEmptyState(
                    icon = ShitiIcons.LibraryBooks,
                    title = "还没有可用题库",
                    message = "请先前往“导入题库”导入文件或粘贴标准题库文本。"
                )
            } else StudySetupPanel(
                setup, exam, sources, launch, pool.size, savedProgress,
                startEnabled = !workspace.loading && workspace.error == null,
                onChange = { setup = it; notice = "" },
                onStart = {
                    runAction {
                        check(!workspace.loading && workspace.error == null) { "学习数据尚未就绪，请等待刷新或重试。" }
                        check(setup.types.isNotEmpty()) { "请至少选择一种题型。" }
                        val count = if (setup.allQuestions || exam && setup.byType) Int.MAX_VALUE else setup.count.toIntOrNull()?.takeIf { it > 0 }
                            ?: error("题数必须是大于 0 的整数。")
                        val minutes = if (exam) setup.minutes.toIntOrNull()?.takeIf { it in 1..999 } ?: error("考试时长应为 1–999 分钟。") else 30
                        val counts = if (exam && setup.byType) setup.types.associateWith { type ->
                            val desired = setup.typeCounts[type]?.toIntOrNull()?.takeIf { it >= 0 } ?: error("${studyTypeLabel(type)}题数不正确。")
                            check(desired <= pool.count { it.question.type == type }) { "${studyTypeLabel(type)}可用题数不足，请减少题数。" }
                            desired
                        } else null
                        val scores = if (exam && setup.byType) setup.types.associateWith { type ->
                            setup.scores[type]?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: error("每题分值应为有限非负数。")
                        } else defaultStudyTypeScores
                        val start = if (exam || setup.random) 0 else when (setup.start) {
                            "first" -> 0
                            "custom" -> (setup.startNumber.toIntOrNull()?.takeIf { it in 1..pool.size } ?: error("起点应在 1–${pool.size} 之间。")) - 1
                            else -> savedProgress
                        }
                        val picked = selectStudyQuestions(
                            source,
                            StudySelectionConfig(
                                setup.types, count,
                                randomize = exam || setup.random, preferUnseen = setup.preferUnseen, startIndex = start,
                                exam = exam, typeCounts = counts
                            ),
                            slashed, snapshot.practiced
                        )
                        check(picked.refs.isNotEmpty()) { "没有可用于本次学习的题目，请调整范围、题型或题数。" }
                        val scopeLabel = launch?.label ?: when {
                            setup.scope.startsWith("BANK:") -> source.firstOrNull()?.bankName ?: "题库"
                            setup.scope.startsWith("GROUP:") -> setup.scope.removePrefix("GROUP:")
                            else -> "全部题库"
                        }
                        val batch = if (setup.mode == StudyMode.BATCH) setup.batchSize.toIntOrNull()?.takeIf { it in 1..PracticeBatchLimits.MAX_SIZE } ?: error("每组题数应为 1–999。") else PracticeBatchLimits.DEFAULT_SIZE
                        if (launch == null) saveStudySetup(store, setup, exam)
                        session = StudySession.create(
                            picked.refs, if (exam) StudyMode.EXAM else setup.mode, scopeLabel,
                            batchSize = batch, durationMinutes = minutes, typeScores = scores,
                            equalTotalScore = if (exam && !setup.byType) 100.0 else null,
                            scopeType = if (launch == null && !setup.scope.startsWith("BANK:")) "GROUP" else null,
                            source = launch?.source ?: "练习"
                        )
                        progress = if (!exam && !setup.random && launch == null)
                            SessionProgress(progressKey, picked.startIndex, picked.nextProgressIndex, setup.mode == StudyMode.RECITE) else null
                        continuationMetadata = if (progress != null) PracticeContinuation(
                            setup.scope, setup.types, setup.mode, picked.startIndex, count,
                            setup.allQuestions, batch) else null
                        session?.let { saveSessionProgress(it) }
                        notice = ""
                    }
                }
            )
        } else {
            val ref = active.current
            val question = ref.question
            val result = active.feedbackAt(active.index)
            val answer = active.answerAt(active.index)
            val canAnswer = !active.locked && active.mode != StudyMode.RECITE &&
                (active.mode == StudyMode.EXAM || active.index !in active.results)

            ShitiCard(contentPadding = 16.dp) {
                BoxWithConstraints {
                    val compactHeader = maxWidth < 560.dp
                    if (compactHeader) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            StudyStatusBadges(active, question)
                            StudyAnswerSheetButton(
                                modifier = Modifier.align(Alignment.End),
                                onClick = { pendingAutoAdvance = null; answerSheet = true }
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.weight(1f)) { StudyStatusBadges(active, question) }
                            StudyAnswerSheetButton(onClick = { pendingAutoAdvance = null; answerSheet = true })
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                val rawProgress = (active.index + 1).toFloat() / active.refs.size.coerceAtLeast(1)
                val animatedProgress by animateFloatAsState(
                    targetValue = rawProgress,
                    animationSpec = tween(
                        durationMillis = if (motionEnabled) ShitiMotionSpec.ProgressMillis else 0,
                        easing = ShitiMotionSpec.EaseOut
                    ),
                    label = "study_progress"
                )
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp))
                )
            }

            if (active.finished) {
                val record = active.pendingRecord!!
                val graded = record.questionResults.count { it.autoScored }
                ShitiCard(tone = ShitiTone.Success) {
                    Text(
                        text = if (record.autoSubmitted) "时间到，已自动交卷" else "本次学习已完成",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    val metricCards: List<Pair<String, String>> = buildList {
                        add("可判分正确" to "${record.correct} / $graded 题")
                        if (exam) {
                            add("考试得分" to "${formatStudyScore(record.earnedScore)} / ${formatStudyScore(record.totalScore)}")
                        }
                        add("用时" to "${record.durationSeconds ?: 0} 秒")
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (maxWidth < 460.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                metricCards.forEach { (label, value) ->
                                    ShitiSubCard(Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                                        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                metricCards.forEach { (label, value) ->
                                    ShitiSubCard(Modifier.weight(1f), contentPadding = 12.dp) {
                                        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                    Button(onClick = {
                        if (flushPendingInk()) {
                            session = null
                            progress = null
                            if (!exam && launch == null) setup = setup.copy(start = "last")
                            notice = ""
                        } else notice = "还有笔迹未保存，请先在题目下方点击“重试保存”。"
                    }) { Text("返回设置") }
                }
            }

            ShitiCard(
                modifier = if (motionEnabled) Modifier.animateContentSize(tween(ShitiMotionSpec.ExpandMillis, easing = ShitiMotionSpec.EaseOut)) else Modifier
            ) {
                val questionHeaderActions: @Composable () -> Unit = {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        key(favoriteRevision) {
                            val favorited = (ref.bankId to question.id) in snapshot.favorites
                            OutlinedButton(onClick = {
                                pendingAutoAdvance = null
                                runAction { store.toggleFavorite(ref); refresh() }
                            }) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = if (favorited) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (favorited) "已收藏" else "收藏")
                            }
                        }
                        if (!exam && !active.locked && snapshot.preferences.allowSlash) {
                            OutlinedButton(onClick = {
                                pendingAutoAdvance = null
                                runAction {
                                    store.setSlashed(ref.bankId, question.id, true)
                                    notice = "已斩题，下次组题时排除；可在错题与收藏中恢复。"
                                    refresh()
                                }
                            }) { Text("斩题") }
                        }
                        if (!exam && !active.locked && active.index !in active.results &&
                            snapshot.preferences.allowQuickEdit) {
                            OutlinedButton(onClick = { pendingAutoAdvance = null; editQuestion = question }) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("快速编辑")
                            }
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val stackHeader = maxWidth < 560.dp
                    val bankLabel = "${ref.bankName} · ${question.number.ifBlank { "第 ${active.index + 1} 题" }}"
                    if (stackHeader) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = bankLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            questionHeaderActions()
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = bankLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            questionHeaderActions()
                        }
                    }
                }

                AnimatedContent(
                    targetState = Triple(active.id, active.index, question.id),
                    transitionSpec = {
                        if (motionEnabled) {
                            fadeIn(tween(140, easing = ShitiMotionSpec.EaseOut)) togetherWith fadeOut(tween(70))
                        } else {
                            EnterTransition.None togetherWith ExitTransition.None
                        }
                    },
                    label = "study_question_switch"
                ) { _ ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val stemStyle = LocalShitiReadingTypography.current.stemStyle.takeIf { it != TextStyle.Default }
                            ?: MaterialTheme.typography.titleLarge
                        Text(question.question, style = stemStyle)

                        key(ref.bankId, question.id) {
                            CompositionLocalProvider(LocalQuestionInkDraft provides inkDrafts.get(ref.bankId, question.id, question.inkStrokes)) {
                                questionMedia(question) { replaceCurrent(it) }
                            }
                        }

                        StudyAnswerEditor(
                            question = question,
                            answer = answer,
                            enabled = canAnswer,
                            shuffle = (if (exam) snapshot.preferences.examOptionShuffle else snapshot.preferences.practiceOptionShuffle),
                            shuffleSeed = (active.id + studyQuestionKey(ref)).hashCode(),
                            feedback = result,
                            compact = snapshot.preferences.compactOptions,
                            onTextInputFocusChanged = { answerInputFocused = it },
                            onAnswer = { values ->
                                // An outgoing AnimatedContent editor must not answer the newly active item.
                                if (session?.id == active.id && session?.index == active.index) answerCurrent(values)
                            }
                        )
                    }
                }

                AnimatedVisibility(
                    visible = result != null,
                    enter = if (motionEnabled) fadeIn(tween(ShitiMotionSpec.ColorMillis)) + expandVertically(tween(ShitiMotionSpec.ExpandMillis, easing = ShitiMotionSpec.EaseOut)) else EnterTransition.None,
                    exit = if (motionEnabled) fadeOut(tween(ShitiMotionSpec.PageExitMillis)) + shrinkVertically(tween(ShitiMotionSpec.ColorMillis)) else ExitTransition.None
                ) {
                    result?.let { currentResult ->
                        val resultTone = when {
                            !currentResult.autoScored -> ShitiTone.Primary
                            currentResult.correct -> ShitiTone.Success
                            (currentResult.earnedScore ?: 0.0) > 0.0 -> ShitiTone.Warning
                            else -> ShitiTone.Error
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ShitiNoticeBanner(
                                text = when {
                                    !currentResult.autoScored -> "本题不自动判分，请结合下方参考答案自查。"
                                    currentResult.correct -> "回答正确"
                                    (currentResult.earnedScore ?: 0.0) > 0.0 -> "部分正确，可查看下方参考答案与解析"
                                    else -> "回答错误，可查看参考答案与解析"
                                },
                                tone = resultTone
                            )
                            ShitiSubCard(contentPadding = 14.dp) {
                                Text(
                                    text = "参考答案：${currentResult.answerText}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (question.analysis.isNotBlank()) {
                                    Text(
                                        text = "解析：${question.analysis}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                BoxWithConstraints {
                    val compactActions = maxWidth < 620.dp
                    if (compactActions) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { moveTo(active.index - 1) },
                                    enabled = active.canGoPrevious(),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("上一题")
                                }
                                OutlinedButton(
                                    onClick = { moveTo(active.index + 1) },
                                    enabled = active.canGoNext(snapshot.preferences.nextRequiresResult),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("下一题")
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (!exam && active.mode == StudyMode.INSTANT && !active.locked && active.index !in active.results) {
                                Button(
                                    onClick = { runAction { submitAt(active.index) } },
                                    enabled = active.isAnswered(active.index),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("提交本题")
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { moveTo(active.index - 1) },
                                    enabled = active.canGoPrevious()
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("上一题")
                                }
                                OutlinedButton(
                                    onClick = { moveTo(active.index + 1) },
                                    enabled = active.canGoNext(snapshot.preferences.nextRequiresResult)
                                ) {
                                    Text("下一题")
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (!exam && active.mode == StudyMode.INSTANT && !active.locked && active.index !in active.results) {
                                Button(onClick = { runAction { submitAt(active.index) } }, enabled = active.isAnswered(active.index)) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("提交本题")
                                }
                            }
                        }
                    }
                }
            }

            if (!active.finished) {
                ShitiCard(contentPadding = 16.dp) {
                    val footerHint = if (exam) "所有题目在交卷后统一判分" else "可随时结束并保存本次学习记录"
                    val footerActions: @Composable () -> Unit = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (active.mode == StudyMode.BATCH && !active.locked) {
                                if (!active.batchSubmitted) Button(onClick = {
                                    runAction {
                                        val current = session ?: return@runAction
                                        var submitted = current
                                        store.practiceTransaction {
                                            current.currentBatchIndexes.forEach { index ->
                                                submitted = submitted.submitAt(index) { ref, answers ->
                                                    store.recordSubmission(ref, answers, current.source)
                                                }
                                            }
                                            saveSessionProgress(submitted)
                                        }
                                        session = submitted
                                        notice = "本组已提交，可查看答案和解析。"
                                    }
                                }) { Text("提交本组") }
                                else if (active.unlimitedRandom || active.currentBatchIndexes.last() < active.refs.lastIndex) {
                                    FilledTonalButton(onClick = {
                                        runAction {
                                            pendingAutoAdvance = null
                                            val current = session ?: return@runAction
                                            val next = if (current.unlimitedRandom) {
                                                randomOwner?.nextBatch(current, ::resolveCurrent) ?: current
                                            } else current.nextBatch()
                                            saveSessionProgress(next)
                                            session = next
                                        }
                                    }) { Text("下一组") }
                                }
                            }
                            if (!exam && !active.locked) {
                                OutlinedButton(onClick = {
                                    pendingAutoAdvance = null
                                    if (active.unlimitedRandom) finishConfirm = true else exitPracticeHalfway()
                                }) { Text(if (active.random) "结束练习" else "暂存退出") }
                            }
                            if (active.locked) Button(onClick = { settle() }) { Text("重试保存") }
                            else if (!active.random) Button(onClick = { pendingAutoAdvance = null; finishConfirm = true }) {
                                Text(if (exam) "交卷" else "完成并保存")
                            }
                        }
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (maxWidth < ShitiBreakpoints.Compact) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = footerHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                footerActions()
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = footerHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                                )
                                footerActions()
                            }
                        }
                    }
                }
            }

            if (!exam && aiProfileStore != null) key(active.id, ref.bankId, question.id) {
                AiSingleQuestionPanel(
                    question, answer, result != null, aiProfileStore, aiService,
                    modifier = Modifier.onFocusChanged { aiPanelFocused = it.hasFocus }.focusGroup(),
                    analysisEnabled = snapshot.preferences.aiAnalysis,
                    allowMissingAnswerReference = snapshot.preferences.allowMissingReference,
                    onApply = { expected, proposed ->
                        val saved = catalog.updateQuestionIfUnchanged(ref.bankId, expected, proposed)
                        if (saved) {
                            val latest = catalog.bankQuestions(ref.bankId).first { it.id == proposed.id }
                            session = session?.replaceQuestion(ref.bankId, latest)
                            refresh()
                        }
                        saved
                    },
                    onSaveVariants = { variants ->
                        if (variants.isEmpty()) false else {
                            catalog.replaceBank(UUID.randomUUID().toString(), "${ref.bankName} · AI 变式练习", "AI 变式练习", variants)
                            refresh(); true
                        }
                    }
                )
            }
        }
    }

    if (finishConfirm) {
        val activeSession = session
        val unlimitedExit = activeSession?.unlimitedRandom == true
        val hasUnsubmittedPractice = !exam &&
            activeSession != null &&
            activeSession.mode != StudyMode.RECITE &&
            activeSession.results.size < activeSession.refs.size
        AlertDialog(
            onDismissRequest = { finishConfirm = false },
            title = { Text(if (exam) "确认交卷？" else if (unlimitedExit) "结束随机练习？" else "完成本次学习？") },
            text = {
                Text(
                    when {
                        unlimitedExit -> "已提交 ${activeSession?.results?.size ?: 0} 题。未提交答案的草稿不会写入学习记录；确认后结束随机练习。"
                        activeSession?.mode == StudyMode.RECITE -> "保存本次背题记录与当前进度。"
                        hasUnsubmittedPractice -> "还有 ${activeSession!!.refs.size - activeSession.results.size} 题未提交。可选择“暂存退出”仅保存当前进度与已做题记录；若“全部完成”，未提交题会按当前草稿或未作答处理并推进至本轮末尾。"
                        else -> "已完整填写 ${activeSession?.answeredCount ?: 0} / ${activeSession?.refs?.size ?: 0} 题。未提交题按当前草稿或未作答处理，并保存本次记录。"
                    }
                )
            },
            confirmButton = {
                if (unlimitedExit) {
                    TextButton(onClick = {
                        finishConfirm = false
                        showSummaryOnExit = true
                        exitPracticeHalfway(onFailed = { exitFailure = it })
                    }) { Text("保存并结束") }
                } else FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (hasUnsubmittedPractice) {
                        TextButton(onClick = { finishConfirm = false; exitPracticeHalfway() }) { Text("暂存退出") }
                    }
                    TextButton(onClick = { finishConfirm = false; settle() }) {
                        Text(if (hasUnsubmittedPractice) "全部完成" else "确认保存")
                    }
                }
            },
            dismissButton = { TextButton(onClick = { finishConfirm = false }) { Text("返回作答") } }
        )
    }

    if (answerSheet) session?.let { active ->
        AlertDialog(
            onDismissRequest = { answerSheet = false },
            title = { Text(if (active.unlimitedRandom) "答题卡 · 已答 ${active.results.size} 题" else "答题卡 · ${active.answeredCount}/${active.refs.size}") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        androidx.compose.material3.Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                "当前",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        ShitiStatusBadge("已答", ShitiTone.Primary)
                        ShitiStatusBadge("正确", ShitiTone.Success)
                        ShitiStatusBadge("错误", ShitiTone.Error)
                        ShitiStatusBadge("未填 / 待判", ShitiTone.Neutral)
                    }
                    val indexes = if (active.mode == StudyMode.BATCH && !active.finished) active.currentBatchIndexes else active.refs.indices.toList()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        indexes.forEach { index ->
                            val feedback = active.feedbackAt(index)
                            val answered = active.isAnswered(index)
                            val isCurrent = index == active.index
                            val tone = when {
                                isCurrent -> ShitiTone.Primary
                                feedback?.autoScored == true && feedback.correct -> ShitiTone.Success
                                feedback?.autoScored == true && !feedback.correct -> ShitiTone.Error
                                answered -> ShitiTone.Primary
                                else -> ShitiTone.Neutral
                            }
                            val palette = shitiTonePalette(tone)
                            val cellInteraction = remember { MutableInteractionSource() }
                            val cellHovered by cellInteraction.collectIsHoveredAsState()
                            val cellScale = rememberShitiPressScale(cellInteraction, enabled = true)
                            val baseCellColor = when {
                                isCurrent -> MaterialTheme.colorScheme.primary
                                answered || feedback?.autoScored == true -> palette.container
                                else -> MaterialTheme.colorScheme.surfaceContainerLow
                            }
                            val cellTextColor = if (isCurrent) MaterialTheme.colorScheme.onPrimary else palette.content
                            val cellColor = shitiAnimatedColor(
                                if (cellHovered && !isCurrent) lerp(baseCellColor, MaterialTheme.colorScheme.primary, 0.08f) else baseCellColor,
                                label = "sheet_cell_bg"
                            )
                            val cellBorder = shitiAnimatedColor(
                                when {
                                    isCurrent -> MaterialTheme.colorScheme.primary
                                    cellHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                    else -> palette.border
                                },
                                label = "sheet_cell_border"
                            )
                            Surface(
                                modifier = Modifier
                                    .size(46.dp)
                                    .graphicsLayer {
                                        scaleX = cellScale
                                        scaleY = cellScale
                                    }
                                    .clip(RoundedCornerShape(12.dp))
                                    .hoverable(cellInteraction)
                                    .shitiHandCursor()
                                    .clickable(
                                        interactionSource = cellInteraction,
                                        indication = LocalIndication.current
                                    ) { moveTo(index); answerSheet = false },
                                shape = RoundedCornerShape(12.dp),
                                color = cellColor,
                                border = BorderStroke(if (isCurrent) 2.dp else 1.dp, cellBorder)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                        color = cellTextColor
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { answerSheet = false }) { Text("关闭") } }
        )
    }

    editQuestion?.let { original ->
        StudyQuickEditDialog(
            original,
            onDismiss = { editQuestion = null },
            onSave = { proposed -> replaceCurrent(proposed); editQuestion = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudyStatusBadges(active: StudySession, question: Question) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (active.unlimitedRandom) {
            ShitiStatusBadge("已答 ${active.results.size} 题", ShitiTone.Primary)
        } else {
            ShitiStatusBadge("第 ${active.index + 1} / ${active.refs.size} 题", ShitiTone.Primary)
            ShitiStatusBadge("已答 ${active.answeredCount}/${active.refs.size}", ShitiTone.Neutral)
        }
        ShitiStatusBadge(studyTypeLabel(question.type), ShitiTone.Neutral)
        if (active.mode == StudyMode.BATCH) {
            ShitiStatusBadge(
                text = "本组 ${active.currentBatchIndexes.first() + 1}–${active.currentBatchIndexes.last() + 1} 题" +
                    if (active.batchSubmitted) " · 已提交" else "",
                tone = if (active.batchSubmitted) ShitiTone.Success else ShitiTone.Neutral
            )
        }
    }
}

@Composable
private fun StudyAnswerSheetButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    FilledTonalButton(onClick = onClick, modifier = modifier) {
        Icon(Icons.AutoMirrored.Rounded.List, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("答题卡")
    }
}

internal fun formatStudyScore(value: Double?): String = value?.let { "%.2f".format(java.util.Locale.ROOT, it).trimEnd('0').trimEnd('.') } ?: "0"

@Composable
private fun StudyQuickEditDialog(question: Question, onDismiss: () -> Unit, onSave: (Question) -> Unit) {
    var stem by remember(question) { mutableStateOf(question.question) }
    var options by remember(question) { mutableStateOf(question.options.joinToString("\n") { "${it.key}. ${it.text}" }) }
    var answer by remember(question) { mutableStateOf(question.answer.joinToString(if (question.type == QuestionType.SHORT) "\n\n" else "、")) }
    var analysis by remember(question) { mutableStateOf(question.analysis) }
    var warning by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("快速编辑题目") },
        text = {
            Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(stem, { stem = it }, label = { Text("题干") }, minLines = 3, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                if (question.options.isNotEmpty()) OutlinedTextField(options, { options = it }, label = { Text("选项，每行 A. 内容") }, minLines = 3, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                if (question.blankAnswers.isEmpty() && question.clozeItems.isEmpty() && question.subQuestions.isEmpty()) OutlinedTextField(answer, { answer = it }, label = { Text("参考答案") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                else ShitiNoticeBanner("复合或逐空答案保留原配置；可在题库编辑中修改。", ShitiTone.Neutral)
                OutlinedTextField(analysis, { analysis = it }, label = { Text("解析") }, minLines = 3, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                if (warning.isNotBlank()) ShitiNoticeBanner(warning, ShitiTone.Error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching {
                    require(stem.isNotBlank()) { "题干不能为空。" }
                    val parsed = if (question.options.isEmpty()) question.options else options.lines().filter { it.isNotBlank() }.map { line ->
                        val match = Regex("^\\s*([A-Za-z])\\s*[.．、:：)）]\\s*(.+)$").matchEntire(line)
                            ?: error("选项格式应为 A. 内容，且每行一个。")
                        Option(match.groupValues[1].uppercase(), match.groupValues[2])
                    }
                    require(parsed.map { it.key }.distinct().size == parsed.size) { "选项键不能重复。" }
                    val answers = when (question.type) {
                        QuestionType.SHORT, QuestionType.BLANK -> listOf(answer.trim())
                        QuestionType.ORDERING -> AnswerTokenParser.parseOrderedSequence(answer, parsed.map { it.key })
                        else -> answer.split(Regex("[\\s,，、;/；→\\->]+")).filter { it.isNotBlank() }.map(String::uppercase)
                    }
                    if (question.type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.ORDERING, QuestionType.WORD_BANK)) {
                        require(parsed.isNotEmpty() && parsed.all { it.text.isNotBlank() }) { "请补全选项内容。" }
                        require(answers.all { value -> parsed.any { it.key.equals(value, ignoreCase = true) } }) { "参考答案中有不存在的选项。" }
                        if (question.type == QuestionType.SINGLE) require(answers.size <= 1) { "单选题只能有一个参考答案。" }
                    }
                    onSave(
                        question.copy(
                            question = stem.trim(),
                            options = parsed,
                            answer = if (question.blankAnswers.isEmpty() && question.clozeItems.isEmpty() && question.subQuestions.isEmpty()) answers else question.answer,
                            analysis = analysis
                        )
                    )
                }.onFailure { warning = it.message ?: "保存失败。" }
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
