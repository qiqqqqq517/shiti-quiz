package com.shiti.quiz.compose.collections

import com.shiti.quiz.data.FavoriteEntry
import com.shiti.quiz.data.QuizBankRecord
import com.shiti.quiz.data.SlashedEntry
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.WrongEntry
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class CollectionRow(
    val bankId: String,
    val bankName: String,
    val questionId: String,
    val question: Question?,
    val groupName: String = "未分组",
    val wrong: WrongEntry? = null,
    val timestamp: Long = 0L
) {
    val key: Pair<String, String> get() = bankId to questionId
    fun ref(): StudyQuestionRef? = question?.let { StudyQuestionRef(bankId, bankName, groupName, it) }
}

internal class CollectionSnapshot(
    val wrong: List<CollectionRow>,
    val favorites: List<CollectionRow>,
    val slashed: List<CollectionRow>,
    val preferences: CollectionReviewPreferences,
    val advanced: Boolean,
    val smartEnabled: Boolean,
    val rememberState: Boolean
) {
    private val reviewTimes = wrong.mapNotNull { it.wrong?.nextReviewAt }.distinct().sorted()
    private val bankOptions = listOf(wrong, favorites, slashed).map { rows ->
        listOf("" to "全部题库") + rows.distinctBy { it.bankId }.map { it.bankId to it.bankName }
    }

    fun dueVersion(now: Long): Int = reviewTimes.binarySearch(now).let { if (it < 0) -it - 1 else it + 1 }

    fun source(tab: String): List<CollectionRow> = when (tab) {
        "收藏" -> favorites
        "斩题" -> slashed
        else -> wrong
    }

    fun bankOptions(tab: String): List<Pair<String, String>> = bankOptions[when (tab) {
        "收藏" -> 1
        "斩题" -> 2
        else -> 0
    }]
}

internal fun loadCollectionSnapshot(
    loadBanks: () -> List<QuizBankRecord>,
    loadQuestions: (String, Collection<String>) -> Map<String, Question>,
    loadWrong: () -> List<WrongEntry>,
    loadFavorites: () -> List<FavoriteEntry>,
    loadSlashed: () -> List<SlashedEntry>,
    setting: (String, String) -> String
): CollectionSnapshot {
    val banks = loadBanks().associateBy { it.id }
    val wrongEntries = loadWrong()
    val favoriteEntries = loadFavorites()
    val slashedEntries = loadSlashed()
    val questionIds = mutableMapOf<String, MutableSet<String>>()
    fun include(bankId: String, questionId: String) {
        if (bankId in banks) questionIds.getOrPut(bankId) { mutableSetOf() }.add(questionId)
    }
    wrongEntries.forEach { include(it.bankId, it.question.id) }
    favoriteEntries.forEach { include(it.bankId, it.question.id) }
    slashedEntries.forEach { include(it.bankId, it.questionKey) }
    val questions = questionIds.mapValues { (bankId, ids) -> loadQuestions(bankId, ids) }
    val wrong = wrongEntries.map { entry ->
        CollectionRow(
            entry.bankId, banks[entry.bankId]?.name ?: entry.bankName, entry.question.id,
            questions[entry.bankId]?.get(entry.question.id) ?: entry.question,
            banks[entry.bankId]?.groupName ?: "未分组", entry, entry.lastWrongAt
        )
    }
    val favorites = favoriteEntries.map { entry ->
        CollectionRow(
            entry.bankId, banks[entry.bankId]?.name ?: entry.bankName, entry.question.id,
            questions[entry.bankId]?.get(entry.question.id) ?: entry.question,
            banks[entry.bankId]?.groupName ?: "未分组", timestamp = entry.favoritedAt
        )
    }
    val slashed = slashedEntries.map { entry ->
        CollectionRow(
            entry.bankId, banks[entry.bankId]?.name ?: "已移除的题库", entry.questionKey,
            questions[entry.bankId]?.get(entry.questionKey), banks[entry.bankId]?.groupName ?: "未分组", timestamp = entry.slashedAt
        )
    }
    return CollectionSnapshot(
        wrong, favorites, slashed,
        loadCollectionReviewPreferences(setting),
        advanced = setting("wrong_book_advanced_review_settings_enabled", "true") == "true",
        smartEnabled = setting("wrong_book_smart_review_enabled", "false") == "true",
        rememberState = setting("remember_wrong_book_state", "false") == "true"
    )
}

