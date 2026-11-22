package com.shiti.quiz.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shiti.quiz.ai.*
import com.shiti.quiz.compose.catalog.CatalogWorkspace
import com.shiti.quiz.compose.collections.CollectionsWorkspace
import com.shiti.quiz.compose.home.HomeSnapshot
import com.shiti.quiz.compose.home.loadHomeSnapshot
import com.shiti.quiz.compose.home.todayLearnedCount
import com.shiti.quiz.compose.importer.ImportWorkspace
import com.shiti.quiz.compose.importer.ImportedContent
import com.shiti.quiz.compose.media.QuestionMedia
import com.shiti.quiz.compose.platform.*
import com.shiti.quiz.compose.records.RecordsWorkspace
import com.shiti.quiz.compose.settings.SettingsWorkspace
import com.shiti.quiz.compose.settings.desktopColorScheme
import com.shiti.quiz.compose.settings.desktopThemeMode
import com.shiti.quiz.compose.study.SharedStudyPage
import com.shiti.quiz.compose.study.StudyLaunch
import com.shiti.quiz.data.*
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.parser.QuizImportParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.UUID

private enum class AppPage(val title: String) {
    Home("首页"), Banks("我的题库"), Search("搜索题目"), Import("导入题库"), Practice("刷题练习"),
    Exam("模拟考试"), Collections("错题与收藏"), Records("学习记录"), Settings("设置与本地备份"),
    Cloud("云端备份"), Document("文档识别")
}
private data class AppRoute(val page: AppPage, val bankId: String? = null, val launch: StudyLaunch? = null)
private val defaultAiFeatureService: AiFeatureService = DefaultAiFeatureService()

