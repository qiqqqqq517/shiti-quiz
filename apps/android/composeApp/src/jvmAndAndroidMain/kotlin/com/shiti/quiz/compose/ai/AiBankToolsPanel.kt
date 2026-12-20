package com.shiti.quiz.compose.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiEnhancementTask
import com.shiti.quiz.ai.AiFeatureService
import com.shiti.quiz.ai.AiProfile
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.ai.AiQuestionSuggestion
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiCheckRow
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.importer.model.Question
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private enum class AiQuestionScope(val label: String) {
    Missing("仅缺解析"), All("全部题目"), Selected("手动选择")
}

private fun enhancementLabel(task: AiEnhancementTask): String = when (task) {
    AiEnhancementTask.ANALYSIS -> "补充解析"
    AiEnhancementTask.METADATA -> "知识点与标签"
    AiEnhancementTask.REVIEW -> "核对题目"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun AiBankToolsPanel(
    questions: List<Question>,
    profileStore: AiProfileStore,
    service: AiFeatureService,
    onApply: (Question, Question) -> Boolean,
    modifier: Modifier = Modifier,
    batchSize: Int = 5,
    embedded: Boolean = false
) {
    val coroutineScope = rememberCoroutineScope()
    val currentQuestions by rememberUpdatedState(questions)
    val currentApply by rememberUpdatedState(onApply)
    var task by remember { mutableStateOf(AiEnhancementTask.ANALYSIS) }
    var selectionScope by remember { mutableStateOf(AiQuestionScope.Missing) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var selectionPage by remember { mutableStateOf(0) }
    var progress by remember { mutableStateOf(AiBatchProgress()) }
    var submittedQuestions by remember { mutableStateOf(emptyList<Question>()) }
    var submittedTask by remember { mutableStateOf(AiEnhancementTask.ANALYSIS) }
    var suggestions by remember { mutableStateOf(emptyMap<String, AiQuestionSuggestion>()) }
    var failures by remember { mutableStateOf(emptyMap<String, String>()) }
    var appliedIds by remember { mutableStateOf(emptySet<String>()) }
    var pendingApply by remember { mutableStateOf<AiQuestionSuggestion?>(null) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(profileStore, service) { onDispose { job?.cancel() } }

    val targets = when (selectionScope) {
        AiQuestionScope.Missing -> questions.filter { it.analysis.isBlank() }
        AiQuestionScope.All -> questions
        AiQuestionScope.Selected -> questions.filter { it.id in selectedIds }
    }

    fun execute(items: List<Question>, retry: Boolean) {
        if (progress.running || items.isEmpty()) return
        val snapshot = if (retry) progress.retryFailed() else progress.start(items.map { it.id })
        progress = snapshot
        if (!retry) {
            submittedQuestions = items
            submittedTask = task
            suggestions = emptyMap(); failures = emptyMap(); appliedIds = emptySet()
        } else failures = failures - snapshot.activeIds.toSet()
        status = "正在处理，结果需要逐题核对后采纳。"
        val selectedTask = submittedTask
        job = coroutineScope.launch {
            var profile: AiProfile? = null
            try {
                val loaded = loadAiProfile(profileStore)
                profile = loaded
                for (batch in items.chunked(batchSize.coerceIn(1, 10))) {
                    ensureActive()
                    try {
                        val result = service.suggest(loaded, batch, selectedTask)
                        ensureActive()
                        if (progress.runId != snapshot.runId) return@launch
                        val batchIds = batch.map { it.id }.toSet()
                        val received = result.filter { it.original.id in batchIds }.associateBy { it.original.id }
                        val missingIds = batchIds - received.keys
                        suggestions = suggestions + received
                        failures = failures + missingIds.associateWith { "本题未返回有效建议，请重试。" }
                        progress = progress.record(snapshot.runId, received.keys, missingIds)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        if (progress.runId != snapshot.runId) return@launch
                        val failedIds = batch.map { it.id }.toSet()
                        failures = failures + failedIds.associateWith { aiFailureMessage(failure, profile) }
                        progress = progress.record(snapshot.runId, failed = failedIds)
                    }
                }
                if (progress.runId == snapshot.runId) status = "处理结束：${progress.successfulIds.size} 题生成建议，${progress.failedIds.size} 题未成功。"
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                if (progress.runId == snapshot.runId) {
                    val ids = items.map { it.id }.toSet()
                    failures = failures + ids.associateWith { aiFailureMessage(failure, profile) }
                    progress = progress.record(snapshot.runId, failed = ids)
                    status = aiFailureMessage(failure, profile)
                }
            } finally { progress = progress.finish(snapshot.runId) }
        }
    }

    val cardContent: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        ShitiSectionHeader(
            title = "AI 题库增强",
            icon = ShitiIcons.Sparkles,
            subtitle = "每批处理 ${batchSize.coerceIn(1, 10)} 题。AI 只生成建议，核对原值与建议后，逐题确认写入。"
        ) {
            ShitiStatusBadge("已选 ${targets.size} 题", ShitiTone.Primary)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AiEnhancementTask.entries.forEach { option ->
                val label = enhancementLabel(option)
                val selected = task == option
                FilterChip(
                    selected = selected,
                    enabled = !progress.running,
                    onClick = {
                        task = option
                        if (option != AiEnhancementTask.ANALYSIS && selectionScope == AiQuestionScope.Missing) selectionScope = AiQuestionScope.All
                    },
                    leadingIcon = if (selected) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                    label = { Text(label) }
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AiQuestionScope.entries.forEach { option ->
                val selected = selectionScope == option
                FilterChip(
                    selected = selected,
                    enabled = !progress.running,
                    onClick = { selectionScope = option },
                    leadingIcon = if (selected) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                    label = { Text(option.label) }
                )
            }
        }
        if (selectionScope == AiQuestionScope.Selected) {
            val lastPage = ((questions.size - 1).coerceAtLeast(0) / 20)
            val visiblePage = selectionPage.coerceAtMost(lastPage)
            ShitiSubCard(contentPadding = 10.dp) {
                questions.drop(visiblePage * 20).take(20).forEach { question ->
                    ShitiCheckRow(
                        checked = question.id in selectedIds,
                        onCheckedChange = { checked -> selectedIds = if (checked) selectedIds + question.id else selectedIds - question.id },
                        label = "${question.number.ifBlank { "题目" }}. ${question.question.take(120)}",
                        enabled = !progress.running
                    )
                }
                if (lastPage > 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { selectionPage = visiblePage - 1 }, enabled = visiblePage > 0 && !progress.running) { Text("上一页") }
                    Text("${visiblePage + 1} / ${lastPage + 1}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 8.dp))
                    OutlinedButton(onClick = { selectionPage = visiblePage + 1 }, enabled = visiblePage < lastPage && !progress.running) { Text("下一页") }
                }
            }
        }
        val effectiveBatchSize = batchSize.coerceIn(1, 10)
        val estimatedBatches = if (targets.isEmpty()) 0 else (targets.size + effectiveBatchSize - 1) / effectiveBatchSize
        Text("预计共 $estimatedBatches 次批量请求。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { execute(targets.toList(), retry = false) }, enabled = !progress.running && targets.isNotEmpty()) { Text("开始生成建议") }
            if (progress.running) OutlinedButton(onClick = {
                progress = progress.cancel(); job?.cancel()
                status = "已停止请求，已完成的建议保留；未完成题目可单独重试。"
            }) { Text("停止") }
            OutlinedButton(
                onClick = { execute(submittedQuestions.filter { it.id in progress.failedIds }, retry = true) },
                enabled = !progress.running && progress.failedIds.isNotEmpty()
            ) { Text("重试未成功题（${progress.failedIds.size}）") }
        }
        if (progress.running) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (progress.targetIds.isNotEmpty()) {
            ShitiNoticeBanner(
                text = "当前结果：${enhancementLabel(submittedTask)} · 已生成建议 ${progress.successfulIds.size} / ${progress.targetIds.size} 题 · 未成功 ${progress.failedIds.size}",
                tone = ShitiTone.Neutral
            )
        }
        if (status.isNotBlank()) ShitiNoticeBanner(status, ShitiTone.Primary)
        if (failures.size > 2) {
            var showAllFailures by remember(progress.runId, failures.size) { mutableStateOf(false) }
            ShitiSubCard(contentPadding = 12.dp, tone = ShitiTone.Warning) {
                val warningPalette = com.shiti.quiz.compose.ui.shitiTonePalette(ShitiTone.Warning)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "有 ${failures.size} 道题目未能生成建议",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = warningPalette.content,
                        modifier = Modifier.weight(1f)
                    )
                    androidx.compose.material3.TextButton(onClick = { showAllFailures = !showAllFailures }) {
                        Text(if (showAllFailures) "收起明细" else "展开明细")
                    }
                }
                val shownFailures = if (showAllFailures) failures.entries else failures.entries.take(2)
                shownFailures.forEach { (id, reason) ->
                    Text(
                        text = "· 第 ${submittedQuestions.find { it.id == id }?.number.orEmpty().ifBlank { "—" }} 题：$reason",
                        style = MaterialTheme.typography.bodySmall,
                        color = warningPalette.content
                    )
                }
            }
        } else {
            failures.forEach { (id, reason) ->
                AiWarning("第 ${submittedQuestions.find { it.id == id }?.number.orEmpty()} 题：$reason")
            }
        }
        submittedQuestions.mapNotNull { suggestions[it.id] }.forEach { suggestion ->
            val original = suggestion.original
            val applied = original.id in appliedIds
            val stale = currentQuestions.find { it.id == original.id } != original
            ShitiSubCard(contentPadding = 14.dp) {
                Text("第 ${original.number.ifBlank { "—" }} 题 · ${original.question.take(160)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (suggestion.note.isNotBlank()) Text(suggestion.note, style = MaterialTheme.typography.bodySmall)
                if (suggestion.needsReview) AiWarning("AI 提示需要人工复核，请核对每一项变化。")
                AiQuestionComparison(original, suggestion.proposed)
                when {
                    applied -> ShitiStatusBadge("已采纳本题建议", ShitiTone.Success)
                    stale -> AiWarning("原题已变化，当前建议不能写入，请重新生成。")
                    !suggestion.canApply -> AiWarning("这条建议仅供参考，不能直接写入题库。")
                }
                Button(
                    onClick = { pendingApply = suggestion },
                    enabled = !progress.running && !applied && !stale && suggestion.canApply && questionDifferences(original, suggestion.proposed).isNotEmpty()
                ) { Text("核对并采纳本题") }
            }
        }
    }
    if (embedded) {
        com.shiti.quiz.compose.ui.ShitiSubCard(modifier = modifier, contentPadding = 14.dp, content = cardContent)
    } else {
        ShitiCard(modifier = modifier, contentPadding = 16.dp, content = cardContent)
    }

    pendingApply?.let { suggestion ->
        AiApplyConfirmation(suggestion.original, suggestion.proposed, { pendingApply = null }) {
            pendingApply = null
            try {
                if (currentApply(suggestion.original, suggestion.proposed)) {
                    appliedIds = appliedIds + suggestion.original.id
                    status = "本题建议已保存。"
                } else status = "保存失败或原题已变化，建议已保留，请重新核对后再试。"
            } catch (failure: Exception) { status = aiFailureMessage(failure) }
        }
    }
}
