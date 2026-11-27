package com.shiti.quiz.compose.home

import com.shiti.quiz.compose.collections.selectSmartReviewEntries
import com.shiti.quiz.compose.study.PracticeContinuation
import com.shiti.quiz.compose.study.PRACTICE_CONTINUATION_KEY
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizBankRecord
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.core.study.StudyRecordSummary
import com.shiti.quiz.data.StudyStore
import java.text.SimpleDateFormat
import java.util.Date

internal data class HomeSnapshot(
    val banks: List<QuizBankRecord>,
    val questionCounts: Map<String, Long>,
    val records: List<StudyRecordSummary>,
    val wrongCount: Int,
    val favoriteCount: Int,
    val todayLearnedCount: Int,
    val smartReview: Boolean,
    val dueRefs: List<StudyQuestionRef>,
    val resumableProgress: PracticeContinuation? = null
) {
    val totalQuestionCount: Long get() = questionCounts.values.sum()
}

internal fun todayLearnedCount(records: List<StudyRecordSummary>, now: Long): Int {
    val today = SimpleDateFormat("yyyy-MM-dd")
    val todayKey = today.format(Date(now))
    val practiceSources = setOf("练习", "错题练习", "今日复习", "收藏练习")
    return records.sumOf { record ->
        if (record.source in practiceSources && today.format(Date(record.timestamp)) == todayKey) record.total else 0
    }
}

internal fun loadHomeSnapshot(database: QuizDatabase, now: Long = System.currentTimeMillis()): HomeSnapshot = database.transactionWithResult {
    val catalog = QuestionBankStore(database)
    val store = StudyStore(database)
    val banks = catalog.banks()
    val questionCounts = catalog.questionCounts()
    val records = store.recordSummaries()
    val wrong = store.wrongEntries()
    val smartReview = store.setting("wrong_book_smart_review_enabled", "false") == "true"
    val dueRefs = if (smartReview) {
        val banksById = banks.associateBy { it.id }
        val slashed = store.slashed().map { it.bankId to it.questionKey }.toSet()
        val candidates = selectSmartReviewEntries(wrong, slashed, now)
        val currentByBank = candidates.groupBy { it.bankId }.filterKeys { it in banksById }.mapValues { (bankId, entries) ->
            catalog.questionsById(bankId, entries.map { it.question.id })
        }
        candidates.mapNotNull { entry ->
            val bank = banksById[entry.bankId] ?: return@mapNotNull null
            val question = currentByBank[bank.id]?.get(entry.question.id) ?: return@mapNotNull null
            StudyQuestionRef(bank.id, bank.name, bank.groupName, question)
        }
    } else emptyList()
    HomeSnapshot(
        banks = banks,
        questionCounts = questionCounts,
        records = records,
        wrongCount = wrong.count { it.status != "已掌握" },
        favoriteCount = store.favoriteCount(),
        todayLearnedCount = todayLearnedCount(records, now),
        smartReview = smartReview,
        dueRefs = dueRefs,
        resumableProgress = PracticeContinuation.decode(store.setting(PRACTICE_CONTINUATION_KEY, ""))?.takeIf { saved ->
            when {
                saved.scope.startsWith("BANK:") -> banks.any { it.id == saved.scope.removePrefix("BANK:") }
                saved.scope.startsWith("GROUP:") -> banks.any { it.groupName == saved.scope.removePrefix("GROUP:") }
                else -> banks.isNotEmpty()
            }
        } ?: PracticeContinuation.fromLegacyProgress(
            listOf(false to store.progressSnapshot(recite = false), true to store.progressSnapshot(recite = true)),
            banks.map { it.id }.toSet(),
            banks.map { it.groupName }.toSet()
        )
    )
}
