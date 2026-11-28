package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Question

const val DEFAULT_BANK_GROUP_NAME = "未分组"

data class QuizBank(
    val id: String,
    val name: String,
    val questions: List<Question>,
    val groupName: String = DEFAULT_BANK_GROUP_NAME
)

data class ExamSummary(
    val total: Int,
    val answered: Int,
    val correct: Int,
    val durationSeconds: Int,
    val remainingSeconds: Int,
    val autoSubmitted: Boolean,
    val totalScore: Double = 0.0,
    val earnedScore: Double = 0.0
)

typealias WrongQuestionEntry = com.shiti.quiz.core.study.WrongEntry

data class SlashedQuestionEntry(
    val bankId: String,
    val questionKey: String,
    val slashedAt: Long
)

data class FavoriteQuestionEntry(
    val bankId: String,
    val bankName: String,
    val question: Question,
    val favoritedAt: Long
)

typealias WrongStatus = com.shiti.quiz.core.study.WrongStatus

data class WrongBookSmartReviewSummary(
    val total: Int,
    val notMastered: Int,
    val masteredReview: Int
)

data class StudyQuestionResult(
    val question: Question,
    val userAnswer: List<String>,
    val userBlankAnswers: List<String> = emptyList(),
    val correct: Boolean,
    val answerText: String,
    val earnedScore: Double? = null,
    val maxScore: Double? = null,
    val autoScored: Boolean = true,
    val sourceBankId: String? = null,
    val sourceBankName: String? = null
)

data class PracticeQuestionSource(
    val bankId: String,
    val bankName: String,
    val groupName: String,
    val question: Question
)

data class StudyRecord(
    val id: String,
    val bankId: String?,
    val bankName: String,
    val source: String,
    val title: String,
    val total: Int,
    val correct: Int,
    val timestamp: Long,
    val durationSeconds: Int? = null,
    val autoSubmitted: Boolean = false,
    val startedAt: Long? = null,
    val earnedScore: Double? = null,
    val totalScore: Double? = null,
    val questionResults: List<StudyQuestionResult> = emptyList(),
    val scopeType: String? = null,
    val scopeName: String? = null
)

data class QuestionCheckResult(
    val question: Question,
    val userAnswer: List<String>,
    val userBlankAnswers: List<String> = emptyList(),
    val correct: Boolean,
    val answerText: String,
    val autoScored: Boolean = true,
    val scoreFraction: Double = if (correct) 1.0 else 0.0
)
