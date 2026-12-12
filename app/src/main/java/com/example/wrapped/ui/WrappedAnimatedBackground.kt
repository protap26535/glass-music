package com.example.wrapped.ui

import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint as NativePaint
import android.graphics.Path as NativePath
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

enum class WrappedBackdropStyle {
    THERMAL_INTRO,
    GLOBAL_AURORA_ORB,
    CYAN_LIQUID_FLOW,
    VORTEX_CORAL_GENRE,
    LIME_ELECTRIC_WAVE,
    VIOLET_COSMOS_RINGS,
    CORAL_SUNSET_GLOW,
    CRIMSON_AMBER_ARTIST,
    FULL_SPECTRUM_FINALE
}

@Immutable
private data class WaveChromaticSet(
    val topVeilA: Color,
    val topVeilB: Color,
    val topSwellA: Color,
    val topSwellB: Color,
    val topHighlight: Color,
    val bottomVeilA: Color,
    val bottomVeilB: Color,
    val bottomSwellA: Color,
    val bottomSwellB: Color,
    val bottomHighlight: Color
)

@Immutable
private data class WaveMorphProfile(
    val topTiltSlope: Float,
    val bottomTiltSlope: Float,
    val topCrestCenter: Float,
    val bottomCrestCenter: Float,
    val topDepthRatio: Float,
    val bottomDepthRatio: Float,
    val topCurlOnLeft: Boolean,
    val bottomCurlOnLeft: Boolean,
    val harmonicSkew: Float
)

/**
 * Multi-layered flowing neon aurora wave backdrop anchored on matte charcoal (#161618).
 *
 * Renders ONLY organic top and bottom liquid light waves with soft heavily feathered blurs,
 * asymmetric swells, luminous inner highlights, and per-story color/curvature variations,
 * leaving the central typography and storytelling canvas crisp and uncluttered.
 */
