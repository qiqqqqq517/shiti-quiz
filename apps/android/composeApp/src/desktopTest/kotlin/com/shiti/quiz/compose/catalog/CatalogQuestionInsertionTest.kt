package com.shiti.quiz.compose.catalog

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CatalogQuestionInsertionTest {
    private fun question(id: String) = Question(id = id, number = id, type = QuestionType.SINGLE,
        question = "题目 $id", options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A"))

    @Test
    fun insertsBeforeAndAfterAnchorWithoutChangingExistingQuestions() {
        val original = listOf(question("one"), question("two"))
        val added = question("new")
        assertEquals(listOf(original[0], added, original[1]), insertCatalogQuestion(original, added, "two", false))
        assertEquals(listOf(original[0], added, original[1]), insertCatalogQuestion(original, added, "one", true))
        assertEquals(listOf(added, original[0], original[1]), insertCatalogQuestion(original, added, "one", false))
    }

    @Test
    fun appendsToEmptyOrExistingBankAndRejectsStaleAnchorAndDuplicateId() {
        val original = listOf(question("one"))
        val added = question("new")
        assertEquals(listOf(added), insertCatalogQuestion(emptyList(), added))
        assertEquals(original + added, insertCatalogQuestion(original, added))
        assertFailsWith<IllegalArgumentException> { insertCatalogQuestion(original, added, "deleted", true) }
        assertFailsWith<IllegalArgumentException> { insertCatalogQuestion(original, original[0]) }
    }

    @Test
    fun newQuestionKeepsClassificationButNotOldAnswersOrMedia() {
        val anchor = question("old").copy(category = "章节", tags = listOf("标签"), analysis = "旧解析")
        val draft = newCatalogQuestion(listOf(anchor), anchor)
        assertEquals(QuestionType.SINGLE, draft.type)
        assertEquals("章节", draft.category)
        assertEquals(listOf("标签"), draft.tags)
        assertTrue(draft.id != anchor.id)
        assertTrue(draft.question.isEmpty() && draft.answer.isEmpty() && draft.analysis.isEmpty())
        assertTrue(draft.images.isEmpty() && draft.inkStrokes.isEmpty())
        assertEquals(listOf("A", "B"), draft.options.map { it.key })
        assertTrue(draft.options.all { it.text.isEmpty() })
    }
}
