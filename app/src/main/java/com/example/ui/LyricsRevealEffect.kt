package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * Pure timestamp-to-reveal calculations for synchronized lyrics rendering.
 */
internal object LyricRevealMath {

    /**
     * Interpolates playback timestamp between discrete player progress ticks at display refresh rate,
     * scaled by [playbackSpeed] and safely bounded by [maxLookaheadMs] so the reveal never runs
     * away if audio buffering stalls.
     */
    fun computeInterpolatedTimestampMs(
        anchorTimestampMs: Long,
        elapsedSinceAnchorNanos: Long,
        isPlaying: Boolean,
        playbackSpeed: Float,
        maxLookaheadMs: Long = 90L
    ): Long {
        if (!isPlaying || elapsedSinceAnchorNanos <= 0L) {
            return anchorTimestampMs
        }
        val safeSpeed = playbackSpeed.coerceIn(0.25f, 4.0f)
        val deltaMs = ((elapsedSinceAnchorNanos / 1_000_000.0) * safeSpeed)
            .toLong()
            .coerceIn(0L, maxLookaheadMs)
        return anchorTimestampMs + deltaMs
    }

    /**
     * Computes normalized `[0f..1f]` reveal progress for a lyric line covering `[lineStartMs, lineEndMs)`.
     */
    fun computeRevealProgress(
        timestampMs: Long,
        lineStartMs: Long,
        lineEndMs: Long
    ): Float {
        if (timestampMs <= lineStartMs) return 0f
        if (timestampMs >= lineEndMs) return 1f
        val durationMs = (lineEndMs - lineStartMs).coerceAtLeast(100L)
        return ((timestampMs - lineStartMs).toDouble() / durationMs.toDouble())
            .toFloat()
            .coerceIn(0f, 1f)
    }

    /**
     * Maps line-wide `[0f..1f]` reveal progress onto a single wrapped visual line segment.
     */
    fun computeWrappedLineFraction(
        lineStartOffsetPx: Float,
        lineWidthPx: Float,
        totalWidthPx: Float,
        overallProgress: Float
    ): Float {
        if (totalWidthPx <= 0f) return overallProgress.coerceIn(0f, 1f)
        val clampedOverall = overallProgress.coerceIn(0f, 1f)
        if (clampedOverall <= 0f) return 0f
        if (clampedOverall >= 1f) return 1f
        val safeWidth = lineWidthPx.coerceAtLeast(1f)
        val revealedSpanPx = clampedOverall * totalWidthPx
        return ((revealedSpanPx - lineStartOffsetPx) / safeWidth).coerceIn(0f, 1f)
    }

    /**
     * Guarantees high-contrast, luminous revealed lyric tint even for dark album cover hues.
     */
    fun resolveRevealAccentColor(artworkColor: Color): Color {
        val blendToWhite = if (artworkColor.luminance() < 0.35f) 0.75f else 0.40f
        return lerp(artworkColor, Color.White, blendToWhite)
    }
}

/**
 * Produces a 60/120fps interpolated track timestamp anchored to [progressFlow] + [offsetMs].
 * Collects playback flows inside a coroutine and updates a [State] read exclusively during the
 * Draw phase so active lyric reveals run with zero per-frame recompositions and zero idle loops
 * when paused.
 */
@Composable
fun rememberSynchronizedLyricTimestampState(
    progressFlow: StateFlow<Long>,
    isPlayingFlow: StateFlow<Boolean>,
    playbackSpeedFlow: StateFlow<Float>,
    offsetMs: Long
): State<Long> {
    val interpolatedState = remember { mutableLongStateOf(progressFlow.value + offsetMs) }

    LaunchedEffect(progressFlow, isPlayingFlow, playbackSpeedFlow, offsetMs) {
        var anchorTimestampMs = progressFlow.value + offsetMs
        var anchorFrameNanos = -1L
        var currentSpeed = playbackSpeedFlow.value
        interpolatedState.longValue = anchorTimestampMs

        coroutineScope {
            launch {
                progressFlow.collect { rawMs ->
                    anchorTimestampMs = rawMs + offsetMs
                    anchorFrameNanos = -1L
                    interpolatedState.longValue = anchorTimestampMs
                }
            }
            launch {
                playbackSpeedFlow.collect { speed ->
                    currentSpeed = speed
                }
            }
            launch {
                isPlayingFlow.collectLatest { playing ->
                    anchorTimestampMs = progressFlow.value + offsetMs
                    anchorFrameNanos = -1L
                    interpolatedState.longValue = anchorTimestampMs
                    if (!playing) return@collectLatest

                    while (true) {
                        withFrameNanos { frameNanos ->
                            if (anchorFrameNanos < 0L) {
                                anchorFrameNanos = frameNanos
                            }
                            interpolatedState.longValue = LyricRevealMath.computeInterpolatedTimestampMs(
                                anchorTimestampMs = anchorTimestampMs,
                                elapsedSinceAnchorNanos = frameNanos - anchorFrameNanos,
                                isPlaying = true,
                                playbackSpeed = currentSpeed
                            )
                        }
                    }
                }
            }
        }
    }

    return interpolatedState
}

