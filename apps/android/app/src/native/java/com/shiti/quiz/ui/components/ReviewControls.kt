package com.shiti.quiz.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiti.quiz.state.QuizRepository
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiMotion
import com.shiti.quiz.ui.theme.ShitiRadius

@Composable
internal fun ReviewTypeChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val motionDuration = if (QuizRepository.cardAnimationEnabled) ShitiMotion.OptionColorMillis else 0
    val bgColor by animateColorAsState(
        targetValue = if (selected) ShitiColors.BrandPrimarySoft else ShitiColors.CardInnerSurface,
        animationSpec = tween(motionDuration),
        label = "review_type_chip_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) ShitiColors.LineSelected.copy(alpha = 0.55f) else ShitiColors.LineSoft,
        animationSpec = tween(motionDuration),
        label = "review_type_chip_border"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else ShitiColors.TextSecondary,
        animationSpec = tween(motionDuration),
        label = "review_type_chip_text"
    )

    Surface(
        modifier = Modifier
            .defaultMinSize(minHeight = 34.dp)
            .shitiNoRippleClickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = bgColor,
        border = BorderStroke(ShitiDimens.Hairline, borderColor)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun ReviewCompactButton(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    val motionDuration = if (QuizRepository.cardAnimationEnabled) ShitiMotion.OptionColorMillis else 0
    val bgColor by animateColorAsState(
        targetValue = if (primary) MaterialTheme.colorScheme.primary else ShitiColors.CardSoft,
        animationSpec = tween(motionDuration),
        label = "review_compact_btn_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (primary) MaterialTheme.colorScheme.primary else ShitiColors.LineStrong,
        animationSpec = tween(motionDuration),
        label = "review_compact_btn_border"
    )
    val iconColor by animateColorAsState(
        targetValue = if (primary) ShitiColors.TextOnBrand else MaterialTheme.colorScheme.primary,
        animationSpec = tween(motionDuration),
        label = "review_compact_btn_icon"
    )
    val textColor by animateColorAsState(
        targetValue = if (primary) ShitiColors.TextOnBrand else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(motionDuration),
        label = "review_compact_btn_text"
    )

    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 38.dp)
            .shitiNoRippleClickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(ShitiRadius.Pill),
        color = bgColor,
        border = BorderStroke(ShitiDimens.Hairline, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = iconColor
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = text,
                color = textColor,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
