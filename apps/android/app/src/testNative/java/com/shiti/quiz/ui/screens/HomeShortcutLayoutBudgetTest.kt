package com.shiti.quiz.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeShortcutLayoutBudgetTest {

    @Test
    fun cardAndGridBudgetsReserveContentHeightAndSafetyMarginAcrossFontScales() {
        val scales = listOf(1.0f, 1.15f, 1.3f, 1.5f, 2.0f)
        var previousGrid = 0f

        for (scale in scales) {
            val requiredContentDp = 24f + 38f + 10f + 2f + (30f + 20f) * scale
            val cardBudget = homeShortcutCardMinHeightDp(scale)
            val gridBudget = homeShortcutGridMinHeightDp(scale)

            assertTrue(
                "Card min height ($cardBudget) should exceed content height ($requiredContentDp) at fontScale=$scale",
                cardBudget > requiredContentDp
            )
            assertEquals(
                "Grid min height should equal two cards plus 10dp spacing at fontScale=$scale",
                cardBudget * 2f + 10f,
                gridBudget,
                0.001f
            )
            assertTrue(
                "Grid min height should grow monotonically past 1.2x fontScale (scale=$scale)",
                gridBudget > previousGrid
            )
            previousGrid = gridBudget
        }
    }

    @Test
    fun fontScaleBelowOneUsesDefaultOneBaseline() {
        assertEquals(homeShortcutCardMinHeightDp(1.0f), homeShortcutCardMinHeightDp(0.85f), 0.001f)
        assertEquals(homeShortcutGridMinHeightDp(1.0f), homeShortcutGridMinHeightDp(0.85f), 0.001f)
    }
}
