package com.shiti.quiz.core.study

import com.shiti.quiz.importer.model.Question
import java.time.Instant
import java.time.ZoneId

public enum class WrongStatus(val label: String) {
    REVIEWING("复习中"),
    NOT_MASTERED("未掌握"),
    MASTERED("已掌握");

    companion object {
        fun normalize(value: String?): String = entries.firstOrNull { it.label == value }?.label ?: NOT_MASTERED.label
    }
}

public data class WrongEntry(
    val bankId: String,
    val bankName: String,
    val question: Question,
    val lastAnswer: List<String> = emptyList(),
    val source: String = "练习",
    val timestamp: Long = System.currentTimeMillis(),
    val wrongCount: Int = 1,
    val rightCount: Int = 0,
    val reviewRightCount: Int = 0,
    val streakCorrectCount: Int = 0,
    val lastWrongAt: Long = timestamp,
    val lastCorrectAt: Long? = null,
    val status: String = WrongStatus.NOT_MASTERED.label,
    val lastReviewedAt: Long? = null,
    val nextReviewAt: Long? = null,
    val reviewLevel: Int = 0
)

/** 两端共用错题状态与按本地日历安排复习的规则。 */
public object WrongBookReview {
    public fun hasMastered(streakCorrectCount: Int): Boolean = streakCorrectCount >= 2

    public fun recordMistake(
        previous: WrongEntry?, bankId: String, bankName: String, question: Question,
        answer: List<String>, source: String, now: Long
    ): WrongEntry = (previous ?: WrongEntry(bankId, bankName, question, timestamp = now, wrongCount = 0)).copy(
        bankName = bankName, question = question, lastAnswer = answer.toList(), source = source,
        timestamp = now, wrongCount = (previous?.wrongCount ?: 0) + 1, reviewRightCount = 0,
        streakCorrectCount = 0, lastWrongAt = now, status = WrongStatus.NOT_MASTERED.label,
        lastReviewedAt = now, nextReviewAt = reviewAt(now, days = 1), reviewLevel = 0
    )

    public fun recordCorrect(
        entry: WrongEntry, question: Question, now: Long, bankName: String = entry.bankName
    ): WrongEntry {
        val streak = entry.streakCorrectCount + 1
        val mastered = hasMastered(streak)
        val level = if (mastered) (entry.reviewLevel.coerceAtLeast(1) + 1).coerceIn(2, 5) else 1
        return entry.copy(
            bankName = bankName, question = question, timestamp = now, rightCount = entry.rightCount + 1,
            reviewRightCount = entry.reviewRightCount + 1, streakCorrectCount = streak,
            lastCorrectAt = now, status = if (mastered) WrongStatus.MASTERED.label else WrongStatus.REVIEWING.label,
            lastReviewedAt = now, reviewLevel = level, nextReviewAt = reviewAt(now, daysForLevel(level))
        )
    }

    public fun markMastered(entry: WrongEntry, mastered: Boolean, now: Long): WrongEntry {
        if (!mastered) return entry.copy(
            status = WrongStatus.NOT_MASTERED.label, streakCorrectCount = 0, lastReviewedAt = now,
            reviewLevel = 0, nextReviewAt = reviewAt(now, days = 0)
        )
        val level = entry.reviewLevel.coerceAtLeast(2)
        return entry.copy(
            status = WrongStatus.MASTERED.label, streakCorrectCount = entry.streakCorrectCount.coerceAtLeast(2),
            lastCorrectAt = now, lastReviewedAt = now, reviewLevel = level, nextReviewAt = reviewAt(now, daysForLevel(level))
        )
    }

    public fun dueEntries(entries: List<WrongEntry>, now: Long, isSlashed: (WrongEntry) -> Boolean): List<WrongEntry> =
        entries.filter { entry ->
            val due = entry.nextReviewAt?.let { it <= now } ?: (entry.status != WrongStatus.MASTERED.label)
            due && !isSlashed(entry)
        }.sortedWith(dueOrder)

    private val dueOrder = compareBy<WrongEntry> { it.status == WrongStatus.MASTERED.label }
        .thenBy { it.nextReviewAt ?: 0L }
        .thenByDescending { it.wrongCount }
        .thenByDescending { it.lastWrongAt }

    private fun daysForLevel(level: Int): Long = when (level) {
        0, 1 -> 1
        2 -> 3
        3 -> 7
        4 -> 15
        else -> 30
    }

    private fun reviewAt(now: Long, days: Long): Long {
        val zone = ZoneId.systemDefault()
        val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(days)
        return day.atStartOfDay(zone).toInstant().toEpochMilli()
    }
}
