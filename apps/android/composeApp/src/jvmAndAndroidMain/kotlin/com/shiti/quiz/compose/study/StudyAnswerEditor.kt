package com.shiti.quiz.compose.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shiti.quiz.core.text.LatexDisplayFormatter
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
    onAnswer: (List<String>) -> Unit
) {
    when (question.type) {
        QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.JUDGE -> {
            val originalOptions = if (question.type == QuestionType.JUDGE && question.options.isEmpty())
                listOf(Option("A", "正确"), Option("B", "错误")) else question.options
            // 保留原选项键，答案与笔迹不会因显示顺序改变而换到另一选项。
            val options = if (shuffle && question.type != QuestionType.JUDGE) originalOptions.shuffled(Random(shuffleSeed)) else originalOptions
            options.forEach { option ->
                val label = "${option.key}. ${LatexDisplayFormatter.format(option.text)}"
                val toggle = {
                    onAnswer(if (question.type == QuestionType.MULTIPLE)
                        if (option.key in answer) answer - option.key else answer + option.key
                    else listOf(option.key))
                }
                if (option.key in answer) Button(toggle, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(label, style = MaterialTheme.typography.bodyLarge) }
                else OutlinedButton(toggle, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(label, style = MaterialTheme.typography.bodyLarge) }
            }
            if (question.type == QuestionType.MULTIPLE) Text("可选择多个选项，确认后提交。", style = MaterialTheme.typography.bodySmall)
        }
        QuestionType.CLOZE -> question.clozeItems.forEachIndexed { index, item ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("第 ${item.number} 空", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    item.options.forEach { option ->
                        val choose = { onAnswer(List(question.clozeItems.size) { if (it == index) option.key else answer.getOrNull(it).orEmpty() }) }
                        if (answer.getOrNull(index) == option.key) Button(choose, enabled = enabled) { Text("${option.key}. ${LatexDisplayFormatter.format(option.text)}", style = MaterialTheme.typography.bodyLarge) }
                        else OutlinedButton(choose, enabled = enabled) { Text("${option.key}. ${LatexDisplayFormatter.format(option.text)}", style = MaterialTheme.typography.bodyLarge) }
                    }
                }
            }
        }
        QuestionType.BLANK -> {
            val count = if (MultiBlankSupport.hasStructuredAnswers(question)) question.blankAnswers.size else 1
            repeat(count) { index ->
                OutlinedTextField(
                    value = answer.getOrNull(index).orEmpty(),
                    onValueChange = { value -> onAnswer(List(count) { if (it == index) value else answer.getOrNull(it).orEmpty() }) },
                    label = { Text(if (count == 1) "你的答案" else "第 ${index + 1} 空") },
                    modifier = Modifier.fillMaxWidth(), readOnly = !enabled
                )
            }
        }
        QuestionType.SHORT -> OutlinedTextField(
            value = answer.firstOrNull().orEmpty(), onValueChange = { onAnswer(listOf(it)) },
            label = { Text("你的作答") }, minLines = 4, readOnly = !enabled, modifier = Modifier.fillMaxWidth()
        )
    }
}
