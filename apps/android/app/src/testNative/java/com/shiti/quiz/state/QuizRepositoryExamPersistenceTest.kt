package com.shiti.quiz.state

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.shiti.quiz.data.AndroidQuizStorage
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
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
class QuizRepositoryExamPersistenceTest {
    private val repository = QuizRepository
    private lateinit var context: OneFailedWriteContext

    @Before
    fun setUp() {
        repository.resetForTesting()
        context = OneFailedWriteContext(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        repository.resetForTesting()
        if (::context.isInitialized) context.dispose()
    }

    @Test
    fun anExamCanBeRetriedAfterOneStorageFailure() {
        repository.importBank(context, "交卷写入测试", listOf(Question(
            id = "q1", type = QuestionType.SINGLE, question = "题目", answer = listOf("A"),
            options = listOf(Option("A", "甲"), Option("B", "乙"))
        )))
        val original = repository.banks.single()
        val other = original.copy(id = "unrelated", name = "另一题库", questions = original.questions.map { it.copy(answer = listOf("B")) })
        repository.banks.add(other)
        assertTrue(repository.startExam(1, 1))
        repository.toggleExamAnswer("B", multiple = false)

        context.dropNextWrite = true
        repository.submitExam()
        assertEquals(1, context.droppedWrites)
        assertFalse(repository.examFinished)
        assertTrue(repository.examSubmissionFailed)
        assertTrue(repository.studyRecords.isEmpty())
        assertEquals(0, context.savedRecords())
        assertEquals(listOf("B"), repository.examAnswerAt(0))
        repository.setActiveBank(context, other.id)
        repository.submitExam()

        assertEquals("存储恢复时应能重试并写入一次答卷，examFinished=${repository.examFinished}", 1, context.savedRecords())
        assertTrue(repository.examFinished)
        assertFalse(repository.examSubmissionFailed)
        assertEquals(repository.studyRecords.single().id, repository.completedExamRecordId)
        assertEquals(original.id, repository.studyRecords.single().bankId)
        assertEquals(original.id, repository.wrongBook.single().bankId)
    }

    @Test
    fun aCapturedOldContentSnapshotCannotHideSettlementFromTheNextRealContentWrite() {
        repository.importBank(context, "快照修订测试", listOf(examQuestion("revision-q", "旧题干")))
        assertTrue(repository.startExam(1, 1))
        repository.toggleExamAnswer("B", multiple = false)
        val storage = AndroidQuizStorage.open(context)
        val oldRecords = storage.values().getString("study_records", "[]")!!
        val oldWrongBook = storage.values().getString("wrong_book", "[]")!!
        val writerEntered = CountDownLatch(1)
        val releaseWriter = CountDownLatch(1)
        val holdOneWrite = AtomicBoolean(true)
        storage.beforeCommitForTesting = { values ->
            if ("study_records" in values && holdOneWrite.compareAndSet(true, false)) {
                writerEntered.countDown()
                check(releaseWriter.await(5, TimeUnit.SECONDS)) { "test did not release the storage writer" }
            }
        }
        storage.saveContent {
            AndroidQuizStorage.PreparedContentWrite(mapOf(
                "study_records" to oldRecords,
                "wrong_book" to oldWrongBook
            ))
        }
        val release = Thread {
            check(writerEntered.await(5, TimeUnit.SECONDS)) { "pending snapshot did not reach the writer" }
            releaseWriter.countDown()
        }.apply { start() }

        repository.submitExam()
        release.join(5_000)
        assertFalse("latch helper must terminate", release.isAlive)
        storage.beforeCommitForTesting = null
        assertTrue(repository.examFinished)
        val settled = repository.studyRecords.single()
        assertEquals(1, context.savedRecords())
        assertEquals(1, context.savedWrongBookEntries())

        val bank = repository.banks.single()
        assertTrue(repository.updateQuestion(context, bank.id,
            bank.questions.single().copy(question = "真实内容写入后的题干")))
        assertTrue("the durability barrier must report success", repository.flushPersistence())

        repository.resetForTesting()
        repository.init(context)

        assertEquals(settled.id, repository.studyRecords.single().id)
        assertEquals(1, context.savedRecords())
        assertEquals(1, context.savedWrongBookEntries())
        assertEquals("真实内容写入后的题干", repository.banks.single().questions.single().question)
        assertNull(AndroidQuizStorage.open(context).values().getString("exam_session_draft"))
    }

    @Test
    fun aSnapshotCapturedBeforeSettlementCannotBeEnqueuedAfterItAndOverwriteTheResult() {
        repository.importBank(context, "迟到快照测试", listOf(examQuestion("late-q", "原题干")))
        assertTrue(repository.startExam(1, 1))
        repository.toggleExamAnswer("B", multiple = false)
        val storage = AndroidQuizStorage.open(context)
        val oldCaptured = CountDownLatch(1)
        val releaseOld = CountDownLatch(1)
        val writerFailures = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val lateWriter = Thread {
            try {
                val epoch = storage.contentWriteEpoch()
                val old = storage.stateValues()
                val values = mapOf(
                    "study_records" to old.getString("study_records", "[]"),
                    "wrong_book" to old.getString("wrong_book", "[]")
                )
                oldCaptured.countDown()
                check(releaseOld.await(5, TimeUnit.SECONDS)) { "old capture was not released" }
                storage.saveContent(epoch) { AndroidQuizStorage.PreparedContentWrite(values) }
            } catch (error: Throwable) {
                writerFailures += error
                oldCaptured.countDown()
            }
        }.apply { start() }
        try {
            assertTrue("old snapshot must be captured before settlement", oldCaptured.await(5, TimeUnit.SECONDS))
            assertTrue(writerFailures.isEmpty())
            repository.submitExam()
            assertTrue(repository.examFinished)
        } finally {
            releaseOld.countDown()
            lateWriter.join(5_000)
        }
        assertFalse("late writer must terminate", lateWriter.isAlive)
        assertTrue(writerFailures.isEmpty())
        assertFalse("superseded content must be rejected instead of reported saved", storage.flush())
        assertEquals(1, context.savedRecords())
        assertEquals(1, context.savedWrongBookEntries())
        assertNull(storage.values().getString("exam_session_draft"))
        val settledId = repository.studyRecords.single().id

        val bank = repository.banks.single()
        assertTrue(repository.updateQuestion(context, bank.id,
            bank.questions.single().copy(question = "迟到快照被拒绝后的内容修改")))
        assertTrue(repository.flushPersistence())
        repository.resetForTesting()
        repository.init(context)

        assertEquals(settledId, repository.studyRecords.single().id)
        assertEquals(1, repository.wrongBook.single().wrongCount)
        assertEquals("迟到快照被拒绝后的内容修改", repository.banks.single().questions.single().question)
        assertNull(AndroidQuizStorage.open(context).values().getString("exam_session_draft"))
    }

    @Test
    fun settingsWriteRightAfterSettlementDoesNotResurrectStaleRecords() {
        repository.importBank(context, "快照覆盖测试", listOf(examQuestion("q1", "题目")))
        assertTrue(repository.startExam(1, 1))
        repository.toggleExamAnswer("A", multiple = false)
        repository.submitExam()
        assertTrue(repository.examFinished)
        val settled = repository.studyRecords.single()

        // 交卷成功后立即触发一次设置写入（旧合并队列路径），它可能携带交卷前的学习快照。
        repository.setDarkThemeEnabled(context, true)
        assertTrue("the post-settlement flush must succeed", repository.flushPersistence())

        repository.resetForTesting()
        repository.init(context)

        assertEquals("交卷记录必须仍然存在", 1, repository.studyRecords.size)
        val restored = repository.studyRecords.single()
        assertEquals(settled.id, restored.id)
        assertEquals(settled.total, restored.total)
        assertEquals(settled.correct, restored.correct)
        assertEquals(settled.questionResults.size, restored.questionResults.size)
        assertEquals(1, context.savedRecords())
    }

    @Test
    fun startingExamKeepsPreviousSessionWhenOldDraftCannotBeCleared() {
        repository.importBank(context, "旧考试", listOf(examQuestion("old-q", "旧题")))
        assertTrue(repository.startExam(1, 1))
        assertEquals("old-q", repository.currentExamQuestion()?.id)

        // Direct catalog addition keeps the running exam; importing a bank would reset it.
        val newBank = repository.banks.single().copy(
            id = "next-bank",
            name = "新考试",
            questions = listOf(examQuestion("new-q", "新题"))
        )
        repository.banks.add(newBank)
        repository.setActiveBank(context, newBank.id)

        context.dropNextWrite = true
        assertFalse(repository.startExam(1, 1))

        assertEquals("old-q", repository.currentExamQuestion()?.id)
        assertEquals(1, context.droppedWrites)
    }

    @Test
    fun resetExamClearsMemoryEvenWhenDraftDeletionFails() {
        repository.importBank(context, "重置考试", listOf(examQuestion("reset-q", "重置题")))
        assertTrue(repository.startExam(1, 1))
        assertTrue(repository.examQuestions.isNotEmpty())

        context.dropNextWrite = true
        assertFalse(repository.resetExam())

        assertTrue(repository.examQuestions.isEmpty())
        assertNull(repository.currentExamQuestion())
        assertEquals(1, context.droppedWrites)
    }

    @Test
    fun damagedLearningSectionDoesNotBlockStartup() {
        repository.importBank(context, "损坏分区测试", listOf(examQuestion("damaged-q", "题库题")))
        assertTrue(AndroidQuizStorage.open(context).isPrimary())
        assertTrue(AndroidQuizStorage.open(context).commit(mapOf("wrong_book" to "{broken-json")))

        repository.resetForTesting()
        repository.init(context)

        assertEquals(listOf("损坏分区测试"), repository.banks.map { it.name })
        assertEquals(listOf("damaged-q"), repository.banks.single().questions.map { it.id })
        assertTrue(repository.wrongBook.isEmpty())
    }

    @Test
    fun timeoutKeepsTheOriginalAnswersAndAppliesExamStatisticsOnlyOnceAfterRetry() {
        repository.importBank(context, "超时写入测试", listOf(Question(
            id = "q-timeout", type = QuestionType.SINGLE, question = "题目", answer = listOf("A"),
            options = listOf(Option("A", "甲"), Option("B", "乙"))
        )))
        var now = 1000L
        repository.examElapsedRealtime = { now }
        assertTrue(repository.startExam(1, 1))
        repository.toggleExamAnswer("B", multiple = false)

        context.dropNextWrite = true
        context.applyThenReportFailure = true
        now += 60_000
        repository.tickExam()

        assertTrue(repository.examSubmissionFailed)
        assertFalse(repository.examFinished)
        assertEquals(0, repository.examRemainingSeconds)
        assertTrue(repository.studyRecords.isEmpty())
        assertTrue(repository.wrongBook.isEmpty())
        assertEquals(0, context.savedRecords())
        assertEquals(0, context.savedWrongBookEntries())
        repository.toggleExamAnswer("A", multiple = false)
        repository.tickExam()
        assertEquals(listOf("B"), repository.examAnswerAt(0))
        assertEquals(0, context.savedRecords())

        repository.submitExam()
        repository.submitExam()
        assertTrue(repository.examFinished)
        assertTrue(repository.examAutoSubmitted)
        assertEquals(60, repository.studyRecords.single().durationSeconds)
        assertEquals(listOf("B"), repository.studyRecords.single().questionResults.single().userAnswer)
        assertEquals(1, repository.wrongBook.single().wrongCount)
        assertEquals(1, context.savedRecords())
        assertEquals(1, context.savedWrongBookEntries())
    }

    @Test
    fun failedBackupPublicationKeepsTheExamDeadlineAndAllocatedScores() {
        val questions = (1..2).map { index -> Question(
            id = "rollback-q$index", type = QuestionType.SINGLE, question = "试题 $index", answer = listOf("A"),
            options = listOf(Option("A", "甲"), Option("B", "乙"))
        ) }
        repository.importBank(context, "恢复回滚测试", questions)
        val archive = repository.exportFullBackupZip()
        var now = 1_000L
        repository.examElapsedRealtime = { now }
        assertTrue(repository.startExam(2, 1, setOf(QuestionType.SINGLE), emptyMap(), randomize = true))
        repository.toggleExamAnswer("A", multiple = false)
        assertEquals(100.0, repository.examTotalScore(), 0.0001)
        assertEquals(50.0, repository.examEarnedScore(), 0.0001)

        context.onNextWrite = {
            val journal = File(context.noBackupFilesDir, "cloud_restore_safety/pending.json")
            check(journal.isFile && journal.delete() && journal.mkdir())
            File(journal, "cannot-delete-nonempty-directory").writeText("test")
        }
        val error = repository.replaceContentFromBackupBytes(archive)
        assertTrue(error, error.contains("无法完成恢复事务日志"))
        now += 5_000L
        repository.tickExam()

        assertFalse(repository.examFinished)
        assertEquals(55, repository.examRemainingSeconds)
        assertEquals(listOf("A"), repository.examAnswerAt(0))
        assertEquals(100.0, repository.examTotalScore(), 0.0001)
        assertEquals(50.0, repository.examEarnedScore(), 0.0001)
    }

    @Test
    fun unfinishedExamDraftSurvivesProcessRestartWithoutDuplicatingScoring() {
        val questions = (1..2).map { index -> Question(
            id = "restart-q$index",
            type = QuestionType.SINGLE,
            question = "重启试题 $index",
            answer = listOf("A"),
            options = listOf(Option("A", "甲"), Option("B", "乙"))
        ) }
        repository.importBank(context, "强制停止恢复测试", questions)
        var now = 10_000L
        var wallClock = 1_000_000L
        repository.examElapsedRealtime = { now }
        repository.examWallClock = { wallClock }
        repository.setExamOptionShuffleEnabled(context, true)
        assertTrue(repository.startExam(2, 2))
        val shuffleSeedBeforeRestart = repository.examOptionShuffleSeed
        repository.toggleExamAnswer("B", multiple = false)
        repository.nextExamQuestion()
        repository.toggleExamAnswer("A", multiple = false)
        assertEquals(2, repository.examAnsweredCount())

        now += 35_000L
        wallClock += 35_000L
        repository.tickExam()
        val remainingBeforeRestart = repository.examRemainingSeconds

        // 模拟 force-stop：关闭存储连接并丢弃会话内存，保留同一应用的 SQLite。
        repository.resetForTesting()
        repository.examElapsedRealtime = { now }
        repository.examWallClock = { wallClock }
        repository.init(context)

        assertEquals(listOf("restart-q1", "restart-q2"), repository.examQuestions.map { it.id })
        assertEquals(1, repository.examIndex)
        assertEquals(listOf(listOf("B"), listOf("A")), (0..1).map(repository::examAnswerAt))
        assertEquals(remainingBeforeRestart, repository.examRemainingSeconds)
        assertTrue(repository.examOptionShuffleSessionEnabled)
        assertEquals(shuffleSeedBeforeRestart, repository.examOptionShuffleSeed)
        assertTrue(repository.studyRecords.isEmpty())
        assertTrue(repository.wrongBook.isEmpty())
        assertEquals(0, context.savedRecords())
        assertEquals(0, context.savedWrongBookEntries())

        repository.submitExam()
        assertEquals(1, repository.studyRecords.size)
        assertEquals(1, context.savedRecords())
        assertEquals(1, context.savedWrongBookEntries())
    }

    @Test
    fun successfulBackupRestoreClearsExamDraftBeforeRestart() {
        repository.importBank(context, "恢复草稿测试", listOf(Question(
            id = "draft-q1",
            type = QuestionType.SINGLE,
            question = "恢复前考试",
            answer = listOf("A"),
            options = listOf(Option("A", "甲"), Option("B", "乙"))
        )))
        val archive = repository.exportFullBackupZip()
        assertTrue(repository.startExam(1, 1))
        repository.toggleExamAnswer("B", multiple = false)

        assertTrue(repository.replaceContentFromBackupBytes(archive).startsWith("已覆盖恢复"))
        repository.resetForTesting()
        repository.init(context)

        assertTrue(repository.examQuestions.isEmpty())
        assertTrue(repository.studyRecords.isEmpty())
    }

    @Test
    fun settlementRemovesTheDraftAtomicallyAndFailedWritesRemainRestartable() {
        repository.importBank(context, "交卷草稿原子性", listOf(Question(
            id = "atomic-q", type = QuestionType.SINGLE, question = "交卷事务", answer = listOf("A"),
            options = listOf(Option("A", "甲"), Option("B", "乙"))
        )))
        assertTrue(repository.startExam(1, 10))
        repository.toggleExamAnswer("B", multiple = false)
        val storage = AndroidQuizStorage.open(context)
        val originalDraft = storage.values().getString("exam_session_draft")
        assertNotNull(originalDraft)
        val transactions = mutableListOf<Map<String, String?>>()
        val duringWrite = mutableListOf<Triple<Int, Int, String?>>()
        var failAfterWrite = true
        storage.afterWriteForTesting = { values ->
            if ("study_records" in values) {
                transactions += values.toMap()
                val queries = storage.databaseForTesting.learningStateQueries
                duringWrite += Triple(
                    queries.countLearningEntries("study_records").executeAsOne().toInt(),
                    queries.countLearningEntries("wrong_book").executeAsOne().toInt(),
                    queries.selectLearningDraft("exam_session_draft").executeAsOneOrNull()
                )
                if (failAfterWrite) {
                    failAfterWrite = false
                    error("Injected settlement failure after all transaction writes")
                }
            }
        }

        repository.submitExam()

        assertTrue(repository.examSubmissionFailed)
        assertFalse(repository.examFinished)
        assertEquals(originalDraft, storage.values().getString("exam_session_draft"))
        assertEquals(0, context.savedRecords())
        assertEquals(0, context.savedWrongBookEntries())
        assertEquals(listOf(Triple(1, 1, null)), duringWrite)
        assertEquals(setOf("study_records", "wrong_book", "exam_session_draft"), transactions.single().keys)
        assertNotNull("record observation must contain the written payload", transactions.single()["study_records"])
        assertEquals(1, JSONArray(transactions.single()["study_records"]!!).length())
        assertNotNull("wrong-book observation must contain the written payload", transactions.single()["wrong_book"])
        assertEquals(1, JSONArray(transactions.single()["wrong_book"]!!).length())
        assertTrue(transactions.single().containsKey("exam_session_draft"))
        assertNull(transactions.single()["exam_session_draft"])

        // A process restart must restore the rolled-back draft so the same answers can be submitted.
        repository.resetForTesting()
        repository.init(context)
        assertEquals(listOf("B"), repository.examAnswerAt(0))
        assertTrue(repository.studyRecords.isEmpty())
        val restoredStorage = AndroidQuizStorage.open(context)
        val committedTransactions = mutableListOf<Map<String, String?>>()
        restoredStorage.afterWriteForTesting = { values ->
            if ("study_records" in values) {
                committedTransactions += values.toMap()
                assertNull(restoredStorage.databaseForTesting.learningStateQueries
                    .selectLearningDraft("exam_session_draft").executeAsOneOrNull())
            }
        }
        repository.submitExam()
        repository.submitExam()

        assertTrue(repository.examFinished)
        assertEquals(1, committedTransactions.size)
        assertTrue(committedTransactions.single().containsKey("exam_session_draft"))
        assertNull(committedTransactions.single()["exam_session_draft"])
        assertNull(restoredStorage.values().getString("exam_session_draft"))
        assertEquals(1, context.savedRecords())
        assertEquals(1, context.savedWrongBookEntries())
        val recordId = repository.studyRecords.single().id

        repository.resetForTesting()
        repository.init(context)
        repository.submitExam()

        assertTrue(repository.examQuestions.isEmpty())
        assertEquals(recordId, repository.studyRecords.single().id)
        assertEquals(1, context.savedRecords())
        assertEquals(1, context.savedWrongBookEntries())
        assertNull(AndroidQuizStorage.open(context).values().getString("exam_session_draft"))
    }

    @Test
    fun alreadySavedRestoresDurableRecordAndWrongBookBeforeTheNextContentSave() {
        val question = examQuestion("already-saved-q", "首次题目")
        repository.importBank(context, "首次交卷恢复", listOf(question))
        assertTrue(repository.startExam(1, 1))
        repository.toggleExamAnswer("B", multiple = false)
        val controller = QuizRepository::class.java.getDeclaredMethod("getSessions").run {
            isAccessible = true
            invoke(repository) as StudySessionController
        }
        val first = controller.createExamRecord(autoSubmitted = true).copy(id = "already-saved-record", title = "首次落盘")
        val storage = AndroidQuizStorage.open(context)
        val bank = repository.banks.single()
        val wrongJson = org.json.JSONObject()
            .put("bankId", bank.id).put("bankName", bank.name)
            .put("question", com.shiti.quiz.data.QuestionPayloadCodec.encodeBackup(question))
            .put("lastAnswer", JSONArray(listOf("B"))).put("source", "考试")
            .put("timestamp", first.timestamp - 1).put("wrongCount", 6)
        assertTrue(storage.commit(mapOf("wrong_book" to JSONArray().put(wrongJson).toString())))
        val durable = com.shiti.quiz.core.study.StudyRecord(
            id = first.id, bankId = first.bankId, bankName = first.bankName, source = first.source,
            title = first.title, total = first.total, correct = first.correct, timestamp = first.timestamp,
            durationSeconds = first.durationSeconds, autoSubmitted = first.autoSubmitted, startedAt = first.startedAt,
            earnedScore = first.earnedScore, totalScore = first.totalScore, scopeType = first.scopeType, scopeName = first.scopeName,
            questionResults = first.questionResults.map {
                com.shiti.quiz.core.study.StudyAnswerResult(
                    question = it.question, userAnswer = it.userAnswer, userBlankAnswers = it.userBlankAnswers,
                    correct = it.correct, answerText = it.answerText, earnedScore = it.earnedScore,
                    maxScore = it.maxScore, autoScored = it.autoScored, sourceBankId = it.sourceBankId, sourceBankName = it.sourceBankName
                )
            }
        )
        val submit = com.shiti.quiz.application.SubmitExam(com.shiti.quiz.data.SqlStudyRepository(storage.databaseForTesting) { body ->
            storage.transact(setOf("study_records", "wrong_book", "exam_session_draft")) { body() }!!.getOrThrow()
        })
        assertEquals(com.shiti.quiz.application.ExamSettlementResult.Saved(durable), submit(durable, null))
        assertEquals(7, com.shiti.quiz.data.StudyStore(storage.databaseForTesting).wrongEntries().single().wrongCount)
        assertTrue("UI has not received the committed wrong-book snapshot", repository.wrongBook.isEmpty())
        val retry = first.copy(title = "不同的重试载荷", autoSubmitted = false, correct = 1,
            questionResults = first.questionResults.map { it.copy(userAnswer = listOf("A"), correct = true) })
        controller.pendingExamRecord = retry
        repository.studyRecords += retry

        repository.submitExam()

        assertTrue(repository.examFinished)
        assertTrue(repository.examAutoSubmitted)
        assertEquals(listOf(first), repository.studyRecords)
        assertEquals(7, repository.wrongBook.single().wrongCount)
        assertTrue(repository.updateQuestion(context, bank.id, question.copy(question = "重试恢复后的题干")))
        assertTrue(repository.flushPersistence())
        repository.resetForTesting()
        repository.init(context)
        assertEquals(listOf(first), repository.studyRecords)
        assertEquals(7, repository.wrongBook.single().wrongCount)
    }

    private fun examQuestion(id: String, text: String) = Question(
        id = id,
        type = QuestionType.SINGLE,
        question = text,
        answer = listOf("A"),
        options = listOf(Option("A", "甲"), Option("B", "乙"))
    )

    private class OneFailedWriteContext(base: Context) : ContextWrapper(base) {
        private val preferenceName = "isolated_exam_write_probe_${java.util.UUID.randomUUID()}"
        private val storage = base.getSharedPreferences(preferenceName, MODE_PRIVATE)
        // Keep the SQLite path below Windows sqlite4java's path limit.
        private val filesRoot = Files.createTempDirectory("shiti-").toFile()
        var dropNextWrite = false
            set(value) { field = value; if (value) installWriteProbe() }
        var applyThenReportFailure = false
        var onNextWrite: (() -> Unit)? = null
            set(value) { field = value; if (value != null) installWriteProbe() }
        var droppedWrites = 0
            private set

        private val primary get() = AndroidQuizStorage.open(this)

        private fun installWriteProbe() {
            primary.beforeCommitForTesting = {
                val callback = onNextWrite
                onNextWrite = null
                callback?.invoke()
                if (dropNextWrite && !applyThenReportFailure) {
                    dropNextWrite = false
                    droppedWrites++
                    error("Injected transaction failure before writing")
                }
            }
            primary.afterWriteForTesting = {
                if (dropNextWrite && applyThenReportFailure) {
                    dropNextWrite = false
                    droppedWrites++
                    error("Injected transaction failure after writing")
                }
            }
        }

        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = File(filesRoot, "files").apply { mkdirs() }
        override fun getNoBackupFilesDir(): File = File(filesRoot, "no_backup").apply { mkdirs() }

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            if (name == "shiti_quiz_native") storage
            else super.getSharedPreferences("${preferenceName}_$name", mode)

        fun savedRecords(): Int = JSONArray(primary.values().getString("study_records", "[]")).length()
        fun savedWrongBookEntries(): Int = JSONArray(primary.values().getString("wrong_book", "[]")).length()

        fun dispose() {
            val resolved = filesRoot.canonicalFile
            check(resolved.parentFile == File(System.getProperty("java.io.tmpdir")).canonicalFile &&
                resolved.name.startsWith("shiti-"))
            resolved.deleteRecursively()
        }
    }
}
