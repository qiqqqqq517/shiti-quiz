package com.shiti.quiz.compose.importer

import com.shiti.quiz.importer.assets.QuestionImageBinder
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.ai.ShitiAiClient
import com.shiti.quiz.compose.ai.AiBankToolsPanel
import com.shiti.quiz.ai.DefaultAiFeatureService
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.core.text.LatexDisplayFormatter
import com.shiti.quiz.data.BackupCodec
import com.shiti.quiz.data.BackupPreview
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.parser.QuizImportParser
import com.shiti.quiz.importer.parser.TextImportDecoder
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
    var status by mutableStateOf("")
    var backupBytes by mutableStateOf<ByteArray?>(null)
    var backupPreview by mutableStateOf<BackupPreview?>(null)
    var appendBankId by mutableStateOf<String?>(null)

    internal fun applyInitial(content: ImportedContent) {
        text = content.text
        images = content.images.toList()
        name = content.sourceName.substringBeforeLast('.')
        answers = ""
        questions = emptyList()
        backupBytes = null
        backupPreview = null
        appendBankId = null
        status = content.warnings.joinToString("；")
    }

    internal fun clearAfterSave() {
        name = ""
        group = "未分组"
        text = ""
        answers = ""
        images = emptyList()
        questions = emptyList()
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
    platform: PlatformServices,
    state: ImportWorkspaceState,
    onSaved: (String) -> Unit,
    initialContent: ImportedContent? = null,
    onInitialContentConsumed: () -> Unit = {},
    aiProfileStore: AiProfileStore? = null
) {
    val store = remember(database) { QuestionBankStore(database) }
    val codec = remember(database, platform) { BackupCodec(database, platform.assetRoot) }
    val scope = rememberCoroutineScope()
    val operations = remember(database, platform) { ImportOperationGuard() }
    var busy by remember { mutableStateOf(false) }
    var replaceConfirm by remember { mutableStateOf(false) }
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
        confirmButton = { TextButton(onClick = {
            replaceConfirm = false
            operation { request ->
                val bytes = state.backupBytes ?: return@operation
                val message = withContext(Dispatchers.IO) { codec.restore(bytes, true) }
                operations.applyIfCurrent(request) { state.clearAfterSave(); state.status = message; onSaved(store.banks().firstOrNull()?.id.orEmpty()) }
            }
        }) { Text("确认替换") } }, dismissButton = { TextButton(onClick = { replaceConfirm = false }) { Text("取消") } }
    )

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("导入题库", style = MaterialTheme.typography.headlineMedium); Text("支持文本、CSV、Word、Excel、双文件答案，以及手机 JSON/ZIP 备份。图片会保存在本机应用目录。") }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val appendTarget = banks.firstOrNull { it.id == state.appendBankId }
            OutlinedTextField(
                state.name,
                { value -> edit { state.name = value } },
                enabled = !busy && appendTarget == null,
                label = { Text("题库名称") },
                supportingText = if (appendTarget != null) ({ Text("追加到「${appendTarget.name}」，沿用目标题库名称与分组") }) else null,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(state.group, { value -> edit { state.group = value } }, enabled = !busy && appendTarget == null, label = { Text("分组") }, modifier = Modifier.weight(1f))
        } }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(enabled = !busy, onClick = { operation { request ->
                val document = withContext(Dispatchers.IO) { platform.chooseImportDocument() } ?: return@operation
                if (document.name.endsWith(".json", true) || document.name.endsWith(".zip", true)) {
                    val preview = withContext(Dispatchers.IO) { codec.preview(document.bytes) }
                    operations.applyIfCurrent(request) { state.backupPreview = preview; state.backupBytes = document.bytes; state.status = "备份已读取，请核对摘要并选择恢复方式。" }
                } else {
                    val content = withContext(Dispatchers.IO) { DocumentImporter(platform::saveImage).decode(document.bytes, document.name) }
                    operations.applyIfCurrent(request) {
                        state.text = content.text
                        state.images = content.images
                        state.questions = emptyList()
                        state.answers = ""
                        state.name = document.name.substringBeforeLast('.')
                        state.appendBankId = null
                        state.backupBytes = null
                        state.backupPreview = null
                        state.status = "已读取 ${content.images.size} 张图片。" + content.warnings.joinToString("；")
                    }
                }
            } }) { Text("选择题库或备份") }
            OutlinedButton(enabled = !busy, onClick = { operation { request ->
                val document = withContext(Dispatchers.IO) { platform.chooseImportDocument() } ?: return@operation
                val decoded = withContext(Dispatchers.IO) { TextImportDecoder.decode(document.bytes, document.name).orEmpty() }
                operations.applyIfCurrent(request) { state.answers = decoded; state.questions = emptyList(); state.status = "答案文件已读取。" }
            } }) { Text("选择答案文件") }
        } }
        item { OutlinedTextField(state.text, { value -> edit { state.text = value; state.questions = emptyList() } }, enabled = !busy, label = { Text("题目原文") }, modifier = Modifier.fillMaxWidth().heightIn(min = 170.dp, max = 280.dp)) }
        item { OutlinedTextField(state.answers, { value -> edit { state.answers = value; state.questions = emptyList() } }, enabled = !busy, label = { Text("答案原文（双文件导入时填写）") }, modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 150.dp)) }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(enabled = !busy && state.text.isNotBlank(), onClick = { operation { request ->
                val inputText = state.text; val inputAnswers = state.answers; val inputImages = state.images.toList()
                val result = withContext(Dispatchers.Default) { QuestionImageBinder.attach(if (inputAnswers.isBlank()) QuizImportParser.parseStandardText(inputText) else QuizImportParser.parseDualText(inputText, inputAnswers), inputImages) }
                operations.applyIfCurrent(request) { state.questions = result.questions; state.status = "识别 ${result.questions.size} 道题。" + result.warnings.joinToString("；") { it.message } }
            } }) { Text("解析并核对") }
            if (aiProfileStore != null) OutlinedButton(enabled = !busy && state.text.isNotBlank(), onClick = { operation { request ->
                val inputText = state.text; val inputAnswers = state.answers; val inputImages = state.images.toList()
                val generated = withContext(Dispatchers.IO) {
                    val profile = aiProfileStore.load() ?: error("请先配置 AI 接口。")
                    ShitiAiClient.recognizeQuestions(profile.apiBaseUrl, profile.apiKey, profile.modelName, inputText, inputAnswers, profile.timeoutSeconds)
                }
                val prepared = withContext(Dispatchers.Default) { AiImportPreparation.prepare(generated, inputImages) }
                operations.applyIfCurrent(request) { state.questions = prepared.questions; state.status = "AI 识别 ${prepared.questions.size} 题，请核对后保存。" + prepared.warnings.joinToString("；") { it.message } }
            } }) { Text("AI 识别原文") }
            if (aiProfileStore != null && state.questions.isNotEmpty()) OutlinedButton(enabled = !busy, onClick = { operation { request ->
                val inputText = state.text; val inputAnswers = state.answers; val inputImages = state.images.toList(); val inputQuestions = state.questions.toList()
                val generated = withContext(Dispatchers.IO) {
                    val profile = aiProfileStore.load() ?: error("请先配置 AI 接口。")
                    ShitiAiClient.refactorQuestions(profile.apiBaseUrl, profile.apiKey, profile.modelName, inputText, inputAnswers, inputQuestions, emptyList(), profile.timeoutSeconds)
                }
                val prepared = withContext(Dispatchers.Default) { AiImportPreparation.prepare(generated, inputImages) }
                operations.applyIfCurrent(request) {
                    state.questions = prepared.questions
                    if (!generated.structuredUsable && !generated.cleanedText.isNullOrBlank()) { state.text = generated.cleanedText!!; state.answers = generated.cleanedAnswerText.orEmpty() }
                    state.status = "AI 重构已生成，请重新核对。" + prepared.warnings.joinToString("；") { it.message }
                }
            } }) { Text("AI 重构") }
        } }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (state.status.isNotBlank()) item { Text(state.status) }
        state.backupPreview?.let { preview -> item {
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("备份预览", style = MaterialTheme.typography.titleLarge)
                Text("${preview.bankCount} 个题库 · ${preview.questionCount} 道题 · ${preview.assetCount} 张图片\n错题 ${preview.wrongCount} · 收藏 ${preview.favoriteCount} · 斩题 ${preview.slashedCount} · 记录 ${preview.recordCount}")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(enabled = !busy, onClick = { operation { request ->
                        val bytes = state.backupBytes ?: return@operation
                        val message = withContext(Dispatchers.IO) { codec.restore(bytes, false) }
                        operations.applyIfCurrent(request) { state.clearAfterSave(); state.status = message; onSaved(store.banks().firstOrNull()?.id.orEmpty()) }
                    } }) { Text("导入副本") }
                    OutlinedButton(enabled = !busy, onClick = { replaceConfirm = true }) { Text("替换内容") }
                }
            } }
        } }
        if (state.questions.isNotEmpty()) {
            val questions = state.questions
            item {
                Text("核对 ${questions.size} 道题", style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(state.appendBankId == null, { edit { state.appendBankId = null } }, enabled = !busy, label = { Text("新建题库") })
                    banks.forEach { bank -> FilterChip(state.appendBankId == bank.id, { edit { state.appendBankId = bank.id } }, enabled = !busy, label = { Text("追加：${bank.name}") }) }
                }
                Button(enabled = !busy && (state.name.isNotBlank() || state.appendBankId != null), onClick = { operation { request ->
                    val id = state.appendBankId ?: UUID.randomUUID().toString()
                    val target = banks.firstOrNull { it.id == id }
                    val savedName = target?.name ?: state.name.trim(); val savedGroup = target?.groupName ?: state.group.ifBlank { "未分组" }
                    val savedQuestions = questions.map { it.copy(id = UUID.randomUUID().toString()) }
                    currentCoroutineContext().ensureActive()
                    withContext(Dispatchers.IO) { store.replaceBank(id, savedName, savedGroup, (if (target == null) emptyList() else store.bankQuestions(id)) + savedQuestions) }
                    operations.applyIfCurrent(request) { state.clearAfterSave(); onSaved(id) }
                } }) { Text("确认保存") }
                if (aiProfileStore != null && !busy) AiBankToolsPanel(questions, aiProfileStore, DefaultAiFeatureService(), onApply = { expected, proposed ->
                    val index = state.questions.indexOf(expected)
                    if (busy || index < 0) false else { edit { state.questions = state.questions.toMutableList().apply { set(index, proposed) } }; true }
                })
            }
            itemsIndexed(questions, key = { _, question -> question.id }) { index, question ->
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("${index + 1}. ${question.type}"); TextButton(enabled = !busy, onClick = { edit { state.questions = state.questions.filterNot { it.id == question.id } } }) { Text("删除此题") } }
                    fun update(updated: Question) { edit {
                        val currentIndex = state.questions.indexOfFirst { it.id == question.id }
                        if (currentIndex >= 0) state.questions = state.questions.toMutableList().apply { set(currentIndex, updated) }
                    } }
                    ImportReviewTextField(question.question, { update(question.copy(question = it)) }, "题干", !busy)
                    question.options.forEachIndexed { optionIndex, option -> ImportReviewTextField(option.text, { value -> update(question.copy(options = question.options.toMutableList().apply { set(optionIndex, option.copy(text = value)) })) }, "选项 ${option.key}", !busy) }
                    if (question.type == QuestionType.CLOZE && question.clozeItems.isNotEmpty()) {
                        question.clozeItems.forEachIndexed { itemIndex, item ->
                            Text("第 ${item.number} 空", style = MaterialTheme.typography.titleSmall)
                            item.options.forEachIndexed { optionIndex, option ->
                                ImportReviewTextField(option.text, { value -> update(question.copy(clozeItems = question.clozeItems.toMutableList().apply {
                                    set(itemIndex, item.copy(options = item.options.toMutableList().apply { set(optionIndex, option.copy(text = value)) }))
                                })) }, "选项 ${option.key}", !busy)
                            }
                            OutlinedTextField(item.answer, { value -> update(ImportQuestionEditing.updateClozeAnswer(question, itemIndex, value)) },
                                enabled = !busy, label = { Text("第 ${item.number} 空参考答案") }, modifier = Modifier.fillMaxWidth())
                        }
                    } else OutlinedTextField(
                        if (question.type == QuestionType.BLANK && question.blankAnswers.isNotEmpty())
                            question.blankAnswers.joinToString("；") { answers -> answers.joinToString("|") }
                        else question.answer.joinToString("；"),
                        { value -> update(ImportQuestionEditing.updateAnswers(question, value)) },
                        enabled = !busy,
                        label = { Text(if (question.type == QuestionType.BLANK) "参考答案（每空用分号分隔，备选用 | 分隔）" else "参考答案（多项或多空用分号分隔）") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    ImportReviewTextField(question.analysis, { update(question.copy(analysis = it)) }, "解析", !busy)
                    question.images.forEach { asset -> val bitmap = remember(asset.localPath) { platform.decodeImage(asset.localPath) }; if (bitmap != null) Image(bitmap, asset.sourceName, Modifier.fillMaxWidth().heightIn(max = 260.dp), contentScale = ContentScale.Fit) }
                } }
            }
        }
    }
}

@Composable
private fun ImportReviewTextField(value: String, onValueChange: (String) -> Unit, label: String, enabled: Boolean) {
    val formatted = remember(value) { LatexDisplayFormatter.format(value) }
    val preview: (@Composable () -> Unit)? = if (formatted != value) ({ Text("显示预览：$formatted") }) else null
    OutlinedTextField(value, onValueChange, enabled = enabled, label = { Text(label) }, supportingText = preview, modifier = Modifier.fillMaxWidth())
}
