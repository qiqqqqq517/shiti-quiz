package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.compose.importer.ExtractedImportImage
import com.shiti.quiz.compose.importer.ImportedContent
import com.shiti.quiz.importer.model.QuestionImage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DocumentRecognitionDraftTest {
    @Test fun excludingAnImagePersistsTextAndImageSelectionAcrossServiceRecreation() = fixture { platform ->
        seed(platform, "task")
        val service = DocumentRecognitionService(platform)
        val original = service.loadContent()!!
        val edited = original.copy(text = original.text.replace("[[QIMG:1]]", ""), images = emptyList())
        service.saveResult(edited, "task")
        val reopened = DocumentRecognitionService(platform).loadContent()!!
        assertEquals(edited.text, reopened.text)
        assertEquals(emptyList(), reopened.images)
        assertEquals("试卷.pdf", reopened.sourceName)
        // 旧键仍含原图，新的任务草稿必须优先于旧键。
        assertEquals(1, JSONArray(platform.loadSetting("mineru.images")).length())
    }

    @Test fun savingTextAndASelectedImagePreservesImageIdentityAndMetadata() = fixture { platform ->
        seed(platform, "task")
        val source = DocumentRecognitionService(platform).loadContent()!!
        val image = source.images.single().copy(image = source.images.single().image.copy(id = "stable-image", width = 120, height = 80))
        val edited = source.copy(text = "已核对\n${image.marker}", images = listOf(image), warnings = listOf("待复核"))
        DocumentRecognitionService(platform).saveResult(edited, "task")
        assertEquals(edited, DocumentRecognitionService(platform).loadContent())
    }

    @Test fun stalePageCannotWriteItsDraftIntoAnotherTask() = fixture { platform ->
        seed(platform, "first")
        val service = DocumentRecognitionService(platform)
        val old = service.loadContent()!!
        seed(platform, "second")
        assertFailsWith<IllegalArgumentException> { service.saveResult(old.copy(images = emptyList()), "first") }
        assertEquals(1, service.loadContent()!!.images.size)
        assertTrue(!File(platform.root, "document-tasks/second.draft.json").exists())
    }

    @Test fun eachTaskLoadsOnlyItsOwnSavedImageSelection() = fixture { platform ->
        seed(platform, "first")
        val service = DocumentRecognitionService(platform)
        service.saveResult(service.loadContent()!!.copy(images = emptyList()), "first")
        seed(platform, "second")
        assertEquals(1, service.loadContent()!!.images.size)
        seed(platform, "first")
        assertEquals(0, service.loadContent()!!.images.size)
    }

    private fun fixture(action: (ServiceTestPlatform) -> Unit) {
        val root = Files.createTempDirectory("shiti-document-draft-").toFile()
        try { action(ServiceTestPlatform(root)) } finally { root.deleteRecursively() }
    }

    private fun seed(platform: ServiceTestPlatform, id: String) {
        val file = File(platform.root, "document-tasks/$id.txt").apply { parentFile.mkdirs(); writeText("1. 题干 [[QIMG:1]]\n答案：A") }
        val image = File(platform.assetRoot, "$id.png").apply { writeBytes(byteArrayOf(1)) }
        platform.saveSetting("mineru.task", JSONObject().put("id", id).put("mode", "PRECISE").put("name", "试卷.pdf")
            .put("pdf", File(file.parentFile, "$id.pdf").absolutePath).put("size", 5).put("range", "")
            .put("stage", "READY").put("result", file.absolutePath).toString())
        platform.saveSetting("mineru.images", JSONArray().put(JSONObject().put("marker", "[[QIMG:1]]")
            .put("path", image.absolutePath).put("name", "fixture.png").put("order", 1).put("size", 1)).toString())
    }
}
