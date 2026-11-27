package com.shiti.quiz.data

import com.shiti.quiz.application.ExamSettlementResult
import com.shiti.quiz.application.ports.StudyRepositoryPort
import com.shiti.quiz.core.study.StudyRecord

/**
 * SQL implementation of [StudyRepositoryPort]. The caller-provided executor keeps all writes on
 * Android's serialized writer while desktop uses SQLDelight's transaction directly.
 */
public class SqlStudyRepository private constructor(
    private val database: QuizDatabase,
    private val transact: ((() -> Unit) -> Unit),
    private val hooks: Hooks
) : StudyRepositoryPort {
    public constructor(
        database: QuizDatabase,
        transact: ((() -> Unit) -> Unit) = { body -> database.transaction { body() } }
    ) : this(database, transact, Hooks {})

    internal constructor(
        database: QuizDatabase,
        transact: ((() -> Unit) -> Unit),
        afterStep: (SettlementStep) -> Unit
    ) : this(database, transact, Hooks(afterStep))

    internal enum class SettlementStep {
        AFTER_WRONG_UPDATES,
        AFTER_RECORD_WRITE,
        AFTER_DRAFT_DELETE
    }

    private data class Hooks(val afterStep: (SettlementStep) -> Unit)

    override fun settleExam(record: StudyRecord, draftKey: String?): ExamSettlementResult {
        require(record.id.isNotBlank()) { "考试记录 ID 不能为空。" }
        val learning = NormalizedStudyState(database)
        var outcome: ExamSettlementResult? = null
        transact {
            val existing = learning.recordById(record.id)
            if (existing != null) {
                outcome = ExamSettlementResult.AlreadySaved(existing)
                return@transact
            }

            StudyStore(database).applyAnswerChanges(record)
            hooks.afterStep(SettlementStep.AFTER_WRONG_UPDATES)
            check(learning.insertRecord(record)) { "考试记录已存在但未能读取首次持久化结果。" }
            hooks.afterStep(SettlementStep.AFTER_RECORD_WRITE)
            if (draftKey != null) database.learningStateQueries.deleteLearningDraft(draftKey)
            hooks.afterStep(SettlementStep.AFTER_DRAFT_DELETE)
            outcome = ExamSettlementResult.Saved(record)
        }
        return checkNotNull(outcome) { "交卷事务未执行或未返回结果。" }
    }
}
