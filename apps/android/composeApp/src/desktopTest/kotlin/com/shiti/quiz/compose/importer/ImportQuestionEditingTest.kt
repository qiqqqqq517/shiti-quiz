package com.shiti.quiz.compose.importer

import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.ImportDiagnostics
import com.shiti.quiz.importer.model.ImportResult
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.importer.validate.ImportValidator
import com.shiti.quiz.importer.model.WarningLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImportQuestionEditingTest {
    @Test fun clozeAnswerEditsUpdateTheAnswersUsedForGrading() {
        val question = Question(type = QuestionType.CLOZE, question = "(1) (2)", answer = listOf("A", "B"),
            clozeItems = listOf(item(1, "A"), item(2, "B")))
        val updated = ImportQuestionEditing.updateAnswers(question, "C；D")
        assertEquals(listOf("C", "D"), updated.answer)
        assertEquals(listOf("C", "D"), updated.clozeItems.map { it.answer })
    }

    @Test fun emptyClozeAnswersKeepTheirPosition() {
        val question = Question(type = QuestionType.CLOZE, question = "(1) (2)", answer = listOf("A", "B"),
            clozeItems = listOf(item(1, "A"), item(2, "B")))
        val leading = ImportQuestionEditing.updateAnswers(question, "；D")
        assertEquals(listOf("", "D"), leading.answer)
        assertEquals(listOf("", "D"), leading.clozeItems.map { it.answer })

        val trailing = ImportQuestionEditing.updateAnswers(question, "D；")
        assertEquals(listOf("D", ""), trailing.answer)
        assertEquals(listOf("D", ""), trailing.clozeItems.map { it.answer })
    }

    @Test fun multipleBlankAnswersRemainSeparate() {
        val question = Question(type = QuestionType.BLANK, question = "__ 和 __", answer = listOf("旧答案"))
        val updated = ImportQuestionEditing.updateAnswers(question, "第一空；第二空")
        assertEquals(listOf(listOf("第一空"), listOf("第二空")), updated.blankAnswers)
    }

    @Test fun editingOneClozeItemPreservesTheOtherItems() {
        val question = Question(type = QuestionType.CLOZE, question = "(1) (2)", answer = listOf("A", "B"),
            clozeItems = listOf(item(1, "A"), item(2, "B")))
        val updated = ImportQuestionEditing.updateClozeAnswer(question, 1, "d")
        assertEquals(listOf("A", "D"), updated.answer)
        assertEquals(listOf("A", "D"), updated.clozeItems.map { it.answer })
    }

    @Test fun objectiveAnswerEditsAcceptCommonChoiceNotation() {
        val options = listOf("A", "B", "C").map { Option(it, "选项$it") }
        listOf(QuestionType.MULTIPLE, QuestionType.INDEFINITE).forEach { type ->
            val question = Question(type = type, question = "选择题", options = options)
            listOf("AB", "a b", "A、B", "A,B", "A；B", "答案：AB").forEach { text ->
                assertEquals(listOf("A", "B"), ImportQuestionEditing.updateAnswers(question, text).answer, "$type: $text")
            }
        }
        val single = Question(type = QuestionType.SINGLE, question = "单选题", options = options)
        assertEquals(listOf("B"), ImportQuestionEditing.updateAnswers(single, "b").answer)
        assertEquals(listOf("Z"), ImportQuestionEditing.updateAnswers(single, "Z").answer)
        assertEquals(listOf("AZ"), ImportQuestionEditing.updateAnswers(single, "AZ").answer)
    }

    @Test fun choiceRangeEditingExpandsTheFullRangeAndEvaluatorRejectsWrongEndpoints() {
        val question = Question(
            type = QuestionType.MULTIPLE,
            question = "选择 A 到 D",
            options = listOf("A", "B", "C", "D").map { Option(it, "选项$it") }
        )

        val edited = ImportQuestionEditing.updateAnswers(question, "A-D")

        assertEquals(listOf("A", "B", "C", "D"), edited.answer)
        assertTrue(AnswerEvaluator.evaluate(edited, listOf("A", "B", "C", "D")).correct)
        assertFalse(AnswerEvaluator.evaluate(edited, listOf("A", "B", "C")).correct, "遗漏 D 端点不得判对")
        assertFalse(AnswerEvaluator.evaluate(edited, listOf("A", "B", "C", "D", "E")).correct, "越过 D 端点不得判对")
    }

    @Test fun invalidChoiceRangesStayRawAndRemainVisibleToValidation() {
        val question = Question(
            type = QuestionType.MULTIPLE,
            question = "多选题",
            options = listOf("A", "D").map { Option(it, "选项$it") }
        )

        val skipped = ImportQuestionEditing.updateAnswers(question, "A-D")
        val reversed = ImportQuestionEditing.updateAnswers(question, "D-A")

        assertEquals(listOf("A-D"), skipped.answer)
        assertEquals(listOf("D-A"), reversed.answer)
        assertTrue(ImportValidator.validate(listOf(skipped)).any { it.level != WarningLevel.NORMAL })
        assertTrue(ImportValidator.validate(listOf(reversed)).any { it.level != WarningLevel.NORMAL })
    }

    @Test fun objectiveAnswerEditingIgnoresLeadingAndTrailingSeparators() {
        val question = Question(
            type = QuestionType.MULTIPLE,
            question = "多选题",
            options = listOf("A", "B", "C", "D").map { Option(it, "选项$it") }
        )

        assertEquals(listOf("A", "C"), ImportQuestionEditing.updateAnswers(question, "；A；C;").answer)
    }

    @Test fun singleChoiceWithMultipleEditedKeysRemainsVisibleAsAValidationError() {
        val question = Question(
            type = QuestionType.SINGLE,
            question = "单选题",
            options = listOf("A", "B", "C").map { Option(it, "选项$it") }
        )
        val edited = ImportQuestionEditing.updateAnswers(question, "A；B")

        assertEquals(listOf("A", "B"), edited.answer)
        assertTrue(ImportValidator.validate(listOf(edited)).any {
            it.level == WarningLevel.ERROR && it.message == "单选题出现多个答案"
        })
    }

    @Test fun judgeAnswerEditsAcceptCommonTrueAndFalseNotation() {
        val question = Question(type = QuestionType.JUDGE, question = "判断题",
            options = listOf(Option("A", "正确"), Option("B", "错误")))
        listOf("正确", "对", "√", "true", "A").forEach { text ->
            assertEquals(listOf("A"), ImportQuestionEditing.updateAnswers(question, text).answer, text)
        }
        listOf("错误", "错", "×", "false", "B").forEach { text ->
            assertEquals(listOf("B"), ImportQuestionEditing.updateAnswers(question, text).answer, text)
        }
        assertEquals(listOf("maybe"), ImportQuestionEditing.updateAnswers(question, "maybe").answer)
    }

    @Test fun typingTrueKeepsItsPrefixAndFinishesAsA() {
        assertTypedJudgeAnswer("true", "A")
    }

    @Test fun typingFalseKeepsItsPrefixAndFinishesAsB() {
        assertTypedJudgeAnswer("false", "B")
    }

    @Test fun typingChineseFalseAnswerOneCharacterAtATimeFinishesAsB() {
        assertTypedJudgeAnswer("错误", "B")
    }

    private fun assertTypedJudgeAnswer(text: String, expected: String) {
        val question = Question(id = "judge", type = QuestionType.JUDGE, question = "判断题",
            options = listOf(Option("A", "正确"), Option("B", "错误")))
        val state = ImportWorkspaceState()
        state.setParsed(ImportResult(listOf(question), "test", emptyList(), ImportDiagnostics()))
        var draft = ""
        text.forEach { character ->
            draft += character
            state.updateAnswerDraft(question.id, draft)
            assertEquals(draft, state.answerDraft(state.questions.single()))
        }
        assertEquals(listOf(expected), state.questions.single().answer)
    }

    @Test fun shortAnswerEditsPreserveSemicolonsAndMathPunctuation() {
        val question = Question(type = QuestionType.SHORT, question = "说明步骤")
        val text = "检查设备；接通电源、记录区间 (0,1]。"
        assertEquals(listOf(text), ImportQuestionEditing.updateAnswers(question, text).answer)
    }

    @Test fun slotAnswerEditsKeepRepeatedKeysInTheirOriginalOrder() {
        listOf(QuestionType.WORD_BANK, QuestionType.MATCHING).forEach { type ->
            val question = Question(type = type, question = "逐空作答",
                options = listOf("A", "B", "C").map { Option(it, "选项$it") })
            assertEquals(listOf("A", "C", "A"), ImportQuestionEditing.updateAnswers(question, "A、C、A").answer)
        }
    }

    private fun item(number: Int, answer: String) = ClozeItem(number, listOf("A", "B", "C", "D").map { Option(it, "选项$it") }, answer)
}
