package com.shiti.quiz.compose

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.shiti.quiz.compose.testing.performScrollToWithClock
import com.shiti.quiz.compose.platform.ImportDocument
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.DesktopDatabaseDriverFactory
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Real application composition and semantic input, backed by an isolated, on-disk SQLite file. */
class DesktopUiFlowTest {
    @get:Rule
    val ui = createComposeRule()

    private data class Runtime(val driver: SqlDriver, val database: QuizDatabase)
    private var runtime by mutableStateOf<Runtime?>(null)
    private var closeRequest by mutableStateOf(0)
    private var closeCompletions = 0

    @Test
    fun navigationShowsFourRequiredSections() = withApp { _, _ ->
        ui.onNodeWithText("刷题", substring = false).assertExists()
        ui.onNodeWithText("题库", substring = false).assertExists()
        ui.onNodeWithText("复习", substring = false).assertExists()
        ui.onNodeWithText("我的", substring = false).assertExists()
    }

    @Test
    fun emptyHomeOffersImportAndBackupBeforeStudy() = withApp { _, _ ->
        awaitNode(hasText("导入第一份题库") and hasClickAction())
        ui.onNodeWithText("导入第一份题库").assertIsDisplayed()
        ui.onNodeWithText("从备份恢复").assertIsDisplayed()
        ui.onNodeWithText("直接开始").assertDoesNotExist()
        click("导入第一份题库")
        awaitNode(hasText("选择题库或备份") and hasClickAction())
        navigate("刷题首页")
        click("从备份恢复")
        ui.onNodeWithText("选择备份并预览").assertIsDisplayed()
    }

    @Test
    fun choosingAnUnsupportedBackupWithdrawsThePreviousRestoreActions() = withApp { _, platform ->
        navigate("导入题库")
        platform.document = ImportDocument("有效备份.json", """{"banks":[]}""".toByteArray())
        click("选择题库或备份")
        lazyScrollTo(hasText("替换内容") and hasClickAction())
        ui.onNodeWithText("替换内容").assertIsEnabled()

        platform.document = ImportDocument("待核对.json", """{"name":"阅读题库","questions":[{
            "id":"reading","number":"7","type":"READING","question":"阅读材料",
            "subQuestions":[{"number":"2","type":"FUTURE_TYPE","question":"子题"}]}]}""".toByteArray())
        lazyScrollTo(hasText("选择题库或备份") and hasClickAction())
        click("选择题库或备份")
        awaitNode(hasText("FUTURE_TYPE", substring = true))
        ui.onNodeWithText("FUTURE_TYPE", substring = true).performScrollToWithClock(ui).assertIsDisplayed()
        val importList = ui.onAllNodes(hasScrollToIndexAction()).onFirst()
        importList.performScrollToIndex(2)
        repeat(2) {
            importList.performTouchInput { swipeUp() }
            settleUi()
        }
        ui.onNodeWithText("替换内容").assertDoesNotExist()
        ui.onNodeWithText("导入副本").assertDoesNotExist()
        ui.runOnIdle { assertTrue(QuestionBankStore(runtime!!.database).banks().isEmpty()) }
    }

    @Test
    fun directStartCyclesAndSavesOnlySubmittedAnswers() = withApp { root, platform ->
        importQuestions(platform, STANDARD_TEXT)
        navigate("刷题首页")
        clickScrolled("直接开始")
        awaitPracticeQuestion()
        repeat(5) { index ->
            answerCorrectPracticeQuestion()
            if (index < 4) {
                clickScrolled("下一题")
                awaitPracticeQuestion()
            }
        }
        clickScrolled("下一题")
        awaitPracticeQuestion()
        ui.onNodeWithText("已答 5 题").assertExists()
        ui.onNodeWithText("提交本题").assertIsNotEnabled()
        clickScrolled("结束练习")
        click("保存并结束")
        ui.onNodeWithText("随机练习已结束", substring = true).assertExists()
        restart(root)
        ui.runOnIdle {
            val record = StudyStore(runtime!!.database).records().single()
            assertEquals(5, record.total)
            assertEquals(5, record.correct)
            assertEquals(5, record.questionResults.size)
        }
    }

