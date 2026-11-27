package com.shiti.quiz.compose.catalog

import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.SubQuestion
import kotlin.test.Test
import kotlin.test.assertEquals

class QuestionEditorSupportTest {
    @Test fun convertingFlatMatchingAnswersRetainsEveryPosition() {
        val question = Question(type = QuestionType.MATCHING, question = "配对",
            options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("B", "A", "B"))
        val converted = addEditorMatchingItem(question, "B、A、B")
        assertEquals(listOf("B", "A", "B"), converted.subQuestions.map { it.answer.single() })
        assertEquals(listOf("B", "A", "B"), converted.answer)
        assertEquals(listOf("1", "2", "3"), converted.subQuestions.map { it.number })
        val added = addEditorMatchingItem(converted, "B、A、B")
        assertEquals(4, added.subQuestions.size)
        assertEquals(emptyList(), added.subQuestions.last().answer)
        assertEquals(listOf("B", "A", "B", ""), added.answer)
    }

    @Test fun positionalAnswersRetainRepeatedKeysAndCompactWriting() {
        for (type in listOf(QuestionType.WORD_BANK, QuestionType.MATCHING)) {
            assertEquals(listOf("A", "B", "A"), parseEditorAnswer(type, "ABA", listOf("A", "B")))
            assertEquals(listOf("A", "B", "A"), parseEditorAnswer(type, "A；B；A", listOf("A", "B")))
            assertEquals(listOf("A；Z；B"), parseEditorAnswer(type, "A；Z；B", listOf("A", "B")))
        }
        assertEquals(listOf("A", "B"), parseEditorAnswer(QuestionType.MULTIPLE, "ABA", listOf("A", "B")))
        assertEquals(listOf("A", "Z"), parseEditorAnswer(QuestionType.SINGLE, "AZ", listOf("A", "B")))
    }

    @Test fun blankDraftPreservesUnansweredPositionsAndAlternativeGroups() {
        val sub = SubQuestion(type = QuestionType.BLANK, question = "填空")
        val updated = applyEditorSubAnswer(sub, "甲|同义；；丙|")
        assertEquals(listOf(listOf("甲", "同义"), emptyList(), listOf("丙")), updated.blankAnswers)
        assertEquals(listOf("甲", "", "丙"), updated.answer)
        assertEquals("甲 | 同义；；丙", editorSubAnswerText(updated))
        assertEquals(listOf(listOf("甲")), applyEditorSubAnswer(sub, "甲；").blankAnswers)
        assertEquals(emptyList(), applyEditorSubAnswer(sub, "；").blankAnswers)
    }

    @Test fun judgementAndTextAnswersUseTheirOwnRules() {
        assertEquals(listOf("B"), parseEditorAnswer(QuestionType.JUDGE, "错误", emptyList()))
        assertEquals(listOf("A"), parseEditorAnswer(QuestionType.JUDGE, "√", emptyList()))
        assertEquals(listOf("B"), parseEditorAnswer(QuestionType.JUDGE, "false", emptyList()))
        assertEquals(listOf("hello world"), parseEditorAnswer(QuestionType.SHORT, "hello world", emptyList()))
        assertEquals(listOf("B", "A", "B"), parseEditorAnswer(QuestionType.ORDERING, "B→A→B", listOf("A", "B")))
    }
}
