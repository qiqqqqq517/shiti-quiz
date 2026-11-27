package com.shiti.quiz.compose.ai

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TemporaryReferenceAvailabilityTest {
    @Test fun emptyStructuredBlankIsMissingWhileCompleteBlankAndChoiceAreLocal() {
        assertFalse(desktopQuestionHasReference(Question(type = QuestionType.BLANK, question = "填空", blankAnswers = listOf(emptyList()))))
        assertTrue(desktopQuestionHasReference(Question(type = QuestionType.BLANK, question = "填空", blankAnswers = listOf(listOf("参考")))))
        assertTrue(desktopQuestionHasReference(Question(type = QuestionType.SINGLE, question = "选择", options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A"))))
        assertFalse(desktopQuestionHasReference(Question(type = QuestionType.SHORT, question = "简答")))
    }
}
