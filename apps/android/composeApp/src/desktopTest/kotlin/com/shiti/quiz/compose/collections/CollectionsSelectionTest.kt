package com.shiti.quiz.compose.collections

import com.shiti.quiz.data.FavoriteEntry
import com.shiti.quiz.data.QuizBankRecord
import com.shiti.quiz.data.SlashedEntry
import com.shiti.quiz.data.WrongEntry
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CollectionsSelectionTest {
    @Test
    fun snapshotRequestsOnlyReferencedIdsAndKeepsRemovedQuestionSnapshots() {
        val saved = row("shared", bank = "a", due = 90).wrong!!
        val requests = mutableListOf<Pair<String, Set<String>>>()
        val snapshot = loadCollectionSnapshot(
            loadBanks = { listOf("a", "b", "unused").map { QuizBankRecord(it, it, "组") } },
            loadQuestions = { bankId, ids ->
                requests += bankId to ids.toSet()
                mapOf("shared" to saved.question.copy(question = "$bankId 的题干"))
            },
            loadWrong = { listOf(saved) },
            loadFavorites = { listOf("a", "b", "deleted").map { FavoriteEntry(it, it, saved.question) } },
            loadSlashed = { listOf(SlashedEntry("a", "removed")) },
            setting = { _, default -> default }
        )
        assertEquals(listOf("a" to setOf("shared", "removed"), "b" to setOf("shared")), requests)
        assertEquals("a 的题干", snapshot.wrong.single().question?.question)
        assertEquals(listOf("a 的题干", "b 的题干", saved.question.question), snapshot.favorites.map { it.question?.question })
        assertEquals(null, snapshot.slashed.single().question)
    }

    @Test
    fun dueReviewIncludesMasteredAndUsesCurrentQuestionsWhileHonoringTheCountLimit() = runBlocking {
        val pending = row("pending", due = 90)
        val mastered = row("mastered", status = "已掌握", due = 80)
        val future = row("future", due = 110)
        val slashed = row("slashed", due = 70)
        val otherBank = row("pending", bank = "other", due = 60)
        val currentMastered = mastered.copy(question = mastered.question!!.copy(question = "已更新的题干"))
        val snapshot = snapshot(listOf(currentMastered, future, slashed, pending, otherBank), slashed = listOf(slashed))
        val filter = request().copy(bankId = "bank", status = "MASTERED", dueOnly = true, countMode = "CUSTOM", customCount = 1)

        val selection = selectCollectionRows(snapshot, filter, now = 100)

        assertEquals(listOf("pending", "mastered"), selection.filtered.map { it.questionId })
        assertEquals(listOf("pending", "mastered"), selection.smartRefs.map { it.question.id })
        assertEquals("已更新的题干", selection.smartRefs.last().question.question)
        assertEquals(listOf("pending"), selection.reviewRefs.map { it.question.id })
        assertEquals(1, selection.smartPendingCount)
        assertEquals(1, selection.smartMasteredCount)

        val simpleReview = selectCollectionRows(snapshot, filter.copy(advanced = false, types = emptySet()), now = 100)
        assertEquals(listOf("pending", "mastered"), simpleReview.reviewRefs.map { it.question.id })
    }

    @Test
    fun masteredRowsRemainVisibleAndFavoritePracticeExcludesOnlyTheSlashedBankIdentity() = runBlocking {
        val mastered = row("shared", status = "已掌握", due = 80)
        val otherBank = row("shared", bank = "other", due = 90)
        val snapshot = snapshot(listOf(mastered, otherBank), favorites = listOf(mastered, otherBank), slashed = listOf(mastered))

        val masteredRows = selectCollectionRows(snapshot, request().copy(status = "MASTERED"), now = 100)
        assertEquals(listOf("bank" to "shared"), masteredRows.filtered.map { it.key })
        assertTrue(masteredRows.reviewRefs.isEmpty(), "普通已掌握筛选保留展示，但不进入待掌握复习队列")

        val favorites = selectCollectionRows(snapshot, request().copy(tab = "收藏", countMode = "CUSTOM", customCount = 1), now = 100)
        assertEquals(2, favorites.filtered.size, "斩题标记不移除收藏展示")
        assertEquals(listOf("other" to "shared"), favorites.reviewRefs.map { it.bankId to it.question.id })
    }

    private fun row(id: String, bank: String = "bank", status: String = "未掌握", due: Long): CollectionRow {
        val question = Question(id = id, type = QuestionType.SINGLE, question = id)
        val wrong = WrongEntry(bank, bank, question, status = status, nextReviewAt = due, lastWrongAt = 10)
        return CollectionRow(bank, bank, id, question, wrong = wrong, timestamp = 10)
    }

    private fun snapshot(
        wrong: List<CollectionRow>,
        favorites: List<CollectionRow> = emptyList(),
        slashed: List<CollectionRow> = emptyList()
    ) = CollectionSnapshot(wrong, favorites, slashed, CollectionReviewPreferences(), advanced = true, smartEnabled = true, rememberState = false)

    private fun request() = CollectionFilterRequest(
        tab = "错题", bankId = "", type = "", status = "NOT_MASTERED", sort = "RECENT_WRONG",
        types = QuestionType.values().toSet(), countMode = "ALL", customCount = 10, dueOnly = false,
        query = "", advanced = true, smartEnabled = true
    )
}