/** Values are copied from Compose state before dispatching the selection work. */
internal data class CollectionFilterRequest(
    val tab: String,
    val bankId: String,
    val type: String,
    val status: String,
    val sort: String,
    val types: Set<QuestionType>,
    val countMode: String,
    val customCount: Int,
    val dueOnly: Boolean,
    val query: String,
    val advanced: Boolean,
    val smartEnabled: Boolean
)

internal data class CollectionSelection(
    val filtered: List<CollectionRow>,
    val smartEntries: List<WrongEntry>,
    val smartRefs: List<StudyQuestionRef>,
    val reviewRefs: List<StudyQuestionRef>
) {
    val smartMasteredCount: Int = smartEntries.count { it.status == "已掌握" }
    val smartPendingCount: Int = smartEntries.size - smartMasteredCount
}

internal suspend fun selectCollectionRows(snapshot: CollectionSnapshot, request: CollectionFilterRequest, now: Long): CollectionSelection {
    val context = currentCoroutineContext()
    val slashedKeys = snapshot.slashed.map { it.key }.toSet()
    val smartEntries = selectSmartReviewEntries(snapshot.wrong.filter {
        context.ensureActive()
        request.bankId.isBlank() || it.bankId == request.bankId
    }.mapNotNull { it.wrong }, slashedKeys, now)
    val smartOrder = smartEntries.mapIndexed { index, entry -> (entry.bankId to entry.question.id) to index }.distinctBy { it.first }.toMap()
    val wrongByKey = snapshot.wrong.distinctBy { it.key }.associateBy { it.key }
    val smartRefs = smartEntries.mapNotNull { wrongByKey[it.bankId to it.question.id]?.ref() }
    val filtered = snapshot.source(request.tab).filter { row ->
        context.ensureActive()
        (request.bankId.isBlank() || row.bankId == request.bankId) &&
            (if (request.tab == "错题") !request.advanced || row.question?.type in request.types else request.type.isBlank() || row.question?.type?.name == request.type) &&
            (request.tab != "错题" || if (request.smartEnabled && request.dueOnly) row.key in smartOrder else when (request.status) {
                "ALL" -> true
                "MASTERED" -> row.wrong?.status == "已掌握"
                else -> row.wrong?.status != "已掌握"
            }) &&
            (request.query.isBlank() || row.question?.let { it.question.contains(request.query, true) || it.number.contains(request.query, true) } == true || row.bankName.contains(request.query, true))
    }.let { rows ->
        when {
            request.tab != "错题" -> rows.sortedByDescending { it.timestamp }
            request.smartEnabled && request.dueOnly -> rows.sortedBy { smartOrder[it.key] ?: Int.MAX_VALUE }
            request.sort == "WRONG_COUNT" -> rows.sortedWith(compareByDescending<CollectionRow> { it.wrong?.wrongCount ?: 0 }.thenByDescending { it.timestamp })
            request.sort == "MASTERY" -> rows.sortedWith(compareBy<CollectionRow> { when (it.wrong?.status) { "未掌握" -> 0; "复习中" -> 1; else -> 2 } }.thenByDescending { it.wrong?.wrongCount ?: 0 })
            else -> rows.sortedByDescending { it.timestamp }
        }
    }
    val reviewCandidates = filtered.filter {
        context.ensureActive()
        it.key !in slashedKeys && (request.tab != "错题" || request.smartEnabled && request.dueOnly || it.wrong?.status != "已掌握")
    }.mapNotNull { it.ref() }
    val reviewRefs = if (request.tab != "错题" || !request.advanced) reviewCandidates else reviewCandidates.take(
        when (request.countMode) {
            "TEN" -> 10
            "TWENTY" -> 20
            "CUSTOM" -> request.customCount
            else -> reviewCandidates.size
        }
    )
    context.ensureActive()
    return CollectionSelection(filtered, smartEntries, smartRefs, reviewRefs)
}

internal class CollectionActions(
    val markMastered: (String, String, Boolean) -> Unit,
    val removeWrong: (String, String) -> Unit,
    val removeFavorite: (String, String) -> Unit,
    val setSlashed: (String, String, Boolean) -> Unit,
    val setSetting: (String, String) -> Unit
)
