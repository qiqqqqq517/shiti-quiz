package com.shiti.quiz.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.R
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.state.DEFAULT_BANK_GROUP_NAME
import com.shiti.quiz.state.FavoriteQuestionEntry
import com.shiti.quiz.state.QuizBank
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.components.ActionPillButton
import com.shiti.quiz.ui.components.CompositeQuestionSummaryContent
import com.shiti.quiz.ui.components.EmptyStateIllustration
import com.shiti.quiz.ui.components.GlassCard
import com.shiti.quiz.ui.components.NoticeCard
import com.shiti.quiz.ui.components.QuestionImagesBlock
import com.shiti.quiz.ui.components.ShitiBrandHeroCard
import com.shiti.quiz.ui.components.ShitiHeader
import com.shiti.quiz.ui.components.StatusChip
import com.shiti.quiz.ui.components.compositeExpectedAnswerText
import com.shiti.quiz.ui.components.shitiNoRippleClickable
import com.shiti.quiz.ui.components.MathText
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiRadius
import com.shiti.quiz.ui.theme.ShitiSpacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val FAVORITE_SCOPE_ALL = "all"
private const val FAVORITE_SCOPE_BANK_PREFIX = "bank:"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FavoriteScreen(
    onBack: () -> Unit,
    onGoPractice: () -> Unit,
    embeddedInHub: Boolean = false
) {
    val banks = QuizRepository.banks.toList()
    val favorites = QuizRepository.favoriteQuestions.toList()
    var selectedScopeKey by rememberSaveable { mutableStateOf(FAVORITE_SCOPE_ALL) }
    var showScopeDialog by remember { mutableStateOf(false) }

    val selectedBankId = selectedScopeKey
        .takeIf { it.startsWith(FAVORITE_SCOPE_BANK_PREFIX) }
        ?.removePrefix(FAVORITE_SCOPE_BANK_PREFIX)
    val selectedBank = selectedBankId?.let { id -> banks.firstOrNull { it.id == id } }
    val effectiveScopeKey = if (selectedBankId == null || selectedBank != null) {
        selectedScopeKey
    } else {
        FAVORITE_SCOPE_ALL
    }
    val visibleFavorites = selectedBank?.let { bank ->
        favorites.filter { it.bankId == bank.id }
    } ?: favorites

    if (showScopeDialog) {
        FavoriteScopeDialog(
            banks = banks,
            favorites = favorites,
            selectedScopeKey = effectiveScopeKey,
            onSelect = { key ->
                selectedScopeKey = key
                showScopeDialog = false
            },
            onDismiss = { showScopeDialog = false }
        )
    }

    LazyColumn(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = ShitiDimens.PageHorizontalPadding,
            vertical = ShitiDimens.PageVerticalPadding
        ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
            ) {
        if (!embeddedInHub) {
            ShitiHeader(
                kicker = "收藏夹",
                title = "收藏夹",
                subtitle = ""
            )
        }

        if (favorites.isEmpty()) {
            EmptyStateIllustration(
                title = "收藏夹为空",
                message = "练习时点星标，即可收藏重点题。",
                imageRes = R.drawable.illus_favorite_hint_webp,
                action = if (!embeddedInHub) {
                    {
                        Spacer(Modifier.height(12.dp))
                        ActionPillButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            text = "返回首页",
                            primary = false,
                            modifier = Modifier.heightIn(min = 44.dp),
                            onClick = onBack
                        )
                    }
                } else {
                    null
                }
            )
        }

        if (favorites.isNotEmpty()) {
            ShitiBrandHeroCard(
                gradientColors = listOf(ShitiColors.HeroGoldStart, ShitiColors.HeroGoldEnd),
                shadowColor = ShitiColors.HeroGoldStart,
                contentPadding = ShitiSpacing.Lg
            ) {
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
                                text = "重点收藏",
                                style = MaterialTheme.typography.labelSmall,
                                color = ShitiColors.HeroTextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            text = if (selectedBank == null) "已收藏 ${favorites.size} 题" else "${visibleFavorites.size} / ${favorites.size} 题",
                            style = MaterialTheme.typography.headlineMedium,
                            color = ShitiColors.HeroTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = selectedBank?.name ?: "集中查看和重练重点题",
                            style = MaterialTheme.typography.bodySmall,
                            color = ShitiColors.HeroTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (QuizRepository.shitiModeEnabled) {
                        Surface(
                            modifier = Modifier.size(76.dp),
                            shape = RoundedCornerShape(22.dp),
                            color = Color.White.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.34f))
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Image(
                                    painter = painterResource(R.drawable.illus_favorite_hint_webp),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(16.dp)),
                                    contentScale = ContentScale.Fit
                                )
                            }
                        }
                    }
                }
            }

            GlassCard {
            Text(
                text = "收藏范围",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .shitiNoRippleClickable { showScopeDialog = true },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(ShitiRadius.Md),
                color = ShitiColors.CardWhite86,
                border = BorderStroke(1.dp, ShitiColors.LineStrong)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedBank?.name ?: "全部题库",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = selectedBank?.let { bank ->
                                val groupName = bank.groupName.ifBlank { DEFAULT_BANK_GROUP_NAME }
                                "$groupName · 收藏 ${visibleFavorites.size} 题"
                            } ?: "当前显示全部题库的 ${favorites.size} 道收藏",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = "选择收藏范围",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            val practiceFavoriteText = if (selectedBank == null) "练习收藏题" else "练习当前 ${visibleFavorites.size} 题"
            if (embeddedInHub) {
                ActionPillButton(
                    icon = Icons.Rounded.PlayArrow,
                    text = practiceFavoriteText,
                    primary = true,
                    enabled = visibleFavorites.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                    fillWidthContent = true,
                    onClick = {
                        if (QuizRepository.startFavoritePractice(visibleFavorites)) {
                            onGoPractice()
                        }
                    }
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ActionPillButton(
                        icon = Icons.Rounded.PlayArrow,
                        text = practiceFavoriteText,
                        primary = true,
                        enabled = visibleFavorites.isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp),
                        fillWidthContent = true,
                        onClick = {
                            if (QuizRepository.startFavoritePractice(visibleFavorites)) {
                                onGoPractice()
                            }
                        }
                    )
                    ActionPillButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        text = "返回",
                        primary = false,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp),
                        fillWidthContent = true,
                        onClick = onBack
                    )
                }
            }
        }

            }
            }
        }

        if (favorites.isNotEmpty()) {
            if (visibleFavorites.isEmpty()) {
                item {
                    GlassCard {
                        NoticeCard("当前题库暂无收藏题。可以切换到其他题库或全部题库。")
                    }
                }
            } else {
                items(
                    items = visibleFavorites,
                    key = { entry -> "${entry.bankId}#${entry.question.id}" }
                ) { entry ->
                    FavoriteQuestionPreview(entry)
                }
            }
        }
    }
}

