package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BackupSnapshotRestoreTest {
    private val repository = QuizRepository
    private val context get() = RuntimeEnvironment.getApplication()
    private val question = Question(
        id = "audit-snapshot-question",
        type = QuestionType.SINGLE,
        question = "请选择甲。",
        options = listOf(Option("A", "甲"), Option("B", "乙")),
        answer = listOf("A")
    )

    @Before
    fun setUp() {
        repository.resetForTesting()
        assertTrue(context.getSharedPreferences("shiti_quiz_native", 0).edit().clear().commit())
    }

    @After
    fun tearDown() = repository.resetForTesting()

    private fun submitCorrectExam() {
        assertTrue(repository.startExam(1, 10))
        repository.toggleExamAnswer("A", multiple = false)
        repository.submitExam()
        val result = repository.studyRecords.single().questionResults.single()
        assertTrue(result.correct)
        assertEquals(listOf("A"), result.userAnswer)
        assertEquals(listOf("A"), result.question.answer)
    }

    @Test
    fun importCopyRetainsExamQuestionSnapshotDespiteLaterAnswerEdit() {
        repository.importBank(context, "备份历史测试库", listOf(question))
        val bankId = repository.banks.single().id
        submitCorrectExam()
        assertTrue(repository.updateQuestion(context, bankId, question.copy(question = "请选择乙。", answer = listOf("B"))))
        assertEquals(listOf("B"), repository.banks.single().questions.single().answer)
        assertEquals(listOf("A"), repository.studyRecords.single().questionResults.single().question.answer)

        val backup = repository.exportFullBackupZip()
        assertEquals(1, repository.previewBackupBytes(backup).recordCount)
        repository.clearAllLocalData(context)
        val result = repository.importBackupBytes(context, "record-snapshot.zip", backup)
        assertTrue(result, result.startsWith("已导入"))
        val imported = repository.studyRecords.single().questionResults.single()
        assertTrue(imported.correct)
        assertEquals(listOf("A"), imported.userAnswer)
        assertEquals(listOf("B"), repository.banks.single().questions.single().answer)
        assertEquals("导入副本应保留答题时的历史参考答案", listOf("A"), imported.question.answer)
    }

    @Test
    fun recordsOnlyFullBackupCanBeImportedAsCopy() {
        val group = "备份历史组"
        repository.importBank(context, "备份历史测试库", listOf(question), groupName = group)
        assertTrue(repository.setPracticeGroupScope(context, group))
        val bankId = repository.banks.single().id
        submitCorrectExam()
        assertNull(repository.studyRecords.single().bankId)
        repository.deleteBank(context, bankId)
        assertTrue(repository.banks.isEmpty())
        assertNotNull(repository.studyRecords.singleOrNull())

        val backup = repository.exportFullBackupZip()
        val preview = repository.previewBackupBytes(backup)
        assertEquals(0, preview.bankCount)
        assertEquals(1, preview.recordCount)
        repository.clearAllLocalData(context)
        val result = repository.importBackupBytes(context, "record-only.zip", backup)
        assertTrue(result, result.startsWith("已导入"))
        assertEquals(1, repository.studyRecords.size)
    }
}