@Composable
fun WrappedAnimatedBackground(
    style: WrappedBackdropStyle,
    primaryAccent: Color,
    secondaryAccent: Color,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    variationIndex: Int = 0
) {
    val palette = remember(style, primaryAccent, secondaryAccent, variationIndex) {
        resolveWaveChromaticSet(
            style = style,
            primaryAccent = primaryAccent,
            secondaryAccent = secondaryAccent,
            variationIndex = variationIndex
        )
    }
    val profile = remember(style, variationIndex) {
        resolveWaveMorphProfile(style = style, variationIndex = variationIndex)
    }

    val colorSpec = tween<Color>(durationMillis = 760, easing = WrappedMotion.LiquidEase)
    val floatSpec = tween<Float>(durationMillis = 860, easing = WrappedMotion.LiquidEase)

    val topVeilA by animateColorAsState(palette.topVeilA, colorSpec, label = "wave_top_veil_a")
    val topVeilB by animateColorAsState(palette.topVeilB, colorSpec, label = "wave_top_veil_b")
    val topSwellA by animateColorAsState(palette.topSwellA, colorSpec, label = "wave_top_swell_a")
    val topSwellB by animateColorAsState(palette.topSwellB, colorSpec, label = "wave_top_swell_b")
    val topHighlight by animateColorAsState(palette.topHighlight, colorSpec, label = "wave_top_hi")

    val bottomVeilA by animateColorAsState(palette.bottomVeilA, colorSpec, label = "wave_bot_veil_a")
    val bottomVeilB by animateColorAsState(palette.bottomVeilB, colorSpec, label = "wave_bot_veil_b")
    val bottomSwellA by animateColorAsState(palette.bottomSwellA, colorSpec, label = "wave_bot_swell_a")
    val bottomSwellB by animateColorAsState(palette.bottomSwellB, colorSpec, label = "wave_bot_swell_b")
    val bottomHighlight by animateColorAsState(palette.bottomHighlight, colorSpec, label = "wave_bot_hi")

    val topTilt by animateFloatAsState(profile.topTiltSlope, floatSpec, label = "wave_top_tilt")
    val bottomTilt by animateFloatAsState(profile.bottomTiltSlope, floatSpec, label = "wave_bot_tilt")
    val topCrest by animateFloatAsState(profile.topCrestCenter, floatSpec, label = "wave_top_crest")
    val bottomCrest by animateFloatAsState(profile.bottomCrestCenter, floatSpec, label = "wave_bot_crest")
    val topDepth by animateFloatAsState(profile.topDepthRatio, floatSpec, label = "wave_top_depth")
    val bottomDepth by animateFloatAsState(profile.bottomDepthRatio, floatSpec, label = "wave_bot_depth")
    val harmonicSkew by animateFloatAsState(profile.harmonicSkew, floatSpec, label = "wave_skew")
    val topCurlBias by animateFloatAsState(
        if (profile.topCurlOnLeft) 0.16f else 0.84f,
        floatSpec,
        label = "wave_top_curl"
    )
    val bottomCurlBias by animateFloatAsState(
        if (profile.bottomCurlOnLeft) 0.18f else 0.82f,
        floatSpec,
        label = "wave_bot_curl"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "wrapped_wave_motion")
    val flowPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 24000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wrapped_wave_flow_phase"
    )
    val glowPulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 10000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wrapped_wave_glow_pulse"
    )

    val effectivePhase = if (reducedMotion) 0.85f else flowPhase
    val glowBreath = if (reducedMotion) 0.94f else (0.90f + 0.08f * sin(glowPulsePhase))

    // Pre-allocated native drawing primitives so Canvas draw loop allocates zero Path/Paint wrappers
    val fillPath = remember { NativePath() }
    val fillPaint = remember {
        NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            this.style = NativePaint.Style.FILL
        }
    }
    val upperPoints = remember { ArrayList<Offset>(WAVE_SAMPLE_COUNT) }
    val lowerPoints = remember { ArrayList<Offset>(WAVE_SAMPLE_COUNT) }
    val globeClipPath = remember { Path() }
    val globeArcPath = remember { Path() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(WrappedPalette.StoryCharcoal)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val s1 = sin(effectivePhase)
            val c1 = cos(effectivePhase)
            val s2 = sin(effectivePhase * 0.72f + 1.25f)
            val c2 = cos(effectivePhase * 0.84f + 0.45f)

            // =========================================================================
            // 1. TOP ORGANIC LIQUID NEON WAVE (atmospheric veil -> swell -> highlight -> droplet)
            // =========================================================================
            drawEdgeAuroraWave(
                path = fillPath,
                paint = fillPaint,
                upperBuffer = upperPoints,
                lowerBuffer = lowerPoints,
                width = w,
                height = h,
                isTop = true,
                depthRatio = topDepth,
                tiltSlope = topTilt,
                crestCenter = topCrest,
                curlXRatio = topCurlBias,
                harmonicSkew = harmonicSkew,
                phaseSin = s1,
                phaseCos = c1,
                phaseAltSin = s2,
                phaseAltCos = c2,
                veilA = topVeilA,
                veilB = topVeilB,
                swellA = topSwellA,
                swellB = topSwellB,
                highlight = topHighlight,
                glowBreath = glowBreath
            )

            // =========================================================================
            // 2. BOTTOM ORGANIC LIQUID NEON WAVE (complementary counter-flow)
            // =========================================================================
            drawEdgeAuroraWave(
                path = fillPath,
                paint = fillPaint,
                upperBuffer = upperPoints,
                lowerBuffer = lowerPoints,
                width = w,
                height = h,
                isTop = false,
                depthRatio = bottomDepth,
                tiltSlope = bottomTilt,
                crestCenter = bottomCrest,
                curlXRatio = bottomCurlBias,
                harmonicSkew = harmonicSkew + 0.55f,
                phaseSin = -c1,
                phaseCos = s2,
                phaseAltSin = c2,
                phaseAltCos = -s1,
                veilA = bottomVeilA,
                veilB = bottomVeilB,
                swellA = bottomSwellA,
                swellB = bottomSwellB,
                highlight = bottomHighlight,
                glowBreath = glowBreath
            )

            // Subtle dark textured globe wireframe on Global Community overview slides
            if (style == WrappedBackdropStyle.GLOBAL_AURORA_ORB) {
                drawSubtleGlobalOrbSilhouette(
                    globeClipPath = globeClipPath,
                    globeArcPath = globeArcPath,
                    w = w,
                    h = h,
                    phaseSin = s1
                )
            }
        }
    }
}

private const val WAVE_SAMPLE_COUNT = 13

/**
 * Draws a multi-layered organic liquid wave along either the top or bottom screen edge.
 *
 * Uses heavily blurred filled wave polygons and variable-thickness ribbons rather than uniform
 * strokes so every wave feels velvety, fluid, asymmetric, and completely free of hard lines.
 */
