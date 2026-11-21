package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.compose.importer.ExtractedImportImage
import com.shiti.quiz.compose.importer.ImportedContent
import com.shiti.quiz.importer.model.QuestionImage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** 每个识别任务独立保存正文和图片选择，单次文件替换同时发布两者。 */
internal class DocumentResultDraftStore(private val root: File) {
    fun load(taskId: String, sourceName: String): ImportedContent? {
        val file = file(taskId)
        if (!file.exists()) return null
        require(file.isFile && file.length() <= MAX_BYTES) { "识别核对草稿过大或无法读取。" }
        val json = JSONObject(file.readText())
        require(json.getString("taskId") == taskId && json.getInt("version") == 1) { "识别核对草稿与任务不匹配。" }
        val images = json.getJSONArray("images").let { array -> List(array.length()) { index ->
            val value = array.getJSONObject(index)
            ExtractedImportImage(value.getString("marker"), QuestionImage(
                id = value.getString("id"), localPath = value.getString("path"), sourceName = value.optString("name"),
                order = value.optInt("order"), width = value.optInt("width").takeIf { it > 0 },
                height = value.optInt("height").takeIf { it > 0 }, sizeBytes = value.optLong("size")
            ))
        } }
        val warnings = json.optJSONArray("warnings")?.let { array -> List(array.length()) { array.getString(it) } }.orEmpty()
        return ImportedContent(json.getString("text"), images, warnings, sourceName)
    }

    fun save(taskId: String, content: ImportedContent) {
        require(content.text.toByteArray().size <= 24 * 1024 * 1024) { "识别正文超过 24 MiB。" }
        val target = file(taskId)
        val bytes = JSONObject().put("version", 1).put("taskId", taskId).put("text", content.text)
            .put("warnings", JSONArray(content.warnings)).put("images", JSONArray().apply {
                content.images.forEach { item ->
                    val image = item.image
                    put(JSONObject().put("marker", item.marker).put("id", image.id).put("path", image.localPath)
                        .put("name", image.sourceName).put("order", image.order).put("width", image.width)
                        .put("height", image.height).put("size", image.sizeBytes))
                }
            }).toString().toByteArray()
        require(bytes.size <= MAX_BYTES) { "识别核对草稿超过大小限制。" }
        val temporary = Files.createTempFile(root.toPath(), "draft-", ".tmp")
        try {
            Files.write(temporary, bytes)
            try { Files.move(temporary, target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
            catch (_: AtomicMoveNotSupportedException) { Files.move(temporary, target.toPath(), StandardCopyOption.REPLACE_EXISTING) }
        } finally { Files.deleteIfExists(temporary) }
    }

    private fun file(taskId: String): File {
        require(taskId.matches(Regex("[A-Za-z0-9_-]{1,120}"))) { "识别任务 ID 无效。" }
        val target = File(root, "$taskId.draft.json").canonicalFile
        require(target.parentFile == root.canonicalFile) { "识别核对草稿路径无效。" }
        return target
    }

    private companion object { const val MAX_BYTES = 48 * 1024 * 1024L }
}
