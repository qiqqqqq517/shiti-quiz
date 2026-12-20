package com.shiti.quiz.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.state.DEFAULT_BANK_GROUP_NAME
import com.shiti.quiz.state.QuizBank
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiRadius

internal data class ShitiScopeOption(
    val key: String,
    val title: String,
    val desc: String
)

/** Shared grouped scope selector dialog used by WrongBook, Favorites, Records, and Search. */
@Composable
internal fun ShitiScopeDialog(
    title: String,
    headerOptions: List<ShitiScopeOption>,
    banks: List<QuizBank>,
    selectedScopeKey: String,
    bankKeyProvider: (QuizBank) -> String,
    bankDescProvider: (QuizBank) -> String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val groupedBanks = banks
        .groupBy { it.groupName.ifBlank { DEFAULT_BANK_GROUP_NAME } }
        .entries
        .sortedBy { entry -> if (entry.key == DEFAULT_BANK_GROUP_NAME) "" else entry.key }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ShitiColors.DialogSurface,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                headerOptions.forEach { option ->
                    ShitiScopeOptionRow(
                        title = option.title,
                        desc = option.desc,
                        selected = selectedScopeKey == option.key,
                        onClick = { onSelect(option.key) }
                    )
                }
                groupedBanks.forEach { entry ->
                    Box(modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)) {
                        Text(
                            text = entry.key,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    entry.value.forEach { bank ->
                        val key = bankKeyProvider(bank)
                        ShitiScopeOptionRow(
                            title = bank.name,
                            desc = bankDescProvider(bank),
                            selected = selectedScopeKey == key,
                            onClick = { onSelect(key) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭", fontWeight = FontWeight.SemiBold) }
        }
    )
}

@Composable
private fun ShitiScopeOptionRow(
    title: String,
    desc: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val motionDuration = if (QuizRepository.cardAnimationEnabled) ShitiMotion.OptionColorMillis else 0
    val bgColor by animateColorAsState(
        targetValue = if (selected) ShitiColors.BrandPrimarySoft else ShitiColors.CardInnerSurface,
        animationSpec = tween(motionDuration),
        label = "scope_row_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) ShitiColors.LineSelected.copy(alpha = 0.6f) else ShitiColors.LineSoft,
        animationSpec = tween(motionDuration),
        label = "scope_row_border"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .shitiNoRippleClickable(role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(ShitiRadius.Md),
        color = bgColor,
        border = BorderStroke(
            if (selected) 1.3.dp else ShitiDimens.Hairline,
            borderColor
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (desc.isNotBlank()) {
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Done,
                    contentDescription = "已选择",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
