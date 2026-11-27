package com.shiti.quiz.data

import com.shiti.quiz.core.study.StudyAnswerResult
import com.shiti.quiz.core.study.StudyRecord

import com.shiti.quiz.data.testing.withDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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

    @Test
    fun recordByIdMigratesLegacyPartitionBeforeReading() = withDatabase { ctx ->
        ctx.database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.RECORDS,
            """[{"id":"legacy-record","questionResults":[],"futureField":"kept"}]""")

        val loaded = SqlStudyQueries(ctx.database).getStudyRecord("legacy-record")

        assertEquals("legacy-record", loaded?.id)
        assertEquals("学习记录", loaded?.title)
        assertEquals("练习", loaded?.source)
        assertNull(ctx.database.quizDatabaseQueries.selectLegacyStateValue(StudyStateCodec.RECORDS).executeAsOneOrNull())
    }

    @Test
    fun recordByIdDoesNotHideCorruptOpaqueRecordsPartition() = withDatabase { ctx ->
        val corrupt = "not valid record JSON"
        ctx.database.learningStateQueries.insertLearningCollection(StudyStateCodec.RECORDS, corrupt)

        assertFailsWith<org.json.JSONException> {
            SqlStudyQueries(ctx.database).getStudyRecord("missing")
        }
    }

    @Test
    fun recordByIdDecodesOnlyTheRequestedRow() = withDatabase { ctx ->
        val queries = ctx.database.learningStateQueries
        queries.insertLearningEntry(StudyStateCodec.RECORDS, "bad-history", 0, null, null, "bad-history", 1,
            "损坏旧记录", "考试", 1, 0, "not-json")
        ctx.study.saveRecord(StudyRecord(id = "target", title = "目标记录"))

        assertEquals("目标记录", SqlStudyQueries(ctx.database).getStudyRecord("target")?.title)
    }
}
