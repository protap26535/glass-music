package com.example.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Dynamic, artwork-driven ambient color palette for the Full-Screen Player.
 *
 * Separates deep shadowed canvas tones, multi-layered ambient illumination around the
 * album artwork, and coordinated restrained UI accents (waveform, progress bar, active
 * playback states, and glass edge lighting) derived strictly from the active track's artwork.
 */
@Immutable
data class PlayerAmbientPalette(
    val baseTop: Color,
    val baseMid: Color,
    val baseBottom: Color,
    val primaryGlow: Color,
    val secondaryTone: Color,
    val accentHighlight: Color,
    val bottomDepth: Color,
    val accentTint: Color,
    val accentSecondary: Color,
    val playButtonTint: Color,
    val controlBorderTint: Color
)

internal fun rgbToHsv(color: Color): FloatArray {
    val r = color.red.coerceIn(0f, 1f)
    val g = color.green.coerceIn(0f, 1f)
    val b = color.blue.coerceIn(0f, 1f)

    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val delta = maxC - minC

    val hue = when {
        delta < 1e-5f -> 0f
        maxC == r -> 60f * (((g - b) / delta) % 6f)
        maxC == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }

    val sat = if (maxC < 1e-5f) 0f else delta / maxC
    return floatArrayOf(hue, sat, maxC)
}

