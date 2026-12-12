package com.example.wrapped.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.ui.MusicViewModel
import com.example.wrapped.Top20SheetMode

data class WrappedStoryCardItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accentColor: Color,
    val artworkUrl: String?,
    val onClick: () -> Unit
)

/**
 * Horizontal Wrapped story-card carousel for the Glass Music Home Screen,
 * styled with the unified Liquid Storytelling matte charcoal & neon aurora accents.
 */
@Composable
fun WrappedHorizontalCarouselSection(
    viewModel: MusicViewModel,
    onOpenHistory: () -> Unit,
    onOpenAuth: () -> Unit = {}
) {
    val coordinator = viewModel.wrappedCoordinator
    val status by coordinator.publicationStatus.collectAsStateWithLifecycle()
    val activeWindow = status.activeWindow
    if (!status.isAnyWrappedAvailable || activeWindow == null) return
    val targetWindow = activeWindow
    val recap by coordinator.activeRecap.collectAsStateWithLifecycle()
    val showGuestReminder by coordinator.shouldShowGuestSignInReminder.collectAsStateWithLifecycle()
    val personal = recap?.personal

    val currentBadgeText = if (targetWindow.periodType == com.example.wrapped.WrappedPeriodType.QUARTERLY) {
        "Q${targetWindow.periodQuarter ?: targetWindow.periodMonth ?: 1}"
    } else {
        targetWindow.periodYear.toString()
    }
    val topSongArtwork = personal?.topSongs?.firstOrNull()?.artworkUri
    val topArtistImage = personal?.topArtists?.firstOrNull()?.imageUrl

    val cards = remember(personal, targetWindow) {
        buildList {
            add(
                WrappedStoryCardItem(
                    id = "stories",
                    title = "Your Stories",
                    subtitle = "Replay your music journey.",
                    icon = Icons.Default.AutoAwesome,
                    accentColor = WrappedPalette.LimeElectric,
                    artworkUrl = topSongArtwork,
                    onClick = {
                        coordinator.openWrappedWindow(targetWindow, scopeMode = "personal", startInOverview = true)
                    }
                )
            )

            if (personal?.topSongs?.isNotEmpty() == true) {
                add(
                    WrappedStoryCardItem(
                        id = "top_songs",
                        title = "Your Top Songs",
                        subtitle = "The songs you played most.",
                        icon = Icons.Default.MusicNote,
                        accentColor = WrappedPalette.AquaCyan,
                        artworkUrl = topSongArtwork,
                        onClick = {
                            coordinator.openWrappedWindow(targetWindow, scopeMode = "personal", startInOverview = false)
                            coordinator.wrappedViewModel.openTop20Sheet(Top20SheetMode.SONGS)
                        }
                    )
                )
            }

            if (personal?.topArtists?.isNotEmpty() == true) {
                add(
                    WrappedStoryCardItem(
                        id = "top_artists",
                        title = "Your Top Artists",
                        subtitle = "The artists behind your year.",
                        icon = Icons.Default.Person,
                        accentColor = WrappedPalette.CoralPink,
                        artworkUrl = topArtistImage,
                        onClick = {
                            coordinator.openWrappedWindow(targetWindow, scopeMode = "personal", startInOverview = false)
                            coordinator.wrappedViewModel.openTop20Sheet(Top20SheetMode.ARTISTS)
                        }
                    )
                )
            }

            add(
                WrappedStoryCardItem(
                    id = "personality",
                    title = "Your Music Personality",
                    subtitle = "This is how you listen.",
                    icon = Icons.Default.GraphicEq,
                    accentColor = WrappedPalette.PeriwinkleViolet,
                    artworkUrl = topSongArtwork,
                    onClick = {
                        coordinator.openWrappedWindow(targetWindow, scopeMode = "personal", startInOverview = false)
                    }
                )
            )

            add(
                WrappedStoryCardItem(
                    id = "journey",
                    title = "Your Music Journey",
                    subtitle = "Every stream tells a story.",
                    icon = Icons.Default.Explore,
                    accentColor = WrappedPalette.AquaCyan,
                    artworkUrl = topArtistImage,
                    onClick = {
                        coordinator.openWrappedWindow(targetWindow, scopeMode = "personal", startInOverview = true)
                    }
                )
            )

            add(
                WrappedStoryCardItem(
                    id = "global",
                    title = "Global Charts",
                    subtitle = "See what everyone listened to.",
                    icon = Icons.Default.BarChart,
                    accentColor = WrappedPalette.PeriwinkleViolet,
                    artworkUrl = null,
                    onClick = {
                        coordinator.openWrappedWindow(targetWindow, scopeMode = "global", startInOverview = false)
                    }
                )
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wrapped_horizontal_carousel_section"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    WrappedLuxuryPalette.SurfacePrimary,
                                    WrappedLuxuryPalette.BgSecondary
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    WrappedPalette.LimeElectric.copy(alpha = 0.65f),
                                    WrappedPalette.AquaCyan.copy(alpha = 0.55f)
                                )
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = currentBadgeText,
                        color = WrappedPalette.LimeElectric,
                        fontFamily = WrappedDisplayFontFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 13.5.sp,
                        letterSpacing = (-0.4).sp
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "EXPLORE MORE • ${targetWindow.daysRemaining}D LEFT",
                        color = WrappedPalette.MutedSilver,
                        fontFamily = DmSansBodyFontFamily,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp
                    )
                    Text(
                        text = "Your ${targetWindow.displayTitle}",
                        color = WrappedPalette.PureWhite,
                        fontFamily = WrappedDisplayFontFamily,
                        fontSize = 18.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(WrappedLuxuryPalette.SurfaceSecondary.copy(alpha = 0.88f))
                    .border(0.8.dp, WrappedPalette.BorderHairline, RoundedCornerShape(999.dp))
                    .clickable(onClick = onOpenHistory)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
                    .testTag("home_wrapped_history_chip"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = "Wrapped History",
                        tint = WrappedPalette.AquaCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "History",
                        color = WrappedPalette.PureWhite,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (showGuestReminder) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(WrappedLuxuryPalette.SurfaceSecondary.copy(alpha = 0.88f))
                    .border(0.9.dp, WrappedPalette.AquaCyan.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                    .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
                    .testTag("wrapped_home_guest_signin_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sign in to save your Wrapped",
                        color = WrappedPalette.PureWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Back up 7+ days of listening to the cloud",
                        color = WrappedPalette.MutedSilver,
                        fontSize = 11.5.sp
                    )
                }
                Button(
                    onClick = onOpenAuth,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WrappedPalette.LimeElectric,
                        contentColor = WrappedPalette.BgDeep
                    ),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("wrapped_home_guest_signin_btn")
                ) {
                    Text("Sign In", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(
                    onClick = { coordinator.dismissGuestSignInReminder() },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("wrapped_home_guest_signin_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss sign-in reminder",
                        tint = WrappedPalette.MutedSilver,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) {
            items(cards, key = { it.id }) { card ->
                Column(
                    modifier = Modifier.width(172.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.78f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(WrappedLuxuryPalette.BgSecondary)
                            .border(
                                width = 1.dp,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        card.accentColor.copy(alpha = 0.52f),
                                        WrappedPalette.BorderHairline
                                    )
                                ),
                                shape = RoundedCornerShape(22.dp)
                            )
                            .clickable(onClick = card.onClick)
                            .padding(14.dp),
                        contentAlignment = Alignment.TopStart
                    ) {
                        if (!card.artworkUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = card.artworkUrl,
                                contentDescription = card.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .matchParentSize()
                                    .clip(RoundedCornerShape(16.dp))
                            )
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Black.copy(alpha = 0.62f),
                                                Color.Black.copy(alpha = 0.34f),
                                                Color.Black.copy(alpha = 0.80f)
                                            )
                                        )
                                    )
                            )
                        } else {
                            Canvas(modifier = Modifier.matchParentSize()) {
                                val w = size.width
                                val h = size.height
                                val topRibbon = Path().apply {
                                    moveTo(-w * 0.1f, h * 0.18f)
                                    cubicTo(w * 0.35f, h * 0.02f, w * 0.65f, h * 0.38f, w * 1.15f, h * 0.12f)
                                }
                                drawPath(
                                    path = topRibbon,
                                    brush = Brush.horizontalGradient(
                                        listOf(Color.Transparent, card.accentColor.copy(alpha = 0.34f), Color.Transparent)
                                    ),
                                    style = Stroke(width = w * 0.24f, cap = StrokeCap.Round)
                                )
                                val botRibbon = Path().apply {
                                    moveTo(-w * 0.1f, h * 0.84f)
                                    cubicTo(w * 0.28f, h * 0.68f, w * 0.72f, h * 0.96f, w * 1.15f, h * 0.78f)
                                }
                                drawPath(
                                    path = botRibbon,
                                    brush = Brush.horizontalGradient(
                                        listOf(WrappedPalette.ElectricViolet.copy(alpha = 0.26f), card.accentColor.copy(alpha = 0.20f), Color.Transparent)
                                    ),
                                    style = Stroke(width = w * 0.20f, cap = StrokeCap.Round)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(WrappedLuxuryPalette.SurfaceSecondary.copy(alpha = 0.88f))
                                        .border(0.8.dp, card.accentColor.copy(alpha = 0.5f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = card.icon,
                                        contentDescription = null,
                                        tint = card.accentColor,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }

                                Text(
                                    text = currentBadgeText,
                                    color = WrappedPalette.MutedSilver.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = card.title,
                                    color = WrappedPalette.PureWhite,
                                    fontFamily = WrappedDisplayFontFamily,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    lineHeight = 19.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Glass Music",
                                    color = card.accentColor,
                                    fontFamily = WrappedBodyFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Text(
                        text = card.subtitle,
                        color = WrappedPalette.MutedSilver,
                        fontFamily = WrappedBodyFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }
            }
        }
    }
}
