package com.example.wrapped.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.wrapped.GlobalWrappedData
import com.example.wrapped.PersonalWrappedData
import com.example.wrapped.Top20SheetMode
import com.example.wrapped.WrappedCombinedRecap
import com.example.wrapped.WrappedPeriodType
import com.example.wrapped.WrappedShareManager
import com.example.wrapped.WrappedTopArtist
import com.example.wrapped.WrappedTopSong
import com.example.wrapped.WrappedUiState
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Luxury monochromatic obsidian, charcoal, warm silver & champagne-gold Wrapped Hub Dashboard.
 */
@Composable
fun WrappedLuxuryOverviewDashboard(
    state: WrappedUiState,
    recap: WrappedCombinedRecap?,
    isLoading: Boolean,
    errorMessage: String?,
    reducedMotion: Boolean,
    onStartStories: (scopeMode: String) -> Unit,
    onOpenTop20: (Top20SheetMode) -> Unit,
    onOpenHistory: () -> Unit,
    onPlaySong: (WrappedTopSong) -> Unit,
    onClose: () -> Unit,
    showGuestSignInReminder: Boolean = false,
    guestMigrationStatus: com.example.wrapped.GuestMigrationStatus = com.example.wrapped.GuestMigrationStatus.Idle,
    diagnostics: com.example.wrapped.WrappedDiagnosticsSummary? = null,
    onSignInToSave: (() -> Unit)? = null,
    onDismissGuestReminder: (() -> Unit)? = null
) {
    val view = LocalView.current
    val personal = recap?.personal
    val global = recap?.global
    var entered by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) { entered = true }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("wrapped_overview_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            AnimatedVisibility(
                visible = entered,
                enter = if (reducedMotion) fadeIn(tween(1)) else fadeIn(tween(320)) + slideInVertically(tween(320)) { -16 }
            ) {
                LuxuryWrappedHeader(
                    onClose = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onClose()
                    },
                    onOpenHistory = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onOpenHistory()
                    }
                )
            }

            if (isLoading && personal == null) {
                LuxuryDashboardSkeleton(reducedMotion = reducedMotion)
            } else if (personal == null) {
                LuxuryEmptyErrorPanel(
                    errorMessage = errorMessage,
                    onOpenHistory = onOpenHistory,
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(bottom = 28.dp)
                ) {
                    item {
                        LuxuryVinylHeroCard(
                            personal = personal,
                            reducedMotion = reducedMotion,
                            onExploreStories = {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                onStartStories("personal")
                            }
                        )
                    }

                    if (showGuestSignInReminder && onSignInToSave != null) {
                        item {
                            LuxuryGuestSignInReminderBanner(
                                onSignInClick = onSignInToSave,
                                onDismissClick = { onDismissGuestReminder?.invoke() }
                            )
                        }
                    }

                    val syncStatusLine = resolveLuxurySyncStatusLine(
                        recap = recap,
                        guestMigrationStatus = guestMigrationStatus,
                        diagnostics = diagnostics
                    )
                    if (syncStatusLine != null) {
                        item {
                            LuxurySyncStatusPill(text = syncStatusLine)
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LuxuryPersonalRecapCard(
                                personal = personal,
                                reducedMotion = reducedMotion,
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onStartStories("personal")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )

                            LuxuryGlobalChartsCard(
                                global = global,
                                isLoading = isLoading,
                                reducedMotion = reducedMotion,
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onStartStories("global")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }

                    item {
                        LuxuryMusicJourneyCard(
                            personal = personal,
                            reducedMotion = reducedMotion
                        )
                    }

                    if (!personal.isEmpty) {
                        item {
                            LuxuryDeepInsightsCard(personal = personal)
                        }
                    }

                    if (personal.topSongs.isNotEmpty()) {
                        item {
                            LuxuryTopSongsCard(
                                songs = personal.topSongs,
                                onOpenTop20 = { onOpenTop20(Top20SheetMode.SONGS) },
                                onPlaySong = onPlaySong
                            )
                        }
                    }

                    if (personal.topArtists.isNotEmpty()) {
                        item {
                            LuxuryTopArtistsCard(
                                artists = personal.topArtists,
                                onOpenTop20 = { onOpenTop20(Top20SheetMode.ARTISTS) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LuxuryWrappedHeader(
    onClose: () -> Unit,
    onOpenHistory: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        LuxuryHeaderCircleButton(
            icon = Icons.Default.Close,
            contentDescription = "Close Wrapped",
            onClick = onClose,
            modifier = Modifier.testTag("wrapped_overview_close")
        )

        Text(
            text = "GLASS MUSIC WRAPPED",
            color = WrappedLuxuryPalette.IvoryWhite.copy(alpha = 0.92f),
            fontFamily = WrappedBodyFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 2.6.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        LuxuryHeaderCircleButton(
            icon = Icons.Default.History,
            contentDescription = "Wrapped History",
            onClick = onOpenHistory
        )
    }
}

@Composable
private fun LuxuryHeaderCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "header_btn_scale"
    )
    IconButton(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF20201E).copy(alpha = 0.92f),
                        Color(0xFF101010).copy(alpha = 0.94f)
                    )
                )
            )
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        WrappedLuxuryPalette.BorderSpecular,
                        WrappedLuxuryPalette.BorderWarmGrey
                    )
                ),
                shape = CircleShape
            )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = WrappedLuxuryPalette.IvoryWhite,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun LuxuryVinylHeroCard(
    personal: PersonalWrappedData,
    reducedMotion: Boolean,
    onExploreStories: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val ctaScale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 450f),
        label = "hero_cta_scale"
    )

    val heroShape = RoundedCornerShape(28.dp)
    val badgeLabel = if (personal.isEmpty) "GETTING STARTED" else personal.displayTitle.uppercase(Locale.US)
    val supportText = when (personal.periodType) {
        WrappedPeriodType.YEARLY -> "Relive your music journey, moments and memories from this year."
        WrappedPeriodType.QUARTERLY -> "Relive your music journey, moments and memories from this quarter."
        @Suppress("DEPRECATION")
        WrappedPeriodType.MONTHLY -> "Relive your music journey, moments and memories from this month."
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(heroShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF141413),
                        Color(0xFF0E0E0D),
                        Color(0xFF0A0A09)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        WrappedLuxuryPalette.BorderSpecular,
                        WrappedLuxuryPalette.BorderWarmGrey,
                        WrappedLuxuryPalette.BorderGoldSubtle
                    )
                ),
                shape = heroShape
            )
            .clickable(onClick = onExploreStories)
    ) {
        // 3D tilted grooved vinyl floating along the right side of the hero card
        WrappedLuxuryVinylVisual(
            yearText = personal.periodYear.toString(),
            reducedMotion = reducedMotion,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .offset(x = 34.dp, y = 2.dp)
                .size(262.dp)
        )

        // Smooth directional obsidian fade ensuring crisp text contrast over left edge of vinyl
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to Color(0xFF0F0F0E).copy(alpha = 0.95f),
                        0.48f to Color(0xFF0E0E0D).copy(alpha = 0.72f),
                        0.82f to Color.Transparent
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF1C1B19).copy(alpha = 0.92f))
                    .border(0.8.dp, WrappedLuxuryPalette.BorderWarmGrey, RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = WrappedLuxuryPalette.ChampagneGold,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = badgeLabel,
                    color = WrappedLuxuryPalette.WarmSilver,
                    fontFamily = WrappedBodyFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.6.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column {
                Text(
                    text = "Explore Your",
                    color = WrappedLuxuryPalette.IvoryWhite,
                    fontFamily = WrappedDisplayFontFamily,
                    fontSize = 31.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 35.sp,
                    letterSpacing = (-0.6).sp
                )
                Text(
                    text = "Wrapped",
                    color = WrappedLuxuryPalette.ChampagneGold,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Medium,
                    fontSize = 40.sp,
                    lineHeight = 42.sp,
                    letterSpacing = (-0.5).sp
                )
            }

            Text(
                text = supportText,
                color = WrappedLuxuryPalette.MutedText,
                fontFamily = WrappedBodyFontFamily,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                modifier = Modifier.fillMaxWidth(0.58f)
            )

            if (!personal.isEmpty) {
                Text(
                    text = "${WrappedShareManager.formatDurationPretty(personal.totalListenMs)} • ${personal.totalQualifiedPlays} streams",
                    color = WrappedLuxuryPalette.ChampagneGold,
                    fontFamily = WrappedBodyFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            } else {
                Spacer(modifier = Modifier.height(2.dp))
            }

            // Smoked-glass capsule CTA with champagne-gold play circle
            Row(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = ctaScale
                        scaleY = ctaScale
                    }
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF21201E).copy(alpha = 0.94f),
                                Color(0xFF131312).copy(alpha = 0.96f)
                            )
                        )
                    )
                    .border(
                        width = 0.9.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                WrappedLuxuryPalette.BorderSpecular,
                                WrappedLuxuryPalette.BorderWarmGrey
                            )
                        ),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onExploreStories
                    )
                    .padding(start = 7.dp, end = 22.dp, top = 7.dp, bottom = 7.dp)
                    .testTag("wrapped_overview_watch_story_btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    WrappedLuxuryPalette.ChampagneGold,
                                    WrappedLuxuryPalette.SoftGold
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color(0xFF12110F),
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column {
                    Text(
                        text = "Tap to see",
                        color = WrappedLuxuryPalette.IvoryWhite,
                        fontFamily = WrappedDisplayFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 17.sp
                    )
                    Text(
                        text = "Your stories await",
                        color = WrappedLuxuryPalette.MutedText,
                        fontFamily = WrappedBodyFontFamily,
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun LuxuryPersonalRecapCard(
    personal: PersonalWrappedData,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 480f),
        label = "personal_card_scale"
    )
    val animatedPlays = rememberAnimatedInt(personal.totalQualifiedPlays, reducedMotion)
    val shape = RoundedCornerShape(22.dp)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        WrappedLuxuryPalette.SurfacePrimary,
                        WrappedLuxuryPalette.BgSecondary
                    )
                )
            )
            .border(
                width = 0.9.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        WrappedLuxuryPalette.BorderMetallicSoft,
                        WrappedLuxuryPalette.BorderWarmGrey
                    )
                ),
                shape = shape
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        WrappedMiniCardSilkOverlay(goldHighlight = false)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF282725))
                        .border(0.8.dp, WrappedLuxuryPalette.BorderMetallicSoft, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = WrappedLuxuryPalette.IvoryWhite,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Personal Recap",
                        color = WrappedLuxuryPalette.IvoryWhite,
                        fontFamily = WrappedDisplayFontFamily,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Your order. Your vibe.",
                        color = WrappedLuxuryPalette.MutedText,
                        fontFamily = WrappedBodyFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$animatedPlays",
                        color = WrappedLuxuryPalette.ChampagneGold,
                        fontFamily = WrappedDisplayFontFamily,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (personal.totalQualifiedPlays == 0) "plays yet" else "qualified plays",
                        color = WrappedLuxuryPalette.MutedText,
                        fontFamily = WrappedBodyFontFamily,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                LuxuryCardArrowBadge(nudge = false, accent = WrappedLuxuryPalette.WarmSilver, reducedMotion = reducedMotion)
            }
        }
    }
}

