package com.shiti.quiz.compose.collections

import com.shiti.quiz.core.study.WrongBookReview
import com.shiti.quiz.data.WrongEntry
import com.shiti.quiz.importer.model.QuestionType

internal fun selectSmartReviewEntries(
    entries: List<WrongEntry>, slashed: Set<Pair<String, String>>, now: Long = System.currentTimeMillis()
): List<WrongEntry> = WrongBookReview.dueEntries(entries, now) { (it.bankId to it.question.id) in slashed }

internal data class CollectionReviewPreferences(
    val bankId: String = "", val filter: String = "NOT_MASTERED", val sort: String = "RECENT_WRONG",
    val types: Set<QuestionType> = QuestionType.values().toSet(), val countMode: String = "ALL", val customCount: Int = 10
) {
    fun settings(): Map<String, String> = linkedMapOf(
        "wrong_book_remembered_scope_key" to if (bankId.isBlank()) "all" else "bank:$bankId",
        "wrong_book_remembered_filter" to filter, "wrong_book_remembered_sort" to sort,
        "wrong_book_remembered_type_names" to types.map { it.name }.sorted().joinToString(","),
        "wrong_book_remembered_review_count_mode" to countMode,
        "wrong_book_remembered_custom_count" to customCount.toString())
}

internal fun loadCollectionReviewPreferences(setting: (String, String) -> String): CollectionReviewPreferences {
    if (setting("remember_wrong_book_state", "false") != "true") return CollectionReviewPreferences()
    val defaults = CollectionReviewPreferences()
    val scope = setting("wrong_book_remembered_scope_key", "all")
    return CollectionReviewPreferences(
        bankId = scope.takeIf { it.startsWith("bank:") }?.removePrefix("bank:").orEmpty(),
        filter = setting("wrong_book_remembered_filter", defaults.filter).takeIf { it in setOf("NOT_MASTERED", "MASTERED", "ALL") } ?: defaults.filter,
        sort = setting("wrong_book_remembered_sort", defaults.sort).takeIf { it in setOf("RECENT_WRONG", "WRONG_COUNT", "MASTERY") } ?: defaults.sort,
        types = setting("wrong_book_remembered_type_names", defaults.types.joinToString(",") { it.name }).split(',')
            .mapNotNull { name -> QuestionType.values().find { it.name == name } }.toSet(),
        countMode = setting("wrong_book_remembered_review_count_mode", "ALL").takeIf { it in setOf("TEN", "TWENTY", "CUSTOM", "ALL") } ?: "ALL",
        customCount = setting("wrong_book_remembered_custom_count", "10").toIntOrNull()?.coerceIn(1, 100000) ?: 10)
}
