package com.shiti.quiz.application

import com.shiti.quiz.application.ports.StudyRepositoryPort
import com.shiti.quiz.core.study.StudyRecord

public class SubmitExam(private val repository: StudyRepositoryPort) {
    /** 返回已落盘的记录；重复提交返回首次结果。 */
    public operator fun invoke(record: StudyRecord, draftKey: String?): Result =
        if (repository.hasRecord(record.id)) Result.AlreadySettled(record)
        else if (repository.settleExam(record, draftKey)) Result.Settled(record)
        else Result.StorageFailure

    public sealed class Result {
        public data class Settled(val record: StudyRecord) : Result()
        public data class AlreadySettled(val record: StudyRecord) : Result()
        public data object StorageFailure : Result()
    }
}
