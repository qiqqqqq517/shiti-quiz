package com.shiti.quiz.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.app.ReviewHubSection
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
    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = ReviewHubSection.entries.indexOf(selectedTab)) {
            ReviewHubSection.entries.forEach { tab ->
                Tab(
                    selected = selectedTab == tab,
                    onClick = { onSelectTab(tab) },
                    text = { Text(tab.title) }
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
