package com.dockhand.mobile.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Faithful dark design tokens mirroring Dockhand Mobile (iOS).
 * Pure OLED black canvas, translucent dark cards with hairline glass borders,
 * iOS system semantic accents, and zero Material Design styling.
 */
object DockColors {
    val Background = Color(0xFF000000)
    val BackgroundElevated = Color(0xFF0B0D14)
    val CardSurface = Color(0xFF161618)
    val CardSurfaceElevated = Color(0xFF1C1C1E)
    val InnerSurface = Color(0xFF252528)
    val InnerSurfaceStrong = Color(0xFF2C2C2E)
    val GlassBarSurface = Color(0xEB18181B)
    val GlassHighlight = Color(0x24FFFFFF)
    val Hairline = Color(0x16FFFFFF)
    val HairlineStrong = Color(0x24FFFFFF)
    val Separator = Color(0x14FFFFFF)

    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF98989F)
    val TextTertiary = Color(0xFF636366)

    val Blue = Color(0xFF0A84FF)
    val BlueDeep = Color(0xFF007AFF)
    val BlueTintBg = Color(0x240A84FF)

    val Green = Color(0xFF30D158)
    val GreenTintBg = Color(0x2430D158)

    val Orange = Color(0xFFFF9F0A)
    val OrangeTintBg = Color(0x26FF9F0A)
    val AmberButtonBg = Color(0xFF3D240B)

    val Red = Color(0xFFFF453A)
    val RedTintBg = Color(0x24FF453A)
    val DestructiveSurface = Color(0xFF271819)

    val Purple = Color(0xFFBF5AF2)
    val Pink = Color(0xFFFF375F)
}

object DockTypography {
    val LargeTitle = TextStyle(
        fontSize = 34.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.Bold,
        color = DockColors.TextPrimary,
        letterSpacing = (-0.4).sp
    )
    val Title2 = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        color = DockColors.TextPrimary,
        letterSpacing = (-0.2).sp
    )
    val Title3 = TextStyle(
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        color = DockColors.TextPrimary
    )
    val Headline = TextStyle(
        fontSize = 16.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold,
        color = DockColors.TextPrimary
    )
    val Body = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        color = DockColors.TextPrimary
    )
    val Subheadline = TextStyle(
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal,
        color = DockColors.TextPrimary
    )
    val Footnote = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
        color = DockColors.TextSecondary
    )
    val Caption = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        color = DockColors.TextSecondary
    )
    val Caption2 = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = DockColors.TextSecondary
    )
    val Mono = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFamily = FontFamily.Monospace,
        color = DockColors.TextPrimary
    )
    val MonoSmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFamily = FontFamily.Monospace,
        color = DockColors.TextSecondary
    )
}
