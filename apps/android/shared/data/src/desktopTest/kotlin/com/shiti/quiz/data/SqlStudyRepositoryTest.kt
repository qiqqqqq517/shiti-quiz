package com.shiti.quiz.data

import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.data.testing.withDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 交卷用例的数据层实现：跨记录、错题与考试草稿的同一事务语义（方案任务 C2）。 */
class SqlStudyRepositoryTest {
    @Test
    fun settleExamRemovesMatchingDraftAndKeepsOtherDrafts() = withDatabase { ctx ->
        val queries = ctx.database.learningStateQueries
        queries.insertLearningDraft("exam_session_draft", """{"session":"A"}""")
        queries.insertLearningDraft("other_draft", """{"session":"B"}""")
        val repository = SqlStudyRepository(ctx.database)

        assertTrue(repository.settleExam(StudyRecord(id = "exam-1", source = "考试"), draftKey = "exam_session_draft"))

        assertNull(queries.selectLearningDraft("exam_session_draft").executeAsOneOrNull())
        assertEquals("""{"session":"B"}""", queries.selectLearningDraft("other_draft").executeAsOneOrNull()!!)
        assertTrue(repository.hasRecord("exam-1"))
    }

    @Test
    fun repeatedSettlementIsIdempotentAndKeepsTheOriginalRecord() = withDatabase { ctx ->
        val repository = SqlStudyRepository(ctx.database)
        val record = StudyRecord(id = "exam-2", source = "考试")

        assertTrue(repository.settleExam(record, null))
        assertFalse(repository.settleExam(record.copy(title = "改名"), null))

        assertEquals("学习记录", ctx.study.records().single().title)
        assertEquals(1, ctx.study.records().size)
    }

    @Test
    fun aConflictingSettlementDoesNotClearTheDraft() = withDatabase { ctx ->
        val queries = ctx.database.learningStateQueries
        val repository = SqlStudyRepository(ctx.database)
        val record = StudyRecord(id = "exam-3", source = "考试")
        assertTrue(repository.settleExam(record, null))
        queries.insertLearningDraft("exam_session_draft", """{"session":"retry"}""")

        assertFalse(repository.settleExam(record, draftKey = "exam_session_draft"))

        assertEquals(
            """{"session":"retry"}""",
            queries.selectLearningDraft("exam_session_draft").executeAsOneOrNull()!!
        )
    }

    @Test
    fun settleExamWritesWrongBookEntriesForMissedQuestions() = withDatabase { ctx ->
        val record = StudyRecord(
            id = "exam-4",
            bankId = "bank",
            bankName = "题库",
            source = "考试",
            total = 1,
            correct = 0,
            questionResults = listOf(
                StudyAnswerResult(
                    question = com.shiti.quiz.importer.model.Question(
                        id = "q1",
                        type = com.shiti.quiz.importer.model.QuestionType.SINGLE,
                        question = "题干",
                        answer = listOf("A"),
                        options = listOf(
                            com.shiti.quiz.importer.model.Option("A", "甲"),
                            com.shiti.quiz.importer.model.Option("B", "乙")
                        )
                    ),
                    userAnswer = listOf("B"),
                    correct = false,
                    answerText = "A",
                    sourceBankId = "bank",
                    sourceBankName = "题库"
                )
            )
        )

        assertTrue(SqlStudyRepository(ctx.database).settleExam(record, draftKey = "exam_session_draft"))

        assertEquals(1, ctx.study.wrongEntries().size)
        assertEquals(1, ctx.study.records().size)
    }
}
