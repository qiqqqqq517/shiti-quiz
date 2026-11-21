package com.shiti.quiz.compose

import com.shiti.quiz.core.study.AnswerEvaluation
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.importer.model.Question

internal fun evaluateStudySubmission(question: Question, answers: List<String>): AnswerEvaluation =
    AnswerEvaluator.evaluate(question, answers, skipAutoScoreWhenReferenceMissing = true)

internal data class StudySessionScore(
    private val submissions: Map<Int, AnswerEvaluation> = emptyMap()
) {
    val gradedCount: Int get() = submissions.values.count { it.autoScored }
    val correctCount: Int get() = submissions.values.count { it.autoScored && it.correct }
    val submittedCount: Int get() = submissions.size

    fun examSummary(scorableQuestionCount: Int, totalQuestionCount: Int): String =
        "可判分题答对 $correctCount / $scorableQuestionCount，已作答 $submittedCount / $totalQuestionCount 题。"

    fun isSubmitted(questionIndex: Int): Boolean = questionIndex in submissions

    fun record(questionIndex: Int, evaluation: AnswerEvaluation): StudySessionScore =
        if (isSubmitted(questionIndex)) this
        else copy(submissions = submissions + (questionIndex to evaluation))
}
