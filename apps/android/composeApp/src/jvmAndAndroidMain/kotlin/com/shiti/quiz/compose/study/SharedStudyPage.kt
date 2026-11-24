package com.shiti.quiz.compose.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiFeatureService
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.ai.DefaultAiFeatureService
import com.shiti.quiz.compose.ai.AiSingleQuestionPanel
import com.shiti.quiz.compose.media.LocalQuestionInkDraft
import com.shiti.quiz.compose.media.QuestionInkDraftCache
import com.shiti.quiz.core.text.LatexDisplayFormatter
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlinx.coroutines.delay
import java.util.UUID

private data class SessionProgress(val key: String, val start: Int, val next: Int, val recite: Boolean)

@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun SharedStudyPage(
    database: QuizDatabase,
    initialBankId: String? = null,
    exam: Boolean = false,
    launch: StudyLaunch? = null,
    aiProfileStore: AiProfileStore? = null,
    aiService: AiFeatureService = DefaultAiFeatureService(),
    onDataChanged: () -> Unit = {},
    questionMedia: @Composable (Question, (Question) -> Unit) -> Unit = { _, _ -> },
    onSessionStateChanged: (Boolean) -> Unit = {},
    dataRevision: Int = 0
) {
    val catalog = remember(database) { QuestionBankStore(database) }
    val store = remember(database) { StudyStore(database) }
    var localRevision by remember { mutableIntStateOf(0) }
    val sources = remember(dataRevision, localRevision) {
        catalog.banks().flatMap { bank -> catalog.bankQuestions(bank.id).map { StudyQuestionRef(bank.id, bank.name, bank.groupName, it) } }
    }
    val initialScope = initialBankId?.takeIf { id -> sources.any { it.bankId == id } }?.let { "BANK:$it" }
        ?: sources.firstOrNull()?.let { "BANK:${it.bankId}" } ?: "ALL"
    var setup by remember(exam, launch, initialBankId) {
        mutableStateOf(loadStudySetup(store, initialScope, exam).let {
            if (launch != null) it.copy(start = "first", types = launch.refs.map { ref -> ref.question.type }.toSet(),
                allQuestions = true, random = false, preferUnseen = false) else it
        })
    }
    var session by remember(exam, launch) { mutableStateOf<StudySession?>(null) }
    val inkDrafts = remember(session?.id) { QuestionInkDraftCache() }
    var progress by remember(exam, launch) { mutableStateOf<SessionProgress?>(null) }
    var notice by remember { mutableStateOf("") }
    var finishConfirm by remember { mutableStateOf(false) }
    var answerSheet by remember { mutableStateOf(false) }
    var editQuestion by remember { mutableStateOf<Question?>(null) }
    var clock by remember { mutableStateOf(System.nanoTime()) }
    var favoriteRevision by remember { mutableIntStateOf(0) }
    val callback by rememberUpdatedState(onSessionStateChanged)
    val changed by rememberUpdatedState(onDataChanged)
    fun refresh() { localRevision++; favoriteRevision++; changed() }
    fun runAction(action: () -> Unit) {
        runCatching(action).onFailure { notice = it.message ?: "操作未完成，请重试。" }
    }
    fun moveTo(index: Int) {
        val active = session ?: return
        val next = active.jump(index)
        session = next
        progress?.let { store.saveProgress(it.key, it.start + next.index, it.recite) }
    }
    fun submitAt(index: Int) {
        session = session?.let { active -> active.submitAt(index) { ref, answers -> store.recordSubmission(ref, answers, active.source) } }
        refresh()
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
        return saved
    }
    fun settle(auto: Boolean = false) {
        runAction {
            val inkSaved = flushPendingInk()
            if (!inkSaved && !auto) {
                notice = "存在未保存的笔迹，请返回题目重试保存后再完成。"
                return@runAction
            }
            var active = session ?: return@runAction
            if (active.mode != StudyMode.EXAM && active.mode != StudyMode.RECITE && !active.locked) {
                // 每题成功后立即保留返回状态，后续题失败重试不会重复增加此前题目的错题次数。
                active.refs.indices.forEach { index ->
                    active = active.submitAt(index) { ref, answers -> store.recordSubmission(ref, answers, active.source) }
                    session = active
                }
            }
            active = active.prepareFinish(autoSubmitted = auto)
            session = active
            active = active.settle { record ->
                (if (active.mode == StudyMode.EXAM) store.settleExam(record) else store.saveRecord(record)) ||
                    store.records().any { it.id == record.id }
            }
            session = active
            if (active.finished) {
                progress?.let { store.saveProgress(it.key, it.next, it.recite) }
                notice = if (inkSaved) "学习记录已保存。"
                    else "学习记录已保存，但仍有笔迹未能写入题库；请回到对应题目重试保存。"
                refresh()
            } else notice = "保存未完成，当前答案已锁定。请点击重试保存。"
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
    LaunchedEffect(session?.id, session?.finished) { callback(session?.let { !it.finished } == true) }
    DisposableEffect(Unit) { onDispose { callback(false) } }
    LaunchedEffect(session?.id, session?.locked) {
        while (session?.mode == StudyMode.EXAM && session?.locked == false) {
            clock = System.nanoTime()
            if (session?.remainingSeconds(clock) == 0) { settle(auto = true); break }
            delay(400)
        }
    }
    val activeResult = session?.let { it.results[it.index] }
    LaunchedEffect(session?.id, session?.index, activeResult) {
        val active = session ?: return@LaunchedEffect
        if (active.mode == StudyMode.INSTANT && activeResult?.correct == true && activeResult.autoScored &&
            store.setting("practice_auto_next_enabled", "false") == "true" && active.index < active.refs.lastIndex) {
            delay(650)
            if (session?.id == active.id && session?.index == active.index && session?.locked == false) moveTo(active.index + 1)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (exam) "模拟考试" else "刷题练习", style = MaterialTheme.typography.headlineMedium)
        if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.primary)
        val active = session
        if (active == null) {
            val source = launch?.refs ?: studyScopeSources(sources, setup.scope)
            val slashed = store.slashed().map { "${it.bankId}#${it.questionKey}" }.toSet()
            val pool = selectStudyQuestions(source, StudySelectionConfig(allowedTypes = setup.types, exam = exam), slashed).refs
            val progressKey = studyProgressKey(sources, setup.scope, setup.types)
            val savedProgress = if (launch != null) 0 else store.progress(progressKey, setup.mode == StudyMode.RECITE)
                .coerceAtMost((pool.size - 1).coerceAtLeast(0))
            if (sources.isEmpty() && launch == null) Text("请先导入题库，然后开始学习。")
            else StudySetupPanel(setup, exam, sources, launch, pool.size, savedProgress,
                onChange = { setup = it; notice = "" },
                onStart = { runAction {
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
                    val picked = selectStudyQuestions(source, StudySelectionConfig(setup.types, count,
                        randomize = exam || setup.random, preferUnseen = setup.preferUnseen, startIndex = start,
                        exam = exam, typeCounts = counts), slashed, store.practicedQuestionKeys())
                    check(picked.refs.isNotEmpty()) { "没有可用于本次学习的题目，请调整范围、题型或题数。" }
                    val scopeLabel = launch?.label ?: when {
                        setup.scope.startsWith("BANK:") -> source.firstOrNull()?.bankName ?: "题库"
                        setup.scope.startsWith("GROUP:") -> setup.scope.removePrefix("GROUP:")
                        else -> "全部题库"
                    }
                    val batch = if (setup.mode == StudyMode.BATCH) setup.batchSize.toIntOrNull()?.takeIf { it > 0 } ?: error("每组题数必须大于 0。") else 10
                    if (launch == null) saveStudySetup(store, setup, exam)
                    session = StudySession.create(picked.refs, if (exam) StudyMode.EXAM else setup.mode, scopeLabel,
                        batchSize = batch, durationMinutes = minutes, typeScores = scores,
                        equalTotalScore = if (exam && !setup.byType) 100.0 else null,
                        scopeType = if (launch == null && !setup.scope.startsWith("BANK:")) "GROUP" else null,
                        source = launch?.source ?: "练习")
                    progress = if (!exam && !setup.random && launch == null)
                        SessionProgress(progressKey, picked.startIndex, picked.nextProgressIndex, setup.mode == StudyMode.RECITE) else null
                    notice = ""
                } })
        } else {
            val ref = active.current
            val question = ref.question
            val result = active.feedbackAt(active.index)
            val answer = active.answerAt(active.index)
            val canAnswer = !active.locked && active.mode != StudyMode.RECITE &&
                (active.mode == StudyMode.EXAM || active.index !in active.results)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${active.scopeLabel} · ${active.mode.label}", style = MaterialTheme.typography.titleMedium)
                Text("第 ${active.index + 1} / ${active.refs.size} 题 · ${studyTypeLabel(question.type)}")
                if (exam && !active.finished) {
                    val remaining = active.remainingSeconds(clock)
                    Text("剩余 ${remaining / 60}:${(remaining % 60).toString().padStart(2, '0')}", color = MaterialTheme.colorScheme.primary)
                }
            }
            if (active.mode == StudyMode.BATCH) Text("本组 ${active.currentBatchIndexes.first() + 1}–${active.currentBatchIndexes.last() + 1} 题${if (active.batchSubmitted) " · 已提交" else " · 提交本组后显示答案"}")
            if (active.finished) {
                val record = active.pendingRecord!!
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${if (record.autoSubmitted) "时间到，已自动交卷" else "本次学习已完成"}", style = MaterialTheme.typography.titleLarge)
                        val graded = record.questionResults.count { it.autoScored }
                        Text("共 ${record.total} 题，可判分答对 ${record.correct} / $graded 题。")
                        if (exam) Text("得分 ${formatStudyScore(record.earnedScore)} / ${formatStudyScore(record.totalScore)}")
                        Text("用时 ${record.durationSeconds ?: 0} 秒，可在学习记录中再次查看。")
                        Button(onClick = {
                            if (flushPendingInk()) { session = null; notice = "" }
                            else notice = "还有笔迹未保存，请先在题目下方点击“重试保存”。"
                        }) { Text("返回设置") }
                    }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${ref.bankName} · ${question.number.ifBlank { "第 ${active.index + 1} 题" }}", style = MaterialTheme.typography.labelLarge)
                    Text(LatexDisplayFormatter.format(question.question), style = MaterialTheme.typography.titleLarge)
                    key(ref.bankId, question.id) {
                        CompositionLocalProvider(LocalQuestionInkDraft provides inkDrafts.get(ref.bankId, question.id, question.inkStrokes)) {
                            questionMedia(question) { replaceCurrent(it) }
                        }
                    }
                    StudyAnswerEditor(question, answer, canAnswer,
                        shuffle = store.setting(if (exam) "exam_option_shuffle_enabled" else "practice_option_shuffle_enabled", "false") == "true",
                        shuffleSeed = (active.id + studyQuestionKey(ref)).hashCode(),
                        onAnswer = { values -> runAction {
                            session = session?.withAnswer(active.index, values)
                            if (!exam && active.mode == StudyMode.INSTANT && question.type in setOf(QuestionType.SINGLE, QuestionType.JUDGE) &&
                                store.setting("practice_auto_submit_enabled", "true") == "true") submitAt(active.index)
                            val autoNext = if (exam) store.setting("exam_auto_next_enabled", "false") == "true"
                                else active.mode == StudyMode.BATCH && store.setting("practice_batch_auto_next_enabled", "false") == "true"
                            if (session?.shouldAdvanceOnAnswer(autoNext) == true) moveTo(active.index + 1)
                        } })
                    if (result != null) {
                        Text(if (result.autoScored) if (result.correct) "回答正确" else "回答错误" else "本题不自动判分", style = MaterialTheme.typography.titleMedium)
                        Text("参考答案：${LatexDisplayFormatter.format(result.answerText)}")
                        if (question.analysis.isNotBlank()) Text("解析：\n${LatexDisplayFormatter.format(question.analysis)}")
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!exam && active.mode == StudyMode.INSTANT && !active.locked && active.index !in active.results)
                            Button(onClick = { runAction { submitAt(active.index) } }, enabled = active.isAnswered(active.index)) { Text("提交本题") }
                        OutlinedButton(onClick = { moveTo(active.index - 1) }, enabled = active.index >
                            (if (active.mode == StudyMode.BATCH && !active.finished) active.currentBatchIndexes.first() else 0)) { Text("上一题") }
                        val last = if (active.mode == StudyMode.BATCH && !active.finished) active.currentBatchIndexes.last() else active.refs.lastIndex
                        OutlinedButton(onClick = { moveTo(active.index + 1) }, enabled = active.index < last &&
                            (exam || active.mode != StudyMode.INSTANT || active.index in active.results || store.setting("practice_next_requires_result", "false") != "true")) { Text("下一题") }
                        OutlinedButton(onClick = { answerSheet = true }) { Text("答题卡 · ${active.answeredCount}/${active.refs.size}") }
                        key(favoriteRevision) {
                            OutlinedButton(onClick = { runAction { store.toggleFavorite(ref); refresh() } }) {
                                Text(if (store.isFavorited(ref.bankId, question.id)) "取消收藏" else "收藏")
                            }
                        }
                        if (!exam && !active.locked && store.setting("practice_slash_enabled", "false") == "true")
                            OutlinedButton(onClick = { runAction { store.setSlashed(ref.bankId, question.id, true); notice = "已斩题，下次组题时排除；可在斩题列表恢复。"; refresh() } }) { Text("斩题") }
                        if (!exam && !active.locked && store.setting("practice_quick_edit_enabled", "false") == "true")
                            OutlinedButton(onClick = { editQuestion = question }) { Text("快速编辑") }
                    }
                }
            }
            if (!active.finished) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (active.mode == StudyMode.BATCH && !active.locked) {
                        if (!active.batchSubmitted) Button(onClick = { runAction {
                            active.currentBatchIndexes.forEach { index -> submitAt(index) }
                            notice = "本组已提交，可查看答案和解析。"
                        } }) { Text("提交本组") }
                        else if (active.currentBatchIndexes.last() < active.refs.lastIndex)
                            Button(onClick = { session = session?.nextBatch(); session?.let { moveTo(it.index) } }) { Text("下一组") }
                    }
                    if (active.locked) Button(onClick = { settle() }) { Text("重试保存") }
                    else Button(onClick = { finishConfirm = true }) { Text(if (exam) "交卷" else "完成并保存") }
                }
            }
            if (!exam && aiProfileStore != null) key(active.id, ref.bankId, question.id) {
                AiSingleQuestionPanel(question, answer, result != null, aiProfileStore, aiService,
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
                    })
            }
        }
    }
    if (finishConfirm) AlertDialog(onDismissRequest = { finishConfirm = false },
        title = { Text(if (exam) "确认交卷？" else "完成本次学习？") },
        text = { Text(if (session?.mode == StudyMode.RECITE) "保存本次背题记录，不计入判分和错题统计。" else
            "已完整填写 ${session?.answeredCount ?: 0} / ${session?.refs?.size ?: 0} 题。未提交题按当前草稿或未作答处理，并保存本次记录。") },
        confirmButton = { TextButton(onClick = { finishConfirm = false; settle() }) { Text("确认保存") } },
        dismissButton = { TextButton(onClick = { finishConfirm = false }) { Text("返回作答") } })
    if (answerSheet) session?.let { active ->
        AlertDialog(onDismissRequest = { answerSheet = false }, title = { Text("答题卡") },
            text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("✓ 已填完整答案 · ○ 未填完整；练习提交后可查看对错。")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val indexes = if (active.mode == StudyMode.BATCH && !active.finished) active.currentBatchIndexes else active.refs.indices.toList()
                    indexes.forEach { index ->
                        val feedback = active.feedbackAt(index)
                        val prefix = if (feedback?.autoScored == true) if (feedback.correct) "对" else "错" else if (active.isAnswered(index)) "✓" else "○"
                        OutlinedButton(onClick = { moveTo(index); answerSheet = false }) { Text("$prefix ${index + 1}") }
                    }
                }
            } }, confirmButton = { TextButton(onClick = { answerSheet = false }) { Text("关闭") } })
    }
    editQuestion?.let { original -> StudyQuickEditDialog(original, onDismiss = { editQuestion = null }, onSave = { proposed -> replaceCurrent(proposed); editQuestion = null }) }
}

