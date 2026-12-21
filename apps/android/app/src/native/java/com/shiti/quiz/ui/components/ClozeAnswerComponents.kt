package com.shiti.quiz.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.importer.model.ClozeSupport
import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.ui.theme.ShitiRadius

/** 一篇文章一次展示，每个空位分别选择，不将多个答案合并成单选。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClozeAnswerInputs(
    question: Question,
    values: List<String>,
    enabled: Boolean,
    showCorrect: Boolean,
    onAnswer: (Int, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = ClozeSupport.padAnswers(values, question.clozeItems.size)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (showCorrect && ClozeSupport.hasCompleteReference(question)) {
            Text(
                "本篇答对 ${ClozeSupport.correctCount(question, selected)} / ${question.clozeItems.size} 空",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        question.clozeItems.forEachIndexed { index, item ->
            Text("第 ${item.number} 空", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item.options.forEach { option ->
                    val key = option.key.uppercase()
                    FilterChip(
                        selected = selected[index] == key,
                        onClick = { onAnswer(index, key) },
                        enabled = enabled,
                        shape = RoundedCornerShape(ShitiRadius.Pill),
                        label = { Text("${option.key}. ${option.text}") }
                    )
                }
            }
            if (showCorrect) {
                val answer = item.answer.ifBlank { "未识别" }
                val verdict = if (item.answer.isBlank()) "待核对" else if (selected[index].isBlank()) "未作答" else if (selected[index] == item.answer) "正确" else "错误"
                Text("正确答案：$answer · $verdict", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** 题库核对界面：逐空修改选项文本、参考答案，而不是编辑合并后的单一答案串。 */
@Composable
fun ClozeAnswerEditor(question: Question, onChange: (Question) -> Unit) {
    fun updateItems(items: List<ClozeItem>) = onChange(question.copy(clozeItems = items, answer = items.map { it.answer }))
    fun updateItem(index: Int, item: ClozeItem) = updateItems(question.clozeItems.mapIndexed { i, old -> if (i == index) item else old })
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        question.clozeItems.forEachIndexed { index, item ->
            Row {
                Text("第 ${item.number} 空", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f))
                TextButton(onClick = { updateItems(question.clozeItems.filterIndexed { i, _ -> i != index }) }) { Text("移除此空") }
            }
            item.options.forEachIndexed { optionIndex, option ->
                Row {
                OutlinedTextField(
                    value = option.text,
                    onValueChange = { text ->
                        val nextOptions = item.options.mapIndexed { j, old -> if (j == optionIndex) old.copy(text = text) else old }
                        updateItem(index, item.copy(options = nextOptions))
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text("${option.key} 选项内容") },
                    singleLine = true
                )
                TextButton(
                    onClick = {
                        updateItem(index, item.copy(
                            options = item.options.filterIndexed { j, _ -> j != optionIndex },
                            answer = if (item.answer.equals(option.key, true)) "" else item.answer
                        ))
                    },
                    enabled = item.options.size > 2
                ) { Text("移除") }
                }
                Spacer(Modifier.height(4.dp))
            }
            TextButton(onClick = {
                val key = ('A'..'Z').firstOrNull { letter -> item.options.none { it.key.equals(letter.toString(), true) } }
                if (key != null) updateItem(index, item.copy(options = item.options + Option(key.toString(), "")))
            }, enabled = item.options.size < 26) { Text("添加选项") }
            OutlinedTextField(
                value = item.answer,
                onValueChange = { answer ->
                    val normalized = answer.trim().uppercase().take(1)
                    updateItem(index, item.copy(answer = normalized))
                },
                label = { Text("第 ${item.number} 空正确答案（现有选项标记）") },
                singleLine = true
            )
            OutlinedTextField(
                value = item.analysis,
                onValueChange = { updateItem(index, item.copy(analysis = it)) },
                label = { Text("第 ${item.number} 空解析") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        OutlinedButton(onClick = {
            val number = (question.clozeItems.maxOfOrNull { it.number } ?: 0) + 1
            updateItems(question.clozeItems + ClozeItem(number, ('A'..'D').map { Option(it.toString(), "") }))
        }, modifier = Modifier.fillMaxWidth()) { Text("添加完形题空") }
        Text("请在文章题干中保留对应题空编号；保存前补全每空选项内容。", style = MaterialTheme.typography.bodySmall)
    }
}
