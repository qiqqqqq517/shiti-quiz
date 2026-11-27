package com.shiti.quiz.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.data.testing.withDatabase
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 学习记录 ID 的写入幂等由 insertRecord 的 hasRecord 拦截；schema 层再加唯一索引兜底（方案任务 A3）。 */
class RecordIdUniquenessTest {
    @Test
    fun duplicateRecordIdAcrossOrdinalsIsRejectedByInsertRecord() = withDatabase { ctx ->
        val learning = NormalizedStudyState(ctx.database)
        assertTrue(learning.insertRecord(StudyRecord(id = "dup", title = "第一次")))
        assertFalse(learning.insertRecord(StudyRecord(id = "dup", title = "第二次")))
        assertEquals(1, ctx.study.records().size)
        assertEquals("第一次", ctx.study.records().single().title)
    }

    @Test
    fun freshSchemaRejectsDuplicateIdViaPlainDriverInsert() = withDriver { driver ->
        QuizDatabase.Schema.create(driver)
        val firstPayload = """{"id":"dup","title":"第一次","future":{"keep":"A"}}"""
        insertLegacyRow(driver, "record:dup#0", 0, "dup", firstPayload)

        assertFails { insertLegacyRow(driver, "record:dup#1", 1, "dup", """{"id":"dup","title":"第二次"}""") }

        val rows = driver.executeQuery(null,
            "SELECT entry_key, entry_id, payload FROM learning_entry WHERE state_key = 'study_records' ORDER BY position",
            { cursor -> QueryResult.Value(buildList {
                while (cursor.next().value) add(Triple(cursor.getString(0)!!, cursor.getString(1)!!, cursor.getString(2)!!))
            }) }, 0).value
        assertEquals(listOf(Triple("record:dup#0", "dup", firstPayload)), rows)
    }

    @Test
    fun recordIdUniqueIndexIsLimitedToStudyRecords() = withDatabase { ctx ->
        val queries = ctx.database.learningStateQueries
        queries.insertLearningEntry("favorite_questions", "first", 0, "bank", "q1", "same-id", 1, "甲", "收藏", 1, 1, "{}")
        queries.insertLearningEntry("favorite_questions", "second", 1, "bank", "q2", "same-id", 2, "乙", "收藏", 1, 0, "{}")

        assertEquals(2, queries.selectLearningEntries("favorite_questions").executeAsList().size)
        assertEquals(0L, queries.countLearningRecordsById("study_records", "same-id").executeAsOne())
    }

    @Test
    fun saveArrayRepairsDuplicateRecordIdsDeterministicallyWithoutDroppingPayload() {
        val duplicate = """
            [{"id":"dup","title":"第一次","total":3,"correct":2,"timestamp":100,"future":{"keep":"a"}},
             {"id":"dup","title":"第二次","total":2,"correct":1,"timestamp":200,"future":{"keep":"b"}},
             {"id":"dup#legacy-1","title":"既有后缀一","future":{"keep":"c"}},
             {"id":"dup#legacy-2","title":"既有后缀二","future":{"keep":"d"}}]
        """.trimIndent()
        val firstIds = saveLegacyDuplicateIds(duplicate)
        val secondIds = saveLegacyDuplicateIds(duplicate)

        assertEquals(firstIds, secondIds)
        assertEquals(listOf("dup", "dup#legacy-3", "dup#legacy-1", "dup#legacy-2"), firstIds)
    }

    @Test
    fun saveArrayAllocatesAfterTheHighestExistingLegacySuffix() {
        val ids = saveLegacyDuplicateIds("""
            [{"id":"dup","title":"第一条","future":{"keep":"a"}},
             {"id":"dup","title":"第二条","future":{"keep":"b"}},
             {"id":"dup#legacy-5","title":"既有高后缀","future":{"keep":"c"}}]
        """.trimIndent())

        assertEquals(listOf("dup", "dup#legacy-6", "dup#legacy-5"), ids)
    }

