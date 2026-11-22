package com.shiti.quiz.core.study

import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnswerEvaluatorTest {
    @Test
    fun objectiveAnswersAreOrderIndependentAndJudgeSynonymsNormalize() {
        val multiple = question(QuestionType.MULTIPLE, answer = listOf("A", "C"))
        assertTrue(AnswerEvaluator.evaluate(multiple, listOf("C", "A")).correct)
        val judge = question(QuestionType.JUDGE, answer = listOf("正确"))
        assertTrue(AnswerEvaluator.evaluate(judge, listOf("√")).correct)
    }

    @Test
    fun structuredBlankAnswersKeepPositionAndUseAlternates() {
        val blank = MultiBlankSupport.withBlankAnswers(
            question(QuestionType.BLANK, answer = listOf("甲；乙")),
            listOf(listOf("甲", "第一空"), listOf("乙", "第二空"))
        )
        assertTrue(AnswerEvaluator.evaluate(blank, listOf("第一空", "第二空")).correct)
        assertFalse(AnswerEvaluator.evaluate(blank, listOf("第二空", "第一空")).correct)
    }

    @Test
    fun numericFractionsStayWholeWhileExplicitAlternativesStillWork() {
        val blank = question(QuestionType.BLANK, answer = listOf("1/2 | 0.5"))
        assertTrue(AnswerEvaluator.evaluate(blank, listOf("１ ／ ２")).correct)
        assertTrue(AnswerEvaluator.evaluate(blank, listOf("½")).correct)
        assertTrue(AnswerEvaluator.evaluate(blank, listOf("0.5")).correct)
        assertFalse(AnswerEvaluator.evaluate(blank, listOf("1")).correct)
        assertFalse(AnswerEvaluator.evaluate(blank, listOf("2")).correct)

        val historical = question(QuestionType.BLANK, answer = listOf("水 / H2O"))
        assertTrue(AnswerEvaluator.evaluate(historical, listOf("水")).correct)
        assertTrue(AnswerEvaluator.evaluate(historical, listOf("H2O")).correct)
    }

    @Test
    fun aPreviouslySavedBlankWithMissingPositionsIsNotScoredAsComplete() {
        val question = question(QuestionType.BLANK).copy(
            question = "依次填写 ___、___、___。",
            answer = listOf("甲；丙"), blankAnswers = listOf(listOf("甲"), listOf("丙"))
        )
        val result = AnswerEvaluator.evaluate(question, listOf("甲", "丙"))
        assertFalse(result.correct)
        assertFalse(result.autoScored)
    }

    @Test
    fun clozeRequiresEveryAnswer() {
        val cloze = question(
            QuestionType.CLOZE,
            clozeItems = listOf(
                ClozeItem(1, options = options(), answer = "A"),
                ClozeItem(2, options = options(), answer = "B")
            )
        )
        assertTrue(AnswerEvaluator.evaluate(cloze, listOf("A", "B")).correct)
        assertFalse(AnswerEvaluator.evaluate(cloze, listOf("A", "")).correct)
    }

    @Test
    fun shortAnswersAreNotAutomaticallyScored() {
        val result = AnswerEvaluator.evaluate(question(QuestionType.SHORT, answer = listOf("reference")), listOf("reference"))
        assertFalse(result.correct)
        assertFalse(result.autoScored)
    }

    @Test
    fun unknownReferenceAndUserTokensCannotCompareAsEmptyObjectiveAnswers() {
        val invalidReference = question(QuestionType.SINGLE, answer = listOf("无法识别的答案"))
        val result = AnswerEvaluator.evaluate(invalidReference, listOf("随便填写"))
        assertFalse(result.correct)
        assertFalse(result.autoScored)
    }

    @Test
    fun unknownTokensCannotBeDiscardedFromAnOtherwiseCorrectAnswer() {
        val single = question(QuestionType.SINGLE, answer = listOf("A"))
        assertFalse(AnswerEvaluator.evaluate(single, listOf("A", "不是选项")).correct)
        assertFalse(AnswerEvaluator.evaluate(single, listOf("A", "I")).correct)
    }

    @Test
    fun objectiveReferenceMustUseAvailableOptionsAndRespectSingleChoice() {
        assertFalse(AnswerEvaluator.evaluate(question(QuestionType.SINGLE, answer = listOf("E")), listOf("E")).correct)
        assertFalse(AnswerEvaluator.evaluate(question(QuestionType.SINGLE, answer = listOf("A", "B")), listOf("A", "B")).correct)
        assertFalse(AnswerEvaluator.evaluate(question(QuestionType.SINGLE, answer = listOf("正确")), listOf("A")).correct)
    }

    @Test
    fun judgeFMeansFalseWhileMultipleChoiceFRemainsAnOption() {
        val judge = question(QuestionType.JUDGE, answer = listOf("错误"))
        assertTrue(AnswerEvaluator.evaluate(judge, listOf("F")).correct)
        val multiple = question(QuestionType.MULTIPLE, answer = listOf("F")).copy(
            options = options() + Option("F", "第六选项")
        )
        assertTrue(AnswerEvaluator.evaluate(multiple, listOf("F")).correct)
    }

    @Test
    fun choiceKeysBeyondHRemainValidWhenPresentInTheQuestion() {
        val extended = question(QuestionType.SINGLE, answer = listOf("I")).copy(
            options = listOf(Option("A", "甲"), Option("I", "第九选项"))
        )
        assertTrue(AnswerEvaluator.evaluate(extended, listOf("I")).correct)
    }

    @Test
    fun imageChoicesWithoutTextOptionsCanStillUseTheirLetterReference() {
        val imageQuestion = question(QuestionType.SINGLE, answer = listOf("A")).copy(options = emptyList())
        val result = AnswerEvaluator.evaluate(imageQuestion, listOf("A"))
        assertTrue(result.correct)
        assertTrue(result.autoScored)
    }

    private fun question(
        type: QuestionType,
        answer: List<String> = emptyList(),
        clozeItems: List<ClozeItem> = emptyList()
    ) = Question(
        type = type,
        question = "测试题",
        options = options(),
        answer = answer,
        clozeItems = clozeItems
    )

    private fun options() = listOf(
        Option("A", "选项A"), Option("B", "选项B"), Option("C", "选项C"), Option("D", "选项D")
    )
}
