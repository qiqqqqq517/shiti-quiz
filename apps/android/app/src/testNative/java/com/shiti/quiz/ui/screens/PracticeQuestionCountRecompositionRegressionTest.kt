package com.shiti.quiz.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class PracticeQuestionCountRecompositionRegressionTest {
    @Test
    fun firstEntryDefaultsToFiveQuestions() {
        val mode = normalizeVisiblePracticeCountMode("custom", availableCount = 5)

        assertEquals("custom", mode)
        assertEquals(5, resolvePracticeQuestionCount(mode, customCount = 5, availableCount = 5))
    }

    @Test
    fun savingAllPreferenceDoesNotReinitializeCurrentSelection() {
        val before = practiceQuestionCountInitializationKey(
            practiceScopeKey = "BANK:one",
            initialAvailableCount = 5,
            rememberSettingsEnabled = true,
            preferredMode = "custom"
        )
        val after = practiceQuestionCountInitializationKey(
            practiceScopeKey = "BANK:one",
            initialAvailableCount = 5,
            rememberSettingsEnabled = true,
            preferredMode = "all"
        )

        assertEquals(before, after)
        assertEquals(
            8,
            resolvePracticeQuestionCount(
                mode = "all",
                customCount = 5,
                availableCount = 8
            )
        )
    }

    @Test
    fun customAndHalfModesKeepTheirOwnCounts() {
        assertEquals(
            3,
            resolvePracticeQuestionCount(
                mode = normalizeVisiblePracticeCountMode("custom", availableCount = 8),
                customCount = 3,
                availableCount = 8
            )
        )
        assertEquals(
            4,
            resolvePracticeQuestionCount(
                mode = normalizeVisiblePracticeCountMode("half", availableCount = 8),
                customCount = 3,
                availableCount = 8
            )
        )
    }

    @Test
    fun allModeExpandsWhenMoreQuestionTypesBecomeAvailable() {
        val initialCount = resolvePracticeQuestionCount(
            mode = "all",
            customCount = 5,
            availableCount = 5
        )
        val expandedCount = resolvePracticeQuestionCount(
            mode = "all",
            customCount = initialCount,
            availableCount = 8
        )

        assertEquals(5, initialCount)
        assertEquals(8, expandedCount)
    }
}
