package com.shiti.quiz.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.R
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.state.DEFAULT_BANK_GROUP_NAME
import com.shiti.quiz.state.QuizBank
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.components.ActionPillButton
import com.shiti.quiz.ui.components.GlassCard
import com.shiti.quiz.ui.components.ShitiBrandHeroCard
import com.shiti.quiz.ui.components.ShitiDangerConfirmDialog
import com.shiti.quiz.ui.components.ShitiHeader
import com.shiti.quiz.ui.components.ShitiIconBadge
import com.shiti.quiz.ui.components.StatusChip
import com.shiti.quiz.ui.components.shitiNoRippleClickable
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiRadius
import com.shiti.quiz.ui.theme.ShitiSpacing
import com.shiti.quiz.ui.util.bankDisplayPath

@Composable
fun BankListScreen(
    onBack: () -> Unit,
    onGoImport: () -> Unit,
    onOpenQuestionSearch: () -> Unit,
    onOpenBankDetail: (String) -> Unit
) {
    val context = LocalContext.current
    val activeBank = QuizRepository.activeBank()
    val practiceScopeType = QuizRepository.practiceScopeType
    val practiceScopeValue = QuizRepository.practiceScopeValue
    var editTarget by remember { mutableStateOf<QuizBank?>(null) }
    var editNameText by remember { mutableStateOf("") }
    var moveTarget by remember { mutableStateOf<QuizBank?>(null) }
    var moveGroupText by remember { mutableStateOf(DEFAULT_BANK_GROUP_NAME) }
    var deleteTarget by remember { mutableStateOf<QuizBank?>(null) }
    var collapsedGroups by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }

    if (editTarget != null) {
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text("编辑题库信息") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editNameText,
                        onValueChange = { editNameText = it },
                        label = { Text("二级题库名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val bank = editTarget
                        if (bank != null && editNameText.isNotBlank()) {
                            QuizRepository.renameBank(
                                context = context,
                                bankId = bank.id,
                                newName = editNameText
                            )
                        }
                        editTarget = null
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editTarget = null }) { Text("取消") }
            }
        )
    }

    if (moveTarget != null) {
        AlertDialog(
            onDismissRequest = { moveTarget = null },
            title = { Text("移动到分组") },
            text = {
                OutlinedTextField(
                    value = moveGroupText,
                    onValueChange = { moveGroupText = it },
                    label = { Text("目标一级分组") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val bank = moveTarget
                        if (bank != null && moveGroupText.isNotBlank()) {
                            QuizRepository.updateBankInfo(
                                context = context,
                                bankId = bank.id,
                                newGroupName = moveGroupText,
                                newName = bank.name
                            )
                        }
                        moveTarget = null
                    }
                ) { Text("移动") }
            },
            dismissButton = {
                TextButton(onClick = { moveTarget = null }) { Text("取消") }
            }
        )
    }

    deleteTarget?.let { bank ->
        ShitiDangerConfirmDialog(
            title = "确认删除题库？",
            message = "将删除“${bankDisplayPath(bank)}”，并清理这份题库关联的错题、斩题和学习记录。操作不可撤销。",
            confirmText = "确认删除",
            onDismiss = { deleteTarget = null },
            onConfirm = {
                QuizRepository.deleteBank(context, bank.id)
                deleteTarget = null
            }
        )
    }

    val groupedBanks = QuizRepository.banks
        .groupBy { it.groupName.ifBlank { DEFAULT_BANK_GROUP_NAME } }
        .entries
        .sortedBy { entry -> if (entry.key == DEFAULT_BANK_GROUP_NAME) "" else entry.key }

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
            kicker = "题库管理",
            title = "题库",
            subtitle = "",
            trailing = {
                Surface(
                    modifier = Modifier.shitiNoRippleClickable(onClick = onGoImport),
                    shape = RoundedCornerShape(ShitiRadius.Pill),
                    color = ShitiColors.BrandPrimarySoft,
                    border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSelected.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "导入题库",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        )

        val totalAllQuestions = QuizRepository.banks.sumOf { it.questions.size }
        ShitiBrandHeroCard(contentPadding = ShitiSpacing.Lg) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ShitiSpacing.Md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(ShitiRadius.Pill),
                        color = ShitiColors.HeroOverlayGlass,
                        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.HeroOverlayBorder)
                    ) {
                        Text(
                            text = "当前练习范围",
                            style = MaterialTheme.typography.labelSmall,
                            color = ShitiColors.HeroTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            maxLines = 1
                        )
                    }
                    Text(
                        text = QuizRepository.currentPracticeScopeLabel(),
                        style = MaterialTheme.typography.titleLarge,
                        color = ShitiColors.HeroTextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = QuizRepository.currentPracticeScopeSummary(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ShitiColors.HeroTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "共 ${QuizRepository.banks.size} 份题库 · $totalAllQuestions 道题",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = ShitiColors.HeroTextPrimary.copy(alpha = 0.9f),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (QuizRepository.shitiModeEnabled) {
                    Surface(
                        modifier = Modifier.size(78.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = Color.White.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.34f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(
                                painter = painterResource(R.drawable.illus_bank_manage_hint_webp),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(66.dp)
                                    .clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Fit
                            )
                        }
                    }
                }
            }
        }

        val searchShape = RoundedCornerShape(ShitiRadius.Pill)
        val searchShadow = if (!ShitiColors.isDarkMode) {
            Modifier.shadow(
                elevation = 2.dp,
                shape = searchShape,
                clip = false,
                ambientColor = ShitiColors.CardShadow.copy(alpha = 0.06f),
                spotColor = ShitiColors.CardShadow.copy(alpha = 0.10f)
            )
        } else {
            Modifier
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .then(searchShadow)
                .shitiNoRippleClickable(onClick = onOpenQuestionSearch),
            shape = searchShape,
            color = ShitiColors.CardSoft,
            border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShitiIconBadge(
                    icon = Icons.Rounded.Search,
                    size = 34.dp,
                    iconSize = 18.dp,
                    cornerRadius = 17.dp
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "搜索题干、选项、答案或解析",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "进入题目搜索",
                    tint = ShitiColors.TextTertiary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        groupedBanks.forEach { entry ->
            val groupName = entry.key
            val banksInGroup = entry.value
            val isExpanded = groupName !in collapsedGroups
            val totalQuestions = banksInGroup.sumOf { it.questions.size }

            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .shitiNoRippleClickable {
                                collapsedGroups = if (isExpanded) {
                                    (collapsedGroups + groupName).distinct()
                                } else {
                                    collapsedGroups - groupName
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val motionEnabled = QuizRepository.cardAnimationEnabled
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (isExpanded) 0f else -90f,
                            animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0, easing = ShitiMotion.EaseOut),
                            label = "bank_group_chevron"
                        )
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = if (isExpanded) "收起分组" else "展开分组",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer { rotationZ = chevronRotation }
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = groupName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${banksInGroup.size} 个题库 · $totalQuestions 题",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    CompactBankStateChip(
                        text = if (practiceScopeType == QuizRepository.PRACTICE_SCOPE_GROUP && practiceScopeValue == groupName) "练习范围" else "设为范围",
                        selected = practiceScopeType == QuizRepository.PRACTICE_SCOPE_GROUP && practiceScopeValue == groupName,
                        onClick = {
                            if (!(practiceScopeType == QuizRepository.PRACTICE_SCOPE_GROUP && practiceScopeValue == groupName)) {
                                QuizRepository.setPracticeGroupScope(context, groupName)
                            }
                        }
                    )
                }

                val groupMotion = QuizRepository.cardAnimationEnabled
                AnimatedVisibility(
                    visible = isExpanded,
                    enter = if (groupMotion) fadeIn(tween(ShitiMotion.OptionColorMillis)) + expandVertically(tween(ShitiMotion.ExpandMillis, easing = ShitiMotion.EaseOut)) else EnterTransition.None,
                    exit = if (groupMotion) fadeOut(tween(ShitiMotion.PageFadeOutMillis)) + shrinkVertically(tween(ShitiMotion.OptionColorMillis)) else ExitTransition.None
                ) {
                    Column {
                        Spacer(Modifier.height(12.dp))
                        banksInGroup.forEachIndexed { bankIdx, bank ->
                            if (bankIdx > 0) Spacer(Modifier.height(12.dp))
                            BankCard(
                                bank = bank,
                                isActive = bank.id == activeBank?.id,
                                isPracticeScope = practiceScopeType == QuizRepository.PRACTICE_SCOPE_BANK && practiceScopeValue == bank.id,
                                onOpenBankDetail = onOpenBankDetail,
                                onSetActive = { QuizRepository.setActiveBank(context, bank.id) },
                                onEdit = {
                                    editTarget = bank
                                    editNameText = bank.name
                                },
                                onMove = {
                                    moveTarget = bank
                                    moveGroupText = bank.groupName.ifBlank { DEFAULT_BANK_GROUP_NAME }
                                },
                                onDelete = { deleteTarget = bank }
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(ShitiSpacing.Md))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BankCard(
    bank: QuizBank,
    isActive: Boolean,
    isPracticeScope: Boolean,
    onOpenBankDetail: (String) -> Unit,
    onSetActive: () -> Unit,
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    val singleCount = bank.questions.count { it.type == QuestionType.SINGLE }
    val multipleCount = bank.questions.count { it.type == QuestionType.MULTIPLE || it.type == QuestionType.INDEFINITE }
    val judgeCount = bank.questions.count { it.type == QuestionType.JUDGE }
    val compositeCount = bank.questions.count {
        it.type in setOf(
            QuestionType.CLOZE,
            QuestionType.WORD_BANK,
            QuestionType.READING,
            QuestionType.MATCHING,
            QuestionType.ORDERING
        )
    }
    val subjectiveCount = bank.questions.count { it.type == QuestionType.BLANK || it.type == QuestionType.SHORT }
    val statsLine = buildString {
        append("单选 $singleCount · 多选 $multipleCount · 判断 $judgeCount")
        if (compositeCount > 0) append(" · 复合 $compositeCount")
        append(" · 主观 $subjectiveCount")
    }
    var moreMenuExpanded by remember { mutableStateOf(false) }

    val isHighlighted = isActive || isPracticeScope
    val cardBorderColor = if (isHighlighted) ShitiColors.LineSelected.copy(alpha = 0.65f) else ShitiColors.LineSoft
    val cardBorderWidth = if (isHighlighted) 1.3.dp else ShitiDimens.Hairline

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .shitiNoRippleClickable { onOpenBankDetail(bank.id) },
        shape = RoundedCornerShape(ShitiRadius.Md),
        color = ShitiColors.CardInnerSurface,
        border = BorderStroke(cardBorderWidth, cardBorderColor)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusChip("${bank.questions.size} 题", selected = true)
                    if (isPracticeScope) {
                        StatusChip("练习范围", selected = true)
                    }
                }
                CompactBankStateChip(
                    text = if (isActive) "当前题库" else "设为当前",
                    selected = isActive && isPracticeScope,
                    onClick = {
                        if (!isActive || !isPracticeScope) onSetActive()
                    }
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = bank.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = statsLine,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val objectiveCount = singleCount + multipleCount + judgeCount
            val totalTypedCount = objectiveCount + compositeCount + subjectiveCount
            if (totalTypedCount > 0) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(ShitiRadius.Pill))
                        .background(ShitiColors.DividerSubtle),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (objectiveCount > 0) {
                        Box(
                            modifier = Modifier
                                .weight(objectiveCount.toFloat())
                                .height(5.dp)
                                .clip(RoundedCornerShape(ShitiRadius.Pill))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                    if (compositeCount > 0) {
                        Box(
                            modifier = Modifier
                                .weight(compositeCount.toFloat())
                                .height(5.dp)
                                .clip(RoundedCornerShape(ShitiRadius.Pill))
                                .background(ShitiColors.AccentViolet)
                        )
                    }
                    if (subjectiveCount > 0) {
                        Box(
                            modifier = Modifier
                                .weight(subjectiveCount.toFloat())
                                .height(5.dp)
                                .clip(RoundedCornerShape(ShitiRadius.Pill))
                                .background(ShitiColors.StateWarning)
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionPillButton(
                    icon = Icons.Rounded.Visibility,
                    text = "详情",
                    primary = false,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp),
                    fillWidthContent = true,
                    onClick = { onOpenBankDetail(bank.id) }
                )
                ActionPillButton(
                    icon = Icons.Rounded.Edit,
                    text = "编辑",
                    primary = false,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp),
                    fillWidthContent = true,
                    onClick = onEdit
                )
                Box(modifier = Modifier.weight(1f)) {
                    ActionPillButton(
                        icon = Icons.Rounded.MoreVert,
                        text = "更多",
                        primary = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 42.dp),
                        fillWidthContent = true,
                        onClick = { moreMenuExpanded = true }
                    )
                    DropdownMenu(
                        expanded = moreMenuExpanded,
                        onDismissRequest = { moreMenuExpanded = false },
                        shape = RoundedCornerShape(ShitiRadius.Md),
                        containerColor = ShitiColors.DialogSurface
                    ) {
                        DropdownMenuItem(
                            text = { Text("移动到分组") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null) },
                            onClick = {
                                moreMenuExpanded = false
                                onMove()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("删除题库") },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                            onClick = {
                                moreMenuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactBankStateChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val motionDuration = if (QuizRepository.cardAnimationEnabled) ShitiMotion.OptionColorMillis else 0
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else ShitiColors.CardSoft,
        animationSpec = tween(motionDuration),
        label = "bank_state_chip_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else ShitiColors.LineStrong,
        animationSpec = tween(motionDuration),
        label = "bank_state_chip_border"
    )
    val iconColor by animateColorAsState(
        targetValue = if (selected) ShitiColors.TextOnBrand else MaterialTheme.colorScheme.primary,
        animationSpec = tween(motionDuration),
        label = "bank_state_chip_icon"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) ShitiColors.TextOnBrand else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(motionDuration),
        label = "bank_state_chip_text"
    )

    Surface(
        modifier = Modifier.shitiNoRippleClickable(onClick = onClick),
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = bgColor,
        border = BorderStroke(ShitiDimens.Hairline, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Done,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = iconColor
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = text,
                color = textColor,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
