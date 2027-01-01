package com.dockhand.mobile.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * DevOps Dark design tokens inspired by Dockhand Web / GitHub Dark / Linear.
 * Grounded surfaces, sharp 10-12dp corners, crisp borders, and zero Material 3 or iOS bubbles.
 */
object DockColors {
    val Background = Color(0xFF0A0D12)
    val BackgroundElevated = Color(0xFF0E121A)
    val TopBarSurface = Color(0xFF0E121A)
    val BottomBarSurface = Color(0xFF0E121A)
    val CardSurface = Color(0xFF121721)
    val CardSurfaceElevated = Color(0xFF161C28)
    val InnerSurface = Color(0xFF181F2C)
    val InnerSurfaceStrong = Color(0xFF212A3B)
    val GlassBarSurface = Color(0xFF0E121A)
    val GlassHighlight = Color(0x18FFFFFF)
    val Hairline = Color(0xFF202837)
    val HairlineStrong = Color(0xFF2C3649)
    val Separator = Color(0xFF1C2331)

    val TextPrimary = Color(0xFFF0F4F8)
    val TextSecondary = Color(0xFF8B96A8)
    val TextTertiary = Color(0xFF5A6577)

    val Blue = Color(0xFF3B82F6)
    val BlueDeep = Color(0xFF2563EB)
    val BlueTintBg = Color(0x1F3B82F6)

    val Green = Color(0xFF22C55E)
    val GreenTintBg = Color(0x1E22C55E)

    val Orange = Color(0xFFF59E0B)
    val OrangeTintBg = Color(0x20F59E0B)
    val AmberButtonBg = Color(0xFF291D0B)

    val Red = Color(0xFFEF4444)
    val RedTintBg = Color(0x1FEF4444)
    val DestructiveSurface = Color(0xFF261418)

    val Purple = Color(0xFFA855F7)
    val Pink = Color(0xFFEC4899)
}

object DockTypography {
    val LargeTitle = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        color = DockColors.TextPrimary,
        letterSpacing = (-0.2).sp
    )
    val Title2 = TextStyle(
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Bold,
        color = DockColors.TextPrimary,
        letterSpacing = (-0.15).sp
    )
    val Title3 = TextStyle(
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        color = DockColors.TextPrimary
    )
    val Headline = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = DockColors.TextPrimary
    )
    val Body = TextStyle(
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        color = DockColors.TextPrimary
    )
    val Subheadline = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
        color = DockColors.TextPrimary
    )
    val Footnote = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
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
        color = DockColors.TextSecondary,
        letterSpacing = 0.4.sp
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
