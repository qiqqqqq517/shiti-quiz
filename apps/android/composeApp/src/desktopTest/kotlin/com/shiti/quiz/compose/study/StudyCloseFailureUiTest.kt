package com.shiti.quiz.compose.study

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.shiti.quiz.application.SubmitExam
import com.shiti.quiz.compose.media.LocalQuestionInkDraft
import com.shiti.quiz.compose.media.QuestionInkDraft
import com.shiti.quiz.data.SqlStudyRepository
import com.shiti.quiz.data.testing.withDatabase
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class StudyCloseFailureUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun aConflictingInkSaveKeepsTheSessionAndShowsAnActionableCloseFailure() = withDatabase { ctx ->
        val database = ctx.database
        val catalog = ctx.catalog
        val question = Question(id = "close-question", question = "关闭失败测试题", type = QuestionType.SINGLE,
            options = listOf(Option("A", "选项甲"), Option("B", "选项乙")), answer = listOf("A"))
        catalog.replaceBank("close-bank", "测试库", "未分组", listOf(question))
        var closeRequest by mutableIntStateOf(0)
        var visible by mutableStateOf(true)
        var completed = 0
        var inkDraft: QuestionInkDraft? = null
        try {
            ui.setContent {
                if (visible) MaterialTheme {
                    SharedStudyPage(ctx.catalog, ctx.study, SubmitExam(SqlStudyRepository(database)), initialBankId = "close-bank", sessionCloseRequest = closeRequest,
                        onSessionCloseCompleted = { completed++ }, questionMedia = { _, _ ->
                            val current = LocalQuestionInkDraft.current
                            SideEffect { inkDraft = current }
                        })
                }
            }
            ui.waitUntil(5_000) { ui.onAllNodesWithText("开始即时练习").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("开始即时练习").performScrollTo().performClick()
            ui.waitForIdle()
            ui.runOnIdle {
                val draft = assertNotNull(inkDraft)
                assertTrue(draft.begin("scratch", 10f, 10f, 100f, 100f, 1f))
                draft.finish()
                catalog.replaceBank("close-bank", "测试库", "未分组", listOf(question.copy(question = "外部修改后的题目")))
                closeRequest++
            }
            ui.waitUntil(5_000) { ui.onAllNodesWithText("保存未完成，尚未退出").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("保存未完成，尚未退出").assertExists()
            ui.runOnIdle {
                assertEquals(0, completed)
                assertTrue(assertNotNull(inkDraft).dirty)
                assertEquals("外部修改后的题目", catalog.bankQuestions("close-bank").single().question)
            }
            ui.onNodeWithText("返回学习").performClick()
            ui.onNodeWithText("关闭失败测试题").assertExists()
        } finally {
            ui.runOnIdle { visible = false }
            ui.waitForIdle()
        }
    }
}
