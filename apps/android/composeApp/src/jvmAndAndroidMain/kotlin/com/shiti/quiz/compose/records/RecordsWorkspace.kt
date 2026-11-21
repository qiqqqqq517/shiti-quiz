package com.shiti.quiz.compose.records

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.media.QuestionMedia
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.core.text.LatexDisplayFormatter
import com.shiti.quiz.compose.study.StudyLaunch
import com.shiti.quiz.compose.study.studyTypeLabel
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyAnswerResult
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.StudyRecord
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.QuestionType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class RecordsSnapshot(val records: List<StudyRecord>, val currentQuestions: Map<Pair<String, String>, StudyQuestionRef>)

@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun RecordsWorkspace(
    database: QuizDatabase,
    revision: Int,
    onStudy: (StudyLaunch) -> Unit,
    onChanged: () -> Unit,
    platform: PlatformServices? = null
) {
    val store = remember(database) { StudyStore(database) }
    val catalog = remember(database) { QuestionBankStore(database) }
    var localRevision by remember { mutableIntStateOf(0) }
    var sourceFilter by remember { mutableStateOf("全部") }
    var search by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var onlyWrong by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<StudyRecord?>(null) }
    var notice by remember { mutableStateOf("") }
    val loaded = remember(database, revision, localRevision) {
        runCatching {
            val refs = catalog.banks().flatMap { bank -> catalog.bankQuestions(bank.id).map { StudyQuestionRef(bank.id, bank.name, bank.groupName, it) } }
            RecordsSnapshot(store.records(), refs.associateBy { it.bankId to it.question.id })
        }
    }
    val snapshot = loaded.getOrNull()
    val selected = snapshot?.records?.find { it.id == selectedId }
    val records = snapshot?.records.orEmpty().filter { record ->
        (sourceFilter == "全部" || record.source == sourceFilter || sourceFilter == "练习" &&
            record.source in setOf("错题练习", "收藏练习", "今日复习")) &&
            (search.isBlank() || record.title.contains(search.trim(), true) || record.bankName.contains(search.trim(), true))
    }
    fun reviewRefs(record: StudyRecord, wrongOnly: Boolean): List<StudyQuestionRef> = record.questionResults.filter { !wrongOnly || it.autoScored && !it.correct }
        .mapNotNull { result -> (result.sourceBankId ?: record.bankId)?.let { snapshot?.currentQuestions?.get(it to result.question.id) } }
        .distinctBy { it.bankId to it.question.id }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(if (selected == null) "学习记录" else "记录详情", style = MaterialTheme.typography.headlineMedium)
            if (loaded.isFailure) {
                Text("读取失败：${loaded.exceptionOrNull()?.message ?: "请重试。"}", color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { localRevision++ }) { Text("重新读取") }
            }
            if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.primary)
        }
        if (selected == null) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("全部", "练习", "考试", "背题").forEach { source ->
                        FilterChip(sourceFilter == source, onClick = { sourceFilter = source }, label = { Text(source) })
                    }
                }
                OutlinedTextField(search, { search = it }, label = { Text("搜索记录名称或题库") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("共 ${records.size} 条记录", modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
            }
            if (records.isEmpty() && loaded.isSuccess) item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("暂无符合条件的学习记录", style = MaterialTheme.typography.titleLarge)
                        Text("完成练习、背题或考试并保存后，可在这里查看逐题结果。")
                    }
                }
            }
            items(records, key = { it.id }) { record ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(record.title, style = MaterialTheme.typography.titleLarge)
                        RecordSummary(record)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { selectedId = record.id; onlyWrong = false }) { Text("逐题详情") }
                            val wrongRefs = reviewRefs(record, true)
                            OutlinedButton(onClick = { onStudy(StudyLaunch(wrongRefs, "${record.bankName} · 记录错题", source = "错题练习")) }, enabled = wrongRefs.isNotEmpty()) { Text("错题再练 · ${wrongRefs.size}") }
                            TextButton(onClick = { deleting = record }) { Text("删除记录") }
                        }
                    }
                }
            }
        } else {
            item {
                OutlinedButton(onClick = { selectedId = null }) { Text("返回记录列表") }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(selected.title, style = MaterialTheme.typography.titleLarge)
                        RecordSummary(selected)
                        val wrongRefs = reviewRefs(selected, true)
                        val allRefs = reviewRefs(selected, false)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = { onStudy(StudyLaunch(wrongRefs, "${selected.bankName} · 记录错题", source = "错题练习")) }, enabled = wrongRefs.isNotEmpty()) { Text("错题再练 · ${wrongRefs.size}") }
                            OutlinedButton(onClick = { onStudy(StudyLaunch(allRefs, "${selected.bankName} · 记录复习")) }, enabled = allRefs.isNotEmpty()) { Text("复习全部 · ${allRefs.size}") }
                            FilterChip(onlyWrong, onClick = { onlyWrong = !onlyWrong }, label = { Text("仅看错题") })
                            TextButton(onClick = { deleting = selected }) { Text("删除记录") }
                        }
                        if (allRefs.size < selected.questionResults.size) Text("部分原题已被移除，复习使用仍保存在题库中的最新题目。", style = MaterialTheme.typography.bodySmall)
                        if (selected.questionResults.isEmpty()) Text("此条历史记录没有逐题明细。")
                    }
                }
            }
            val results = selected.questionResults.withIndex().filter { !onlyWrong || it.value.autoScored && !it.value.correct }
            if (onlyWrong && results.isEmpty()) item { Text("这条记录中没有可自动判分的错题。") }
            items(results, key = { it.index }) { (index, result) ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("第 ${index + 1} 题 · ${studyTypeLabel(result.question.type)} · ${result.sourceBankName ?: selected.bankName}", style = MaterialTheme.typography.labelLarge)
                        Text(LatexDisplayFormatter.format(result.question.question), style = MaterialTheme.typography.titleMedium)
                        result.question.options.forEach { Text("${it.key}. ${LatexDisplayFormatter.format(it.text)}") }
                        result.question.clozeItems.forEach { item ->
                            Text("第 ${item.number} 空：${item.options.joinToString("  ") { "${it.key}. ${LatexDisplayFormatter.format(it.text)}" }}")
                        }
                        key(selected.id, index) { QuestionMedia(result.question, platform, editable = false, onSave = {}) }
                        Text(when { !result.autoScored -> "本题不自动判分"; result.correct -> "回答正确"; else -> "回答错误" }, color = if (result.autoScored && !result.correct) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        Text("你的答案：${recordAnswer(result)}")
                        Text("参考答案：${LatexDisplayFormatter.format(result.answerText.ifBlank { "暂无参考答案" })}")
                        if (result.maxScore != null) Text("得分 ${recordScore(result.earnedScore)} / ${recordScore(result.maxScore)}")
                        if (result.question.analysis.isNotBlank()) Text("解析：\n${LatexDisplayFormatter.format(result.question.analysis)}")
                    }
                }
            }
        }
    }
    deleting?.let { record ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除学习记录？") },
            text = { Text("确认删除「${record.title}」及逐题答题明细？错题本和收藏中的题目保留。") },
            confirmButton = { TextButton(onClick = {
                deleting = null
                runCatching { store.deleteRecord(record.id) }.onSuccess {
                    notice = "记录已删除。"; if (selectedId == record.id) selectedId = null
                    localRevision++; onChanged()
                }.onFailure { notice = "删除失败：${it.message ?: "请重试。"}" }
            }) { Text("确认删除") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } })
    }
}