private fun DrawScope.drawEdgeAuroraWave(
    path: NativePath,
    paint: NativePaint,
    upperBuffer: ArrayList<Offset>,
    lowerBuffer: ArrayList<Offset>,
    width: Float,
    height: Float,
    isTop: Boolean,
    depthRatio: Float,
    tiltSlope: Float,
    crestCenter: Float,
    curlXRatio: Float,
    harmonicSkew: Float,
    phaseSin: Float,
    phaseCos: Float,
    phaseAltSin: Float,
    phaseAltCos: Float,
    veilA: Color,
    veilB: Color,
    swellA: Color,
    swellB: Color,
    highlight: Color,
    glowBreath: Float
) {
    val dir = if (isTop) 1f else -1f
    val anchorEdgeY = if (isTop) 0f else height
    val offscreenY = if (isTop) -height * 0.24f else height * 1.24f
    val driftY = height * 0.014f * phaseSin
    val driftX = 0.032f * phaseCos

    // Layer 1: Broad edge-bleeding aurora cloud melting seamlessly into #161618 charcoal
    upperBuffer.clear()
    for (i in 0 until WAVE_SAMPLE_COUNT) {
        val u = i / (WAVE_SAMPLE_COUNT - 1f) // 0..1 spanning -0.22w .. 1.22w
        val x = lerpFloat(-width * 0.22f, width * 1.22f, u)
        val shiftedU = (u - 0.5f)
        val crestBell = gaussianBell(u, (crestCenter + driftX).coerceIn(0.18f, 0.82f), 0.28f)
        val organicWave =
            depthRatio +
                tiltSlope * shiftedU +
                0.048f * crestBell +
                0.022f * sin(u * 5.2f + harmonicSkew + phaseSin * 0.65f) +
                0.012f * cos(u * 8.4f - harmonicSkew + phaseAltCos * 0.5f)
        val clampedDepth = (organicWave * height + driftY * dir).coerceIn(height * 0.07f, height * 0.24f)
        upperBuffer.add(Offset(x, anchorEdgeY + dir * clampedDepth))
    }

    path.reset()
    path.moveTo(-width * 0.24f, offscreenY)
    path.lineTo(upperBuffer.first().x, upperBuffer.first().y)
    appendSmoothCurve(path, upperBuffer, reverse = false)
    path.lineTo(width * 1.24f, offscreenY)
    path.close()

    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas

        // Pass 1: Deep velvety ambient edge aura
        paint.shader = LinearGradient(
            width * 0.06f,
            anchorEdgeY,
            width * 0.94f,
            anchorEdgeY + dir * height * (depthRatio + 0.08f),
            intArrayOf(
                veilA.copy(alpha = 0.52f * glowBreath).toArgb(),
                lerp(veilA, veilB, 0.52f).copy(alpha = 0.56f * glowBreath).toArgb(),
                veilB.copy(alpha = 0.48f * glowBreath).toArgb()
            ),
            null,
            Shader.TileMode.CLAMP
        )
        paint.maskFilter = BlurMaskFilter(44.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
        native.drawPath(path, paint)

        // Pass 2: Main variable-thickness chromatic wave ribbon sweeping diagonally
        buildVariableRibbonPath(
            path = path,
            upperBuffer = upperBuffer,
            lowerBuffer = lowerBuffer,
            width = width,
            height = height,
            isTop = isTop,
            baseYRatio = depthRatio * 0.72f,
            tiltSlope = tiltSlope * 1.15f,
            crestCenter = (crestCenter + driftX).coerceIn(0.16f, 0.84f),
            minThicknessRatio = 0.032f,
            maxThicknessRatio = 0.086f,
            harmonicSkew = harmonicSkew + 0.35f,
            phaseSin = phaseSin,
            phaseCos = phaseAltCos
        )
        paint.shader = LinearGradient(
            0f,
            anchorEdgeY + dir * height * 0.02f,
            width,
            anchorEdgeY + dir * height * (depthRatio + 0.06f),
            intArrayOf(
                swellA.copy(alpha = 0.66f * glowBreath).toArgb(),
                lerp(swellA, swellB, 0.5f).copy(alpha = 0.72f * glowBreath).toArgb(),
                swellB.copy(alpha = 0.64f * glowBreath).toArgb()
            ),
            null,
            Shader.TileMode.CLAMP
        )
        paint.maskFilter = BlurMaskFilter(26.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
        native.drawPath(path, paint)

        // Pass 3: Counter-curved secondary neon swell tucked asymmetrically toward crest/corner
        buildVariableRibbonPath(
            path = path,
            upperBuffer = upperBuffer,
            lowerBuffer = lowerBuffer,
            width = width,
            height = height,
            isTop = isTop,
            baseYRatio = depthRatio * 0.54f,
            tiltSlope = -tiltSlope * 0.65f,
            crestCenter = (curlXRatio - driftX * 0.7f).coerceIn(0.14f, 0.86f),
            minThicknessRatio = 0.018f,
            maxThicknessRatio = 0.064f,
            harmonicSkew = harmonicSkew + 1.9f,
            phaseSin = phaseAltSin,
            phaseCos = phaseCos
        )
        paint.shader = LinearGradient(
            width * 0.1f,
            anchorEdgeY,
            width * 0.9f,
            anchorEdgeY + dir * height * depthRatio,
            intArrayOf(
                lerp(swellB, highlight, 0.25f).copy(alpha = 0.54f * glowBreath).toArgb(),
                swellB.copy(alpha = 0.64f * glowBreath).toArgb(),
                lerp(veilB, swellA, 0.4f).copy(alpha = 0.48f * glowBreath).toArgb()
            ),
            null,
            Shader.TileMode.CLAMP
        )
        paint.maskFilter = BlurMaskFilter(20.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
        native.drawPath(path, paint)

        // Pass 4: Diffused inner highlight crest (feathered aurora sheen, zero hard wire core)
        buildVariableRibbonPath(
            path = path,
            upperBuffer = upperBuffer,
            lowerBuffer = lowerBuffer,
            width = width,
            height = height,
            isTop = isTop,
            baseYRatio = depthRatio * 0.48f,
            tiltSlope = tiltSlope * 0.92f,
            crestCenter = (crestCenter + driftX * 1.15f).coerceIn(0.18f, 0.82f),
            minThicknessRatio = 0.010f,
            maxThicknessRatio = 0.036f,
            harmonicSkew = harmonicSkew + 0.7f,
            phaseSin = phaseSin,
            phaseCos = phaseCos
        )
        paint.shader = LinearGradient(
            width * 0.05f,
            anchorEdgeY + dir * height * 0.03f,
            width * 0.95f,
            anchorEdgeY + dir * height * (depthRatio * 0.9f),
            intArrayOf(
                highlight.copy(alpha = 0.26f * glowBreath).toArgb(),
                highlight.copy(alpha = 0.58f * glowBreath).toArgb(),
                lerp(highlight, swellB, 0.35f).copy(alpha = 0.34f * glowBreath).toArgb()
            ),
            null,
            Shader.TileMode.CLAMP
        )
        paint.maskFilter = BlurMaskFilter(15.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
        native.drawPath(path, paint)

        // Pass 5: Soft floating liquid droplet/curl cloud near one corner (mirrors Spotify ref)
        val dropletX = width * (curlXRatio + 0.025f * phaseSin)
        val dropletY = anchorEdgeY + dir * height * (depthRatio * 0.88f + 0.01f * phaseCos)
        val dropletRx = width * 0.14f
        val dropletRy = height * 0.034f
        val dropletAngle = (if (curlXRatio < 0.5f) -16f else 16f) * dir + 4f * phaseSin

        native.save()
        native.rotate(dropletAngle, dropletX, dropletY)

        // Outer coral/chromatic halo of droplet
        paint.shader = RadialGradient(
            dropletX,
            dropletY,
            dropletRx * 1.15f,
            intArrayOf(
                highlight.copy(alpha = 0.52f * glowBreath).toArgb(),
                swellB.copy(alpha = 0.44f * glowBreath).toArgb(),
                veilA.copy(alpha = 0.0f).toArgb()
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        paint.maskFilter = BlurMaskFilter(18.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
        path.reset()
        path.addOval(
            dropletX - dropletRx,
            dropletY - dropletRy,
            dropletX + dropletRx,
            dropletY + dropletRy,
            NativePath.Direction.CW
        )
        native.drawPath(path, paint)
        native.restore()

        paint.shader = null
        paint.maskFilter = null
    }
}

private fun buildVariableRibbonPath(
    path: NativePath,
    upperBuffer: ArrayList<Offset>,
    lowerBuffer: ArrayList<Offset>,
    width: Float,
    height: Float,
    isTop: Boolean,
    baseYRatio: Float,
    tiltSlope: Float,
    crestCenter: Float,
    minThicknessRatio: Float,
    maxThicknessRatio: Float,
    harmonicSkew: Float,
    phaseSin: Float,
    phaseCos: Float
) {
    val dir = if (isTop) 1f else -1f
    val anchorEdgeY = if (isTop) 0f else height

    upperBuffer.clear()
    lowerBuffer.clear()

    for (i in 0 until WAVE_SAMPLE_COUNT) {
        val u = i / (WAVE_SAMPLE_COUNT - 1f)
        val x = lerpFloat(-width * 0.22f, width * 1.22f, u)
        val shiftedU = u - 0.5f

        val spineRatio =
            baseYRatio +
                tiltSlope * shiftedU +
                0.036f * sin(u * 4.8f + harmonicSkew + phaseSin * 0.55f) +
                0.014f * cos(u * 7.6f - harmonicSkew + phaseCos * 0.45f)

        val swellFactor = gaussianBell(u, crestCenter, 0.23f)
        val edgeTaper = sin(u * PI.toFloat()).coerceIn(0.18f, 1f)
        val halfThickRatio = lerpFloat(minThicknessRatio, maxThicknessRatio, swellFactor) * 0.5f * edgeTaper

        val yCenter = anchorEdgeY + dir * (spineRatio * height)
        val halfThickPx = halfThickRatio * height

        upperBuffer.add(Offset(x, yCenter - halfThickPx))
        lowerBuffer.add(Offset(x, yCenter + halfThickPx))
    }

    path.reset()
    path.moveTo(upperBuffer.first().x, upperBuffer.first().y)
    appendSmoothCurve(path, upperBuffer, reverse = false)
    path.lineTo(lowerBuffer.last().x, lowerBuffer.last().y)
    appendSmoothCurve(path, lowerBuffer, reverse = true)
    path.close()
}

private fun appendSmoothCurve(
    path: NativePath,
    points: List<Offset>,
    reverse: Boolean
) {
    if (points.size < 2) return
    if (!reverse) {
        for (i in 0 until points.lastIndex) {
            val p0 = points[i]
            val p1 = points[i + 1]
            val midX = (p0.x + p1.x) * 0.5f
            val midY = (p0.y + p1.y) * 0.5f
            path.quadTo(p0.x, p0.y, midX, midY)
        }
        path.lineTo(points.last().x, points.last().y)
    } else {
        for (i in points.lastIndex downTo 1) {
            val p0 = points[i]
            val p1 = points[i - 1]
            val midX = (p0.x + p1.x) * 0.5f
            val midY = (p0.y + p1.y) * 0.5f
            path.quadTo(p0.x, p0.y, midX, midY)
        }
        path.lineTo(points.first().x, points.first().y)
    }
}

private fun DrawScope.drawSubtleGlobalOrbSilhouette(
    globeClipPath: Path,
    globeArcPath: Path,
    w: Float,
    h: Float,
    phaseSin: Float
) {
    val orbCenter = Offset(w * 0.5f, h * 0.49f)
    val orbRadius = w * 0.34f
    globeClipPath.reset()
    globeClipPath.addOval(
        Rect(
            left = orbCenter.x - orbRadius,
            top = orbCenter.y - orbRadius,
            right = orbCenter.x + orbRadius,
            bottom = orbCenter.y + orbRadius
        )
    )
    clipPath(globeClipPath) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF1E1E30).copy(alpha = 0.44f),
                    Color(0xFF16161B).copy(alpha = 0.36f)
                ),
                startY = orbCenter.y - orbRadius,
                endY = orbCenter.y + orbRadius
            )
        )
        val driftX = orbRadius * 0.14f * phaseSin
        for (m in -2..2) {
            globeArcPath.reset()
            globeArcPath.moveTo(orbCenter.x, orbCenter.y - orbRadius)
            globeArcPath.quadraticTo(
                orbCenter.x + m * (orbRadius * 0.42f) + driftX,
                orbCenter.y,
                orbCenter.x,
                orbCenter.y + orbRadius
            )
            drawPath(
                path = globeArcPath,
                color = WrappedPalette.PeriwinkleViolet.copy(alpha = 0.13f),
                style = Stroke(width = 1.dp.toPx())
            )
        }
        for (p in -1..1) {
            val py = orbCenter.y + p * (orbRadius * 0.42f)
            drawLine(
                color = WrappedPalette.SpectralAqua.copy(alpha = 0.08f),
                start = Offset(orbCenter.x - orbRadius, py),
                end = Offset(orbCenter.x + orbRadius, py),
                strokeWidth = 0.9.dp.toPx()
            )
        }
    }
}

/**
 * Resolves 12 distinct organic curvature/direction profiles so consecutive slides never look alike.
 */
private fun resolveWaveMorphProfile(
    style: WrappedBackdropStyle,
    variationIndex: Int
): WaveMorphProfile {
    val idx = ((variationIndex % 12) + 12) % 12
    val styleBias = style.ordinal * 0.43f
    val topTiltSign = if (idx % 2 == 0) -1f else 1f
    val bottomTiltSign = if ((idx + 1) % 3 == 0) topTiltSign else -topTiltSign

    val crestPositionsTop = floatArrayOf(0.28f, 0.72f, 0.42f, 0.64f, 0.24f, 0.78f, 0.54f, 0.34f, 0.68f, 0.46f, 0.30f, 0.74f)
    val crestPositionsBot = floatArrayOf(0.70f, 0.30f, 0.62f, 0.36f, 0.76f, 0.26f, 0.44f, 0.68f, 0.32f, 0.58f, 0.74f, 0.28f)

    return WaveMorphProfile(
        topTiltSlope = topTiltSign * (0.048f + (idx % 3) * 0.016f),
        bottomTiltSlope = bottomTiltSign * (0.046f + ((idx + 1) % 3) * 0.016f),
        topCrestCenter = crestPositionsTop[idx],
        bottomCrestCenter = crestPositionsBot[idx],
        topDepthRatio = 0.132f + (idx % 4) * 0.011f,
        bottomDepthRatio = 0.140f + ((idx + 2) % 4) * 0.011f,
        topCurlOnLeft = idx % 3 != 1,
        bottomCurlOnLeft = idx % 2 == 1,
        harmonicSkew = styleBias + idx * 0.78f
    )
}

/**
 * Curated Spotify Wrapped-inspired complementary neon gradient palettes for top & bottom waves,
 * modulated subtly per story index so all 35+ slides feel fresh yet stylistically unified.
 */
private fun resolveWaveChromaticSet(
    style: WrappedBackdropStyle,
    primaryAccent: Color,
    secondaryAccent: Color,
    variationIndex: Int
): WaveChromaticSet {
    val variant = ((variationIndex % 3) + 3) % 3

    val baseSet = when (style) {
        WrappedBackdropStyle.THERMAL_INTRO -> when (variant) {
            0 -> WaveChromaticSet(
                topVeilA = WrappedPalette.ThermalForest,
                topVeilB = WrappedPalette.ThermalEmerald,
                topSwellA = WrappedPalette.ThermalCoral,
                topSwellB = WrappedPalette.ThermalCobalt,
                topHighlight = WrappedPalette.ThermalHotCore,
                bottomVeilA = WrappedPalette.ThermalEmerald,
                bottomVeilB = Color(0xFF0E7490),
                bottomSwellA = WrappedPalette.ThermalCoral,
                bottomSwellB = WrappedPalette.CyberCyan,
                bottomHighlight = WrappedPalette.ThermalHotCore
            )
            1 -> WaveChromaticSet(
                topVeilA = WrappedPalette.ThermalEmerald,
                topVeilB = WrappedPalette.ElectricBlue,
                topSwellA = WrappedPalette.CyberCyan,
                topSwellB = WrappedPalette.ThermalCoral,
                topHighlight = Color(0xFFD6FFFA),
                bottomVeilA = WrappedPalette.ElectricViolet,
                bottomVeilB = WrappedPalette.ThermalEmerald,
                bottomSwellA = WrappedPalette.ThermalCobalt,
                bottomSwellB = WrappedPalette.VibrantPink,
                bottomHighlight = Color(0xFFE6FCFF)
            )
            else -> WaveChromaticSet(
                topVeilA = Color(0xFF0D9488),
                topVeilB = WrappedPalette.ElectricViolet,
                topSwellA = WrappedPalette.ThermalCobalt,
                topSwellB = WrappedPalette.ThermalCoral,
                topHighlight = WrappedPalette.ThermalHotCore,
                bottomVeilA = WrappedPalette.ThermalForest,
                bottomVeilB = WrappedPalette.ThermalCobalt,
                bottomSwellA = WrappedPalette.SunsetOrange,
                bottomSwellB = WrappedPalette.CyberCyan,
                bottomHighlight = Color(0xFFE0FFFC)
            )
        }

        WrappedBackdropStyle.GLOBAL_AURORA_ORB -> WaveChromaticSet(
            topVeilA = Color(0xFF1D4ED8),
            topVeilB = WrappedPalette.ElectricViolet,
            topSwellA = WrappedPalette.SpectralAqua,
            topSwellB = WrappedPalette.PeriwinkleViolet,
            topHighlight = Color(0xFFD8F7FF),
            bottomVeilA = WrappedPalette.ElectricViolet,
            bottomVeilB = Color(0xFF0F766E),
            bottomSwellA = WrappedPalette.ThermalCobalt,
            bottomSwellB = WrappedPalette.CyberCyan,
            bottomHighlight = Color(0xFFE2E8FF)
        )

        WrappedBackdropStyle.CYAN_LIQUID_FLOW -> when (variant) {
            0 -> WaveChromaticSet(
                topVeilA = Color(0xFF0F766E),
                topVeilB = WrappedPalette.ElectricBlue,
                topSwellA = WrappedPalette.CyberCyan,
                topSwellB = WrappedPalette.ElectricViolet,
                topHighlight = Color(0xFFCFFAFE),
                bottomVeilA = WrappedPalette.ThermalEmerald,
                bottomVeilB = Color(0xFF1D4ED8),
                bottomSwellA = WrappedPalette.SpectralAqua,
                bottomSwellB = WrappedPalette.ThermalCobalt,
                bottomHighlight = Color(0xFFDDFEFF)
            )
            1 -> WaveChromaticSet(
                topVeilA = WrappedPalette.ElectricBlue,
                topVeilB = WrappedPalette.ThermalEmerald,
                topSwellA = WrappedPalette.SpectralAqua,
                topSwellB = WrappedPalette.PeriwinkleViolet,
                topHighlight = Color(0xFFE0FCFF),
                bottomVeilA = Color(0xFF0D9488),
                bottomVeilB = WrappedPalette.ElectricViolet,
                bottomSwellA = WrappedPalette.CyberCyan,
                bottomSwellB = WrappedPalette.VibrantPink,
                bottomHighlight = Color(0xFFE6FAFF)
            )
            else -> WaveChromaticSet(
                topVeilA = WrappedPalette.ThermalForest,
                topVeilB = Color(0xFF0284C7),
                topSwellA = WrappedPalette.LiquidGreen,
                topSwellB = WrappedPalette.CyberCyan,
                topHighlight = Color(0xFFDCFFF8),
                bottomVeilA = WrappedPalette.ThermalCobalt,
                bottomVeilB = Color(0xFF0F766E),
                bottomSwellA = WrappedPalette.ElectricViolet,
                bottomSwellB = WrappedPalette.CyberCyan,
                bottomHighlight = Color(0xFFD9F7FF)
            )
        }

        WrappedBackdropStyle.VORTEX_CORAL_GENRE -> when (variant) {
            0 -> WaveChromaticSet(
                topVeilA = WrappedPalette.ElectricViolet,
                topVeilB = Color(0xFFBE185D),
                topSwellA = WrappedPalette.VibrantPink,
                topSwellB = WrappedPalette.ThermalCoral,
                topHighlight = Color(0xFFFFDCEB),
                bottomVeilA = WrappedPalette.ThermalCobalt,
                bottomVeilB = WrappedPalette.ElectricViolet,
                bottomSwellA = WrappedPalette.VibrantPink,
                bottomSwellB = WrappedPalette.SunsetOrange,
                bottomHighlight = Color(0xFFFFE7D9)
            )
            1 -> WaveChromaticSet(
                topVeilA = Color(0xFF4338CA),
                topVeilB = WrappedPalette.VibrantPink,
                topSwellA = WrappedPalette.CyberCyan,
                topSwellB = WrappedPalette.CoralPink,
                topHighlight = Color(0xFFF5E1FF),
                bottomVeilA = Color(0xFF9D174D),
                bottomVeilB = WrappedPalette.ThermalCobalt,
                bottomSwellA = WrappedPalette.SunsetOrange,
                bottomSwellB = WrappedPalette.VibrantPink,
                bottomHighlight = Color(0xFFFFE4EC)
            )
            else -> WaveChromaticSet(
                topVeilA = WrappedPalette.CrimsonGlow,
                topVeilB = WrappedPalette.ElectricViolet,
                topSwellA = WrappedPalette.ThermalCoral,
                topSwellB = WrappedPalette.PeriwinkleViolet,
                topHighlight = Color(0xFFFFE5EE),
                bottomVeilA = Color(0xFF0E7490),
                bottomVeilB = WrappedPalette.ElectricViolet,
                bottomSwellA = WrappedPalette.VibrantPink,
                bottomSwellB = WrappedPalette.CyberCyan,
                bottomHighlight = Color(0xFFECE6FF)
            )
        }

        WrappedBackdropStyle.LIME_ELECTRIC_WAVE -> when (variant) {
            0 -> WaveChromaticSet(
                topVeilA = WrappedPalette.ThermalForest,
                topVeilB = WrappedPalette.SpectralIndigo,
                topSwellA = WrappedPalette.SpectralAqua,
                topSwellB = WrappedPalette.SpectralChartreuse,
                topHighlight = Color(0xFFECFFD1),
                bottomVeilA = Color(0xFF0F766E),
                bottomVeilB = WrappedPalette.SpectralIndigo,
                bottomSwellA = WrappedPalette.SpectralChartreuse,
                bottomSwellB = WrappedPalette.CyberCyan,
                bottomHighlight = Color(0xFFE0FFF4)
            )
            1 -> WaveChromaticSet(
                topVeilA = Color(0xFF047857),
                topVeilB = WrappedPalette.ElectricBlue,
                topSwellA = WrappedPalette.LimeElectric,
                topSwellB = WrappedPalette.CyberCyan,
                topHighlight = Color(0xFFE9FFD9),
                bottomVeilA = WrappedPalette.SpectralIndigo,
                bottomVeilB = WrappedPalette.ThermalEmerald,
                bottomSwellA = WrappedPalette.SpectralAqua,
                bottomSwellB = WrappedPalette.LimeElectric,
                bottomHighlight = Color(0xFFDCFFF2)
            )
            else -> WaveChromaticSet(
                topVeilA = Color(0xFF15803D),
                topVeilB = Color(0xFF0E7490),
                topSwellA = WrappedPalette.LimeElectric,
                topSwellB = WrappedPalette.ThermalCobalt,
                topHighlight = Color(0xFFF0FFCF),
                bottomVeilA = Color(0xFF4338CA),
                bottomVeilB = Color(0xFF059669),
                bottomSwellA = WrappedPalette.CyberCyan,
                bottomSwellB = WrappedPalette.SpectralChartreuse,
                bottomHighlight = Color(0xFFE4FFF6)
            )
        }

        WrappedBackdropStyle.VIOLET_COSMOS_RINGS -> when (variant) {
            0 -> WaveChromaticSet(
                topVeilA = Color(0xFF4338CA),
                topVeilB = WrappedPalette.ElectricViolet,
                topSwellA = WrappedPalette.VibrantPink,
                topSwellB = WrappedPalette.PeriwinkleViolet,
                topHighlight = Color(0xFFEDE8FF),
                bottomVeilA = WrappedPalette.ElectricViolet,
                bottomVeilB = Color(0xFF0E7490),
                bottomSwellA = WrappedPalette.CyberCyan,
                bottomSwellB = WrappedPalette.PeriwinkleViolet,
                bottomHighlight = Color(0xFFE0F9FF)
            )
            1 -> WaveChromaticSet(
                topVeilA = Color(0xFF6D28D9),
                topVeilB = WrappedPalette.ElectricBlue,
                topSwellA = WrappedPalette.PeriwinkleViolet,
                topSwellB = WrappedPalette.CyberCyan,
                topHighlight = Color(0xFFE9EDFF),
                bottomVeilA = Color(0xFF86198F),
                bottomVeilB = Color(0xFF3730A3),
                bottomSwellA = WrappedPalette.VibrantPink,
                bottomSwellB = WrappedPalette.PeriwinkleViolet,
                bottomHighlight = Color(0xFFFBE7FF)
            )
            else -> WaveChromaticSet(
                topVeilA = WrappedPalette.ThermalCobalt,
                topVeilB = Color(0xFF9333EA),
                topSwellA = WrappedPalette.CyberCyan,
                topSwellB = WrappedPalette.VibrantPink,
                topHighlight = Color(0xFFF2ECFF),
                bottomVeilA = Color(0xFF312E81),
                bottomVeilB = WrappedPalette.ElectricViolet,
                bottomSwellA = WrappedPalette.SpectralAqua,
                bottomSwellB = WrappedPalette.CoralPink,
                bottomHighlight = Color(0xFFE6EEFF)
            )
        }

        WrappedBackdropStyle.CORAL_SUNSET_GLOW -> when (variant) {
            0 -> WaveChromaticSet(
                topVeilA = WrappedPalette.CrimsonGlow,
                topVeilB = WrappedPalette.ElectricViolet,
                topSwellA = WrappedPalette.ThermalCoral,
                topSwellB = WrappedPalette.WarmAmber,
                topHighlight = Color(0xFFFFF0DB),
                bottomVeilA = WrappedPalette.ElectricViolet,
                bottomVeilB = Color(0xFFBE185D),
                bottomSwellA = WrappedPalette.VibrantPink,
                bottomSwellB = WrappedPalette.ThermalCoral,
                bottomHighlight = Color(0xFFFFE5EE)
            )
            1 -> WaveChromaticSet(
                topVeilA = Color(0xFF9D174D),
                topVeilB = WrappedPalette.SunsetOrange,
                topSwellA = WrappedPalette.VibrantPink,
                topSwellB = WrappedPalette.WarmAmber,
                topHighlight = Color(0xFFFFE8DC),
                bottomVeilA = WrappedPalette.ThermalCobalt,
                bottomVeilB = WrappedPalette.CrimsonGlow,
                bottomSwellA = WrappedPalette.ThermalCoral,
                bottomSwellB = WrappedPalette.PeriwinkleViolet,
                bottomHighlight = Color(0xFFFFE4F0)
            )
            else -> WaveChromaticSet(
                topVeilA = Color(0xFFB91C1C),
                topVeilB = Color(0xFF7C3AED),
                topSwellA = WrappedPalette.SunsetOrange,
                topSwellB = WrappedPalette.VibrantPink,
                topHighlight = Color(0xFFFFEBD6),
                bottomVeilA = Color(0xFF0F766E),
                bottomVeilB = WrappedPalette.CrimsonGlow,
                bottomSwellA = WrappedPalette.CyberCyan,
                bottomSwellB = WrappedPalette.ThermalCoral,
                bottomHighlight = Color(0xFFFFE8E0)
            )
        }

        WrappedBackdropStyle.CRIMSON_AMBER_ARTIST -> when (variant) {
            0 -> WaveChromaticSet(
                topVeilA = Color(0xFF9F1239),
                topVeilB = WrappedPalette.ElectricViolet,
                topSwellA = WrappedPalette.VibrantPink,
                topSwellB = WrappedPalette.WarmAmber,
                topHighlight = Color(0xFFFFF2D6),
                bottomVeilA = WrappedPalette.ElectricViolet,
                bottomVeilB = Color(0xFF9A3412),
                bottomSwellA = WrappedPalette.ThermalCoral,
                bottomSwellB = WrappedPalette.WarmAmber,
                bottomHighlight = Color(0xFFFFEED9)
            )
            1 -> WaveChromaticSet(
                topVeilA = Color(0xFF881337),
                topVeilB = WrappedPalette.SunsetOrange,
                topSwellA = WrappedPalette.ThermalCoral,
                topSwellB = WrappedPalette.WarmAmber,
                topHighlight = Color(0xFFFFF4DC),
                bottomVeilA = Color(0xFF4338CA),
                bottomVeilB = Color(0xFFBE123C),
                bottomSwellA = WrappedPalette.VibrantPink,
                bottomSwellB = WrappedPalette.SunsetOrange,
                bottomHighlight = Color(0xFFFFE6D6)
            )
            else -> WaveChromaticSet(
                topVeilA = WrappedPalette.ElectricViolet,
                topVeilB = Color(0xFFBE123C),
                topSwellA = WrappedPalette.WarmAmber,
                topSwellB = WrappedPalette.VibrantPink,
                topHighlight = Color(0xFFFFF0DB),
                bottomVeilA = Color(0xFF0D9488),
                bottomVeilB = WrappedPalette.CrimsonGlow,
                bottomSwellA = WrappedPalette.SunsetOrange,
                bottomSwellB = WrappedPalette.CyberCyan,
                bottomHighlight = Color(0xFFFFF2E2)
            )
        }

        WrappedBackdropStyle.FULL_SPECTRUM_FINALE -> {
            val tunedP = lerp(primaryAccent, WrappedPalette.CyberCyan, 0.25f)
            val tunedS = lerp(secondaryAccent, WrappedPalette.VibrantPink, 0.25f)
            WaveChromaticSet(
                topVeilA = WrappedPalette.ThermalEmerald,
                topVeilB = WrappedPalette.ElectricBlue,
                topSwellA = tunedP,
                topSwellB = WrappedPalette.CyberCyan,
                topHighlight = Color(0xFFE0FCFF),
                bottomVeilA = WrappedPalette.ElectricViolet,
                bottomVeilB = WrappedPalette.ThermalCobalt,
                bottomSwellA = WrappedPalette.VibrantPink,
                bottomSwellB = tunedS,
                bottomHighlight = Color(0xFFFBE6FF)
            )
        }
    }

    return baseSet
}

private fun gaussianBell(x: Float, center: Float, width: Float): Float {
    val d = (x - center) / width.coerceAtLeast(0.05f)
    return exp(-0.5f * d.pow(2))
}

private fun lerpFloat(start: Float, end: Float, fraction: Float): Float {
    return start + (end - start) * fraction
}
