package com.example.wrapped.ui

import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient as NativeLinearGradient
import android.graphics.Paint as NativePaint
import android.graphics.Path as NativePath
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.wrapped.WrappedMonthPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Luxury monochromatic obsidian, charcoal, warm silver, and champagne-gold color system
 * for the Glass Music Wrapped Overview Dashboard.
 */
object WrappedLuxuryPalette {
    val BgPrimary = Color(0xFF080808)
    val BgSecondary = Color(0xFF101010)
    val BgElevated = Color(0xFF171717)

    val SurfacePrimary = Color(0xFF151515)
    val SurfaceSecondary = Color(0xFF1B1B1B)
    val SurfaceSmokedGlass = Color(0xCC141414)
    val SurfaceButtonGlass = Color(0xBA181715)

    val ChampagneGold = Color(0xFFD6B982)
    val SoftGold = Color(0xFFBFA575)
    val WarmSilver = Color(0xFFB7B4AD)
    val IvoryWhite = Color(0xFFF3F0E9)
    val MutedText = Color(0xFF96938D)

    val BorderWarmGrey = Color(0xFF2D2C29)
    val BorderMetallicSoft = Color(0x34B7B4AD)
    val BorderSpecular = Color(0x46F3F0E9)
    val BorderGoldSubtle = Color(0x4AD6B982)
    val DividerHairline = Color(0x22F3F0E9)

    // Restrained luxury aliases preserved for cross-file visual cohesion
    val LimeElectric = ChampagneGold
    val AquaCyan = WarmSilver
    val PeriwinkleViolet = SoftGold
    val CoralPink = ChampagneGold
    val LiquidGreen = SoftGold
}

/**
 * Full-screen deep obsidian background with subtle top radial charcoal depth
 * and layered silver & champagne-gold flowing silk ribbons at the bottom of the screen.
 */
