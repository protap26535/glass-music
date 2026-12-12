package com.example.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DynamicPlayerAmbientPaletteTest {

    private fun hueDistance(a: Float, b: Float): Float {
        val diff = abs(a - b) % 360f
        return if (diff > 180f) 360f - diff else diff
    }

    @Test
    fun redOrangeCharcoalArtworkCreatesDeepDepthAndCoordinatedCopperAccents() {
        // Simulates a burnt-orange / warm-red / dark-charcoal artwork
        val palette = buildDynamicPlayerAmbientPalette(
            primary = Color(0xFFB84A1E),
            secondary = Color(0xFF4A1812),
            tertiary = Color(0xFFE07A38)
        )
        val topHsv = rgbToHsv(palette.baseTop)
        val bottomHsv = rgbToHsv(palette.baseBottom)
        val glowHsv = rgbToHsv(palette.primaryGlow)
        val accentHsv = rgbToHsv(palette.accentTint)
        val secAccentHsv = rgbToHsv(palette.accentSecondary)
        val playBtnHsv = rgbToHsv(palette.playButtonTint)

        // Deep charcoal / shadowed base with natural bottom darkening
        assertTrue("Expected deep warm charcoal top, got V=${topHsv[2]}", topHsv[2] <= 0.13f)
        assertTrue("Expected deeper bottom shadow than top, got bottom=${bottomHsv[2]} top=${topHsv[2]}", bottomHsv[2] < topHsv[2])
        assertTrue("Primary glow must create strong dimensional lift over baseTop", glowHsv[2] > topHsv[2] + 0.20f)

        // All accents (progress, waveform, play button) stay in warm copper/amber/reddish family (no purple/cyan/blue)
        listOf(accentHsv, secAccentHsv, playBtnHsv).forEach { hsv ->
            assertTrue("Accent hue must stay warm (red/orange/amber), got ${hsv[0]}", hsv[0] < 45f || hsv[0] > 335f)
            assertTrue("Accent saturation must be restrained (not neon), got ${hsv[1]}", hsv[1] <= 0.68f)
        }
    }

    @Test
    fun darkDominantCoverWithVibrantSubjectStillProducesRichGlowAndDarkBase() {
        // Primary is very dark warm charcoal, secondary is burnt orange, tertiary is copper
        val palette = buildDynamicPlayerAmbientPalette(
            primary = Color(0xFF241612),
            secondary = Color(0xFFD95F24),
            tertiary = Color(0xFFE88B4D)
        )
        val topHsv = rgbToHsv(palette.baseTop)
        val glowHsv = rgbToHsv(palette.primaryGlow)
        val accentHsv = rgbToHsv(palette.accentTint)

        assertTrue("Base top remains deep dark charcoal, got V=${topHsv[2]}", topHsv[2] <= 0.12f)
        assertTrue("Glow lifts from vibrant burnt-orange subject, got V=${glowHsv[2]}", glowHsv[2] >= 0.34f)
        assertTrue("Accent follows warm orange/copper, got hue=${accentHsv[0]}", accentHsv[0] < 45f || accentHsv[0] > 335f)
    }

    @Test
    fun blueArtworkProducesDeepNavyOceanBlueAmbientAndSyncedAccents() {
        val palette = buildDynamicPlayerAmbientPalette(
            primary = Color(0xFF1D4ED8),
            secondary = Color(0xFF0F2C6B),
            tertiary = Color(0xFF38BDF8)
        )
        val topHsv = rgbToHsv(palette.baseTop)
        val glowHsv = rgbToHsv(palette.primaryGlow)
        val accentHsv = rgbToHsv(palette.accentTint)
        val playHsv = rgbToHsv(palette.playButtonTint)

        assertTrue("Expected blue glow hue (~195-245), got ${glowHsv[0]}", glowHsv[0] in 195f..250f)
        assertTrue("Expected deep blue base hue, got ${topHsv[0]}", topHsv[0] in 195f..250f)
        assertTrue("Expected coordinated blue/cyan accent, got ${accentHsv[0]}", accentHsv[0] in 190f..250f)
        assertTrue("Expected coordinated blue play button, got ${playHsv[0]}", playHsv[0] in 195f..250f)
    }

    @Test
    fun greenArtworkProducesEmeraldForestAmbient() {
        val palette = buildDynamicPlayerAmbientPalette(
            primary = Color(0xFF15803D),
            secondary = Color(0xFF0B4F2A),
            tertiary = Color(0xFF34D399)
        )
        val glowHsv = rgbToHsv(palette.primaryGlow)
        val accentHsv = rgbToHsv(palette.accentTint)
        assertTrue("Expected green hue (~120-175), got ${glowHsv[0]}", glowHsv[0] in 120f..175f)
        assertTrue("Expected green/mint accent hue, got ${accentHsv[0]}", accentHsv[0] in 120f..175f)
    }

    @Test
    fun yellowGoldArtworkStaysWarmAmberBronzeNotOlive() {
        val palette = buildDynamicPlayerAmbientPalette(
            primary = Color(0xFFEAB308),
            secondary = Color(0xFF92600A),
            tertiary = Color(0xFFFDE047)
        )
        val topHsv = rgbToHsv(palette.baseTop)
        val glowHsv = rgbToHsv(palette.primaryGlow)

        assertTrue("Shadow hue should shift warm (< 56°) to avoid olive, got ${topHsv[0]}", topHsv[0] in 28f..56f)
        assertTrue("Glow hue should stay golden/amber, got ${glowHsv[0]}", glowHsv[0] in 35f..60f)
    }

    @Test
    fun purpleArtworkProducesDeepVioletPlumAmbient() {
        val palette = buildDynamicPlayerAmbientPalette(
            primary = Color(0xFF7E22CE),
            secondary = Color(0xFF4C1D95),
            tertiary = Color(0xFFC084FC)
        )
        val glowHsv = rgbToHsv(palette.primaryGlow)
        val accentHsv = rgbToHsv(palette.accentTint)
        assertTrue("Expected purple hue (~250-300), got ${glowHsv[0]}", glowHsv[0] in 250f..300f)
        assertTrue("Expected purple accent hue (~250-300), got ${accentHsv[0]}", accentHsv[0] in 250f..300f)
    }

    @Test
    fun pinkArtworkProducesRoseMagentaAmbient() {
        val palette = buildDynamicPlayerAmbientPalette(
            primary = Color(0xFFEC4899),
            secondary = Color(0xFF9D174D),
            tertiary = Color(0xFFF472B6)
        )
        val glowHsv = rgbToHsv(palette.primaryGlow)
        assertTrue("Expected pink/rose hue (~305-355), got ${glowHsv[0]}", glowHsv[0] in 305f..355f)
    }

    @Test
    fun brownArtworkPreservesWarmEarthyCharacter() {
        val palette = buildDynamicPlayerAmbientPalette(
            primary = Color(0xFF6B4423),
            secondary = Color(0xFF3E2715),
            tertiary = Color(0xFFA47148)
        )
        val glowHsv = rgbToHsv(palette.primaryGlow)
        assertTrue("Expected warm brown hue (~15-45), got ${glowHsv[0]}", glowHsv[0] in 15f..45f)
        assertTrue("Expected earthy non-neon saturation, got ${glowHsv[1]}", glowHsv[1] in 0.40f..0.72f)
    }

    @Test
    fun multiColorArtworkPreservesDistinctPrimarySecondaryAndAccentHues() {
        val palette = buildDynamicPlayerAmbientPalette(
            primary = Color(0xFFDC2626),
            secondary = Color(0xFF2563EB),
            tertiary = Color(0xFFF59E0B)
        )
        val glowHue = rgbToHsv(palette.primaryGlow)[0]
        val secHue = rgbToHsv(palette.secondaryTone)[0]
        val accHue = rgbToHsv(palette.accentHighlight)[0]

        assertTrue("Primary glow should follow red, got $glowHue", hueDistance(glowHue, 0f) < 20f)
        assertTrue("Secondary tone should follow blue, got $secHue", hueDistance(secHue, 221f) < 20f)
        assertTrue("Accent highlight should follow amber, got $accHue", hueDistance(accHue, 38f) < 20f)
    }

    @Test
    fun grayscaleAndNearGrayscaleArtworkProducesPureNeutralCharcoalAndSilverGray() {
        val pureBw = buildDynamicPlayerAmbientPalette(
            primary = Color(0xFF888888),
            secondary = Color(0xFF444444),
            tertiary = Color(0xFFCCCCCC)
        )
        val slightWarmGray = buildDynamicPlayerAmbientPalette(
            primary = Color(0xFF6E7073),
            secondary = Color(0xFF3F4144),
            tertiary = Color(0xFFA8AAAD)
        )

        listOf(pureBw, slightWarmGray).forEach { palette ->
            val colors = listOf(
                palette.baseTop,
                palette.baseMid,
                palette.baseBottom,
                palette.primaryGlow,
                palette.secondaryTone,
                palette.accentHighlight,
                palette.bottomDepth,
                palette.accentTint,
                palette.accentSecondary,
                palette.playButtonTint,
                palette.controlBorderTint
            )
            colors.forEach { c ->
                val hsv = rgbToHsv(c)
                assertEquals("Grayscale palette must have zero saturation (no emerald/purple/cyan leak)", 0f, hsv[1], 0.001f)
            }
            assertTrue("Highlight should be lighter silver-gray than charcoal base", rgbToHsv(palette.accentHighlight)[2] > rgbToHsv(palette.baseTop)[2] + 0.30f)
        }
    }
}
