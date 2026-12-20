package com.shiti.quiz.compose.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shiti.quiz.compose.text.QuestionText

internal enum class ShitiTone {
    Neutral,
    Primary,
    Success,
    Warning,
    Error
}

internal data class ShitiTonePalette(
    val container: Color,
    val content: Color,
    val border: Color,
    val accent: Color
)

@Composable
internal fun shitiIsDarkTheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

@Composable
internal fun shitiTonePalette(tone: ShitiTone): ShitiTonePalette {
    val scheme = MaterialTheme.colorScheme
    val dark = shitiIsDarkTheme()
    return when (tone) {
        ShitiTone.Neutral -> ShitiTonePalette(
            container = scheme.surfaceContainerLow,
            content = scheme.onSurfaceVariant,
            border = scheme.outlineVariant,
            accent = scheme.onSurfaceVariant
        )
        ShitiTone.Primary -> ShitiTonePalette(
            container = scheme.primaryContainer,
            content = scheme.onPrimaryContainer,
            border = scheme.primary.copy(alpha = 0.45f),
            accent = scheme.primary
        )
        ShitiTone.Success -> ShitiTonePalette(
            container = scheme.tertiaryContainer,
            content = scheme.onTertiaryContainer,
            border = scheme.tertiary.copy(alpha = 0.45f),
            accent = scheme.tertiary
        )
        ShitiTone.Warning -> {
            val container = if (dark) Color(0xFF40331B) else Color(0xFFFFF4D8)
            val content = if (dark) Color(0xFFFFD17D) else Color(0xFF8B5A00)
            ShitiTonePalette(
                container = container,
                content = content,
                border = content.copy(alpha = 0.4f),
                accent = content
            )
        }
        ShitiTone.Error -> ShitiTonePalette(
            container = scheme.errorContainer,
            content = scheme.onErrorContainer,
            border = scheme.error.copy(alpha = 0.45f),
            accent = scheme.error
        )
    }
}

internal val LocalShitiMotionEnabled = compositionLocalOf { true }

internal data class ShitiReadingTypography(
    val stemStyle: TextStyle,
    val optionStyle: TextStyle
)

internal val LocalShitiReadingTypography = compositionLocalOf {
    ShitiReadingTypography(
        stemStyle = TextStyle.Default,
        optionStyle = TextStyle.Default
    )
}

internal object ShitiBreakpoints {
    val Compact = 600.dp
    val TwoColumn = 720.dp
    val Sidebar = 780.dp
}

internal object ShitiMotionSpec {
    const val PageEnterMillis = 170
    const val PageExitMillis = 90
    const val PageOffsetDp = 10
    const val ColorMillis = 150
    const val ExpandMillis = 200
    const val PressMillis = 90
    const val ProgressMillis = 260
    const val PressScale = 0.985f
    val EaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
}

@Composable
internal fun rememberShitiPressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean
): Float {
    val motionEnabled = LocalShitiMotionEnabled.current
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (motionEnabled && enabled && pressed) ShitiMotionSpec.PressScale else 1f,
        animationSpec = tween(durationMillis = ShitiMotionSpec.PressMillis, easing = ShitiMotionSpec.EaseOut),
        label = "shiti_press_scale"
    )
    return scale
}

@Composable
internal fun shitiAnimatedColor(targetValue: Color, label: String): Color {
    val motionEnabled = LocalShitiMotionEnabled.current
    if (!motionEnabled) return targetValue
    val animated by animateColorAsState(
        targetValue = targetValue,
        animationSpec = tween(durationMillis = ShitiMotionSpec.ColorMillis, easing = ShitiMotionSpec.EaseOut),
        label = label
    )
    return animated
}

internal fun Modifier.shitiHandCursor(enabled: Boolean = true): Modifier =
    if (enabled) pointerHoverIcon(PointerIcon.Hand) else this

internal val ShitiDesktopMaxWidth = 920.dp

