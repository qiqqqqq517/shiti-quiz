package com.shiti.quiz.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val ShitiShapes = Shapes(
    extraSmall = RoundedCornerShape(ShitiRadius.Sm),
    small = RoundedCornerShape(ShitiRadius.Sm),
    medium = RoundedCornerShape(ShitiRadius.Md),
    large = RoundedCornerShape(ShitiRadius.Lg),
    extraLarge = RoundedCornerShape(28.dp)
)

internal fun shitiPalette(darkTheme: Boolean) = if (darkTheme) {
    darkColorScheme(
        primary = Color(0xFF9BB5FF),
        onPrimary = Color(0xFF17233A),
        primaryContainer = Color(0xFF263B5E),
        onPrimaryContainer = Color(0xFFDCE6FF),
        secondary = Color(0xFFB5C8FF),
        onSecondary = Color(0xFF17233A),
        secondaryContainer = Color(0xFF263B5E),
        onSecondaryContainer = Color(0xFFDCE6FF),
        tertiary = Color(0xFF73D7A3),
        onTertiary = Color(0xFF153B2C),
        tertiaryContainer = Color(0xFF153B2C),
        onTertiaryContainer = Color(0xFFC3F6D5),
        error = Color(0xFFFFAAA9),
        onError = Color(0xFF44282F),
        errorContainer = Color(0xFF44282F),
        onErrorContainer = Color(0xFFFFDCDD),
        background = Color(0xFF101A2B),
        onBackground = Color(0xFFF1F5FC),
        surface = Color(0xFF19273D),
        onSurface = Color(0xFFF1F5FC),
        onSurfaceVariant = Color(0xFFBCC8DB),
        surfaceVariant = Color(0xFF22314A),
        surfaceContainerLowest = Color(0xFF0E1728),
        surfaceContainerLow = Color(0xFF152236),
        surfaceContainer = Color(0xFF19273D),
        surfaceContainerHigh = Color(0xFF1E2F49),
        surfaceContainerHighest = Color(0xFF263956),
        outline = Color(0xFF4A5E7D),
        outlineVariant = Color(0xFF2B3B55),
        inverseSurface = Color(0xFFE7ECF6),
        inverseOnSurface = Color(0xFF18243A),
        inversePrimary = Color(0xFF3568E8)
    )
} else {
    lightColorScheme(
        primary = Color(0xFF3568E8),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFEAF0FF),
        onPrimaryContainer = Color(0xFF224DAC),
        secondary = Color(0xFF224DAC),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFEAF0FF),
        onSecondaryContainer = Color(0xFF224DAC),
        tertiary = Color(0xFF167347),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFDDF7EA),
        onTertiaryContainer = Color(0xFF135A36),
        error = Color(0xFFB9343D),
        onError = Color.White,
        errorContainer = Color(0xFFFEECEC),
        onErrorContainer = Color(0xFF8E2029),
        background = Color(0xFFF4F7FC),
        onBackground = Color(0xFF18243A),
        surface = Color.White,
        onSurface = Color(0xFF18243A),
        onSurfaceVariant = Color(0xFF5D6B82),
        surfaceVariant = Color(0xFFF8FAFE),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF8FAFE),
        surfaceContainer = Color(0xFFF3F6FC),
        surfaceContainerHigh = Color(0xFFFCFDFF),
        surfaceContainerHighest = Color(0xFFEBF0FA),
        outline = Color(0xFFC5D1E4),
        outlineVariant = Color(0xFFE3EAF5),
        inverseSurface = Color(0xFF26364F),
        inverseOnSurface = Color(0xFFF1F5FC),
        inversePrimary = Color(0xFF9BB5FF)
    )
}

@Composable
fun ShitiQuizTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    ShitiColors.isDarkMode = darkTheme

    MaterialTheme(
        colorScheme = shitiPalette(darkTheme),
        typography = ShitiTypography,
        shapes = ShitiShapes,
        content = content
    )
}
