package com.shiti.quiz.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 记录详情查询契约的数据层实现（方案任务 D1）。 */
class SqlStudyQueriesTest {
    private fun withDatabase(block: (QuizDatabase) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        try {
            block(DatabaseFactory.create(driver))
        } finally {
            driver.close()
        }
    }

    @Test
    fun readsTheRecordWithItsQuestionResultsById() = withDatabase { database ->
        val store = StudyStore(database)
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
        store.saveRecord(record)

        val loaded = SqlStudyQueries(database).getStudyRecord("record-1")

        assertEquals(record.id, loaded?.id)
        assertEquals(record.total, loaded?.total)
        assertEquals(record.correct, loaded?.correct)
        assertEquals(1, loaded?.questionResults?.size)
        assertEquals("q1", loaded?.questionResults?.single()?.question?.id)
    }

    @Test
    fun unknownOrBlankIdReturnsNull() = withDatabase { database ->
        val queries = SqlStudyQueries(database)
        assertNull(queries.getStudyRecord("missing"))
        assertNull(queries.getStudyRecord(""))
    }
}
