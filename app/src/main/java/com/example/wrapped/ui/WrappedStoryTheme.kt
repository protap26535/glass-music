package com.example.wrapped.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import com.example.R

val OutfitDisplayFontFamily = FontFamily(
    Font(R.font.outfit, FontWeight.Medium),
    Font(R.font.outfit, FontWeight.SemiBold),
    Font(R.font.outfit, FontWeight.Bold),
    Font(R.font.outfit, FontWeight.ExtraBold),
    Font(R.font.outfit, FontWeight.Black)
)

val DmSansBodyFontFamily = FontFamily(
    Font(R.font.dm_sans, FontWeight.Normal),
    Font(R.font.dm_sans, FontWeight.Medium),
    Font(R.font.dm_sans, FontWeight.SemiBold),
    Font(R.font.dm_sans, FontWeight.Bold)
)

// Semantic aliases preserved for clean cross-module references
val WrappedDisplayFontFamily = OutfitDisplayFontFamily
val WrappedBodyFontFamily = DmSansBodyFontFamily

/**
 * Glass Music Wrapped 2026 Visual Design System:
 * Deep charcoal-black center canvas with irregular flowing edge liquid light ribbons
 * in Cyan (#00F0FF), Electric Violet (#7B61FF), Vibrant Pink (#FF4D9D),
 * Neon Emerald (#00FF85), Thermal Orange (#FF7A00), and Warm Amber (#FFD966),
 * paired with Outfit (display/stats) + DM Sans (artist names/metadata/body).
 */
object WrappedPalette {
    // Deep matte charcoal-black center foundations
    val BgDeep = Color(0xFF0A0A0C)
    val BgSurface = Color(0xFF0E0E12)
    val BgElevated = Color(0xFF17171D)

    // Spotify-matched matte story charcoal & frosted control tokens
    val StoryCharcoal = Color(0xFF161618)
    val StoryCharcoalSurface = Color(0xFF1E1E22)
    val StoryControlSurface = Color(0xC22B2B31)
    val StoryControlBorder = Color(0x22FFFFFF)

    // Multi-band thermal & acoustic spectral contour colors
    val ThermalForest = Color(0xFF126E35)
    val ThermalEmerald = Color(0xFF1EB854)
    val ThermalCoral = Color(0xFFFF5236)
    val ThermalCobalt = Color(0xFF5674FF)
    val ThermalHotCore = Color(0xFFE6FCFF)

    val SpectralChartreuse = Color(0xFFD8F070)
    val SpectralAqua = Color(0xFF4BEEDF)
    val SpectralIndigo = Color(0xFF646BFF)

    // Translucent smoked controls & pills
    val GlassControl = Color(0xBD202028)
    val GlassSurface = Color(0xCC16161C)
    val GlassElevated = Color(0xE622222A)

    // Clean hairline separators & subtle borders
    val BorderHairline = Color(0x2EFFFFFF)
    val BorderSoft = Color(0x1CFFFFFF)
    val BorderAccentSoft = Color(0x557B61FF)

    // Exact Reference Color Palette (#00F0FF, #7B61FF, #FF4D9D, #00FF85, #FF7A00, #FFD966)
    val CyberCyan = Color(0xFF00F0FF)
    val AquaCyan = Color(0xFF00F0FF)
    val ElectricViolet = Color(0xFF7B61FF)
    val PeriwinkleViolet = Color(0xFF9F8BFF)
    val VibrantPink = Color(0xFFFF4D9D)
    val DeepMagenta = Color(0xFFFF4D9D)
    val CoralPink = Color(0xFFFF6EA6)
    val WarmCoral = Color(0xFFFF6384)
    val LiquidGreen = Color(0xFF00FF85)
    val LimeElectric = Color(0xFFD5EE68)
    val SunsetOrange = Color(0xFFFF7A00)
    val WarmAmber = Color(0xFFFFD966)
    val ElectricBlue = Color(0xFF2563EB)
    val CrimsonGlow = Color(0xFFE11D48)

    // Text hierarchy
    val OffWhite = Color(0xFFF8FAFC)
    val PureWhite = Color(0xFFFFFFFF)
    val MutedSilver = Color(0xFFA6A6A6)

    // Semantic aliases
    val PrimaryHighlight = LimeElectric
    val DeepViolet = ElectricViolet
    val SophisticatedCyan = CyberCyan
    val DustyRose = CoralPink
    val SageEmerald = LiquidGreen
    val NeonPurple = ElectricViolet
    val NeonMagenta = VibrantPink
}

object WrappedTypography {
    val eyebrow = TextStyle(
        fontFamily = DmSansBodyFontFamily,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.6.sp
    )

    val displayHero = TextStyle(
        fontFamily = OutfitDisplayFontFamily,
        fontSize = 35.sp,
        fontWeight = FontWeight.ExtraBold,
        lineHeight = 40.sp,
        letterSpacing = (-1.0).sp
    )

    val displayTitle = TextStyle(
        fontFamily = OutfitDisplayFontFamily,
        fontSize = 27.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 32.sp,
        letterSpacing = (-0.55).sp
    )

    val headline = TextStyle(
        fontFamily = OutfitDisplayFontFamily,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 27.sp,
        letterSpacing = (-0.35).sp
    )

    val statHero = TextStyle(
        fontFamily = OutfitDisplayFontFamily,
        fontSize = 68.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = (-2.4).sp
    )

    val rankTitle = TextStyle(
        fontFamily = OutfitDisplayFontFamily,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp
    )

    val cardTitle = TextStyle(
        fontFamily = OutfitDisplayFontFamily,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 20.sp,
        letterSpacing = (-0.15).sp
    )

    val body = TextStyle(
        fontFamily = DmSansBodyFontFamily,
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 21.sp
    )

    val bodyMedium = TextStyle(
        fontFamily = DmSansBodyFontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 19.sp
    )

    val caption = TextStyle(
        fontFamily = DmSansBodyFontFamily,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 17.sp
    )

    val micro = TextStyle(
        fontFamily = DmSansBodyFontFamily,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp
    )
}

object WrappedMotion {
    val LiquidEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    fun slideOffsetSpring() = spring<IntOffset>(
        dampingRatio = 0.88f,
        stiffness = 380f
    )

    fun storySlideSpring() = spring<IntOffset>(
        dampingRatio = 0.86f,
        stiffness = 420f
    )

    fun storyGestureReturnSpring() = spring<Float>(
        dampingRatio = 0.80f,
        stiffness = 480f
    )

    fun storyScaleSpring() = spring<Float>(
        dampingRatio = 0.88f,
        stiffness = 420f
    )

    fun storyFadeInTween() = tween<Float>(
        durationMillis = 240,
        easing = LiquidEase
    )

    fun storyFadeOutTween() = tween<Float>(
        durationMillis = 180,
        easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)
    )

    fun cardFlipSpring() = spring<Float>(
        dampingRatio = 0.78f,
        stiffness = 280f
    )

    fun subtlePopSpring() = spring<Float>(
        dampingRatio = 0.84f,
        stiffness = 340f
    )

    fun tactilePressSpring() = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 520f
    )

    fun gentleRevealTween(durationMs: Int = 480) = tween<Float>(
        durationMillis = durationMs,
        easing = LiquidEase
    )

    fun staggeredEntranceTween(durationMs: Int = 460, delayMs: Int = 0) = tween<Float>(
        durationMillis = durationMs,
        delayMillis = delayMs,
        easing = LiquidEase
    )
}
