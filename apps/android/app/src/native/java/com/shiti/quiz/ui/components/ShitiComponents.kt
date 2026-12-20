package com.shiti.quiz.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shiti.quiz.R
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiRadius
import com.shiti.quiz.ui.theme.ShitiSpacing


@Composable
fun ShitiIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = ShitiColors.IconBadgePrimary,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    cornerRadius: Dp = 12.dp
) {
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun ShitiDangerConfirmDialog(
    title: String,
    message: String,
    confirmText: String = "确认",
    dismissText: String = "取消",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ShitiColors.DialogSurface,
        icon = {
            ShitiIconBadge(
                icon = Icons.Rounded.WarningAmber,
                tint = ShitiColors.StateDanger,
                containerColor = ShitiColors.IconBadgeDanger,
                size = 48.dp,
                iconSize = 24.dp,
                cornerRadius = 16.dp
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(ShitiRadius.Pill),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ShitiColors.StateDanger,
                    contentColor = ShitiColors.TextOnBrand
                )
            ) {
                Text(confirmText, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(dismissText, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
private fun Modifier.cardRiseMotion(enabled: Boolean): Modifier {
    if (!enabled) return this

    val risePx = with(LocalDensity.current) { ShitiMotion.CardRiseDp.toPx() }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = ShitiMotion.PageTransitionMillis, easing = ShitiMotion.EaseOut)
        )
    }

    return graphicsLayer {
        val value = progress.value
        translationY = risePx * (1f - value)
        alpha = 0.90f + 0.10f * value
    }
}

@Composable
fun ShitiHeader(
    kicker: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Sm)
    ) {
        if (kicker.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(13.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(ShitiRadius.Pill)
                        )
                )
                Text(
                    text = kicker,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
        if (title.isNotBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ShitiBrandHeroCard(
    modifier: Modifier = Modifier,
    gradientColors: List<Color> = listOf(
        ShitiColors.HeroBlueStart,
        ShitiColors.HeroBlueMid,
        ShitiColors.HeroBlueEnd
    ),
    shadowColor: Color = ShitiColors.HeroBlueStart,
    contentPadding: Dp = ShitiSpacing.Lg,
    animated: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(26.dp)
    val shadowModifier = if (!ShitiColors.isDarkMode) {
        Modifier.shadow(
            elevation = 10.dp,
            shape = shape,
            clip = false,
            ambientColor = shadowColor.copy(alpha = 0.20f),
            spotColor = shadowColor.copy(alpha = 0.30f)
        )
    } else {
        Modifier
    }
    val border = if (ShitiColors.isDarkMode) {
        BorderStroke(ShitiDimens.Hairline, Color.White.copy(alpha = 0.12f))
    } else {
        null
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .cardRiseMotion(animated && QuizRepository.cardAnimationEnabled)
            .then(shadowModifier),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = border,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(brush = Brush.linearGradient(colors = gradientColors))
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.11f),
                    radius = size.maxDimension * 0.42f,
                    center = Offset(size.width * 0.92f, size.height * 0.08f)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.07f),
                    radius = size.maxDimension * 0.30f,
                    center = Offset(size.width * 0.06f, size.height * 0.96f)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                content = content
            )
        }
    }
}

@Composable
fun ShitiProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    trackColor: Color = ShitiColors.CardInnerSurface,
    fillStartColor: Color = MaterialTheme.colorScheme.primary,
    fillEndColor: Color = ShitiColors.BrandDisplay
) {
    val clamped = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(
            durationMillis = if (QuizRepository.cardAnimationEnabled) 260 else 0,
            easing = ShitiMotion.EaseOut
        ),
        label = "shiti_progress_bar"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(ShitiRadius.Pill))
            .background(trackColor)
    ) {
        if (animatedProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress)
                    .height(height)
                    .clip(RoundedCornerShape(ShitiRadius.Pill))
                    .background(
                        brush = Brush.horizontalGradient(
                            colors = listOf(fillStartColor, fillEndColor)
                        )
                    )
            )
        }
    }
}

