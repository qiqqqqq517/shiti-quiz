package com.shiti.quiz.core.study

/** Shared product bound, applied before persistence restoration or random batch allocation. */
object PracticeBatchLimits {
    const val MAX_SIZE: Int = 999
    const val DEFAULT_SIZE: Int = 10

    fun normalize(size: Int): Int = size.coerceIn(1, MAX_SIZE)

    fun parse(raw: String, default: Int = DEFAULT_SIZE): Int =
        raw.trim().toLongOrNull()?.coerceIn(1L, MAX_SIZE.toLong())?.toInt() ?: normalize(default)
}
