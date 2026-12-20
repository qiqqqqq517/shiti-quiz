package com.shiti.quiz.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.theme.ShitiMotion

fun Modifier.shitiPressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    targetScale: Float = ShitiMotion.PressScale
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed && QuizRepository.cardAnimationEnabled) targetScale else 1f,
        animationSpec = tween(durationMillis = ShitiMotion.PressScaleMillis, easing = ShitiMotion.EaseOut),
        label = "shiti_press_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

fun Modifier.shitiNoRippleClickable(
    enabled: Boolean = true,
    scaleOnPress: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val base = if (scaleOnPress) shitiPressScale(interactionSource, enabled = enabled) else this
    base.clickable(
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        role = role,
        onClick = onClick
    )
}
