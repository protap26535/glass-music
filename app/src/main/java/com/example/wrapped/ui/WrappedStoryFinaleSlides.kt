package com.example.wrapped.ui

import android.graphics.BlurMaskFilter
import android.graphics.Paint as NativePaint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwipeLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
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
import com.example.wrapped.PersonalVsGlobalComparison
import com.example.wrapped.PersonalWrappedData
import com.example.wrapped.WrappedPeriodType
import com.example.wrapped.WrappedPosterTheme
import com.example.wrapped.WrappedPosterType
import com.example.wrapped.WrappedShareManager
import com.example.wrapped.WrappedTopSong
import java.util.Locale
import kotlin.math.abs

@Composable
fun SlidePersonalVsGlobalCompare(
    personal: PersonalWrappedData,
    global: GlobalWrappedData,
    comp: PersonalVsGlobalComparison,
    reducedMotion: Boolean = false
) {
    val enterAnim = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            enterAnim.snapTo(1f)
        } else {
            enterAnim.animateTo(1f, WrappedMotion.subtlePopSpring())
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = enterAnim.value
                translationY = if (reducedMotion) 0f else (1f - enterAnim.value) * 22f
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Public, contentDescription = null, tint = WrappedPalette.PeriwinkleViolet, modifier = Modifier.size(34.dp))
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "YOU VS. GLASS MUSIC",
            style = WrappedTypography.eyebrow,
            color = WrappedPalette.PeriwinkleViolet
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = comp.summaryLine,
            style = WrappedTypography.displayTitle,
            color = WrappedPalette.PureWhite,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(22.dp))

        // Clean hairline-divided comparison layout (no boxed card clutter)
        StaggeredSlideEntrance(key = comp.summaryLine, delayMs = 110, reducedMotion = reducedMotion) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "YOU",
                        style = WrappedTypography.micro,
                        color = WrappedPalette.SpectralChartreuse,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(18.dp))
                    Text(
                        text = "COMMUNITY",
                        style = WrappedTypography.micro,
                        color = WrappedPalette.PeriwinkleViolet,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.weight(1f)
                    )
                }
                Box(Modifier.fillMaxWidth().height(0.8.dp).background(WrappedPalette.BorderHairline))
                ComparePairRow("Your #1 Song", personal.topSongs.firstOrNull()?.title ?: "—", "Global #1", global.topSongs.firstOrNull()?.title ?: "—")
                Box(Modifier.fillMaxWidth().height(0.7.dp).background(WrappedPalette.BorderSoft))
                ComparePairRow("Your #1 Artist", personal.topArtists.firstOrNull()?.artistName ?: "—", "Global #1", global.topArtists.firstOrNull()?.artistName ?: "—")
                Box(Modifier.fillMaxWidth().height(0.7.dp).background(WrappedPalette.BorderSoft))
                ComparePairRow(
                    "Your Listening",
                    WrappedShareManager.formatDurationPretty(personal.totalListenMs),
                    "Community Avg",
                    WrappedShareManager.formatDurationPretty(global.avgListenMsPerListener)
                )
                Box(Modifier.fillMaxWidth().height(0.8.dp).background(WrappedPalette.BorderHairline))
            }
        }
    }
}

