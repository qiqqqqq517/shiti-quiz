package com.shiti.quiz.compose.study

import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.lang.reflect.InvocationTargetException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class UnlimitedPracticeTest {
    private fun refs() = (1..3).map { StudyQuestionRef("b", "库", question = Question(
        id = "q$it", type = QuestionType.SINGLE, question = "题$it", answer = listOf("A"))) }

    @Test fun cyclesWithoutCollapsingRepeatedQuestionResults() {
        val owner = RandomPracticeOwner(refs(), seed = 7L)
        var session = unlimited(owner, StudyMode.INSTANT)
        repeat(7) {
            session = session.withAnswer(session.index, listOf("A")).submitCurrent()
            owner.remember(session)
            if (it < 6) session = owner.extendThrough(session, session.index + 1, ::identity).jump(session.index + 1)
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
        val owner = RandomPracticeOwner(pool, seed = 9L, firstRoundPriority = setOf(pool.last()))
        var session = unlimited(owner, StudyMode.INSTANT)
        assertEquals("q3", session.current.question.id)
        repeat(2) {
            val nextIndex = session.index + 1
            session = owner.extendThrough(session, nextIndex, ::identity).jump(nextIndex)
        }
        assertEquals(pool.toSet(), session.refs.toSet())
    }

    @Test fun partialExitDoesNotCountTheUnansweredNextQuestion() {
        val owner = RandomPracticeOwner(refs(), seed = 7L)
        var session = unlimited(owner, StudyMode.INSTANT)
        session = session.withAnswer(0, listOf("A")).submitCurrent()
        session = owner.extendThrough(session, 1, ::identity).jump(1)
        assertEquals(1, assertNotNull(session.buildPartialPracticeRecord()).total)
        assertEquals(2, session.refs.size)
    }

    @Test fun autoAdvanceCanExtendTheCurrentRandomRound() {
        val owner = RandomPracticeOwner(refs(), seed = 7L)
        val before = unlimited(owner, StudyMode.INSTANT).withAnswer(0, listOf("A"))
        val after = before.submitCurrent()
        assertNotNull(StudyAutoAdvanceRequest.afterSubmission(before, after, 0, enabled = true))
    }

    @Test fun lockedAndFiniteSessionsCannotExtend() {
        val finite = StudySession.create(refs(), StudyMode.INSTANT)
        assertEquals(finite, finite.extend())
        val owner = RandomPracticeOwner(refs(), seed = 7L)
        val random = unlimited(owner, StudyMode.INSTANT).prepareFinish()
        assertEquals(random, random.extend())
        assertFalse(finite.random)
        assertTrue(random.random)
    }

    @Test fun unlimitedFactoryPreservesInstantBatchAndReciteModesAndBatchSize() {
        val initial = refs().take(2)
        val scores = mapOf(QuestionType.SINGLE to 2.5)

        listOf(StudyMode.INSTANT, StudyMode.BATCH, StudyMode.RECITE).forEach { mode ->
            val session = StudySession.createUnlimitedRandom(initial, mode, scopeLabel = "范围 A:B", batchSize = 2, typeScores = scores)
            assertEquals(mode, session.mode, "直接开始必须保留当前模式 $mode")
            assertEquals(2, session.batchSize, "无限模式也保留当前批量组大小")
            assertEquals("范围 A:B", session.scopeLabel)
            assertTrue(session.unlimitedRandom)
            assertEquals(listOf(2.5, 2.5), session.questionScores)
        }
    }

    @Test fun appendRandomRefsKeepsPreviousSnapshotResultsAnswersIdentityAndScores() {
        val originalRefs = refs().take(2)
        val typeScores = mapOf(QuestionType.SINGLE to 2.5, QuestionType.SHORT to 7.0)
        val initial = StudySession.createUnlimitedRandom(originalRefs, StudyMode.BATCH, "范围", 2, typeScores)
            .withAnswer(0, listOf("A")).submitAt(0)
        val appendedRef = StudyQuestionRef("another-bank", "另一库", question = Question(
            id = originalRefs.first().question.id, type = QuestionType.SHORT, question = "同 ID 不同库", answer = listOf("自评")
        ))

        val next = initial.appendRandomRefs(listOf(appendedRef))

        assertEquals(originalRefs, initial.refs, "追加只能返回新快照，不能改写既有会话")
        assertEquals(2, initial.refs.size)
        assertEquals(3, next.refs.size)
        assertEquals("another-bank", next.refs.last().bankId)
        assertEquals(originalRefs.first().question.id, next.refs.last().question.id)
        assertEquals(initial.answers, next.answers)
        assertEquals(initial.results, next.results)
        assertEquals(2, next.batchSize)
        assertEquals(listOf(2.5, 2.5, 7.0), next.questionScores)
        assertTrue(next.unlimitedRandom)
    }

    @Test fun revalidationScansAcrossShuffleBoundaryForTheOnlyEligibleQuestion() {
        val pool = refs()
        val owner = RandomPracticeOwner(pool, seed = 1L)
        // Exhaust one round while every candidate is temporarily unavailable.
        assertTrue(owner.initialRefs(StudyMode.INSTANT, 1) { null }.isEmpty())
        val session = StudySession.createUnlimitedRandom(
            owner.initialRefs(StudyMode.INSTANT, 1) { ref ->
                ref.takeIf { it.question.id == "q2" }
            },
            StudyMode.INSTANT,
            "范围",
            1
        )
        val next = owner.extendThrough(session, 1) { ref -> ref.takeIf { it.question.id == "q2" } }
        assertEquals("q2", next.refs.last().question.id)
    }

    @Test fun unlimitedFactoryRejectsEmptyRefsAndExamMode() {
        assertFailsWith<IllegalArgumentException> {
            StudySession.createUnlimitedRandom(emptyList(), StudyMode.INSTANT, "范围", 1, emptyMap())
        }
        assertFailsWith<IllegalArgumentException> {
            StudySession.createUnlimitedRandom(refs().take(1), StudyMode.EXAM, "范围", 1, emptyMap())
        }
    }

    private fun unlimited(owner: RandomPracticeOwner, mode: StudyMode): StudySession =
        StudySession.createUnlimitedRandom(
            initialRefs = owner.initialRefs(mode, batchSize = 2, resolveCurrent = ::identity),
            mode = mode,
            scopeLabel = "范围",
            batchSize = 2
        )

    private fun identity(ref: StudyQuestionRef): StudyQuestionRef = ref

}
