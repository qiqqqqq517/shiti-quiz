package com.shiti.quiz.compose.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Real pointer input on the page's scrollbar, without a database or application fixture. */
@OptIn(ExperimentalTestApi::class)
class ShitiScrollbarUiTest {
    @get:Rule val ui = createComposeRule()

    @Test
    fun draggingScrollablePageThumbMovesContentUsingTheSuppliedScrollState() =
        verifyScrollablePage(ScrollbarInput.Drag)

    @Test
    fun clickingScrollablePageTrackMovesContentUsingTheSuppliedScrollState() =
        verifyScrollablePage(ScrollbarInput.TrackClick)

    @Test
    fun draggingLazyPageThumbMovesTheSuppliedListStateAndVisibleItems() =
        verifyLazyPage(ScrollbarInput.Drag)

    @Test
    fun clickingLazyPageTrackMovesTheSuppliedListStateAndVisibleItems() =
        verifyLazyPage(ScrollbarInput.TrackClick)

    private fun verifyScrollablePage(input: ScrollbarInput) {
        val suppliedState = ScrollState(0)
        lateinit var density: Density
        var firstItemTop = Float.NaN
        ui.setContent {
            density = LocalDensity.current
            MaterialTheme {
                Box(Modifier.size(360.dp, 240.dp)) {
                    ShitiScrollablePage(
                        modifier = Modifier.testTag(PageTag),
                        verticalSpacing = 0.dp,
                        scrollState = suppliedState
                    ) {
                        repeat(40) { index ->
                            Box(
                                Modifier.fillMaxWidth().height(64.dp).then(
                                    if (index == 0) Modifier.onGloballyPositioned {
                                        firstItemTop = it.positionInRoot().y
                                    } else Modifier
                                )
                            )
                        }
                    }
                }
            }
        }
        val initialTop = ui.runOnIdle {
            assertTrue(suppliedState.maxValue > 0, "The fixture must overflow its viewport")
            assertTrue(firstItemTop.isFinite())
            firstItemTop
        }

        useScrollbar(input, density)
        ui.waitForIdle()
        ui.runOnIdle {
            assertTrue(suppliedState.value > 0, "Pointer input must change the caller's state instance")
            // Both the scrollbar and the content must consume the supplied object. A separately
            // remembered content ScrollState would leave this position unchanged and fail here.
            assertEquals(
                -suppliedState.value.toFloat(),
                firstItemTop - initialTop,
                absoluteTolerance = 1f,
                message = "Content displacement must follow the supplied ScrollState"
            )
        }
    }

    private fun verifyLazyPage(input: ScrollbarInput) {
        val suppliedState = LazyListState()
        lateinit var density: Density
        ui.setContent {
            density = LocalDensity.current
            MaterialTheme {
                Box(Modifier.size(360.dp, 240.dp)) {
                    ShitiLazyPage(
                        modifier = Modifier.testTag(PageTag),
                        verticalSpacing = 0.dp,
                        listState = suppliedState
                    ) {
                        items(40) { index ->
                            Box(Modifier.fillMaxWidth().height(64.dp).testTag(lazyItemTag(index)))
                        }
                    }
                }
            }
        }
        ui.runOnIdle {
            assertTrue(suppliedState.canScrollForward, "The fixture must contain offscreen items")
            assertEquals(0, suppliedState.firstVisibleItemIndex)
        }

        useScrollbar(input, density)
        ui.waitForIdle()
        val firstVisibleIndex = ui.runOnIdle {
            assertTrue(suppliedState.firstVisibleItemIndex > 0, "The caller's LazyListState must advance")
            suppliedState.firstVisibleItemIndex
        }
        ui.onNodeWithTag(lazyItemTag(firstVisibleIndex)).assertIsDisplayed()
    }

    private fun useScrollbar(input: ScrollbarInput, density: Density) {
        val laneCenterInset = with(density) { 8.dp.toPx() }
        val thumbStart = with(density) { 24.dp.toPx() }
        // The fixed fixture gives a known right-hand lane. Assert behavior, not its styling.
        ui.onNodeWithTag(PageTag).performMouseInput {
            val x = width - laneCenterInset
            when (input) {
                ScrollbarInput.Drag -> {
                    moveTo(Offset(x, thumbStart))
                    press()
                    moveTo(Offset(x, height * 0.4f))
                    moveTo(Offset(x, height * 0.75f))
                    release()
                }
                ScrollbarInput.TrackClick -> click(Offset(x, height * 0.85f))
            }
        }
    }

    private enum class ScrollbarInput { Drag, TrackClick }

    private companion object {
        const val PageTag = "scrollbar-page"
        fun lazyItemTag(index: Int) = "scrollbar-lazy-item-$index"
    }
}
