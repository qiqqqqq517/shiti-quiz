package com.shiti.quiz.compose.study

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.shiti.quiz.application.SubmitExam
import com.shiti.quiz.data.SqlStudyRepository
import com.shiti.quiz.data.testing.withDatabase
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

/** Exercises the rendered unlimited-practice controls, not only their session helpers. */
class UnlimitedPracticeUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun batchNavigationStopsAtTheCurrentGroupBoundary() = withUnlimited(StudyMode.BATCH) {
        click("下一题")
        ui.onNodeWithText("下一题").assertIsNotEnabled()
    }

    @Test fun submittedBatchStartsAnotherFullGroupAndKeepsCommittedCount() = withUnlimited(StudyMode.BATCH) {
        click("选项甲", substring = true)
        click("下一题")
        click("选项甲", substring = true)
        ui.onNodeWithText("已答 0 题").assertExists()
        click("提交本组")
        ui.onNodeWithText("已答 2 题").assertExists()
        click("下一组")
        ui.onNodeWithText("本组 3–4 题").assertExists()
        ui.onNodeWithText("已答 2 题").assertExists()
        click("下一题")
        ui.onNodeWithText("下一题").assertIsNotEnabled()
    }

    @Test fun answerSheetCountsCommittedResultsInsteadOfUnsubmittedDrafts() = withUnlimited(StudyMode.INSTANT) {
        click("选项甲", substring = true)
        ui.onNodeWithText("已答 0 题").assertExists()
        click("答题卡")
        ui.onNodeWithText("答题卡 · 已答 0 题").assertExists()
    }

    @Test fun randomExitRequiresConfirmationAndSavesOnlySubmittedAnswers() = withUnlimited(StudyMode.INSTANT, expectedRecords = 1) {
        click("结束练习")
        ui.onNodeWithText("结束随机练习？").assertExists()
        click("返回作答", scroll = false)
        ui.onNodeWithText("无限练习测试题").assertExists()
        click("选项甲", substring = true)
        click("提交本题")
        click("结束练习")
        ui.onNodeWithText("已提交 1 题", substring = true).assertExists()
        click("保存并结束", scroll = false)
        ui.onNodeWithText("随机练习已结束", substring = true).assertExists()
        click("返回刷题")
        ui.onNodeWithText("开始即时练习").assertExists()
    }

    private fun click(label: String, substring: Boolean = false, scroll: Boolean = true) {
        val node = ui.onNode(hasText(label, substring = substring) and hasClickAction())
        if (scroll) node.performScrollTo()
        ui.waitForIdle()
        node.assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) { it() }
        ui.waitForIdle()
    }

    private fun withUnlimited(mode: StudyMode, expectedRecords: Int = 0, block: () -> Unit) = withDatabase { ctx ->
        val question = Question(id = "same", type = QuestionType.SINGLE, question = "无限练习测试题",
            options = listOf(Option("A", "选项甲"), Option("B", "选项乙")), answer = listOf("A"))
        ctx.catalog.replaceBank("unlimited", "随机题库", "未分组", listOf(question))
        ctx.study.setSetting("practice_auto_submit_enabled", "false")
        saveStudySetup(ctx.study, StudySetup("BANK:unlimited", setOf(QuestionType.SINGLE), mode, batchSize = "2"), exam = false)
        var visible by mutableStateOf(true)
        try {
            ui.setContent {
                if (visible) MaterialTheme {
                    SharedStudyPage(ctx.catalog, ctx.study, SubmitExam(SqlStudyRepository(ctx.database)), unlimitedRandom = true)
                }
            }
            ui.waitUntil(5_000) { ui.onAllNodesWithText("已答 0 题").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("已答 0 题").assertExists()
            block()
            ui.runOnIdle {
                assertEquals(expectedRecords, ctx.study.records().size)
                if (expectedRecords > 0) assertEquals(1, ctx.study.records().single().total)
            }
        } finally {
            ui.runOnIdle { visible = false }
            ui.waitForIdle()
        }
    }
}
