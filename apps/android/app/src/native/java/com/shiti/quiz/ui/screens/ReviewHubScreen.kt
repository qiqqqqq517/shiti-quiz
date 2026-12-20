package com.shiti.quiz.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.app.ReviewHubSection
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion

/** Groups the existing review destinations without replacing their content or callbacks. */
@Composable
internal fun ReviewHubScreen(
    selectedTab: ReviewHubSection,
    onSelectTab: (ReviewHubSection) -> Unit,
    onBack: () -> Unit,
    onGoPractice: () -> Unit,
    onOpenRecord: (String) -> Unit
) {
    val selectedIndex = ReviewHubSection.entries.indexOf(selectedTab)
    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = selectedIndex,
            containerColor = ShitiColors.BottomBar,
            contentColor = MaterialTheme.colorScheme.primary,
            divider = { HorizontalDivider(thickness = ShitiDimens.Hairline, color = ShitiColors.LineSoft) },
            indicator = { positions ->
                if (selectedIndex in positions.indices) {
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(positions[selectedIndex]),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        ) {
            ReviewHubSection.entries.forEach { tab ->
                val selected = selectedTab == tab
                Tab(
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = ShitiColors.TextSecondary,
                    text = {
                        Text(
                            tab.title,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                )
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
                    ReviewHubSection.WrongBook -> WrongBookScreen(onBack = onBack, onGoPractice = onGoPractice)
                    ReviewHubSection.Favorites -> FavoriteScreen(onBack = onBack, onGoPractice = onGoPractice)
                    ReviewHubSection.Records -> RecordsScreen(onBack = onBack, onOpenRecord = onOpenRecord)
                }
            }
        }
    }
}