@Composable
private fun FavoriteScopeDialog(
    banks: List<QuizBank>,
    favorites: List<FavoriteQuestionEntry>,
    selectedScopeKey: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val favoriteCountByBank = favorites.groupingBy { it.bankId }.eachCount()
    com.shiti.quiz.ui.components.ShitiScopeDialog(
        title = "选择收藏范围",
        headerOptions = listOf(
            com.shiti.quiz.ui.components.ShitiScopeOption(
                key = FAVORITE_SCOPE_ALL,
                title = "全部题库",
                desc = "共 ${favorites.size} 道收藏"
            )
        ),
        banks = banks,
        selectedScopeKey = selectedScopeKey,
        bankKeyProvider = { FAVORITE_SCOPE_BANK_PREFIX + it.id },
        bankDescProvider = { "收藏 ${favoriteCountByBank[it.id] ?: 0} 题 · 共 ${it.questions.size} 题" },
        onSelect = onSelect,
        onDismiss = onDismiss
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FavoriteQuestionPreview(entry: FavoriteQuestionEntry) {
    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusChip(typeLabel(entry.question.type))
                StatusChip(entry.bankName)
                StatusChip("收藏 ${formatTimestamp(entry.favoritedAt)}")
            }
            IconButton(onClick = { QuizRepository.removeFavoriteQuestion(entry) }) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = "取消收藏",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        MathText(
            text = favoriteQuestionDisplayTitle(entry),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (entry.question.images.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            QuestionImagesBlock(
                images = entry.question.images,
                maxPreviewHeight = 260.dp,
                showMeta = false
            )
        }
        if (entry.question.options.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            entry.question.options.forEach { option ->
                MathText(
                    text = "${option.key}. ${option.text}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(4.dp))
            }
        }
        if (entry.question.subQuestions.isNotEmpty() || entry.question.clozeItems.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            CompositeQuestionSummaryContent(entry.question, showExpectedAnswers = false)
        }
        Spacer(Modifier.height(10.dp))
        MathText(
            text = "正确答案：${compositeExpectedAnswerText(entry.question)}",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (entry.question.analysis.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            MathText(
                text = "解析：${entry.question.analysis}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun favoriteQuestionDisplayTitle(entry: FavoriteQuestionEntry): String {
    val number = entry.question.number.trim()
    val stem = entry.question.question.trim()
    val safeNumber = number.takeUnless(::isSuspiciousFavoriteQuestionNumber)

    return when {
        safeNumber.isNullOrBlank() -> stem
        stem.isBlank() -> safeNumber
        else -> "$safeNumber. $stem"
    }
}

private fun isSuspiciousFavoriteQuestionNumber(number: String): Boolean {
    if (number.isBlank()) return false
    val compact = number.replace(Regex("""\s+"""), "")
    if (compact.length > 24) return true

    val numericParts = Regex("""\d+""").findAll(compact).count()
    val dashCount = compact.count { it == '-' || it == '－' || it == '—' || it == '–' }
    return numericParts >= 4 && dashCount >= 3
}
private fun typeLabel(type: QuestionType): String = QuestionTypeSupport.label(type)

private fun formatTimestamp(timestamp: Long): String {
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
}
