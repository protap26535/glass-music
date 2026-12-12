package com.example.wrapped.ui

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.palette.graphics.Palette
import coil.Coil
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.wrapped.PersonalWrappedData
import com.example.wrapped.WrappedPeriodType
import com.example.wrapped.WrappedShareManager
import com.example.wrapped.WrappedTopSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class TopSongRevealStage {
    INTRO_ALL_10,
    SPOTLIGHT
}

@Immutable
private data class CoverAmbientPair(
    val primary: Color,
    val secondary: Color
)

@Immutable
private data class CoverSpatialTarget(
    val centerX: Float,
    val centerY: Float,
    val scale: Float,
    val rotationZ: Float,
    val rotationX: Float,
    val alpha: Float,
    val zIndex: Float,
    val glowStrength: Float
)

/**
 * Top 10 Songs -> Top 3 Cinematic Selection & Interactive Stage.
 *
 * 1. Displays all 10 square album covers in a clean, balanced gallery intro.
 * 2. Sequentially selects and elevates #3 -> #2 -> #1 smoothly onto the main spotlight stage,
 *    while organizing the full Top 10 collection into a crisp 5x2 square dock below.
 * 3. Supports horizontal swipe browsing across #1..#10 and tap-to-select on any dock cover
 *    with spring physics, parallax depth, subtle haptics, and zero conflict with story navigation.
 */
