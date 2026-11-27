package com.shiti.quiz.core.study

import kotlin.random.Random

/** Selects every pooled item once per round, then reshuffles for the next round. */
class RandomPracticeQueue<T>(
    pool: List<T>,
    seed: Long,
    firstRoundPriority: Set<T> = emptySet()
) {
    private val pool = pool.toList()
    private val random = Random(seed)
    private var round = this.pool
        .filter { it in firstRoundPriority }
        .shuffled(random) + this.pool
        .filterNot { it in firstRoundPriority }
        .shuffled(random)
    private var cursor = 0

    fun next(): T? {
        if (pool.isEmpty()) return null
        if (cursor == round.size) {
            round = pool.shuffled(random)
            cursor = 0
        }
        return round[cursor++]
    }
}
