package com.shiti.quiz.compose.catalog

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilledTonalButton as FilledTonalButton
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
import com.shiti.quiz.compose.ui.ShitiOutlinedButton as OutlinedButton
import com.shiti.quiz.compose.ui.ShitiTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiFeatureService
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.compose.ai.AiBankToolsPanel
import com.shiti.quiz.compose.media.QuestionMedia
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.compose.state.rememberWorkspaceLoad
import com.shiti.quiz.compose.study.studyTypeLabel
import com.shiti.quiz.compose.ui.LocalShitiMotionEnabled
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiEmptyState
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiLazyPage
import com.shiti.quiz.compose.ui.ShitiMotionSpec
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiPageHeader
import com.shiti.quiz.compose.ui.ShitiSearchField
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTextFieldShape
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.compose.text.QuestionText as Text
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizBankRecord
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class NewCatalogQuestion(val bankId: String, val question: Question, val anchorId: String? = null, val after: Boolean = true)

@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun CatalogWorkspace(
    database: QuizDatabase,
    revision: Int,
    platform: PlatformServices?,
    aiProfileStore: AiProfileStore?,
    aiService: AiFeatureService,
    searchMode: Boolean = false,
    initialBankId: String? = null,
    onChanged: () -> Unit,
    onImport: () -> Unit,
    onPractice: (String) -> Unit,
    onExam: (String) -> Unit
) {
    val catalog = remember(database) { QuestionBankStore(database) }
    val study = remember(database) { StudyStore(database) }
    var selectedBank by remember { mutableStateOf(initialBankId) }
    var group by remember { mutableStateOf<String?>(null) }
    var type by remember { mutableStateOf<QuestionType?>(null) }
    var search by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var editBank by remember { mutableStateOf<QuizBankRecord?>(null) }
    var deleteBank by remember { mutableStateOf<QuizBankRecord?>(null) }
    var renameGroup by remember { mutableStateOf<String?>(null) }
    var editQuestion by remember { mutableStateOf<StudyQuestionRef?>(null) }
    var newQuestion by remember { mutableStateOf<NewCatalogQuestion?>(null) }
    var deleteQuestion by remember { mutableStateOf<StudyQuestionRef?>(null) }
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var aiBank by remember { mutableStateOf<String?>(null) }
    var retry by remember(database) { mutableIntStateOf(0) }
    var knownBanks by remember(database, revision) { mutableStateOf<List<QuizBankRecord>>(emptyList()) }
    val showQuestions = searchMode || selectedBank != null || search.isNotBlank() || type != null
    val request = CatalogScope(selectedBank, group, showQuestions, aiBank.takeUnless { showQuestions })
    val loaded = rememberWorkspaceLoad(database to request, revision to retry) {
        withContext(Dispatchers.IO) { loadCatalogSnapshot(database, request) }.also { knownBanks = it.banks }
    }
    val snapshot = loaded.value
    val banks = snapshot?.banks ?: knownBanks
    val groups = remember(banks) { banks.map { it.groupName }.distinct().sorted() }
    val selected = banks.firstOrNull { it.id == selectedBank }
    val filteredBanks = remember(banks, group) { banks.filter { group == null || it.groupName == group } }
    val query = search.trim()
    val matching = if (snapshot == null || !showQuestions) null else rememberWorkspaceLoad(
        (database to request) to (type to query), snapshot.searchIndex
    ) {
        withContext(Dispatchers.Default) {
            snapshot.searchIndex.filter(type, query)
        }
    }
    val matches = matching?.value
    val filtered = matches.orEmpty()
    val actionScope = rememberCoroutineScope()
    val currentRequest by rememberUpdatedState(request)
    val motionEnabled = LocalShitiMotionEnabled.current
    var preparingQuestion by remember { mutableStateOf(false) }
    fun prepareQuestion(bankId: String, anchor: Question? = null, after: Boolean = true) {
        if (preparingQuestion) return
        preparingQuestion = true
        val startedFor = request
        actionScope.launch {
            try {
                val draft = withContext(Dispatchers.IO) { newCatalogQuestion(catalog.bankQuestions(bankId), anchor) }
                if (currentRequest == startedFor) newQuestion = NewCatalogQuestion(bankId, draft, anchor?.id, after)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notice = error.message ?: "新增题目准备失败，请重试。"
            } finally {
                preparingQuestion = false
            }
        }
    }
    fun runAction(action: () -> Unit) {
        runCatching(action).onFailure { notice = it.message ?: "操作失败，请重试。" }
    }
    fun save(ref: StudyQuestionRef, proposed: Question): Boolean {
        val saved = runCatching {
            check(catalog.updateQuestionIfUnchanged(ref.bankId, ref.question, proposed)) { "题目已被修改，请重新打开后编辑。" }
            notice = "题目已保存，关联错题和收藏已更新。"; onChanged(); true
        }
        saved.onFailure { notice = it.message ?: "保存失败。" }
        return saved.getOrDefault(false)
    }

    ShitiLazyPage {
        item {
            ShitiPageHeader(
                kicker = if (searchMode) "题目搜索" else "题库管理",
                title = if (searchMode) "搜索题目" else selected?.name ?: "我的题库",
                subtitle = if (searchMode) "跨题库查找题干、选项、答案、解析与标签。" else "按分组整理题库，随时编辑和复习。",
                actions = {
                    if (selected != null) {
                        OutlinedButton(onClick = { selectedBank = null }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("全部题库")
                        }
                        Button(onClick = { onPractice(selected.id) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("练习")
                        }
                    } else {
                        Button(onClick = onImport) {
                            Icon(ShitiIcons.ImportExport, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("导入题库")
                        }
                    }
                }
            )
        }

        if (notice.isNotBlank()) item {
            val tone = if (notice.contains("失败") || notice.contains("已删除")) ShitiTone.Warning else ShitiTone.Success
            ShitiNoticeBanner(notice, tone)
        }
        if (preparingQuestion) item { ShitiNoticeBanner("正在准备新题目…", ShitiTone.Primary) }
        if (snapshot != null && (loaded.loading || matching?.loading == true)) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (loaded.error != null) item {
            ShitiCard(tone = ShitiTone.Error) {
                Text("题库读取失败，请重试。", style = MaterialTheme.typography.titleSmall)
                OutlinedButton(onClick = { retry += 1 }) { Text("重新读取") }
            }
        }

        item {
            ShitiCard(contentPadding = 16.dp) {
                ShitiSearchField(
                    value = search,
                    onValueChange = { search = it },
                    label = "搜索题库或题目",
                    placeholder = "输入题干关键词、选项、答案或解析"
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = group == null,
                        onClick = { group = null },
                        leadingIcon = if (group == null) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                        label = { Text("全部分组") }
                    )
                    groups.forEach { name ->
                        val isSelected = group == name
                        FilterChip(
                            selected = isSelected,
                            onClick = { group = name; selectedBank = null },
                            leadingIcon = if (isSelected) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                            label = { Text(name) }
                        )
                    }
                    if (group != null) {
                        TextButton(onClick = { renameGroup = group }) {
                            Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("重命名分组")
                        }
                    }
                }
                if (selected != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(onClick = { onExam(selected.id) }) {
                            Icon(ShitiIcons.Timer, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("模拟考试")
                        }
                        OutlinedButton(onClick = { editBank = selected }) { Text("名称与分组") }
                        OutlinedButton(onClick = { prepareQuestion(selected.id) }, enabled = !preparingQuestion) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("新增题目")
                        }
                    }
                }
                if (showQuestions) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = type == null,
                            onClick = { type = null },
                            leadingIcon = if (type == null) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                            label = { Text("全部题型") }
                        )
                        QuestionType.values().forEach { item ->
                            val isSelected = type == item
                            FilterChip(
                                selected = isSelected,
                                onClick = { type = item },
                                leadingIcon = if (isSelected) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                                label = { Text(studyTypeLabel(item)) }
                            )
                        }
                    }
                    if (snapshot != null && matches != null) {
                        Text("找到 ${filtered.size} 道题", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        if ((snapshot == null && loaded.loading) || (snapshot != null && showQuestions && matches == null)) {
            item {
                ShitiCard {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(if (snapshot == null) "正在读取题库…" else "正在筛选题目…", style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else if (snapshot == null) {
            item { ShitiEmptyState(ShitiIcons.LibraryBooks, "暂时无法显示题库", "请点击上方重新读取或检查本地数据库。") }
        } else if (!showQuestions) {
            if (filteredBanks.isEmpty()) item {
                ShitiEmptyState(
                    icon = ShitiIcons.LibraryBooks,
                    title = "还没有题库",
                    message = "导入一份新题库，或切换到全部分组查看。"
                ) {
                    Button(onClick = onImport) { Text("导入题库") }
                }
            }
            items(filteredBanks, key = { "bank:${it.id}" }) { bank ->
                val questionCount = snapshot.questionCounts[bank.id] ?: 0L
                ShitiCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(bank.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ShitiStatusBadge(bank.groupName, ShitiTone.Neutral)
                                ShitiStatusBadge("$questionCount 道题", ShitiTone.Primary)
                            }
                        }
                    }
                    var bankMenuExpanded by remember(bank.id) { mutableStateOf(false) }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(onClick = { selectedBank = bank.id }) { Text("查看题目") }
                        FilledTonalButton(onClick = { onPractice(bank.id) }, enabled = questionCount > 0L) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("练习")
                        }
                        OutlinedButton(onClick = { onExam(bank.id) }, enabled = questionCount > 0L) { Text("考试") }
                        Box {
                            OutlinedButton(onClick = { bankMenuExpanded = true }) {
                                Icon(Icons.Rounded.MoreVert, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("更多")
                            }
                            DropdownMenu(expanded = bankMenuExpanded, onDismissRequest = { bankMenuExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text("名称与分组") },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)) },
                                    onClick = { bankMenuExpanded = false; editBank = bank }
                                )
                                DropdownMenuItem(
                                    text = { Text("新增题目") },
                                    leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
                                    enabled = !preparingQuestion,
                                    onClick = { bankMenuExpanded = false; prepareQuestion(bank.id) }
                                )
                                if (aiProfileStore != null) {
                                    DropdownMenuItem(
                                        text = { Text(if (aiBank == bank.id) "收起 AI 增强" else "AI 题库增强") },
                                        leadingIcon = { Icon(ShitiIcons.Sparkles, null, Modifier.size(18.dp)) },
                                        onClick = { bankMenuExpanded = false; aiBank = if (aiBank == bank.id) null else bank.id }
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("删除题库", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error) },
                                    onClick = { bankMenuExpanded = false; deleteBank = bank }
                                )
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = aiBank == bank.id && aiProfileStore != null,
                        enter = if (motionEnabled) fadeIn(tween(ShitiMotionSpec.ColorMillis)) + expandVertically(tween(ShitiMotionSpec.ExpandMillis, easing = ShitiMotionSpec.EaseOut)) else EnterTransition.None,
                        exit = if (motionEnabled) fadeOut(tween(ShitiMotionSpec.PageExitMillis)) + shrinkVertically(tween(ShitiMotionSpec.ColorMillis)) else ExitTransition.None
                    ) {
                        if (aiProfileStore != null) key(bank.id) {
                            AiBankToolsPanel(
                                snapshot.aiQuestions, aiProfileStore, aiService,
                                batchSize = study.setting("ai_max_questions", "5").toIntOrNull()?.coerceIn(1, 10) ?: 5,
                                embedded = true,
                                onApply = { expected, proposed ->
                                    catalog.updateQuestionIfUnchanged(bank.id, expected, proposed).also { if (it) onChanged() }
                                }
                            )
                        }
                    }
                }
            }
        } else {
            if (filtered.isEmpty()) item {
                ShitiEmptyState(
                    icon = Icons.Rounded.Search,
                    title = "没有匹配的题目",
                    message = "尝试调整搜索关键词、分组或题型筛选。"
                )
            }
            items(filtered, key = { "question:${it.bankId}#${it.question.id}" }) { ref ->
                val question = ref.question
                val rowKey = "${ref.bankId}#${question.id}"
                val isExpanded = rowKey in expanded
                val isFav = (ref.bankId to question.id) in snapshot.favoriteKeys
                ShitiCard {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ShitiStatusBadge(ref.bankName, ShitiTone.Neutral)
                        if (question.number.isNotBlank()) ShitiStatusBadge("第 ${question.number} 题", ShitiTone.Primary)
                        ShitiStatusBadge(studyTypeLabel(question.type), ShitiTone.Primary)
                    }
                    Text(
                        text = question.question,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = if (isExpanded) Int.MAX_VALUE else 4,
                        overflow = TextOverflow.Ellipsis
                    )
                    var qMenuExpanded by remember(rowKey) { mutableStateOf(false) }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(onClick = { expanded = if (isExpanded) expanded - rowKey else expanded + rowKey }) {
                            Text(if (isExpanded) "收起详情" else "查看详情")
                        }
                        OutlinedButton(onClick = { editQuestion = ref }) { Text("编辑") }
                        OutlinedButton(onClick = { runAction { study.toggleFavorite(ref); onChanged() } }) {
                            Icon(Icons.Rounded.Star, null, Modifier.size(15.dp), tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(4.dp))
                            Text(if (isFav) "已收藏" else "收藏")
                        }
                        Box {
                            OutlinedButton(onClick = { qMenuExpanded = true }) {
                                Icon(Icons.Rounded.MoreVert, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("更多")
                            }
                            DropdownMenu(expanded = qMenuExpanded, onDismissRequest = { qMenuExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text("在前面插入新题") },
                                    leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
                                    enabled = !preparingQuestion,
                                    onClick = { qMenuExpanded = false; prepareQuestion(ref.bankId, question, false) }
                                )
                                DropdownMenuItem(
                                    text = { Text("在后面插入新题") },
                                    leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
                                    enabled = !preparingQuestion,
                                    onClick = { qMenuExpanded = false; prepareQuestion(ref.bankId, question, true) }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("删除题目", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error) },
                                    onClick = { qMenuExpanded = false; deleteQuestion = ref }
                                )
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = if (motionEnabled) fadeIn(tween(ShitiMotionSpec.ColorMillis)) + expandVertically(tween(ShitiMotionSpec.ExpandMillis, easing = ShitiMotionSpec.EaseOut)) else EnterTransition.None,
                        exit = if (motionEnabled) fadeOut(tween(ShitiMotionSpec.PageExitMillis)) + shrinkVertically(tween(ShitiMotionSpec.ColorMillis)) else ExitTransition.None
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ShitiSubCard(contentPadding = 14.dp) {
                                question.options.forEach { Text("${it.key}. ${it.text}", style = MaterialTheme.typography.bodyLarge) }
                                question.clozeItems.forEach { item ->
                                    Text("第 ${item.number} 空", style = MaterialTheme.typography.labelLarge)
                                    item.options.forEach { Text("${it.key}. ${it.text}", style = MaterialTheme.typography.bodyLarge) }
                                    if (item.analysis.isNotBlank()) Text("本空解析：${item.analysis}", style = MaterialTheme.typography.bodySmall)
                                }
                                question.subQuestions.forEachIndexed { index, sub ->
                                    Text("小题 ${sub.number.ifBlank { (index + 1).toString() }}：${sub.question}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    sub.options.forEach { Text("${it.key}. ${it.text}", style = MaterialTheme.typography.bodyMedium) }
                                }
                                val evaluation = AnswerEvaluator.evaluate(question, emptyList(), skipAutoScoreWhenReferenceMissing = true)
                                Text("参考答案：${evaluation.answerText}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                if (question.analysis.isNotBlank()) Text("解析：${question.analysis}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            key(ref.bankId, question.id) { QuestionMedia(question, platform, onSave = { check(save(ref, it)) { "题目保存失败，请重新打开后重试。" } }) }
                        }
                    }
                }
            }
        }
    }

    editBank?.let { bank ->
        BankInfoDialog(bank, groups, { editBank = null }) { name, targetGroup ->
            runAction { check(catalog.updateBankInfo(bank.id, name, targetGroup)) { "题库已不存在。" }; editBank = null; notice = "题库信息已保存。"; onChanged() }
        }
    }
    renameGroup?.let { old ->
        GroupNameDialog(old, { renameGroup = null }) { new ->
            runAction {
                require(new.isNotBlank()) { "分组名称不能为空。" }
                database.transaction { banks.filter { it.groupName == old }.forEach { check(catalog.updateBankInfo(it.id, it.name, new.trim())) } }
                group = new.trim(); renameGroup = null; notice = "分组已重命名。"; onChanged()
            }
        }
    }
    deleteBank?.let { bank ->
        AlertDialog(
            onDismissRequest = { deleteBank = null },
            title = { Text("删除题库？") },
            text = { Text("将删除“${bank.name}”及其错题、收藏、斩题和独立学习记录。此操作无法撤销，建议先导出备份。") },
            confirmButton = {
                TextButton(onClick = { runAction { catalog.deleteBank(bank.id); if (selectedBank == bank.id) selectedBank = null; deleteBank = null; notice = "题库已删除。"; onChanged() } }) {
                    Text("确认删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteBank = null }) { Text("取消") } }
        )
    }
    deleteQuestion?.let { ref ->
        AlertDialog(
            onDismissRequest = { deleteQuestion = null },
            title = { Text("删除这道题？") },
            text = { Text("题目将从“${ref.bankName}”及关联的错题、收藏、斩题中移除。学习记录中的历史快照会保留。") },
            confirmButton = {
                TextButton(onClick = { runAction { check(catalog.deleteQuestion(ref.bankId, ref.question.id)); deleteQuestion = null; notice = "题目已删除。"; onChanged() } }) {
                    Text("确认删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteQuestion = null }) { Text("取消") } }
        )
    }
    editQuestion?.let { ref ->
        QuestionEditorDialog(ref.question, platform, onDismiss = { editQuestion = null }, onSave = {
            if (save(ref, it)) { editQuestion = null; true } else false
        })
    }
    newQuestion?.let { draft ->
        QuestionEditorDialog(draft.question, platform, onDismiss = { newQuestion = null }, onSave = { proposed ->
            runCatching {
                database.transaction {
                    val bank = catalog.banks().firstOrNull { it.id == draft.bankId } ?: error("题库已不存在，请重新选择题库。")
                    val updated = insertCatalogQuestion(catalog.bankQuestions(bank.id), proposed, draft.anchorId, draft.after)
                    catalog.replaceBank(bank.id, bank.name, bank.groupName, updated)
                }
                newQuestion = null; notice = "题目已新增。"; onChanged(); true
            }.onFailure { notice = it.message ?: "新增失败，请重试。" }.getOrDefault(false)
        }, title = "新增题目")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BankInfoDialog(bank: QuizBankRecord, groups: List<String>, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember(bank) { mutableStateOf(bank.name) }
    var group by remember(bank) { mutableStateOf(bank.groupName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("题库名称与分组") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("题库名称") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(group, { group = it }, label = { Text("分组，可填写新名称") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    groups.forEach { FilterChip(selected = group == it, onClick = { group = it }, label = { Text(it) }) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim(), group.trim().ifBlank { "未分组" }) }, enabled = name.isNotBlank()) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun GroupNameDialog(original: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember(original) { mutableStateOf(original) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重命名分组") },
        text = { OutlinedTextField(name, { name = it }, label = { Text("分组名称") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
