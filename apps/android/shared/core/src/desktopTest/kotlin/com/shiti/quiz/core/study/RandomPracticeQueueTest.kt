package com.shiti.quiz.core.study

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RandomPracticeQueueTest {
    @Test
    fun cyclesWithoutRepeatingWithinEachRound() {
        val queue = RandomPracticeQueue(listOf("a", "b", "c"), 42L)

        val drawn = List(7) { queue.next() }

        assertEquals(7, drawn.size)
        assertTrue(drawn.all { it != null })
        val values = drawn.filterNotNull()
        assertEquals(setOf("a", "b", "c"), values.take(3).toSet())
        assertEquals(setOf("a", "b", "c"), values.drop(3).take(3).toSet())
    }

    @Test
    fun emptyPoolReturnsNull() {
        assertNull(RandomPracticeQueue(emptyList<String>(), 1L).next())
    }

    @Test
    fun singletonCanBeDrawnAcrossRounds() {
        val queue = RandomPracticeQueue(listOf("only"), 1L)

        assertEquals(List(4) { "only" }, List(4) { queue.next() })
    }

    @Test
    fun sameSeedProducesSameSequence() {
        val first = RandomPracticeQueue(listOf(1, 2, 3), 9L)
        val second = RandomPracticeQueue(listOf(1, 2, 3), 9L)

        assertEquals(List(20) { first.next() }, List(20) { second.next() })
    }

    @Test
    fun firstRoundPriorityIsKeptBeforeSeenQuestions() {
        val queue = RandomPracticeQueue(listOf("a", "b", "c"), 7L, setOf("b"))

        assertEquals("b", queue.next())
        assertEquals(setOf("a", "c"), List(2) { queue.next() }.toSet())
        assertEquals(setOf("a", "b", "c"), List(3) { queue.next() }.toSet())
    }

    @Test
    fun sourceMutationDoesNotChangeThePool() {
        val source = mutableListOf("a", "b")
        val queue = RandomPracticeQueue(source, 3L)
        source.clear()

        assertEquals(setOf("a", "b"), List(2) { queue.next() }.toSet())
    }
}
