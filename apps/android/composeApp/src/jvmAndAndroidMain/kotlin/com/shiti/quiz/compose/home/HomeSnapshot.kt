package com.shiti.quiz.compose.home

import com.shiti.quiz.compose.collections.selectSmartReviewEntries
import com.shiti.quiz.compose.study.PracticeContinuation
import com.shiti.quiz.compose.study.StudyMode
import com.shiti.quiz.compose.study.PRACTICE_CONTINUATION_KEY
import com.shiti.quiz.compose.study.PRACTICE_SCOPE_SETTING_KEY
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizBankRecord
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.core.study.StudyRecordSummary
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.QuestionType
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

internal fun selectResumableProgress(
    banks: List<QuizBankRecord>,
    explicitScope: String?,
    availableByType: Map<String, Map<QuestionType, Int>>,
    metadataValues: List<String>,
    legacyProgress: List<Pair<Boolean, Map<String, Int>>>
): PracticeContinuation? {
    val bankIds = banks.mapTo(mutableSetOf()) { it.id }
    val groups = banks.mapTo(mutableSetOf()) { it.groupName }

    fun availableCount(saved: PracticeContinuation): Int {
        val scopeBanks = when {
            saved.scope == "ALL" -> banks
            saved.scope.startsWith("BANK:") -> banks.filter { it.id == saved.scope.removePrefix("BANK:") }
            saved.scope.startsWith("GROUP:") -> banks.filter { it.groupName == saved.scope.removePrefix("GROUP:") }
            else -> emptyList()
        }
        return scopeBanks.sumOf { bank ->
            saved.types.sumOf { type -> availableByType[bank.id]?.get(type) ?: 0 }
        }
    }

    fun isValid(saved: PracticeContinuation): Boolean {
        val scopeExists = when {
            saved.scope == "ALL" -> banks.isNotEmpty()
            saved.scope.startsWith("BANK:") -> saved.scope.removePrefix("BANK:") in bankIds
            saved.scope.startsWith("GROUP:") -> saved.scope.removePrefix("GROUP:") in groups
            else -> false
        }
        val available = availableCount(saved)
        return scopeExists && saved.nextIndex in 0 until available
    }

    val metadata = metadataValues.mapNotNull(PracticeContinuation::decode)
        .asSequence()
        .filter { explicitScope == null || it.scope == explicitScope }
        // Metadata and canonical progress are written atomically. If a backup only restores
        // canonical progress (or learning data was cleared), discard stale metadata instead of
        // resuming an old index. A canonical entry for another scope is legitimate: the session
        // may have used a FILTER key while the metadata records the group scope.
        .filter { saved ->
            val canonical = legacyProgress.firstOrNull { it.first == (saved.mode == StudyMode.RECITE) }?.second.orEmpty()
            canonical.isNotEmpty() && canonical.none { (key, index) ->
                val scope = if (key.startsWith("FILTER:")) key.substringAfter(':').substringAfter(':') else key
                scope == saved.scope && index != saved.nextIndex
            }
        }
        .filter(::isValid)
        .sortedWith(compareByDescending<PracticeContinuation> { it.savedAt ?: Long.MIN_VALUE }
            .thenBy { it.scope }
            .thenBy { it.mode.name }
            .thenBy { it.types.map(QuestionType::name).sorted().joinToString(",") })
        .firstOrNull()
    if (metadata != null) return metadata

    return PracticeContinuation.fromLegacyProgressCandidates(
        legacyProgress,
        bankIds,
        groups
    ).firstOrNull { (explicitScope == null || it.scope == explicitScope) && isValid(it) }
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
        resumableProgress = selectResumableProgress(
            banks,
            store.setting(PRACTICE_SCOPE_SETTING_KEY).takeIf { it.isNotBlank() },
            catalog.availableQuestionCountsByType(store.slashed().mapTo(mutableSetOf()) { it.bankId to it.questionKey }),
            store.progressMetadataSnapshot(PRACTICE_CONTINUATION_KEY),
            listOf(false to store.progressSnapshot(recite = false), true to store.progressSnapshot(recite = true))
        )
    )
}
