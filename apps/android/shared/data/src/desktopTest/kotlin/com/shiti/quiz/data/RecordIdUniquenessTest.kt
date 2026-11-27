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
    fun repeatedSaveArrayKeepsRepairedIdsAndPayloadsStableInTheSameDatabase() = withDatabase { ctx ->
        val state = NormalizedStudyState(ctx.database)
        val input = org.json.JSONArray("""
            [{"id":"dup","title":"第一条","future":{"keep":"a"}},
             {"id":"dup","title":"第二条","future":{"keep":"b"}}]
        """.trimIndent())

        state.saveArray(StudyStateCodec.RECORDS, input)
        val first = ctx.database.learningStateQueries.selectLearningEntries(StudyStateCodec.RECORDS).executeAsList()
            .map { it.entry_id to it.payload }
        state.saveArray(StudyStateCodec.RECORDS, input)
        val repeated = ctx.database.learningStateQueries.selectLearningEntries(StudyStateCodec.RECORDS).executeAsList()
            .map { it.entry_id to it.payload }

        assertEquals(listOf("dup", "dup#legacy-1"), first.map { it.first })
        assertEquals(first, repeated)
        assertEquals(setOf("a", "b"), repeated.map { org.json.JSONObject(it.second).getJSONObject("future").getString("keep") }.toSet())
    }

    @Test
    fun saveArrayFallsBackToUniqueStringIdsForExtremeNumericSuffixesAndPreservesFallbackCollision() = withDatabase { ctx ->
        val preferredFallback = "legacy-record:4:huge:13:record:huge#1"
        val raw = """
            [{"id":"dup","title":"第一条","future":{"keep":"a"}},
             {"id":"dup","title":"第二条","future":{"keep":"b"}},
             {"id":"dup#legacy-9223372036854775807","title":"Long上限","future":{"keep":"c"}},
             {"id":"huge","title":"第三条","future":{"keep":"d"}},
             {"id":"huge","title":"第四条","future":{"keep":"e"}},
             {"id":"huge#legacy-922337203685477580812345678901234567890","title":"超长后缀","future":{"keep":"f"}},
             {"id":"$preferredFallback","title":"首选 fallback 的原始记录","future":{"keep":"g"}}]
        """.trimIndent()
        val state = NormalizedStudyState(ctx.database)
        state.saveArray(StudyStateCodec.RECORDS, org.json.JSONArray(raw))

        val rows = ctx.database.learningStateQueries.selectLearningEntries(StudyStateCodec.RECORDS).executeAsList()
        val ids = rows.map { it.entry_id!! }
        val preservedFallback = rows.single {
            org.json.JSONObject(it.payload).getJSONObject("future").getString("keep") == "g"
        }
        val repairedHugeDuplicate = rows.single {
            org.json.JSONObject(it.payload).getJSONObject("future").getString("keep") == "e"
        }
        assertTrue(ids[1].startsWith("legacy-record:"))
        assertTrue(ids[4].startsWith("legacy-record:"))
        assertEquals(preferredFallback, preservedFallback.entry_id)
        assertEquals("$preferredFallback#collision-1", repairedHugeDuplicate.entry_id)
        assertEquals(ids.size, ids.distinct().size)
        assertEquals(setOf("a", "b", "c", "d", "e", "f", "g"), rows.map {
            org.json.JSONObject(it.payload).getJSONObject("future").getString("keep")
        }.toSet())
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
    fun migrationFromVersionThreeRepairsNulContainingRecordIdsWithoutCollision() = verifyNulRecordMigration(false)

    @Test
    fun nulFallbackCollisionKeepsIdsStableAcrossMigrationSaveArrayAndSameDatabaseReplay() = verifyNulRecordMigration(true)

    private fun verifyNulRecordMigration(withFallbackCollision: Boolean) {
        val baseId = "a\u0000b"
        val legacyCollisionId = "$baseId#legacy-1"
        val preferredFallback = "legacy-record:hex:3:610062:12:7265636F72643A6100622331"
        val file = Files.createTempFile("shiti-v3-nul-record-ids-", ".sqlite").toFile()
        val url = "jdbc:sqlite:${file.absolutePath}"
        try {
            val oldDriver = JdbcSqliteDriver(url)
            val before: List<List<String?>>
            try {
                createVersionThreeLearningTables(oldDriver)
                insertLegacyRow(oldDriver, "record:$baseId#0", 0, baseId,
                    """{"id":"nul-first","title":"NUL first","future":{"keep":"a"}}""")
                insertLegacyRow(oldDriver, "record:$baseId#1", 1, baseId,
                    """{"id":"nul-duplicate","title":"NUL duplicate","future":{"keep":"b"}}""")
                insertLegacyRow(oldDriver, "record:$baseId#legacy-1#0", 2, legacyCollisionId,
                    """{"id":"nul-suffix","title":"NUL suffix","future":{"keep":"c"}}""")
                if (withFallbackCollision) insertLegacyRow(oldDriver, "record:$preferredFallback#0", 3, preferredFallback,
                    """{"id":"$preferredFallback","title":"Reserved fallback","future":{"keep":"d"}}""")
                before = snapshotLearningEntries(oldDriver)
            } finally {
                oldDriver.close()
            }

            val migrated = DesktopDatabaseDriverFactory(file).createDriver()
            try {
                assertEquals(QuizDatabase.Schema.version, userVersion(migrated))
                assertEquals(0L, repairTableCount(migrated))
                val records = snapshotLearningEntries(migrated).filter { it[0] == StudyStateCodec.RECORDS }
                assertEquals(if (withFallbackCollision) 4 else 3, records.size)
                val rowsByTitle = records.associateBy { org.json.JSONObject(it[3]!!).getString("title") }
                assertEquals(baseId, rowsByTitle.getValue("NUL first")[2])
                assertEquals(legacyCollisionId, rowsByTitle.getValue("NUL suffix")[2])
                if (withFallbackCollision) assertEquals(preferredFallback, rowsByTitle.getValue("Reserved fallback")[2])
                val repairedId = requireNotNull(rowsByTitle.getValue("NUL duplicate")[2])
                assertTrue(repairedId != baseId && repairedId != legacyCollisionId)
                assertEquals(if (withFallbackCollision) "$preferredFallback#collision-1" else preferredFallback, repairedId)
                assertEquals(records.size, records.map { it[2] }.distinct().size)
                assertEquals(before.map { row -> row.filterIndexed { index, _ -> index != 2 } },
                    records.map { row -> row.filterIndexed { index, _ -> index != 2 } })
                assertEquals(if (withFallbackCollision) setOf("a", "b", "c", "d") else setOf("a", "b", "c"), records.map {
                    org.json.JSONObject(it[3]!!).getJSONObject("future").getString("keep")
                }.toSet())
                val input = org.json.JSONArray(before.map { org.json.JSONObject(it[3]!!).put("id", it[2]) })
                withDatabase { ctx ->
                    NormalizedStudyState(ctx.database).saveArray(StudyStateCodec.RECORDS, input)
                    val savedIds = ctx.database.learningStateQueries.selectLearningEntries(StudyStateCodec.RECORDS)
                        .executeAsList().map { it.entry_id }
                    assertEquals(records.map { it[2] }, savedIds)
                }
                val state = NormalizedStudyState(DatabaseFactory.create(migrated))
                repeat(2) {
                    state.saveArray(StudyStateCodec.RECORDS, input)
                    val replayed = snapshotLearningEntries(migrated)
                    assertEquals(records.map { row -> row[2] }, replayed.map { row -> row[2] })
                    assertEquals(before.map { row -> org.json.JSONObject(row[3]!!).apply { remove("id") }.toString() },
                        replayed.map { row -> org.json.JSONObject(row[3]!!).apply { remove("id") }.toString() })
                }
            } finally {
                migrated.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun migrationFromVersionThreeRepairsDuplicateNormalizedRecordIdsAndPreservesRows() {
        val edgeFallbackPreferred = "legacy-record:4:edge:13:record:edge#1"
        val file = Files.createTempFile("shiti-v3-duplicate-records-", ".sqlite").toFile()
        val url = "jdbc:sqlite:${file.absolutePath}"
        try {
            val oldDriver = JdbcSqliteDriver(url)
            val before: List<List<String?>>
            try {
                createVersionThreeLearningTables(oldDriver)
                insertLegacyRow(oldDriver, "record:dup#0", 0, "dup",
                    """{"id":"dup","title":"第一条","answer":"A","future":{"keep":[1,2]}}""")
                insertLegacyRow(oldDriver, "record:dup#1", 1, "dup",
                    """{"id":"dup","title":"第二条","answer":"B","future":{"keep":[3,4]}}""")
                insertLegacyRow(oldDriver, "record:dup#legacy-1#0", 2, "dup#legacy-1",
                    """{"id":"dup#legacy-1","title":"既有后缀一"}""")
                insertLegacyRow(oldDriver, "record:dup#legacy-2#0", 3, "dup#legacy-2",
                    """{"id":"dup#legacy-2","title":"既有后缀二"}""")
                insertLegacyRow(oldDriver, "record:edge#0", 4, "edge", """{"id":"edge","title":"edge一"}""")
                insertLegacyRow(oldDriver, "record:edge#1", 5, "edge", """{"id":"edge","title":"edge二"}""")
                insertLegacyRow(oldDriver, "record:fallback-collision#0", 6, edgeFallbackPreferred,
                    """{"id":"$edgeFallbackPreferred","title":"首选 fallback 的原始记录","future":{"keep":"preserve"}}""")
                insertLegacyRow(oldDriver, "record:edge#legacy-9223372036854775807#0", 7,
                    "edge#legacy-9223372036854775807", """{"id":"edge#legacy-9223372036854775807","title":"Long上限"}""")
                insertLegacyRow(oldDriver, "record:huge#0", 8, "huge", """{"id":"huge","title":"huge一"}""")
                insertLegacyRow(oldDriver, "record:huge#1", 9, "huge", """{"id":"huge","title":"huge二"}""")
                insertLegacyRow(oldDriver, "record:huge#legacy-overflow#0", 10,
                    "huge#legacy-922337203685477580812345678901234567890",
                    """{"id":"huge#legacy-922337203685477580812345678901234567890","title":"超长后缀"}""")
                insertLegacyRow(oldDriver, "favorite#0", 0, "favorite-id", """{"id":"favorite-id","title":"收藏一"}""", "favorite_questions")
                insertLegacyRow(oldDriver, "favorite#1", 1, "favorite-id", """{"id":"favorite-id","title":"收藏二"}""", "favorite_questions")
                DatabaseFactory.create(oldDriver).learningStateQueries.insertLearningCollection(StudyStateCodec.RECORDS, null)
                before = snapshotLearningEntries(oldDriver)
                assertEquals(3L, userVersion(oldDriver))
                oldDriver.execute(null, """
                    CREATE TRIGGER fail_record_id_repair BEFORE UPDATE OF entry_id ON learning_entry
                    WHEN OLD.entry_key = 'record:dup#1'
                    BEGIN SELECT RAISE(ABORT, 'injected record ID repair failure'); END
                """.trimIndent(), 0)
            } finally {
                oldDriver.close()
            }

            val injectedFailure = assertFails { DesktopDatabaseDriverFactory(file).createDriver() }
            assertTrue(injectedFailure.message.orEmpty().contains("injected record ID repair failure"))

            val afterFailureDriver = JdbcSqliteDriver(url)
            try {
                assertEquals(before, snapshotLearningEntries(afterFailureDriver))
                assertEquals(3L, userVersion(afterFailureDriver))
                assertEquals(0L, repairTableCount(afterFailureDriver))
                afterFailureDriver.execute(null, "DROP TRIGGER fail_record_id_repair", 0)
            } finally {
                afterFailureDriver.close()
            }

            val upgraded = DesktopDatabaseDriverFactory(file).createDriver()
            val after: List<List<String?>>
            try {
                assertEquals(QuizDatabase.Schema.version, userVersion(upgraded))
                after = snapshotLearningEntries(upgraded)
                val records = after.filter { it[0] == StudyStateCodec.RECORDS }
                val idsByKey = records.associate { requireNotNull(it[1]) to requireNotNull(it[2]) }
                val edgeFallback = requireNotNull(idsByKey["record:edge#1"])
                assertTrue(edgeFallback.startsWith("$edgeFallbackPreferred#collision-"))
                assertEquals(edgeFallbackPreferred, idsByKey["record:fallback-collision#0"])
                assertEquals(mapOf(
                    "record:dup#0" to "dup",
                    "record:dup#1" to "dup#legacy-3",
                    "record:dup#legacy-1#0" to "dup#legacy-1",
                    "record:dup#legacy-2#0" to "dup#legacy-2",
                    "record:edge#0" to "edge",
                    "record:edge#1" to edgeFallback,
                    "record:fallback-collision#0" to edgeFallbackPreferred,
                    "record:edge#legacy-9223372036854775807#0" to "edge#legacy-9223372036854775807",
                    "record:huge#0" to "huge",
                    "record:huge#1" to "legacy-record:4:huge:13:record:huge#1",
                    "record:huge#legacy-overflow#0" to "huge#legacy-922337203685477580812345678901234567890"
                ), idsByKey)
                assertEquals(records.size, records.map { it[2] }.distinct().size)
                assertEquals(before.map { it.filterIndexed { index, _ -> index != 2 } },
                    after.map { it.filterIndexed { index, _ -> index != 2 } })
                assertEquals(2, after.count { it[0] == "favorite_questions" && it[2] == "favorite-id" })
                val preservedUnknownField = org.json.JSONObject(records.single { it[1] == "record:dup#0" }[3]!!)
                    .getJSONObject("future").getJSONArray("keep").toString()
                assertEquals("[1,2]", preservedUnknownField)
                val normalized = NormalizedStudyState(DatabaseFactory.create(upgraded))
                val decoded = StudyStateCodec.recordsFromJson(normalized.array(StudyStateCodec.RECORDS))
                assertEquals(idsByKey.values.toSet(), decoded.map { it.id }.toSet())
                assertEquals(records.map { org.json.JSONObject(it[3]!!).getString("title") }.toSet(), decoded.map { it.title }.toSet())
                assertFails { insertLegacyRow(upgraded, "record:dup#new", 4, "dup", """{"id":"dup"}""") }
            } finally {
                upgraded.close()
            }

            val reopened = DesktopDatabaseDriverFactory(file).createDriver()
            try {
                assertEquals(QuizDatabase.Schema.version, userVersion(reopened))
                assertEquals(after, snapshotLearningEntries(reopened))
                val records = StudyStore(DatabaseFactory.create(reopened)).records()
                assertEquals(after.filter { it[0] == StudyStateCodec.RECORDS }.mapNotNull { it[2] }.toSet(), records.map { it.id }.toSet())
            } finally {
                reopened.close()
            }
        } finally {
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


    private fun userVersion(driver: SqlDriver): Long = driver.executeQuery(null, "PRAGMA user_version", { cursor ->
        QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L)
    }, 0).value

    private fun repairTableCount(driver: SqlDriver): Long = driver.executeQuery(null, """
        SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name IN (
          'learning_record_id_repair', 'learning_record_id_occupied', 'learning_record_id_collision_candidate'
        )
    """.trimIndent(), { cursor ->
        QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L)
    }, 0).value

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
