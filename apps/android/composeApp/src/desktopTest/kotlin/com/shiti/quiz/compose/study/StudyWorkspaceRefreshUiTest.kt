package com.shiti.quiz.compose.study

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.shiti.quiz.application.SubmitExam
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StudyWorkspaceRefreshUiTest {
    @get:Rule val ui = createComposeRule()

    @Test
    fun aSavedSequentialCursorCannotRestartFromTheCachedCursorWhileRefreshRunsOrFails() {
        val native = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val driver = BlockingReadDriver(native)
        QuizDatabase.Schema.create(driver)
        val database = DatabaseFactory.create(driver)
        val catalog = QuestionBankStore(database)
        val study = StudyStore(database)
        val bankId = "refresh-bank"
        val questions = (1..3).map { number ->
            Question(
                id = "refresh-question-$number", number = number.toString(),
                question = "刷新续练第${number}题", type = QuestionType.SINGLE,
                options = listOf(Option("A", "正确项$number"), Option("B", "错误项$number")),
                answer = listOf("A")
            )
        }
        catalog.replaceBank(bankId, "刷新续练题库", "未分组", questions)
        study.apply {
            setSetting("remember_practice_settings", "true")
            setSetting("desktop.practice.types", "SINGLE")
            setSetting("desktop.practice.mode", "INSTANT")
            setSetting("desktop.practice.random", "false")
            setSetting("desktop.practice.all", "true")
            setSetting("desktop.practice.start", "last")
            setSetting("practice_auto_submit_enabled", "true")
            setSetting("practice_auto_next_enabled", "false")
        }
        val submitExam = SubmitExam(SqlStudyRepository(database))
        val gate = ReadGate()
        var visible by mutableStateOf(true)
        try {
            ui.setContent {
                SideEffect { driver.uiThread.set(Thread.currentThread()) }
                if (visible) MaterialTheme {
                    SharedStudyPage(catalog, study, submitExam, initialBankId = bankId)
                }
            }
            waitForText("开始即时练习")
            ui.onNodeWithText("开始即时练习").assertIsEnabled()
            ui.onNodeWithText("上次进度 · 第 1 题").assertExists()
            clickScrolled("开始即时练习")
            waitForText(questions[0].question)

            // Keep the successful workspace at cursor zero while real UI submissions save cursor two.
            ui.runOnIdle { driver.gate.set(gate) }
            clickScrolled("正确项1")
            ui.waitUntil(5_000) { gate.entered.get() >= 1 }
            clickScrolled("下一题")
            waitForText(questions[1].question)
            clickScrolled("正确项2")
            ui.waitUntil(5_000) { gate.entered.get() >= 2 }
            clickScrolled("下一题")
            waitForText(questions[2].question)
            clickScrolled("暂存退出")
            waitForText("开始即时练习")
            ui.waitUntil(5_000) { gate.entered.get() >= 3 }

            ui.runOnIdle {
                assertEquals(2, study.progress("BANK:$bankId"), "暂存操作必须已实际保存第 3 题游标")
                assertEquals(2, study.records().single().questionResults.size, "只保存两题已提交结果")
            }
            ui.onNodeWithText("上次进度 · 第 1 题").assertExists()
            ui.onNodeWithText("开始即时练习").assertIsNotEnabled()

            // Fail every already-started refresh, including the latest exit refresh.
            gate.failure.set(IllegalStateException("刷新读取失败夹具"))
            driver.gate.set(null)
            gate.release.countDown()
            waitForText("学习数据刷新失败，当前作答仍保留。")
            ui.onNodeWithText("开始即时练习").assertIsNotEnabled()
            ui.onNodeWithText("上次进度 · 第 1 题").assertExists()

            clickScrolled("重试刷新")
            waitForText("上次进度 · 第 3 题")
            ui.onNodeWithText("开始即时练习").assertIsEnabled()
            clickScrolled("开始即时练习")
            waitForText(questions[2].question)
            ui.onNodeWithText(questions[0].question).assertDoesNotExist()
            ui.onNodeWithText(questions[1].question).assertDoesNotExist()
            ui.runOnIdle { assertEquals(2, study.progress("BANK:$bankId")) }
        } finally {
            driver.gate.set(null)
            gate.failure.compareAndSet(null, IllegalStateException("刷新夹具已关闭"))
            gate.release.countDown()
            ui.runOnIdle { visible = false }
            ui.waitForIdle()
            native.close()
        }
    }

    private fun clickScrolled(text: String) {
        ui.onNodeWithText(text).performScrollTo().performClick()
    }

    private fun waitForText(text: String) {
        ui.waitUntil(5_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private class ReadGate {
        val entered = AtomicInteger()
        val release = CountDownLatch(1)
        val failure = AtomicReference<Exception?>()
    }

    /** Block before the JDBC call so UI-thread saves can still commit on the same isolated database. */
    private class BlockingReadDriver(private val delegate: SqlDriver) : SqlDriver by delegate {
        val uiThread = AtomicReference<Thread>()
        val gate = AtomicReference<ReadGate?>()

        override fun <R> executeQuery(
            identifier: Int?, sql: String, mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?
        ): QueryResult<R> {
            if (Thread.currentThread().name.startsWith("DefaultDispatcher-worker")) {
                gate.get()?.let { current ->
                    current.entered.incrementAndGet()
                    assertTrue(current.release.await(15, TimeUnit.SECONDS), "工作区刷新读取未获释放")
                    current.failure.get()?.let { throw it }
                }
            }
            return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
        }
    }
}