@Composable
fun WrappedLuxuryBackground(
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "obsidian_silk_motion")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "silk_drift_phase"
    )
    val effectivePhase = if (reducedMotion) 0.8f else phase
    val silkPath = remember { NativePath() }
    val ridgePath = remember { Path() }
    val silkPaint = remember {
        NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            style = NativePaint.Style.STROKE
            strokeCap = NativePaint.Cap.ROUND
            strokeJoin = NativePaint.Join.ROUND
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(WrappedLuxuryPalette.BgPrimary)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            // Extremely subtle atmospheric charcoal vignette behind the hero card
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF191815).copy(alpha = 0.55f),
                        Color(0xFF10100F).copy(alpha = 0.25f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.62f, h * 0.28f),
                    radius = w * 0.85f
                )
            )

            // Bottom subtle silk metallic waves (silver & champagne gold, slow serene drift)
            val s1 = 9.dp.toPx() * sin(effectivePhase)
            val c1 = 7.dp.toPx() * cos(effectivePhase)
            val s2 = 6.dp.toPx() * sin(effectivePhase + 1.4f)

            // Wave 1: Back warm-charcoal / silver silk fold
            drawSilkWaveBand(
                nativePath = silkPath,
                ridgePath = ridgePath,
                nativePaint = silkPaint,
                p0 = Offset(-w * 0.08f, h * 0.905f + s1),
                c1 = Offset(w * 0.26f, h * 0.860f - c1),
                c2 = Offset(w * 0.62f, h * 0.945f + s2),
                p3 = Offset(w * 1.08f, h * 0.885f - c1),
                bodyColors = listOf(
                    Color.Transparent,
                    WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.14f),
                    WrappedLuxuryPalette.SoftGold.copy(alpha = 0.16f),
                    WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.10f),
                    Color.Transparent
                ),
                ridgeColors = listOf(
                    Color.Transparent,
                    WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.24f),
                    WrappedLuxuryPalette.IvoryWhite.copy(alpha = 0.30f),
                    WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.20f),
                    Color.Transparent
                ),
                bandWidthPx = 28.dp.toPx(),
                blurRadiusPx = 18.dp.toPx(),
                ridgeWidthPx = 1.1.dp.toPx()
            )

            // Wave 2: Foreground champagne-gold silk crest
            drawSilkWaveBand(
                nativePath = silkPath,
                ridgePath = ridgePath,
                nativePaint = silkPaint,
                p0 = Offset(-w * 0.08f, h * 0.955f - c1),
                c1 = Offset(w * 0.34f, h * 0.985f + s2),
                c2 = Offset(w * 0.66f, h * 0.880f - s1),
                p3 = Offset(w * 1.08f, h * 0.930f + c1),
                bodyColors = listOf(
                    Color.Transparent,
                    WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.18f),
                    WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.15f),
                    WrappedLuxuryPalette.SoftGold.copy(alpha = 0.12f),
                    Color.Transparent
                ),
                ridgeColors = listOf(
                    Color.Transparent,
                    WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.42f),
                    WrappedLuxuryPalette.IvoryWhite.copy(alpha = 0.26f),
                    WrappedLuxuryPalette.SoftGold.copy(alpha = 0.24f),
                    Color.Transparent
                ),
                bandWidthPx = 22.dp.toPx(),
                blurRadiusPx = 14.dp.toPx(),
                ridgeWidthPx = 1.2.dp.toPx()
            )

            // Wave 3: Deep metallic base sheen near bottom nav bar
            drawSilkWaveBand(
                nativePath = silkPath,
                ridgePath = ridgePath,
                nativePaint = silkPaint,
                p0 = Offset(-w * 0.05f, h * 0.978f + s2),
                c1 = Offset(w * 0.30f, h * 0.920f - s1),
                c2 = Offset(w * 0.72f, h * 0.982f + c1),
                p3 = Offset(w * 1.05f, h * 0.960f),
                bodyColors = listOf(
                    Color.Transparent,
                    WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.11f),
                    WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.12f),
                    Color.Transparent
                ),
                ridgeColors = listOf(
                    Color.Transparent,
                    WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.22f),
                    WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.22f),
                    Color.Transparent
                ),
                bandWidthPx = 16.dp.toPx(),
                blurRadiusPx = 10.dp.toPx(),
                ridgeWidthPx = 0.9.dp.toPx()
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSilkWaveBand(
    nativePath: NativePath,
    ridgePath: Path,
    nativePaint: NativePaint,
    p0: Offset,
    c1: Offset,
    c2: Offset,
    p3: Offset,
    bodyColors: List<Color>,
    ridgeColors: List<Color>,
    bandWidthPx: Float,
    blurRadiusPx: Float,
    ridgeWidthPx: Float
) {
    nativePath.reset()
    nativePath.moveTo(p0.x, p0.y)
    nativePath.cubicTo(c1.x, c1.y, c2.x, c2.y, p3.x, p3.y)

    val intColors = bodyColors.map { it.toArgb() }.toIntArray()
    nativePaint.shader = NativeLinearGradient(
        p0.x, p0.y, p3.x, p3.y,
        intColors,
        null,
        Shader.TileMode.CLAMP
    )

    drawIntoCanvas { canvas ->
        nativePaint.strokeWidth = bandWidthPx
        nativePaint.maskFilter = BlurMaskFilter(blurRadiusPx, BlurMaskFilter.Blur.NORMAL)
        canvas.nativeCanvas.drawPath(nativePath, nativePaint)

        nativePaint.strokeWidth = bandWidthPx * 0.42f
        nativePaint.maskFilter = BlurMaskFilter(blurRadiusPx * 0.38f, BlurMaskFilter.Blur.NORMAL)
        canvas.nativeCanvas.drawPath(nativePath, nativePaint)
    }

    ridgePath.reset()
    ridgePath.moveTo(p0.x, p0.y)
    ridgePath.cubicTo(c1.x, c1.y, c2.x, c2.y, p3.x, p3.y)
    drawPath(
        path = ridgePath,
        brush = Brush.horizontalGradient(colors = ridgeColors),
        style = Stroke(width = ridgeWidthPx, cap = StrokeCap.Round)
    )
}

/**
 * Cinematic 3D perspective vinyl record with realistic circular micro-grooves,
 * metallic warm-silver and champagne-gold anisotropic sheen, silk wave wraps,
 * and editorial italic serif year etched in the matte black center label.
 */
