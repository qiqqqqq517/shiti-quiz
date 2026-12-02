package com.shiti.quiz.ui.screens

import android.app.Application
import android.net.Uri
import com.shiti.quiz.importer.assets.ExtractedImportImage
import com.shiti.quiz.importer.model.ImportDiagnostics
import com.shiti.quiz.importer.model.ImportResult
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class AndroidImportExportConfirmationRegressionTest {
    @Test
    fun exportResultAfterActivityRecreationStillWritesPendingBackup() = runBlocking {
        withDocumentPickerRuntime { runtime ->
            runtime.importFixtureBank("重建后导出")
            runtime.openScreen()
            runtime.click("导出全部")
            val picker = runtime.awaitPicker()
            assertEquals(IntentAction.CREATE_DOCUMENT, picker.intent.action)

            runtime.recreateScreen()

            val destination = Uri.parse("content://android-import-export-regression/backup.zip")
            val output = java.io.ByteArrayOutputStream()
            runtime.registerOutputStream(destination, output)
            runtime.deliverPickerResult(picker, destination)
            runtime.awaitUi("Activity 重建返回选择器后必须给出导出反馈") {
                runtime.renderedTexts().any { it.contains("已导出 ZIP 备份") }
            }
            assertTrue("重建后仍必须写出完整备份", output.size() > 0)
        }
    }

    @Test
    fun failedQuestionSelectionKeepsTheExistingDraftAndImageReferences() = runBlocking {
        withImportFileRuntime { runtime ->
            val oldImage = ExtractedImportImage("[[QIMG:old]]", QuestionImage(localPath = "/old.png"))
            val oldQuestion = Question(id = "old", type = QuestionType.SHORT, question = "旧草稿")
            runtime.openScreen { draft ->
                draft.rawText.value = "旧题目原文"
                draft.selectedFileName.value = "old.txt"
                draft.importedImages.value = listOf(oldImage)
                draft.importedImageAssignments.value = mapOf("[[QIMG:old]]" to 0)
                draft.importResult.value = ImportResult(listOf(oldQuestion), "fixture", emptyList(), ImportDiagnostics())
                draft.editableQuestions.value = listOf(oldQuestion)
            }
            runtime.click("选择题库文件")
            val picker = runtime.awaitPicker()
            val failedFile = runtime.registerFixture("new-broken.txt", "不会被读取", fail = true)
            runtime.deliverPickerResult(picker, failedFile)
            runtime.awaitText("文件无法读取")

            assertEquals("old.txt", runtime.activity.draft.selectedFileName.value)
            assertEquals("旧题目原文", runtime.activity.draft.rawText.value)
            assertEquals(listOf(oldImage), runtime.activity.draft.importedImages.value)
            assertEquals(listOf(oldQuestion), runtime.activity.draft.editableQuestions.value)
            assertTrue(runtime.activity.draft.isStatusWarn.value)
        }
    }

    @Test
    fun blankAnswerSelectionKeepsTheExistingAnswerDraftAndFilename() = runBlocking {
        withImportFileRuntime { runtime ->
            runtime.openScreen { draft ->
                draft.useDualImport.value = true
                draft.rawText.value = "旧题目"
                draft.answerText.value = "旧答案"
                draft.selectedFileName.value = "questions.txt"
                draft.selectedAnswerFileName.value = "answers.txt"
            }
            runtime.click("选择答案文件")
            val picker = runtime.awaitPicker()
            val blankFile = runtime.registerFixture("blank-answers.txt", "  \n\t")
            runtime.deliverPickerResult(picker, blankFile)
            runtime.awaitText("没有发现可用文本内容")

            assertEquals("answers.txt", runtime.activity.draft.selectedAnswerFileName.value)
            assertEquals("旧答案", runtime.activity.draft.answerText.value)
            assertEquals("questions.txt", runtime.activity.draft.selectedFileName.value)
            assertEquals("旧题目", runtime.activity.draft.rawText.value)
        }
    }

    @Test
    fun cancellingQuestionSelectionDoesNotDiscardTheExistingDraft() = runBlocking {
        withImportFileRuntime { runtime ->
            runtime.openScreen { draft ->
                draft.rawText.value = "取消前原文"
                draft.selectedFileName.value = "before.txt"
            }
            runtime.click("选择题库文件")
            val picker = runtime.awaitPicker()
            runtime.deliverPickerResult(picker, null)
            runtime.awaitUi("取消选择后页面必须保持可用") { runtime.renderedTexts().contains("选择题库文件") }

            assertEquals("before.txt", runtime.activity.draft.selectedFileName.value)
            assertEquals("取消前原文", runtime.activity.draft.rawText.value)
            assertFalse(runtime.activity.draft.isStatusWarn.value)
        }
    }

    @Test
    fun dualImportAllowsSelectingAnswersBeforeTheQuestionFile() = runBlocking {
        withImportFileRuntime { runtime ->
            runtime.openScreen { draft -> draft.useDualImport.value = true }
            runtime.click("选择答案文件")
            val picker = runtime.awaitPicker()
            val answerFile = runtime.registerFixture("answers-first.txt", "1. A")
            runtime.deliverPickerResult(picker, answerFile)
            runtime.awaitText("已读取答案文件：answers-first.txt")

            assertEquals("1. A", runtime.activity.draft.answerText.value)
            assertEquals("answers-first.txt", runtime.activity.draft.selectedAnswerFileName.value)
            assertTrue(runtime.activity.draft.rawText.value.isBlank())
            assertTrue(runtime.renderedTexts().contains("选择题库文件"))
        }
    }

    @Test
    fun dualImportCanReselectQuestionFileWithoutDiscardingAnswers() = runBlocking {
        withImportFileRuntime { runtime ->
            val oldQuestion = Question(id = "old", type = QuestionType.SHORT, question = "旧核对题目")
            runtime.openScreen { draft ->
                draft.useDualImport.value = true
                draft.rawText.value = "旧题目原文"
                draft.answerText.value = "1. A"
                draft.selectedFileName.value = "old-questions.txt"
                draft.selectedAnswerFileName.value = "answers.txt"
                draft.importResult.value = ImportResult(listOf(oldQuestion), "fixture", emptyList(), ImportDiagnostics())
                draft.editableQuestions.value = listOf(oldQuestion)
            }
            runtime.click("选择题库文件")
            val picker = runtime.awaitPicker()
            val newQuestions = runtime.registerFixture("new-questions.txt", "新题目原文")
            runtime.deliverPickerResult(picker, newQuestions)
            runtime.awaitText("已读取：new-questions.txt")

            assertEquals("new-questions.txt", runtime.activity.draft.selectedFileName.value)
            assertEquals("新题目原文", runtime.activity.draft.rawText.value)
            assertEquals("answers.txt", runtime.activity.draft.selectedAnswerFileName.value)
            assertEquals("1. A", runtime.activity.draft.answerText.value)
            assertTrue(runtime.activity.draft.useDualImport.value)
            assertTrue(runtime.activity.draft.editableQuestions.value.isEmpty())
            assertTrue(runtime.renderedTexts().contains("选择答案文件"))
        }
    }

    @Test
    fun cancellingQuestionReselectionInDualImportKeepsBothDrafts() = runBlocking {
        withImportFileRuntime { runtime ->
            runtime.openScreen { draft ->
                draft.useDualImport.value = true
                draft.rawText.value = "旧题目原文"
                draft.answerText.value = "旧答案原文"
                draft.selectedFileName.value = "questions.txt"
                draft.selectedAnswerFileName.value = "answers.txt"
            }
            runtime.click("选择题库文件")
            val picker = runtime.awaitPicker()
            runtime.deliverPickerResult(picker, null)
            runtime.awaitUi("取消重选后两个选择入口仍可用") {
                runtime.renderedTexts().containsAll(listOf("选择题库文件", "选择答案文件"))
            }

            assertEquals("questions.txt", runtime.activity.draft.selectedFileName.value)
            assertEquals("旧题目原文", runtime.activity.draft.rawText.value)
            assertEquals("answers.txt", runtime.activity.draft.selectedAnswerFileName.value)
            assertEquals("旧答案原文", runtime.activity.draft.answerText.value)
        }
    }

    @Test
    fun secondQuestionSelectionIsIgnoredWhileFirstReadIsInFlight() = runBlocking {
        withImportFileRuntime { runtime ->
            runtime.openScreen { draft ->
                draft.rawText.value = "原草稿"
                draft.selectedFileName.value = "before.txt"
            }
            val gate = CountDownLatch(1)
            runtime.click("选择题库文件")
            val firstPicker = runtime.awaitPicker()
            val firstFile = runtime.registerFixture("first.txt", "第一份题目", gate = gate)
            runtime.deliverPickerResult(firstPicker, firstFile)
            runtime.awaitText("正在读取")

            runtime.click("选择题库文件")
            runtime.awaitUi("读取未完成时再次选择不得启动第二个选择器") {
                runtime.activity.launchAttempts.size == 1
            }
            gate.countDown()
            runtime.awaitText("已读取：first.txt")

            assertEquals("first.txt", runtime.activity.draft.selectedFileName.value)
            assertEquals("第一份题目", runtime.activity.draft.rawText.value)
        }
    }
}

private object IntentAction {
    const val CREATE_DOCUMENT = "android.intent.action.CREATE_DOCUMENT"
}
