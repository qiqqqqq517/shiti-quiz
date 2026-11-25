package com.shiti.quiz.compose.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    var answer by remember(original) { mutableStateOf(original.answer.joinToString(if (original.type == QuestionType.SHORT) "\n\n" else "、")) }
    var blanks by remember(original) { mutableStateOf(original.blankAnswers.map { it.joinToString(" | ") }.ifEmpty { listOf(original.answer.joinToString(" | ")) }) }
    var error by remember { mutableStateOf("") }
    fun updateOption(index: Int, value: Option) { draft = draft.copy(options = draft.options.mapIndexed { i, item -> if (i == index) value else item }) }
    fun updateCloze(index: Int, transform: (ClozeItem) -> ClozeItem) { draft = draft.copy(clozeItems = draft.clozeItems.mapIndexed { i, item -> if (i == index) transform(item) else item }) }
    fun save() {
        runCatching {
            require(draft.question.isNotBlank()) { "题干不能为空。" }
            val choices = setOf(QuestionType.SINGLE, QuestionType.MULTIPLE)
            if (draft.type in choices) {
                require(draft.options.isNotEmpty() && draft.options.all { it.key.isNotBlank() && it.text.isNotBlank() }) { "请补全选项标记和内容。" }
                require(draft.options.map { it.key.trim().uppercase() }.distinct().size == draft.options.size) { "选项标记不能重复。" }
            }
            val plainAnswers = when (draft.type) {
                QuestionType.SHORT -> listOf(answer).filter { it.isNotBlank() }
                QuestionType.JUDGE -> listOf(answer.trim()).filter { it.isNotBlank() }
                else -> answer.split(Regex("[\\s,，、;；]+")).filter { it.isNotBlank() }.map { it.uppercase() }
            }
            if (draft.type in choices) require(plainAnswers.all { value -> draft.options.any { it.key.equals(value, ignoreCase = true) } }) { "参考答案中有不存在的选项。" }
            if (draft.type == QuestionType.SINGLE) require(plainAnswers.size <= 1) { "单选题只能有一个参考答案。" }
            val groups = blanks.map { line -> line.split('|').map(String::trim).filter(String::isNotBlank) }
            if (draft.type == QuestionType.CLOZE) {
                require(draft.clozeItems.isNotEmpty()) { "完形填空需要至少一个空位。" }
                draft.clozeItems.forEach { item ->
                    require(item.options.map { it.key.uppercase() }.distinct().size == item.options.size) { "第 ${item.number} 空的选项标记重复。" }
                    require(item.answer.isBlank() || item.options.any { it.key.equals(item.answer, true) }) { "第 ${item.number} 空的答案不在选项中。" }
                }
            }
            val proposed = draft.copy(
                id = original.id,
                options = if (draft.type in choices || draft.type == QuestionType.JUDGE) draft.options.map { it.copy(key = it.key.trim().uppercase()) } else emptyList(),
                answer = when (draft.type) {
                    QuestionType.BLANK -> groups.mapNotNull { it.firstOrNull() }
                    QuestionType.CLOZE -> draft.clozeItems.map { it.answer }
                    else -> plainAnswers
                },
                blankAnswers = if (draft.type == QuestionType.BLANK) groups else emptyList(),
                clozeItems = if (draft.type == QuestionType.CLOZE) draft.clozeItems else emptyList()
            )
            check(onSave(proposed)) { "保存失败，题目可能已被修改。请关闭后重新打开。" }
        }.onFailure { error = it.message ?: "保存失败。" }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (error.isNotBlank()) ShitiNoticeBanner(error, ShitiTone.Error)
                OutlinedTextField(draft.number, { draft = draft.copy(number = it) }, label = { Text("题号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    QuestionType.values().forEach { type -> FilterChip(draft.type == type, { draft = draft.copy(type = type) }, label = { Text(studyTypeLabel(type)) }) }
                }
                OutlinedTextField(draft.question, { draft = draft.copy(question = it) }, label = { Text("题干") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                if (draft.type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.JUDGE)) {
                    draft.options.forEachIndexed { index, option ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(option.key, { updateOption(index, option.copy(key = it)) }, label = { Text("标记") }, singleLine = true, modifier = Modifier.width(74.dp))
                            OutlinedTextField(option.text, { updateOption(index, option.copy(text = it)) }, label = { Text("选项内容") }, modifier = Modifier.weight(1f))
                            TextButton(onClick = { draft = draft.copy(options = draft.options.filterIndexed { i, _ -> i != index }) }) { Text("移除") }
                        }
                    }
                    TextButton(onClick = {
                        val next = ('A'..'Z').firstOrNull { key -> draft.options.none { it.key == key.toString() } }
                        if (next != null) draft = draft.copy(options = draft.options + Option(next.toString(), ""))
                    }) { Text("添加选项") }
                }
                when (draft.type) {
                    QuestionType.BLANK -> {
                        Text("每空独立填写；同一空的多个可接受答案用 | 分隔，答案中的空格会保留。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        blanks.forEachIndexed { index, value ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(value, { text -> blanks = blanks.mapIndexed { i, old -> if (i == index) text else old } }, label = { Text("第 ${index + 1} 空参考答案") }, modifier = Modifier.weight(1f))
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
                                    OutlinedTextField(option.text, { value ->
                                        updateCloze(index) { old -> old.copy(options = old.options.mapIndexed { i, entry -> if (i == optionIndex) entry.copy(text = value) else entry }) }
                                    }, label = { Text("选项 ${option.key}") }, modifier = Modifier.fillMaxWidth())
                                }
                                OutlinedTextField(item.answer, { value -> updateCloze(index) { it.copy(answer = value.trim().uppercase()) } }, label = { Text("参考答案标记") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(item.analysis, { value -> updateCloze(index) { it.copy(analysis = value) } }, label = { Text("本空解析") }, modifier = Modifier.fillMaxWidth())
                                TextButton(onClick = { draft = draft.copy(clozeItems = draft.clozeItems.filterIndexed { i, _ -> i != index }) }) { Text("移除此空") }
                            }
                        }
                        TextButton(onClick = { draft = draft.copy(clozeItems = draft.clozeItems + ClozeItem((draft.clozeItems.maxOfOrNull { it.number } ?: 0) + 1, ('A'..'D').map { Option(it.toString(), "") })) }) { Text("添加完形空位") }
                    }
                    else -> OutlinedTextField(answer, { answer = it }, label = { Text(if (draft.type == QuestionType.SHORT) "参考答案（可留空）" else "参考答案，多个选项用顿号分隔") }, minLines = if (draft.type == QuestionType.SHORT) 3 else 1, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(draft.analysis, { draft = draft.copy(analysis = it) }, label = { Text("解析") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(draft.category, { draft = draft.copy(category = it) }, label = { Text("分类") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(draft.tags.joinToString("、"), { draft = draft.copy(tags = it.split('、', ',', '，').map(String::trim).filter(String::isNotBlank)) }, label = { Text("标签，顿号分隔") }, modifier = Modifier.weight(1f))
                }
                QuestionMedia(draft, platform, onSave = { draft = it })
                if (draft.images.isNotEmpty()) Text("图片来自题库导入；移除引用后原图片仍保留在资源目录。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                draft.images.forEach { image -> TextButton(onClick = { draft = draft.copy(images = draft.images.filterNot { it.id == image.id }) }) { Text("移除图片：${image.sourceName.ifBlank { image.id }}") } }
            }
        },
        confirmButton = { TextButton(onClick = ::save) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
