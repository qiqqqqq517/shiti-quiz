package com.shiti.quiz.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.R
import com.shiti.quiz.ai.AndroidAiProfileStore
import com.shiti.quiz.ai.DefaultAiFeatureService
import com.shiti.quiz.compose.ai.AiBankToolsPanel
import com.shiti.quiz.importer.model.ClozeSupport
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.core.study.AnswerTokenParser
import com.shiti.quiz.state.DEFAULT_BANK_GROUP_NAME
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.components.ActionPillButton
import com.shiti.quiz.ui.components.AiAnalysisFillPanel
import com.shiti.quiz.ui.components.ClozeAnswerEditor
import com.shiti.quiz.ui.components.CompositeQuestionSummaryContent
import com.shiti.quiz.ui.components.CompositeSubQuestionsReviewEditor
import com.shiti.quiz.ui.components.EmptyStateIllustration
import com.shiti.quiz.ui.components.GlassCard
import com.shiti.quiz.ui.components.MathText
import com.shiti.quiz.ui.components.MultiBlankAnswerEditor
import com.shiti.quiz.ui.components.NoticeCard
import com.shiti.quiz.ui.components.ShitiDangerConfirmDialog
import com.shiti.quiz.ui.components.ShitiHeader
import com.shiti.quiz.ui.components.StatusChip
import com.shiti.quiz.ui.components.compositeExpectedAnswerText
import com.shiti.quiz.ui.components.shitiNoRippleClickable
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiRadius
import com.shiti.quiz.ui.theme.ShitiSpacing
import com.shiti.quiz.ui.util.bankDisplayPath

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BankDetailScreen(
    bankId: String?,
    onBack: () -> Unit,
    onGoPractice: (String) -> Boolean,
    onGoExam: (String) -> Boolean,
    onOpenReview: () -> Unit
) {
    val context = LocalContext.current
    val bank = if (bankId == null) {
        QuizRepository.activeBank()
    } else {
        QuizRepository.banks.firstOrNull { it.id == bankId }
    }
    val isActive = bank?.id == QuizRepository.activeBank()?.id
    var showSlashedList by remember(bank?.id) { mutableStateOf(false) }
    var showDeleteBankConfirm by remember(bank?.id) { mutableStateOf(false) }
    var showAiTools by remember(bank?.id) { mutableStateOf(false) }
    var pendingStudyExam by remember(bank?.id) { mutableStateOf<Boolean?>(null) }
    var studyLaunchError by remember(bank?.id) { mutableStateOf("") }
    val aiProfileStore = remember(context) { AndroidAiProfileStore(context) }
    val aiFeatureService = remember { DefaultAiFeatureService() }

    fun launchStudy(exam: Boolean) {
        val id = bank?.id ?: return
        val launched = if (exam) onGoExam(id) else onGoPractice(id)
        if (!launched) studyLaunchError = "当前学习或笔迹尚未保存，请返回当前学习页面检查后重试。"
    }

    fun requestStudy(exam: Boolean) {
        if (QuizRepository.practiceQuestions.isNotEmpty() ||
            QuizRepository.examQuestions.isNotEmpty() && !QuizRepository.examFinished) pendingStudyExam = exam
        else launchStudy(exam)
    }

    pendingStudyExam?.let { exam ->
        AlertDialog(
            onDismissRequest = { pendingStudyExam = null },
            title = { Text("保存当前学习并切换题库？") },
            text = { Text("将保存当前练习记录，并对未完成的考试交卷，然后进入“${bank?.name.orEmpty()}”。") },
            confirmButton = { TextButton(onClick = { pendingStudyExam = null; launchStudy(exam) }) { Text("保存并切换") } },
            dismissButton = { TextButton(onClick = { pendingStudyExam = null }) { Text("继续当前学习") } }
        )
    }

    BackHandler(enabled = showSlashedList) { showSlashedList = false }

    if (showDeleteBankConfirm) {
        bank?.let { targetBank ->
            ShitiDangerConfirmDialog(
                title = "确认删除题库？",
                message = "将删除“${targetBank.name}”，并清理这份题库关联的错题、斩题和学习记录。操作不可撤销。",
                confirmText = "确认删除",
                onDismiss = { showDeleteBankConfirm = false },
                onConfirm = {
                    QuizRepository.deleteBank(context, targetBank.id)
                    showDeleteBankConfirm = false
                    onBack()
                }
            )
        }
    }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = ShitiDimens.PageHorizontalPadding,
                vertical = ShitiDimens.PageVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        ShitiHeader(
            kicker = "题库详情",
            title = bank?.let { bankDisplayPath(it.groupName, it.name) } ?: "题库详情",
            subtitle = "",
            trailing = if (!showSlashedList) {
                {
                    ActionPillButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        text = "返回",
                        primary = false,
                        modifier = Modifier.heightIn(min = 40.dp),
                        onClick = onBack
                    )
                }
            } else {
                null
            }
        )
        if (studyLaunchError.isNotBlank()) com.shiti.quiz.ui.components.NoticeCard(studyLaunchError, warning = true)

        if (bank == null) {
            EmptyStateIllustration(
                title = "没有找到对应题库",
                message = "这通常说明题库已经被切换或删除。返回上一页重新选择一份题库即可。",
                imageRes = R.drawable.illus_empty_state_webp,
                action = {
                    Spacer(Modifier.height(12.dp))
                }
            )
            GlassCard {
                ActionPillButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    text = "返回",
                    primary = true,
                    onClick = onBack
                )
            }
            return
        }

        if (showSlashedList) {
            SlashedQuestionListCard(
                bank = bank,
                onBack = { showSlashedList = false },
                onRestore = { question -> QuizRepository.restoreSlashedQuestion(context, bank.id, question) }
            )
            return
        }

        GlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "题库摘要",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                ActionPillButton(
                    icon = Icons.Rounded.Done,
                    text = if (isActive) "当前题库" else "设为当前",
                    primary = !isActive,
                    enabled = !isActive,
                    onClick = {
                        if (!isActive) {
                            QuizRepository.setActiveBank(context, bank.id)
                        }
                    }
                )
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusChip("${bank.questions.size} 题", selected = true)
                StatusChip(bank.groupName.ifBlank { DEFAULT_BANK_GROUP_NAME }, selected = false)
                StatusChip(if (isActive) "活动题库" else "可切换题库", selected = isActive)
                SlashedBankChip(
                    count = QuizRepository.slashedQuestionCount(bank.id),
                    onClick = { showSlashedList = true }
                )
            }
            Spacer(Modifier.height(12.dp))
            val compositeCount = bank.questions.count {
                it.type in setOf(
                    QuestionType.CLOZE,
                    QuestionType.WORD_BANK,
                    QuestionType.READING,
                    QuestionType.MATCHING,
                    QuestionType.ORDERING
                )
            }
            val detailSummary = buildString {
                append("单选 ${bank.questions.count { it.type == QuestionType.SINGLE }}")
                append(" · 多选 ${bank.questions.count { it.type == QuestionType.MULTIPLE || it.type == QuestionType.INDEFINITE }}")
                append(" · 判断 ${bank.questions.count { it.type == QuestionType.JUDGE }}")
                if (compositeCount > 0) append(" · 复合 $compositeCount")
                append(" · 主观 ${bank.questions.count { it.type == QuestionType.BLANK || it.type == QuestionType.SHORT }}")
            }
            Text(
                text = detailSummary,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionPillButton(
                    icon = Icons.Rounded.PlayArrow,
                    text = "进入练习",
                    primary = true,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    fillWidthContent = true,
                    onClick = { requestStudy(exam = false) }
                )
                ActionPillButton(
                    icon = Icons.Rounded.Timer,
                    text = "进入考试",
                    primary = false,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    fillWidthContent = true,
                    onClick = { requestStudy(exam = true) }
                )
            }
        }

        GlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "题目预览",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                ActionPillButton(
                    icon = Icons.AutoMirrored.Rounded.FactCheck,
                    text = "二次核对",
                    primary = false,
                    modifier = Modifier.heightIn(min = 42.dp),
                    onClick = onOpenReview
                )
            }
            Spacer(Modifier.height(12.dp))
            NoticeCard("这里只显示前 5 题。点击“二次核对”可进入完整沉浸核对页，逐题查看和修改整份题库。", warning = false)
            Spacer(Modifier.height(12.dp))
            bank.questions.take(5).forEach { question ->
                QuestionPreviewBlock(
                    question = question,
                    editable = false,
                    onEdit = {}
                )
            }
        }

        GlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("AI 题库增强", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        "批量补解析、核对与知识点建议，确认后才会更新题库。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ActionPillButton(
                    icon = if (showAiTools) Icons.Rounded.ExpandLess else Icons.Rounded.AutoAwesome,
                    text = if (showAiTools) "收起" else "展开",
                    primary = false,
                    modifier = Modifier.heightIn(min = 44.dp),
                    onClick = { showAiTools = !showAiTools }
                )
            }
            val motionEnabled = QuizRepository.cardAnimationEnabled
            AnimatedVisibility(
                visible = showAiTools,
                enter = if (motionEnabled) fadeIn(tween(ShitiMotion.OptionColorMillis)) + expandVertically(tween(ShitiMotion.ExpandMillis, easing = ShitiMotion.EaseOut)) else EnterTransition.None,
                exit = if (motionEnabled) fadeOut(tween(ShitiMotion.PageFadeOutMillis)) + shrinkVertically(tween(ShitiMotion.OptionColorMillis)) else ExitTransition.None
            ) {
                Column {
                    Spacer(Modifier.height(12.dp))
                    key(bank.id) {
                        AiBankToolsPanel(
                            questions = bank.questions,
                            profileStore = aiProfileStore,
                            service = aiFeatureService,
                            onApply = { expected, replacement ->
                                QuizRepository.updateQuestionIfUnchanged(context, bank.id, expected, replacement)
                            }
                        )
                    }
                }
            }
        }

        GlassCard {
            Text(
                text = "危险操作",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(12.dp))
            NoticeCard("删除题库后，会一起清理这份原生题库关联的本地记录。")
            Spacer(Modifier.height(12.dp))
            ActionPillButton(
                icon = Icons.Rounded.DeleteOutline,
                text = "删除这份题库",
                primary = false,
                onClick = { showDeleteBankConfirm = true }
            )
        }
    }
}

