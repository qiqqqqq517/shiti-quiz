package com.shiti.quiz.ui.screens.practice

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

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
        title = { Text(if (isUnlimitedRandomPractice) "结束练习？" else "退出练习？") },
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
            when {
                isUnlimitedRandomPractice -> TextButton(onClick = onSaveAndExit) { Text("结束并保存") }
                canSaveProgress -> TextButton(onClick = onSaveAndExit) { Text("保存退出") }
                else -> TextButton(onClick = onDirectExit) { Text("退出") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
