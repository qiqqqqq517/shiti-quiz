package com.shiti.quiz.compose

import app.cash.sqldelight.db.SqlDriver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.shiti.quiz.compose.platform.ImportDocument
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.DesktopDatabaseDriverFactory
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.QuestionImage
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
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
    fun directStartCyclesAndSavesOnlySubmittedAnswers() = withApp { root, platform ->
        importQuestions(platform, STANDARD_TEXT)
        navigate("刷题首页")
        clickScrolled("直接开始")
        repeat(5) { index ->
            val first = ui.onAllNodesWithText(FIRST_STEM).fetchSemanticsNodes().isNotEmpty()
            clickScrolled(if (first) "四(界面正确选项一)" else "六(界面正确选项二)")
            if (index < 4) clickScrolled("下一题")
        }
        clickScrolled("结束练习")
        click("保存并结束")
        ui.onNodeWithText("随机练习已结束", substring = true).assertExists()
        restart(root)
        ui.runOnIdle {
            val record = StudyStore(runtime!!.database).records().single()
            assertEquals(5, record.total)
            assertEquals(5, record.correct)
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
        ui.onNodeWithText("本次题数").performScrollTo().performTextReplacement("1")
        clickScrolled("随机抽题")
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
        ui.onNodeWithText("上次进度 · 第 2 题").performScrollTo()
        settleUi()
        ui.onNodeWithText("上次进度 · 第 2 题").assertIsDisplayed()
        clickScrolled("开始即时练习")
        ui.onNodeWithText(SECOND_STEM).assertExists()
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
        ui.onNode(answer).performScrollTo().performTextReplacement("A")
        lazyScrollTo(hasText("确认保存"))
        ui.onNodeWithText("确认保存").assertIsNotEnabled()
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

    private fun readAndParse(platform: TestPlatform, text: String) {
        platform.document = ImportDocument("$BANK_NAME.txt", text.toByteArray(Charsets.UTF_8))
        navigate("导入题库")
        click("选择题库或备份")
        awaitNode(hasText("已读取 0 张图片。"))
        lazyScrollTo(hasText("解析并核对"))
        click("解析并核对")
        awaitNode(hasText("识别 2 道题。"))
    }

    private fun navigate(label: String) {
        // Navigation items expose selectable semantics. Scope to them to avoid page headings
        // and in-page shortcuts with the same visible label.
        ui.onNode(hasText(label) and isSelectable()).performScrollTo().performClick()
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
        node.performScrollTo()
        settleUi()
        node.assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) { it() }
        settleUi()
    }

    private fun lazyScrollTo(matcher: SemanticsMatcher) {
        // The built-in helper queries layout immediately after each asynchronous scroll.
        // With a manual clock, explicitly advance a frame before asking for that layout.
        val list = ui.onNode(hasScrollToIndexAction())
        for (index in 0..32) {
            list.performSemanticsAction(SemanticsActions.ScrollToIndex) { it(index) }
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
                    throw AssertionError("Scroll delta=$delta viewport=$viewport before=${nodes[placed].positionInRoot}\n${ui.onAllNodes(matcher)[placed].printToString()}\n${list.printToString(maxDepth = 1)}", error)
                }
                return
            }
        }
        throw AssertionError("No lazy-list item matches ${matcher.description}\n${ui.onRoot().printToString()}")
    }

    private fun settleUi() {
        // A render flushes newly launched effects; subsequent frames run their scroll/layout work.
        repeat(3) { ui.mainClock.advanceTimeBy(500) }
        ui.waitForIdle()
    }

    private fun awaitNode(matcher: SemanticsMatcher) {
        try {
            ui.waitUntil(timeoutMillis = 15_000) {
                ui.mainClock.advanceTimeByFrame()
                ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (error: ComposeTimeoutException) {
            throw AssertionError("Waiting for $matcher\n${ui.onRoot().printToString()}", error)
        }
    }

    private fun open(root: File): Runtime {
        val driver = DesktopDatabaseDriverFactory(File(root, "quiz.sqlite")).createDriver()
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

    private fun withApp(action: (File, TestPlatform) -> Unit) {
        closeRequest = 0; closeCompletions = 0
        val root = Files.createTempDirectory("shiti-compose-ui-").toFile()
        val platform = TestPlatform(root)
        runtime = open(root)
        try {
            // Compose 1.6's dispatcher counts the application's recurring backup timer as
            // pending work. Advance frames explicitly instead of waiting for that timer to idle.
            ui.mainClock.autoAdvance = false
            ui.setContent {
                runtime?.let { current ->
                    key(current) { ShitiSharedApp(database = current.database, platformServices = platform,
                        sessionCloseRequest = closeRequest, onSessionCloseCompleted = { closeCompletions++ }) }
                }
            }
            ui.mainClock.advanceTimeBy(500)
            action(root, platform)
        } finally {
            val current = runtime
            ui.runOnIdle { runtime = null }
            settleUi()
            current?.driver?.close()
            root.deleteRecursively()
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
