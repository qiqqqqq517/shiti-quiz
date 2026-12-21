package com.shiti.quiz.ui.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.graphics.vector.ImageVector

internal enum class MainTab(
    val title: String,
    val icon: ImageVector,
    val showInBottomBar: Boolean = false
) {
    Home("刷题", Icons.Rounded.Home, showInBottomBar = true),
    BankList("题库", Icons.AutoMirrored.Rounded.LibraryBooks, showInBottomBar = true),
    Review("复习", Icons.Rounded.AutoStories, showInBottomBar = true),
    Me("我的", Icons.Rounded.Person, showInBottomBar = true),
    Practice("练习", Icons.Rounded.School),
    Import("导入", Icons.Rounded.FileUpload),
    Exam("考试", Icons.Rounded.Timer),
    QuestionSearch("题目搜索", Icons.Rounded.Search),
    BankDetail("题库详情", Icons.AutoMirrored.Rounded.LibraryBooks),
    BankReview("题库核对", Icons.AutoMirrored.Rounded.FactCheck),
    WrongBook("错题本", Icons.Rounded.Bookmarks),
    Favorites("收藏夹", Icons.Rounded.Star),
    Records("记录", Icons.Rounded.History),
    RecordDetail("记录详情", Icons.Rounded.History),
    AppearancePreference("外观偏好", Icons.Rounded.Palette),
    PracticePreference("刷题偏好", Icons.Rounded.Tune),
    PracticeQuickEdit("快速编辑", Icons.Rounded.EditNote),
    WrongBookPreference("错题本设置", Icons.Rounded.Bookmarks),
    AiSettings("AI 设置", Icons.Rounded.AutoAwesome),
    DocumentRecognition("文档识别", Icons.Rounded.DocumentScanner),
    DataManagement("数据管理", Icons.Rounded.Storage),
    CloudBackup("云端备份", Icons.Rounded.CloudSync),
    StandardFormat("标准格式", Icons.AutoMirrored.Rounded.Article),
    About("关于", Icons.Rounded.Info)
}

private val legacyTabNames = mapOf("Study" to MainTab.Home)

private fun decodeTabName(name: String): MainTab? =
    legacyTabNames[name] ?: MainTab.entries.firstOrNull { it.name == name }

internal val MainTabSaver: Saver<MainTab, String> = Saver(
    save = { tab -> tab.name },
    restore = { name -> decodeTabName(name) ?: MainTab.Home }
)

/** 底栏「复习」承载的三个既有页签，顺序即界面顺序。 */
internal enum class ReviewHubSection(val title: String) {
    WrongBook("错题本"),
    Favorites("收藏夹"),
    Records("学习记录")
}

internal fun MainTab.fallbackBackTarget(): MainTab? = when (this) {
    MainTab.Home,
    MainTab.BankList,
    MainTab.Review,
    MainTab.Me -> null

    MainTab.Practice,
    MainTab.Exam -> MainTab.Home

    MainTab.WrongBook,
    MainTab.Favorites,
    MainTab.Records -> MainTab.Review

    MainTab.Import -> MainTab.BankList
    MainTab.QuestionSearch,
    MainTab.BankDetail -> MainTab.BankList
    MainTab.BankReview -> MainTab.BankDetail
    MainTab.RecordDetail -> MainTab.Review
    MainTab.PracticeQuickEdit -> MainTab.Practice
    MainTab.CloudBackup -> MainTab.DataManagement
    MainTab.AppearancePreference,
    MainTab.PracticePreference,
    MainTab.WrongBookPreference,
    MainTab.AiSettings,
    MainTab.DocumentRecognition,
    MainTab.DataManagement,
    MainTab.StandardFormat,
    MainTab.About -> MainTab.Me
}

internal data class AppRouteSnapshot(
    val tab: MainTab,
    val bankId: String? = null,
    val recordId: String? = null
)

private const val ROUTE_PART_SEPARATOR = "\u001F"

internal fun AppRouteSnapshot.encode(): String = listOf(
    tab.name,
    bankId.orEmpty(),
    recordId.orEmpty()
).joinToString(ROUTE_PART_SEPARATOR)

internal fun decodeRouteSnapshot(value: String): AppRouteSnapshot? {
    val parts = value.split(ROUTE_PART_SEPARATOR, limit = 3)
    val tab = parts.firstOrNull()?.let(::decodeTabName) ?: return null
    return AppRouteSnapshot(
        tab = tab,
        bankId = parts.getOrNull(1)?.takeIf { it.isNotEmpty() },
        recordId = parts.getOrNull(2)?.takeIf { it.isNotEmpty() }
    )
}
