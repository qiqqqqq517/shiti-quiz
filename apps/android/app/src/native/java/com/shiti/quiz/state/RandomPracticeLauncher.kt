package com.shiti.quiz.state

import com.shiti.quiz.core.study.PracticeBatchLimits
import com.shiti.quiz.core.study.RandomPracticeQueue
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType

/** One controller owns this queue; previously issued question snapshots are never rewritten. */
internal class NativeRandomPracticeQueue(
    pool: List<PracticeQuestionSource>,
    val allowedTypes: Set<QuestionType>,
    mode: String,
    batchSize: Int,
    firstRoundPriority: Set<PracticeQuestionSource>,
    seed: Long = System.currentTimeMillis()
) {
    private val originalPool = pool.distinctBy { it.bankId to it.question.id }
    private val identities = originalPool.mapTo(mutableSetOf()) { it.bankId to it.question.id }
    private val queue = RandomPracticeQueue(originalPool, seed, firstRoundPriority)
    val initialItems: List<PracticeQuestionSource> = List(
        if (mode == QuizRepository.PRACTICE_MODE_BATCH) PracticeBatchLimits.normalize(batchSize) else 1
    ) { requireNotNull(queue.next()) }

    fun canExtend(current: List<PracticeQuestionSource>, isSlashed: (String, Question) -> Boolean): Boolean =
        current.any { item -> (item.bankId to item.question.id) in identities &&
            item.question.type in allowedTypes && !isSlashed(item.bankId, item.question) }

    fun next(current: List<PracticeQuestionSource>, isSlashed: (String, Question) -> Boolean): PracticeQuestionSource? {
        val eligible = current.associateBy { it.bankId to it.question.id }
        repeat(originalPool.size * 2) {
            val drawn = queue.next() ?: return null
            val latest = eligible[drawn.bankId to drawn.question.id] ?: return@repeat
            if (latest.question.type in allowedTypes && !isSlashed(latest.bankId, latest.question)) return latest
        }
        return null
    }
}
