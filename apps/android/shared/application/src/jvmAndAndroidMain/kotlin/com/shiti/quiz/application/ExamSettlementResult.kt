package com.shiti.quiz.application

import com.shiti.quiz.core.study.StudyRecord

/** Result of atomically settling an exam. Successful variants carry the first persisted record. */
public sealed class ExamSettlementResult {
    public data class Saved(val record: StudyRecord) : ExamSettlementResult()
    public data class AlreadySaved(val record: StudyRecord) : ExamSettlementResult()
    public object StorageFailure : ExamSettlementResult()
}
