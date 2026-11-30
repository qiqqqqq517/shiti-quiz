package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.cloud.mineru.MinerUMode
import com.shiti.quiz.cloud.mineru.MinerUSettings
import com.shiti.quiz.compose.platform.ImportDocument
import com.shiti.quiz.compose.platform.PlatformServices
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DocumentRecognitionErrorPolicyTest {
    @Test fun submissionFailureDoesNotPersistOrDisplayRawCredentialErrors() = runBlocking {
        fixture { platform, failingPlatform ->
            val service = DocumentRecognitionService(failingPlatform)
            val updates = mutableListOf<DocumentRecognitionTask>()
            val result = service.start(ImportDocument("fixture.pdf", "%PDF-1.7".toByteArray()),
                MinerUSettings(mode = MinerUMode.PRECISE), updates::add)
            assertNull(result)
            assertEquals(DocumentTaskStage.FAILED, updates.last().stage)
            assertSafeFailure(platform, updates.last())
        }
    }

    @Test fun resumeFailureDoesNotPersistOrDisplayRawCredentialErrors() = runBlocking {
        fixture { platform, failingPlatform ->
            platform.saveSetting("mineru.task", JSONObject().put("id", "fixture").put("mode", "PRECISE")
                .put("name", "fixture.pdf").put("pdf", "fixture.pdf").put("size", 8)
                .put("range", "").put("batch", "fixture-batch").put("stage", "PAUSED").toString())
            val updates = mutableListOf<DocumentRecognitionTask>()
            assertNull(DocumentRecognitionService(failingPlatform).resume(updates::add))
            assertEquals(DocumentTaskStage.PAUSED, updates.last().stage)
            assertSafeFailure(platform, updates.last())
        }
    }

    private fun assertSafeFailure(platform: ServiceTestPlatform, task: DocumentRecognitionTask) {
        val message = assertNotNull(task.errorMessage)
        assertFalse(message.contains(SENSITIVE), "UI task must not retain the raw credential-store exception")
        assertFalse(platform.loadSetting("mineru.task").orEmpty().contains(SENSITIVE),
            "ordinary persisted task settings must not retain sensitive error text")
    }

    private suspend fun fixture(block: suspend (ServiceTestPlatform, PlatformServices) -> Unit) {
        val root = Files.createTempDirectory("shiti-document-error-policy-").toFile()
        try {
            val platform = ServiceTestPlatform(root)
            val failingPlatform = object : PlatformServices by platform {
                override fun loadSecret(key: String): String? = throw IllegalStateException(SENSITIVE)
            }
            block(platform, failingPlatform)
        } finally {
            root.deleteRecursively()
        }
    }

    private companion object {
        const val SENSITIVE = "SYNTHETIC-MINERU-TOKEN"
    }
}