@Composable
internal fun ShitiScrollablePage(
    modifier: Modifier = Modifier,
    maxWidth: Dp = ShitiDesktopMaxWidth,
    verticalSpacing: Dp = 14.dp,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit
) {
    Row(modifier = modifier.fillMaxSize().clipToBounds()) {
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxHeight()) {
            val horizontalPadding = if (this.maxWidth >= ShitiBreakpoints.Compact) 24.dp else 12.dp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPadding, vertical = 16.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier.widthIn(max = maxWidth).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(verticalSpacing),
                    content = content
                )
            }
        }
        ShitiVerticalScrollbar(scrollState, Modifier.fillMaxHeight())
    }
}

@Composable
internal fun ShitiLazyPage(
    modifier: Modifier = Modifier,
    maxWidth: Dp = ShitiDesktopMaxWidth,
    verticalSpacing: Dp = 14.dp,
    listState: LazyListState? = null,
    content: LazyListScope.() -> Unit
) {
    val resolvedListState = listState ?: rememberLazyListState()
    Row(modifier = modifier.fillMaxSize().clipToBounds()) {
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxHeight()) {
            val wide = this.maxWidth >= maxWidth + 48.dp
            val horizontalPadding = if (wide) ((this.maxWidth - maxWidth) / 2).coerceAtLeast(24.dp) else if (this.maxWidth >= ShitiBreakpoints.Compact) 24.dp else 12.dp
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = resolvedListState,
                contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(verticalSpacing),
                content = content
            )
        }
        ShitiVerticalScrollbar(resolvedListState, Modifier.fillMaxHeight())
    }
}

@Composable
internal fun ShitiPageHeader(
    kicker: String,
    title: String,
    subtitle: String = "",
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}
) {
    ResponsiveHeaderLayout(
        modifier = modifier,
        stackThreshold = ShitiBreakpoints.Compact,
        horizontalGap = 16.dp,
        verticalGap = 10.dp,
        alignTop = true,
        titleContent = { ShitiPageHeaderText(kicker, title, subtitle, Modifier.fillMaxWidth()) },
        trailingContent = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions
            )
        }
    )
}

@Composable
private fun ResponsiveHeaderLayout(
    modifier: Modifier = Modifier,
    stackThreshold: Dp,
    horizontalGap: Dp,
    verticalGap: Dp,
    alignTop: Boolean,
    titleContent: @Composable () -> Unit,
    trailingContent: @Composable () -> Unit
) {
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            titleContent()
            trailingContent()
        }
    ) { measurables, constraints ->
        val hGap = horizontalGap.roundToPx()
        val vGap = verticalGap.roundToPx()
        val threshold = stackThreshold.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val trailingPlaceable = measurables[1].measure(loose)
        val hasTrailing = trailingPlaceable.width > 0
        val stack = hasTrailing && constraints.hasBoundedWidth && (
            constraints.maxWidth < threshold || trailingPlaceable.width > constraints.maxWidth / 2
        )
        if (stack) {
            val titlePlaceable = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0))
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else maxOf(titlePlaceable.width, trailingPlaceable.width)
            val height = titlePlaceable.height + vGap + trailingPlaceable.height
            layout(width, height) {
                titlePlaceable.placeRelative(0, 0)
                trailingPlaceable.placeRelative(0, titlePlaceable.height + vGap)
            }
        } else {
            val reserved = if (hasTrailing) trailingPlaceable.width + hGap else 0
            val titleMaxWidth = if (constraints.hasBoundedWidth) (constraints.maxWidth - reserved).coerceAtLeast(0) else constraints.maxWidth
            val titlePlaceable = measurables[0].measure(constraints.copy(minWidth = 0, maxWidth = titleMaxWidth, minHeight = 0))
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else titlePlaceable.width + reserved
            val height = maxOf(titlePlaceable.height, if (hasTrailing) trailingPlaceable.height else 0)
            val titleY = if (alignTop) 0 else (height - titlePlaceable.height) / 2
            val trailingY = if (alignTop) 0 else (height - trailingPlaceable.height) / 2
            layout(width, height) {
                titlePlaceable.placeRelative(0, titleY)
                if (hasTrailing) {
                    trailingPlaceable.placeRelative(width - trailingPlaceable.width, trailingY)
                }
            }
        }
    }
}