@Composable
fun WrappedLuxuryVinylVisual(
    yearText: String,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val inf = rememberInfiniteTransition(label = "luxury_vinyl_motion")
    val spinAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 32000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinyl_spin"
    )
    val glowPulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinyl_glow_pulse"
    )

    val effectiveSpin = if (reducedMotion) 24f else spinAngle
    val effectiveGlow = if (reducedMotion) 0.5f else glowPulse
    val silkNative = remember { NativePath() }
    val silkPaint = remember {
        NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            style = NativePaint.Style.STROKE
            strokeCap = NativePaint.Cap.ROUND
            strokeJoin = NativePaint.Join.ROUND
        }
    }
    val ribbonPath1 = remember { Path() }
    val ribbonPath2 = remember { Path() }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // Soft ambient champagne-gold & charcoal silk ribbons swirling around the vinyl
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val shiftY = 4.dp.toPx() * sin(effectiveGlow)

            // Subtle ambient rim glow behind the vinyl
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.14f),
                        WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.54f, h * 0.48f),
                    radius = w * 0.52f
                ),
                radius = w * 0.52f,
                center = Offset(w * 0.54f, h * 0.48f)
            )

            // Foreground translucent silk sweep below-right
            drawSilkWaveBand(
                nativePath = silkNative,
                ridgePath = ribbonPath1,
                nativePaint = silkPaint,
                p0 = Offset(w * 0.04f, h * 0.86f + shiftY),
                c1 = Offset(w * 0.38f, h * 0.96f),
                c2 = Offset(w * 0.72f, h * 0.66f - shiftY),
                p3 = Offset(w * 1.02f, h * 0.40f),
                bodyColors = listOf(
                    Color.Transparent,
                    WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.16f),
                    WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.16f),
                    Color.Transparent
                ),
                ridgeColors = listOf(
                    Color.Transparent,
                    WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.38f),
                    WrappedLuxuryPalette.IvoryWhite.copy(alpha = 0.28f),
                    Color.Transparent
                ),
                bandWidthPx = 18.dp.toPx(),
                blurRadiusPx = 12.dp.toPx(),
                ridgeWidthPx = 1.0.dp.toPx()
            )

            // Upper-left metallic silk curl framing the vinyl edge
            drawSilkWaveBand(
                nativePath = silkNative,
                ridgePath = ribbonPath2,
                nativePaint = silkPaint,
                p0 = Offset(w * 0.22f, h * 0.18f),
                c1 = Offset(w * 0.48f, h * 0.04f - shiftY),
                c2 = Offset(w * 0.80f, h * 0.12f),
                p3 = Offset(w * 0.98f, h * 0.34f),
                bodyColors = listOf(
                    Color.Transparent,
                    WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.14f),
                    WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.14f),
                    Color.Transparent
                ),
                ridgeColors = listOf(
                    Color.Transparent,
                    WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.26f),
                    WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.22f),
                    Color.Transparent
                ),
                bandWidthPx = 12.dp.toPx(),
                blurRadiusPx = 8.dp.toPx(),
                ridgeWidthPx = 0.9.dp.toPx()
            )
        }

        // Angled 3D tilted vinyl disc
        Box(
            modifier = Modifier
                .size(234.dp)
                .graphicsLayer { rotationZ = -34f },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationX = 48f
                        cameraDistance = 12f * density
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = size.minDimension * 0.48f
                    val center = Offset(size.width / 2f, size.height / 2f)

                    // Deep obsidian vinyl base
                    drawCircle(
                        color = Color(0xFF060607),
                        radius = radius,
                        center = center
                    )

                    // Anisotropic metallic silver & champagne-gold light reflection
                    rotate(degrees = effectiveSpin, pivot = center) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                colors = listOf(
                                    Color(0xFF0A0A0B),
                                    WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.26f),
                                    WrappedLuxuryPalette.IvoryWhite.copy(alpha = 0.40f),
                                    WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.42f),
                                    Color(0xFF141311),
                                    Color(0xFF09090A),
                                    WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.22f),
                                    WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.34f),
                                    WrappedLuxuryPalette.IvoryWhite.copy(alpha = 0.24f),
                                    Color(0xFF0A0A0B)
                                ),
                                center = center
                            ),
                            radius = radius * 0.985f,
                            center = center
                        )
                    }

                    // High-density realistic concentric vinyl grooves
                    val grooveStart = radius * 0.44f
                    val grooveEnd = radius * 0.965f
                    val grooveCount = 34
                    val step = (grooveEnd - grooveStart) / grooveCount
                    for (i in 0 until grooveCount) {
                        val r = grooveStart + i * step
                        val isTrackDivider = i % 8 == 0
                        drawCircle(
                            color = when {
                                isTrackDivider -> Color.Black.copy(alpha = 0.78f)
                                i % 2 == 0 -> WrappedLuxuryPalette.IvoryWhite.copy(alpha = 0.11f)
                                else -> Color.Black.copy(alpha = 0.50f)
                            },
                            radius = r,
                            center = center,
                            style = Stroke(width = if (isTrackDivider) 1.5.dp.toPx() else 0.65.dp.toPx())
                        )
                    }

                    // Fine bevelled metallic outer rim
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                WrappedLuxuryPalette.IvoryWhite.copy(alpha = 0.58f),
                                WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.48f),
                                WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.22f)
                            )
                        ),
                        radius = radius,
                        center = center,
                        style = Stroke(width = 1.4.dp.toPx())
                    )

                    // Deep matte black center record label
                    val labelRadius = radius * 0.41f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF161513), Color(0xFF080808)),
                            center = center,
                            radius = labelRadius
                        ),
                        radius = labelRadius,
                        center = center
                    )
                    // Fine champagne-gold ring around label
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.62f),
                                WrappedLuxuryPalette.SoftGold.copy(alpha = 0.28f),
                                WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.55f)
                            )
                        ),
                        radius = labelRadius,
                        center = center,
                        style = Stroke(width = 1.1.dp.toPx())
                    )
                }

                // Editorial italic gold year etched inside the center label
                Text(
                    text = yearText,
                    color = WrappedLuxuryPalette.ChampagneGold,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Medium,
                    fontSize = 23.sp,
                    letterSpacing = 0.6.sp
                )
            }
        }
    }
}