    @Test
    fun directStartWaitsForTheFirstQuestionWhileInitialIoIsDelayed() {
        val gate = InitialStudyReadGate()
        try {
            withApp(
                driverWrapper = { DelayedInitialStudyReadDriver(it, gate) },
                prepareDatabase = { database ->
                    // One possible first question makes the old absent-means-second branch
                    // fail deterministically instead of depending on the random draw.
                    QuestionBankStore(database).replaceBank("delayed-first", BANK_NAME, "未分组", listOf(
                        Question(id = "delayed-first-question", number = "1", type = QuestionType.SINGLE,
                            question = FIRST_STEM,
                            options = listOf(Option("A", "四(界面正确选项一)"), Option("B", "五(界面错误选项一)")),
                            answer = listOf("A"))
                    ))
                },
                testContent = { ReleaseInitialStudyReadOnClock(gate) }
            ) { root, _ ->
                awaitNode(hasText("直接开始") and hasClickAction())
                ui.runOnIdle { gate.arm(Thread.currentThread()) }
                clickScrolled("直接开始")
                ui.waitUntil(timeoutMillis = 5_000) {
                    ui.mainClock.advanceTimeByFrame()
                    gate.entered.count == 0L
                }
                ui.onNodeWithText("正在加载学习题库…").assertExists()
                ui.onAllNodesWithText(FIRST_STEM).assertCountEquals(0)
                ui.onAllNodesWithText(SECOND_STEM).assertCountEquals(0)
                assertFalse(gate.releasedByClock.get(), "Fixed settling must leave initial IO blocked")
                // Schedule release only after IO has demonstrably entered the gate. Slow
                // worker scheduling cannot consume the closed-gate selection window.
                ui.runOnIdle { gate.scheduleRelease(ui.mainClock.currentTime + 500) }
                assertTrue(ui.mainClock.currentTime < gate.releaseAtMillis!!)

                // Use the same readiness/selection path as the cycling test. For the RED
                // control, remove only its awaitPracticeQuestion(): the old branch chooses
                // the nonexistent second question before this gate opens.
                answerCorrectPracticeQuestion()
                assertTrue(gate.releasedByClock.get(), "Only the virtual-clock effect may release initial IO")
                assertTrue(gate.releasedAtMillis.get() >= gate.releaseAtMillis!!)
                ui.onNodeWithText("已答 1 题").assertExists()
                clickScrolled("结束练习")
                click("保存并结束")
                ui.onNodeWithText("随机练习已结束", substring = true).assertExists()
                restart(root)
                ui.runOnIdle {
                    val record = StudyStore(runtime!!.database).records().single()
                    assertEquals(1, record.total)
                    assertEquals(1, record.correct)
                    assertEquals(listOf("A"), record.questionResults.single().userAnswer)
                }
            }
        } finally {
            gate.cancelAndRelease()
        }
    }

    @Test
    fun homeContinueStartsAtTheSavedPositionAfterRestart() = withApp { root, platform ->
        importQuestions(platform, STANDARD_TEXT)
        navigate("按范围练")
        clickScrolled("随机抽题")
        click("顺序刷题")
        clickScrolled("开始即时练习")
        clickScrolled("四(界面正确选项一)")
        navigate("刷题首页")
        click("放弃并离开")
        restart(root)
        clickScrolled("继续上次")
        awaitPracticeQuestion()
        ui.onNodeWithText(SECOND_STEM).assertExists()
        ui.onAllNodesWithText("开始即时练习").assertCountEquals(0)
    }

    @Test
    fun navigationSavesPartialPracticeRecordBeforeLeaving() = withApp { _, platform ->
        importQuestions(platform, STANDARD_TEXT)
        navigate("按范围练")
        clickScrolled("开始即时练习")
        val first = ui.onAllNodesWithText(FIRST_STEM).fetchSemanticsNodes().isNotEmpty()
        clickScrolled(if (first) "四(界面正确选项一)" else "六(界面正确选项二)")
        navigate("刷题首页")
        click("放弃并离开")
        ui.runOnIdle {
            val records = StudyStore(runtime!!.database).records()
            assertEquals(1, records.size)
            assertEquals(1, records.single().total)
        }
        navigate("按范围练")
        clickScrolled("开始即时练习")
        ui.onAllNodesWithText("提交本题").assertCountEquals(1)
    }

