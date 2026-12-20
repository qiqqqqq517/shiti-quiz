package com.shiti.quiz.compose.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyStore

/** 与 Android 原生 ShitiTypography 保持同一套字号与字重。 */
internal fun desktopTypography(): Typography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp)
)

@Composable
public fun ShitiDesktopTheme(
    database: QuizDatabase,
    content: @Composable () -> Unit
) {
    val store = StudyStore(database)
    val theme = desktopThemeMode(store)
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val accent = store.setting("desktop_accent_color", "blue")
    MaterialTheme(
        colorScheme = desktopColorScheme(dark, accent),
        typography = desktopTypography(),
        shapes = desktopShapes(),
        content = content
    )
}

/** 与 Android ShitiRadius 对应：卡片 24dp、输入与次级容器 18dp。 */
internal fun desktopShapes(): Shapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

internal fun resolveDesktopThemeMode(saved: String, legacyDark: Boolean): String =
    saved.takeIf { it in setOf("system", "light", "dark") } ?: if (legacyDark) "dark" else "system"

internal fun desktopThemeMode(store: StudyStore): String =
    resolveDesktopThemeMode(store.setting("desktop_theme_mode"), store.setting("dark_theme_enabled") == "true")

internal fun desktopAccentSwatchColor(accent: String, dark: Boolean = false): Color =
    accentPaletteFor(accent).let { if (dark) it.darkPrimary else it.lightPrimary }

private fun accentPaletteFor(accent: String): AccentPalette = when (accent) {
    "green" -> AccentPalette(
        lightPrimary = Color(0xFF28684A),
        lightContainer = Color(0xFFDDF7EA),
        lightOnContainer = Color(0xFF135A36),
        darkPrimary = Color(0xFF73D7A3),
        darkContainer = Color(0xFF153B2C),
        darkOnContainer = Color(0xFFC3F6D5)
    )
    "purple" -> AccentPalette(
        lightPrimary = Color(0xFF68458C),
        lightContainer = Color(0xFFF0EAF7),
        lightOnContainer = Color(0xFF51346E),
        darkPrimary = Color(0xFFDAB9FF),
        darkContainer = Color(0xFF39264D),
        darkOnContainer = Color(0xFFEFD9FF)
    )
    "orange" -> AccentPalette(
        lightPrimary = Color(0xFF8A4800),
        lightContainer = Color(0xFFFFF0DA),
        lightOnContainer = Color(0xFF744100),
        darkPrimary = Color(0xFFFFD0A8),
        darkContainer = Color(0xFF4B3020),
        darkOnContainer = Color(0xFFFFE1C8)
    )
    else -> AccentPalette(
        lightPrimary = Color(0xFF3568E8),
        lightContainer = Color(0xFFEAF0FF),
        lightOnContainer = Color(0xFF224DAC),
        darkPrimary = Color(0xFF9BB5FF),
        darkContainer = Color(0xFF263B5E),
        darkOnContainer = Color(0xFFDCE6FF)
    )
}

internal fun desktopColorScheme(dark: Boolean, accent: String): ColorScheme {
    val palette = accentPaletteFor(accent)

    return if (dark) {
        darkColorScheme(
            primary = palette.darkPrimary,
            onPrimary = Color(0xFF17233A),
            primaryContainer = palette.darkContainer,
            onPrimaryContainer = palette.darkOnContainer,
            secondary = Color(0xFFB5C8FF),
            onSecondary = Color(0xFF17233A),
            secondaryContainer = palette.darkContainer,
            onSecondaryContainer = palette.darkOnContainer,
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
            surfaceVariant = Color(0xFF22314A),
            onSurfaceVariant = Color(0xFFBCC8DB),
            inverseSurface = Color(0xFFE7ECF6),
            inverseOnSurface = Color(0xFF18243A),
            inversePrimary = Color(0xFF3568E8),
            outline = Color(0xFF71829F),
            outlineVariant = Color(0xFF40516A),
            surfaceBright = Color(0xFF293850),
            surfaceDim = Color(0xFF101A2B),
            surfaceContainer = Color(0xFF19273D),
            surfaceContainerHigh = Color(0xFF22314A),
            surfaceContainerHighest = Color(0xFF293850),
            surfaceContainerLow = Color(0xFF151F32),
            surfaceContainerLowest = Color(0xFF0D1626)
        )
    } else {
        lightColorScheme(
            primary = palette.lightPrimary,
            onPrimary = Color.White,
            primaryContainer = palette.lightContainer,
            onPrimaryContainer = palette.lightOnContainer,
            secondary = Color(0xFF2F63DE),
            onSecondary = Color.White,
            secondaryContainer = palette.lightContainer,
            onSecondaryContainer = palette.lightOnContainer,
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
            surfaceVariant = Color(0xFFF8FAFE),
            onSurfaceVariant = Color(0xFF5D6B82),
            inverseSurface = Color(0xFF26364F),
            inverseOnSurface = Color(0xFFF1F5FC),
            inversePrimary = Color(0xFF9BB5FF),
            outline = Color(0xFF818EA4),
            outlineVariant = Color(0xFFDFE6F2),
            surfaceBright = Color.White,
            surfaceDim = Color(0xFFE7ECF6),
            surfaceContainer = Color(0xFFF4F6FB),
            surfaceContainerHigh = Color(0xFFF1F4FA),
            surfaceContainerHighest = Color(0xFFEBF0F8),
            surfaceContainerLow = Color(0xFFF8FAFE),
            surfaceContainerLowest = Color.White
        )
    }
}

private data class AccentPalette(
    val lightPrimary: Color,
    val lightContainer: Color,
    val lightOnContainer: Color,
    val darkPrimary: Color,
    val darkContainer: Color,
    val darkOnContainer: Color
)
