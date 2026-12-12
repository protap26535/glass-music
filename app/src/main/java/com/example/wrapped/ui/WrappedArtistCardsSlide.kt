package com.example.wrapped.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwipeRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.platform.LocalView
import com.example.wrapped.WrappedTopSong
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.wrapped.WrappedShareManager
import com.example.wrapped.WrappedTopArtist
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private data class FoilBurstParticle(
    val angleRad: Float,
    val speedFactor: Float,
    val radiusDp: Float,
    val color: Color,
    val isStar: Boolean
)

/**
 * Slide 24: Iridescent Obsidian & Liquid Foil Booster Pack.
 * Users can swipe horizontally across the foil tear seam OR tap "Unseal Pack"
 * to peel off the liquid seal and unlock their Top Artists collector deck.
 */
@Composable
fun FoilCardPackSlide(
    topArtistCount: Int,
    isOpened: Boolean,
    onRipOpenPack: () -> Unit,
    onProceedToCards: () -> Unit,
    reducedMotion: Boolean = false
) {
    var tearProgress by remember { mutableFloatStateOf(if (isOpened) 1f else 0f) }
    LaunchedEffect(isOpened) {
        if (isOpened) tearProgress = 1f
    }

    val burstProgress = remember { Animatable(0f) }
    LaunchedEffect(isOpened, reducedMotion) {
        if (isOpened && !reducedMotion) {
            burstProgress.snapTo(0f)
            burstProgress.animateTo(1f, tween(durationMillis = 820, easing = FastOutSlowInEasing))
        } else {
            burstProgress.snapTo(1f)
        }
    }

    val topStripSlide by animateFloatAsState(
        targetValue = if (isOpened) 1f else (tearProgress * 0.28f),
        animationSpec = if (reducedMotion) tween(80) else WrappedMotion.cardFlipSpring(),
        label = "top_foil_strip_tear"
    )
    val packScale by animateFloatAsState(
        targetValue = if (isOpened && !reducedMotion) 1.035f else 1f,
        animationSpec = WrappedMotion.subtlePopSpring(),
        label = "foil_pack_pop"
    )

    val inf = rememberInfiniteTransition(label = "foil_shimmer")
    val shimmerX by inf.animateFloat(
        initialValue = -320f,
        targetValue = 1150f,
        animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Restart),
        label = "foil_sweep"
    )
    val promptPulse by inf.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "seam_prompt_pulse"
    )
    val effectiveShimmerX = if (reducedMotion) 320f else shimmerX
    val effectivePromptAlpha = if (isOpened || reducedMotion) 1f else promptPulse

    val burstParticles = remember {
        val palette = listOf(
            WrappedPalette.LimeElectric,
            WrappedPalette.AquaCyan,
            WrappedPalette.CoralPink,
            WrappedPalette.PeriwinkleViolet,
            WrappedPalette.PureWhite
        )
        List(22) { idx ->
            val deg = (idx * (360f / 22f)) + (idx % 3) * 6f
            FoilBurstParticle(
                angleRad = (deg * PI / 180.0).toFloat(),
                speedFactor = 0.55f + (idx % 5) * 0.14f,
                radiusDp = 2.6f + (idx % 3) * 1.1f,
                color = palette[idx % palette.size],
                isStar = idx % 3 == 0
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "COLLECTOR EDITION",
            style = WrappedTypography.eyebrow,
            color = WrappedPalette.AquaCyan
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isOpened) "Edition Unlocked" else "Swipe Right Across Seal",
            style = WrappedTypography.displayTitle,
            color = if (isOpened) WrappedPalette.LimeElectric else WrappedPalette.PureWhite,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(18.dp))

        Box(
            modifier = Modifier.size(width = 270.dp, height = 346.dp),
            contentAlignment = Alignment.Center
        ) {
            if (!reducedMotion && isOpened && burstProgress.value > 0f && burstProgress.value < 0.99f) {
                Canvas(modifier = Modifier.fillMaxSize().zIndex(4f)) {
                    val origin = Offset(size.width * 0.5f, size.height * 0.22f)
                    val p = burstProgress.value
                    val fade = (1f - p).coerceIn(0f, 1f)
                    burstParticles.forEach { particle ->
                        val dist = (140.dp.toPx() * particle.speedFactor) * p
                        val cx = origin.x + cos(particle.angleRad) * dist
                        val cy = origin.y + sin(particle.angleRad) * dist - (20.dp.toPx() * p)
                        val c = particle.color.copy(alpha = fade * 0.92f)
                        if (particle.isStar) {
                            drawFourPointStar(Offset(cx, cy), particle.radiusDp.dp.toPx() * 2.1f, c)
                        } else {
                            drawCircle(color = c, radius = particle.radiusDp.dp.toPx(), center = Offset(cx, cy))
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .width(244.dp)
                    .height(326.dp)
                    .graphicsLayer {
                        scaleX = packScale
                        scaleY = packScale
                    }
                    .pointerInput(isOpened) {
                        if (!isOpened) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (tearProgress >= 0.45f) {
                                        tearProgress = 1f
                                        onRipOpenPack()
                                    } else {
                                        tearProgress = 0f
                                    }
                                }
                            ) { _, dragAmount ->
                                tearProgress = (tearProgress + abs(dragAmount) / 210f).coerceIn(0f, 1f)
                                if (tearProgress >= 0.80f) {
                                    onRipOpenPack()
                                }
                            }
                        }
                    }
                    .clickable {
                        if (!isOpened) onRipOpenPack() else onProceedToCards()
                    }
                    .testTag("wrapped_foil_pack"),
                contentAlignment = Alignment.Center
            ) {
                val bodyShape = RoundedCornerShape(
                    bottomStart = 28.dp,
                    bottomEnd = 28.dp,
                    topStart = 10.dp,
                    topEnd = 10.dp
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 44.dp)
                        .shadow(20.dp, bodyShape)
                        .clip(bodyShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF0E1016),
                                    Color(0xFF17182B),
                                    WrappedPalette.CyberCyan.copy(alpha = 0.24f),
                                    WrappedPalette.ElectricViolet.copy(alpha = 0.22f),
                                    Color(0xFF0D0E12)
                                ),
                                start = Offset(effectiveShimmerX - 240f, 0f),
                                end = Offset(effectiveShimmerX + 240f, 520f)
                            )
                        )
                        .border(
                            width = 1.4.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    WrappedPalette.AquaCyan.copy(alpha = 0.80f),
                                    WrappedPalette.BorderHairline,
                                    WrappedPalette.ElectricViolet.copy(alpha = 0.55f)
                                )
                            ),
                            shape = bodyShape
                        )
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(
                                width = 0.7.dp,
                                color = WrappedPalette.AquaCyan.copy(alpha = 0.24f),
                                shape = RoundedCornerShape(18.dp)
                            )
                            .padding(14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(CircleShape)
                                    .background(WrappedPalette.BgDeep.copy(alpha = 0.72f))
                                    .border(1.2.dp, WrappedPalette.AquaCyan.copy(alpha = 0.65f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isOpened) Icons.Default.AutoAwesome else Icons.Default.SwipeRight,
                                    contentDescription = null,
                                    tint = if (isOpened) WrappedPalette.LimeElectric else WrappedPalette.AquaCyan,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Text(
                                text = "GLASS MUSIC",
                                style = WrappedTypography.eyebrow,
                                color = WrappedPalette.AquaCyan
                            )
                            Text(
                                text = "Artist Trading Deck",
                                style = WrappedTypography.headline,
                                color = WrappedPalette.PureWhite,
                                textAlign = TextAlign.Center
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(WrappedPalette.GlassControl)
                                    .border(0.8.dp, WrappedPalette.BorderHairline, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "${topArtistCount.coerceAtMost(5)} Numbered Cards",
                                    style = WrappedTypography.caption,
                                    color = WrappedPalette.LimeElectric,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Liquid holographic top foil tear strip
                val stripShape = RoundedCornerShape(
                    topStart = 20.dp,
                    topEnd = 20.dp,
                    bottomStart = 6.dp,
                    bottomEnd = 6.dp
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(46.dp)
                        .graphicsLayer {
                            translationX = topStripSlide * 190f
                            translationY = -topStripSlide * 88f
                            rotationZ = -topStripSlide * 20f
                            alpha = (1f - topStripSlide * 0.92f).coerceIn(0f, 1f)
                        }
                        .clip(stripShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    WrappedPalette.ElectricViolet,
                                    WrappedPalette.CyberCyan,
                                    WrappedPalette.LimeElectric
                                )
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.72f), stripShape),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val y = size.height - 3.dp.toPx()
                        val endX = size.width * tearProgress.coerceIn(0.10f, 1f)
                        drawLine(
                            color = WrappedPalette.PureWhite.copy(alpha = 0.92f),
                            start = Offset(10.dp.toPx(), y),
                            end = Offset(endX, y),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    Text(
                        text = "TEAR TO UNSEAL •••••►",
                        style = WrappedTypography.micro,
                        color = WrappedPalette.BgDeep,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.4.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Button(
            onClick = {
                if (!isOpened) onRipOpenPack() else onProceedToCards()
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isOpened) WrappedPalette.LimeElectric else WrappedPalette.PureWhite,
                contentColor = WrappedPalette.BgDeep
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
                .height(48.dp)
                .testTag("wrapped_open_pack_btn")
        ) {
            Text(
                text = if (isOpened) "Reveal Your Artist Cards →" else "Unseal Pack",
                style = WrappedTypography.bodyMedium,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

/**
 * Slide 25: Iridescent Collector Deck (#5 -> #1) with horizontal swipe,
 * vibrant accent spine tabs, 3D Y-axis spring flip for back telemetry,
 * and holographic liquid spotlight rays on #1 reveal.
 */
@Composable
fun ArtistTradingCardsSlide(
    topArtists: List<WrappedTopArtist>,
    topSongs: List<WrappedTopSong>,
    totalListenMs: Long,
    flippedRanks: Set<Int>,
    onToggleFlip: (Int) -> Unit,
    onPlaySong: (WrappedTopSong) -> Unit,
    onPlayArtist: ((WrappedTopArtist) -> Unit)? = null,
    reducedMotion: Boolean = false
) {
    val deckCards = remember(topArtists) {
        topArtists.take(5).sortedByDescending { it.rank }
    }
    var activeIndex by remember(deckCards) { mutableIntStateOf(0) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }

    val animatedDragX by animateFloatAsState(
        targetValue = dragOffsetX,
        animationSpec = if (reducedMotion) tween(60) else WrappedMotion.cardFlipSpring(),
        label = "deck_drag_x"
    )

    val currentCard = deckCards.getOrNull(activeIndex)
    val isTopOneActive = currentCard?.rank == 1

    val inf = rememberInfiniteTransition(label = "rank1_celebration")
    val rayRotation by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing), RepeatMode.Restart),
        label = "liquid_rays_spin"
    )
    val starTwinkle by inf.animateFloat(
        initialValue = 0.38f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "star_twinkle"
    )
    val effectiveRayRotation = if (reducedMotion) 15f else rayRotation
    val effectiveTwinkle = if (reducedMotion) 0.72f else starTwinkle

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = if (isTopOneActive) "#1 CROWNED ARTIST" else "COLLECTIBLE ARTIST DECK",
            style = WrappedTypography.eyebrow,
            color = if (isTopOneActive) WrappedPalette.LimeElectric else WrappedPalette.AquaCyan
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Swipe deck (#5 → #1) • Tap card to flip stats",
            style = WrappedTypography.caption,
            color = WrappedPalette.MutedSilver
        )
        Spacer(modifier = Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(388.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isTopOneActive) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width * 0.5f, size.height * 0.5f)
                    val rayCount = 12
                    rotate(degrees = effectiveRayRotation, pivot = center) {
                        for (i in 0 until rayCount) {
                            val angle = (i * (360f / rayCount)) * (PI / 180f).toFloat()
                            val halfSpread = 0.10f
                            val rayLen = size.maxDimension * 0.60f
                            val p1 = Offset(center.x + cos(angle - halfSpread) * rayLen, center.y + sin(angle - halfSpread) * rayLen)
                            val p2 = Offset(center.x + cos(angle + halfSpread) * rayLen, center.y + sin(angle + halfSpread) * rayLen)
                            val rayPath = Path().apply {
                                moveTo(center.x, center.y)
                                lineTo(p1.x, p1.y)
                                lineTo(p2.x, p2.y)
                                close()
                            }
                            drawPath(
                                path = rayPath,
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        WrappedPalette.LimeElectric.copy(alpha = 0.24f),
                                        WrappedPalette.CyberCyan.copy(alpha = 0.14f),
                                        Color.Transparent
                                    ),
                                    center = center,
                                    radius = rayLen
                                )
                            )
                        }
                    }

                    val starPositions = listOf(
                        Offset(size.width * 0.14f, size.height * 0.16f) to 1f,
                        Offset(size.width * 0.87f, size.height * 0.18f) to 0.82f,
                        Offset(size.width * 0.11f, size.height * 0.78f) to 0.75f,
                        Offset(size.width * 0.89f, size.height * 0.74f) to 0.95f,
                        Offset(size.width * 0.50f, size.height * 0.05f) to 0.88f
                    )
                    starPositions.forEachIndexed { idx, (pos, scale) ->
                        val alpha = if (idx % 2 == 0) effectiveTwinkle else (1.28f - effectiveTwinkle).coerceIn(0.28f, 0.95f)
                        drawFourPointStar(
                            center = pos,
                            radius = 10.dp.toPx() * scale,
                            color = (if (idx % 2 == 0) WrappedPalette.LimeElectric else WrappedPalette.AquaCyan).copy(alpha = alpha)
                        )
                    }
                }
            }

            val drawOrder = remember(deckCards, activeIndex) {
                deckCards.indices.sortedBy { idx ->
                    when {
                        idx == activeIndex -> 2f
                        idx > activeIndex -> 1f - (idx - activeIndex) * 0.01f
                        else -> -1f + idx * 0.01f
                    }
                }
            }

            drawOrder.forEach { idx ->
                val artist = deckCards[idx]
                val distanceAhead = idx - activeIndex
                val isTop = idx == activeIndex
                val behindOffset = when {
                    isTop -> 0f
                    distanceAhead > 0 -> distanceAhead.coerceAtMost(3).toFloat()
                    else -> (deckCards.size + distanceAhead).coerceAtMost(3).toFloat()
                }
                val stackScale by animateFloatAsState(
                    targetValue = if (isTop) 1f else (1f - behindOffset * 0.05f).coerceAtLeast(0.84f),
                    animationSpec = if (reducedMotion) tween(60) else WrappedMotion.subtlePopSpring(),
                    label = "stack_scale_$idx"
                )
                val stackShiftX by animateFloatAsState(
                    targetValue = if (isTop) animatedDragX else behindOffset * 18f,
                    animationSpec = if (reducedMotion) tween(60) else WrappedMotion.subtlePopSpring(),
                    label = "stack_shift_x_$idx"
                )
                val stackShiftY by animateFloatAsState(
                    targetValue = if (isTop) 0f else behindOffset * 10f,
                    animationSpec = if (reducedMotion) tween(60) else WrappedMotion.subtlePopSpring(),
                    label = "stack_shift_y_$idx"
                )

                val swipeModifier = if (isTop && deckCards.size > 1) {
                    Modifier.pointerInput(activeIndex, deckCards.size) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (dragOffsetX < -85f) {
                                    activeIndex = (activeIndex + 1) % deckCards.size
                                } else if (dragOffsetX > 85f) {
                                    activeIndex = (activeIndex - 1 + deckCards.size) % deckCards.size
                                }
                                dragOffsetX = 0f
                            },
                            onDragCancel = { dragOffsetX = 0f }
                        ) { _, dragAmount ->
                            dragOffsetX = (dragOffsetX + dragAmount).coerceIn(-240f, 240f)
                        }
                    }
                } else {
                    Modifier
                }

                Box(
                    modifier = Modifier
                        .zIndex(if (isTop) 3f else (2f - behindOffset * 0.25f))
                        .graphicsLayer {
                            translationX = stackShiftX
                            translationY = stackShiftY
                            scaleX = stackScale
                            scaleY = stackScale
                            rotationZ = if (reducedMotion) 0f else if (isTop) (animatedDragX / 28f) else (behindOffset * 2f)
                            alpha = if (isTop) 1f else (1f - behindOffset * 0.24f).coerceIn(0.32f, 0.82f)
                        }
                        .then(swipeModifier)
                ) {
                    FlippableArtistTradingCard(
                        artist = artist,
                        totalListenMs = totalListenMs,
                        isFlipped = artist.rank in flippedRanks,
                        reducedMotion = reducedMotion,
                        onFlip = {
                            if (isTop) {
                                onToggleFlip(artist.rank)
                            } else {
                                activeIndex = idx
                            }
                        }
                    )
                }
            }
        }

        if (deckCards.size > 1) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                deckCards.forEachIndexed { idx, card ->
                    val selected = idx == activeIndex
                    val accent = liquidAccentForRank(card.rank)
                    Box(
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) accent else WrappedPalette.GlassControl)
                            .border(
                                width = 0.9.dp,
                                color = if (selected) accent else WrappedPalette.BorderHairline,
                                shape = RoundedCornerShape(999.dp)
                            )
                            .clickable { activeIndex = idx }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "#${card.rank}",
                            style = WrappedTypography.caption,
                            color = if (selected) WrappedPalette.BgDeep else WrappedPalette.PureWhite,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
        }

        if (currentCard != null) {
            Spacer(modifier = Modifier.height(10.dp))
            val view = LocalView.current
            Button(
                onClick = {
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    if (onPlayArtist != null) {
                        onPlayArtist(currentCard)
                    } else {
                        val song = resolveSongForArtist(currentCard, topSongs)
                        if (song != null) onPlaySong(song)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = WrappedPalette.PureWhite,
                    contentColor = WrappedPalette.StoryCharcoal
                ),
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                modifier = Modifier.height(44.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Play ${currentCard.artistName}'s Top Track", style = WrappedTypography.bodyMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun liquidAccentForRank(rank: Int): Color = when (rank) {
    1 -> WrappedPalette.LimeElectric
    2 -> WrappedPalette.AquaCyan
    3 -> WrappedPalette.CoralPink
    4 -> WrappedPalette.PeriwinkleViolet
    else -> WrappedPalette.WarmAmber
}

@Composable
private fun FlippableArtistTradingCard(
    artist: WrappedTopArtist,
    totalListenMs: Long,
    isFlipped: Boolean,
    reducedMotion: Boolean,
    onFlip: () -> Unit
) {
    val density = LocalDensity.current.density
    val rotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = if (reducedMotion) tween(100) else WrappedMotion.cardFlipSpring(),
        label = "card_flip_${artist.rank}"
    )
    val isTopOne = artist.rank == 1
    val accent = liquidAccentForRank(artist.rank)
    val frameBrush = if (isTopOne) {
        Brush.linearGradient(
            listOf(
                WrappedPalette.LimeElectric,
                WrappedPalette.AquaCyan,
                WrappedPalette.ElectricViolet
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                accent.copy(alpha = 0.85f),
                WrappedPalette.BorderHairline
            )
        )
    }

    val cardShape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .width(272.dp)
            .height(374.dp)
            .graphicsLayer {
                rotationY = rotation
                cameraDistance = 14f * density
            }
            .shadow(18.dp, cardShape)
            .clip(cardShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1A1B24), WrappedPalette.BgSurface, Color(0xFF0D0E12))
                )
            )
            .border(1.6.dp, frameBrush, cardShape)
            .clickable(onClick = onFlip)
            .testTag("artist_trading_card_${artist.rank}")
    ) {
        // Liquid Spine Collector Tab
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(6.dp)
                .fillMaxHeight(0.66f)
                .clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(accent, WrappedPalette.ElectricViolet.copy(alpha = 0.6f), accent)
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            if (rotation <= 90f) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(accent)
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (isTopOne) "#1 TOP ARTIST" else "#${artist.rank} COLLECTOR",
                                style = WrappedTypography.micro,
                                color = WrappedPalette.BgDeep,
                                fontWeight = FontWeight.Black
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Flip,
                            contentDescription = "Flip Card",
                            tint = WrappedPalette.MutedSilver,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(148.dp)
                            .shadow(
                                elevation = 16.dp,
                                shape = CircleShape,
                                ambientColor = accent.copy(alpha = 0.35f),
                                spotColor = accent.copy(alpha = 0.45f)
                            )
                            .clip(CircleShape)
                            .background(WrappedPalette.StoryCharcoal)
                            .border(2.2.dp, frameBrush, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!artist.imageUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = artist.imageUrl,
                                contentDescription = artist.artistName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Default.Person, contentDescription = null, tint = WrappedPalette.PureWhite, modifier = Modifier.size(54.dp))
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = artist.artistName,
                            style = WrappedTypography.headline,
                            color = WrappedPalette.PureWhite,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val badgeText = when {
                            artist.topFanPercent != null -> {
                                val pct = artist.topFanPercent
                                val pctText = if (pct % 1f == 0f) pct.toInt().toString() else "%.1f".format(Locale.US, pct)
                                "Top $pctText% Listener"
                            }
                            artist.globalFanRank != null -> "Community Rank #${artist.globalFanRank}"
                            else -> "${WrappedShareManager.formatDurationPretty(artist.listenMs)} • ${artist.playCount} plays"
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(accent.copy(alpha = 0.16f))
                                .border(0.8.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = badgeText,
                                style = WrappedTypography.caption,
                                color = accent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Text(
                        text = "Tap card for telemetry",
                        style = WrappedTypography.micro,
                        color = WrappedPalette.MutedSilver
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationY = 180f },
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = artist.artistName,
                            style = WrappedTypography.cardTitle,
                            color = WrappedPalette.PureWhite,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "#${artist.rank}",
                            style = WrappedTypography.cardTitle,
                            color = accent,
                            fontWeight = FontWeight.Black
                        )
                    }

                    val sharePct = if (totalListenMs > 0L) {
                        ((artist.listenMs.toDouble() / totalListenMs.toDouble()) * 100.0).toInt().coerceIn(0, 100)
                    } else 0
                    val powerScore = ((artist.listenMs / 60_000L) * 10L + artist.playCount * 25L).coerceAtLeast(100L)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CardStatLine("Listen Time", WrappedShareManager.formatDurationPretty(artist.listenMs))
                        CardStatLine("Qualified Plays", "${artist.playCount} streams • $sharePct% share")
                        CardStatLine("Tracks & Days", "${artist.distinctSongs.coerceAtLeast(1)} songs • ${artist.daysListened.coerceAtLeast(1)} days")
                        CardStatLine("Listening Power", "%,d pts".format(Locale.US, powerScore))
                        if (!artist.topSongTitle.isNullOrBlank()) {
                            CardStatLine("#1 Song by Artist", artist.topSongTitle)
                        }
                        if (artist.firstHeardEpochMs > 0L) {
                            CardStatLine("First Stream", formatEpochDate(artist.firstHeardEpochMs))
                        }
                    }

                    Text(
                        text = "Tap to flip back",
                        style = WrappedTypography.micro,
                        color = WrappedPalette.MutedSilver,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
        }
    }
}

