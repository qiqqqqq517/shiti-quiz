package com.shiti.quiz.importer.parser

import com.shiti.quiz.importer.model.QuestionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LooseAnswerFileTest {
    @Test
    fun labeledCommaSeparatedChoicesStayInOneAnswer() = assertSeparatedAnswer("A,C")

    @Test
    fun labeledSpaceSeparatedChoicesStayInOneAnswer() = assertSeparatedAnswer("A C")

    @Test
    fun labeledSemicolonSeparatedChoicesStayInOneAnswer() = assertSeparatedAnswer("A；C")

    @Test
    fun labeledSlashSeparatedChoicesStayInOneAnswer() = assertSeparatedAnswer("A/C")

    @Test
    fun separatedAnswersMergeByExplicitNumberWhenAnswerOrderDiffers() {
        val questions = """
            1. 下列哪些属于第一组？
            A. 第一组甲
            B. 第二组甲
            C. 第一组乙
            D. 第二组乙

            2. 下列哪些属于第二组？
            A. 第一组甲
            B. 第二组甲
            C. 第一组乙
            D. 第二组乙
        """.trimIndent()
        val imported = QuizImportParser.parseDualText(questions, "2. 答案:B/D\n1. 答案:A,C").questions

        assertEquals(listOf("1", "2"), imported.map { it.number })
        assertEquals(listOf(listOf("A", "C"), listOf("B", "D")), imported.map { it.answer })
        assertEquals(listOf(QuestionType.MULTIPLE, QuestionType.MULTIPLE), imported.map { it.type })
        assertTrue(imported.all { it.analysis.isEmpty() })
    }

    @Test
    fun existingNumberRangesAndChoiceRangesKeepTheirMeaning() {
        val entries = AnswerParser.parse("1-3: A B C\n4. 答案:A-C")

        assertEquals(listOf("1", "2", "3", "4"), entries.map { it.number })
        assertEquals(listOf(listOf("A"), listOf("B"), listOf("C"), listOf("A", "B", "C")), entries.map { it.answer })
    }

    @Test
    fun unrelatedEnglishLinesAreNotAnswerEntries() {
        val text = """
            1. Which variable should be used?
            Question 2: Which language is suitable?
            Answer Sheet 2
            Answer: Write a complete sentence.
            The symbols A C denote variables.
        """.trimIndent()

        assertTrue(AnswerParser.parse(text).isEmpty())
    }

    @Test
    fun subjectiveAnswersKeepLettersAndPunctuationAsText() {
        val value = "本题要求说明 A,C 两个变量之间的区别。"
        val entry = AnswerParser.parse("1. 答案:$value").single()

        assertEquals(listOf(value), entry.answer)
        assertEquals(QuestionType.SHORT, entry.type)
    }

    @Test
    fun englishWordsAndIdentifiersDoNotContributeChoicePrefixes() {
        listOf("Committee approved this option.", "C1_flag describes a variable.").forEach { tail ->
            listOf("1. A $tail", "1. 答案:A $tail").forEach { line ->
                val entry = AnswerParser.parse(line).single()

                assertEquals(line, listOf("A"), entry.answer)
                assertEquals(line, tail, entry.analysis)
            }
        }
    }

    @Test
    fun cppTokenAfterSingleChoiceRemainsInAnalysis() = assertTechnicalTailPreserved("C++ supports templates.")

    @Test
    fun csharpTokenAfterSingleChoiceRemainsInAnalysis() = assertTechnicalTailPreserved("C# supports properties.")

    @Test
    fun memberCallAfterSingleChoiceRemainsInAnalysis() = assertTechnicalTailPreserved("C.foo() calls a method.")

    private fun assertTechnicalTailPreserved(tail: String) {
        listOf("1. A $tail", "1. 答案:A $tail").forEach { line ->
            val entry = AnswerParser.parse(line).single()

            assertEquals(line, listOf("A"), entry.answer)
            assertEquals(line, tail, entry.analysis)
        }
    }

    @Test
    fun incompleteRangeDoesNotBecomeAnAnswerForItsLastNumber() {
        assertTrue(AnswerParser.parse("1-5: A B C").isEmpty())
    }

    private fun assertSeparatedAnswer(value: String) {
        val entry = AnswerParser.parse("1. 答案:$value").single()

        assertEquals("1", entry.number)
        assertEquals(value, listOf("A", "C"), entry.answer)
        assertEquals(value, "", entry.analysis)
    }
}
