package com.shiti.quiz.data

import com.shiti.quiz.application.ExamSettlementResult
import com.shiti.quiz.application.SubmitExam
import com.shiti.quiz.core.study.StudyAnswerResult
import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.data.testing.withDatabase
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** SQLite contract tests for atomic exam settlement and retry behavior. */
class SqlStudyRepositoryTest {
    private fun missedRecord(id: String) = StudyRecord(
        id = id,
        bankId = "bank",
        bankName = "题库",
        source = "考试",
        total = 1,
        correct = 0,
        questionResults = listOf(
            StudyAnswerResult(
                question = Question(id = "q1", type = QuestionType.SINGLE, question = "题干", answer = listOf("A")),
                userAnswer = listOf("B"),
                correct = false,
                answerText = "A",
                sourceBankId = "bank",
                sourceBankName = "题库"
            )
        )
    )

    @Test
    fun settleExamRemovesMatchingDraftAndKeepsOtherDrafts() = withDatabase { ctx ->
        val queries = ctx.database.learningStateQueries
        queries.insertLearningDraft("exam_session_draft", """{"session":"A"}""")
        queries.insertLearningDraft("other_draft", """{"session":"B"}""")
        val record = StudyRecord(id = "exam-1", source = "考试")

        assertEquals(ExamSettlementResult.Saved(record),
            SqlStudyRepository(ctx.database).settleExam(record, draftKey = "exam_session_draft"))

        assertNull(queries.selectLearningDraft("exam_session_draft").executeAsOneOrNull())
        assertEquals("""{"session":"B"}""", queries.selectLearningDraft("other_draft").executeAsOneOrNull())
        assertEquals(record, ctx.study.recordById(record.id))
    }

    @Test
    fun repeatedSettlementReturnsTheFirstStoredRecordAndDoesNotRepeatWrongUpdates() = withDatabase { ctx ->
        val repository = SqlStudyRepository(ctx.database)
        val first = missedRecord("exam-2")

        assertEquals(ExamSettlementResult.Saved(first), repository.settleExam(first, null))
        val retry = first.copy(title = "改名", timestamp = first.timestamp + 1, questionResults = emptyList())

        assertEquals(ExamSettlementResult.AlreadySaved(first), repository.settleExam(retry, null))

        assertEquals(first, ctx.study.recordById(first.id))
        assertEquals(1, ctx.study.records().size)
        assertEquals(1, ctx.study.wrongEntries().single().wrongCount)
    }

    @Test
    fun duplicateSettlementDoesNotClearTheDraft() = withDatabase { ctx ->
        val queries = ctx.database.learningStateQueries
        val repository = SqlStudyRepository(ctx.database)
        val record = StudyRecord(id = "exam-3", source = "考试")
        assertEquals(ExamSettlementResult.Saved(record), repository.settleExam(record, null))
        queries.insertLearningDraft("exam_session_draft", """{"session":"retry"}""")

        assertEquals(ExamSettlementResult.AlreadySaved(record), repository.settleExam(record, "exam_session_draft"))
        assertEquals("""{"session":"retry"}""", queries.selectLearningDraft("exam_session_draft").executeAsOneOrNull())
    }

    @Test
    fun failuresAtEachTransactionalWriteRollbackAndRetryExactlyOnce() {
        SqlStudyRepository.SettlementStep.entries.forEach { failurePoint ->
            withDatabase { ctx ->
                val draftKey = "exam_session_draft"
                val draft = """{"session":"retryable"}"""
                ctx.database.learningStateQueries.insertLearningDraft(draftKey, draft)
                var failAt: SqlStudyRepository.SettlementStep? = failurePoint
                val transact: ((() -> Unit) -> Unit) = { body -> ctx.database.transaction { body() } }
                val repository = SqlStudyRepository(ctx.database, transact) { step ->
                    if (step == failAt) error("injected transaction failure: $step")
                }
                val submit = SubmitExam(repository)
                val record = missedRecord("exam-${failurePoint.name}")

                assertEquals(ExamSettlementResult.StorageFailure, submit(record, draftKey), failurePoint.name)
                assertTrue(ctx.study.records().isEmpty(), failurePoint.name)
                assertTrue(ctx.study.wrongEntries().isEmpty(), failurePoint.name)
                assertEquals(draft, ctx.database.learningStateQueries.selectLearningDraft(draftKey).executeAsOneOrNull(), failurePoint.name)

                failAt = null
                assertEquals(ExamSettlementResult.Saved(record), submit(record, draftKey), failurePoint.name)
                assertEquals(ExamSettlementResult.AlreadySaved(record), submit(record, draftKey), failurePoint.name)
                assertEquals(listOf(record), ctx.study.records(), failurePoint.name)
                assertEquals(1, ctx.study.wrongEntries().single().wrongCount, failurePoint.name)
                assertNull(ctx.database.learningStateQueries.selectLearningDraft(draftKey).executeAsOneOrNull(), failurePoint.name)
            }
        }
    }
}
