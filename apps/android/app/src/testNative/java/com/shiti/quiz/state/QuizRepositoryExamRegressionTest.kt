package com.shiti.quiz.state

import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class QuizRepositoryExamRegressionTest {
    private val repository = QuizRepository
    private val options = listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙"), Option("D", "丁"))

    @After
    fun reset() = repository.resetForTesting()

    @Test
    fun groupExamKeepsAnswersWrongBookAndReviewTiedToTheSourceBank() {
        val context = RuntimeEnvironment.getApplication()
        val firstQuestion = Question(id = "q1", type = QuestionType.SINGLE, question = "甲库题目", options = options, answer = listOf("A"))
        val secondQuestion = firstQuestion.copy(question = "乙库题目", answer = listOf("B"))
        repository.banks.addAll(listOf(QuizBank("one", "甲库", listOf(firstQuestion), "同组"), QuizBank("two", "乙库", listOf(secondQuestion), "同组")))
        repository.activeBankId = "one"
        assertTrue(repository.setPracticeGroupScope(context, "同组"))
        assertTrue(repository.startExam(2, 10))
        assertEquals(listOf("q1", "q1"), repository.examQuestions.map { it.id })

        repository.toggleExamAnswer("A", multiple = false)
        assertEquals(1, repository.examAnsweredCount())
        repository.nextExamQuestion()
        repository.toggleExamAnswer("C", multiple = false)
        repository.submitExam()

        val record = repository.studyRecords.single()
        assertEquals(1, record.correct)
        assertEquals(listOf(listOf("A"), listOf("C")), record.questionResults.map { it.userAnswer })
        assertEquals(listOf("one", "two"), record.questionResults.map { it.sourceBankId })
        assertEquals(listOf("甲库题目", "乙库题目"), record.questionResults.map { it.question.question })
        assertEquals("two", repository.wrongBook.single().bankId)
    }

    @Test
    fun randomExamUsesTheSameSharePerScorableQuestion() {
        seedBank(
            cloze().copy(score = 12.0),
            Question(type = QuestionType.SINGLE, question = "单选", options = options, answer = listOf("A"), score = 2.0),
            Question(type = QuestionType.SINGLE, question = "未提供答案", options = options),
            Question(type = QuestionType.SHORT, question = "简述", answer = listOf("参考答案"))
        )
        assertTrue(repository.startExam(4, 10, QuestionType.entries.toSet(), emptyMap(), randomize = true))
        assertEquals(2, repository.examQuestions.size)
        repository.examQuestions.forEachIndexed { index, question ->
            repository.jumpToExamQuestion(index)
            if (question.type == QuestionType.CLOZE) {
                repository.updateExamClozeAnswer(0, "A")
                repository.updateExamClozeAnswer(1, "C")
            } else {
                repository.toggleExamAnswer("A", multiple = false)
            }
        }
        repository.submitExam()

        val summary = repository.examSummary()
        assertEquals(100.0, summary.totalScore, 0.0001)
        assertEquals(75.0, summary.earnedScore, 0.0001)
        val record = repository.studyRecords.single()
        assertEquals(summary.totalScore, record.totalScore!!, 0.0001)
        assertEquals(listOf(50.0, 50.0), record.questionResults.map { it.maxScore })
    }

    @Test
    fun clozeIsUnfinishedUntilAllSlotsAreAnsweredAndUsesConfiguredScoreForTheWholeQuestion() {
        seedBank(cloze().copy(score = 19.0))
        assertTrue(repository.startExamByTypeCounts(mapOf(QuestionType.CLOZE to 1), 10, mapOf(QuestionType.CLOZE to 6.0)))
        repository.updateExamClozeAnswer(0, "A")
        assertEquals(0, repository.examAnsweredCount())
        repository.updateExamClozeAnswer(1, "C")
        assertEquals(1, repository.examAnsweredCount())
        repository.submitExam()

        val summary = repository.examSummary()
        assertEquals(6.0, summary.totalScore, 0.0001)
        assertEquals(3.0, summary.earnedScore, 0.0001)
        val detail = repository.studyRecords.single().questionResults.single()
        assertEquals(6.0, detail.maxScore!!, 0.0001)
        assertEquals(3.0, detail.earnedScore!!, 0.0001)
    }

    @Test
    fun examCannotStartWithOnlyUnscorableQuestions() {
        seedBank(
            Question(type = QuestionType.BLANK, question = "答案缺失"),
            cloze().copy(clozeItems = listOf(ClozeItem(1, options, ""))),
            Question(type = QuestionType.SINGLE, question = "参考答案缺失", options = options)
        )
        assertFalse(repository.startExam(2, 10))
        assertFalse(repository.startExamByTypeCounts(mapOf(QuestionType.BLANK to 1), 10, emptyMap()))
        assertTrue(repository.examQuestions.isEmpty())
    }

    @Test
    fun explicitQuestionScoreRemainsTheCustomExamQuestionScore() {
        seedBank(Question(type = QuestionType.SINGLE, question = "每题配置三分", options = options, answer = listOf("A"), score = 17.0))
        assertTrue(repository.startExamByTypeCounts(mapOf(QuestionType.SINGLE to 1), 10, mapOf(QuestionType.SINGLE to 3.0)))
        repository.toggleExamAnswer("A", multiple = false)
        repository.submitExam()

        val summary = repository.examSummary()
        assertEquals(3.0, summary.totalScore, 0.0001)
        assertEquals(3.0, summary.earnedScore, 0.0001)
    }

    @Test
    fun malformedObjectiveReferencesAreExcludedBeforeExamScoresAreAllocated() {
        val valid = Question(type = QuestionType.SINGLE, question = "正常题", options = options, answer = listOf("A"))
        val invalid = valid.copy(id = "invalid", question = "答案格式异常", answer = listOf("无法识别的答案"))
        seedBank(valid, invalid)
        assertFalse(repository.isQuestionScorableForExam(invalid))
        assertTrue(repository.startExam(2, 10, setOf(QuestionType.SINGLE), emptyMap(), randomize = true))
        assertEquals(1, repository.examQuestions.size)
        repository.toggleExamAnswer("A", multiple = false)
        repository.submitExam()
        assertEquals(100.0, repository.examSummary().totalScore, 0.0001)
        assertEquals(100.0, repository.examSummary().earnedScore, 0.0001)
    }

    private fun cloze() = Question(
        type = QuestionType.CLOZE,
        question = "选择两个空的答案",
        clozeItems = listOf(ClozeItem(1, options, "A"), ClozeItem(2, options, "B"))
    )

    private fun seedBank(vararg questions: Question) {
        repository.banks += QuizBank("seed", "测试库", questions.toList())
        repository.activeBankId = "seed"
    }
}
