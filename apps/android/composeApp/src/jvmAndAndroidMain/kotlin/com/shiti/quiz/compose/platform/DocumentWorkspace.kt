package com.shiti.quiz.compose.platform

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.importer.ImportedContent
import com.shiti.quiz.cloud.mineru.MinerUModelVersion
import com.shiti.quiz.cloud.mineru.MinerUMode
import com.shiti.quiz.cloud.mineru.MinerUSettings
import com.shiti.quiz.compose.platform.cloud.*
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
    var resultText by remember { mutableStateOf(content?.text.orEmpty()) }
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
    val latestResultText by rememberUpdatedState(resultText)
    // 未点“保存核对草稿”就切页时，把当前正文写回核对草稿，避免修改丢失。
    DisposableEffect(service) { onDispose { runCatching { service.saveResult(latestResultText) }; service.pause() } }
    LaunchedEffect(resultText, content, task?.id) {
        val current = content ?: return@LaunchedEffect
        if (resultText == current.text || task?.id == null) return@LaunchedEffect
        delay(800)
        if (runCatching { withContext(Dispatchers.IO) { service.saveResult(resultText) } }.isSuccess) {
            content = current.copy(text = resultText)
        }
    }

    fun execute(resume: Boolean) {
        busy = true
        job = scope.launch {
            try {
                val settings = MinerUSettings(if (precise) MinerUMode.PRECISE else MinerUMode.FREE, language.ifBlank { "ch" }, ocr, tables, formulas, if (modelVlm) MinerUModelVersion.VLM else MinerUModelVersion.PIPELINE,
                    extraFormats = if (precise) extraFormats else emptyList(), pageRange = range.filterNot(Char::isWhitespace))
                withContext(Dispatchers.IO) {
                    platform.saveSetting("mineru.precise", precise.toString()); platform.saveSetting("mineru.language", language); platform.saveSetting("mineru.range", range)
                    platform.saveSetting("mineru.formats", extraFormats.joinToString(","))
                    if (token.isNotBlank()) platform.saveSecret("mineru.token", token.trim())
                }
                val result = if (resume) service.resume { task = it } else service.start(document ?: error("请先选择 PDF。"), settings) { task = it }
                if (result != null) { content = result; resultText = result.text; message = result.warnings.joinToString("；") }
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
                content = updated; resultText = updated.text
                message = "核对正文和图片选择已保存。"
                if (importAfterSave) onImport(updated)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                message = error.message ?: "核对草稿保存失败，请重试。"
            } finally { busy = false }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("PDF 文档识别", style = MaterialTheme.typography.headlineMedium); Text("使用 MinerU 在线识别，将 PDF 上传到所选服务，识别完成后核对正文和图片再导入。免费模式限 10 MB；精准模式限 200 MB，并需要 Token。") }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(!precise, { precise = false }, label = { Text("免费模式") })
            FilterChip(precise, { precise = true }, label = { Text("精准模式") })
            OutlinedButton(enabled = !busy, onClick = { scope.launch { runCatching { withContext(Dispatchers.IO) { platform.choosePdfDocument() } }.onSuccess { document = it; message = it?.let { value -> "已选择 ${value.name}（${value.bytes.size / 1024} KB）" }.orEmpty() }.onFailure { message = it.message.orEmpty() } } }) { Text("选择 PDF") }
        } }
        item { OutlinedTextField(language, { language = it }, label = { Text("语言（ch / en / auto 等）") }, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(range, { range = it }, label = { Text(if (precise) "页码范围（如 1-10,15；留空全部）" else "连续页码范围（如 1-20；最多 20 页）") }, modifier = Modifier.fillMaxWidth()) }
        item { Row { Checkbox(ocr, { ocr = it }); Text("OCR"); Checkbox(tables, { tables = it }); Text("表格"); Checkbox(formulas, { formulas = it }); Text("公式") } }
        if (precise) {
            item { Row { FilterChip(modelVlm, { modelVlm = true }, label = { Text("VLM 模型") }); Spacer(Modifier.width(8.dp)); FilterChip(!modelVlm, { modelVlm = false }, label = { Text("Pipeline 模型") }) } }
            item { Text("附加导出格式（包含在完整结果 ZIP 中）", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("docx" to "Word", "html" to "HTML", "latex" to "LaTeX").forEach { (format, label) ->
                        FilterChip(format in extraFormats, { extraFormats = if (format in extraFormats) extraFormats - format else extraFormats + format },
                            enabled = !busy, label = { Text(label) })
                    }
                }
            }
            item { OutlinedTextField(token, { token = it }, label = { Text("MinerU Token（留空使用已加密保存的 Token）") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()) }
            item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(enabled = !busy && token.isNotBlank(), onClick = { scope.launch { runCatching { withContext(Dispatchers.IO) { platform.saveSecret("mineru.token", token.trim()) } }.onSuccess { token = ""; message = "Token 已加密保存。" }.onFailure { message = it.message.orEmpty() } } }) { Text("保存 Token") }
                TextButton(enabled = !busy, onClick = { scope.launch {
                    runCatching { withContext(Dispatchers.IO) { platform.saveSecret("mineru.token", null) } }
                        .onSuccess { token = ""; message = "Token 已清除。" }
                        .onFailure { message = it.message ?: "Token 清除失败。" }
                } }) { Text("清除 Token") }
            } }
        }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(enabled = !busy && document != null, onClick = { execute(false) }) { Text("上传并开始识别") }
            OutlinedButton(enabled = !busy && task?.let { (it.taskId != null || it.batchId != null) && it.stage in setOf(DocumentTaskStage.QUEUED, DocumentTaskStage.RUNNING, DocumentTaskStage.DOWNLOADING, DocumentTaskStage.PAUSED) } == true, onClick = { execute(true) }) { Text("恢复任务查询") }
            if (busy) OutlinedButton(onClick = { service.pause(); message = "正在停止本机请求；服务端识别可能继续。" }) { Text("暂停 / 取消请求") }
        } }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item { task?.let { Text("${it.stage} · ${it.message}"); it.errorMessage?.let { error -> Text(error, color = MaterialTheme.colorScheme.error) } }; if (message.isNotBlank()) Text(message) }
        if (content != null) {
            item { Text("结果核对", style = MaterialTheme.typography.titleLarge); Text("图片标记决定归属；可以在正文中移动标记，调整到对应题干附近。") }
            item { OutlinedTextField(resultText, { resultText = it }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 280.dp, max = 480.dp), label = { Text("识别正文") }) }
            item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(enabled = !busy && resultText.isNotBlank(), onClick = { saveDraft(content!!.copy(text = resultText), importAfterSave = true) }) { Text("送入题库导入") }
                OutlinedButton(enabled = !busy, onClick = { saveDraft(content!!.copy(text = resultText)) }) { Text("保存核对草稿") }
                OutlinedButton(enabled = !busy, onClick = { scope.launch {
                    runCatching { withContext(Dispatchers.IO) { platform.saveDocument("识别正文.txt", resultText.toByteArray()) } }
                        .onSuccess { message = if (it) "识别正文已保存。" else "已取消保存。" }
                        .onFailure { message = it.message ?: "识别正文导出失败。" }
                } }) { Text("导出正文") }
                OutlinedButton(enabled = !busy && task?.stage == DocumentTaskStage.READY && task?.rawResultPath != null, onClick = {
                    busy = true
                    scope.launch {
                        try { message = if (withContext(Dispatchers.IO) { service.exportRawResult() }) "完整识别结果已保存；精准模式 ZIP 包含所选附加导出格式。" else "已取消保存。" }
                        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (error: Exception) { message = error.message ?: "识别结果导出失败。" }
                        finally { busy = false }
                    }
                }) { Text("导出完整结果") }
            } }
            content!!.images.forEach { image -> item(key = image.marker) {
                Text(image.marker)
                val bitmap = remember(image.image.localPath) { platform.decodeImage(image.image.localPath) }
                if (bitmap != null) Image(bitmap, image.image.sourceName, Modifier.fillMaxWidth().heightIn(max = 280.dp), contentScale = ContentScale.Fit)
                TextButton(enabled = !busy, onClick = { saveDraft(content!!.copy(images = content!!.images.filterNot { it.marker == image.marker }, text = resultText.replace(image.marker, ""))) }) { Text("排除此图片") }
            } }
        }
    }
}
