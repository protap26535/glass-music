package com.example.wrapped.ui

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.Song
import com.example.wrapped.Top20SheetMode
import com.example.wrapped.WrappedCombinedRecap
import com.example.wrapped.WrappedShareManager
import com.example.wrapped.WrappedTopAlbum
import com.example.wrapped.WrappedTopArtist
import com.example.wrapped.WrappedTopSong
import com.example.wrapped.WrappedUiState
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Slide 0 & End Hub: Delegates to the unified Liquid Storytelling Wrapped Dashboard.
 */
@Composable
fun WrappedOverviewScreen(
    state: WrappedUiState,
    recap: WrappedCombinedRecap?,
    isLoading: Boolean,
    errorMessage: String?,
    onStartStories: (scopeMode: String) -> Unit,
    onOpenTop20: (Top20SheetMode) -> Unit,
    onOpenHistory: () -> Unit,
    onPlaySong: (WrappedTopSong) -> Unit,
    onClose: () -> Unit,
    reducedMotion: Boolean = false,
    showGuestSignInReminder: Boolean = false,
    guestMigrationStatus: com.example.wrapped.GuestMigrationStatus = com.example.wrapped.GuestMigrationStatus.Idle,
    diagnostics: com.example.wrapped.WrappedDiagnosticsSummary? = null,
    onSignInToSave: (() -> Unit)? = null,
    onDismissGuestReminder: (() -> Unit)? = null
) {
    WrappedLuxuryOverviewDashboard(
        state = state,
        recap = recap,
        isLoading = isLoading,
        errorMessage = errorMessage,
        reducedMotion = reducedMotion,
        onStartStories = onStartStories,
        onOpenTop20 = onOpenTop20,
        onOpenHistory = onOpenHistory,
        onPlaySong = onPlaySong,
        onClose = onClose,
        showGuestSignInReminder = showGuestSignInReminder,
        guestMigrationStatus = guestMigrationStatus,
        diagnostics = diagnostics,
        onSignInToSave = onSignInToSave,
        onDismissGuestReminder = onDismissGuestReminder
    )
}

/**
 * Weightless centered Glass Music acoustic emblem matching Spotify Wrapped top-bar serenity.
 */
@Composable
fun WrappedBrandLogoMark(
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0x55222228))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Canvas(modifier = Modifier.size(18.dp)) {
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(
                color = WrappedPalette.PureWhite.copy(alpha = 0.94f),
                radius = size.minDimension * 0.46f,
                center = c
            )
            val waveWidths = listOf(0.54f, 0.80f, 0.54f)
            waveWidths.forEachIndexed { idx, frac ->
                val y = size.height * (0.34f + idx * 0.16f)
                val half = size.width * 0.24f * frac
                drawLine(
                    color = WrappedPalette.StoryCharcoal,
                    start = Offset(c.x - half, y),
                    end = Offset(c.x + half, y),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Text(
            text = "Glass Music",
            fontFamily = DmSansBodyFontFamily,
            fontSize = 12.5.sp,
            color = WrappedPalette.PureWhite.copy(alpha = 0.90f),
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.1).sp
        )
    }
}

@Composable
fun WrappedStoryProgressBar(
    slideCount: Int,
    currentIndex: Int,
    currentProgress: Float,
    modifier: Modifier = Modifier
) {
    val safeCount = slideCount.coerceAtLeast(1)
    val activeFillBrush = remember {
        Brush.horizontalGradient(
            listOf(WrappedPalette.SpectralChartreuse, WrappedPalette.SpectralAqua)
        )
    }
    if (safeCount <= 10) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .testTag("wrapped_story_progress_bar"),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            for (i in 0 until safeCount) {
                val fill = when {
                    i < currentIndex -> 1f
                    i == currentIndex -> currentProgress.coerceIn(0f, 1f)
                    else -> 0f
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF32323A))
                ) {
                    if (fill > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fill)
                                .clip(RoundedCornerShape(999.dp))
                                .background(activeFillBrush)
                        )
                    }
                }
            }
        }
    } else {
        // Continuous capsule track eliminates multi-dash visual clutter on 19/35-slide decks
        val targetFraction = ((currentIndex.toFloat() + currentProgress.coerceIn(0f, 1f)) / safeCount.toFloat())
            .coerceIn(0.025f, 1f)
        val animatedFraction by animateFloatAsState(
            targetValue = targetFraction,
            animationSpec = tween(durationMillis = 220, easing = LinearEasing),
            label = "continuous_story_progress"
        )
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(3.5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFF2D2D34))
                .testTag("wrapped_story_progress_bar")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedFraction)
                    .clip(RoundedCornerShape(999.dp))
                    .background(activeFillBrush)
            )
        }
    }
}

