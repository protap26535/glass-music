package com.example.wrapped.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.wrapped.PersonalWrappedData
import com.example.wrapped.WrappedGenreStat
import com.example.wrapped.WrappedShareManager
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private const val MAX_SECONDARY_GENRES = 5

@Composable
internal fun WrappedGenreSpectrumSlide(
    personal: PersonalWrappedData,
    reducedMotion: Boolean
) {
    val orderedGenres = remember(personal.genres) {
        personal.genres.sortedByDescending { it.percentage }
    }
    val dominantGenre = orderedGenres.firstOrNull() ?: return
    val secondaryGenres = remember(orderedGenres) {
        orderedGenres.drop(1).take(MAX_SECONDARY_GENRES)
    }
    val totalGenresCount = personal.genreDiversityCount.coerceAtLeast(orderedGenres.size)
    val extraGenresCount = (totalGenresCount - (1 + secondaryGenres.size)).coerceAtLeast(0)
    val scaleReferencePct = dominantGenre.percentage.coerceAtLeast(1f)

    val slideKey = remember(personal.periodKey, orderedGenres) {
        "${personal.periodKey}_${orderedGenres.joinToString("|") { "${it.genre}:${it.percentage}" }}"
    }

    val heroReveal = remember(slideKey) { Animatable(if (reducedMotion) 1f else 0f) }
    val heroScale = remember(slideKey) { Animatable(if (reducedMotion) 1f else 0.94f) }
    val heroPctAnim = remember(slideKey) {
        Animatable(if (reducedMotion) dominantGenre.percentage else 0f)
    }
    val heroBarAnim = remember(slideKey) { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(slideKey, reducedMotion) {
        if (reducedMotion) {
            heroReveal.snapTo(1f)
            heroScale.snapTo(1f)
            heroPctAnim.snapTo(dominantGenre.percentage)
            heroBarAnim.snapTo(1f)
        } else {
            heroReveal.snapTo(0f)
            heroScale.snapTo(0.94f)
            heroPctAnim.snapTo(0f)
            heroBarAnim.snapTo(0f)
            coroutineScope {
                launch {
                    heroReveal.animateTo(1f, WrappedMotion.gentleRevealTween(460))
                }
                launch {
                    heroScale.animateTo(1f, WrappedMotion.storyScaleSpring())
                }
                launch {
                    heroPctAnim.animateTo(
                        targetValue = dominantGenre.percentage,
                        animationSpec = tween(durationMillis = 760, easing = WrappedMotion.LiquidEase)
                    )
                }
                launch {
                    delay(110L)
                    heroBarAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 740, easing = WrappedMotion.LiquidEase)
                    )
                }
            }
        }
    }

    val glowTransition = rememberInfiniteTransition(label = "genre_spectrum_glow")
    val ambientPulse by glowTransition.animateFloat(
        initialValue = 0.78f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "genre_ambient_pulse"
    )
    val effectiveGlowAlpha = if (reducedMotion) 0.90f else ambientPulse

    val dominantMeta = remember(dominantGenre) {
        buildList {
            if (dominantGenre.listenMs > 0L) {
                add(WrappedShareManager.formatDurationPretty(dominantGenre.listenMs))
            }
            if (dominantGenre.playCount > 0) {
                add("${dominantGenre.playCount} plays")
            }
        }.joinToString(" • ")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp)
            .testTag("genre_spectrum_slide"),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center
    ) {
        // Editorial top header row: Eyebrow + total genres count
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = heroReveal.value },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SlideEyebrow(
                text = "GENRE SPECTRUM",
                accent = WrappedPalette.SpectralChartreuse,
                textAlign = TextAlign.Start
            )
            Text(
                text = "$totalGenresCount ${if (totalGenresCount == 1) "GENRE" else "GENRES"}",
                style = WrappedTypography.micro,
                color = WrappedPalette.MutedSilver,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Dominant (#1) Genre Editorial Spotlight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val glowRadius = size.width * 0.72f
                    val center = Offset(size.width * 0.36f, size.height * 0.44f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                WrappedPalette.SpectralChartreuse.copy(alpha = 0.14f * effectiveGlowAlpha * heroReveal.value),
                                WrappedPalette.CyberCyan.copy(alpha = 0.05f * effectiveGlowAlpha * heroReveal.value),
                                Color.Transparent
                            ),
                            center = center,
                            radius = glowRadius
                        ),
                        radius = glowRadius,
                        center = center
                    )
                }
                .graphicsLayer {
                    alpha = heroReveal.value
                    scaleX = heroScale.value
                    scaleY = heroScale.value
                }
                .testTag("dominant_genre_spotlight")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(WrappedPalette.SpectralChartreuse)
                )
                Text(
                    text = "#1 DOMINANT GENRE",
                    style = WrappedTypography.micro,
                    color = WrappedPalette.SpectralChartreuse.copy(alpha = 0.92f),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.3.sp
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = dominantGenre.genre,
                    fontFamily = OutfitDisplayFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 33.sp,
                    lineHeight = 36.sp,
                    letterSpacing = (-0.9).sp,
                    color = WrappedPalette.PureWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = formatGenrePercentage(heroPctAnim.value),
                    fontFamily = OutfitDisplayFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 42.sp,
                    lineHeight = 42.sp,
                    letterSpacing = (-1.6).sp,
                    color = WrappedPalette.SpectralChartreuse,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.End,
                    modifier = Modifier.testTag("dominant_genre_percentage")
                )
            }

            if (dominantMeta.isNotEmpty()) {
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = dominantMeta,
                    style = WrappedTypography.caption,
                    color = WrappedPalette.OffWhite.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            GenreSpectrumBar(
                progressFraction = heroBarAnim.value.coerceIn(0f, 1f),
                startColor = WrappedPalette.SpectralChartreuse,
                endColor = WrappedPalette.CyberCyan,
                glowAlpha = effectiveGlowAlpha,
                barHeightDp = 6f,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (secondaryGenres.isNotEmpty()) {
            Spacer(modifier = Modifier.height(22.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.8.dp)
                    .background(WrappedPalette.BorderHairline)
            )
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "RANKED BREAKDOWN",
                style = WrappedTypography.micro,
                color = WrappedPalette.MutedSilver.copy(alpha = 0.82f),
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp
            )

            Spacer(modifier = Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ranked_genres_list"),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                secondaryGenres.forEachIndexed { idx, genreStat ->
                    val rank = idx + 2
                    val accent = genreAccentForRank(rank)
                    val targetRatio = (genreStat.percentage / scaleReferencePct).coerceIn(0.03f, 1f)
                    RankedGenreRow(
                        slideKey = slideKey,
                        rank = rank,
                        index = idx,
                        genreStat = genreStat,
                        targetRatio = targetRatio,
                        accent = accent,
                        glowAlpha = effectiveGlowAlpha,
                        reducedMotion = reducedMotion
                    )
                }
            }

            if (extraGenresCount > 0) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "+ $extraGenresCount more ${if (extraGenresCount == 1) "genre" else "genres"} in your rotation",
                    style = WrappedTypography.micro,
                    color = WrappedPalette.MutedSilver.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun RankedGenreRow(
    slideKey: String,
    rank: Int,
    index: Int,
    genreStat: WrappedGenreStat,
    targetRatio: Float,
    accent: Color,
    glowAlpha: Float,
    reducedMotion: Boolean
) {
    val rowEntrance = remember(slideKey, rank) { Animatable(if (reducedMotion) 1f else 0f) }
    val barProgress = remember(slideKey, rank, targetRatio) {
        Animatable(if (reducedMotion) targetRatio else 0f)
    }

    LaunchedEffect(slideKey, rank, targetRatio, reducedMotion) {
        if (reducedMotion) {
            rowEntrance.snapTo(1f)
            barProgress.snapTo(targetRatio)
        } else {
            rowEntrance.snapTo(0f)
            barProgress.snapTo(0f)
            val entranceDelayMs = 150 + index * 70
            coroutineScope {
                launch {
                    rowEntrance.animateTo(
                        targetValue = 1f,
                        animationSpec = WrappedMotion.staggeredEntranceTween(
                            durationMs = 420,
                            delayMs = entranceDelayMs
                        )
                    )
                }
                launch {
                    delay((entranceDelayMs + 70).toLong())
                    barProgress.animateTo(
                        targetValue = targetRatio,
                        animationSpec = tween(
                            durationMillis = 660,
                            easing = WrappedMotion.LiquidEase
                        )
                    )
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = rowEntrance.value
                translationY = if (reducedMotion) 0f else (1f - rowEntrance.value) * 14f
            }
            .testTag("ranked_genre_row_$rank"),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = String.format(Locale.US, "%02d", rank),
                fontFamily = OutfitDisplayFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = accent.copy(alpha = 0.88f),
                modifier = Modifier.width(28.dp)
            )
            Text(
                text = genreStat.genre,
                fontFamily = DmSansBodyFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.5.sp,
                color = WrappedPalette.PureWhite.copy(alpha = 0.94f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = formatGenrePercentage(genreStat.percentage),
                fontFamily = OutfitDisplayFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                color = accent,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.End
            )
        }

        GenreSpectrumBar(
            progressFraction = barProgress.value.coerceIn(0f, 1f),
            startColor = accent.copy(alpha = 0.72f),
            endColor = accent,
            glowAlpha = glowAlpha * 0.8f,
            barHeightDp = 4.5f,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 28.dp)
        )
    }
}

@Composable
private fun GenreSpectrumBar(
    progressFraction: Float,
    startColor: Color,
    endColor: Color,
    glowAlpha: Float,
    barHeightDp: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.height(barHeightDp.dp)) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val corner = CornerRadius(h / 2f, h / 2f)
        drawRoundRect(
            color = Color.White.copy(alpha = 0.08f),
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = corner
        )

        if (progressFraction > 0.002f) {
            val fillWidth = (w * progressFraction).coerceIn(h, w)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(startColor, endColor),
                    startX = 0f,
                    endX = fillWidth
                ),
                topLeft = Offset.Zero,
                size = Size(fillWidth, h),
                cornerRadius = corner
            )

            val tipCenter = Offset(fillWidth - h * 0.4f, h / 2f)
            val tipGlowRadius = h * 1.9f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        endColor.copy(alpha = 0.34f * glowAlpha),
                        Color.Transparent
                    ),
                    center = tipCenter,
                    radius = tipGlowRadius
                ),
                radius = tipGlowRadius,
                center = tipCenter
            )
        }
    }
}

private fun genreAccentForRank(rank: Int): Color = when (rank) {
    2 -> WrappedPalette.CyberCyan
    3 -> WrappedPalette.CoralPink
    4 -> WrappedPalette.PeriwinkleViolet
    5 -> WrappedPalette.WarmAmber
    else -> WrappedPalette.SpectralAqua
}

private fun formatGenrePercentage(percentage: Float): String {
    val clamped = percentage.coerceIn(0f, 100f)
    return if (clamped > 0f && clamped < 1f) {
        String.format(Locale.US, "%.1f%%", clamped)
    } else {
        "${clamped.roundToInt()}%"
    }
}