internal fun buildDynamicPlayerAmbientPalette(
    primary: Color,
    secondary: Color = primary,
    tertiary: Color = secondary
): PlayerAmbientPalette {
    val pHsv = rgbToHsv(primary)
    val sHsv = rgbToHsv(secondary)
    val tHsv = rgbToHsv(tertiary)

    val maxSat = max(pHsv[1], max(sHsv[1], tHsv[1]))
    val weightedSat = pHsv[1] * 0.58f + sHsv[1] * 0.27f + tHsv[1] * 0.15f

    // Grayscale / Black-and-White / Very low-saturation artwork -> Deep charcoal, graphite, silver-gray
    if (maxSat < 0.12f || (pHsv[1] < 0.11f && weightedSat < 0.12f)) {
        val avgLuma = (pHsv[2] * 0.55f + sHsv[2] * 0.30f + tHsv[2] * 0.15f).coerceIn(0.15f, 0.85f)
        val accentTint = Color.hsv(0f, 0f, 0.78f)
        return PlayerAmbientPalette(
            baseTop = Color.hsv(0f, 0f, (0.075f + avgLuma * 0.030f).coerceIn(0.065f, 0.11f)),
            baseMid = Color.hsv(0f, 0f, (0.105f + avgLuma * 0.040f).coerceIn(0.095f, 0.15f)),
            baseBottom = Color.hsv(0f, 0f, (0.042f + avgLuma * 0.018f).coerceIn(0.038f, 0.065f)),
            primaryGlow = Color.hsv(0f, 0f, (0.30f + avgLuma * 0.12f).coerceIn(0.28f, 0.44f)),
            secondaryTone = Color.hsv(0f, 0f, (0.20f + avgLuma * 0.08f).coerceIn(0.18f, 0.30f)),
            accentHighlight = Color.hsv(0f, 0f, (0.46f + avgLuma * 0.14f).coerceIn(0.42f, 0.62f)),
            bottomDepth = Color.hsv(0f, 0f, 0.038f),
            accentTint = accentTint,
            accentSecondary = Color.hsv(0f, 0f, 0.56f),
            playButtonTint = Color.hsv(0f, 0f, 0.44f),
            controlBorderTint = Color.hsv(0f, 0f, 0.84f)
        )
    }

    // Choose the strongest chromatic anchor when dominant swatch is very dark/muddy or neutral
    val rawCandidates = listOf(pHsv, sHsv, tHsv)
    val anchorBase = when {
        pHsv[1] >= 0.12f -> pHsv
        sHsv[1] >= 0.12f -> sHsv
        else -> tHsv
    }
    val anchorGlow = when {
        pHsv[1] >= 0.24f && pHsv[2] >= 0.24f -> pHsv
        sHsv[1] >= 0.24f && sHsv[2] >= 0.24f -> sHsv
        tHsv[1] >= 0.24f && tHsv[2] >= 0.24f -> tHsv
        else -> rawCandidates.maxByOrNull { it[1] * 0.65f + it[2] * 0.35f } ?: anchorBase
    }
    val anchorSecondary = when {
        sHsv[1] >= 0.14f && (hueDistanceDeg(anchorGlow[0], sHsv[0]) >= 8f || abs(anchorGlow[2] - sHsv[2]) >= 0.10f) -> sHsv
        pHsv[1] >= 0.14f && (hueDistanceDeg(anchorGlow[0], pHsv[0]) >= 8f || abs(anchorGlow[2] - pHsv[2]) >= 0.10f) -> pHsv
        tHsv[1] >= 0.14f && hueDistanceDeg(anchorGlow[0], tHsv[0]) >= 8f -> tHsv
        else -> floatArrayOf(
            wrapHue(anchorGlow[0] - 8f),
            (anchorGlow[1] * 0.92f).coerceIn(0.18f, 0.82f),
            (anchorGlow[2] * 0.72f).coerceIn(0.18f, 0.60f)
        )
    }
    val anchorAccent = when {
        tHsv[1] >= 0.16f && tHsv[2] >= 0.30f -> tHsv
        anchorGlow[1] >= 0.20f -> floatArrayOf(
            wrapHue(anchorGlow[0] + 5f),
            (anchorGlow[1] * 0.92f).coerceIn(0.20f, 0.80f),
            max(anchorGlow[2], 0.60f)
        )
        sHsv[1] >= 0.16f -> sHsv
        else -> floatArrayOf(
            wrapHue(anchorBase[0] + 6f),
            (anchorBase[1] * 0.88f).coerceIn(0.18f, 0.76f),
            max(anchorBase[2], 0.58f)
        )
    }

    val bHue = anchorBase[0]
    val bSat = anchorBase[1]
    val bVal = anchorBase[2]

    val gHue = anchorGlow[0]
    val gSat = anchorGlow[1]
    val gVal = anchorGlow[2]

    val sHue = anchorSecondary[0]
    val sSat = anchorSecondary[1]
    val sVal = anchorSecondary[2]

    val aHue = anchorAccent[0]
    val aSat = anchorAccent[1]
    val aVal = anchorAccent[2]

    // Avoid olive-green shift when darkening yellow/gold covers into deep shadow tones
    fun shadowHue(hue: Float): Float = if (hue in 45f..68f) wrapHue(hue - 10f) else hue

    // Restrained, sophisticated saturation shaping (preserves earthy/muted tones, tames neon)
    fun shapeSat(rawSat: Float, scale: Float, maxSatCap: Float): Float {
        return (rawSat * scale).coerceIn(min(rawSat, 0.18f), maxSatCap)
    }

    // Deep, sculpted canvas base (dark charcoal/shadowed tones so ambient lights bloom rather than wash out)
    val baseTop = Color.hsv(
        hue = shadowHue(bHue),
        saturation = shapeSat(bSat, 0.58f, 0.56f),
        value = (0.072f + bVal * 0.045f).coerceIn(0.068f, 0.12f)
    )
    val baseMid = Color.hsv(
        hue = shadowHue(gHue),
        saturation = shapeSat(gSat, 0.64f, 0.62f),
        value = (0.095f + gVal * 0.052f).coerceIn(0.090f, 0.15f)
    )
    val baseBottom = Color.hsv(
        hue = shadowHue(sHue),
        saturation = shapeSat(sSat, 0.48f, 0.46f),
        value = (0.040f + sVal * 0.025f).coerceIn(0.038f, 0.068f)
    )

    // Multi-layer ambient illumination tones behind & around the album artwork
    val primaryGlow = Color.hsv(
        hue = gHue,
        saturation = shapeSat(gSat, 0.86f, 0.78f),
        value = (0.34f + gVal * 0.18f).coerceIn(0.34f, 0.52f)
    )
    val secondaryTone = Color.hsv(
        hue = shadowHue(sHue),
        saturation = shapeSat(sSat, 0.80f, 0.72f),
        value = (0.21f + sVal * 0.13f).coerceIn(0.20f, 0.35f)
    )
    val accentHighlight = Color.hsv(
        hue = aHue,
        saturation = shapeSat(aSat, 0.82f, 0.74f),
        value = (0.46f + aVal * 0.18f).coerceIn(0.45f, 0.64f)
    )
    val bottomDepth = Color.hsv(
        hue = shadowHue(bHue),
        saturation = shapeSat(bSat, 0.46f, 0.44f),
        value = 0.038f
    )

    // Coordinated restrained UI accent palette (waveform, progress bar, play/pause glass, active states)
    val accentTint = Color.hsv(
        hue = aHue,
        saturation = shapeSat(aSat, 0.72f, 0.66f),
        value = (0.64f + aVal * 0.16f).coerceIn(0.64f, 0.82f)
    )
    val accentSecondary = Color.hsv(
        hue = if (hueDistanceDeg(aHue, sHue) >= 12f) sHue else wrapHue(aHue - 10f),
        saturation = shapeSat(max(sSat, aSat * 0.85f), 0.68f, 0.62f),
        value = (0.52f + sVal * 0.16f).coerceIn(0.50f, 0.70f)
    )
    val playButtonTint = Color.hsv(
        hue = gHue,
        saturation = shapeSat(gSat, 0.74f, 0.66f),
        value = (0.46f + gVal * 0.16f).coerceIn(0.45f, 0.64f)
    )
    val controlBorderTint = lerp(accentTint, Color.White, 0.24f)

    return PlayerAmbientPalette(
        baseTop = baseTop,
        baseMid = baseMid,
        baseBottom = baseBottom,
        primaryGlow = primaryGlow,
        secondaryTone = secondaryTone,
        accentHighlight = accentHighlight,
        bottomDepth = bottomDepth,
        accentTint = accentTint,
        accentSecondary = accentSecondary,
        playButtonTint = playButtonTint,
        controlBorderTint = controlBorderTint
    )
}

