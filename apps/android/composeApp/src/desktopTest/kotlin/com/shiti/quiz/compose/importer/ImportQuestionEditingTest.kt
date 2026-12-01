package com.shiti.quiz.compose.importer

import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals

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
        val updated = ImportQuestionEditing.updateAnswers(question, "；D")
        assertEquals(listOf("", "D"), updated.answer)
        assertEquals(listOf("", "D"), updated.clozeItems.map { it.answer })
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

    private fun assertTypedJudgeAnswer(text: String, expected: String) {
        var question = Question(type = QuestionType.JUDGE, question = "判断题",
            options = listOf(Option("A", "正确"), Option("B", "错误")))
        var displayed = ""
        text.forEachIndexed { index, character ->
            question = ImportQuestionEditing.updateAnswers(question, displayed + character)
            displayed = question.answer.joinToString("；")
            assertEquals(if (index == text.lastIndex) expected else text.take(index + 1), displayed)
        }
        assertEquals(listOf(expected), question.answer)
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
