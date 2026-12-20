package com.shiti.quiz.compose.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import com.shiti.quiz.compose.ui.ShitiButton as Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiFeatureService
import com.shiti.quiz.ai.AiProfile
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.ai.AiSingleQuestionAnalysis
import com.shiti.quiz.ai.AiSingleQuestionConversationMessage
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.core.study.AnswerEvaluator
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
    modifier: Modifier = Modifier,
    analysisEnabled: Boolean = true,
    allowMissingAnswerReference: Boolean = false
) {
    key(question.id, question.question, question.options, question.answer, question.blankAnswers, question.clozeItems, question.images) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (analysisEnabled) SingleQuestionContent(question, userAnswer, answerRevealed, profileStore, service, onApply, allowMissingAnswerReference)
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
    onApply: (Question, Question) -> Boolean,
    allowMissingAnswerReference: Boolean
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
    val temporaryReference = allowMissingAnswerReference && !desktopQuestionHasReference(question)
    val canAnalyze = answerRevealed || temporaryReference
    DisposableEffect(profileStore, service) { onDispose { job?.cancel() } }
    LaunchedEffect(canAnalyze) {
        if (!canAnalyze) {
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

    ShitiCard(contentPadding = 16.dp) {
        ShitiSectionHeader(
            title = "AI 单题解析与追问",
            icon = ShitiIcons.Sparkles,
            subtitle = when {
                temporaryReference && !answerRevealed -> "本题缺少可用参考答案，可主动请求临时参考；不写入标准答案，也不参与本次成绩或错题。"
                !answerRevealed -> "提交答案后可生成完整解析；需要帮助时可先使用下方分级提示。"
                else -> ""
            }
        )
        if (canAnalyze) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = {
                    val source = question
                    val chosen = userAnswer.toList()
                    request("正在生成解析……") { profile ->
                        val result = service.analyze(profile, source, chosen)
                        currentCoroutineContext().ensureActive()
                        original = source; initialAnalysis = result; analysis = result
                        analysisDraft = result.analysis; messages = emptyList(); followUpDraft = ""
                    }
                }, enabled = busy.isBlank()) { Text(if (analysis == null && temporaryReference) "请求临时参考答案" else if (analysis == null) "生成 AI 解析" else "重新生成解析") }
                if (busy.isNotBlank()) OutlinedButton(onClick = {
                    generation += 1; job?.cancel(); busy = ""; notice = "已停止请求，已有解析、对话和输入草稿已保留。"
                }) { Text("停止") }
            }
            analysis?.let { result ->
                val confidence = when (result.confidence.uppercase()) { "HIGH" -> "高"; "LOW" -> "低"; else -> "中" }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShitiStatusBadge("AI 参考答案：${result.suggestedAnswer.ifBlank { "未提供" }}", ShitiTone.Primary)
                    ShitiStatusBadge("置信度：$confidence", ShitiTone.Neutral)
                }
                Text("参考答案仅作辅助，不参与本次判分。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = {
                    original?.let { source -> pendingSave = source to source.copy(analysis = analysisDraft.trim()) }
                }, enabled = busy.isBlank() && !stale && analysisDraft.isNotBlank() && analysisDraft.trim() != original?.analysis) { Text("核对并保存解析") }
                if (messages.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        messages.forEach { message ->
                            val isUser = message.role == "user"
                            ShitiSubCard(contentPadding = 12.dp, tone = if (isUser) ShitiTone.Primary else ShitiTone.Neutral) {
                                Text(if (isUser) "你的追问" else "AI 回复", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                Text(message.content, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    followUpDraft,
                    { followUpDraft = it },
                    label = { Text("围绕本题继续追问") },
                    placeholder = { Text("例如：为什么另一选项不成立？") },
                    enabled = busy.isBlank(),
                    shape = RoundedCornerShape(14.dp),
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
                }, enabled = busy.isBlank() && !stale && followUpDraft.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("发送追问")
                }
            }
        }
        if (busy.isNotBlank()) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            ShitiNoticeBanner(busy, ShitiTone.Primary)
        }
        if (notice.isNotBlank()) ShitiNoticeBanner(notice, ShitiTone.Success)
        AiWarning(error)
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

/** Completeness follows the shared evaluator, including empty structured blank placeholders. */
internal fun desktopQuestionHasReference(question: Question): Boolean = when (question.type) {
    QuestionType.SHORT -> question.answer.any(String::isNotBlank)
    QuestionType.READING -> question.subQuestions.isNotEmpty() && question.subQuestions.withIndex().all { (index, sub) ->
        desktopQuestionHasReference(ReadingSupport.subQuestionToLeafQuestion(sub, index))
    }
    else -> AnswerEvaluator.evaluate(question, emptyList(), skipAutoScoreWhenReferenceMissing = true).autoScored
}