@Composable
private fun RecordSummary(record: StudyRecord) {
    Text("${record.source} · ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(record.timestamp))} · ${record.scopeName ?: record.bankName}", style = MaterialTheme.typography.bodyMedium)
    val scored = record.questionResults.count { it.autoScored }
    Text("共 ${record.total} 题" + if (record.questionResults.isEmpty()) " · 答对 ${record.correct} 题" else " · 可判分答对 ${record.correct} / $scored 题")
    if (record.totalScore != null) Text("得分 ${recordScore(record.earnedScore)} / ${recordScore(record.totalScore)}")
    record.durationSeconds?.let { duration ->
        Text("用时 ${duration / 60} 分 ${duration % 60} 秒${if (record.autoSubmitted) " · 超时自动交卷" else ""}", style = MaterialTheme.typography.bodySmall)
    }
}

private fun recordAnswer(result: StudyAnswerResult): String {
    val values = result.userBlankAnswers.ifEmpty { result.userAnswer }
    if (values.isEmpty() || values.all { it.isBlank() }) return "未作答"
    return if (result.question.type == QuestionType.BLANK || result.question.type == QuestionType.CLOZE)
        values.mapIndexed { index, value -> "${index + 1}. ${value.ifBlank { "未作答" }}" }.joinToString("；")
    else values.joinToString(if (result.question.type == QuestionType.SHORT) "\n\n" else "、")
}

private fun recordScore(value: Double?): String = value?.let { String.format(Locale.ROOT, "%.2f", it).trimEnd('0').trimEnd('.') } ?: "0"
