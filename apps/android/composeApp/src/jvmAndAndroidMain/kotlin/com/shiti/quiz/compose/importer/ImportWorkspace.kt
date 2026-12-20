package com.shiti.quiz.compose.importer

import com.shiti.quiz.core.study.AnswerTokenParser

import com.shiti.quiz.importer.assets.QuestionImageBinder
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.*
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiFeatureService
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.ai.ShitiAiClient
import com.shiti.quiz.compose.ai.AiBankToolsPanel
import com.shiti.quiz.ai.DefaultAiFeatureService
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.compose.study.studyTypeLabel
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiLazyPage
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiPageHeader
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTextFieldShape
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.core.text.LatexDisplayFormatter
import com.shiti.quiz.compose.text.QuestionText
import com.shiti.quiz.data.BackupCodec
import com.shiti.quiz.data.BackupPreview
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.ImportWarning
import com.shiti.quiz.importer.validate.ImportValidator
import com.shiti.quiz.importer.parser.QuizImportParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** 跨页面保留导入核对草稿；避免切到侧栏后丢失，也避免旧文档内容被重复注入。 */
@Stable
class ImportWorkspaceState {
    var name by mutableStateOf("")
    var group by mutableStateOf("未分组")
    var text by mutableStateOf("")
    var answers by mutableStateOf("")
    var images by mutableStateOf(emptyList<ExtractedImportImage>())
    var questions by mutableStateOf(emptyList<Question>())
        private set
    var sourceWarnings by mutableStateOf(emptyList<ImportWarning>())
        private set
    var validationWarnings by mutableStateOf(emptyList<ImportWarning>())
        private set
    val warnings: List<ImportWarning> get() = (sourceWarnings + validationWarnings).distinct()
    var onlyAnomalies by mutableStateOf(false)
    var needsRevalidation by mutableStateOf(false)
        private set
    private val editedQuestionIds = mutableSetOf<String>()
    private var sourceQuestionIdsByNumber = emptyMap<String, Set<String>>()
    private var reviewedQuestionWarningsById = emptyMap<String, Set<ImportWarning>>()
    private val answerDrafts = mutableStateMapOf<String, String>()
    var status by mutableStateOf("")
    var backupBytes by mutableStateOf<ByteArray?>(null)
    var backupPreview by mutableStateOf<BackupPreview?>(null)
    var appendBankId by mutableStateOf<String?>(null)

    internal fun applyInitial(content: ImportedContent) {
        text = content.text
        images = content.images.toList()
        name = content.sourceName.substringBeforeLast('.')
        answers = ""
        clearQuestions()
        backupBytes = null
        backupPreview = null
        appendBankId = null
        status = content.warnings.joinToString("；")
    }

    internal fun setParsed(result: com.shiti.quiz.importer.model.ImportResult) {
        questions = result.questions
        validationWarnings = ImportValidator.validate(result.questions)
        reviewedQuestionWarningsById = result.questions.associate { question ->
            question.id to ImportValidator.validate(listOf(question)).toSet()
        }
        sourceWarnings = result.warnings.filterNot { it in validationWarnings }
        sourceQuestionIdsByNumber = result.questions.groupBy { it.number }
            .mapValues { (_, grouped) -> grouped.map { it.id }.toSet() }
        editedQuestionIds.clear()
        answerDrafts.clear()
        needsRevalidation = false
        onlyAnomalies = false
    }

    internal fun updateQuestions(updated: List<Question>, editedQuestionId: String? = null) {
        val updatedById = updated.associateBy { it.id }
        questions.forEach { previous ->
            val next = updatedById[previous.id]
            if (previous.id == editedQuestionId || previous != next) editedQuestionIds += previous.id
            if (next == null || previous.type != next.type || previous.answer != next.answer || previous.blankAnswers != next.blankAnswers) {
                answerDrafts.remove(previous.id)
            }
        }
        questions = updated
        needsRevalidation = true
    }

    internal fun answerDraft(question: Question): String = answerDrafts[question.id] ?: when {
        question.type == QuestionType.BLANK && question.blankAnswers.isNotEmpty() ->
            question.blankAnswers.joinToString("；") { it.joinToString("|") }
        question.type == QuestionType.ORDERING -> question.answer.joinToString(" → ")
        else -> question.answer.joinToString("；")
    }