    @Test
    fun submittedPracticeQuestionCannotBeQuickEditedInPlace() = withApp { _, platform ->
        importQuestions(platform, STANDARD_TEXT)
        ui.runOnIdle {
            StudyStore(runtime!!.database).apply {
                setSetting("practice_quick_edit_enabled", "true")
                setSetting("practice_auto_submit_enabled", "true")
            }
        }
        navigate("按范围练")
        clickScrolled("开始即时练习")
        ui.onNodeWithText("快速编辑", substring = false).assertExists()

        val first = ui.onAllNodesWithText(FIRST_STEM).fetchSemanticsNodes().isNotEmpty()
        clickScrolled(if (first) "五(界面错误选项一)" else "七(界面错误选项二)")
        ui.onNodeWithText("回答错误", substring = true).assertExists()
        ui.onNodeWithText("快速编辑", substring = false).assertDoesNotExist()
    }

    @Test
    fun closeRequestPersistsResultsBeforeNotifyingTheWindow() = withApp { _, platform ->
        importQuestions(platform, STANDARD_TEXT)
        navigate("按范围练")
        clickScrolled("开始即时练习")
        val first = ui.onAllNodesWithText(FIRST_STEM).fetchSemanticsNodes().isNotEmpty()
        clickScrolled(if (first) "四(界面正确选项一)" else "六(界面正确选项二)")
        ui.runOnIdle { closeRequest++ }
        settleUi()
        ui.runOnIdle {
            assertEquals(1, closeCompletions)
            assertEquals(1, StudyStore(runtime!!.database).records().single().total)
        }
    }

    @Test
    fun importPracticeExamAndRecordsSurviveDatabaseAndCompositionRestart() = withApp { root, platform ->
        importQuestions(platform, STANDARD_TEXT)
        ui.runOnIdle {
            val catalog = QuestionBankStore(runtime!!.database)
            assertEquals(BANK_NAME, catalog.banks().single().name)
            assertEquals(2, catalog.bankQuestions(catalog.banks().single().id).size)
        }

        navigate("按范围练")
        // Select the practice mode first so the lazy setup panel composes its numeric field.
        clickScrolled("随机抽题")
        // The outlined field exposes the label and editable value as separate semantics nodes.
        ui.onNode(hasSetTextAction(), useUnmergedTree = true).performTextReplacement("1")
        click("顺序刷题")
        clickScrolled("开始即时练习")
        ui.onNodeWithText(FIRST_STEM).assertExists()
        clickScrolled("收藏")
        // A single-choice answer uses the application's default automatic submission setting.
        clickScrolled("四(界面正确选项一)")
        ui.onNodeWithText("回答正确").assertExists()
        clickScrolled("完成并保存")
        click("确认保存")
        ui.onNodeWithText("1 / 1 题").assertExists()

        navigate("模拟考试")
        clickScrolled("开始考试")
        repeat(2) { index ->
            val first = ui.onAllNodesWithText(FIRST_STEM).fetchSemanticsNodes().isNotEmpty()
            // Exam order is randomized, so identify the displayed question through its UI.
            clickScrolled(if (first) "四(界面正确选项一)" else "七(界面错误选项二)")
            ui.onAllNodesWithText("参考答案：", substring = true).assertCountEquals(0)
            if (index == 0) clickScrolled("下一题")
        }
        clickScrolled("交卷")
        ui.onNodeWithText("确认交卷？").assertExists()
        click("确认保存")
        ui.onNodeWithText("1 / 2 题").assertExists()

        assertSavedLearningState()
        showExamRecord()
        lazyScrollTo(hasText(SECOND_STEM))
        ui.onNodeWithText(SECOND_STEM).assertIsDisplayed()
        lazyScrollTo(hasText("你的答案：B"))
        ui.onNodeWithText("你的答案：B").assertIsDisplayed()

        // Tear down the entire application before closing the connection. Neither remembered
        // Compose state nor an open driver may carry learning data across this boundary.
        restart(root)
        assertEquals(1, platform.importSelections)
        assertSavedLearningState()
        showExamRecord()
        lazyScrollTo(hasText("你的答案：B"))
        ui.onNodeWithText("你的答案：B").assertIsDisplayed()

        navigate("按范围练")
        awaitNode(hasText("开始即时练习") and hasClickAction())
        ui.onNodeWithText("上次进度 · 第 2 题", useUnmergedTree = true).performScrollToWithClock(ui)
        settleUi()
        ui.onNodeWithText("上次进度 · 第 2 题", useUnmergedTree = true).assertIsDisplayed()
        clickScrolled("开始即时练习")
        ui.onNodeWithText(SECOND_STEM).assertExists()
    }

