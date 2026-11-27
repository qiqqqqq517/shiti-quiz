package com.shiti.quiz.compose.records

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.media.QuestionMedia
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.compose.study.StudyLaunch
import com.shiti.quiz.compose.study.studyTypeLabel
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiEmptyState
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiLazyPage
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiPageHeader
import com.shiti.quiz.compose.ui.ShitiSearchField
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.compose.text.QuestionText as Text
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.core.study.StudyAnswerResult
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.application.GetStudyRecord
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.QuestionType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class RecordsSnapshot(val records: List<StudyRecord>, val currentQuestions: Map<Pair<String, String>, StudyQuestionRef>)

@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun RecordsWorkspace(
    store: StudyStore,
    catalog: QuestionBankStore,
    revision: Int,
    onStudy: (StudyLaunch) -> Unit,
    onChanged: () -> Unit,
    queries: GetStudyRecord,
    platform: PlatformServices? = null
) {
    var localRevision by remember { mutableIntStateOf(0) }
    var sourceFilter by remember { mutableStateOf("全部") }
    var search by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var onlyWrong by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<StudyRecord?>(null) }
    var notice by remember { mutableStateOf("") }
    var retryKey by remember { mutableIntStateOf(0) }
    val loaded = remember(store, catalog, revision, localRevision) {
        runCatching {
            val refs = catalog.banks().flatMap { bank -> catalog.bankQuestions(bank.id).map { StudyQuestionRef(bank.id, bank.name, bank.groupName, it) } }
            RecordsSnapshot(store.records(), refs.associateBy { it.bankId to it.question.id })
        }
    }
    val snapshot = loaded.getOrNull()
    val reader = queries
    val selectedResult: Result<StudyRecord?> = remember(reader, selectedId, revision, localRevision, retryKey) {
        val id = selectedId?.takeIf { it.isNotBlank() }
        if (id == null) Result.success(null) else runCatching { reader(id) }
    }
    val selected = selectedResult.getOrNull()
    val records = snapshot?.records.orEmpty().filter { record ->
        (sourceFilter == "全部" || record.source == sourceFilter || sourceFilter == "练习" &&
            record.source in setOf("错题练习", "收藏练习", "今日复习")) &&
            (search.isBlank() || record.title.contains(search.trim(), true) || record.bankName.contains(search.trim(), true))
    }
    fun reviewRefs(record: StudyRecord, wrongOnly: Boolean): List<StudyQuestionRef> = record.questionResults.filter { !wrongOnly || it.autoScored && !it.correct }
        .mapNotNull { result -> (result.sourceBankId ?: record.bankId)?.let { snapshot?.currentQuestions?.get(it to result.question.id) } }
        .distinctBy { it.bankId to it.question.id }

    ShitiLazyPage {
        item {
            ShitiPageHeader(
                kicker = "Records",
                title = if (selectedId == null) "学习记录" else "记录详情",
                subtitle = if (selectedId == null) "回顾历次练习、背题与模拟考试表现。" else selected?.let { "${it.source} · ${it.bankName}" }.orEmpty(),
                actions = {
                    if (selectedId != null) {
                        OutlinedButton(onClick = { selectedId = null }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("返回列表")
                        }
                    }
                }
            )
        }
        if (loaded.isFailure) item {
            ShitiCard(tone = ShitiTone.Error) {
                Text("读取失败：${loaded.exceptionOrNull()?.message ?: "请重试。"}")
                OutlinedButton(onClick = { localRevision++ }) { Text("重新读取") }
            }
        }
        if (notice.isNotBlank()) item {
            ShitiNoticeBanner(notice, if (notice.contains("失败")) ShitiTone.Error else ShitiTone.Success)
        }
        if (selectedId != null && selectedResult.isFailure) item {
            ShitiCard(tone = ShitiTone.Error) {
                Text("读取记录失败：${selectedResult.exceptionOrNull()?.message ?: "请重试。"}")
                OutlinedButton(onClick = { retryKey++ }) { Text("重新读取") }
            }
        }
        if (selectedId != null && selectedResult.isSuccess && selected == null) item {
            ShitiEmptyState(
                icon = ShitiIcons.History,
                title = "没有找到这条学习记录",
                message = "这条记录可能已被删除。"
            )
        }

        if (selectedId == null) {
            item {
                ShitiCard(contentPadding = 16.dp) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("全部", "练习", "考试", "背题").forEach { source ->
                            FilterChip(
                                selected = sourceFilter == source,
                                onClick = { sourceFilter = source },
                                leadingIcon = if (sourceFilter == source) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                                label = { Text(source) }
                            )
                        }
                    }
                    ShitiSearchField(search, { search = it }, label = "搜索记录名称或题库")
                    Text("共 ${records.size} 条记录", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (records.isEmpty() && loaded.isSuccess) item {
                ShitiEmptyState(
                    icon = ShitiIcons.History,
                    title = "暂无符合条件的学习记录",
                    message = "完成练习、背题或考试并保存后，可在这里查看逐题结果。"
                )
            }
            items(records, key = { it.id }) { record ->
                val scored = record.questionResults.count { it.autoScored }
                val accuracy = if (scored > 0) "${record.correct * 100 / scored}%" else null
                ShitiCard(contentPadding = 18.dp, onClick = { selectedId = record.id; onlyWrong = false }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ShitiStatusBadge(record.source, ShitiTone.Primary)
                            ShitiStatusBadge(record.scopeName ?: record.bankName, ShitiTone.Neutral)
                            if (accuracy != null) {
                                val tone = when {
                                    record.correct * 100 >= scored * 80 -> ShitiTone.Success
                                    record.correct * 100 >= scored * 60 -> ShitiTone.Primary
                                    else -> ShitiTone.Warning
                                }
                                ShitiStatusBadge("正确率 $accuracy", tone)
                            }
                        }
                    }
                    Text(record.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    RecordSummary(record)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(onClick = { selectedId = record.id; onlyWrong = false }) { Text("逐题详情") }
                        val wrongRefs = reviewRefs(record, true)
                        OutlinedButton(onClick = { onStudy(StudyLaunch(wrongRefs, "${record.bankName} · 记录错题", source = "错题练习")) }, enabled = wrongRefs.isNotEmpty()) {
                            Text("错题再练 · ${wrongRefs.size}")
                        }
                        TextButton(onClick = { deleting = record }) {
                            Icon(Icons.Rounded.Delete, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(4.dp))
                            Text("删除记录", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        } else if (selected != null) {
            val record = selected
            item {
                ShitiCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ShitiStatusBadge(record.source, ShitiTone.Primary)
                        ShitiStatusBadge(record.scopeName ?: record.bankName, ShitiTone.Neutral)
                    }
                    Text(record.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    RecordSummary(record)
                    val wrongRefs = reviewRefs(record, true)
                    val allRefs = reviewRefs(record, false)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { onStudy(StudyLaunch(wrongRefs, "${record.bankName} · 记录错题", source = "错题练习")) }, enabled = wrongRefs.isNotEmpty()) {
                            Text("错题再练 · ${wrongRefs.size}")
                        }
                        OutlinedButton(onClick = { onStudy(StudyLaunch(allRefs, "${record.bankName} · 记录复习")) }, enabled = allRefs.isNotEmpty()) {
                            Text("复习全部 · ${allRefs.size}")
                        }
                        FilterChip(onlyWrong, onClick = { onlyWrong = !onlyWrong }, label = { Text("仅看错题") })
                        TextButton(onClick = { deleting = record }) { Text("删除记录", color = MaterialTheme.colorScheme.error) }
                    }
                    if (allRefs.size < record.questionResults.size) {
                        ShitiNoticeBanner("部分原题已被移除，复习使用仍保存在题库中的最新题目。", ShitiTone.Neutral)
                    }
                    if (record.questionResults.isEmpty()) {
                        ShitiNoticeBanner("此条历史记录没有逐题明细。", ShitiTone.Neutral)
                    }
                }
            }
            val results = record.questionResults.withIndex().filter { !onlyWrong || it.value.autoScored && !it.value.correct }
            if (onlyWrong && results.isEmpty()) item {
                ShitiEmptyState(ShitiIcons.School, "没有答错的题目", "这条记录中所有可自动判分的题目都答对了。")
            }
            items(results, key = { it.index }) { (index, result) ->
                val resultTone = when {
                    !result.autoScored -> ShitiTone.Primary
                    result.correct -> ShitiTone.Success
                    else -> ShitiTone.Error
                }
                ShitiCard(contentPadding = 16.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ShitiStatusBadge("第 ${index + 1} 题", ShitiTone.Primary)
                            ShitiStatusBadge(studyTypeLabel(result.question.type), ShitiTone.Neutral)
                            ShitiStatusBadge(result.sourceBankName ?: record.bankName, ShitiTone.Neutral)
                        }
                        ShitiStatusBadge(
                            text = when { !result.autoScored -> "不自动判分"; result.correct -> "正确"; else -> "错误" },
                            tone = resultTone
                        )
                    }
                    Text(result.question.question, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (result.question.options.isNotEmpty() || result.question.clozeItems.isNotEmpty() || result.question.subQuestions.isNotEmpty()) {
                        ShitiSubCard(contentPadding = 12.dp) {
                            result.question.options.forEach { Text("${it.key}. ${it.text}", style = MaterialTheme.typography.bodyMedium) }
                            result.question.clozeItems.forEach { item ->
                                Text("第 ${item.number} 空：${item.options.joinToString("  ") { "${it.key}. ${it.text}" }}", style = MaterialTheme.typography.bodyMedium)
                            }
                            result.question.subQuestions.forEachIndexed { subIndex, sub ->
                                Text("小题 ${sub.number.ifBlank { (subIndex + 1).toString() }}：${sub.question}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                sub.options.forEach { Text("${it.key}. ${it.text}", style = MaterialTheme.typography.bodyMedium) }
                            }
                        }
                    }
                    key(record.id, index) { QuestionMedia(result.question, platform, editable = false, onSave = {}) }
                    ShitiSubCard(contentPadding = 12.dp, tone = resultTone) {
                        Text("你的答案：${recordAnswer(result)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("参考答案：${result.answerText.ifBlank { "暂无参考答案" }}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (result.maxScore != null) {
                            Text("得分：${recordScore(result.earnedScore)} / ${recordScore(result.maxScore)}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (result.question.analysis.isNotBlank()) {
                            Text("解析：${result.question.analysis}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }

    deleting?.let { record ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除学习记录？") },
            text = { Text("确认删除「${record.title}」及逐题答题明细？错题本和收藏中的题目保留。") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    runCatching { store.deleteRecord(record.id) }.onSuccess {
                        notice = "记录已删除。"; if (selectedId == record.id) selectedId = null
                        localRevision++; onChanged()
                    }.onFailure { notice = "删除失败：${it.message ?: "请重试。"}" }
                }) { Text("确认删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun RecordSummary(record: StudyRecord) {
    val scored = record.questionResults.count { it.autoScored }
    val timeText = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(record.timestamp))
    val summary = buildString {
        append(timeText)
        append(" · 共 ${record.total} 题")
        if (record.questionResults.isEmpty()) append(" · 答对 ${record.correct} 题")
        else append(" · 可判分答对 ${record.correct} / $scored 题")
        if (record.totalScore != null) append(" · 得分 ${recordScore(record.earnedScore)} / ${recordScore(record.totalScore)}")
        record.durationSeconds?.let { duration ->
            append(" · 用时 ${duration / 60} 分 ${duration % 60} 秒")
            if (record.autoSubmitted) append("（超时自动交卷）")
        }
    }
    Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun recordAnswer(result: StudyAnswerResult): String {
    val values = result.userBlankAnswers.ifEmpty { result.userAnswer }
    if (values.isEmpty() || values.all { it.isBlank() }) return "未作答"
    return when (result.question.type) {
        QuestionType.BLANK, QuestionType.CLOZE, QuestionType.WORD_BANK, QuestionType.MATCHING ->
            values.mapIndexed { index, value -> "${index + 1}. ${value.ifBlank { "未作答" }}" }.joinToString("；")
        QuestionType.READING ->
            result.question.subQuestions.mapIndexed { index, sub ->
                val raw = values.getOrNull(index).orEmpty()
                val decoded = com.shiti.quiz.importer.model.ReadingSupport.decodeSubAnswer(raw, sub)
                val num = sub.number.ifBlank { (index + 1).toString() }
                "$num.${decoded.joinToString("、").ifBlank { "未作答" }}"
            }.joinToString("；").ifBlank { values.joinToString("；") }
        QuestionType.ORDERING -> values.joinToString(" → ")
        QuestionType.SHORT -> values.joinToString("\n\n")
        else -> values.joinToString("、")
    }
}

private fun recordScore(value: Double?): String = value?.let { String.format(Locale.ROOT, "%.2f", it).trimEnd('0').trimEnd('.') } ?: "0"