@Composable
private fun LuxuryGlobalChartsCard(
    global: GlobalWrappedData?,
    isLoading: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 480f),
        label = "global_card_scale"
    )
    val inf = rememberInfiniteTransition(label = "global_loading_alpha")
    val pulseAlpha by inf.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
        label = "loading_pulse"
    )
    val shape = RoundedCornerShape(22.dp)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        WrappedLuxuryPalette.SurfaceSecondary.copy(alpha = 0.92f),
                        WrappedLuxuryPalette.BgSecondary
                    )
                )
            )
            .border(
                width = 0.9.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        WrappedLuxuryPalette.BorderWarmGrey,
                        WrappedLuxuryPalette.BorderGoldSubtle
                    )
                ),
                shape = shape
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        WrappedMiniCardSilkOverlay(goldHighlight = true)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF2D2C29))
                        .border(0.8.dp, WrappedLuxuryPalette.BorderGoldSubtle, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.BarChart,
                        contentDescription = null,
                        tint = WrappedLuxuryPalette.IvoryWhite,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Global Charts",
                        color = WrappedLuxuryPalette.IvoryWhite,
                        fontFamily = WrappedDisplayFontFamily,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "See what the world\nis listening to.",
                        color = WrappedLuxuryPalette.MutedText,
                        fontFamily = WrappedBodyFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    when {
                        global == null -> {
                            Text(
                                text = if (isLoading) "Loading..." else "Syncing...",
                                color = WrappedLuxuryPalette.ChampagneGold.copy(alpha = if (reducedMotion) 0.9f else pulseAlpha),
                                fontFamily = WrappedBodyFontFamily,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        !global.isSufficientData -> {
                            Column {
                                Text(
                                    text = "${global.eligibleListenersCount}/${global.minListenersRequired}",
                                    color = WrappedLuxuryPalette.ChampagneGold,
                                    fontFamily = WrappedDisplayFontFamily,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "listeners",
                                    color = WrappedLuxuryPalette.MutedText,
                                    fontFamily = WrappedBodyFontFamily,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                        else -> {
                            Column {
                                Text(
                                    text = "${global.eligibleListenersCount}",
                                    color = WrappedLuxuryPalette.ChampagneGold,
                                    fontFamily = WrappedDisplayFontFamily,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = global.topSongs.firstOrNull()?.title ?: "${global.totalQualifiedPlays} plays",
                                    color = WrappedLuxuryPalette.MutedText,
                                    fontFamily = WrappedBodyFontFamily,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                LuxuryCardArrowBadge(nudge = true, accent = WrappedLuxuryPalette.WarmSilver, reducedMotion = reducedMotion)
            }
        }
    }
}

@Composable
private fun LuxuryCardArrowBadge(
    nudge: Boolean,
    accent: Color,
    reducedMotion: Boolean
) {
    val inf = rememberInfiniteTransition(label = "arrow_nudge")
    val tx by inf.animateFloat(
        initialValue = 0f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "arrow_tx"
    )
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color(0xFF1D1C1A).copy(alpha = 0.92f))
            .border(0.8.dp, WrappedLuxuryPalette.BorderWarmGrey, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = accent,
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer {
                    translationX = if (nudge && !reducedMotion) tx else 0f
                }
        )
    }
}

@Composable
private fun LuxuryMusicJourneyCard(
    personal: PersonalWrappedData,
    reducedMotion: Boolean
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        WrappedLuxuryPalette.BgElevated.copy(alpha = 0.88f),
                        WrappedLuxuryPalette.SurfacePrimary
                    )
                )
            )
            .border(
                width = 0.9.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        WrappedLuxuryPalette.BorderMetallicSoft,
                        WrappedLuxuryPalette.BorderWarmGrey
                    )
                ),
                shape = shape
            )
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1.08f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "Your Music Journey",
                    color = WrappedLuxuryPalette.IvoryWhite,
                    fontFamily = WrappedDisplayFontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = WrappedLuxuryPalette.MutedText)) {
                            append("Archetype: ")
                        }
                        withStyle(
                            SpanStyle(
                                color = WrappedLuxuryPalette.ChampagneGold,
                                fontWeight = FontWeight.Medium
                            )
                        ) {
                            append(personal.personality.title)
                        }
                    },
                    fontFamily = WrappedBodyFontFamily,
                    fontSize = 12.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val agePart = personal.listeningAge?.let { "Listening Age: ${it.age} (${it.weightedReleaseYear})" }
                val streakPart = if (personal.habits.currentStreakDays > 0) "Current Streak: ${personal.habits.currentStreakDays}d" else null
                val metaSubtitle = listOfNotNull(agePart, streakPart).joinToString(" • ")
                if (metaSubtitle.isNotBlank()) {
                    Text(
                        text = metaSubtitle,
                        color = WrappedLuxuryPalette.MutedText.copy(alpha = 0.88f),
                        fontFamily = WrappedBodyFontFamily,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            WrappedJourneySparkChart(
                timeline = personal.timeline,
                reducedMotion = reducedMotion,
                modifier = Modifier
                    .weight(0.92f)
                    .height(66.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LuxuryJourneyStatCell(
                icon = Icons.Default.CalendarToday,
                value = personal.habits.activeDays,
                suffix = "",
                label = "active days",
                reducedMotion = reducedMotion,
                modifier = Modifier.weight(1f)
            )

            Box(
                modifier = Modifier
                    .width(0.8.dp)
                    .fillMaxHeight(0.72f)
                    .background(WrappedLuxuryPalette.DividerHairline)
            )

            LuxuryJourneyStatCell(
                icon = Icons.Default.LocalFireDepartment,
                value = personal.habits.longestStreakDays,
                suffix = "d",
                label = "best streak",
                reducedMotion = reducedMotion,
                modifier = Modifier.weight(1f)
            )

            Box(
                modifier = Modifier
                    .width(0.8.dp)
                    .fillMaxHeight(0.72f)
                    .background(WrappedLuxuryPalette.DividerHairline)
            )

            LuxuryJourneyStatCell(
                icon = Icons.Default.Explore,
                value = personal.discoveryCount,
                suffix = "",
                label = "discoveries",
                reducedMotion = reducedMotion,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun LuxuryJourneyStatCell(
    icon: ImageVector,
    value: Int,
    suffix: String,
    label: String,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val animatedVal = rememberAnimatedInt(value, reducedMotion)
    Row(
        modifier = modifier.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Color(0xFF1F1D1A))
                .border(0.8.dp, WrappedLuxuryPalette.BorderGoldSubtle, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = WrappedLuxuryPalette.ChampagneGold,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                text = "$animatedVal$suffix",
                color = WrappedLuxuryPalette.IvoryWhite,
                fontFamily = WrappedDisplayFontFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 20.sp
            )
            Text(
                text = label,
                color = WrappedLuxuryPalette.MutedText,
                fontFamily = WrappedBodyFontFamily,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LuxuryTopSongsCard(
    songs: List<WrappedTopSong>,
    onOpenTop20: () -> Unit,
    onPlaySong: (WrappedTopSong) -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(WrappedLuxuryPalette.SurfacePrimary)
            .border(0.9.dp, WrappedLuxuryPalette.BorderWarmGrey, shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Your Top Songs",
                color = WrappedLuxuryPalette.IvoryWhite,
                fontFamily = WrappedDisplayFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp
            )
            Text(
                text = "See Top ${songs.size.coerceAtMost(20)} →",
                color = WrappedLuxuryPalette.ChampagneGold,
                fontFamily = WrappedBodyFontFamily,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenTop20)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("overview_top20_songs_btn")
            )
        }
        songs.take(3).forEachIndexed { idx, song ->
            if (idx > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.7.dp)
                        .background(WrappedLuxuryPalette.DividerHairline)
                )
            }
            val rankColor = if (song.rank == 1) WrappedLuxuryPalette.ChampagneGold else WrappedLuxuryPalette.WarmSilver
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onPlaySong(song) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${song.rank}",
                    color = rankColor,
                    fontFamily = WrappedDisplayFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    modifier = Modifier.width(26.dp)
                )
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(WrappedLuxuryPalette.BgElevated),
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
                            tint = WrappedLuxuryPalette.MutedText
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        color = WrappedLuxuryPalette.IvoryWhite,
                        fontFamily = WrappedBodyFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${song.artistName} • ${song.playCount} plays",
                        color = WrappedLuxuryPalette.MutedText,
                        fontFamily = WrappedBodyFontFamily,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play ${song.title}",
                    tint = WrappedLuxuryPalette.ChampagneGold
                )
            }
        }
    }
}

