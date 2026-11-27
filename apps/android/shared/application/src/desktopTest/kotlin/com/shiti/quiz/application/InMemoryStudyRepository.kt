package com.shiti.quiz.application

import com.shiti.quiz.application.ports.StudyRepositoryPort
import com.shiti.quiz.core.study.StudyRecord

/** In-memory transactional fixture for the application's atomic settlement contract. */
internal class InMemoryStudyRepository : StudyRepositoryPort {
    internal enum class FailurePoint {
        BEFORE_WRITE,
        AFTER_WRONG_UPDATES,
        AFTER_RECORD_WRITE,
        AFTER_DRAFT_DELETE
    }

    private val lock = Any()
    private var records = linkedMapOf<String, StudyRecord>()
    private var wrongCounts = linkedMapOf<Pair<String, String>, Int>()
    private var drafts = linkedMapOf<String, String>()
    var failOnceAt: FailurePoint? = null

    fun putDraft(key: String, value: String) = synchronized(lock) { drafts[key] = value }
    fun draft(key: String): String? = synchronized(lock) { drafts[key] }
    fun record(id: String): StudyRecord? = synchronized(lock) { records[id] }
    fun recordCount(): Int = synchronized(lock) { records.size }
    fun wrongCount(bankId: String, questionId: String): Int = synchronized(lock) {
        wrongCounts[bankId to questionId] ?: 0
    }

    override fun settleExam(record: StudyRecord, draftKey: String?): ExamSettlementResult = synchronized(lock) {
        records[record.id]?.let { return@synchronized ExamSettlementResult.AlreadySaved(it) }
        val failure = failOnceAt
        failOnceAt = null
        fun failIf(point: FailurePoint) {
            if (failure == point) error("injected transaction failure: $point")
        }
        failIf(FailurePoint.BEFORE_WRITE)

        val nextRecords = LinkedHashMap(records)
        val nextWrong = LinkedHashMap(wrongCounts)
        val nextDrafts = LinkedHashMap(drafts)
        record.questionResults.filter { it.autoScored && !it.correct }.forEach { answer ->
            val bankId = answer.sourceBankId ?: record.bankId
            if (bankId != null) {
                val key = bankId to answer.question.id
                nextWrong[key] = (nextWrong[key] ?: 0) + 1
            }
        }
        failIf(FailurePoint.AFTER_WRONG_UPDATES)
        nextRecords[record.id] = record
        failIf(FailurePoint.AFTER_RECORD_WRITE)
        if (draftKey != null) nextDrafts.remove(draftKey)
        failIf(FailurePoint.AFTER_DRAFT_DELETE)

        records = nextRecords
        wrongCounts = nextWrong
        drafts = nextDrafts
        ExamSettlementResult.Saved(record)
    }
}
