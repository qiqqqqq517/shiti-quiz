package com.shiti.quiz.compose.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import com.shiti.quiz.compose.ui.ShitiButton as Button
import com.shiti.quiz.compose.ui.ShitiFilterChip as FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.ui.ShitiCard
import com.shiti.quiz.compose.ui.ShitiCheckRow
import com.shiti.quiz.compose.ui.ShitiDropdownField
import com.shiti.quiz.compose.ui.ShitiIcons
import com.shiti.quiz.compose.ui.ShitiNoticeBanner
import com.shiti.quiz.compose.ui.ShitiSectionHeader
import com.shiti.quiz.compose.ui.ShitiStatusBadge
import com.shiti.quiz.compose.ui.ShitiSubCard
import com.shiti.quiz.compose.ui.ShitiTone
import com.shiti.quiz.core.study.PracticeBatchLimits
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.QuestionType

internal data class StudySetup(
    val scope: String,
    val types: Set<QuestionType> = QuestionType.values().toSet(),
    val mode: StudyMode = StudyMode.INSTANT,
    val count: String = "20",
    val allQuestions: Boolean = false,
    val random: Boolean = true,
    val preferUnseen: Boolean = false,
    val start: String = "last",
    val startNumber: String = "1",
    val batchSize: String = "10",
    val minutes: String = "30",
    val byType: Boolean = false,
    val typeCounts: Map<QuestionType, String> = emptyMap(),
    val scores: Map<QuestionType, String> = defaultStudyTypeScores.mapValues { it.value.toString() }
)

internal fun studyScopeSources(sources: List<StudyQuestionRef>, scope: String): List<StudyQuestionRef> = when {
    scope.startsWith("BANK:") -> sources.filter { it.bankId == scope.removePrefix("BANK:") }
    scope.startsWith("GROUP:") -> sources.filter { it.groupName == scope.removePrefix("GROUP:") }
    else -> sources
}

internal fun studyProgressKey(sources: List<StudyQuestionRef>, scope: String, types: Set<QuestionType>): String {
    val available = studyScopeSources(sources, scope).map { it.question.type }.toSet()
    val selected = available.intersect(types)
    return if (selected == available || selected.isEmpty()) scope else "FILTER:${selected.map { it.name }.sorted().joinToString(",")}:$scope"
}

internal const val PRACTICE_SCOPE_SETTING_KEY = "desktop.practice.scope"

internal fun loadStudySetup(
    store: StudyStore,
    initialScope: String,
    exam: Boolean,
    availableScopes: Set<String> = emptySet(),
    preferInitialScope: Boolean = false
): StudySetup {
    val remember = store.setting(if (exam) "remember_exam_settings" else "remember_practice_settings", "true") == "true"
    val prefix = if (exam) "desktop.exam." else "desktop.practice."
    fun value(key: String, default: String) = if (remember) store.setting(prefix + key, default) else default
    val savedScope = if (!exam && remember && !preferInitialScope) {
        store.setting(PRACTICE_SCOPE_SETTING_KEY).takeIf { it.isNotBlank() && (availableScopes.isEmpty() || it in availableScopes) }
    } else null
    return StudySetup(
        scope = savedScope ?: initialScope,
        types = value("types", QuestionType.values().joinToString(",") { it.name }).split(',').mapNotNull { name ->
            QuestionType.values().find { it.name == name && (!exam || it != QuestionType.SHORT) }
        }.toSet(),
        mode = if (exam) StudyMode.EXAM else if (store.setting("practice_recite_mode_enabled", "false") == "true") StudyMode.RECITE
            else StudyMode.values().find { it.name == value("mode", "INSTANT") && it != StudyMode.EXAM } ?: StudyMode.INSTANT,
        count = value("count", "20"), allQuestions = value("all", "false") == "true",
        random = value("random", "true") == "true", preferUnseen = store.setting("practice_prefer_unseen_enabled", "false") == "true",
        start = value("start", "last"), startNumber = value("startNumber", "1"), batchSize = PracticeBatchLimits.parse(value("batch", "10")).toString(),
        minutes = value("minutes", "30"), byType = value("byType", "false") == "true",
        typeCounts = QuestionType.values().associateWith { value("count.${it.name}", "5") },
        scores = QuestionType.values().associateWith { value("score.${it.name}", defaultStudyTypeScores.getValue(it).toString()) }
    )
}

