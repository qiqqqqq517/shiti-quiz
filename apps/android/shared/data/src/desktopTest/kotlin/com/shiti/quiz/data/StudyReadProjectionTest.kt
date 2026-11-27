package com.shiti.quiz.data

import com.shiti.quiz.core.study.StudyAnswerResult
import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.core.study.StudyRecordSummary

import com.shiti.quiz.data.testing.withDatabase
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StudyReadProjectionTest {
    @Test
    fun favoriteKeysMatchFullFavoritesAndTrackTogglesAcrossBanks() = withDatabase { ctx ->
        val study = ctx.study
        val question = Question(
            id = "shared", type = QuestionType.SINGLE, question = "题干", answer = listOf("A"),
            inkStrokes = listOf(InkStroke(points = List(1200) { InkPoint(0.5f, it.toFloat()) }))
        )
        val first = StudyQuestionRef("first", "甲库", question = question)
        val second = StudyQuestionRef("second", "乙库", question = question)
        study.toggleFavorite(first)
        study.toggleFavorite(second)

        assertEquals(study.favorites().map { it.bankId to it.question.id }.toSet(), study.favoriteKeys())
        assertEquals(setOf("first" to "shared", "second" to "shared"), study.favoriteKeys())
        assertEquals(study.favorites().size, study.favoriteCount())

        study.toggleFavorite(first)
        assertEquals(setOf("second" to "shared"), study.favoriteKeys())
        study.removeFavorite("second", "shared")
        assertTrue(study.favoriteKeys().isEmpty())
    }

    @Test
    fun favoriteKeysDeduplicateLegacyEntriesWithoutMatchingBlankQuestionIds() = withDatabase { ctx ->
        val database = ctx.database
        val study = ctx.study
        val entries = JSONArray()
            .put(JSONObject().put("bankId", "bank").put("question", JSONObject().put("id", "q")))
            .put(JSONObject().put("bankId", "bank").put("question", JSONObject().put("id", "q")))
            .put(JSONObject().put("bankId", "bank").put("question", JSONObject().put("id", "")))
            .put(JSONObject().put("bankId", "bank").put("question", JSONObject()))
        database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.FAVORITES, entries.toString())

        val keys = study.favoriteKeys()

        assertEquals(3, keys.size)
        assertEquals(4, study.favoriteCount())
        assertTrue(("bank" to "q") in keys)
        assertFalse(("bank" to "") in keys)
        keys.filter { it.second != "q" }.forEach { assertEquals(it.second, UUID.fromString(it.second).toString()) }
    }

    @Test
    fun recordSummariesMatchFullMetadataWithoutChangingStoredRecords() = withDatabase { ctx ->
        val database = ctx.database
        val study = ctx.study
        val question = Question(id = "q", type = QuestionType.SHORT, question = "历史快照", analysis = "保留解析")
        val result = StudyAnswerResult(question, listOf("作答"), correct = false, answerText = "参考答案")
        val records = listOf(
            StudyRecord(id = "older", bankId = "bank", source = "考试", title = "旧考试", total = 20, correct = 15, timestamp = 10L, questionResults = listOf(result)),
            StudyRecord(id = "newer", source = "练习", title = "新练习", total = 8, correct = 7, timestamp = 30L, questionResults = listOf(result)),
            StudyRecord(id = "tied", bankId = "bank", title = "同时间练习", total = 2, timestamp = 30L)
        )
        val raw = StudyStateCodec.recordsToJson(records).toString()
        database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.RECORDS, raw)
        val fullRecords = study.records()
        val expected = fullRecords.map { StudyRecordSummary(it.id, it.bankId, it.title, it.source, it.total, it.correct, it.timestamp) }

        assertEquals(expected, study.recordSummaries())
        assertEquals(listOf("newer", "tied", "older"), study.recordSummaries().map { it.id })
        assertEquals(raw, CanonicalStateStore(database).readValues()[StudyStateCodec.RECORDS])
        assertNull(database.quizDatabaseQueries.selectLegacyStateValue(StudyStateCodec.RECORDS).executeAsOneOrNull())
        assertEquals(fullRecords, study.records())
    }

    @Test
    fun summaryDefaultsMatchLegacyCodecIncludingMissingAndBlankIds() = withDatabase { ctx ->
        val database = ctx.database
        val study = ctx.study
        database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.RECORDS, JSONArray()
            .put(JSONObject().put("id", "defaults"))
            .put(JSONObject().put("id", "").put("bankId", JSONObject.NULL))
            .put(JSONObject().put("bankId", "bank"))
            .toString())

        val summaries = study.recordSummaries()
        val records = study.records()

        assertEquals(3, summaries.size)
        assertEquals("defaults", summaries.first().id)
        assertEquals(records.map { it.bankId }, summaries.map { it.bankId })
        assertEquals(records.map { it.title }, summaries.map { it.title })
        assertEquals(records.map { it.source }, summaries.map { it.source })
        assertEquals(records.map { it.total }, summaries.map { it.total })
        assertEquals(records.map { it.correct }, summaries.map { it.correct })
        assertEquals(records.map { it.timestamp }, summaries.map { it.timestamp })
        summaries.drop(1).forEach { assertEquals(it.id, UUID.fromString(it.id).toString()) }
    }

    @Test
    fun summariesReadOnlyTopLevelFieldsWhenHistoricalAnswersCannotBeDecoded() = withDatabase { ctx ->
        val database = ctx.database
        val study = ctx.study
        val raw = JSONArray().put(JSONObject()
            .put("id", "summary").put("bankId", "bank").put("title", "学习记录")
            .put("source", "练习").put("total", 3).put("correct", 2).put("timestamp", 42L)
            .put("questionResults", JSONArray().put("旧版本不可用的逐题内容")))
        database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.RECORDS, raw.toString())

        assertEquals(listOf(StudyRecordSummary("summary", "bank", "学习记录", "练习", 3, 2, 42L)), study.recordSummaries())
    }

    @Test
    fun emptyLearningStateProducesEmptyReadProjections() = withDatabase { ctx ->
        val study = ctx.study
        assertTrue(study.favoriteKeys().isEmpty())
        assertEquals(0, study.favoriteCount())
        assertTrue(study.recordSummaries().isEmpty())
    }
}
