package com.shiti.quiz.ui.screens

import com.shiti.quiz.ai.AiReviewSuggestion
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.ui.components.normalizeCompositeBlankAnswerDraft
import com.shiti.quiz.ui.components.parseCompositeBlankAnswerDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerReviewFollowupTest {
    private val options = listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙"))

    @Test fun bankReviewAndImportRejectUnknownOptionKeysAndKeepSlotOrder() {
        listOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.ORDERING, QuestionType.WORD_BANK, QuestionType.MATCHING).forEach { type ->
            assertTrue(parseReviewedQuestionAnswer("Z", type, options).isEmpty())
        }
        listOf(QuestionType.WORD_BANK, QuestionType.MATCHING).forEach { type ->
            assertEquals(listOf("A", "C", "A"), parseReviewedQuestionAnswer("ACA", type, options))
        }
        assertEquals(listOf("A", "B"), parseReviewedQuestionAnswer("AB", QuestionType.MULTIPLE, options))
        assertEquals(listOf("B"), parseReviewedQuestionAnswer("错误", QuestionType.JUDGE, options))
    }

    @Test fun reviewAndImportAnswersUseTheBankEditorOptionRules() {
        listOf(QuestionType.WORD_BANK, QuestionType.MATCHING).forEach { type ->
            assertEquals(listOf("A", "C", "A"), parseReviewedQuestionAnswer("A C A", type, options))
            assertEquals(listOf("A", "C", "A"), parseReviewedQuestionAnswer("ACA", type, options))
            assertTrue(parseReviewedQuestionAnswer("A Z A", type, options).isEmpty())
        }
        assertTrue(parseReviewedQuestionAnswer("Z", QuestionType.SINGLE, options).isEmpty())
        assertEquals(listOf("A", "B"), parseReviewedQuestionAnswer("AB", QuestionType.MULTIPLE, options))
        assertEquals(listOf("B"), parseReviewedQuestionAnswer("错误", QuestionType.JUDGE, options))
    }

    @Test fun aiReviewCannotReplaceJudgeOptionsWithSuggestedChoiceOptions() {
        val question = Question(
            id = "judge-review", type = QuestionType.SINGLE, question = "这个结论是否正确？",
            options = options + Option("D", "丁"), answer = listOf("C")
        )
        val suggestion = AiReviewSuggestion(
            questionId = question.id, status = "changed", issueTypes = emptyList(), reason = "题型修正",
            suggestion = "改为判断题", suggestedType = "judge", suggestedAnswer = listOf("错误"),
            suggestedQuestion = null, suggestedOptions = options + Option("D", "丁"), suggestedAnalysis = null,
            riskLevel = "needs_confirm", canApply = true, needHumanReview = false, confidence = 0.99
        )
        val updated = applyAiReviewSuggestion(question, suggestion)
        assertEquals(QuestionType.JUDGE, updated.type)
        assertEquals(listOf(Option("A", "正确"), Option("B", "错误")), updated.options)
        assertEquals(listOf("B"), updated.answer)
        val alreadyJudge = updated.copy(answer = listOf("A"))
        assertEquals(updated.options, applyAiReviewSuggestion(alreadyJudge, suggestion).options)
    }

    @Test fun compositeBlankDraftKeepsTypingSeparatorsWithoutCreatingPhantomStoredBlanks() {
        assertEquals(listOf(listOf("甲"), listOf("")), parseCompositeBlankAnswerDraft("甲；"))
        assertEquals(listOf(listOf("甲")), normalizeCompositeBlankAnswerDraft(" 甲 |甲|； "))
        assertEquals(listOf(listOf("甲"), emptyList<String>(), listOf("乙")), normalizeCompositeBlankAnswerDraft("甲;;乙"))
        assertTrue(normalizeCompositeBlankAnswerDraft("；|").isEmpty())
    }

    @Test fun partialCompositeBlankReferencesCannotBeSavedAsCompleteAnswers() {
        fun reading(stem: String, answers: List<List<String>>) = Question(
            type = QuestionType.READING, question = "阅读材料",
            subQuestions = listOf(SubQuestion(type = QuestionType.BLANK, question = stem, blankAnswers = answers))
        )
        assertNull(validateQuestionEditorDraft(reading("请填写一个答案", normalizeCompositeBlankAnswerDraft("甲；"))))
        assertNotNull(validateQuestionEditorDraft(reading("___ 与 ___", normalizeCompositeBlankAnswerDraft("甲；"))))
        assertNotNull(validateQuestionEditorDraft(reading("___、___、___", normalizeCompositeBlankAnswerDraft("甲;;乙"))))
        assertNull(validateQuestionEditorDraft(reading("___ 与 ___", listOf(emptyList(), emptyList()))))
    }

    @Test fun importSaveValidationRejectsBlankChoiceOptionText() {
        val question = Question(type = QuestionType.SINGLE, question = "题干", options = options)
        assertNull(validateQuestionEditorDraft(question))
        assertNotNull(validateQuestionEditorDraft(question.copy(options = options + Option("D", " "))))
    }
}
