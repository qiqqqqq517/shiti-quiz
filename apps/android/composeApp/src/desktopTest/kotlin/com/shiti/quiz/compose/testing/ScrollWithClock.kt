package com.shiti.quiz.compose.testing

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.performScrollTo

/** ScrollBy is animated in Compose 1.12, so scrolling must be allowed to advance frames. */
fun SemanticsNodeInteraction.performScrollToWithClock(rule: ComposeContentTestRule): SemanticsNodeInteraction {
    val autoAdvance = rule.mainClock.autoAdvance
    rule.mainClock.autoAdvance = true
    return try {
        performScrollTo()
    } finally {
        rule.mainClock.autoAdvance = autoAdvance
    }
}
