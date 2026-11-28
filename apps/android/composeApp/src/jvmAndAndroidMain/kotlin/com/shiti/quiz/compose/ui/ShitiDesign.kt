package com.shiti.quiz.compose.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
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

internal val ShitiDesktopMaxWidth = 920.dp

@Composable
internal fun ShitiScrollablePage(
    modifier: Modifier = Modifier,
    maxWidth: Dp = ShitiDesktopMaxWidth,
    verticalSpacing: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val horizontalPadding = if (this.maxWidth >= 600.dp) 24.dp else 12.dp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontalPadding, vertical = 16.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = maxWidth),
                verticalArrangement = Arrangement.spacedBy(verticalSpacing),
                content = content
            )
        }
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
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val wide = this.maxWidth >= maxWidth + 48.dp
        val horizontalPadding = if (wide) ((this.maxWidth - maxWidth) / 2).coerceAtLeast(24.dp) else if (this.maxWidth >= 600.dp) 24.dp else 12.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = resolvedListState,
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            content = content
        )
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
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions
        )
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
    val containerColor = palette?.container ?: scheme.surface
    val borderColor = palette?.border ?: scheme.outlineVariant
    val shape = RoundedCornerShape(22.dp)
    val clickModifier = if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier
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
    val shape = RoundedCornerShape(16.dp)
    val clickModifier = if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier
    Surface(
        modifier = modifier.fillMaxWidth().then(clickModifier),
        shape = shape,
        color = palette?.container ?: scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, palette?.border ?: scheme.outlineVariant.copy(alpha = 0.75f))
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
    Row(
        modifier = Modifier.fillMaxWidth(),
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
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = trailing
        )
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
    val palette = shitiTonePalette(tone)
    val icon = when (tone) {
        ShitiTone.Success -> Icons.Rounded.CheckCircle
        ShitiTone.Warning, ShitiTone.Error -> Icons.Rounded.Warning
        else -> Icons.Rounded.Info
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.container,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.content,
                modifier = Modifier.padding(top = 1.dp).size(18.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.content
                    )
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.content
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
                overflow = TextOverflow.Ellipsis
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Checkbox) { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 4.dp)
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
        shape = RoundedCornerShape(14.dp),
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
                    .clickable(enabled = enabled) { expanded = true }
                    .alpha(if (enabled) 1f else 0.55f),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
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
    val successPalette = shitiTonePalette(ShitiTone.Success)
    val errorPalette = shitiTonePalette(ShitiTone.Error)
    val shape = RoundedCornerShape(18.dp)

    val containerColor = when (resultState) {
        ShitiOptionResultState.Correct -> successPalette.container.copy(alpha = 0.78f)
        ShitiOptionResultState.Wrong -> errorPalette.container.copy(alpha = 0.78f)
        ShitiOptionResultState.Neutral -> if (selected) scheme.primaryContainer else scheme.surfaceContainerLow
    }
    val borderColor = when (resultState) {
        ShitiOptionResultState.Correct -> successPalette.accent.copy(alpha = 0.6f)
        ShitiOptionResultState.Wrong -> errorPalette.accent.copy(alpha = 0.6f)
        ShitiOptionResultState.Neutral -> if (selected) scheme.primary else scheme.outlineVariant
    }
    val badgeColor = when (resultState) {
        ShitiOptionResultState.Correct -> successPalette.accent
        ShitiOptionResultState.Wrong -> errorPalette.accent
        ShitiOptionResultState.Neutral -> if (selected) scheme.primary else scheme.surface
    }
    val badgeTextColor = when {
        resultState == ShitiOptionResultState.Correct -> scheme.onTertiary
        resultState == ShitiOptionResultState.Wrong -> scheme.onError
        selected -> scheme.onPrimary
        else -> scheme.onSurface
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = if (compact) 48.dp else 56.dp)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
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
                shape = CircleShape,
                color = badgeColor,
                border = if (!selected && resultState == ShitiOptionResultState.Neutral) BorderStroke(1.dp, scheme.outlineVariant) else null,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = badgeTextColor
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
            when (resultState) {
                ShitiOptionResultState.Correct -> Icon(Icons.Rounded.CheckCircle, contentDescription = "正确", tint = successPalette.accent, modifier = Modifier.size(20.dp))
                ShitiOptionResultState.Wrong -> Icon(Icons.Rounded.Close, contentDescription = "错误", tint = errorPalette.accent, modifier = Modifier.size(20.dp))
                ShitiOptionResultState.Neutral -> if (selected) ShitiStatusBadge("已选", ShitiTone.Primary)
            }
        }
    }
}
