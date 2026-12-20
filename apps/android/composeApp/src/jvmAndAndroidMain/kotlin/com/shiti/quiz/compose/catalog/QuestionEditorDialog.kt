package com.shiti.quiz.compose.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton
import com.shiti.quiz.compose.ui.ShitiTextFieldShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shiti.quiz.compose.media.QuestionMedia
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.compose.study.studyTypeLabel
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.importer.model.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuestionEditorDialog(original: Question, platform: PlatformServices?, onDismiss: () -> Unit, onSave: (Question) -> Boolean, title: String = "编辑题目") {
    var draft by remember(original) { mutableStateOf(original) }
    var answer by remember(original) { mutableStateOf(formatEditorAnswer(original)) }
    var blanks by remember(original) { mutableStateOf(original.blankAnswers.map { it.joinToString(" | ") }.ifEmpty { listOf(original.answer.joinToString(" | ")) }) }
    var subAnswerDrafts by remember(original) { mutableStateOf(original.subQuestions.associate { it.id to editorSubAnswerText(it) }) }
    var error by remember { mutableStateOf("") }
    fun updateOption(index: Int, value: Option) { draft = draft.copy(options = draft.options.mapIndexed { i, item -> if (i == index) value else item }) }
    fun updateCloze(index: Int, transform: (ClozeItem) -> ClozeItem) { draft = draft.copy(clozeItems = draft.clozeItems.mapIndexed { i, item -> if (i == index) transform(item) else item }) }
    fun updateSubQuestion(index: Int, transform: (SubQuestion) -> SubQuestion) {
        draft = draft.copy(subQuestions = draft.subQuestions.mapIndexed { i, item -> if (i == index) transform(item) else item })
        if (draft.type == QuestionType.MATCHING) {
            draft = draft.copy(answer = draft.subQuestions.map { it.answer.firstOrNull().orEmpty() })
            answer = draft.answer.joinToString("、")
        }
    }
    fun save() {
        runCatching {
            require(draft.question.isNotBlank()) { "题干不能为空。" }
            val optionTypes = setOf(
                QuestionType.SINGLE,
                QuestionType.MULTIPLE,
                QuestionType.INDEFINITE,
                QuestionType.WORD_BANK,
                QuestionType.MATCHING,
                QuestionType.ORDERING
            )
            if (draft.type in optionTypes) {
                require(draft.options.isNotEmpty() && draft.options.all { it.key.isNotBlank() && it.text.isNotBlank() }) { "请补全选项标记和内容。" }
                require(draft.options.map { it.key.trim().uppercase() }.distinct().size == draft.options.size) { "选项标记不能重复。" }
            }
            val optionKeys = draft.options.map { it.key.trim().uppercase() }
            val plainAnswers = parseEditorAnswer(draft.type, answer, optionKeys)
            if (draft.type == QuestionType.JUDGE) require(plainAnswers.size <= 1 && plainAnswers.all { it in listOf("A", "B") }) { "判断题参考答案请填写正确或错误。" }
            val subDrafts = if (draft.type == QuestionType.READING) draft.subQuestions.map { sub ->
                subAnswerDrafts[sub.id]?.let { applyEditorSubAnswer(sub, it) } ?: sub
            } else draft.subQuestions
            if (draft.type in optionTypes && !(draft.type == QuestionType.MATCHING && draft.subQuestions.isNotEmpty())) {
                require(plainAnswers.all { value -> draft.options.any { it.key.equals(value, ignoreCase = true) } }) { "参考答案中有不存在的选项。" }
            }
            if (draft.type == QuestionType.SINGLE) require(plainAnswers.size <= 1) { "单选题只能有一个参考答案。" }
            if (draft.type == QuestionType.ORDERING) require(plainAnswers.distinct().size == plainAnswers.size) { "排序题参考答案不能包含重复项。" }
            val groups = blanks.map { line -> line.split('|').map(String::trim).filter(String::isNotBlank) }
            if (draft.type == QuestionType.CLOZE) {
                require(draft.clozeItems.isNotEmpty()) { "完形填空需要至少一个空位。" }
                draft.clozeItems.forEach { item ->
                    require(item.options.size >= 2 && item.options.all { it.key.isNotBlank() && it.text.isNotBlank() }) { "第 ${item.number} 空请至少保留两个并补全选项内容。" }
                    require(item.options.map { it.key.uppercase() }.distinct().size == item.options.size) { "第 ${item.number} 空的选项标记重复。" }
                    require(item.answer.isBlank() || item.options.any { it.key.equals(item.answer, true) }) { "第 ${item.number} 空的答案不在选项中。" }
                }
            }
            if (draft.type == QuestionType.MATCHING && draft.subQuestions.isNotEmpty()) {
                subDrafts.forEachIndexed { idx, sub ->
                    require(sub.question.isNotBlank()) { "第 ${idx + 1} 个匹配项内容不能为空。" }
                    val ans = sub.answer.firstOrNull().orEmpty().trim().uppercase()
                    require(ans.isBlank() || optionKeys.contains(ans)) { "第 ${idx + 1} 个匹配项的参考答案不在右栏选项中。" }
                }
            }
            if (draft.type == QuestionType.READING) {
                require(draft.subQuestions.isNotEmpty()) { "阅读理解/材料复合题需要至少一个小题。" }
                subDrafts.forEachIndexed { idx, sub ->
                    val label = sub.number.ifBlank { (idx + 1).toString() }
                    require(sub.question.isNotBlank()) { "第 $label 小题题干不能为空。" }
                    if (sub.type == QuestionType.JUDGE) require(sub.answer.size <= 1 && sub.answer.all { it in listOf("A", "B") }) { "第 $label 小题请填写正确或错误。" }
                    if (sub.type in optionTypes) {
                        val subKeys = sub.options.map { it.key.trim().uppercase() }
                        require(sub.options.isNotEmpty() && sub.options.all { it.key.isNotBlank() && it.text.isNotBlank() }) { "第 $label 小题请补全选项标记和内容。" }
                        require(subKeys.distinct().size == sub.options.size) { "第 $label 小题选项标记不能重复。" }
                        require(sub.answer.all { it.trim().uppercase() in subKeys }) { "第 $label 小题参考答案中有不存在的选项。" }
                        if (sub.type == QuestionType.SINGLE) require(sub.answer.size <= 1) { "第 $label 小题为单选题，只能有一个答案。" }
                    }
                }
            }
            val cleanedSubs = when (draft.type) {
                QuestionType.READING -> subDrafts.map { sub ->
                    sub.copy(
                        options = sub.options.map { it.copy(key = it.key.trim().uppercase()) },
                        answer = when (sub.type) {
                            QuestionType.BLANK -> sub.blankAnswers.map { it.firstOrNull().orEmpty() }.ifEmpty { sub.answer }
                            QuestionType.SHORT -> sub.answer.filter { it.isNotBlank() }
                            QuestionType.JUDGE -> sub.answer.take(1).map { it.trim() }.filter { it.isNotBlank() }
                            else -> sub.answer.map { it.trim().uppercase() }.filter { it.isNotBlank() }
                        }
                    )
                }
                QuestionType.MATCHING -> draft.subQuestions.map { sub ->
                    sub.copy(answer = sub.answer.take(1).map { it.trim().uppercase() }.filter { it.isNotBlank() })
                }
                else -> emptyList()
            }
            val proposed = draft.copy(
                id = original.id,
                options = if (draft.type in optionTypes || draft.type == QuestionType.JUDGE) draft.options.map { it.copy(key = it.key.trim().uppercase()) } else emptyList(),
                answer = when (draft.type) {
                    QuestionType.BLANK -> groups.mapNotNull { it.firstOrNull() }
                    QuestionType.CLOZE -> draft.clozeItems.map { it.answer }
                    QuestionType.READING -> cleanedSubs.map { ReadingSupport.encodeSubAnswer(it.answer) }
                    QuestionType.MATCHING -> if (cleanedSubs.isNotEmpty()) cleanedSubs.map { it.answer.firstOrNull().orEmpty() } else plainAnswers
                    else -> plainAnswers
                },
                blankAnswers = if (draft.type == QuestionType.BLANK) groups else emptyList(),
                clozeItems = if (draft.type == QuestionType.CLOZE) draft.clozeItems else emptyList(),
                subQuestions = cleanedSubs
            )
            check(onSave(proposed)) { "保存失败，题目可能已被修改。请关闭后重新打开。" }
        }.onFailure { error = it.message ?: "保存失败。" }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 760.dp)
                .heightIn(max = 720.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onDismiss) { Text("取消") }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (error.isNotBlank()) ShitiNoticeBanner(error, ShitiTone.Error)
                    Text("基本信息", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    OutlinedTextField(draft.number, { draft = draft.copy(number = it) }, label = { Text("题号") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        QuestionType.values().forEach { type ->
                            FilterChip(draft.type == type, {
                                val normalized = QuestionTypeSupport.normalizeAfterTypeChange(draft, type)
                                draft = normalized
                                answer = formatEditorAnswer(normalized)
                                blanks = normalized.blankAnswers.map { it.joinToString(" | ") }.ifEmpty { listOf(normalized.answer.joinToString(" | ")) }
                            }, label = { Text(studyTypeLabel(type)) })
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Text("题干与选项", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    OutlinedTextField(draft.question, { draft = draft.copy(question = it) }, label = { Text(if (draft.type == QuestionType.READING) "阅读材料/文章题干" else "题干") }, minLines = 3, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                    if (draft.type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.JUDGE, QuestionType.WORD_BANK, QuestionType.MATCHING, QuestionType.ORDERING)) {
                        val sectionTitle = when (draft.type) {
                            QuestionType.WORD_BANK -> "备选词池（选项）"
                            QuestionType.MATCHING -> "右栏配对选项池"
                            QuestionType.ORDERING -> "待排序句段选项"
                            else -> null
                        }
                        if (sectionTitle != null) Text(sectionTitle, style = MaterialTheme.typography.titleSmall)
                        draft.options.forEachIndexed { index, option ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(option.key, { updateOption(index, option.copy(key = it)) }, label = { Text("标记") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.width(76.dp))
                                OutlinedTextField(option.text, { updateOption(index, option.copy(text = it)) }, label = { Text("选项内容") }, shape = ShitiTextFieldShape, modifier = Modifier.weight(1f))
                                TextButton(onClick = { draft = draft.copy(options = draft.options.filterIndexed { i, _ -> i != index }) }) { Text("移除") }
                            }
                        }
                        TextButton(onClick = {
                            val next = ('A'..'Z').firstOrNull { key -> draft.options.none { it.key == key.toString() } }
                            if (next != null) draft = draft.copy(options = draft.options + Option(next.toString(), ""))
                        }) { Text("添加选项") }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Text("参考答案与解析", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                when (draft.type) {
                    QuestionType.BLANK -> {
                        Text("每空独立填写；同一空的多个可接受答案用 | 分隔，答案中的空格会保留。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        blanks.forEachIndexed { index, value ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(value, { text -> blanks = blanks.mapIndexed { i, old -> if (i == index) text else old } }, label = { Text("第 ${index + 1} 空参考答案") }, shape = ShitiTextFieldShape, modifier = Modifier.weight(1f))
                                TextButton(onClick = { blanks = blanks.filterIndexed { i, _ -> i != index } }, enabled = blanks.size > 1) { Text("移除") }
                            }
                        }
                        TextButton(onClick = { blanks = blanks + "" }) { Text("添加空位") }
                    }
                    QuestionType.CLOZE -> {
                        draft.clozeItems.forEachIndexed { index, item ->
                            ShitiSubCard(contentPadding = 12.dp) {
                                Text("第 ${item.number} 空", style = MaterialTheme.typography.titleSmall)
                                item.options.forEachIndexed { optionIndex, option ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedTextField(option.key, { value ->
                                            updateCloze(index) { old -> old.copy(options = old.options.mapIndexed { i, entry -> if (i == optionIndex) entry.copy(key = value.trim().uppercase()) else entry }) }
                                        }, label = { Text("标记") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.width(76.dp))
                                        OutlinedTextField(option.text, { value ->
                                            updateCloze(index) { old -> old.copy(options = old.options.mapIndexed { i, entry -> if (i == optionIndex) entry.copy(text = value) else entry }) }
                                        }, label = { Text("选项内容") }, shape = ShitiTextFieldShape, modifier = Modifier.weight(1f))
                                        TextButton(
                                            onClick = { updateCloze(index) { old -> old.copy(options = old.options.filterIndexed { i, _ -> i != optionIndex }) } },
                                            enabled = item.options.size > 2
                                        ) { Text("移除") }
                                    }
                                }
                                TextButton(onClick = {
                                    val next = ('A'..'Z').firstOrNull { key -> item.options.none { it.key.equals(key.toString(), true) } }
                                    if (next != null) updateCloze(index) { old -> old.copy(options = old.options + Option(next.toString(), "")) }
                                }) { Text("添加本空选项") }
                                OutlinedTextField(item.answer, { value -> updateCloze(index) { it.copy(answer = value.trim().uppercase()) } }, label = { Text("参考答案标记") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(item.analysis, { value -> updateCloze(index) { it.copy(analysis = value) } }, label = { Text("本空解析") }, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                                TextButton(onClick = { draft = draft.copy(clozeItems = draft.clozeItems.filterIndexed { i, _ -> i != index }) }) { Text("移除此空") }
                            }
                        }
                        TextButton(onClick = { draft = draft.copy(clozeItems = draft.clozeItems + ClozeItem((draft.clozeItems.maxOfOrNull { it.number } ?: 0) + 1, ('A'..'D').map { Option(it.toString(), "") })) }) { Text("添加完形空位") }
                    }
                    QuestionType.MATCHING -> {
                        if (draft.subQuestions.isNotEmpty()) {
                            draft.subQuestions.forEachIndexed { index, sub ->
                                ShitiSubCard(contentPadding = 12.dp) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedTextField(sub.number, { value -> updateSubQuestion(index) { it.copy(number = value) } }, label = { Text("题号") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.width(84.dp))
                                        OutlinedTextField(sub.answer.firstOrNull().orEmpty(), { value -> updateSubQuestion(index) { it.copy(answer = listOf(value.trim().uppercase()).filter(String::isNotBlank)) } }, label = { Text("匹配标记") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.weight(1f))
                                    }
                                    OutlinedTextField(sub.question, { value -> updateSubQuestion(index) { it.copy(question = value) } }, label = { Text("待匹配题干/段落") }, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                                    OutlinedTextField(sub.analysis, { value -> updateSubQuestion(index) { it.copy(analysis = value) } }, label = { Text("解析") }, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                                    TextButton(onClick = {
                                        val remaining = draft.subQuestions.filterIndexed { i, _ -> i != index }
                                        val remainingAnswers = remaining.map { it.answer.firstOrNull().orEmpty() }
                                        answer = remainingAnswers.joinToString("、")
                                        draft = draft.copy(subQuestions = remaining, answer = remainingAnswers)
                                    }) { Text("移除配对项") }
                                }
                            }
                        } else {
                            OutlinedTextField(answer, { answer = it }, label = { Text("参考答案标记序列（如 B、A、D）") }, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                        }
                        TextButton(onClick = {
                            draft = addEditorMatchingItem(draft, answer)
                            answer = draft.answer.joinToString("、")
                        }) { Text(if (draft.subQuestions.isEmpty() && answer.isNotBlank()) "将答案序列转换为配对项" else "添加配对项") }
                    }
                    QuestionType.READING -> {
                        draft.subQuestions.forEachIndexed { index, sub ->
                            ShitiSubCard(contentPadding = 12.dp) {
                                Text("第 ${sub.number.ifBlank { (index + 1).toString() }} 小题（${studyTypeLabel(sub.type)}）", style = MaterialTheme.typography.titleSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    ReadingSupport.allowedSubTypes.forEach { subType ->
                                        FilterChip(sub.type == subType, {
                                            updateSubQuestion(index) { old ->
                                                val normalized = QuestionTypeSupport.normalizeAfterTypeChange(ReadingSupport.subQuestionToLeafQuestion(old, index), subType)
                                                val updated = old.copy(type = subType, options = normalized.options, answer = normalized.answer, blankAnswers = normalized.blankAnswers)
                                                subAnswerDrafts = subAnswerDrafts + (old.id to editorSubAnswerText(updated))
                                                updated
                                            }
                                        }, label = { Text(studyTypeLabel(subType)) })
                                    }
                                }
                                OutlinedTextField(sub.number, { value -> updateSubQuestion(index) { it.copy(number = value) } }, label = { Text("小题号") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(sub.question, { value -> updateSubQuestion(index) { it.copy(question = value) } }, label = { Text("小题题干") }, minLines = 2, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                                if (sub.type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.JUDGE, QuestionType.ORDERING)) {
                                    sub.options.forEachIndexed { optionIndex, option ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            OutlinedTextField(option.key, { value ->
                                                updateSubQuestion(index) { old -> old.copy(options = old.options.mapIndexed { i, entry -> if (i == optionIndex) entry.copy(key = value) else entry }) }
                                            }, label = { Text("标记") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.width(76.dp))
                                            OutlinedTextField(option.text, { value ->
                                                updateSubQuestion(index) { old -> old.copy(options = old.options.mapIndexed { i, entry -> if (i == optionIndex) entry.copy(text = value) else entry }) }
                                            }, label = { Text("选项内容") }, shape = ShitiTextFieldShape, modifier = Modifier.weight(1f))
                                            TextButton(onClick = {
                                                updateSubQuestion(index) { old -> old.copy(options = old.options.filterIndexed { i, _ -> i != optionIndex }) }
                                            }) { Text("移除") }
                                        }
                                    }
                                    TextButton(onClick = {
                                        val next = ('A'..'Z').firstOrNull { key -> sub.options.none { it.key == key.toString() } }
                                        if (next != null) updateSubQuestion(index) { old -> old.copy(options = old.options + Option(next.toString(), "")) }
                                    }) { Text("添加选项") }
                                }
                                if (sub.type == QuestionType.BLANK) {
                                    val blankText = subAnswerDrafts[sub.id] ?: editorSubAnswerText(sub)
                                    OutlinedTextField(blankText, { value ->
                                        subAnswerDrafts = subAnswerDrafts + (sub.id to value)
                                    }, label = { Text("参考答案（每空用分号分隔，备选用 | 分隔）") }, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                                } else {
                                    val subAnsText = subAnswerDrafts[sub.id] ?: editorSubAnswerText(sub)
                                    OutlinedTextField(subAnsText, { value ->
                                        subAnswerDrafts = subAnswerDrafts + (sub.id to value)
                                    }, label = { Text(if (sub.type == QuestionType.ORDERING) "参考答案（按顺序，如 C→A→B）" else "参考答案") }, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                                }
                                OutlinedTextField(sub.analysis, { value -> updateSubQuestion(index) { it.copy(analysis = value) } }, label = { Text("小题解析") }, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                                TextButton(onClick = { draft = draft.copy(subQuestions = draft.subQuestions.filterIndexed { i, _ -> i != index }) }) { Text("移除此小题") }
                            }
                        }
                        TextButton(onClick = {
                            val nextNum = (draft.subQuestions.size + 1).toString()
                            draft = draft.copy(subQuestions = draft.subQuestions + SubQuestion(number = nextNum, type = QuestionType.SINGLE, question = "", options = ('A'..'D').map { Option(it.toString(), "") }))
                        }) { Text("添加阅读小题") }
                    }
                    else -> {
                        val answerLabel = when (draft.type) {
                            QuestionType.SHORT -> "参考答案（可留空）"
                            QuestionType.ORDERING -> "参考答案（按顺序填写，如 C→A→D→B）"
                            QuestionType.WORD_BANK -> "参考答案（按空位顺序用顿号或空格分隔，如 C、A、E）"
                            QuestionType.INDEFINITE -> "参考答案（不定项，1-N 个选项用顿号分隔）"
                            else -> "参考答案，多个选项用顿号分隔"
                        }
                        OutlinedTextField(answer, { answer = it }, label = { Text(answerLabel) }, minLines = if (draft.type == QuestionType.SHORT) 3 else 1, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                    }
                }
                OutlinedTextField(draft.analysis, { draft = draft.copy(analysis = it) }, label = { Text("解析") }, minLines = 3, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(draft.category, { draft = draft.copy(category = it) }, label = { Text("分类") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.weight(1f))
                    OutlinedTextField(draft.tags.joinToString("、"), { draft = draft.copy(tags = it.split('、', ',', '，').map(String::trim).filter(String::isNotBlank)) }, label = { Text("标签，顿号分隔") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.weight(1f))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Text("图片与批注", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                QuestionMedia(draft, platform, onSave = { draft = it })
                if (draft.images.isNotEmpty()) Text("图片来自题库导入；移除引用后原图片仍保留在资源目录。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                draft.images.forEach { image -> TextButton(onClick = { draft = draft.copy(images = draft.images.filterNot { it.id == image.id }) }) { Text("移除图片：${image.sourceName.ifBlank { image.id }}") } }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onDismiss) { Text("取消") }
                    Button(onClick = ::save) { Text("保存") }
                }
            }
        }
    }
}

private fun formatEditorAnswer(question: Question): String = when (question.type) {
    QuestionType.SHORT -> question.answer.joinToString("\n\n")
    QuestionType.ORDERING -> question.answer.joinToString(" → ")
    else -> question.answer.joinToString("、")
}