@Composable
internal fun WrappedTopSongsSpotlightSlide(
    personal: PersonalWrappedData,
    reducedMotion: Boolean,
    onPlaySong: (WrappedTopSong) -> Unit
) {
    val top10 = remember(personal.topSongs) { personal.topSongs.take(10) }
    if (top10.isEmpty()) return

    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    val slideKey = remember(personal.periodKey, top10) {
        "${personal.periodKey}_${top10.joinToString("|") { it.songId }}"
    }

    // Async Palette extraction from real album covers (cached by songId)
    val ambientBySongId = remember(slideKey) { mutableStateMapOf<String, CoverAmbientPair>() }

    LaunchedEffect(slideKey) {
        val loader = Coil.imageLoader(context)
        top10.forEachIndexed { idx, song ->
            val uri = song.artworkUri
            if (!uri.isNullOrBlank()) {
                launch(Dispatchers.IO) {
                    runCatching {
                        loader.enqueue(
                            ImageRequest.Builder(context)
                                .data(uri)
                                .size(384, 384)
                                .build()
                        )
                    }
                    if (!ambientBySongId.containsKey(song.songId)) {
                        val bitmap = runCatching {
                            val req = ImageRequest.Builder(context)
                                .data(uri)
                                .size(48, 48)
                                .allowHardware(false)
                                .build()
                            (loader.execute(req).drawable as? BitmapDrawable)?.bitmap
                        }.getOrNull()
                        if (bitmap != null) {
                            val extracted = withContext(Dispatchers.Default) {
                                extractSongAmbientPair(bitmap, fallbackForRankIndex(idx))
                            }
                            withContext(Dispatchers.Main) {
                                ambientBySongId[song.songId] = extracted
                            }
                        }
                    }
                }
            }
        }
    }

    var stage by remember(slideKey, reducedMotion) {
        mutableStateOf(if (reducedMotion) TopSongRevealStage.SPOTLIGHT else TopSongRevealStage.INTRO_ALL_10)
    }
    var selectedIndex by remember(slideKey, reducedMotion) {
        mutableIntStateOf(if (reducedMotion) 0 else -1)
    }
    var anticipationIndex by remember(slideKey) { mutableIntStateOf(-1) }
    var highestRevealedRank by remember(slideKey, reducedMotion) {
        mutableIntStateOf(if (reducedMotion) 1 else 4)
    }
    var userInteracted by remember(slideKey) { mutableStateOf(false) }

    // Sequencer: Intro all 10 -> #3 -> #2 -> #1 (stops cleanly if user taps or swipes)
    LaunchedEffect(slideKey, reducedMotion) {
        if (reducedMotion) {
            stage = TopSongRevealStage.SPOTLIGHT
            selectedIndex = 0
            highestRevealedRank = 1
            anticipationIndex = -1
            return@LaunchedEffect
        }

        stage = TopSongRevealStage.INTRO_ALL_10
        selectedIndex = -1
        highestRevealedRank = 4
        anticipationIndex = -1

        delay(1250L)
        if (userInteracted) return@LaunchedEffect

        // Select & reveal #3
        if (top10.size >= 3) {
            anticipationIndex = 2
            delay(300L)
            if (userInteracted) return@LaunchedEffect
            anticipationIndex = -1
            highestRevealedRank = 3
            selectedIndex = 2
            stage = TopSongRevealStage.SPOTLIGHT
            delay(2300L)
            if (userInteracted) return@LaunchedEffect
        }

        // Transition smoothly to #2
        if (top10.size >= 2) {
            anticipationIndex = 1
            delay(280L)
            if (userInteracted) return@LaunchedEffect
            anticipationIndex = -1
            highestRevealedRank = 2
            selectedIndex = 1
            stage = TopSongRevealStage.SPOTLIGHT
            delay(2300L)
            if (userInteracted) return@LaunchedEffect
        }

        // Crown #1 finale
        anticipationIndex = 0
        delay(340L)
        if (userInteracted) return@LaunchedEffect
        anticipationIndex = -1
        highestRevealedRank = 1
        selectedIndex = 0
        stage = TopSongRevealStage.SPOTLIGHT
    }

    val activeSong = if (stage == TopSongRevealStage.SPOTLIGHT && selectedIndex in top10.indices) {
        top10[selectedIndex]
    } else {
        null
    }

    // Dynamic ambient colors synced to selected song's cover art
    val targetAmbient = when {
        activeSong != null -> ambientBySongId[activeSong.songId] ?: fallbackForRankIndex(selectedIndex)
        anticipationIndex in top10.indices -> {
            val upcoming = top10[anticipationIndex]
            ambientBySongId[upcoming.songId] ?: fallbackForRankIndex(anticipationIndex)
        }
        else -> CoverAmbientPair(WrappedPalette.ElectricViolet, WrappedPalette.CyberCyan)
    }

    val ambientPrimary by animateColorAsState(
        targetValue = targetAmbient.primary,
        animationSpec = tween(durationMillis = 680, easing = WrappedMotion.LiquidEase),
        label = "top_song_ambient_primary"
    )
    val ambientSecondary by animateColorAsState(
        targetValue = targetAmbient.secondary,
        animationSpec = tween(durationMillis = 680, easing = WrappedMotion.LiquidEase),
        label = "top_song_ambient_secondary"
    )

    // Swipe & parallax state for browsing Top 10 horizontally
    val swipeDragAnim = remember(slideKey) { Animatable(0f) }
    val heroTiltX = remember(slideKey) { Animatable(0f) }
    val heroSheenAnim = remember(slideKey) { Animatable(1.5f) }

    LaunchedEffect(stage, selectedIndex, reducedMotion) {
        if (reducedMotion) {
            heroTiltX.snapTo(0f)
            heroSheenAnim.snapTo(1.5f)
            return@LaunchedEffect
        }
        if (stage == TopSongRevealStage.SPOTLIGHT && selectedIndex == 0) {
            heroTiltX.snapTo(9f)
            launch {
                heroTiltX.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.74f, stiffness = 190f)
                )
            }
            heroSheenAnim.snapTo(-0.35f)
            delay(220L)
            heroSheenAnim.animateTo(1.45f, tween(880, easing = FastOutSlowInEasing))
        } else {
            heroTiltX.animateTo(0f, tween(220))
            heroSheenAnim.snapTo(1.5f)
        }
    }

    val infinitePulse = rememberInfiniteTransition(label = "top_song_ambient_pulse")
    val haloBreath by infinitePulse.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "top_song_halo_breath"
    )
    val effectiveHaloScale = if (reducedMotion) 1f else haloBreath

    // Entrance stagger on slide open
    val entranceProgress = remember(slideKey, reducedMotion) {
        Animatable(if (reducedMotion) 1f else 0f)
    }
    LaunchedEffect(slideKey, reducedMotion) {
        if (reducedMotion) {
            entranceProgress.snapTo(1f)
        } else {
            entranceProgress.snapTo(0f)
            entranceProgress.animateTo(1f, tween(durationMillis = 980, easing = WrappedMotion.LiquidEase))
        }
    }

    val selectSongByIndex: (Int, Boolean) -> Unit = { targetIdx, withHaptic ->
        val clamped = targetIdx.coerceIn(0, top10.lastIndex)
        userInteracted = true
        anticipationIndex = -1
        highestRevealedRank = 1
        stage = TopSongRevealStage.SPOTLIGHT
        if (selectedIndex != clamped) {
            selectedIndex = clamped
            if (withHaptic) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
        }
    }

    val latestSelectedIndex by rememberUpdatedState(selectedIndex)
    val latestStage by rememberUpdatedState(stage)
    val latestTop10Size by rememberUpdatedState(top10.size)

    val horizontalBrowseGestureModifier = Modifier.pointerInput(slideKey, top10.size) {
        detectHorizontalDragGestures(
            onDragStart = {
                coroutineScope.launch { swipeDragAnim.stop() }
            },
            onHorizontalDrag = { change, dragAmount ->
                change.consume()
                val curIdx = if (latestStage == TopSongRevealStage.INTRO_ALL_10) 0 else latestSelectedIndex
                val atStart = curIdx <= 0 && (swipeDragAnim.value + dragAmount) > 0f
                val atEnd = curIdx >= latestTop10Size - 1 && (swipeDragAnim.value + dragAmount) < 0f
                val resistance = if (atStart || atEnd) 0.28f else 0.72f
                val nextVal = (swipeDragAnim.value + dragAmount * resistance).coerceIn(-260f, 260f)
                coroutineScope.launch { swipeDragAnim.snapTo(nextVal) }
            },
            onDragEnd = {
                val totalDx = swipeDragAnim.value
                val curIdx = if (latestStage == TopSongRevealStage.INTRO_ALL_10) 0 else latestSelectedIndex
                val threshold = 48f
                when {
                    totalDx < -threshold && curIdx < latestTop10Size - 1 -> {
                        selectSongByIndex(curIdx + 1, true)
                    }
                    totalDx > threshold && curIdx > 0 -> {
                        selectSongByIndex(curIdx - 1, true)
                    }
                    latestStage == TopSongRevealStage.INTRO_ALL_10 && abs(totalDx) > threshold -> {
                        selectSongByIndex(0, true)
                    }
                }
                coroutineScope.launch {
                    swipeDragAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f)
                    )
                }
            },
            onDragCancel = {
                coroutineScope.launch {
                    swipeDragAnim.animateTo(0f, WrappedMotion.storyGestureReturnSpring())
                }
            }
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("top_song_spotlight_stage")
    ) {
        val stageW = maxWidth
        val stageH = maxHeight
        val isCompactH = stageH < 500.dp

        val eyebrowHeightDp = if (isCompactH) 24.dp else 30.dp
        val heroSizeDp = remember(stageW, stageH, isCompactH) {
            val byH = stageH * (if (isCompactH) 0.305f else 0.335f)
            val byW = stageW * 0.56f
            minOf(byH, byW).coerceIn(132.dp, 210.dp)
        }
        val baseTilePx = with(density) { heroSizeDp.toPx() }
        val stageWPx = with(density) { stageW.toPx() }
        val stageHPx = with(density) { stageH.toPx() }

        val dockTileDp = remember(stageW, stageH, isCompactH) {
            val byW = (stageW - 44.dp) / 5f
            val byH = stageH * (if (isCompactH) 0.082f else 0.088f)
            minOf(byW, byH).coerceIn(36.dp, 52.dp)
        }
        val dockLabelHeightDp = 16.dp
        val dockRowGapDp = if (isCompactH) 6.dp else 8.dp
        val dockColGapDp = remember(stageW, dockTileDp) {
            ((stageW - dockTileDp * 5f - 12.dp) / 4f).coerceIn(6.dp, 14.dp)
        }

        val isSingleDockRow = top10.size <= 5
        val dockBottomPadDp = if (isCompactH) 4.dp else 8.dp
        val dockTotalHeightDp = if (isSingleDockRow) {
            dockTileDp + dockLabelHeightDp + dockBottomPadDp
        } else {
            (dockTileDp + dockLabelHeightDp) * 2f + dockRowGapDp + dockBottomPadDp
        }

        val heroTopGapDp = if (isCompactH) 6.dp else 10.dp
        val spotlightCenterX = stageWPx * 0.5f
        val spotlightCenterY = with(density) {
            (eyebrowHeightDp + heroTopGapDp + heroSizeDp * 0.5f).toPx()
        }

        val spotlightVisualScale = when {
            stage == TopSongRevealStage.SPOTLIGHT && selectedIndex == 0 -> 1.04f
            stage == TopSongRevealStage.SPOTLIGHT && selectedIndex <= 2 -> 0.98f
            else -> 0.94f
        }
        val spotlightVisualHalfPx = (baseTilePx * spotlightVisualScale) * 0.5f

        // Compute exact pixel centers for all 10 dock slots so tiles align 1:1 with dock labels
        val dockTilePx = with(density) { dockTileDp.toPx() }
        val dockLabelHeightPx = with(density) { dockLabelHeightDp.toPx() }
        val dockRowGapPx = with(density) { dockRowGapDp.toPx() }
        val dockColGapPx = with(density) { dockColGapDp.toPx() }
        val dockBottomPadPx = with(density) { dockBottomPadDp.toPx() }
        val dockTotalHeightPx = with(density) { dockTotalHeightDp.toPx() }
        val dockTopPx = stageHPx - dockTotalHeightPx

        // 1. Soft Blurred Ambient Lighting behind Main Stage
        Canvas(modifier = Modifier.fillMaxSize()) {
            val dragParallaxX = swipeDragAnim.value * 0.25f
            val auraCenter = if (stage == TopSongRevealStage.INTRO_ALL_10) {
                Offset(stageWPx * 0.5f, stageHPx * 0.48f)
            } else {
                Offset(spotlightCenterX + dragParallaxX, spotlightCenterY)
            }
            val auraRadius = if (stage == TopSongRevealStage.SPOTLIGHT && selectedIndex == 0) {
                baseTilePx * 1.48f * effectiveHaloScale
            } else {
                baseTilePx * 1.26f
            }
            val primaryAlpha = when {
                stage == TopSongRevealStage.INTRO_ALL_10 -> 0.20f
                selectedIndex == 0 -> 0.38f
                selectedIndex <= 2 -> 0.28f
                else -> 0.24f
            }

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ambientPrimary.copy(alpha = primaryAlpha),
                        ambientSecondary.copy(alpha = primaryAlpha * 0.45f),
                        Color.Transparent
                    ),
                    center = auraCenter,
                    radius = auraRadius
                ),
                radius = auraRadius,
                center = auraCenter
            )
        }

        // 2. Intro Header (during INTRO_ALL_10)
        val introAlpha by animateFloatAsState(
            targetValue = if (stage == TopSongRevealStage.INTRO_ALL_10) 1f else 0f,
            animationSpec = tween(durationMillis = 340, easing = WrappedMotion.LiquidEase),
            label = "intro_header_alpha"
        )
        if (introAlpha > 0.01f) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (isCompactH) 4.dp else 10.dp)
                    .graphicsLayer { alpha = introAlpha },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                SlideEyebrow("YOUR TOP ${top10.size} ROTATION", WrappedPalette.CyberCyan)
                Spacer(modifier = Modifier.height(6.dp))
                val noun = when (personal.periodType) {
                    WrappedPeriodType.YEARLY -> "Year"
                    WrappedPeriodType.QUARTERLY -> "Quarter"
                    @Suppress("DEPRECATION")
                    WrappedPeriodType.MONTHLY -> "Month"
                }
                Text(
                    text = "Ten Tracks Shaped\nYour $noun",
                    fontFamily = OutfitDisplayFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = if (isCompactH) 23.sp else 27.sp,
                    lineHeight = if (isCompactH) 27.sp else 31.sp,
                    color = WrappedPalette.PureWhite,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Revealing your top 3...",
                    fontFamily = DmSansBodyFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = WrappedPalette.MutedSilver
                )
            }
        }

        // 3. Spotlight Eyebrow Header (during SPOTLIGHT)
        val spotlightHeaderAlpha by animateFloatAsState(
            targetValue = if (stage == TopSongRevealStage.SPOTLIGHT) 1f else 0f,
            animationSpec = tween(durationMillis = 380, easing = WrappedMotion.LiquidEase),
            label = "spotlight_eyebrow_alpha"
        )
        if (spotlightHeaderAlpha > 0.01f && activeSong != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(eyebrowHeightDp)
                    .graphicsLayer { alpha = spotlightHeaderAlpha },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                AnimatedContent(
                    targetState = activeSong.rank,
                    transitionSpec = {
                        (fadeIn(tween(280)) + slideInVertically { -10 }) togetherWith
                            (fadeOut(tween(160)) + slideOutVertically { 10 })
                    },
                    label = "spotlight_rank_eyebrow"
                ) { rank ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (rank == 1) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = ambientPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        SlideEyebrow(
                            text = when (rank) {
                                1 -> {
                                    val unit = when (personal.periodType) {
                                        WrappedPeriodType.YEARLY -> "YEAR"
                                        WrappedPeriodType.QUARTERLY -> "QUARTER"
                                        @Suppress("DEPRECATION")
                                        WrappedPeriodType.MONTHLY -> "MONTH"
                                    }
                                    "#1 • SONG OF THE $unit"
                                }
                                2 -> "#2 • RUNNER-UP ANTHEM"
                                3 -> "#3 • PODIUM PICK"
                                else -> "#$rank • TOP 10 ROTATION"
                            },
                            accent = ambientPrimary
                        )
                    }
                }
            }
        }

        // 4. All 10 Square Album Covers (Keyed strictly by stable songId)
        top10.forEachIndexed { idx, song ->
            key(song.songId) {
                val target = computeCoverSpatialTarget(
                    index = idx,
                    songRank = song.rank,
                    totalCount = top10.size,
                    stage = stage,
                    anticipationIndex = anticipationIndex,
                    selectedIndex = selectedIndex,
                    highestRevealedRank = highestRevealedRank,
                    stageWPx = stageWPx,
                    stageHPx = stageHPx,
                    baseTilePx = baseTilePx,
                    spotlightCenterX = spotlightCenterX,
                    spotlightCenterY = spotlightCenterY,
                    spotlightVisualScale = spotlightVisualScale,
                    dockTilePx = dockTilePx,
                    dockLabelHeightPx = dockLabelHeightPx,
                    dockRowGapPx = dockRowGapPx,
                    dockColGapPx = dockColGapPx,
                    dockTopPx = dockTopPx,
                    isCompactH = isCompactH
                )

                val posSpring = spring<Float>(dampingRatio = 0.84f, stiffness = 240f)
                val animX by animateFloatAsState(target.centerX, posSpring, label = "cover_x")
                val animY by animateFloatAsState(target.centerY, posSpring, label = "cover_y")
                val animScale by animateFloatAsState(
                    target.scale,
                    spring(dampingRatio = 0.82f, stiffness = 250f),
                    label = "cover_scale"
                )
                val animRotZ by animateFloatAsState(
                    target.rotationZ,
                    tween(560, easing = WrappedMotion.LiquidEase),
                    label = "cover_rz"
                )
                val animAlpha by animateFloatAsState(
                    target.alpha,
                    tween(380, easing = WrappedMotion.LiquidEase),
                    label = "cover_alpha"
                )
                val animGlow by animateFloatAsState(
                    target.glowStrength,
                    tween(420),
                    label = "cover_glow"
                )

                val tileDelayRatio = idx * 0.05f
                val localEntrance = ((entranceProgress.value - tileDelayRatio) / (1f - tileDelayRatio).coerceAtLeast(0.15f))
                    .coerceIn(0f, 1f)
                val entranceScale = if (reducedMotion) 1f else (0.78f + 0.22f * localEntrance)
                val entranceOffsetY = if (reducedMotion) 0f else (1f - localEntrance) * 38f
                val entranceAlpha = if (reducedMotion) 1f else localEntrance

                val isSpotlight = stage == TopSongRevealStage.SPOTLIGHT && idx == selectedIndex
                val isAnticipated = idx == anticipationIndex
                val dragX = if (isSpotlight) swipeDragAnim.value else 0f
                val dragScaleMod = if (isSpotlight) (1f - (abs(dragX) / stageWPx).coerceIn(0f, 0.25f) * 0.22f) else 1f
                val dragRotY = if (isSpotlight && !reducedMotion) (-dragX / 24f).coerceIn(-8f, 8f) else 0f
                val dragAlpha = if (isSpotlight) (1f - (abs(dragX) / stageWPx).coerceIn(0f, 0.35f) * 0.35f) else 1f

                val hairlineColor = when {
                    isSpotlight -> ambientPrimary.copy(alpha = 0.48f)
                    isAnticipated -> WrappedPalette.PureWhite.copy(alpha = 0.80f)
                    else -> Color.White.copy(alpha = 0.14f)
                }

                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (animX - baseTilePx * 0.5f + dragX).roundToInt(),
                                (animY - baseTilePx * 0.5f + entranceOffsetY).roundToInt()
                            )
                        }
                        .size(heroSizeDp)
                        .zIndex(target.zIndex)
                        .graphicsLayer {
                            val finalScale = animScale * entranceScale * dragScaleMod
                            scaleX = finalScale
                            scaleY = finalScale
                            rotationZ = animRotZ
                            rotationX = if (isSpotlight && selectedIndex == 0) heroTiltX.value else 0f
                            rotationY = dragRotY
                            cameraDistance = 14f * density.density
                            alpha = animAlpha * entranceAlpha * dragAlpha
                        }
                        .shadow(
                            elevation = if (isSpotlight) 26.dp else 8.dp,
                            shape = RectangleShape,
                            ambientColor = if (animGlow > 0.1f) ambientPrimary.copy(alpha = animGlow * 0.55f) else Color.Black,
                            spotColor = if (animGlow > 0.1f) ambientSecondary.copy(alpha = animGlow * 0.65f) else Color.Black
                        )
                        .clip(RectangleShape)
                        .background(WrappedPalette.StoryCharcoalSurface)
                        .border(
                            width = if (isSpotlight || isAnticipated) 1.dp else 0.6.dp,
                            color = hairlineColor,
                            shape = RectangleShape
                        )
                ) {
                    if (!song.artworkUri.isNullOrBlank()) {
                        AsyncImage(
                            model = song.artworkUri,
                            contentDescription = "${song.title} by ${song.artistName}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = ambientPrimary.copy(alpha = 0.72f),
                                modifier = Modifier.size(54.dp)
                            )
                        }
                    }

                    // Clean #1-#10 label ONLY during Intro Gallery (hidden on spotlight and dock where unscaled labels render)
                    if (stage == TopSongRevealStage.INTRO_ALL_10) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .background(Color.Black.copy(alpha = 0.68f))
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "#${song.rank}",
                                fontFamily = OutfitDisplayFontFamily,
                                fontWeight = FontWeight.Black,
                                fontSize = 22.sp,
                                color = if (song.rank <= 3) fallbackForRankIndex(idx).primary else WrappedPalette.PureWhite
                            )
                        }
                    }

                    // Hero #1 delicate diagonal light sheen sweep
                    if (isSpotlight && selectedIndex == 0 && !reducedMotion && heroSheenAnim.value in -0.35f..1.4f) {
                        val sheenCenter = heroSheenAnim.value
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = 0.24f),
                                        Color.Transparent
                                    ),
                                    start = Offset(w * (sheenCenter - 0.35f), 0f),
                                    end = Offset(w * (sheenCenter + 0.15f), h)
                                )
                            )
                        }
                    }
                }
            }
        }

        // 5. Horizontal Swipe Capture Zone over Hero Artwork & Track Info (avoids blocking vertical story nav)
        if (stage == TopSongRevealStage.SPOTLIGHT && activeSong != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(with(density) { (dockTopPx - 8f).coerceAtLeast(160f).toDp() })
                    .align(Alignment.TopCenter)
                    .zIndex(28f)
                    .then(horizontalBrowseGestureModifier)
            )
        }

        // 6. Track Title, Artist, Stats & Play CTA cleanly below Hero Artwork
        if (activeSong != null) {
            val infoTopDp = with(density) {
                (spotlightCenterY + spotlightVisualHalfPx).toDp() + if (isCompactH) 10.dp else 14.dp
            }
            val maxInfoHeightDp = (stageH - infoTopDp - dockTotalHeightDp - 8.dp).coerceAtLeast(100.dp)

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = infoTopDp)
                    .fillMaxWidth()
                    .height(maxInfoHeightDp)
                    .zIndex(30f)
                    .then(horizontalBrowseGestureModifier),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                AnimatedContent(
                    targetState = activeSong,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                        } else {
                            (fadeIn(tween(340, easing = WrappedMotion.LiquidEase)) +
                                slideInVertically(tween(340, easing = WrappedMotion.LiquidEase)) { 18 } +
                                scaleIn(initialScale = 0.97f, animationSpec = tween(340))) togetherWith
                                (fadeOut(tween(160, easing = LinearEasing)) +
                                    slideOutVertically(tween(160)) { -14 })
                        }
                    },
                    label = "spotlight_track_details"
                ) { song ->
                    val isWinner = song.rank == 1
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = song.title,
                            fontFamily = OutfitDisplayFontFamily,
                            fontWeight = if (isWinner) FontWeight.Black else FontWeight.ExtraBold,
                            fontSize = when {
                                isWinner && !isCompactH -> 26.sp
                                isWinner -> 22.sp
                                isCompactH -> 20.sp
                                else -> 23.sp
                            },
                            lineHeight = when {
                                isWinner && !isCompactH -> 30.sp
                                isCompactH -> 24.sp
                                else -> 27.sp
                            },
                            letterSpacing = (-0.5).sp,
                            color = WrappedPalette.PureWhite,
                            textAlign = TextAlign.Center,
                            maxLines = if (isCompactH) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )

                        Spacer(modifier = Modifier.height(3.dp))

                        Text(
                            text = song.artistName,
                            fontFamily = DmSansBodyFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = if (isCompactH) 13.5.sp else 15.sp,
                            color = WrappedPalette.OffWhite.copy(alpha = 0.80f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )

                        Spacer(modifier = Modifier.height(5.dp))

                        val listenPretty = WrappedShareManager.formatDurationPretty(song.listenMs)
                        Text(
                            text = "${song.playCount} plays  •  $listenPretty",
                            fontFamily = OutfitDisplayFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isCompactH) 13.5.sp else 15.sp,
                            color = ambientPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (isCompactH) 8.dp else 12.dp))

                Button(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onPlaySong(activeSong)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WrappedPalette.PureWhite,
                        contentColor = WrappedPalette.StoryCharcoal
                    ),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("top_song_play_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (activeSong.rank == 1) "Play #1 Song" else "Play #${activeSong.rank}",
                        fontFamily = OutfitDisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }

        // 7. Interactive Top 10 Collection Dock Overlay (crisp unscaled #1-#10 labels, tap-to-select, swipe browse)
        val dockAlpha by animateFloatAsState(
            targetValue = if (stage == TopSongRevealStage.SPOTLIGHT) 1f else 0f,
            animationSpec = tween(durationMillis = 360, easing = WrappedMotion.LiquidEase),
            label = "top10_dock_alpha"
        )
        if (dockAlpha > 0.01f) {
            val row1 = top10.take(5)
            val row2 = top10.drop(5).take(5)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = dockBottomPadDp)
                    .fillMaxWidth()
                    .zIndex(32f)
                    .graphicsLayer { alpha = dockAlpha }
                    .then(horizontalBrowseGestureModifier)
                    .testTag("top10_songs_dock"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(dockRowGapDp)
            ) {
                Top10DockRow(
                    songs = row1,
                    startIndex = 0,
                    selectedIndex = selectedIndex,
                    highestRevealedRank = highestRevealedRank,
                    ambientPrimary = ambientPrimary,
                    dockTileDp = dockTileDp,
                    dockLabelHeightDp = dockLabelHeightDp,
                    dockColGapDp = dockColGapDp,
                    onSelectIndex = { idx -> selectSongByIndex(idx, true) }
                )
                if (row2.isNotEmpty()) {
                    Top10DockRow(
                        songs = row2,
                        startIndex = 5,
                        selectedIndex = selectedIndex,
                        highestRevealedRank = highestRevealedRank,
                        ambientPrimary = ambientPrimary,
                        dockTileDp = dockTileDp,
                        dockLabelHeightDp = dockLabelHeightDp,
                        dockColGapDp = dockColGapDp,
                        onSelectIndex = { idx -> selectSongByIndex(idx, true) }
                    )
                }
            }
        }
    }
}

