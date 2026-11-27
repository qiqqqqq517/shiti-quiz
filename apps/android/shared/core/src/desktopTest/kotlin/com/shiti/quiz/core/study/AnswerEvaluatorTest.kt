package com.shiti.quiz.core.study

import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.importer.parser.AnswerTokenParser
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

    @Test
    fun temporarySlotReferencesPreserveRepeatedKeysWithoutMutatingTheBank() {
        val word = question(QuestionType.WORD_BANK).copy(question = "First ___, second ___")
        val matching = question(QuestionType.MATCHING).copy(subQuestions = listOf(
            SubQuestion(question = "First item"), SubQuestion(question = "Second item")))
        for (source in listOf(word, matching)) {
            val result = AnswerEvaluator.evaluate(source, listOf("A", "A"), temporaryReferenceAnswer = listOf("A", "A"))
            assertTrue(result.correct)
            assertTrue(result.autoScored)
            assertTrue(source.answer.isEmpty())
            assertTrue(source.subQuestions.all { it.answer.isEmpty() })
            assertFalse(AnswerEvaluator.evaluate(source, listOf("A", "A"), temporaryReferenceAnswer = listOf("A")).autoScored)
            assertFalse(AnswerEvaluator.evaluate(source, listOf("A", "Z"), temporaryReferenceAnswer = listOf("A", "Z")).autoScored)
        }
    }

    @Test
    fun temporaryOrderingAndStructuredBlankReferencesAreActuallyEvaluated() {
        val ordering = question(QuestionType.ORDERING)
        assertTrue(AnswerEvaluator.evaluate(ordering, listOf("C", "A", "B"), temporaryReferenceAnswer = listOf("C", "A", "B")).correct)
        assertFalse(AnswerEvaluator.evaluate(ordering, listOf("A"), temporaryReferenceAnswer = listOf("A", "A")).autoScored)
        val blank = question(QuestionType.BLANK).copy(question = "___ and ___", blankAnswers = listOf(emptyList()))
        val result = AnswerEvaluator.evaluate(blank, listOf("one", "two"), temporaryReferenceAnswer = listOf("one|1", "two|2"))
        assertTrue(result.correct)
        assertTrue(result.autoScored)
        assertEquals(listOf(emptyList()), blank.blankAnswers)
        assertFalse(AnswerEvaluator.evaluate(blank, listOf("one"), temporaryReferenceAnswer = listOf("one")).autoScored)
    }

    @Test
    fun twoOptionClozeAndTemporaryReferencesRemainScorable() {
        val source = question(QuestionType.CLOZE).copy(options = emptyList(), clozeItems = listOf(
            ClozeItem(1, options().take(2)), ClozeItem(2, options().take(2))))
        val result = AnswerEvaluator.evaluate(source, listOf("B", "B"), temporaryReferenceAnswer = listOf("B", "B"))
        assertTrue(result.correct)
        assertTrue(result.autoScored)
        assertTrue(source.clozeItems.all { it.answer.isEmpty() })
        val local = source.copy(clozeItems = source.clozeItems.map { it.copy(answer = "A") }, answer = listOf("A", "A"))
        assertTrue(AnswerEvaluator.evaluate(local, listOf("A", "A")).correct)
    }

    @Test
    fun temporaryReadingReferencesRequireOneValidEncodedAnswerPerObjectiveSubQuestion() {
        val choices = options().take(3)
        val source = question(QuestionType.READING).copy(options = emptyList(), subQuestions = listOf(
            SubQuestion(type = QuestionType.SINGLE, question = "单选", options = choices),
            SubQuestion(type = QuestionType.MULTIPLE, question = "多选", options = choices),
            SubQuestion(type = QuestionType.JUDGE, question = "判断"),
            SubQuestion(type = QuestionType.ORDERING, question = "排序", options = choices)
        ))
        val reference = listOf("B", "AC", "错误", "BA")
        val result = AnswerEvaluator.evaluate(source, reference, temporaryReferenceAnswer = reference)
        assertTrue(result.autoScored)
        assertTrue(result.correct)
        assertFalse(AnswerEvaluator.evaluate(source, reference, temporaryReferenceAnswer = reference.dropLast(1)).autoScored)
        assertFalse(AnswerEvaluator.evaluate(source, reference, temporaryReferenceAnswer = reference + "A").autoScored)
        assertFalse(AnswerEvaluator.evaluate(source, reference, temporaryReferenceAnswer = listOf("B", "AZ", "错误", "BA")).autoScored)
    }

    @Test
    fun temporaryReadingMultipleReferenceAcceptsCanonicalJsonEncoding() {
        val source = question(QuestionType.READING).copy(options = emptyList(), subQuestions = listOf(
            SubQuestion(
                type = QuestionType.MULTIPLE,
                question = "多选",
                options = options().take(3)
            )
        ))
        val encoded = ReadingSupport.encodeSubAnswer(listOf("A", "C"))
        assertEquals("[\"A\",\"C\"]", encoded)

        val result = AnswerEvaluator.evaluate(source, listOf(encoded), temporaryReferenceAnswer = listOf(encoded))

        assertTrue(result.autoScored)
        assertTrue(result.correct)
        assertTrue(source.answer.isEmpty())
        assertTrue(source.subQuestions.single().answer.isEmpty())
    }

    @Test
    fun temporaryReadingOrderingReferenceAcceptsCanonicalJsonEncoding() {
        val source = question(QuestionType.READING).copy(options = emptyList(), subQuestions = listOf(
            SubQuestion(
                type = QuestionType.ORDERING,
                question = "排序",
                options = options().take(3)
            )
        ))
        val encoded = ReadingSupport.encodeSubAnswer(listOf("B", "A"))
        assertEquals("[\"B\",\"A\"]", encoded)

        val result = AnswerEvaluator.evaluate(source, listOf(encoded), temporaryReferenceAnswer = listOf(encoded))

        assertTrue(result.autoScored)
        assertTrue(result.correct)
        assertTrue(source.answer.isEmpty())
        assertTrue(source.subQuestions.single().answer.isEmpty())
        val reversedUserAnswer = ReadingSupport.encodeSubAnswer(listOf("A", "B"))
        val reversed = AnswerEvaluator.evaluate(source, listOf(reversedUserAnswer), temporaryReferenceAnswer = listOf(encoded))
        assertTrue(reversed.autoScored)
        assertFalse(reversed.correct)
        assertFalse(AnswerEvaluator.evaluate(source, listOf("B", "A"), temporaryReferenceAnswer = listOf("AAB")).autoScored)
    }

    @Test
    fun slotAnswerParsingIsStrictAndNeverDeduplicatesPositions() {
        assertEquals(listOf("A", "A", "B"), AnswerTokenParser.parseSlotAnswers("A；A；B", listOf("A", "B")))
        assertEquals(listOf("A", "A", "B"), AnswerTokenParser.parseSlotAnswers("AAB", listOf("A", "B")))
        assertTrue(AnswerTokenParser.parseSlotAnswers("A;Z;B", listOf("A", "B")).isEmpty())
        assertTrue(AnswerTokenParser.parseSlotAnswers("A because it is correct", listOf("A", "B")).isEmpty())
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