/**
 * Restrained translucent silver & champagne-gold silk swirl overlay for the two-column
 * Personal Recap and Global Charts cards.
 */
@Composable
fun WrappedMiniCardSilkOverlay(
    goldHighlight: Boolean,
    modifier: Modifier = Modifier
) {
    val pathOuter = remember { Path() }
    val pathInner = remember { Path() }
    val glowNative = remember { NativePath() }
    val glowPaint = remember {
        NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            style = NativePaint.Style.STROKE
            strokeCap = NativePaint.Cap.ROUND
            strokeJoin = NativePaint.Join.ROUND
        }
    }

    val primary = if (goldHighlight) WrappedLuxuryPalette.ChampagneGold else WrappedLuxuryPalette.WarmSilver
    val secondary = if (goldHighlight) WrappedLuxuryPalette.WarmSilver else WrappedLuxuryPalette.IvoryWhite

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        drawSilkWaveBand(
            nativePath = glowNative,
            ridgePath = pathOuter,
            nativePaint = glowPaint,
            p0 = Offset(w * 0.56f, -h * 0.04f),
            c1 = Offset(w * 0.98f, h * 0.28f),
            c2 = Offset(w * 0.96f, h * 0.72f),
            p3 = Offset(w * 0.44f, h * 1.05f),
            bodyColors = listOf(
                Color.Transparent,
                secondary.copy(alpha = 0.14f),
                primary.copy(alpha = 0.16f),
                Color.Transparent
            ),
            ridgeColors = listOf(
                Color.Transparent,
                secondary.copy(alpha = 0.28f),
                primary.copy(alpha = 0.36f),
                Color.Transparent
            ),
            bandWidthPx = 16.dp.toPx(),
            blurRadiusPx = 11.dp.toPx(),
            ridgeWidthPx = 1.0.dp.toPx()
        )

        pathInner.reset()
        pathInner.moveTo(w * 0.74f, 0f)
        pathInner.cubicTo(
            w * 1.05f, h * 0.36f,
            w * 0.76f, h * 0.78f,
            w * 0.28f, h
        )
        drawPath(
            path = pathInner,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    primary.copy(alpha = 0.18f),
                    Color.Transparent
                )
            ),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

