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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.wrapped.GlobalWrappedData
import com.example.wrapped.PersonalWrappedData
import com.example.wrapped.WrappedPeriodType
import com.example.wrapped.WrappedShareManager
import com.example.wrapped.WrappedTopSong
import java.time.DayOfWeek
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun SlideTopSongCountdownIntro(personal: PersonalWrappedData) {
    val top = personal.topSongs.firstOrNull() ?: return
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "01",
            fontFamily = WrappedDisplayFontFamily,
            fontSize = 196.sp,
            fontWeight = FontWeight.Black,
            color = WrappedPalette.LimeElectric.copy(alpha = 0.08f)
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            SlideEyebrow("YOUR #1 ANTHEM", WrappedPalette.LimeElectric)
            Spacer(modifier = Modifier.height(10.dp))
            val unit = when (personal.periodType) {
                WrappedPeriodType.YEARLY -> "Year"
                WrappedPeriodType.QUARTERLY -> "Quarter"
                @Suppress("DEPRECATION")
                WrappedPeriodType.MONTHLY -> "Month"
            }
            Text(
                text = "One Track Defined Your $unit",
                style = WrappedTypography.displayHero.copy(fontSize = 31.sp, lineHeight = 36.sp),
                color = WrappedPalette.PureWhite,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "${top.playCount} plays and counting...",
                style = WrappedTypography.headline,
                color = WrappedPalette.LimeElectric,
                fontSize = 19.sp
            )
        }
    }
}

@Composable
internal fun SlideTopSongHero(
    personal: PersonalWrappedData,
    reducedMotion: Boolean,
    onPlaySong: (WrappedTopSong) -> Unit
) {
    WrappedTopSongsSpotlightSlide(
        personal = personal,
        reducedMotion = reducedMotion,
        onPlaySong = onPlaySong
    )
}

