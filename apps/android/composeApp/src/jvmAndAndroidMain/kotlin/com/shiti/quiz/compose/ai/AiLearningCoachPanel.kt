package com.shiti.quiz.compose.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import androidx.compose.material3.Text
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiCoachingResult
import com.shiti.quiz.ai.AiFeatureService
import com.shiti.quiz.ai.AiProfile
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.importer.model.Question
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

@Composable
public fun AiLearningCoachPanel(
    question: Question,
    userAnswer: List<String>,
    answerRevealed: Boolean,
    profileStore: AiProfileStore,
    service: AiFeatureService,
    onSaveVariants: (List<Question>) -> Boolean,
    modifier: Modifier = Modifier
) {
    // 笔迹与图片保存也会替换题目对象；只按 AI 实际读取的题干内容重建面板，避免保存一笔就清空辅导结果。
    key(question.id, question.type, question.question, question.options, question.answer,
        question.blankAnswers, question.clozeItems, question.analysis) {
        LearningCoachContent(question, userAnswer, answerRevealed, profileStore, service, onSaveVariants, modifier)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearningCoachContent(
    question: Question,
    userAnswer: List<String>,
    answerRevealed: Boolean,
    profileStore: AiProfileStore,
    service: AiFeatureService,
    onSaveVariants: (List<Question>) -> Boolean,
    modifier: Modifier
) {
    val scope = rememberCoroutineScope()
    val currentAnswer by rememberUpdatedState(userAnswer)
    val currentRevealed by rememberUpdatedState(answerRevealed)
    val saveVariants by rememberUpdatedState(onSaveVariants)
    var hintResult by remember { mutableStateOf<AiCoachingResult?>(null) }
    var visibleHints by remember { mutableIntStateOf(0) }
    var diagnosis by remember { mutableStateOf<AiCoachingResult?>(null) }
    var diagnosedAnswer by remember { mutableStateOf(emptyList<String>()) }
    var variants by remember { mutableStateOf(emptyList<Question>()) }
    var variantCount by remember { mutableIntStateOf(3) }
    var variantsSaved by remember { mutableStateOf(false) }
    var confirmSave by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var generation by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(profileStore, service) { onDispose { job?.cancel() } }
    LaunchedEffect(answerRevealed) {
        if (!answerRevealed) {
            generation += 1; job?.cancel(); busy = ""
            diagnosis = null; diagnosedAnswer = emptyList()
            variants = emptyList(); variantsSaved = false; confirmSave = false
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

    ShitiCard(modifier = modifier, contentPadding = 16.dp) {
        ShitiSectionHeader(
            title = "AI 学习辅导",
            icon = ShitiIcons.Sparkles,
            subtitle = "先按需查看提示，提交答案后再分析可能错因。AI 辅导不会参与本次成绩计算。"
        )
        val hintLimit = hintResult?.hints?.size?.coerceAtMost(3) ?: 3
        Button(onClick = {
            if (hintResult != null) visibleHints = (visibleHints + 1).coerceAtMost(hintLimit)
            else request("正在生成学习提示……") { profile ->
                val result = service.coach(profile, question, emptyList())
                currentCoroutineContext().ensureActive()
                hintResult = result; visibleHints = 1
            }
        }, enabled = busy.isBlank() && visibleHints < hintLimit) {
            Text(if (visibleHints >= hintLimit) "已展示全部提示" else "查看第 ${visibleHints + 1} 级提示")
        }
        hintResult?.let { result ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                result.hints.take(visibleHints).forEachIndexed { index, hint ->
                    ShitiSubCard(contentPadding = 12.dp, tone = ShitiTone.Primary) {
                        Text("提示 ${index + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(hint, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                AiWarning(result.warning)
            }
        }
        if (answerRevealed) {
            OutlinedButton(onClick = {
                val submitted = userAnswer.toList()
                request("正在分析作答与复习建议……") { profile ->
                    val result = service.coach(profile, question, submitted)
                    currentCoroutineContext().ensureActive()
                    if (currentAnswer == submitted && currentRevealed) {
                        diagnosis = result; diagnosedAnswer = submitted
                    } else notice = "作答已变化，请基于当前答案重新分析。"
                }
            }, enabled = busy.isBlank() && userAnswer.any(String::isNotBlank)) { Text("分析作答与复习建议") }
            diagnosis?.takeIf { diagnosedAnswer == userAnswer }?.let { result ->
                ShitiSubCard(contentPadding = 12.dp) {
                    if (result.errorCause.isNotBlank()) {
                        Text("可能错因与作答反馈", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(result.errorCause, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (result.reviewAdvice.isNotBlank()) {
                        Text("复习建议", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(result.reviewAdvice, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (result.needsReview) AiWarning("以上为 AI 辅导建议，请结合题目解析自行核对。")
                AiWarning(result.warning)
            }
            Text("同知识点变式练习", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (1..3).forEach { count ->
                    val selected = variantCount == count
                    FilterChip(
                        selected = selected,
                        enabled = busy.isBlank(),
                        modifier = Modifier.align(Alignment.CenterVertically),
                        onClick = { variantCount = count },
                        leadingIcon = if (selected) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                        label = { Text("$count 题") }
                    )
                }
                OutlinedButton(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    onClick = {
                        val count = variantCount
                        request("正在生成变式题……") { profile ->
                            val generated = service.variants(profile, question, count)
                            currentCoroutineContext().ensureActive()
                            if (currentRevealed) { variants = generated; variantsSaved = false }
                        }
                    },
                    enabled = busy.isBlank()
                ) { Text("生成变式题预览") }
            }
        } else {
            Text("提交或查看答案后，可使用作答分析和变式练习。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (answerRevealed) variants.forEachIndexed { index, variant ->
            ShitiSubCard(contentPadding = 12.dp) {
                Text("变式 ${index + 1} · ${com.shiti.quiz.compose.study.studyTypeLabel(variant.type)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(variant.question, style = MaterialTheme.typography.bodyMedium)
                variant.options.forEach { Text("${it.key}. ${it.text}", style = MaterialTheme.typography.bodySmall) }
                Text("参考答案：${variant.answer.joinToString("、")}", style = MaterialTheme.typography.titleSmall)
                if (variant.blankAnswers.isNotEmpty()) Text("分空答案：${variant.blankAnswers.joinToString("；") { it.joinToString(" / ") }}", style = MaterialTheme.typography.bodySmall)
                if (variant.analysis.isNotBlank()) Text("解析：${variant.analysis}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (variant.knowledgePoints.isNotEmpty()) Text("知识点：${variant.knowledgePoints.joinToString("、")}", style = MaterialTheme.typography.bodySmall)
                variant.warnings.forEach { AiWarning(it) }
            }
        }
        if (answerRevealed && variants.isNotEmpty()) {
            AiWarning("变式题由 AI 生成，请核对题干、选项和参考答案后再保存。")
            Button(onClick = { confirmSave = true }, enabled = busy.isBlank() && !variantsSaved) {
                Text(if (variantsSaved) "已另存为独立题库" else "核对并另存为独立题库")
            }
        }
        if (busy.isNotBlank()) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            ShitiNoticeBanner(busy, ShitiTone.Primary)
            OutlinedButton(onClick = { generation += 1; job?.cancel(); busy = ""; notice = "已停止请求，已有提示和变式预览已保留。" }) { Text("停止") }
        }
        if (notice.isNotBlank()) ShitiNoticeBanner(notice, ShitiTone.Success)
        AiWarning(error)
    }

    if (confirmSave && answerRevealed) AlertDialog(
        onDismissRequest = { confirmSave = false },
        title = { Text("保存 AI 变式练习") },
        text = { Text("确认已经核对这 ${variants.size} 道题？保存后会创建独立题库，不替换原题，也不改变当前练习成绩。") },
        confirmButton = {
            TextButton(onClick = {
                confirmSave = false
                try {
                    if (saveVariants(variants)) { variantsSaved = true; notice = "变式题已保存到独立题库，可在题库列表查看。" }
                    else error = "保存失败，变式题预览已保留，请重试。"
                } catch (failure: Exception) { error = aiFailureMessage(failure) }
            }) { Text("已核对，创建新题库") }
        },
        dismissButton = { TextButton(onClick = { confirmSave = false }) { Text("继续核对") } }
    )
}
