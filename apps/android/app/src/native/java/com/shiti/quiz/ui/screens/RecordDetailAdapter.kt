package com.shiti.quiz.ui.screens

import com.shiti.quiz.application.GetStudyRecord
import com.shiti.quiz.state.toAndroidStudyRecord
import com.shiti.quiz.state.StudyRecord as AndroidStudyRecord

internal fun readRecordDetail(recordId: String, reader: GetStudyRecord): Result<AndroidStudyRecord?> {
    if (recordId.isBlank()) return Result.success(null)
    return try {
        Result.success(reader(recordId)?.toAndroidStudyRecord())
    } catch (error: Exception) {
        Result.failure(error)
    }
}