@Composable
private fun LuxuryTopArtistsCard(
    artists: List<WrappedTopArtist>,
    onOpenTop20: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(WrappedLuxuryPalette.SurfacePrimary)
            .border(0.9.dp, WrappedLuxuryPalette.BorderWarmGrey, shape)
            .clickable(onClick = onOpenTop20)
            .padding(18.dp)
            .testTag("overview_top20_artists_btn"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Your Top Artists",
                color = WrappedLuxuryPalette.IvoryWhite,
                fontFamily = WrappedDisplayFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp
            )
            Text(
                text = "See Top ${artists.size.coerceAtMost(20)} →",
                color = WrappedLuxuryPalette.ChampagneGold,
                fontFamily = WrappedBodyFontFamily,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            artists.take(3).forEach { artist ->
                val ringColor = when (artist.rank) {
                    1 -> WrappedLuxuryPalette.ChampagneGold
                    2 -> WrappedLuxuryPalette.WarmSilver
                    else -> WrappedLuxuryPalette.SoftGold
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(WrappedLuxuryPalette.SurfaceSecondary)
                            .border(1.2.dp, ringColor.copy(alpha = 0.65f), CircleShape),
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
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = WrappedLuxuryPalette.MutedText
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "#${artist.rank} ${artist.artistName}",
                        color = WrappedLuxuryPalette.IvoryWhite,
                        fontFamily = WrappedBodyFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun LuxuryDashboardSkeleton(reducedMotion: Boolean) {
    val inf = rememberInfiniteTransition(label = "luxury_skeleton")
    val alpha by inf.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
        label = "luxury_skel_alpha"
    )
    val effectiveAlpha = if (reducedMotion) 0.55f else alpha
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(238.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(WrappedLuxuryPalette.SurfacePrimary.copy(alpha = effectiveAlpha))
                .border(0.9.dp, WrappedLuxuryPalette.BorderWarmGrey, RoundedCornerShape(28.dp))
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(176.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(WrappedLuxuryPalette.SurfacePrimary.copy(alpha = effectiveAlpha))
                    .border(0.9.dp, WrappedLuxuryPalette.BorderWarmGrey, RoundedCornerShape(22.dp))
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(176.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(WrappedLuxuryPalette.SurfacePrimary.copy(alpha = effectiveAlpha))
                    .border(0.9.dp, WrappedLuxuryPalette.BorderWarmGrey, RoundedCornerShape(22.dp))
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(WrappedLuxuryPalette.SurfacePrimary.copy(alpha = effectiveAlpha))
                .border(0.9.dp, WrappedLuxuryPalette.BorderWarmGrey, RoundedCornerShape(24.dp))
        )
    }
}

@Composable
private fun LuxuryEmptyErrorPanel(
    errorMessage: String?,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(WrappedLuxuryPalette.SurfacePrimary)
                .border(0.9.dp, WrappedLuxuryPalette.BorderWarmGrey, RoundedCornerShape(24.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = errorMessage ?: "Unable to load Wrapped summary.",
                color = WrappedLuxuryPalette.IvoryWhite,
                fontFamily = WrappedBodyFontFamily,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onOpenHistory,
                colors = ButtonDefaults.buttonColors(
                    containerColor = WrappedLuxuryPalette.ChampagneGold,
                    contentColor = WrappedLuxuryPalette.BgPrimary
                ),
                shape = RoundedCornerShape(999.dp)
            ) {
                Text("Open Wrapped History", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun LuxuryGuestSignInReminderBanner(
    onSignInClick: () -> Unit,
    onDismissClick: () -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(WrappedLuxuryPalette.SurfaceSecondary)
            .border(0.9.dp, WrappedLuxuryPalette.BorderGoldSubtle, shape)
            .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)
            .testTag("wrapped_guest_signin_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "Save Your Listening History",
                color = WrappedLuxuryPalette.IvoryWhite,
                fontFamily = WrappedBodyFontFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "You've listened locally for 7+ days. Sign in to preserve & sync your Wrapped across devices.",
                color = WrappedLuxuryPalette.MutedText,
                fontFamily = WrappedBodyFontFamily,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }

        Button(
            onClick = onSignInClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = WrappedLuxuryPalette.ChampagneGold,
                contentColor = WrappedLuxuryPalette.BgPrimary
            ),
            shape = RoundedCornerShape(999.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.testTag("wrapped_guest_signin_btn")
        ) {
            Text(
                text = "Sign In",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        IconButton(
            onClick = onDismissClick,
            modifier = Modifier
                .size(48.dp)
                .testTag("wrapped_guest_signin_dismiss")
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Dismiss sign-in reminder",
                tint = WrappedLuxuryPalette.MutedText,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun resolveLuxurySyncStatusLine(
    recap: WrappedCombinedRecap,
    guestMigrationStatus: com.example.wrapped.GuestMigrationStatus,
    diagnostics: com.example.wrapped.WrappedDiagnosticsSummary?
): String? {
    return when (guestMigrationStatus) {
        is com.example.wrapped.GuestMigrationStatus.Migrating ->
            "Migrating ${guestMigrationStatus.totalEvents} guest listens to your account..."
        is com.example.wrapped.GuestMigrationStatus.Completed ->
            "Cloud Synced • ${guestMigrationStatus.migratedEvents} guest listens migrated"
        is com.example.wrapped.GuestMigrationStatus.Failed ->
            "Local Mode • Pending cloud migration will retry automatically"
        com.example.wrapped.GuestMigrationStatus.Idle -> when {
            com.example.wrapped.GuestDataMigrationManager.isGuestId(recap.personal.userId) ->
                "Local Guest Mode • Stored safely on this device"
            diagnostics != null && diagnostics.pendingRoomEvents > 0 ->
                "Offline Queue • ${diagnostics.pendingRoomEvents} listens awaiting sync"
            recap.isFromCloud -> "Cloud Synced • Up to date"
            else -> null
        }
    }
}

@Composable
private fun LuxurySyncStatusPill(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(WrappedLuxuryPalette.SurfacePrimary.copy(alpha = 0.88f))
            .border(0.8.dp, WrappedLuxuryPalette.BorderWarmGrey, RoundedCornerShape(999.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("wrapped_sync_status_pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(WrappedLuxuryPalette.ChampagneGold)
        )
        Text(
            text = text,
            color = WrappedLuxuryPalette.WarmSilver,
            fontFamily = WrappedBodyFontFamily,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LuxuryDeepInsightsCard(personal: PersonalWrappedData) {
    val hasRhythm = personal.habits.weekendListenMs + personal.habits.weekdayListenMs > 0L
    val hasMilestones = personal.mostCompletedSong != null ||
        personal.mostSkippedSong != null ||
        personal.mostReplayedArtist != null ||
        personal.consecutiveSessionsMax > 1
    val hasHeatmap = personal.dailyHeatmap.isNotEmpty()
    if (!hasRhythm && !hasMilestones && !hasHeatmap) return

    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(WrappedLuxuryPalette.SurfacePrimary)
            .border(0.9.dp, WrappedLuxuryPalette.BorderWarmGrey, shape)
            .padding(18.dp)
            .testTag("luxury_deep_insights_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Listening Habits & Highlights",
            color = WrappedLuxuryPalette.IvoryWhite,
            fontFamily = WrappedDisplayFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp
        )

        if (hasRhythm) {
            val wkndPct = personal.habits.weekendRatioPercent.roundToInt().coerceIn(0, 100)
            val wkdyPct = (100 - wkndPct).coerceIn(0, 100)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Weekdays $wkdyPct% (${WrappedShareManager.formatDurationPretty(personal.habits.weekdayListenMs)})",
                        color = WrappedLuxuryPalette.MutedText,
                        fontFamily = WrappedBodyFontFamily,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Weekends $wkndPct%",
                        color = WrappedLuxuryPalette.ChampagneGold,
                        fontFamily = WrappedBodyFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(WrappedLuxuryPalette.WarmSilver.copy(alpha = 0.16f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth((wkdyPct / 100f).coerceIn(0.04f, 0.96f))
                            .background(WrappedLuxuryPalette.ChampagneGold)
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (personal.consecutiveSessionsMax > 1) {
                LuxuryInsightRow(
                    label = "Back-to-Back Sessions",
                    value = "${personal.consecutiveSessionsMax} consecutive"
                )
            }
            personal.mostCompletedSong?.let { s ->
                LuxuryInsightRow(label = "Most Completed Song", value = s.title)
            }
            personal.mostReplayedArtist?.let { a ->
                LuxuryInsightRow(label = "Most Replayed Artist", value = a.artistName)
            }
            personal.mostSkippedSong?.let { s ->
                LuxuryInsightRow(label = "Most Skipped Song", value = "${s.title} (${s.skipCount})")
            }
        }

        if (hasHeatmap) {
            val recentDays = personal.dailyHeatmap.takeLast(14)
            val maxMs = (recentDays.maxOfOrNull { it.listenMs } ?: 1L).coerceAtLeast(1L)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Recent Daily Activity (${recentDays.size}d)",
                    color = WrappedLuxuryPalette.MutedText,
                    fontFamily = WrappedBodyFontFamily,
                    fontSize = 11.5.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("luxury_daily_heatmap_grid"),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    recentDays.forEach { day ->
                        val intensity = (day.listenMs.toFloat() / maxMs.toFloat()).coerceIn(0.18f, 1f)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(11.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(WrappedLuxuryPalette.ChampagneGold.copy(alpha = intensity))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LuxuryInsightRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = WrappedLuxuryPalette.MutedText,
            fontFamily = WrappedBodyFontFamily,
            fontSize = 12.5.sp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            color = WrappedLuxuryPalette.IvoryWhite,
            fontFamily = WrappedBodyFontFamily,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun rememberAnimatedInt(target: Int, reducedMotion: Boolean): Int {
    val anim = remember(target) { Animatable(if (reducedMotion) target.toFloat() else 0f) }
    LaunchedEffect(target, reducedMotion) {
        if (reducedMotion || target == 0) {
            anim.snapTo(target.toFloat())
        } else {
            anim.animateTo(
                targetValue = target.toFloat(),
                animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing)
            )
        }
    }
    return anim.value.roundToInt()
}
