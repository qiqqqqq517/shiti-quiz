package com.shiti.quiz.compose.study

import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.testing.withDatabase
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PracticeBatchLimitTest {
    private val ref = StudyQuestionRef("b", "bank", question = Question(
        id = "q", type = QuestionType.SINGLE, question = "bounded", answer = listOf("A")))
    private class ExcessDraws : RuntimeException("more than 1000 resolver calls")

    @Test fun savingAndLoadingSetupBoundsThePersistedBatch() = withDatabase { ctx ->
        saveStudySetup(ctx.study, StudySetup("ALL", mode = StudyMode.BATCH, batchSize = "99999999"), false)
        assertEquals("999", ctx.study.setting("desktop.practice.batch"))
        assertEquals("999", loadStudySetup(ctx.study, "ALL", false).batchSize)
    }

    @Test fun legacyAndMalformedSetupValuesAreNormalizedOnRead() = withDatabase { ctx ->
        listOf("99999999" to "999", "0" to "1", "-4" to "1", "broken" to "10").forEach { (raw, expected) ->
            ctx.study.setSetting("desktop.practice.batch", raw)
            assertEquals(expected, loadStudySetup(ctx.study, "ALL", false).batchSize, raw)
        }
    }

    @Test fun initialRandomDrawHasAProductBoundBeforeAllocation() {
        var calls = 0
        val drawn = RandomPracticeOwner(listOf(ref), seed = 1).initialRefs(StudyMode.BATCH, 99_999_999) {
            if (++calls > 1000) throw ExcessDraws()
            it
        }
        assertEquals(999, drawn.size)
        assertEquals(999, calls)
    }

    @Test fun directFiniteAndUnlimitedFactoriesBoundBatchSize() {
        val refs = List(1001) { ref }
        assertEquals(999, StudySession.create(refs, StudyMode.BATCH, batchSize = 1001).batchSize)
        assertEquals(999, StudySession.createUnlimitedRandom(refs, StudyMode.BATCH, "bank", 99_999_999).batchSize)
        assertEquals(999, StudySession.createUnlimitedRandom(refs, StudyMode.BATCH, "bank", 999).batchSize)
    }

    @Test fun farFutureExtensionCannotRequestUnboundedWorkInOneCall() {
        val owner = RandomPracticeOwner(listOf(ref), seed = 1)
        val session = StudySession.createUnlimitedRandom(listOf(ref), StudyMode.INSTANT, "bank", 1)
        var calls = 0
        val extended = owner.extendThrough(session, Int.MAX_VALUE) {
            if (++calls > 1000) throw ExcessDraws()
            it
        }
        assertTrue(extended.refs.size in 2..1000)
        assertEquals(extended.refs.size - 1, calls)
        assertEquals(session.refs, extended.refs.take(1))
    }

    @Test fun restoredBatchCannotMakeNextBatchDrawWithoutAnUpperBound() {
        val owner = RandomPracticeOwner(listOf(ref), seed = 1)
        val session = StudySession.createUnlimitedRandom(List(999) { ref }, StudyMode.BATCH, "bank", 999)
            .submitBatch().copy(batchSize = 99_999_999)
        var calls = 0
        val next = owner.nextBatch(session) {
            if (++calls > 1000) throw ExcessDraws()
            it
        }
        assertEquals(999, calls)
        assertEquals(999, next.batchSize)
        assertEquals(999, next.batchStart)
        assertEquals(1998, next.refs.size)
        assertEquals(session.results, next.results)
    }

    @Test fun continuationCodecAndRestoredSessionRespectTheSameBound() {
        val saved = PracticeContinuation("ALL", setOf(QuestionType.SINGLE), StudyMode.BATCH,
            0, 1001, true, 99_999_999, 1L)
        assertEquals(999, org.json.JSONObject(saved.encode()).getInt("batchSize"))
        val legacy = org.json.JSONObject(saved.encode()).put("batchSize", 99_999_999).toString()
        val decoded = assertNotNull(PracticeContinuation.decode(legacy))
        assertEquals(999, decoded.batchSize)
        val restored = assertNotNull(decoded.createSession(listOf(ContinuationBank("b", "bank", "group",
            List(1001) { ref.question.copy(id = "q$it") })), emptySet()))
        assertEquals(999, restored.batchSize)
    }

    @Test fun instantDrawStaysSingleAndMaximumBatchRemainsAccepted() {
        val owner = RandomPracticeOwner(listOf(ref), seed = 1)
        assertEquals(1, owner.initialRefs(StudyMode.INSTANT, 99_999_999).size)
        assertEquals(999, owner.initialRefs(StudyMode.BATCH, 999).size)
        assertEquals(1, owner.initialRefs(StudyMode.BATCH, 0).size)
    }
}
