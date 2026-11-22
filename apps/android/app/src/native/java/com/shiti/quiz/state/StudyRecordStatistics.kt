package com.shiti.quiz.state

internal val StudyQuestionResult.isScoredWrong: Boolean
    get() = autoScored && !correct

internal data class StudyRecordStatistics(
    val correct: Int,
    val wrong: Int,
    val pendingReview: Int
) {
    val accuracy: Int?
        get() = (correct + wrong).takeIf { it > 0 }?.let { correct * 100 / it }
}

internal fun StudyRecord.statistics(): StudyRecordStatistics {
    val detailedCorrect = questionResults.count { it.autoScored && it.correct }
    val detailedWrong = questionResults.count { it.isScoredWrong }
    val pendingReview = questionResults.count { !it.autoScored }
    // 旧版记录可能只有总数，或仅保留部分题目的明细。
    val withoutDetails = (total - questionResults.size).coerceAtLeast(0)
    val legacyCorrect = (correct - questionResults.count { it.correct }).coerceIn(0, withoutDetails)
    return StudyRecordStatistics(detailedCorrect + legacyCorrect, detailedWrong + withoutDetails - legacyCorrect, pendingReview)
}
