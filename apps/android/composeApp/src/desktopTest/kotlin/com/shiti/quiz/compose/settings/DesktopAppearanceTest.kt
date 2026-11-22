package com.shiti.quiz.compose.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import androidx.compose.ui.graphics.luminance

class DesktopAppearanceTest {
    @Test fun appAndSettingsShareTheSystemDefaultAndLegacyDarkFallback() {
        assertEquals("system", resolveDesktopThemeMode("", false))
        assertEquals("dark", resolveDesktopThemeMode("", true))
        assertEquals("light", resolveDesktopThemeMode("light", true))
        assertEquals("system", resolveDesktopThemeMode("system", true))
    }

    @Test fun darkAndLightSchemesBothConsumeEverySelectedAccent() {
        for (dark in listOf(false, true)) {
            val schemes = listOf("blue", "green", "purple", "orange").map { desktopColorScheme(dark, it) }
            assertEquals(4, schemes.map { it.primary }.distinct().size)
            assertEquals(4, schemes.map { it.primaryContainer }.distinct().size)
            assertNotEquals(schemes[0].primary, schemes[1].primary)
            schemes.forEach { scheme ->
                assertEquals(scheme.primaryContainer, scheme.secondaryContainer)
                assertEquals(scheme.onPrimaryContainer, scheme.onSecondaryContainer)
                val high = maxOf(scheme.primary.luminance(), scheme.onPrimary.luminance())
                val low = minOf(scheme.primary.luminance(), scheme.onPrimary.luminance())
                assertTrue((high + 0.05f) / (low + 0.05f) >= 4.5f)
            }
        }
    }

    @Test fun lightBlueSchemeUsesSkyBlueSemanticPalette() {
        val scheme = desktopColorScheme(dark = false, accent = "blue")

        assertEquals(androidx.compose.ui.graphics.Color(0xFF3568E8), scheme.primary)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFF4F6FB), scheme.background)
        assertEquals(androidx.compose.ui.graphics.Color.White, scheme.onPrimary)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFFFFFF), scheme.surface)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF18243A), scheme.onSurface)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF5D6B82), scheme.onSurfaceVariant)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFEAF0FF), scheme.primaryContainer)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF224DAC), scheme.onPrimaryContainer)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFB9343D), scheme.error)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFEECEC), scheme.errorContainer)
    }

    @Test fun darkBlueSchemeUsesSkyBlueSemanticPalette() {
        val scheme = desktopColorScheme(dark = true, accent = "blue")

        assertEquals(androidx.compose.ui.graphics.Color(0xFF9BB5FF), scheme.primary)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF17233A), scheme.onPrimary)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF101A2B), scheme.background)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF19273D), scheme.surface)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFF1F5FC), scheme.onSurface)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFBCC8DB), scheme.onSurfaceVariant)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF263B5E), scheme.primaryContainer)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFDCE6FF), scheme.onPrimaryContainer)
    }

    @Test fun textAndInteractiveColorsMeetAaContrastOnTheirContainers() {
        for (dark in listOf(false, true)) {
            for (accent in listOf("blue", "green", "purple", "orange")) {
                val scheme = desktopColorScheme(dark, accent)
                assertContrastAtLeastAa(scheme.primary, scheme.onPrimary)
                assertContrastAtLeastAa(scheme.secondary, scheme.onSecondary)
                assertContrastAtLeastAa(scheme.tertiary, scheme.onTertiary)
                assertContrastAtLeastAa(scheme.surface, scheme.onSurface)
                assertContrastAtLeastAa(scheme.surface, scheme.onSurfaceVariant)
                assertContrastAtLeastAa(scheme.surfaceVariant, scheme.onSurfaceVariant)
                assertContrastAtLeastAa(scheme.primaryContainer, scheme.onPrimaryContainer)
                assertContrastAtLeastAa(scheme.secondaryContainer, scheme.onSecondaryContainer)
                assertContrastAtLeastAa(scheme.tertiaryContainer, scheme.onTertiaryContainer)
                assertContrastAtLeastAa(scheme.errorContainer, scheme.onErrorContainer)
                assertContrastAtLeastThreeToOne(scheme.surface, scheme.outline)
                assertContrastAtLeastThreeToOne(scheme.background, scheme.outline)
            }
        }
    }

    private fun assertContrastAtLeastAa(background: androidx.compose.ui.graphics.Color, foreground: androidx.compose.ui.graphics.Color) {
        val high = maxOf(background.luminance(), foreground.luminance())
        val low = minOf(background.luminance(), foreground.luminance())
        assertTrue((high + 0.05f) / (low + 0.05f) >= 4.5f)
    }

    private fun assertContrastAtLeastThreeToOne(background: androidx.compose.ui.graphics.Color, foreground: androidx.compose.ui.graphics.Color) {
        val high = maxOf(background.luminance(), foreground.luminance())
        val low = minOf(background.luminance(), foreground.luminance())
        assertTrue((high + 0.05f) / (low + 0.05f) >= 3f)
    }
}
