package com.shiti.quiz.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shiti.quiz.application.GetStudyRecord
import com.shiti.quiz.application.SubmitExam
import com.shiti.quiz.ai.*
import com.shiti.quiz.compose.catalog.CatalogWorkspace
import com.shiti.quiz.compose.collections.CollectionsWorkspace
import com.shiti.quiz.compose.home.HomeSnapshot
import com.shiti.quiz.compose.home.loadHomeSnapshot
import com.shiti.quiz.compose.home.todayLearnedCount
import com.shiti.quiz.compose.importer.ImportWorkspace
import com.shiti.quiz.compose.importer.ImportWorkspaceState
import com.shiti.quiz.compose.importer.ImportedContent
import com.shiti.quiz.compose.media.QuestionMedia
import com.shiti.quiz.compose.platform.*
import com.shiti.quiz.compose.records.RecordsWorkspace
import com.shiti.quiz.compose.settings.SettingsWorkspace
import com.shiti.quiz.compose.settings.desktopColorScheme
import com.shiti.quiz.compose.settings.desktopShapes
import com.shiti.quiz.compose.settings.desktopThemeMode
import com.shiti.quiz.compose.settings.desktopTypography
import com.shiti.quiz.compose.study.SharedStudyPage
import com.shiti.quiz.compose.study.StudyLaunch
import com.shiti.quiz.compose.study.PracticeContinuation
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiDesktopMaxWidth
import com.shiti.quiz.compose.ui.ShitiEmptyState
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiLazyPage
import com.shiti.quiz.compose.ui.ShitiMetricCard
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiPageHeader
import com.shiti.quiz.compose.ui.ShitiScrollablePage
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.data.*
import com.shiti.quiz.core.study.StudyRecordSummary
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.parser.QuizImportParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.UUID

private enum class NavSection(val title: String) {
    STUDY("刷题"),
    LIBRARY("题库"),
    REVIEW("复习"),
    SYSTEM("我的")
}

private enum class AppPage(val title: String, val section: NavSection) {
    Home("刷题首页", NavSection.STUDY),
    Practice("按范围练", NavSection.STUDY),
    Exam("模拟考试", NavSection.STUDY),
    Collections("错题本", NavSection.REVIEW),
    Records("学习记录", NavSection.REVIEW),
    Banks("题库管理", NavSection.LIBRARY),
    Search("搜索题目", NavSection.LIBRARY),
    Import("导入题库", NavSection.LIBRARY),
    Document("文档识别", NavSection.LIBRARY),
    Cloud("云端备份", NavSection.SYSTEM),
    Settings("设置与本地备份", NavSection.SYSTEM),
    Format("标准格式", NavSection.SYSTEM),
    About("关于", NavSection.SYSTEM)
}

private fun AppPage.icon(): ImageVector = when (this) {
    AppPage.Home -> Icons.Rounded.Home
    AppPage.Practice -> ShitiIcons.School
    AppPage.Exam -> ShitiIcons.Timer
    AppPage.Collections -> ShitiIcons.Bookmark
    AppPage.Records -> ShitiIcons.History
    AppPage.Banks -> ShitiIcons.LibraryBooks
    AppPage.Search -> Icons.Rounded.Search
    AppPage.Import -> ShitiIcons.ImportExport
    AppPage.Document -> ShitiIcons.DocumentScan
    AppPage.Cloud -> ShitiIcons.CloudUpload
    AppPage.Settings -> Icons.Rounded.Settings
    AppPage.Format -> ShitiIcons.Article
    AppPage.About -> Icons.Rounded.Info
}

private data class AppRoute(val page: AppPage, val bankId: String? = null, val launch: StudyLaunch? = null,
    val unlimitedRandom: Boolean = false, val continuation: PracticeContinuation? = null)
private val defaultAiFeatureService: AiFeatureService = DefaultAiFeatureService()

