package com.shiti.quiz.compose.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// Android keeps its existing native scroll feedback and uses the full page width.
@Composable
internal actual fun ShitiVerticalScrollbar(scrollState: ScrollState, modifier: Modifier) = Unit

@Composable
internal actual fun ShitiVerticalScrollbar(listState: LazyListState, modifier: Modifier) = Unit
