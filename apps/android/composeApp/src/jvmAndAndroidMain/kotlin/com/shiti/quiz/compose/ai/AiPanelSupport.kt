package com.shiti.quiz.compose.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiProfile
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.importer.model.Question
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun loadAiProfile(store: AiProfileStore): AiProfile = withContext(Dispatchers.IO) {
    store.load()?.takeIf { it.apiBaseUrl.isNotBlank() && it.modelName.isNotBlank() }
        ?: error("请先在 AI 设置中保存接口地址和模型。")
}

internal fun aiFailureMessage(error: Throwable, profile: AiProfile? = null): String {
    val message = error.message?.takeIf(String::isNotBlank) ?: "处理失败，请稍后重试。"
    val secret = profile?.apiKey.orEmpty()
    return (if (secret.isBlank()) message else message.replace(secret, "***")).take(600)
}

@Composable
internal fun AiWarning(text: String) {
    if (text.isNotBlank()) ShitiNoticeBanner(text = text, tone = ShitiTone.Warning)
}

internal fun questionDifferences(original: Question, proposed: Question): List<Triple<String, String, String>> {
    fun options(question: Question) = question.options.joinToString("\n") { "${it.key}. ${it.text}" }
    fun formatBlanks(items: List<List<String>>) = items.mapIndexed { i, group ->
        "第 ${i + 1} 空：${group.joinToString(" | ")}"
    }.joinToString("\n")
    return listOf(
        Triple("题型", com.shiti.quiz.compose.study.studyTypeLabel(original.type), com.shiti.quiz.compose.study.studyTypeLabel(proposed.type)),
        Triple("题干", original.question, proposed.question),
        Triple("选项", options(original), options(proposed)),
        Triple("答案", original.answer.joinToString("、"), proposed.answer.joinToString("、")),
        Triple("分空答案", formatBlanks(original.blankAnswers), formatBlanks(proposed.blankAnswers)),
        Triple("解析", original.analysis, proposed.analysis),
        Triple("知识点", original.knowledgePoints.joinToString("、"), proposed.knowledgePoints.joinToString("、")),
        Triple("难度", original.difficulty, proposed.difficulty),
        Triple("标签", original.tags.joinToString("、"), proposed.tags.joinToString("、")),
        Triple("审核状态", original.reviewStatus, proposed.reviewStatus),
        Triple("AI 置信度", original.aiConfidence?.toString().orEmpty(), proposed.aiConfidence?.toString().orEmpty()),
        Triple("核对提示", original.warnings.joinToString("\n"), proposed.warnings.joinToString("\n"))
    ).filter { it.second != it.third }
}

@Composable
internal fun AiQuestionComparison(original: Question, proposed: Question) {
    val changes = questionDifferences(original, proposed)
    if (changes.isEmpty()) {
        Text("没有需要修改的内容。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        changes.forEach { (label, before, after) ->
            ShitiSubCard(contentPadding = 12.dp) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text("原值：${before.ifBlank { "（空）" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("建议：${after.ifBlank { "（空）" }}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun AiApplyConfirmation(
    original: Question,
    proposed: Question,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val scoringChanges = original.type != proposed.type || original.question != proposed.question ||
        original.options != proposed.options || original.answer != proposed.answer || original.blankAnswers != proposed.blankAnswers
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("确认采纳本题建议") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("请逐项核对，确认后将写入这道题。")
                if (scoringChanges) ShitiNoticeBanner("修改题干、选项或答案将使当前练习/考试结果失效。", ShitiTone.Error)
                AiQuestionComparison(original, proposed)
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("已核对，确认写入") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("继续核对") } }
    )
}
