package com.shiti.quiz.compose.study

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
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
import kotlin.test.assertEquals

class RandomExitPersistenceUiTest {
    @get:Rule val ui = createComposeRule()

    @Test
    fun failedPartialSaveKeepsRandomSessionAndRetryWritesOneRecord() = withRandomSession { runtime ->
        click("选项甲", substring = true)
        click("提交本题")
        runtime.driver.execute(null, """
            CREATE TEMP TRIGGER fail_partial_record BEFORE INSERT ON learning_entry
            WHEN NEW.state_key = 'study_records'
            BEGIN SELECT RAISE(ABORT, 'injected partial record failure'); END
        """.trimIndent(), 0)

        click("结束练习")
        click("保存并结束", scroll = false)
        ui.onNodeWithText("保存未完成，尚未退出").assertExists()
        click("返回学习", scroll = false)
        ui.onNodeWithText("随机退出回归题").assertExists()
        ui.onNodeWithText("回答正确").assertExists()
        ui.onNodeWithText("结束练习").assertExists()
        ui.runOnIdle { assertEquals(0, runtime.study.records().size) }

        click("结束练习")
        click("保存并结束", scroll = false)
        ui.onNodeWithText("保存未完成，尚未退出").assertExists()
        ui.runOnIdle { runtime.driver.execute(null, "DROP TRIGGER fail_partial_record", 0) }
        click("重试保存并退出", scroll = false)
        ui.onNodeWithText("随机练习已结束", substring = true).assertExists()
        ui.runOnIdle {
            assertEquals(1, runtime.study.records().size)
            assertEquals(1, runtime.study.records().single().total)
        }
    }

    @Test
    fun summaryOffersFavoriteWrongAndUnansweredActions() = withRandomSummary { _ ->
        ui.onNodeWithText("本次已收藏 · 1 题").assertExists()
        ui.onNodeWithText("重练这 1 道错题").assertExists()
        ui.onNodeWithText("补做 1 道未答题").assertExists()
    }

    @Test
    fun retryWrongStartsFiniteSessionAndKeepsPartialRecord() = withRandomSummary { runtime ->
        click("重练这 1 道错题")
        ui.onNodeWithText("随机退出回归题").assertExists()
        ui.onNodeWithText("下一题").assertIsNotEnabled()
        assertSinglePartialRecord(runtime)
    }

    @Test
    fun fillUnansweredStartsFiniteSessionAndKeepsPartialRecord() = withRandomSummary { runtime ->
        click("补做 1 道未答题")
        ui.onNodeWithText("随机退出回归题").assertExists()
        ui.onNodeWithText("下一题").assertIsNotEnabled()
        assertSinglePartialRecord(runtime)
    }

    private fun withRandomSummary(block: (Runtime) -> Unit) = withRandomSession { runtime ->
        click("收藏")
        click("选项乙", substring = true)
        click("提交本题")
        click("下一题")
        ui.onNodeWithText("提交本题").assertExists()
        click("结束练习")
        click("保存并结束", scroll = false)
        ui.onNodeWithText("随机练习已结束", substring = true).assertExists()
        ui.runOnIdle { assertSinglePartialRecord(runtime) }
        block(runtime)
    }

    private fun assertSinglePartialRecord(runtime: Runtime) {
        assertEquals(1, runtime.study.records().size)
        assertEquals(1, runtime.study.records().single().total)
    }

    private fun click(label: String, substring: Boolean = false, scroll: Boolean = true) {
        val node = ui.onNode(hasText(label, substring = substring) and hasClickAction())
        if (scroll) node.performScrollTo()
        node.assertIsEnabled().performClick()
        ui.waitForIdle()
    }

    private fun withRandomSession(block: (Runtime) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val database = DatabaseFactory.create(driver)
        val catalog = QuestionBankStore(database)
        val study = StudyStore(database)
        catalog.replaceBank("random-exit", "随机退出测试库", "未分组", listOf(
            Question("only", question = "随机退出回归题", type = QuestionType.SINGLE,
                options = listOf(Option("A", "选项甲"), Option("B", "选项乙")), answer = listOf("A"))
        ))
        saveStudySetup(study, StudySetup(
            scope = "BANK:random-exit", types = setOf(QuestionType.SINGLE), mode = StudyMode.INSTANT, batchSize = "1"
        ), exam = false)
        study.setSetting("practice_auto_submit_enabled", "false")
        study.setSetting("practice_auto_next_enabled", "false")
        val runtime = Runtime(driver, catalog, study)
        var visible by mutableStateOf(true)
        try {
            ui.setContent {
                if (visible) MaterialTheme {
                    SharedStudyPage(catalog, study, SubmitExam(SqlStudyRepository(database)), unlimitedRandom = true)
                }
            }
            ui.waitUntil(5_000) { ui.onAllNodesWithText("已答 0 题").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("已答 0 题").assertExists()
            block(runtime)
        } finally {
            ui.runOnIdle { visible = false }
            ui.waitForIdle()
            driver.close()
        }
    }

    private data class Runtime(
        val driver: JdbcSqliteDriver,
        val catalog: QuestionBankStore,
        val study: StudyStore
    )
}
