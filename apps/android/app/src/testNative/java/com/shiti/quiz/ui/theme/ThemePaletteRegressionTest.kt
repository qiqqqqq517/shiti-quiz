package com.shiti.quiz.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ThemePaletteRegressionTest {
    @After
    fun resetThemeFlag() {
        ShitiColors.isDarkMode = false
    }

    @Test
    fun darkPaletteKeepsReadableTextWhenLightPaletteWasInitializedFirst() {
        val lightPalette = shitiPalette(darkTheme = false)
        val darkPalette = shitiPalette(darkTheme = true)

        assertEquals(Color(0xFF18243A), lightPalette.onBackground)
        assertEquals(Color(0xFFF1F5FC), darkPalette.onBackground)
        assertEquals(Color(0xFFF1F5FC), darkPalette.onSurface)
        assertEquals(Color(0xFFBCC8DB), darkPalette.onSurfaceVariant)
    }
}
