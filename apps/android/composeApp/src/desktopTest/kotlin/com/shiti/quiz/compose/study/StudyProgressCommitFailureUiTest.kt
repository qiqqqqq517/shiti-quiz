package com.shiti.quiz.compose.study

import app.cash.sqldelight.Query
import app.cash.sqldelight.driver.jdbc.JdbcDriver
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.shiti.quiz.compose.testing.performScrollToWithClock
import com.shiti.quiz.application.SubmitExam
import com.shiti.quiz.compose.ui.LocalShitiMotionEnabled
import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.SqlStudyRepository
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Atomic practice contract: a failed progress/answer/record COMMIT must not publish UI state or
 * leave a partial result. The fixture proves a real deferred-FK COMMIT failure and rollback.
 */
@OptIn(ExperimentalTestApi::class)
class StudyProgressCommitFailureUiTest {
    @get:Rule val ui = createComposeRule()
    private var runtime by mutableStateOf<Runtime?>(null)

    @Test
    fun navigationCommitFailureKeepsCurrentQuestionAndRetrySurvivesReopen() = withPractice(StudyMode.INSTANT) { file, current ->
        val savedMetadata = current.study.setting(PRACTICE_CONTINUATION_KEY)
        ui.runOnIdle { current.driver.failProgressCommits() }

        // This real UI path catches storage errors in runAction. The mouse next-button path
        // currently lets them escape, which would hide the user-visible rollback assertion.
        nextByKeyboard()
        ui.runOnIdle {
            current.driver.assertProgressCommitRolledBack()
            assertProgress(current, 0)
            assertEquals(savedMetadata, current.study.setting(PRACTICE_CONTINUATION_KEY))
            assertTrue(current.study.records().isEmpty())
        }
        // Original RED: moveTo publishes session.index = 1 before progress COMMIT throws.
        assertTrue(ui.onAllNodesWithText(FIRST_STEM).fetchSemanticsNodes().isNotEmpty(),
            "RED[navigation]: progress COMMIT failed; the current question must still be question 1")
        ui.onNodeWithText(SECOND_STEM).assertDoesNotExist()
        ui.onNodeWithText("下一题").assertIsEnabled()
        ui.onNodeWithText("完成并保存").assertIsEnabled()

        ui.runOnIdle { current.driver.allowProgressCommits() }
        nextByKeyboard()
        awaitText(SECOND_STEM)
        ui.runOnIdle { assertProgress(current, 1) }
        // Check persistence before disposal: onDispose must not be what makes retry work.
        reopen(file)
        awaitText(SECOND_STEM)
        ui.onNodeWithText(FIRST_STEM).assertDoesNotExist()
        ui.runOnIdle { assertProgress(runtime!!, 1) }
    }

    @Test
    fun completionProgressCommitFailureKeepsSaveRetryAndRetrySurvivesReopen() = withPractice(StudyMode.INSTANT) { file, current ->
        val savedMetadata = current.study.setting(PRACTICE_CONTINUATION_KEY)
        ui.runOnIdle { current.driver.failProgressCommits() }
        click("完成并保存")
        click("全部完成", scroll = false)
        ui.runOnIdle {
            current.driver.assertProgressCommitRolledBack()
            // Completion is one transaction: a failed progress row must also roll back the
            // generated answers, wrong-book updates and final record.
            assertTrue(current.study.records().isEmpty())
            assertTrue(current.study.wrongEntries().isEmpty())
            assertProgress(current, 0)
            assertEquals(savedMetadata, current.study.setting(PRACTICE_CONTINUATION_KEY))
        }
        ui.onNodeWithText(FIRST_STEM).assertExists()
        val retry = (hasText("重试保存") or hasText("完成并保存")) and hasClickAction()
        assertTrue(ui.onAllNodes(retry).fetchSemanticsNodes().isNotEmpty(),
            "A failed completion commit must not publish a finished page")
        ui.onNode(retry).assertIsEnabled()
        ui.onNodeWithText("本次学习已完成").assertDoesNotExist()

        ui.runOnIdle { current.driver.allowProgressCommits() }
        if (ui.onAllNodesWithText("重试保存").fetchSemanticsNodes().isNotEmpty()) {
            click("重试保存")
        } else {
            click("完成并保存")
            // The failed transaction published neither results nor a record, so the
            // original unsubmitted session still says "全部完成".
            click("全部完成", scroll = false)
        }
        awaitText("本次学习已完成")
        ui.runOnIdle {
            val record = current.study.records().single()
            assertEquals(2, record.total)
            assertEquals(0, record.correct)
            assertEquals(2, record.questionResults.size)
            assertTrue(record.questionResults.all { !it.correct })
            assertEquals(2, current.study.wrongEntries().size)
            assertEquals(listOf(1, 1), current.study.wrongEntries().map { it.wrongCount }.sorted())
            assertEquals(setOf("progress-0", "progress-1"),
                current.study.wrongEntries().map { it.question.id }.toSet())
            assertProgress(current, 2)
            assertEquals(record.id, current.study.records().single().id, "Retry must not duplicate the saved record")
        }
        reopen(file)
        awaitText(THIRD_STEM)
        ui.onNodeWithText(FIRST_STEM).assertDoesNotExist()
        ui.runOnIdle {
            assertProgress(runtime!!, 2)
            assertEquals(1, runtime!!.study.records().size)
            assertEquals(listOf(1, 1), runtime!!.study.wrongEntries().map { it.wrongCount }.sorted())
            assertEquals(setOf("progress-0", "progress-1"),
                runtime!!.study.wrongEntries().map { it.question.id }.toSet())
        }
    }

