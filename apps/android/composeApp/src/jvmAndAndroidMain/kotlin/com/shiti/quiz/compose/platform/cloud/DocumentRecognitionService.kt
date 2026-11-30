package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.cloud.mineru.MinerUClient
import com.shiti.quiz.cloud.mineru.MinerUMode
import com.shiti.quiz.cloud.mineru.MinerUResultDecoder
import com.shiti.quiz.cloud.mineru.MinerUSettings
import com.shiti.quiz.compose.importer.ExtractedImportImage
import com.shiti.quiz.compose.importer.ImportedContent
import com.shiti.quiz.compose.platform.ImportDocument
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.importer.model.QuestionImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class DocumentRecognitionService(private val platform: PlatformServices) {
    private val client = MinerUClient()
    private val root = File(platform.assetRoot.parentFile, "document-tasks").apply { mkdirs() }
    private val drafts = DocumentResultDraftStore(root)
    @Volatile private var paused = false

    fun loadTask(): DocumentRecognitionTask? = platform.loadSetting("mineru.task")?.let { raw ->
        runCatching {
            val value = JSONObject(raw)
            DocumentRecognitionTask(value.getString("id"), MinerUMode.valueOf(value.getString("mode")), value.getString("name"), value.getString("pdf"), value.getLong("size"), 0, value.optString("range"),
                taskId = value.optString("task").takeIf(String::isNotBlank), batchId = value.optString("batch").takeIf(String::isNotBlank),
                stage = DocumentTaskStage.valueOf(value.getString("stage")), resultPath = value.optString("result").takeIf(String::isNotBlank),
                rawResultPath = value.optString("rawResult").takeIf(String::isNotBlank), message = value.optString("message"),
                errorMessage = value.optString("error").takeIf(String::isNotBlank)?.let { "识别任务存在历史失败信息，请重新提交或重试。" })
        }.getOrNull()
    }

    private fun save(task: DocumentRecognitionTask, update: (DocumentRecognitionTask) -> Unit) {
        platform.saveSetting("mineru.task", JSONObject().put("id", task.id).put("mode", task.mode.name).put("name", task.fileName).put("pdf", task.localPdfPath).put("size", task.sizeBytes)
            .put("range", task.pageRange).put("task", task.taskId.orEmpty()).put("batch", task.batchId.orEmpty()).put("stage", task.stage.name)
            .put("result", task.resultPath.orEmpty()).put("rawResult", task.rawResultPath.orEmpty()).put("message", task.message).put("error", task.errorMessage.orEmpty()).toString())
        update(task)
    }

    fun pause() { paused = true; client.cancelActiveRequests() }

    suspend fun start(document: ImportDocument, settings: MinerUSettings, update: (DocumentRecognitionTask) -> Unit): ImportedContent? {
        require(document.name.endsWith(".pdf", true) && document.bytes.take(5).toByteArray().toString(Charsets.US_ASCII) == "%PDF-") { "请选择有效的 PDF 文件。" }
        val limit = if (settings.mode == MinerUMode.FREE) 10L * 1024 * 1024 else 200L * 1024 * 1024
        require(document.bytes.size in 1..limit) { "PDF 超过当前模式的大小限制：${limit / 1024 / 1024} MB。" }
        val requestSettings = settings.copy(pageRange = DocumentRequestValidation.pageRange(settings.mode, settings.pageRange))
        val id = UUID.randomUUID().toString()
        val source = File(root, "$id.pdf")
        withContext(Dispatchers.IO) { source.writeBytes(document.bytes) }
        var task = DocumentRecognitionTask(id, settings.mode, document.name, source.absolutePath, document.bytes.size.toLong(), 0, requestSettings.pageRange, message = "正在申请上传地址…")
        paused = false
        save(task, update)
        return try {
            val ticket = withContext(Dispatchers.IO) {
                if (settings.mode == MinerUMode.FREE) client.requestFreeUpload(document.name, requestSettings)
                else client.requestPreciseUpload(document.name, platform.loadSecret("mineru.token").orEmpty().also { require(it.isNotBlank()) { "精准模式需要先加密保存 MinerU Token。" } }, requestSettings, "shiti_$id")
            }
            task = task.copy(taskId = ticket.taskId, batchId = ticket.batchId, stage = DocumentTaskStage.UPLOADING, message = "正在上传 PDF…")
            save(task, update)
            withContext(Dispatchers.IO) { client.uploadSignedFile(ticket.uploadUrl, source) { bytes -> update(task.copy(uploadedBytes = bytes, message = "正在上传：${bytes * 100 / document.bytes.size}%")) } }
            task = task.copy(stage = DocumentTaskStage.QUEUED, message = "PDF 已上传，等待识别…")
            save(task, update)
            poll(task, update)
        } catch (error: Exception) {
            val current = loadTask() ?: task
            val resumable = current.stage in setOf(DocumentTaskStage.QUEUED, DocumentTaskStage.RUNNING, DocumentTaskStage.DOWNLOADING)
            save(current.copy(stage = if (resumable) DocumentTaskStage.PAUSED else DocumentTaskStage.FAILED, message = if (paused) "已停止本机请求；服务器可能继续处理。" else "识别暂时中断。", errorMessage = "识别请求失败，请检查网络、Token 与本地文件后重试。"), update)
            if (error is kotlinx.coroutines.CancellationException) throw error
            null
        }
    }

    suspend fun resume(update: (DocumentRecognitionTask) -> Unit): ImportedContent? {
        val task = loadTask() ?: error("没有可恢复的识别任务。")
        require(task.taskId != null || task.batchId != null) { "任务尚未上传完成，请重新选择 PDF 提交。" }
        require(task.stage in setOf(DocumentTaskStage.QUEUED, DocumentTaskStage.RUNNING, DocumentTaskStage.DOWNLOADING, DocumentTaskStage.PAUSED)) { "此任务无法继续查询，请重新选择 PDF 提交。" }
        paused = false
        return try { poll(task, update) }
        catch (error: Exception) {
            save((loadTask() ?: task).copy(stage = DocumentTaskStage.PAUSED, message = "状态查询已暂停，可继续查询。", errorMessage = "识别请求失败，请检查网络、Token 与本地文件后重试。"), update)
            if (error is kotlinx.coroutines.CancellationException) throw error
            null
        }
    }

    private suspend fun poll(initial: DocumentRecognitionTask, update: (DocumentRecognitionTask) -> Unit): ImportedContent? {
        var task = initial
        while (!paused) {
            val status = withContext(Dispatchers.IO) {
                if (task.mode == MinerUMode.FREE) client.queryFree(task.taskId ?: error("缺少任务 ID。"))
                else client.queryPrecise(task.batchId ?: error("缺少批次 ID。"), platform.loadSecret("mineru.token").orEmpty(), task.fileName)
            }
            if (paused) break
            when (status.state.lowercase()) {
                "done" -> {
                    val url = status.resultUrl ?: error("识别完成但没有结果下载地址。")
                    val raw = File(root, "${task.id}.${if (task.mode == MinerUMode.FREE) "md" else "zip"}")
                    task = task.copy(stage = DocumentTaskStage.DOWNLOADING, message = "正在下载识别结果…")
                    save(task, update)
                    val content = withContext(Dispatchers.IO) {
                        client.download(url, raw, if (task.mode == MinerUMode.FREE) 24L * 1024 * 1024 else 300L * 1024 * 1024)
                        val decoded = if (task.mode == MinerUMode.FREE) {
                            MinerUResultDecoder.decodeFreeMarkdown(raw)
                        } else {
                            MinerUResultDecoder.decodePreciseZip(raw) { name, order, bytes ->
                                try { platform.saveImage(name.substringAfterLast('/'), order, bytes) }
                                catch (_: Exception) { null }
                            }
                        }
                        ImportedContent(decoded.importText, decoded.images, decoded.notes + if (decoded.hasImageReferences && decoded.images.isEmpty()) listOf("识别正文包含图片位置，请在导入前核对原 PDF。") else emptyList(), task.fileName)
                    }
                    val textFile = File(root, "${task.id}.txt").apply { writeText(content.text) }
                    drafts.save(task.id, content)
                    platform.saveSetting("mineru.images", JSONArray().also { array -> content.images.forEach { image -> array.put(JSONObject().put("marker", image.marker).put("path", image.image.localPath).put("name", image.image.sourceName).put("order", image.image.order).put("width", image.image.width).put("height", image.image.height).put("size", image.image.sizeBytes)) } }.toString())
                    save(task.copy(stage = DocumentTaskStage.READY, resultPath = textFile.absolutePath, rawResultPath = raw.absolutePath, message = "识别完成，请核对后送入题库导入。", errorMessage = null), update)
                    return content
                }
                "failed" -> { save(task.copy(stage = DocumentTaskStage.FAILED, message = "MinerU 识别失败。", errorMessage = status.errorMessage ?: status.errorCode), update); return null }
                else -> {
                    task = task.copy(stage = if (status.state in listOf("running", "converting")) DocumentTaskStage.RUNNING else DocumentTaskStage.QUEUED,
                        extractedPages = status.extractedPages, totalPages = status.totalPages, message = if (status.totalPages > 0) "正在识别：${status.extractedPages}/${status.totalPages} 页" else "MinerU 状态：${status.state}", errorMessage = null)
                    save(task, update)
                }
            }
            delay(3000)
        }
        save(task.copy(stage = DocumentTaskStage.PAUSED, message = "查询已暂停，服务器可能仍在识别。"), update)
        return null
    }

    fun loadContent(): ImportedContent? {
        val task = loadTask() ?: return null
        drafts.load(task.id, task.fileName)?.let { return it }
        val path = task.resultPath ?: return null
        val file = File(path).canonicalFile
        require(file.toPath().startsWith(root.canonicalFile.toPath())) { "识别结果路径无效。" }
        if (!file.isFile || file.length() > 24L * 1024 * 1024) return null
        val images = JSONArray(platform.loadSetting("mineru.images") ?: "[]").let { array -> (0 until array.length()).map { index ->
            val image = array.getJSONObject(index)
            ExtractedImportImage(image.getString("marker"), QuestionImage(localPath = image.getString("path"), sourceName = image.optString("name"), order = image.optInt("order"), width = image.optInt("width").takeIf { it > 0 }, height = image.optInt("height").takeIf { it > 0 }, sizeBytes = image.optLong("size")))
        } }
        return ImportedContent(file.readText(), images, sourceName = task.fileName)
    }

    fun saveResult(content: ImportedContent, taskId: String) {
        val task = loadTask() ?: error("识别任务不存在，请重新打开结果。")
        require(task.id == taskId && task.stage == DocumentTaskStage.READY) { "识别任务已改变，请重新打开结果后核对。" }
        require(content.images.map { it.marker }.distinct().size == content.images.size) { "识别图片标记重复。" }
        content.images.forEach { image ->
            require(File(image.image.localPath).canonicalFile.toPath().startsWith(platform.assetRoot.canonicalFile.toPath())) { "识别图片路径无效。" }
        }
        drafts.save(task.id, content.copy(sourceName = task.fileName))
    }

    fun saveResult(text: String) {
        val task = loadTask() ?: return
        val content = loadContent() ?: return
        saveResult(content.copy(text = text), task.id)
    }

    fun exportRawResult(): Boolean {
        val task = loadTask() ?: error("没有可导出的识别任务。")
        require(task.stage == DocumentTaskStage.READY) { "请等待识别结果下载完成后再导出。" }
        val raw = File(task.rawResultPath ?: error("没有可导出的原始识别结果。")).canonicalFile
        val maximum = if (task.mode == MinerUMode.FREE) 24L * 1024 * 1024 else 300L * 1024 * 1024
        require(raw.toPath().startsWith(root.canonicalFile.toPath()) && raw.isFile && raw.length() in 1..maximum) { "原始识别结果已清理、路径无效或文件过大，请重新识别。" }
        val name = task.fileName.substringBeforeLast('.').replace(Regex("[\\r\\n/\\\\]"), "_").take(100).ifBlank { "文档" }
        return platform.saveDocument("$name-识别结果.${if (task.mode == MinerUMode.FREE) "md" else "zip"}", raw.readBytes())
    }
}
