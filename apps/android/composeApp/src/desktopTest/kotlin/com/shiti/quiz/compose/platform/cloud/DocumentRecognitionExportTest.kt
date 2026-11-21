package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.cloud.mineru.MinerUMode
import androidx.compose.ui.graphics.ImageBitmap
import com.shiti.quiz.compose.platform.ImportDocument
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.importer.model.QuestionImage
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class DocumentRecognitionExportTest {
    @Test fun preciseExportKeepsTheOriginalArchiveAndAdditionalFormats() = withPlatform { platform ->
        val bytes = byteArrayOf(80, 75, 3, 4, 1, 2, 3)
        val raw = File(platform.root, "document-tasks/result.zip").apply { parentFile.mkdirs(); writeBytes(bytes) }
        platform.setTask(raw, MinerUMode.PRECISE)
        assertEquals(true, DocumentRecognitionService(platform).exportRawResult())
        assertEquals("试卷-识别结果.zip", platform.savedName)
        assertContentEquals(bytes, platform.savedBytes)
    }

    @Test fun cancellingTheSaveDialogDoesNotReportAnExport() = withPlatform { platform ->
        val raw = File(platform.root, "document-tasks/result.md").apply { parentFile.mkdirs(); writeText("识别正文") }
        platform.setTask(raw, MinerUMode.FREE)
        platform.acceptSave = false
        assertFalse(DocumentRecognitionService(platform).exportRawResult())
    }

    @Test fun taskCannotExportFilesOutsideItsOwnResultDirectory() = withPlatform { platform ->
        val outside = File(platform.root, "outside.zip").apply { writeText("不应导出") }
        platform.setTask(outside, MinerUMode.PRECISE)
        assertFailsWith<IllegalArgumentException> { DocumentRecognitionService(platform).exportRawResult() }
        assertEquals(null, platform.savedBytes)
    }

    private fun withPlatform(action: (FakePlatform) -> Unit) {
        val root = Files.createTempDirectory("shiti-document-export-").toFile()
        try { action(FakePlatform(root)) } finally { root.deleteRecursively() }
    }

    private class FakePlatform(val root: File) : PlatformServices {
        override val assetRoot = File(root, "question_assets").apply { mkdirs() }
        private val settings = mutableMapOf<String, String>()
        var savedName: String? = null
        var savedBytes: ByteArray? = null
        var acceptSave = true
        fun setTask(raw: File, mode: MinerUMode) {
            settings["mineru.task"] = JSONObject().put("id", "test").put("mode", mode.name).put("name", "试卷.pdf")
                .put("pdf", File(root, "source.pdf").absolutePath).put("size", 10).put("range", "")
                .put("stage", DocumentTaskStage.READY.name).put("rawResult", raw.absolutePath).toString()
        }
        override fun chooseImportDocument(): ImportDocument? = null
        override fun choosePdfDocument(): ImportDocument? = null
        override fun saveDocument(suggestedName: String, bytes: ByteArray): Boolean { savedName = suggestedName; savedBytes = bytes; return acceptSave }
        override fun decodeImage(path: String): ImageBitmap? = null
        override fun saveImage(sourceName: String, order: Int, bytes: ByteArray): QuestionImage = error("不应创建图片")
        override fun loadSecret(key: String): String? = null
        override fun saveSecret(key: String, value: String?) = Unit
        override fun loadSetting(key: String): String? = settings[key]
        override fun saveSetting(key: String, value: String?) { if (value == null) settings.remove(key) else settings[key] = value }
    }
}
