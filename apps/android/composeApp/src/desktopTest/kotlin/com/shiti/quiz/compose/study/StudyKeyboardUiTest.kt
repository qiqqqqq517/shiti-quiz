package com.shiti.quiz.compose.study

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.shiti.quiz.application.SubmitExam
import com.shiti.quiz.compose.ui.LocalShitiMotionEnabled
import com.shiti.quiz.data.SqlStudyRepository
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.testing.TestDatabase
import com.shiti.quiz.data.testing.withDatabase
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Exercises the real study page key handler and editor focus behavior with an isolated DB. */
@OptIn(ExperimentalTestApi::class)
class StudyKeyboardUiTest {
    @get:Rule val ui = createComposeRule()

    @Test
    fun numberAndLetterKeysGradeLikeClicksAndArrowNavigationResetsScrollWithoutMotion() = withStudy(
        questions = listOf(
            single("keyboard-number", longStem = true, answer = "A", label = "数字快捷键题"),
            single("keyboard-letter", answer = "B", label = "字母快捷键题"),
            single("keyboard-click", answer = "B", label = "鼠标点击题")
        )
    ) {
        ui.onNodeWithText("第 1 / 3 题").assertExists()

        // The configured result gate blocks navigation until the current answer is committed.
        sendPageKey(Key.DirectionRight)
        ui.onNodeWithText("第 1 / 3 题").assertExists()

        sendPageKey(Key.One)
        awaitText("回答正确")
        ui.onNodeWithText("参考答案：A").assertExists()

        // Scroll through the long item, then verify keyboard navigation returns to the top.
        ui.onNodeWithText("下一题").performScrollTo()
        settleUi()
        assertTrue(scrollPosition() > 0f, "the long question should leave the page scrolled")
        sendPageKey(Key.DirectionRight)
        awaitText("字母快捷键题")
        ui.waitUntil(timeoutMillis = 5_000) { scrollPosition() == 0f }
        ui.onNodeWithText("第 2 / 3 题").assertExists()

        sendPageKey(Key.A)
        awaitText("回答错误")
        ui.onNodeWithText("参考答案：B").assertExists()

        clickScrolled("下一题")
        awaitText("鼠标点击题")
        val clickedOption = ui.onNode(hasClickAction() and hasText("点击路径 B", substring = true))
        clickedOption.performScrollTo()
        settleUi()
        clickedOption.performClick()
        settleUi()
        awaitText("回答正确")
        ui.onNodeWithText("参考答案：B").assertExists()
    }

    @Test
    fun enterActivatesTheFocusedFavoriteButtonWithoutSubmittingAnAnswer() = withStudy(
        questions = listOf(Question(
            id = "keyboard-focused-button", type = QuestionType.MULTIPLE, question = "按钮焦点多选题",
            options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A", "B")
        ))
    ) { ctx ->
        sendPageKey(Key.A)
        ui.onNodeWithText("回答错误").assertDoesNotExist()
        val favorite = ui.onNodeWithText("收藏", substring = false)
        favorite.performScrollTo()
        settleUi()
        favorite.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus) { it() }
        favorite.assertIsFocused()
        favorite.performKeyInput { pressKey(Key.Enter) }
        settleUi()

