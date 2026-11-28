package com.shiti.quiz.data

import com.shiti.quiz.data.testing.withDatabase
import org.json.JSONArray
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** IA-01: a historical record selected in the list must keep its ID and open its detail. */
class MissingRecordIdTest {
    @Test
    fun savedMissingAndWhitespaceIdsStayStableAndOpenTheirDetails() = withDatabase { ctx ->
        val state = NormalizedStudyState(ctx.database)
        val raw = JSONArray("""[{"title":"missing","future":{"keep":1}},
            {"id":"","title":"empty"},{"id":" \t\n","title":"whitespace"}]""")
        state.saveArray(StudyStateCodec.RECORDS, raw)
        val first = ctx.study.recordSummaries().associate { it.title to it.id }
        assertEquals(first, ctx.study.recordSummaries().associate { it.title to it.id })
        assertTrue(first.values.all(String::isNotBlank))
        assertEquals(3, first.values.toSet().size)
        first.forEach { (title, id) -> assertEquals(title, assertNotNull(ctx.study.recordById(id)).title) }
        assertEquals(first, ctx.study.records().associate { it.title to it.id })
        state.saveArray(StudyStateCodec.RECORDS, raw)
        assertEquals(first, ctx.study.recordSummaries().associate { it.title to it.id })
        val rows = ctx.database.learningStateQueries.selectLearningEntries(StudyStateCodec.RECORDS).executeAsList()
        assertEquals(1, JSONObject(rows.single { it.title == "missing" }.payload).getJSONObject("future").getInt("keep"))
        assertTrue(!JSONObject(rows.single { it.title == "missing" }.payload).has("id"))
    }

    @Test
    fun alreadyNormalizedMissingIdsAreRepairedWithoutRewritingPayloadOrPosition() = withDatabase { ctx ->
        val queries = ctx.database.learningStateQueries
        ctx.database.quizDatabaseQueries.insertMigration("normalized_learning_state_v1", 1)
        queries.insertLearningCollection(StudyStateCodec.RECORDS, null)
        val payloads = listOf("""{"title":"old null","future":{"keep":1}}""", """{"id":" \t","title":"old blank"}""")
        payloads.forEachIndexed { index, payload ->
            queries.insertLearningEntry(StudyStateCodec.RECORDS, "anonymous:$index#0", index.toLong() * 1024,
                null, null, if (index == 0) null else " \t", 0, if (index == 0) "old null" else "old blank", "练习", 0, 0, payload)
        }
        val first = ctx.study.recordSummaries().associate { it.title to it.id }
        assertEquals(first, ctx.study.recordSummaries().associate { it.title to it.id })
        first.forEach { (title, id) -> assertEquals(title, assertNotNull(ctx.study.recordById(id)).title) }
        val rows = queries.selectLearningEntries(StudyStateCodec.RECORDS).executeAsList()
        assertEquals(payloads, rows.map { it.payload })
        assertEquals(listOf(0L, 1024L), rows.map { it.position })
        assertTrue(rows.all { !it.entry_id.isNullOrBlank() })
    }

    @Test
    fun legacyMigrationAndDirectReplayAssignTheSameMissingIds() {
        val raw = """[{"title":"one"},{"id":"","title":"two"}]"""
        var migrated = emptyMap<String, String>()
        withDatabase { ctx ->
            ctx.database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.RECORDS, raw)
            migrated = ctx.study.recordSummaries().associate { it.title to it.id }
        }
        withDatabase { ctx ->
            NormalizedStudyState(ctx.database).saveArray(StudyStateCodec.RECORDS, JSONArray(raw))
            val direct = ctx.study.recordSummaries().associate { it.title to it.id }
            assertEquals(2, direct.size)
            assertEquals(migrated, direct)
        }
    }

    @Test
    fun missingIdentityCannotOverwriteAnExplicitRecordUsingTheFallback() = withDatabase { ctx ->
        val state = NormalizedStudyState(ctx.database)
        state.saveArray(StudyStateCodec.RECORDS, JSONArray("""[{"title":"missing"}]"""))
        val candidate = ctx.study.recordSummaries().single().id
        val raw = JSONArray().put(JSONObject().put("title", "missing"))
            .put(JSONObject().put("id", candidate).put("title", "explicit"))
        state.saveArray(StudyStateCodec.RECORDS, raw)
        val first = ctx.study.recordSummaries().associate { it.title to it.id }
        assertEquals(candidate, first.getValue("explicit"))
        assertTrue(first.getValue("missing") != candidate)
        assertEquals(2, first.values.toSet().size)
        state.saveArray(StudyStateCodec.RECORDS, raw)
        assertEquals(first, ctx.study.recordSummaries().associate { it.title to it.id })
        first.forEach { (title, id) -> assertEquals(title, assertNotNull(ctx.study.recordById(id)).title) }
    }
}
