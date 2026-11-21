package com.shiti.quiz.state

import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class QuizRepositoryAuditRegressionTest {
    private val repository = QuizRepository
    private val context get() = RuntimeEnvironment.getApplication()
    private var elapsedMillis = 1_000L
    private val options = listOf(Option("A", "甲"), Option("B", "乙"))

    @Before
    fun setUp() {
        repository.resetForTesting()
        repository.examElapsedRealtime = { elapsedMillis }
    }

    @After
    fun tearDown() = repository.resetForTesting()

    @Test
    fun refreshingTheTimerWithoutElapsedTimeDoesNotConsumeASecond() {
        seed(single("timer"))
        assertTrue(repository.startExam(1, 1))
        repeat(3) { repository.tickExam() }
        assertEquals(60, repository.examRemainingSeconds)

        elapsedMillis += 59_001L
        repository.tickExam()
        assertEquals(1, repository.examRemainingSeconds)
        assertFalse(repository.examFinished)
    }

    @Test
    fun returningAfterTheDeadlineSubmitsUsingTheActualElapsedTime() {
        seed(single("timer"))
        assertTrue(repository.startExam(1, 1))
        elapsedMillis += 65_000L
        repository.tickExam()

        assertEquals(0, repository.examRemainingSeconds)
        assertTrue(repository.examFinished)
        assertTrue(repository.examAutoSubmitted)
        assertEquals(60, repository.studyRecords.single().durationSeconds)
        repository.tickExam()
        assertEquals(1, repository.studyRecords.size)
    }

    @Test
    fun manualSubmissionRefreshesElapsedTimeWithoutWaitingForAUiTick() {
        seed(single("timer"))
        assertTrue(repository.startExam(1, 1))
        elapsedMillis += 12_500L
        repository.submitExam()

        assertEquals(48, repository.examRemainingSeconds)
        assertEquals(12, repository.studyRecords.single().durationSeconds)
        assertFalse(repository.examAutoSubmitted)
    }

    @Test
    fun resettingAnExamDiscardsItsPreviousDeadline() {
        seed(single("timer"))
        assertTrue(repository.startExam(1, 1))
        repository.resetExam()
        elapsedMillis += 90_000L
        assertTrue(repository.startExam(1, 2))
        repository.tickExam()
        assertEquals(120, repository.examRemainingSeconds)
        assertFalse(repository.examFinished)
    }

    @Test
    fun blankCompletionDoesNotScoreMissingReferencesWhenAiReferenceModeIsEnabled() {
        seed(single("missing").copy(answer = emptyList()))
        repository.setAiMissingAnswerReferenceEnabled(context, true)
        startPractice()

        assertEquals(1, repository.submitUnansweredPracticeQuestionsAsBlank())
        assertFalse(repository.practiceAnswerResults.values.single().autoScored)
        assertTrue(repository.wrongBook.isEmpty())
    }

    @Test
    fun blankCompletionStillScoresQuestionsWithKnownAnswers() {
        seed(single("known"))
        repository.setAiMissingAnswerReferenceEnabled(context, true)
        startPractice()
        repository.submitUnansweredPracticeQuestionsAsBlank()

        assertTrue(repository.practiceAnswerResults.values.single().autoScored)
        assertEquals("known", repository.wrongBook.single().question.id)
    }

    @Test
    fun slashingASequentialQuestionDoesNotSkipTheNextUnseenQuestion() {
        seed(*('A'..'F').map { single(it.toString()) }.toTypedArray())
        assertTrue(repository.startSequentialPracticeSession(3, setOf(QuestionType.SINGLE), QuizRepository.SEQUENTIAL_START_FIRST))
        assertTrue(repository.slashCurrentPracticeQuestion(context))
        answerCurrentCorrectly()
        repository.nextQuestion()
        answerCurrentCorrectly()
        repository.completePracticeSession()

        assertTrue(repository.startSequentialPracticeSession(3, setOf(QuestionType.SINGLE)))
        assertEquals(listOf("D", "E", "F"), repository.practiceQuestions.map { it.id })
    }

    @Test
    fun slashingDuringTheFinalSequentialSegmentStillWrapsToTheStart() {
        seed(*('A'..'D').map { single(it.toString()) }.toTypedArray())
        assertTrue(repository.startSequentialPracticeSession(2, setOf(QuestionType.SINGLE), QuizRepository.SEQUENTIAL_START_CUSTOM, 3))
        assertTrue(repository.slashCurrentPracticeQuestion(context))
        answerCurrentCorrectly()
        repository.completePracticeSession()

        assertTrue(repository.startSequentialPracticeSession(2, setOf(QuestionType.SINGLE)))
        assertEquals(listOf("A", "B"), repository.practiceQuestions.map { it.id })
    }

    @Test
    fun aClozeDraftIsAnsweredOnlyAfterEverySlotHasAnAnswer() {
        seed(Question(id = "cloze", type = QuestionType.CLOZE, question = "两个空", clozeItems = listOf(
            ClozeItem(1, options, "A"), ClozeItem(2, options, "B")
        )))
        startPractice(QuestionType.CLOZE, QuizRepository.PRACTICE_MODE_BATCH)
        repository.updatePracticeClozeAnswer(0, "A")
        assertFalse(repository.isPracticeDraftAnswered(0))
        assertEquals(0, repository.practiceDraftAnsweredCount())
        repository.updatePracticeClozeAnswer(1, "B")
        assertTrue(repository.isPracticeDraftAnswered(0))
    }

    @Test
    fun flushingThePreviousQuestionInkKeepsItsBankWhenQuestionIdsRepeat() {
        val first = single("same").copy(question = "甲库题目")
        val second = single("same").copy(question = "乙库题目")
        repository.banks.addAll(listOf(QuizBank("one", "甲库", listOf(first), "同组"), QuizBank("two", "乙库", listOf(second), "同组")))
        repository.activeBankId = "one"
        assertTrue(repository.setPracticeGroupScope(context, "同组"))
        assertTrue(repository.startPracticeSession(2, setOf(QuestionType.SINGLE), randomize = false))
        repository.nextQuestion()
        val strokes = listOf(InkStroke(points = listOf(InkPoint(0.2f, 3f))))

        assertTrue(repository.saveQuestionInkAnnotations(first, strokes, fromExam = false))
        assertEquals(strokes, repository.banks.first { it.id == "one" }.questions.single().inkStrokes)
        assertTrue(repository.banks.first { it.id == "two" }.questions.single().inkStrokes.isEmpty())
    }

    @Test
    fun importingQuestionsPreservesFunctionsAndUnlabelledParentheses() {
        val stems = listOf("已知 f(A)=0，以下结论正确的是？", "计算 f (A)", "集合(A)", "选择结论（A）")
        repository.importBank(context, "数学题", stems.mapIndexed { index, stem -> single("q$index").copy(question = stem) })
        assertEquals(stems, repository.banks.single().questions.map { it.question })
    }

    @Test
    fun onlyMatchingExplicitAnswerMarkersAreRemoved() {
        repository.importBank(context, "标记", listOf(
            single("label").copy(question = "选择正确结论。（答案：A）"),
            single("outside").copy(question = "选择正确结论。正确答案：（A）"),
            single("different").copy(question = "选择正确结论。（答案：B）"),
            single("blank").copy(type = QuestionType.BLANK, question = "解释（答案：A）", answer = listOf("A"))
        ))
        assertEquals(listOf("选择正确结论。", "选择正确结论。", "选择正确结论。（答案：B）", "解释（答案：A）"),
            repository.banks.single().questions.map { it.question })
    }

    @Test
    fun removingAnExplicitAnswerMarkerKeepsTheStemFormatting() {
        val stem = "给定函数 f(A)=0。\n  求下列条件的值。"
        repository.importBank(context, "保留排版", listOf(single("format").copy(question = "$stem\n答案：（A）。")))
        assertEquals(stem, repository.banks.single().questions.single().question)
    }

    private fun seed(vararg questions: Question) {
        repository.banks.add(QuizBank("audit-bank", "审查回归", questions.toList()))
        repository.activeBankId = "audit-bank"
        repository.setPracticeBankScope(context, "audit-bank")
    }

    private fun single(id: String) = Question(id = id, type = QuestionType.SINGLE, question = "题目$id", options = options, answer = listOf("A"))

    private fun startPractice(type: QuestionType = QuestionType.SINGLE, mode: String = QuizRepository.PRACTICE_MODE_INSTANT) {
        assertTrue(repository.startPracticeSession(1, setOf(type), randomize = false, practiceMode = mode))
    }

    private fun answerCurrentCorrectly() {
        repository.toggleAnswer("A", multiple = false)
        repository.submitPracticeQuestion()
    }
}
