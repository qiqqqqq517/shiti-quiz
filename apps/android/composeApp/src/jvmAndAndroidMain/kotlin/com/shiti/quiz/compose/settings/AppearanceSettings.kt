package com.shiti.quiz.compose.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shiti.quiz.data.StudyStore

@Composable
internal fun AppearanceSettings(store: StudyStore, revision: Int, onChange: (String, String) -> Unit) {
    val theme = remember(store, revision) { desktopThemeMode(store) }
    val accent = remember(store, revision) { store.setting("desktop_accent_color", "blue") }
    val questionSize = remember(store, revision) { store.setting("question_font_size_mode", "standard") }
    val optionSize = remember(store, revision) { store.setting("option_font_size_mode", "standard") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("外观与阅读", style = MaterialTheme.typography.titleLarge)
            AppearanceChoice("主题", theme, listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色")) { mode ->
                if (mode != "system") onChange("dark_theme_enabled", (mode == "dark").toString())
                onChange("desktop_theme_mode", mode)
            }
            AppearanceChoice("主题色", accent, listOf("blue" to "蓝色", "green" to "绿色", "purple" to "紫色", "orange" to "橙色")) {
                onChange("desktop_accent_color", it)
            }
            val sizes = listOf("small" to "小", "standard" to "标准", "large" to "大")
            AppearanceChoice("题干字号", questionSize, sizes) { onChange("question_font_size_mode", it) }
            AppearanceChoice("选项字号", optionSize, sizes) { onChange("option_font_size_mode", it) }
            Text("字号设置用于练习、考试和题目阅读。设置会随完整备份保存。", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceChoice(title: String, selected: String, choices: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            choices.forEach { (value, label) -> FilterChip(selected == value, onClick = { onSelect(value) }, label = { Text(label) }) }
        }
    }
}
