package com.shiti.quiz.importer.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LooseImportReviewRegressionTest {
    @Test
    fun listTimesAndRatiosRemainQuestionBody() {
        val result = QuizImportParser.parseStandardText(
            "1. 请按计划完成以下事项。\n- 8:00 开始签到\n- 9:30 进入考场\n- 16:9 的图表放在最后"
        )
        assertEquals(listOf("1"), result.questions.map { it.number })
        val question = result.questions.single().question
        listOf("- 8:00 开始签到", "- 9:30 进入考场", "- 16:9 的图表放在最后").forEach {
            assertTrue(question, it in question)
        }
    }

    @Test
    fun answerSectionResumeKeepsFollowingQuestionBodiesOutOfAnswerMap() {
        val input = """
            1. 安全帽的主要作用是（ ）
            A. 保护头部
            B. 装饰作用
            C. 增加重量
            D. 无实际作用

            2. 雨天驾驶时应注意哪些事项（ ）
            A. 降低车速
            B. 加大跟车距离
            C. 急打方向
            D. 紧急制动

            3. 施工现场临时用电应做到（ ）
            A. 专人管理
            B. 随意接线
            C. 规范布线
            D. 私拉乱接

            答案解析
            1.【答案】A【解析】安全帽用于保护头部。
            2.【答案】AB【解析】雨天路滑，应降低车速并保持安全距离。
            3.【答案】AC【解析】临时用电应规范管理。

            5. 进入受限空间作业前应确认哪些事项（ ）
            A. 通风检测
            B. 办理作业票
            C. 直接进入
            D. 佩戴防护用品

            6. 灭火器压力表指针在绿色区域表示（ ）
            A. 压力正常
            B. 压力不足
            C. 压力过高
            D. 设备报废
        """.trimIndent()

        val questions = QuizImportParser.parseStandardText(input).questions

        assertEquals(listOf("1", "2", "3", "5", "6"), questions.map { it.number })
        assertEquals(listOf("A", "AB", "AC"), questions.take(3).map { it.answer.joinToString("") })
        assertEquals(listOf("", ""), questions.takeLast(2).map { it.answer.joinToString("") })
        assertTrue(questions[3].question.contains("进入受限空间"))
        assertTrue(questions[4].question.contains("灭火器压力表"))
    }

    @Test
    fun resumedBlankQuestionsWithoutLocalAnswersStayUnansweredAndWarn() {
        val input = """
            一、单选题
            1. 题目一
            A. A项
            B. B项
            参考答案
            1.A

            三、填空题
            3. 中国的首都是____。

            4. 水的化学式是____。
        """.trimIndent()

        val result = QuizImportParser.parseStandardText(input)
        val blanks = result.questions.filter { it.number in setOf("3", "4") }

        assertEquals(listOf("3", "4"), blanks.map { it.number })
        assertEquals(listOf(emptyList<String>(), emptyList<String>()), blanks.map { it.answer })
        assertTrue(result.warnings.any { it.questionNumber == "3" })
        assertTrue(result.warnings.any { it.questionNumber == "4" })
    }

    @Test
    fun typedSubjectiveQuestionsResumeAfterAnswerSectionWithoutOwnAnswers() {
        val input = """
            一、单选题
            1. 题目一
            A. A项
            B. B项
            答案解析
            1.A

            2. [简答题] 请说明设备启动前的检查事项。
            3. [填空题] 设备状态应保持____。
        """.trimIndent()

        val result = QuizImportParser.parseStandardText(input)
        val resumed = result.questions.filter { it.number in setOf("2", "3") }

        assertEquals(listOf("2", "3"), resumed.map { it.number })
        assertTrue(resumed.all { it.answer.isEmpty() })
        assertTrue(result.warnings.any { it.questionNumber == "2" })
        assertTrue(result.warnings.any { it.questionNumber == "3" })
    }

    @Test
    fun qNumberInProseIsNotRewrittenAsQuestionBoundary() {
        val result = QuizImportParser.parseStandardText(
            "1. 根据经营资料,评价企业情况。\nQ4: 营收增长 20%,但成本下降。"
        )
        assertEquals(listOf("1"), result.questions.map { it.number })
        assertTrue("Q4: 营收增长 20%,但成本下降。" in result.questions.single().question)
    }

    @Test
    fun numberedMarkdownStudyHeadingsKeepBothCompleteNotes() {
        val text = "# 1. Great Wall\n请翻译长城介绍。\n## 参考答案\nA long wall in northern China.\n\n# 2. Forbidden City\n请翻译故宫介绍。\n## 参考答案\nA palace complex in Beijing."
        val normalized = QuestionTextNormalizer.normalize(text)
        assertTrue("# 1. Great Wall" in normalized)
        assertTrue("# 2. Forbidden City" in normalized)
        val questions = QuizImportParser.parseStandardText(text).questions
        assertEquals(listOf("1", "2"), questions.map { it.number })
        assertEquals(listOf("请翻译长城介绍。", "请翻译故宫介绍。"), questions.map { it.question })
        assertEquals(listOf(listOf("A long wall in northern China."), listOf("A palace complex in Beijing.")), questions.map { it.answer })
    }

    @Test
    fun numberedSectionHeadingIsNotPromotedToQuestion() {
        val input = "## 1. 基础知识\n11. 下列哪项是蓝色?\nA. 蓝色\nB. 白色\n答案:A\n\n## 2. 应用\n12. 下列哪项是白色?\nA. 蓝色\nB. 白色\n答案:B"
        val normalized = QuestionTextNormalizer.normalize(input)
        assertTrue("## 1. 基础知识" in normalized)
        assertTrue("## 2. 应用" in normalized)
        assertEquals(listOf("11", "12"), QuizImportParser.parseStandardText(input).questions.map { it.number })
    }

    @Test
    fun explicitMarkdownQuestionHeadingsStillImport() {
        val text = "### **1. 下列哪项是蓝色?**\n- **A.** 蓝色\n- **B.** 白色\n**答案:** A\n\n## 2. 下列哪项是白色?\n* A. 蓝色\n* B. 白色\n答案:B"
        val questions = QuizImportParser.parseStandardText(text).questions
        assertEquals(listOf("1", "2"), questions.map { it.number })
        assertEquals(listOf("下列哪项是蓝色?", "下列哪项是白色?"), questions.map { it.question })
        assertEquals(listOf(listOf("A"), listOf("B")), questions.map { it.answer })
    }

    @Test
    fun prefixEmphasisDoesNotConsumeAnUnrelatedEmphasizedEnding() {
        val text = "**1. 说明** 与 **末尾强调**\n答案:保留正文。"
        val question = QuizImportParser.parseStandardText(text).questions.single()
        assertEquals("说明 与 **末尾强调**", question.question)
    }

    @Test
    fun wholeQuestionEmphasisKeepsInnerEmphasis() {
        val text = "**1. 说明 **重点** 的含义。**\n答案:保留重点。"
        val question = QuizImportParser.parseStandardText(text).questions.single()
        assertEquals("说明 **重点** 的含义。", question.question)
    }

    @Test
    fun singleLineFenceDoesNotHideTheFollowingQuestion() {
        val text = "1. 说明代码示例。\n```python print(1)```\n答案:输出数字。\n\n### 2. 下列哪项是蓝色?\nA. 蓝色\nB. 白色\n答案:A"
        val questions = QuizImportParser.parseStandardText(text).questions
        assertEquals(listOf("1", "2"), questions.map { it.number })
        assertTrue("print(1)" in questions[0].question)
        assertEquals(listOf("A"), questions[1].answer)
    }

    @Test
    fun pythonAndJavadocNumberedCommentsKeepTheirMarkers() {
        val code = "# 1. print(value)\n/**\n * 1. reset(value)\n */"
        val text = "1. 编程题:说明代码注释。\n$code\n答案:编号属于注释。"
        val question = QuizImportParser.parseStandardText(text).questions.single()
        assertEquals("1", question.number)
        listOf("# 1. print(value)", "* 1. reset(value)").forEach {
            assertTrue(question.question, it in question.question)
        }
    }

    @Test
    fun englishCodeFieldsRemainInTheQuestionBody() {
        val code = "Answer: result = compute(value);\nExplanation: cache = result;\nAnswer: while (true) { break Answer; }"
        val text = "1. 编程题:解释以下代码。\n$code\n答案:计算后退出循环。"
        val question = QuizImportParser.parseStandardText(text).questions.single()
        val normalizedCode = code.replace(Regex("""\s+"""), " ")
        val normalizedQuestion = question.question.replace(Regex("""\s+"""), " ")
        assertTrue(normalizedQuestion, normalizedCode in normalizedQuestion)
        assertEquals(listOf("计算后退出循环。"), question.answer)
    }

    @Test
    fun englishAnswerAndExplanationArePreservedForChineseShortQuestion() {
        val question = QuizImportParser.parseStandardText(
            "1. 简答题：请说明设备启动前的检查流程。\nAnswer: Check the battery before starting.\nExplanation: This prevents failure."
        ).questions.single()

        assertEquals(listOf("Check the battery before starting."), question.answer)
        assertEquals("This prevents failure.", question.analysis)
    }

    @Test
    fun englishQuestionPrefixCanStartAnUnoptionedShortQuestion() {
        val result = QuizImportParser.parseStandardText(
            "Question 12: Briefly describe the process.\nAnswer: Plants convert light into chemical energy."
        )

        assertEquals(listOf("12"), result.questions.map { it.number })
        assertEquals(listOf("Plants convert light into chemical energy."), result.questions.single().answer)
    }

    @Test
    fun englishTextAnswersRemainVerbatim() {
        val text = "1. 填空题:The word is ____.\nAnswer: apple\n\n2. 填空题:The word is ____.\nAnswer: bad\n\n3. 填空题:The word is ____.\nAnswer: cafe"
        val questions = QuizImportParser.parseStandardText(text).questions
        assertEquals(listOf("1", "2", "3"), questions.map { it.number })
        assertEquals(listOf(listOf("apple"), listOf("bad"), listOf("cafe")), questions.map { it.answer })
    }

    @Test
    fun markdownEnglishAnswerKeyMapsAnswersByNumber() {
        val text = "1. 下列哪项是蓝色?\nA. 蓝色\nB. 白色\n\n2. 下列哪项是白色?\nA. 蓝色\nB. 白色\n\n##Answer Key\n2. B\n1. A"
        val questions = QuizImportParser.parseStandardText(text).questions
        assertEquals(listOf("1", "2"), questions.map { it.number })
        assertEquals(listOf(listOf("A"), listOf("B")), questions.map { it.answer })
    }

    @Test
    fun parenthesizedLegalCaseNumberIsNotQuestionNumber() {
        val result = QuizImportParser.parseStandardText("1. 阅读并分析下列裁判文书。\n(2020)最高法民终123号涉及合同效力。")
        assertEquals(listOf("1"), result.questions.map { it.number })
        assertTrue("(2020)最高法民终123号" in result.questions.single().question)
    }

    @Test(timeout = 2_000)
    fun unicodeSeparatorAfterLongFenceRunStaysBounded() {
        val text = 96.toChar().toString().repeat(8_000) + "\u2028tail"
        assertEquals(text, LooseTextStructureNormalizer.normalize(text))
    }

    @Test(timeout = 2_000)
    fun unicodeSeparatorAfterRepeatedEmphasisStaysBounded() {
        val text = "**" + "x**".repeat(2_000) + "\u2028tail"
        assertEquals(text, LooseTextStructureNormalizer.normalize(text))
    }

    @Test(timeout = 2_000)
    fun unicodeSeparatorInControlFlowLabelStaysBounded() {
        val text = "Answer: while {" + " ".repeat(16_000) + "\u2028continue Answer;"
        assertEquals(text, LooseTextStructureNormalizer.normalize(text))
    }

    @Test(timeout = 2_000)
    fun unicodeSeparatorAfterParenthesizedNumberStaysBounded() {
        val text = "(12)" + " ".repeat(16_000) + "\u2028"
        assertTrue(QuestionBlockSplitter.split(text, allowUnnumbered = false).isEmpty())
    }
}
