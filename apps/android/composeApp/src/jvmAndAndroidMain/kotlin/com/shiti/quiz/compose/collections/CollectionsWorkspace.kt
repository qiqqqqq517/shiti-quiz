package com.shiti.quiz.compose.collections

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.shiti.quiz.compose.ui.LocalShitiMotionEnabled
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiCheckRow
import com.shiti.quiz.compose.ui.ShitiDropdownField
import com.shiti.quiz.compose.ui.ShitiEmptyState
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiLazyPage
import com.shiti.quiz.compose.ui.ShitiMotionSpec
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiPageHeader
import com.shiti.quiz.compose.ui.ShitiSearchField
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.compose.text.QuestionText as Text
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.data.WrongEntry
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class CollectionRow(
    val bankId: String,
    val bankName: String,
    val questionId: String,
    val question: Question?,
    val groupName: String = "未分组",
    val wrong: WrongEntry? = null,
    val timestamp: Long = 0L
) {
    val key: Pair<String, String> get() = bankId to questionId
    fun ref(): StudyQuestionRef? = question?.let { StudyQuestionRef(bankId, bankName, groupName, it) }
}

private data class CollectionSnapshot(val wrong: List<CollectionRow>, val favorites: List<CollectionRow>, val slashed: List<CollectionRow>)