@Composable
private fun SlashedBankChip(
    count: Int,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .defaultMinSize(minHeight = 32.dp)
            .shitiNoRippleClickable(onClick = onClick),
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = ShitiColors.BrandPrimarySoft,
        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSelected)
    ) {
        Text(
            text = "斩 $count",
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SlashedQuestionListCard(
    bank: com.shiti.quiz.state.QuizBank,
    onBack: () -> Unit,
    onRestore: (Question) -> Unit
) {
    val slashed = QuizRepository.slashedQuestionsForBank(bank.id)
    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "当前题库斩题本",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${bank.name} · 共 ${slashed.size} 题",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            ActionPillButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                text = "返回",
                primary = false,
                modifier = Modifier.heightIn(min = 42.dp),
                onClick = onBack
            )
        }
        Spacer(Modifier.height(12.dp))
        if (slashed.isEmpty()) {
            NoticeCard("暂无已斩题。开启斩题功能后，练习时点击题目右上角“斩”按钮，可将一眼会的题移出后续练习。", warning = false)
        } else {
            NoticeCard("恢复后，这道题会重新进入后续练习。", warning = false)
            Spacer(Modifier.height(12.dp))
            slashed.forEach { question ->
                QuestionPreviewBlock(
                    question = question,
                    editable = false,
                    onEdit = {}
                )
                ActionPillButton(
                    icon = Icons.Rounded.Restore,
                    text = "恢复本题",
                    primary = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp),
                    fillWidthContent = true,
                    onClick = { onRestore(question) }
                )
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun QuestionPreviewBlock(
    question: Question,
    editable: Boolean,
    onEdit: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatusChip(typeLabel(question.type))
        if (editable) {
            Spacer(Modifier.weight(1f))
            ActionPillButton(
                icon = Icons.Rounded.Edit,
                text = "修改",
                primary = false,
                modifier = Modifier.heightIn(min = 38.dp),
                onClick = onEdit
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    MathText(
        text = "${question.number}. ${question.question}",
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold
    )
    if (question.options.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        MathText(
            text = question.options.joinToString("\n") { "${it.key}. ${it.text}" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (question.subQuestions.isNotEmpty() || question.clozeItems.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        CompositeQuestionSummaryContent(question, showExpectedAnswers = editable)
    }
    if (editable) {
        Spacer(Modifier.height(6.dp))
        val answerPreview = compositeExpectedAnswerText(question)
        MathText(
            text = if (MultiBlankSupport.hasStructuredAnswers(question) || question.type == QuestionType.SHORT || answerPreview.contains('\n')) {
                "答案：\n$answerPreview"
            } else {
                "答案：$answerPreview"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun QuestionEditDialog(
    question: Question,
    onDismiss: () -> Unit,
    onSave: (Question) -> Unit
) {
    var stem by remember(question.id) { mutableStateOf(question.question) }
    var optionsText by remember(question.id) { mutableStateOf(formatOptions(question.options)) }
    var answerText by remember(question.id) {
        mutableStateOf(
            when (question.type) {
                QuestionType.ORDERING -> question.answer.joinToString(" → ")
                QuestionType.SHORT -> question.answer.joinToString("\n\n")
                else -> question.answer.joinToString(" ")
            }
        )
    }
    var blankAnswerDrafts by remember(question.id) { mutableStateOf(question.blankAnswers) }
    var clozeItemsDraft by remember(question.id) { mutableStateOf(question.clozeItems) }
    var subQuestionsDraft by remember(question.id) { mutableStateOf(question.subQuestions) }
    var analysisText by remember(question.id) { mutableStateOf(question.analysis) }
    var validationError by remember(question.id) { mutableStateOf<String?>(null) }
    val showOptionsField = question.type !in setOf(
        QuestionType.CLOZE,
        QuestionType.READING,
        QuestionType.BLANK,
        QuestionType.SHORT
    )

    fun currentDraftQuestion(): Question {
        val parsedOptions = if (showOptionsField) parseOptions(optionsText) else emptyList()
        return question.copy(
            question = normalizeBankEditorMultilineText(stem),
            options = parsedOptions,
            clozeItems = if (question.type == QuestionType.CLOZE) clozeItemsDraft else emptyList(),
            subQuestions = when (question.type) {
                QuestionType.READING, QuestionType.MATCHING -> subQuestionsDraft
                else -> emptyList()
            },
            answer = when {
                question.type == QuestionType.CLOZE -> clozeItemsDraft.map { it.answer }
                question.type == QuestionType.READING -> subQuestionsDraft.map { ReadingSupport.encodeSubAnswer(it.answer) }
                question.type == QuestionType.MATCHING && subQuestionsDraft.isNotEmpty() ->
                    subQuestionsDraft.map { it.answer.firstOrNull().orEmpty().trim().uppercase() }
                question.type == QuestionType.BLANK && blankAnswerDrafts.isNotEmpty() ->
                    MultiBlankSupport.compatibilityAnswer(blankAnswerDrafts)
                else -> parseBankEditorAnswer(answerText, question.type, parsedOptions)
            },
            blankAnswers = if (question.type == QuestionType.BLANK) blankAnswerDrafts else emptyList(),
            analysis = normalizeBankEditorMultilineText(analysisText)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改题目") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "题型：${typeLabel(question.type)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = stem,
                    onValueChange = { stem = it },
                    label = { Text(if (question.type == QuestionType.READING) "阅读材料/文章题干" else "题干") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3
                )
                if (showOptionsField) {
                    OutlinedTextField(
                        value = optionsText,
                        onValueChange = { optionsText = it },
                        label = { Text("选项，每行一个，例如 A. 选项内容") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                }
                val isStructuredBlank = question.type == QuestionType.BLANK && blankAnswerDrafts.isNotEmpty()
                val detectedBlankCount = MultiBlankSupport.countExplicitBlanks(stem)
                when {
                    question.type == QuestionType.CLOZE -> {
                        ClozeAnswerEditor(
                            question = currentDraftQuestion(),
                            onChange = { updated -> clozeItemsDraft = updated.clozeItems }
                        )
                    }
                    question.type == QuestionType.READING || (question.type == QuestionType.MATCHING && subQuestionsDraft.isNotEmpty()) -> {
                        CompositeSubQuestionsReviewEditor(
                            question = currentDraftQuestion(),
                            onQuestionChange = { updated ->
                                subQuestionsDraft = updated.subQuestions
                                if (question.type == QuestionType.MATCHING) answerText = updated.answer.joinToString(" ")
                            }
                        )
                    }
                    isStructuredBlank -> {
                        MultiBlankAnswerEditor(
                            blankAnswers = blankAnswerDrafts,
                            detectedBlankCount = detectedBlankCount,
                            onChange = { groups ->
                                blankAnswerDrafts = groups
                                answerText = MultiBlankSupport.compatibilityAnswer(groups).firstOrNull().orEmpty()
                            },
                            onDisable = {
                                answerText = MultiBlankSupport.compatibilityAnswer(blankAnswerDrafts).firstOrNull().orEmpty()
                                blankAnswerDrafts = emptyList()
                            }
                        )
                    }
                    else -> {
                        val answerFieldLabel = when (question.type) {
                            QuestionType.SHORT -> "参考答案"
                            QuestionType.ORDERING -> "排序答案，如 C→A→D→B"
                            QuestionType.WORD_BANK -> "选词答案，按空位用空格分隔，如 C A E"
                            QuestionType.INDEFINITE -> "不定项答案，例如 A B C"
                            else -> "答案，例如 A 或 A B"
                        }
                        OutlinedTextField(
                            value = answerText,
                            onValueChange = { answerText = it },
                            label = { Text(answerFieldLabel) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = question.type != QuestionType.SHORT,
                            minLines = if (question.type == QuestionType.SHORT) 6 else 1,
                            maxLines = if (question.type == QuestionType.SHORT) 16 else 1
                        )
                        if (question.type == QuestionType.BLANK && detectedBlankCount > 1) {
                            TextButton(
                                onClick = {
                                    blankAnswerDrafts = MultiBlankSupport.initialGroups(stem, parseBankEditorAnswer(answerText, QuestionType.BLANK, emptyList()))
                                }
                            ) { Text("启用多空答案") }
                        }
                    }
                }
                if (question.type == QuestionType.MATCHING && subQuestionsDraft.isEmpty()) {
                    CompositeSubQuestionsReviewEditor(currentDraftQuestion()) { updated ->
                        subQuestionsDraft = updated.subQuestions
                        answerText = updated.answer.joinToString(" ")
                    }
                }
                OutlinedTextField(
                    value = analysisText,
                    onValueChange = { analysisText = it },
                    label = { Text("解析") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                AiAnalysisFillPanel(
                    question = currentDraftQuestion(),
                    currentAnalysis = analysisText,
                    onApplyAnalysis = { analysisText = it }
                )
                validationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val draft = currentDraftQuestion()
                    validationError = validateQuestionEditorDraft(draft)
                    if (validationError == null) onSave(draft)
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

private fun formatOptions(options: List<Option>): String {
    return options.joinToString("\n") { "${it.key}. ${it.text}" }
}

private fun parseOptions(raw: String): List<Option> {
    return raw.lines().mapNotNull { line ->
        val trimmed = line.trim()
        if (trimmed.isBlank()) return@mapNotNull null
        val match = Regex("^([A-Za-z])\\s*[.．、:：]?\\s*(.+)$").find(trimmed)
        if (match != null) {
            Option(
                key = match.groupValues[1].uppercase(),
                text = match.groupValues[2].trim()
            )
        } else {
            null
        }
    }
}

internal fun parseBankEditorAnswer(raw: String, type: QuestionType, options: List<Option>): List<String> {
    val clean = if (type == QuestionType.SHORT) normalizeBankEditorMultilineText(raw) else raw.trim()
    if (clean.isBlank()) return emptyList()
    if (type == QuestionType.BLANK || type == QuestionType.SHORT) return listOf(clean)
    if (type == QuestionType.ORDERING) {
        return AnswerTokenParser.parseOrderedSequence(clean, options.map { it.key })
            .ifEmpty { clean.split(Regex("[\\s,，、→\\->/]+")).map { it.trim().uppercase() }.filter { it.isNotBlank() } }
    }
    if (type == QuestionType.JUDGE) {
        return AnswerTokenParser.parseJudgeAnswer(clean).map { value ->
            when (value.trim().uppercase()) {
                "正确", "对", "是", "TRUE", "T", "√" -> "A"
                "错误", "错", "否", "FALSE", "F", "×", "X" -> "B"
                else -> value.trim().uppercase()
            }
        }.ifEmpty {
            when (clean.trim().uppercase()) {
                "A" -> listOf("A")
                "B" -> listOf("B")
                else -> emptyList()
            }
        }
    }

    // 选词填空和匹配题按空位/配对项保存顺序，同一个选项可以合法重复使用。
    // 普通选择题去重，但未知键必须使整段失败，不能把 AZ 静默过滤为 A。
    val tokens = parseSlotAnswerSequence(clean, options.map { it.key })
    if (type == QuestionType.WORD_BANK || type == QuestionType.MATCHING) return tokens

    return tokens.distinct()
}

private fun normalizeBankEditorMultilineText(value: String): String {
    val normalized = value.replace("\r\n", "\n").replace('\r', '\n')
    if ('\n' !in normalized && '\t' !in normalized && "```" !in normalized) return normalized.trim()
    val rows = normalized.split('\n').toMutableList()
    while (rows.isNotEmpty() && rows.first().isBlank()) rows.removeAt(0)
    while (rows.isNotEmpty() && rows.last().isBlank()) rows.removeAt(rows.lastIndex)
    return rows.joinToString("\n")
}

private fun typeLabel(type: QuestionType): String = QuestionTypeSupport.label(type)