@Composable
internal fun SlideTop5SongsLeaderboard(
    personal: PersonalWrappedData,
    onPlaySong: (WrappedTopSong) -> Unit,
    onSeeTop20: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Your top songs",
            style = WrappedTypography.headline,
            color = WrappedPalette.AquaCyan,
            fontSize = 23.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(WrappedPalette.BorderHairline)
        )

        personal.topSongs.take(5).forEach { song ->
            val isFirst = song.rank == 1
            val accent = if (isFirst) WrappedPalette.PureWhite else WrappedPalette.AquaCyan
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPlaySong(song) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${song.rank}",
                    style = WrappedTypography.bodyMedium,
                    color = accent.copy(alpha = 0.88f),
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    modifier = Modifier.width(26.dp)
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
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = WrappedPalette.MutedSilver,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = WrappedTypography.cardTitle,
                        color = accent,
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
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play ${song.title}",
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.8.dp)
                    .background(WrappedPalette.BorderHairline)
            )
        }

        Spacer(modifier = Modifier.height(18.dp))
        Button(
            onClick = onSeeTop20,
            colors = ButtonDefaults.buttonColors(
                containerColor = WrappedPalette.PureWhite,
                contentColor = WrappedPalette.BgDeep
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
                .height(48.dp)
                .testTag("slide_see_top20_songs_btn")
        ) {
            Text(
                text = "See Top ${personal.topSongs.size.coerceAtMost(20)} Songs",
                style = WrappedTypography.bodyMedium,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
internal fun SlideMostReplayed(
    personal: PersonalWrappedData,
    reducedMotion: Boolean,
    onPlaySong: (WrappedTopSong) -> Unit
) {
    val song = personal.mostReplayedSong ?: return
    val inf = rememberInfiniteTransition(label = "most_replayed_vinyl")
    val spin by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Restart),
        label = "vinyl_peek_spin"
    )
    val effectiveSpin = if (reducedMotion) 20f else spin

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Repeat,
            contentDescription = null,
            tint = WrappedPalette.AquaCyan,
            modifier = Modifier.size(32.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        SlideEyebrow("ON INFINITE REPEAT", WrappedPalette.AquaCyan)
        Spacer(modifier = Modifier.height(16.dp))

        Box(
            modifier = Modifier.size(width = 240.dp, height = 166.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Canvas(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(154.dp)
            ) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension * 0.48f
                rotate(effectiveSpin, pivot = c) {
                    drawCircle(color = Color(0xFF0A0A0D), radius = r, center = c)
                    drawCircle(
                        brush = Brush.sweepGradient(
                            listOf(
                                Color.Transparent,
                                WrappedPalette.AquaCyan.copy(alpha = 0.28f),
                                Color.Transparent,
                                WrappedPalette.LimeElectric.copy(alpha = 0.22f),
                                Color.Transparent
                            ),
                            center = c
                        ),
                        radius = r * 0.94f,
                        center = c
                    )
                    drawCircle(
                        color = WrappedPalette.AquaCyan.copy(alpha = 0.44f),
                        radius = r * 0.34f,
                        center = c,
                        style = Stroke(1.dp.toPx())
                    )
                }
                drawCircle(color = WrappedPalette.BgDeep, radius = r * 0.10f, center = c)
            }

            Box(
                modifier = Modifier
                    .size(160.dp)
                    .shadow(16.dp, RectangleShape)
                    .clip(RectangleShape)
                    .background(WrappedPalette.BgElevated)
                    .border(1.dp, WrappedPalette.AquaCyan.copy(alpha = 0.48f), RectangleShape),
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
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = WrappedPalette.AquaCyan,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = song.title,
            style = WrappedTypography.displayTitle,
            color = WrappedPalette.PureWhite,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${song.playCount} obsessed replays",
            style = WrappedTypography.bodyMedium,
            color = WrappedPalette.AquaCyan,
            fontWeight = FontWeight.Bold
        )
        val songDetailParts = buildList {
            if (song.replayCount > 0) add("${song.replayCount} immediate repeats")
            if (song.completionPercentage > 0f) add("${song.completionPercentage.roundToInt()}% avg completion")
            if (song.averageListenMs > 0L) add("${WrappedShareManager.formatDurationPretty(song.averageListenMs)} avg listen")
        }
        if (songDetailParts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = songDetailParts.joinToString(" • "),
                style = WrappedTypography.caption,
                color = WrappedPalette.MutedSilver,
                textAlign = TextAlign.Center
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = { onPlaySong(song) },
            colors = ButtonDefaults.buttonColors(
                containerColor = WrappedPalette.PureWhite,
                contentColor = WrappedPalette.BgDeep
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.height(48.dp)
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text("Spin Again", style = WrappedTypography.bodyMedium, fontWeight = FontWeight.ExtraBold)
        }
        val extraCallouts = buildList {
            personal.mostCompletedSong?.let { add("Most Completed: ${it.title}") }
            personal.mostReplayedArtist?.let { add("Most Replayed Artist: ${it.artistName}") }
            personal.mostSkippedSong?.let { add("Most Skipped: ${it.title} (${it.skipCount})") }
        }
        if (extraCallouts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.8.dp)
                    .background(WrappedPalette.BorderHairline)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                extraCallouts.forEach { line ->
                    Text(
                        text = line,
                        style = WrappedTypography.caption,
                        color = WrappedPalette.OffWhite.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.8.dp)
                    .background(WrappedPalette.BorderHairline)
            )
        }
    }
}

@Composable
internal fun SlidePeakListeningDay(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val peakDate = personal.habits.mostActiveDate ?: return
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.CalendarToday,
            contentDescription = null,
            tint = WrappedPalette.CoralPink,
            modifier = Modifier.size(32.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SlideEyebrow("YOUR LOUDEST DAY", WrappedPalette.CoralPink)
        Spacer(modifier = Modifier.height(12.dp))
        SlotMachineDateTicker(targetText = peakDate, accent = WrappedPalette.CoralPink, reducedMotion = reducedMotion)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "${WrappedShareManager.formatDurationPretty(personal.habits.mostActiveDateMs)} of nonstop Glass Music.",
            style = WrappedTypography.headline,
            color = WrappedPalette.PureWhite,
            fontSize = 18.sp,
            textAlign = TextAlign.Center
        )
        if (personal.consecutiveSessionsMax > 1) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Longest chain: ${personal.consecutiveSessionsMax} back-to-back sessions",
                style = WrappedTypography.caption,
                color = WrappedPalette.AquaCyan,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
        }
        if (personal.dailyHeatmap.size >= 2) {
            Spacer(modifier = Modifier.height(18.dp))
            val recent = personal.dailyHeatmap.takeLast(14)
            val maxDayMs = (recent.maxOfOrNull { it.listenMs } ?: 1L).coerceAtLeast(1L)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("slide_daily_heatmap_strip"),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
            ) {
                recent.forEach { pt ->
                    val ratio = (pt.listenMs.toFloat() / maxDayMs.toFloat()).coerceIn(0.18f, 1f)
                    Box(
                        modifier = Modifier
                            .size(15.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(WrappedPalette.CoralPink.copy(alpha = ratio))
                    )
                }
            }
        }
    }
}