@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun CollectionsWorkspace(
    database: QuizDatabase,
    revision: Int,
    onStudy: (StudyLaunch) -> Unit,
    onChanged: () -> Unit,
    platform: PlatformServices? = null
) {
    val store = remember(database) { StudyStore(database) }
    val catalog = remember(database) { QuestionBankStore(database) }
    val remembered = remember(store) { loadCollectionReviewPreferences(store::setting) }
    var localRevision by remember { mutableIntStateOf(0) }
    var tab by remember { mutableStateOf("错题") }
    var bankFilter by remember { mutableStateOf(remembered.bankId) }
    var typeFilter by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf(remembered.filter) }
    var sort by remember { mutableStateOf(remembered.sort) }
    var types by remember { mutableStateOf(remembered.types) }
    var countMode by remember { mutableStateOf(remembered.countMode) }
    var customCount by remember { mutableStateOf(remembered.customCount.toString()) }
    var dueOnly by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf<Set<Pair<String, String>>>(emptySet()) }
    var deleting by remember { mutableStateOf<CollectionRow?>(null) }
    val loaded = remember(database, revision, localRevision) {
        runCatching {
            val banks = catalog.banks().associateBy { it.id }
            val questions = banks.keys.associateWith { catalog.bankQuestions(it).associateBy { question -> question.id } }
            val wrong = store.wrongEntries().map { entry ->
                CollectionRow(
                    entry.bankId, banks[entry.bankId]?.name ?: entry.bankName, entry.question.id,
                    questions[entry.bankId]?.get(entry.question.id) ?: entry.question,
                    banks[entry.bankId]?.groupName ?: "未分组", entry, entry.lastWrongAt
                )
            }
            val favorites = store.favorites().map { entry ->
                CollectionRow(
                    entry.bankId, banks[entry.bankId]?.name ?: entry.bankName, entry.question.id,
                    questions[entry.bankId]?.get(entry.question.id) ?: entry.question,
                    banks[entry.bankId]?.groupName ?: "未分组", timestamp = entry.favoritedAt
                )
            }
            val slashed = store.slashed().map { entry ->
                CollectionRow(
                    entry.bankId, banks[entry.bankId]?.name ?: "已移除的题库", entry.questionKey,
                    questions[entry.bankId]?.get(entry.questionKey), banks[entry.bankId]?.groupName ?: "未分组", timestamp = entry.slashedAt
                )
            }
            CollectionSnapshot(wrong, favorites, slashed)
        }
    }
    fun change(success: String, action: () -> Unit) {
        runCatching(action).onSuccess { notice = success; localRevision++; onChanged() }
            .onFailure { notice = "操作失败：${it.message ?: "请重试。"}" }
    }
    val snapshot = loaded.getOrNull()
    val source = when (tab) { "收藏" -> snapshot?.favorites; "斩题" -> snapshot?.slashed; else -> snapshot?.wrong }.orEmpty()
    val advanced = store.setting("wrong_book_advanced_review_settings_enabled", "true") == "true"
    val smartEnabled = store.setting("wrong_book_smart_review_enabled", "false") == "true"
    val rememberState = store.setting("remember_wrong_book_state", "false") == "true"
    val slashedKeys = snapshot?.slashed.orEmpty().map { it.key }.toSet()
    val now = System.currentTimeMillis()
    val motionEnabled = LocalShitiMotionEnabled.current
    val smartEntries = selectSmartReviewEntries(snapshot?.wrong.orEmpty().filter { bankFilter.isBlank() || it.bankId == bankFilter }.mapNotNull { it.wrong }, slashedKeys, now)
    val smartKeys = smartEntries.map { it.bankId to it.question.id }.toSet()
    val smartRefs = smartEntries.mapNotNull { entry -> snapshot?.wrong?.find { it.key == (entry.bankId to entry.question.id) }?.ref() }
    LaunchedEffect(rememberState, tab, bankFilter, statusFilter, sort, types, countMode, customCount) {
        if (rememberState && tab == "错题") {
            val state = CollectionReviewPreferences(bankFilter, statusFilter, sort, types, countMode, customCount.toIntOrNull()?.coerceIn(1, 100000) ?: 10)
            runCatching { state.settings().forEach { (key, value) -> store.setSetting(key, value) } }
                .onFailure { notice = "筛选状态保存失败，请重试。" }
        }
    }
    val filtered = source.filter { row ->
        (bankFilter.isBlank() || row.bankId == bankFilter) &&
            (if (tab == "错题") !advanced || row.question?.type in types else typeFilter.isBlank() || row.question?.type?.name == typeFilter) &&
            (tab != "错题" || if (smartEnabled && dueOnly) row.key in smartKeys else when (statusFilter) {
                "ALL" -> true
                "MASTERED" -> row.wrong?.status == "已掌握"
                else -> row.wrong?.status != "已掌握"
            }) &&
            (search.isBlank() || row.question?.let { it.question.contains(search.trim(), true) || it.number.contains(search.trim(), true) } == true || row.bankName.contains(search.trim(), true))
    }.let { rows ->
        when {
            tab != "错题" -> rows.sortedByDescending { it.timestamp }
            smartEnabled && dueOnly -> rows.sortedBy { row -> smartEntries.indexOfFirst { it.bankId == row.bankId && it.question.id == row.questionId } }
            sort == "WRONG_COUNT" -> rows.sortedWith(compareByDescending<CollectionRow> { it.wrong?.wrongCount ?: 0 }.thenByDescending { it.timestamp })
            sort == "MASTERY" -> rows.sortedWith(compareBy<CollectionRow> { when (it.wrong?.status) { "未掌握" -> 0; "复习中" -> 1; else -> 2 } }.thenByDescending { it.wrong?.wrongCount ?: 0 })
            else -> rows.sortedByDescending { it.timestamp }
        }
    }
    val reviewCandidates = filtered.filter { it.key !in slashedKeys && (tab != "错题" || smartEnabled && dueOnly || it.wrong?.status != "已掌握") }.mapNotNull { it.ref() }
    val reviewRefs = if (tab != "错题" || !advanced) reviewCandidates else reviewCandidates.take(
        when (countMode) {
            "TEN" -> 10; "TWENTY" -> 20; "CUSTOM" -> customCount.toIntOrNull()?.coerceIn(1, 100000) ?: 10; else -> reviewCandidates.size
        }
    )
    fun launch(refs: List<StudyQuestionRef>, label: String) = onStudy(
        StudyLaunch(
            refs, label,
            source = if (tab == "收藏") "收藏练习" else if (smartEnabled && dueOnly) "今日复习" else "错题练习"
        )
    )

    ShitiLazyPage {
        item {
            ShitiPageHeader(
                kicker = "Collections",
                title = "错题与收藏",
                subtitle = "错题连续答对两次后标记为已掌握；斩题可在这里恢复。"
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

        item {
            ShitiCard(contentPadding = 16.dp) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("错题", "收藏", "斩题").forEach { title ->
                        val count = when (title) { "收藏" -> snapshot?.favorites?.size; "斩题" -> snapshot?.slashed?.size; else -> snapshot?.wrong?.size } ?: 0
                        FilterChip(
                            selected = tab == title,
                            onClick = { tab = title; typeFilter = "" },
                            leadingIcon = if (tab == title) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                            label = { Text("$title · $count") }
                        )
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CollectionFilter("题库", bankFilter, listOf("" to "全部题库") + source.distinctBy { it.bankId }.map { it.bankId to it.bankName }, Modifier.width(200.dp)) { bankFilter = it }
                    if (tab != "错题") {
                        CollectionFilter("题型", typeFilter, listOf("" to "全部题型") + QuestionType.values().map { it.name to studyTypeLabel(it) }, Modifier.width(160.dp)) { typeFilter = it }
                    }
                    if (tab == "错题") {
                        CollectionFilter("状态", statusFilter, listOf("NOT_MASTERED" to "待掌握", "MASTERED" to "已掌握", "ALL" to "全部"), Modifier.width(160.dp)) { statusFilter = it; dueOnly = false }
                        CollectionFilter("排序", sort, listOf("RECENT_WRONG" to "最近错", "WRONG_COUNT" to "错误次数", "MASTERY" to "掌握程度"), Modifier.width(160.dp)) { sort = it }
                    }
                }

                if (tab == "错题" && advanced) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(types.size == QuestionType.values().size, { types = QuestionType.values().toSet() }, label = { Text("全部题型") })
                        QuestionType.values().forEach { type ->
                            FilterChip(type in types, { types = if (type in types) types - type else types + type }, label = { Text(studyTypeLabel(type)) })
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                        CollectionFilter("复习数量", countMode, listOf("ALL" to "全部", "TEN" to "10 题", "TWENTY" to "20 题", "CUSTOM" to "自定义"), Modifier.width(180.dp)) { countMode = it }
                        if (countMode == "CUSTOM") {
                            OutlinedTextField(
                                value = customCount,
                                onValueChange = { value -> if (value.length <= 6 && value.all(Char::isDigit)) customCount = value },
                                label = { Text("自定义复习题数") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                ShitiSearchField(search, { search = it }, label = "搜索题干、题号或题库")

                if (tab == "错题" && smartEnabled) {
                    ShitiCheckRow(
                        checked = dueOnly,
                        onCheckedChange = { dueOnly = it },
                        label = "仅显示今日到期复习题目"
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("筛选结果 ${filtered.size} 题", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (tab != "斩题") {
                        Button(onClick = { launch(reviewRefs, "$tab · 当前筛选") }, enabled = reviewRefs.isNotEmpty()) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text((if (tab == "错题") "复习筛选错题" else "练习筛选收藏") + " · ${reviewRefs.size}")
                        }
                    }
                }
            }
        }

        if (tab == "错题" && smartEnabled) item {
            ShitiCard(tone = ShitiTone.Primary, contentPadding = 16.dp) {
                ShitiSectionHeader(
                    title = "今日智能复习 · ${smartRefs.size} 题",
                    icon = ShitiIcons.Sparkles,
                    subtitle = "待掌握 ${smartEntries.count { it.status != "已掌握" }} 题 · 已掌握巩固 ${smartEntries.count { it.status == "已掌握" }} 题"
                ) {
                    Button(onClick = { onStudy(StudyLaunch(smartRefs, "今日复习", source = "今日复习")) }, enabled = smartRefs.isNotEmpty()) {
                        Text("开始今日复习")
                    }
                }
                Text("按当前题库范围汇总到期题目，排除斩题；包含到期的已掌握题目。", style = MaterialTheme.typography.bodySmall)
            }
        }

        if (filtered.isEmpty() && loaded.isSuccess) item {
            ShitiEmptyState(
                icon = ShitiIcons.Bookmark,
                title = if (source.isEmpty()) "暂无$tab" else "没有符合条件的题目",
                message = when (tab) {
                    "收藏" -> "学习时点击收藏，可在这里集中练习。"
                    "斩题" -> "学习时斩题后，该题会在后续组题中排除。"
                    else -> "调整筛选条件，或完成练习与考试后再查看。"
                }
            )
        }

        items(filtered, key = { "${it.bankId.length}:${it.bankId}${it.questionId}" }) { row ->
            val isExpanded = row.key in expanded
            ShitiCard(contentPadding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ShitiStatusBadge(row.bankName, ShitiTone.Neutral)
                        ShitiStatusBadge(row.question?.let { studyTypeLabel(it.type) } ?: "原题已不存在", ShitiTone.Primary)
                    }
                    row.wrong?.let { entry ->
                        val statusTone = when (entry.status) {
                            "已掌握" -> ShitiTone.Success
                            "复习中" -> ShitiTone.Primary
                            else -> ShitiTone.Warning
                        }
                        ShitiStatusBadge(entry.status, statusTone)
                    }
                }

                Text(
                    text = row.question?.question ?: "该题已被移除，可清除斩题标记。",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                row.wrong?.let { entry ->
                    Text(
                        text = "累计错 ${entry.wrongCount} 次 · 连续答对 ${entry.streakCorrectCount} 次 · 上次答错 ${collectionDate(entry.lastWrongAt)}" +
                            (entry.nextReviewAt?.let { " · 下次复习 ${collectionDate(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (tab != "斩题" && row.question != null) {
                        FilledTonalButton(onClick = { row.ref()?.let { launch(listOf(it), "$tab · 单题复习") } }) { Text("复习此题") }
                        OutlinedButton(onClick = { expanded = if (isExpanded) expanded - row.key else expanded + row.key }) {
                            Text(if (isExpanded) "收起详情" else "查看详情")
                        }
                    }
                    when (tab) {
                        "错题" -> {
                            OutlinedButton(onClick = { change("掌握状态已更新。") { store.markMastered(row.bankId, row.questionId, row.wrong?.status != "已掌握") } }) {
                                Text(if (row.wrong?.status == "已掌握") "设为未掌握" else "标记掌握")
                            }
                            TextButton(onClick = { deleting = row }) {
                                Text("移出错题", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        "收藏" -> OutlinedButton(onClick = { change("已取消收藏。") { store.removeFavorite(row.bankId, row.questionId) } }) { Text("取消收藏") }
                        "斩题" -> Button(onClick = { change("已恢复，下次组题可再次选中此题。") { store.setSlashed(row.bankId, row.questionId, false) } }) { Text("恢复此题") }
                    }
                }

                AnimatedVisibility(
                    visible = isExpanded && row.question != null,
                    enter = if (motionEnabled) fadeIn(tween(ShitiMotionSpec.ColorMillis)) + expandVertically(tween(ShitiMotionSpec.ExpandMillis, easing = ShitiMotionSpec.EaseOut)) else EnterTransition.None,
                    exit = if (motionEnabled) fadeOut(tween(ShitiMotionSpec.PageExitMillis)) + shrinkVertically(tween(ShitiMotionSpec.ColorMillis)) else ExitTransition.None
                ) {
                    row.question?.let { question ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ShitiSubCard(contentPadding = 14.dp) {
                                question.options.forEach { Text("${it.key}. ${it.text}", style = MaterialTheme.typography.bodyMedium) }
                                question.clozeItems.forEach { item ->
                                    Text("第 ${item.number} 空：${item.options.joinToString("  ") { "${it.key}. ${it.text}" }}", style = MaterialTheme.typography.bodyMedium)
                                }
                                question.subQuestions.forEachIndexed { index, sub ->
                                    Text("小题 ${sub.number.ifBlank { (index + 1).toString() }}：${sub.question}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    sub.options.forEach { Text("${it.key}. ${it.text}", style = MaterialTheme.typography.bodyMedium) }
                                }
                                if (row.wrong != null) {
                                    Text("上次答案：${row.wrong.lastAnswer.joinToString("；").ifBlank { "未作答" }}", style = MaterialTheme.typography.bodyMedium)
                                }
                                val answer = runCatching { AnswerEvaluator.evaluate(question, emptyList(), skipAutoScoreWhenReferenceMissing = true).answerText }.getOrDefault("")
                                Text("参考答案：${answer.ifBlank { "暂无参考答案" }}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                if (question.analysis.isNotBlank()) {
                                    Text("解析：${question.analysis}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            key(row.bankId, row.questionId) { QuestionMedia(question, platform, editable = false, onSave = {}) }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { row ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("移出错题？") },
            text = { Text("将清除这道题的错题次数和复习状态。题库中的原题保留。") },
            confirmButton = {
                TextButton(onClick = { deleting = null; change("已移出错题。") { store.removeWrong(row.bankId, row.questionId) } }) {
                    Text("确认移出", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }
        )
    }
}

@Composable
internal fun CollectionFilter(
    label: String,
    selected: String,
    options: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit
) {
    ShitiDropdownField(label = label, selectedValue = selected, options = options, onSelect = onSelect, modifier = modifier)
}

private fun collectionDate(timestamp: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(timestamp))