    @Test
    fun homeFavoritesCardShowsAllFavoritesWithoutChangingRememberedWrongFilter() = withApp(
        prepareDatabase = { database ->
            val catalog = QuestionBankStore(database)
            val study = StudyStore(database)
            val first = Question(id = "favorite-a-question", number = "1", type = QuestionType.SINGLE,
                question = FIRST_STEM,
                options = listOf(Option("A", "四(界面正确选项一)"), Option("B", "五(界面错误选项一)")),
                answer = listOf("A"))
            val second = Question(id = "favorite-b-question", number = "2", type = QuestionType.SINGLE,
                question = SECOND_STEM,
                options = listOf(Option("A", "六(界面正确选项二)"), Option("B", "七(界面错误选项二)")),
                answer = listOf("A"))
            catalog.replaceBank("favorite-a", "收藏甲", "未分组", listOf(first))
            catalog.replaceBank("favorite-b", "收藏乙", "未分组", listOf(second))
            study.toggleFavorite(StudyQuestionRef("favorite-a", "收藏甲", "未分组", first))
            study.toggleFavorite(StudyQuestionRef("favorite-b", "收藏乙", "未分组", second))
            study.setSetting("remember_wrong_book_state", "true")
            study.setSetting("wrong_book_remembered_scope_key", "bank:favorite-a")
        }
    ) { _, _ ->
        clickScrolled("重点收藏")
        ui.onNodeWithText("收藏 · 2").assertExists()
        lazyScrollTo(hasText("筛选结果 2 题"))
        ui.onNodeWithText("筛选结果 2 题").assertIsDisplayed()
        lazyScrollTo(hasText(FIRST_STEM))
        ui.onNodeWithText(FIRST_STEM).assertIsDisplayed()
        lazyScrollTo(hasText(SECOND_STEM))
        ui.onNodeWithText(SECOND_STEM).assertIsDisplayed()
        ui.runOnIdle {
            assertEquals("bank:favorite-a", StudyStore(runtime!!.database).setting("wrong_book_remembered_scope_key"))
        }

        clickScrolled("错题 · 0")
        ui.runOnIdle {
            assertEquals("bank:favorite-a", StudyStore(runtime!!.database).setting("wrong_book_remembered_scope_key"))
        }

        navigate("错题本")
        ui.onNodeWithText("错题 · 0").assertExists()
    }

    @Test
    fun importAnomalyCanBeLocatedEditedRevalidatedAndSavedThroughUi() = withApp { _, platform ->
        readAndParse(platform, STANDARD_TEXT.replace("答案：A\n解析：第二题解析", "解析：第二题解析"))
        lazyScrollTo(hasText("只看异常题（1）"))
        click("只看异常题（1）")
        // This must exercise the actual warning's locate action and lazy-list index calculation.
        lazyScrollTo(hasText("定位题目"))
        ui.onAllNodesWithText("定位题目").onFirst().performSemanticsAction(SemanticsActions.OnClick) { it() }
        settleUi()
        val answer = hasSetTextAction() and hasText("参考答案（多项或多空用分号分隔）")
        lazyScrollTo(answer)
        ui.onNode(answer).performScrollToWithClock(ui).performTextReplacement("A")
        lazyScrollTo(hasText("确认保存"))
        ui.onNodeWithText("确认保存").assertIsEnabled()
        click("重新校验")
        ui.onNodeWithText("确认保存").assertIsEnabled()
        ui.onNodeWithText("只看异常题（0）").assertIsNotEnabled()
        click("确认保存")
        awaitNode(hasText(BANK_NAME) and !hasClickAction())
        ui.runOnIdle {
            val catalog = QuestionBankStore(runtime!!.database)
            val saved = catalog.bankQuestions(catalog.banks().single().id)
            // Filtering to anomalies must not drop the already-valid first question on save.
            assertEquals(listOf(FIRST_STEM, SECOND_STEM), saved.map { it.question })
            assertTrue(saved.all { it.answer == listOf("A") })
        }
    }

