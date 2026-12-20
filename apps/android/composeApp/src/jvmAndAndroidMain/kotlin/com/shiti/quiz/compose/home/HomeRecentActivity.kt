package com.shiti.quiz.compose

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.ui.*
import com.shiti.quiz.core.study.StudyRecordSummary
import com.shiti.quiz.data.QuizBankRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import com.shiti.quiz.compose.ui.ShitiFilledTonalButton as FilledTonalButton
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton

@Composable
internal fun RecentBanksCard(
    banks: List<QuizBankRecord>,
    questionCounts: Map<String, Long>,
    onNavigate: (AppPage) -> Unit,
    onPractice: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    ShitiCard(modifier = modifier) {
        ShitiSectionHeader(
            title = "最近题库",
            icon = ShitiIcons.LibraryBooks,
            trailing = {
                TextButton(onClick = { onNavigate(AppPage.Banks) }) {
                    Text("管理全部")
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        )
        if (banks.isEmpty()) {
            ShitiSubCard {
                Text("还没有题库", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("可以导入本地文件、粘贴标准文本，或从手机导出的 JSON/ZIP 备份恢复。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            banks.take(5).forEach { bank ->
                val count = questionCounts[bank.id] ?: 0L
                ShitiSubCard(onClick = { if (count > 0L) onPractice(bank.id) else onNavigate(AppPage.Banks) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(bank.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ShitiStatusBadge(bank.groupName, ShitiTone.Neutral)
                                ShitiStatusBadge("$count 题", ShitiTone.Primary)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(onClick = { onPractice(bank.id) }, enabled = count > 0L) { Text("练习") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RecentRecordsCard(
    records: List<StudyRecordSummary>,
    onNavigate: (AppPage) -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormat = remember(Locale.getDefault(), TimeZone.getDefault()) { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
    ShitiCard(modifier = modifier) {
        ShitiSectionHeader(
            title = "最近学习",
            icon = ShitiIcons.History,
            trailing = {
                TextButton(onClick = { onNavigate(AppPage.Records) }) {
                    Text("全部记录")
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        )
        if (records.isEmpty()) {
            ShitiSubCard {
                Text("暂无学习记录", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("完成一次练习或模拟考试后，这里会留下你的学习足迹。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            records.take(5).forEach { record ->
                val timeText = remember(dateFormat, record.timestamp) { dateFormat.format(Date(record.timestamp)) }
                val accuracyTone = when {
                    record.source == "背题" || record.total <= 0 -> ShitiTone.Neutral
                    record.correct * 100 >= record.total * 80 -> ShitiTone.Success
                    record.correct * 100 >= record.total * 60 -> ShitiTone.Primary
                    else -> ShitiTone.Warning
                }
                ShitiSubCard(onClick = { onNavigate(AppPage.Records) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(record.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "$timeText · ${record.total} 题 · 答对 ${record.correct} 题",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        ShitiStatusBadge(record.source, accuracyTone)
                    }
                }
            }
        }
    }
}