    internal fun updateAnswerDraft(questionId: String, text: String) {
        val index = questions.indexOfFirst { it.id == questionId }
        if (index < 0) return
        val updated = ImportQuestionEditing.updateAnswers(questions[index], text)
        updateQuestions(questions.toMutableList().apply { set(index, updated) }, questionId)
        // Keep the text being typed independent of the normalized answer used for grading.
        answerDrafts[questionId] = text
    }

    internal fun revalidate() {
        sourceWarnings = sourceWarnings.filterNot { warning ->
            val questionIds = warning.questionNumber?.let(sourceQuestionIdsByNumber::get)
            // A number alone cannot identify one question when chapter numbering repeats.
            !questionIds.isNullOrEmpty() && questionIds.all { it in editedQuestionIds }
        }
        questions = questions.map { question ->
            if (question.id in editedQuestionIds) question.copy(warnings = emptyList()) else question
        }
        validationWarnings = ImportValidator.validate(questions)
        editedQuestionIds.clear()
        needsRevalidation = false
    }

    internal fun prepareToSave(): Boolean {
        if (needsRevalidation) revalidate()
        val currentWarningsByQuestionId = questions.associate { question ->
            question.id to ImportValidator.validate(listOf(question)).toSet()
        }
        val hasNewQuestionIssue = currentWarningsByQuestionId.any { (questionId, currentWarnings) ->
            val reviewedWarnings = reviewedQuestionWarningsById[questionId].orEmpty()
            currentWarnings.any { warning ->
                warning.level != com.shiti.quiz.importer.model.WarningLevel.NORMAL && warning !in reviewedWarnings
            }
        }
        // The first save surfaces new issues for review; the next explicit save acknowledges them.
        reviewedQuestionWarningsById = currentWarningsByQuestionId
        if (hasNewQuestionIssue) {
            status = "保存前校验发现新问题，请核对提示；确认后再次点击保存。"
            return false
        }
        return true
    }

    internal fun clearQuestions() {
        questions = emptyList()
        sourceWarnings = emptyList()
        validationWarnings = emptyList()
        editedQuestionIds.clear()
        sourceQuestionIdsByNumber = emptyMap()
        reviewedQuestionWarningsById = emptyMap()
        answerDrafts.clear()
        needsRevalidation = false
        onlyAnomalies = false
    }