    @Test
    fun editedImportCanBeSavedWithoutASeparateRevalidationClick() = withApp { _, platform ->
        readAndParse(platform, STANDARD_TEXT.replace("答案：A\n解析：第二题解析", "解析：第二题解析"))
        lazyScrollTo(hasText("只看异常题（1）"))
        click("只看异常题（1）")
        val answer = hasSetTextAction() and hasText("参考答案（多项或多空用分号分隔）")
        lazyScrollTo(answer)
        ui.onNode(answer).performScrollToWithClock(ui).performTextReplacement("A")
        lazyScrollTo(hasText("确认保存"))
        ui.onNodeWithText("确认保存").assertIsEnabled()
        click("确认保存")
        awaitNode(hasText(BANK_NAME) and !hasClickAction())

        ui.runOnIdle {
            val catalog = QuestionBankStore(runtime!!.database)
            val saved = catalog.bankQuestions(catalog.banks().single().id)
            assertEquals(listOf(FIRST_STEM, SECOND_STEM), saved.map { it.question })
            assertTrue(saved.all { it.answer == listOf("A") })
        }
    }

    @Test
    fun saveSynchronouslyRevalidatesAndRequiresReviewBeforePersistingNewIssue() = withApp { _, platform ->
        val singleQuestion = """
            1. [单选题] $FIRST_STEM
            A. 四(界面正确选项一)
            B. 五(界面错误选项一)
            答案：A
            解析：第一题解析
        """.trimIndent()
        readAndParse(platform, singleQuestion, expectedQuestionCount = 1)
        val answer = hasSetTextAction() and hasText("参考答案（多项或多空用分号分隔）")
        lazyScrollTo(answer)
        ui.onNode(answer).performTextReplacement("Z")

        lazyScrollTo(hasText("确认保存"))
        click("确认保存")
        lazyScrollTo(hasText("答案选项不在当前题目选项范围内"))
        ui.onNodeWithText("答案选项不在当前题目选项范围内").assertIsDisplayed()
        ui.runOnIdle { assertTrue(QuestionBankStore(runtime!!.database).banks().isEmpty()) }

        // The second explicit save follows the visible review; prior errors are not a permanent block.
        click("确认保存")
        awaitNode(hasText(BANK_NAME) and !hasClickAction())
        ui.runOnIdle {
            val catalog = QuestionBankStore(runtime!!.database)
            assertEquals(listOf("Z"), catalog.bankQuestions(catalog.banks().single().id).first().answer)
        }
    }

    @Test
    fun preexistingSingleChoiceErrorDoesNotPermanentlyBlockExplicitSave() = withApp { _, platform ->
        val invalidSingleChoice = STANDARD_TEXT.replace(
            "答案：A\n解析：第一题解析",
            "答案：A；B\n解析：第一题解析"
        )
        readAndParse(platform, invalidSingleChoice)
        lazyScrollTo(hasText("单选题出现多个答案"))
        ui.onNodeWithText("单选题出现多个答案").assertIsDisplayed()

        // The save item may be disposed while the warning is in the lazy viewport.
        lazyScrollTo(hasText("确认保存"))
        clickScrolled("确认保存")
        awaitNode(hasText(BANK_NAME) and !hasClickAction())
        ui.runOnIdle {
            val catalog = QuestionBankStore(runtime!!.database)
            assertEquals(listOf("A", "B"), catalog.bankQuestions(catalog.banks().single().id).first().answer)
        }
    }

    @Test
    fun invalidObjectiveAnswerStaysVisibleForReview() = withApp { _, platform ->
        readAndParse(platform, STANDARD_TEXT.replace("答案：A\n解析：第二题解析", "解析：第二题解析"))
        lazyScrollTo(hasText("只看异常题（1）"))
        click("只看异常题（1）")
        val answer = hasSetTextAction() and hasText("参考答案（多项或多空用分号分隔）")
        lazyScrollTo(answer)
        ui.onNode(answer).performScrollToWithClock(ui).performTextReplacement("Z")
        // Publish the controlled text field update before reading its semantics.
        settleUi()
        ui.onNode(answer).assertTextContains("Z")
        lazyScrollTo(hasText("重新校验"))
        click("重新校验")
        lazyScrollTo(hasText("答案选项不在当前题目选项范围内"))
        ui.onNodeWithText("答案选项不在当前题目选项范围内").assertIsDisplayed()
        ui.runOnIdle { assertTrue(QuestionBankStore(runtime!!.database).banks().isEmpty()) }
    }

