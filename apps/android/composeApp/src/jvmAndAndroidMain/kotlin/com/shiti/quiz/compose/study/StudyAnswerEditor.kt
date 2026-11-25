package com.shiti.quiz.compose.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.ui.ShitiOptionCard
import com.shiti.quiz.compose.ui.ShitiOptionResultState
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.core.text.LatexDisplayFormatter
import com.shiti.quiz.data.StudyAnswerResult
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.random.Random

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudyAnswerEditor(
    question: Question,
    answer: List<String>,
    enabled: Boolean,
    shuffle: Boolean,
    shuffleSeed: Int,
    feedback: StudyAnswerResult? = null,
    onAnswer: (List<String>) -> Unit
) {
    when (question.type) {
        QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.JUDGE -> {
            val originalOptions = if (question.type == QuestionType.JUDGE && question.options.isEmpty())
                listOf(Option("A", "正确"), Option("B", "错误")) else question.options
            // 保留原选项键，答案与笔迹不会因显示顺序改变而换到另一选项。
            val options = remember(originalOptions, shuffle, shuffleSeed, question.type) {
                if (shuffle && question.type != QuestionType.JUDGE) originalOptions.shuffled(Random(shuffleSeed)) else originalOptions
            }
            val correctKeys = remember(question, feedback) {
                if (feedback != null) AnswerEvaluator.objectiveOptionKeys(question) else emptySet()
            }
            val selectedKeys = remember(answer) { answer.map { it.trim().uppercase() }.toSet() }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                options.forEach { option ->
                    val normalizedKey = option.key.trim().uppercase()
                    val selected = normalizedKey in selectedKeys
                    val resultState = when {
                        feedback == null -> ShitiOptionResultState.Neutral
                        normalizedKey in correctKeys -> ShitiOptionResultState.Correct
                        selected -> ShitiOptionResultState.Wrong
                        else -> ShitiOptionResultState.Neutral
                    }
                    ShitiOptionCard(
                        label = option.key,
                        text = LatexDisplayFormatter.format(option.text),
                        selected = selected,
                        resultState = resultState,
                        enabled = enabled,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        onClick = {
                            onAnswer(
                                if (question.type == QuestionType.MULTIPLE) {
                                    if (option.key in answer) answer - option.key else answer + option.key
                                } else {
                                    listOf(option.key)
                                }
                            )
                        }
                    )
                }
                if (question.type == QuestionType.MULTIPLE && enabled) {
                    Text(
                        text = "多选题：可选择多个选项，确认后点击下方提交。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        QuestionType.CLOZE -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            question.clozeItems.forEachIndexed { index, item ->
                val currentChoice = answer.getOrNull(index).orEmpty()
                val correctKey = item.answer.trim().uppercase()
                ShitiSubCard(contentPadding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("第 ${item.number} 空", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (feedback != null && correctKey.isNotBlank()) {
                            val blankCorrect = currentChoice.trim().uppercase() == correctKey
                            ShitiStatusBadge(
                                text = if (blankCorrect) "正确 · $correctKey" else "参考答案：$correctKey",
                                tone = if (blankCorrect) ShitiTone.Success else ShitiTone.Error
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        item.options.forEach { option ->
                            val selected = currentChoice == option.key
                            FilterChip(
                                selected = selected,
                                enabled = enabled,
                                onClick = {
                                    onAnswer(List(question.clozeItems.size) { if (it == index) option.key else answer.getOrNull(it).orEmpty() })
                                },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                label = { Text("${option.key}. ${LatexDisplayFormatter.format(option.text)}", style = MaterialTheme.typography.bodyMedium) }
                            )
                        }
                    }
                }
            }
        }

        QuestionType.BLANK -> {
            val count = if (MultiBlankSupport.hasStructuredAnswers(question)) question.blankAnswers.size else 1
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(count) { index ->
                    OutlinedTextField(
                        value = answer.getOrNull(index).orEmpty(),
                        onValueChange = { value -> onAnswer(List(count) { if (it == index) value else answer.getOrNull(it).orEmpty() }) },
                        label = { Text(if (count == 1) "你的答案" else "第 ${index + 1} 空") },
                        placeholder = { Text("请输入答案") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        readOnly = !enabled
                    )
                }
                Text(
                    text = if (count > 1) "多空填空题请按题空顺序填写，提交后自动比对。" else "填空题提交后会与参考答案自动比对。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        QuestionType.SHORT -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = answer.firstOrNull().orEmpty(),
                onValueChange = { onAnswer(listOf(it)) },
                label = { Text("你的作答") },
                placeholder = { Text("写下你的作答，提交后可对照参考答案和解析。") },
                minLines = 4,
                readOnly = !enabled,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "简答题提交后展示参考答案和解析，不自动判分。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
