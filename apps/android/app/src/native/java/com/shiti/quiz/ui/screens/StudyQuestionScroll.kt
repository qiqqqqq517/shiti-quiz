package com.shiti.quiz.ui.screens

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.shiti.quiz.ui.theme.ShitiMotion

internal data class StudyQuestionScrollPosition(
    val sessionSeed: Long,
    val questionKey: String?,
    val index: Int
)

@Composable
internal fun ResetStudyQuestionScrollOnChange(
    scrollState: ScrollState,
    position: StudyQuestionScrollPosition,
    active: Boolean,
    motionEnabled: Boolean
) {
    var previousPosition by remember(scrollState) { mutableStateOf(position) }
    val currentMotionEnabled by rememberUpdatedState(motionEnabled)
    val currentActive by rememberUpdatedState(active)
    LaunchedEffect(scrollState, position) {
        val changed = previousPosition != position
        previousPosition = position
        // Preserve restored positions on entry and ignore answer/timer/settings recompositions.
        if (changed && currentActive && scrollState.value != 0) {
            if (currentMotionEnabled) {
                scrollState.animateScrollTo(0, tween(ShitiMotion.ExpandMillis, easing = ShitiMotion.EaseOut))
            } else {
                scrollState.scrollTo(0)
            }
        }
    }
}