@Composable
internal fun SlideMonthlyTimelinePeak(personal: PersonalWrappedData, reducedMotion: Boolean = false) {
    val peakMonthInt = personal.habits.mostActiveMonth ?: return
    val monthName = runCatching { Month.of(peakMonthInt).getDisplayName(TextStyle.FULL, Locale.ENGLISH) }.getOrDefault("Peak Month")
    val maxVal = (personal.timeline.maxOfOrNull { it.listenMs } ?: 1L).coerceAtLeast(1L)
    val points = personal.timeline.take(12)

    val barProgress = remember(points.size) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(points.size, reducedMotion) {
        if (reducedMotion) barProgress.snapTo(1f)
        else {
            barProgress.snapTo(0f)
            barProgress.animateTo(1f, WrappedMotion.gentleRevealTween(780))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        StaggeredSlideEntrance(key = peakMonthInt, delayMs = 0, reducedMotion = reducedMotion) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Your ${personal.periodYear} journey",
                    fontFamily = DmSansBodyFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    color = WrappedPalette.OffWhite.copy(alpha = 0.84f)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Month by month",
                    fontFamily = OutfitDisplayFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 27.sp,
                    color = WrappedPalette.PureWhite,
                    textAlign = TextAlign.Center
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            points.forEach { pt ->
                val targetFrac = (pt.listenMs.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f)
                val animatedFrac = (targetFrac * barProgress.value).coerceIn(0.04f, 1f)
                val isPeak = pt.month == peakMonthInt
                val minutes = (pt.listenMs / 60_000L).coerceAtLeast(if (pt.listenMs > 0L) 1L else 0L)
                val barBrush = if (isPeak) {
                    Brush.horizontalGradient(listOf(WrappedPalette.SpectralChartreuse, WrappedPalette.SpectralAqua))
                } else {
                    Brush.horizontalGradient(listOf(WrappedPalette.ElectricViolet, WrappedPalette.CyberCyan))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = pt.label.take(3),
                        fontFamily = DmSansBodyFontFamily,
                        fontWeight = if (isPeak) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.5.sp,
                        color = if (isPeak) WrappedPalette.SpectralChartreuse else WrappedPalette.MutedSilver,
                        modifier = Modifier.width(34.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(animatedFrac)
                                .clip(RoundedCornerShape(999.dp))
                                .background(barBrush)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "%,d min".format(Locale.US, minutes),
                        fontFamily = OutfitDisplayFontFamily,
                        fontWeight = if (isPeak) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (isPeak) WrappedPalette.SpectralChartreuse else WrappedPalette.OffWhite.copy(alpha = 0.85f),
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(68.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Peak month: $monthName • ${WrappedShareManager.formatDurationPretty(personal.habits.mostActiveMonthMs)}",
            fontFamily = DmSansBodyFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.5.sp,
            color = WrappedPalette.SpectralChartreuse,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun SlideDiscoveryCounter(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val collageArtworks = remember(personal.discoveries, personal.topSongs) {
        (personal.discoveries.mapNotNull { it.artworkUri } + personal.topSongs.mapNotNull { it.artworkUri })
            .distinct()
            .take(6)
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "You discovered",
            fontFamily = DmSansBodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            color = WrappedPalette.OffWhite
        )
        Spacer(modifier = Modifier.height(4.dp))
        RollingNumberCounter(
            targetValue = personal.discoveryCount.toLong(),
            formatter = { "%,d".format(Locale.US, it) },
            color = WrappedPalette.CyberCyan,
            fontSizeSp = 66,
            reducedMotion = reducedMotion
        )
        Text(
            text = "new songs",
            fontFamily = OutfitDisplayFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = WrappedPalette.CyberCyan
        )

        Spacer(modifier = Modifier.height(22.dp))

        // Tilted 2x3 catalog album collage matching Discovery reference
        Box(
            modifier = Modifier
                .graphicsLayer { rotationZ = if (reducedMotion) 0f else -4.5f }
                .padding(horizontal = 8.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (rowIdx in 0 until 2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (colIdx in 0 until 3) {
                            val idx = rowIdx * 3 + colIdx
                            val url = collageArtworks.getOrNull(idx)
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RectangleShape)
                                    .background(WrappedPalette.BgElevated)
                                    .border(0.9.dp, WrappedPalette.BorderHairline, RectangleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!url.isNullOrBlank()) {
                                    AsyncImage(
                                        model = url,
                                        contentDescription = "Discovered track artwork",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.MusicNote,
                                        contentDescription = null,
                                        tint = WrappedPalette.CyberCyan.copy(alpha = 0.65f),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val hasEntityBreakdown = personal.newArtistsCount > 0 || personal.newAlbumsCount > 0 || personal.newGenresCount > 0
        if (hasEntityBreakdown) {
            Spacer(modifier = Modifier.height(20.dp))
            OpenStatStrip(
                items = listOf(
                    "New Artists" to "+${personal.newArtistsCount}",
                    "New Albums" to "+${personal.newAlbumsCount}",
                    "New Genres" to "+${personal.newGenresCount}"
                ),
                valueColor = WrappedPalette.PureWhite
            )
        }
    }
}

@Composable
internal fun SlideDiscoverySpotlight(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val first = personal.discoveries.firstOrNull() ?: return
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        SlideEyebrow("BREAKOUT DISCOVERY", WrappedPalette.CoralPink)
        Spacer(modifier = Modifier.height(16.dp))
        Box(modifier = Modifier.graphicsLayer { rotationZ = if (reducedMotion) 0f else -2f }) {
            ArtworkHeroBox(first.artworkUri, first.title, 194, glowAccent = WrappedPalette.CoralPink, reducedMotion = reducedMotion)
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = first.title,
            style = WrappedTypography.displayTitle,
            color = WrappedPalette.PureWhite,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${first.artistName} • First heard ${formatEpochDate(first.firstHeardEpochMs)}",
            style = WrappedTypography.bodyMedium,
            color = WrappedPalette.CoralPink,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun SlideArtistEraIntro(personal: PersonalWrappedData) {
    val top3 = personal.topArtists.take(3)
    val top = top3.firstOrNull() ?: return
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (top3.isNotEmpty()) {
            val stepDp = 42
            val sizeDp = 66
            val totalW = sizeDp + (top3.size - 1) * stepDp
            Box(
                modifier = Modifier
                    .width(totalW.dp)
                    .height(sizeDp.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                top3.forEachIndexed { idx, artist ->
                    Box(
                        modifier = Modifier
                            .offset(x = (idx * stepDp).dp)
                            .zIndex((top3.size - idx).toFloat())
                            .size(sizeDp.dp)
                            .clip(CircleShape)
                            .background(WrappedPalette.BgElevated)
                            .border(
                                width = 1.6.dp,
                                color = if (idx == 0) WrappedPalette.WarmAmber else WrappedPalette.BorderHairline,
                                shape = CircleShape
                            ),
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
                            Icon(Icons.Default.Person, contentDescription = null, tint = WrappedPalette.PureWhite, modifier = Modifier.size(26.dp))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }
        SlideEyebrow("YOUR ARTIST ERA", WrappedPalette.WarmAmber)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Ready To Unpack\nYour Top Artists?",
            style = WrappedTypography.displayHero.copy(fontSize = 31.sp, lineHeight = 36.sp),
            color = WrappedPalette.PureWhite,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "From ${top.artistName} to the voices that stayed with you.",
            style = WrappedTypography.bodyMedium,
            color = WrappedPalette.WarmAmber,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun SlideTopArtistsSummary(
    personal: PersonalWrappedData,
    topSongs: List<WrappedTopSong>,
    onPlaySong: (WrappedTopSong) -> Unit,
    onPlayArtist: ((com.example.wrapped.WrappedTopArtist) -> Unit)? = null,
    onSeeTop20: () -> Unit
) {
    val top5 = personal.topArtists.take(5)
    val view = androidx.compose.ui.platform.LocalView.current
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Your top artists",
            fontFamily = OutfitDisplayFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 23.sp,
            color = WrappedPalette.WarmAmber,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))

        if (top5.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                top5.forEachIndexed { idx, artist ->
                    val ringColor = when (idx) {
                        0 -> WrappedPalette.WarmAmber
                        1 -> WrappedPalette.CyberCyan
                        2 -> WrappedPalette.VibrantPink
                        else -> WrappedPalette.BorderHairline
                    }
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(WrappedPalette.BgElevated)
                            .border(1.4.dp, ringColor, CircleShape)
                            .clickable {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                if (onPlayArtist != null) {
                                    onPlayArtist(artist)
                                } else {
                                    val song = resolveSongForArtist(artist, topSongs)
                                    if (song != null) onPlaySong(song)
                                }
                            },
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
                            Text(
                                text = artist.artistName.take(1).uppercase(Locale.US),
                                fontFamily = OutfitDisplayFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = WrappedPalette.PureWhite
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(WrappedPalette.BorderHairline)
        )

        top5.forEach { artist ->
            val isFirst = artist.rank == 1
            val accent = if (isFirst) WrappedPalette.PureWhite else WrappedPalette.WarmAmber
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        if (onPlayArtist != null) {
                            onPlayArtist(artist)
                        } else {
                            val song = resolveSongForArtist(artist, topSongs)
                            if (song != null) onPlaySong(song)
                        }
                    }
                    .padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${artist.rank}",
                    fontFamily = OutfitDisplayFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = accent.copy(alpha = 0.88f),
                    modifier = Modifier.width(24.dp)
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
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
                        Text(
                            text = artist.artistName.take(1).uppercase(Locale.US),
                            fontFamily = OutfitDisplayFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = WrappedPalette.MutedSilver
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artist.artistName,
                        fontFamily = OutfitDisplayFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.5.sp,
                        lineHeight = 19.sp,
                        color = accent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${WrappedShareManager.formatDurationPretty(artist.listenMs)} • ${artist.playCount} plays",
                        fontFamily = DmSansBodyFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.5.sp,
                        color = WrappedPalette.MutedSilver
                    )
                }
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Default.PlayArrow,
                    contentDescription = "Play ${artist.artistName}",
                    tint = accent.copy(alpha = 0.85f),
                    modifier = Modifier.size(20.dp)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.8.dp)
                    .background(WrappedPalette.BorderHairline)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onSeeTop20,
            colors = ButtonDefaults.buttonColors(
                containerColor = WrappedPalette.PureWhite,
                contentColor = WrappedPalette.BgDeep
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
                .height(48.dp)
                .testTag("slide_see_top20_artists_btn")
        ) {
            Text(
                text = "See Top ${personal.topArtists.size.coerceAtMost(20)} Artists",
                fontFamily = OutfitDisplayFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
internal fun SlideArtistLoyalty(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val top = personal.topArtists.firstOrNull() ?: return
    val pct = personal.artistLoyaltyPercent.roundToInt().coerceIn(0, 100)
    val totalMinutes = (top.listenMs / 60_000L).coerceAtLeast(1L)

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(164.dp)
                .shadow(22.dp, RoundedCornerShape(28.dp))
                .clip(RoundedCornerShape(28.dp))
                .background(WrappedPalette.BgElevated)
                .border(
                    width = 1.4.dp,
                    brush = Brush.linearGradient(
                        listOf(WrappedPalette.VibrantPink.copy(alpha = 0.72f), WrappedPalette.WarmAmber.copy(alpha = 0.65f))
                    ),
                    shape = RoundedCornerShape(28.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (!top.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = top.imageUrl,
                    contentDescription = top.artistName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Default.Favorite, contentDescription = null, tint = WrappedPalette.VibrantPink, modifier = Modifier.size(48.dp))
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "Your top artist",
            fontFamily = DmSansBodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            color = WrappedPalette.OffWhite
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = top.artistName,
            fontFamily = OutfitDisplayFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 31.sp,
            lineHeight = 35.sp,
            color = WrappedPalette.VibrantPink,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "You listened for",
            fontFamily = DmSansBodyFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            color = WrappedPalette.MutedSilver
        )
        RollingNumberCounter(
            targetValue = totalMinutes,
            formatter = { "%,d".format(Locale.US, it) },
            color = WrappedPalette.WarmAmber,
            fontSizeSp = 44,
            reducedMotion = reducedMotion
        )
        Text(
            text = "minutes",
            fontFamily = DmSansBodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            color = WrappedPalette.PureWhite
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "$pct% of your listening",
            fontFamily = OutfitDisplayFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = WrappedPalette.LimeElectric
        )
    }
}

@Composable
internal fun SlideMusicPersonality(personal: PersonalWrappedData) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = WrappedPalette.PeriwinkleViolet,
                modifier = Modifier.size(22.dp)
            )
            SlideEyebrow("MUSIC PERSONALITY", WrappedPalette.PeriwinkleViolet, textAlign = TextAlign.Start)
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = personal.personality.title,
            style = WrappedTypography.displayHero.copy(fontSize = 36.sp, lineHeight = 40.sp),
            color = WrappedPalette.PureWhite,
            textAlign = TextAlign.Start
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = personal.personality.subtitle,
            style = WrappedTypography.headline,
            color = WrappedPalette.PeriwinkleViolet,
            fontSize = 19.sp,
            textAlign = TextAlign.Start
        )
        Spacer(modifier = Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .width(72.dp)
                .height(2.5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(WrappedPalette.PeriwinkleViolet, WrappedPalette.CyberCyan)
                    )
                )
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = personal.personality.reason,
            style = WrappedTypography.body.copy(fontSize = 15.5.sp, lineHeight = 23.sp),
            color = WrappedPalette.MutedSilver,
            textAlign = TextAlign.Start
        )
    }
}

@Composable
internal fun SlideListeningChemistry(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val twin = personal.audioTwin
    val hasTwin = twin?.hasMatch == true
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(modifier = Modifier.size(width = 188.dp, height = 68.dp)) {
            val w = size.width
            val h = size.height
            val wave1 = Path().apply {
                moveTo(0f, h * 0.68f)
                cubicTo(w * 0.28f, h * 0.12f, w * 0.52f, h * 0.92f, w, h * 0.28f)
            }
            val wave2 = Path().apply {
                moveTo(0f, h * 0.30f)
                cubicTo(w * 0.32f, h * 0.88f, w * 0.66f, h * 0.10f, w, h * 0.72f)
            }
            drawPath(
                path = wave1,
                brush = Brush.horizontalGradient(listOf(WrappedPalette.ElectricViolet, WrappedPalette.VibrantPink)),
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            )
            drawPath(
                path = wave2,
                brush = Brush.horizontalGradient(listOf(WrappedPalette.CyberCyan, WrappedPalette.LimeElectric)),
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        SlideEyebrow("LISTENING CHEMISTRY", WrappedPalette.AquaCyan)
        Spacer(modifier = Modifier.height(8.dp))
        if (hasTwin && twin != null) {
            RollingNumberCounter(
                targetValue = twin.matchScorePercent.toLong(),
                formatter = { "$it%" },
                color = WrappedPalette.AquaCyan,
                fontSizeSp = 64,
                reducedMotion = reducedMotion
            )
            Text(
                text = "Sonic Compatibility With An Anonymous Glass Music Listener",
                style = WrappedTypography.headline,
                color = WrappedPalette.PureWhite,
                fontSize = 18.sp,
                textAlign = TextAlign.Center
            )
        } else {
            Text(
                text = "${personal.genres.firstOrNull()?.genre ?: "Eclectic"} × ${personal.habits.nightRatioPercent.roundToInt()}% Night",
                style = WrappedTypography.displayTitle,
                color = WrappedPalette.PureWhite,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = twin?.reason ?: "Your listening chemistry blends late-night momentum with ${personal.personality.title} taste.",
                style = WrappedTypography.body,
                color = WrappedPalette.MutedSilver,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
internal fun SlideAudioTwinOrSignature(personal: PersonalWrappedData, onPlaySong: (WrappedTopSong) -> Unit) {
    val twin = personal.audioTwin
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (twin?.hasMatch == true) {
            SlideEyebrow("ANONYMOUS AUDIO TWIN", WrappedPalette.AquaCyan)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "${twin.matchScorePercent}% Musical Overlap",
                style = WrappedTypography.displayTitle,
                color = WrappedPalette.PureWhite,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (twin.sharedArtists.isNotEmpty()) {
                Text(
                    text = "Shared Artists: ${twin.sharedArtists.take(3).joinToString(", ")}",
                    style = WrappedTypography.bodyMedium,
                    color = WrappedPalette.AquaCyan,
                    textAlign = TextAlign.Center
                )
            }
            if (twin.sharedGenres.isNotEmpty()) {
                Text(
                    text = "Shared Genres: ${twin.sharedGenres.take(3).joinToString(", ")}",
                    style = WrappedTypography.caption,
                    color = WrappedPalette.MutedSilver,
                    textAlign = TextAlign.Center
                )
            }
            twin.recommendedSong?.let { rec ->
                Spacer(modifier = Modifier.height(18.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.8.dp)
                        .background(WrappedPalette.BorderHairline)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RectangleShape)
                            .background(WrappedPalette.BgElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!rec.artworkUri.isNullOrBlank()) {
                            AsyncImage(model = rec.artworkUri, contentDescription = rec.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = WrappedPalette.AquaCyan, modifier = Modifier.size(22.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("TWIN RECOMMENDATION", style = WrappedTypography.micro, color = WrappedPalette.AquaCyan)
                        Text(rec.title, style = WrappedTypography.cardTitle, color = WrappedPalette.PureWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(rec.artistName, style = WrappedTypography.caption, color = WrappedPalette.MutedSilver, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.8.dp)
                        .background(WrappedPalette.BorderHairline)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { onPlaySong(rec) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WrappedPalette.PureWhite,
                        contentColor = WrappedPalette.BgDeep
                    ),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Play Twin Pick", style = WrappedTypography.bodyMedium, fontWeight = FontWeight.ExtraBold)
                }
            }
        } else {
            SlideEyebrow("YOUR UNIQUE SOUND SIGNATURE", WrappedPalette.PeriwinkleViolet)
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "One Of A Kind Signal",
                style = WrappedTypography.displayTitle,
                color = WrappedPalette.PureWhite,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Your mix across ${personal.uniqueArtists} artists and ${personal.genreDiversityCount} genres stands apart from every public listener profile right now.",
                style = WrappedTypography.body,
                color = WrappedPalette.MutedSilver,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
internal fun SlideGlobalInsufficient(global: GlobalWrappedData, onBackToOverview: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Public, contentDescription = null, tint = WrappedPalette.PeriwinkleViolet, modifier = Modifier.size(44.dp))
        Spacer(modifier = Modifier.height(12.dp))
        SlideEyebrow(global.displayTitle, WrappedPalette.PeriwinkleViolet)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Community Threshold Pending",
            style = WrappedTypography.displayTitle,
            color = WrappedPalette.PureWhite,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "${global.eligibleListenersCount} of ${global.minListenersRequired} required listeners reached so far for privacy-safe Global charts.",
            style = WrappedTypography.body,
            color = WrappedPalette.MutedSilver,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = onBackToOverview,
            colors = ButtonDefaults.buttonColors(containerColor = WrappedPalette.PureWhite, contentColor = WrappedPalette.BgDeep),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.height(48.dp)
        ) {
            Text("Back to Wrapped Hub", style = WrappedTypography.bodyMedium, fontWeight = FontWeight.ExtraBold)
        }
    }
}

/**
 * Global Cover Slide (Reference Image 2): Centered oversized PeriwinkleViolet number over
 * the blurred aurora-lit globe background.
 */
@Composable
internal fun SlideGlobalCover(global: GlobalWrappedData, reducedMotion: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        RollingNumberCounter(
            targetValue = global.eligibleListenersCount.toLong().coerceAtLeast(1L),
            formatter = { "%,d".format(Locale.US, it) },
            color = WrappedPalette.PeriwinkleViolet,
            fontSizeSp = 60,
            reducedMotion = reducedMotion
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "people have opened\ntheir Wrapped.",
            fontFamily = OutfitDisplayFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 19.sp,
            lineHeight = 25.sp,
            color = WrappedPalette.PeriwinkleViolet.copy(alpha = 0.92f),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "You're next.",
            fontFamily = DmSansBodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            color = WrappedPalette.PeriwinkleViolet.copy(alpha = 0.85f),
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Global Totals Slide (Reference Image 2): Centered PeriwinkleViolet community minute counter.
 */
@Composable
internal fun SlideGlobalTotals(global: GlobalWrappedData, reducedMotion: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        SlideEyebrow("COMMUNITY TOTALS", WrappedPalette.PeriwinkleViolet)
        Spacer(modifier = Modifier.height(12.dp))
        RollingNumberCounter(
            targetValue = (global.totalListenMs / 60_000L).coerceAtLeast(1L),
            formatter = { "%,d".format(Locale.US, it) },
            color = WrappedPalette.PeriwinkleViolet,
            fontSizeSp = 64,
            reducedMotion = reducedMotion
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "community minutes played",
            style = WrappedTypography.headline,
            color = WrappedPalette.PureWhite,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "${global.totalQualifiedPlays} qualified streams • Avg ${WrappedShareManager.formatDurationPretty(global.avgListenMsPerListener)} per listener",
            style = WrappedTypography.body,
            color = WrappedPalette.PeriwinkleViolet.copy(alpha = 0.85f),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun SlideGlobalTopSongs(global: GlobalWrappedData, onPlaySong: (WrappedTopSong) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Global top tracks",
            style = WrappedTypography.headline,
            color = WrappedPalette.AquaCyan,
            fontSize = 23.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(WrappedPalette.BorderHairline)
        )
        global.topSongs.take(5).forEach { song ->
            val isFirst = song.rank == 1
            val accent = if (isFirst) WrappedPalette.PureWhite else WrappedPalette.AquaCyan
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPlaySong(song) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${song.rank}",
                    style = WrappedTypography.bodyMedium,
                    color = accent.copy(alpha = 0.88f),
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    modifier = Modifier.width(26.dp)
                )
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RectangleShape)
                        .background(WrappedPalette.BgElevated),
                    contentAlignment = Alignment.Center
                ) {
                    if (!song.artworkUri.isNullOrBlank()) {
                        AsyncImage(model = song.artworkUri, contentDescription = song.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = WrappedPalette.MutedSilver, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(song.title, style = WrappedTypography.cardTitle, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${song.artistName} • ${song.playCount} plays", style = WrappedTypography.caption, color = WrappedPalette.MutedSilver, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Default.PlayArrow, contentDescription = "Play ${song.title}", tint = accent, modifier = Modifier.size(20.dp))
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.8.dp)
                    .background(WrappedPalette.BorderHairline)
            )
        }
    }
}

@Composable
internal fun SlideGlobalArtistsAndAlbums(global: GlobalWrappedData) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Community favorite artists",
            style = WrappedTypography.headline,
            color = WrappedPalette.CoralPink,
            fontSize = 22.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(WrappedPalette.BorderHairline)
        )
        global.topArtists.take(5).forEach { artist ->
            val isFirst = artist.rank == 1
            val accent = if (isFirst) WrappedPalette.PureWhite else WrappedPalette.CoralPink
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${artist.rank}",
                    style = WrappedTypography.bodyMedium,
                    color = accent.copy(alpha = 0.88f),
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    modifier = Modifier.width(26.dp)
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(WrappedPalette.BgElevated),
                    contentAlignment = Alignment.Center
                ) {
                    if (!artist.imageUrl.isNullOrBlank()) {
                        AsyncImage(model = artist.imageUrl, contentDescription = artist.artistName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Default.Person, contentDescription = null, tint = WrappedPalette.MutedSilver, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(artist.artistName, style = WrappedTypography.cardTitle, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${WrappedShareManager.formatDurationPretty(artist.listenMs)} • ${artist.uniqueListeners} listeners", style = WrappedTypography.caption, color = WrappedPalette.MutedSilver)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.8.dp)
                    .background(WrappedPalette.BorderHairline)
            )
        }
    }
}

@Composable
internal fun SlideGlobalGenresAndHabits(global: GlobalWrappedData, onBackToOverview: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        SlideEyebrow("COMMUNITY RHYTHM", WrappedPalette.LimeElectric)
        Spacer(modifier = Modifier.height(10.dp))
        val topG = global.genres.firstOrNull()
        Text(
            text = topG?.let { "#1 Genre: ${it.genre}" } ?: "Glass Music Community",
            style = WrappedTypography.displayTitle,
            color = WrappedPalette.PureWhite,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))
        val peakHour = global.peakHourDhaka?.let { formatHour(it) } ?: "Evening"
        val peakDay = global.peakWeekdayIso?.let { DayOfWeek.of(it.coerceIn(1, 7)).getDisplayName(TextStyle.FULL, Locale.ENGLISH) } ?: "Weekend"
        Text(
            text = "Most active on $peakDay around $peakHour (Dhaka time).",
            style = WrappedTypography.body,
            color = WrappedPalette.LimeElectric,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onBackToOverview,
            colors = ButtonDefaults.buttonColors(containerColor = WrappedPalette.PureWhite, contentColor = WrappedPalette.BgDeep),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.height(48.dp)
        ) {
            Text("Return to Wrapped Hub", style = WrappedTypography.bodyMedium, fontWeight = FontWeight.ExtraBold)
        }
    }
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
