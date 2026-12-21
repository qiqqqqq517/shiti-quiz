package com.shiti.quiz.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.state.StudyQuestionResult
import com.shiti.quiz.state.StudyRecord
import com.shiti.quiz.state.isScoredWrong
import com.shiti.quiz.state.statistics
import com.shiti.quiz.ui.components.ActionPillButton
import com.shiti.quiz.ui.components.GlassCard
import com.shiti.quiz.ui.components.NoticeCard
import com.shiti.quiz.ui.components.QuestionImagesBlock
import com.shiti.quiz.ui.components.ShitiHeader
import com.shiti.quiz.ui.components.StatusChip
import com.shiti.quiz.ui.components.MathText
import com.shiti.quiz.ui.components.CompositeQuestionSummaryContent
import com.shiti.quiz.ui.components.compositeExpectedAnswerText
import com.shiti.quiz.ui.components.compositeUserAnswerText
import com.shiti.quiz.application.GetStudyRecord
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiRadius
import com.shiti.quiz.ui.theme.ShitiSpacing

private enum class RecordQuestionFilter(val label: String) {
    ALL("全部题目"),
    WRONG_ONLY("只看错题")
}

@Composable
fun RecordDetailScreen(
    recordId: String?,
    getStudyRecord: GetStudyRecord,
    onBack: () -> Unit
) {
    var readRevision by remember(recordId) { mutableIntStateOf(0) }
    val recordResult = remember(recordId, getStudyRecord, readRevision) {
        readRecordDetail(recordId.orEmpty(), getStudyRecord)
    }
    val record = recordResult.getOrNull()
    var questionFilter by remember { mutableStateOf(RecordQuestionFilter.ALL) }

    if (recordResult.isFailure || record == null) {
        LazyColumn(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = ShitiDimens.PageHorizontalPadding,
                vertical = ShitiDimens.PageVerticalPadding
            ),
            verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
        ) {
            item {
                ShitiHeader(
                    kicker = "记录详情",
                    title = "记录详情",
                    subtitle = "",
                    trailing = {
                        ActionPillButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            text = "返回",
                            primary = false,
                            modifier = Modifier.heightIn(min = 40.dp),
                            onClick = onBack
                        )
                    }
                )
            }
            item {
                GlassCard {
                    val failure = recordResult.exceptionOrNull()
                    NoticeCard(
                        text = if (failure != null) {
                            "读取记录失败：${failure.message ?: "请重试。"}"
                        } else {
                            "没有找到这条学习记录。"
                        },
                        warning = true
                    )
                }
            }
            if (recordResult.isFailure) item {
                ActionPillButton(
                    icon = Icons.Rounded.Refresh,
                    text = "重新读取",
                    primary = true,
                    onClick = { readRevision++ }
                )
            }
        }
        return
    }

    val indexedResults = remember(record.questionResults, questionFilter) {
        record.questionResults
            .mapIndexed { index, result -> index + 1 to result }
            .filter { (_, result) -> questionFilter == RecordQuestionFilter.ALL || result.isScoredWrong }
    }

    LazyColumn(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = ShitiDimens.PageHorizontalPadding,
            vertical = ShitiDimens.PageVerticalPadding
        ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        item {
            ShitiHeader(
                kicker = "记录详情",
                title = "记录详情",
                subtitle = "",
                trailing = {
                    ActionPillButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        text = "返回",
                        primary = false,
                        modifier = Modifier.heightIn(min = 40.dp),
                        onClick = onBack
                    )
                }
            )
        }
        item {
            RecordSummaryCard(record = record)
        }

        if (record.questionResults.isEmpty()) {
            item {
                GlassCard {
                    NoticeCard("这是一条旧记录，当时没有保存逐题详情，只能查看摘要。")
                }
            }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "逐题结果",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RecordQuestionFilter.entries.forEach { item ->
                            ActionPillButton(
                                icon = if (item == RecordQuestionFilter.WRONG_ONLY) Icons.Rounded.Close else Icons.Rounded.CheckCircle,
                                text = item.label,
                                primary = questionFilter == item,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp),
                                fillWidthContent = true,
                                onClick = { questionFilter = item }
                            )
                        }
                    }
                }
            }

            if (indexedResults.isEmpty()) {
                item {
                    GlassCard { NoticeCard("这条记录里没有错题。") }
                }
            } else {
                items(
                    items = indexedResults,
                    key = { (index, result) ->
                        "${result.sourceBankId.orEmpty()}#${result.question.id}#$index"
                    }
                ) { (index, result) ->
                    QuestionResultCard(index = index, result = result)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordSummaryCard(
    record: StudyRecord
) {
    val statistics = record.statistics()
    val startedAt = record.startedAt ?: record.durationSeconds?.let { record.timestamp - it * 1000L } ?: record.timestamp
    val hasScore = record.totalScore != null && record.earnedScore != null
    val thirdMetricLabel = if (hasScore) "得分" else "正确率"
    val thirdMetricValue = if (hasScore) {
        "${record.earnedScore.trimScore()}/${record.totalScore.trimScore()}"
    } else {
        statistics.accuracy?.let { "$it%" } ?: "—"
    }

    GlassCard {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StatusChip(record.source, selected = true)
            StatusChip(record.bankName)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = record.title.ifBlank { "学习记录" },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "总题数" to record.total.toString(),
                "对 / 错" to "${statistics.correct} / ${statistics.wrong}",
                thirdMetricLabel to thirdMetricValue
            ).forEach { (label, valText) ->
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(ShitiRadius.Md),
                    color = ShitiColors.CardInnerSurface,
                    border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = valText,
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = if (label == "得分") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = ShitiColors.TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "时间：${formatRecordTime(startedAt)} → ${formatRecordTime(record.timestamp)}",
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        val autoTag = if (record.autoSubmitted) " · 自动交卷" else ""
        val pendingTag = if (statistics.pendingReview > 0) " · 待自评 ${statistics.pendingReview} 题" else ""
        Text(
            text = "用时：${record.durationSeconds?.let(::formatDuration) ?: "未记录"}$autoTag$pendingTag",
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuestionResultCard(
    index: Int,
    result: StudyQuestionResult
) {
    val question = result.question
    val statusText = when {
        !result.autoScored -> "待自评"
        result.correct -> "正确"
        else -> "错误"
    }
    val statusBg = when {
        !result.autoScored -> ShitiColors.CardInnerSurface
        result.correct -> ShitiColors.StateSuccessSoft
        else -> ShitiColors.StateDangerSoft
    }
    val statusColor = when {
        !result.autoScored -> ShitiColors.TextSecondary
        result.correct -> ShitiColors.StateSuccess
        else -> ShitiColors.StateDanger
    }

    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusChip("第 $index 题", selected = true)
                StatusChip(typeLabelForRecord(question.type))
            }
            Surface(
                shape = RoundedCornerShape(ShitiRadius.Pill),
                color = statusBg,
                border = BorderStroke(ShitiDimens.Hairline, statusColor.copy(alpha = if (!result.autoScored) 0.2f else 0.38f))
            ) {
                Text(
                    text = statusText,
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        result.sourceBankName?.takeIf { it.isNotBlank() }?.let { sourceBankName ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = "来源：$sourceBankName",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.height(10.dp))
        MathText(
            text = question.question,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (question.images.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            QuestionImagesBlock(question.images, maxPreviewHeight = 260.dp, showMeta = false)
        }
        if (question.options.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            question.options.forEach { option ->
                MathText(
                    text = "${option.key}. ${option.text}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(4.dp))
            }
        }
        if (question.clozeItems.isNotEmpty() || question.subQuestions.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            CompositeQuestionSummaryContent(question, showExpectedAnswers = true)
        }
        Spacer(Modifier.height(8.dp))
        val structuredBlank = MultiBlankSupport.hasStructuredAnswers(question)
        val formattedUserAnswer = compositeUserAnswerText(question, result.userAnswer, result.userBlankAnswers)
        val formattedExpectedAnswer = result.answerText.ifBlank { compositeExpectedAnswerText(question) }
        Text(
            text = if (structuredBlank || formattedUserAnswer.contains('\n')) {
                "你的答案：\n$formattedUserAnswer"
            } else {
                "你的答案：$formattedUserAnswer"
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (structuredBlank || question.type == QuestionType.SHORT || formattedExpectedAnswer.contains('\n')) {
                "正确答案：\n$formattedExpectedAnswer"
            } else {
                "正确答案：$formattedExpectedAnswer"
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (result.maxScore != null && result.earnedScore != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "得分：${result.earnedScore.trimScore()} / ${result.maxScore.trimScore()} 分",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (question.analysis.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "解析：${question.analysis}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

private fun typeLabelForRecord(type: QuestionType): String = QuestionTypeSupport.label(type)
