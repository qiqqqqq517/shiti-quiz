package com.shiti.quiz.importer.parser

import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TableAndDualImportRegressionTest {
    @Test
    fun csvKeepsQuotedMultilineFieldsAndTheirAnswers() {
        val csv = "\uFEFF题号,题型,题干,A,B,答案,解析\r\n" +
            "1,单选题,\"给定 x = 2, y = 2。\r\nx + y 等于多少？\",4,6,A,\"计算 x + y。\r\n结果是 \"\"4\"\"。\"\r\n" +
            "2,单选题,三加三等于多少？,4,6,B,相加等于6。\r\n" +
            "3,简答题,\"答案需在两行显示\",,,\"第一步说明。\r\n第二步说明。\"\r\n"

        val decoded = TextImportDecoder.decodeDetailed(csv.toByteArray(), "练习.csv") as TextImportDecoder.DecodeResult.Success
        val questions = QuizImportParser.parseStandardText(decoded.text).questions

        assertEquals(3, questions.size)
        assertEquals("给定 x = 2, y = 2。\nx + y 等于多少？", questions[0].question)
        assertEquals(listOf("4", "6"), questions[0].options.map { it.text })
        assertEquals(listOf("A"), questions[0].answer)
        assertEquals("计算 x + y。\n结果是 \"4\"。", questions[0].analysis)
        assertEquals(listOf("B"), questions[1].answer)
        assertEquals(QuestionType.SHORT, questions[2].type)
        assertEquals(listOf("第一步说明。\n第二步说明。"), questions[2].answer)
    }

    @Test
    fun fullwidthCsvOptionHeadersAreRecognized() {
        val csv = "题号,题型,题干,Ａ,Ｂ,Ｃ,Ｄ,答案\n" +
            "1,单选题,下列哪项正确？,甲,乙,丙,丁,Ａ"
        val decoded = TextImportDecoder.decodeDetailed(csv.toByteArray(), "全角题库.csv") as TextImportDecoder.DecodeResult.Success

        val question = QuizImportParser.parseStandardText(decoded.text).questions.single()

        assertEquals(listOf("A", "B", "C", "D"), question.options.map { it.key })
        assertEquals(listOf("甲", "乙", "丙", "丁"), question.options.map { it.text })
        assertEquals(listOf("A"), question.answer)
    }

    @Test
    fun fullwidthAndZeroPaddedQuestionNumbersMatch() {
        val result = DualFileMerger.mergeAuto(listOf(question("０１")), listOf(answer("01", "A")))

        assertEquals(listOf("A"), result.questions.single().answer)
    }

    @Test
    fun twoColumnCsvPreservesPunctuationAndEscapedQuotes() {
        val text = "题干,答案\n法国的首都是哪里？,巴黎\n甲，乙谁在前？,\"\"\"甲\"\"\""
        val decoded = TextImportDecoder.decodeDetailed(text.toByteArray(), "题库.csv") as TextImportDecoder.DecodeResult.Success

        val questions = QuizImportParser.parseStandardText(decoded.text).questions

        assertEquals(listOf("法国的首都是哪里？", "甲，乙谁在前？"), questions.map { it.question })
        assertEquals(listOf(listOf("巴黎"), listOf("\"甲\"")), questions.map { it.answer })
    }

    @Test
    fun shuffledDualFileAnswersMatchEvenWhenNumberPaddingDiffers() {
        val result = QuizImportParser.parseDualText(
            "1. 下列哪项是甲？\nA. 甲\nB. 乙\n2. 下列哪项是乙？\nA. 甲\nB. 乙",
            "02. B\n01. A"
        )

        assertEquals(listOf("1", "2"), result.questions.map { it.number })
        assertEquals(listOf(listOf("A"), listOf("B")), result.questions.map { it.answer })
    }

    @Test
    fun normalizedNumbersRemainScopedByType() {
        val result = DualFileMerger.mergeAuto(
            listOf(question("1"), question("1", QuestionType.JUDGE)),
            listOf(answer("01", "A", QuestionType.SINGLE), answer("01", "B", QuestionType.JUDGE))
        )

        assertEquals(listOf(listOf("A"), listOf("错误")), result.questions.map { it.answer })
    }

    @Test
    fun normalizedNumbersRemainScopedByChapterWhenAnswerChaptersAreReordered() {
        val result = DualFileMerger.mergeAuto(
            listOf(question("1").copy(category = "第一章"), question("1").copy(category = "第二章")),
            listOf(answer("01", "B").copy(category = "第二章"), answer("01", "A").copy(category = "第一章"))
        )

        assertEquals(listOf(listOf("A"), listOf("B")), result.questions.map { it.answer })
    }

    @Test
    fun ambiguousPaddingDoesNotChooseBetweenConflictingAnswers() {
        val result = DualFileMerger.mergeAuto(listOf(question("1")), listOf(answer("01", "A"), answer("001", "B")))

        assertTrue(result.questions.single().answer.isEmpty())
        assertTrue(result.warnings.isNotEmpty())
    }

    @Test
    fun paddedParentNumberDoesNotMatchASubquestion() {
        val result = DualFileMerger.mergeAuto(
            listOf(question("1-2"), question("3")),
            listOf(answer("01", "A"), answer("03", "B"))
        )

        assertEquals(listOf(emptyList(), listOf("B")), result.questions.map { it.answer })
    }

    private fun question(number: String, type: QuestionType = QuestionType.SINGLE): Question =
        Question(number = number, type = type, question = "第 $number 题")

    private fun answer(number: String, key: String, type: QuestionType? = null): ParsedAnswerEntry =
        ParsedAnswerEntry(number = number, answer = listOf(key), type = type)
}
