package com.shiti.quiz.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.shiti.quiz.importer.model.ClozeSupport
import com.shiti.quiz.importer.model.MatchingSupport
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.OrderingSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.importer.model.WordBankSupport
import com.shiti.quiz.importer.parser.AnswerTokenParser
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiRadius

fun compositeExpectedAnswerText(question: Question): String {
    return when (question.type) {
        QuestionType.CLOZE -> ClozeSupport.answerSummary(question).ifBlank { "未识别答案" }
        QuestionType.WORD_BANK -> WordBankSupport.answerSummary(question).ifBlank { "未识别答案" }
        QuestionType.MATCHING -> MatchingSupport.answerSummary(question).ifBlank { "未识别答案" }
        QuestionType.ORDERING -> OrderingSupport.answerSummary(question).ifBlank { "未识别答案" }
        QuestionType.READING -> ReadingSupport.answerSummary(question).ifBlank { "未识别答案" }
        QuestionType.BLANK -> if (MultiBlankSupport.hasStructuredAnswers(question)) {
            MultiBlankSupport.expectedAnswerText(question.blankAnswers)
        } else {
            question.answer.joinToString(" / ").ifBlank { "未识别答案" }
        }
        QuestionType.SHORT -> question.answer.joinToString("\n\n").ifBlank { "未识别答案" }
        QuestionType.JUDGE -> question.answer.joinToString(" / ") { formatJudgeAnswerToken(it) }.ifBlank { "未识别答案" }
        QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE ->
            question.answer.joinToString(" / ").ifBlank { "未识别答案" }
    }
}

fun compositeUserAnswerText(
    question: Question,
    userAnswer: List<String>,
    userBlankAnswers: List<String> = emptyList()
): String {
    return when (question.type) {
        QuestionType.CLOZE -> {
            val padded = ClozeSupport.padAnswers(userAnswer, question.clozeItems.size)
            if (padded.none { it.isNotBlank() }) "未作答"
            else padded.mapIndexed { idx, ans ->
                val num = question.clozeItems.getOrNull(idx)?.number ?: (idx + 1)
                "$num.${ans.ifBlank { "?" }}"
            }.joinToString(" ")
        }
        QuestionType.WORD_BANK -> {
            val count = WordBankSupport.slotCount(question)
            val labels = WordBankSupport.slotLabels(question)
            val padded = WordBankSupport.padAnswers(userAnswer, count)
            if (padded.none { it.isNotBlank() }) "未作答"
            else padded.mapIndexed { idx, ans ->
                "${labels.getOrElse(idx) { (idx + 1).toString() }}.${ans.ifBlank { "?" }}"
            }.joinToString(" ")
        }
        QuestionType.MATCHING -> {
            val count = MatchingSupport.itemCount(question)
            val padded = MatchingSupport.padAnswers(userAnswer, count)
            if (padded.none { it.isNotBlank() }) "未作答"
            else padded.mapIndexed { idx, ans ->
                val num = question.subQuestions.getOrNull(idx)?.number?.ifBlank { null } ?: (idx + 1).toString()
                "$num.${ans.ifBlank { "?" }}"
            }.joinToString(" ")
        }
        QuestionType.ORDERING -> userAnswer.joinToString(" → ").ifBlank { "未作答" }
        QuestionType.READING -> {
            if (question.subQuestions.isEmpty()) userAnswer.joinToString(" / ").ifBlank { "未作答" }
            else {
                val padded = ReadingSupport.padAnswers(userAnswer, question.subQuestions.size)
                val rendered = question.subQuestions.mapIndexed { idx, sub ->
                    val num = sub.number.ifBlank { (idx + 1).toString() }
                    val decoded = ReadingSupport.decodeSubAnswer(padded[idx], sub)
                    val text = when {
                        decoded.isEmpty() -> "未答"
                        sub.type == QuestionType.ORDERING -> decoded.joinToString(" → ")
                        sub.type == QuestionType.JUDGE -> decoded.joinToString(" / ") { formatJudgeAnswerToken(it) }
                        else -> decoded.joinToString("、")
                    }
                    "$num.$text"
                }
                if (padded.none { it.isNotBlank() }) "未作答" else rendered.joinToString("  ")
            }
        }
        QuestionType.BLANK -> if (MultiBlankSupport.hasStructuredAnswers(question)) {
            MultiBlankSupport.userAnswerText(userBlankAnswers.ifEmpty { userAnswer })
        } else {
            userAnswer.joinToString(" / ").ifBlank { "未作答" }
        }
        QuestionType.JUDGE -> userAnswer.joinToString(" / ") { formatJudgeAnswerToken(it) }.ifBlank { "未作答" }
        else -> userAnswer.joinToString(" / ").ifBlank { "未作答" }
    }
}

