package com.shiti.quiz.importer.parser

import com.shiti.quiz.importer.model.QuestionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionBoundaryReviewRegressionTest {
    @Test
    fun adjacentParenthesizedQuestionAfterLabeledAnswerStartsNewBlockWithoutBlankLine() {
        val result = QuizImportParser.parseStandardText(
            "1. 下列哪项正确？\nA. 甲\nB. 乙\n答案：A\n(2) 下列哪项错误？\nA. 丙\nB. 丁\n答案：B"
        )
        assertEquals(listOf("1", "2"), result.questions.map { it.number })
        assertEquals(listOf(listOf("A"), listOf("B")), result.questions.map { it.answer })
    }

    @Test
    fun parenthesizedStatementsStayInsideCombinationQuestion() {
        val result = QuizImportParser.parseStandardText(
            """
            5. 下列陈述中正确的是：
            （1）甲项内容。
            （2）乙项内容。
            （3）丙项内容。
            A. （1）
            B. （2）
            C. （1）（2）
            D. （1）（2）（3）
            答案：D
            """.trimIndent()
        )
        assertEquals(listOf("5"), result.questions.map { it.number })
        assertEquals(listOf("D"), result.questions.single().answer)
        assertEquals(QuestionType.SINGLE, result.questions.single().type)
        assertTrue(result.questions.single().question.contains("(1)甲项内容。"))
        assertTrue(result.questions.single().question.contains("(3)丙项内容。"))
    }

    @Test
    fun parenthesizedMaterialPromptsAreNotSyntheticQuestions() {
        val result = QuizImportParser.parseStandardText(
            """
            1. 请分析下列材料并回答问题。
            材料：某工厂逐步扩大产能。
            （1）概括其变化趋势。
            （2）指出可能的风险。
            答案：产能增加，需关注成本与质量。
            """.trimIndent()
        )
        assertEquals(listOf("1"), result.questions.map { it.number })
        assertEquals(QuestionType.SHORT, result.questions.single().type)
        assertTrue(result.questions.single().question.contains("(2)指出可能的风险。"))
    }

    @Test
    fun parenthesizedObjectiveQuestionWithItsOwnOptionsDoesNotNeedQuestionCue() {
        val result = QuizImportParser.parseStandardText(
            "(12) 水的化学式是（ ）\nA. H2O\nB. CO2\n答案：A"
        )
        assertEquals(listOf("12"), result.questions.map { it.number })
        assertEquals(listOf("A"), result.questions.single().answer)
    }

    @Test
    fun parenthesizedObjectiveQuestionCanResumeImmediatelyAfterGlobalAnswerSection() {
        val result = QuizImportParser.parseStandardText(
            "1. 原题是哪项？\nA. 甲\nB. 乙\n答案解析\n1.A\n(5) 水的化学式是（ ）\nA. H2O\nB. CO2"
        )
        assertEquals(listOf("1", "5"), result.questions.map { it.number })
        assertEquals(listOf("A", ""), result.questions.map { it.answer.singleOrNull().orEmpty() })
    }

    @Test
    fun caseNumberInQuestionBodyDoesNotCreateQuestion2020() {
        val result = QuizImportParser.parseStandardText(
            """
            1. 请阅读案例并分析合同效力。
            (2020)最高法民终123号的裁判理由如下。
            """.trimIndent()
        )
        assertEquals(listOf("1"), result.questions.map { it.number })
        assertTrue(result.questions.single().question.contains("(2020)最高法民终123号"))
    }

    @Test
    fun bracketedMathematicalFactorsStayInQuestionBody() {
        val result = QuizImportParser.parseStandardText(
            """
            1. 计算下列表达式的值。
            (3)×(4)=12
            (6)÷(2)=3
            答案：15
            """.trimIndent()
        )
        assertEquals(listOf("1"), result.questions.map { it.number })
        assertTrue(result.questions.single().question.contains("(3)×(4)=12"))
        assertTrue(result.questions.single().question.contains("(6)÷(2)=3"))
        assertEquals(listOf("15"), result.questions.single().answer)
    }

    @Test
    fun skippedQuestionNumberWithSubpointsIsNotSwallowedByPreviousAnswer() {
        val result = QuizImportParser.parseStandardText(
            """
            1. 下面哪项正确？
            A. 甲
            B. 乙
            答案：A
            3. 请分析本题所列材料。
            （1）第一项内容。
            （2）第二项内容。
            答案：B
            """.trimIndent()
        )
        assertEquals(listOf("1", "3"), result.questions.map { it.number })
        assertEquals(listOf("A", "B"), result.questions.map { it.answer.single() })
        assertTrue(result.questions[1].question.contains("(1)第一项内容。"))
        assertTrue(result.questions[1].question.contains("(2)第二项内容。"))
    }
}