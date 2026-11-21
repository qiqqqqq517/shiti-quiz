package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.cloud.mineru.MinerUMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DocumentRequestValidationTest {
    @Test fun freeModeAcceptsSinglePageAndTwentyConsecutivePages() {
        assertEquals("5", DocumentRequestValidation.pageRange(MinerUMode.FREE, " 5 "))
        assertEquals("2-21", DocumentRequestValidation.pageRange(MinerUMode.FREE, "2 - 21"))
        assertEquals("", DocumentRequestValidation.pageRange(MinerUMode.FREE, ""))
    }

    @Test fun freeModeRejectsDiscontinuousRanges() {
        assertFailsWith<IllegalArgumentException> { DocumentRequestValidation.pageRange(MinerUMode.FREE, "1-10,15") }
    }

    @Test fun freeModeRejectsMoreThanTwentyPages() {
        assertFailsWith<IllegalArgumentException> { DocumentRequestValidation.pageRange(MinerUMode.FREE, "1-21") }
    }

    @Test fun bothModesRejectZeroReversedAndOverflowingPages() {
        MinerUMode.entries.forEach { mode ->
            listOf("0", "2-1", "999999999999999999999").forEach { range ->
                assertFailsWith<IllegalArgumentException>("$mode: $range") { DocumentRequestValidation.pageRange(mode, range) }
            }
        }
    }

    @Test fun preciseModeKeepsMultipleRanges() {
        assertEquals("2,4-6", DocumentRequestValidation.pageRange(MinerUMode.PRECISE, "2, 4 - 6"))
    }
}