    @Test
    fun backupImportPreservesDistinctRecordsWithDuplicateHistoricalIds() = withDatabase { ctx ->
        val directory = Files.createTempDirectory("shiti-duplicate-record-backup-").toFile()
        try {
            val backup = """{"banks":[],"studyRecords":[
                {"id":"dup","title":"第一份答卷","total":2,"correct":1,"timestamp":100},
                {"id":"dup","title":"第二份答卷","total":3,"correct":2,"timestamp":200}
            ]}"""
            BackupCodec(ctx.database, directory).restore(backup.toByteArray(), replace = true)

            val rows = ctx.database.learningStateQueries.selectLearningEntries(StudyStateCodec.RECORDS).executeAsList()
            assertEquals(2, rows.size)
            assertEquals(2, rows.mapNotNull { it.entry_id }.distinct().size)
            assertEquals(setOf("第一份答卷", "第二份答卷"), rows.map { org.json.JSONObject(it.payload).getString("title") }.toSet())
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun saveLegacyDuplicateIds(raw: String): List<String> {
        var result = emptyList<String>()
        withDatabase { ctx ->
            NormalizedStudyState(ctx.database).saveArray(StudyStateCodec.RECORDS, org.json.JSONArray(raw))
            val rows = ctx.database.learningStateQueries.selectLearningEntries(StudyStateCodec.RECORDS).executeAsList()
            result = rows.map { it.entry_id!! }
            assertEquals("a", org.json.JSONObject(rows[0].payload).getJSONObject("future").getString("keep"))
            assertEquals("b", org.json.JSONObject(rows[1].payload).getJSONObject("future").getString("keep"))
        }
        return result
    }

    @Test
    fun migrationFromVersionThreeRepairsDuplicateNormalizedRecordIdsAndPreservesRows() {
        val file = Files.createTempFile("shiti-v3-duplicate-records-", ".sqlite").toFile()
        var driver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")
        try {
            createVersionThreeLearningTables(driver)
            insertLegacyRow(driver, "record:dup#0", 0, "dup",
                """{"id":"dup","title":"第一条","answer":"A","future":{"keep":[1,2]}}""")
            insertLegacyRow(driver, "record:dup#1", 1, "dup",
                """{"id":"dup","title":"第二条","answer":"B","future":{"keep":[3,4]}}""")
            insertLegacyRow(driver, "record:dup#legacy-1#0", 2, "dup#legacy-1",
                """{"id":"dup#legacy-1","title":"既有后缀一"}""")
            insertLegacyRow(driver, "record:dup#legacy-2#0", 3, "dup#legacy-2",
                """{"id":"dup#legacy-2","title":"既有后缀二"}""")
            insertLegacyRow(driver, "favorite#0", 0, "favorite-id", """{"id":"favorite-id","title":"收藏一"}""", "favorite_questions")
            insertLegacyRow(driver, "favorite#1", 1, "favorite-id", """{"id":"favorite-id","title":"收藏二"}""", "favorite_questions")
            val before = snapshotLearningEntries(driver)
            val database = DatabaseFactory.create(driver)
            database.learningStateQueries.insertLearningCollection(StudyStateCodec.RECORDS, null)

            driver.execute(null, """
                CREATE TRIGGER fail_record_id_repair BEFORE UPDATE OF entry_id ON learning_entry
                WHEN OLD.entry_key = 'record:dup#1'
                BEGIN SELECT RAISE(ABORT, 'injected record ID repair failure'); END
            """.trimIndent(), 0)
            val injectedFailure = assertFails {
                database.transaction { QuizDatabase.Schema.migrate(driver, 3L, QuizDatabase.Schema.version) }
            }
            assertTrue(injectedFailure.message.orEmpty().contains("injected record ID repair failure"))
            assertEquals(before, snapshotLearningEntries(driver))
            driver.execute(null, "DROP TRIGGER fail_record_id_repair", 0)

            database.transaction { QuizDatabase.Schema.migrate(driver, 3L, QuizDatabase.Schema.version) }

            val after = snapshotLearningEntries(driver)
            val records = after.filter { it[0] == StudyStateCodec.RECORDS }
            val idsByKey = records.associate { requireNotNull(it[1]) to requireNotNull(it[2]) }
            assertEquals(mapOf(
                "record:dup#0" to "dup",
                "record:dup#1" to "dup#legacy-3",
                "record:dup#legacy-1#0" to "dup#legacy-1",
                "record:dup#legacy-2#0" to "dup#legacy-2"
            ), idsByKey)
            assertEquals(4, records.map { it[2] }.distinct().size)
            assertEquals(before.map { it.filterIndexed { index, _ -> index != 2 } },
                after.map { it.filterIndexed { index, _ -> index != 2 } })
            assertEquals(2, after.count { it[0] == "favorite_questions" && it[2] == "favorite-id" })
            val preservedUnknownField = org.json.JSONObject(records.single { it[1] == "record:dup#0" }[3]!!)
                .getJSONObject("future").getJSONArray("keep").toString()
            assertEquals("[1,2]", preservedUnknownField)
            assertFails { insertLegacyRow(driver, "record:dup#new", 4, "dup", """{"id":"dup"}""") }

            driver.close()
            driver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")
            val reopened = NormalizedStudyState(DatabaseFactory.create(driver))
            val decoded = StudyStateCodec.recordsFromJson(reopened.array(StudyStateCodec.RECORDS))
            assertEquals(setOf("dup", "dup#legacy-1", "dup#legacy-2", "dup#legacy-3"), decoded.map { it.id }.toSet())
            assertEquals(setOf("第一条", "第二条", "既有后缀一", "既有后缀二"), decoded.map { it.title }.toSet())

            database.transaction { QuizDatabase.Schema.migrate(driver, 3L, QuizDatabase.Schema.version) }
            assertEquals(after, snapshotLearningEntries(driver))
            assertFails { insertLegacyRow(driver, "record:dup#reopened", 5, "dup", """{"id":"dup"}""") }
        } finally {
            driver.close()
            file.delete()
        }
    }

    private fun createVersionThreeLearningTables(driver: SqlDriver) {
        driver.execute(null, """
            CREATE TABLE learning_entry (
              state_key TEXT NOT NULL, entry_key TEXT NOT NULL, position INTEGER NOT NULL,
              bank_id TEXT, question_id TEXT, entry_id TEXT, timestamp INTEGER NOT NULL,
              title TEXT NOT NULL, source TEXT NOT NULL, total INTEGER NOT NULL,
              correct INTEGER NOT NULL, payload TEXT NOT NULL, PRIMARY KEY (state_key, entry_key)
            )
        """.trimIndent(), 0)
        driver.execute(null, "CREATE TABLE migration_history (migration_id TEXT NOT NULL PRIMARY KEY, applied_at INTEGER NOT NULL)", 0)
        driver.execute(null, "CREATE TABLE legacy_state (state_key TEXT NOT NULL PRIMARY KEY, state_value TEXT NOT NULL)", 0)
        driver.execute(null, "CREATE TABLE learning_collection (state_key TEXT NOT NULL PRIMARY KEY, opaque_value TEXT)", 0)
        driver.execute(null, "CREATE TABLE learning_progress (state_key TEXT NOT NULL, scope_key TEXT NOT NULL, value_json TEXT NOT NULL, PRIMARY KEY (state_key, scope_key))", 0)
        driver.execute(null, "CREATE TABLE learning_draft (state_key TEXT NOT NULL PRIMARY KEY, payload TEXT NOT NULL)", 0)
        driver.execute(null, "PRAGMA user_version = 3", 0)
    }

    private fun snapshotLearningEntries(driver: SqlDriver): List<List<String?>> = driver.executeQuery(null, """
        SELECT state_key, entry_key, entry_id, payload, position, bank_id, question_id,
          timestamp, title, source, total, correct
        FROM learning_entry ORDER BY state_key, position, entry_key
    """.trimIndent(), { cursor -> QueryResult.Value(buildList {
        while (cursor.next().value) add(List(12) { cursor.getString(it) })
    }) }, 0).value


    private fun insertLegacyRow(driver: SqlDriver, key: String, position: Long, id: String, payload: String,
        state: String = StudyStateCodec.RECORDS) {
        driver.execute(null, """
            INSERT INTO learning_entry(state_key, entry_key, position, bank_id, question_id, entry_id,
              timestamp, title, source, total, correct, payload) VALUES (?, ?, ?, NULL, NULL, ?, 1, 'old', '考试', 1, 0, ?)
        """.trimIndent(), 5) {
            bindString(0, state); bindString(1, key); bindLong(2, position); bindString(3, id); bindString(4, payload)
        }
    }

    private fun <T> withDriver(block: (JdbcSqliteDriver) -> T): T {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        return try { block(driver) } finally { driver.close() }
    }
}
