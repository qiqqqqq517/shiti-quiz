package com.shiti.quiz.state

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.io.File
import java.lang.reflect.Proxy
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Before
    fun setUp() = repository.resetForTesting()

    @After
    fun tearDown() = repository.resetForTesting()

    @Test
    fun anExamCanBeRetriedAfterOneStorageFailure() {
        val context = OneFailedWriteContext(RuntimeEnvironment.getApplication())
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
    fun timeoutKeepsTheOriginalAnswersAndAppliesExamStatisticsOnlyOnceAfterRetry() {
        val context = OneFailedWriteContext(RuntimeEnvironment.getApplication())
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
        val context = OneFailedWriteContext(RuntimeEnvironment.getApplication())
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
        val context = OneFailedWriteContext(RuntimeEnvironment.getApplication())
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

        // 模拟 force-stop：只丢内存态，保留同一应用的 SharedPreferences。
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
        val context = OneFailedWriteContext(RuntimeEnvironment.getApplication())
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

    private class OneFailedWriteContext(base: Context) : ContextWrapper(base) {
        private val preferenceName = "isolated_exam_write_probe_${java.util.UUID.randomUUID()}"
        private val storage = base.getSharedPreferences(preferenceName, MODE_PRIVATE)
        private val filesRoot = File(base.cacheDir, preferenceName).apply { mkdirs() }
        var dropNextWrite = false
        var applyThenReportFailure = false
        var onNextWrite: (() -> Unit)? = null
        var droppedWrites = 0
            private set

        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = File(filesRoot, "files").apply { mkdirs() }
        override fun getNoBackupFilesDir(): File = File(filesRoot, "no_backup").apply { mkdirs() }

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            if (name != "shiti_quiz_native") return super.getSharedPreferences("${preferenceName}_$name", mode)
            return object : SharedPreferences by storage {
                override fun edit(): SharedPreferences.Editor {
                    val editor = storage.edit()
                    val type = SharedPreferences.Editor::class.java
                    // 确保链式 put 方法返回代理，故障只拦截目标的最终写入。
                    return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
                        val isWrite = method.name == "apply" || method.name == "commit"
                        if (isWrite) {
                            val callback = onNextWrite
                            onNextWrite = null
                            callback?.invoke()
                        }
                        if (dropNextWrite && isWrite) {
                            dropNextWrite = false
                            droppedWrites++
                            if (applyThenReportFailure) method.invoke(editor, *(args ?: emptyArray<Any>()))
                            if (method.name == "commit") false else null
                        } else {
                            val result = method.invoke(editor, *(args ?: emptyArray<Any>()))
                            if (result === editor) proxy else result
                        }
                    } as SharedPreferences.Editor
                }
            }
        }

        fun savedRecords(): Int = JSONArray(storage.getString("study_records", "[]")).length()
        fun savedWrongBookEntries(): Int = JSONArray(storage.getString("wrong_book", "[]")).length()
    }
}
