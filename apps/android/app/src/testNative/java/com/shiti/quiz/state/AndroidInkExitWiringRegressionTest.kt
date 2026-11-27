package com.shiti.quiz.state

import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.ui.components.QuestionInkController
import com.shiti.quiz.ui.components.QuestionInkDraftControllers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 诊断源码中的退出调用顺序；不启动 Compose、不操作真实用户数据。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AndroidInkExitWiringRegressionTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val firstInk = listOf(InkStroke(points = listOf(InkPoint(0.1f, 1f))))
    private val secondInk = listOf(InkStroke(points = listOf(InkPoint(0.7f, 8f))))

    @Before fun setUp() { QuizRepository.resetForTesting(); QuestionInkDraftControllers.clearForTesting() }
    @After fun tearDown() { QuizRepository.resetForTesting(); QuestionInkDraftControllers.clearForTesting() }

    @Test fun endingGroupPracticeMustFlushInkIntoTheOriginalBank() {
        val first = question("甲库题目", firstInk)
        val second = question("乙库题目", secondInk)
        seed(first, second)
        assertTrue(QuizRepository.setPracticeGroupScope(context, "同组"))
        assertTrue(QuizRepository.startPracticeSession(2, setOf(QuestionType.SINGLE), randomize = false))
        QuizRepository.nextQuestion()
        val capturedQuestion = QuizRepository.currentPracticeQuestion()!!
        assertEquals("乙库题目", capturedQuestion.question)
        val controller = QuestionInkController(capturedQuestion.inkStrokes) {
            QuizRepository.saveQuestionInkAnnotations(capturedQuestion, it, fromExam = false)
        }
        controller.clear()

        // PracticeExitConfirmDialog 先调用 endPracticeSession，随后 onDispose 才 flush。
        QuizRepository.endPracticeSession()
        assertTrue(controller.flush())

        assertEquals("退出乙库题目不应擦除甲库同 ID 题目的笔迹", firstInk, bankQuestion("one").inkStrokes)
        assertTrue("乙库题目的清空笔迹应已保存", bankQuestion("two").inkStrokes.isEmpty())
    }

    @Test fun exitingAnExamMustFlushTheLastInkBeforeClearingItsSource() {
        val first = question("甲库题目", firstInk)
        seed(first)
        assertTrue(QuizRepository.setPracticeBankScope(context, "one"))
        assertTrue(QuizRepository.startExam(1, 1))
        val capturedQuestion = QuizRepository.currentExamQuestion()!!
        val controller = QuestionInkController(capturedQuestion.inkStrokes) {
            QuizRepository.saveQuestionInkAnnotations(capturedQuestion, it, fromExam = true)
        }
        controller.clear()

        // ConfirmExitExamDialog 先 resetExam，随后页面销毁触发旧控制器 flush。
        QuizRepository.resetExam()

        assertTrue("退出考试时仍应能保存最后一笔修改", controller.flush())
        assertTrue(bankQuestion("one").inkStrokes.isEmpty())
    }

    @Test fun settlingAnExamMustIncludeTheLatestUnflushedInkInItsRecord() {
        val first = question("甲库题目", firstInk)
        seed(first)
        assertTrue(QuizRepository.setPracticeBankScope(context, "one"))
        assertTrue(QuizRepository.startExam(1, 1))
        val capturedQuestion = QuizRepository.currentExamQuestion()!!
        val controller = QuestionInkController(capturedQuestion.inkStrokes) {
            QuizRepository.saveQuestionInkAnnotations(capturedQuestion, it, fromExam = true)
        }
        controller.clear()

        // 立即交卷回调直接 submitExam；controller 要到题目组件退出时才 flush。
        QuizRepository.submitExam()
        assertTrue(controller.flush())

        assertTrue("学习记录应包含交卷时的最终笔迹", QuizRepository.studyRecords.single().questionResults.single().question.inkStrokes.isEmpty())
    }

    @Test fun explicitSourceStillWritesTheOriginalBankAfterItsSessionHasEnded() {
        seed(question("甲库题目", firstInk), question("乙库题目", secondInk))
        assertTrue(QuizRepository.setPracticeGroupScope(context, "同组"))
        assertTrue(QuizRepository.startPracticeSession(2, setOf(QuestionType.SINGLE), randomize = false))
        QuizRepository.nextQuestion()
        val captured = QuizRepository.currentPracticeQuestion()!!
        val bankId = QuizRepository.currentPracticeSourceBank()!!.id
        assertTrue(QuizRepository.endPracticeSession())
        assertTrue(QuizRepository.saveQuestionInkAnnotations(bankId, captured, emptyList()))
        assertEquals(firstInk, bankQuestion("one").inkStrokes)
        assertTrue(bankQuestion("two").inkStrokes.isEmpty())
    }

    @Test fun failedExitRetainsBothTheSessionAndTheSameRetryableDraft() {
        seed(question("甲库题目", firstInk))
        assertTrue(QuizRepository.setPracticeBankScope(context, "one"))
        assertTrue(QuizRepository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        val captured = QuizRepository.currentPracticeQuestion()!!
        var allowSave = false
        val controller = QuestionInkDraftControllers.obtain("fixture", captured.inkStrokes) { strokes ->
            allowSave && QuizRepository.saveQuestionInkAnnotations("one", captured, strokes)
        }
        controller.clear()
        assertFalse(QuizRepository.endPracticeSession())
        assertEquals(captured.id, QuizRepository.currentPracticeQuestion()?.id)
        QuestionInkDraftControllers.release("fixture", controller)
        val reopened = QuestionInkDraftControllers.obtain("fixture", captured.inkStrokes) { strokes ->
            allowSave && QuizRepository.saveQuestionInkAnnotations("one", captured, strokes)
        }
        assertSame(controller, reopened)
        assertTrue(reopened.dirty)
        assertTrue(reopened.strokes.isEmpty())
        allowSave = true
        assertTrue(QuizRepository.endPracticeSession())
        assertTrue(bankQuestion("one").inkStrokes.isEmpty())
        assertFalse(reopened.dirty)
    }

    @Test fun replacingPracticeRefreshesCollectionSnapshotsAfterPendingInkIsSaved() {
        seed(question("甲库题目", firstInk))
        assertTrue(QuizRepository.setPracticeBankScope(context, "one"))
        assertTrue(QuizRepository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        val captured = QuizRepository.currentPracticeQuestion()!!
        QuizRepository.favoriteQuestions += FavoriteQuestionEntry("one", "甲库", captured, 1L)
        val controller = QuestionInkController(captured.inkStrokes) { strokes ->
            QuizRepository.saveQuestionInkAnnotations("one", captured, strokes)
        }
        controller.clear()
        assertTrue(QuizRepository.startFavoritePractice())
        assertTrue("收藏入口捕获的旧快照应在flush后刷新", QuizRepository.currentPracticeQuestion()!!.inkStrokes.isEmpty())
    }

    @Test fun startingAnExamRefreshesTheQuestionSnapshotAfterPendingPracticeInkIsSaved() {
        seed(question("甲库题目", firstInk))
        assertTrue(QuizRepository.setPracticeBankScope(context, "one"))
        assertTrue(QuizRepository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        val captured = QuizRepository.currentPracticeQuestion()!!
        val controller = QuestionInkController(captured.inkStrokes, "one", captured.id) { strokes ->
            QuizRepository.saveQuestionInkAnnotations("one", captured, strokes)
        }
        controller.clear()
        assertTrue(QuizRepository.startExam(1, 1))
        assertTrue("考试组卷捕获的旧快照应在flush后刷新", QuizRepository.currentExamQuestion()!!.inkStrokes.isEmpty())
    }

    @Test fun endingUnlimitedRandomPracticeFlushesCurrentQuestionInkBeforeSessionReset() {
        seed(question("随机练习笔迹题", firstInk))
        assertTrue(QuizRepository.setPracticeBankScope(context, "one"))
        assertTrue(QuizRepository.startUnlimitedRandomPractice())
        val captured = QuizRepository.currentPracticeQuestion()!!
        val sessionKey = QuizRepository.currentPracticeSessionKey()!!
        val controller = QuestionInkDraftControllers.obtain(sessionKey, captured.inkStrokes, "one", captured.id) {
            QuizRepository.saveQuestionInkAnnotations("one", captured, it)
        }
        controller.clear()

        assertTrue(QuizRepository.endPracticeSession())

        assertTrue("随机练习退出前应保存当前题清空笔迹", bankQuestion("one").inkStrokes.isEmpty())
        assertFalse("成功退出后笔迹草稿应标记为已保存", controller.dirty)
        QuestionInkDraftControllers.release(sessionKey, controller)
    }

    @Test fun deletingADirtySourceDoesNotBlockPracticeInAnotherBank() {
        seed(question("甲库题目", firstInk), question("乙库题目", secondInk))
        assertTrue(QuizRepository.setPracticeBankScope(context, "one"))
        assertTrue(QuizRepository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        val captured = QuizRepository.currentPracticeQuestion()!!
        val controller = QuestionInkDraftControllers.obtain("deleted-source", captured.inkStrokes, "one", captured.id) { false }
        controller.clear()
        QuizRepository.deleteBank(context, "one")
        assertTrue(QuizRepository.setPracticeBankScope(context, "two"))
        assertTrue("明确删除原来源后不应永久阻塞其他题库", QuizRepository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
    }

    @Test fun deletingOnlyTheDirtyQuestionReleasesItsDraft() {
        seed(question("甲库题目", firstInk))
        QuizRepository.banks[0] = QuizRepository.banks[0].copy(questions = listOf(bankQuestion("one"), question("保留题", secondInk).copy(id = "keep")))
        assertTrue(QuizRepository.setPracticeBankScope(context, "one"))
        assertTrue(QuizRepository.startPracticeSession(2, setOf(QuestionType.SINGLE), randomize = false))
        val captured = QuizRepository.currentPracticeQuestion()!!
        val controller = QuestionInkDraftControllers.obtain("deleted-question", captured.inkStrokes, "one", captured.id) { false }
        controller.clear()
        assertTrue(QuizRepository.deleteQuestion(context, "one", captured.id))
        assertTrue(QuizRepository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        assertEquals("keep", QuizRepository.currentPracticeQuestion()?.id)
    }

    @Test fun successfulReplacementDiscardsOldDraftEvenWhenTheNewContentReusesItsIds() {
        seed(question("甲库题目", firstInk))
        assertTrue(QuizRepository.setPracticeBankScope(context, "one"))
        assertTrue(QuizRepository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        val captured = QuizRepository.currentPracticeQuestion()!!
        val backup = JSONObject(QuizRepository.exportFullBackupJson()).apply {
            getJSONArray("banks").getJSONObject(0).getJSONArray("questions").getJSONObject(0).put("question", "恢复后的同ID题")
        }.toString().toByteArray()
        val controller = QuestionInkDraftControllers.obtain("restored-source", captured.inkStrokes, "one", captured.id) { false }
        controller.clear()
        assertTrue(QuizRepository.replaceContentFromBackupBytes(backup).startsWith("已覆盖恢复"))
        assertFalse(controller.dirty)
        assertTrue(QuizRepository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        assertEquals("恢复后的同ID题", QuizRepository.currentPracticeQuestion()?.question)
        assertEquals(firstInk, QuizRepository.currentPracticeQuestion()?.inkStrokes)
    }

    @Test fun failedReplacementKeepsTheUncommittedDraftAndOriginalSession() {
        seed(question("甲库题目", firstInk))
        assertTrue(QuizRepository.setPracticeBankScope(context, "one"))
        assertTrue(QuizRepository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        val captured = QuizRepository.currentPracticeQuestion()!!
        val controller = QuestionInkDraftControllers.obtain("failed-restore", captured.inkStrokes, "one", captured.id) { false }
        controller.clear()
        assertTrue(QuizRepository.replaceContentFromBackupBytes("损坏的备份".toByteArray()).startsWith("恢复失败"))
        assertTrue(controller.dirty)
        assertFalse(QuizRepository.endPracticeSession())
        assertEquals(captured.id, QuizRepository.currentPracticeQuestion()?.id)
    }

    private fun question(stem: String, ink: List<InkStroke>) = Question(
        id = "same", type = QuestionType.SINGLE, question = stem,
        options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A"), inkStrokes = ink
    )

    private fun seed(vararg questions: Question) {
        questions.forEachIndexed { index, question ->
            val id = if (index == 0) "one" else "two"
            QuizRepository.banks += QuizBank(id, if (index == 0) "甲库" else "乙库", listOf(question), "同组")
        }
        QuizRepository.activeBankId = "one"
    }

    private fun bankQuestion(id: String) = QuizRepository.banks.first { it.id == id }.questions.single()
}
