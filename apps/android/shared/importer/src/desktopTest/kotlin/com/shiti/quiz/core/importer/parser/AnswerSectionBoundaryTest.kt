package com.shiti.quiz.importer.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnswerSectionBoundaryTest {
    @Test
    fun aLargeTypedSubjectivePaperKeepsEveryLocalAnswerHeading() {
        val text = buildString {
            for (number in 1..1200) {
                appendLine("$number. 【简答题】请说明第${number}个概念的含义。")
                appendLine("参考答案：")
                appendLine("该概念应结合定义与具体使用场景作答。")
                appendLine()
            }
        }

        val (questions, answers) = AnswerSectionParser.splitSections(text)

        assertEquals(text, questions)
        assertNull(answers)
        assertFalse(AnswerSectionParser.hasAnswerSection(text))
        val blocks = QuestionBlockSplitter.split(questions, allowUnnumbered = false)
        assertEquals(1200, blocks.size)
        assertEquals((1..1200).map(Int::toString), blocks.map { it.number })
        assertTrue(blocks.all { it.lines.any { line -> line == "参考答案：" } })
    }

    @Test
    fun aGlobalHeadingAfterCachedLocalAnswersStillSplitsAtItsExactBoundary() {
        val questions = (1..50).joinToString("\n\n") { number ->
            "$number. 【简答题】请解释概念${number}。\n参考答案：\n解释内容。"
        }
        val text = "$questions\n\n答案与解析\n1. 甲\n2. 乙"

        assertEquals(questions to "1. 甲\n2. 乙", AnswerSectionParser.splitSections(text))
        assertTrue(AnswerSectionParser.hasAnswerSection(text))
    }

    @Test
    fun numberedAnswerStepsAndSectionInheritedTypesKeepTheirOriginalBoundaries() {
        val numberedSteps = """
            1. 【简答题】请简述基本流程。
            参考答案：
            1. 收集信息。
            2. 核对内容。
            2. 【简答题】请说明下一阶段。
            参考答案：
            1. 开展分析。
            2. 总结结果。
        """.trimIndent()
        val inheritedType = """
            简答题
            1. 该理论的三个基本特征
            参考答案：
            内容甲。
            2. 该理论的实际应用
            参考答案：
            内容乙。
        """.trimIndent()

        listOf(numberedSteps, inheritedType).forEach { text ->
            assertEquals(text to null, AnswerSectionParser.splitSections(text))
            assertEquals(2, QuestionBlockSplitter.split(text, allowUnnumbered = false).size)
        }
    }

    @Test
    fun unansweredTypedQuestionsDoNotTurnACentralAnswerHeadingIntoALocalAnswer() {
        val questions = "1. 【简答题】请说明甲。\n2. 【简答题】请解释乙。"
        val answers = "1. 第一题参考内容\n2. 第二题参考内容"

        assertEquals(questions to answers, AnswerSectionParser.splitSections("$questions\n参考答案：\n$answers"))
    }

    @Test
    fun incrementalPrefixChecksRejectAmbiguousStepsOptionsAndSectionChanges() {
        val safe = listOf("1. 【简答题】请说明甲。", "参考答案：", "具体说明。", "2. 【简答题】请说明乙。")
        assertEquals(3, QuestionBlockSplitter.lastSafeSubjectivePrefixStart(safe, 0, safe.size))
        assertEquals(3, QuestionBlockSplitter.safeSubjectivePrefixRestart(safe, safe.size))

        listOf(
            listOf("1. 【简答题】请说明甲。", "参考答案：", "1. 第一个答案分项。"),
            listOf("1. 【简答题】请说明甲。", "A. 候选内容"),
            listOf("1. 【简答题】请说明甲。", "二、多选题"),
            listOf("1. 【简答题】请说明甲。", "2. 请说明没有显式题型的乙。")
        ).forEach { lines ->
            assertNull(QuestionBlockSplitter.lastSafeSubjectivePrefixStart(lines, 0, lines.size))
            assertNull(QuestionBlockSplitter.safeSubjectivePrefixRestart(lines, lines.size))
        }
    }

    @Test
    fun implicitAnswerWindowsRespectTheFinalTwelveLineBoundary() {
        val questions = (1..6).joinToString("\n") { "$it. 下列内容的含义是什么？" }
        val answers = "1. A\n2. B\n3. C"
        assertEquals(questions to answers, AnswerSectionParser.splitSections("$questions\n$answers"))
        val insufficientAnswers = "$questions\n1. A\n2. B"
        assertEquals(insufficientAnswers to null, AnswerSectionParser.splitSections(insufficientAnswers))
    }
}
