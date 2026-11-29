package com.shiti.quiz.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.sync.webdav.WebDavBackupManager
import com.shiti.quiz.sync.webdav.WebDavTaskStage
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.theme.ShitiMotion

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
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    TextButton(onClick = onOpen, modifier = Modifier.weight(1f)) {
                        Text("云端备份 · ${value.message.ifBlank { "正在处理……" }}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (value.stage !in setOf(WebDavTaskStage.RUNNING, WebDavTaskStage.CANCELLING)) {
                        TextButton(onClick = { manager.dismissFinishedTask() }) { Text("收起") }
                    }
                }
            }
        }
    }
}