/**
 * Custom Compose synchronized lyric reveal composable.
 *
 * Uses [TextLayoutResult] per-line geometry inside an offscreen composited layer (`BlendMode.SrcIn`)
 * driven purely in the Draw phase by the live playing track's timestamp, sweeping a feathered
 * luminous wavefront smoothly across single or multi-line wrapped lyrics at 60/120fps with zero
 * per-frame recompositions.
 */
@Composable
fun SynchronizedLyricRevealText(
    text: String,
    lineStartMs: Long,
    lineEndMs: Long,
    timestampProvider: () -> Long,
    artworkColor: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 24.sp,
    lineHeight: TextUnit = 30.sp
) {
    var textLayoutResult by remember(text) { mutableStateOf<TextLayoutResult?>(null) }

    // Subtle upward entrance lift when a new line becomes active
    val revealLift = remember(lineStartMs, text) { Animatable(1f) }
    LaunchedEffect(lineStartMs, text) {
        revealLift.snapTo(1f)
        revealLift.animateTo(
            targetValue = 0f,
            animationSpec = spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }

    val revealedColor = remember(artworkColor) {
        LyricRevealMath.resolveRevealAccentColor(artworkColor)
    }
    val glintColor = Color.White
    val unrevealedColor = remember { Color.White.copy(alpha = 0.42f) }

    Text(
        text = text,
        color = Color.White,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        onTextLayout = { textLayoutResult = it },
        style = TextStyle(
            shadow = Shadow(
                color = artworkColor.copy(alpha = 0.38f),
                offset = Offset(0f, 0f),
                blurRadius = 14f
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("active_lyric_reveal_text")
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                translationY = revealLift.value * 5.dp.toPx()
            }
            .drawWithContent {
                drawContent()

                val layout = textLayoutResult ?: return@drawWithContent
                val lineCount = layout.lineCount
                if (lineCount <= 0) return@drawWithContent

                val overallProgress = LyricRevealMath.computeRevealProgress(
                    timestampMs = timestampProvider(),
                    lineStartMs = lineStartMs,
                    lineEndMs = lineEndMs
                )

                var totalWidthPx = 0f
                for (i in 0 until lineCount) {
                    val w = (layout.getLineRight(i) - layout.getLineLeft(i)).coerceAtLeast(0f)
                    totalWidthPx += w
                }
                if (totalWidthPx <= 0f) {
                    drawRect(
                        color = if (overallProgress > 0.5f) revealedColor else unrevealedColor,
                        blendMode = BlendMode.SrcIn
                    )
                    return@drawWithContent
                }

                var cumulativeOffsetPx = 0f
                for (i in 0 until lineCount) {
                    val lineLeft = layout.getLineLeft(i)
                    val lineRight = layout.getLineRight(i)
                    val lineTop = if (i == 0) 0f else layout.getLineTop(i).coerceIn(0f, size.height)
                    val lineBottom = if (i == lineCount - 1) size.height else layout.getLineBottom(i).coerceIn(lineTop, size.height)
                    val lineHeightPx = (lineBottom - lineTop).coerceAtLeast(1f)
                    val lineWidth = (lineRight - lineLeft).coerceAtLeast(1f)

                    val lineFraction = LyricRevealMath.computeWrappedLineFraction(
                        lineStartOffsetPx = cumulativeOffsetPx,
                        lineWidthPx = lineWidth,
                        totalWidthPx = totalWidthPx,
                        overallProgress = overallProgress
                    )
                    cumulativeOffsetPx += lineWidth

                    when {
                        lineFraction <= 0f -> {
                            drawRect(
                                color = unrevealedColor,
                                topLeft = Offset(0f, lineTop),
                                size = Size(size.width, lineHeightPx),
                                blendMode = BlendMode.SrcIn
                            )
                        }
                        lineFraction >= 1f -> {
                            drawRect(
                                color = revealedColor,
                                topLeft = Offset(0f, lineTop),
                                size = Size(size.width, lineHeightPx),
                                blendMode = BlendMode.SrcIn
                            )
                        }
                        else -> {
                            val featherPx = min(28.dp.toPx(), lineWidth * 0.35f + 10.dp.toPx())
                                .coerceAtLeast(4f)
                            val isRtl = layout.getParagraphDirection(i) == ResolvedTextDirection.Rtl
                            val sweepSpan = lineWidth + (2f * featherPx)
                            val edgeX = if (isRtl) {
                                (lineRight + featherPx) - (lineFraction * sweepSpan)
                            } else {
                                (lineLeft - featherPx) + (lineFraction * sweepSpan)
                            }
                            val startX = if (isRtl) edgeX + featherPx else edgeX - featherPx
                            val endX = if (isRtl) edgeX - featherPx else edgeX + featherPx

                            val sweepBrush = Brush.horizontalGradient(
                                0.0f to revealedColor,
                                0.55f to glintColor,
                                1.0f to unrevealedColor,
                                startX = startX,
                                endX = endX,
                                tileMode = TileMode.Clamp
                            )
                            drawRect(
                                brush = sweepBrush,
                                topLeft = Offset(0f, lineTop),
                                size = Size(size.width, lineHeightPx),
                                blendMode = BlendMode.SrcIn
                            )
                        }
                    }
                }
            }
    )
}
