package com.shiti.quiz.compose.platform

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.importer.ImportedContent
import com.shiti.quiz.cloud.mineru.MinerUModelVersion
import com.shiti.quiz.cloud.mineru.MinerUMode
import com.shiti.quiz.cloud.mineru.MinerUSettings
import com.shiti.quiz.compose.platform.cloud.*
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiCheckRow
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiLazyPage
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiPageHeader
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DocumentWorkspace(platform: PlatformServices, onImport: (ImportedContent) -> Unit) {
    val service = remember(platform) { DocumentRecognitionService(platform) }
    val scope = rememberCoroutineScope()
    var document by remember { mutableStateOf<ImportDocument?>(null) }
    var task by remember { mutableStateOf(runCatching { service.loadTask() }.getOrNull()) }
    var content by remember { mutableStateOf(runCatching { service.loadContent() }.getOrNull()) }
    val initialReview = remember { splitDocumentReviewText(content?.text.orEmpty()) }
    var resultText by remember { mutableStateOf(initialReview.questions) }
    var answerText by remember { mutableStateOf(initialReview.answers) }
    var precise by remember { mutableStateOf(platform.loadSetting("mineru.precise") == "true") }
    var language by remember { mutableStateOf(platform.loadSetting("mineru.language") ?: "ch") }
    var range by remember { mutableStateOf(platform.loadSetting("mineru.range").orEmpty()) }
    var tables by remember { mutableStateOf(true) }
    var formulas by remember { mutableStateOf(true) }
    var ocr by remember { mutableStateOf(true) }
    var modelVlm by remember { mutableStateOf(true) }
    var extraFormats by remember { mutableStateOf(platform.loadSetting("mineru.formats").orEmpty().split(',').filter { it in listOf("docx", "html", "latex") }) }
    var token by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    val reviewedText = joinDocumentReviewText(resultText, answerText)
    val latestResultText by rememberUpdatedState(reviewedText)
    // 未点“保存核对草稿”就切页时，把当前正文写回核对草稿，避免修改丢失。
    DisposableEffect(service) { onDispose { runCatching { service.saveResult(latestResultText) }; service.pause() } }
    LaunchedEffect(reviewedText, content, task?.id, busy) {
        val current = content ?: return@LaunchedEffect
        if (busy || reviewedText == current.text || task?.id == null) return@LaunchedEffect
        delay(800)
        if (runCatching { withContext(Dispatchers.IO) { service.saveResult(reviewedText) } }.isSuccess) {
            content = current.copy(text = reviewedText)
        }
    }

    fun execute(resume: Boolean) {
        busy = true
        job = scope.launch {
            try {
                val settings = MinerUSettings(
                    if (precise) MinerUMode.PRECISE else MinerUMode.FREE, language.ifBlank { "ch" }, ocr, tables, formulas,
                    if (modelVlm) MinerUModelVersion.VLM else MinerUModelVersion.PIPELINE,
                    extraFormats = if (precise) extraFormats else emptyList(), pageRange = range.filterNot(Char::isWhitespace)
                )
                withContext(Dispatchers.IO) {
                    platform.saveSetting("mineru.precise", precise.toString()); platform.saveSetting("mineru.language", language); platform.saveSetting("mineru.range", range)
                    platform.saveSetting("mineru.formats", extraFormats.joinToString(","))
                    if (token.isNotBlank()) platform.saveSecret("mineru.token", token.trim())
                }
                val result = if (resume) service.resume { task = it } else service.start(document ?: error("请先选择 PDF。"), settings) { task = it }
                if (result != null) {
                    content = result
                    val split = splitDocumentReviewText(result.text)
                    resultText = split.questions; answerText = split.answers
                    message = result.warnings.joinToString("；")
                }
            } catch (error: Exception) { if (error is kotlinx.coroutines.CancellationException) throw error; message = error.message.orEmpty() }
            finally { busy = false }
        }
    }

    fun saveDraft(updated: ImportedContent, importAfterSave: Boolean = false) {
        val taskId = task?.id ?: return
        if (busy) return
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { service.saveResult(updated, taskId) }
                content = updated
                val split = splitDocumentReviewText(updated.text)
                resultText = split.questions; answerText = split.answers
                message = "核对正文和图片选择已保存。"
                if (importAfterSave) onImport(updated)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                message = error.message ?: "核对草稿保存失败，请重试。"
            } finally { busy = false }
        }
    }

    ShitiLazyPage {
        item {
            ShitiPageHeader(
                kicker = "文档识别",
                title = "PDF 文档识别",
                subtitle = "使用 MinerU 在线识别 PDF，完成后核对正文和图片再导入。免费模式限 10 MB；精准模式限 200 MB，并需要 Token。"
            )
        }
        item {
            ShitiCard {
                ShitiSectionHeader("文件与识别参数", icon = ShitiIcons.DocumentScan)
                document?.let {
                    ShitiStatusBadge("${it.name} (${it.bytes.size / 1024} KB)", ShitiTone.Primary)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(!precise, { precise = false }, label = { Text("免费模式") })
                    FilterChip(precise, { precise = true }, label = { Text("精准模式") })
                    OutlinedButton(enabled = !busy, onClick = {
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { platform.choosePdfDocument() } }
                                .onSuccess { document = it; message = it?.let { value -> "已选择 ${value.name}（${value.bytes.size / 1024} KB）" }.orEmpty() }
                                .onFailure { message = it.message.orEmpty() }
                        }
                    }) { Text("选择 PDF") }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth < 460.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(language, { language = it }, label = { Text("语言（ch / en / auto）") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(
                                range,
                                { range = it },
                                label = { Text(if (precise) "页码范围（如 1-10,15）" else "连续页码（如 1-20，最多 20 页）") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(language, { language = it }, label = { Text("语言（ch / en / auto）") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f))
                            OutlinedTextField(
                                range,
                                { range = it },
                                label = { Text(if (precise) "页码范围（如 1-10,15）" else "连续页码（如 1-20，最多 20 页）") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ShitiCheckRow(ocr, { ocr = it }, "OCR", modifier = Modifier.widthIn(min = 100.dp, max = 140.dp))
                    ShitiCheckRow(tables, { tables = it }, "表格", modifier = Modifier.widthIn(min = 100.dp, max = 140.dp))
                    ShitiCheckRow(formulas, { formulas = it }, "公式", modifier = Modifier.widthIn(min = 100.dp, max = 140.dp))
                }
                if (precise) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(modelVlm, { modelVlm = true }, label = { Text("VLM 模型") })
                        FilterChip(!modelVlm, { modelVlm = false }, label = { Text("Pipeline 模型") })
                    }
                    Text("附加导出格式（包含在完整结果 ZIP 中）", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("docx" to "Word", "html" to "HTML", "latex" to "LaTeX").forEach { (format, label) ->
                            FilterChip(
                                format in extraFormats,
                                { extraFormats = if (format in extraFormats) extraFormats - format else extraFormats + format },
                                enabled = !busy,
                                label = { Text(label) }
                            )
                        }
                    }
                    var showToken by remember { mutableStateOf(false) }
                    OutlinedTextField(
                        token, { token = it },
                        label = { Text("MinerU Token（留空使用已加密保存的 Token）") },
                        visualTransformation = if (showToken) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = { TextButton(onClick = { showToken = !showToken }) { Text(if (showToken) "隐藏" else "显示") } },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(enabled = !busy && token.isNotBlank(), onClick = { scope.launch { runCatching { withContext(Dispatchers.IO) { platform.saveSecret("mineru.token", token.trim()) } }.onSuccess { token = ""; message = "Token 已加密保存。" }.onFailure { message = it.message.orEmpty() } } }) { Text("保存 Token") }
                        TextButton(enabled = !busy, onClick = {
                            scope.launch {
                                runCatching { withContext(Dispatchers.IO) { platform.saveSecret("mineru.token", null) } }
                                    .onSuccess { token = ""; message = "Token 已清除。" }
                                    .onFailure { message = it.message ?: "Token 清除失败。" }
                            }
                        }) { Text("清除 Token") }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(enabled = !busy && document != null, onClick = { execute(false) }) { Text("上传并开始识别") }
                    OutlinedButton(enabled = !busy && task?.let { (it.taskId != null || it.batchId != null) && it.stage in setOf(DocumentTaskStage.QUEUED, DocumentTaskStage.RUNNING, DocumentTaskStage.DOWNLOADING, DocumentTaskStage.PAUSED) } == true, onClick = { execute(true) }) { Text("恢复任务查询") }
                    if (busy) OutlinedButton(onClick = { service.pause(); message = "正在停止本机请求；服务端识别可能继续。" }) { Text("暂停 / 取消请求") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                task?.let {
                    val stageLabel = when (it.stage) {
                        DocumentTaskStage.REQUESTING_UPLOAD -> "准备上传"
                        DocumentTaskStage.UPLOADING -> "上传中"
                        DocumentTaskStage.QUEUED -> "排队中"
                        DocumentTaskStage.RUNNING -> "识别中"
                        DocumentTaskStage.DOWNLOADING -> "下载结果"
                        DocumentTaskStage.READY -> "已完成"
                        DocumentTaskStage.PAUSED -> "已暂停"
                        DocumentTaskStage.FAILED -> "识别失败"
                    }
                    ShitiNoticeBanner("$stageLabel · ${it.message}", if (it.stage == DocumentTaskStage.FAILED) ShitiTone.Error else ShitiTone.Neutral)
                    it.errorMessage?.let { error -> ShitiNoticeBanner(error, ShitiTone.Error) }
                }
                if (message.isNotBlank()) ShitiNoticeBanner(message, if (message.contains("失败")) ShitiTone.Error else ShitiTone.Primary)
            }
        }
        if (content != null) {
            item {
                ShitiCard {
                    ShitiSectionHeader("结果核对", icon = ShitiIcons.Article, subtitle = "图片标记决定归属；可以在正文中移动标记，调整到对应题干附近。")
                    OutlinedTextField(
                        resultText,
                        { resultText = it },
                        enabled = !busy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 280.dp, max = 480.dp),
                        label = { Text("识别正文") }
                    )
                    OutlinedTextField(
                        answerText,
                        { answerText = it },
                        enabled = !busy,
                        minLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                        label = { Text("独立答案与解析（可粘贴；保存时合并到集中答案区）") }
                    )
                    OutlinedButton(enabled = !busy && resultText.isNotBlank(), onClick = {
                        val split = splitDocumentReviewText(resultText)
                        if (split.answers.isBlank()) message = "未找到独立的答案标题；可将答案剪切到下方答案区。"
                        else if (answerText.isNotBlank()) message = "答案区已有内容，请先核对后再拆分，避免覆盖。"
                        else { resultText = split.questions; answerText = split.answers; message = "题目与集中答案已分离，请核对后保存。" }
                    }) { Text("按答案标题分离") }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(enabled = !busy && resultText.isNotBlank(), onClick = { saveDraft(content!!.copy(text = reviewedText), importAfterSave = true) }) { Text("送入题库导入") }
                        OutlinedButton(enabled = !busy, onClick = { saveDraft(content!!.copy(text = reviewedText)) }) { Text("保存核对草稿") }
                        OutlinedButton(enabled = !busy, onClick = {
                            scope.launch {
                                runCatching { withContext(Dispatchers.IO) { platform.saveDocument("识别正文.txt", reviewedText.toByteArray()) } }
                                    .onSuccess { message = if (it) "识别正文已保存。" else "已取消保存。" }
                                    .onFailure { message = it.message ?: "识别正文导出失败。" }
                            }
                        }) { Text("导出正文") }
                        OutlinedButton(enabled = !busy && task?.stage == DocumentTaskStage.READY && task?.rawResultPath != null, onClick = {
                            busy = true
                            scope.launch {
                                try { message = if (withContext(Dispatchers.IO) { service.exportRawResult() }) "完整识别结果已保存；精准模式 ZIP 包含所选附加导出格式。" else "已取消保存。" }
                                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                catch (error: Exception) { message = error.message ?: "识别结果导出失败。" }
                                finally { busy = false }
                            }
                        }) { Text("导出完整结果") }
                    }
                }
            }
            content!!.images.sortedBy { it.image.order }.forEachIndexed { imageIndex, image ->
                item(key = image.marker) {
                    ShitiCard(contentPadding = 16.dp) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            ShitiStatusBadge(image.marker, ShitiTone.Primary)
                            TextButton(enabled = !busy, onClick = { saveDraft(content!!.copy(images = content!!.images.filterNot { it.marker == image.marker }, text = reviewedText.replace(image.marker, ""))) }) {
                                Text("排除此图片", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        var targetQuestion by remember(image.marker) { mutableStateOf("") }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(enabled = !busy && imageIndex > 0, onClick = { saveDraft(moveDocumentReviewImage(content!!.copy(text = reviewedText), image.marker, -1)) }) { Text("图片上移") }
                            OutlinedButton(enabled = !busy && imageIndex < content!!.images.lastIndex, onClick = { saveDraft(moveDocumentReviewImage(content!!.copy(text = reviewedText), image.marker, 1)) }) { Text("图片下移") }
                            OutlinedTextField(targetQuestion, { targetQuestion = it }, label = { Text("绑定题号") }, enabled = !busy, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.width(120.dp))
                            OutlinedButton(enabled = !busy && targetQuestion.isNotBlank(), onClick = {
                                runCatching { bindDocumentReviewImage(content!!.copy(text = reviewedText), image.marker, targetQuestion) }
                                    .onSuccess { saveDraft(it) }.onFailure { message = it.message ?: "图片绑定失败。" }
                            }) { Text("绑定到题干") }
                        }
                        val bitmap = remember(image.image.localPath) { platform.decodeImage(image.image.localPath) }
                        if (bitmap != null) Image(bitmap, image.image.sourceName, Modifier.fillMaxWidth().heightIn(max = 280.dp), contentScale = ContentScale.Fit)
                    }
                }
            }
        }
    }
}
