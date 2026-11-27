package com.shiti.quiz.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.json.JSONArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CanonicalStateStoreTest {
    @Test
    fun migrationReplacesAnOlderMirrorAtomicallyAndOnlyOnce() = withStore { database, store, _ ->
        val queries = database.quizDatabaseQueries
        QuestionBankStore(database).replaceBank("old-mirror", "旧镜像", "旧组", listOf(question("old")))
        queries.insertLegacyState("dark_theme_enabled", "old")
        queries.insertLegacyState("removed-old-setting", "old")
        queries.insertMigration("android_preferences_to_sqlite_v1", 1L)
        val banks = listOf(bank("second", "乙库", question("shared")), bank("first", "甲库", question("shared")),
            bank("empty", "空题库"))
        val records = "  [{\"id\":\"record\",\"historical\":\"keep exactly\"}] \n"
        val values = linkedMapOf("banks" to "obsolete mirror JSON", ANDROID_SNAPSHOT_GENERATION_STATE_KEY to "99",
            "study_records" to records, "dark_theme_enabled" to "true", "active_bank_id" to "second")

        assertTrue(store.migrate(banks, values, 42L))

        assertTrue(store.isPrimary())
        assertEquals(banks, store.read().banks)
        assertEquals((values - setOf("banks", ANDROID_SNAPSHOT_GENERATION_STATE_KEY)) +
            ("study_records" to JSONArray(records).toString()), store.read().values)
        assertEquals(JSONArray(records).toString(), store.read().values["study_records"])
        assertNull(queries.selectLegacyStateValue("study_records").executeAsOneOrNull())
        assertNull(queries.selectLegacyStateValue("banks").executeAsOneOrNull())
        assertNull(queries.selectLegacyStateValue(ANDROID_SNAPSHOT_GENERATION_STATE_KEY).executeAsOneOrNull())
        assertNull(queries.selectLegacyStateValue("removed-old-setting").executeAsOneOrNull())
        assertEquals(1L, queries.countMigration("android_preferences_to_sqlite_v1").executeAsOne())
        // Once primary, even corrupt stale preferences must never be reconsidered.
        assertFalse(store.migrate(listOf(bank("", "")), mapOf("api_key" to "legacy-secret"), 100L))
        assertEquals(banks, store.read().banks)
    }

    @Test
    fun aFailureAfterCatalogWritesRollsBackContentAndThePrimaryMarker() = withStore { database, store, trace ->
        QuestionBankStore(database).replaceBank("existing", "已有数据", "组", listOf(question("keep")))
        val queries = database.quizDatabaseQueries
        queries.insertLegacyState("banks", "old mirror")
        queries.insertLegacyState("study_records", "[{\"id\":\"keep\"}]")
        val before = store.read()
        val oldValues = queries.selectAllLegacyState().executeAsList()
        trace.clear()
        trace.failOnWrite = { it.startsWith("insert or replace into legacy_state") }

        assertFailsWith<IllegalStateException> {
            store.migrate(listOf(bank("replacement", "替换数据", question("new"))), mapOf("dark_theme_enabled" to "true"), 5L)
        }

        trace.failOnWrite = null
        assertTrue(trace.writes.any { it.startsWith("insert into question(") })
        assertFalse(store.isPrimary())
        assertEquals(before, store.read())
        assertEquals(oldValues, queries.selectAllLegacyState().executeAsList())
    }

    @Test
    fun invalidMigrationDataCannotChangeTheExistingDatabase() = withStore { database, store, trace ->
        QuestionBankStore(database).replaceBank("keep", "原数据", "组", listOf(question("q")))
        val before = store.read()
        val duplicateBanks = listOf(bank("duplicate", "一"), bank("duplicate", "二"))
        val duplicateQuestions = listOf(bank("duplicate-q", "重复题", question("q"), question("q")))
        val blankIds = listOf(bank("blank-q", "空ID", question("")))
        listOf(duplicateBanks, duplicateQuestions, blankIds).forEach { invalid ->
            trace.clear()
            assertFailsWith<IllegalArgumentException> { store.migrate(invalid, emptyMap(), 1L) }
            assertTrue(trace.writes.isEmpty())
            assertFalse(store.isPrimary())
            assertEquals(before, store.read())
        }
        listOf("", " ", "__unknown_internal", "api_key", "webdav_password", "access_token").forEach { invalid ->
            trace.clear()
            assertFailsWith<IllegalArgumentException> {
                store.migrate(listOf(bank("new", "新数据")), linkedMapOf("theme" to "new", invalid to "blocked"), 1L)
            }
            assertTrue(trace.writes.isEmpty())
            assertEquals(before, store.read())
        }
    }

    @Test
    fun readsNormalizedCatalogAfterSharedEditsAndIgnoresObsoleteOrSensitiveValues() = withStore { database, store, _ ->
        val original = bank("bank", "旧名称", question("q"))
        store.migrate(listOf(original), mapOf("dark_theme_enabled" to "true"), 1L)
        val latest = original.copy(name = "共享层改名", questions = listOf(question("q").copy(question = "共享层修改后的题干")))
        QuestionBankStore(database).replaceBank(latest.id, latest.name, latest.groupName, latest.questions)
        val queries = database.quizDatabaseQueries
        queries.insertLegacyState("banks", "not valid JSON and not authoritative")
        queries.insertLegacyState("api_key", "must not appear")
        queries.insertLegacyState("__private", "must not appear")

        val snapshot = store.read()

        assertEquals(listOf(latest), snapshot.banks)
        assertEquals(mapOf(
            "dark_theme_enabled" to "true",
            "wrong_book" to "[]",
            "favorite_questions" to "[]",
            "slashed_questions" to "[]"
        ), snapshot.values)
    }

    @Test
    fun clearingPrimaryContentCannotBeUndoneByAnotherLegacyMigration() = withStore { database, store, _ ->
        val legacy = listOf(bank("bank", "旧题库", question("q")))
        store.migrate(legacy, mapOf("wrong_book" to "[]", "dark_theme_enabled" to "true"), 1L)

        store.save(emptyList(), mapOf("wrong_book" to null, "active_bank_id" to null))
        database.quizDatabaseQueries.insertLegacyState("banks", "stale legacy content")

        assertTrue(store.isPrimary())
        assertTrue(store.read().banks.isEmpty())
        assertEquals(mapOf("dark_theme_enabled" to "true"), store.read().values)
        assertFalse(store.migrate(legacy, mapOf("wrong_book" to "old"), 2L))
        assertTrue(store.read().banks.isEmpty())
    }

    @Test
    fun savingIdenticalDataDoesNotWriteQuestionsOrOtherState() = withStore { _, store, trace ->
        val banks = listOf(bank("b", "乙库", question("q1"), question("q2")), bank("a", "甲库", question("q1")))
        val values = mapOf("study_records" to "[]", "dark_theme_enabled" to "true")
        store.migrate(banks, values, 1L)
        trace.clear()

        store.save(banks, values)

        assertTrue(trace.writes.isEmpty(), trace.writes.joinToString("\n"))
        assertEquals(banks, store.read().banks)
    }

    @Test
    fun changesToOneBankLeaveOtherBanksAndHistoricalSnapshotsUntouched() = withStore { database, store, trace ->
        val a = bank("a", "甲库", question("shared"), question("remove"))
        val b = bank("b", "乙库", question("shared"))
        val history = " [{\"id\":\"historic\",\"question\":\"old question text\"}] "
        val favorites = "[{\"bankId\":\"a\",\"oldSnapshot\":true}]"
        store.migrate(listOf(a, b), mapOf("study_records" to history, "favorite_questions" to favorites), 1L)
        val beforeOther = database.quizDatabaseQueries.selectQuestionsForBank("b").executeAsList()
        val changed = a.copy(name = "甲库新名称", groupName = "新分组",
            questions = listOf(a.questions.first().copy(analysis = "新解析"), question("added")))
        trace.clear()

        store.save(listOf(changed, b), emptyMap())

        assertEquals(listOf(changed, b), store.read().banks)
        assertEquals(beforeOther, database.quizDatabaseQueries.selectQuestionsForBank("b").executeAsList())
        assertEquals(JSONArray(history).toString(), store.read().values["study_records"])
        assertEquals(JSONArray(favorites).toString(), store.read().values["favorite_questions"])
        assertNull(database.quizDatabaseQueries.selectLegacyStateValue("study_records").executeAsOneOrNull())
        assertNull(database.quizDatabaseQueries.selectLegacyStateValue("favorite_questions").executeAsOneOrNull())
        assertEquals(1, trace.writes.count { it.startsWith("update question set") })
        assertEquals(1, trace.writes.count { it.startsWith("update question_bank set") })
        assertEquals(1, trace.writes.count { it.startsWith("insert into question(") })
        assertEquals(1, trace.writes.count { it.startsWith("delete from question where") })
        assertTrue(trace.writes.none { it.startsWith("delete from question_bank") })
        assertTrue(trace.writes.filter { it.startsWith("delete from question where") }.all { it.contains("and id =") })
    }

    @Test
    fun reorderingQuestionsUpdatesPositionsWithoutReplacingTheirRows() = withStore { _, store, trace ->
        val original = bank("bank", "题库", question("first"), question("second"), question("third"))
        store.migrate(listOf(original), emptyMap(), 1L)
        val reordered = original.copy(questions = listOf(original.questions[1], original.questions[0], original.questions[2]))
        trace.clear()

        store.save(listOf(reordered), emptyMap())

        assertEquals(listOf(reordered), store.read().banks)
        assertEquals(2, trace.writes.count { it.startsWith("update question set") })
        assertTrue(trace.writes.none { it.startsWith("insert into question(") || it.startsWith("delete from question") })
    }

    @Test
    fun partialValueSavesDoNotLoadOrModifyCatalogContent() = withStore { _, store, trace ->
        store.migrate(listOf(bank("bank", "题库", question("q"))),
            mapOf("study_records" to "raw history", "dark_theme_enabled" to "true", "exam_session_draft" to "draft"), 1L)
        trace.clear()

        store.save(null, mapOf("exam_session_draft" to null, "dark_theme_enabled" to "false"))

        assertTrue(trace.reads.none { Regex("from question\\b").containsMatchIn(it) })
        assertTrue(trace.writes.none { Regex("(?:into|update|from) question(?:_bank)?\\b").containsMatchIn(it) })
        assertEquals(mapOf("study_records" to "raw history", "dark_theme_enabled" to "false"), store.read().values)
        assertTrue(store.isPrimary())
    }

    @Test
    fun invalidPartialWritesRejectTheWholeRequestBeforeAnyCatalogOrStateChange() = withStore { _, store, trace ->
        val bank = bank("bank", "原题库", question("q"))
        store.migrate(listOf(bank), mapOf("theme" to "old"), 1L)
        val before = store.read()
        listOf("banks", "", " ", "__android_bank_order", ANDROID_SNAPSHOT_GENERATION_STATE_KEY,
            "ai_api_key", "password", "token", "credential").forEach { invalid ->
            trace.clear()
            assertFailsWith<IllegalArgumentException> {
                store.save(emptyList(), linkedMapOf("theme" to "new", invalid to "blocked"))
            }
            assertTrue(trace.writes.isEmpty())
            assertEquals(before, store.read())
        }
    }

    @Test
    fun anExamDraftIsContentAndCannotBeExportedOrChangedAsAnOrdinarySetting() = withStore { database, store, _ ->
        store.migrate(emptyList(), mapOf("exam_session_draft" to "current exam", "dark_theme_enabled" to "true"), 1L)
        val settings = SettingsStore(database)

        assertEquals(mapOf("dark_theme_enabled" to "true"), settings.all())
        assertFailsWith<IllegalArgumentException> { settings.set("exam_session_draft", "overwritten") }
        assertEquals("current exam", store.read().values["exam_session_draft"])
    }

    private fun question(id: String) = Question(id = id, number = id, type = QuestionType.SINGLE,
        question = "题干 $id", options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A"))

    private fun bank(id: String, name: String, vararg questions: Question) =
        BankImportData(id, name, "分组", questions.toList())

    private fun withStore(block: (QuizDatabase, CanonicalStateStore, RecordingDriver) -> Unit) {
        val native = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val trace = RecordingDriver(native)
        try {
            QuizDatabase.Schema.create(trace)
            val database = QuizDatabase(trace)
            block(database, CanonicalStateStore(database), trace)
        } finally { native.close() }
    }

    private class RecordingDriver(private val delegate: SqlDriver) : SqlDriver by delegate {
        val reads = mutableListOf<String>()
        val writes = mutableListOf<String>()
        var failOnWrite: ((String) -> Boolean)? = null

        fun clear() { reads.clear(); writes.clear() }

        override fun <R> executeQuery(identifier: Int?, sql: String, mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?): QueryResult<R> {
            reads += normalized(sql)
            return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
        }

        override fun execute(identifier: Int?, sql: String, parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?): QueryResult<Long> {
            val normalized = normalized(sql)
            writes += normalized
            if (failOnWrite?.invoke(normalized) == true) error("injected durable write failure")
            return delegate.execute(identifier, sql, parameters, binders)
        }

        private fun normalized(sql: String) = sql.trim().replace(Regex("\\s+"), " ").lowercase()
    }
}
