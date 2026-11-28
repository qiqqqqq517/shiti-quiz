package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.data.AndroidQuizStorage
import java.util.concurrent.Executors
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AndroidBackupFollowupTest {
    private val repository = QuizRepository
    private val context get() = RuntimeEnvironment.getApplication()
    private val simple = Question(id = "q", type = QuestionType.SINGLE, question = "题干", options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A"))

    @Before fun initialize() {
        repository.resetForTesting()
        assertTrue(context.getSharedPreferences("shiti_quiz_native", 0).edit().clear().commit())
        repository.init(context)
    }
    @After fun reset() = repository.resetForTesting()

    @Test fun fullBackupPreservesNineManualAlternativesInTopLevelAndReadingBlanks() {
        val alternatives = (1..9).map { "同义答案$it" }
        val blank = Question(type = QuestionType.BLANK, question = "___", blankAnswers = listOf(alternatives))
        val reading = Question(type = QuestionType.READING, question = "材料", subQuestions = listOf(
            SubQuestion(type = QuestionType.BLANK, question = "___", blankAnswers = listOf(alternatives))
        ))
        repository.importBank(context, "多备选", listOf(blank, reading))
        val archive = repository.exportFullBackupZip()
        assertEquals(2, repository.previewBackupBytes(archive).questionCount)
        assertTrue(repository.replaceContentFromBackupBytes(archive).startsWith("已覆盖恢复"))
        assertEquals(alternatives, repository.banks.single().questions[0].blankAnswers.single())
        assertEquals(alternatives, repository.banks.single().questions[1].subQuestions.single().blankAnswers.single())
    }

    @Test fun localImportRestoresSafePreferencesOnlyWhenExplicitlySelected() {
        repository.importBank(context, "偏好备份", listOf(simple))
        repository.setDarkThemeEnabled(context, true)
        repository.setPracticeReciteModeEnabled(context, true)
        val root = JSONObject(repository.exportFullBackupJson())
        val settings = root.getJSONObject("settings")
        assertFalse(settings.has("ai_api_key"))
        assertFalse(settings.has("ai_api_base_url"))
        settings.put("ai_api_base_url", "https://untrusted.example/v1")
            .put("ai_api_key", "must-not-import").put("webdav_password", "must-not-import")
        repository.setDarkThemeEnabled(context, false)
        repository.setPracticeReciteModeEnabled(context, false)
        val endpoint = repository.aiApiBaseUrl
        val bytes = root.toString().toByteArray()
        assertTrue(repository.importBackupBytes(context, "preferences.json", bytes).startsWith("已导入"))
        assertFalse(repository.darkThemeEnabled)
        assertFalse(repository.practiceReciteModeEnabled)
        assertTrue(repository.importBackupBytes(context, "preferences.json", bytes, restoreSettings = true).startsWith("已导入"))
        assertTrue(repository.darkThemeEnabled)
        assertTrue(repository.practiceReciteModeEnabled)
        assertEquals(endpoint, repository.aiApiBaseUrl)
        assertEquals("", repository.aiApiKey)
        repository.resetForTesting()
        repository.init(context)
        assertTrue(repository.darkThemeEnabled)
        assertTrue(repository.practiceReciteModeEnabled)
        assertEquals(endpoint, repository.aiApiBaseUrl)
    }

    @Test fun backgroundPreparationDoesNotPublishContentOrPreferencesBeforeUiCommit() {
        repository.importBank(context, "原题库", listOf(simple))
        repository.setDarkThemeEnabled(context, true)
        val archive = repository.exportFullBackupZip()
        repository.setDarkThemeEnabled(context, false)
        val before = repository.banks.toList()
        val worker = Executors.newSingleThreadExecutor()
        val prepared = try {
            worker.submit<QuizBackupManager.PreparedBackupImport> {
                repository.prepareBackupImport(context, "prepared.zip", archive, restoreSettings = true)
            }.get()
        } finally { worker.shutdown() }

        assertEquals(before, repository.banks)
        assertFalse(repository.darkThemeEnabled)
        assertEquals(1, repository.banks.size)
        assertTrue(repository.applyPreparedBackupImport(context, prepared).startsWith("已导入"))
        assertEquals(2, repository.banks.size)
        assertTrue(repository.darkThemeEnabled)
        repository.resetForTesting()
        repository.init(context)
        assertEquals(2, repository.banks.size)
        assertTrue(repository.darkThemeEnabled)
    }

    @Test fun invalidPreparedInputDoesNotChangeExistingContent() {
        repository.importBank(context, "保留题库", listOf(simple))
        val before = repository.banks.toList()
        val prepared = repository.prepareBackupImport(context, "broken.json", "{broken".toByteArray())

        assertTrue(repository.applyPreparedBackupImport(context, prepared).startsWith("导入失败"))
        assertEquals(before, repository.banks)
    }

    @Test fun failedFlushBeforePublicationRemovesUnreferencedStagedAssets() {
        repository.importBank(context, "保留题库", listOf(simple))
        val prepared = repository.prepareBackupImport(context, "staged.zip", repository.exportFullBackupZip())
            as QuizBackupManager.PreparedBackupImport.Content
        assertTrue(prepared.assetDir.isDirectory)
        val before = repository.banks.toList()
        val storage = AndroidQuizStorage.open(context)
        storage.beforeCommitForTesting = { error("simulated pending settings failure") }
        storage.saveSettings(mapOf("dark_theme_enabled" to "true"))
        try {
            assertTrue(runCatching { repository.applyPreparedBackupImport(context, prepared) }.isFailure)
            assertFalse(prepared.assetDir.exists())
            assertEquals(before, repository.banks)
        } finally {
            storage.beforeCommitForTesting = null
        }
    }

    @Test fun aUserBankWithLegacyDemoIdentitySurvivesRestoreAndRestart() {
        repository.importBank(context, "用户题库", listOf(simple))
        val root = JSONObject(repository.exportFullBackupJson())
        root.getJSONArray("banks").getJSONObject(0).put("id", "demo-bank")
        root.put("activeBankId", "demo-bank")
        val bytes = root.toString().toByteArray()
        assertEquals(1, repository.previewBackupBytes(bytes).bankCount)
        assertTrue(repository.replaceContentFromBackupBytes(bytes).startsWith("已覆盖恢复"))
        repository.resetForTesting()
        repository.init(context)
        assertEquals("demo-bank", repository.banks.single().id)
        assertEquals(simple.question, repository.banks.single().questions.single().question)
        repository.deleteBank(context, "demo-bank")
        repository.resetForTesting()
        repository.init(context)
        assertTrue(repository.banks.isEmpty())
    }

    @Test fun importingPreferencesRollsBackMemoryAndStorageWhenTheContentTransactionFails() {
        repository.importBank(context, "原题库", listOf(simple))
        repository.setDarkThemeEnabled(context, true)
        val bytes = repository.exportFullBackupJson().toByteArray()
        repository.setDarkThemeEnabled(context, false)
        val storage = AndroidQuizStorage.open(context)
        storage.values()
        val originalBanks = repository.banks.toList()
        var writes = 0
        storage.beforeCommitForTesting = { if (++writes == 1) error("simulated transaction failure") }
        try {
            assertTrue(repository.importBackupBytes(context, "preferences.json", bytes, restoreSettings = true).startsWith("导入失败"))
            assertFalse(repository.darkThemeEnabled)
            assertEquals(originalBanks, repository.banks)
            assertEquals("false", storage.stateValues().getString("dark_theme_enabled"))
        } finally {
            storage.beforeCommitForTesting = null
        }
    }
}
