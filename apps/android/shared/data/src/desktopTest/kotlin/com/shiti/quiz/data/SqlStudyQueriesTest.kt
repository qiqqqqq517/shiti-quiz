package com.shiti.quiz.data

import com.shiti.quiz.data.testing.withDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 记录详情查询契约的数据层实现（方案任务 D1）。 */
class SqlStudyQueriesTest {
    @Test
    fun readsTheRecordWithItsQuestionResultsById() = withDatabase { ctx ->
        val record = StudyRecord(
            id = "record-1",
            bankId = "bank",
            bankName = "题库",
            source = "考试",
            total = 2,
            correct = 1,
            timestamp = 1_700_000_000_000,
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
                    userAnswer = listOf("A"),
                    correct = true,
                    answerText = "A"
                )
            )
        )
        ctx.study.saveRecord(record)

        val loaded = SqlStudyQueries(ctx.database).getStudyRecord("record-1")

        assertEquals(record.id, loaded?.id)
        assertEquals(record.total, loaded?.total)
        assertEquals(record.correct, loaded?.correct)
        assertEquals(1, loaded?.questionResults?.size)
        assertEquals("q1", loaded?.questionResults?.single()?.question?.id)
    }

    @Test
    fun unknownOrBlankIdReturnsNull() = withDatabase { ctx ->
        val queries = SqlStudyQueries(ctx.database)
        assertNull(queries.getStudyRecord("missing"))
        assertNull(queries.getStudyRecord(""))
    }
}
