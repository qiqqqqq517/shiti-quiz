package com.shiti.quiz.importer.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CsvEofRegressionTest {
    private val header = "题号,题型,题干,答案,解析\n"

    @Test
    fun unterminatedQuotedStemDoesNotSwallowFollowingRecords() {
        val csv = header + "1,简答题,\"未闭合题干,第一题答案,第一题解析\n" +
            "2,简答题,第二题题干,第二题答案,第二题解析\n" +
            "3,简答题,第三题题干,第三题答案,第三题解析"

        val error = assertFailsWith<IllegalArgumentException> { ExcelQuestionTableParser.parseCsv(csv) }

        assertTrue(error.message.orEmpty().contains("引号"), error.message)
    }

    @Test
    fun unterminatedLastFieldRejectsTheWholeTableInsteadOfReturningItsValidPrefix() {
        val csv = header + "1,简答题,完整题干,完整答案,完整解析\n" +
            "2,简答题,末题题干,末题答案,\"未闭合解析"

        assertFailsWith<IllegalArgumentException> { ExcelQuestionTableParser.parseCsv(csv) }
    }

    @Test
    fun emptyUnterminatedQuotedFieldAtEofIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            ExcelQuestionTableParser.parseCsv(header + "1,简答题,题干,答案,\"")
        }
    }

    @Test
    fun escapedQuotePairAtEofDoesNotCountAsAClosingQuote() {
        assertFailsWith<IllegalArgumentException> {
            ExcelQuestionTableParser.parseCsv(header + "1,简答题,题干,答案,\"解析末尾\"\"")
        }
    }

    @Test
    fun unterminatedQuotedFieldWithTrailingNewlineIsRejected() {
        for (newline in listOf("\n", "\r\n", "\r")) {
            assertFailsWith<IllegalArgumentException>("newline=${newline.toCharArray().map { it.code }}") {
                ExcelQuestionTableParser.parseCsv(header + "1,简答题,题干,答案,\"未闭合" + newline)
            }
        }
    }

    @Test
    fun standardAndDualEntryPointsCannotFallBackAfterARecognizedMalformedTable() {
        val csv = header + "1,简答题,\"未闭合题干,答案,解析\n2,简答题,后续题干,答案,解析"

        assertFailsWith<IllegalArgumentException> { QuizImportParser.parseStandardText(csv) }
        assertFailsWith<IllegalArgumentException> { QuizImportParser.parseDualText(csv, "1. 第一题答案\n2. 第二题答案") }
    }

    @Test
    fun closingQuoteExactlyAtEofAndEscapedQuotesPreserveFieldValues() {
        val csv = header + "1,简答题,\"解释 \"\"quote\"\" 的含义\",\"a,b\",\"末尾字面引号 \"\"\""

        val question = ExcelQuestionTableParser.parseCsv(csv).single()

        assertEquals("解释 \"quote\" 的含义", question.question)
        assertEquals(listOf("a,b"), question.answer)
        assertEquals("末尾字面引号 \"", question.analysis)
    }

    @Test
    fun validMultilineQuotedFieldsKeepLineBoundariesAndFollowingRecords() {
        for (newline in listOf("\n", "\r\n", "\r")) {
            val csv = header + "1,简答题,\"第一行,逗号${newline}第二行\",\"答案首行${newline}答案次行\",\"解析含 \"\"引号\"\"\"" +
                newline + "2,简答题,后续题干,后续答案,后续解析" + newline

            val questions = QuizImportParser.parseStandardText(csv).questions

            assertEquals(listOf("1", "2"), questions.map { it.number })
            assertEquals("第一行,逗号\n第二行", questions[0].question)
            assertEquals(listOf("答案首行\n答案次行"), questions[0].answer)
            assertEquals("解析含 \"引号\"", questions[0].analysis)
            assertEquals(listOf("后续答案"), questions[1].answer)
        }
    }

    @Test
    fun literalQuotesInsideUnquotedFieldsDoNotOpenAQuotedField() {
        val csv = header + "1,简答题,解释 x\" 的记号,保留 y\",字面引号 z\"\n" +
            "2,简答题,后续题干,后续答案,后续解析"

        val questions = ExcelQuestionTableParser.parseCsv(csv)

        assertEquals(listOf("解释 x\" 的记号", "后续题干"), questions.map { it.question })
        assertEquals(listOf("保留 y\""), questions[0].answer)
        assertEquals("字面引号 z\"", questions[0].analysis)
    }

    @Test
    fun whitespaceBeforeAQuoteRetainsTheExistingLiteralQuoteBehavior() {
        val csv = header + "1,简答题, \"题干, \"答案, \"解析"

        val question = ExcelQuestionTableParser.parseCsv(csv).single()

        assertEquals("\"题干", question.question)
        assertEquals(listOf("\"答案"), question.answer)
        assertEquals("\"解析", question.analysis)
    }

    @Test
    fun closedEmptyQuotedFinalFieldAndTrailingEmptyFieldAreAccepted() {
        val csv = header + "1,简答题,第一题,第一答案,\"\"\n2,简答题,第二题,第二答案,"

        val questions = ExcelQuestionTableParser.parseCsv(csv)

        assertEquals(listOf("第一题", "第二题"), questions.map { it.question })
        assertTrue(questions.all { it.analysis.isEmpty() })
    }

    @Test
    fun aNonTableStartingWithAnUnpairedLiteralQuoteCanStillUseTextParsing() {
        val text = "\"普通引文\n1. 简答题：说明下一步操作。\n答案：检查设备。"

        assertNull(ExcelQuestionTableParser.parseDelimited(text))
        assertEquals(listOf("检查设备。"), QuizImportParser.parseStandardText(text).questions.single().answer)
    }

    @Test
    fun emptyInputAndAHeaderWithoutRecordsRemainEmptyTables() {
        assertTrue(ExcelQuestionTableParser.parseCsv("").isEmpty())
        assertTrue(ExcelQuestionTableParser.parseCsv(header).isEmpty())
    }
}