@Composable
fun ShitiScoreRing(
    fraction: Float,
    centerValue: String,
    centerLabel: String,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    strokeWidth: Dp = 9.dp,
    ringColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = Color.White.copy(alpha = 0.22f),
    valueColor: Color = Color.White,
    labelColor: Color = Color.White.copy(alpha = 0.82f)
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(
            durationMillis = if (QuizRepository.cardAnimationEnabled) 420 else 0,
            easing = ShitiMotion.EaseOut
        ),
        label = "shiti_score_ring"
    )
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (animatedFraction > 0f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animatedFraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerValue,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1
            )
            if (centerLabel.isNotBlank()) {
                Text(
                    text = centerLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = labelColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    contentPadding: Dp = ShitiSpacing.Lg,
    containerColor: Color = ShitiColors.CardSoft,
    borderColor: Color = ShitiColors.LineSoft,
    elevated: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(ShitiRadius.Lg)
    val shadowModifier = if (elevated && !ShitiColors.isDarkMode) {
        Modifier.shadow(
            elevation = ShitiDimens.CardElevationLight,
            shape = shape,
            clip = false,
            ambientColor = ShitiColors.CardShadow.copy(alpha = 0.08f),
            spotColor = ShitiColors.CardShadow.copy(alpha = 0.12f)
        )
    } else {
        Modifier
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .cardRiseMotion(animated && QuizRepository.cardAnimationEnabled)
            .then(shadowModifier),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(ShitiDimens.Hairline, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}


@Composable
fun StatusChip(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false
) {
    val motionDuration = if (QuizRepository.cardAnimationEnabled) ShitiMotion.OptionColorMillis else 0
    val bgColor by animateColorAsState(
        targetValue = if (selected) ShitiColors.BrandPrimarySoft else ShitiColors.CardInnerSurface,
        animationSpec = tween(motionDuration),
        label = "status_chip_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) ShitiColors.LineSelected.copy(alpha = 0.45f) else ShitiColors.LineSoft,
        animationSpec = tween(motionDuration),
        label = "status_chip_border"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else ShitiColors.TextSecondary,
        animationSpec = tween(motionDuration),
        label = "status_chip_text"
    )

    Surface(
        modifier = modifier.defaultMinSize(minHeight = ShitiDimens.StatusChipMinHeight),
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = bgColor,
        border = BorderStroke(ShitiDimens.Hairline, borderColor)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = ShitiDimens.StatusChipHorizontalPadding, vertical = ShitiDimens.StatusChipVerticalPadding),
            color = textColor,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


@Composable
fun ActionPillButton(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    fillWidthContent: Boolean = false,
    enabled: Boolean = true,
    textMaxLines: Int = 2,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(ShitiRadius.Pill)
    val interactionSource = remember { MutableInteractionSource() }
    val motionEnabled = QuizRepository.cardAnimationEnabled
    val containerColor by animateColorAsState(
        targetValue = if (primary) MaterialTheme.colorScheme.primary else ShitiColors.CardSoft,
        animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0),
        label = "action_pill_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (primary) MaterialTheme.colorScheme.primary else ShitiColors.LineStrong,
        animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0),
        label = "action_pill_border"
    )
    val shadowModifier = if (primary && enabled && !ShitiColors.isDarkMode) {
        Modifier.shadow(
            elevation = 3.dp,
            shape = shape,
            clip = false,
            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
        )
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = ShitiDimens.ActionButtonMinHeight)
            .shitiPressScale(interactionSource, enabled = enabled)
            .then(shadowModifier)
            .clip(shape)
            .alpha(if (enabled) 1f else ShitiDimens.DisabledAlpha)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        shape = shape,
        color = containerColor,
        border = BorderStroke(ShitiDimens.Hairline, borderColor)
    ) {
        Row(
            modifier = (if (fillWidthContent) Modifier.fillMaxWidth() else Modifier)
                .defaultMinSize(minHeight = ShitiDimens.ActionButtonMinHeight)
                .padding(horizontal = if (fillWidthContent) ShitiDimens.ActionButtonEqualHorizontalPadding else ShitiDimens.ActionButtonHorizontalPadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (fillWidthContent) Arrangement.Center else Arrangement.Start
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(ShitiDimens.ActionButtonIconSize),
                tint = if (primary) ShitiColors.TextOnBrand else MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(if (fillWidthContent) ShitiDimens.ActionButtonEqualIconTextGap else ShitiDimens.ActionButtonIconTextGap))
            Text(
                text = text,
                color = if (primary) ShitiColors.TextOnBrand else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelLarge,
                maxLines = textMaxLines.coerceAtLeast(1),
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}



@Composable
fun QuizSessionExitIconButton(
    contentDescription: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = CircleShape
    val interactionSource = remember { MutableInteractionSource() }

    val shadowModifier = if (!ShitiColors.isDarkMode) {
        Modifier.shadow(
            elevation = 1.dp,
            shape = shape,
            clip = false,
            ambientColor = ShitiColors.CardShadow.copy(alpha = 0.08f),
            spotColor = ShitiColors.CardShadow.copy(alpha = 0.12f)
        )
    } else {
        Modifier
    }

    Surface(
        modifier = modifier
            .size(46.dp)
            .shitiPressScale(interactionSource)
            .then(shadowModifier)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = shape,
        color = ShitiColors.CardSoft,
        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineStrong)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ExitToApp,
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun MetricGlassCard(
    label: String,
    value: String,
    desc: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val cardModifier = if (onClick != null) modifier.shitiNoRippleClickable(onClick = onClick) else modifier
    GlassCard(modifier = cardModifier) {
        Text(
            value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(ShitiSpacing.Xs))
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (desc.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ShortcutGlassCard(
    title: String,
    icon: ImageVector,
    desc: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val cardModifier = if (onClick != null) modifier.shitiNoRippleClickable(onClick = onClick) else modifier
    GlassCard(modifier = cardModifier) {
        ShitiIconBadge(icon = icon)
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            text = desc,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

enum class QuizOptionResultStyle {
    Neutral,
    Correct,
    Wrong
}

@Composable
fun QuizOptionCard(
    label: String,
    text: String,
    selected: Boolean,
    resultStyle: QuizOptionResultStyle = QuizOptionResultStyle.Neutral,
    compact: Boolean = QuizRepository.compactOptionsEnabled,
    onClick: () -> Unit = {}
) {
    val shape = RoundedCornerShape(ShitiRadius.Lg)
    val interactionSource = remember { MutableInteractionSource() }
    val motionEnabled = QuizRepository.cardAnimationEnabled
    val isCorrect = resultStyle == QuizOptionResultStyle.Correct
    val isWrong = resultStyle == QuizOptionResultStyle.Wrong
    val rawContainerColor = when (resultStyle) {
        QuizOptionResultStyle.Correct -> ShitiColors.StateSuccessSoft.copy(alpha = if (ShitiColors.isDarkMode) 0.9f else 0.72f)
        QuizOptionResultStyle.Wrong -> ShitiColors.StateDangerSoft.copy(alpha = if (ShitiColors.isDarkMode) 0.9f else 0.72f)
        QuizOptionResultStyle.Neutral -> if (selected) ShitiColors.BrandPrimarySoft else ShitiColors.CardWhite84
    }
    val rawBorderColor = when (resultStyle) {
        QuizOptionResultStyle.Correct -> ShitiColors.StateSuccess.copy(alpha = 0.45f)
        QuizOptionResultStyle.Wrong -> ShitiColors.StateDanger.copy(alpha = 0.45f)
        QuizOptionResultStyle.Neutral -> if (selected) ShitiColors.LineSelected else ShitiColors.LineSoft
    }
    val rawLabelColor = when (resultStyle) {
        QuizOptionResultStyle.Correct -> ShitiColors.StateSuccess
        QuizOptionResultStyle.Wrong -> ShitiColors.StateDanger
        QuizOptionResultStyle.Neutral -> if (selected) MaterialTheme.colorScheme.primary else ShitiColors.OptionLabelIdle
    }
    val rawLabelTextColor = when {
        isCorrect || isWrong -> ShitiColors.TextOnBrand
        selected -> ShitiColors.TextOnBrand
        else -> MaterialTheme.colorScheme.onSurface
    }
    val containerColor by animateColorAsState(
        targetValue = rawContainerColor,
        animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0, easing = ShitiMotion.EaseOut),
        label = "quiz_option_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = rawBorderColor,
        animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0, easing = ShitiMotion.EaseOut),
        label = "quiz_option_border"
    )
    val labelColor by animateColorAsState(
        targetValue = rawLabelColor,
        animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0, easing = ShitiMotion.EaseOut),
        label = "quiz_option_label_bg"
    )
    val labelTextColor by animateColorAsState(
        targetValue = rawLabelTextColor,
        animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0, easing = ShitiMotion.EaseOut),
        label = "quiz_option_label_text"
    )
    val optionFontSize = QuizRepository.optionFontSizeSp().sp
    val optionLineHeight = QuizRepository.optionLineHeightSp().sp
    val accessibilityState = when {
        isWrong -> "已选中，回答错误"
        isCorrect -> if (selected) "已选中，正确答案" else "正确答案"
        selected -> "已选中"
        else -> "未选中"
    }

    if (compact) {
        val rawCompactColor = when {
            isCorrect -> ShitiColors.StateSuccess
            isWrong -> ShitiColors.StateDanger
            selected -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        }
        val compactContentColor by animateColorAsState(
            targetValue = rawCompactColor,
            animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0),
            label = "quiz_option_compact_color"
        )

        val compactBg by animateColorAsState(
            targetValue = when {
                isCorrect -> ShitiColors.StateSuccessSoft.copy(alpha = if (ShitiColors.isDarkMode) 0.55f else 0.65f)
                isWrong -> ShitiColors.StateDangerSoft.copy(alpha = if (ShitiColors.isDarkMode) 0.55f else 0.65f)
                selected -> ShitiColors.BrandPrimarySoft.copy(alpha = if (ShitiColors.isDarkMode) 0.55f else 0.7f)
                else -> Color.Transparent
            },
            animationSpec = tween(if (motionEnabled) ShitiMotion.OptionColorMillis else 0),
            label = "quiz_option_compact_bg"
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 42.dp)
                .shitiPressScale(interactionSource, enabled = resultStyle == QuizOptionResultStyle.Neutral)
                .clip(RoundedCornerShape(10.dp))
                .background(compactBg)
                .semantics { stateDescription = accessibilityState }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = "$label.",
                color = compactContentColor,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = optionFontSize,
                    lineHeight = optionLineHeight
                )
            )
            Spacer(Modifier.width(8.dp))
            MathText(
                text = text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = optionFontSize,
                    lineHeight = optionLineHeight
                ),
                fontWeight = if (selected || resultStyle != QuizOptionResultStyle.Neutral) FontWeight.SemiBold else FontWeight.Normal,
                color = compactContentColor
            )
        }
        return
    }

    val borderStrokeWidth = if (selected || resultStyle != QuizOptionResultStyle.Neutral) 1.4.dp else ShitiDimens.Hairline
    val labelBorderColor = if (selected || isCorrect || isWrong) Color.Transparent else ShitiColors.LineSoft

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .shitiPressScale(interactionSource, enabled = resultStyle == QuizOptionResultStyle.Neutral)
            .clip(shape)
            .semantics { stateDescription = accessibilityState }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = shape,
        color = containerColor,
        border = BorderStroke(borderStrokeWidth, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ShitiDimens.OptionCardHorizontalPadding, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = labelColor,
                border = BorderStroke(0.8.dp, labelBorderColor),
                modifier = Modifier.size(ShitiDimens.OptionLabelSize)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        color = labelTextColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.width(ShitiDimens.OptionLabelTextGap))
            MathText(
                text = text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = optionFontSize, lineHeight = optionLineHeight),
                fontWeight = if (selected || resultStyle != QuizOptionResultStyle.Neutral) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface
            )
            AnimatedVisibility(
                visible = selected && resultStyle == QuizOptionResultStyle.Neutral,
                enter = if (motionEnabled) fadeIn(tween(ShitiMotion.OptionColorMillis)) + scaleIn(tween(ShitiMotion.OptionColorMillis), initialScale = 0.85f) else EnterTransition.None,
                exit = if (motionEnabled) fadeOut(tween(ShitiMotion.PageFadeOutMillis)) + scaleOut(tween(ShitiMotion.PageFadeOutMillis), targetScale = 0.85f) else ExitTransition.None
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(8.dp))
                    StatusChip("已选", selected = true)
                }
            }
            AnimatedVisibility(
                visible = isCorrect || isWrong,
                enter = if (motionEnabled) fadeIn(tween(ShitiMotion.OptionColorMillis)) + scaleIn(tween(ShitiMotion.OptionColorMillis), initialScale = 0.78f) else EnterTransition.None,
                exit = if (motionEnabled) fadeOut(tween(ShitiMotion.PageFadeOutMillis)) + scaleOut(tween(ShitiMotion.PageFadeOutMillis), targetScale = 0.78f) else ExitTransition.None
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = if (isCorrect) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                        contentDescription = null,
                        tint = if (isCorrect) ShitiColors.StateSuccess else ShitiColors.StateDanger,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun UploadPanel(
    title: String,
    desc: String,
    icon: ImageVector
) {
    val shape = RoundedCornerShape(ShitiRadius.Lg)
    val shadowModifier = if (!ShitiColors.isDarkMode) {
        Modifier.shadow(
            elevation = ShitiDimens.CardElevationLight,
            shape = shape,
            clip = false,
            ambientColor = ShitiColors.CardShadow.copy(alpha = 0.06f),
            spotColor = ShitiColors.CardShadow.copy(alpha = 0.1f)
        )
    } else {
        Modifier
    }
    Surface(
        modifier = shadowModifier,
        shape = shape,
        color = ShitiColors.CardSoft,
        border = BorderStroke(ShitiDimens.Hairline, ShitiColors.LineSoft)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(ShitiSpacing.Xl),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ShitiIconBadge(
                icon = icon,
                size = 52.dp,
                iconSize = 26.dp,
                cornerRadius = 16.dp
            )
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun NoticeCard(
    text: String,
    warning: Boolean = true,
    renderMath: Boolean = false
) {
    val background = if (warning) ShitiColors.StateWarningSoft else ShitiColors.CardInnerSurface
    val borderColor = if (warning) ShitiColors.StateWarning.copy(alpha = 0.26f) else ShitiColors.LineSoft
    val foreground = if (warning) ShitiColors.TextWarning else MaterialTheme.colorScheme.onSurface
    val iconColor = if (warning) ShitiColors.IconWarning else MaterialTheme.colorScheme.primary
    val iconVector = if (warning) Icons.Rounded.ErrorOutline else Icons.Rounded.Info

    Surface(
        shape = RoundedCornerShape(ShitiRadius.Md),
        color = background,
        border = BorderStroke(ShitiDimens.Hairline, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = iconVector,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp)
            )
            val style = MaterialTheme.typography.bodyMedium
            val textModifier = Modifier.weight(1f)
            if (renderMath) {
                MathText(text, modifier = textModifier, style = style, color = foreground)
            } else {
                Text(text, modifier = textModifier, style = style, color = foreground)
            }
        }
    }
}

@Composable
fun IllustrationHeroCard(
    title: String,
    subtitle: String,
    @DrawableRes imageRes: Int,
    modifier: Modifier = Modifier,
    imageSize: Dp = ShitiDimens.HeroImageSize,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    val showIllustration = QuizRepository.shitiModeEnabled
    val glowAlpha = if (ShitiColors.isDarkMode) 0.45f else 0.7f

    GlassCard(
        modifier = modifier,
        contentPadding = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            ShitiColors.BrandPrimarySoft.copy(alpha = if (ShitiColors.isDarkMode) 0.22f else 0.35f)
                        )
                    )
                )
                .padding(ShitiSpacing.Lg)
                .defaultMinSize(minHeight = if (showIllustration) 0.dp else 72.dp),
            horizontalArrangement = if (showIllustration) {
                Arrangement.spacedBy(ShitiSpacing.Lg)
            } else {
                Arrangement.Center
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = if (showIllustration) Modifier.weight(1f) else Modifier.fillMaxWidth(),
                horizontalAlignment = if (showIllustration) Alignment.Start else Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Sm)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = if (showIllustration) TextAlign.Start else TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = if (showIllustration) TextAlign.Start else TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                content()
            }
            if (showIllustration) {
                val imageOffsetY = if (QuizRepository.cardAnimationEnabled) {
                    val density = LocalDensity.current
                    val floatDistancePx = with(density) { ShitiMotion.HeroFloatDistance.toPx() }
                    val heroFloat = rememberInfiniteTransition(label = "hero_illustration_float")
                    heroFloat.animateFloat(
                        initialValue = -floatDistancePx,
                        targetValue = floatDistancePx,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = ShitiMotion.HeroFloatMillis),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "hero_illustration_float_y"
                    ).value
                } else {
                    0f
                }
                Box(
                    modifier = Modifier.size(imageSize + ShitiDimens.HeroImageFrameExtra),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(imageSize * 0.96f)
                            .clip(CircleShape)
                            .background(ShitiColors.BrandPrimarySoft.copy(alpha = glowAlpha))
                    )
                    Image(
                        painter = painterResource(imageRes),
                        contentDescription = null,
                        modifier = Modifier
                            .size(imageSize + ShitiDimens.HeroImageFrameExtra)
                            .graphicsLayer { translationY = imageOffsetY }
                            .alpha(ShitiDimens.HeroImageAlpha),
                        contentScale = ContentScale.Fit
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyStateIllustration(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    @DrawableRes imageRes: Int = R.drawable.illus_empty_state_webp,
    action: (@Composable () -> Unit)? = null
) {
    GlassCard(modifier = modifier, contentPadding = ShitiSpacing.Xl) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
        ) {
            if (QuizRepository.shitiModeEnabled) {
                Box(
                    modifier = Modifier.size(ShitiDimens.EmptyStateImageSize),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(ShitiDimens.EmptyStateImageSize * 0.86f)
                            .clip(CircleShape)
                            .background(ShitiColors.BrandPrimarySoft.copy(alpha = if (ShitiColors.isDarkMode) 0.4f else 0.65f))
                    )
                    Image(
                        painter = painterResource(imageRes),
                        contentDescription = null,
                        modifier = Modifier
                            .size(ShitiDimens.EmptyStateImageSize)
                            .alpha(0.92f),
                        contentScale = ContentScale.Fit
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            action?.invoke()
        }
    }
}

@Composable
fun LoadingIllustration(
    text: String,
    @DrawableRes imageRes: Int = R.drawable.illus_loading_state_webp
) {
    val scaleValue = if (QuizRepository.cardAnimationEnabled) {
        val transition = rememberInfiniteTransition(label = "loading_illus")
        transition.animateFloat(
            initialValue = ShitiMotion.LoadingScaleMin,
            targetValue = ShitiMotion.LoadingScaleMax,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = ShitiMotion.LoadingScaleMillis),
                repeatMode = RepeatMode.Reverse
            ),
            label = "loading_scale"
        ).value
    } else {
        1f
    }

    GlassCard(contentPadding = ShitiSpacing.Xl) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
        ) {
            if (QuizRepository.shitiModeEnabled) {
                Box(
                    modifier = Modifier.size(ShitiDimens.LoadingImageSize),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(ShitiDimens.LoadingImageSize * 0.86f)
                            .clip(CircleShape)
                            .background(ShitiColors.BrandPrimarySoft.copy(alpha = if (ShitiColors.isDarkMode) 0.4f else 0.65f))
                    )
                    Image(
                        painter = painterResource(imageRes),
                        contentDescription = null,
                        modifier = Modifier
                            .size(ShitiDimens.LoadingImageSize)
                            .scale(scaleValue)
                            .alpha(0.92f),
                        contentScale = ContentScale.Fit
                    )
                }
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