/**
 * Floating translucent Now Playing pill matching reference UI spec:
 * animated equalizer bars + crisp marquee song & artist + tap-to-mute toggle.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WrappedNowPlayingPill(
    currentSong: Song?,
    isPlaying: Boolean,
    isMuted: Boolean,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
    previewTrack: WrappedTopSong? = null,
    previewSecondsRemaining: Int = 0,
    reducedMotion: Boolean = false,
    isPausedIntent: Boolean = false
) {
    val activePreview = !isPausedIntent && previewTrack != null && previewSecondsRemaining > 0 && !isMuted
    val animateBars = (isPlaying || activePreview) && !isPausedIntent && !isMuted && !reducedMotion
    val inf = rememberInfiniteTransition(label = "eq_bars")
    val barPulse by inf.animateFloat(
        initialValue = 0.28f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "eq_pulse"
    )
    val displayLabel = when {
        currentSong != null -> "${currentSong.title} • ${currentSong.artist}"
        previewTrack != null && previewSecondsRemaining > 0 ->
            "${previewTrack.title} • ${previewTrack.artistName}"
        else -> "Glass Music • Wrapped"
    }

    Row(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(WrappedPalette.StoryControlSurface)
            .border(
                width = 0.7.dp,
                color = if (animateBars || activePreview) WrappedPalette.SpectralAqua.copy(alpha = 0.45f) else WrappedPalette.StoryControlBorder,
                shape = RoundedCornerShape(999.dp)
            )
            .clickable(onClick = onToggleMute)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (animateBars) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.height(13.dp)
            ) {
                listOf(0.75f, 1f, 0.55f).forEachIndexed { idx, base ->
                    val h = (4f + 9f * base * if (idx % 2 == 0) barPulse else (1.28f - barPulse)).coerceIn(3f, 13f)
                    Box(
                        modifier = Modifier
                            .width(2.4.dp)
                            .height(h.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(WrappedPalette.SpectralChartreuse)
                    )
                }
            }
        } else {
            Icon(
                imageVector = Icons.Default.Pause,
                contentDescription = null,
                tint = WrappedPalette.PureWhite,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = displayLabel,
            style = WrappedTypography.caption,
            color = WrappedPalette.PureWhite,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            modifier = Modifier
                .weight(1f, fill = false)
                .basicMarquee(iterations = if (reducedMotion) 0 else Int.MAX_VALUE, velocity = 32.dp)
        )
        if (activePreview) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(WrappedPalette.CyberCyan.copy(alpha = 0.20f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${previewSecondsRemaining}s",
                    style = WrappedTypography.micro,
                    color = WrappedPalette.CyberCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun RollingNumberCounter(
    targetValue: Long,
    formatter: (Long) -> String,
    color: Color = WrappedPalette.PureWhite,
    fontSizeSp: Int = 64,
    reducedMotion: Boolean = false
) {
    val anim = remember(targetValue) {
        Animatable(if (reducedMotion) targetValue.toFloat() else 0f)
    }
    LaunchedEffect(targetValue, reducedMotion) {
        if (reducedMotion) {
            anim.snapTo(targetValue.toFloat())
        } else {
            anim.snapTo(0f)
            anim.animateTo(
                targetValue = targetValue.toFloat(),
                animationSpec = tween(durationMillis = 950, easing = FastOutSlowInEasing)
            )
        }
    }
    val displayed = formatter(anim.value.roundToInt().toLong())
    Text(
        text = displayed,
        style = WrappedTypography.statHero.copy(
            fontSize = fontSizeSp.sp,
            shadow = Shadow(
                color = color.copy(alpha = 0.30f),
                offset = Offset(0f, 4f),
                blurRadius = 24f
            )
        ),
        color = color,
        maxLines = 1,
        textAlign = TextAlign.Center
    )
}

@Composable
fun SlotMachineDateTicker(
    targetText: String,
    accent: Color,
    reducedMotion: Boolean = false
) {
    val anim = remember(targetText) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(targetText, reducedMotion) {
        if (reducedMotion) {
            anim.snapTo(1f)
        } else {
            anim.snapTo(0f)
            anim.animateTo(1f, WrappedMotion.subtlePopSpring())
        }
    }
    Box(
        modifier = Modifier
            .graphicsLayer {
                val s = 0.94f + 0.06f * anim.value
                scaleX = s
                scaleY = s
                alpha = anim.value.coerceIn(0.4f, 1f)
            }
            .clip(RoundedCornerShape(999.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.2.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
            .padding(horizontal = 28.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = targetText,
            style = WrappedTypography.displayTitle,
            color = accent,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun AlbumMosaicReveal(
    albums: List<WrappedTopAlbum>,
    reducedMotion: Boolean = false
) {
    val items = albums.take(4)
    if (items.isEmpty()) return
    var selectedRank by remember { mutableStateOf<Int?>(items.firstOrNull()?.rank) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items.take(2).forEach { album ->
                AlbumMosaicTile(
                    album = album,
                    isTilted = selectedRank == album.rank,
                    reducedMotion = reducedMotion,
                    onClick = { selectedRank = if (selectedRank == album.rank) null else album.rank },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (items.size > 2) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items.drop(2).forEach { album ->
                    AlbumMosaicTile(
                        album = album,
                        isTilted = selectedRank == album.rank,
                        reducedMotion = reducedMotion,
                        onClick = { selectedRank = if (selectedRank == album.rank) null else album.rank },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumMosaicTile(
    album: WrappedTopAlbum,
    isTilted: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val tiltY by animateFloatAsState(
        targetValue = if (isTilted && !reducedMotion) (if (album.rank % 2 == 1) 6f else -6f) else 0f,
        animationSpec = WrappedMotion.cardFlipSpring(),
        label = "album_tilt_y"
    )
    val scale by animateFloatAsState(
        targetValue = if (isTilted) 1.03f else 1f,
        animationSpec = WrappedMotion.subtlePopSpring(),
        label = "album_scale"
    )
    val isFirst = album.rank == 1
    Box(
        modifier = modifier
            .graphicsLayer {
                rotationY = tiltY
                rotationX = if (isTilted && !reducedMotion) -2.5f else 0f
                scaleX = scale
                scaleY = scale
                cameraDistance = 12f * density
            }
            .shadow(elevation = if (isTilted) 16.dp else 8.dp, shape = RectangleShape)
            .aspectRatio(1.0f)
            .clip(RectangleShape)
            .background(WrappedPalette.BgElevated)
            .border(
                width = if (isTilted || isFirst) 1.4.dp else 0.8.dp,
                color = when {
                    isTilted -> WrappedPalette.AquaCyan
                    isFirst -> WrappedPalette.LimeElectric.copy(alpha = 0.72f)
                    else -> WrappedPalette.BorderHairline
                },
                shape = RectangleShape
            )
            .clickable(onClick = onClick)
    ) {
        if (!album.artworkUri.isNullOrBlank()) {
            AsyncImage(
                model = album.artworkUri,
                contentDescription = album.albumName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Album, contentDescription = null, tint = WrappedPalette.MutedSilver, modifier = Modifier.size(34.dp))
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.Black.copy(alpha = 0.68f))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = "#${album.rank}",
                style = WrappedTypography.micro,
                color = if (isFirst) WrappedPalette.LimeElectric else WrappedPalette.PureWhite,
                fontWeight = FontWeight.Black
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                    )
                )
                .padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            Column {
                Text(
                    text = album.albumName,
                    style = WrappedTypography.caption,
                    color = WrappedPalette.PureWhite,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (album.artistName.isNotBlank()) {
                    Text(
                        text = album.artistName,
                        style = WrappedTypography.micro,
                        color = WrappedPalette.MutedSilver,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WrappedTop20BottomSheet(
    mode: Top20SheetMode,
    topSongs: List<WrappedTopSong>,
    topArtists: List<WrappedTopArtist>,
    expandedRank: Int?,
    onToggleExpand: (Int) -> Unit,
    onPlaySong: (WrappedTopSong) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WrappedPalette.BgSurface,
        contentColor = WrappedPalette.OffWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag("wrapped_top20_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = if (mode == Top20SheetMode.SONGS) "COMPLETE SOUNDTRACK" else "YOUR TOP ROSTER",
                    style = WrappedTypography.eyebrow,
                    color = if (mode == Top20SheetMode.SONGS) WrappedPalette.AquaCyan else WrappedPalette.CoralPink
                )
                Text(
                    text = if (mode == Top20SheetMode.SONGS) {
                        "Your Top ${topSongs.size.coerceAtMost(20)} Songs"
                    } else {
                        "Your Top ${topArtists.size.coerceAtMost(20)} Artists"
                    },
                    style = WrappedTypography.headline,
                    color = WrappedPalette.PureWhite
                )
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(480.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                if (mode == Top20SheetMode.SONGS) {
                    items(topSongs.take(20), key = { "${it.rank}_${it.songId}" }) { song ->
                        val isExpanded = expandedRank == song.rank
                        val rankColor = when (song.rank) {
                            1 -> WrappedPalette.LimeElectric
                            2 -> WrappedPalette.AquaCyan
                            3 -> WrappedPalette.CoralPink
                            else -> WrappedPalette.MutedSilver
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isExpanded) WrappedPalette.BgElevated else Color.Transparent)
                                .clickable { onToggleExpand(song.rank) }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "${song.rank}",
                                    style = WrappedTypography.cardTitle,
                                    color = rankColor,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.width(28.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RectangleShape)
                                        .background(WrappedPalette.BgElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!song.artworkUri.isNullOrBlank()) {
                                        AsyncImage(
                                            model = song.artworkUri,
                                            contentDescription = song.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = WrappedPalette.MutedSilver, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        style = WrappedTypography.bodyMedium,
                                        color = WrappedPalette.PureWhite,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${song.artistName} • ${song.playCount} plays",
                                        style = WrappedTypography.caption,
                                        color = WrappedPalette.MutedSilver,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onPlaySong(song) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Play ${song.title}", tint = WrappedPalette.AquaCyan)
                                }
                                Icon(
                                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = "Toggle details",
                                    tint = WrappedPalette.MutedSilver
                                )
                            }
                            AnimatedVisibility(visible = isExpanded) {
                                Column(
                                    modifier = Modifier.padding(top = 8.dp, start = 34.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Album: ${song.albumName} • Genre: ${song.genre}",
                                        style = WrappedTypography.caption,
                                        color = WrappedPalette.OffWhite.copy(alpha = 0.88f)
                                    )
                                    Text(
                                        text = "Total Listen Time: ${WrappedShareManager.formatDurationPretty(song.listenMs)}",
                                        style = WrappedTypography.caption,
                                        color = WrappedPalette.LimeElectric,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val avgParts = buildList {
                                        if (song.averageListenMs > 0L) add("Avg Listen: ${WrappedShareManager.formatDurationPretty(song.averageListenMs)}")
                                        if (song.completionPercentage > 0f) add("${song.completionPercentage.roundToInt()}% completion")
                                    }
                                    if (avgParts.isNotEmpty()) {
                                        Text(avgParts.joinToString(" • "), style = WrappedTypography.caption, color = WrappedPalette.MutedSilver)
                                    }
                                    if (song.replayCount > 0 || song.skipCount > 0) {
                                        Text("Replays: ${song.replayCount} • Skips: ${song.skipCount}", style = WrappedTypography.caption, color = WrappedPalette.MutedSilver)
                                    }
                                    if (song.firstHeardEpochMs > 0L) {
                                        Text("First Heard: ${formatEpochDate(song.firstHeardEpochMs)}", style = WrappedTypography.caption, color = WrappedPalette.MutedSilver)
                                    }
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.7.dp)
                                .background(WrappedPalette.BorderSoft)
                        )
                    }
                } else {
                    items(topArtists.take(20), key = { "${it.rank}_${it.artistName}" }) { artist ->
                        val isExpanded = expandedRank == artist.rank
                        val rankColor = when (artist.rank) {
                            1 -> WrappedPalette.LimeElectric
                            2 -> WrappedPalette.CoralPink
                            3 -> WrappedPalette.PeriwinkleViolet
                            else -> WrappedPalette.MutedSilver
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isExpanded) WrappedPalette.BgElevated else Color.Transparent)
                                .clickable { onToggleExpand(artist.rank) }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "${artist.rank}",
                                    style = WrappedTypography.cardTitle,
                                    color = rankColor,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.width(28.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(WrappedPalette.BgElevated),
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
                                        Icon(Icons.Default.Person, contentDescription = null, tint = WrappedPalette.MutedSilver, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = artist.artistName,
                                        style = WrappedTypography.bodyMedium,
                                        color = WrappedPalette.PureWhite,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${WrappedShareManager.formatDurationPretty(artist.listenMs)} • ${artist.playCount} plays",
                                        style = WrappedTypography.caption,
                                        color = WrappedPalette.MutedSilver
                                    )
                                }
                                Icon(
                                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = "Toggle artist details",
                                    tint = WrappedPalette.MutedSilver
                                )
                            }
                            AnimatedVisibility(visible = isExpanded) {
                                Column(
                                    modifier = Modifier.padding(top = 8.dp, start = 34.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Tracks Explored: ${artist.distinctSongs} • Days Listened: ${artist.daysListened.coerceAtLeast(1)}",
                                        style = WrappedTypography.caption,
                                        color = WrappedPalette.OffWhite.copy(alpha = 0.88f)
                                    )
                                    val fanParts = buildList {
                                        artist.topFanPercent?.let { pct ->
                                            val formatted = if (pct < 1f) String.format(Locale.US, "%.1f", pct) else "${pct.roundToInt()}"
                                            add("Top $formatted% Fan")
                                        }
                                        artist.globalFanRank?.let { r -> add("Community Rank #$r") }
                                    }
                                    if (fanParts.isNotEmpty()) {
                                        Text(fanParts.joinToString(" • "), style = WrappedTypography.caption, color = WrappedPalette.LimeElectric)
                                    }
                                    if (!artist.topSongTitle.isNullOrBlank()) {
                                        Text("Top Song: ${artist.topSongTitle}", style = WrappedTypography.caption, color = WrappedPalette.AquaCyan)
                                    }
                                    if (artist.firstHeardEpochMs > 0L) {
                                        Text("First Stream: ${formatEpochDate(artist.firstHeardEpochMs)}", style = WrappedTypography.caption, color = WrappedPalette.MutedSilver)
                                    }
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.7.dp)
                                .background(WrappedPalette.BorderSoft)
                        )
                    }
                }
            }
        }
    }
}

fun formatEpochDate(epochMs: Long): String {
    if (epochMs <= 0L) return "This Period"
    return try {
        Instant.ofEpochMilli(epochMs)
            .atZone(com.example.wrapped.WrappedScheduleManager.DHAKA_ZONE)
            .format(DateTimeFormatter.ofPattern("MMM dd, yyyy", Locale.ENGLISH))
    } catch (_: Throwable) {
        "This Period"
    }
}
