package com.shiti.quiz.compose.study

import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StudyAutoAdvanceTest {
    private fun session(type: QuestionType, mode: StudyMode = StudyMode.EXAM): StudySession {
        val options = listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙"), Option("D", "丁"))
        val question = Question(id = "first", type = type, question = "题干",
            options = options, answer = when (type) {
                QuestionType.MULTIPLE -> listOf("A", "B")
                QuestionType.BLANK, QuestionType.SHORT -> listOf("北京")
                else -> listOf("A")
            }, clozeItems = if (type == QuestionType.CLOZE) listOf(ClozeItem(1, options, "A")) else emptyList())
        return StudySession.create(listOf(
            StudyQuestionRef("bank", "题库", question = question),
            StudyQuestionRef("bank", "题库", question = question.copy(id = "second"))
        ), mode, batchSize = 2)
    }

    @Test fun typingAndMultipleSelectionNeverAdvanceBeforeAnExplicitNext() {
        for (mode in listOf(StudyMode.EXAM, StudyMode.BATCH)) {
            for (type in listOf(QuestionType.MULTIPLE, QuestionType.BLANK, QuestionType.SHORT, QuestionType.CLOZE)) {
                // 简答题不参与真实考试，批量练习仍需验证其输入不会跳题。
                if (mode == StudyMode.EXAM && type == QuestionType.SHORT) continue
                val active = session(type, mode).withAnswer(0, listOf(if (type in setOf(QuestionType.MULTIPLE, QuestionType.CLOZE)) "A" else "北"))
                assertFalse(active.shouldAdvanceOnAnswer(true), "$mode / $type 仍需要继续输入")
            }
        }
    }

    @Test fun singleAndJudgeAdvanceOnlyWhenEnabledAndAnswered() {
        for (mode in listOf(StudyMode.EXAM, StudyMode.BATCH)) {
            for (type in listOf(QuestionType.SINGLE, QuestionType.JUDGE)) {
                val active = session(type, mode)
                assertFalse(active.shouldAdvanceOnAnswer(true))
                val answered = active.withAnswer(0, listOf("A"))
                assertFalse(answered.shouldAdvanceOnAnswer(false))
                assertTrue(answered.shouldAdvanceOnAnswer(true))
            }
        }
    }

    @Test fun lastQuestionFinishedAndInstantSessionsDoNotUseInputAutoAdvance() {
        val active = session(QuestionType.SINGLE).withAnswer(0, listOf("A")).withAnswer(1, listOf("A"))
        assertFalse(active.jump(1).shouldAdvanceOnAnswer(true))
        assertFalse(active.prepareFinish().shouldAdvanceOnAnswer(true))
        assertFalse(session(QuestionType.SINGLE, StudyMode.INSTANT).withAnswer(0, listOf("A")).shouldAdvanceOnAnswer(true))
    }

    @Test fun batchAutoAdvanceStopsAtTheCurrentBatchBoundary() {
        val active = session(QuestionType.SINGLE, StudyMode.BATCH).copy(batchSize = 1).withAnswer(0, listOf("A"))
        assertFalse(active.shouldAdvanceOnAnswer(true))
    }

    @Test fun onlyFreshCorrectInstantSubmissionsCreateAutoAdvanceRequests() {
        val answered = session(QuestionType.SINGLE, StudyMode.INSTANT).withAnswer(0, listOf("A"))
        val submitted = answered.submitAt(0)

        val request = StudyAutoAdvanceRequest.afterSubmission(answered, submitted, 0, enabled = true)

        assertNotNull(request)
        assertTrue(request.isApplicableTo(submitted))
        assertFalse(request.isApplicableTo(submitted.jump(1)))
        assertNull(StudyAutoAdvanceRequest.afterSubmission(submitted, submitted, 0, enabled = true))
    }

    @Test fun incorrectInstantSubmissionDoesNotAutoAdvance() {
        val answered = session(QuestionType.SINGLE, StudyMode.INSTANT).withAnswer(0, listOf("B"))
        val submitted = answered.submitAt(0)

        assertNull(StudyAutoAdvanceRequest.afterSubmission(answered, submitted, 0, enabled = true))
    }
}