        ui.onNodeWithText("回答错误", substring = true).assertDoesNotExist()
        ui.runOnIdle {
            assertTrue(ctx.study.favoriteKeys().contains("keyboard-bank" to "keyboard-focused-button"))
            assertTrue(ctx.study.wrongEntries().isEmpty())
        }
        ui.onNodeWithText("提交本题").assertExists().assertIsEnabled()
    }

    @Test
    fun focusedBlankAndShortInputsKeepArrowsLettersAndEnterLocal() = withStudy(
        questions = listOf(
            Question(id = "keyboard-blank", type = QuestionType.BLANK, question = "文本填空焦点题", answer = listOf("答案")),
            Question(id = "keyboard-short", type = QuestionType.SHORT, question = "简答焦点题", answer = listOf("参考答案")),
            single("keyboard-after-text", answer = "A", label = "文本题后的单选题")
        ),
        requireResult = false
    ) { ctx ->
        focusInputAndSendTextKeys()
        ui.onNodeWithText("第 1 / 3 题").assertExists()
        ui.onNodeWithText("文本填空焦点题").assertExists()
        ui.onNodeWithText("提交本题").performScrollTo().assertExists()
        ui.onNodeWithText("回答正确").assertDoesNotExist()
        ui.runOnIdle { assertEquals(0, ctx.study.records().size) }

        clickScrolled("下一题")
        awaitText("简答焦点题")
        focusInputAndSendTextKeys()
        ui.onNodeWithText("第 2 / 3 题").assertExists()
        ui.onNodeWithText("简答焦点题").assertExists()
        ui.onNodeWithText("提交本题").performScrollTo().assertExists()
        ui.onNodeWithText("回答正确").assertDoesNotExist()
        ui.runOnIdle { assertEquals(0, ctx.study.records().size) }
    }

    @Test
    fun escapeClosesAnswerSheetWithoutSubmitting() = withStudy(
        questions = listOf(single("sheet-one", answer = "A", label = "答题卡题一"), single("sheet-two", answer = "B", label = "答题卡题二"))
    ) { ctx ->
        clickScrolled("答题卡")
        awaitText("答题卡 · 0/2")
        sendPageKey(Key.Escape)
        ui.waitUntil(timeoutMillis = 5_000) {
            ui.onAllNodesWithText("答题卡 · 0/2").fetchSemanticsNodes().isEmpty()
        }
        ui.onNodeWithText("答题卡题一").assertExists()
        ui.runOnIdle { assertEquals(0, ctx.study.records().size) }
    }

    @Test
    fun escapeDismissesExamConfirmationInsteadOfSubmitting() = withStudy(
        questions = listOf(single("exam-one", answer = "A", label = "交卷确认题一"), single("exam-two", answer = "B", label = "交卷确认题二")),
        exam = true
    ) { ctx ->
        clickScrolled("交卷")
        awaitText("确认交卷？")
        sendPageKey(Key.Escape)
        ui.waitUntil(timeoutMillis = 5_000) {
            ui.onAllNodesWithText("确认交卷？").fetchSemanticsNodes().isEmpty()
        }
        ui.onNodeWithText("第 1 / 2 题").assertExists()
        ui.onNodeWithText("交卷确认题", substring = true).assertExists()
        ui.onNodeWithText("所有题目在交卷后统一判分").assertExists()
        ui.runOnIdle { assertEquals(0, ctx.study.records().size) }
    }

    private fun clickScrolled(text: String) {
        val node = ui.onNodeWithText(text)
        node.performScrollTo()
        settleUi()
        node.assertIsEnabled().performClick()
        settleUi()
    }

    private fun focusInputAndSendTextKeys() {
        val input = ui.onNode(hasSetTextAction())
        input.performScrollTo()
        settleUi()
        input.performClick()
        input.performKeyInput {
            pressKey(Key.DirectionLeft)
            pressKey(Key.DirectionRight)
            pressKey(Key.A)
            pressKey(Key.Enter)
        }
        settleUi()
    }

    private fun sendPageKey(key: Key) {
        ui.onNodeWithTag("study_page").performKeyInput {
            pressKey(key)
        }
        settleUi()
    }

    private fun scrollPosition(): Float = ui.onNode(hasScrollAction())
        .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun settleUi() {
        repeat(3) { ui.mainClock.advanceTimeBy(32) }
        ui.waitForIdle()
    }

    private fun awaitText(text: String) {
        ui.waitUntil(timeoutMillis = 10_000) {
            ui.mainClock.advanceTimeByFrame()
            ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun withStudy(
        questions: List<Question>,
        exam: Boolean = false,
        requireResult: Boolean = true,
        block: (TestDatabase) -> Unit
    ) = withDatabase { ctx ->
        ctx.catalog.replaceBank("keyboard-bank", "键盘交互测试库", "未分组", questions)
        ctx.study.setSetting("practice_auto_submit_enabled", "true")
        ctx.study.setSetting("practice_next_requires_result", requireResult.toString())
        val launch = StudyLaunch(
            refs = questions.map { StudyQuestionRef("keyboard-bank", "键盘交互测试库", question = it) },
            label = "键盘交互测试"
        )
        var visible by mutableStateOf(true)
        try {
            // The exam countdown is recurring work; mirror the application's manual-clock harness.
            ui.mainClock.autoAdvance = false
            ui.setContent {
                if (visible) CompositionLocalProvider(LocalShitiMotionEnabled provides false) {
                    MaterialTheme {
                        SharedStudyPage(
                            catalog = ctx.catalog,
                            store = ctx.study,
                            submitExam = SubmitExam(SqlStudyRepository(ctx.database)),
                            exam = exam,
                            launch = launch
                        )
                    }
                }
            }
            val startLabel = if (exam) "开始考试" else "开始即时练习"
            ui.waitUntil(timeoutMillis = 10_000) {
                ui.mainClock.advanceTimeByFrame()
                ui.onAllNodesWithText(startLabel).fetchSemanticsNodes().isNotEmpty()
            }
            val start = ui.onNodeWithText(startLabel)
            start.performScrollTo()
            settleUi()
            start.assertIsEnabled().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) { it() }
            settleUi()
            awaitText(if (exam) "所有题目在交卷后统一判分" else questions.first().question.lines().first())
            ui.waitUntil(timeoutMillis = 10_000) {
                ui.onAllNodes(hasText("第 1 /", substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
            block(ctx)
        } finally {
            ui.runOnIdle { visible = false }
            settleUi()
        }
    }

    private fun single(
        id: String,
        answer: String,
        label: String,
        longStem: Boolean = false
    ): Question {
        val stem = if (longStem) buildString {
            append(label)
            repeat(36) { append("\n这是用于验证切题后回顶的长题干内容 " + (it + 1) + "。") }
        } else label
        return Question(
            id = id,
            type = QuestionType.SINGLE,
            question = stem,
            options = listOf(Option("A", "键盘选项 A"), Option("B", if (label == "鼠标点击题") "点击路径 B" else "键盘选项 B")),
            answer = listOf(answer)
        )
    }
}