internal fun formatStudyScore(value: Double?): String = value?.let { "%.2f".format(java.util.Locale.ROOT, it).trimEnd('0').trimEnd('.') } ?: "0"

@Composable
private fun StudyQuickEditDialog(question: Question, onDismiss: () -> Unit, onSave: (Question) -> Unit) {
    var stem by remember(question) { mutableStateOf(question.question) }
    var options by remember(question) { mutableStateOf(question.options.joinToString("\n") { "${it.key}. ${it.text}" }) }
    var answer by remember(question) { mutableStateOf(question.answer.joinToString(if (question.type == QuestionType.SHORT) "\n\n" else "、")) }
    var analysis by remember(question) { mutableStateOf(question.analysis) }
    var warning by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("快速编辑题目") }, text = {
        Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(stem, { stem = it }, label = { Text("题干") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            if (question.options.isNotEmpty()) OutlinedTextField(options, { options = it }, label = { Text("选项，每行 A. 内容") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            if (question.blankAnswers.isEmpty() && question.clozeItems.isEmpty()) OutlinedTextField(answer, { answer = it }, label = { Text("参考答案") }, modifier = Modifier.fillMaxWidth())
            else Text("逐空答案保留原配置；可在题库编辑中修改逐空内容。")
            OutlinedTextField(analysis, { analysis = it }, label = { Text("解析") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            if (warning.isNotBlank()) Text(warning, color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = { TextButton(onClick = {
        runCatching {
            require(stem.isNotBlank()) { "题干不能为空。" }
            val parsed = if (question.options.isEmpty()) question.options else options.lines().filter { it.isNotBlank() }.map { line ->
                val match = Regex("^\\s*([A-Za-z])\\s*[.．、:：)）]\\s*(.+)$").matchEntire(line)
                    ?: error("选项格式应为 A. 内容，且每行一个。")
                Option(match.groupValues[1].uppercase(), match.groupValues[2])
            }
            require(parsed.map { it.key }.distinct().size == parsed.size) { "选项键不能重复。" }
            val answers = if (question.type == QuestionType.SHORT) listOf(answer.trim()) else if (question.type == QuestionType.BLANK) listOf(answer.trim())
                else answer.split(Regex("[\\s,，、;/；]+")).filter { it.isNotBlank() }.map(String::uppercase)
            if (question.type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE)) {
                require(parsed.isNotEmpty() && parsed.all { it.text.isNotBlank() }) { "请补全选项内容。" }
                require(answers.all { value -> parsed.any { it.key.equals(value, ignoreCase = true) } }) { "参考答案中有不存在的选项。" }
                if (question.type == QuestionType.SINGLE) require(answers.size <= 1) { "单选题只能有一个参考答案。" }
            }
            onSave(question.copy(question = stem.trim(), options = parsed,
                answer = if (question.blankAnswers.isEmpty() && question.clozeItems.isEmpty()) answers else question.answer, analysis = analysis))
        }.onFailure { warning = it.message ?: "保存失败。" }
    }) { Text("保存") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