@Composable
private fun Top10DockRow(
    songs: List<WrappedTopSong>,
    startIndex: Int,
    selectedIndex: Int,
    highestRevealedRank: Int,
    ambientPrimary: Color,
    dockTileDp: Dp,
    dockLabelHeightDp: Dp,
    dockColGapDp: Dp,
    onSelectIndex: (Int) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(dockColGapDp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Top
    ) {
        songs.forEachIndexed { offsetIdx, song ->
            val globalIdx = startIndex + offsetIdx
            key(song.songId) {
                val isSelected = globalIdx == selectedIndex
                val isRevealedTop3 = song.rank <= 3 && highestRevealedRank <= song.rank
                val interactionSource = remember { MutableInteractionSource() }

                val slotTint = when {
                    isSelected -> ambientPrimary
                    isRevealedTop3 -> fallbackForRankIndex(globalIdx).primary.copy(alpha = 0.90f)
                    else -> WrappedPalette.MutedSilver.copy(alpha = 0.85f)
                }

                Column(
                    modifier = Modifier
                        .width(dockTileDp)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) { onSelectIndex(globalIdx) }
                        .testTag("top10_dock_item_${song.rank}"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Ghost stage frame visible in the dock slot when this song's actual cover is up on stage
                    Box(
                        modifier = Modifier
                            .size(dockTileDp)
                            .then(
                                if (isSelected) {
                                    Modifier
                                        .drawBehind {
                                            drawCircle(
                                                brush = Brush.radialGradient(
                                                    colors = listOf(
                                                        ambientPrimary.copy(alpha = 0.28f),
                                                        Color.Transparent
                                                    )
                                                ),
                                                radius = size.maxDimension * 0.72f
                                            )
                                        }
                                        .background(WrappedPalette.StoryCharcoalSurface.copy(alpha = 0.55f))
                                        .border(1.dp, ambientPrimary.copy(alpha = 0.65f), RectangleShape)
                                } else {
                                    Modifier
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = "Selected on stage",
                                tint = ambientPrimary.copy(alpha = 0.85f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .height(dockLabelHeightDp)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "#${song.rank}",
                            fontFamily = OutfitDisplayFontFamily,
                            fontWeight = if (isSelected) FontWeight.Black else FontWeight.SemiBold,
                            fontSize = if (isSelected) 11.5.sp else 10.5.sp,
                            color = slotTint,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Computes spatial coordinates, scale, tilt, opacity, and depth for each of the 10 covers
 * across the Intro 10-cover gallery, Main Spotlight stage, and aligned 5x2 Top 10 dock.
 */
private fun computeCoverSpatialTarget(
    index: Int,
    songRank: Int,
    totalCount: Int,
    stage: TopSongRevealStage,
    anticipationIndex: Int,
    selectedIndex: Int,
    highestRevealedRank: Int,
    stageWPx: Float,
    stageHPx: Float,
    baseTilePx: Float,
    spotlightCenterX: Float,
    spotlightCenterY: Float,
    spotlightVisualScale: Float,
    dockTilePx: Float,
    dockLabelHeightPx: Float,
    dockRowGapPx: Float,
    dockColGapPx: Float,
    dockTopPx: Float,
    isCompactH: Boolean
): CoverSpatialTarget {
    if (stage == TopSongRevealStage.INTRO_ALL_10) {
        // Balanced, symmetrical 3 - 4 - 3 gallery with subtle depth hierarchy (no chaotic tilts)
        val gallerySlots = listOf(
            // #1..#3 in the middle focal tier? Keep top-to-bottom intuitive reading order:
            // Row 1: #1, #2, #3 | Row 2: #4, #5, #6, #7 | Row 3: #8, #9, #10
            Triple(0.24f, 0.34f, 0.44f),
            Triple(0.50f, 0.33f, 0.46f),
            Triple(0.76f, 0.34f, 0.44f),
            Triple(0.15f, 0.56f, 0.37f),
            Triple(0.383f, 0.56f, 0.37f),
            Triple(0.617f, 0.56f, 0.37f),
            Triple(0.85f, 0.56f, 0.37f),
            Triple(0.26f, 0.775f, 0.355f),
            Triple(0.50f, 0.775f, 0.355f),
            Triple(0.74f, 0.775f, 0.355f)
        )

        val slot = if (totalCount <= 3) {
            when (index) {
                0 -> Triple(0.50f, 0.46f, 0.56f)
                1 -> Triple(0.24f, 0.60f, 0.42f)
                else -> Triple(0.76f, 0.60f, 0.42f)
            }
        } else {
            gallerySlots.getOrElse(index) { Triple(0.5f, 0.5f, 0.36f) }
        }

        val compactYAdjust = if (isCompactH) 0.02f else 0f
        val isAnticipated = index == anticipationIndex
        val someoneAnticipated = anticipationIndex >= 0
        val baseScale = slot.third * (if (isCompactH) 0.94f else 1f)
        val targetScale = when {
            isAnticipated -> baseScale * 1.16f
            someoneAnticipated -> baseScale * 0.94f
            else -> baseScale
        }

        return CoverSpatialTarget(
            centerX = stageWPx * slot.first,
            centerY = stageHPx * (slot.second + compactYAdjust),
            scale = targetScale,
            rotationZ = 0f,
            rotationX = 0f,
            alpha = if (someoneAnticipated && !isAnticipated) 0.55f else 1f,
            zIndex = if (isAnticipated) 20f else (12f - index * 0.6f),
            glowStrength = if (isAnticipated) 1f else if (index < 3) 0.42f else 0.12f
        )
    }

    // Active Spotlight Cover
    if (index == selectedIndex) {
        val isHero1 = selectedIndex == 0
        return CoverSpatialTarget(
            centerX = spotlightCenterX,
            centerY = spotlightCenterY,
            scale = spotlightVisualScale,
            rotationZ = 0f,
            rotationX = 0f,
            alpha = 1f,
            zIndex = 24f,
            glowStrength = if (isHero1) 1.0f else 0.68f
        )
    }

    // Exact aligned position inside the 5x2 Top 10 Dock
    val isSingleRow = totalCount <= 5
    val rowIndex = if (isSingleRow || index < 5) 0 else 1
    val itemsInRow = if (isSingleRow) totalCount else if (rowIndex == 0) 5 else (totalCount - 5).coerceAtLeast(1)
    val colIndex = if (rowIndex == 0) index else index - 5

    val rowWidthPx = itemsInRow * dockTilePx + (itemsInRow - 1).coerceAtLeast(0) * dockColGapPx
    val rowStartX = (stageWPx - rowWidthPx) * 0.5f
    val dockCenterX = rowStartX + colIndex * (dockTilePx + dockColGapPx) + dockTilePx * 0.5f

    val rowHeightStep = dockTilePx + dockLabelHeightPx + dockRowGapPx
    val dockCenterY = dockTopPx + rowIndex * rowHeightStep + dockTilePx * 0.5f

    val dockScale = (dockTilePx / baseTilePx.coerceAtLeast(1f)).coerceIn(0.12f, 0.55f)
    val isAnticipated = index == anticipationIndex
    val isTop3Revealed = songRank <= 3 && highestRevealedRank <= songRank
    val targetScale = when {
        isAnticipated -> dockScale * 1.16f
        isTop3Revealed -> dockScale * 1.05f
        else -> dockScale
    }

    return CoverSpatialTarget(
        centerX = dockCenterX,
        centerY = dockCenterY,
        scale = targetScale,
        rotationZ = 0f,
        rotationX = 0f,
        alpha = when {
            isAnticipated -> 1f
            isTop3Revealed -> 0.96f
            else -> 0.72f
        },
        zIndex = if (isAnticipated) 16f else (6f - index * 0.2f),
        glowStrength = if (isAnticipated) 0.9f else if (isTop3Revealed) 0.42f else 0.08f
    )
}

private fun extractSongAmbientPair(
    bitmap: Bitmap,
    fallback: CoverAmbientPair
): CoverAmbientPair {
    val palette = Palette.from(bitmap).maximumColorCount(10).generate()
    val pInt = palette.getVibrantColor(
        palette.getLightVibrantColor(
            palette.getDominantColor(0)
        )
    )
    val sInt = palette.getLightVibrantColor(
        palette.getMutedColor(
            palette.getDarkVibrantColor(0)
        )
    )
    val primary = if (pInt != 0) brightenForDarkStage(Color(pInt)) else fallback.primary
    val secondary = if (sInt != 0) brightenForDarkStage(Color(sInt)) else fallback.secondary
    return CoverAmbientPair(primary, secondary)
}

private fun brightenForDarkStage(color: Color): Color {
    val luminance = 0.299f * color.red + 0.587f * color.green + 0.114f * color.blue
    return if (luminance < 0.36f) {
        androidx.compose.ui.graphics.lerp(color, WrappedPalette.PureWhite, 0.38f)
    } else {
        color
    }
}

private fun fallbackForRankIndex(rankIndex: Int): CoverAmbientPair {
    return when (rankIndex) {
        0 -> CoverAmbientPair(WrappedPalette.LimeElectric, WrappedPalette.CyberCyan)
        1 -> CoverAmbientPair(WrappedPalette.VibrantPink, WrappedPalette.PeriwinkleViolet)
        2 -> CoverAmbientPair(WrappedPalette.CyberCyan, WrappedPalette.ElectricViolet)
        else -> CoverAmbientPair(WrappedPalette.PeriwinkleViolet, WrappedPalette.CoralPink)
    }
}
