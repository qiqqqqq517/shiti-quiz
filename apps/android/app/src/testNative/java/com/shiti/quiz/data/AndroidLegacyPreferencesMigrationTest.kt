package com.shiti.quiz.data

import android.content.Context
import android.os.Handler
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.state.QuizBank
import com.shiti.quiz.state.QuizRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.json.JSONArray
import org.json.JSONObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidLegacyPreferencesMigrationTest {
    @After
    fun resetRepository() = QuizRepository.resetForTesting()

    @Test
    fun migrationCopiesContentButPreservesPreferencesAndExcludesCredentialFields() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("shiti-quiz.db")
        val preferences = context.getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE)
        preferences.edit()
            .clear()
            .putString("banks", "[{\"id\":\"legacy-bank\"}]")
            .putBoolean("dark_theme_enabled", true)
            .putString("api_key", "sensitive-value")
            .commit()
        val bank = BankImportData(
            id = "legacy-bank",
            name = "旧题库",
            groupName = "迁移",
            questions = listOf(
                Question(
                    id = "legacy-question",
                    number = "1",
                    type = QuestionType.SINGLE,
                    question = "旧题干",
                    options = listOf(Option("A", "甲"), Option("B", "乙")),
                    answer = listOf("A"),
                    analysis = "旧解析"
                )
            )
        )

        assertTrue(AndroidLegacyPreferencesMigration.migrateNow(context, listOf(bank)))
        assertFalse(AndroidLegacyPreferencesMigration.migrateNow(context, emptyList()))
        assertEquals("[{\"id\":\"legacy-bank\"}]", preferences.getString("banks", null))
        assertEquals("sensitive-value", preferences.getString("api_key", null))

        val driver = AndroidDatabaseDriverFactory(context).createDriver()
        try {
            val store = QuestionBankStore(DatabaseFactory.create(driver))
            assertEquals("旧题库", store.banks().single().name)
            assertEquals("旧解析", store.bankQuestions("legacy-bank").single().analysis)
            assertEquals("true", store.legacyState("dark_theme_enabled"))
            assertNull(store.legacyState("api_key"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun malformedLegacyBankJsonDoesNotReplaceAnExistingDatabaseSnapshot() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("shiti-quiz.db")
        val preferences = context.getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE)
        preferences.edit().clear().putString("banks", "not-json").commit()

        val driver = AndroidDatabaseDriverFactory(context).createDriver()
        try {
            val store = QuestionBankStore(DatabaseFactory.create(driver))
            val existingBank = BankImportData(
                id = "existing-bank",
                name = "数据库现有题库",
                groupName = "保留",
                questions = listOf(Question(
                    id = "existing-question",
                    number = "1",
                    type = QuestionType.SINGLE,
                    question = "保留的题目",
                    options = listOf(Option("A", "答案")),
                    answer = listOf("A")
                ))
            )
            store.replaceBank(existingBank.id, existingBank.name, existingBank.groupName, existingBank.questions)
        } finally {
            driver.close()
        }

        assertFalse(AndroidLegacyPreferencesMigration.migrateNow(context, emptyList()))

        val reopenedDriver = AndroidDatabaseDriverFactory(context).createDriver()
        try {
            val store = QuestionBankStore(DatabaseFactory.create(reopenedDriver))
            assertEquals(listOf("数据库现有题库"), store.banks().map { it.name })
            assertEquals(listOf("保留的题目"), store.bankQuestions("existing-bank").map { it.question })
        } finally {
            reopenedDriver.close()
        }
    }

    @Test
    fun rapidPreferenceSavesAllocateIncreasingSnapshotGenerations() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("shiti-quiz.db")
        context.getSharedPreferences("shiti_quiz_sqlite_sync", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val preferences = context.getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE)
        val older = QuizBank(
            id = "rapid-bank",
            name = "旧名称",
            groupName = "并发测试",
            questions = listOf(Question(
                id = "rapid-question",
                number = "1",
                type = QuestionType.SINGLE,
                question = "旧题目",
                answer = listOf("A")
            ))
        )
        val newer = older.copy(
            name = "新名称",
            questions = listOf(older.questions.single().copy(question = "新题目"))
        )
        fun legacyBanksJson(bank: QuizBank) = JSONArray().put(
            JSONObject().put("id", bank.id)
        ).toString()

        preferences.edit().putString("banks", legacyBanksJson(older)).commit()
        AndroidLegacyPreferencesMigration.scheduleSnapshotSync(context, listOf(older))
        val olderGeneration = context.getSharedPreferences("shiti_quiz_sqlite_sync", Context.MODE_PRIVATE)
            .getLong("snapshot_generation", 0L)

        preferences.edit().putString("banks", legacyBanksJson(newer)).putString("theme", "new").commit()
        AndroidLegacyPreferencesMigration.scheduleSnapshotSync(context, listOf(newer))
        val newerGeneration = context.getSharedPreferences("shiti_quiz_sqlite_sync", Context.MODE_PRIVATE)
            .getLong("snapshot_generation", 0L)

        assertTrue(newerGeneration > olderGeneration)
        assertEquals(AndroidLegacyPreferencesMigration.SnapshotMirrorState.PENDING, AndroidLegacyPreferencesMigration.snapshotMirrorState)
        assertEquals(newerGeneration, AndroidLegacyPreferencesMigration.snapshotMirrorGeneration)
    }

    @Test
    fun queuedSnapshotKeepsThePreferenceValuesCapturedWithItsQuestions() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("shiti-quiz.db")
        context.getSharedPreferences("shiti_quiz_sqlite_sync", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val preferences = context.getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE)
        val older = QuizBank("same-bank", "旧题库", listOf(
            Question(id = "same-question", type = QuestionType.SINGLE, question = "旧题目", answer = listOf("A"))
        ))
        val newer = older.copy(name = "新题库", questions = listOf(older.questions.single().copy(question = "新题目")))
        val oldJson = """[{"id":"same-bank","name":"旧题库","questions":[{"id":"same-question","question":"旧题目"}]}]"""
        val newJson = """[{"id":"same-bank","name":"新题库","questions":[{"id":"same-question","question":"新题目"}]}]"""

        preferences.edit().clear().putString("banks", oldJson).putString("theme", "old").commit()
        AndroidLegacyPreferencesMigration.scheduleSnapshotSync(context, listOf(older))
        // 模拟下一次保存已更新 SharedPreferences、但还没来得及排队新镜像的时间窗口。
        preferences.edit().putString("banks", newJson).putString("theme", "new").commit()
        runPendingSnapshot()

        val driver = AndroidDatabaseDriverFactory(context).createDriver()
        try {
            val store = QuestionBankStore(DatabaseFactory.create(driver))
            assertEquals("旧题目", store.bankQuestions("same-bank").single().question)
            assertEquals(oldJson, store.legacyState("banks"))
            assertEquals("old", store.legacyState("theme"))
        } finally {
            driver.close()
        }

        AndroidLegacyPreferencesMigration.scheduleSnapshotSync(context, listOf(newer))
        runPendingSnapshot()
        val reopened = AndroidDatabaseDriverFactory(context).createDriver()
        try {
            val store = QuestionBankStore(DatabaseFactory.create(reopened))
            assertEquals("新题目", store.bankQuestions("same-bank").single().question)
            assertEquals(newJson, store.legacyState("banks"))
            assertEquals("new", store.legacyState("theme"))
        } finally {
            reopened.close()
        }
    }

    @Test
    fun queuedSnapshotDoesNotObserveLaterMutationsOfQuestionCollections() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("shiti-quiz.db")
        context.getSharedPreferences("shiti_quiz_sqlite_sync", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val preferences = context.getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE)
        preferences.edit().clear().putString("banks", """[{"id":"mutable-bank"}]""").commit()
        val answers = mutableListOf("A")
        val bank = QuizBank("mutable-bank", "集合快照", listOf(
            Question(id = "mutable-question", type = QuestionType.SINGLE, question = "原题", answer = answers)
        ))

        AndroidLegacyPreferencesMigration.scheduleSnapshotSync(context, listOf(bank))
        answers[0] = "B"
        runPendingSnapshot()

        val driver = AndroidDatabaseDriverFactory(context).createDriver()
        try {
            val store = QuestionBankStore(DatabaseFactory.create(driver))
            assertEquals(listOf("A"), store.bankQuestions("mutable-bank").single().answer)
        } finally {
            driver.close()
        }
    }

    @Test
    fun repositoryBackupImportWithRepeatedQuestionIdsAcrossBanksCanBeMirrored() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("shiti-quiz.db")
        context.getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("shiti_quiz_sqlite_sync", Context.MODE_PRIVATE).edit().clear().commit()
        QuizRepository.resetForTesting()
        val imported = QuizRepository.importBackupJson(context, """
            {"banks":[
              {"id":"first","name":"甲库","questions":[{"id":"same","type":"single","question":"甲题","options":{"A":"甲","B":"乙"},"answer":["A"]}]},
              {"id":"second","name":"乙库","questions":[{"id":"same","type":"single","question":"乙题","options":{"A":"甲","B":"乙"},"answer":["B"]}]}
            ]}
        """.trimIndent())
        assertTrue(imported.startsWith("已导入"))
        assertEquals(2, QuizRepository.banks.size)
        assertEquals(listOf("same", "same"), QuizRepository.banks.map { it.questions.single().id })

        runPendingSnapshot()
        val driver = AndroidDatabaseDriverFactory(context).createDriver()
        try {
            val store = QuestionBankStore(DatabaseFactory.create(driver))
            assertEquals(2, store.banks().size)
            assertEquals(setOf("甲题", "乙题"), store.banks().flatMap { store.bankQuestions(it.id) }.map { it.question }.toSet())
        } finally {
            driver.close()
        }
    }

    @Test
    fun androidVersionOneDatabaseUpgradesAndPreservesTheExistingPayloadAndSettings() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("shiti-quiz.db")
        context.openOrCreateDatabase("shiti-quiz.db", Context.MODE_PRIVATE, null).use { oldDatabase ->
            oldDatabase.execSQL("CREATE TABLE question_bank (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, group_name TEXT NOT NULL)")
            oldDatabase.execSQL("CREATE TABLE question (id TEXT NOT NULL PRIMARY KEY, bank_id TEXT NOT NULL REFERENCES question_bank(id) ON DELETE CASCADE, number TEXT NOT NULL, position INTEGER NOT NULL DEFAULT 0, type TEXT NOT NULL, question_text TEXT NOT NULL, answer_json TEXT NOT NULL, question_json TEXT NOT NULL DEFAULT '{}')")
            oldDatabase.execSQL("CREATE TABLE migration_history (migration_id TEXT NOT NULL PRIMARY KEY, applied_at INTEGER NOT NULL)")
            oldDatabase.execSQL("CREATE TABLE legacy_state (state_key TEXT NOT NULL PRIMARY KEY, state_value TEXT NOT NULL)")
            oldDatabase.execSQL("INSERT INTO question_bank VALUES ('old-bank', '旧题库', '历史')")
            oldDatabase.execSQL("INSERT INTO question VALUES (?, ?, ?, ?, ?, ?, ?, ?)", arrayOf(
                "reused", "old-bank", "7", 6, "SINGLE", "旧题目", "[\"A\"]", "{\"analysis\":\"保留解析\"}"
            ))
            oldDatabase.execSQL("INSERT INTO migration_history VALUES ('android_preferences_to_sqlite_v1', 123)")
            oldDatabase.execSQL("INSERT INTO legacy_state VALUES ('theme', 'dark')")
            oldDatabase.version = 1
        }

        val driver = AndroidDatabaseDriverFactory(context).createDriver()
        try {
            val store = QuestionBankStore(DatabaseFactory.create(driver))
            val question = store.bankQuestions("old-bank").single()
            assertEquals("旧题目", question.question)
            assertEquals("保留解析", question.analysis)
            assertEquals("dark", store.legacyState("theme"))
            assertTrue(store.hasMigration("android_preferences_to_sqlite_v1"))
            store.replaceBank("new-bank", "新题库", "新增", listOf(question.copy(question = "新库同 ID 题目")))
            assertEquals("旧题目", store.bankQuestions("old-bank").single().question)
            assertEquals("新库同 ID 题目", store.bankQuestions("new-bank").single().question)
        } finally {
            driver.close()
        }

        context.openOrCreateDatabase("shiti-quiz.db", Context.MODE_PRIVATE, null).use { upgraded ->
            assertEquals(QuizDatabase.Schema.version.toInt(), upgraded.version)
        }
    }

    @Test
    fun savingQuestionInkQueuesAMirrorContainingTheNewStrokes() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("shiti-quiz.db")
        context.getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("shiti_quiz_sqlite_sync", Context.MODE_PRIVATE).edit().clear().commit()
        QuizRepository.resetForTesting()
        QuizRepository.importBank(context, "笔迹题库", listOf(
            Question(id = "ink-question", type = QuestionType.SINGLE, question = "笔迹题", answer = listOf("A"))
        ))
        assertTrue(QuizRepository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        runPendingSnapshot()
        val bankId = QuizRepository.banks.single().id
        val strokes = listOf(InkStroke(points = listOf(InkPoint(0.2f, 3f))))

        assertTrue(QuizRepository.saveQuestionInkAnnotations(QuizRepository.currentPracticeQuestion()!!, strokes, fromExam = false))
        assertEquals(strokes, QuizRepository.banks.single().questions.single().inkStrokes)
        runPendingSnapshot(required = false)

        val driver = AndroidDatabaseDriverFactory(context).createDriver()
        try {
            val store = QuestionBankStore(DatabaseFactory.create(driver))
            assertEquals(strokes, store.bankQuestions(bankId).single().inkStrokes)
        } finally {
            driver.close()
        }
    }

    @Test
    fun replacingBackupContentQueuesAMirrorOfTheReplacementBank() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("shiti-quiz.db")
        context.getSharedPreferences("shiti_quiz_native", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("shiti_quiz_sqlite_sync", Context.MODE_PRIVATE).edit().clear().commit()
        QuizRepository.resetForTesting()
        QuizRepository.importBank(context, "替换前题库", listOf(
            Question(id = "old-question", type = QuestionType.SINGLE, question = "原有题目", answer = listOf("A"))
        ))
        runPendingSnapshot()
        val backup = """
            {"banks":[{"id":"replacement","name":"替换后题库","questions":[
              {"id":"new-question","type":"single","question":"恢复的新题目","options":{"A":"甲","B":"乙"},"answer":["B"]}
            ]}]}
        """.trimIndent().toByteArray()

        assertTrue(QuizRepository.replaceContentFromBackupBytes(backup).startsWith("已覆盖恢复"))
        assertEquals("替换后题库", QuizRepository.banks.single().name)
        runPendingSnapshot(required = false)

        val driver = AndroidDatabaseDriverFactory(context).createDriver()
        try {
            val store = QuestionBankStore(DatabaseFactory.create(driver))
            assertEquals(listOf("replacement"), store.banks().map { it.id })
            assertEquals("恢复的新题目", store.bankQuestions("replacement").single().question)
        } finally {
            driver.close()
        }
    }

    private fun runPendingSnapshot(required: Boolean = true) {
        val migration = AndroidLegacyPreferencesMigration
        val pendingField = migration.javaClass.getDeclaredField("pendingSnapshotSync").apply { isAccessible = true }
        val pending = pendingField.get(migration)
        if (pending == null) {
            if (required) throw AssertionError("没有排队的镜像快照")
            return
        }
        val runnable = pending.javaClass.getDeclaredField("runnable").apply { isAccessible = true }.get(pending) as Runnable
        val worker = migration.javaClass.getDeclaredField("worker").apply { isAccessible = true }.get(migration) as Handler
        worker.removeCallbacks(runnable)
        runnable.run()
    }
}
