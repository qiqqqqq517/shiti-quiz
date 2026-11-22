package com.shiti.quiz.compose.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiFeatureService
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.compose.ai.AiBankToolsPanel
import com.shiti.quiz.compose.media.QuestionMedia
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.compose.state.rememberWorkspaceLoad
import com.shiti.quiz.compose.study.studyTypeLabel
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.core.text.LatexDisplayFormatter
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

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(if (searchMode) "搜索题目" else selected?.name ?: "我的题库", style = MaterialTheme.typography.headlineMedium)
            Text(if (searchMode) "跨题库查找题干、选项、答案、解析与标签。" else "按分组整理题库，随时编辑和复习。", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.primary)
            if (preparingQuestion) Text("正在准备新题目…")
            if (snapshot != null && (loaded.loading || matching?.loading == true)) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (loaded.error != null) {
                Text("题库读取失败，请重试。", color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { retry += 1 }) { Text("重新读取") }
            }
        }
        item { OutlinedTextField(search, { search = it }, label = { Text("搜索题库或题目") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(selected = group == null, onClick = { group = null }, label = { Text("全部分组") })
            groups.forEach { name -> FilterChip(selected = group == name, onClick = { group = name; selectedBank = null }, label = { Text(name) }) }
            if (group != null) TextButton(onClick = { renameGroup = group }) { Text("重命名分组") }
            OutlinedButton(onClick = onImport) { Text("导入题库") }
            if (selected != null) {
                OutlinedButton(onClick = { selectedBank = null }) { Text("返回全部题库") }
                Button(onClick = { onPractice(selected.id) }) { Text("练习此题库") }
                OutlinedButton(onClick = { onExam(selected.id) }) { Text("考试") }
                TextButton(onClick = { editBank = selected }) { Text("名称与分组") }
                OutlinedButton(onClick = { prepareQuestion(selected.id) }, enabled = !preparingQuestion) { Text("新增题目") }
            }
        } }
        if (showQuestions) item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(type == null, { type = null }, label = { Text("全部题型") })
                QuestionType.values().forEach { item -> FilterChip(type == item, { type = item }, label = { Text(studyTypeLabel(item)) }) }
            }
            if (snapshot != null && matches != null) Text("找到 ${filtered.size} 道题", style = MaterialTheme.typography.labelLarge)
        }
        if ((snapshot == null && loaded.loading) || (snapshot != null && showQuestions && matches == null)) {
            item { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(if (snapshot == null) "正在读取题库…" else "正在筛选题目…") }
        } else if (snapshot == null) {
            item { Text("暂时无法显示题库。") }
        } else if (!showQuestions) {
            if (filteredBanks.isEmpty()) item { Text("这里还没有题库。导入一份题库，或调整当前分组。") }
            items(filteredBanks, key = { "bank:${it.id}" }) { bank ->
                val questionCount = snapshot.questionCounts[bank.id] ?: 0L
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(bank.name, style = MaterialTheme.typography.titleLarge)
                    Text("${bank.groupName} · $questionCount 道题")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = { selectedBank = bank.id }) { Text("查看题目") }
                        OutlinedButton(onClick = { onPractice(bank.id) }, enabled = questionCount > 0L) { Text("练习") }
                        OutlinedButton(onClick = { onExam(bank.id) }, enabled = questionCount > 0L) { Text("考试") }
                        TextButton(onClick = { editBank = bank }) { Text("名称与分组") }
                        TextButton(onClick = { prepareQuestion(bank.id) }, enabled = !preparingQuestion) { Text("新增题目") }
                        TextButton(onClick = { deleteBank = bank }) { Text("删除") }
                        if (aiProfileStore != null) TextButton(onClick = { aiBank = if (aiBank == bank.id) null else bank.id }) { Text("AI 题库增强") }
                    }
                    if (aiBank == bank.id && aiProfileStore != null) key(bank.id) {
                        AiBankToolsPanel(snapshot.aiQuestions, aiProfileStore, aiService,
                            onApply = { expected, proposed ->
                                catalog.updateQuestionIfUnchanged(bank.id, expected, proposed).also { if (it) onChanged() }
                            })
                    }
                } }
            }
        } else {
            if (filtered.isEmpty()) item { Text("没有匹配的题目，请调整搜索词、分组或题型。") }
            items(filtered, key = { "question:${it.bankId}#${it.question.id}" }) { ref ->
                val question = ref.question
                val rowKey = "${ref.bankId}#${question.id}"
                Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${ref.bankName} · ${question.number} · ${studyTypeLabel(question.type)}", style = MaterialTheme.typography.labelLarge)
                    Text(LatexDisplayFormatter.format(question.question), style = MaterialTheme.typography.titleLarge, maxLines = if (rowKey in expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { expanded = if (rowKey in expanded) expanded - rowKey else expanded + rowKey }) { Text(if (rowKey in expanded) "收起详情" else "查看详情") }
                        TextButton(onClick = { editQuestion = ref }) { Text("编辑") }
                        TextButton(onClick = { prepareQuestion(ref.bankId, question, false) }, enabled = !preparingQuestion) { Text("在前面插题") }
                        TextButton(onClick = { prepareQuestion(ref.bankId, question, true) }, enabled = !preparingQuestion) { Text("在后面插题") }
                        TextButton(onClick = { runAction { study.toggleFavorite(ref); onChanged() } }) { Text(if ((ref.bankId to question.id) in snapshot.favoriteKeys) "取消收藏" else "收藏") }
                        TextButton(onClick = { deleteQuestion = ref }) { Text("删除") }
                    }
                    if (rowKey in expanded) {
                        question.options.forEach { Text("${it.key}. ${LatexDisplayFormatter.format(it.text)}", style = MaterialTheme.typography.bodyLarge) }
                        question.clozeItems.forEach { item ->
                            Text("第 ${item.number} 空", style = MaterialTheme.typography.labelLarge)
                            item.options.forEach { Text("${it.key}. ${LatexDisplayFormatter.format(it.text)}", style = MaterialTheme.typography.bodyLarge) }
                            if (item.analysis.isNotBlank()) Text("本空解析：${LatexDisplayFormatter.format(item.analysis)}")
                        }
                        val evaluation = AnswerEvaluator.evaluate(question, emptyList(), skipAutoScoreWhenReferenceMissing = true)
                        Text("参考答案：${LatexDisplayFormatter.format(evaluation.answerText)}")
                        if (question.analysis.isNotBlank()) Text("解析：\n${LatexDisplayFormatter.format(question.analysis)}")
                        key(ref.bankId, question.id) { QuestionMedia(question, platform, onSave = { check(save(ref, it)) { "题目保存失败，请重新打开后重试。" } }) }
                    }
                } }
            }
        }
    }
    editBank?.let { bank -> BankInfoDialog(bank, groups, { editBank = null }) { name, targetGroup ->
        runAction { check(catalog.updateBankInfo(bank.id, name, targetGroup)) { "题库已不存在。" }; editBank = null; notice = "题库信息已保存。"; onChanged() }
    } }
    renameGroup?.let { old -> GroupNameDialog(old, { renameGroup = null }) { new -> runAction {
        require(new.isNotBlank()) { "分组名称不能为空。" }
        database.transaction { banks.filter { it.groupName == old }.forEach { check(catalog.updateBankInfo(it.id, it.name, new.trim())) } }
        group = new.trim(); renameGroup = null; notice = "分组已重命名。"; onChanged()
    } } }
    deleteBank?.let { bank -> AlertDialog(onDismissRequest = { deleteBank = null }, title = { Text("删除题库？") },
        text = { Text("将删除“${bank.name}”及其错题、收藏、斩题和独立学习记录。此操作无法撤销，建议先导出备份。") },
        confirmButton = { TextButton(onClick = { runAction { catalog.deleteBank(bank.id); if (selectedBank == bank.id) selectedBank = null; deleteBank = null; notice = "题库已删除。"; onChanged() } }) { Text("确认删除") } },
        dismissButton = { TextButton(onClick = { deleteBank = null }) { Text("取消") } }) }
    deleteQuestion?.let { ref -> AlertDialog(onDismissRequest = { deleteQuestion = null }, title = { Text("删除这道题？") },
        text = { Text("题目将从“${ref.bankName}”及关联的错题、收藏、斩题中移除。学习记录中的历史快照会保留。") },
        confirmButton = { TextButton(onClick = { runAction { check(catalog.deleteQuestion(ref.bankId, ref.question.id)); deleteQuestion = null; notice = "题目已删除。"; onChanged() } }) { Text("确认删除") } },
        dismissButton = { TextButton(onClick = { deleteQuestion = null }) { Text("取消") } }) }
    editQuestion?.let { ref -> QuestionEditorDialog(ref.question, platform, onDismiss = { editQuestion = null }, onSave = {
        if (save(ref, it)) { editQuestion = null; true } else false
    }) }
    newQuestion?.let { draft -> QuestionEditorDialog(draft.question, platform, onDismiss = { newQuestion = null }, onSave = { proposed ->
        runCatching {
            database.transaction {
                val bank = catalog.banks().firstOrNull { it.id == draft.bankId } ?: error("题库已不存在，请重新选择题库。")
                val updated = insertCatalogQuestion(catalog.bankQuestions(bank.id), proposed, draft.anchorId, draft.after)
                catalog.replaceBank(bank.id, bank.name, bank.groupName, updated)
            }
            newQuestion = null; notice = "题目已新增。"; onChanged(); true
        }.onFailure { notice = it.message ?: "新增失败，请重试。" }.getOrDefault(false)
    }, title = "新增题目") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BankInfoDialog(bank: QuizBankRecord, groups: List<String>, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember(bank) { mutableStateOf(bank.name) }
    var group by remember(bank) { mutableStateOf(bank.groupName) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("题库名称与分组") }, text = {
        Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("题库名称") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(group, { group = it }, label = { Text("分组，可填写新名称") }, modifier = Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { groups.forEach { TextButton(onClick = { group = it }) { Text(it) } } }
        }
    }, confirmButton = { TextButton(onClick = { onSave(name.trim(), group.trim().ifBlank { "未分组" }) }, enabled = name.isNotBlank()) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}

@Composable
private fun GroupNameDialog(original: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember(original) { mutableStateOf(original) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("重命名分组") },
        text = { OutlinedTextField(name, { name = it }, label = { Text("分组名称") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
