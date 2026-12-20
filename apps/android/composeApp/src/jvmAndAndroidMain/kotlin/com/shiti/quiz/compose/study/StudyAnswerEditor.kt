package com.shiti.quiz.compose.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.ui.LocalShitiReadingTypography
import com.shiti.quiz.compose.ui.ShitiOptionCard
import com.shiti.quiz.compose.ui.ShitiOptionResultState
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.compose.text.QuestionText as Text
import com.shiti.quiz.core.study.StudyAnswerResult
import com.shiti.quiz.importer.model.MatchingSupport
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.OrderingSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.WordBankSupport

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudyAnswerEditor(
    question: Question,
    answer: List<String>,
    enabled: Boolean,
    shuffle: Boolean,
    shuffleSeed: Int,
    feedback: StudyAnswerResult? = null,
    compact: Boolean = false,
    onTextInputFocusChanged: (Boolean) -> Unit = {},
    onAnswer: (List<String>) -> Unit
) {
    val readingOptionStyle = LocalShitiReadingTypography.current.optionStyle.takeIf { it != TextStyle.Default }
        ?: MaterialTheme.typography.bodyLarge
    when (question.type) {
        QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.JUDGE -> {
            // Mouse and keyboard share the same display order and retain the persisted option keys.
            val options = remember(question.options, shuffle, shuffleSeed, question.type) {
                studyDisplayOptions(question, shuffle, shuffleSeed)
            }
            val correctKeys = remember(question, feedback) {
                if (feedback != null) AnswerEvaluator.objectiveOptionKeys(question) else emptySet()
            }
            val selectedKeys = remember(answer) { answer.map { it.trim().uppercase() }.toSet() }
            val isMultiSelect = question.type == QuestionType.MULTIPLE || question.type == QuestionType.INDEFINITE
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 10.dp)) {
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
                        text = option.text,
                        selected = selected,
                        resultState = resultState,
                        enabled = enabled,
                        textStyle = readingOptionStyle,
                        compact = compact,
                        onClick = {
                            onAnswer(
                                if (isMultiSelect) {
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
                } else if (question.type == QuestionType.INDEFINITE && enabled) {
                    Text(
                        text = "不定项选择题：可能有 1 个或多个正确选项，漏选按比例得分、错选不得分，确认后点击提交。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        QuestionType.ORDERING -> {
            val expectedSeq = remember(question, feedback) {
                if (feedback != null) OrderingSupport.expectedSequence(question) else emptyList()
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ShitiSubCard(contentPadding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (answer.isEmpty()) "请按顺序点击下方选项排序"
                            else "已选顺序：${answer.joinToString(" → ")}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (enabled && answer.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { onAnswer(answer.dropLast(1)) }) { Text("撤销") }
                                TextButton(onClick = { onAnswer(emptyList()) }) { Text("清空") }
                            }
                        }
                    }
                    if (feedback != null && expectedSeq.isNotEmpty()) {
                        ShitiStatusBadge(
                            text = "正确顺序：${expectedSeq.joinToString(" → ")}",
                            tone = if (feedback.correct) ShitiTone.Success else ShitiTone.Error
                        )
                    }
                }
                question.options.forEach { option ->
                    val normalizedKey = option.key.trim().uppercase()
                    val orderIdx = answer.indexOfFirst { it.equals(normalizedKey, ignoreCase = true) }
                    val selected = orderIdx >= 0
                    val resultState = when {
                        feedback == null -> ShitiOptionResultState.Neutral
                        orderIdx >= 0 && expectedSeq.getOrNull(orderIdx) == normalizedKey -> ShitiOptionResultState.Correct
                        selected -> ShitiOptionResultState.Wrong
                        else -> ShitiOptionResultState.Neutral
                    }
                    val badgeLabel = if (selected) "${orderIdx + 1}.${option.key}" else option.key
                    ShitiOptionCard(
                        label = badgeLabel,
                        text = option.text,
                        selected = selected,
                        resultState = resultState,
                        enabled = enabled,
                        textStyle = readingOptionStyle,
                        compact = compact,
                        onClick = {
                            onAnswer(if (selected) answer.filterNot { it.equals(normalizedKey, ignoreCase = true) } else answer + normalizedKey)
                        }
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
                        Text(
                            "第 ${item.number} 空",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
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
                                label = { Text("${option.key}. ${option.text}", style = MaterialTheme.typography.bodyMedium) }
                            )
                        }
                    }
                }
            }
        }

        QuestionType.WORD_BANK -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (question.options.isNotEmpty()) {
                ShitiSubCard(contentPadding = 12.dp) {
                    Text("备选词 / 候选项", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        question.options.forEach { option ->
                            Text(
                                "${option.key}. ${option.text}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
            val slotCount = WordBankSupport.slotCount(question).coerceAtLeast(1)
            val slotLabels = remember(question.number, question.question, slotCount) { WordBankSupport.slotLabels(question) }
            val padded = WordBankSupport.padAnswers(answer, slotCount)
            repeat(slotCount) { index ->
                val currentKey = padded[index]
                val expectedKey = question.answer.getOrNull(index).orEmpty().trim().uppercase()
                val slotLabel = slotLabels.getOrElse(index) { (index + 1).toString() }
                ShitiSubCard(contentPadding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "第 $slotLabel 空",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        if (feedback != null && expectedKey.isNotBlank()) {
                            val ok = currentKey == expectedKey
                            ShitiStatusBadge(
                                text = if (ok) "正确 · $expectedKey" else "参考答案：$expectedKey",
                                tone = if (ok) ShitiTone.Success else ShitiTone.Error
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        question.options.forEach { option ->
                            val key = option.key.trim().uppercase()
                            val selected = currentKey == key
                            val usedElsewhere = !selected && padded.any { it.equals(key, ignoreCase = true) }
                            FilterChip(
                                selected = selected,
                                enabled = enabled,
                                modifier = if (usedElsewhere) Modifier.alpha(0.62f) else Modifier,
                                onClick = {
                                    val nextVal = if (selected) "" else key
                                    onAnswer(List(slotCount) { if (it == index) nextVal else padded[it] })
                                },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                label = { Text(key, style = MaterialTheme.typography.bodyMedium) }
                            )
                        }
                    }
                }
            }
        }

        QuestionType.MATCHING -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val hasLongPassages = remember(question.options) {
                question.options.size >= 4 && question.options.sumOf { it.text.length } >= 360
            }
            val useCompactKeyChips = remember(question.options) {
                question.options.any { it.text.length > 16 }
            }
            var showPool by remember(question.id) { mutableStateOf(true) }
            if (question.options.isNotEmpty()) {
                ShitiSubCard(contentPadding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (hasLongPassages) "待匹配段落 / 候选项（共 ${question.options.size} 项）" else "右侧候选项",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (hasLongPassages) {
                            TextButton(onClick = { showPool = !showPool }) {
                                Text(if (showPool) "收起段落" else "展开段落")
                            }
                        }
                    }
                    if (!hasLongPassages || showPool) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            question.options.forEach { option ->
                                Text(
                                    "${option.key}. ${option.text}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }
            val itemCount = MatchingSupport.itemCount(question).coerceAtLeast(1)
            val padded = MatchingSupport.padAnswers(answer, itemCount)
            val expectedKeys = MatchingSupport.expectedKeys(question)
            repeat(itemCount) { index ->
                val sub = question.subQuestions.getOrNull(index)
                val currentKey = padded[index]
                val expectedKey = expectedKeys.getOrNull(index).orEmpty()
                val title = if (sub != null) {
                    "${sub.number.ifBlank { (index + 1).toString() }}. ${sub.question}"
                } else {
                    "第 ${index + 1} 项"
                }
                ShitiSubCard(contentPadding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (feedback != null && expectedKey.isNotBlank()) {
                            val ok = currentKey == expectedKey
                            ShitiStatusBadge(
                                text = if (ok) "正确 · $expectedKey" else "参考答案：$expectedKey",
                                tone = if (ok) ShitiTone.Success else ShitiTone.Error
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        question.options.forEach { option ->
                            val key = option.key.trim().uppercase()
                            val selected = currentKey == key
                            FilterChip(
                                selected = selected,
                                enabled = enabled,
                                onClick = {
                                    val nextVal = if (selected) "" else key
                                    onAnswer(List(itemCount) { if (it == index) nextVal else padded[it] })
                                },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                label = {
                                    Text(
                                        if (useCompactKeyChips) key else "${option.key}. ${option.text}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        QuestionType.READING -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val subCount = question.subQuestions.size
            val padded = ReadingSupport.padAnswers(answer, subCount)
            question.subQuestions.forEachIndexed { index, sub ->
                val leafQuestion = remember(sub, index) { ReadingSupport.subQuestionToLeafQuestion(sub, index) }
                val subTokens = remember(padded[index], sub) { ReadingSupport.decodeSubAnswer(padded[index], sub) }
                val subEval = remember(leafQuestion, subTokens, feedback) {
                    if (feedback != null) AnswerEvaluator.evaluate(leafQuestion, subTokens, skipAutoScoreWhenReferenceMissing = true) else null
                }
                val subFeedback = subEval?.let {
                    StudyAnswerResult(
                        question = leafQuestion,
                        userAnswer = it.normalizedAnswer,
                        correct = it.correct,
                        answerText = it.answerText,
                        autoScored = it.autoScored
                    )
                }
                ShitiSubCard(contentPadding = 12.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "第 ${sub.number.ifBlank { (index + 1).toString() }} 小题 · ${studyTypeLabel(sub.type)}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        if (subFeedback != null && subFeedback.autoScored) {
                            ShitiStatusBadge(
                                text = if (subFeedback.correct) "正确" else "答案：${ReadingSupport.subAnswerDisplay(sub)}",
                                tone = if (subFeedback.correct) ShitiTone.Success else ShitiTone.Error
                            )
                        }
                    }
                    if (sub.question.isNotBlank()) {
                        Text(sub.question, style = readingOptionStyle)
                    }
                    StudyAnswerEditor(
                        question = leafQuestion,
                        answer = subTokens,
                        enabled = enabled,
                        shuffle = false,
                        shuffleSeed = shuffleSeed + index,
                        feedback = subFeedback,
                        compact = compact,
                        onTextInputFocusChanged = onTextInputFocusChanged,
                        onAnswer = { newSubTokens ->
                            val encoded = ReadingSupport.encodeSubAnswer(newSubTokens)
                            onAnswer(List(subCount) { if (it == index) encoded else padded[it] })
                        }
                    )
                    if (subFeedback != null && sub.analysis.isNotBlank()) {
                        Text(
                            "解析：${sub.analysis}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
                            focusedContainerColor = if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        modifier = Modifier.fillMaxWidth().onFocusChanged { onTextInputFocusChanged(it.isFocused) },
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
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
                    focusedContainerColor = if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow
                ),
                modifier = Modifier.fillMaxWidth().onFocusChanged { onTextInputFocusChanged(it.isFocused) }
            )
            Text(
                text = "简答题提交后展示参考答案和解析，不自动判分。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