private fun formatJudgeAnswerToken(value: String): String = when (value.trim().uppercase()) {
    "A", "正确", "对", "是", "TRUE", "T", "√", "✔", "✅" -> "正确"
    "B", "错误", "错", "否", "FALSE", "F", "×", "X", "✖", "❌" -> "错误"
    else -> value
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WordBankAnswerInputs(
    question: Question,
    values: List<String>,
    enabled: Boolean,
    showCorrect: Boolean,
    onAnswer: (Int, String) -> Unit
) {
    val count = WordBankSupport.slotCount(question).coerceAtLeast(question.answer.size)
    val slotLabels = remember(question.number, question.question, count) { WordBankSupport.slotLabels(question) }
    val selected = WordBankSupport.padAnswers(values, count)
    val optionKeys = question.options.map { it.key.trim().uppercase() }.filter { it.isNotBlank() }
    val compactWordGrid = remember(question.options) {
        question.options.size >= 6 && question.options.all { it.text.length <= 28 }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (question.options.isNotEmpty()) {
            GlassCard {
                Text("备选词选项池（共 ${question.options.size} 项）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                if (compactWordGrid) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        question.options.forEach { option ->
                            MathText(
                                text = "${option.key}. ${option.text}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                } else {
                    question.options.forEach { option ->
                        MathText(
                            text = "${option.key}. ${option.text}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
        if (showCorrect && WordBankSupport.hasCompleteReference(question)) {
            NoticeCard(
                "本篇答对 ${WordBankSupport.correctCount(question, selected)} / $count 空",
                warning = false
            )
        }
        repeat(count) { index ->
            val current = selected[index]
            val expected = question.answer.getOrNull(index).orEmpty().trim().uppercase()
            val slotLabel = slotLabels.getOrElse(index) { (index + 1).toString() }
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("第 $slotLabel 空", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (showCorrect && expected.isNotBlank()) {
                        val isRight = current == expected
                        Text(
                            text = if (isRight) "正确 ($expected)" else "答案 $expected",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isRight) ShitiColors.StateSuccess else ShitiColors.StateDanger
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    optionKeys.forEach { key ->
                        val isChosen = current.equals(key, ignoreCase = true)
                        val isExpected = showCorrect && expected == key
                        KeySelectionPill(
                            label = key,
                            selected = isChosen,
                            isCorrectHighlight = isExpected,
                            isWrongHighlight = showCorrect && isChosen && expected.isNotBlank() && expected != key,
                            enabled = enabled,
                            onClick = { onAnswer(index, if (isChosen) "" else key) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MatchingAnswerInputs(
    question: Question,
    values: List<String>,
    enabled: Boolean,
    showCorrect: Boolean,
    onAnswer: (Int, String) -> Unit
) {
    val count = MatchingSupport.itemCount(question).coerceAtLeast(question.answer.size)
    val selected = MatchingSupport.padAnswers(values, count)
    val expected = MatchingSupport.expectedKeys(question)
    val optionKeys = question.options.map { it.key.trim().uppercase() }.filter { it.isNotBlank() }
    val hasLongParagraphs = remember(question.options) {
        question.options.size >= 4 && question.options.sumOf { it.text.length } >= 360
    }
    var showParagraphPool by remember(question.id) { mutableStateOf(true) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (question.options.isNotEmpty()) {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (hasLongParagraphs) "待匹配段落（共 ${question.options.size} 段）" else "右栏配对选项池",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (hasLongParagraphs) {
                        TextButton(onClick = { showParagraphPool = !showParagraphPool }) {
                            Text(if (showParagraphPool) "收起段落" else "展开段落")
                        }
                    }
                }
                if (!hasLongParagraphs || showParagraphPool) {
                    Spacer(Modifier.height(8.dp))
                    question.options.forEach { option ->
                        MathText(
                            text = "${option.key}. ${option.text}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(if (hasLongParagraphs) 8.dp else 4.dp))
                    }
                }
            }
        }
        if (showCorrect && MatchingSupport.hasCompleteReference(question)) {
            NoticeCard(
                "配对正确 ${MatchingSupport.correctCount(question, selected)} / $count 项",
                warning = false
            )
        }
        repeat(count) { index ->
            val sub = question.subQuestions.getOrNull(index)
            val numLabel = sub?.number?.ifBlank { null } ?: (index + 1).toString()
            val current = selected[index]
            val exp = expected.getOrNull(index).orEmpty()
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("第 $numLabel 项", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (showCorrect && exp.isNotBlank()) {
                        val right = current == exp
                        Text(
                            text = if (right) "正确 ($exp)" else "答案 $exp",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (right) ShitiColors.StateSuccess else ShitiColors.StateDanger
                        )
                    }
                }
                if (sub != null && sub.question.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    MathText(
                        text = sub.question,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    optionKeys.forEach { key ->
                        val isChosen = current.equals(key, ignoreCase = true)
                        KeySelectionPill(
                            label = key,
                            selected = isChosen,
                            isCorrectHighlight = showCorrect && exp == key,
                            isWrongHighlight = showCorrect && isChosen && exp.isNotBlank() && exp != key,
                            enabled = enabled,
                            onClick = { onAnswer(index, if (isChosen) "" else key) }
                        )
                    }
                }
                if (showCorrect && sub != null && sub.analysis.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    MathText(
                        text = "解析：${sub.analysis}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun OrderingAnswerInputs(
    question: Question,
    values: List<String>,
    enabled: Boolean,
    showCorrect: Boolean,
    onToggle: (String) -> Unit
) {
    val cleanSelected = values.map { it.trim().uppercase() }.filter { it.isNotBlank() }
    val expected = OrderingSupport.expectedSequence(question)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        NoticeCard(
            text = if (cleanSelected.isEmpty()) {
                "请按正确先后顺序依次点击选项；再次点击可取消该项。"
            } else {
                "当前排序：${cleanSelected.joinToString(" → ")}"
            },
            warning = false
        )
        question.options.forEach { option ->
            val key = option.key.trim().uppercase()
            val pos = cleanSelected.indexOfFirst { it == key }
            val expectedPos = expected.indexOfFirst { it == key }
            val displayLabel = if (pos >= 0) "${pos + 1}·${option.key}" else option.key
            val style = if (!showCorrect || expected.isEmpty()) {
                QuizOptionResultStyle.Neutral
            } else when {
                pos >= 0 && pos == expectedPos -> QuizOptionResultStyle.Correct
                pos >= 0 -> QuizOptionResultStyle.Wrong
                expectedPos >= 0 -> QuizOptionResultStyle.Correct
                else -> QuizOptionResultStyle.Neutral
            }
            QuizOptionCard(
                label = displayLabel,
                text = option.text,
                selected = pos >= 0,
                resultStyle = style,
                onClick = { if (enabled) onToggle(option.key) }
            )
        }
    }
}

@Composable
fun ReadingAnswerInputs(
    question: Question,
    values: List<String>,
    enabled: Boolean,
    showCorrect: Boolean,
    onSubAnswer: (Int, List<String>) -> Unit
) {
    val padded = ReadingSupport.padAnswers(values, question.subQuestions.size)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        question.subQuestions.forEachIndexed { subIndex, sub ->
            val subNum = sub.number.ifBlank { (subIndex + 1).toString() }
            val currentTokens = ReadingSupport.decodeSubAnswer(padded[subIndex], sub)
            val expectedTokens = sub.answer
            val isChoiceSub = sub.type in setOf(
                QuestionType.SINGLE,
                QuestionType.MULTIPLE,
                QuestionType.INDEFINITE,
                QuestionType.JUDGE
            )

            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusChip(text = "第 $subNum 题", selected = true)
                    StatusChip(text = QuestionTypeSupport.compactLabel(sub.type))
                }
                Spacer(Modifier.height(8.dp))
                MathText(
                    text = sub.question,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(10.dp))

                when {
                    sub.type == QuestionType.ORDERING -> {
                        val subLeaf = ReadingSupport.subQuestionToLeafQuestion(sub, subIndex)
                        OrderingAnswerInputs(
                            question = subLeaf,
                            values = currentTokens,
                            enabled = enabled,
                            showCorrect = showCorrect,
                            onToggle = { key ->
                                val clean = key.trim().uppercase()
                                val next = if (currentTokens.any { it.equals(clean, true) }) {
                                    currentTokens.filterNot { it.equals(clean, true) }
                                } else {
                                    currentTokens + clean
                                }
                                onSubAnswer(subIndex, next)
                            }
                        )
                    }
                    isChoiceSub -> {
                        val effectiveOptions = if (sub.options.isEmpty() && sub.type == QuestionType.JUDGE) {
                            listOf(Option("A", "正确"), Option("B", "错误"))
                        } else sub.options
                        effectiveOptions.forEach { option ->
                            val isSelected = currentTokens.any { it.equals(option.key, ignoreCase = true) }
                            val isExpected = expectedTokens.any { it.equals(option.key, ignoreCase = true) }
                            val resultStyle = when {
                                !showCorrect -> QuizOptionResultStyle.Neutral
                                isExpected -> QuizOptionResultStyle.Correct
                                isSelected -> QuizOptionResultStyle.Wrong
                                else -> QuizOptionResultStyle.Neutral
                            }
                            QuizOptionCard(
                                label = option.key,
                                text = option.text,
                                selected = isSelected,
                                resultStyle = resultStyle,
                                onClick = {
                                    if (!enabled) return@QuizOptionCard
                                    val isMulti = sub.type in QuestionTypeSupport.multiChoiceTypes
                                    val key = option.key.trim().uppercase()
                                    val next = if (isMulti) {
                                        if (currentTokens.any { it.equals(key, true) }) currentTokens.filterNot { it.equals(key, true) }
                                        else currentTokens + key
                                    } else {
                                        listOf(key)
                                    }
                                    onSubAnswer(subIndex, next)
                                }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    sub.type == QuestionType.BLANK -> {
                        if (sub.blankAnswers.isNotEmpty()) {
                            MultiBlankAnswerInputs(
                                blankCount = sub.blankAnswers.size,
                                values = MultiBlankSupport.padUserAnswers(currentTokens, sub.blankAnswers.size),
                                enabled = enabled,
                                onValueChange = { blankIdx, text ->
                                    val paddedBlanks = MultiBlankSupport.padUserAnswers(currentTokens, sub.blankAnswers.size).toMutableList()
                                    if (blankIdx in paddedBlanks.indices) {
                                        paddedBlanks[blankIdx] = text
                                        onSubAnswer(subIndex, paddedBlanks)
                                    }
                                }
                            )
                        } else {
                            OutlinedTextField(
                                value = currentTokens.firstOrNull().orEmpty(),
                                onValueChange = { text -> onSubAnswer(subIndex, if (text.isBlank()) emptyList() else listOf(text)) },
                                enabled = enabled,
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text("第 $subNum 小题答案") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
                            )
                        }
                    }
                    else -> {
                        OutlinedTextField(
                            value = currentTokens.firstOrNull().orEmpty(),
                            onValueChange = { text -> onSubAnswer(subIndex, if (text.isBlank()) emptyList() else listOf(text)) },
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("第 $subNum 小题作答") },
                            minLines = 3,
                            maxLines = 6
                        )
                    }
                }

                if (showCorrect) {
                    val expectedDisplay = ReadingSupport.subAnswerDisplay(sub).ifBlank { "未识别答案" }
                    Spacer(Modifier.height(8.dp))
                    NoticeCard("参考答案：$expectedDisplay", warning = false, renderMath = true)
                    if (sub.analysis.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        MathText(
                            text = "解析：${sub.analysis}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CompositeQuestionSummaryContent(
    question: Question,
    showExpectedAnswers: Boolean = true
) {
    if (question.subQuestions.isEmpty() && question.clozeItems.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        question.clozeItems.forEach { item ->
            Surface(
                shape = RoundedCornerShape(ShitiRadius.Md),
                color = ShitiColors.CardMuted,
                border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("第 ${item.number} 空", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    if (item.options.isNotEmpty()) {
                        MathText(
                            text = item.options.joinToString("  ") { "${it.key}. ${it.text}" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (showExpectedAnswers && item.answer.isNotBlank()) {
                        MathText(
                            text = "答案：${item.answer}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (item.analysis.isNotBlank()) {
                        MathText("解析：${item.analysis}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        question.subQuestions.forEachIndexed { idx, sub ->
            val subNum = sub.number.ifBlank { (idx + 1).toString() }
            Surface(
                shape = RoundedCornerShape(ShitiRadius.Md),
                color = ShitiColors.CardMuted,
                border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "($subNum) [${QuestionTypeSupport.compactLabel(sub.type)}] ${sub.question}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    if (sub.options.isNotEmpty()) {
                        MathText(
                            text = sub.options.joinToString("  ") { "${it.key}. ${it.text}" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (showExpectedAnswers) {
                        val expected = ReadingSupport.subAnswerDisplay(sub).ifBlank { "未识别答案" }
                        MathText(
                            text = "答案：$expected",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (sub.analysis.isNotBlank()) {
                        MathText(
                            text = "解析：${sub.analysis}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompositeSubQuestionsReviewEditor(
    question: Question,
    onQuestionChange: (Question) -> Unit
) {
    val isMatching = question.type == QuestionType.MATCHING
    fun updateSub(index: Int, transform: (SubQuestion) -> SubQuestion) {
        val nextSubs = question.subQuestions.mapIndexed { i, old -> if (i == index) transform(old) else old }
        val nextAnswers = if (isMatching) {
            nextSubs.map { it.answer.firstOrNull().orEmpty().trim().uppercase() }
        } else {
            nextSubs.map { ReadingSupport.encodeSubAnswer(it.answer) }
        }
        onQuestionChange(question.copy(subQuestions = nextSubs, answer = nextAnswers))
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        question.subQuestions.forEachIndexed { index, sub ->
            val numLabel = sub.number.ifBlank { (index + 1).toString() }
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isMatching) "第 $numLabel 配对项" else "第 $numLabel 小题（${QuestionTypeSupport.label(sub.type)}）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = {
                        val nextSubs = question.subQuestions.filterIndexed { i, _ -> i != index }
                        val nextAnswers = if (isMatching) {
                            nextSubs.map { it.answer.firstOrNull().orEmpty() }
                        } else {
                            nextSubs.map { ReadingSupport.encodeSubAnswer(it.answer) }
                        }
                        onQuestionChange(question.copy(subQuestions = nextSubs, answer = nextAnswers))
                    }) { Text("移除") }
                }
                if (!isMatching) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReadingSupport.allowedSubTypes.forEach { subType ->
                            FilterChip(
                                selected = sub.type == subType,
                                onClick = {
                                    updateSub(index) { old ->
                                        val opts = when {
                                            subType == QuestionType.JUDGE -> listOf(
                                                Option("A", "正确"),
                                                Option("B", "错误")
                                            )
                                            subType in (QuestionTypeSupport.optionSelectionTypes - QuestionType.JUDGE + QuestionType.ORDERING) && old.options.isEmpty() ->
                                                listOf("A", "B", "C", "D").map { Option(it, "") }
                                            else -> old.options
                                        }
                                        val nextAnswer = if (subType == QuestionType.JUDGE) {
                                            when (old.answer.firstOrNull()?.trim()?.uppercase()) {
                                                "A", "正确", "对", "是", "TRUE", "T", "√" -> listOf("正确")
                                                "B", "错误", "错", "否", "FALSE", "F", "×", "X" -> listOf("错误")
                                                else -> emptyList()
                                            }
                                        } else old.answer
                                        old.copy(type = subType, options = opts, answer = nextAnswer,
                                            blankAnswers = if (subType == QuestionType.BLANK) old.blankAnswers else emptyList())
                                    }
                                },
                                label = { Text(QuestionTypeSupport.compactLabel(subType)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                OutlinedTextField(
                    value = sub.number,
                    onValueChange = { value -> updateSub(index) { it.copy(number = value) } },
                    label = { Text("小题号") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = sub.question,
                    onValueChange = { value -> updateSub(index) { it.copy(question = value) } },
                    label = { Text(if (isMatching) "待匹配题干/段落" else "小题题干") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!isMatching && sub.type in (QuestionTypeSupport.optionSelectionTypes + QuestionType.ORDERING)) {
                    Spacer(Modifier.height(6.dp))
                    sub.options.forEachIndexed { optIndex, opt ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = opt.key,
                                onValueChange = { keyVal ->
                                    updateSub(index) { old ->
                                        old.copy(options = old.options.mapIndexed { i, item -> if (i == optIndex) item.copy(key = keyVal.uppercase().take(2)) else item })
                                    }
                                },
                                label = { Text("标记") },
                                singleLine = true,
                                modifier = Modifier.width(68.dp)
                            )
                            OutlinedTextField(
                                value = opt.text,
                                onValueChange = { textVal ->
                                    updateSub(index) { old ->
                                        old.copy(options = old.options.mapIndexed { i, item -> if (i == optIndex) item.copy(text = textVal) else item })
                                    }
                                },
                                label = { Text("选项内容") },
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    updateSub(index) { old -> old.copy(
                                        options = old.options.filterIndexed { i, _ -> i != optIndex },
                                        answer = old.answer.filterNot { it.equals(opt.key, true) }
                                    ) }
                                },
                                enabled = sub.options.size > 2 && sub.type != QuestionType.JUDGE
                            ) { Text("移除") }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    TextButton(onClick = {
                        val nextKey = ('A'..'Z').firstOrNull { k -> sub.options.none { it.key.equals(k.toString(), true) } }
                        if (nextKey != null) {
                            updateSub(index) { old -> old.copy(options = old.options + Option(nextKey.toString(), "")) }
                        }
                    }) { Text("添加选项") }
                }
                Spacer(Modifier.height(6.dp))
                if (!isMatching && sub.type == QuestionType.BLANK) {
                    var blankValue by remember(sub.id, sub.type) {
                        mutableStateOf(if (sub.blankAnswers.isNotEmpty()) sub.blankAnswers.joinToString("；") { it.joinToString("|") } else sub.answer.joinToString("；"))
                    }
                    OutlinedTextField(
                        value = blankValue,
                        onValueChange = { value ->
                            // 编辑态保留结尾的分号/竖线：用户输入分隔符后还没有填入下一段，
                            // 不能在每次击键时过滤空段，否则重组会立刻吞掉刚输入的字符。
                            blankValue = value
                            val groups = normalizeCompositeBlankAnswerDraft(value)
                            updateSub(index) { old ->
                                old.copy(
                                    blankAnswers = groups,
                                    answer = MultiBlankSupport.compatibilityAnswer(groups)
                                )
                            }
                        },
                        label = { Text("答案（每空分号分隔，备选 | 分隔）") },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    val ansValue = if (isMatching) sub.answer.firstOrNull().orEmpty() else ReadingSupport.subAnswerDisplay(sub)
                    OutlinedTextField(
                        value = ansValue,
                        onValueChange = { value ->
                            val nextAnswer = when {
                                isMatching -> listOf(value.trim().uppercase()).filter { it.isNotBlank() }
                                sub.type == QuestionType.SHORT -> listOf(value).filter { it.isNotBlank() }
                                sub.type == QuestionType.ORDERING -> AnswerTokenParser.parseOrderedSequence(value, sub.options.map { it.key })
                                    .ifEmpty { value.split(Regex("[\\s,，、;；→\\->]+")).map { it.trim().uppercase() }.filter { it.isNotBlank() } }
                                sub.type == QuestionType.JUDGE -> AnswerTokenParser.parseJudgeAnswer(value).ifEmpty { listOf(value.trim()).filter { it.isNotBlank() } }
                                else -> AnswerTokenParser.parseObjectiveAnswers(value, sub.options.map { it.key })
                                    .ifEmpty { value.split(Regex("[\\s,，、;；]+")).map { it.trim().uppercase() }.filter { it.isNotBlank() } }
                            }
                            updateSub(index) { it.copy(answer = nextAnswer) }
                        },
                        label = { Text(if (isMatching) "匹配选项标记" else "参考答案") },
                        singleLine = isMatching || sub.type != QuestionType.SHORT,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = sub.analysis,
                    onValueChange = { value -> updateSub(index) { it.copy(analysis = value) } },
                    label = { Text("小题解析") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        OutlinedButton(
            onClick = {
                val nextNum = (question.subQuestions.size + 1).toString()
                val newSub = if (isMatching) {
                    SubQuestion(number = nextNum, type = QuestionType.SINGLE, question = "")
                } else {
                    SubQuestion(number = nextNum, type = QuestionType.SINGLE, question = "", options = ('A'..'D').map { Option(it.toString(), "") })
                }
                onQuestionChange(question.copy(subQuestions = question.subQuestions + newSub))
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isMatching) "添加配对项" else "添加小题")
        }
    }
}

/** Raw tokenization for the input draft, including unfinished separators. */
internal fun parseCompositeBlankAnswerDraft(value: String): List<List<String>> =
    value.split('；', ';').map { group -> group.split('|') }

/** The field keeps its raw draft; unfinished trailing separators are not stored as extra blanks. */
internal fun normalizeCompositeBlankAnswerDraft(value: String): List<List<String>> =
    MultiBlankSupport.normalizeGroups(parseCompositeBlankAnswerDraft(value))
        .dropLastWhile { it.isEmpty() }

@Composable
private fun KeySelectionPill(
    label: String,
    selected: Boolean,
    isCorrectHighlight: Boolean,
    isWrongHighlight: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val bgColor = when {
        isCorrectHighlight -> ShitiColors.StateSuccessSoft
        isWrongHighlight -> ShitiColors.StateDangerSoft
        selected -> ShitiColors.BrandPrimarySoft
        else -> ShitiColors.CardWhite84
    }
    val borderColor = when {
        isCorrectHighlight -> ShitiColors.StateSuccess
        isWrongHighlight -> ShitiColors.StateDanger
        selected -> ShitiColors.LineSelected
        else -> ShitiColors.LineSoft
    }
    val textColor = when {
        isCorrectHighlight -> ShitiColors.StateSuccess
        isWrongHighlight -> ShitiColors.StateDanger
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = bgColor,
        border = BorderStroke(ShitiDimens.Hairline, borderColor)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = textColor
        )
    }
}
