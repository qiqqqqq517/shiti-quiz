package com.shiti.quiz.ui.components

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
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.document.DocumentRecognitionTask
import com.shiti.quiz.document.DocumentTaskStage
import com.shiti.quiz.document.isWorking
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiRadius

@Composable
fun DocumentTaskCapsule(
    task: DocumentRecognitionTask,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accentColor = when (task.stage) {
        DocumentTaskStage.READY -> ShitiColors.StateSuccess
        DocumentTaskStage.PAUSED -> ShitiColors.StateWarning
        DocumentTaskStage.FAILED -> ShitiColors.StateDanger
        else -> MaterialTheme.colorScheme.primary
    }
    val badgeBgColor = when (task.stage) {
        DocumentTaskStage.READY -> ShitiColors.IconBadgeSuccess
        DocumentTaskStage.PAUSED -> ShitiColors.IconBadgeWarm
        DocumentTaskStage.FAILED -> ShitiColors.IconBadgeDanger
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
        modifier = modifier
            .fillMaxWidth()
            .then(shadowModifier)
            .shitiNoRippleClickable(onClick = onClick),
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
                if (task.isWorking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.2.dp,
                        color = accentColor
                    )
                } else {
                    Icon(
                        imageVector = when (task.stage) {
                            DocumentTaskStage.READY -> Icons.Rounded.CheckCircle
                            DocumentTaskStage.PAUSED -> Icons.Rounded.PauseCircle
                            DocumentTaskStage.FAILED -> Icons.Rounded.ErrorOutline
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
                    text = when (task.stage) {
                        DocumentTaskStage.READY -> "PDF 识别完成"
                        DocumentTaskStage.PAUSED -> "PDF 识别已暂停"
                        DocumentTaskStage.FAILED -> "PDF 识别需要处理"
                        else -> "正在在线识别 PDF"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = task.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(ShitiRadius.Pill),
                color = badgeBgColor
            ) {
                Text(
                    text = "查看",
                    color = accentColor,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}
