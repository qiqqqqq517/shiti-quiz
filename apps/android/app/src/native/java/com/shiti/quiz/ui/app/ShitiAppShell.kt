package com.shiti.quiz.ui.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.shiti.quiz.document.DocumentRecognitionManager
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.components.DocumentTaskCapsule
import com.shiti.quiz.ui.components.shitiPressScale
import com.shiti.quiz.ui.screens.AboutScreen
import com.shiti.quiz.ui.screens.AiSettingsScreen
import com.shiti.quiz.ui.screens.BankDetailScreen
import com.shiti.quiz.ui.screens.BankListScreen
import com.shiti.quiz.ui.screens.BankReviewScreen
import com.shiti.quiz.ui.screens.DataManagementScreen
import com.shiti.quiz.ui.screens.DocumentRecognitionScreen
import com.shiti.quiz.ui.screens.WebDavBackupScreen
import com.shiti.quiz.ui.components.WebDavTaskCapsule
import com.shiti.quiz.ui.screens.ExamScreen
import com.shiti.quiz.ui.screens.FavoriteScreen
import com.shiti.quiz.ui.screens.HomeScreen
import com.shiti.quiz.ui.screens.ImportScreen
import com.shiti.quiz.ui.screens.ImportDraftState
import com.shiti.quiz.ui.screens.MeScreen
import com.shiti.quiz.ui.screens.AppearancePreferenceScreen
import com.shiti.quiz.ui.screens.PracticePreferenceScreen
import com.shiti.quiz.ui.screens.PracticeQuickEditScreen
import com.shiti.quiz.ui.screens.QuestionSearchScreen
import com.shiti.quiz.application.GetStudyRecord
import com.shiti.quiz.ui.screens.PracticeScreen
import com.shiti.quiz.ui.screens.RecordDetailScreen
import com.shiti.quiz.ui.screens.ReviewHubScreen
import com.shiti.quiz.ui.screens.RecordsScreen
import com.shiti.quiz.ui.screens.StandardImportFormatScreen
import com.shiti.quiz.ui.screens.WrongBookPreferenceScreen
import com.shiti.quiz.ui.screens.WrongBookScreen
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiRadius

