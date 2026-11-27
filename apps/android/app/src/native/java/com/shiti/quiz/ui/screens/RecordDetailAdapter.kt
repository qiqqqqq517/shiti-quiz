package com.shiti.quiz.ui.screens

import com.shiti.quiz.application.GetStudyRecord
import com.shiti.quiz.core.study.StudyRecord as CoreStudyRecord
import com.shiti.quiz.state.StudyQuestionResult
import com.shiti.quiz.state.StudyRecord as AndroidStudyRecord

internal fun CoreStudyRecord.toAndroidRecordDetail(): AndroidStudyRecord = AndroidStudyRecord(
    id = id,
    bankId = bankId,
    bankName = bankName,
    source = source,
    title = title,
    total = total,
    correct = correct,
    timestamp = timestamp,
    durationSeconds = durationSeconds,
    autoSubmitted = autoSubmitted,
    startedAt = startedAt,
    earnedScore = earnedScore,
    totalScore = totalScore,
    questionResults = questionResults.map { result ->
        StudyQuestionResult(
            question = result.question,
            userAnswer = result.userAnswer,
            userBlankAnswers = result.userBlankAnswers,
            correct = result.correct,
            answerText = result.answerText,
            earnedScore = result.earnedScore,
            maxScore = result.maxScore,
            autoScored = result.autoScored,
            sourceBankId = result.sourceBankId,
            sourceBankName = result.sourceBankName
        )
    },
    scopeType = scopeType,
    scopeName = scopeName
)

internal fun readRecordDetail(recordId: String, reader: GetStudyRecord): Result<AndroidStudyRecord?> {
    if (recordId.isBlank()) return Result.success(null)
    return try {
        Result.success(reader(recordId)?.toAndroidRecordDetail())
    } catch (error: Exception) {
        Result.failure(error)
    }
}
