package com.shiti.quiz.application

import com.shiti.quiz.application.ports.StudyRepositoryPort
import com.shiti.quiz.core.study.StudyRecord

public class SubmitExam(private val repository: StudyRepositoryPort) {
    /** Returns the first durable record for both first submissions and retries. */
    public operator fun invoke(record: StudyRecord, draftKey: String?): ExamSettlementResult {
        require(record.id.isNotBlank()) { "考试记录 ID 不能为空。" }
        require(draftKey == null || draftKey.isNotBlank()) { "草稿键不能为空字符串。" }
        return try {
            repository.settleExam(record, draftKey)
        } catch (_: Exception) {
            ExamSettlementResult.StorageFailure
        }
    }
}
