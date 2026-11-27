package com.shiti.quiz.state

import com.shiti.quiz.core.study.StudyRecord as CoreStudyRecord

/** Convert at the Android boundary without losing answer, score or scope fields. */
internal fun CoreStudyRecord.toAndroidStudyRecord(): StudyRecord = StudyRecord(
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
