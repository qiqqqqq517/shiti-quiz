package com.shiti.quiz.compose.study

import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class UnlimitedPracticeTest {
    private fun refs() = (1..3).map { StudyQuestionRef("b", "库", question = Question(
        id = "q$it", type = QuestionType.SINGLE, question = "题$it", answer = listOf("A"))) }

    @Test fun cyclesWithoutCollapsingRepeatedQuestionResults() {
        var session = StudySession.createRandom(refs(), seed = 7L)
        repeat(7) {
            session = session.withAnswer(session.index, listOf("A")).submitCurrent()
            if (it < 6) session = session.extend().jump(session.index + 1)
        }
        assertEquals(7, session.results.size)
        assertEquals(3, session.refs.take(3).map { it.question.id }.toSet().size)
        assertEquals(3, session.refs.drop(3).take(3).map { it.question.id }.toSet().size)
        val record = assertNotNull(session.buildPartialPracticeRecord())
        assertEquals(7, record.total)
        assertEquals(7, record.correct)
    }

    @Test fun firstRoundPrioritizesUnseenAndStillContainsEveryPooledQuestion() {
        val pool = refs()
        var session = StudySession.createRandom(pool, seed = 9L, firstRoundPriority = setOf(pool.last()))
        assertEquals("q3", session.current.question.id)
        repeat(2) { session = session.extend() }
        assertEquals(pool.toSet(), session.refs.toSet())
    }

    @Test fun partialExitDoesNotCountTheUnansweredNextQuestion() {
        var session = StudySession.createRandom(refs(), seed = 7L)
        session = session.withAnswer(0, listOf("A")).submitCurrent().extend().jump(1)
        assertEquals(1, assertNotNull(session.buildPartialPracticeRecord()).total)
        assertEquals(2, session.refs.size)
    }

    @Test fun autoAdvanceCanExtendTheCurrentRandomRound() {
        val before = StudySession.createRandom(refs(), seed = 7L).withAnswer(0, listOf("A"))
        val after = before.submitCurrent()
        assertNotNull(StudyAutoAdvanceRequest.afterSubmission(before, after, 0, enabled = true))
    }

    @Test fun lockedAndFiniteSessionsCannotExtend() {
        val finite = StudySession.create(refs(), StudyMode.INSTANT)
        assertEquals(finite, finite.extend())
        val random = StudySession.createRandom(refs(), seed = 7L).prepareFinish()
        assertEquals(random, random.extend())
        assertFalse(finite.random)
        assertTrue(random.random)
    }
}
