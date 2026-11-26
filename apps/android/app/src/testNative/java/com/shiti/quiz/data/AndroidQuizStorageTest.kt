package com.shiti.quiz.data

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Handler
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.state.QuizBank
import com.shiti.quiz.state.QuizRepository
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AndroidQuizStorageTest {
    private lateinit var context: IsolatedStorageContext
    private val repository = QuizRepository
    private val question = Question(
        id = "legacy-question", number = "1", type = QuestionType.SINGLE, question = "原始题干",
        options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A"),
        analysis = "保留解析", tags = listOf("迁移标签")
    )
    private val bank get() = BankImportData("legacy-bank", "迁移题库", "迁移分组", listOf(question))

    @Before
    fun setUp() {
        repository.resetForTesting()
        context = IsolatedStorageContext(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        repository.resetForTesting()
        if (::context.isInitialized) context.dispose()
    }

    @Test
    fun firstPrimaryMigrationUsesLatestPreferencesRatherThanAnOlderMirror() {
        val storage = AndroidQuizStorage.open(context)
        val catalog = QuestionBankStore(storage.databaseForTesting)
        val stale = bank.copy(name = "落后镜像", questions = listOf(question.copy(question = "落后题干")))
        assertTrue(catalog.replaceSnapshot(listOf(stale), mapOf("banks" to legacyJson(stale),
            ANDROID_SNAPSHOT_GENERATION_STATE_KEY to "7", "dark_theme_enabled" to "false"), 7L))
        context.legacy.edit().putString("banks", legacyJson(bank))
            .putString("active_bank_id", bank.id).putBoolean("dark_theme_enabled", true)
            .putString("webdav_password", "retain-only-in-legacy-credentials").commit()

        repository.init(context)

        assertTrue(storage.isPrimary())
        assertEquals("原始题干", repository.banks.single().questions.single().question)
        assertEquals(listOf("迁移标签"), repository.banks.single().questions.single().tags)
        assertTrue(repository.darkThemeEnabled)
        assertNull(storage.values().getString("webdav_password"))
        assertEquals("retain-only-in-legacy-credentials", context.legacy.getString("webdav_password", null))
        assertEquals(legacyJson(bank), context.legacy.getString("banks", null))
    }

    @Test
    fun staleLegacyChangesCannotReplacePrimaryContentOrSettingsOnRestart() {
        seedLegacy()
        repository.init(context)
        repository.setDarkThemeEnabled(context, true)
        val current = repository.banks.single()
        assertTrue(repository.updateQuestion(context, current.id,
            current.questions.single().copy(question = "SQLite 中的新题干")))
        val stale = bank.copy(questions = listOf(question.copy(question = "被改写的旧 preferences")))
        context.legacy.edit().putString("banks", legacyJson(stale)).putBoolean("dark_theme_enabled", false).commit()

        repository.resetForTesting()
        repository.init(context)

        assertEquals("SQLite 中的新题干", repository.banks.single().questions.single().question)
        assertTrue(repository.darkThemeEnabled)
        assertTrue(AndroidQuizStorage.open(context).isPrimary())
    }

    @Test
    fun anEmptyPrimaryCatalogDoesNotResurrectTheRetainedLegacyBank() {
        seedLegacy()
        val retainedLegacy = context.legacy.getString("banks", null)
        repository.init(context)
        repository.clearAllLocalData(context)
        assertTrue(repository.banks.isEmpty())
        assertEquals(retainedLegacy, context.legacy.getString("banks", null))

        repository.resetForTesting()
        repository.init(context)

        assertTrue(repository.banks.isEmpty())
        assertTrue(repository.wrongBook.isEmpty())
        assertTrue(repository.studyRecords.isEmpty())
        assertTrue(AndroidQuizStorage.open(context).isPrimary())
    }

    @Test
    fun sharedCatalogEditsAreLoadedFromNormalizedRowsAfterRestart() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        val catalog = QuestionBankStore(storage.databaseForTesting)
        val original = catalog.bankQuestions(bank.id).single()
        assertTrue(catalog.updateQuestion(bank.id, original.copy(question = "共享仓库直接修改", analysis = "共享解析")))
        SettingsStore(storage.databaseForTesting).set("dark_theme_enabled", "true")
        assertFalse(context.legacy.getString("banks", "")!!.contains("共享仓库直接修改"))

        repository.resetForTesting()
        repository.init(context)

        val restored = repository.banks.single().questions.single()
        assertEquals("共享仓库直接修改", restored.question)
        assertEquals("共享解析", restored.analysis)
        assertEquals(original.version + 1, restored.version)
        assertTrue(repository.darkThemeEnabled)
    }

    @Test
    fun failedMigrationRollsBackCatalogStateAndPrimaryMarkerBeforeRetry() {
        val storage = AndroidQuizStorage.open(context)
        val catalog = QuestionBankStore(storage.databaseForTesting)
        val previous = bank.copy(name = "原有镜像", questions = listOf(question.copy(question = "保留的原镜像")))
        catalog.replaceBank(previous.id, previous.name, previous.groupName, previous.questions)
        seedLegacy()
        val source = context.legacy.all.toMap()
        storage.afterWriteForTesting = { error("Injected migration failure after writing") }

        assertFalse(storage.migrate(listOf(bank), mapOf("banks" to legacyJson(bank), "dark_theme_enabled" to "true")))

        assertFalse(storage.isPrimary())
        assertEquals("保留的原镜像", catalog.bankQuestions(bank.id).single().question)
        assertEquals(source, context.legacy.all)
        storage.afterWriteForTesting = null
        assertTrue(storage.migrate(listOf(bank), mapOf("banks" to legacyJson(bank), "dark_theme_enabled" to "true")))
        assertTrue(storage.isPrimary())
        assertEquals("原始题干", catalog.bankQuestions(bank.id).single().question)
    }

    @Test
    fun initializationRejectsDamagedNestedQuestionsWithoutMigratingAndCanRetryAfterRepair() {
        val storage = AndroidQuizStorage.open(context)
        val catalog = QuestionBankStore(storage.databaseForTesting)
        val previous = bank.copy(name = "迁移前数据库", questions = listOf(question.copy(question = "保留的镜像题干")))
        catalog.replaceBank(previous.id, previous.name, previous.groupName, previous.questions)
        storage.databaseForTesting.quizDatabaseQueries.insertLegacyState("dark_theme_enabled", "false")
        val beforeDatabase = CanonicalStateStore(storage.databaseForTesting).read()
        val malformed = JSONArray(legacyJson(bank)).apply {
            getJSONObject(0).getJSONArray("questions").put(JSONObject.NULL)
        }.toString()
        context.legacy.edit().putString("banks", malformed).putBoolean("dark_theme_enabled", true).commit()
        val retainedPreferences = context.legacy.all.toMap()

        val failure = runCatching { repository.init(context) }.exceptionOrNull()

        assertTrue("nested damaged entries must stop migration", failure != null)
        assertFalse(storage.isPrimary())
        assertEquals(beforeDatabase, CanonicalStateStore(storage.databaseForTesting).read())
        assertEquals(retainedPreferences, context.legacy.all)

        context.legacy.edit().putString("banks", legacyJson(bank)).commit()
        repository.init(context)

        assertTrue(storage.isPrimary())
        assertEquals("原始题干", repository.banks.single().questions.single().question)
        assertEquals(listOf("迁移标签"), repository.banks.single().questions.single().tags)
        assertTrue(repository.darkThemeEnabled)
        assertEquals(legacyJson(bank), context.legacy.getString("banks", null))
    }

    @Test
    fun aFailedLiveCommitCannotPartiallyReplaceLearningState() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        assertTrue(storage.commit(mapOf("study_records" to "[]", "wrong_book" to "[]")))
        val before = storage.values().asMap()
        storage.afterWriteForTesting = { error("Injected live transaction failure") }

        assertFalse(storage.commit(mapOf("study_records" to "[{\"id\":\"uncommitted\"}]", "wrong_book" to "[{\"uncommitted\":true}]")))

        assertEquals(before, storage.values().asMap())
        storage.afterWriteForTesting = null
        assertTrue(storage.isPrimary())
    }

    @Test
    fun failedQueuedSettingsNotifyAndRetainTheLatestPendingValuesForRetry() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        assertTrue(storage.commit(mapOf("dark_theme_enabled" to "false", "ai_model_name" to "original-model")))
        val beforeCatalog = CanonicalStateStore(storage.databaseForTesting).read().banks
        val failures = ConcurrentLinkedQueue<String>()
        val valuesInsideFailedTransactions = ConcurrentLinkedQueue<String>()
        storage.onFailure = { failures += it }
        storage.afterWriteForTesting = { values ->
            if ("ai_model_name" in values) {
                valuesInsideFailedTransactions += storage.databaseForTesting.quizDatabaseQueries
                    .selectLegacyStateValue("ai_model_name").executeAsOne()
                error("Injected queued settings failure after writing")
            }
        }
        storage.saveSettings(mapOf("dark_theme_enabled" to "true", "ai_model_name" to "older-pending-model"))
        storage.saveSettings(mapOf("dark_theme_enabled" to "true", "ai_model_name" to "latest-pending-model"))

        assertFalse(storage.flush())

        assertTrue("a failed settings transaction must notify its owner", failures.isNotEmpty())
        assertTrue(valuesInsideFailedTransactions.contains("latest-pending-model"))
        val afterFailure = CanonicalStateStore(storage.databaseForTesting).read()
        assertEquals("false", afterFailure.values["dark_theme_enabled"])
        assertEquals("original-model", afterFailure.values["ai_model_name"])
        assertEquals(beforeCatalog, afterFailure.banks)

        // No new save is queued: this flush must retry the retained latest snapshot itself.
        storage.afterWriteForTesting = null
        assertTrue(storage.flush())

        val afterRetry = CanonicalStateStore(storage.databaseForTesting).read()
        assertEquals("true", afterRetry.values["dark_theme_enabled"])
        assertEquals("latest-pending-model", afterRetry.values["ai_model_name"])
        assertEquals(beforeCatalog, afterRetry.banks)
        val persistedSettings = afterRetry.values
        assertTrue(storage.flush())
        assertEquals(persistedSettings, CanonicalStateStore(storage.databaseForTesting).read().values)
    }

    @Test
    fun savingLearningStateWithAnUnchangedCatalogPreservesNewerSharedCatalogEdits() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        val originalCatalog = storage.values().banks!!
        val catalog = QuestionBankStore(storage.databaseForTesting)
        val originalQuestion = catalog.bankQuestions(bank.id).single()
        assertTrue(catalog.updateQuestion(bank.id,
            originalQuestion.copy(question = "共享层较新的题干", analysis = "共享层较新的解析")))
        assertTrue(catalog.updateBankInfo(bank.id, "共享层较新的题库名称", "共享层较新的分组"))
        val updatedCatalog = CanonicalStateStore(storage.databaseForTesting).read().banks
        val sameOriginalCatalog = originalCatalog.map { it.copy(questions = it.questions.toList()) }

        assertTrue(storage.commit(mapOf("practice_sequential_progress" to "{\"BANK:${bank.id}\":1}"), sameOriginalCatalog))
        assertTrue(storage.commit(mapOf("practice_sequential_progress" to "{\"BANK:${bank.id}\":2}"), sameOriginalCatalog))

        val saved = CanonicalStateStore(storage.databaseForTesting).read()
        assertEquals(updatedCatalog, saved.banks)
        assertEquals(originalQuestion.version + 1, saved.banks.single().questions.single().version)
        assertEquals("{\"BANK:${bank.id}\":2}", saved.values["practice_sequential_progress"])
        assertEquals(legacyJson(bank), context.legacy.getString("banks", null))
    }

    @Test
    fun aCapturedLegacyMirrorCannotOverwritePrimaryRowsAfterTheSwitch() {
        seedLegacy()
        val legacyBank = QuizBank(bank.id, bank.name, bank.questions, bank.groupName)
        AndroidLegacyPreferencesMigration.scheduleSnapshotSync(context, listOf(legacyBank))
        val migration = AndroidLegacyPreferencesMigration
        val pending = migration.javaClass.getDeclaredField("pendingSnapshotSync").apply { isAccessible = true }.get(migration)!!
        val runnable = pending.javaClass.getDeclaredField("runnable").apply { isAccessible = true }.get(pending) as Runnable
        val worker = migration.javaClass.getDeclaredField("worker").apply { isAccessible = true }.get(migration) as Handler
        worker.removeCallbacks(runnable)
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        val catalog = QuestionBankStore(storage.databaseForTesting)
        val current = catalog.bankQuestions(bank.id).single()
        assertTrue(catalog.updateQuestion(bank.id, current.copy(question = "切换后的新版本")))

        runnable.run()
        assertFalse(catalog.replaceSnapshot(listOf(bank), mapOf("banks" to legacyJson(bank),
            ANDROID_SNAPSHOT_GENERATION_STATE_KEY to "999"), 999L))

        assertTrue(storage.isPrimary())
        assertEquals("切换后的新版本", catalog.bankQuestions(bank.id).single().question)
    }

    private fun seedLegacy() {
        context.legacy.edit().putString("banks", legacyJson(bank)).putString("active_bank_id", bank.id).commit()
    }

    private fun legacyJson(bank: BankImportData): String = JSONArray().put(JSONObject()
        .put("id", bank.id).put("name", bank.name).put("groupName", bank.groupName)
        .put("questions", JSONArray(bank.questions.map(QuestionPayloadCodec::encodeBackup)))).toString()

    private class IsolatedStorageContext(base: Context) : ContextWrapper(base) {
        private val namespace = "primary_storage_${UUID.randomUUID()}"
        // sqlite4java on Windows cannot open Robolectric's method-name-derived long paths.
        private val root = Files.createTempDirectory("shiti-").toFile()
        val legacy: SharedPreferences = base.getSharedPreferences(namespace, MODE_PRIVATE)
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
        override fun getNoBackupFilesDir(): File = File(root, "no_backup").apply { mkdirs() }
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            if (name == "shiti_quiz_native") legacy else baseContext.getSharedPreferences("${namespace}_$name", mode)

        fun dispose() {
            val resolved = root.canonicalFile
            check(resolved.parentFile == File(System.getProperty("java.io.tmpdir")).canonicalFile &&
                resolved.name.startsWith("shiti-"))
            resolved.deleteRecursively()
        }
    }
}
