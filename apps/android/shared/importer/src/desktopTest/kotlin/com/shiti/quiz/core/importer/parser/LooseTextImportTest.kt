package com.shiti.quiz.importer.parser

import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LooseTextImportTest {
    @Test
    fun markdownQuestionOptionsAndFieldLabelsImportWithoutDecoration() {
        val result = QuizImportParser.parseStandardText(
            """
            ### 1. 下列哪项是正确答案？
            - **A.** 蓝色
            - **B.** 白色
            **答案：** A
            **解析**：蓝色符合题意。

            ### 2. 下列哪项是白色？
            * A. 蓝色
            * B. 白色
            **参考答案**: B
            """.trimIndent()
        )
        assertEquals(listOf("1", "2"), result.questions.map { it.number })
        assertEquals(listOf("下列哪项是正确答案?", "下列哪项是白色?"), result.questions.map { it.question })
        assertEquals(listOf("蓝色", "白色"), result.questions[0].options.map { it.text })
        assertEquals(listOf(listOf("A"), listOf("B")), result.questions.map { it.answer })
        assertEquals("蓝色符合题意。", result.questions[0].analysis)
    }

    @Test
    fun englishQuestionAndFieldLabelsKeepNumbersAndAnswers() {
        val questions = QuizImportParser.parseStandardText(
            """
            Question 12: Which color is blue?
            A) Blue
            B) White
            Correct Answer: A
            Explanation: Blue is the requested color.

            Q13. Which color is white?
            A) Blue
            B) White
            Answer: B
            """.trimIndent()
        ).questions
        assertEquals(listOf("12", "13"), questions.map { it.number })
        assertEquals(listOf(listOf("A"), listOf("B")), questions.map { it.answer })
        assertEquals("Which color is blue?", questions[0].question)
        assertEquals("Blue is the requested color.", questions[0].analysis)
    }

    @Test
    fun parenthesizedNumbersRetainExplicitIdentity() {
        val questions = QuizImportParser.parseStandardText(
            "（12） 下列哪项是蓝色？\nA. 蓝色\nB. 白色\n答案：A\n\n(13) 下列哪项是白色？\nA. 蓝色\nB. 白色\n答案：B"
        ).questions
        assertEquals(listOf("12", "13"), questions.map { it.number })
        assertEquals(listOf(listOf("A"), listOf("B")), questions.map { it.answer })
        assertEquals("下列哪项是蓝色?", questions[0].question)
    }

    @Test
    fun markdownDualFileImportMatchesExplicitNumbersRatherThanPosition() {
        val questions = "## 12. 下列哪项是蓝色？\n- A. 蓝色\n- B. 白色\n\n## 13. 下列哪项是白色？\n- A. 蓝色\n- B. 白色"
        val result = QuizImportParser.parseDualText(questions, "**13. B**\n**12. A**")
        assertEquals(listOf("12", "13"), result.questions.map { it.number })
        assertEquals(listOf(listOf("A"), listOf("B")), result.questions.map { it.answer })
    }

    @Test
    fun parenthesizedSubjectiveAnswerItemsDoNotBecomeQuestions() {
        val question = QuizImportParser.parseStandardText(
            "1. 简答题：简述操作步骤。\n答案：\n(1) 检查设备。\n(2) 接通电源。\n解析：按顺序操作。"
        ).questions.single()
        assertEquals(QuestionType.SHORT, question.type)
        assertTrue("(1) 检查设备。" in question.answer.single())
        assertTrue("(2) 接通电源。" in question.answer.single())
    }

    @Test
    fun formattingCleanupKeepsProseMathImagesAndCodeContents() {
        val text = """
            1. 简答题：说明 **强调**、a_b 和 (a+b)*c 的含义。
            - 普通列表应保留
            ![图](example.png)
            ```python
            # 2. code comment
            Answer: keep_this_label
            ```
            答案：(a+b)*c
        """.trimIndent()
        val normalized = QuestionTextNormalizer.normalize(text)
        assertTrue("**强调**、a_b 和 (a+b)*c" in normalized)
        assertTrue("- 普通列表应保留" in normalized)
        assertTrue("![图](example.png)" in normalized)
        assertTrue("# 2. code comment\nAnswer: keep_this_label" in normalized)
        assertEquals(normalized, QuestionTextNormalizer.normalize(normalized))
    }

    @Test
    fun parenthesizedMathExpressionDoesNotStartAnotherQuestion() {
        val question = QuizImportParser.parseStandardText(
            "1. 简答题：计算表达式。\n(2) + (3) = 5\n答案：5"
        ).questions.single()
        assertTrue("(2) + (3) = 5" in question.question)
    }

    @Test
    fun parenthesizedFactorsAndPowersRemainInTheQuestionStem() {
        listOf("(2)(3)=6", "(2)^3=8", "(2)x=6").forEach { expression ->
            val question = QuizImportParser.parseStandardText(
                "1. 简答题：计算表达式。\n$expression\n答案：6"
            ).questions.single()
            assertTrue(expression in question.question, expression)
        }
    }

    @Test
    fun parenthesizedPromptItemsDoNotSplitASubjectiveQuestion() {
        val question = QuizImportParser.parseStandardText(
            "1. 简答题：简述题目要求。\n(1) 设备状态\n(2) 说明处理步骤\n答案：先检查，再处理。"
        ).questions.single()
        assertTrue("(1) 设备状态" in question.question)
        assertTrue("(2) 说明处理步骤" in question.question)
    }

    @Test
    fun englishAnswerSectionHeadingKeepsNumberedAnswers() {
        val questions = QuizImportParser.parseStandardText(
            "Question 12: Which color is blue?\nA. Blue\nB. White\n\nQ13. Which color is white?\nA. Blue\nB. White\n\nAnswer Key\n12. A\n13. B"
        ).questions
        assertEquals(listOf("12", "13"), questions.map { it.number })
        assertEquals(listOf(listOf("A"), listOf("B")), questions.map { it.answer })
    }

    @Test
    fun structuralMarkersDoNotRemoveEmphasisInsideContent() {
        val normalized = QuestionTextNormalizer.normalize(
            "### **12. 说明 **强调**的含义。**\n- **A.** **内容**\n# Answer: keep_comment\n\n①②③ 排序项"
        )
        assertTrue("**强调**" in normalized)
        assertTrue("A. **内容**" in normalized)
        assertTrue("# Answer: keep_comment" in normalized)
        assertTrue("①②③ 排序项" in normalized)
    }

    @org.junit.Test(timeout = 2_000)
    fun longDecoratedNonQuestionDoesNotTriggerWhitespaceBacktracking() {
        val text = "**1" + " ".repeat(16_000) + "X**"
        assertEquals(text, LooseTextStructureNormalizer.normalize(text))
    }

    @Test
    fun javaControlFlowLabelNamedAnswerIsNotAnAnswerField() {
        val code = "Answer: while (true) { break Answer; }"
        val question = QuizImportParser.parseStandardText(
            "1. 编程题：解释以下 Java 标签语句。\n$code\n答案：退出循环。"
        ).questions.single()
        assertTrue(code in question.question)
        assertEquals(listOf("退出循环。"), question.answer)
    }

    @Test
    fun englishWordsWithoutStructuralPunctuationAreNotFieldLabels() {
        val text = "1. 简答题：翻译下列短语。\nAnswer the question carefully.\nExplanation of terms is required.\nQuestion 12 is difficult.\n答案：认真回答问题。"
        val question = QuizImportParser.parseStandardText(text).questions.single()
        assertTrue("Answer the question carefully." in question.question)
        assertTrue("Explanation of terms is required." in question.question)
        assertTrue("Question 12 is difficult." in question.question)
    }
}
