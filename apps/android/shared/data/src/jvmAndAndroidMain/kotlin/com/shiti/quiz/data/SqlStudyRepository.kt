package com.shiti.quiz.data

import com.shiti.quiz.application.ports.StudyRepositoryPort
import com.shiti.quiz.core.study.StudyRecord

/**
 * [StudyRepositoryPort] 的 SQL 实现。
 *
 * 事务由调用方提供：桌面端默认 `database.transaction`；Android 端传入
 * `AndroidQuizStorage.transact`，从而继承「先排空合并队列、再在写入线程串行执行」与故障注入。
 */
public class SqlStudyRepository(
    private val database: QuizDatabase,
    private val transact: ((() -> Unit) -> Unit) = { body -> database.transaction { body() } }
) : StudyRepositoryPort {

    override fun settleExam(record: StudyRecord, draftKey: String?): Boolean {
        require(record.id.isNotBlank()) { "考试记录 ID 不能为空。" }
        val learning = NormalizedStudyState(database)
        var saved = false
        var conflict = false
        val outcome = runCatching {
            transact {
                if (learning.hasRecord(record.id)) {
                    conflict = true
                    return@transact
                }
                StudyStore(database).applyAnswerChanges(record)
                saved = learning.insertRecord(record)
                if (draftKey != null) database.learningStateQueries.deleteLearningDraft(draftKey)
            }
        }
        return if (conflict) false else outcome.isSuccess && saved
    }

    override fun hasRecord(id: String): Boolean = NormalizedStudyState(database).hasRecord(id)
}
