package com.shiti.quiz.importer.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import com.shiti.quiz.core.study.AnswerTokenParser
import org.junit.Test

class AnswerReviewRegressionTest {
    @Test
    fun lowerCaseCompactOptionAnswersRemainAccepted() {
        assertEquals(listOf("A", "C"), AnswerTokenParser.parseObjectiveAnswers("ac"))
    }

    @Test
    fun answerChoiceLetterAtBeginningOfExplanationIsNotConsumedAsAnotherAnswer() {
        val entry = AnswerParser.parse("1. 答案：B A 项错误，B 项正确。").single()

        assertEquals(listOf("B"), entry.answer)
        assertEquals("A 项错误，B 项正确。", entry.analysis)
    }

    @Test
    fun englishFillBlankTextDoesNotBecomeChoiceLettersAcrossDualAndCentralAnswerFlows() {
        val questions = """
            1. Fill in the blank: ____.
            2. Fill in the blank: ____.
            3. Fill in the blank: ____.
        """.trimIndent()
        val dualAnswers = """
            1. Answer: apple
            2. Answer: bad
            3. Answer: cafe
        """.trimIndent()
        val dual = QuizImportParser.parseDualText(questions, dualAnswers).questions
        assertEquals(listOf("apple", "bad", "cafe"), dual.map { it.answer.single() })

        val centralized = QuizImportParser.parseStandardText(
            """
            $questions
            ## Answer Key
            1. apple
            2. bad
            3. cafe
            """.trimIndent()
        ).questions
        assertEquals(listOf("apple", "bad", "cafe"), centralized.map { it.answer.single() })
    }
}
