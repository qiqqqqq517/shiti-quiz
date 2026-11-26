package com.shiti.quiz.core.importer.parser

import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.importer.model.MatchingSupport
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.WarningLevel
import com.shiti.quiz.importer.model.WordBankSupport
import com.shiti.quiz.importer.parser.QuizImportParser
import com.shiti.quiz.importer.validate.ImportValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CetPaperImportTest {
    @Test
    fun fullCetMarkdownPaperAndDualAnswersImportAcrossAllFourParts() {
        val paper = """
            # 2023 年 06 月大学英语六级考试真题（第 1 套）

            ## Part I / Writing / (30 minutes)

            **Directions:** _For this part, you are allowed 30 minutes to write an essay that begins with the sentence "**Today there is a growing awareness that mental well-being needs to be given as much attention as physical health.**" You should write at least <u>150</u> words but no more than <u>200</u> words._

            ## Part II / Listening Comprehension / (25 minutes)

            ### Section A

            **Directions:** _In this section, you will hear two long conversations._

            **Questions 1 and 2 are based on the conversation you have just heard.**

            1. A) It was spacious and tranquil.  
               C) It was convenient for shopping.  
               B) It was near a noisy subway.  
               D) It was tiny and noisy.

            2. A) Change his major next term.  
               B) Move to another apartment.  
               C) Share a flat with his cousin.  
               D) Apply for a dorm room.

            ## Part III / Reading Comprehension / (40 minutes)

            ### Section A

            **Directions:** _In this section, there is a passage with ten blanks. You are required to select one word for each blank from a list of choices given in a word bank following the passage._

            Researchers studied how people respond to praise <u>&emsp;26&emsp;</u> and found surprising patterns. Even tiny gestures can <u>&emsp;27&emsp;</u> trust, while exaggerated flattery may <u>&emsp;28&emsp;</u> skepticism. In daily life, <u>&emsp;29&emsp;</u> feedback works best when it highlights concrete effort rather than innate talent. Many teachers now <u>&emsp;30&emsp;</u> process-focused remarks to encourage growth mindset.

            |               |              |
            | ------------- | ------------ |
            | A) affirm     | I) genuine   |
            | B) foster     | J) rarely    |
            | C) provoke    | K) regularly |
            | D) reject     | L) sincerely |
            | E) rely       | M) subtle    |
            | F) trigger    | N) typical   |
            | G) value      | O) urgent    |
            | H) mend       |              |

            ### Section **B**

            **Directions**: _In this section, you are going to read a passage with ten statements attached to it. Each paragraph is marked with a letter._

            **Treasure Fever**

            A) Most visitors come to Cape Canaveral for rocket launches and beaches.

            G) Founded by L. L. Nunn in 1917, exploration required years of offshore mapping.

            I) Federal courts ruled under maritime law in favor of sovereign ownership claims.

            M) Archaeologists and salvors disagree on how underwater discoveries should be preserved.

            36. Visitors mainly travel to Cape Canaveral to watch launches and enjoy the coast.
            37. A pioneer named L. L. Nunn started an initiative back in 1917.
            38. Court decisions applied federal maritime rules regarding original ownership.
            39. Tension persists over preserving artifacts recovered from sunken vessels.

            ### Section C

            **Directions:** _There are 2 passages in this section. Each passage is followed by some questions._

            #### Passage One

            **Questions 46 and 47 are based on the following passage.**

            Could people get by without the internet? Digitisation makes daily errands dependent on connectivity, leaving underprivileged groups excluded.

            46. Why is opting out of the internet a privilege?  
                A) Most daily tasks rely on digital access.  
                C) Only wealthy people dislike online news.  
                B) Offline errands are much cheaper today.  
                D) Connectivity has declined nationwide.

            47. What does the author urge society to provide?  
                A) Broader broadband access for the underprivileged.  
                B) Stricter limits on mobile apps.  
                C) Higher fees for social networks.  
                D) Compulsory coding lessons.

            ## Part IV / Translation / (30 minutes)

            **Directions:** _For this part, you are allowed 30 minutes to translate a passage from Chinese into English. You should write your answer on **Answer Sheet 2**._

            近年来，越来越多的<u>中国文化</u>（Chinese culture）产品走向全球市场，日益受到海外消费者的青睐。
        """.trimIndent()

        // 单卷无答案导入：无 ERROR、题型与顺序准确
        val singleResult = QuizImportParser.parseStandardText(paper)
        val singleErrors = (singleResult.warnings + ImportValidator.validate(singleResult.questions))
            .filter { it.level == WarningLevel.ERROR }
        assertTrue(singleErrors.isEmpty(), "Expected 0 errors, got: $singleErrors")
        assertEquals(0, singleResult.diagnostics.answeredCount)
        assertEquals(
            listOf(
                QuestionType.SHORT,
                QuestionType.SINGLE,
                QuestionType.SINGLE,
                QuestionType.WORD_BANK,
                QuestionType.MATCHING,
                QuestionType.READING,
                QuestionType.SHORT
            ),
            singleResult.questions.map { it.type }
        )
        assertEquals(listOf("A", "B", "C", "D"), singleResult.questions[1].options.map { it.key })
        assertEquals(5, WordBankSupport.countBlankMarkers(singleResult.questions[3].question))
        assertEquals(('A'..'O').map { it.toString() }, singleResult.questions[3].options.map { it.key })
        assertEquals(listOf("A", "G", "I", "M"), singleResult.questions[4].options.map { it.key })
        assertEquals(4, singleResult.questions[4].subQuestions.size)
        assertEquals(listOf("A", "B", "C", "D"), singleResult.questions[5].subQuestions[0].options.map { it.key })

        // 双文件带答案导入：Listening + WordBank(含I/M/O) + Matching(含G/I/M) + Reading + Writing + Translation 全部命中
        val answers = """
            Part I Writing
            Today there is a growing awareness that mental well-being needs attention alongside physical health.

            1. A  2. C
            26. L  27. B  28. F  29. I  30. A
            36. A  37. G  38. I  39. M
            46. A  47. A

            Part IV Translation
            In recent years, an increasing number of Chinese cultural products have entered the global market.
        """.trimIndent()

        val dualResult = QuizImportParser.parseDualText(paper, answers)
        val dualWarnings = dualResult.warnings + ImportValidator.validate(dualResult.questions)
        assertTrue(dualWarnings.isEmpty(), "Expected 0 warnings in dual import, got: $dualWarnings")
        assertEquals(7, dualResult.diagnostics.answeredCount)
        assertEquals(listOf("L", "B", "F", "I", "A"), dualResult.questions[3].answer)
        assertTrue(WordBankSupport.hasCompleteReference(dualResult.questions[3]))
        assertEquals(listOf("A", "G", "I", "M"), dualResult.questions[4].subQuestions.map { it.answer.single() })
        assertTrue(MatchingSupport.hasCompleteReference(dualResult.questions[4]))
        assertEquals(listOf("A", "A"), dualResult.questions[5].subQuestions.map { it.answer.single() })
        assertTrue(ReadingSupport.hasCompleteAutoReference(dualResult.questions[5]))
        assertEquals(
            "In recent years, an increasing number of Chinese cultural products have entered the global market.",
            dualResult.questions[6].answer.single()
        )
        assertEquals(1.0, AnswerEvaluator.evaluate(dualResult.questions[3], listOf("L", "B", "F", "I", "A")).scoreFraction, 1e-6)
        assertEquals(0.5, AnswerEvaluator.evaluate(dualResult.questions[4], listOf("A", "G", "A", "A")).scoreFraction, 1e-6)
    }

    @Test
    fun listeningOmittedSetThreeAndPlainTextWordBankBlanksWorkWithoutFakeQuestions() {
        val set3 = """
            # 2023 年 06 月大学英语四级考试真题（第 3 套）

            ## Part I / Writing / (30 minutes)

            Directions: Write an essay on college students doing community service.

            ## Part II / Listening Comprehension / (25 minutes)

            **特别说明**：由于多题多卷，本套试卷不再提供听力部分。

            ## Part III / Reading Comprehension / (40 minutes)

            ### Section A

            Directions: In this section, there is a passage with ten blanks.

            Scientists spent 30 minutes observing how we  26  between facts and possibilities. Some confusion is  27  by unclear wording, and the gap may  28  over time. Still, careful speakers try to  29  misunderstandings early.

            A) activate  E) escalate  I) resolve
            B) amplify   F) factual   J) distinguish
            C) clarify   G) manifest  K) deliberate
            D) dispute   H) narrow    L) verify

            ### Section B

            Directions: In this section, you are going to read a passage with ten statements attached to it.

            Why We Need Tiny Colleges

            A) Smallness lets communities focus on human flourishing.
            B) Large universities prioritize scale over personal mentorship.
            C) Residential ranches teach labor alongside liberal arts.
            D) Simplicity helps keep college tuition affordable.

            36. Simplicity helps control the cost of higher education.
            37. Smallness helps students develop fully as human beings.

            ### Section C

            Directions: There are 2 passages in this section.

            #### Passage One

            Processed foods are engineered for speed and convenience, often triggering cravings similar to habits.

            46. Why are processed foods hard to resist?
                A) They trigger rapid reward cravings.
                B) They require home cooking skills.
                C) They contain only natural ingredients.
                D) They are rarely advertised.

            ## Part IV / Translation / (30 minutes)

            中国政府一直大力推行义务教育，以使每个儿童都享有受教育的机会。
        """.trimIndent()

        val result = QuizImportParser.parseStandardText(set3)
        val errors = (result.warnings + ImportValidator.validate(result.questions))
            .filter { it.level == WarningLevel.ERROR }
        assertTrue(errors.isEmpty(), "Expected 0 errors, got: $errors")
        assertEquals(
            listOf(
                QuestionType.SHORT,
                QuestionType.WORD_BANK,
                QuestionType.MATCHING,
                QuestionType.READING,
                QuestionType.SHORT
            ),
            result.questions.map { it.type }
        )
        assertFalse(result.questions.any { "不再提供听力" in it.question })
        val wordBank = result.questions[1]
        assertEquals("26-29", wordBank.number)
        assertEquals(4, WordBankSupport.countBlankMarkers(wordBank.question))
        assertTrue("30 minutes" in wordBank.question)
    }

    @Test
    fun wordBankRecoversRangeWhenPaperHasDuplicateBlankNumberTypo() {
        val typoPaper = """
            ## Part III / Reading Comprehension / (40 minutes)

            ### Section A

            Directions: In this section, there is a passage with ten blanks.

            Morocco built a plant <u>&emsp;26&emsp;</u> in the desert, <u>&emsp;27&emsp;</u> to open soon. Supply comes <u>&emsp;28&emsp;</u> from abroad while demand keeps <u>&emsp;29&emsp;</u> every year, making solar a <u>&emsp;30&emsp;</u> goal. It can be a <u>&emsp;32&emsp;</u> for countries that <u>&emsp;32&emsp;</u> on imports, showing <u>&emsp;33&emsp;</u>, staying <u>&emsp;34&emsp;</u>, and proving <u>&emsp;35&emsp;</u> how practical solar is.

            A) affordable  B) crucial  C) depend  D) just  E) located  F) mostly  G) pioneer  H) potential  I) rising  J) scheduled

            答案：26.E 27.J 28.F 29.I 30.B 31.G 32.C 33.H 34.A 35.D
        """.trimIndent()

        val result = QuizImportParser.parseStandardText(typoPaper)
        val wb = result.questions.single()
        assertEquals(QuestionType.WORD_BANK, wb.type)
        assertEquals("26-35", wb.number)
        assertEquals(listOf("E", "J", "F", "I", "B", "G", "C", "H", "A", "D"), wb.answer)
    }

    @Test
    fun markdownTranslationStudyNotesExtractAllPassagesAndReferenceAnswers() {
        val studyMarkdown = """
            [toc]

            # 2022.06（一）翻译

            卢沟桥位于天安门广场西南15公里处，横跨永定河，是北京现存最古老的多拱石桥。

            ## 参考答案

            卢沟桥位于天安门广场西南15公里处，横跨永定河，是北京现存最古老的多拱石桥。

            Located 15 kilometers southwest of Tian'anmen Square, the Lugou Bridge spans the Yongding River.

            ## 重点

            | 中文 | 英文 |
            | :--: | :--: |
            | 横跨 | span |

            # 2022.06（二）翻译

            赵州桥建于隋朝，主体结构至今完好无损。

            ## 参考答案

            The Zhaozhou Bridge was built during the Sui Dynasty and remains intact today.
        """.trimIndent()

        val result = QuizImportParser.parseStandardText(studyMarkdown)
        val warnings = result.warnings + ImportValidator.validate(result.questions)
        assertTrue(warnings.isEmpty(), "Expected 0 warnings, got: $warnings")
        assertEquals(2, result.questions.size)
        assertTrue(result.questions.all { it.type == QuestionType.SHORT })
        assertTrue("Lugou Bridge" in result.questions[0].answer.single())
        assertTrue("横跨 — span" in result.questions[0].analysis)
        assertTrue("Zhaozhou Bridge" in result.questions[1].answer.single())
    }

    @Test
    fun bracketAndTwoColumnInlineOptionsPlusCompactRangeAnswersWorkAcrossCetPaper() {
        val paper = """
            ## Part II / Listening Comprehension / (25 minutes)

            **Questions 1 to 4 are based on the news report you have just heard.**

            1. [A] Solar panels are cheaper.   [C] Battery plants expanded.
               [B] Wind turbines slowed down.  [D] Grid losses increased.
            2. A) By cutting tariffs.  B) By adding subsidies.
               C) By training engineers.  D) By opening ports.
            3. (A) Next Monday.  (B) Next Wednesday.  (C) This Friday.  (D) Tomorrow.
            4. [A] Wait for approval.  [B] Cancel the trip.
               [C] Revise the budget.  [D] Hire a consultant.

            ## Part III / Reading Comprehension / (40 minutes)

            ### Section A

            Directions: In this section, there is a passage with five blanks.

            Teams perform better when goals stay (26)____ and feedback arrives (27)____. Over time, shared habits (28)____ trust while reducing (29)____ mistakes, creating a (30)____ culture.

            [A] clear  [E] foster  [I] positive
            [B] daily  [F] fragile [J] routine
            [C] costly [G] timely  [K] silent

            ### Section B

            Directions: In this section, you are going to read a passage with statements attached to it. Each paragraph is marked with a letter.

            **Working Together**

            [A] Clear expectations prevent duplicate work across distributed teams.
            [I] Regular check-ins catch small misunderstandings before release.
            [K] Shared retrospectives turn post-launch lessons into durable habits.

            36. Frequent syncs help surface minor issues early.
            37. Documented goals keep remote contributors aligned.
            38. Team reviews convert past mistakes into lasting practices.

            ### Section C

            Directions: There are 2 passages in this section.

            #### Passage One

            Urban parks cool summer streets by providing shade and moisture across crowded districts.

            46. How do city parks lower street temperatures?
                [A] Through tree shade and evaporation.  [C] By blocking morning traffic.
                [B] By reflecting radar signals.         [D] With heated pavement sensors.

            47. Where are cooling effects strongest?
                A) Across crowded districts.  B) Along empty highways.
                C) Inside underground malls.  D) Near industrial chimneys.
        """.trimIndent()

        val answers = """
            1-4 ADCA
            26-30 A G E C I
            36-38 IAK
            46-47 AA
        """.trimIndent()

        val result = QuizImportParser.parseDualText(paper, answers)
        val warnings = result.warnings + ImportValidator.validate(result.questions)
        assertTrue(warnings.isEmpty(), "Expected 0 warnings, got: $warnings")

        assertEquals(
            listOf(
                QuestionType.SINGLE,
                QuestionType.SINGLE,
                QuestionType.SINGLE,
                QuestionType.SINGLE,
                QuestionType.WORD_BANK,
                QuestionType.MATCHING,
                QuestionType.READING
            ),
            result.questions.map { it.type }
        )

        // 验证双栏 A/C + B/D 行拆解及 A..D 顺序还原
        assertEquals(listOf("A", "B", "C", "D"), result.questions[0].options.map { it.key })
        assertEquals("Solar panels are cheaper.", result.questions[0].options[0].text)
        assertEquals("Wind turbines slowed down.", result.questions[0].options[1].text)
        assertEquals("Battery plants expanded.", result.questions[0].options[2].text)
        assertEquals(listOf("A", "D", "C", "A"), result.questions.take(4).map { it.answer.single() })

        // 验证 Word Bank 保留 26-30 真实空号标签及摘要，以及 [A]/[E]/[I] 池与分组答案
        val wb = result.questions[4]
        assertEquals(9, wb.options.size)
        assertEquals(listOf("A", "G", "E", "C", "I"), wb.answer)
        assertEquals(listOf("26", "27", "28", "29", "30"), WordBankSupport.slotLabels(wb))
        assertEquals("26.A 27.G 28.E 29.C 30.I", WordBankSupport.answerSummary(wb))

        // 验证 Matching [I][K] 答案与 Section C 双栏同航选项
        assertEquals(listOf("I", "A", "K"), result.questions[5].subQuestions.map { it.answer.single() })
        val reading = result.questions[6]
        assertEquals(listOf("A", "B", "C", "D"), reading.subQuestions[0].options.map { it.key })
        assertEquals(listOf("A", "A"), reading.subQuestions.map { it.answer.single() })
    }
}
