package com.shiti.quiz.data

import com.shiti.quiz.core.study.StudyRecord

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.json.JSONArray
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NormalizedStudyStateTest {
    @Test
    fun legacyPartitionsMoveAtomicallyWithoutDroppingDuplicatesOrUnknownSnapshotFields() = withStore { database, _ ->
        val favorite = JSONObject().put("bankId", "bank").put("question", JSONObject().put("id", "q"))
            .put("futureField", JSONObject().put("keep", true))
        val raw = linkedMapOf(
            StudyStateCodec.WRONG to "[]",
            StudyStateCodec.FAVORITES to JSONArray().put(favorite).put(favorite).toString(),
            StudyStateCodec.SLASHED to "[{\"bankId\":\"bank\",\"questionKey\":\"q\",\"slashedAt\":7}]",
            StudyStateCodec.RECORDS to "[{\"id\":\"record\",\"questionResults\":[],\"futureMetadata\":\"keep\"}]",
            StudyStateCodec.PROGRESS to "{\"BANK:bank\":4}",
            StudyStateCodec.RECITE_PROGRESS to "{\"FILTER:BLANK:BANK:bank\":2}",
            NormalizedStudyState.DRAFT to "  {\"opaqueExamDraft\":true}  "
        )
        raw.forEach { (key, value) -> database.quizDatabaseQueries.insertLegacyState(key, value) }
        database.quizDatabaseQueries.insertLegacyState("dark_theme_enabled", "true")

        val values = CanonicalStateStore(database).readValues()

        raw.forEach { (key, value) -> when {
            key in NormalizedStudyState.arrayKeys -> assertTrue(JSONArray(value).similar(JSONArray(values.getValue(key))), key)
            key == NormalizedStudyState.DRAFT -> assertEquals(value, values[key], key)
            else -> assertTrue(JSONObject(value).similar(JSONObject(values.getValue(key))), key)
        } }
        NormalizedStudyState.keys.forEach { assertNull(database.quizDatabaseQueries.selectLegacyStateValue(it).executeAsOneOrNull(), it) }
        assertEquals(2, StudyStore(database).favoriteCount())
        assertEquals(setOf("bank" to "q"), StudyStore(database).favoriteKeys())
        assertEquals(4, StudyStore(database).progress("BANK:bank"))
        assertEquals(2, StudyStore(database).progress("FILTER:BLANK:BANK:bank", recite = true))
        assertEquals("true", values["dark_theme_enabled"])
        assertEquals(4, database.learningStateQueries.selectLearningEntries(StudyStateCodec.FAVORITES).executeAsList().size +
            database.learningStateQueries.selectLearningEntries(StudyStateCodec.SLASHED).executeAsList().size +
            database.learningStateQueries.selectLearningEntries(StudyStateCodec.RECORDS).executeAsList().size)
        assertTrue(database.learningStateQueries.selectLearningCollections().executeAsList().all { it.opaque_value == null })
        assertEquals(values, CanonicalStateStore(database).readValues())
    }

    @Test
    fun prependingARecordWritesOneRowAndLeavesOlderPayloadsAndPositionsUntouched() = withStore { database, trace ->
        val state = CanonicalStateStore(database)
        val records = List(100) { index -> StudyRecord(id = "record-$index", timestamp = (100 - index).toLong()) }
        state.migrate(emptyList(), mapOf(StudyStateCodec.RECORDS to StudyStateCodec.recordsToJson(records).toString()), 1L)
        val before = database.learningStateQueries.selectLearningEntries(StudyStateCodec.RECORDS).executeAsList()
        val next = listOf(StudyRecord(id = "new-record", timestamp = 200L)) + records
        trace.clear()

        state.save(null, mapOf(StudyStateCodec.RECORDS to StudyStateCodec.recordsToJson(next).toString()))

        assertEquals(1, trace.writes.size, trace.writes.joinToString("\n"))
        assertTrue(trace.writes.single().startsWith("insert or replace into learning_entry"))
        assertEquals(before, database.learningStateQueries.selectLearningEntries(StudyStateCodec.RECORDS).executeAsList().drop(1))
        assertEquals(next, StudyStore(database).records())
        trace.clear()
        state.save(null, mapOf(StudyStateCodec.RECORDS to StudyStateCodec.recordsToJson(next).toString()))
        assertTrue(trace.writes.isEmpty(), trace.writes.joinToString("\n"))
    }

    @Test
    fun editingOneFavoriteOrProgressScopeDoesNotRewriteTheOtherEntries() = withStore { database, trace ->
        val state = CanonicalStateStore(database)
        val favorites = listOf("first", "second").map { FavoriteEntry("bank", "题库",
            Question(id = it, type = QuestionType.SHORT, question = "题干 $it")) }
        state.migrate(emptyList(), mapOf(
            StudyStateCodec.FAVORITES to StudyStateCodec.favoritesToJson(favorites).toString(),
            StudyStateCodec.PROGRESS to JSONObject(mapOf("BANK:first" to 1, "BANK:second" to 2)).toString()
        ), 1L)
        val neighbor = database.learningStateQueries.selectLearningEntries(StudyStateCodec.FAVORITES).executeAsList().last()
        trace.clear()

        state.save(null, mapOf(
            StudyStateCodec.FAVORITES to StudyStateCodec.favoritesToJson(listOf(favorites.first().copy(bankName = "新名称"), favorites.last())).toString(),
            StudyStateCodec.PROGRESS to JSONObject(mapOf("BANK:first" to 3, "BANK:second" to 2)).toString()
        ))

        assertEquals(2, trace.writes.size, trace.writes.joinToString("\n"))
        assertEquals(1, trace.writes.count { it.startsWith("insert or replace into learning_entry") })
        assertEquals(1, trace.writes.count { it.startsWith("insert or replace into learning_progress") })
        assertEquals(neighbor, database.learningStateQueries.selectLearningEntries(StudyStateCodec.FAVORITES).executeAsList().last())
        assertEquals(3, StudyStore(database).progress("BANK:first"))
        assertEquals(2, StudyStore(database).progress("BANK:second"))
    }

    @Test
    fun savingAndDeletingARecordUsesItsIndexWithoutDecodingHistoricalAnswers() = withStore { database, trace ->
        val state = CanonicalStateStore(database)
        state.migrate(emptyList(), mapOf(StudyStateCodec.RECORDS to
            "[{\"id\":\"old\",\"questionResults\":[\"unknown-old-answer-format\"],\"futureField\":true}]"), 1L)
        val study = StudyStore(database)
        val record = StudyRecord(id = "new", timestamp = 100L)
        trace.clear()

        assertTrue(study.saveRecord(record))

        assertEquals(1, trace.writes.size, trace.writes.joinToString("\n"))
        assertTrue(trace.writes.single().startsWith("insert or replace into learning_entry"))
        assertEquals(listOf("new", "old"), study.recordSummaries().map { it.id })
        trace.clear()
        assertTrue(!study.saveRecord(record))
        assertTrue(trace.writes.isEmpty())
        assertTrue(study.deleteRecord("old"))
        assertEquals(1, trace.writes.size)
        assertTrue(trace.writes.single().startsWith("delete from learning_entry where state_key = ? and entry_id = ?"))
        assertEquals(listOf(record), study.records())
    }

    @Test
    fun aFailureDuringLegacyMigrationRetainsEveryOldPartitionAndCanBeRetried() = withStore { database, trace ->
        val records = "[{\"id\":\"one\"},{\"id\":\"two\"}]"
        database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.FAVORITES, "[]")
        database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.RECORDS, records)
        database.quizDatabaseQueries.insertLegacyState(NormalizedStudyState.DRAFT, "draft")
        val before = database.quizDatabaseQueries.selectAllLegacyState().executeAsList()
        var entryWrites = 0
        trace.failOnWrite = { it.startsWith("insert or replace into learning_entry") && ++entryWrites == 2 }

        assertFailsWith<IllegalStateException> { CanonicalStateStore(database).readValues() }

        trace.failOnWrite = null
        assertEquals(before, database.quizDatabaseQueries.selectAllLegacyState().executeAsList())
        assertTrue(database.learningStateQueries.selectLearningCollections().executeAsList().isEmpty())
        assertTrue(database.learningStateQueries.selectLearningEntries(StudyStateCodec.RECORDS).executeAsList().isEmpty())
        assertEquals(records, CanonicalStateStore(database).readValues()[StudyStateCodec.RECORDS])
        assertEquals("draft", CanonicalStateStore(database).readValues()[NormalizedStudyState.DRAFT])
        assertTrue(database.quizDatabaseQueries.selectAllLegacyState().executeAsList().isEmpty())
    }

    @Test
    fun corruptPartitionsRetainTheirBytesWithoutPreventingOtherPartitionsFromMigrating() = withStore { database, _ ->
        val corrupt = "  not valid JSON\n"
        database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.WRONG, corrupt)
        database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.FAVORITES, "[]")
        database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.PROGRESS, "{\"BANK:bank\":8}")

        val values = CanonicalStateStore(database).readValues()

        assertEquals(corrupt, values[StudyStateCodec.WRONG])
        assertEquals(0, StudyStore(database).favoriteCount())
        assertEquals(8, StudyStore(database).progress("BANK:bank"))
        assertFailsWith<org.json.JSONException> { StudyStore(database).wrongEntries() }
        assertNull(database.quizDatabaseQueries.selectLegacyStateValue(StudyStateCodec.WRONG).executeAsOneOrNull())
        assertEquals(corrupt, database.learningStateQueries.selectLearningCollection(StudyStateCodec.WRONG).executeAsOne().opaque_value)
    }

    @Test
    fun legacyWritesAfterMigrationCannotEraseNormalizedRowsOrResurrectClearedData() = withStore { database, _ ->
        val state = CanonicalStateStore(database)
        val favorite = "[{\"bankId\":\"bank\",\"question\":{\"id\":\"kept\"}}]"
        state.migrate(emptyList(), mapOf(StudyStateCodec.FAVORITES to favorite,
            NormalizedStudyState.DRAFT to "kept-exam"), 1L)
        val expected = state.readValues()

        // An older binary only knows legacy_state and can write empty collections on startup.
        database.quizDatabaseQueries.insertLegacyState("banks", "stale preferences catalog")
        database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.FAVORITES, "[]")
        database.quizDatabaseQueries.insertLegacyState(NormalizedStudyState.DRAFT, "stale-exam")

        assertEquals(expected, CanonicalStateStore(database).readValues())
        assertEquals(expected, CanonicalStateStore(database).read().values)
        StudyStore(database).clearLearningData()
        database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.FAVORITES, favorite)
        database.quizDatabaseQueries.insertLegacyState(NormalizedStudyState.DRAFT, "stale-exam")
        assertTrue(CanonicalStateStore(database).readValues().isEmpty())
        assertEquals(0, StudyStore(database).favoriteCount())
    }

    @Test
    fun settingsOnlySyncPreservesLateLegacyMirrorPartitionsAfterEmptyProjectionReads() = withStore { database, _ ->
        val catalog = QuestionBankStore(database)
        catalog.replaceBank("bank", "镜像题库", "组", listOf(Question(id = "q", type = QuestionType.SHORT, question = "题干")))
        val source = mapOf("banks" to "retained preferences snapshot",
            ANDROID_SNAPSHOT_GENERATION_STATE_KEY to "42",
            StudyStateCodec.WRONG to "opaque wrong-book bytes",
            StudyStateCodec.FAVORITES to "opaque favorite bytes",
            StudyStateCodec.RECORDS to "opaque record bytes")
        source.forEach { (key, value) -> database.quizDatabaseQueries.insertLegacyState(key, value) }

        SettingsStore(database).replace(setOf("dark_theme_enabled"), mapOf("dark_theme_enabled" to "true"))

        source.forEach { (key, value) -> assertEquals(value, catalog.legacyState(key), key) }
        assertEquals("true", catalog.legacyState("dark_theme_enabled"))
        assertEquals("题干", catalog.bankQuestions("bank").single().question)
        // Relocation is allowed; source bytes survive through the public canonical accessor.
        listOf(StudyStateCodec.WRONG, StudyStateCodec.FAVORITES, StudyStateCodec.RECORDS).forEach {
            assertNull(database.quizDatabaseQueries.selectLegacyStateValue(it).executeAsOneOrNull())
        }
    }

    @Test
    fun preMarkerNormalizedPartitionsWinOverStaleLegacyJson() = withStore { database, _ ->
        // Covers databases written by the earlier normalization implementation without a marker.
        NormalizedStudyState(database).saveValue(StudyStateCodec.RECORDS, "[{\"id\":\"kept\"}]")
        NormalizedStudyState(database).saveValue(NormalizedStudyState.DRAFT, "kept-exam")
        database.quizDatabaseQueries.insertLegacyState(StudyStateCodec.RECORDS, "[]")
        database.quizDatabaseQueries.insertLegacyState(NormalizedStudyState.DRAFT, "stale-exam")

        val values = CanonicalStateStore(database).readValues()

        assertEquals("[{\"id\":\"kept\"}]", values[StudyStateCodec.RECORDS])
        assertEquals("kept-exam", values[NormalizedStudyState.DRAFT])
        assertNull(database.quizDatabaseQueries.selectLegacyStateValue(StudyStateCodec.RECORDS).executeAsOneOrNull())
    }

    @Test
    fun clearAndPrimaryMigrationCannotResurrectNormalizedLearningOrExamDrafts() = withStore { database, _ ->
        val state = CanonicalStateStore(database)
        state.migrate(emptyList(), mapOf(StudyStateCodec.RECORDS to "[{\"id\":\"old\"}]",
            StudyStateCodec.PROGRESS to "{\"BANK:bank\":5}", NormalizedStudyState.DRAFT to "exam",
            "dark_theme_enabled" to "true"), 1L)

        StudyStore(database).clearLearningData()

        assertEquals(mapOf("dark_theme_enabled" to "true"), state.readValues())
        assertTrue(state.isPrimary())
        assertTrue(!state.migrate(emptyList(), mapOf(StudyStateCodec.RECORDS to "[{\"id\":\"stale\"}]"), 2L))
        assertTrue(StudyStore(database).records().isEmpty())
        assertTrue(database.learningStateQueries.selectLearningDrafts().executeAsList().isEmpty())
    }

    private fun withStore(block: (QuizDatabase, RecordingDriver) -> Unit) {
        val native = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val trace = RecordingDriver(native)
        try {
            QuizDatabase.Schema.create(trace)
            block(QuizDatabase(trace), trace)
        } finally { native.close() }
    }

    private class RecordingDriver(private val delegate: SqlDriver) : SqlDriver by delegate {
        val writes = mutableListOf<String>()
        var failOnWrite: ((String) -> Boolean)? = null
        fun clear() { writes.clear() }

        override fun <R> executeQuery(identifier: Int?, sql: String, mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?): QueryResult<R> =
            delegate.executeQuery(identifier, sql, mapper, parameters, binders)

        override fun execute(identifier: Int?, sql: String, parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?): QueryResult<Long> {
            val normalized = sql.trim().replace(Regex("\\s+"), " ").lowercase()
            writes += normalized
            if (failOnWrite?.invoke(normalized) == true) error("injected learning-row write failure")
            return delegate.execute(identifier, sql, parameters, binders)
        }
    }
}
