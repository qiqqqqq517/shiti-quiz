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
import com.shiti.quiz.core.study.AnswerTokenParser
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiRadius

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
                                shape = RoundedCornerShape(ShitiRadius.Pill),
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
                    TextButton(
                        enabled = sub.type != QuestionType.JUDGE,
                        onClick = {
                            val nextKey = ('A'..'Z').firstOrNull { k -> sub.options.none { it.key.equals(k.toString(), true) } }
                            if (nextKey != null) {
                                updateSub(index) { old -> old.copy(options = old.options + Option(nextKey.toString(), "")) }
                            }
                        }
                    ) { Text("添加选项") }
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
