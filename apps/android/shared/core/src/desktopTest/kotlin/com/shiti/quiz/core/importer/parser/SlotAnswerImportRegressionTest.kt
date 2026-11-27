package com.shiti.quiz.core.importer.parser

import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.parser.StandardQuestionParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SlotAnswerImportRegressionTest {
    private fun parse(type: QuestionType, answer: String) = StandardQuestionParser.parse(
        """
            1. 请按顺序填入三个位置。
            A. 甲
            B. 乙
            C. 丙
            答案：$answer
        """.trimIndent(),
        forcedType = type
    ).single()

    @Test fun standardWordBankAndMatchingImportsRetainRepeatedSlotKeys() {
        listOf(QuestionType.WORD_BANK, QuestionType.MATCHING).forEach { type ->
            listOf("A C A", "ACA", "A；C；A").forEach { answer ->
                val question = parse(type, answer)
                assertEquals(type, question.type)
                assertEquals(listOf("A", "C", "A"), question.answer)
            }
        }
    }

    @Test fun invalidSlotDoesNotCompressTheAnswerSequence() {
        listOf(QuestionType.WORD_BANK, QuestionType.MATCHING).forEach { type ->
            assertTrue(parse(type, "A Z A").answer.isEmpty())
        }
        assertEquals(listOf("A", "C"), parse(QuestionType.MULTIPLE, "A C A").answer)
    }
}
