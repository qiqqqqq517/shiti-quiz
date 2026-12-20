package com.shiti.quiz.compose.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.ui.LocalShitiMotionEnabled
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiMotionSpec
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.data.StudyStore

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppearanceSettings(store: StudyStore, revision: Int, onChange: (String, String) -> Unit) {
    val theme = remember(store, revision) { desktopThemeMode(store) }
    val accent = remember(store, revision) { store.setting("desktop_accent_color", "blue") }
    val questionSize = remember(store, revision) { store.setting("question_font_size_mode", "standard") }
    val optionSize = remember(store, revision) { store.setting("option_font_size_mode", "standard") }
    val motionEnabled = remember(store, revision) { store.setting("card_animation_enabled", "true") == "true" }
    val uiMotion = LocalShitiMotionEnabled.current

    ShitiCard {
        ShitiSectionHeader("外观与阅读", icon = ShitiIcons.DarkMode, subtitle = "字号设置用于练习、考试和题目阅读，并随完整备份保存。")
        AppearanceChoice("主题模式", theme, listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色")) { mode ->
            if (mode != "system") onChange("dark_theme_enabled", (mode == "dark").toString())
            onChange("desktop_theme_mode", mode)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("主题色", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val dark = com.shiti.quiz.compose.ui.shitiIsDarkTheme()
                val accents = listOf(
                    "blue" to "晴空蓝",
                    "green" to "青翠绿",
                    "purple" to "星夜紫",
                    "orange" to "暖阳橙"
                )
                accents.forEach { (value, label) ->
                    val swatch = desktopAccentSwatchColor(value, dark)
                    val selected = accent == value
                    FilterChip(
                        selected = selected,
                        onClick = { onChange("desktop_accent_color", value) },
                        leadingIcon = {
                            Surface(
                                shape = CircleShape,
                                color = swatch,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.size(16.dp)
                            ) {
                                AnimatedVisibility(
                                    visible = selected,
                                    enter = if (uiMotion) fadeIn(tween(ShitiMotionSpec.ColorMillis)) + scaleIn(tween(ShitiMotionSpec.ColorMillis), initialScale = 0.7f) else androidx.compose.animation.EnterTransition.None,
                                    exit = if (uiMotion) fadeOut(tween(ShitiMotionSpec.PageExitMillis)) + scaleOut(tween(ShitiMotionSpec.PageExitMillis), targetScale = 0.7f) else androidx.compose.animation.ExitTransition.None
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.background(swatch)) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = if (dark) Color(0xFF17233A) else Color.White,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                }
                            }
                        },
                        label = { Text(label) }
                    )
                }
            }
        }
        val sizes = listOf("small" to "小", "standard" to "标准", "large" to "大")
        AppearanceChoice("题干字号", questionSize, sizes) { onChange("question_font_size_mode", it) }
        AppearanceChoice("选项字号", optionSize, sizes) { onChange("option_font_size_mode", it) }
        PreferenceSwitch(
            title = "界面动态效果",
            detail = "包含页面切换过渡、展开收起和交互微动效；设备卡顿或偏好静态显示时可关闭。",
            enabled = motionEnabled
        ) { onChange("card_animation_enabled", it.toString()) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceChoice(title: String, selected: String, choices: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            choices.forEach { (value, label) ->
                val isSelected = selected == value
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(value) },
                    leadingIcon = if (isSelected) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                    label = { Text(label) }
                )
            }
        }
    }
}
