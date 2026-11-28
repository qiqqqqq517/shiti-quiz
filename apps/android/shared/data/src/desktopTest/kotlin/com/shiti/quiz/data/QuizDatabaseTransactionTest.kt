package com.shiti.quiz.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuizDatabaseTransactionTest {
    @Test
    fun deletesOnlyTheSelectedBankAndItsQuestions() {
        val databaseFile = File.createTempFile("shiti-delete-bank-", ".sqlite").apply { delete() }
        val driver = DesktopDatabaseDriverFactory(databaseFile).createDriver()
        try {
            val store = QuestionBankStore(DatabaseFactory.create(driver))
            val question = Question(id = "shared-id", type = QuestionType.SHORT, question = "题干")
            store.replaceBank("delete", "删除题库", "测试", listOf(question))
            store.replaceBank("keep", "保留题库", "测试", listOf(question))

            store.deleteBank("delete")

            assertEquals(listOf("keep"), store.banks().map { it.id })
            assertTrue(store.bankQuestions("delete").isEmpty())
            assertEquals(listOf(question), store.bankQuestions("keep"))
        } finally {
            driver.close()
            databaseFile.delete()
        }
    }

    @Test
    fun desktopDriverPersistsDataAcrossConnections() {
        val databaseFile = File.createTempFile("shiti-kmp-db-", ".sqlite").apply { delete() }
        val driver = DesktopDatabaseDriverFactory(databaseFile).createDriver()
        val database = DatabaseFactory.create(driver)
        database.quizDatabaseQueries.insertBank("bank-persisted", "持久化题库", "测试")
        driver.close()

        val reopenedDriver = DesktopDatabaseDriverFactory(databaseFile).createDriver()
        try {
            val reopenedDatabase = DatabaseFactory.create(reopenedDriver)
            assertEquals("持久化题库", reopenedDatabase.quizDatabaseQueries.selectBanks().executeAsOne().name)
        } finally {
            reopenedDriver.close()
            databaseFile.delete()
        }
    }

    @Test
    fun writesAndReadsBankAndQuestionInsideTransaction() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val database = QuizDatabase(driver)

        database.transaction {
            database.quizDatabaseQueries.insertBank("bank-1", "测试题库", "未分组")
            database.quizDatabaseQueries.insertQuestion("question-1", "bank-1", "1", "SINGLE", "题干", "[\"A\"]")
        }

        val bank = database.quizDatabaseQueries.selectBanks().executeAsOne()
        val question = database.quizDatabaseQueries.selectQuestionsForBank("bank-1").executeAsOne()
        assertEquals("bank-1", bank.id)
        assertEquals("question-1", question.id)
        assertEquals("题干", question.question_text)
        driver.close()
    }

    @Test
    fun rollsBackAllWritesWhenTransactionFails() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val database = QuizDatabase(driver)

        assertFails {
            database.transaction {
                database.quizDatabaseQueries.insertBank("bank-rollback", "回滚题库", "未分组")
                error("injected transaction failure")
            }
        }

        assertEquals(0L, database.quizDatabaseQueries.countBanks().executeAsOne())
        driver.close()
    }

    @Test
    fun importsLegacySnapshotAtomicallyAndOnlyOnce() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val store = QuestionBankStore(DatabaseFactory.create(driver))
        val bank = BankImportData(
            id = "legacy-bank",
            name = "旧题库",
            groupName = "历史",
            questions = listOf(
                Question(
                    id = "legacy-question",
                    number = "12",
                    type = QuestionType.MULTIPLE,
                    question = "保留正文与元数据",
                    options = listOf(Option("A", "甲"), Option("B", "乙")),
                    answer = listOf("A", "B"),
                    analysis = "旧解析",
                    source = "旧文件",
                    tags = listOf("迁移")
                )
            )
        )
        assertTrue(store.migrateLegacySnapshotIfNeeded("legacy-v1", listOf(bank), mapOf("settings" to "{\"dark\":true}"), 42L))
        assertFalse(store.migrateLegacySnapshotIfNeeded("legacy-v1", emptyList(), emptyMap(), 99L))
        assertEquals("旧题库", store.banks().single().name)
        val restored = store.bankQuestions("legacy-bank").single()
        assertEquals("保留正文与元数据", restored.question)
        assertEquals(listOf("A", "B"), restored.answer)
        assertEquals("旧文件", restored.source)
        assertEquals("{\"dark\":true}", store.legacyState("settings"))
        driver.close()
    }

    @Test
    fun failedLegacySnapshotKeepsExistingDatabaseAndDoesNotMarkMigration() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val database = DatabaseFactory.create(driver)
        val store = QuestionBankStore(database)
        store.replaceBank("existing", "原有题库", "未分组", emptyList())

        assertFails {
            store.migrateLegacySnapshotIfNeeded(
                migrationId = "legacy-failed",
                banks = listOf(
                    BankImportData(
                        "new",
                        "新题库",
                        "未分组",
                        listOf(
                            Question(id = "duplicate-question", type = QuestionType.SINGLE, question = "第一题"),
                            Question(id = "duplicate-question", type = QuestionType.SINGLE, question = "重复题")
                        )
                    )
                ),
                state = mapOf("flag" to "must rollback"),
                appliedAtEpochMillis = 1L
            )
        }

        assertEquals(listOf("existing"), store.banks().map { it.id })
        assertEquals(null, store.legacyState("flag"))
        assertEquals(0L, database.quizDatabaseQueries.countMigration("legacy-failed").executeAsOne())
        driver.close()
    }

    @Test
    fun snapshotMirrorPreservesBanksWhenOnlyPreferencesChange() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val store = QuestionBankStore(DatabaseFactory.create(driver))
        val first = BankImportData(
            "bank-a", "A", "组一",
            listOf(Question(id = "q-a", type = QuestionType.SINGLE, question = "原题", answer = listOf("A")))
        )
        store.migrateLegacySnapshotIfNeeded("mirror-v1", listOf(first), mapOf("banks" to "hash-1", "dark" to "false"), 1L)
        store.replaceSnapshot(listOf(first), mapOf("banks" to "hash-1", "dark" to "true"), 2L)

        assertEquals("原题", store.bankQuestions("bank-a").single().question)
        assertEquals("true", store.legacyState("dark"))
        driver.close()
    }

    @Test
    fun snapshotMirrorReplacesQuestionRowsWhenBankSnapshotChanges() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val store = QuestionBankStore(DatabaseFactory.create(driver))
        val oldBank = BankImportData(
            "bank-a", "A", "组一",
            listOf(Question(id = "q-old", type = QuestionType.SINGLE, question = "旧题", answer = listOf("A")))
        )
        val newBank = oldBank.copy(questions = listOf(
            Question(id = "q-new", type = QuestionType.JUDGE, question = "新题", answer = listOf("正确"))
        ))
        store.migrateLegacySnapshotIfNeeded("mirror-v1", listOf(oldBank), mapOf("banks" to "hash-1"), 1L)
        store.replaceSnapshot(listOf(newBank), mapOf("banks" to "hash-2"), 2L)

        assertEquals(listOf("新题"), store.bankQuestions("bank-a").map { it.question })
        driver.close()
    }

    @Test
    fun olderSnapshotGenerationCannotReplaceNewerQuestionSnapshot() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val store = QuestionBankStore(DatabaseFactory.create(driver))
        val older = BankImportData(
            "bank-a", "A", "组一",
            listOf(Question(id = "q-old", type = QuestionType.SINGLE, question = "旧题", answer = listOf("A")))
        )
        val newer = older.copy(questions = listOf(
            Question(id = "q-new", type = QuestionType.JUDGE, question = "新题", answer = listOf("正确"))
        ))

        assertTrue(store.replaceSnapshot(listOf(newer), mapOf("banks" to "hash-2", "__android_snapshot_generation" to "2"), 2L))
        assertFalse(store.replaceSnapshot(listOf(older), mapOf("banks" to "hash-1", "__android_snapshot_generation" to "1"), 1L))

        assertEquals(listOf("新题"), store.bankQuestions("bank-a").map { it.question })
        assertEquals("2", store.legacyState("__android_snapshot_generation"))
        driver.close()
    }

    @Test
    fun snapshotAllowsTheSameQuestionIdInDifferentBanks() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val store = QuestionBankStore(DatabaseFactory.create(driver))
        try {
            val first = BankImportData("first", "甲库", "测试", listOf(
                Question(id = "shared-question", type = QuestionType.SINGLE, question = "甲题", answer = listOf("A"))
            ))
            val second = BankImportData("second", "乙库", "测试", listOf(
                Question(id = "shared-question", type = QuestionType.SINGLE, question = "乙题", answer = listOf("B"))
            ))

            assertTrue(store.replaceSnapshot(listOf(first, second), mapOf("banks" to "two banks"), 1L))
            assertEquals("甲题", store.bankQuestions("first").single().question)
            assertEquals("乙题", store.bankQuestions("second").single().question)
            store.replaceBank("second", "乙库", "测试", second.questions.map { it.copy(question = "乙题已更新") })
            assertEquals("甲题", store.bankQuestions("first").single().question)
            assertEquals("乙题已更新", store.bankQuestions("second").single().question)
        } finally {
            driver.close()
        }
    }

    @Test
    fun versionOneDatabaseMigratesAndRetainsQuestionsPayloadAndMetadata() {
        val databaseFile = File.createTempFile("shiti-kmp-v1-", ".sqlite")
        val oldDriver = JdbcSqliteDriver("jdbc:sqlite:${databaseFile.absolutePath}")
        try {
            oldDriver.execute(null, "CREATE TABLE question_bank (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, group_name TEXT NOT NULL)", 0)
            oldDriver.execute(null, "CREATE TABLE question (id TEXT NOT NULL PRIMARY KEY, bank_id TEXT NOT NULL REFERENCES question_bank(id) ON DELETE CASCADE, number TEXT NOT NULL, position INTEGER NOT NULL DEFAULT 0, type TEXT NOT NULL, question_text TEXT NOT NULL, answer_json TEXT NOT NULL, question_json TEXT NOT NULL DEFAULT '{}')", 0)
            oldDriver.execute(null, "CREATE TABLE migration_history (migration_id TEXT NOT NULL PRIMARY KEY, applied_at INTEGER NOT NULL)", 0)
            oldDriver.execute(null, "CREATE TABLE legacy_state (state_key TEXT NOT NULL PRIMARY KEY, state_value TEXT NOT NULL)", 0)
            // Seed the old schema with its own SQL contract; current repositories use newer tables.
            val queries = DatabaseFactory.create(oldDriver).quizDatabaseQueries
            val question = Question(id = "reused", number = "2", type = QuestionType.SINGLE, question = "旧题目",
                answer = listOf("A"), analysis = "保留解析", tags = listOf("保留标签"))
            queries.insertBank("old-bank", "旧题库", "历史")
            queries.insertQuestionFull(question.id, "old-bank", question.number, 0L, question.type.name,
                question.question, "[\"A\"]", QuestionPayloadCodec.encode(question))
            oldDriver.execute(null, "INSERT INTO legacy_state VALUES ('study_records', '[{\"id\":\"old-record\",\"title\":\"旧记录\"}]')", 0)
            oldDriver.execute(null, "INSERT INTO legacy_state VALUES ('practice_sequential_progress', '{\"BANK:old-bank\":4}')", 0)
            oldDriver.execute(null, "INSERT INTO migration_history VALUES ('android_preferences_to_sqlite_v1', 123)", 0)
            oldDriver.execute(null, "INSERT INTO legacy_state VALUES ('theme', 'dark')", 0)
            oldDriver.execute(null, "PRAGMA user_version = 1", 0)
        } finally {
            oldDriver.close()
        }

        try {
            val upgraded = DesktopDatabaseDriverFactory(databaseFile).createDriver()
            try {
                val store = QuestionBankStore(DatabaseFactory.create(upgraded))
                val oldQuestion = store.bankQuestions("old-bank").single()
                assertEquals("旧题目", oldQuestion.question)
                assertEquals("保留解析", oldQuestion.analysis)
                assertEquals(listOf("保留标签"), oldQuestion.tags)
                assertEquals("dark", store.legacyState("theme"))
                assertTrue(store.hasMigration("android_preferences_to_sqlite_v1"))
                assertEquals("old-record", StudyStore(DatabaseFactory.create(upgraded)).records().single().id)
                assertEquals(4, StudyStore(DatabaseFactory.create(upgraded)).progress("BANK:old-bank"))
                assertEquals(null, DatabaseFactory.create(upgraded).quizDatabaseQueries.selectLegacyStateValue("study_records").executeAsOneOrNull())
                store.replaceBank("new-bank", "新题库", "新增", listOf(
                    oldQuestion.copy(question = "新库中的同 ID 题目")
                ))
                assertEquals("旧题目", store.bankQuestions("old-bank").single().question)
                assertEquals("新库中的同 ID 题目", store.bankQuestions("new-bank").single().question)
            } finally {
                upgraded.close()
            }
            val reopened = DesktopDatabaseDriverFactory(databaseFile).createDriver()
            try {
                val store = QuestionBankStore(DatabaseFactory.create(reopened))
                assertEquals(2, store.banks().size)
                assertEquals("保留解析", store.bankQuestions("old-bank").single().analysis)
                assertEquals("old-record", StudyStore(DatabaseFactory.create(reopened)).records().single().id)
            } finally {
                reopened.close()
            }
        } finally {
            databaseFile.delete()
        }
    }
}
