package com.shiti.quiz.core.study

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.SubQuestion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class ReadingAnswerCompatibilityTest {
    @Test
    fun legacyRawControlCharactersRemainDecodableButAreRejectedAsTemporaryReferences() {
        val shortSubQuestion = SubQuestion(type = QuestionType.SHORT, question = "旧版持久化答案")
        val options = listOf(Option("A", "甲"), Option("B", "乙"))
        val reading = Question(
            type = QuestionType.READING,
            question = "材料",
            subQuestions = listOf(
                SubQuestion(type = QuestionType.MULTIPLE, question = "选择", options = options)
            )
        )
        val escapedByLegacyEncoder = setOf(9, 10, 13)

        for (code in 0..31) {
            if (code in escapedByLegacyEncoder) continue
            val control = code.toChar()
            val legacyWire = "[\"a${control}b\",\"c\"]"
            val expectedTokens = listOf("a${control}b", "c")
            val message = "legacy U+${code.toString(16).uppercase().padStart(4, '0')} wire"

            assertEquals(expectedTokens, ReadingSupport.decodeSubAnswer(legacyWire, shortSubQuestion), message)
            assertNull(ReadingSupport.decodeSubAnswerForTemporaryReference(legacyWire, shortSubQuestion),
                "$message must be rejected at the strict parsing boundary")

            val result = AnswerEvaluator.evaluate(
                reading,
                userAnswer = listOf("A"),
                temporaryReferenceAnswer = listOf(legacyWire)
            )
            assertFalse(result.correct, "$message must not be accepted as a temporary reference")
            assertFalse(result.autoScored, "$message must not enable automatic scoring")
        }
    }

    @Test
    fun legacyEscapedNewlineTabCarriageReturnQuoteAndBackslashRemainDecodable() {
        val legacyWire = "[\"line\\nbreak\",\"tab\\tvalue\",\"carriage\\rreturn\",\"quoted\\\"value\",\"slash\\\\value\"]"
        val expected = listOf("line\nbreak", "tab\tvalue", "carriage\rreturn", "quoted\"value", "slash\\value")
        val shortSubQuestion = SubQuestion(type = QuestionType.SHORT, question = "旧版持久化答案")

        assertEquals(expected, ReadingSupport.decodeSubAnswer(legacyWire, shortSubQuestion))
    }
}
