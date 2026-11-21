package com.shiti.quiz.compose.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AiBatchProgressTest {
    @Test
    fun cancellationKeepsFinishedSuggestionsAndRejectsLateResponses() {
        val started = AiBatchProgress().start(listOf("a", "b", "c"))
        val partial = started.record(started.runId, succeeded = setOf("a"), failed = setOf("b"))
        val cancelled = partial.cancel()

        assertFalse(cancelled.running)
        assertEquals(setOf("a"), cancelled.successfulIds)
        assertEquals(setOf("b", "c"), cancelled.failedIds)
        assertEquals(cancelled, cancelled.record(started.runId, succeeded = setOf("c")))
    }

    @Test
    fun retryRequestsOnlyUnsuccessfulQuestionsWithoutDiscardingFinishedWork() {
        val started = AiBatchProgress().start(listOf("a", "b", "c"))
        val partial = started.record(started.runId, succeeded = setOf("a"), failed = setOf("b", "c"))
        val retried = partial.finish(started.runId).retryFailed()

        assertTrue(retried.running)
        assertEquals(listOf("b", "c"), retried.activeIds)
        assertEquals(setOf("a"), retried.successfulIds)
        assertTrue(retried.failedIds.isEmpty())
        assertEquals(retried, retried.record(started.runId, succeeded = setOf("b")))

        val finished = retried.record(retried.runId, succeeded = setOf("b", "c")).finish(retried.runId)
        assertEquals(setOf("a", "b", "c"), finished.successfulIds)
        assertFalse(finished.running)
        assertEquals(finished, finished.retryFailed())
    }
}