@Composable
fun ShitiAppShell(importDraft: ImportDraftState, getStudyRecord: GetStudyRecord) {
    val context = LocalContext.current
    var currentTab by rememberSaveable(stateSaver = MainTabSaver) { mutableStateOf(MainTab.Home) }
    var detailBankId by rememberSaveable { mutableStateOf<String?>(null) }
    var detailRecordId by rememberSaveable { mutableStateOf<String?>(null) }
    var routeBackStack by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var selectedRootTab by rememberSaveable(stateSaver = MainTabSaver) { mutableStateOf(MainTab.Home) }
    var selectedReviewTab by rememberSaveable { mutableStateOf(ReviewHubSection.WrongBook) }

    fun currentRouteSnapshot() = AppRouteSnapshot(
        tab = currentTab,
        bankId = detailBankId,
        recordId = detailRecordId
    )

    fun navigateTo(
        target: MainTab,
        bankId: String? = null,
        recordId: String? = null
    ) {
        val targetBankId = bankId ?: detailBankId
        val targetRecordId = recordId ?: detailRecordId
        if (
            currentTab == target &&
            detailBankId == targetBankId &&
            detailRecordId == targetRecordId
        ) {
            return
        }
        routeBackStack = routeBackStack + currentRouteSnapshot().encode()
        detailBankId = targetBankId
        detailRecordId = targetRecordId
        currentTab = target
    }

    fun navigateRoot(target: MainTab) {
        routeBackStack = emptyList()
        currentTab = target
        if (target.showInBottomBar) {
            selectedRootTab = target
        }
    }

    fun navigateToReview(tab: ReviewHubSection) {
        selectedReviewTab = tab
        navigateRoot(MainTab.Review)
    }

    fun navigateBack() {
        val previous = routeBackStack.lastOrNull()?.let(::decodeRouteSnapshot)
        if (previous != null) {
            routeBackStack = routeBackStack.dropLast(1)
            if (previous.tab == MainTab.BankDetail || previous.tab == MainTab.BankReview) {
                detailBankId = previous.bankId
            }
            if (previous.tab == MainTab.RecordDetail) {
                detailRecordId = previous.recordId
            }
            currentTab = previous.tab
            return
        }
        currentTab.fallbackBackTarget()?.let { fallback ->
            currentTab = fallback
        }
    }

    val hasBackTarget = routeBackStack.isNotEmpty() || currentTab.fallbackBackTarget() != null
    BackHandler(enabled = hasBackTarget) {
        navigateBack()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useSideNavigation = QuizRepository.tabletSideNavigationEnabled &&
            maxWidth >= 600.dp &&
            maxHeight >= 480.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                QuizRepository.persistenceError?.let { message ->
                    Snackbar(
                        modifier = Modifier
                            .padding(16.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        shape = RoundedCornerShape(ShitiRadius.Md),
                        containerColor = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        actionContentColor = MaterialTheme.colorScheme.inversePrimary,
                        action = {
                            TextButton(onClick = { QuizRepository.retryPersistence() }) {
                                Text("重试保存", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    ) {
                        Text(message)
                    }
                }
            },
            bottomBar = {
                if (!useSideNavigation) {
                    val motionEnabled = QuizRepository.cardAnimationEnabled
                    Column {
                        val documentTask = DocumentRecognitionManager.task
                        val showDocCapsule = currentTab != MainTab.DocumentRecognition &&
                            documentTask != null &&
                            DocumentRecognitionManager.shouldShowGlobalTaskCapsule
                        AnimatedVisibility(
                            visible = showDocCapsule,
                            enter = if (motionEnabled) fadeIn(tween(ShitiMotion.OptionColorMillis)) + expandVertically(tween(ShitiMotion.ExpandMillis, easing = ShitiMotion.EaseOut)) else EnterTransition.None,
                            exit = if (motionEnabled) fadeOut(tween(ShitiMotion.PageFadeOutMillis)) + shrinkVertically(tween(ShitiMotion.OptionColorMillis)) else ExitTransition.None
                        ) {
                            documentTask?.let { task ->
                                DocumentTaskCapsule(
                                    task = task,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    onClick = { navigateTo(MainTab.DocumentRecognition) }
                                )
                            }
                        }
                        WebDavTaskCapsule(visible = currentTab != MainTab.CloudBackup,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            onOpen = { navigateTo(MainTab.CloudBackup) })
                        val bottomBarShape = RoundedCornerShape(topStart = ShitiRadius.Lg, topEnd = ShitiRadius.Lg)
                        val bottomBarShadow = if (!ShitiColors.isDarkMode) {
                            Modifier.shadow(
                                elevation = 4.dp,
                                shape = bottomBarShape,
                                clip = false,
                                ambientColor = ShitiColors.CardShadow.copy(alpha = 0.08f),
                                spotColor = ShitiColors.CardShadow.copy(alpha = 0.14f)
                            )
                        } else {
                            Modifier
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(bottomBarShadow),
                            shape = bottomBarShape,
                            color = ShitiColors.BottomBar,
                            border = BorderStroke(ShitiDimens.Hairline, ShitiColors.DividerSubtle)
                        ) {
                            BottomAppBar(
                                containerColor = Color.Transparent,
                                tonalElevation = 0.dp,
                                contentPadding = PaddingValues(
                                    horizontal = ShitiDimens.BottomBarHorizontalPadding,
                                    vertical = ShitiDimens.BottomBarVerticalPadding
                                )
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(ShitiDimens.BottomNavItemGap),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MainTab.entries.filter { it.showInBottomBar }.forEach { tab ->
                                        ShitiBottomNavItem(
                                            tab = tab,
                                            selected = selectedRootTab == tab,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                if (currentTab != tab) navigateRoot(tab)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useSideNavigation) {
                    ShitiSideNavigation(
                        selectedTab = selectedRootTab,
                        onTabClick = { tab ->
                            if (currentTab != tab) navigateRoot(tab)
                        }
                    )
                    VerticalDivider(
                        modifier = Modifier.fillMaxHeight(),
                        thickness = ShitiDimens.Hairline,
                        color = ShitiColors.DividerSubtle
                    )
                }

                val density = LocalDensity.current
                val motionEnabled = QuizRepository.cardAnimationEnabled
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    ShitiColors.BgGradientTop,
                                    ShitiColors.BgGradientMiddle,
                                    ShitiColors.BgGradientBottom
                                )
                            )
                        ),
                    contentAlignment = Alignment.TopCenter
                ) {
                    AnimatedContent(
                    targetState = currentTab,
                    modifier = (if (useSideNavigation) Modifier.widthIn(max = 880.dp) else Modifier)
                        .fillMaxSize(),
                    transitionSpec = {
                        if (motionEnabled) {
                            val offsetPx = with(density) { ShitiMotion.PageTransitionDp.toPx().toInt() }
                            (fadeIn(
                                animationSpec = tween(durationMillis = ShitiMotion.PageTransitionMillis, easing = ShitiMotion.EaseOut)
                            ) + slideInVertically(
                                animationSpec = tween(durationMillis = ShitiMotion.PageTransitionMillis, easing = ShitiMotion.EaseOut),
                                initialOffsetY = { offsetPx }
                            )) togetherWith fadeOut(
                                animationSpec = tween(durationMillis = ShitiMotion.PageFadeOutMillis)
                            )
                        } else {
                            EnterTransition.None togetherWith ExitTransition.None
                        }
                    },
                    contentAlignment = Alignment.TopStart,
                    label = "main_tabs"
                ) { tab ->
                    when (tab) {
                        MainTab.Home -> HomeScreen(
                            onGoImport = { navigateRoot(MainTab.Import) },
                            onGoPractice = { navigateRoot(MainTab.Practice) },
                            onContinuePractice = {
                                if (QuizRepository.resumeHomePractice()) navigateRoot(MainTab.Practice)
                            },
                            onStartRandomPractice = {
                                if (QuizRepository.startUnlimitedRandomPractice()) navigateRoot(MainTab.Practice)
                            },
                            onGoExam = { navigateTo(MainTab.Exam) },
                            onOpenBankList = { navigateRoot(MainTab.BankList) },
                            onRestoreBackup = { navigateTo(MainTab.DataManagement) },
                            onOpenWrongBook = { navigateToReview(ReviewHubSection.WrongBook) },
                            onOpenFavorites = { navigateToReview(ReviewHubSection.Favorites) },
                            onOpenRecords = { navigateToReview(ReviewHubSection.Records) }
                        )
                        MainTab.Review -> ReviewHubScreen(
                            selectedTab = selectedReviewTab,
                            onSelectTab = { selectedReviewTab = it },
                            onBack = { navigateRoot(MainTab.Home) },
                            onGoPractice = { navigateRoot(MainTab.Practice) },
                            onOpenRecord = { recordId -> navigateTo(MainTab.RecordDetail, recordId = recordId) }
                        )
                        MainTab.Practice -> PracticeScreen(
                            onGoExam = { navigateTo(MainTab.Exam) },
                            onOpenRecords = { navigateToReview(ReviewHubSection.Records) },
                            onOpenQuickEdit = { navigateTo(MainTab.PracticeQuickEdit) }
                        )
                        MainTab.PracticeQuickEdit -> PracticeQuickEditScreen(
                            onBack = { navigateBack() }
                        )
                        MainTab.Import -> ImportScreen(
                            draft = importDraft,
                            onImportSaved = {
                                importDraft.clear()
                                navigateRoot(MainTab.Home)
                            },
                            onOpenPreference = { navigateTo(MainTab.AiSettings) },
                            onOpenDocumentRecognition = { navigateTo(MainTab.DocumentRecognition) },
                            ocrImportDraft = DocumentRecognitionManager.pendingImportDraft,
                            onOcrImportDraftConsumed = DocumentRecognitionManager::consumePendingImportDraft
                        )
                        MainTab.Me -> MeScreen(
                            onOpenAppearancePreference = { navigateTo(MainTab.AppearancePreference) },
                            onOpenPracticePreference = { navigateTo(MainTab.PracticePreference) },
                            onOpenWrongBookPreference = { navigateTo(MainTab.WrongBookPreference) },
                            onOpenAiSettings = { navigateTo(MainTab.AiSettings) },
                            onOpenDataManagement = { navigateTo(MainTab.DataManagement) },
                            onOpenStandardFormat = { navigateTo(MainTab.StandardFormat) },
                            onOpenAbout = { navigateTo(MainTab.About) }
                        )
                        MainTab.Exam -> ExamScreen(
                            onBackHome = { navigateRoot(MainTab.Home) },
                            onGoPractice = { navigateRoot(MainTab.Practice) },
                            onOpenRecord = { recordId ->
                                navigateTo(MainTab.RecordDetail, recordId = recordId)
                            }
                        )
                        MainTab.BankList -> BankListScreen(
                            onBack = { navigateRoot(MainTab.Home) },
                            onGoImport = { navigateTo(MainTab.Import) },
                            onOpenQuestionSearch = { navigateTo(MainTab.QuestionSearch) },
                            onOpenBankDetail = { bankId ->
                                navigateTo(MainTab.BankDetail, bankId = bankId)
                            }
                        )
                        MainTab.QuestionSearch -> QuestionSearchScreen(
                            onBack = { navigateBack() },
                            onOpenBankDetail = { bankId ->
                                navigateTo(MainTab.BankDetail, bankId = bankId)
                            }
                        )
                        MainTab.BankDetail -> BankDetailScreen(
                            bankId = detailBankId,
                            onBack = { navigateBack() },
                            onGoPractice = { bankId ->
                                QuizRepository.prepareBankStudy(context, bankId).also { ready ->
                                    if (ready) navigateRoot(MainTab.Practice)
                                }
                            },
                            onGoExam = { bankId ->
                                QuizRepository.prepareBankStudy(context, bankId).also { ready ->
                                    if (ready) navigateTo(MainTab.Exam)
                                }
                            },
                            onOpenReview = { navigateTo(MainTab.BankReview) }
                        )
                        MainTab.BankReview -> BankReviewScreen(
                            bankId = detailBankId,
                            onBack = { navigateBack() }
                        )
                        MainTab.WrongBook -> WrongBookScreen(
                            onBack = { navigateBack() },
                            onGoPractice = { navigateRoot(MainTab.Practice) }
                        )
                        MainTab.Favorites -> FavoriteScreen(
                            onBack = { navigateBack() },
                            onGoPractice = { navigateRoot(MainTab.Practice) }
                        )
                        MainTab.Records -> RecordsScreen(
                            onBack = { navigateBack() },
                            onOpenRecord = { recordId ->
                                navigateTo(MainTab.RecordDetail, recordId = recordId)
                            }
                        )
                        MainTab.RecordDetail -> RecordDetailScreen(
                            recordId = detailRecordId,
                            getStudyRecord = getStudyRecord,
                            onBack = { navigateBack() }
                        )
                        MainTab.AppearancePreference -> AppearancePreferenceScreen(
                            onBack = { navigateBack() }
                        )
                        MainTab.PracticePreference -> PracticePreferenceScreen(
                            onBack = { navigateBack() }
                        )
                        MainTab.WrongBookPreference -> WrongBookPreferenceScreen(
                            onBack = { navigateBack() }
                        )
                        MainTab.AiSettings -> AiSettingsScreen(
                            onBack = { navigateBack() }
                        )
                        MainTab.DocumentRecognition -> DocumentRecognitionScreen(
                            onBack = { navigateBack() },
                            onUseResultForImport = { navigateRoot(MainTab.Import) }
                        )
                        MainTab.DataManagement -> DataManagementScreen(
                            onBack = { navigateBack() },
                            onOpenCloudBackup = { navigateTo(MainTab.CloudBackup) }
                        )
                        MainTab.CloudBackup -> WebDavBackupScreen(onBack = { navigateBack() })
                        MainTab.StandardFormat -> StandardImportFormatScreen(
                            onBack = { navigateBack() }
                        )
                        MainTab.About -> AboutScreen(
                            onBack = { navigateBack() }
                        )
                    }
                }
                    if (useSideNavigation) Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val documentTask = DocumentRecognitionManager.task
                        val showDocCapsule = currentTab != MainTab.DocumentRecognition &&
                            documentTask != null &&
                            DocumentRecognitionManager.shouldShowGlobalTaskCapsule
                        AnimatedVisibility(
                            visible = showDocCapsule,
                            enter = if (motionEnabled) fadeIn(tween(ShitiMotion.OptionColorMillis)) + expandVertically(tween(ShitiMotion.ExpandMillis, easing = ShitiMotion.EaseOut)) else EnterTransition.None,
                            exit = if (motionEnabled) fadeOut(tween(ShitiMotion.PageFadeOutMillis)) + shrinkVertically(tween(ShitiMotion.OptionColorMillis)) else ExitTransition.None
                        ) {
                            documentTask?.let { task ->
                                DocumentTaskCapsule(
                                    task = task,
                                    onClick = { navigateTo(MainTab.DocumentRecognition) }
                                )
                            }
                        }
                        WebDavTaskCapsule(visible = currentTab != MainTab.CloudBackup,
                            onOpen = { navigateTo(MainTab.CloudBackup) })
                    }
            }
        }
    }
}
}

@Composable
private fun ShitiSideNavigation(
    selectedTab: MainTab,
    onTabClick: (MainTab) -> Unit
) {
    NavigationRail(
        modifier = Modifier
            .width(88.dp)
            .fillMaxHeight(),
        containerColor = ShitiColors.BottomBar
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        MainTab.entries.filter { it.showInBottomBar }.forEach { tab ->
            val selected = selectedTab == tab
            NavigationRailItem(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                selected = selected,
                onClick = { onTabClick(tab) },
                icon = {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        modifier = Modifier.size(ShitiDimens.BottomNavIconSize)
                    )
                },
                label = {
                    Text(
                        text = tab.title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                alwaysShowLabel = true,
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = ShitiColors.NavIndicator,
                    unselectedIconColor = ShitiColors.TextSecondary,
                    unselectedTextColor = ShitiColors.TextSecondary
                )
            )
        }
    }
}

@Composable
internal fun ShitiBottomNavItem(
    tab: MainTab,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val motionDuration = if (QuizRepository.cardAnimationEnabled) ShitiMotion.BottomNavMillis else 0
    val indicatorColor by animateColorAsState(
        targetValue = if (selected) ShitiColors.NavIndicator else Color.Transparent,
        animationSpec = tween(durationMillis = motionDuration),
        label = "bottom_nav_indicator_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else ShitiColors.TextSecondary,
        animationSpec = tween(durationMillis = motionDuration),
        label = "bottom_nav_color"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) ShitiDimens.BottomNavIconSelectedScale else 1f,
        animationSpec = tween(durationMillis = motionDuration),
        label = "bottom_nav_icon_scale"
    )
    val indicatorScaleX by animateFloatAsState(
        targetValue = if (selected) 1f else 0.72f,
        animationSpec = tween(durationMillis = motionDuration, easing = ShitiMotion.EaseOut),
        label = "bottom_nav_indicator_scale_x"
    )
    val shape = RoundedCornerShape(ShitiRadius.Lg)

    Surface(
        modifier = modifier
            .heightIn(min = ShitiDimens.BottomNavItemHeight)
            .shitiPressScale(interactionSource)
            .clip(shape)
            .selectable(
                selected = selected,
                role = Role.Tab,
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick
            ),
        shape = shape,
        color = Color.Transparent
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ShitiDimens.BottomNavItemHorizontalPadding, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .width(ShitiDimens.BottomNavIndicatorWidth)
                    .height(ShitiDimens.BottomNavIndicatorHeight)
                    .graphicsLayer { scaleX = indicatorScaleX }
                    .background(color = indicatorColor, shape = RoundedCornerShape(ShitiRadius.Pill)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .size(ShitiDimens.BottomNavIconSize)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = tab.title,
                color = contentColor,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
