package com.shiti.quiz.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object ShitiColors {
    var isDarkMode: Boolean = false

    val BgApp: Color
        get() = if (isDarkMode) Color(0xFF101A2B) else Color(0xFFF4F6FB)
    val BgElevated: Color
        get() = if (isDarkMode) Color(0xFF19273D) else Color.White
    val BgDeepFocus = Color(0xFF101A2B)

    val BgGradientTop: Color
        get() = if (isDarkMode) Color(0xFF101A2B) else Color(0xFFF4F6FB)
    val BgGradientMiddle: Color
        get() = if (isDarkMode) Color(0xFF111C2D) else Color(0xFFF4F6FB)
    val BgGradientBottom: Color
        get() = if (isDarkMode) Color(0xFF101A2B) else Color(0xFFF4F6FB)

    val CardGlass: Color
        get() = if (isDarkMode) Color(0xFF22314A) else Color(0xFFF8FAFE)
    val CardSoft: Color
        get() = if (isDarkMode) Color(0xFF19273D) else Color.White
    val CardMuted: Color
        get() = if (isDarkMode) Color(0xFF22314A) else Color(0xFFF8FAFE)
    val CardWhite84: Color
        get() = if (isDarkMode) Color(0xFF19273D) else Color.White
    val CardWhite86: Color
        get() = if (isDarkMode) Color(0xFF19273D) else Color.White
    val CardWhite78: Color
        get() = if (isDarkMode) Color(0xFF19273D) else Color.White
    val CardWhite72: Color
        get() = if (isDarkMode) Color(0xFF19273D) else Color(0xFFF8FAFE)
    val CardWhite68: Color
        get() = if (isDarkMode) Color(0xFF22314A) else Color(0xFFF8FAFE)
    val CardWhite62: Color
        get() = if (isDarkMode) Color(0xFF22314A) else Color(0xFFF8FAFE)
    val BottomBar: Color
        get() = if (isDarkMode) Color(0xFF16243A) else Color.White

    val LineSoft: Color
        get() = if (isDarkMode) Color(0xFF40516A) else Color(0xFFDFE6F2)
    val LineStrong: Color
        get() = if (isDarkMode) Color(0xFF71829F) else Color(0xFF818EA4)
    val LineSelected: Color
        get() = if (isDarkMode) Color(0xFF9BB5FF) else Color(0xFF3568E8)

    val TextPrimary: Color
        get() = if (isDarkMode) Color(0xFFF1F5FC) else Color(0xFF18243A)
    val TextSecondary: Color
        get() = if (isDarkMode) Color(0xFFBCC8DB) else Color(0xFF5D6B82)
    val TextTertiary: Color
        get() = if (isDarkMode) Color(0xFF9BAAC2) else Color(0xFF63728A)
    val TextOnBrand: Color
        get() = if (isDarkMode) Color(0xFF17233A) else Color.White
    val TextWarning: Color
        get() = if (isDarkMode) Color(0xFFFFD17D) else Color(0xFF8B5A00)
    val IconWarning: Color
        get() = if (isDarkMode) Color(0xFFFFD17D) else Color(0xFF8B5A00)

    val BrandPrimary: Color
        get() = if (isDarkMode) Color(0xFF9BB5FF) else Color(0xFF3568E8)
    val BrandDisplay: Color = Color(0xFF4F7CFF)
    val BrandPrimarySoft: Color
        get() = if (isDarkMode) Color(0xFF263B5E) else Color(0xFFEAF0FF)
    val BrandSecondary: Color
        get() = if (isDarkMode) Color(0xFFB5C8FF) else Color(0xFF224DAC)

    val OptionLabelIdle: Color
        get() = if (isDarkMode) Color(0xFF22314A) else Color(0xFFF8FAFE)

    val StateSuccess: Color
        get() = if (isDarkMode) Color(0xFF73D7A3) else Color(0xFF167347)
    val StateSuccessSoft: Color
        get() = if (isDarkMode) Color(0xFF153B2C) else Color(0xFFDDF7EA)
    val StateWarning: Color
        get() = if (isDarkMode) Color(0xFFFFD17D) else Color(0xFF8B5A00)
    val StateWarningSoft: Color
        get() = if (isDarkMode) Color(0xFF40331B) else Color(0xFFFFF4D8)
    val StateDanger: Color
        get() = if (isDarkMode) Color(0xFFFFAAA9) else Color(0xFFB9343D)
    val StateDangerSoft: Color
        get() = if (isDarkMode) Color(0xFF44282F) else Color(0xFFFEECEC)
}

object ShitiRadius {
    val Sm = 14.dp
    val Md = 18.dp
    val Lg = 24.dp
    val Xl = 30.dp
    val Pill = 999.dp
}

object ShitiSpacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 20.dp
    val Xxl = 24.dp
    val Xxxl = 32.dp
}

object ShitiDimens {
    val Hairline = 1.dp
    val PageHorizontalPadding = ShitiSpacing.Lg
    val PageVerticalPadding = ShitiSpacing.Sm

    val HeroCardHeight = 132.dp
    val HeroImageSize = 92.dp
    val HeroImageFrameSize = 100.dp
    val HeroImageFrameExtra = 8.dp
    val HeroImageAlpha = 0.92f

    val StepPillWidth = 136.dp
    val StepPillMinHeight = 28.dp
    val StepPillHorizontalPadding = 10.dp
    val StepPillVerticalPadding = 5.dp

    val StatusChipMinHeight = 32.dp
    val StatusChipHorizontalPadding = 12.dp
    val StatusChipVerticalPadding = 7.dp

    val ActionButtonMinHeight = 44.dp
    val ActionButtonIconSize = 17.dp
    val ActionButtonHorizontalPadding = 14.dp
    val ActionButtonEqualHorizontalPadding = 10.dp
    val ActionButtonIconTextGap = 7.dp
    val ActionButtonEqualIconTextGap = 6.dp
    val DisabledAlpha = 0.52f

    val OptionCardHorizontalPadding = 14.dp
    val OptionCardVerticalPadding = 14.dp
    val OptionLabelSize = 36.dp
    val OptionLabelTextGap = 12.dp

    val BottomBarHorizontalPadding = 12.dp
    val BottomBarVerticalPadding = 4.dp
    val BottomNavItemGap = 6.dp
    val BottomNavItemHeight = 56.dp
    val BottomNavItemHorizontalPadding = 4.dp
    val BottomNavIconSize = 21.dp
    val BottomNavIconSelectedScale = 1.05f

    val EmptyStateImageSize = 140.dp
    val LoadingImageSize = 112.dp
}

object ShitiMotion {
    const val PageTransitionMillis = 180
    const val PageFadeOutMillis = 90
    const val BottomNavMillis = 140
    const val OptionColorMillis = 150
    const val ExpandMillis = 200
    const val PressScaleMillis = 90
    const val HeroFloatMillis = 1700
    const val LoadingScaleMillis = 900
    const val SplashFadeMillis = 420
    const val SplashHoldMillis = 1450

    const val PageTransitionOffsetPx = 6
    val PageTransitionDp = 12.dp
    val CardRiseDp = 8.dp
    val HeroFloatDistance = 2.6.dp
    const val PressScale = 0.975f
    const val LoadingScaleMin = 0.98f
    const val LoadingScaleMax = 1.02f
    val EaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
}
