package com.shiti.quiz.compose.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.data.StudyQuestionRef

internal data class RandomPracticeSummary(
    val scopeLabel: String,
    val answeredCount: Int,
    val correctCount: Int,
    val wrongRefs: List<StudyQuestionRef>,
    val skippedCount: Int,
    val pendingReviewCount: Int,
    val unansweredRefs: List<StudyQuestionRef>,
    val favoriteRefs: List<StudyQuestionRef>,
    val mode: StudyMode,
    val batchSize: Int,
    val scopeType: String,
    val typeScores: Map<com.shiti.quiz.importer.model.QuestionType, Double>
)

internal fun StudySession.toRandomPracticeSummary(
    favoriteRefs: List<StudyQuestionRef>
): RandomPracticeSummary {
    val wrongIndexes = results.filterValues { it.autoScored && !it.correct }.keys
    return RandomPracticeSummary(
        scopeLabel = scopeLabel,
        answeredCount = results.size,
        correctCount = results.values.count { it.autoScored && it.correct },
        wrongRefs = wrongIndexes.mapNotNull(refs::getOrNull).distinctBy(::studyQuestionKey),
        skippedCount = results.values.count { it.userAnswer.isEmpty() },
        pendingReviewCount = results.values.count { !it.autoScored },
        unansweredRefs = refs.indices.filterNot { it in results }.map(refs::get).distinctBy(::studyQuestionKey),
        favoriteRefs = favoriteRefs.distinctBy(::studyQuestionKey),
        mode = mode,
        batchSize = batchSize,
        scopeType = scopeType,
        typeScores = typeScores.toMap()
    )
}

/** Stateless summary view: persistence and study-store access remain in SharedStudyPage. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RandomPracticeSummaryPanel(
    summary: RandomPracticeSummary,
    onRetryWrong: () -> Unit,
    onFillUnanswered: () -> Unit,
    onReturn: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ShitiCard(tone = ShitiTone.Primary) {
            ShitiSectionHeader(
                title = "随机练习已结束 · ${summary.scopeLabel}",
                icon = Icons.Rounded.CheckCircle
            )
            ShitiSubCard(contentPadding = 12.dp) {
                Text(
                    text = "已答 ${summary.answeredCount} 题 · 答对 ${summary.correctCount} · 答错 ${summary.wrongRefs.size} · 跳过 ${summary.skippedCount}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                if (summary.pendingReviewCount > 0) {
                    ShitiStatusBadge("待自评 ${summary.pendingReviewCount} 题", ShitiTone.Warning)
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (summary.wrongRefs.isNotEmpty()) {
                    Button(onClick = onRetryWrong) { Text("重练这 ${summary.wrongRefs.size} 道错题") }
                }
                if (summary.unansweredRefs.isNotEmpty()) {
                    OutlinedButton(onClick = onFillUnanswered) { Text("补做 ${summary.unansweredRefs.size} 道未答题") }
                }
                OutlinedButton(onClick = onReturn) { Text("返回刷题") }
            }
        }
        ShitiCard {
            ShitiSectionHeader(
                title = "本次已收藏 · ${summary.favoriteRefs.size} 题",
                icon = Icons.Rounded.Star
            )
            if (summary.favoriteRefs.isEmpty()) {
                Text(
                    text = "本次没有收藏题目。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                summary.favoriteRefs.forEach { ref ->
                    ShitiSubCard(contentPadding = 12.dp) {
                        Text(
                            text = "${ref.bankName} · ${ref.question.number.ifBlank { ref.question.question }}",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
