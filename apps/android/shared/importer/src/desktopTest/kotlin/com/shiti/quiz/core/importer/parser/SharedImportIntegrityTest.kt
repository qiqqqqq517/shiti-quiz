package com.shiti.quiz.importer.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SharedImportIntegrityTest {
    @Test
    fun textAnswersKeepMathematicalDelimiters() {
        val text = "题号,题型,题干,答案\n" +
            "1,填空,解集为____。,\"(0,1]\"\n" +
            "2,简答,写出数学表达式。,\"(a+b)*c\""

        assertEquals(listOf(listOf("(0,1]"), listOf("(a+b)*c")),
            QuizImportParser.parseStandardText(text).questions.map { it.answer })
        val textQuestion = QuizImportParser.parseStandardText("1. 填空题：解集为____。\n答案：(0,1]").questions.single()
        assertEquals(listOf("(0,1]"), textQuestion.answer)
    }

    @Test
    fun standaloneLongIntegersStayInStemsAndAnswers() {
        val text = "1. 填空题：以下二进制数转换成十进制为____。\n10000000\n答案：128\n" +
            "2. 简答题：计算12345678加0。\n答案：\n12345678\n解析：结果相同。"
        val questions = QuizImportParser.parseStandardText(text).questions

        assertTrue("10000000" in questions[0].question)
        assertEquals(listOf("12345678"), questions[1].answer)
    }

    @Test
    fun textCodeKeepsIndentationAndLineBreaksThroughFileDecoding() {
        val code = "if True:\n    print(1)\n\nprint(2)"
        val text = "1. 简答题：说明下列 Python 程序的输出。\n$code\n答案：1，2"
        val decoded = requireNotNull(TextImportDecoder.decode(text.toByteArray(), "题库.txt"))
        val question = QuizImportParser.parseStandardText(decoded).questions.single()

        assertTrue(code in question.question, question.question)
        assertEquals(listOf("1,2"), question.answer)
    }

    @Test
    fun headerLikeOptionTextDoesNotConsumeRowsOrChangeColumnPositions() {
        val text = "题号,题型,题干,A,B,答案\n" +
            "1,单选题,问题所问的主体在题目的哪个部分？,题干,选项,A\n" +
            "题号,题型,题干,答案,A,B\n" +
            "2,单选题,常见的晴天天空是什么颜色？,A,蓝色,白色"

        val questions = QuizImportParser.parseStandardText(text).questions
        assertEquals(listOf("1", "2"), questions.map { it.number })
        assertEquals(listOf(listOf("题干", "选项"), listOf("蓝色", "白色")),
            questions.map { question -> question.options.map { it.text } })
        assertEquals(listOf(listOf("A"), listOf("A")), questions.map { it.answer })
    }

    @Test
    fun emptyRecognizedTableDoesNotTurnItsInstructionsIntoAQuestion() {
        val decodedTemplate = "拾题 Excel 题库导入模板。\\n1. 请从第3行开始填写题目。\\n2. 填空题可使用 ____。\n" +
            "题号\t题型\t题干\t选项A\t选项B\t正确答案\t解析\n"

        assertTrue(QuizImportParser.parseStandardText(decodedTemplate).questions.isEmpty())
    }

    @Test
    fun sameChapterAndQuestionNumbersMatchEvenWhenChaptersAreReordered() {
        val firstChapter = "第一章 基础知识"
        val secondChapter = "第二章 操作规程"
        fun section(title: String, questionStem: String, firstOption: String, secondOption: String): String =
            "$title\n一、单选题\n" + (1..3).joinToString("\n") { number ->
                "$number. ${questionStem}第${number}项是什么？\nA. $firstOption\nB. $secondOption"
            }

        val questions = section(firstChapter, "基础概念", "正确概念", "其他概念") + "\n\n" +
            section(secondChapter, "作业步骤", "其他步骤", "正确步骤")
        val answers = "$secondChapter\n一、单选题\n1. B\n2. B\n3. B\n\n" +
            "$firstChapter\n一、单选题\n1. A\n2. A\n3. A"

        val result = QuizImportParser.parseDualText(questions, answers)
        assertEquals(listOf("A", "A", "A", "B", "B", "B"), result.questions.map { it.answer.single() })
        assertEquals("其他概念", result.questions[2].options.last().text)
    }

    @Test
    fun unrelatedExplicitAnswerNumbersAreNotMatchedByPosition() {
        val questions = "1. 单选题：哪种颜色是蓝色？\nA. 蓝色\nB. 白色\n" +
            "2. 单选题：哪种颜色是红色？\nA. 紫色\nB. 红色"
        val result = QuizImportParser.parseDualText(questions, "3. B\n4. A")

        assertEquals(2, result.questions.size)
        assertTrue(result.questions.all { it.answer.isEmpty() })
        assertTrue(result.warnings.any { "未匹配" in it.message })
    }

    @Test
    fun unnumberedQuestionsCanStillUseOrderedAnswers() {
        val questions = "单选题：哪种颜色是蓝色？\nA. 蓝色\nB. 白色\n" +
            "单选题：哪种颜色是红色？\nA. 紫色\nB. 红色"
        val result = QuizImportParser.parseDualText(questions, "3. A\n4. B")

        assertEquals(listOf(listOf("A"), listOf("B")), result.questions.map { it.answer })
    }
}
