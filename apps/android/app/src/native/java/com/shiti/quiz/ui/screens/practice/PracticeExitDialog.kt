package com.shiti.quiz.ui.screens.practice

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiRadius

@Composable
internal fun PracticeExitConfirmDialog(
    canSaveProgress: Boolean,
    reciteMode: Boolean,
    isUnlimitedRandomPractice: Boolean,
    saveError: String?,
    onDismiss: () -> Unit,
    onDirectExit: () -> Unit,
    onSaveAndExit: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ShitiColors.DialogSurface,
        title = {
            Text(
                text = if (isUnlimitedRandomPractice) "结束练习？" else "退出练习？",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = saveError ?: if (isUnlimitedRandomPractice) {
                    "已提交的题目会保留在学习记录中，未提交的答案不会计入记录。"
                } else if (canSaveProgress) {
                    if (reciteMode) {
                        "退出后将保存当前背题进度，下次可从当前位置继续。"
                    } else {
                        "退出后将保存已作答记录与当前顺序进度，下次可从当前位置继续。"
                    }
                } else {
                    "退出后将结束当前练习，已作答题目会保留在学习记录中。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (saveError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            val buttonShape = RoundedCornerShape(ShitiRadius.Pill)
            when {
                isUnlimitedRandomPractice -> Button(onClick = onSaveAndExit, shape = buttonShape) {
                    Text("结束并保存", fontWeight = FontWeight.SemiBold)
                }
                canSaveProgress -> Button(onClick = onSaveAndExit, shape = buttonShape) {
                    Text("保存退出", fontWeight = FontWeight.SemiBold)
                }
                else -> Button(onClick = onDirectExit, shape = buttonShape) {
                    Text("退出", fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}
