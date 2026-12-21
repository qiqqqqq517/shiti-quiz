package com.shiti.quiz.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.app.ReviewHubSection
import com.shiti.quiz.ui.components.shitiPressScale
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiRadius

/** Groups the existing review destinations without replacing their content or callbacks. */
@Composable
internal fun ReviewHubScreen(
    selectedTab: ReviewHubSection,
    onSelectTab: (ReviewHubSection) -> Unit,
    onBack: () -> Unit,
    onGoPractice: () -> Unit,
    onOpenRecord: (String) -> Unit
) {
    val motionDuration = if (QuizRepository.cardAnimationEnabled) ShitiMotion.OptionColorMillis else 0

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ShitiDimens.PageHorizontalPadding, vertical = 6.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ShitiRadius.Pill),
                color = ShitiColors.CardInnerSurface,
                border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ReviewHubSection.entries.forEach { tab ->
                        val selected = selectedTab == tab
                        val interactionSource = remember { MutableInteractionSource() }
                        val itemBg by animateColorAsState(
                            targetValue = if (selected) ShitiColors.CardSoft else Color.Transparent,
                            animationSpec = tween(motionDuration),
                            label = "review_hub_tab_bg"
                        )
                        val itemTextColor by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.primary else ShitiColors.TextSecondary,
                            animationSpec = tween(motionDuration),
                            label = "review_hub_tab_text"
                        )
                        val itemShape = RoundedCornerShape(ShitiRadius.Pill)
                        val itemShadow = if (selected && !ShitiColors.isDarkMode) {
                            Modifier.shadow(
                                elevation = 1.5.dp,
                                shape = itemShape,
                                clip = false,
                                ambientColor = ShitiColors.CardShadow.copy(alpha = 0.08f),
                                spotColor = ShitiColors.CardShadow.copy(alpha = 0.14f)
                            )
                        } else {
                            Modifier
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 38.dp)
                                .shitiPressScale(interactionSource)
                                .then(itemShadow)
                                .clip(itemShape)
                                .selectable(
                                    selected = selected,
                                    role = Role.Tab,
                                    interactionSource = interactionSource,
                                    indication = null,
                                    onClick = { onSelectTab(tab) }
                                ),
                            shape = itemShape,
                            color = itemBg
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val tabIcon = when (tab) {
                                        ReviewHubSection.WrongBook -> Icons.Rounded.Bookmarks
                                        ReviewHubSection.Favorites -> Icons.Rounded.Star
                                        ReviewHubSection.Records -> Icons.Rounded.History
                                    }
                                    Icon(
                                        imageVector = tabIcon,
                                        contentDescription = null,
                                        tint = itemTextColor,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = tab.title,
                                        color = itemTextColor,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Crossfade(
                targetState = selectedTab,
                animationSpec = tween(
                    durationMillis = if (QuizRepository.cardAnimationEnabled) 160 else 0,
                    easing = ShitiMotion.EaseOut
                ),
                label = "review_hub_tab"
            ) { current ->
                when (current) {
                    ReviewHubSection.WrongBook -> WrongBookScreen(
                        onBack = onBack,
                        onGoPractice = onGoPractice,
                        embeddedInHub = true
                    )
                    ReviewHubSection.Favorites -> FavoriteScreen(
                        onBack = onBack,
                        onGoPractice = onGoPractice,
                        embeddedInHub = true
                    )
                    ReviewHubSection.Records -> RecordsScreen(
                        onBack = onBack,
                        onOpenRecord = onOpenRecord,
                        embeddedInHub = true
                    )
                }
            }
        }
    }
}