    @Test
    fun instantAnswerCommitFailureDoesNotPublishResultOrWrongEntry() = withPractice(StudyMode.INSTANT) { _, current ->
        ui.runOnIdle { current.driver.failProgressCommits() }
        clickOption("乙")
        click("提交本题")
        ui.runOnIdle {
            current.driver.assertProgressCommitRolledBack()
            assertTrue(current.study.wrongEntries().isEmpty())
            assertTrue(current.study.records().isEmpty())
            assertProgress(current, 0)
        }
        ui.onNodeWithText("提交本题").assertExists().assertIsEnabled()
        ui.onNodeWithText("回答错误").assertDoesNotExist()

        ui.runOnIdle { current.driver.allowProgressCommits() }
        click("提交本题")
        ui.runOnIdle {
            val retried = current.study.wrongEntries().single()
            assertEquals("progress-0", retried.question.id)
            assertEquals(1, retried.wrongCount)
            assertProgress(current, 1)
        }
    }

    @Test
    fun batchSubmitCommitFailureDoesNotPublishResultsOrWrongEntries() = withPractice(StudyMode.BATCH) { _, current ->
        ui.runOnIdle { current.driver.failProgressCommits() }
        click("提交本组")
        ui.runOnIdle {
            current.driver.assertProgressCommitRolledBack()
            assertTrue(current.study.wrongEntries().isEmpty())
            assertTrue(current.study.records().isEmpty())
            assertProgress(current, 0)
        }
        ui.onNodeWithText("提交本组").assertExists().assertIsEnabled()
        ui.onNodeWithText("本组 1–2 题 · 已提交").assertDoesNotExist()

        ui.runOnIdle { current.driver.allowProgressCommits() }
        click("提交本组")
        ui.runOnIdle {
            assertEquals(2, current.study.wrongEntries().size)
            assertEquals(listOf(1, 1), current.study.wrongEntries().map { it.wrongCount }.sorted())
            assertEquals(setOf("progress-0", "progress-1"),
                current.study.wrongEntries().map { it.question.id }.toSet())
            assertProgress(current, 2)
        }
    }

    private fun assertProgress(current: Runtime, expected: Int) {
        assertEquals(expected, current.study.progress(PROGRESS_KEY), "SQLite progress cursor")
        val metadata = assertNotNull(PracticeContinuation.decode(current.study.setting(PRACTICE_CONTINUATION_KEY)))
        assertEquals(PROGRESS_KEY, metadata.scope)
        assertEquals(expected, metadata.nextIndex, "SQLite continuation cursor must match progress")
    }

    private fun nextByKeyboard() {
        ui.onNodeWithTag("study_page").performKeyInput { pressKey(Key.DirectionRight) }
        settleUi()
    }

    private fun clickOption(text: String) {
        val node = ui.onNode(hasText(text, substring = true) and hasClickAction())
        node.performScrollToWithClock(ui)
        node.assertIsEnabled().performClick()
        settleUi()
    }

