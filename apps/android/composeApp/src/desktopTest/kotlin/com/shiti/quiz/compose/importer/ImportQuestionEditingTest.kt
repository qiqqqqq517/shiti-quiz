package com.shiti.quiz.compose.importer

import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals

class ImportQuestionEditingTest {
    @Test fun clozeAnswerEditsUpdateTheAnswersUsedForGrading() {
        val question = Question(type = QuestionType.CLOZE, question = "(1) (2)", answer = listOf("A", "B"),
            clozeItems = listOf(item(1, "A"), item(2, "B")))
        val updated = ImportQuestionEditing.updateAnswers(question, "C；D")
        assertEquals(listOf("C", "D"), updated.answer)
        assertEquals(listOf("C", "D"), updated.clozeItems.map { it.answer })
    }

    @Test fun emptyClozeAnswersKeepTheirPosition() {
        val question = Question(type = QuestionType.CLOZE, question = "(1) (2)", answer = listOf("A", "B"),
            clozeItems = listOf(item(1, "A"), item(2, "B")))
        val updated = ImportQuestionEditing.updateAnswers(question, "；D")
        assertEquals(listOf("", "D"), updated.answer)
        assertEquals(listOf("", "D"), updated.clozeItems.map { it.answer })
    }

    @Test fun multipleBlankAnswersRemainSeparate() {
        val question = Question(type = QuestionType.BLANK, question = "__ 和 __", answer = listOf("旧答案"))
        val updated = ImportQuestionEditing.updateAnswers(question, "第一空；第二空")
        assertEquals(listOf(listOf("第一空"), listOf("第二空")), updated.blankAnswers)
    }

    @Test fun editingOneClozeItemPreservesTheOtherItems() {
        val question = Question(type = QuestionType.CLOZE, question = "(1) (2)", answer = listOf("A", "B"),
            clozeItems = listOf(item(1, "A"), item(2, "B")))
        val updated = ImportQuestionEditing.updateClozeAnswer(question, 1, "d")
        assertEquals(listOf("A", "D"), updated.answer)
        assertEquals(listOf("A", "D"), updated.clozeItems.map { it.answer })
    }

    private fun item(number: Int, answer: String) = ClozeItem(number, listOf("A", "B", "C", "D").map { Option(it, "选项$it") }, answer)
}
