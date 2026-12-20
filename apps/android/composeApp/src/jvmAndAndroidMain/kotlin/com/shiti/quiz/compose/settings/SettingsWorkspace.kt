package com.shiti.quiz.compose.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import com.shiti.quiz.compose.ui.ShitiButton as Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ai.AiFeatureService
import com.shiti.quiz.ai.AiProfileStore
import com.shiti.quiz.compose.ai.AiSettingsPanel
import com.shiti.quiz.compose.platform.PlatformServices
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiPageHeader
import com.shiti.quiz.compose.ui.ShitiScrollablePage
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiTextFieldShape
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.compose.ui.shitiAnimatedColor
import com.shiti.quiz.compose.ui.shitiHandCursor
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyStore

private data class LearningPreference(
    val key: String,
    val title: String,
    val detail: String,
    val group: String,
    val default: Boolean = false
)

private val learningPreferences = listOf(
    LearningPreference("practice_auto_submit_enabled", "单选、判断自动提交", "即时练习选择答案后直接判题。", "刷题交互", true),
    LearningPreference("practice_auto_next_enabled", "即时练习答对后自动下一题", "显示判题结果后继续下一题。", "刷题交互"),
    LearningPreference("practice_batch_auto_next_enabled", "批量练习选择后自动下一题", "单选、判断题选择答案后移动到本组下一题；其他题型手动继续。", "刷题交互"),
    LearningPreference("practice_next_requires_result", "即时练习提交后才能下一题", "先查看本题结果，再继续练习。", "刷题交互"),
    LearningPreference("practice_option_shuffle_enabled", "练习选项乱序", "打乱显示顺序，保留原选项标记和答案对应。", "刷题交互"),
    LearningPreference("practice_prefer_unseen_enabled", "随机练习优先未做题", "设置页默认优先抽取尚无学习记录的题目。", "刷题交互"),
    LearningPreference("practice_quick_edit_enabled", "学习时显示快速编辑", "在练习页面修改当前题目并保留会话。", "刷题交互"),
    LearningPreference("practice_recite_mode_enabled", "默认使用背题模式", "进入练习设置时默认背题；本次仍可切换即时或批量练习。", "刷题交互"),
    LearningPreference("practice_slash_enabled", "开启斩题", "练习时可排除已熟悉的题目，之后可从斩题列表恢复。", "刷题交互"),
    LearningPreference("exam_option_shuffle_enabled", "考试选项乱序", "同一场考试内保持显示顺序稳定。", "考试设置"),
    LearningPreference("exam_auto_next_enabled", "考试选择后自动下一题", "单选、判断题选择答案后跳转；其他题型手动继续，交卷前仍可改答。", "考试设置"),
    LearningPreference("remember_practice_settings", "记住练习设置", "保存题型、数量、顺序和答题方式。", "界面与记忆", true),
    LearningPreference("remember_exam_settings", "记住考试设置", "保存题量、时长和按题型组卷配置。", "界面与记忆", true),
    LearningPreference("compact_options_enabled", "紧凑选项", "缩小练习和考试选项之间的间距与内边距。", "界面与记忆")
)

private val reviewPreferences = listOf(
    LearningPreference("wrong_book_smart_review_enabled", "启用错题智能复习", "根据答题表现安排今日复习，已掌握的题也会按间隔再次出现。", "复习"),
    LearningPreference("wrong_book_advanced_review_settings_enabled", "错题练习高级设置", "开启后可筛选题型和题量；关闭后复习当前范围内全部错题。", "复习", true),
    LearningPreference("remember_wrong_book_state", "记住错题本状态", "恢复上次选择的范围、掌握筛选、题型、题量和排序。", "复习")
)