private fun hueDistanceDeg(h1: Float, h2: Float): Float {
    val diff = abs(h1 - h2) % 360f
    return if (diff > 180f) 360f - diff else diff
}

private fun wrapHue(hue: Float): Float {
    val mod = hue % 360f
    return if (mod < 0f) mod + 360f else mod
}

@Composable
internal fun PlayerArtworkAmbientBackdrop(
    isExpanded: Boolean,
    backdropState: LiquidGlassBackdropState,
    baseTopState: State<Color>,
    baseMidState: State<Color>,
    baseBottomState: State<Color>,
    primaryGlowState: State<Color>,
    secondaryToneState: State<Color>,
    accentHighlightState: State<Color>,
    bottomDepthState: State<Color>
) {
    val blob1XState: State<Float>
    val blob1YState: State<Float>
    val blob2XState: State<Float>
    val blob2YState: State<Float>
    val blob3XState: State<Float>
    val blob3YState: State<Float>

    if (isExpanded) {
        val infiniteTransition = rememberInfiniteTransition(label = "player_artwork_ambient_bg")
        blob1XState = infiniteTransition.animateFloat(
            initialValue = 0.46f,
            targetValue = 0.54f,
            animationSpec = infiniteRepeatable(
                animation = tween(16000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "player_ambient_blob1_x"
        )
        blob1YState = infiniteTransition.animateFloat(
            initialValue = 0.28f,
            targetValue = 0.34f,
            animationSpec = infiniteRepeatable(
                animation = tween(18000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "player_ambient_blob1_y"
        )
        blob2XState = infiniteTransition.animateFloat(
            initialValue = 0.64f,
            targetValue = 0.74f,
            animationSpec = infiniteRepeatable(
                animation = tween(20000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "player_ambient_blob2_x"
        )
        blob2YState = infiniteTransition.animateFloat(
            initialValue = 0.21f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(
                animation = tween(17000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "player_ambient_blob2_y"
        )
        blob3XState = infiniteTransition.animateFloat(
            initialValue = 0.21f,
            targetValue = 0.31f,
            animationSpec = infiniteRepeatable(
                animation = tween(22000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "player_ambient_blob3_x"
        )
        blob3YState = infiniteTransition.animateFloat(
            initialValue = 0.34f,
            targetValue = 0.42f,
            animationSpec = infiniteRepeatable(
                animation = tween(19000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "player_ambient_blob3_y"
        )
    } else {
        blob1XState = remember { mutableFloatStateOf(0.50f) }
        blob1YState = remember { mutableFloatStateOf(0.31f) }
        blob2XState = remember { mutableFloatStateOf(0.69f) }
        blob2YState = remember { mutableFloatStateOf(0.24f) }
        blob3XState = remember { mutableFloatStateOf(0.26f) }
        blob3YState = remember { mutableFloatStateOf(0.38f) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .liquidGlassBackdropSource(backdropState)
            .drawWithCache {
                val baseMidShadow = lerp(baseMidState.value, baseBottomState.value, 0.65f)
                val baseBrush = Brush.verticalGradient(
                    0.0f to baseTopState.value,
                    0.28f to baseMidState.value,
                    0.62f to baseMidShadow,
                    1.0f to baseBottomState.value
                )
                onDrawBehind {
                    drawRect(brush = baseBrush)
                }
            }
    ) {
        // Multi-layer sculpted ambient light focused around the artwork stage with natural falloff
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .dynamicBlur(46f)
        ) {
            val w = size.width
            val h = size.height
            val stageUnit = min(w, h)

            // 1. Primary dominant ambient bloom centered behind the album artwork
            drawSoftAmbientGlow(
                color = primaryGlowState.value,
                center = Offset(w * blob1XState.value, h * blob1YState.value),
                radius = stageUnit * 0.64f,
                peakAlpha = 0.72f
            )

            // 2. Asymmetric rim highlight grazing the upper-right artwork perimeter
            drawSoftAmbientGlow(
                color = accentHighlightState.value,
                center = Offset(w * blob2XState.value, h * blob2YState.value),
                radius = stageUnit * 0.42f,
                peakAlpha = 0.44f
            )

            // 3. Deeper complementary shadow-color counter-glow on the opposite flank for depth
            drawSoftAmbientGlow(
                color = secondaryToneState.value,
                center = Offset(w * blob3XState.value, h * blob3YState.value),
                radius = stageUnit * 0.48f,
                peakAlpha = 0.56f
            )

            // 4. Subtle upper environmental diffusion connecting the artwork light toward the header
            drawSoftAmbientGlow(
                color = lerp(primaryGlowState.value, baseMidState.value, 0.45f),
                center = Offset(w * 0.50f, h * 0.14f),
                radius = stageUnit * 0.52f,
                peakAlpha = 0.28f
            )

            // 5. Gentle transitional bleed into the upper-middle control boundary (no hard seam)
            drawSoftAmbientGlow(
                color = secondaryToneState.value,
                center = Offset(w * (0.68f - blob1XState.value * 0.36f), h * 0.52f),
                radius = stageUnit * 0.46f,
                peakAlpha = 0.18f
            )
        }

        // Peripheral atmospheric vignette + smooth progressive darkening toward lower player controls
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val depthColor = bottomDepthState.value
                    val stageRadius = max(size.width, size.height) * 0.68f
                    val vignetteBrush = Brush.radialGradient(
                        0.0f to Color.Transparent,
                        0.48f to Color.Transparent,
                        0.82f to depthColor.copy(alpha = 0.24f),
                        1.0f to depthColor.copy(alpha = 0.42f),
                        center = Offset(size.width * 0.5f, size.height * 0.32f),
                        radius = stageRadius
                    )
                    val depthScrim = Brush.verticalGradient(
                        0.0f to depthColor.copy(alpha = 0.16f),
                        0.22f to Color.Transparent,
                        0.46f to Color.Transparent,
                        0.64f to depthColor.copy(alpha = 0.30f),
                        0.82f to depthColor.copy(alpha = 0.56f),
                        1.0f to depthColor.copy(alpha = 0.78f)
                    )
                    onDrawBehind {
                        drawRect(brush = vignetteBrush)
                        drawRect(brush = depthScrim)
                    }
                }
        )
    }
}

private fun DrawScope.drawSoftAmbientGlow(
    color: Color,
    center: Offset,
    radius: Float,
    peakAlpha: Float
) {
    drawCircle(
        color = color.copy(alpha = peakAlpha * 0.14f),
        radius = radius,
        center = center
    )
    drawCircle(
        color = color.copy(alpha = peakAlpha * 0.24f),
        radius = radius * 0.78f,
        center = center
    )
    drawCircle(
        color = color.copy(alpha = peakAlpha * 0.36f),
        radius = radius * 0.56f,
        center = center
    )
    drawCircle(
        color = color.copy(alpha = peakAlpha * 0.44f),
        radius = radius * 0.36f,
        center = center
    )
    drawCircle(
        color = color.copy(alpha = peakAlpha * 0.40f),
        radius = radius * 0.18f,
        center = center
    )
}