internal fun saveStudySetup(store: StudyStore, setup: StudySetup, exam: Boolean) {
    if (store.setting(if (exam) "remember_exam_settings" else "remember_practice_settings", "true") != "true") return
    val prefix = if (exam) "desktop.exam." else "desktop.practice."
    val values = mapOf(
        "types" to setup.types.joinToString(",") { it.name }, "mode" to setup.mode.name,
        "count" to setup.count, "all" to setup.allQuestions.toString(), "random" to setup.random.toString(),
        // 起点选择（从第一题 / 自选起点）仅作用于当轮，不覆盖下次“上次进度”的默认续接体验。
        "start" to "last", "startNumber" to "1", "batch" to PracticeBatchLimits.parse(setup.batchSize).toString(),
        "minutes" to setup.minutes, "byType" to setup.byType.toString()
    ) + setup.typeCounts.mapKeys { "count.${it.key.name}" } + setup.scores.mapKeys { "score.${it.key.name}" }
    values.forEach { (key, value) -> store.setSetting(prefix + key, value) }
    if (!exam) store.setSetting(PRACTICE_SCOPE_SETTING_KEY, setup.scope)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudySetupPanel(
    setup: StudySetup,
    exam: Boolean,
    sources: List<StudyQuestionRef>,
    launch: StudyLaunch?,
    availableCount: Int,
    rememberedProgress: Int,
    startEnabled: Boolean = true,
    onChange: (StudySetup) -> Unit,
    onStart: () -> Unit
) {
    val banks = sources.distinctBy { it.bankId }
    val scopes = listOf("ALL" to "全部题库") +
        sources.map { it.groupName }.distinct().map { "GROUP:$it" to "分组 · $it" } +
        banks.map { "BANK:${it.bankId}" to "${it.groupName} / ${it.bankName}" }

    val scopePanel: @Composable () -> Unit = {
        ShitiCard {
            ShitiSectionHeader(
                title = "范围与题型",
                subtitle = "先确定本次要练习的内容",
                icon = ShitiIcons.LibraryBooks,
                trailing = {
                    ShitiStatusBadge(
                        text = "可用 $availableCount 题",
                        tone = if (availableCount > 0) ShitiTone.Primary else ShitiTone.Warning
                    )
                }
            )
            if (launch == null) {
                StudyChoice("学习范围", setup.scope, scopes) { onChange(setup.copy(scope = it)) }
            } else {
                ShitiSubCard(contentPadding = 12.dp) {
                    Text("当前范围：${launch.label}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("题型筛选", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuestionType.values().filter { !exam || it != QuestionType.SHORT }.forEach { type ->
                        val selected = type in setup.types
                        FilterChip(
                            selected = selected,
                            onClick = { onChange(setup.copy(types = if (selected) setup.types - type else setup.types + type)) },
                            leadingIcon = if (selected) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            label = { Text(studyTypeLabel(type)) }
                        )
                    }
                }
            }
            ShitiNoticeBanner(
                text = if (exam) "当前共有 $availableCount 道可用于考试的题目；只包含参考答案完整且可自动评分的题目。"
                else "当前共有 $availableCount 道可用题目；已斩题会自动排除。",
                tone = if (availableCount > 0) ShitiTone.Neutral else ShitiTone.Warning
            )
        }
    }

    val modePanel: @Composable () -> Unit = {
        ShitiCard {
            ShitiSectionHeader(
                title = if (exam) "组卷与计时" else "模式与题量",
                subtitle = if (exam) "安排题量、分值和考试时长" else "选择答题方式和本轮题量",
                icon = if (exam) ShitiIcons.Timer else ShitiIcons.Tune
            )
            if (!exam) {
                StudyChoice("答题方式", setup.mode.name, listOf(StudyMode.INSTANT, StudyMode.BATCH, StudyMode.RECITE).map { it.name to it.label }) {
                    onChange(setup.copy(mode = StudyMode.valueOf(it)))
                }
                if (setup.mode == StudyMode.BATCH) {
                    StudyNumberField("每组题数（1–999）", setup.batchSize, maxDigits = 3) { onChange(setup.copy(batchSize = it)) }
                }
            } else {
                StudyChoice("组卷方式", if (setup.byType) "types" else "random", listOf("random" to "随机抽题 · 总分 100", "types" to "按题型题量与分数组卷")) {
                    onChange(setup.copy(byType = it == "types"))
                }
                StudyNumberField("考试时长（分钟，1–999）", setup.minutes) { onChange(setup.copy(minutes = it)) }
            }

            if (exam && setup.byType) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    setup.types.filter { it != QuestionType.SHORT }.sortedBy { it.ordinal }.forEach { type ->
                        ShitiSubCard(contentPadding = 12.dp) {
                            Text(studyTypeLabel(type), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                StudyNumberField("题数", setup.typeCounts[type] ?: "0", Modifier.weight(1f)) {
                                    onChange(setup.copy(typeCounts = setup.typeCounts + (type to it)))
                                }
                                OutlinedTextField(
                                    value = setup.scores[type].orEmpty(),
                                    onValueChange = { raw ->
                                        val filtered = raw.filter { it.isDigit() || it == '.' }
                                        if (filtered.count { it == '.' } <= 1) {
                                            onChange(setup.copy(scores = setup.scores + (type to filtered)))
                                        }
                                    },
                                    label = { Text("每题分值") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            } else {
                ShitiCheckRow(
                    checked = setup.allQuestions,
                    onCheckedChange = { onChange(setup.copy(allQuestions = it)) },
                    label = "使用全部可用题目"
                )
                if (!setup.allQuestions) {
                    StudyNumberField("本次题数", setup.count) { onChange(setup.copy(count = it)) }
                }
            }

            if (!exam) {
                StudyChoice("题目顺序", if (setup.random) "random" else "sequential", listOf("random" to "随机抽题", "sequential" to "顺序刷题")) {
                    onChange(setup.copy(random = it == "random"))
                }
                if (setup.random) {
                    ShitiCheckRow(
                        checked = setup.preferUnseen,
                        onCheckedChange = { onChange(setup.copy(preferUnseen = it)) },
                        label = "优先选择未做过的题目",
                        description = "未做题不足时再从已练习题目中补足。"
                    )
                } else {
                    StudyChoice("顺序起点", setup.start, listOf("last" to "上次进度 · 第 ${rememberedProgress + 1} 题", "first" to "从第一题开始", "custom" to "自选起点")) {
                        onChange(setup.copy(start = it))
                    }
                    if (setup.start == "custom") {
                        StudyNumberField("从第几题开始", setup.startNumber) { onChange(setup.copy(startNumber = it)) }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onStart,
                enabled = startEnabled && availableCount > 0 && setup.types.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (exam) "开始考试" else "开始${setup.mode.label}", style = MaterialTheme.typography.titleSmall)
            }
        }
    }

    BoxWithConstraints {
        if (maxWidth >= com.shiti.quiz.compose.ui.ShitiBreakpoints.TwoColumn) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(Modifier.weight(1f)) { scopePanel() }
                Box(Modifier.weight(1f)) { modePanel() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                scopePanel()
                modePanel()
            }
        }
    }
}

@Composable
internal fun StudyChoice(label: String, value: String, options: List<Pair<String, String>>, onChange: (String) -> Unit) {
    ShitiDropdownField(label = label, selectedValue = value, options = options, onSelect = onChange)
}

@Composable
private fun StudyNumberField(label: String, value: String, modifier: Modifier = Modifier, maxDigits: Int = 8, onChange: (String) -> Unit) =
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= maxDigits && it.all(Char::isDigit)) onChange(it) },
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    )
