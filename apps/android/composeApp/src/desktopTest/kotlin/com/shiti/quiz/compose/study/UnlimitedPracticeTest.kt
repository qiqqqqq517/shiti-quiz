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

    @Test fun unlimitedFactoryPreservesInstantBatchAndReciteModesAndBatchSize() {
        val initial = refs().take(2)
        val scores = mapOf(QuestionType.SINGLE to 2.5)

        listOf(StudyMode.INSTANT, StudyMode.BATCH, StudyMode.RECITE).forEach { mode ->
            val session = createUnlimitedRandom(initial, mode, scopeLabel = "范围 A:B", batchSize = 2, typeScores = scores)
            assertEquals(mode, session.mode, "直接开始必须保留当前模式 $mode")
            assertEquals(2, session.batchSize, "无限模式也保留当前批量组大小")
            assertEquals("范围 A:B", session.scopeLabel)
            assertTrue(readBooleanProperty(session, "unlimitedRandom"))
            assertEquals(listOf(2.5, 2.5), session.questionScores)
        }
    }

    @Test fun appendRandomRefsKeepsPreviousSnapshotResultsAnswersIdentityAndScores() {
        val originalRefs = refs().take(2)
        val typeScores = mapOf(QuestionType.SINGLE to 2.5, QuestionType.SHORT to 7.0)
        val initial = createUnlimitedRandom(originalRefs, StudyMode.BATCH, "范围", 2, typeScores)
            .withAnswer(0, listOf("A")).submitAt(0)
        val appendedRef = StudyQuestionRef("another-bank", "另一库", question = Question(
            id = originalRefs.first().question.id, type = QuestionType.SHORT, question = "同 ID 不同库", answer = listOf("自评")
        ))

        val next = appendRandomRefs(initial, listOf(appendedRef))

        assertEquals(originalRefs, initial.refs, "追加只能返回新快照，不能改写既有会话")
        assertEquals(2, initial.refs.size)
        assertEquals(3, next.refs.size)
        assertEquals("another-bank", next.refs.last().bankId)
        assertEquals(originalRefs.first().question.id, next.refs.last().question.id)
        assertEquals(initial.answers, next.answers)
        assertEquals(initial.results, next.results)
        assertEquals(2, next.batchSize)
        assertEquals(listOf(2.5, 2.5, 7.0), next.questionScores)
        assertTrue(readBooleanProperty(next, "unlimitedRandom"))
    }

    @Test fun unlimitedFactoryRejectsEmptyRefsAndExamMode() {
        assertFailsWith<IllegalArgumentException> {
            createUnlimitedRandom(emptyList(), StudyMode.INSTANT, "范围", 1, emptyMap())
        }
        assertFailsWith<IllegalArgumentException> {
            createUnlimitedRandom(refs().take(1), StudyMode.EXAM, "范围", 1, emptyMap())
        }
    }

    private fun createUnlimitedRandom(
        initialRefs: List<StudyQuestionRef>,
        mode: StudyMode,
        scopeLabel: String,
        batchSize: Int,
        typeScores: Map<QuestionType, Double>
    ): StudySession {
        val companion = StudySession::class.java.getField("Companion").get(null)
        val factory = companion.javaClass.methods.singleOrNull { it.name == "createUnlimitedRandom" && it.parameterCount == 5 }
        assertNotNull(factory, "StudySession.createUnlimitedRandom(initialRefs, mode, scopeLabel, batchSize, typeScores) 尚未实现")
        return invoke(factory, companion, initialRefs, mode, scopeLabel, batchSize, typeScores) as StudySession
    }

    private fun appendRandomRefs(session: StudySession, additional: List<StudyQuestionRef>): StudySession {
        val append = session.javaClass.methods.singleOrNull { it.name == "appendRandomRefs" && it.parameterCount == 1 }
        assertNotNull(append, "StudySession.appendRandomRefs(additional) 尚未实现")
        return invoke(append, session, additional) as StudySession
    }

    private fun readBooleanProperty(instance: Any, property: String): Boolean {
        val getter = instance.javaClass.methods.singleOrNull {
            it.name == "get${property.replaceFirstChar(Char::uppercase)}" && it.parameterCount == 0
        }
        assertNotNull(getter, "缺少只读 $property 状态")
        return invoke(getter, instance) as Boolean
    }

    private fun invoke(method: java.lang.reflect.Method, receiver: Any, vararg arguments: Any?): Any? = try {
        method.invoke(receiver, *arguments)
    } catch (error: InvocationTargetException) {
        throw error.targetException
    }
}
