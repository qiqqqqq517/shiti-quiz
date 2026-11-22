package com.shiti.quiz.compose

import com.shiti.quiz.core.study.AnswerEvaluation
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StudySessionScoreTest {
    @Test
    fun repeatedSubmissionCountsEachQuestionOnlyOnce() {
        val correct = evaluation(correct = true)
        val score = StudySessionScore().record(0, correct).record(0, correct)
        assertEquals(1, score.gradedCount)
        assertEquals(1, score.correctCount)
        assertTrue(score.isSubmitted(0))
    }

    @Test
    fun retryCannotReplaceAnAlreadyScoredAnswer() {
        val score = StudySessionScore()
            .record(0, evaluation(correct = false))
            .record(0, evaluation(correct = true))
            .record(1, evaluation(correct = true))
        assertEquals(2, score.gradedCount)
        assertEquals(1, score.correctCount)
    }

    @Test
    fun subjectiveAnswersDoNotInflateAutomaticallyGradedCount() {
        val score = StudySessionScore()
            .record(0, evaluation(correct = false, autoScored = false))
            .record(1, evaluation(correct = true))
        assertTrue(score.isSubmitted(0))
        assertEquals(1, score.gradedCount)
        assertEquals(1, score.correctCount)
    }

    @Test
    fun examCountsSkippedScorableQuestionsAndExcludesMissingReferences() {
        val scorable = Question(
            id = "with-answer", type = QuestionType.SINGLE, question = "有参考答案的题目",
            options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A")
        )
        val missing = scorable.copy(id = "without-answer", answer = emptyList())
        val missingAnswer = evaluateStudySubmission(missing, listOf("A"))
        assertFalse(missingAnswer.autoScored)
        val score = StudySessionScore().record(0, evaluateStudySubmission(scorable, listOf("A"))).record(2, missingAnswer)
        assertEquals("可判分题答对 1 / 2，已作答 2 / 3 题。", score.examSummary(2, 3))
    }

    private fun evaluation(correct: Boolean, autoScored: Boolean = true) = AnswerEvaluation(
        normalizedAnswer = listOf("A"),
        correct = correct,
        answerText = "A",
        autoScored = autoScored
    )
}
