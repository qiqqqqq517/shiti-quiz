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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentLinkedQueue
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

    @Test
    fun deferredContentIsPreparedOnTheWriterAndRetainsTheLatestFailedSnapshotForRetry() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        assertTrue(storage.commit(mapOf("study_records" to "[]")))
        val prepareThreads = ConcurrentLinkedQueue<String>()
        val committed = ConcurrentLinkedQueue<String>()
        val failures = ConcurrentLinkedQueue<String>()
        val caller = Thread.currentThread().name
        storage.onFailure = { failures += it }
        storage.afterWriteForTesting = { values ->
            if ("study_records" in values) error("Injected deferred content failure")
        }
        for (id in listOf("older", "latest")) {
            storage.saveContent {
                prepareThreads += Thread.currentThread().name
                AndroidQuizStorage.PreparedContentWrite(mapOf("study_records" to "[{\"id\":\"$id\"}]")) {
                    committed += id
                }
            }
        }

        assertFalse(storage.flush())

        assertTrue(prepareThreads.isNotEmpty())
        assertTrue(prepareThreads.all { it != caller && it == "shiti-data-writer" })
        assertTrue(committed.isEmpty())
        assertTrue(failures.isNotEmpty())
        assertEquals("[]", CanonicalStateStore(storage.databaseForTesting).readValues()["study_records"])
        storage.afterWriteForTesting = null
        assertTrue(storage.flush())
        assertEquals(listOf("latest"), committed.toList())
        assertEquals("[{\"id\":\"latest\"}]", storage.values().getString("study_records"))
    }

    @Test
    fun ordinaryFavoritesEncodeOnlyTheirChangedPartitionAndFlushBeforeBackupAndRestart() {
        seedLegacy()
        repository.init(context)
        assertTrue(repository.renameBank(context, bank.id, "建立已保存快照"))
        assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        repository.setActiveBank(context, bank.id) // Establish a post-launch successful facade snapshot.
        val storage = AndroidQuizStorage.open(context)
        assertTrue(storage.flush())
        val writes = ConcurrentLinkedQueue<Set<String>>()
        storage.beforeCommitForTesting = { writes += it.keys.toSet() }

        assertTrue(repository.toggleCurrentPracticeFavorite(context))
        val backup = JSONObject(repository.exportFullBackupJson())

        assertEquals(1, backup.getJSONArray("favoriteQuestions").length())
        assertTrue(writes.isNotEmpty())
        assertTrue(writes.all { it == setOf("favorite_questions") })
        storage.beforeCommitForTesting = null
        repository.resetForTesting()
        repository.init(context)
        assertEquals(question.id, repository.favoriteQuestions.single().question.id)
    }

    @Test
    fun aDirectTransactionInvalidatesTheFacadeSnapshotBeforeTheNextContentSave() {
        seedLegacy()
        repository.init(context)
        assertTrue(repository.renameBank(context, bank.id, "建立已保存快照"))
        val storage = AndroidQuizStorage.open(context)
        assertTrue(storage.commit(mapOf("favorite_questions" to "[{\"bankId\":\"other\",\"question\":{\"id\":\"unloaded\"}}]")))

        // Memory is authoritative for this explicit catalog transaction. A stale cache must
        // not skip its empty favorites partition merely because it matched an earlier save.
        assertTrue(repository.renameBank(context, bank.id, "再次保存"))

        assertEquals("[]", storage.values().getString("favorite_questions"))
    }

    @Test
    fun lifecycleBarrierCommitsQueuedFavoriteAndSettingsBeforeReturning() {
        seedLegacy()
        repository.init(context)
        assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        assertTrue(repository.toggleCurrentPracticeFavorite(context))
        repository.setDarkThemeEnabled(context, true)

        assertTrue(repository.flushPersistence())

        // Read SQLite directly, without values()/export/reset triggering another flush for us.
        val database = AndroidQuizStorage.open(context).databaseForTesting
        assertEquals(1, database.learningStateQueries.selectLearningEntries("favorite_questions").executeAsList().size)
        assertEquals("true", database.quizDatabaseQueries.selectLegacyStateValue("dark_theme_enabled").executeAsOne())
    }

    @Test
    fun retryingAnOlderLearningSnapshotCannotOverwriteNewerQueuedSettings() {
        seedLegacy()
        repository.init(context)
        assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        repository.setActiveBank(context, bank.id)
        val storage = AndroidQuizStorage.open(context)
        storage.afterWriteForTesting = { values ->
            if ("favorite_questions" in values) error("Injected learning snapshot failure")
        }
        assertTrue(repository.toggleCurrentPracticeFavorite(context))
        repository.setDarkThemeEnabled(context, true)

        assertFalse(storage.flush())
        assertEquals("true", CanonicalStateStore(storage.databaseForTesting).readValues()["dark_theme_enabled"])
        storage.afterWriteForTesting = null
        assertTrue(storage.flush())

        assertEquals("true", storage.values().getString("dark_theme_enabled"))
        assertEquals(1, JSONArray(storage.values().getString("favorite_questions")).length())
        repository.resetForTesting()
        repository.init(context)
        assertTrue(repository.darkThemeEnabled)
        assertEquals(question.id, repository.favoriteQuestions.single().question.id)
    }

    @Test
    fun successfulDirectTransactionAdvancesTheRevisionForSubsequentContentWrites() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        val revisions = mutableListOf<Long>()
        assertTrue(storage.commitContent { revision ->
            revisions += revision
            AndroidQuizStorage.PreparedContentWrite(mapOf("dark_theme_enabled" to "false"))
        })

        val outcome = storage.transact(mapOf("study_records" to "[]")) { database ->
            database.quizDatabaseQueries.insertLegacyState("ai_model_name", "settled")
        }
        assertNotNull(outcome)
        outcome!!.getOrThrow()
        assertTrue(storage.commitContent { revision ->
            revisions += revision
            AndroidQuizStorage.PreparedContentWrite(mapOf("dark_theme_enabled" to "true"))
        })

        assertEquals(2, revisions.size)
        assertEquals(revisions[0] + 2L, revisions[1])
    }

    @Test
    fun transactionDrainFailureStopsTheBodyAndRetainsQueuedContentForRetry() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        val failures = ConcurrentLinkedQueue<String>()
        storage.onFailure = { failures += it }
        storage.afterWriteForTesting = { values ->
            if ("wrong_book" in values) error("Injected pending-content drain failure")
        }
        storage.saveContent { AndroidQuizStorage.PreparedContentWrite(mapOf("wrong_book" to "[]")) }
        var bodyStarted = false

        assertNull(storage.transact(mapOf("study_records" to "[]")) { bodyStarted = true })

        assertFalse("transaction body must not run unless pending writes drain", bodyStarted)
        assertTrue(failures.isNotEmpty())
        storage.afterWriteForTesting = null
        assertTrue("failed queued snapshot must remain retryable", storage.flush())
    }

    @Test
    fun transactionHookAndBodyFailuresRollBackAndDoNotReportSuccess() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        assertTrue(storage.commit(mapOf("dark_theme_enabled" to "false")))
        var revisionBeforeFailures = -1L
        assertTrue(storage.commitContent { revision ->
            revisionBeforeFailures = revision
            AndroidQuizStorage.PreparedContentWrite(mapOf("dark_theme_enabled" to "false"))
        })
        val writes = mapOf("settlement-probe" to "true")
        var bodyStarted = false
        storage.beforeCommitForTesting = { if (it == writes) error("Injected before-transaction failure") }

        val beforeFailure = storage.transact(writes) { database ->
            bodyStarted = true
            database.quizDatabaseQueries.insertLegacyState("dark_theme_enabled", "true")
        }

        assertTrue(beforeFailure?.isFailure == true)
        assertFalse(bodyStarted)
        assertEquals("false", storage.values().getString("dark_theme_enabled"))

        storage.beforeCommitForTesting = null
        storage.afterWriteForTesting = { if (it == writes) error("Injected after-write failure") }
        val afterFailure = storage.transact(writes) { database ->
            database.quizDatabaseQueries.insertLegacyState("dark_theme_enabled", "true")
        }
        assertTrue(afterFailure?.isFailure == true)
        assertEquals("false", storage.values().getString("dark_theme_enabled"))

        storage.afterWriteForTesting = null
        val bodyFailure = storage.transact(writes) { database ->
            database.quizDatabaseQueries.insertLegacyState("dark_theme_enabled", "true")
            error("Injected transaction body failure")
        }
        assertTrue(bodyFailure?.isFailure == true)
        assertEquals("false", storage.values().getString("dark_theme_enabled"))

        var revisionAfterFailures = -1L
        assertTrue(storage.commitContent { revision ->
            revisionAfterFailures = revision
            AndroidQuizStorage.PreparedContentWrite(mapOf("dark_theme_enabled" to "false"))
        })
        assertEquals(revisionBeforeFailures + 1L, revisionAfterFailures)
    }

    @Test
    fun transactionIsRejectedAfterStorageShutdownBeforeCallingItsBody() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        AndroidQuizStorage.resetForTesting()
        var bodyStarted = false

        assertNull(storage.transact(mapOf("study_records" to "[]")) { bodyStarted = true })

        assertFalse(bodyStarted)
    }

    @Test
    fun productionRecordReadDrainsPendingWritesAndSurfacesFailuresForRetry() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        val expected = com.shiti.quiz.core.study.StudyRecord(id = "detail-read", title = "查询契约记录")
        StudyStore(storage.databaseForTesting).saveRecord(expected)
        val failures = ConcurrentLinkedQueue<String>()
        storage.onFailure = { failures += it }
        storage.afterWriteForTesting = { values ->
            if ("wrong_book" in values) error("Injected read barrier failure")
        }
        storage.saveContent { AndroidQuizStorage.PreparedContentWrite(mapOf("wrong_book" to "[]")) }

        val failedRead = runCatching { storage.getStudyRecord(expected.id) }

        assertTrue("pending write failure must not be disguised as a missing record", failedRead.isFailure)
        assertTrue(failures.isNotEmpty())
        storage.afterWriteForTesting = null
        assertTrue(storage.flush())
        assertEquals(expected, storage.getStudyRecord(expected.id))
        assertNull(storage.getStudyRecord("missing-record"))
    }

    @Test
    fun directTransactionDrainsPendingSettingsBeforeItsBody() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        storage.saveSettings(mapOf("dark_theme_enabled" to "true"))
        var observed: String? = null

        storage.transact { database ->
            observed = SettingsStore(database).value("dark_theme_enabled", "false")
        }!!.getOrThrow()

        assertEquals("true", observed)
    }

    @Test
    fun ordinaryContentWritesDoNotInvalidateAnAlreadyCapturedNewerSnapshot() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        val epoch = storage.contentWriteEpoch()
        storage.saveContent(epoch) { AndroidQuizStorage.PreparedContentWrite(mapOf("wrong_book" to "[]")) }
        assertTrue(storage.flush())
        storage.saveContent(epoch) { AndroidQuizStorage.PreparedContentWrite(mapOf("favorite_questions" to "[]")) }

        assertTrue(storage.flush())
        assertEquals(epoch, storage.contentWriteEpoch())
        assertEquals("[]", storage.values().getString("favorite_questions"))
    }

    @Test
    fun lateStaleContentCannotReplaceNewerPendingSnapshotBehindBlockedWriter() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        val key = "practice_sequential_progress"
        fun value(probe: String) = """{"probe":"$probe"}"""
        val epoch0 = storage.contentWriteEpoch()
        val direct = storage.transact(mapOf(key to value("epoch1"))) { database ->
            database.learningStateQueries.insertLearningCollection(key, value("epoch1"))
        }
        assertNotNull(direct)
        direct!!.getOrThrow()
        val epoch1 = storage.contentWriteEpoch()
        assertEquals(epoch0 + 1L, epoch1)

        val writerEntered = CountDownLatch(1)
        val releaseWriter = CountDownLatch(1)
        val writerFailures = ConcurrentLinkedQueue<Throwable>()
        val writeFailures = ConcurrentLinkedQueue<String>()
        storage.onFailure = { writeFailures += it }
        storage.beforeCommitForTesting = { values ->
            if (values.isEmpty()) {
                writerEntered.countDown()
                check(releaseWriter.await(5, TimeUnit.SECONDS)) { "test did not release the blocked transaction" }
            }
        }
        val blocker = Thread {
            try {
                val result = storage.transact(emptyMap()) { }
                    ?: error("empty barrier transaction could not be queued")
                result.getOrThrow()
            } catch (error: Throwable) {
                writerFailures += error
            }
        }.apply { start() }

        try {
            assertTrue("barrier transaction must block the serialized writer", writerEntered.await(5, TimeUnit.SECONDS))
            assertEquals("empty transaction must not advance the content epoch", epoch1, storage.contentWriteEpoch())
            storage.saveContent(epoch1) { AndroidQuizStorage.PreparedContentWrite(mapOf(key to value("B"))) }
            storage.saveContent(epoch0) { AndroidQuizStorage.PreparedContentWrite(mapOf(key to value("A"))) }
        } finally {
            releaseWriter.countDown()
            blocker.join(5_000)
            storage.beforeCommitForTesting = null
        }

        assertFalse("blocked transaction producer must terminate", blocker.isAlive)
        assertTrue(writerFailures.toList().toString(), writerFailures.isEmpty())
        assertEquals("queued snapshots must not change the content epoch", epoch1, storage.contentWriteEpoch())
        assertTrue("newer pending content must drain successfully", storage.flush())
        assertEquals("B", JSONObject(storage.values().getString(key)).getString("probe"))
        assertTrue("ignored stale enqueue must not report a failed write: ${writeFailures.toList()}", writeFailures.isEmpty())
    }

    @Test
    fun staleContentWithoutANewerPendingSnapshotStillReportsFailure() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        val key = "practice_sequential_progress"
        fun value(probe: String) = """{"probe":"$probe"}"""
        val epoch0 = storage.contentWriteEpoch()
        val direct = storage.transact(mapOf(key to value("epoch1"))) { database ->
            database.learningStateQueries.insertLearningCollection(key, value("epoch1"))
        }
        assertNotNull(direct)
        direct!!.getOrThrow()
        assertEquals(epoch0 + 1L, storage.contentWriteEpoch())

        val failures = ConcurrentLinkedQueue<String>()
        storage.onFailure = { failures += it }
        storage.saveContent(epoch0) { AndroidQuizStorage.PreparedContentWrite(mapOf(key to value("A"))) }

        assertFalse("a lone stale snapshot must still fail its durability barrier", storage.flush())
        assertTrue("stale snapshot failure must be reported", failures.any { it.contains("迟到的快照未保存") })
        assertEquals("epoch1", JSONObject(storage.values().getString(key)).getString("probe"))
    }

    @Test
    fun transactionDoesNotExecuteWhenDrainingALoneStaleContentSnapshotFails() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        val key = "practice_sequential_progress"
        fun value(probe: String) = """{"probe":"$probe"}"""
        val epoch0 = storage.contentWriteEpoch()
        val direct = storage.transact(mapOf(key to value("epoch1"))) { database ->
            database.learningStateQueries.insertLearningCollection(key, value("epoch1"))
        }
        assertNotNull(direct)
        direct!!.getOrThrow()
        val epoch1 = storage.contentWriteEpoch()
        assertEquals(epoch0 + 1L, epoch1)

        val failures = ConcurrentLinkedQueue<String>()
        storage.onFailure = { failures += it }
        storage.saveContent(epoch0) { AndroidQuizStorage.PreparedContentWrite(mapOf(key to value("A"))) }
        var blockedBodyReached = false

        val blocked = storage.transact(mapOf(key to value("blocked"))) { database ->
            blockedBodyReached = true
            database.learningStateQueries.insertLearningCollection(key, value("blocked"))
        }

        assertNull("a failed pending-write barrier must reject the transaction", blocked)
        assertFalse("the transaction body must not run after a failed flush", blockedBodyReached)
        assertTrue("the stale snapshot failure must remain visible", failures.any { it.contains("迟到的快照未保存") })
        assertEquals(epoch1, storage.contentWriteEpoch())
        assertEquals("epoch1", JSONObject(storage.values().getString(key)).getString("probe"))
        val reportedFailures = failures.toList()
        var retryBodyReached = false

        val retried = storage.transact(mapOf(key to value("retry"))) { database ->
            retryBodyReached = true
            database.learningStateQueries.insertLearningCollection(key, value("retry"))
        }

        assertNotNull("an explicit retry may succeed after the stale snapshot was rejected", retried)
        retried!!.getOrThrow()
        assertTrue(retryBodyReached)
        assertEquals(epoch1 + 1L, storage.contentWriteEpoch())
        assertEquals("retry", JSONObject(storage.values().getString(key)).getString("probe"))
        assertEquals("retry must preserve the original failure notification", reportedFailures, failures.toList())
    }

    @Test
    fun queuedContentCommitFailureRollsBackAllPartitionsAndRetriesDurably() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        val draftKey = "exam_session_draft"
        val draft = """{"session":"queued-commit-failure"}"""
        assertTrue(storage.commit(mapOf("study_records" to "[]", "wrong_book" to "[]", draftKey to draft)))
        val driver = AndroidQuizStorage::class.java.getDeclaredField("driver").run {
            isAccessible = true
            get(storage) as app.cash.sqldelight.db.SqlDriver
        }
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        driver.execute(null, "CREATE TABLE queued_commit_parent (id INTEGER PRIMARY KEY)", 0)
        driver.execute(null, """CREATE TABLE queued_commit_child (
            parent_id INTEGER REFERENCES queued_commit_parent(id) DEFERRABLE INITIALLY DEFERRED
        )""", 0)
        val recordId = "queued-commit-failure-record"
        val result = JSONObject().put("question", QuestionPayloadCodec.encodeBackup(question))
            .put("userAnswer", JSONArray(listOf("B"))).put("correct", false).put("answerText", "A")
            .put("sourceBankId", bank.id).put("sourceBankName", bank.name)
        val record = JSONObject().put("id", recordId).put("bankId", bank.id).put("bankName", bank.name)
            .put("source", "考试").put("total", 1).put("correct", 0).put("timestamp", 42L)
            .put("questionResults", JSONArray().put(result))
        val wrong = JSONObject().put("bankId", bank.id).put("bankName", bank.name)
            .put("question", QuestionPayloadCodec.encodeBackup(question)).put("lastAnswer", JSONArray(listOf("B")))
            .put("source", "考试").put("timestamp", 42L).put("wrongCount", 1)
        val revisionField = AndroidQuizStorage::class.java.getDeclaredField("contentRevision").apply { isAccessible = true }
        val revisionBefore = revisionField.getLong(storage)
        val epochBefore = storage.contentWriteEpoch()
        val preparedRevisions = ConcurrentLinkedQueue<Long>()
        val committedRevisions = ConcurrentLinkedQueue<Long>()
        val failures = ConcurrentLinkedQueue<String>()
        var failOnCommit = true
        var deferredInsertReturned = false
        storage.onFailure = { failures += it }
        storage.afterWriteForTesting = { values ->
            if (failOnCommit && "study_records" in values) {
                driver.execute(null, "INSERT INTO queued_commit_child VALUES (404)", 0)
                deferredInsertReturned = true
            }
        }
        storage.saveContent { revision ->
            preparedRevisions += revision
            AndroidQuizStorage.PreparedContentWrite(mapOf(
                "study_records" to JSONArray().put(record).toString(),
                "wrong_book" to JSONArray().put(wrong).toString(),
                draftKey to null
            ), onCommitted = { committedRevisions += it })
        }

        assertFalse("the queued transaction must fail its real deferred-FK COMMIT", storage.flush())
        assertTrue("the deferred row must be accepted until COMMIT", deferredInsertReturned)
        assertTrue("failed queued content must notify the owner", failures.isNotEmpty())
        assertTrue("onCommitted must not run for a failed COMMIT", committedRevisions.isEmpty())
        assertEquals(revisionBefore, revisionField.getLong(storage))
        assertEquals(epochBefore, storage.contentWriteEpoch())
        val queries = storage.databaseForTesting.learningStateQueries
        // Read raw normalized rows: another storage read would retry the retained pending snapshot.
        assertNull("the failed record must be rolled back", queries.selectLearningEntryByRecordId("study_records", recordId).executeAsOneOrNull())
        assertEquals("the failed wrong-book update must be rolled back", 0L, queries.countLearningEntries("wrong_book").executeAsOne())
        assertEquals("the draft must survive a failed COMMIT", draft, queries.selectLearningDraft(draftKey).executeAsOneOrNull())

        // Retry the retained snapshot without enqueueing a replacement or advancing its epoch.
        failOnCommit = false
        assertTrue("the retained snapshot must commit on explicit retry", storage.flush())
        assertEquals(listOf(revisionBefore, revisionBefore), preparedRevisions.toList())
        assertEquals(listOf(revisionBefore + 1L), committedRevisions.toList())
        assertEquals(revisionBefore + 1L, revisionField.getLong(storage))
        assertEquals(epochBefore, storage.contentWriteEpoch())
        assertNotNull(queries.selectLearningEntryByRecordId("study_records", recordId).executeAsOneOrNull())
        assertEquals(1L, queries.countLearningEntries("wrong_book").executeAsOne())
        assertNull(queries.selectLearningDraft(draftKey).executeAsOneOrNull())
        storage.afterWriteForTesting = null
        repository.resetForTesting()
        repository.init(context)
        val reopened = AndroidQuizStorage.open(context)
        val persisted = reopened.getStudyRecord(recordId)
        assertNotNull("a successful retry must survive closing and reopening", persisted)
        assertEquals(recordId, persisted!!.id)
        assertEquals(question.id, persisted.questionResults.single().question.id)
        assertEquals(1, StudyStore(reopened.databaseForTesting).wrongEntries().single().wrongCount)
        assertNull(reopened.values().getString(draftKey))
    }

    @Test
    fun aDeferredSqliteCommitFailureRollsBackSettlementAndKeepsTheRevisionForRetry() {
        seedLegacy()
        repository.init(context)
        val storage = AndroidQuizStorage.open(context)
        val draftKey = "exam_session_draft"
        val draft = """{"session":"commit-failure"}"""
        assertTrue(storage.commit(mapOf(draftKey to draft)))
        // A deferred FK is accepted by INSERT and rejected by the actual SQLite COMMIT.
        val driver = AndroidQuizStorage::class.java.getDeclaredField("driver").run {
            isAccessible = true
            get(storage) as app.cash.sqldelight.db.SqlDriver
        }
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        driver.execute(null, "CREATE TABLE settlement_commit_parent (id INTEGER PRIMARY KEY)", 0)
        driver.execute(null, """CREATE TABLE settlement_commit_child (
            parent_id INTEGER REFERENCES settlement_commit_parent(id) DEFERRABLE INITIALLY DEFERRED
        )""", 0)
        val record = com.shiti.quiz.core.study.StudyRecord(
            id = "commit-failure-record", bankId = bank.id, source = "考试", total = 1,
            questionResults = listOf(com.shiti.quiz.core.study.StudyAnswerResult(
                question = question, userAnswer = listOf("B"), correct = false, answerText = "A",
                sourceBankId = bank.id, sourceBankName = bank.name
            ))
        )
        var failOnCommit = true
        var transactionFailure: Throwable? = null
        var afterWriteReached = false
        var deferredInsertReturned = false
        storage.afterWriteForTesting = { if ("study_records" in it) afterWriteReached = true }
        val submit = com.shiti.quiz.application.SubmitExam(SqlStudyRepository(storage.databaseForTesting) { body ->
            val result = storage.transact(setOf("study_records", "wrong_book", draftKey)) {
                body()
                if (failOnCommit) {
                    driver.execute(null, "INSERT INTO settlement_commit_child VALUES (404)", 0)
                    deferredInsertReturned = true
                }
            } ?: error("pending writes could not drain")
            transactionFailure = result.exceptionOrNull()
            result.getOrThrow()
        })
        var revisionBefore = -1L
        assertTrue(storage.commitContent { revision ->
            revisionBefore = revision
            AndroidQuizStorage.PreparedContentWrite(emptyMap())
        })

        assertEquals(com.shiti.quiz.application.ExamSettlementResult.StorageFailure, submit(record, draftKey))

        assertTrue("failure must occur after the body and after-write observation", afterWriteReached)
        assertTrue("SQLite must accept the deferred row until commit", deferredInsertReturned)
        assertTrue("SQLite must reject the deferred FK at commit: $transactionFailure",
            transactionFailure.toString().contains("FOREIGN KEY", ignoreCase = true))
        assertFalse("failure must come from the driver commit, not an artificial precheck",
            transactionFailure.toString().contains("at commit", ignoreCase = true))
        assertNull(storage.getStudyRecord(record.id))
        assertTrue(StudyStore(storage.databaseForTesting).wrongEntries().isEmpty())
        assertEquals(draft, storage.values().getString(draftKey))
        var revisionAfter = -1L
        assertTrue(storage.commitContent { revision ->
            revisionAfter = revision
            AndroidQuizStorage.PreparedContentWrite(emptyMap())
        })
        assertEquals(revisionBefore, revisionAfter)

        failOnCommit = false
        assertEquals(com.shiti.quiz.application.ExamSettlementResult.Saved(record), submit(record, draftKey))
        storage.afterWriteForTesting = null
        repository.resetForTesting()
        repository.init(context)
        val reopened = AndroidQuizStorage.open(context)
        assertEquals(record, reopened.getStudyRecord(record.id))
        assertEquals(1, StudyStore(reopened.databaseForTesting).wrongEntries().single().wrongCount)
        assertNull(reopened.values().getString(draftKey))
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
