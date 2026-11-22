package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BackupMergeRestoreTest {
    private val repository = QuizRepository
    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        repository.resetForTesting()
        context.getSharedPreferences("shiti_quiz_native", 0).edit().clear().commit()
    }

    @After
    fun tearDown() = repository.resetForTesting()

    private fun importOwnFullBackup() {
        val question = Question(
            id = "audit-q1",
            type = QuestionType.SINGLE,
            question = "审查测试题",
            options = listOf(Option("A", "甲"), Option("B", "乙")),
            answer = listOf("A")
        )
        repository.importBank(context, "审查测试库", listOf(question))
        assertTrue(repository.startExam(1, 10))
        repository.toggleExamAnswer("B", multiple = false)
        repository.submitExam()
        assertEquals(1, repository.studyRecords.size)
        val backup = repository.exportFullBackupJson()
        assertEquals(1, repository.previewBackupBytes(backup.toByteArray()).recordCount)
        assertTrue(repository.importBackupJson(context, backup).startsWith("已导入"))
        assertEquals(2, repository.studyRecords.size)
    }

    @Test
    fun importCopyMustNotCreateDuplicateRecordIds() {
        importOwnFullBackup()
        val ids = repository.studyRecords.map { it.id }
        assertEquals("导入副本后学习记录 ID 必须唯一，保证 LazyColumn 与按 ID 查删正确", ids.size, ids.distinct().size)
    }

    @Test
    fun mergedLocalBackupMustRemainValidForWebDav() {
        importOwnFullBackup()
        val afterMerge = repository.exportFullBackupZip()
        val preview = repository.previewBackupBytes(afterMerge)
        assertEquals("导入副本后本地全量备份仍应可被云备份校验器读取", 2, preview.recordCount)
    }

    @Test
    fun repairsLegacyDuplicateRecordIdsInArchivesAndOnRestart() {
        val preferences = context.getSharedPreferences("shiti_quiz_native", 0)
        importOwnFullBackup()
        val legacy = JSONObject(repository.exportFullBackupJson())
        val legacyRecords = legacy.getJSONArray("studyRecords")
        val firstId = legacyRecords.getJSONObject(0).getString("id")
        legacyRecords.getJSONObject(1).put("id", firstId)
        assertTrue(preferences.edit().putString("study_records", legacyRecords.toString()).commit())

        repository.resetForTesting()
        repository.init(context)
        val repairedIds = repository.studyRecords.map { it.id }
        assertEquals(2, repairedIds.distinct().size)
        assertEquals(firstId, repairedIds.first())
        repository.resetForTesting()
        repository.init(context)
        assertEquals(repairedIds, repository.studyRecords.map { it.id })

        val bytes = legacy.toString().toByteArray()
        assertEquals(2, repository.previewBackupBytes(bytes).recordCount)
        val restored = repository.replaceContentFromBackupBytes(bytes)
        assertTrue(restored, restored.startsWith("已覆盖恢复"))
        assertEquals(2, repository.studyRecords.map { it.id }.distinct().size)
    }
}