/**
 * Minimal luxury listening activity visualization:
 * restrained grey vertical bars, smooth metallic silver curved activity line,
 * and a single glowing champagne-gold peak dot.
 */
@Composable
fun WrappedJourneySparkChart(
    timeline: List<WrappedMonthPoint>,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val revealAnim = remember(timeline) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(timeline, reducedMotion) {
        if (reducedMotion) {
            revealAnim.snapTo(1f)
        } else {
            revealAnim.snapTo(0f)
            revealAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing)
            )
        }
    }

    val hasRealData = remember(timeline) { timeline.any { it.listenMs > 0L } }
    val normalizedPoints = remember(timeline, hasRealData) {
        val raw = if (timeline.isEmpty()) {
            List(16) { 0L }
        } else if (timeline.size >= 12) {
            timeline.map { it.listenMs }
        } else {
            List(12) { idx -> timeline.getOrNull(idx)?.listenMs ?: 0L }
        }
        val maxMs = raw.maxOrNull()?.coerceAtLeast(0L) ?: 0L
        if (maxMs <= 0L) {
            // Subtle baseline curve when user has zero activity yet (not fake spikes)
            raw.indices.map { 0.14f }
        } else {
            raw.map { (it.toFloat() / maxMs.toFloat()).coerceIn(0.12f, 1f) }
        }
    }
    val curvePath = remember { Path() }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f || normalizedPoints.isEmpty()) return@Canvas

        val count = normalizedPoints.size
        val slotW = w / count.toFloat()
        val barW = (slotW * 0.42f).coerceIn(2.dp.toPx(), 4.dp.toPx())
        val baseBottom = h * 0.90f
        val usableH = h * 0.72f

        val progress = revealAnim.value.coerceIn(0f, 1f)
        val nodeOffsets = ArrayList<Offset>(count)

        for (i in 0 until count) {
            val norm = normalizedPoints[i]
            val animatedNorm = norm * progress
            val barH = (usableH * animatedNorm).coerceAtLeast(4.dp.toPx())
            val xCenter = slotW * (i + 0.5f)
            val topY = baseBottom - barH
            nodeOffsets.add(Offset(xCenter, topY))

            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        WrappedLuxuryPalette.WarmSilver.copy(alpha = if (hasRealData) 0.26f else 0.16f),
                        Color.White.copy(alpha = 0.03f)
                    ),
                    startY = topY,
                    endY = baseBottom
                ),
                topLeft = Offset(xCenter - barW / 2f, topY),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
        }

        if (nodeOffsets.size >= 2) {
            curvePath.reset()
            curvePath.moveTo(nodeOffsets[0].x, nodeOffsets[0].y)
            for (i in 1 until nodeOffsets.size) {
                val p0 = nodeOffsets[i - 1]
                val p1 = nodeOffsets[i]
                val midX = (p0.x + p1.x) / 2f
                curvePath.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
            }
            clipRect(right = w * progress) {
                drawPath(
                    path = curvePath,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.45f),
                            WrappedLuxuryPalette.IvoryWhite.copy(alpha = 0.78f),
                            WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.88f)
                        )
                    ),
                    style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            val peakIdx = if (hasRealData) {
                normalizedPoints.indices.maxByOrNull { normalizedPoints[it] } ?: nodeOffsets.lastIndex
            } else {
                nodeOffsets.lastIndex
            }
            nodeOffsets.forEachIndexed { idx, pt ->
                if (idx.toFloat() / count <= progress) {
                    if (idx == peakIdx) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    WrappedLuxuryPalette.ChampagneGold.copy(alpha = 0.55f),
                                    Color.Transparent
                                ),
                                center = pt,
                                radius = 9.dp.toPx()
                            ),
                            radius = 9.dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = WrappedLuxuryPalette.ChampagneGold,
                            radius = 3.dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = WrappedLuxuryPalette.IvoryWhite,
                            radius = 1.6.dp.toPx(),
                            center = pt
                        )
                    } else if (idx % 3 == 1 && hasRealData) {
                        drawCircle(
                            color = WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.75f),
                            radius = 1.6.dp.toPx(),
                            center = pt
                        )
                    }
                }
            }
        }
    }
}
