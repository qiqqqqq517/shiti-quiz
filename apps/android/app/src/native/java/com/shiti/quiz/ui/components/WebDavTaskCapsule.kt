package com.shiti.quiz.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.sync.webdav.WebDavBackupManager
import com.shiti.quiz.sync.webdav.WebDavTaskStage
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiRadius

@Composable
fun WebDavTaskCapsule(visible: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val manager = remember { WebDavBackupManager.getInstance(context) }
    val task by manager.task.collectAsState()
    var lastTask by remember { mutableStateOf(task) }
    SideEffect { if (task != null) lastTask = task }
    val value = task ?: lastTask
    val motionEnabled = QuizRepository.cardAnimationEnabled
    AnimatedVisibility(
        visible = visible && task != null,
        modifier = modifier,
        enter = if (motionEnabled) fadeIn(tween(ShitiMotion.OptionColorMillis)) + expandVertically(tween(ShitiMotion.ExpandMillis, easing = ShitiMotion.EaseOut)) else EnterTransition.None,
        exit = if (motionEnabled) fadeOut(tween(ShitiMotion.PageFadeOutMillis)) + shrinkVertically(tween(ShitiMotion.OptionColorMillis)) else ExitTransition.None
    ) {
        // The manager clears its task immediately on dismiss; keep its last content for exit.
        if (value != null) {
            val isRunning = value.stage in setOf(WebDavTaskStage.RUNNING, WebDavTaskStage.CANCELLING)
            val isFailed = value.stage == WebDavTaskStage.FAILED
            val isSucceeded = value.stage == WebDavTaskStage.SUCCEEDED
            val accentColor = when {
                isFailed -> ShitiColors.StateDanger
                isSucceeded -> ShitiColors.StateSuccess
                else -> MaterialTheme.colorScheme.primary
            }
            val badgeBgColor = when {
                isFailed -> ShitiColors.IconBadgeDanger
                isSucceeded -> ShitiColors.IconBadgeSuccess
                else -> ShitiColors.IconBadgePrimary
            }
            val shape = RoundedCornerShape(ShitiRadius.Pill)
            val shadowModifier = if (!ShitiColors.isDarkMode) {
                Modifier.shadow(
                    elevation = ShitiDimens.FloatingCapsuleElevation,
                    shape = shape,
                    clip = false,
                    ambientColor = ShitiColors.CardShadow.copy(alpha = 0.10f),
                    spotColor = ShitiColors.CardShadow.copy(alpha = 0.16f)
                )
            } else {
                Modifier
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(shadowModifier)
                    .shitiNoRippleClickable(onClick = onOpen),
                shape = shape,
                color = ShitiColors.DialogSurface,
                border = BorderStroke(ShitiDimens.Hairline, accentColor.copy(alpha = 0.45f)),
                shadowElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(badgeBgColor),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.2.dp,
                                color = accentColor
                            )
                        } else {
                            Icon(
                                imageVector = when {
                                    isFailed -> Icons.Rounded.ErrorOutline
                                    isSucceeded -> Icons.Rounded.CheckCircle
                                    else -> Icons.Rounded.CloudUpload
                                },
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                isFailed -> "云端备份需要处理"
                                isSucceeded -> "云端备份完成"
                                isRunning -> "正在云端备份"
                                else -> "云端备份"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = value.message.ifBlank { "正在处理……" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!isRunning) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            modifier = Modifier.shitiNoRippleClickable { manager.dismissFinishedTask() },
                            shape = RoundedCornerShape(ShitiRadius.Pill),
                            color = badgeBgColor
                        ) {
                            Text(
                                text = "收起",
                                color = accentColor,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