@Composable
public fun ShitiSharedApp(
    database: QuizDatabase,
    onChooseImportFile: (() -> String?)? = null,
    aiProfileStore: AiProfileStore? = null,
    aiService: AiFeatureService = defaultAiFeatureService,
    platformServices: PlatformServices? = null,
    onSessionStateChanged: (Boolean) -> Unit = {}
) {
    val catalog = remember(database) { QuestionBankStore(database) }
    val study = remember(database) { StudyStore(database) }
    var revision by remember { mutableIntStateOf(0) }
    var route by remember { mutableStateOf(AppRoute(AppPage.Home)) }
    val history = remember { mutableStateListOf<AppRoute>() }
    var activeSession by remember { mutableStateOf(false) }
    var pendingRoute by remember { mutableStateOf<AppRoute?>(null) }
    var pendingBack by remember { mutableStateOf(false) }
    var importedContent by remember { mutableStateOf<ImportedContent?>(null) }
    LaunchedEffect(activeSession) { onSessionStateChanged(activeSession) }
    val refresh = { revision += 1 }
    val banks = remember(database, revision) { catalog.banks() }
    val theme = remember(revision) { desktopThemeMode(study) }
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val accent = remember(revision) { study.setting("desktop_accent_color", "blue") }
    val typography = remember(revision) {
        val base = Typography()
        val stem = when (study.setting("question_font_size_mode", "standard")) { "small" -> 18; "large" -> 26; else -> 22 }
        val option = when (study.setting("option_font_size_mode", "standard")) { "small" -> 14; "large" -> 19; else -> 16 }
        base.copy(titleLarge = base.titleLarge.copy(fontSize = stem.sp, lineHeight = (stem + if (stem == 26) 8 else 7).sp),
            bodyLarge = base.bodyLarge.copy(fontSize = option.sp, lineHeight = (option + if (option == 19) 6 else 5).sp))
    }
    fun applyRoute(target: AppRoute, back: Boolean = false) {
        if (target == route) return
        if (back) { if (history.isNotEmpty()) history.removeAt(history.lastIndex) } else history.add(route)
        activeSession = false
        route = target
    }
    fun navigate(target: AppRoute, back: Boolean = false) {
        if (target == route) return
        if (activeSession) { pendingRoute = target; pendingBack = back } else applyRoute(target, back)
    }
    fun practice(bankId: String? = null, launch: StudyLaunch? = null) = navigate(AppRoute(AppPage.Practice, bankId, launch))

    MaterialTheme(colorScheme = desktopColorScheme(dark, accent), typography = typography) {
        platformServices?.let { PlatformAutoBackup(database, it) }
        if (pendingRoute != null) AlertDialog(onDismissRequest = { pendingRoute = null },
            title = { Text("离开本次学习？") },
            text = { Text("当前学习尚未完成。已保存的答题结果和顺序进度会保留，未交卷的考试和当前草稿将放弃。可返回作答后点击完成或交卷保存记录。") },
            confirmButton = { TextButton(onClick = { val target = pendingRoute; pendingRoute = null; target?.let { applyRoute(it, pendingBack) } }) { Text("放弃并离开") } },
            dismissButton = { TextButton(onClick = { pendingRoute = null }) { Text("继续作答") } })
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val compact = maxWidth < 760.dp
            Row(Modifier.fillMaxSize()) {
                if (!compact) Surface(Modifier.width(205.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("拾题", style = MaterialTheme.typography.headlineMedium)
                        Text("让每一次练习都有积累", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))
                        AppPage.entries.forEach { page ->
                            if (route.page == page) Button(onClick = { navigate(AppRoute(page)) }, modifier = Modifier.fillMaxWidth()) { Text(page.title) }
                            else TextButton(onClick = { navigate(AppRoute(page)) }, modifier = Modifier.fillMaxWidth()) { Text(page.title) }
                        }
                        Text("${banks.size} 个本地题库", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (compact) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        AppPage.entries.forEach { page ->
                            if (route.page == page) FilledTonalButton(onClick = { navigate(AppRoute(page)) }) { Text(page.title) }
                            else TextButton(onClick = { navigate(AppRoute(page)) }) { Text(page.title) }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = if (compact) 12.dp else 24.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (history.isNotEmpty()) TextButton(onClick = { navigate(history.last(), back = true) }) { Text("‹ 返回") }
                        if (route.page != AppPage.Home) TextButton(onClick = { navigate(AppRoute(AppPage.Home)) }) { Text("首页") }
                    }
                    Box(Modifier.fillMaxSize().padding(horizontal = if (compact) 12.dp else 28.dp, vertical = 12.dp)) {
                        key(route) {
                            when (route.page) {
                                AppPage.Home -> HomeWorkspace(database, revision, { navigate(AppRoute(it)) }, { practice(it) }, { practice(launch = it) })
                                AppPage.Banks, AppPage.Search -> CatalogWorkspace(database, revision, platformServices, aiProfileStore, aiService,
                                    searchMode = route.page == AppPage.Search, initialBankId = route.bankId,
                                    onChanged = refresh, onImport = { navigate(AppRoute(AppPage.Import)) },
                                    onPractice = { practice(it) }, onExam = { navigate(AppRoute(AppPage.Exam, it)) })
                                AppPage.Practice, AppPage.Exam -> SharedStudyPage(database, route.bankId,
                                    exam = route.page == AppPage.Exam, launch = route.launch, aiProfileStore = aiProfileStore, aiService = aiService,
                                    dataRevision = revision, onDataChanged = refresh, onSessionStateChanged = { activeSession = it },
                                    questionMedia = { question, save -> QuestionMedia(question, platformServices, onSave = save) })
                                AppPage.Collections -> CollectionsWorkspace(database, revision, onStudy = { practice(launch = it) }, onChanged = refresh, platform = platformServices)
                                AppPage.Records -> RecordsWorkspace(database, revision, onStudy = { practice(launch = it) }, onChanged = refresh, platform = platformServices)
                                AppPage.Settings -> SettingsWorkspace(database, platformServices, aiProfileStore, aiService, revision, refresh)
                                AppPage.Cloud -> if (platformServices != null) CloudWorkspace(database, platformServices, refresh) else PlatformUnavailable()
                                AppPage.Document -> if (platformServices != null) DocumentWorkspace(platformServices) {
                                    importedContent = it; navigate(AppRoute(AppPage.Import))
                                } else PlatformUnavailable()
                                AppPage.Import -> if (platformServices != null) ImportWorkspace(database, platformServices,
                                    onSaved = { id -> importedContent = null; refresh(); navigate(AppRoute(AppPage.Banks, id)) },
                                    initialContent = importedContent, aiProfileStore = aiProfileStore)
                                else TextImportWorkspace(catalog, onChooseImportFile) { refresh(); navigate(AppRoute(AppPage.Banks, it)) }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeWorkspace(database: QuizDatabase, revision: Int, onNavigate: (AppPage) -> Unit,
    onPractice: (String?) -> Unit, onReview: (StudyLaunch) -> Unit) {
    var retry by remember(database) { mutableIntStateOf(0) }
    val result by key(database, revision, retry) {
        produceState<Result<HomeSnapshot>?>(null) {
            value = try {
                Result.success(withContext(Dispatchers.IO) { loadHomeSnapshot(database) })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
    }
    val snapshot = result?.getOrNull()
    if (snapshot == null) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("今天，也拾起一点进步", style = MaterialTheme.typography.headlineMedium)
            if (result == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("正在读取学习概览…")
            } else {
                Text("学习概览读取失败，请重试。", color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { retry += 1 }) { Text("重新读取") }
            }
        }
        return
    }
    val banks = snapshot.banks
    val records = snapshot.records
    val smartReview = snapshot.smartReview
    val dueRefs = snapshot.dueRefs
    val now = System.currentTimeMillis()
    val todayKey = SimpleDateFormat("yyyy-MM-dd").format(Date(now))
    val todayCount = remember(snapshot, todayKey) { todayLearnedCount(records, now) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("今天，也拾起一点进步", style = MaterialTheme.typography.headlineMedium); Text("从一道题开始，把练习变成积累。", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${banks.size} 个题库 · ${snapshot.totalQuestionCount} 道题"); Text("${snapshot.wrongCount} 道待掌握错题")
                Text("${snapshot.favoriteCount} 道收藏"); Text("今日已学 $todayCount 题")
                if (smartReview) Text("今日待复习 ${dueRefs.size} 题")
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(onClick = { onPractice(records.firstOrNull()?.bankId ?: banks.firstOrNull()?.id) }, enabled = snapshot.totalQuestionCount > 0L) { Text("开始练习") }
                OutlinedButton(onClick = { onNavigate(AppPage.Exam) }, enabled = snapshot.totalQuestionCount > 0L) { Text("模拟考试") }
                OutlinedButton(onClick = { onNavigate(AppPage.Collections) }) { Text("复习错题") }
                if (smartReview) OutlinedButton(onClick = { onReview(StudyLaunch(dueRefs, "今日复习", source = "今日复习")) }, enabled = dueRefs.isNotEmpty()) { Text("今日复习") }
                OutlinedButton(onClick = { onNavigate(AppPage.Import) }) { Text("导入题库") }
            }
        } } }
        if (banks.isEmpty()) item { Text("还没有题库。可以粘贴文本，或从手机导出的 JSON/ZIP 备份开始。") }
        else {
            item { Text("最近题库", style = MaterialTheme.typography.titleLarge) }
            items(banks.take(5), key = { "bank:${it.id}" }) { bank -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
                Text(bank.name, style = MaterialTheme.typography.titleMedium); Text("${bank.groupName} · ${snapshot.questionCounts[bank.id] ?: 0L} 题")
                TextButton(onClick = { onPractice(bank.id) }) { Text("继续学习") }
            } } }
        }
        item { Text("最近学习", style = MaterialTheme.typography.titleLarge) }
        if (records.isEmpty()) item { Text("完成一次练习或考试后，这里会留下你的学习足迹。") }
        items(records.take(5), key = { "record:${it.id}" }) { record -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
            Text(record.title, style = MaterialTheme.typography.titleMedium)
            Text("${SimpleDateFormat("MM-dd HH:mm").format(Date(record.timestamp))} · ${record.total} 题 · 答对 ${record.correct} 题")
        } } }
        item { TextButton(onClick = { onNavigate(AppPage.Records) }) { Text("查看全部学习记录") } }
    }
}

@Composable
private fun PlatformUnavailable() { Text("当前宿主未提供文件与网络服务，请使用拾题桌面入口，或在手机原生设置中操作。") }

@Composable
private fun TextImportWorkspace(store: QuestionBankStore, choose: (() -> String?)?, onSaved: (String) -> Unit) {
    var name by remember { mutableStateOf("") }; var text by remember { mutableStateOf("") }
    var questions by remember { mutableStateOf<List<Question>?>(null) }; var notice by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("导入题库", style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(name, { name = it }, label = { Text("题库名称") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(text, { text = it; questions = null }, label = { Text("粘贴标准题库文本") }, minLines = 8, modifier = Modifier.fillMaxWidth())
        choose?.let { OutlinedButton(onClick = { runCatching { it() }.onSuccess { value -> if (value != null) { text = value; questions = null } }.onFailure { notice = "文件读取失败。" } }) { Text("选择文件") } }
        Button(onClick = { runCatching { QuizImportParser.parseStandardText(text).questions }.onSuccess { questions = it; notice = "共识别 ${it.size} 题，请核对后保存。" }.onFailure { notice = "解析失败，请检查格式。" } }, enabled = text.isNotBlank()) { Text("解析预览") }
        Text(notice)
        questions?.let { parsed ->
            Button(onClick = { runCatching { val id = UUID.randomUUID().toString(); store.replaceBank(id, name.trim(), "未分组", parsed); onSaved(id) }.onFailure { notice = "保存失败：${it.message.orEmpty()}" } }, enabled = name.isNotBlank() && parsed.isNotEmpty()) { Text("保存 ${parsed.size} 题") }
            parsed.take(30).forEach { Text("${it.number}. ${it.question}\n答案：${it.answer.joinToString("、")}") }
        }
    }
}