@Composable
private fun ShitiPageHeaderText(
    kicker: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (kicker.isNotBlank()) {
            Text(
                text = kicker.uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun ShitiCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 20.dp,
    tone: ShitiTone? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val palette = tone?.let { shitiTonePalette(it) }
    val baseContainer = palette?.container ?: scheme.surface
    val baseBorder = palette?.border ?: scheme.outlineVariant
    val shape = MaterialTheme.shapes.large
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressScale = if (onClick != null) rememberShitiPressScale(interactionSource, enabled = true) else 1f
    val containerColor = shitiAnimatedColor(
        if (onClick != null && hovered) lerp(baseContainer, scheme.primary, 0.04f) else baseContainer,
        label = "shiti_card_bg"
    )
    val borderColor = shitiAnimatedColor(
        if (onClick != null && hovered) scheme.primary.copy(alpha = 0.55f) else baseBorder,
        label = "shiti_card_border"
    )
    val clickModifier = if (onClick != null) {
        Modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .hoverable(interactionSource)
            .shitiHandCursor()
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
    } else {
        Modifier
    }
    Card(
        modifier = modifier.fillMaxWidth().then(clickModifier),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
internal fun ShitiSubCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 14.dp,
    tone: ShitiTone? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val palette = tone?.let { shitiTonePalette(it) }
    val baseContainer = palette?.container ?: scheme.surfaceContainerLow
    val baseBorder = palette?.border ?: scheme.outlineVariant.copy(alpha = 0.75f)
    val shape = MaterialTheme.shapes.medium
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressScale = if (onClick != null) rememberShitiPressScale(interactionSource, enabled = true) else 1f
    val containerColor = shitiAnimatedColor(
        if (onClick != null && hovered) lerp(baseContainer, scheme.primary, 0.045f) else baseContainer,
        label = "shiti_subcard_bg"
    )
    val borderColor = shitiAnimatedColor(
        if (onClick != null && hovered) scheme.primary.copy(alpha = 0.55f) else baseBorder,
        label = "shiti_subcard_border"
    )
    val clickModifier = if (onClick != null) {
        Modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .hoverable(interactionSource)
            .shitiHandCursor()
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
    } else {
        Modifier
    }
    Surface(
        modifier = modifier.fillMaxWidth().then(clickModifier),
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
internal fun ShitiSectionHeader(
    title: String,
    icon: ImageVector? = null,
    subtitle: String = "",
    trailing: @Composable RowScope.() -> Unit = {}
) {
    ResponsiveHeaderLayout(
        stackThreshold = 420.dp,
        horizontalGap = 10.dp,
        verticalGap = 8.dp,
        alignTop = false,
        titleContent = { ShitiSectionHeaderTitle(title, icon, subtitle, Modifier.fillMaxWidth()) },
        trailingContent = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = trailing
            )
        }
    )
}

@Composable
private fun ShitiSectionHeaderTitle(
    title: String,
    icon: ImageVector?,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(modifier = Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun ShitiStatusBadge(
    text: String,
    tone: ShitiTone = ShitiTone.Neutral,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val palette = shitiTonePalette(tone)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = palette.container,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = palette.content,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun ShitiNoticeBanner(
    text: String,
    tone: ShitiTone = ShitiTone.Primary,
    modifier: Modifier = Modifier,
    title: String = ""
) {
    if (text.isBlank()) return
    val motionEnabled = LocalShitiMotionEnabled.current
    val palette = shitiTonePalette(tone)
    val containerColor = shitiAnimatedColor(palette.container, label = "notice_bg")
    val borderColor = shitiAnimatedColor(palette.border, label = "notice_border")
    val contentColor = shitiAnimatedColor(palette.content, label = "notice_content")
    val icon = when (tone) {
        ShitiTone.Success -> Icons.Rounded.CheckCircle
        ShitiTone.Warning, ShitiTone.Error -> Icons.Rounded.Warning
        else -> Icons.Rounded.Info
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (motionEnabled) Modifier.animateContentSize(tween(ShitiMotionSpec.ExpandMillis, easing = ShitiMotionSpec.EaseOut)) else Modifier),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.padding(top = 1.dp).size(18.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor
                    )
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor
                )
            }
        }
    }
}

@Composable
internal fun ShitiMetricCard(
    label: String,
    value: String,
    detail: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tone: ShitiTone = ShitiTone.Primary,
    onClick: (() -> Unit)? = null
) {
    val palette = shitiTonePalette(tone)
    ShitiCard(
        modifier = modifier,
        contentPadding = 16.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.container
            ) {
                Box(modifier = Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = palette.content,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun ShitiCheckRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    description: String = "",
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(12.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val hoverBg = shitiAnimatedColor(
        if (enabled && hovered) MaterialTheme.colorScheme.primary.copy(alpha = 0.05f) else Color.Transparent,
        label = "check_row_hover"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(hoverBg)
            .hoverable(interactionSource, enabled = enabled)
            .shitiHandCursor(enabled)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Checkbox
            ) { onCheckedChange(!checked) }
            .padding(horizontal = 6.dp, vertical = 5.dp)
            .alpha(if (enabled) 1f else 0.6f),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (description.isNotBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun ShitiSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = if (placeholder.isNotBlank()) ({ Text(placeholder) }) else null,
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { onValueChange("") }, enabled = enabled) {
                    Icon(Icons.Rounded.Close, contentDescription = "清空搜索")
                }
            }
        } else null,
        singleLine = true,
        enabled = enabled,
        shape = ShitiTextFieldShape,
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
internal fun ShitiDropdownField(
    label: String,
    selectedValue: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedTitle = options.firstOrNull { it.first == selectedValue }?.second ?: selectedValue
    val motionEnabled = LocalShitiMotionEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val scheme = MaterialTheme.colorScheme
    val borderColor = shitiAnimatedColor(
        when {
            expanded -> scheme.primary
            enabled && hovered -> scheme.primary.copy(alpha = 0.55f)
            else -> scheme.outlineVariant
        },
        label = "dropdown_border"
    )
    val containerColor = shitiAnimatedColor(
        if (enabled && hovered && !expanded) lerp(scheme.surfaceContainerLow, scheme.primary, 0.04f)
        else scheme.surfaceContainerLow,
        label = "dropdown_bg"
    )
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(
            durationMillis = if (motionEnabled) ShitiMotionSpec.ColorMillis else 0,
            easing = ShitiMotionSpec.EaseOut
        ),
        label = "dropdown_arrow_rot"
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotBlank()) {
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        Box {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .hoverable(interactionSource, enabled = enabled)
                    .shitiHandCursor(enabled)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        enabled = enabled
                    ) { expanded = true }
                    .alpha(if (enabled) 1f else 0.55f),
                shape = RoundedCornerShape(14.dp),
                color = containerColor,
                border = BorderStroke(if (expanded) 1.5.dp else 1.dp, borderColor)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = if (expanded) scheme.primary else scheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = arrowRotation }
                    )
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (value, title) ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = title,
                                fontWeight = if (value == selectedValue) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (value == selectedValue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        trailingIcon = if (value == selectedValue) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)) }
                        } else null,
                        onClick = { expanded = false; onSelect(value) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun ShitiEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    ShitiCard(modifier = modifier, contentPadding = 28.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp)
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
            if (action != null) {
                Spacer(Modifier.height(4.dp))
                action()
            }
        }
    }
}

