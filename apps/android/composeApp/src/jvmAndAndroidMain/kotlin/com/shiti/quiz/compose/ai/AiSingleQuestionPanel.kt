package com.shiti.quiz.compose.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiFeatureService
import com.shiti.quiz.ai.AiProfile
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.ai.AiSingleQuestionAnalysis
import com.shiti.quiz.ai.AiSingleQuestionConversationMessage
import com.shiti.quiz.importer.model.Question
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

@Composable
public fun AiSingleQuestionPanel(
    question: Question,
    userAnswer: List<String>,
    answerRevealed: Boolean,
    profileStore: AiProfileStore,
    service: AiFeatureService,
    onApply: (Question, Question) -> Boolean,
    onSaveVariants: (List<Question>) -> Boolean,
    modifier: Modifier = Modifier
) {
    key(question.id, question.question, question.options, question.answer, question.blankAnswers, question.clozeItems, question.images) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SingleQuestionContent(question, userAnswer, answerRevealed, profileStore, service, onApply)
            AiLearningCoachPanel(question, userAnswer, answerRevealed, profileStore, service, onSaveVariants)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SingleQuestionContent(
    question: Question,
    userAnswer: List<String>,
    answerRevealed: Boolean,
    profileStore: AiProfileStore,
    service: AiFeatureService,
    onApply: (Question, Question) -> Boolean
) {
    val scope = rememberCoroutineScope()
    val apply by rememberUpdatedState(onApply)
    var original by remember { mutableStateOf<Question?>(null) }
    var initialAnalysis by remember { mutableStateOf<AiSingleQuestionAnalysis?>(null) }
    var analysis by remember { mutableStateOf<AiSingleQuestionAnalysis?>(null) }
    var analysisDraft by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf(emptyList<AiSingleQuestionConversationMessage>()) }
    var followUpDraft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var generation by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }
    var pendingSave by remember { mutableStateOf<Pair<Question, Question>?>(null) }
    val stale = original?.let { it != question } ?: false
    DisposableEffect(profileStore, service) { onDispose { job?.cancel() } }
    LaunchedEffect(answerRevealed) {
        if (!answerRevealed) {
            generation += 1; job?.cancel(); busy = ""
            original = null; initialAnalysis = null; analysis = null
            analysisDraft = ""; messages = emptyList(); followUpDraft = ""; pendingSave = null
        }
    }

    fun request(label: String, operation: suspend (AiProfile) -> Unit) {
        if (busy.isNotBlank()) return
        val token = ++generation
        busy = label; error = ""; notice = ""
        job = scope.launch {
            var profile: AiProfile? = null
            try {
                val loaded = loadAiProfile(profileStore)
                profile = loaded
                operation(loaded)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { if (token == generation) error = aiFailureMessage(failure, profile) }
            finally { if (token == generation) busy = "" }
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("AI 单题解析与追问", style = MaterialTheme.typography.titleLarge)
            if (!answerRevealed) Text("提交答案后可生成完整解析；需要帮助时可先使用下方分级提示。")
            else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val source = question
                        val chosen = userAnswer.toList()
                        request("正在生成解析……") { profile ->
                            val result = service.analyze(profile, source, chosen)
                            currentCoroutineContext().ensureActive()
                            original = source; initialAnalysis = result; analysis = result
                            analysisDraft = result.analysis; messages = emptyList(); followUpDraft = ""
                        }
                    }, enabled = busy.isBlank()) { Text(if (analysis == null) "生成 AI 解析" else "重新生成解析") }
                    if (busy.isNotBlank()) OutlinedButton(onClick = {
                        generation += 1; job?.cancel(); busy = ""; notice = "已停止请求，已有解析、对话和输入草稿已保留。"
                    }) { Text("停止") }
                }
                analysis?.let { result ->
                    Text("AI 参考答案：${result.suggestedAnswer.ifBlank { "未提供" }}", style = MaterialTheme.typography.titleSmall)
                    val confidence = when (result.confidence.uppercase()) { "HIGH" -> "高"; "LOW" -> "低"; else -> "中" }
                    Text("置信度：$confidence；参考答案不参与本次判分。", style = MaterialTheme.typography.bodySmall)
                    if (result.matchesLocalAnswer == false) AiWarning("AI 参考答案与本地答案不同，请核对；本地答案未改动。")
                    if (result.needsReview) AiWarning("AI 提示需要人工复核。")
                    AiWarning(result.warning)
                    if (stale) AiWarning("原题已变化，当前解析不能直接写入，请重新生成。")
                    OutlinedTextField(
                        analysisDraft,
                        { analysisDraft = it },
                        label = { Text("完整解析草稿（可编辑）") },
                        minLines = 4,
                        enabled = busy.isBlank(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = {
                        original?.let { source -> pendingSave = source to source.copy(analysis = analysisDraft.trim()) }
                    }, enabled = busy.isBlank() && !stale && analysisDraft.isNotBlank() && analysisDraft.trim() != original?.analysis) { Text("核对并保存解析") }
                    messages.forEach { message ->
                        Text(if (message.role == "user") "你：${message.content}" else "AI：${message.content}")
                    }
                    OutlinedTextField(
                        followUpDraft,
                        { followUpDraft = it },
                        label = { Text("围绕本题继续追问") },
                        placeholder = { Text("例如：为什么另一选项不成立？") },
                        enabled = busy.isBlank(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(onClick = {
                        val initial = initialAnalysis ?: return@OutlinedButton
                        val source = original ?: return@OutlinedButton
                        val text = followUpDraft.trim()
                        val currentDraft = analysisDraft
                        val history = messages.toList()
                        val chosen = userAnswer.toList()
                        request("正在追问并完善解析……") { profile ->
                            val reply = service.followUp(profile, source, chosen, initial, currentDraft, history, text)
                            currentCoroutineContext().ensureActive()
                            analysisDraft = reply.revisedAnalysis
                            analysis = result.copy(
                                analysis = reply.revisedAnalysis,
                                confidence = reply.confidence,
                                needsReview = result.needsReview || reply.needsReview,
                                warning = listOf(result.warning, reply.warning).filter(String::isNotBlank).distinct().joinToString("\n")
                            )
                            messages = (history + AiSingleQuestionConversationMessage("user", text) + AiSingleQuestionConversationMessage("assistant", reply.reply)).takeLast(24)
                            followUpDraft = ""
                        }
                    }, enabled = busy.isBlank() && !stale && followUpDraft.isNotBlank()) { Text("发送追问") }
                }
            }
            if (busy.isNotBlank()) Text(busy)
            if (notice.isNotBlank()) Text(notice)
            AiWarning(error)
        }
    }
    pendingSave?.let { (expected, replacement) ->
        AiApplyConfirmation(expected, replacement, { pendingSave = null }) {
            pendingSave = null
            try {
                if (apply(expected, replacement)) {
                    original = replacement.copy(version = expected.version + 1)
                    notice = "本题解析已保存；题干、选项、答案和本次成绩保持不变。"
                } else error = "保存失败或原题已变化，解析草稿已保留，请重新生成或稍后重试。"
            } catch (failure: Exception) { error = aiFailureMessage(failure) }
        }
    }
}
