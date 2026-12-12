package com.example.wrapped.ui

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.WbSunny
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.wrapped.PersonalWrappedData
import com.example.wrapped.WrappedGenreStat
import com.example.wrapped.WrappedPeriodType
import com.example.wrapped.WrappedShareManager
import com.example.wrapped.WrappedTopSong
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun SlidePersonalEmpty(
    personal: PersonalWrappedData,
    onClose: () -> Unit,
    onOpenHistory: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.AutoAwesome,
            contentDescription = null,
            tint = WrappedPalette.LimeElectric,
            modifier = Modifier.size(34.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        SlideEyebrow(personal.displayTitle, WrappedPalette.LimeElectric)
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Your Sound Story\nStarts Now",
            style = WrappedTypography.displayHero,
            color = WrappedPalette.PureWhite,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Listen for at least 30 seconds per track to build your Glass Music Wrapped highlights.",
            style = WrappedTypography.body,
            color = WrappedPalette.MutedSilver,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(26.dp))
        Button(
            onClick = onClose,
            colors = ButtonDefaults.buttonColors(
                containerColor = WrappedPalette.PureWhite,
                contentColor = WrappedPalette.BgDeep
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.height(48.dp)
        ) {
            Text("Start Listening", style = WrappedTypography.bodyMedium, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onOpenHistory,
            colors = ButtonDefaults.buttonColors(
                containerColor = WrappedPalette.GlassControl,
                contentColor = WrappedPalette.PureWhite
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.height(48.dp)
        ) {
            Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Browse Wrapped History", style = WrappedTypography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * Slide 1 (Opening): Iconic Spotify Wrapped thermal intro composition—chartreuse Outfit ExtraBold
 * headline ("You listened a lot this year"), crisp "We kept a tally." subtitle, subtle rounded
 * artwork preview, and concise listener signature centered over deep matte charcoal.
 */
@Composable
internal fun SlideOpeningIntro(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val heroScale = remember(personal.periodKey) { Animatable(if (reducedMotion) 1f else 0.93f) }
    val textReveal = remember(personal.periodKey) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(personal.periodKey, reducedMotion) {
        if (reducedMotion) {
            heroScale.snapTo(1f)
            textReveal.snapTo(1f)
        } else {
            heroScale.animateTo(1f, WrappedMotion.subtlePopSpring())
            textReveal.animateTo(1f, WrappedMotion.gentleRevealTween(420))
        }
    }

    val coverUrl = personal.topSongs.firstOrNull()?.artworkUri ?: personal.topArtists.firstOrNull()?.imageUrl
    val periodNoun = when (personal.periodType) {
        WrappedPeriodType.YEARLY -> "this year"
        WrappedPeriodType.QUARTERLY -> "this quarter"
        @Suppress("DEPRECATION")
        WrappedPeriodType.MONTHLY -> "this month"
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "You listened a lot\n$periodNoun",
            fontFamily = OutfitDisplayFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 35.sp,
            lineHeight = 40.sp,
            letterSpacing = (-1.1).sp,
            color = WrappedPalette.SpectralChartreuse,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer {
                scaleX = 0.96f + 0.04f * heroScale.value
                scaleY = 0.96f + 0.04f * heroScale.value
            }
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "We kept a tally.",
            fontFamily = DmSansBodyFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 18.sp,
            color = WrappedPalette.SpectralChartreuse.copy(alpha = 0.92f),
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer {
                alpha = textReveal.value.coerceIn(0.35f, 1f)
                translationY = if (reducedMotion) 0f else (1f - textReveal.value) * 12f
            }
        )
        if (!coverUrl.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(24.dp))
            StaggeredSlideEntrance(key = personal.periodKey, delayMs = 130, reducedMotion = reducedMotion) {
                ArtworkHeroBox(
                    url = coverUrl,
                    title = personal.displayTitle,
                    sizeDp = 138,
                    round = false,
                    glowAccent = WrappedPalette.SpectralChartreuse,
                    reducedMotion = reducedMotion
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        } else {
            Spacer(modifier = Modifier.height(18.dp))
        }
        val listenerLabel = personal.displayName.takeIf { it.isNotBlank() } ?: "Glass Listener"
        StaggeredSlideEntrance(key = personal.periodKey, delayMs = 200, reducedMotion = reducedMotion) {
            Text(
                text = "${personal.displayTitle} • $listenerLabel",
                style = WrappedTypography.caption,
                color = WrappedPalette.MutedSilver,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Slide 2: Left-aligned editorial opening note with slightly tilted album artwork and warm coral accent.
 */
@Composable
internal fun SlideFirstSong(
    personal: PersonalWrappedData,
    reducedMotion: Boolean,
    onPlaySong: (WrappedTopSong) -> Unit
) {
    val first = personal.firstSong ?: return
    val playable = personal.topSongs.firstOrNull { it.songId == first.songId || it.songPath == first.songPath }
        ?: WrappedTopSong(
            1, first.songId, first.songPath, first.title, null,
            first.artistName, first.albumName, "Music", first.artworkUri, null, false, 0L, 1, 0L
        )
    val inf = rememberInfiniteTransition(label = "first_song_pulse")
    val ctaScale by inf.animateFloat(
        initialValue = 1f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "play_first_pulse"
    )
    val effectiveScale = if (reducedMotion) 1f else ctaScale

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center
    ) {
        StaggeredSlideEntrance(key = first.songId, delayMs = 0, reducedMotion = reducedMotion) {
            Column(horizontalAlignment = Alignment.Start) {
                SlideEyebrow("THE OPENING NOTE", WrappedPalette.CoralPink, textAlign = TextAlign.Start)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "It started with\na single play.",
                    style = WrappedTypography.displayHero.copy(fontSize = 33.sp, lineHeight = 38.sp),
                    color = WrappedPalette.PureWhite,
                    textAlign = TextAlign.Start
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        StaggeredSlideEntrance(key = first.songId, delayMs = 100, reducedMotion = reducedMotion) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(modifier = Modifier.graphicsLayer { rotationZ = if (reducedMotion) 0f else -2.5f }) {
                    ArtworkHeroBox(
                        url = first.artworkUri,
                        title = first.title,
                        sizeDp = 178,
                        round = false,
                        glowAccent = WrappedPalette.CoralPink,
                        reducedMotion = reducedMotion
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(WrappedPalette.CoralPink.copy(alpha = 0.16f))
                        .border(0.8.dp, WrappedPalette.CoralPink.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = formatEpochDate(first.playedAtEpochMs),
                        style = WrappedTypography.micro,
                        color = WrappedPalette.PureWhite,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        StaggeredSlideEntrance(key = first.songId, delayMs = 180, reducedMotion = reducedMotion) {
            Column(horizontalAlignment = Alignment.Start) {
                Text(
                    text = first.title,
                    style = WrappedTypography.headline.copy(fontSize = 24.sp, lineHeight = 29.sp),
                    color = WrappedPalette.PureWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = first.artistName,
                    style = WrappedTypography.bodyMedium,
                    color = WrappedPalette.CoralPink,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        StaggeredSlideEntrance(key = first.songId, delayMs = 240, reducedMotion = reducedMotion) {
            Button(
                onClick = { onPlaySong(playable) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = WrappedPalette.PureWhite,
                    contentColor = WrappedPalette.StoryCharcoal
                ),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .height(48.dp)
                    .graphicsLayer {
                        scaleX = effectiveScale
                        scaleY = effectiveScale
                    }
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Play First Track", style = WrappedTypography.bodyMedium, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

/**
 * Slide 3 (Listening Time): Massive glowing Cyan (#00F0FF) minutes counter
 * centered over deep matte charcoal with crisp hairline metric strip below.
 */
@Composable
internal fun SlideListeningTime(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val totalMinutes = (personal.totalListenMs / 60_000L).coerceAtLeast(1L)
    val inf = rememberInfiniteTransition(label = "time_wave")
    val wavePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "time_wave_phase"
    )
    val phase = if (reducedMotion) 0.5f else wavePhase

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        StaggeredSlideEntrance(key = totalMinutes, delayMs = 0, reducedMotion = reducedMotion) {
            Text(
                text = if (totalMinutes >= 600L) "Whoa" else "Nice",
                fontFamily = DmSansBodyFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 20.sp,
                color = WrappedPalette.PureWhite
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        RollingNumberCounter(
            targetValue = totalMinutes,
            formatter = { "%,d".format(Locale.US, it) },
            color = WrappedPalette.CyberCyan,
            fontSizeSp = 76,
            reducedMotion = reducedMotion
        )
        Spacer(modifier = Modifier.height(4.dp))
        StaggeredSlideEntrance(key = totalMinutes, delayMs = 90, reducedMotion = reducedMotion) {
            Text(
                text = "minutes listened",
                fontFamily = OutfitDisplayFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 23.sp,
                color = WrappedPalette.CyberCyan
            )
        }
        Spacer(modifier = Modifier.height(22.dp))

        Canvas(modifier = Modifier.fillMaxWidth(0.68f).height(24.dp)) {
            val count = 24
            val step = size.width / count
            for (i in 0 until count) {
                val amp = 0.35f + 0.55f * ((sin(phase + i * 0.45f) + 1f) * 0.5f)
                val barH = size.height * amp
                val x = i * step + step * 0.35f
                drawRoundRect(
                    color = if (i % 3 == 0) WrappedPalette.SpectralAqua.copy(alpha = 0.72f)
                    else WrappedPalette.CyberCyan.copy(alpha = 0.56f),
                    topLeft = Offset(x, (size.height - barH) / 2f),
                    size = Size(2.5.dp.toPx(), barH),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))
        StaggeredSlideEntrance(key = totalMinutes, delayMs = 170, reducedMotion = reducedMotion) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                OpenStatStrip(
                    items = listOf(
                        "Songs" to "${personal.uniqueSongs}",
                        "Artists" to "${personal.uniqueArtists}",
                        "Plays" to "${personal.totalQualifiedPlays}"
                    ),
                    valueColor = WrappedPalette.PureWhite
                )
                if (personal.avgDailyListenMs > 0L) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Daily average: ${WrappedShareManager.formatDurationPretty(personal.avgDailyListenMs)} on active days",
                        style = WrappedTypography.caption,
                        color = WrappedPalette.MutedSilver
                    )
                }
            }
        }
    }
}

@Composable
internal fun SlideSoundStreak(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val streak = personal.habits.longestStreakDays.coerceAtLeast(1)
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center
    ) {
        StaggeredSlideEntrance(key = streak, delayMs = 0, reducedMotion = reducedMotion) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.LocalFireDepartment,
                    contentDescription = null,
                    tint = WrappedPalette.SpectralChartreuse,
                    modifier = Modifier.size(24.dp)
                )
                SlideEyebrow("YOUR SOUND STREAK", WrappedPalette.SpectralChartreuse, textAlign = TextAlign.Start)
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        RollingNumberCounter(
            targetValue = streak.toLong(),
            formatter = { "$it Days" },
            color = WrappedPalette.SpectralChartreuse,
            fontSizeSp = 60,
            reducedMotion = reducedMotion
        )
        Text(
            text = "Consecutive days keeping the music alive.",
            style = WrappedTypography.headline,
            color = WrappedPalette.PureWhite,
            fontSize = 20.sp
        )
        Spacer(modifier = Modifier.height(20.dp))

        val filledNodes = streak.coerceIn(1, 7)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (i in 0 until 7) {
                val lit = i < filledNodes
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (lit) {
                                Brush.horizontalGradient(
                                    listOf(WrappedPalette.SpectralChartreuse, WrappedPalette.SpectralAqua)
                                )
                            } else {
                                Brush.horizontalGradient(
                                    listOf(WrappedPalette.BorderHairline, WrappedPalette.BorderHairline)
                                )
                            }
                        )
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(WrappedPalette.BorderHairline)
        )
        Spacer(modifier = Modifier.height(14.dp))
        StaggeredSlideEntrance(key = streak, delayMs = 160, reducedMotion = reducedMotion) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (personal.habits.currentStreakDays > 0) {
                    Text(
                        text = "Current active streak: ${personal.habits.currentStreakDays} day${if (personal.habits.currentStreakDays == 1) "" else "s"}",
                        style = WrappedTypography.bodyMedium,
                        color = WrappedPalette.SpectralAqua,
                        fontWeight = FontWeight.Bold
                    )
                }
                val avgSessionPart = if (personal.avgSessionDurationMs > 0L) {
                    " • Avg session: ${WrappedShareManager.formatDurationPretty(personal.avgSessionDurationMs)}"
                } else ""
                Text(
                    text = "Active across ${personal.habits.activeDays} days • Longest session: ${
                        WrappedShareManager.formatDurationPretty(personal.longestSessionMs.coerceAtLeast(personal.avgDailyListenMs))
                    }$avgSessionPart",
                    style = WrappedTypography.caption,
                    color = WrappedPalette.MutedSilver
                )
            }
        }
    }
}

@Composable
internal fun SlideDayVsNight(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val nightPct = personal.habits.nightRatioPercent.roundToInt().coerceIn(0, 100)
    val dayPct = (100 - nightPct).coerceIn(0, 100)
    val isNightOwl = nightPct >= dayPct
    val peakHour = personal.habits.peakHourDhaka?.let { formatHour(it) } ?: "Night"
    val morningPct = personal.habits.morningRatioPercent.roundToInt().coerceIn(0, 100)
    val afternoonPct = personal.habits.afternoonRatioPercent.roundToInt().coerceIn(0, 100)
    val eveningPct = personal.habits.eveningRatioPercent.roundToInt().coerceIn(0, 100)
    val hasQuarterBreakdown = morningPct + afternoonPct + eveningPct > 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (isNightOwl) Icons.Default.NightlightRound else Icons.Default.WbSunny,
            contentDescription = null,
            tint = if (isNightOwl) WrappedPalette.PeriwinkleViolet else WrappedPalette.LimeElectric,
            modifier = Modifier.size(36.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        SlideEyebrow("LISTENING RHYTHM", WrappedPalette.PeriwinkleViolet)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isNightOwl) "Night-Shift Listener" else "Daylight Soundtracker",
            style = WrappedTypography.displayTitle,
            color = WrappedPalette.PureWhite,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(WrappedPalette.AquaCyan.copy(alpha = 0.22f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth((nightPct / 100f).coerceIn(0.05f, 0.95f))
                    .clip(RoundedCornerShape(999.dp))
                    .background(Brush.horizontalGradient(listOf(WrappedPalette.ElectricViolet, WrappedPalette.CoralPink)))
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "Night (9PM–5AM): $nightPct%",
                style = WrappedTypography.caption,
                color = WrappedPalette.PeriwinkleViolet,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Day: $dayPct%",
                style = WrappedTypography.caption,
                color = WrappedPalette.AquaCyan,
                fontWeight = FontWeight.Bold
            )
        }

        if (hasQuarterBreakdown) {
            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                CircularTimeRing("Morning", morningPct, WrappedPalette.LimeElectric, reducedMotion)
                CircularTimeRing("Afternoon", afternoonPct, WrappedPalette.AquaCyan, reducedMotion)
                CircularTimeRing("Evening", eveningPct, WrappedPalette.CoralPink, reducedMotion)
                CircularTimeRing("Night", nightPct, WrappedPalette.PeriwinkleViolet, reducedMotion)
            }
        }

        val weekendTotal = personal.habits.weekendListenMs + personal.habits.weekdayListenMs
        if (weekendTotal > 0L) {
            val wkndPct = personal.habits.weekendRatioPercent.roundToInt().coerceIn(0, 100)
            val wkdyPct = (100 - wkndPct).coerceIn(0, 100)
            Spacer(modifier = Modifier.height(16.dp))
            OpenStatStrip(
                items = listOf(
                    "Weekdays" to "$wkdyPct%",
                    "Weekends" to "$wkndPct%"
                ),
                valueColor = WrappedPalette.PureWhite
            )
        }

        val hourlyBins = (0..23).map { h ->
            personal.hourlyBreakdown.firstOrNull { it.hour == h }?.listenMs ?: 0L
        }
        if (hourlyBins.any { it > 0L }) {
            val maxHourMs = (hourlyBins.maxOrNull() ?: 1L).coerceAtLeast(1L)
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("slide_hourly_dhaka_histogram"),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                hourlyBins.forEachIndexed { hour, ms ->
                    val frac = if (ms > 0L) (ms.toFloat() / maxHourMs.toFloat()).coerceIn(0.14f, 1f) else 0.06f
                    val isPeak = personal.habits.peakHourDhaka == hour
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(frac)
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                            .background(
                                when {
                                    isPeak -> WrappedPalette.LimeElectric
                                    ms > 0L -> WrappedPalette.PeriwinkleViolet.copy(alpha = 0.78f)
                                    else -> Color.White.copy(alpha = 0.14f)
                                }
                            )
                    )
                }
            }
            Spacer(modifier = Modifier.height(5.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("12AM", "6AM", "12PM", "6PM", "11PM").forEach { label ->
                    Text(label, style = WrappedTypography.micro, color = WrappedPalette.MutedSilver, fontSize = 9.5.sp)
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Peak energy struck around $peakHour (Dhaka time).",
            style = WrappedTypography.caption,
            color = WrappedPalette.MutedSilver,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CircularTimeRing(label: String, pct: Int, accent: Color, reducedMotion: Boolean) {
    val sweepAnim = remember(pct) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(pct, reducedMotion) {
        if (reducedMotion) sweepAnim.snapTo(1f)
        else sweepAnim.animateTo(1f, WrappedMotion.gentleRevealTween(700))
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(modifier = Modifier.size(60.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 3.5.dp.toPx()
                drawCircle(
                    color = Color.White.copy(alpha = 0.12f),
                    style = Stroke(width = stroke)
                )
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = (pct / 100f).coerceIn(0.04f, 1f) * 360f * sweepAnim.value,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
            Text(
                text = "$pct%",
                style = WrappedTypography.caption,
                color = WrappedPalette.PureWhite,
                fontWeight = FontWeight.Black
            )
        }
        Text(
            text = label,
            style = WrappedTypography.micro,
            color = WrappedPalette.MutedSilver
        )
    }
}

@Composable
internal fun SlideTopGenreHero(personal: PersonalWrappedData) {
    val topGenre = personal.genres.firstOrNull() ?: return
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center
    ) {
        StaggeredSlideEntrance(key = topGenre.genre, delayMs = 0) {
            Column(horizontalAlignment = Alignment.Start) {
                SlideEyebrow("YOUR #1 GENRE", WrappedPalette.CoralPink, textAlign = TextAlign.Start)
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = topGenre.genre,
                    style = WrappedTypography.displayHero.copy(fontSize = 46.sp, lineHeight = 50.sp, letterSpacing = (-1.2).sp),
                    color = WrappedPalette.CoralPink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        StaggeredSlideEntrance(key = topGenre.genre, delayMs = 100) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(WrappedPalette.CoralPink.copy(alpha = 0.20f))
                        .border(0.8.dp, WrappedPalette.CoralPink.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "${topGenre.percentage.roundToInt()}% of streams",
                        style = WrappedTypography.caption,
                        color = WrappedPalette.PureWhite,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = WrappedShareManager.formatDurationPretty(topGenre.listenMs),
                    style = WrappedTypography.bodyMedium,
                    color = WrappedPalette.PureWhite,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        topGenre.topSong?.let { anthem ->
            Spacer(modifier = Modifier.height(26.dp))
            StaggeredSlideEntrance(key = anthem.songId, delayMs = 180) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.8.dp)
                            .background(WrappedPalette.BorderHairline)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(RectangleShape)
                                .background(WrappedPalette.StoryCharcoalSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!anthem.artworkUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = anthem.artworkUri,
                                    contentDescription = anthem.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.QueueMusic,
                                    contentDescription = null,
                                    tint = WrappedPalette.CoralPink,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "GENRE ANTHEM",
                                style = WrappedTypography.micro,
                                color = WrappedPalette.CoralPink
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = anthem.title,
                                style = WrappedTypography.cardTitle,
                                color = WrappedPalette.PureWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = anthem.artistName,
                                style = WrappedTypography.caption,
                                color = WrappedPalette.MutedSilver,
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
    }
}

@Composable
internal fun SlideGenreEvolution(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val activePoints = personal.timeline.filter { it.listenMs > 0L }
    val maxVal = (activePoints.maxOfOrNull { it.listenMs } ?: 1L).coerceAtLeast(1L)
    val peakMs = activePoints.maxOfOrNull { it.listenMs } ?: 0L
    val revealAnim = remember(activePoints.size) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(activePoints.size, reducedMotion) {
        if (reducedMotion) revealAnim.snapTo(1f)
        else revealAnim.animateTo(1f, WrappedMotion.gentleRevealTween(820))
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center
    ) {
        StaggeredSlideEntrance(key = activePoints.size, delayMs = 0, reducedMotion = reducedMotion) {
            Column(horizontalAlignment = Alignment.Start) {
                SlideEyebrow("SONIC TIMELINE", WrappedPalette.AquaCyan, textAlign = TextAlign.Start)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "How Your Sound Moved",
                    style = WrappedTypography.displayTitle,
                    color = WrappedPalette.PureWhite
                )
            }
        }
        Spacer(modifier = Modifier.height(26.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(180.dp)) {
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            listOf(0.25f, 0.55f, 0.85f).forEach { frac ->
                drawLine(
                    color = WrappedPalette.BorderSoft,
                    start = Offset(0f, size.height * frac),
                    end = Offset(size.width, size.height * frac),
                    strokeWidth = 0.8.dp.toPx(),
                    pathEffect = dashEffect
                )
            }
            if (activePoints.size >= 2) {
                val padY = 16.dp.toPx()
                val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
                val stepX = size.width / (activePoints.size - 1).coerceAtLeast(1)
                val coords = activePoints.mapIndexed { idx, pt ->
                    val x = idx * stepX
                    val ratio = (pt.listenMs.toFloat() / maxVal.toFloat()) * revealAnim.value
                    val y = size.height - padY - ratio * usableH
                    Offset(x, y)
                }

                val linePath = Path().apply {
                    moveTo(coords.first().x, coords.first().y)
                    for (i in 0 until coords.lastIndex) {
                        val p0 = coords[i]
                        val p1 = coords[i + 1]
                        val cx = (p0.x + p1.x) / 2f
                        cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                    }
                }

                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(coords.last().x, size.height)
                    lineTo(coords.first().x, size.height)
                    close()
                }

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        listOf(WrappedPalette.AquaCyan.copy(alpha = 0.28f), Color.Transparent)
                    )
                )
                drawPath(
                    path = linePath,
                    brush = Brush.horizontalGradient(
                        listOf(WrappedPalette.AquaCyan, WrappedPalette.SpectralChartreuse)
                    ),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )

                coords.forEachIndexed { idx, center ->
                    val isPeak = activePoints[idx].listenMs == peakMs
                    drawCircle(
                        color = (if (isPeak) WrappedPalette.SpectralChartreuse else WrappedPalette.AquaCyan).copy(alpha = 0.34f),
                        radius = (if (isPeak) 10.dp else 7.dp).toPx(),
                        center = center
                    )
                    drawCircle(
                        color = if (isPeak) WrappedPalette.SpectralChartreuse else WrappedPalette.PureWhite,
                        radius = (if (isPeak) 4.6.dp else 3.2.dp).toPx(),
                        center = center
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        val axisLabels = if (activePoints.size <= 6) {
            activePoints
        } else {
            val indices = (0 until 6).map { slot ->
                ((slot.toDouble() / 5.0) * (activePoints.lastIndex)).roundToInt()
                    .coerceIn(0, activePoints.lastIndex)
            }.distinct()
            indices.map { activePoints[it] }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            axisLabels.forEach {
                Text(it.label.take(3), style = WrappedTypography.micro, color = WrappedPalette.MutedSilver)
            }
        }
    }
}

@Composable
internal fun SlideTopAlbumsSpotlight(personal: PersonalWrappedData, reducedMotion: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center
    ) {
        StaggeredSlideEntrance(key = personal.topAlbums.size, delayMs = 0, reducedMotion = reducedMotion) {
            Column(horizontalAlignment = Alignment.Start) {
                SlideEyebrow("TOP ALBUM WORLDS", WrappedPalette.CoralPink, textAlign = TextAlign.Start)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Records You Lived Inside",
                    style = WrappedTypography.displayTitle,
                    color = WrappedPalette.PureWhite
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        StaggeredSlideEntrance(key = personal.topAlbums.size, delayMs = 110, reducedMotion = reducedMotion) {
            AlbumMosaicReveal(personal.topAlbums, reducedMotion = reducedMotion)
        }
    }
}

@Composable
internal fun SlideGenreDiversity(personal: PersonalWrappedData, reducedMotion: Boolean) {
    WrappedGenreSpectrumSlide(
        personal = personal,
        reducedMotion = reducedMotion
    )
}

/**
 * Slide 10 (Reference Image 4): Clean hairline-separated "Your top genres" leaderboard.
 * Highlighted/selected row is bright white with equalizer bars & interactive track switcher;
 * remaining rows glow in warm CoralPink with minimal Play arrows.
 */
@Composable
internal fun SlideInteractiveGenreLeaderboard(
    personal: PersonalWrappedData,
    selectedGenre: String?,
    reducedMotion: Boolean,
    onSelectGenre: (String?) -> Unit,
    onPlaySong: (WrappedTopSong) -> Unit,
    onPlayGenre: ((WrappedGenreStat) -> Unit)? = null
) {
    val genres = personal.genres.take(5)
    val highlightedGenre = selectedGenre ?: genres.firstOrNull()?.genre
    val inf = rememberInfiniteTransition(label = "genre_eq")
    val eqPulse by inf.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(460, easing = LinearEasing), RepeatMode.Reverse),
        label = "genre_eq_pulse"
    )

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Your top genres",
            fontFamily = OutfitDisplayFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = WrappedPalette.VibrantPink,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(WrappedPalette.BorderHairline)
        )

        genres.forEachIndexed { idx, genreStat ->
            val isActive = highlightedGenre == genreStat.genre
            val topInGenre = genreStat.topSong ?: personal.topSongs.firstOrNull {
                it.genre.equals(genreStat.genre, ignoreCase = true)
            }
            val rowColor = if (isActive) WrappedPalette.PureWhite else WrappedPalette.VibrantPink

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onSelectGenre(genreStat.genre)
                        if (onPlayGenre != null) {
                            onPlayGenre(genreStat)
                        } else if (topInGenre != null) {
                            onPlaySong(topInGenre)
                        }
                    }
                    .padding(vertical = 13.dp)
                    .testTag("genre_leaderboard_row_${idx + 1}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${idx + 1}",
                        fontFamily = OutfitDisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = rowColor.copy(alpha = 0.88f),
                        modifier = Modifier.width(32.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = genreStat.genre,
                            fontFamily = OutfitDisplayFontFamily,
                            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Bold,
                            fontSize = if (isActive) 25.sp else 23.sp,
                            lineHeight = 28.sp,
                            color = rowColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isActive) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "Tap to change tracks",
                                fontFamily = DmSansBodyFontFamily,
                                fontWeight = FontWeight.Normal,
                                fontSize = 13.sp,
                                color = WrappedPalette.OffWhite.copy(alpha = 0.84f)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (isActive) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                            verticalAlignment = Alignment.Bottom,
                            modifier = Modifier.height(18.dp)
                        ) {
                            val heights = if (reducedMotion) {
                                listOf(0.75f, 1.0f, 0.58f)
                            } else {
                                listOf(0.55f + 0.45f * eqPulse, 1.0f - 0.35f * eqPulse, 0.45f + 0.5f * eqPulse)
                            }
                            heights.forEach { f ->
                                Box(
                                    modifier = Modifier
                                        .width(3.5.dp)
                                        .fillMaxHeight(f.coerceIn(0.25f, 1f))
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(WrappedPalette.PureWhite)
                                )
                            }
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play ${genreStat.genre}",
                            tint = WrappedPalette.VibrantPink,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = selectedGenre == genreStat.genre && topInGenre != null) {
                    topInGenre?.let { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, start = 34.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!track.artworkUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = track.artworkUri,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RectangleShape)
                                )
                            }
                            Text(
                                text = "${track.title} — ${track.artistName}",
                                style = WrappedTypography.caption,
                                color = WrappedPalette.OffWhite.copy(alpha = 0.90f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${genreStat.percentage.roundToInt()}%",
                                style = WrappedTypography.caption,
                                color = WrappedPalette.AquaCyan,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.9.dp)
                    .background(WrappedPalette.BorderHairline)
            )
        }
    }
}

@Composable
internal fun SlidePersonalSoundProfile(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val loyaltyRatio = (personal.artistLoyaltyPercent / 100f).coerceIn(0.08f, 0.92f)
    val discoveryRatio = (personal.discoveryScorePercent / 100f).coerceIn(0.08f, 0.92f)

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center
    ) {
        StaggeredSlideEntrance(key = personal.personality.title, delayMs = 0, reducedMotion = reducedMotion) {
            Column(horizontalAlignment = Alignment.Start) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = WrappedPalette.AquaCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    SlideEyebrow("YOUR SONIC FINGERPRINT", WrappedPalette.AquaCyan, textAlign = TextAlign.Start)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = personal.personality.title,
                    style = WrappedTypography.displayHero.copy(fontSize = 32.sp, lineHeight = 36.sp),
                    color = WrappedPalette.PureWhite
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))

        StaggeredSlideEntrance(key = personal.personality.title, delayMs = 110, reducedMotion = reducedMotion) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                ProfileMeterRow(
                    label = "Artist Loyalty",
                    valueText = "${personal.artistLoyaltyPercent.roundToInt()}%",
                    fraction = loyaltyRatio,
                    accent = WrappedPalette.SpectralChartreuse,
                    secondaryAccent = WrappedPalette.SpectralAqua,
                    reducedMotion = reducedMotion
                )
                ProfileMeterRow(
                    label = "Discovery Appetite",
                    valueText = "${personal.discoveryScorePercent.roundToInt()}%",
                    fraction = discoveryRatio,
                    accent = WrappedPalette.CyberCyan,
                    secondaryAccent = WrappedPalette.ElectricViolet,
                    reducedMotion = reducedMotion
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        val statItems = buildList {
            add("Genres" to "${personal.genreDiversityCount}")
            if (personal.overallCompletionPercent > 0f) {
                add("Completion" to "${personal.overallCompletionPercent.roundToInt()}%")
            }
            if (personal.totalReplayCount > 0) {
                add("Replays" to "${personal.totalReplayCount}")
            }
        }
        StaggeredSlideEntrance(key = personal.personality.title, delayMs = 190, reducedMotion = reducedMotion) {
            OpenStatStrip(items = statItems, valueColor = WrappedPalette.PureWhite)
        }
    }
}

@Composable
private fun ProfileMeterRow(
    label: String,
    valueText: String,
    fraction: Float,
    accent: Color,
    secondaryAccent: Color = accent,
    reducedMotion: Boolean
) {
    val anim = remember(fraction) { Animatable(if (reducedMotion) fraction else 0.05f) }
    LaunchedEffect(fraction, reducedMotion) {
        if (reducedMotion) anim.snapTo(fraction)
        else anim.animateTo(fraction, WrappedMotion.gentleRevealTween(680))
    }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = WrappedTypography.bodyMedium, color = WrappedPalette.OffWhite)
            Text(valueText, style = WrappedTypography.bodyMedium, color = accent, fontWeight = FontWeight.Black)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(9.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.12f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(anim.value)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Brush.horizontalGradient(listOf(accent, secondaryAccent)))
            )
        }
    }
}

@Composable
internal fun SlideTopPlaylist(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val pl = personal.topPlaylist ?: return
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.QueueMusic,
            contentDescription = null,
            tint = WrappedPalette.CoralPink,
            modifier = Modifier.size(32.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))
        SlideEyebrow("YOUR #1 PLAYLIST OBSESSION", WrappedPalette.CoralPink)
        Spacer(modifier = Modifier.height(18.dp))

        StaggeredSlideEntrance(key = pl.playlistName, delayMs = 90, reducedMotion = reducedMotion) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(176.dp)
                        .offset(x = 12.dp, y = (-10).dp)
                        .graphicsLayer { rotationZ = 5f }
                        .clip(RectangleShape)
                        .background(WrappedPalette.StoryCharcoalSurface)
                        .border(0.8.dp, WrappedPalette.BorderHairline, RectangleShape)
                )
                Box(
                    modifier = Modifier
                        .size(176.dp)
                        .offset(x = (-10).dp, y = (-5).dp)
                        .graphicsLayer { rotationZ = -4f }
                        .clip(RectangleShape)
                        .background(WrappedPalette.GlassSurface)
                        .border(0.8.dp, WrappedPalette.CoralPink.copy(alpha = 0.45f), RectangleShape)
                )
                ArtworkHeroBox(
                    url = pl.artworkUri,
                    title = pl.playlistName,
                    sizeDp = 176,
                    glowAccent = WrappedPalette.CoralPink,
                    reducedMotion = reducedMotion
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        StaggeredSlideEntrance(key = pl.playlistName, delayMs = 170, reducedMotion = reducedMotion) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = pl.playlistName,
                    style = WrappedTypography.displayTitle,
                    color = WrappedPalette.PureWhite,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${WrappedShareManager.formatDurationPretty(pl.listenMs)} • ${pl.playCount} qualified streams",
                    style = WrappedTypography.bodyMedium,
                    color = WrappedPalette.CoralPink,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
internal fun SlideListeningAgeIntro(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val count = personal.listeningAge?.sampleTracks ?: 0
    val inf = rememberInfiniteTransition(label = "chrono_pulse")
    val drift by inf.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "chrono_pulse_scale"
    )
    val effectiveScale = if (reducedMotion) 1f else drift

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .graphicsLayer {
                    scaleX = effectiveScale
                    scaleY = effectiveScale
                }
                .clip(RoundedCornerShape(24.dp))
                .background(WrappedPalette.ElectricViolet.copy(alpha = 0.16f))
                .border(1.dp, WrappedPalette.PeriwinkleViolet.copy(alpha = 0.55f), RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.HourglassBottom,
                contentDescription = null,
                tint = WrappedPalette.PeriwinkleViolet,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        StaggeredSlideEntrance(key = count, delayMs = 90, reducedMotion = reducedMotion) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SlideEyebrow("TIME CAPSULE ANALYSIS", WrappedPalette.PeriwinkleViolet)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Does Your Taste\nMatch Your Age?",
                    style = WrappedTypography.displayTitle,
                    color = WrappedPalette.PureWhite,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Based on release years across $count distinct tracks you streamed...",
                    style = WrappedTypography.body,
                    color = WrappedPalette.MutedSilver,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
internal fun SlideListeningAgeReveal(personal: PersonalWrappedData, reducedMotion: Boolean) {
    val age = personal.listeningAge ?: return
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        StaggeredSlideEntrance(key = age.age, delayMs = 0, reducedMotion = reducedMotion) {
            Text(
                text = "Your listening age is",
                fontFamily = DmSansBodyFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                color = WrappedPalette.OffWhite
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        RollingNumberCounter(
            targetValue = age.age.toLong(),
            formatter = { "$it" },
            color = WrappedPalette.PeriwinkleViolet,
            fontSizeSp = 86,
            reducedMotion = reducedMotion
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(120.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(WrappedPalette.ElectricViolet, WrappedPalette.CyberCyan)
                    )
                )
        )
        Spacer(modifier = Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(WrappedPalette.PeriwinkleViolet.copy(alpha = 0.16f))
                .border(0.9.dp, WrappedPalette.PeriwinkleViolet.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Text(
                text = "Era Anchor: ${age.weightedReleaseYear}",
                style = WrappedTypography.cardTitle,
                color = WrappedPalette.PeriwinkleViolet
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = age.explanation,
            style = WrappedTypography.body,
            color = WrappedPalette.MutedSilver,
            textAlign = TextAlign.Center
        )
    }
}