@Composable
public fun ShitiSharedApp(
    database: QuizDatabase,
    getStudyRecord: GetStudyRecord? = null,
    onChooseImportFile: (() -> String?)? = null,
    aiProfileStore: AiProfileStore? = null,
    aiService: AiFeatureService = defaultAiFeatureService,
    platformServices: PlatformServices? = null,
    onSessionStateChanged: (Boolean) -> Unit = {},
    sessionCloseRequest: Int = 0,
    onSessionCloseCompleted: () -> Unit = {},
    appVersion: String = "0.9.22"
) {
    val catalog = remember(database) { QuestionBankStore(database) }
    val study = remember(database) { StudyStore(database) }
    val examSubmitter = remember(database) { SubmitExam(SqlStudyRepository(database)) }
    val recordReader = getStudyRecord ?: remember(database) { SqlStudyQueries(database).getStudyRecord }
    var revision by remember { mutableIntStateOf(0) }
    var route by remember { mutableStateOf(AppRoute(AppPage.Home)) }
    val history = remember { mutableStateListOf<AppRoute>() }
    var activeSession by remember { mutableStateOf(false) }
    var pendingRoute by remember { mutableStateOf<AppRoute?>(null) }
    var pendingBack by remember { mutableStateOf(false) }
    var sessionExitRequest by remember { mutableIntStateOf(0) }
    var pendingNavigation by remember { mutableStateOf<AppRoute?>(null) }
    var closingApplication by remember { mutableStateOf(false) }
    var importedContent by remember { mutableStateOf<ImportedContent?>(null) }
    val importState = remember(database) { ImportWorkspaceState() }
    LaunchedEffect(activeSession) { onSessionStateChanged(activeSession) }
    val refresh = { revision += 1 }
    val banks = remember(database, revision) { catalog.banks() }
    val theme = remember(revision) { desktopThemeMode(study) }
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val accent = remember(revision) { study.setting("desktop_accent_color", "blue") }
    val typography = remember(revision) {
        val base = desktopTypography()
        val stem = when (study.setting("question_font_size_mode", "standard")) { "small" -> 18; "large" -> 26; else -> 22 }
        val option = when (study.setting("option_font_size_mode", "standard")) { "small" -> 14; "large" -> 19; else -> 16 }
        base.copy(
            titleLarge = base.titleLarge.copy(fontSize = stem.sp, lineHeight = (stem + if (stem == 26) 8 else 7).sp),
            bodyLarge = base.bodyLarge.copy(fontSize = option.sp, lineHeight = (option + if (option == 19) 6 else 5).sp)
        )
    }
    fun applyRoute(target: AppRoute, back: Boolean = false) {
        if (target == route) return
        if (back) { if (history.isNotEmpty()) history.removeAt(history.lastIndex) } else history.add(route)
        activeSession = false
        route = target
    }
    fun navigate(target: AppRoute, back: Boolean = false) {
        if (target == route) return
        closingApplication = false
        if (activeSession) { pendingRoute = target; pendingBack = back } else applyRoute(target, back)
    }
    fun practice(bankId: String? = null, launch: StudyLaunch? = null) = navigate(AppRoute(AppPage.Practice, bankId, launch))
    LaunchedEffect(sessionCloseRequest) {
        if (sessionCloseRequest > 0) {
            closingApplication = true
            if (activeSession) sessionExitRequest++ else onSessionCloseCompleted()
        }
    }
    fun toggleDarkMode() {
        val nextMode = if (dark) "light" else "dark"
        runCatching {
            study.setSetting("dark_theme_enabled", (!dark).toString())
            study.setSetting("desktop_theme_mode", nextMode)
            refresh()
        }
    }

    MaterialTheme(colorScheme = desktopColorScheme(dark, accent), typography = typography, shapes = desktopShapes()) {
        platformServices?.let { PlatformAutoBackup(database, it) }
        if (pendingRoute != null) AlertDialog(
            onDismissRequest = { pendingRoute = null },
            title = { Text("离开本次学习？") },
            text = { Text("当前学习尚未完成。已保存的答题结果和顺序进度会保留，未交卷的考试和当前草稿将放弃。可返回作答后点击完成或交卷保存记录。") },
            confirmButton = {
                TextButton(onClick = {
                    pendingNavigation = pendingRoute
                    pendingRoute = null
                    if (activeSession) sessionExitRequest++
                    else pendingNavigation?.let { pendingNavigation = null; applyRoute(it, pendingBack) }
                }) {
                    Text("放弃并离开", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { pendingRoute = null }) { Text("继续作答") } }
        )
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                val compact = maxWidth < 780.dp
                Row(Modifier.fillMaxSize()) {
                    if (!compact) {
                        DesktopNavigationSidebar(
                            currentPage = route.page,
                            bankCount = banks.size,
                            dark = dark,
                            appVersion = appVersion,
                            onSelectPage = { navigate(AppRoute(it)) },
                            onToggleTheme = ::toggleDarkMode
                        )
                        VerticalDivider(
                            modifier = Modifier.fillMaxHeight(),
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                        )
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        if (compact) {
                            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AppPage.entries.forEach { page ->
                                        val selected = route.page == page
                                        FilterChip(
                                            selected = selected,
                                            onClick = { navigate(AppRoute(page)) },
                                            leadingIcon = {
                                                Icon(page.icon(), contentDescription = null, modifier = Modifier.size(16.dp))
                                            },
                                            label = { Text(page.title, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        }
                        DesktopTopBreadcrumbBar(
                            currentPage = route.page,
                            canGoBack = history.isNotEmpty(),
                            dark = dark,
                            compact = compact,
                            onBack = { if (history.isNotEmpty()) navigate(history.last(), back = true) },
                            onGoHome = { navigate(AppRoute(AppPage.Home)) },
                            onToggleTheme = ::toggleDarkMode
                        )
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            key(route) {
                                when (route.page) {
                                    AppPage.Home -> HomeWorkspace(database, revision, { navigate(AppRoute(it)) }, { practice(it) }, { practice(launch = it) },
                                        onRandomPractice = { navigate(AppRoute(AppPage.Practice, unlimitedRandom = true)) },
                                        onContinue = { navigate(AppRoute(AppPage.Practice, continuation = it)) })
                                    AppPage.Banks, AppPage.Search -> CatalogWorkspace(
                                        database, revision, platformServices, aiProfileStore, aiService,
                                        searchMode = route.page == AppPage.Search, initialBankId = route.bankId,
                                        onChanged = refresh, onImport = { navigate(AppRoute(AppPage.Import)) },
                                        onPractice = { practice(it) }, onExam = { navigate(AppRoute(AppPage.Exam, it)) }
                                    )
                                    AppPage.Practice, AppPage.Exam -> SharedStudyPage(
                                        catalog, study, examSubmitter, route.bankId,
                                        exam = route.page == AppPage.Exam, launch = route.launch, aiProfileStore = aiProfileStore, aiService = aiService,
                                        unlimitedRandom = route.unlimitedRandom, continuation = route.continuation,
                                        dataRevision = revision, onDataChanged = refresh, onSessionStateChanged = { activeSession = it },
                                        sessionCloseRequest = sessionExitRequest,
                                        onSessionCloseCompleted = {
                                            if (closingApplication) onSessionCloseCompleted()
                                            else pendingNavigation?.let { target -> pendingNavigation = null; applyRoute(target, pendingBack) }
                                        },
                                        questionMedia = { question, save -> QuestionMedia(question, platformServices, onSave = save) }
                                    )
                                    AppPage.Collections -> CollectionsWorkspace(database, revision, onStudy = { practice(launch = it) }, onChanged = refresh, platform = platformServices)
                                    AppPage.Records -> RecordsWorkspace(study, catalog, revision, onStudy = { practice(launch = it) }, onChanged = refresh, queries = recordReader, platform = platformServices)
                                    AppPage.Settings -> SettingsWorkspace(database, platformServices, aiProfileStore, aiService, revision, refresh)
                                    AppPage.Cloud -> if (platformServices != null) CloudWorkspace(database, platformServices, refresh) else PlatformUnavailable()
                                    AppPage.Document -> if (platformServices != null) DocumentWorkspace(platformServices) {
                                        importedContent = it; navigate(AppRoute(AppPage.Import))
                                    } else PlatformUnavailable()
                                    AppPage.Import -> if (platformServices != null) ImportWorkspace(
                                        database, catalog, platformServices,
                                        state = importState,
                                        onSaved = { id -> refresh(); navigate(AppRoute(AppPage.Banks, id)) },
                                        initialContent = importedContent,
                                        onInitialContentConsumed = { importedContent = null },
                                        aiProfileStore = aiProfileStore,
                                        aiService = aiService,
                                        aiBatchSize = study.setting("ai_max_questions", "5").toIntOrNull()?.coerceIn(1, 10) ?: 5
                                    ) else TextImportWorkspace(catalog, onChooseImportFile) { refresh(); navigate(AppRoute(AppPage.Banks, it)) }
                                    AppPage.Format -> StandardFormatWorkspace()
                                    AppPage.About -> AboutWorkspace(appVersion)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopNavigationSidebar(
    currentPage: AppPage,
    bankCount: Int,
    dark: Boolean,
    appVersion: String,
    onSelectPage: (AppPage) -> Unit,
    onToggleTheme: () -> Unit
) {
    Surface(
        modifier = Modifier.width(236.dp).fillMaxHeight(),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ShitiIcons.School,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("拾题", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        ShitiStatusBadge("v$appVersion", ShitiTone.Primary)
                    }
                    Text(
                        text = "让每一次练习都有积累",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                NavSection.entries.forEachIndexed { sectionIndex, section ->
                    if (sectionIndex > 0) Spacer(Modifier.height(10.dp))
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                    AppPage.entries.filter { it.section == section }.forEach { page ->
                        val selected = currentPage == page
                        NavigationDrawerItem(
                            icon = { Icon(page.icon(), contentDescription = null, modifier = Modifier.size(18.dp)) },
                            label = { Text(page.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            selected = selected,
                            onClick = { onSelectPage(page) },
                            shape = RoundedCornerShape(14.dp),
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier.fillMaxWidth().height(42.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "$bankCount 个本地题库",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (dark) "深色外观" else "浅色外观",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onToggleTheme, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (dark) ShitiIcons.LightMode else ShitiIcons.DarkMode,
                            contentDescription = if (dark) "切换浅色模式" else "切换深色模式",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopTopBreadcrumbBar(
    currentPage: AppPage,
    canGoBack: Boolean,
    dark: Boolean,
    compact: Boolean,
    onBack: () -> Unit,
    onGoHome: () -> Unit,
    onToggleTheme: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.5f)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canGoBack) {
                    TextButton(
                        onClick = onBack,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("返回")
                    }
                }
                Text(
                    text = if (currentPage == AppPage.Home) "首页概览" else "拾题  /  ${currentPage.section.title}  /  ${currentPage.title}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (currentPage != AppPage.Home) {
                    TextButton(
                        onClick = onGoHome,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("首页")
                    }
                }
                if (compact) {
                    IconButton(onClick = onToggleTheme, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (dark) ShitiIcons.LightMode else ShitiIcons.DarkMode,
                            contentDescription = if (dark) "切换浅色模式" else "切换深色模式",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeWorkspace(
    database: QuizDatabase,
    revision: Int,
    onNavigate: (AppPage) -> Unit,
    onPractice: (String?) -> Unit,
    onReview: (StudyLaunch) -> Unit,
    onRandomPractice: () -> Unit,
    onContinue: (PracticeContinuation) -> Unit
) {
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
        ShitiScrollablePage {
            ShitiPageHeader(kicker = "Home", title = "今天，也拾起一点进步", subtitle = "从一道题开始，把练习变成积累。")
            ShitiCard {
                if (result == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("正在读取学习概览…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    ShitiNoticeBanner("学习概览读取失败，请重试。", ShitiTone.Error)
                    OutlinedButton(onClick = { retry += 1 }) { Text("重新读取") }
                }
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
    val defaultPracticeBankId = records.firstOrNull()?.bankId ?: banks.firstOrNull()?.id

    ShitiLazyPage {
        item {
            ShitiCard(tone = ShitiTone.Primary, contentPadding = 22.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "WELCOME BACK",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "今天，也拾起一点进步",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "从一道题开始，把练习变成积累。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRandomPractice,
                        enabled = snapshot.totalQuestionCount > 0L
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("直接开始")
                    }
                    snapshot.resumableProgress?.let { saved ->
                        FilledTonalButton(onClick = { onContinue(saved) }) { Text("继续上次") }
                    }
                    OutlinedButton(onClick = { onPractice(defaultPracticeBankId) }, enabled = snapshot.totalQuestionCount > 0L) {
                        Text("按范围练")
                    }
                    FilledTonalButton(
                        onClick = { onNavigate(AppPage.Exam) },
                        enabled = snapshot.totalQuestionCount > 0L
                    ) {
                        Icon(ShitiIcons.Timer, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("模拟考试")
                    }
                    if (smartReview) {
                        FilledTonalButton(
                            onClick = { onReview(StudyLaunch(dueRefs, "今日复习", source = "今日复习")) },
                            enabled = dueRefs.isNotEmpty()
                        ) {
                            Icon(ShitiIcons.Sparkles, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("今日复习 · ${dueRefs.size}")
                        }
                    }
                    OutlinedButton(onClick = { onNavigate(AppPage.Import) }) {
                        Icon(ShitiIcons.ImportExport, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("导入题库")
                    }
                }
            }
        }

        item {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val twoColumns = maxWidth < 720.dp
                if (twoColumns) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ShitiMetricCard(
                                label = "本地题库",
                                value = "${banks.size} 个",
                                detail = "共 ${snapshot.totalQuestionCount} 道题",
                                icon = ShitiIcons.LibraryBooks,
                                tone = ShitiTone.Primary,
                                modifier = Modifier.weight(1f),
                                onClick = { onNavigate(AppPage.Banks) }
                            )
                            ShitiMetricCard(
                                label = "待掌握错题",
                                value = "${snapshot.wrongCount} 题",
                                detail = "进入错题本复习",
                                icon = Icons.Rounded.Warning,
                                tone = if (snapshot.wrongCount > 0) ShitiTone.Warning else ShitiTone.Neutral,
                                modifier = Modifier.weight(1f),
                                onClick = { onNavigate(AppPage.Collections) }
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ShitiMetricCard(
                                label = "重点收藏",
                                value = "${snapshot.favoriteCount} 题",
                                detail = "集中巩固重点题",
                                icon = Icons.Rounded.Star,
                                tone = ShitiTone.Primary,
                                modifier = Modifier.weight(1f),
                                onClick = { onNavigate(AppPage.Collections) }
                            )
                            ShitiMetricCard(
                                label = "今日已学",
                                value = "$todayCount 题",
                                detail = if (smartReview) "今日待复习 ${dueRefs.size} 题" else "共 ${records.size} 条学习记录",
                                icon = ShitiIcons.History,
                                tone = ShitiTone.Success,
                                modifier = Modifier.weight(1f),
                                onClick = { onNavigate(AppPage.Records) }
                            )
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ShitiMetricCard(
                            label = "本地题库",
                            value = "${banks.size} 个",
                            detail = "共 ${snapshot.totalQuestionCount} 道题",
                            icon = ShitiIcons.LibraryBooks,
                            tone = ShitiTone.Primary,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(AppPage.Banks) }
                        )
                        ShitiMetricCard(
                            label = "待掌握错题",
                            value = "${snapshot.wrongCount} 题",
                            detail = "进入错题本复习",
                            icon = Icons.Rounded.Warning,
                            tone = if (snapshot.wrongCount > 0) ShitiTone.Warning else ShitiTone.Neutral,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(AppPage.Collections) }
                        )
                        ShitiMetricCard(
                            label = "重点收藏",
                            value = "${snapshot.favoriteCount} 题",
                            detail = "集中巩固重点题",
                            icon = Icons.Rounded.Star,
                            tone = ShitiTone.Primary,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(AppPage.Collections) }
                        )
                        ShitiMetricCard(
                            label = "今日已学",
                            value = "$todayCount 题",
                            detail = if (smartReview) "今日待复习 ${dueRefs.size} 题" else "共 ${records.size} 条学习记录",
                            icon = ShitiIcons.History,
                            tone = ShitiTone.Success,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(AppPage.Records) }
                        )
                    }
                }
            }
        }

        item {
            ShitiCard(contentPadding = 16.dp) {
                ShitiSectionHeader(title = "快捷入口", icon = ShitiIcons.Tune)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeQuickActionChip("复习错题", ShitiIcons.Bookmark) { onNavigate(AppPage.Collections) }
                    HomeQuickActionChip("搜索题目", Icons.Rounded.Search) { onNavigate(AppPage.Search) }
                    HomeQuickActionChip("文档识别", ShitiIcons.DocumentScan) { onNavigate(AppPage.Document) }
                    HomeQuickActionChip("云端备份", ShitiIcons.CloudUpload) { onNavigate(AppPage.Cloud) }
                    HomeQuickActionChip("设置与备份", Icons.Rounded.Settings) { onNavigate(AppPage.Settings) }
                }
            }
        }

        item {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val sideBySide = maxWidth >= 740.dp
                if (sideBySide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        RecentBanksCard(banks, snapshot.questionCounts, onNavigate, onPractice, Modifier.weight(1f))
                        RecentRecordsCard(records, onNavigate, Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        RecentBanksCard(banks, snapshot.questionCounts, onNavigate, onPractice, Modifier.fillMaxWidth())
                        RecentRecordsCard(records, onNavigate, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeQuickActionChip(label: String, icon: ImageVector, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun RecentBanksCard(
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
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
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
private fun RecentRecordsCard(
    records: List<StudyRecordSummary>,
    onNavigate: (AppPage) -> Unit,
    modifier: Modifier = Modifier
) {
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
                                text = "${SimpleDateFormat("MM-dd HH:mm").format(Date(record.timestamp))} · ${record.total} 题 · 答对 ${record.correct} 题",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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

@Composable
private fun PlatformUnavailable() {
    ShitiScrollablePage {
        ShitiEmptyState(
            icon = Icons.Rounded.Info,
            title = "当前宿主暂不支持该能力",
            message = "当前宿主未提供文件与网络服务，请使用拾题桌面入口，或在手机原生设置中操作。"
        )
    }
}

@Composable
private fun AboutWorkspace(appVersion: String) {
    ShitiScrollablePage {
        ShitiPageHeader(
            kicker = "About",
            title = "关于拾题",
            subtitle = "本地优先的题库练习工具：导入、核对、练习、考试、错题复习与备份都在一台设备上完成。"
        )
        ShitiCard {
            ShitiSectionHeader("Windows 桌面端", icon = ShitiIcons.School, subtitle = "版本 $appVersion")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShitiStatusBadge("Kotlin Multiplatform", ShitiTone.Primary)
                ShitiStatusBadge("本地 SQLite 存储", ShitiTone.Success)
            }
            Text(
                text = "题库、错题、收藏、学习记录与 Android 原生版共用同一套 JSON / ZIP 备份格式，可通过本机文件或 WebDAV 跨端互通。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ShitiCard {
            ShitiSectionHeader("数据与隐私说明", icon = Icons.Rounded.Info)
            Text(
                text = "默认只写入本机应用数据目录。只有在你主动配置并触发时，才会连接 AI 接口、MinerU 文档识别或 WebDAV 云端备份。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ShitiNoticeBanner(
                text = "重要题库建议定期在“设置与本地备份”导出 ZIP，或配置 WebDAV 云端备份。",
                tone = ShitiTone.Primary
            )
        }
    }
}

@Composable
private fun StandardFormatWorkspace() {
    val sample = """
        1. 以下哪项属于标准题库格式？
        A. 选项一
        B. 选项二
        C. 选项三
        D. 选项四
        【答案】B
        【解析】题号、题干、选项、答案和解析各占一行或独立段落即可。

        2. 判断题：拾题支持双文件导入。
        【答案】正确

        3. 填空题：中国的首都是____。
        【答案】北京
    """.trimIndent()
    ShitiScrollablePage {
        ShitiPageHeader(
            kicker = "Format",
            title = "标准格式",
            subtitle = "导入解析器按题号识别新题，按 A. / B. 等标记识别选项，并读取【答案】【解析】段落。"
        )
        ShitiCard {
            ShitiSectionHeader("标准文本示例", icon = ShitiIcons.Article, subtitle = "可直接复制并按需修改")
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                SelectionContainer {
                    Text(
                        text = sample,
                        modifier = Modifier.padding(16.dp),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
        ShitiCard {
            ShitiSectionHeader("导入与解析提示", icon = Icons.Rounded.Info)
            val tips = listOf(
                "题目文件与答案文件分开时，可在导入页使用“选择答案文件”，按题号或顺序合并。",
                "多空填空题的多个空用分号分隔；每个空的备选答案用 | 分隔。",
                "DOCX / XLSX 中的图片会以 [[SHITI_IMAGE:img_0001]] 标记保留，核对页可检查绑定结果。",
                "解析分步编号（如“1. 先…… 2. 再……”）会尽量保留在当前题的解析中。"
            )
            tips.forEach { tip ->
                ShitiSubCard(contentPadding = 12.dp) {
                    Text(tip, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun TextImportWorkspace(store: QuestionBankStore, choose: (() -> String?)?, onSaved: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var questions by remember { mutableStateOf<List<Question>?>(null) }
    var notice by remember { mutableStateOf("") }
    ShitiScrollablePage {
        ShitiPageHeader(kicker = "Import", title = "导入题库", subtitle = "粘贴标准格式文本或选择本地文件快速解析。")
        ShitiCard {
            OutlinedTextField(name, { name = it }, label = { Text("题库名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(text, { text = it; questions = null }, label = { Text("粘贴标准题库文本") }, minLines = 8, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choose?.let {
                    OutlinedButton(onClick = {
                        runCatching { it() }
                            .onSuccess { value -> if (value != null) { text = value; questions = null } }
                            .onFailure { notice = "文件读取失败。" }
                    }) { Text("选择文件") }
                }
                Button(onClick = {
                    runCatching { QuizImportParser.parseStandardText(text).questions }
                        .onSuccess { questions = it; notice = "共识别 ${it.size} 题，请核对后保存。" }
                        .onFailure { notice = "解析失败，请检查格式。" }
                }, enabled = text.isNotBlank()) { Text("解析预览") }
            }
            if (notice.isNotBlank()) ShitiNoticeBanner(notice, if (notice.contains("失败")) ShitiTone.Error else ShitiTone.Primary)
        }
        questions?.let { parsed ->
            ShitiCard {
                ShitiSectionHeader("预览与保存", subtitle = "显示前 30 题") {
                    Button(
                        onClick = {
                            runCatching {
                                val id = UUID.randomUUID().toString()
                                require(store.banks().none { it.name.trim() == name.trim() && it.groupName.trim() == "未分组" }) {
                                    "同一分组中已有同名题库，请修改题库名称。"
                                }
                                store.replaceBank(id, name.trim(), "未分组", parsed)
                                onSaved(id)
                            }.onFailure { notice = "保存失败：${it.message.orEmpty()}" }
                        },
                        enabled = name.isNotBlank() && parsed.isNotEmpty()
                    ) { Text("保存 ${parsed.size} 题") }
                }
                parsed.take(30).forEach {
                    ShitiSubCard(contentPadding = 12.dp) {
                        Text("${it.number}. ${it.question}", style = MaterialTheme.typography.titleSmall)
                        Text("答案：${it.answer.joinToString("、")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