@Composable
public fun SettingsWorkspace(
    database: QuizDatabase,
    platform: PlatformServices?,
    aiProfileStore: AiProfileStore?,
    aiService: AiFeatureService,
    revision: Int,
    onChanged: () -> Unit
) {
    val store = remember(database) { StudyStore(database) }
    var status by remember { mutableStateOf("") }
    fun change(key: String, value: String) {
        runCatching { store.setSetting(key, value) }
            .onSuccess { status = "设置已保存。"; onChanged() }
            .onFailure { status = it.message ?: "设置保存失败，请重试。" }
    }

    ShitiScrollablePage {
        ShitiPageHeader(
            kicker = "系统设置",
            title = "设置与本地备份",
            subtitle = "调整阅读与学习方式，通过 JSON 或 ZIP 在手机和电脑之间交换题库及学习数据。"
        )
        if (status.isNotBlank()) {
            ShitiNoticeBanner(status, if (status.contains("失败")) ShitiTone.Error else ShitiTone.Success)
        }
        LocalBackupPanel(database, platform, revision, onChanged)
        AppearanceSettings(store, revision, onChange = ::change)
        ShitiCard {
            ShitiSectionHeader("学习偏好", icon = ShitiIcons.Tune)
            learningPreferences.groupBy { it.group }.entries.forEachIndexed { groupIdx, (groupTitle, items) ->
                if (groupIdx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                Text(
                    text = groupTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = if (groupIdx > 0) 4.dp else 0.dp)
                )
                items.forEachIndexed { index, preference ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    val enabled = remember(store, revision, preference.key) {
                        store.setting(preference.key, preference.default.toString()) == "true"
                    }
                    PreferenceSwitch(preference.title, preference.detail, enabled) { change(preference.key, it.toString()) }
                }
            }
        }
        ShitiCard {
            ShitiSectionHeader(
                title = "错题与智能复习",
                icon = ShitiIcons.Bookmark,
                subtitle = "连续答对两次标记为已掌握，再次答错则重新开始复习；背题不计入判分和错题。"
            )
            reviewPreferences.forEachIndexed { index, preference ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                val enabled = remember(store, revision, preference.key) {
                    store.setting(preference.key, preference.default.toString()) == "true"
                }
                PreferenceSwitch(preference.title, preference.detail, enabled) { change(preference.key, it.toString()) }
            }
        }
        ShitiCard {
            ShitiSectionHeader("AI 使用偏好", icon = ShitiIcons.Sparkles)
            listOf(
                LearningPreference("ai_single_question_analysis_enabled", "启用单题 AI 解析", "提交后可生成解析、继续追问并核对保存。", "AI", true),
                LearningPreference("ai_missing_answer_reference_enabled", "缺失答案时允许临时 AI 参考", "可在提交前主动请求参考；不写入标准答案，不参与本次成绩或错题。", "AI")
            ).forEachIndexed { index, preference ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                val enabled = remember(store, revision, preference.key) { store.setting(preference.key, preference.default.toString()) == "true" }
                PreferenceSwitch(preference.title, preference.detail, enabled) { change(preference.key, it.toString()) }
            }
            var batchSize by remember(store, revision) { mutableStateOf(store.setting("ai_max_questions", "5")) }
            OutlinedTextField(batchSize, { batchSize = it.filter(Char::isDigit).take(2) }, label = { Text("题库增强每批题数（1–10）") }, singleLine = true, shape = ShitiTextFieldShape, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val count = batchSize.toIntOrNull()
                if (count == null || count !in 1..10) status = "每批题数请填写 1–10。"
                else change("ai_max_questions", count.toString())
            }) { Text("保存 AI 批处理设置") }
        }
        LocalDataManagementPanel(database, platform, onChanged)
        if (aiProfileStore != null) AiSettingsPanel(aiProfileStore, aiService)
        else ShitiNoticeBanner("当前宿主未提供 AI 凭据存储，AI 配置暂不可用。", ShitiTone.Neutral)
    }
}

@Composable
internal fun PreferenceSwitch(title: String, detail: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val bgColor = shitiAnimatedColor(
        if (hovered) MaterialTheme.colorScheme.primary.copy(alpha = 0.04f) else androidx.compose.ui.graphics.Color.Transparent,
        label = "pref_switch_hover"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .hoverable(interactionSource)
            .shitiHandCursor()
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Switch
            ) { onChange(!enabled) }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = enabled, onCheckedChange = null)
    }
}