    private fun assertSavedLearningState() = ui.runOnIdle {
        val database = runtime!!.database
        val catalog = QuestionBankStore(database)
        val bank = catalog.banks().single()
        assertEquals(BANK_NAME, bank.name)
        val study = StudyStore(database)
        val practice = study.records().single { it.source == "练习" }
        assertEquals(1, practice.total)
        assertEquals(1, practice.correct)
        assertEquals(listOf("A"), practice.questionResults.single().userAnswer)
        val exam = study.records().single { it.source == "考试" }
        assertEquals(2, exam.total)
        assertEquals(1, exam.correct)
        assertEquals(50.0, exam.earnedScore)
        assertEquals(100.0, exam.totalScore)
        assertEquals(listOf("B"), exam.questionResults.single { it.question.question == SECOND_STEM }.userAnswer)
        assertEquals(2, study.records().size)
        assertEquals(SECOND_STEM, study.wrongEntries().single().question.question)
        assertEquals(FIRST_STEM, study.favorites().single().question.question)
        assertEquals(1, study.progress("ALL"))
    }

    private fun showExamRecord() {
        navigate("学习记录")
        ui.onNode(hasText("考试") and isSelectable()).performSemanticsAction(SemanticsActions.OnClick) { it() }
        settleUi()
        lazyScrollTo(hasText("逐题详情"))
        click("逐题详情")
        ui.onNodeWithText("记录详情").assertExists()
    }

    private fun importQuestions(platform: TestPlatform, text: String) {
        readAndParse(platform, text)
        lazyScrollTo(hasText("确认保存"))
        click("确认保存")
        awaitNode(hasText(BANK_NAME) and !hasClickAction())
    }

    private fun readAndParse(platform: TestPlatform, text: String, expectedQuestionCount: Int = 2) {
        platform.document = ImportDocument("$BANK_NAME.txt", text.toByteArray(Charsets.UTF_8))
        navigate("导入题库")
        click("选择题库或备份")
        awaitNode(hasText("已读取 0 张图片。"))
        lazyScrollTo(hasText("解析并核对"))
        click("解析并核对")
        awaitNode(hasText("识别 $expectedQuestionCount 道题。"))
    }

    private fun navigate(label: String) {
        // Navigation items expose selectable semantics. Scope to them to avoid page headings
        // and in-page shortcuts with the same visible label.
        ui.onNode(hasText(label) and isSelectable()).performScrollToWithClock(ui).performClick()
        settleUi()
    }

