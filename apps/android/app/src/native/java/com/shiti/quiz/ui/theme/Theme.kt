package com.shiti.quiz.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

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
        outline = Color(0xFF71829F),
        outlineVariant = Color(0xFF40516A),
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
        background = Color(0xFFF4F6FB),
        onBackground = Color(0xFF18243A),
        surface = Color.White,
        onSurface = Color(0xFF18243A),
        onSurfaceVariant = Color(0xFF5D6B82),
        surfaceVariant = Color(0xFFF8FAFE),
        outline = Color(0xFF818EA4),
        outlineVariant = Color(0xFFDFE6F2),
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
        content = content
    )
}
