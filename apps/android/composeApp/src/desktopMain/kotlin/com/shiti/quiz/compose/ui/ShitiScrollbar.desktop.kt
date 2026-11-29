package com.shiti.quiz.compose.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp

// A measured sibling lane keeps the thumb inside the page and clear of its content.
private fun Modifier.shitiScrollbarLane(): Modifier =
    width(16.dp).padding(horizontal = 4.dp, vertical = 16.dp).clipToBounds()

@Composable
internal actual fun ShitiVerticalScrollbar(scrollState: ScrollState, modifier: Modifier) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(scrollState),
        modifier = modifier.shitiScrollbarLane()
    )
}

@Composable
internal actual fun ShitiVerticalScrollbar(listState: LazyListState, modifier: Modifier) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(listState),
        modifier = modifier.shitiScrollbarLane()
    )
}
