package com.shiti.quiz.core.importer.parser

import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.importer.model.WordBankSupport
import com.shiti.quiz.importer.parser.QuizImportParser
import com.shiti.quiz.importer.validate.ImportValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExtendedQuestionTypesTest {
    @Test
    fun switchingToJudgeReplacesLegacyOptionsAndNormalizesAnswer() {
        val source = Question(
            type = QuestionType.SINGLE,
            question = "题干",
            options = listOf(
                Option("A", "旧选项 A"),
                Option("B", "旧选项 B"),
                Option("C", "旧选项 C"),
                Option("D", "旧选项 D")
            ),
            answer = listOf("C")
        )
        val converted = QuestionTypeSupport.normalizeAfterTypeChange(source, QuestionType.JUDGE)

        assertEquals(listOf(Option("A", "正确"), Option("B", "错误")), converted.options)
        assertTrue(converted.answer.isEmpty())
        assertTrue(converted.clozeItems.isEmpty())
        assertTrue(converted.subQuestions.isEmpty())
    }

    @Test
    fun structuredBlankCanUseTemporaryReferencePerBlank() {
        val question = Question(
            type = QuestionType.BLANK,
            question = "（ ）和（ ）",
            blankAnswers = listOf(emptyList(), emptyList())
        )
        val result = AnswerEvaluator.evaluate(
            question = question,
            userAnswer = listOf("甲", "乙"),
            temporaryReferenceAnswer = listOf("甲", "乙")
        )

        assertTrue(result.autoScored)
        assertTrue(result.correct)
    }

    @Test
    fun indefiniteSectionIsDistinctAndSupportsPartialCredit() {
        val text = """
            一、不定项选择题
            1. 下列关于行政许可的说法正确的有：
            A. 依法设立的行政许可原则上不得转让
            B. 行政许可依法应当听证
            C. 行政机关作出的准予行政许可决定应当公开
            D. 行政许可均具有排他性
            答案：A,C
        """.trimIndent()
        val parsed = QuizImportParser.parseStandardText(text).questions.single()
        assertEquals(QuestionType.INDEFINITE, parsed.type)
        assertEquals(listOf("A", "C"), parsed.answer)

        val exact = AnswerEvaluator.evaluate(parsed, listOf("C", "A"))
        assertTrue(exact.autoScored)
        assertTrue(exact.correct)
        assertEquals(1.0, exact.scoreFraction, 1e-6)

        val partial = AnswerEvaluator.evaluate(parsed, listOf("A"))
        assertTrue(partial.autoScored)
        assertFalse(partial.correct)
        assertEquals(0.5, partial.scoreFraction, 1e-6)

        val wrongIncluded = AnswerEvaluator.evaluate(parsed, listOf("A", "D"))
        assertTrue(wrongIncluded.autoScored)
        assertFalse(wrongIncluded.correct)
        assertEquals(0.0, wrongIncluded.scoreFraction, 1e-6)
    }

    @Test
    fun wordBankSevenChooseFiveAndFifteenChooseTenParseAndPartiallyScore() {
        val sevenChooseFive = """
            四、七选五
            Passage intro. (1) ___ First gap. (2) ___ Second gap. (3) ___ Third gap. (4) ___ Fourth gap. (5) ___ Fifth gap.
            A. Option A text
            B. Option B text
            C. Option C text
            D. Option D text
            E. Option E text
            F. Option F text
            G. Option G text
            答案：1.C 2.A 3.G 4.B 5.E
        """.trimIndent()
        val parsed75 = QuizImportParser.parseStandardText(sevenChooseFive).questions.single()
        assertEquals(QuestionType.WORD_BANK, parsed75.type)
        assertEquals(7, parsed75.options.size)
        assertEquals(listOf("C", "A", "G", "B", "E"), parsed75.answer)
        assertTrue(WordBankSupport.hasCompleteReference(parsed75))

        val partialEval = AnswerEvaluator.evaluate(parsed75, listOf("C", "A", "D", "B", "F"))
        assertTrue(partialEval.autoScored)
        assertFalse(partialEval.correct)
        assertEquals(0.6, partialEval.scoreFraction, 1e-6)

        val letters = ('A'..'O').toList()
        val bankLines = letters.joinToString("\n") { "$it) word_$it" }
        val tenBlanks = (1..10).joinToString(" ") { "word ($it) ____" }
        val fifteenChooseTen = """
            五、十五选十
            $tenBlanks
            $bankLines
            答案：1.A 2.I 3.K 4.O 5.C 6.M 7.D 8.J 9.E 10.N
        """.trimIndent()
        val parsed1510 = QuizImportParser.parseStandardText(fifteenChooseTen).questions.single()
        assertEquals(QuestionType.WORD_BANK, parsed1510.type)
        assertEquals(15, parsed1510.options.size)
        assertEquals(('A'..'O').map { it.toString() }, parsed1510.options.map { it.key })
        assertEquals(listOf("A", "I", "K", "O", "C", "M", "D", "J", "E", "N"), parsed1510.answer)
    }

    @Test
    fun matchingSectionParsesRightPoolAndLeftSubQuestions() {
        val text = """
            六、段落匹配题
            A. Paragraph about solar energy
            B. Paragraph about wind power
            C. Paragraph about tidal energy
            1. Electricity generated from ocean waves.
            2. Harnessing sunlight with photovoltaic cells.
            3. Turbines driven by atmospheric airflow.
            答案：1.C 2.A 3.B
        """.trimIndent()
        val parsed = QuizImportParser.parseStandardText(text).questions.single()
        assertEquals(QuestionType.MATCHING, parsed.type)
        assertEquals(listOf("A", "B", "C"), parsed.options.map { it.key })
        assertEquals(3, parsed.subQuestions.size)
        assertEquals(listOf("C", "A", "B"), parsed.subQuestions.map { it.answer.single() })

        val partial = AnswerEvaluator.evaluate(parsed, listOf("C", "B", "B"))
        assertTrue(partial.autoScored)
        assertFalse(partial.correct)
        assertEquals(2.0 / 3.0, partial.scoreFraction, 1e-6)
    }

    @Test
    fun orderingQuestionPreservesExactSequenceInParsingAndScoring() {
        val text = """
            七、排序题
            1. 将下列句子重新排列，最恰当的顺序是：
            A. 然后进行数据清洗
            B. 最后生成汇总报告
            C. 首先明确分析目标
            D. 接着开展统计建模
            答案：C→A→D→B
        """.trimIndent()
        val parsed = QuizImportParser.parseStandardText(text).questions.single()
        assertEquals(QuestionType.ORDERING, parsed.type)
        assertEquals(listOf("C", "A", "D", "B"), parsed.answer)

        assertTrue(AnswerEvaluator.evaluate(parsed, listOf("C", "A", "D", "B")).correct)
        assertFalse(AnswerEvaluator.evaluate(parsed, listOf("A", "B", "C", "D")).correct)
        assertEquals(0.0, AnswerEvaluator.evaluate(parsed, listOf("A", "B", "C", "D")).scoreFraction, 1e-6)

        val circledText = """
            1. 【排序题】下列步骤正确排序是：
            ① 启动引擎
            ② 到达目的地
            ③ 系好安全带
            答案：③①②
        """.trimIndent()
        val circled = QuizImportParser.parseStandardText(circledText).questions.single()
        assertEquals(QuestionType.ORDERING, circled.type)
        assertEquals(3, circled.options.size)
        assertEquals(listOf("C", "A", "B"), circled.answer)
    }

    @Test
    fun readingComprehensionSupportsMultiPassageDualAnswersAndPartialCredit() {
        val questionText = """
            一、阅读理解
            Passage 1
            Technology transforms communication speed and reach across continents.
            1. What does technology transform?
            A. Communication speed
            B. Ocean depth
            2. Which advantages are mentioned? (多选题)
            A. Speed
            B. Reach
            C. Costlessness

            Passage 2
            Renewable energy reduces carbon emissions significantly.
            3. (判断题) Renewable energy increases carbon emissions.
            4. Briefly state the main effect. (简答题)
        """.trimIndent()
        val answerText = """
            一、阅读理解
            1. A
            2. AB
            3. 错误
            4. It reduces carbon emissions significantly.
        """.trimIndent()

        val result = QuizImportParser.parseDualText(questionText, answerText)
        assertEquals(2, result.questions.size)
        assertTrue(result.questions.all { it.type == QuestionType.READING })

        val q1 = result.questions[0]
        assertTrue("communication speed" in q1.question.lowercase())
        assertEquals(2, q1.subQuestions.size)
        assertEquals(QuestionType.SINGLE, q1.subQuestions[0].type)
        assertEquals(listOf("A"), q1.subQuestions[0].answer)
        assertEquals(QuestionType.MULTIPLE, q1.subQuestions[1].type)
        assertEquals(listOf("A", "B"), q1.subQuestions[1].answer)
        assertTrue(ReadingSupport.hasCompleteAutoReference(q1))

        val evalFull = AnswerEvaluator.evaluate(q1, listOf("A", """["A","B"]"""))
        assertTrue(evalFull.autoScored)
        assertTrue(evalFull.correct)
        assertEquals(1.0, evalFull.scoreFraction, 1e-6)

        val evalPartial = AnswerEvaluator.evaluate(q1, listOf("A", "A"))
        assertTrue(evalPartial.autoScored)
        assertFalse(evalPartial.correct)
        assertEquals(0.5, evalPartial.scoreFraction, 1e-6)

        val q2 = result.questions[1]
        assertEquals(QuestionType.JUDGE, q2.subQuestions[0].type)
        assertEquals(QuestionType.SHORT, q2.subQuestions[1].type)
        assertFalse(ReadingSupport.hasCompleteAutoReference(q2))
    }

    @Test
    fun shortSubjectiveAliasesRecognizedAcrossSectionsAndInlineTags() {
        val text = """
            1. 【翻译题】将下面句子译成中文：Knowledge is power.
            答案：知识就是力量。

            2. 【编程题】编写函数计算斐波那契数列。
            答案：fun fib(n: Int): Int = if (n <= 1) n else fib(n - 1) + fib(n - 2)

            一、计算题
            3. 求解 x + 3 = 10。
            答案：x = 7

            二、作文题
            4. 以“坚持”为题写一篇短文。
            答案：示例范文，结构清晰，论证充分。
        """.trimIndent()
        val questions = QuizImportParser.parseStandardText(text).questions
        assertEquals(4, questions.size)
        assertTrue(questions.all { it.type == QuestionType.SHORT })
        assertEquals(1, questions[3].answer.size)
        assertTrue(questions[3].answer.single().startsWith("示例范文"))
    }

    @Test
    fun excelTableImportHandlesClozeAndAllExtendedTypes() {
        val csv = """
            题号,题型,题干,选项A,选项B,选项C,选项D,子题,答案,解析
            1,完形填空,"She (1) ___ to (2) ___.",,,,,1. A. go B. goes C. went D. going|2. A. at B. in C. on D. to,1.B 2.D,第三人称单数
            2,不定项选择题,下列说法正确的有：,一,二,三,四,,"A,C",不定项答案
            3,选词填空,"(1)___ (2)___",apple,banana,cherry,date,,1.C 2.A,选词解析
            4,排序题,整理流程：,发布,编码,需求,测试,,C→B→D→A,先需求后编码测试发布
            5,匹配题,人物匹配,科学家,诗人,画家,,"1.李白|2.牛顿","1.B 2.A",人物对应
            6,阅读理解,"短文正文...",,,,,"[ {""number"":""1"",""type"":""single"",""question"":""主旨是？"",""options"":[{""key"":""A"",""text"":""科技""},{""key"":""B"",""text"":""历史""}],""answer"":[""A""]},{""number"":""2"",""type"":""judge"",""question"":""正确吗？"",""answer"":[""正确""]} ]",,综合解析
        """.trimIndent()
        val questions = QuizImportParser.parseStandardText(csv).questions
        assertEquals(
            listOf(
                QuestionType.CLOZE,
                QuestionType.INDEFINITE,
                QuestionType.WORD_BANK,
                QuestionType.ORDERING,
                QuestionType.MATCHING,
                QuestionType.READING
            ),
            questions.map { it.type }
        )
        assertEquals(listOf("B", "D"), questions[0].clozeItems.map { it.answer })
        assertEquals(listOf("A", "C"), questions[1].answer)
        assertEquals(listOf("C", "A"), questions[2].answer)
        assertEquals(listOf("C", "B", "D", "A"), questions[3].answer)
        assertEquals(listOf("B", "A"), questions[4].subQuestions.map { it.answer.single() })
        assertEquals(2, questions[5].subQuestions.size)
        assertEquals(QuestionType.JUDGE, questions[5].subQuestions[1].type)

        val warnings = ImportValidator.validate(questions)
        assertTrue(warnings.none { it.level.name == "ERROR" }, warnings.joinToString { "${it.level}:${it.message}" })
        assertEquals("不定项选择题", QuestionTypeSupport.label(QuestionType.INDEFINITE))
    }
}
