package com.shiti.quiz.compose.collections

import com.shiti.quiz.data.WrongEntry
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SmartReviewSelectionTest {
    private fun entry(id: String, status: String = "未掌握", due: Long? = null, wrongCount: Int = 1,
        bank: String = "bank") = WrongEntry(bank, bank,
        Question(id = id, type = QuestionType.SINGLE, question = id), status = status,
        nextReviewAt = due, wrongCount = wrongCount, lastWrongAt = 10)

    @Test
    fun includesDueMasteredAndUnscheduledUnmasteredButExcludesFutureAndSlashed() {
        val values = listOf(entry("mastered", "已掌握", 90), entry("unscheduled"),
            entry("future", due = 110), entry("no-date-mastered", "已掌握"), entry("slashed", due = 80))
        val selected = selectSmartReviewEntries(values, setOf("bank" to "slashed"), now = 100)
        assertEquals(listOf("unscheduled", "mastered"), selected.map { it.question.id })
    }

    @Test
    fun prioritizesUnmasteredThenDueDateAndWrongCountAndKeepsBankIdentity() {
        val values = listOf(entry("same", "已掌握", 1), entry("later", due = 50),
            entry("frequent", due = 40, wrongCount = 5), entry("less", due = 40), entry("same", due = 30, bank = "other"))
        val selected = selectSmartReviewEntries(values, setOf("bank" to "same"), now = 100)
        assertEquals(listOf("other" to "same", "bank" to "frequent", "bank" to "less", "bank" to "later"),
            selected.map { it.bankId to it.question.id })
    }

    @Test
    fun restoresCanonicalAndroidScopeFilterSortTypesAndReviewCount() {
        val settings = mapOf("remember_wrong_book_state" to "true", "wrong_book_remembered_scope_key" to "bank:chapter",
            "wrong_book_remembered_filter" to "MASTERED", "wrong_book_remembered_sort" to "WRONG_COUNT",
            "wrong_book_remembered_type_names" to "BLANK,SHORT", "wrong_book_remembered_review_count_mode" to "CUSTOM",
            "wrong_book_remembered_custom_count" to "7")
        val state = loadCollectionReviewPreferences { key, default -> settings[key] ?: default }
        assertEquals("chapter", state.bankId)
        assertEquals("MASTERED", state.filter)
        assertEquals("WRONG_COUNT", state.sort)
        assertEquals(setOf(QuestionType.BLANK, QuestionType.SHORT), state.types)
        assertEquals("CUSTOM", state.countMode)
        assertEquals(7, state.customCount)
        assertEquals(settings - "remember_wrong_book_state", state.settings())
    }

    @Test
    fun disabledRememberStateIgnoresOldSelection() {
        val state = loadCollectionReviewPreferences { key, default -> when (key) {
            "remember_wrong_book_state" -> "false"
            "wrong_book_remembered_scope_key" -> "bank:old"
            "wrong_book_remembered_filter" -> "MASTERED"
            else -> default
        } }
        assertEquals("", state.bankId)
        assertEquals("NOT_MASTERED", state.filter)
        assertEquals(QuestionType.values().toSet(), state.types)
        assertFalse(state.types.isEmpty())
    }
}
