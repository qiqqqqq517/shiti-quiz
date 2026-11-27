package com.shiti.quiz.ui.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.graphics.vector.ImageVector

internal enum class MainTab(
    val title: String,
    val icon: ImageVector,
    val showInBottomBar: Boolean = false
) {
    Study("刷题", Icons.Rounded.Dashboard, showInBottomBar = true),
    BankList("题库", Icons.Rounded.Dashboard, showInBottomBar = true),
    Review("复习", Icons.Rounded.School, showInBottomBar = true),
    Me("我的", Icons.Rounded.Settings, showInBottomBar = true),
    Practice("练习", Icons.Rounded.School),
    Import("导入", Icons.Rounded.ImportExport),
    Exam("考试", Icons.Rounded.School),
    QuestionSearch("题目搜索", Icons.Rounded.Search),
    BankDetail("题库详情", Icons.Rounded.Dashboard),
    BankReview("题库核对", Icons.Rounded.Dashboard),
    WrongBook("错题本", Icons.Rounded.School),
    Favorites("收藏夹", Icons.Rounded.School),
    Records("记录", Icons.Rounded.Dashboard),
    RecordDetail("记录详情", Icons.Rounded.Dashboard),
    AppearancePreference("外观偏好", Icons.Rounded.Settings),
    PracticePreference("刷题偏好", Icons.Rounded.School),
    PracticeQuickEdit("快速编辑", Icons.Rounded.School),
    WrongBookPreference("错题本设置", Icons.Rounded.School),
    AiSettings("AI 设置", Icons.Rounded.Settings),
    DocumentRecognition("文档识别", Icons.Rounded.ImportExport),
    DataManagement("数据管理", Icons.Rounded.Settings),
    CloudBackup("云端备份", Icons.Rounded.ImportExport),
    StandardFormat("标准格式", Icons.Rounded.ImportExport),
    About("关于", Icons.Rounded.Settings)
}

private val legacyTabNames = mapOf("Home" to MainTab.Study)

private fun decodeTabName(name: String): MainTab? =
    legacyTabNames[name] ?: MainTab.entries.firstOrNull { it.name == name }

internal val MainTabSaver: Saver<MainTab, String> = Saver(
    save = { tab -> tab.name },
    restore = { name -> decodeTabName(name) ?: MainTab.Study }
)

/** 底栏「复习」承载的三个既有页签，顺序即界面顺序。 */
internal enum class ReviewHubSection(val title: String) {
    WrongBook("错题本"),
    Favorites("收藏夹"),
    Records("学习记录")
}

internal fun MainTab.fallbackBackTarget(): MainTab? = when (this) {
    MainTab.Study,
    MainTab.BankList,
    MainTab.Review,
    MainTab.Me -> null

    MainTab.Practice,
    MainTab.Exam -> MainTab.Study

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
