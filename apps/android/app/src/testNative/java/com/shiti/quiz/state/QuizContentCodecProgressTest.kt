package com.shiti.quiz.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class QuizContentCodecProgressTest {
    private val codec = QuizContentCodec({ it }, { it?.trim().orEmpty() })

    @Test fun strictProgressReadsOnlyNonNegativeIntValues() {
        assertEquals(mapOf("BANK:a" to 0, "BANK:b" to 7, "GROUP:g" to Int.MAX_VALUE),
            codec.parseSequentialProgressJson("{\"BANK:a\":0,\"BANK:b\":7,\"GROUP:g\":2147483647}"))
        assertEquals(emptyMap<String, Int>(), codec.parseSequentialProgressJson(null))
        assertEquals(emptyMap<String, Int>(), codec.parseSequentialProgressJson("  "))
    }

    @Test fun fractionalStringOverflowNegativeAndBlankScopeProgressIsRejected() {
        listOf(
            "{\"BANK:a\":1.5}",
            "{\"BANK:a\":\"2\"}",
            "{\"BANK:a\":4294967296}",
            "{\"BANK:a\":-1}",
            "{\"\":0}"
        ).forEach { json ->
            assertThrows(json, IllegalArgumentException::class.java) { codec.parseSequentialProgressJson(json) }
        }
    }
}