    private fun click(label: String, scroll: Boolean = true) {
        val node = ui.onNode(hasText(label) and hasClickAction())
        if (scroll) { node.performScrollToWithClock(ui); settleUi() }
        node.assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) { it() }
        settleUi()
    }

    private fun settleUi() {
        repeat(3) { ui.mainClock.advanceTimeBy(32) }
        ui.waitForIdle()
    }

    private fun awaitText(text: String) {
        ui.waitUntil(timeoutMillis = 10_000) {
            ui.mainClock.advanceTimeByFrame()
            ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun reopen(file: File) {
        val previous = runtime!!
        ui.runOnIdle { runtime = null }
        settleUi()
        previous.driver.close()
        val reopened = Runtime(SerialSqliteDriver(file))
        reopened.continuation = assertNotNull(PracticeContinuation.decode(reopened.study.setting(PRACTICE_CONTINUATION_KEY)))
        ui.runOnIdle { runtime = reopened }
        settleUi()
    }

    private fun withPractice(mode: StudyMode = StudyMode.INSTANT, block: (File, Runtime) -> Unit) {
        val directory = Files.createTempDirectory("shiti-progress-commit-ui-").toFile()
        val file = File(directory, "quiz.sqlite")
        val current = Runtime(SerialSqliteDriver(file))
        try {
            QuizDatabase.Schema.create(current.driver)
            current.catalog.replaceBank(BANK_ID, "进度提交测试库", "未分组", listOf(FIRST_STEM, SECOND_STEM, THIRD_STEM).mapIndexed { index, stem ->
                Question(id = "progress-$index", number = (index + 1).toString(), type = QuestionType.SINGLE,
                    question = stem, options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A"))
            })
            // Three available questions but a two-question session gives completion a nonzero
            // next cursor (2). Completing the entire bank would wrap to 0 and mask a lost save.
            saveStudySetup(current.study, StudySetup(PROGRESS_KEY, setOf(QuestionType.SINGLE),
                mode = mode, count = "2", allQuestions = false, random = false), exam = false)
            current.study.setSetting("practice_auto_submit_enabled", "false")
            current.study.setSetting("practice_auto_next_enabled", "false")
            current.study.setSetting("practice_next_requires_result", "false")
            ui.mainClock.autoAdvance = false
            runtime = current
            ui.setContent {
                runtime?.let { active -> key(active) {
                    CompositionLocalProvider(LocalShitiMotionEnabled provides false) {
                        MaterialTheme {
                            SharedStudyPage(active.catalog, active.study, SubmitExam(SqlStudyRepository(active.database)),
                                initialBankId = BANK_ID, continuation = active.continuation)
                        }
                    }
                } }
            }
            val startLabel = when (mode) {
                StudyMode.BATCH -> "开始批量练习"
                else -> "开始即时练习"
            }
            awaitText(startLabel)
            click(startLabel)
            awaitText(FIRST_STEM)
            ui.onNodeWithText("第 1 / 2 题").assertExists()
            ui.runOnIdle { assertProgress(current, 0) }
            block(file, current)
        } finally {
            val last = runtime ?: current
            last.driver.observer.enabled = false
            try {
                ui.runOnIdle { runtime = null }
                settleUi()
            } finally {
                last.driver.close()
                directory.deleteRecursively()
            }
        }
    }

    private class Runtime(val driver: SerialSqliteDriver) {
        val database = DatabaseFactory.create(driver)
        val catalog = QuestionBankStore(database)
        val study = StudyStore(database)
        var continuation: PracticeContinuation? = null
    }

    private class CommitObserver {
        var enabled = false
        var failures = 0
        var pendingRowsAtFailure = 0
        var rollbacks = 0
        var failure: SQLException? = null
    }

    /** One real SQLite connection, serialized across workspace IO and the Compose UI thread. */
    private class SerialSqliteDriver(file: File) : JdbcDriver() {
        val observer = CommitObserver()
        private val lock = ReentrantLock()
        private val jdbcConnection = DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").apply {
            createStatement().use { it.execute("PRAGMA foreign_keys = ON") }
        }
        private val listeners = mutableMapOf<String, MutableSet<Query.Listener>>()

        override fun getConnection(): Connection { lock.lock(); return jdbcConnection }
        override fun closeConnection(connection: Connection) { lock.unlock() }
        override fun close() { lock.withLock { jdbcConnection.close() } }

        override fun Connection.endTransaction() {
            val connection = this
            var committing = false
            var pendingRows = 0
            try {
                if (observer.enabled) pendingRows = connection.createStatement().use { statement ->
                    statement.executeQuery("SELECT COUNT(*) FROM progress_commit_child").use { rows -> rows.next(); rows.getInt(1) }
                }
                committing = true
                connection.commit() // The deferred constraint fails HERE, not at INSERT.
            } catch (error: Throwable) {
                if (committing && error is SQLException) {
                    observer.failures++
                    observer.pendingRowsAtFailure = pendingRows
                    observer.failure = error
                }
                try { connection.rollback(); observer.rollbacks++ } catch (rollback: Throwable) { error.addSuppressed(rollback) }
                // SQLDelight 2.0.2 clears this only after a successful endTransaction. A broken
                // test driver must not turn the retry into a stale-transaction/locked-DB failure.
                transaction = null
                throw error
            } finally {
                try { connection.autoCommit = true } finally { closeConnection(connection) }
            }
        }

        fun failProgressCommits() {
            execute(null, "CREATE TEMP TABLE progress_commit_parent (id INTEGER PRIMARY KEY)", 0)
            execute(null, "CREATE TEMP TABLE progress_commit_child (parent_id INTEGER REFERENCES progress_commit_parent(id) DEFERRABLE INITIALLY DEFERRED)", 0)
            execute(null, """
                CREATE TEMP TRIGGER fail_progress_commit AFTER INSERT ON main.learning_progress
                WHEN NEW.state_key = 'practice_sequential_progress' AND NEW.scope_key = 'BANK:desktop-progress'
                BEGIN INSERT INTO progress_commit_child VALUES (404); END
            """.trimIndent(), 0)
            observer.enabled = true
        }

        fun allowProgressCommits() {
            execute(null, "DROP TRIGGER fail_progress_commit", 0)
            observer.enabled = false
        }

        fun assertProgressCommitRolledBack() {
            assertEquals(1, observer.failures, "FIXTURE: a real progress COMMIT must fail exactly once")
            assertEquals(1, observer.pendingRowsAtFailure, "FIXTURE: deferred INSERT must succeed before COMMIT fails")
            assertTrue(observer.failure?.message.orEmpty().contains("FOREIGN KEY constraint failed", ignoreCase = true),
                "FIXTURE: expected SQLite deferred-FK failure, got ${observer.failure}")
            assertEquals(1, observer.rollbacks, "FIXTURE: failed COMMIT must be rolled back")
            assertEquals(null, currentTransaction(), "FIXTURE: SQLDelight transaction must be cleared")
            lock.withLock {
                assertTrue(jdbcConnection.autoCommit, "FIXTURE: JDBC connection must be reusable")
                jdbcConnection.createStatement().use { statement ->
                    statement.executeQuery("SELECT COUNT(*) FROM progress_commit_child").use { rows ->
                        rows.next(); assertEquals(0, rows.getInt(1), "FIXTURE: rollback must remove the deferred row")
                    }
                }
            }
        }

        override fun addListener(vararg queryKeys: String, listener: Query.Listener) = synchronized(listeners) {
            queryKeys.forEach { listeners.getOrPut(it) { mutableSetOf() }.add(listener) }
        }
        override fun removeListener(vararg queryKeys: String, listener: Query.Listener) = synchronized(listeners) {
            queryKeys.forEach { listeners[it]?.remove(listener) }
        }
        override fun notifyListeners(vararg queryKeys: String) {
            val pending = synchronized(listeners) { queryKeys.flatMap { listeners[it].orEmpty() }.toSet() }
            pending.forEach { it.queryResultsChanged() }
        }
    }

    private companion object {
        const val BANK_ID = "desktop-progress"
        const val PROGRESS_KEY = "BANK:desktop-progress"
        const val FIRST_STEM = "进度提交第一题"
        const val SECOND_STEM = "进度提交第二题"
        const val THIRD_STEM = "进度提交第三题"
    }
}