    private fun click(label: String) {
        val matcher = hasText(label) and hasClickAction()
        awaitNode(matcher)
        ui.onNode(matcher).assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) { it() }
        settleUi()
    }

    private fun clickScrolled(label: String) {
        val matcher = hasText(label) and hasClickAction()
        awaitNode(matcher)
        val node = ui.onNode(matcher)
        node.performScrollToWithClock(ui)
        settleUi()
        node.assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) { it() }
        settleUi()
    }

    private fun lazyScrollTo(matcher: SemanticsMatcher) {
        // With a manual clock, explicitly advance a frame before querying the resulting layout.
        val lists = ui.onAllNodes(hasScrollToIndexAction())
        val listCount = lists.fetchSemanticsNodes().size
        for (listIndex in 0 until listCount) {
            val list = lists[listIndex]
            for (index in 0..32) {
                try {
                    list.performSemanticsAction(SemanticsActions.ScrollToIndex) { it(index) }
                } catch (_: IllegalArgumentException) {
                    // This lazy container has fewer items; try the next independently scrolling list.
                    break
                } catch (_: AssertionError) {
                    // Compose also reports an out-of-range lazy index as a semantics assertion.
                    break
                }
                settleUi()
                val nodes = ui.onAllNodes(matcher).fetchSemanticsNodes()
                // Prefetched lazy children can themselves be placed inside an unplaced item.
                val placed = nodes.indexOfFirst { node ->
                    generateSequence(node) { it.parent }.all { it.layoutInfo.isPlaced }
                }
                if (placed >= 0) {
                    val viewport = list.fetchSemanticsNode().boundsInRoot
                    val delta = nodes[placed].positionInRoot.y - viewport.top - 16f
                    list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
                    settleUi()
                    try {
                        ui.onAllNodes(matcher)[placed].assertIsDisplayed()
                    } catch (error: AssertionError) {
                        throw AssertionError("Scroll delta=${delta} viewport=${viewport} before=${nodes[placed].positionInRoot}\\n${ui.onAllNodes(matcher)[placed].printToString()}\\n${list.printToString(maxDepth = 1)}", error)
                    }
                    return
                }
            }
        }
        throw AssertionError("No lazy-list item matches ${matcher.description}\\n${ui.onRoot().printToString()}")
    }

    private fun settleUi() {
        // A render flushes newly launched effects; subsequent frames run their scroll/layout work.
        repeat(3) { ui.mainClock.advanceTimeBy(500) }
        ui.waitForIdle()
    }

    private fun answerCorrectPracticeQuestion() {
        awaitPracticeQuestion()
        val first = ui.onAllNodesWithText(FIRST_STEM).fetchSemanticsNodes().isNotEmpty()
        clickScrolled(if (first) "四(界面正确选项一)" else "六(界面正确选项二)")
    }

    private fun awaitPracticeQuestion() {
        try {
            ui.waitUntil(timeoutMillis = 15_000) {
                ui.mainClock.advanceTimeByFrame()
                ui.onAllNodesWithText(FIRST_STEM, substring = false).fetchSemanticsNodes().isNotEmpty() ||
                    ui.onAllNodesWithText(SECOND_STEM, substring = false).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError("Waiting for either imported practice question\n${ui.onRoot().printToString()}", error)
        }
    }

    private fun awaitNode(matcher: SemanticsMatcher) {
        try {
            ui.waitUntil(timeoutMillis = 15_000) {
                ui.mainClock.advanceTimeByFrame()
                ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError("Waiting for ${matcher.description}\n${ui.onRoot().printToString()}", error)
        }
    }

    private fun open(root: File, driverWrapper: (SqlDriver) -> SqlDriver = { it }): Runtime {
        val driver = driverWrapper(DesktopDatabaseDriverFactory(File(root, "quiz.sqlite")).createDriver())
        return Runtime(driver, DatabaseFactory.create(driver))
    }

    private fun restart(root: File) {
        val previous = runtime!!
        ui.runOnIdle { runtime = null }
        settleUi()
        previous.driver.close()
        val reopened = open(root)
        ui.runOnIdle { runtime = reopened }
        settleUi()
    }

    private fun withApp(
        driverWrapper: (SqlDriver) -> SqlDriver = { it },
        prepareDatabase: (QuizDatabase) -> Unit = {},
        testContent: @Composable () -> Unit = {},
        action: (File, TestPlatform) -> Unit
    ) {
        closeRequest = 0; closeCompletions = 0
        val root = Files.createTempDirectory("shiti-compose-ui-").toFile()
        val platform = TestPlatform(root)
        runtime = open(root, driverWrapper)
        try {
            prepareDatabase(runtime!!.database)
            // Compose 1.6's dispatcher counts the application's recurring backup timer as
            // pending work. Advance frames explicitly instead of waiting for that timer to idle.
            ui.mainClock.autoAdvance = false
            ui.setContent {
                runtime?.let { current ->
                    testContent()
                    key(current) { ShitiSharedApp(database = current.database, platformServices = platform,
                        sessionCloseRequest = closeRequest, onSessionCloseCompleted = { closeCompletions++ }) }
                }
            }
            ui.mainClock.advanceTimeBy(500)
            action(root, platform)
        } finally {
            val current = runtime
            try {
                ui.runOnIdle { runtime = null }
                settleUi()
            } finally {
                try {
                    current?.driver?.close()
                } finally {
                    root.deleteRecursively()
                }
            }
        }
    }

    @Composable
    private fun ReleaseInitialStudyReadOnClock(gate: InitialStudyReadGate) {
        val releaseAt = gate.releaseAtMillis
        LaunchedEffect(releaseAt) {
            if (releaseAt != null && !gate.releasedByClock.get()) {
                delay((releaseAt - ui.mainClock.currentTime).coerceAtLeast(0L))
                gate.releaseFromClock(ui.mainClock.currentTime)
            }
        }
    }

    /** Holds the first study selectBanks read before JDBC; UI reads and later refreshes stay real. */
    private class InitialStudyReadGate {
        val entered = CountDownLatch(1)
        val releasedByClock = AtomicBoolean(false)
        val releasedAtMillis = AtomicLong(-1)
        var releaseAtMillis by mutableStateOf<Long?>(null)
            private set
        private val uiThread = AtomicReference<Thread?>()
        private val armed = AtomicBoolean(false)
        private val cancelled = AtomicBoolean(false)
        private val release = CountDownLatch(1)
        private val completed = CountDownLatch(1)

        fun arm(thread: Thread) {
            check(!cancelled.get() && releaseAtMillis == null) { "Initial read gate can only be armed once" }
            uiThread.set(thread)
            check(armed.compareAndSet(false, true))
        }

        fun scheduleRelease(releaseAt: Long) {
            check(entered.count == 0L && !cancelled.get() && releaseAtMillis == null)
            releaseAtMillis = releaseAt
        }

        fun <R> read(sql: String, query: () -> R): R {
            // SQLDelight expands SELECT * into explicit columns; match the stable FROM/ORDER BY.
            if (Thread.currentThread() === uiThread.get() ||
                !sql.contains("FROM question_bank ORDER BY name", ignoreCase = true)) return query()
            if (cancelled.get()) throw CancellationException("Initial study IO fixture disposed")
            if (!armed.compareAndSet(true, false)) return query()
            entered.countDown()
            try {
                assertTrue(release.await(15, TimeUnit.SECONDS), "Initial study IO gate was not released by virtual time")
                if (cancelled.get()) throw CancellationException("Initial study IO fixture disposed")
                assertTrue(releasedByClock.get(), "Initial study IO must not proceed after a cleanup-only release")
                return query()
            } finally {
                completed.countDown()
            }
        }

        fun releaseFromClock(now: Long) {
            check(entered.count == 0L) { "Virtual time reached the release point before study IO entered the gate" }
            check(!cancelled.get() && now >= checkNotNull(releaseAtMillis))
            releasedAtMillis.set(now)
            releasedByClock.set(true)
            release.countDown()
        }

        fun cancelAndRelease() {
            cancelled.set(true)
            release.countDown()
        }

        fun awaitCompletionIfEntered() {
            if (entered.count == 0L) {
                assertTrue(completed.await(5, TimeUnit.SECONDS), "Initial study IO did not stop before driver close")
            }
        }
    }

    private class DelayedInitialStudyReadDriver(
        private val delegate: SqlDriver,
        private val gate: InitialStudyReadGate
    ) : SqlDriver by delegate {
        override fun <R> executeQuery(
            identifier: Int?, sql: String, mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?
        ): QueryResult<R> = gate.read(sql) { delegate.executeQuery(identifier, sql, mapper, parameters, binders) }

        override fun close() {
            gate.cancelAndRelease()
            try {
                gate.awaitCompletionIfEntered()
            } finally {
                delegate.close()
            }
        }
    }

    /** Only native file selection is substituted; parsing, saving, scoring and navigation are real. */
    private class TestPlatform(root: File) : PlatformServices {
        override val assetRoot = File(root, "assets").apply { mkdirs() }
        var document: ImportDocument? = null
        var importSelections = 0
            private set
        private val settings = mutableMapOf<String, String>()
        private val secrets = mutableMapOf<String, String>()

        override fun chooseImportDocument(): ImportDocument? { importSelections++; return document }
        override fun choosePdfDocument(): ImportDocument? = error("Unexpected PDF picker")
        override fun saveDocument(suggestedName: String, bytes: ByteArray): Boolean = error("Unexpected export")
        override fun decodeImage(path: String): ImageBitmap? = null
        override fun saveImage(sourceName: String, order: Int, bytes: ByteArray): QuestionImage = error("Unexpected image")
        override fun loadSecret(key: String): String? = secrets[key]
        override fun saveSecret(key: String, value: String?) { if (value == null) secrets.remove(key) else secrets[key] = value }
        override fun loadSetting(key: String): String? = settings[key]
        override fun saveSetting(key: String, value: String?) { if (value == null) settings.remove(key) else settings[key] = value }
    }

    private companion object {
        const val BANK_NAME = "Compose界面验收题库"
        const val FIRST_STEM = "界面流程题一:2 + 2 等于多少?"
        const val SECOND_STEM = "界面流程题二:3 + 3 等于多少?"
        val STANDARD_TEXT = """
            1. [单选题] $FIRST_STEM
            A. 四(界面正确选项一)
            B. 五(界面错误选项一)
            答案：A
            解析：第一题解析

            2. [单选题] $SECOND_STEM
            A. 六(界面正确选项二)
            B. 七(界面错误选项二)
            答案：A
            解析：第二题解析
        """.trimIndent()
    }
}