@Composable
private fun CardStatLine(label: String, value: String) {
    Column {
        Text(
            text = label.uppercase(Locale.US),
            style = WrappedTypography.micro,
            color = WrappedPalette.MutedSilver,
            fontSize = 9.5.sp
        )
        Text(
            text = value,
            style = WrappedTypography.bodyMedium,
            color = WrappedPalette.PureWhite,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFourPointStar(
    center: Offset,
    radius: Float,
    color: Color
) {
    val inner = radius * 0.28f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(path = path, color = color)
}

private fun resolveSongForArtist(artist: com.example.wrapped.WrappedTopArtist, topSongs: List<WrappedTopSong>): WrappedTopSong? {
    val byId = artist.topSongId?.takeIf { it.isNotBlank() }?.let { id ->
        topSongs.firstOrNull { it.songId == id }
    }
    if (byId != null) return byId
    val byArtist = topSongs.firstOrNull {
        (!artist.artistId.isNullOrBlank() && it.artistId == artist.artistId) ||
            it.artistName.trim().equals(artist.artistName.trim(), ignoreCase = true)
    }
    if (byArtist != null) return byArtist
    val byTitle = artist.topSongTitle?.takeIf { it.isNotBlank() }?.let { t ->
        topSongs.firstOrNull { it.title.trim().equals(t.trim(), ignoreCase = true) }
    }
    return byTitle ?: topSongs.firstOrNull()
}
