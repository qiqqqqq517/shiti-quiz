package com.shiti.quiz.ui.screens

import com.shiti.quiz.ai.AiSingleQuestionAnalysis
import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.ui.components.parseCompositeBlankAnswerDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionEditingAnswerRegressionTest {
    private val options = listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙"))
    private fun question(type: QuestionType) = Question(id = "q", type = type, question = "题干", options = options)
    private fun suggestion(value: String) = AiSingleQuestionAnalysis("q", value, null, "解析", "HIGH", false, "")

    @Test fun bankAndPracticeEditorsRetainRepeatedSlotAnswersAndNormalizeJudgeText() {
        listOf(QuestionType.WORD_BANK, QuestionType.MATCHING).forEach { type ->
            assertEquals(listOf("A", "C", "A"), parseBankEditorAnswer("ACA", type, options))
            assertEquals(listOf("A", "C", "A"), parseQuickEditAnswer("A C A", type, options))
            val slots = question(type).copy(question = "___(1) ___(2) ___(3)", answer = listOf("", "", ""))
            assertEquals(listOf("A", "C", "A"), practiceTemporaryAiReferenceAnswer(slots, suggestion("A；C；A")))
            assertTrue(practiceTemporaryAiReferenceAnswer(slots, suggestion("A；Z；A")).isEmpty())
        }
        assertEquals(listOf("A", "B"), parseBankEditorAnswer("AB", QuestionType.MULTIPLE, options))
        assertEquals(listOf("A"), parseBankEditorAnswer("正确", QuestionType.JUDGE, options))
        assertEquals(listOf("B"), parseBankEditorAnswer("错误", QuestionType.JUDGE, options))
    }

    @Test fun unfinishedCompositeBlankSeparatorsRemainInDraft() {
        assertEquals(listOf(listOf("甲", "")), parseCompositeBlankAnswerDraft("甲|"))
        assertEquals(listOf(listOf("甲"), listOf("")), parseCompositeBlankAnswerDraft("甲；"))
        assertEquals(listOf(listOf("甲", "同义"), listOf("")), parseCompositeBlankAnswerDraft("甲|同义;"))
    }

    @Test fun choiceEditorsRejectTheWholeAnswerWhenAnUnknownKeyIsMixedIn() {
        listOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE).forEach { type ->
            listOf("AZ", "A Z", "A;Z", "A because").forEach { raw ->
                assertTrue(parseBankEditorAnswer(raw, type, options).isEmpty())
                assertTrue(parseReviewedQuestionAnswer(raw, type, options).isEmpty())
                assertTrue(parseQuickEditAnswer(raw, type, options).isEmpty())
            }
            assertEquals(listOf("A"), parseBankEditorAnswer("A", type, options))
        }
        assertEquals(listOf("F"), parseQuickEditAnswer("F", QuestionType.SINGLE, options + Option("F", "第六选项")))
        assertEquals(listOf("B"), parseQuickEditAnswer("F", QuestionType.JUDGE, options))
    }

    @Test fun emptyStructuredBlankAcceptsTemporaryAiReferenceWithoutChangingQuestion() {
        val blank = question(QuestionType.BLANK).copy(options = emptyList(), question = "___", blankAnswers = listOf(emptyList()))
        assertFalse(practiceQuestionHasUsableReferenceAnswer(blank))
        assertEquals(listOf("甲"), practiceTemporaryAiReferenceAnswer(blank, suggestion("甲")))
        assertEquals(listOf(emptyList<String>()), blank.blankAnswers)
        assertTrue(practiceTemporaryAiReferenceAnswer(blank, suggestion("甲").copy(needsReview = true)).isEmpty())
    }

    @Test fun editorValidationCoversClozeAndReadingOptionContent() {
        val cloze = question(QuestionType.CLOZE).copy(options = emptyList(), clozeItems = listOf(ClozeItem(1, options, "A")))
        assertNull(validateQuestionEditorDraft(cloze))
        assertNotNull(validateQuestionEditorDraft(cloze.copy(clozeItems = listOf(ClozeItem(1, options + Option("D", ""), "A")))))
        val reading = question(QuestionType.READING).copy(options = emptyList(), subQuestions = listOf(
            SubQuestion(question = "小题", options = options, answer = listOf("A"))
        ))
        assertNull(validateQuestionEditorDraft(reading))
        assertNotNull(validateQuestionEditorDraft(reading.copy(subQuestions = listOf(reading.subQuestions.single().copy(question = "")))))
    }

    @Test fun matchingEditorRejectsAnswersOutsideTheSharedOptions() {
        val matching = Question(
            id = "matching",
            type = QuestionType.MATCHING,
            question = "将配对项与选项匹配。",
            options = listOf(Option("A", "甲"), Option("B", "乙")),
            answer = listOf("A"),
            subQuestions = listOf(
                SubQuestion(number = "1", type = QuestionType.SINGLE, question = "第一项", answer = listOf("A"))
            )
        )

        assertNull(validateQuestionEditorDraft(matching))
        assertNull(validateQuestionEditorDraft(matching.copy(answer = listOf(""), subQuestions = listOf(matching.subQuestions.single().copy(answer = emptyList())))))
        assertNotNull(
            validateQuestionEditorDraft(
                matching.copy(subQuestions = listOf(matching.subQuestions.single().copy(answer = listOf("Z"))))
            )
        )
        assertNotNull(
            validateQuestionEditorDraft(
                matching.copy(subQuestions = listOf(matching.subQuestions.single().copy(answer = listOf("AB"))))
            )
        )
        assertNotNull(validateQuestionEditorDraft(matching.copy(answer = listOf("Z"))))
    }

    @Test fun judgeEditorsRejectExtraOrNonStandardOptionKeys() {
        val judgeOptions = listOf(Option("A", "正确"), Option("B", "错误"))
        val rootJudge = Question(
            id = "root-judge",
            type = QuestionType.JUDGE,
            question = "判断题",
            options = judgeOptions,
            answer = listOf("正确")
        )
        val readingJudge = Question(
            id = "reading-judge",
            type = QuestionType.READING,
            question = "阅读材料后判断以下陈述。",
            subQuestions = listOf(
                SubQuestion(number = "1", type = QuestionType.JUDGE, question = "第一项陈述", options = judgeOptions, answer = listOf("正确"))
            )
        )

        assertNull(validateQuestionEditorDraft(rootJudge))
        assertNull(validateQuestionEditorDraft(readingJudge))
        assertNull(validateQuestionEditorDraft(rootJudge.copy(options = emptyList())))
        assertNotNull(validateQuestionEditorDraft(rootJudge.copy(options = judgeOptions + Option("C", "其他"))))
        assertNotNull(
            validateQuestionEditorDraft(
                readingJudge.copy(
                    subQuestions = listOf(readingJudge.subQuestions.single().copy(options = judgeOptions + Option("C", "其他")))
                )
            )
        )
        assertNotNull(validateQuestionEditorDraft(rootJudge.copy(options = listOf(Option("C", "正确"), Option("D", "错误")))))
    }
}
