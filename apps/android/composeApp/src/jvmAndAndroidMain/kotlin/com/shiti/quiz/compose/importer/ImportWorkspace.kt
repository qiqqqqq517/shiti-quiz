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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportWorkspace(
    database: QuizDatabase,
    platform: PlatformServices,
    onSaved: (String) -> Unit,
    initialContent: ImportedContent? = null,
    aiProfileStore: AiProfileStore? = null
) {
    val store = remember(database) { QuestionBankStore(database) }
    val codec = remember(database, platform) { BackupCodec(database, platform.assetRoot) }
    val scope = rememberCoroutineScope()
    val operations = remember(database, platform) { ImportOperationGuard() }
    var name by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("未分组") }
    var text by remember { mutableStateOf("") }
    var answers by remember { mutableStateOf("") }
    var images by remember { mutableStateOf(emptyList<ExtractedImportImage>()) }
    var questions by remember { mutableStateOf(emptyList<Question>()) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var backupBytes by remember { mutableStateOf<ByteArray?>(null) }
    var backupPreview by remember { mutableStateOf<BackupPreview?>(null) }
    var replaceConfirm by remember { mutableStateOf(false) }
    var appendBankId by remember { mutableStateOf<String?>(null) }
    val banks = store.banks()

    DisposableEffect(operations) { onDispose { operations.close() } }
    LaunchedEffect(initialContent) {
        initialContent?.let {
            operations.invalidate()
            text = it.text; images = it.images.toList(); name = it.sourceName.substringBeforeLast('.'); questions = emptyList(); status = it.warnings.joinToString("；")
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
            catch (error: Exception) { operations.applyIfCurrent(request) { status = error.message ?: "操作失败，请重试。" } }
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
                val bytes = backupBytes ?: return@operation
                val message = withContext(Dispatchers.IO) { codec.restore(bytes, true) }
                operations.applyIfCurrent(request) { status = message; backupBytes = null; backupPreview = null; onSaved(store.banks().firstOrNull()?.id.orEmpty()) }
            }
        }) { Text("确认替换") } }, dismissButton = { TextButton(onClick = { replaceConfirm = false }) { Text("取消") } }
    )

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("导入题库", style = MaterialTheme.typography.headlineMedium); Text("支持文本、CSV、Word、Excel、双文件答案，以及手机 JSON/ZIP 备份。图片会保存在本机应用目录。") }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { value -> edit { name = value } }, enabled = !busy, label = { Text("题库名称") }, modifier = Modifier.weight(1f))
            OutlinedTextField(group, { value -> edit { group = value } }, enabled = !busy, label = { Text("分组") }, modifier = Modifier.weight(1f))
        } }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(enabled = !busy, onClick = { operation { request ->
                val document = withContext(Dispatchers.IO) { platform.chooseImportDocument() } ?: return@operation
                if (document.name.endsWith(".json", true) || document.name.endsWith(".zip", true)) {
                    val preview = withContext(Dispatchers.IO) { codec.preview(document.bytes) }
                    operations.applyIfCurrent(request) { backupPreview = preview; backupBytes = document.bytes; status = "备份已读取，请核对摘要并选择恢复方式。" }
                } else {
                    val content = withContext(Dispatchers.IO) { DocumentImporter(platform::saveImage).decode(document.bytes, document.name) }
                    operations.applyIfCurrent(request) { text = content.text; images = content.images; questions = emptyList(); name = document.name.substringBeforeLast('.'); status = "已读取 ${content.images.size} 张图片。" + content.warnings.joinToString("；") }
                }
            } }) { Text("选择题库或备份") }
            OutlinedButton(enabled = !busy, onClick = { operation { request ->
                val document = withContext(Dispatchers.IO) { platform.chooseImportDocument() } ?: return@operation
                val decoded = withContext(Dispatchers.IO) { TextImportDecoder.decode(document.bytes, document.name).orEmpty() }
                operations.applyIfCurrent(request) { answers = decoded; questions = emptyList(); status = "答案文件已读取。" }
            } }) { Text("选择答案文件") }
        } }
        item { OutlinedTextField(text, { value -> edit { text = value; questions = emptyList() } }, enabled = !busy, label = { Text("题目原文") }, modifier = Modifier.fillMaxWidth().heightIn(min = 170.dp, max = 280.dp)) }
        item { OutlinedTextField(answers, { value -> edit { answers = value; questions = emptyList() } }, enabled = !busy, label = { Text("答案原文（双文件导入时填写）") }, modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 150.dp)) }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(enabled = !busy && text.isNotBlank(), onClick = { operation { request ->
                val inputText = text; val inputAnswers = answers; val inputImages = images.toList()
                val result = withContext(Dispatchers.Default) { QuestionImageBinder.attach(if (inputAnswers.isBlank()) QuizImportParser.parseStandardText(inputText) else QuizImportParser.parseDualText(inputText, inputAnswers), inputImages) }
                operations.applyIfCurrent(request) { questions = result.questions; status = "识别 ${questions.size} 道题。" + result.warnings.joinToString("；") { it.message } }
            } }) { Text("解析并核对") }
            if (aiProfileStore != null) OutlinedButton(enabled = !busy && text.isNotBlank(), onClick = { operation { request ->
                val inputText = text; val inputAnswers = answers; val inputImages = images.toList()
                val generated = withContext(Dispatchers.IO) {
                    val profile = aiProfileStore.load() ?: error("请先配置 AI 接口。")
                    ShitiAiClient.recognizeQuestions(profile.apiBaseUrl, profile.apiKey, profile.modelName, inputText, inputAnswers, profile.timeoutSeconds)
                }
                val prepared = withContext(Dispatchers.Default) { AiImportPreparation.prepare(generated, inputImages) }
                operations.applyIfCurrent(request) { questions = prepared.questions; status = "AI 识别 ${questions.size} 题，请核对后保存。" + prepared.warnings.joinToString("；") { it.message } }
            } }) { Text("AI 识别原文") }
            if (aiProfileStore != null && questions.isNotEmpty()) OutlinedButton(enabled = !busy, onClick = { operation { request ->
                val inputText = text; val inputAnswers = answers; val inputImages = images.toList(); val inputQuestions = questions.toList()
                val generated = withContext(Dispatchers.IO) {
                    val profile = aiProfileStore.load() ?: error("请先配置 AI 接口。")
                    ShitiAiClient.refactorQuestions(profile.apiBaseUrl, profile.apiKey, profile.modelName, inputText, inputAnswers, inputQuestions, emptyList(), profile.timeoutSeconds)
                }
                val prepared = withContext(Dispatchers.Default) { AiImportPreparation.prepare(generated, inputImages) }
                operations.applyIfCurrent(request) {
                    questions = prepared.questions
                    if (!generated.structuredUsable && !generated.cleanedText.isNullOrBlank()) { text = generated.cleanedText!!; answers = generated.cleanedAnswerText.orEmpty() }
                    status = "AI 重构已生成，请重新核对。" + prepared.warnings.joinToString("；") { it.message }
                }
            } }) { Text("AI 重构") }
        } }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (status.isNotBlank()) item { Text(status) }
        backupPreview?.let { preview -> item {
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("备份预览", style = MaterialTheme.typography.titleLarge)
                Text("${preview.bankCount} 个题库 · ${preview.questionCount} 道题 · ${preview.assetCount} 张图片\n错题 ${preview.wrongCount} · 收藏 ${preview.favoriteCount} · 斩题 ${preview.slashedCount} · 记录 ${preview.recordCount}")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(enabled = !busy, onClick = { operation { request ->
                        val bytes = backupBytes ?: return@operation
                        val message = withContext(Dispatchers.IO) { codec.restore(bytes, false) }
                        operations.applyIfCurrent(request) { status = message; backupPreview = null; backupBytes = null; onSaved(store.banks().firstOrNull()?.id.orEmpty()) }
                    } }) { Text("导入副本") }
                    OutlinedButton(enabled = !busy, onClick = { replaceConfirm = true }) { Text("替换内容") }
                }
            } }
        } }
        if (questions.isNotEmpty()) {
            item {
                Text("核对 ${questions.size} 道题", style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(appendBankId == null, { edit { appendBankId = null } }, enabled = !busy, label = { Text("新建题库") })
                    banks.forEach { bank -> FilterChip(appendBankId == bank.id, { edit { appendBankId = bank.id } }, enabled = !busy, label = { Text("追加：${bank.name}") }) }
                }
                Button(enabled = !busy && (name.isNotBlank() || appendBankId != null), onClick = { operation { request ->
                    val id = appendBankId ?: UUID.randomUUID().toString()
                    val target = banks.firstOrNull { it.id == id }
                    val savedName = target?.name ?: name.trim(); val savedGroup = target?.groupName ?: group.ifBlank { "未分组" }
                    val savedQuestions = questions.map { it.copy(id = UUID.randomUUID().toString()) }
                    currentCoroutineContext().ensureActive()
                    withContext(Dispatchers.IO) { store.replaceBank(id, savedName, savedGroup, (if (target == null) emptyList() else store.bankQuestions(id)) + savedQuestions) }
                    operations.applyIfCurrent(request) { status = "题库已保存。"; questions = emptyList(); onSaved(id) }
                } }) { Text("确认保存") }
                if (aiProfileStore != null && !busy) AiBankToolsPanel(questions, aiProfileStore, DefaultAiFeatureService(), onApply = { expected, proposed ->
                    val index = questions.indexOf(expected)
                    if (busy || index < 0) false else { edit { questions = questions.toMutableList().apply { set(index, proposed) } }; true }
                })
            }
            itemsIndexed(questions, key = { _, question -> question.id }) { index, question ->
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("${index + 1}. ${question.type}"); TextButton(enabled = !busy, onClick = { edit { questions = questions.filterNot { it.id == question.id } } }) { Text("删除此题") } }
                    fun update(updated: Question) { edit {
                        val currentIndex = questions.indexOfFirst { it.id == question.id }
                        if (currentIndex >= 0) questions = questions.toMutableList().apply { set(currentIndex, updated) }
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
                    } else OutlinedTextField(question.answer.joinToString("；"), { value -> update(ImportQuestionEditing.updateAnswers(question, value)) },
                        enabled = !busy, label = { Text("参考答案（多项或多空用分号分隔）") }, modifier = Modifier.fillMaxWidth())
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
