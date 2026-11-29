package com.shiti.quiz.compose.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Emits a separate scrollbar lane on Desktop and no layout node on Android. */
@Composable
internal expect fun ShitiVerticalScrollbar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier
)

@Composable
internal expect fun ShitiVerticalScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier
)
