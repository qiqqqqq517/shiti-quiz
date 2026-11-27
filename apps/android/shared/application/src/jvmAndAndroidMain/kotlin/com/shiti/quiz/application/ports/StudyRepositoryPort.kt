package com.shiti.quiz.application.ports

import com.shiti.quiz.application.ExamSettlementResult
import com.shiti.quiz.core.study.StudyRecord

/** Atomic persistence boundary for the exam settlement use case. */
public interface StudyRepositoryPort {
    /**
     * Atomically checks the record ID, writes the record and wrong-answer changes, and removes only
     * the named draft. Existing IDs return the first stored record without repeating side effects.
     * A null draft key leaves drafts untouched; only successful transaction commit may return Saved.
     */
    public fun settleExam(record: StudyRecord, draftKey: String?): ExamSettlementResult
}