internal enum class ShitiOptionResultState {
    Neutral,
    Correct,
    Wrong
}

@Composable
internal fun ShitiOptionCard(
    label: String,
    text: String,
    selected: Boolean,
    resultState: ShitiOptionResultState = ShitiOptionResultState.Neutral,
    enabled: Boolean = true,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val motionEnabled = LocalShitiMotionEnabled.current
    val successPalette = shitiTonePalette(ShitiTone.Success)
    val errorPalette = shitiTonePalette(ShitiTone.Error)
    val shape = RoundedCornerShape(18.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressScale = rememberShitiPressScale(interactionSource, enabled = enabled)

    val rawContainerColor = when (resultState) {
        ShitiOptionResultState.Correct -> successPalette.container.copy(alpha = 0.78f)
        ShitiOptionResultState.Wrong -> errorPalette.container.copy(alpha = 0.78f)
        ShitiOptionResultState.Neutral -> when {
            selected -> scheme.primaryContainer
            enabled && hovered -> lerp(scheme.surfaceContainerLow, scheme.primary, 0.05f)
            else -> scheme.surfaceContainerLow
        }
    }
    val rawBorderColor = when (resultState) {
        ShitiOptionResultState.Correct -> successPalette.accent.copy(alpha = 0.6f)
        ShitiOptionResultState.Wrong -> errorPalette.accent.copy(alpha = 0.6f)
        ShitiOptionResultState.Neutral -> when {
            selected -> scheme.primary
            enabled && hovered -> scheme.primary.copy(alpha = 0.55f)
            else -> scheme.outlineVariant
        }
    }
    val rawBadgeColor = when (resultState) {
        ShitiOptionResultState.Correct -> successPalette.accent
        ShitiOptionResultState.Wrong -> errorPalette.accent
        ShitiOptionResultState.Neutral -> if (selected) scheme.primary else scheme.surface
    }
    val rawBadgeTextColor = when {
        resultState == ShitiOptionResultState.Correct -> scheme.onTertiary
        resultState == ShitiOptionResultState.Wrong -> scheme.onError
        selected -> scheme.onPrimary
        else -> scheme.onSurface
    }
    val containerColor = shitiAnimatedColor(rawContainerColor, label = "option_bg")
    val borderColor = shitiAnimatedColor(rawBorderColor, label = "option_border")
    val badgeColor = shitiAnimatedColor(rawBadgeColor, label = "option_badge_bg")
    val badgeTextColor = shitiAnimatedColor(rawBadgeTextColor, label = "option_badge_text")

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = if (compact) 48.dp else 56.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .hoverable(interactionSource, enabled = enabled)
            .shitiHandCursor(enabled)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick
            ),
        shape = shape,
        color = containerColor,
        border = BorderStroke(if (selected || resultState != ShitiOptionResultState.Neutral) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = if (compact) 7.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = badgeColor,
                border = if (!selected && resultState == ShitiOptionResultState.Neutral) BorderStroke(1.dp, scheme.outlineVariant) else null,
                modifier = Modifier.defaultMinSize(minWidth = 34.dp, minHeight = 34.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = if (label.length > 2) 8.dp else 0.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = badgeTextColor,
                        maxLines = 1
                    )
                }
            }
            QuestionText(
                text = text,
                style = textStyle,
                fontWeight = if (selected || resultState != ShitiOptionResultState.Neutral) FontWeight.SemiBold else FontWeight.Normal,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            val showTrailing = resultState != ShitiOptionResultState.Neutral || selected
            AnimatedVisibility(
                visible = showTrailing,
                enter = if (motionEnabled) {
                    fadeIn(tween(ShitiMotionSpec.ColorMillis)) + scaleIn(tween(ShitiMotionSpec.ColorMillis), initialScale = 0.84f)
                } else {
                    androidx.compose.animation.EnterTransition.None
                },
                exit = if (motionEnabled) {
                    fadeOut(tween(ShitiMotionSpec.PageExitMillis)) + scaleOut(tween(ShitiMotionSpec.PageExitMillis), targetScale = 0.84f)
                } else {
                    androidx.compose.animation.ExitTransition.None
                }
            ) {
                when (resultState) {
                    ShitiOptionResultState.Correct -> Icon(Icons.Rounded.CheckCircle, contentDescription = "正确", tint = successPalette.accent, modifier = Modifier.size(20.dp))
                    ShitiOptionResultState.Wrong -> Icon(Icons.Rounded.Close, contentDescription = "错误", tint = errorPalette.accent, modifier = Modifier.size(20.dp))
                    ShitiOptionResultState.Neutral -> ShitiStatusBadge("已选", ShitiTone.Primary)
                }
            }
        }
    }
}