    internal fun clearAfterSave() {
        name = ""
        group = "未分组"
        text = ""
        answers = ""
        images = emptyList()
        clearQuestions()
        status = ""
        backupBytes = null
        backupPreview = null
        appendBankId = null
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportWorkspace(
    database: QuizDatabase,
    store: QuestionBankStore,
    platform: PlatformServices,
    state: ImportWorkspaceState,
    onSaved: (String) -> Unit,
    initialContent: ImportedContent? = null,
    onInitialContentConsumed: () -> Unit = {},
    aiProfileStore: AiProfileStore? = null,
    aiService: AiFeatureService = DefaultAiFeatureService(),
    aiBatchSize: Int = 5
) {
    val codec = remember(database, platform) { BackupCodec(database, platform.assetRoot) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val operations = remember(database, platform) { ImportOperationGuard() }
    var busy by remember { mutableStateOf(false) }
    var replaceConfirm by remember { mutableStateOf(false) }
    var backupPreviewError by remember(state, initialContent) { mutableStateOf<String?>(null) }
    val banks = store.banks()

    DisposableEffect(operations) { onDispose { operations.close() } }
    LaunchedEffect(initialContent) {
        initialContent?.let {
            operations.invalidate()
            state.applyInitial(it)
            onInitialContentConsumed()
        }
    }

    fun edit(action: () -> Unit) {
        if (busy) return
        operations.invalidate()
        action()
    }
    fun operation(action: suspend (ImportOperationGuard.Request) -> Unit) {
        val request = operations.begin() ?: return
        busy = true
        scope.launch {
            try { action(request) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { operations.applyIfCurrent(request) { state.status = error.message ?: "操作失败，请重试。" } }
            finally { if (operations.finish(request)) busy = false }
        }
    }

    if (replaceConfirm) AlertDialog(
        onDismissRequest = { replaceConfirm = false },
        title = { Text("替换当前全部内容？") },
        text = { Text("这会替换本机题库和学习数据。当前设备的接口配置和凭据会保留。") },
        confirmButton = {
            TextButton(onClick = {
                replaceConfirm = false
                operation { request ->
                    val bytes = state.backupBytes ?: return@operation
                    val message = withContext(Dispatchers.IO) { codec.restore(bytes, true) }
                    operations.applyIfCurrent(request) { state.clearAfterSave(); state.status = message; onSaved(store.banks().firstOrNull()?.id.orEmpty()) }
                }
            }) { Text("确认替换", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { replaceConfirm = false }) { Text("取消") } }
    )

    ShitiLazyPage(listState = listState) {
        item {
            ShitiPageHeader(
                kicker = "导入题库",
                title = "导入题库",
                subtitle = "支持文本、CSV、Word、Excel、文字层 PDF 本地导入、双文件答案，以及手机 JSON/ZIP 备份。扫描版 PDF 请使用文档识别。图片保存在本机应用目录。"
            )
        }

        item {
            ShitiCard {
                ShitiSectionHeader("1. 选择来源与基本信息", icon = ShitiIcons.ImportExport)
                val appendTarget = banks.firstOrNull { it.id == state.appendBankId }
                val metadataEditable = !busy && appendTarget == null
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth < 480.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = state.name,
                                onValueChange = { value -> edit { state.name = value } },
                                enabled = metadataEditable,
                                label = { Text("题库名称") },
                                supportingText = if (appendTarget != null) ({ Text("追加到「${appendTarget.name}」，沿用目标题库名称与分组") }) else null,
                                singleLine = true,
                                shape = ShitiTextFieldShape,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = state.group,
                                onValueChange = { value -> edit { state.group = value } },
                                enabled = metadataEditable,
                                label = { Text("分组") },
                                singleLine = true,
                                shape = ShitiTextFieldShape,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = state.name,
                                onValueChange = { value -> edit { state.name = value } },
                                enabled = metadataEditable,
                                label = { Text("题库名称") },
                                supportingText = if (appendTarget != null) ({ Text("追加到「${appendTarget.name}」，沿用目标题库名称与分组") }) else null,
                                singleLine = true,
                                shape = ShitiTextFieldShape,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = state.group,
                                onValueChange = { value -> edit { state.group = value } },
                                enabled = metadataEditable,
                                label = { Text("分组") },
                                singleLine = true,
                                shape = ShitiTextFieldShape,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(enabled = !busy, onClick = {
                        operation { request ->
                            val document = withContext(Dispatchers.IO) { platform.chooseImportDocument() } ?: return@operation
                            if (!operations.applyIfCurrent(request) {
                                state.backupPreview = null
                                state.backupBytes = null
                                state.status = ""
                                backupPreviewError = null
                            }) return@operation
                            if (document.name.endsWith(".json", true) || document.name.endsWith(".zip", true)) {
                                val preview = try {
                                    withContext(Dispatchers.IO) { codec.preview(document.bytes) }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    operations.applyIfCurrent(request) {
                                        backupPreviewError = error.message ?: "备份预览失败，请检查文件。"
                                    }
                                    return@operation
                                }
                                operations.applyIfCurrent(request) { state.backupPreview = preview; state.backupBytes = document.bytes; state.status = "备份已读取，请核对摘要并选择恢复方式。" }
                            } else {
                                val content = withContext(Dispatchers.IO) { DocumentImporter(platform::saveImage).decode(document.bytes, document.name) }
                                operations.applyIfCurrent(request) {
                                    state.text = content.text
                                    state.images = content.images
                                    state.clearQuestions()
                                    state.answers = ""
                                    state.name = document.name.substringBeforeLast('.')
                                    state.appendBankId = null
                                    state.status = "已读取 ${content.images.size} 张图片。" + content.warnings.joinToString("；")
                                }
                            }
                        }
                    }) { Text("选择题库或备份") }
                    OutlinedButton(enabled = !busy, onClick = {
                        operation { request ->
                            val document = withContext(Dispatchers.IO) { platform.chooseImportDocument() } ?: return@operation
                            val decoded = withContext(Dispatchers.IO) { decodeAnswerDocument(document.bytes, document.name) }
                            operations.applyIfCurrent(request) { state.answers = decoded; state.clearQuestions(); state.status = "答案文件已读取。" }
                        }
                    }) { Text("选择答案文件") }
                }
                backupPreviewError?.let { ShitiNoticeBanner(it, ShitiTone.Error) }
            }
        }

        item {
            ShitiCard {
                ShitiSectionHeader("2. 编辑与解析原文", icon = ShitiIcons.Article)
                OutlinedTextField(
                    value = state.text,
                    onValueChange = { value -> edit { state.text = value; state.clearQuestions(); state.status = "" } },
                    enabled = !busy,
                    label = { Text("题目原文") },
                    placeholder = { Text("支持 Markdown 题号/选项，以及独立的 Answer:、Explanation: 字段行。") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 170.dp, max = 280.dp)
                )
                OutlinedTextField(
                    value = state.answers,
                    onValueChange = { value -> edit { state.answers = value; state.clearQuestions(); state.status = "" } },
                    enabled = !busy,
                    label = { Text("答案原文（双文件导入时填写）") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 150.dp)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(enabled = !busy && state.text.isNotBlank(), onClick = {
                        operation { request ->
                            val inputText = state.text; val inputAnswers = state.answers; val inputImages = state.images.toList()
                            val result = withContext(Dispatchers.Default) {
                                QuestionImageBinder.attach(
                                    if (inputAnswers.isBlank()) QuizImportParser.parseStandardText(inputText)
                                    else QuizImportParser.parseDualText(inputText, inputAnswers),
                                    inputImages
                                )
                            }
                            operations.applyIfCurrent(request) { state.setParsed(result); state.status = "识别 ${result.questions.size} 道题。" }
                        }
                    }) { Text("解析并核对") }
                    if (aiProfileStore != null) OutlinedButton(enabled = !busy && state.text.isNotBlank(), onClick = {
                        operation { request ->
                            val inputText = state.text; val inputAnswers = state.answers; val inputImages = state.images.toList()
                            val generated = withContext(Dispatchers.IO) {
                                val profile = aiProfileStore.load() ?: error("请先配置 AI 接口。")
                                ShitiAiClient.recognizeQuestions(profile.apiBaseUrl, profile.apiKey, profile.modelName, inputText, inputAnswers, profile.timeoutSeconds)
                            }
                            val prepared = withContext(Dispatchers.Default) { AiImportPreparation.prepare(generated, inputImages) }
                            operations.applyIfCurrent(request) { state.setParsed(prepared); state.status = "AI 识别 ${prepared.questions.size} 题，请核对后保存。" }
                        }
                    }) {
                        Icon(ShitiIcons.Sparkles, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("AI 识别原文")
                    }
                    if (aiProfileStore != null && state.questions.isNotEmpty()) OutlinedButton(enabled = !busy, onClick = {
                        operation { request ->
                            val inputText = state.text; val inputAnswers = state.answers; val inputImages = state.images.toList(); val inputQuestions = state.questions.toList()
                            val generated = withContext(Dispatchers.IO) {
                                val profile = aiProfileStore.load() ?: error("请先配置 AI 接口。")
                                ShitiAiClient.refactorQuestions(profile.apiBaseUrl, profile.apiKey, profile.modelName, inputText, inputAnswers, inputQuestions, emptyList(), profile.timeoutSeconds)
                            }
                            val prepared = withContext(Dispatchers.Default) { AiImportPreparation.prepare(generated, inputImages) }
                            operations.applyIfCurrent(request) {
                                state.setParsed(prepared)
                                if (!generated.structuredUsable && !generated.cleanedText.isNullOrBlank()) { state.text = generated.cleanedText!!; state.answers = generated.cleanedAnswerText.orEmpty() }
                                state.status = "AI 重构已生成，请重新核对。"
                            }
                        }
                    }) { Text("AI 重构") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (state.status.isNotBlank()) {
                    val tone = when {
                        state.status.contains("失败") || state.status.contains("请先配置") -> ShitiTone.Error
                        state.status.contains("警告") || state.status.contains("异常") || state.status.contains("注意") -> ShitiTone.Warning
                        else -> ShitiTone.Primary
                    }
                    ShitiNoticeBanner(state.status, tone)
                }
                if (state.warnings.isNotEmpty()) {
                    Text("当前 ${state.warnings.count { it.level == com.shiti.quiz.importer.model.WarningLevel.ERROR }} 条错误、${state.warnings.count { it.level == com.shiti.quiz.importer.model.WarningLevel.WARNING }} 条警告。可按异常题筛选，修改后点击重新校验。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        state.backupPreview?.let { preview ->
            item {
                ShitiCard(tone = ShitiTone.Primary) {
                    ShitiSectionHeader("备份预览", icon = ShitiIcons.LibraryBooks)
                    Text("${preview.bankCount} 个题库 · ${preview.questionCount} 道题 · ${preview.assetCount} 张图片\n错题 ${preview.wrongCount} · 收藏 ${preview.favoriteCount} · 斩题 ${preview.slashedCount} · 记录 ${preview.recordCount}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(enabled = !busy, onClick = {
                            operation { request ->
                                val bytes = state.backupBytes ?: return@operation
                                val message = withContext(Dispatchers.IO) { codec.restore(bytes, false) }
                                operations.applyIfCurrent(request) { state.clearAfterSave(); state.status = message; onSaved(store.banks().firstOrNull()?.id.orEmpty()) }
                            }
                        }) { Text("导入副本") }
                        OutlinedButton(enabled = !busy, onClick = { replaceConfirm = true }) { Text("替换内容") }
                    }
                }
            }
        }

        if (state.questions.isNotEmpty()) {
            val allQuestions = state.questions
            val warnings = state.warnings
            val anomalousIds = warnings.filter { it.level != com.shiti.quiz.importer.model.WarningLevel.NORMAL }.flatMap { warning ->
                allQuestions.filter { it.number == warning.questionNumber }.map { it.id }
            }.toSet()
            val questions = if (state.onlyAnomalies) allQuestions.filter { it.id in anomalousIds } else allQuestions
            val questionStartIndex = 4 + (if (state.backupPreview != null) 1 else 0) + warnings.size
            item {
                ShitiCard {
                    ShitiSectionHeader("3. 核对并保存（显示 ${questions.size} / ${allQuestions.size} 道题）", icon = Icons.Rounded.Check) {
                        Button(enabled = !busy && (state.name.isNotBlank() || state.appendBankId != null), onClick = save@ {
                            if (!state.prepareToSave()) return@save
                            val inputQuestions = state.questions.toList()
                            operation { request ->
                                val id = state.appendBankId ?: UUID.randomUUID().toString()
                                val target = banks.firstOrNull { it.id == id }
                                val savedName = target?.name ?: state.name.trim()
                                val savedGroup = target?.groupName ?: state.group.trim().ifBlank { "未分组" }
                                if (target == null && banks.any { it.name.trim() == savedName && it.groupName.trim() == savedGroup.trim() }) {
                                    error("同一分组中已有同名题库，请修改题库名称或选择追加。")
                                }
                                // A copied composite question must receive fresh IDs at every identity-bearing level;
                                // otherwise importing the same content twice can collide in nested references.
                                val savedQuestions = inputQuestions.map { question ->
                                    question.copy(
                                        id = UUID.randomUUID().toString(),
                                        subQuestions = question.subQuestions.map { it.copy(id = UUID.randomUUID().toString()) }
                                    )
                                }
                                currentCoroutineContext().ensureActive()
                                withContext(Dispatchers.IO) { store.replaceBank(id, savedName, savedGroup, (if (target == null) emptyList() else store.bankQuestions(id)) + savedQuestions) }
                                operations.applyIfCurrent(request) { state.clearAfterSave(); onSaved(id) }
                            }
                        }) { Text("确认保存") }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(state.onlyAnomalies, { edit { state.onlyAnomalies = !state.onlyAnomalies } }, enabled = !busy && anomalousIds.isNotEmpty(), label = { Text("只看异常题（${anomalousIds.size}）") })
                        val targetOptions = listOf("" to "保存为新建题库") + banks.map { it.id to "追加到：${it.name}" }
                        com.shiti.quiz.compose.ui.ShitiDropdownField(
                            label = "",
                            selectedValue = state.appendBankId.orEmpty(),
                            options = targetOptions,
                            onSelect = { selected -> edit { state.appendBankId = selected.ifBlank { null } } },
                            enabled = !busy,
                            modifier = Modifier.widthIn(min = 200.dp, max = 320.dp)
                        )
                    }
                    if (state.needsRevalidation) {
                        Text("题目已修改，保存时会自动更新校验，也可先点击重新校验。", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(enabled = !busy && state.needsRevalidation, onClick = { state.revalidate() }) {
                        Text("重新校验")
                    }
                    if (warnings.isNotEmpty()) {
                        Text("解析与校验提示（${warnings.size}）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    if (aiProfileStore != null && !busy) AiBankToolsPanel(allQuestions, aiProfileStore, aiService,
                        batchSize = aiBatchSize,
                        embedded = true,
                        onApply = { expected, proposed ->
                        val index = state.questions.indexOf(expected)
                        if (busy || index < 0) false else { edit { state.updateQuestions(state.questions.toMutableList().apply { set(index, proposed) }, expected.id) }; true }
                    })
                }
            }
            itemsIndexed(warnings, key = { index, warning -> "warning-$index-${warning.level}-${warning.questionNumber}-${warning.message}" }) { _, warning ->
                val warningTone = when (warning.level) {
                    com.shiti.quiz.importer.model.WarningLevel.ERROR -> ShitiTone.Error
                    com.shiti.quiz.importer.model.WarningLevel.WARNING -> ShitiTone.Warning
                    com.shiti.quiz.importer.model.WarningLevel.NORMAL -> ShitiTone.Neutral
                }
                ShitiCard(contentPadding = 12.dp, tone = warningTone) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val levelLabel = when (warning.level) {
                                com.shiti.quiz.importer.model.WarningLevel.ERROR -> "错误"
                                com.shiti.quiz.importer.model.WarningLevel.WARNING -> "警告"
                                com.shiti.quiz.importer.model.WarningLevel.NORMAL -> "提示"
                            }
                            Text("$levelLabel${warning.questionNumber?.let { " · 第 $it 题" }.orEmpty()}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Text(warning.message, style = MaterialTheme.typography.bodyMedium)
                        }
                        val matches = warning.questionNumber?.let { number -> allQuestions.filter { it.number == number } }.orEmpty()
                        if (matches.isNotEmpty()) {
                            TextButton(onClick = {
                                val targetIndex = questions.indexOfFirst { it.id == matches.first().id }
                                if (targetIndex >= 0) scope.launch { listState.animateScrollToItem(questionStartIndex + targetIndex) }
                            }) { Text(if (matches.size > 1) "定位首题" else "定位题目") }
                        }
                    }
                }
            }
            if (state.onlyAnomalies && questions.isEmpty()) {
                item { ShitiNoticeBanner("没有可定位到具体题目的异常题。", ShitiTone.Primary) }
            }
            itemsIndexed(questions, key = { _, question -> question.id }) { index, question ->
                ShitiCard(contentPadding = 16.dp) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ShitiStatusBadge("第 ${index + 1} 题", ShitiTone.Primary)
                            ShitiStatusBadge(studyTypeLabel(question.type), ShitiTone.Neutral)
                        }
                        TextButton(enabled = !busy, onClick = { edit { state.updateQuestions(state.questions.filterNot { it.id == question.id }, question.id) } }) {
                            Icon(Icons.Rounded.Delete, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(4.dp))
                            Text("删除此题", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    fun update(updated: Question) {
                        edit {
                            val currentIndex = state.questions.indexOfFirst { it.id == question.id }
                            if (currentIndex >= 0) state.updateQuestions(state.questions.toMutableList().apply { set(currentIndex, updated) }, question.id)
                        }
                    }
                    ImportReviewTextField(question.question, { update(question.copy(question = it)) }, "题干", !busy)
                    question.options.forEachIndexed { optionIndex, option ->
                        ImportReviewTextField(
                            option.text,
                            { value -> update(question.copy(options = question.options.toMutableList().apply { set(optionIndex, option.copy(text = value)) })) },
                            "选项 ${option.key}",
                            !busy
                        )
                    }
                    if (question.type == QuestionType.CLOZE && question.clozeItems.isNotEmpty()) {
                        question.clozeItems.forEachIndexed { itemIndex, item ->
                            ShitiSubCard(contentPadding = 12.dp) {
                                Text("第 ${item.number} 空", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                item.options.forEachIndexed { optionIndex, option ->
                                    ImportReviewTextField(
                                        option.text,
                                        { value ->
                                            update(question.copy(clozeItems = question.clozeItems.toMutableList().apply {
                                                set(itemIndex, item.copy(options = item.options.toMutableList().apply { set(optionIndex, option.copy(text = value)) }))
                                            }))
                                        },
                                        "选项 ${option.key}",
                                        !busy
                                    )
                                }
                                OutlinedTextField(
                                    item.answer,
                                    { value -> update(ImportQuestionEditing.updateClozeAnswer(question, itemIndex, value)) },
                                    enabled = !busy,
                                    label = { Text("第 ${item.number} 空参考答案") },
                                    shape = ShitiTextFieldShape,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    } else if ((question.type == QuestionType.READING || question.type == QuestionType.MATCHING) && question.subQuestions.isNotEmpty()) {
                        question.subQuestions.forEachIndexed { subIndex, sub ->
                            val subLabel = sub.number.ifBlank { (subIndex + 1).toString() }
                            val subAns = when (sub.type) {
                                QuestionType.ORDERING -> sub.answer.joinToString(" → ")
                                QuestionType.BLANK -> if (sub.blankAnswers.isNotEmpty()) sub.blankAnswers.joinToString("；") { it.joinToString("|") } else sub.answer.joinToString("；")
                                else -> sub.answer.joinToString("；")
                            }
                            ShitiSubCard(contentPadding = 12.dp) {
                                Text("第 $subLabel 小题（${studyTypeLabel(sub.type)}）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                ImportReviewTextField(
                                    sub.question,
                                    { value -> update(ImportQuestionEditing.updateSubQuestion(question, subIndex) { it.copy(question = value) }) },
                                    "小题题干",
                                    !busy
                                )
                                sub.options.forEachIndexed { optionIndex, option ->
                                    ImportReviewTextField(
                                        option.text,
                                        { value ->
                                            update(ImportQuestionEditing.updateSubQuestion(question, subIndex) { old ->
                                                old.copy(options = old.options.toMutableList().apply { set(optionIndex, option.copy(text = value)) })
                                            })
                                        },
                                        "选项 ${option.key}",
                                        !busy
                                    )
                                }
                                OutlinedTextField(
                                    subAns,
                                    { value ->
                                        val nextSub = when (sub.type) {
                                            QuestionType.BLANK -> {
                                                val groups = value.split('；', ';').map { it.split('|').map(String::trim).filter(String::isNotBlank) }.filter { it.isNotEmpty() }
                                                sub.copy(blankAnswers = groups, answer = groups.mapNotNull { it.firstOrNull() })
                                            }
                                            QuestionType.SHORT -> sub.copy(answer = listOf(value).filter(String::isNotBlank))
                                            QuestionType.ORDERING -> sub.copy(answer = AnswerTokenParser.parseOrderedSequence(value, sub.options.map { it.key }))
                                            else -> sub.copy(answer = value.split('；', ';', '、', ',', ' ').map { it.trim().uppercase() }.filter(String::isNotBlank))
                                        }
                                        update(ImportQuestionEditing.updateSubQuestion(question, subIndex) { nextSub })
                                    },
                                    enabled = !busy,
                                    label = { Text("第 $subLabel 小题参考答案") },
                                    shape = ShitiTextFieldShape,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                ImportReviewTextField(
                                    sub.analysis,
                                    { value -> update(ImportQuestionEditing.updateSubQuestion(question, subIndex) { it.copy(analysis = value) }) },
                                    "小题解析",
                                    !busy
                                )
                            }
                        }
                    } else OutlinedTextField(
                        state.answerDraft(question),
                        { value -> edit { state.updateAnswerDraft(question.id, value) } },
                        enabled = !busy,
                        label = {
                            Text(
                                when (question.type) {
                                    QuestionType.BLANK -> "参考答案（每空用分号分隔，备选用 | 分隔）"
                                    QuestionType.ORDERING -> "参考答案（按正确顺序，如 C→A→D→B）"
                                    QuestionType.WORD_BANK -> "参考答案（按空位顺序，如 C；A；E）"
                                    QuestionType.INDEFINITE -> "参考答案（不定项，用分号分隔）"
                                    else -> "参考答案（多项或多空用分号分隔）"
                                }
                            )
                        },
                        shape = ShitiTextFieldShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ImportReviewTextField(question.analysis, { update(question.copy(analysis = it)) }, "解析", !busy)
                    question.images.forEach { asset ->
                        val bitmap = remember(asset.localPath) { platform.decodeImage(asset.localPath) }
                        if (bitmap != null) Image(bitmap, asset.sourceName, Modifier.fillMaxWidth().heightIn(max = 260.dp), contentScale = ContentScale.Fit)
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportReviewTextField(value: String, onValueChange: (String) -> Unit, label: String, enabled: Boolean) {
    val formatted = remember(value) { LatexDisplayFormatter.format(value) }
    val preview: (@Composable () -> Unit)? = if (formatted != value) ({ QuestionText("显示预览：$value") }) else null
    OutlinedTextField(
        value, onValueChange,
        enabled = enabled,
        label = { Text(label) },
        supportingText = preview,
        shape = ShitiTextFieldShape,
        modifier = Modifier.fillMaxWidth()
    )
}
