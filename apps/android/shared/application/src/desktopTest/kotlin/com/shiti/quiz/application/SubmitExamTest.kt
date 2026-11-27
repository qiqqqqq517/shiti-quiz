package com.shiti.quiz.application

import com.shiti.quiz.application.ports.StudyRepositoryPort
import com.shiti.quiz.core.study.StudyRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

class SubmitExamTest {
    private fun record(id: String = "exam-1"): StudyRecord = StudyRecord(
        id = id,
        bankId = "bank",
        source = "考试",
        title = "首次答卷",
        timestamp = 100L,
        total = 1,
        correct = 0,
        questionResults = listOf(
            com.shiti.quiz.core.study.StudyAnswerResult(
                question = com.shiti.quiz.importer.model.Question(
                    id = "q1",
                    type = com.shiti.quiz.importer.model.QuestionType.SINGLE,
                    question = "题目",
                    answer = listOf("A")
                ),
                userAnswer = listOf("B"),
                correct = false,
                answerText = "B",
                sourceBankId = "bank"
            )
        )
    )

    @Test
    fun savesOnceAndDeletesOnlyTheSpecifiedDraft() {
        val repository = InMemoryStudyRepository()
        repository.putDraft("exam_session_draft", "原草稿")
        repository.putDraft("other_draft", "另一个草稿")
        val first = record()

        assertEquals(ExamSettlementResult.Saved(first), SubmitExam(repository)(first, "exam_session_draft"))

        assertEquals(first, repository.record(first.id))
        assertEquals(1, repository.recordCount())
        assertEquals(1, repository.wrongCount("bank", "q1"))
        assertNull(repository.draft("exam_session_draft"))
        assertEquals("另一个草稿", repository.draft("other_draft"))
    }

    @Test
    fun duplicateDifferentPayloadReturnsTheFirstStoredRecordWithoutRepeatingSideEffects() {
        val repository = InMemoryStudyRepository()
        val submit = SubmitExam(repository)
        val first = record()
        assertEquals(ExamSettlementResult.Saved(first), submit(first, null))
        repository.putDraft("exam_session_draft", "retry payload")
        val changed = first.copy(title = "重试输入", timestamp = 999L, questionResults = emptyList())

        assertEquals(ExamSettlementResult.AlreadySaved(first), submit(changed, "exam_session_draft"))

        assertEquals(first, repository.record(first.id))
        assertEquals(1, repository.recordCount())
        assertEquals(1, repository.wrongCount("bank", "q1"))
        assertEquals("retry payload", repository.draft("exam_session_draft"))
    }

    @Test
    fun everyFailurePointRollsBackAndRetryCommitsOnlyOnce() {
        InMemoryStudyRepository.FailurePoint.entries.forEach { point ->
            val repository = InMemoryStudyRepository()
            val submit = SubmitExam(repository)
            val first = record()
            repository.putDraft("exam_session_draft", "未交卷答案")
            repository.failOnceAt = point

            assertEquals(ExamSettlementResult.StorageFailure, submit(first, "exam_session_draft"), point.name)
            assertNull(repository.record(first.id), point.name)
            assertEquals(0, repository.wrongCount("bank", "q1"), point.name)
            assertEquals("未交卷答案", repository.draft("exam_session_draft"), point.name)

            assertEquals(ExamSettlementResult.Saved(first), submit(first, "exam_session_draft"), point.name)
            assertEquals(ExamSettlementResult.AlreadySaved(first), submit(first, "exam_session_draft"), point.name)
            assertEquals(1, repository.recordCount(), point.name)
            assertEquals(1, repository.wrongCount("bank", "q1"), point.name)
            assertNull(repository.draft("exam_session_draft"), point.name)
        }
    }

    @Test
    fun unexpectedRepositoryExceptionBecomesRetryableStorageFailure() {
        val repository = object : StudyRepositoryPort {
            override fun settleExam(record: StudyRecord, draftKey: String?): ExamSettlementResult =
                error("驱动不可用")
        }

        assertEquals(ExamSettlementResult.StorageFailure, SubmitExam(repository)(record(), null))
    }

    @Test
    fun invalidIdRemainsACallerError() {
        assertFailsWith<IllegalArgumentException> {
            SubmitExam(InMemoryStudyRepository())(record(id = " "), null)
        }
    }
}
