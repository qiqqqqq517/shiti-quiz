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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.shiti.quiz.compose.state.rememberWorkspaceLoad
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
import com.shiti.quiz.compose.ui.ShitiScrollablePage
import com.shiti.quiz.compose.ui.ShitiSearchField
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTextFieldShape
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.QuestionType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.shiti.quiz.compose.text.QuestionText as Text
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilledTonalButton as FilledTonalButton
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton

@Composable
public fun CollectionsWorkspace(
    database: QuizDatabase,
    revision: Int,
    onStudy: (StudyLaunch) -> Unit,
    onChanged: () -> Unit,
    platform: PlatformServices? = null,
    initialTab: String = "错题"
) {
    val store = remember(database) { StudyStore(database) }
    val catalog = remember(database) { QuestionBankStore(database) }
    val actions = remember(store) { CollectionActions(store::markMastered, store::removeWrong, store::removeFavorite, store::setSlashed, store::setSetting) }
    var localRevision by remember(database) { mutableIntStateOf(0) }
    val loaded = rememberWorkspaceLoad(database, revision to localRevision) {
        withContext(Dispatchers.IO) {
            loadCollectionSnapshot(catalog::banks, catalog::questionsById, store::wrongEntries, store::favorites, store::slashed, store::setting)
        }
    }
    val snapshot = loaded.value
    if (snapshot == null) {
        ShitiScrollablePage {
            ShitiPageHeader(kicker = "复习集合", title = "错题与收藏", subtitle = "错题连续答对两次后标记为已掌握；斩题可在这里恢复。")
            ShitiCard {
                if (loaded.loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("正在读取错题与收藏…")
                } else {
                    ShitiNoticeBanner("错题与收藏读取失败，请重试。", ShitiTone.Error)
                    OutlinedButton(onClick = { localRevision++ }) { Text("重新读取") }
                }
            }
        }
        return
    }
    key(database) {
        CollectionsContent(snapshot, database, actions, loaded.loading, loaded.error, { localRevision++ }, onStudy, onChanged, platform, initialTab)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollectionsContent(
    snapshot: CollectionSnapshot,
    scope: Any,
    actions: CollectionActions,
    loading: Boolean,
    loadError: Exception?,
    onRefresh: () -> Unit,
    onStudy: (StudyLaunch) -> Unit,
    onChanged: () -> Unit,
    platform: PlatformServices?,
    initialTab: String
) {
    val remembered = snapshot.preferences
    var tab by remember(initialTab) { mutableStateOf(initialTab) }
    var wrongBankFilter by remember { mutableStateOf(remembered.bankId) }
    var favoritesBankFilter by remember(initialTab) { mutableStateOf("") }
    val bankFilter = if (tab == "收藏") favoritesBankFilter else wrongBankFilter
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
    fun change(success: String, action: () -> Unit) {
        runCatching(action).onSuccess { notice = success; onRefresh(); onChanged() }
            .onFailure { notice = "操作失败：${it.message ?: "请重试。"}" }
    }
    val source = snapshot.source(tab)
    val advanced = snapshot.advanced
    val smartEnabled = snapshot.smartEnabled
    val request = CollectionFilterRequest(
        tab, bankFilter, typeFilter, statusFilter, sort, types, countMode,
        customCount.toIntOrNull()?.coerceIn(1, 100000) ?: 10, dueOnly, search.trim(), advanced, smartEnabled
    )
    val now = System.currentTimeMillis()
    val matching = rememberWorkspaceLoad(scope to request, snapshot to snapshot.dueVersion(now)) {
        withContext(Dispatchers.Default) { selectCollectionRows(snapshot, request, now) }
    }
    val selection = matching.value
    val filtered = selection?.filtered.orEmpty()
    val smartRefs = selection?.smartRefs.orEmpty()
    val reviewRefs = selection?.reviewRefs.orEmpty()
    val reviewReady = !loading && loadError == null && !matching.loading && matching.error == null && selection != null
    val motionEnabled = LocalShitiMotionEnabled.current
    val rememberState = snapshot.rememberState && tab == "错题"
    val preferences = CollectionReviewPreferences(bankFilter, statusFilter, sort, types, countMode, request.customCount)
    val preferenceWrites = remember(actions) { Mutex() }
    LaunchedEffect(actions, rememberState, preferences) {
        if (rememberState) {
            try {
                withContext(Dispatchers.IO) {
                    preferenceWrites.withLock {
                        preferences.settings().forEach { (key, value) -> actions.setSetting(key, value) }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notice = "筛选状态保存失败，请重试。"
            }
        }
    }
    fun launch(refs: List<StudyQuestionRef>, label: String) {
        if (reviewReady) onStudy(StudyLaunch(
            refs, label,
            source = if (tab == "收藏") "收藏练习" else if (smartEnabled && dueOnly) "今日复习" else "错题练习"
        ))
    }

    ShitiLazyPage {
        item {
            ShitiPageHeader(
                kicker = "复习集合",
                title = "错题与收藏",
                subtitle = "错题连续答对两次后标记为已掌握；斩题可在这里恢复。"
            )
        }
        if (loading || matching.loading) item(key = "collection-loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (loadError != null || matching.error != null) item {
            ShitiNoticeBanner("错题与收藏读取失败，请重试。", ShitiTone.Error)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onRefresh) { Text("重新读取") }
        }
        if (notice.isNotBlank()) item {
            ShitiNoticeBanner(notice, if (notice.contains("失败")) ShitiTone.Error else ShitiTone.Success)
        }

        item {
            ShitiCard(contentPadding = 16.dp) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("错题", "收藏", "斩题").forEach { title ->
                        val count = when (title) { "收藏" -> snapshot.favorites.size; "斩题" -> snapshot.slashed.size; else -> snapshot.wrong.size }
                        FilterChip(
                            selected = tab == title,
                            onClick = { tab = title; typeFilter = "" },
                            leadingIcon = if (tab == title) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                            label = { Text("$title · $count") }
                        )
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CollectionFilter("题库", bankFilter, snapshot.bankOptions(tab), Modifier.widthIn(min = 160.dp, max = 260.dp)) {
                        if (tab == "收藏") favoritesBankFilter = it else wrongBankFilter = it
                    }
                    if (tab != "错题") {
                        CollectionFilter("题型", typeFilter, listOf("" to "全部题型") + QuestionType.values().map { it.name to studyTypeLabel(it) }, Modifier.widthIn(min = 140.dp, max = 200.dp)) { typeFilter = it }
                    }
                    if (tab == "错题") {
                        CollectionFilter("状态", statusFilter, listOf("NOT_MASTERED" to "待掌握", "MASTERED" to "已掌握", "ALL" to "全部"), Modifier.widthIn(min = 140.dp, max = 200.dp)) { statusFilter = it; dueOnly = false }
                        CollectionFilter("排序", sort, listOf("RECENT_WRONG" to "最近错", "WRONG_COUNT" to "错误次数", "MASTERY" to "掌握程度"), Modifier.widthIn(min = 140.dp, max = 200.dp)) { sort = it }
                    }
                }

                if (tab == "错题" && advanced) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val allSelected = types.size == QuestionType.values().size
                        FilterChip(
                            selected = allSelected,
                            onClick = { types = QuestionType.values().toSet() },
                            leadingIcon = if (allSelected) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                            label = { Text("全部题型") }
                        )
                        QuestionType.values().forEach { type ->
                            val isSelected = type in types
                            FilterChip(
                                selected = isSelected,
                                onClick = { types = if (isSelected) types - type else types + type },
                                leadingIcon = if (isSelected) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                                label = { Text(studyTypeLabel(type)) }
                            )
                        }
                    }
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (maxWidth < 460.dp && countMode == "CUSTOM") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                CollectionFilter("复习数量", countMode, listOf("ALL" to "全部", "TEN" to "10 题", "TWENTY" to "20 题", "CUSTOM" to "自定义"), Modifier.fillMaxWidth()) { countMode = it }
                                OutlinedTextField(
                                    value = customCount,
                                    onValueChange = { value -> if (value.length <= 6 && value.all(Char::isDigit)) customCount = value },
                                    label = { Text("自定义复习题数") },
                                    singleLine = true,
                                    shape = ShitiTextFieldShape,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                                CollectionFilter("复习数量", countMode, listOf("ALL" to "全部", "TEN" to "10 题", "TWENTY" to "20 题", "CUSTOM" to "自定义"), Modifier.widthIn(min = 160.dp, max = 220.dp)) { countMode = it }
                                if (countMode == "CUSTOM") {
                                    OutlinedTextField(
                                        value = customCount,
                                        onValueChange = { value -> if (value.length <= 6 && value.all(Char::isDigit)) customCount = value },
                                        label = { Text("自定义复习题数") },
                                        singleLine = true,
                                        shape = ShitiTextFieldShape,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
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

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "筛选结果 ${filtered.size} 题",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                    if (tab != "斩题") {
                        Button(onClick = { launch(reviewRefs, "$tab · 当前筛选") }, enabled = reviewReady && reviewRefs.isNotEmpty()) {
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
                    subtitle = "待掌握 ${selection?.smartPendingCount ?: 0} 题 · 已掌握巩固 ${selection?.smartMasteredCount ?: 0} 题"
                ) {
                    Button(onClick = { if (reviewReady) onStudy(StudyLaunch(smartRefs, "今日复习", source = "今日复习")) }, enabled = reviewReady && smartRefs.isNotEmpty()) {
                        Text("开始今日复习")
                    }
                }
                Text("按当前题库范围汇总到期题目，排除斩题；包含到期的已掌握题目。", style = MaterialTheme.typography.bodySmall)
            }
        }

        if (filtered.isEmpty() && !loading && !matching.loading && loadError == null && matching.error == null) item {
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
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ShitiStatusBadge(row.bankName, ShitiTone.Neutral)
                    ShitiStatusBadge(row.question?.let { studyTypeLabel(it.type) } ?: "原题已不存在", ShitiTone.Primary)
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
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (isExpanded) Int.MAX_VALUE else 4,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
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
                        FilledTonalButton(onClick = { row.ref()?.let { launch(listOf(it), "$tab · 单题复习") } }, enabled = reviewReady) { Text("复习此题") }
                        OutlinedButton(onClick = { expanded = if (isExpanded) expanded - row.key else expanded + row.key }) {
                            Text(if (isExpanded) "收起详情" else "查看详情")
                        }
                    }
                    when (tab) {
                        "错题" -> {
                            OutlinedButton(onClick = { change("掌握状态已更新。") { actions.markMastered(row.bankId, row.questionId, row.wrong?.status != "已掌握") } }) {
                                Text(if (row.wrong?.status == "已掌握") "设为未掌握" else "标记掌握")
                            }
                            TextButton(onClick = { deleting = row }) {
                                Text("移出错题", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        "收藏" -> OutlinedButton(onClick = { change("已取消收藏。") { actions.removeFavorite(row.bankId, row.questionId) } }) { Text("取消收藏") }
                        "斩题" -> Button(onClick = { change("已恢复，下次组题可再次选中此题。") { actions.setSlashed(row.bankId, row.questionId, false) } }) { Text("恢复此题") }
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
                TextButton(onClick = { deleting = null; change("已移出错题。") { actions.removeWrong(row.bankId, row.questionId) } }) {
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