@Composable
private fun ComparePairRow(leftLabel: String, leftVal: String, rightLabel: String, rightVal: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = leftLabel.uppercase(Locale.US),
                style = WrappedTypography.micro,
                color = WrappedPalette.MutedSilver,
                fontSize = 9.5.sp
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = leftVal,
                style = WrappedTypography.cardTitle,
                color = WrappedPalette.LimeElectric,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .width(0.8.dp)
                .fillMaxHeight()
                .background(WrappedPalette.BorderSoft)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = rightLabel.uppercase(Locale.US),
                style = WrappedTypography.micro,
                color = WrappedPalette.MutedSilver,
                fontSize = 9.5.sp
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = rightVal,
                style = WrappedTypography.cardTitle,
                color = WrappedPalette.PeriwinkleViolet,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SlideSavedWrappedPlaylist(
    personal: PersonalWrappedData,
    onPlayAll: (WrappedTopSong) -> Unit,
    reducedMotion: Boolean = false
) {
    val coverSongs = personal.topSongs.take(3)
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(width = 216.dp, height = 166.dp),
            contentAlignment = Alignment.Center
        ) {
            coverSongs.getOrNull(2)?.let { s2 ->
                PlaylistSleeveCard(
                    artworkUri = s2.artworkUri,
                    title = s2.title,
                    modifier = Modifier
                        .offset(x = 28.dp, y = (-6).dp)
                        .graphicsLayer { rotationZ = 7f }
                        .zIndex(1f)
                )
            }
            coverSongs.getOrNull(1)?.let { s1 ->
                PlaylistSleeveCard(
                    artworkUri = s1.artworkUri,
                    title = s1.title,
                    modifier = Modifier
                        .offset(x = (-26).dp, y = (-4).dp)
                        .graphicsLayer { rotationZ = -7f }
                        .zIndex(2f)
                )
            }
            val lead = coverSongs.firstOrNull()
            Box(
                modifier = Modifier
                    .size(142.dp)
                    .zIndex(3f)
                    .shadow(20.dp, RectangleShape)
                    .clip(RectangleShape)
                    .background(WrappedPalette.BgElevated)
                    .border(1.4.dp, WrappedPalette.AquaCyan.copy(alpha = 0.72f), RectangleShape),
                contentAlignment = Alignment.Center
            ) {
                if (!lead?.artworkUri.isNullOrBlank()) {
                    AsyncImage(
                        model = lead?.artworkUri,
                        contentDescription = lead?.title ?: "Playlist cover",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = WrappedPalette.AquaCyan, modifier = Modifier.size(44.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "SAVED TO YOUR LIBRARY",
            style = WrappedTypography.eyebrow,
            color = WrappedPalette.AquaCyan
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = personal.linkedPlaylistName ?: "Your Top Songs ${personal.periodYear}",
            style = WrappedTypography.displayTitle,
            color = WrappedPalette.PureWhite,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "All ${personal.topSongs.size.coerceAtMost(20)} of your top tracks are preserved inside your Playlists tab.",
            style = WrappedTypography.body,
            color = WrappedPalette.MutedSilver,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(22.dp))
        personal.topSongs.firstOrNull()?.let { firstSong ->
            Button(
                onClick = { onPlayAll(firstSong) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = WrappedPalette.PureWhite,
                    contentColor = WrappedPalette.BgDeep
                ),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Play Your Top Songs",
                    style = WrappedTypography.bodyMedium,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun PlaylistSleeveCard(
    artworkUri: String?,
    title: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(116.dp)
            .shadow(10.dp, RectangleShape)
            .clip(RectangleShape)
            .background(WrappedPalette.BgElevated)
            .border(0.8.dp, WrappedPalette.BorderHairline, RectangleShape),
        contentAlignment = Alignment.Center
    ) {
        if (!artworkUri.isNullOrBlank()) {
            AsyncImage(
                model = artworkUri,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(Icons.Default.MusicNote, contentDescription = null, tint = WrappedPalette.MutedSilver, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
fun SlideSharePosterStudio(
    personal: PersonalWrappedData,
    selectedThemeIndex: Int,
    selectedPosterType: WrappedPosterType,
    onSelectThemeIndex: (Int) -> Unit,
    onSelectPosterType: (WrappedPosterType) -> Unit,
    onSharePoster: (WrappedPosterType, WrappedPosterTheme) -> Unit,
    reducedMotion: Boolean = false
) {
    WrappedSpotifyPosterStudioSlide(personal = personal)
}

@Composable
fun SlideWrappedPartyEntry(
    personal: PersonalWrappedData,
    onSharePartyCard: () -> Unit,
    reducedMotion: Boolean = false
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(WrappedPalette.GlassControl)
                .border(1.2.dp, WrappedPalette.CyberCyan.copy(alpha = 0.72f), RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Groups, contentDescription = null, tint = WrappedPalette.CyberCyan, modifier = Modifier.size(32.dp))
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "WRAPPED PARTY",
            style = WrappedTypography.eyebrow,
            color = WrappedPalette.AquaCyan
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Compare Sounds With Friends",
            style = WrappedTypography.displayTitle,
            color = WrappedPalette.PureWhite,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Export your personalized ${personal.displayTitle} card to share and compare top tracks, genres, and listening aura with friends.",
            style = WrappedTypography.body,
            color = WrappedPalette.MutedSilver,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onSharePartyCard,
            colors = ButtonDefaults.buttonColors(
                containerColor = WrappedPalette.PureWhite,
                contentColor = WrappedPalette.BgDeep
            ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.height(48.dp)
        ) {
            Icon(Icons.Default.Share, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Share Comparison Card",
                style = WrappedTypography.bodyMedium,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
fun SlideWrappedEndHub(
    personal: PersonalWrappedData,
    onReplay: () -> Unit,
    onOpenOverview: () -> Unit,
    onOpenHistory: () -> Unit,
    reducedMotion: Boolean = false
) {
    WrappedFinalShareCardSlide(
        personal = personal,
        onReplay = onReplay,
        reducedMotion = reducedMotion
    )
}
