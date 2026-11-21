package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class QuizRepositoryBackupCompatibilityTest {
    private val repository = QuizRepository
    private val context get() = RuntimeEnvironment.getApplication()

    @After
    fun reset() = repository.resetForTesting()

    @Test
    fun oldNativeJsonAndZipRetainStudyDataAndAttachItToTheImportedBank() {
        val question = Question(id = "q1", type = QuestionType.SINGLE, question = "旧版题目", options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A"))
        repository.importBank(context, "迁移题库", listOf(question))
        assertTrue(repository.startExam(1, 10))
        repository.toggleExamAnswer("B", multiple = false)
        repository.submitExam()
        assertTrue(repository.startPracticeSession(questionCount = 1, allowedTypes = setOf(QuestionType.SINGLE)))
        assertTrue(repository.toggleCurrentPracticeFavorite(context))
        repository.setPracticeSlashEnabled(context, true)
        assertTrue(repository.slashCurrentPracticeQuestion(context))
        val legacy = JSONObject(repository.exportFullBackupJson())
            .put("app", "Shiroha Quiz")
            .put("kind", "shiroha_quiz_full_backup")
        val originalBankId = repository.banks.single().id
        val json = legacy.toString().toByteArray()
        val zip = ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use {
                it.putNextEntry(ZipEntry("backup.json"))
                it.write(json)
                it.closeEntry()
            }
        }.toByteArray()

        listOf("old.json" to json, "old.zip" to zip).forEach { (name, bytes) ->
            val preview = repository.previewBackupBytes(bytes)
            assertEquals(listOf(1, 1, 1, 1), listOf(preview.wrongCount, preview.favoriteCount, preview.recordCount, preview.slashedCount))

            repository.clearAllLocalData(context)
            assertTrue(repository.replaceContentFromBackupBytes(bytes).startsWith("已覆盖恢复"))
            assertRestoredOldNativeData(originalBankId, assertNewBankId = false)

            repository.clearAllLocalData(context)
            assertTrue(repository.importBackupBytes(context, name, bytes).startsWith("已导入"))
            assertRestoredOldNativeData(originalBankId, assertNewBankId = true)
        }
    }

    private fun assertRestoredOldNativeData(originalBankId: String, assertNewBankId: Boolean) {
        val bank = repository.banks.single()
        if (assertNewBankId) assertNotEquals(originalBankId, bank.id)
        assertEquals(bank.id, repository.wrongBook.single().bankId)
        assertEquals(bank.id, repository.favoriteQuestions.single().bankId)
        assertEquals(bank.id, repository.slashedQuestions.single().bankId)
        val record = repository.studyRecords.single()
        assertEquals(bank.id, record.bankId)
        assertEquals(bank.id, record.questionResults.single().sourceBankId)
        assertEquals(listOf("B"), record.questionResults.single().userAnswer)
    }

    @Test
    fun oldWebGroupDetailResolvesTheReferencedBankRatherThanTheRecordBank() {
        val json = """
            {"app":"Shiroha Quiz","kind":"shiroha_quiz_web_full_backup","schemaVersion":1,
             "banks":[
               {"id":"one","name":"甲库","questions":[{"id":"same","type":"single","question":"甲库题目","options":{"A":"甲","B":"乙"},"answer":["A"]}]},
               {"id":"two","name":"乙库","questions":[{"id":"same","type":"single","question":"乙库题目","options":{"A":"甲","B":"乙"},"answer":["B"]}]}],
             "wrongBook":{"two":[{"id":"same","wrongCount":2}]},"favorites":{"two":["same"]},
             "records":[{"id":"old-record","bankId":"one","mode":"exam","scopeType":"group","total":1,"correct":0,
               "details":[{"questionId":"same","sourceBankId":"two","question":"乙库题目","type":"single","answer":["B"],"chosen":["A"],"correct":false}]}]}
        """.trimIndent()
        val preview = repository.previewBackupBytes(json.toByteArray())
        assertEquals(listOf(1, 1, 1), listOf(preview.wrongCount, preview.favoriteCount, preview.recordCount))
        repository.importBank(context, "临时题库", emptyList())
        assertTrue(repository.replaceContentFromBackupBytes(json.toByteArray()).startsWith("已覆盖恢复"))
        assertDetailUsesSecondBank()

        repository.resetForTesting()
        assertTrue(repository.importBackupJson(context, json).startsWith("已导入"))
        assertDetailUsesSecondBank()
    }

    private fun assertDetailUsesSecondBank() {
        val bank = repository.banks.single { it.name == "乙库" }
        val detail = repository.studyRecords.single().questionResults.single()
        assertEquals(bank.id, detail.sourceBankId)
        assertEquals("乙库题目", detail.question.question)
        assertEquals("B", detail.answerText)
        assertEquals(bank.id, repository.wrongBook.single().bankId)
        assertEquals(bank.id, repository.favoriteQuestions.single().bankId)
    }
}
