package com.example.wrapped.ui

import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.Coil
import coil.request.ImageRequest
import com.example.data.Song
import com.example.player.PlaybackIntent
import com.example.player.PlaybackTrigger
import com.example.ui.MusicViewModel
import com.example.wrapped.WrappedGenreStat
import com.example.wrapped.WrappedPosterTheme
import com.example.wrapped.WrappedPosterType
import com.example.wrapped.WrappedTopArtist
import com.example.wrapped.WrappedTopSong
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private enum class StoryNavAxis {
    HORIZONTAL,
    VERTICAL
}

@Composable
fun WrappedStoryScreen(
    viewModel: MusicViewModel,
    onDismiss: () -> Unit,
    onOpenHistory: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onOpenAuth: () -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val coordinator = viewModel.wrappedCoordinator
    val wrappedViewModel = coordinator.wrappedViewModel

    val uiState by wrappedViewModel.uiState.collectAsStateWithLifecycle()
    val publicationStatus by wrappedViewModel.publicationStatus.collectAsStateWithLifecycle()
    LaunchedEffect(publicationStatus.isAnyWrappedAvailable) {
        if (!publicationStatus.isAnyWrappedAvailable) {
            wrappedViewModel.dismiss()
            onDismiss()
        }
    }
    val ambientColors by coordinator.heroAmbientColors.collectAsStateWithLifecycle()
    val showGuestSignInReminder by wrappedViewModel.shouldShowGuestSignInReminder.collectAsStateWithLifecycle()
    val guestMigrationStatus by wrappedViewModel.guestMigrationStatus.collectAsStateWithLifecycle()
    val diagnostics by wrappedViewModel.diagnostics.collectAsStateWithLifecycle()
    val currentPlaybackSong by viewModel.playbackManager.currentSong.collectAsStateWithLifecycle()
    val isPlaybackPlaying by viewModel.playbackManager.isPlaying.collectAsStateWithLifecycle()
    val playbackIntent by viewModel.playbackManager.playbackIntent.collectAsStateWithLifecycle()
    val playbackOriginContext by viewModel.playbackManager.playbackOriginContext.collectAsStateWithLifecycle()

    val activePlaybackPageKey = uiState.activePlaybackPageKey()

    LaunchedEffect(uiState.isMuted) {
        viewModel.playbackManager.setMuted(uiState.isMuted)
    }

    LaunchedEffect(activePlaybackPageKey) {
        coordinator.onActiveWrappedPageChanged(activePlaybackPageKey)
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.playbackManager.setMuted(false)
            coordinator.onActiveWrappedPageChanged(null)
        }
    }

    val reducedMotion = remember(context) {
        try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (_: Throwable) {
            false
        }
    }

    val recap = uiState.recap
    val slides: List<WrappedStorySlide> = remember(recap, uiState.scopeMode) {
        val current = recap ?: return@remember emptyList()
        if (uiState.scopeMode == "global") {
            buildGlobalSlides(current.global)
        } else {
            buildPersonalSlides(current.personal, current.global, current.personalVsGlobal)
        }
    }

    val safeIndex = uiState.currentSlideIndex.coerceIn(0, (slides.size - 1).coerceAtLeast(0))
    val currentSlide = slides.getOrNull(safeIndex)

    BackHandler {
        when {
            uiState.top20SheetMode != null -> wrappedViewModel.closeTop20Sheet()
            !uiState.showOverviewHub -> wrappedViewModel.openOverviewHub()
            else -> {
                wrappedViewModel.dismiss()
                onDismiss()
            }
        }
    }

    // 15-second interactive track preview countdown
    LaunchedEffect(uiState.activePreviewSong?.songId, uiState.previewSecondsRemaining, uiState.isMuted, playbackIntent) {
        if (uiState.activePreviewSong != null && uiState.previewSecondsRemaining > 0 && !uiState.isMuted && playbackIntent != PlaybackIntent.PAUSED) {
            delay(1000L)
            wrappedViewModel.decrementPreviewSecond()
        }
    }

    var lastPlayTapKey by remember { mutableStateOf<String?>(null) }
    var lastPlayTapElapsedMs by remember { mutableLongStateOf(0L) }

    val playWrappedTopSong: (WrappedTopSong) -> Unit = play@{ topSong ->
        val ownerPageKey = uiState.activePlaybackPageKey() ?: return@play
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        val personal = recap?.personal
        val fallbackYear = personal?.periodYear ?: recap?.global?.periodYear ?: 2026
        val playable = coordinator.buildPlayableSong(topSong, fallbackYear)
        if (!coordinator.hasPlayableAudio(playable)) {
            Toast.makeText(context, "Track unavailable for playback", Toast.LENGTH_SHORT).show()
        } else {
            val tapKey = "$ownerPageKey|${playable.id.ifBlank { playable.path }}"
            val nowElapsed = SystemClock.elapsedRealtime()
            if (tapKey == lastPlayTapKey &&
                nowElapsed - lastPlayTapElapsedMs < 250L &&
                playbackOriginContext.contextType == "wrapped" &&
                (isPlaybackPlaying || playbackIntent == PlaybackIntent.PLAY)
            ) {
                return@play
            }
            lastPlayTapKey = tapKey
            lastPlayTapElapsedMs = nowElapsed

            val sourceTopSongs = if (uiState.scopeMode == "global") {
                recap?.global?.topSongs.orEmpty()
            } else {
                personal?.topSongs.orEmpty()
            }
            val queue = if (sourceTopSongs.isNotEmpty()) {
                coordinator.buildPlayableSongs(sourceTopSongs, fallbackYear)
                    .filter { coordinator.hasPlayableAudio(it) }
            } else {
                emptyList()
            }
            val finalQueue = if (queue.any {
                    (playable.id.isNotBlank() && it.id == playable.id) ||
                        (playable.path.isNotBlank() && it.path == playable.path)
                }
            ) {
                queue
            } else {
                listOf(playable) + queue
            }
            wrappedViewModel.triggerTrackPreview(topSong, durationSec = 15)
            coordinator.markWrappedPlaybackOwner(ownerPageKey)
            onPlaySong(playable, finalQueue)
        }
    }

    val playWrappedGenre: (WrappedGenreStat) -> Unit = { genreStat ->
        val personal = recap?.personal
        val resolved = if (personal != null) {
            coordinator.resolveTopSongForGenre(genreStat, personal)
        } else {
            genreStat.topSong
        }
        if (resolved != null) {
            playWrappedTopSong(resolved)
        } else {
            Toast.makeText(context, "No playable track found for ${genreStat.genre}", Toast.LENGTH_SHORT).show()
        }
    }

    val playWrappedArtist: (WrappedTopArtist) -> Unit = { artist ->
        val personal = recap?.personal
        val resolved = if (personal != null) {
            coordinator.resolveTopSongForArtist(artist, personal)
        } else {
            null
        }
        if (resolved != null) {
            playWrappedTopSong(resolved)
        } else {
            Toast.makeText(context, "No playable track found for ${artist.artistName}", Toast.LENGTH_SHORT).show()
        }
    }

    val backdropConfig = remember(currentSlide, uiState.showOverviewHub, ambientColors) {
        if (uiState.showOverviewHub) {
            Triple(WrappedBackdropStyle.THERMAL_INTRO, ambientColors.first, ambientColors.second)
        } else {
            backdropConfigFor(currentSlide, ambientColors)
        }
    }

    val usesHorizontalDragGesture =
        (currentSlide is WrappedStorySlide.FoilPackSlide && !uiState.artistPackOpened) ||
            currentSlide is WrappedStorySlide.ArtistTradingCardsSlide

    val showNowPlayingTop = isPlaybackPlaying ||
        (currentPlaybackSong != null && playbackOriginContext.contextType == "wrapped") ||
        (uiState.activePreviewSong != null && uiState.previewSecondsRemaining > 0) ||
        currentSlide is WrappedStorySlide.InteractiveGenreLeaderboardSlide ||
        currentSlide is WrappedStorySlide.Top5SongsLeaderboard ||
        currentSlide is WrappedStorySlide.TopSongHeroSlide ||
        currentSlide is WrappedStorySlide.TopArtistsSummarySlide ||
        currentSlide is WrappedStorySlide.ArtistTradingCardsSlide ||
        currentSlide is WrappedStorySlide.TopGenreHeroSlide ||
        currentSlide is WrappedStorySlide.FirstSongSlide ||
        currentSlide is WrappedStorySlide.MostReplayedSlide

    val showShareBottomPill = recap != null &&
        currentSlide != null &&
        currentSlide !is WrappedStorySlide.PersonalEmpty &&
        currentSlide !is WrappedStorySlide.GlobalInsufficient &&
        currentSlide !is WrappedStorySlide.SharePosterStudioSlide &&
        currentSlide !is WrappedStorySlide.EndScreenHubSlide

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (uiState.showOverviewHub) WrappedPalette.BgDeep else WrappedPalette.StoryCharcoal)
            .testTag("wrapped_story_screen")
    ) {
        if (uiState.showOverviewHub) {
            WrappedLuxuryBackground(reducedMotion = reducedMotion)

            WrappedOverviewScreen(
                state = uiState,
                recap = recap,
                isLoading = uiState.isLoading,
                errorMessage = uiState.errorMessage,
                reducedMotion = reducedMotion,
                showGuestSignInReminder = showGuestSignInReminder,
                guestMigrationStatus = guestMigrationStatus,
                diagnostics = diagnostics,
                onSignInToSave = {
                    wrappedViewModel.dismiss()
                    onDismiss()
                    onOpenAuth()
                },
                onDismissGuestReminder = { wrappedViewModel.dismissGuestSignInReminder() },
                onStartStories = { requestedScope ->
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    wrappedViewModel.startStoryFromSlide(0, requestedScope)
                },
                onOpenTop20 = { mode -> wrappedViewModel.openTop20Sheet(mode) },
                onOpenHistory = {
                    wrappedViewModel.dismiss()
                    onDismiss()
                    onOpenHistory()
                },
                onPlaySong = playWrappedTopSong,
                onClose = {
                    wrappedViewModel.dismiss()
                    onDismiss()
                }
            )
        } else {
            WrappedAnimatedBackground(
                style = backdropConfig.first,
                primaryAccent = backdropConfig.second,
                secondaryAccent = backdropConfig.third,
                reducedMotion = reducedMotion,
                variationIndex = safeIndex
            )
            val gestureScope = rememberCoroutineScope()
            val progressAnim = remember { Animatable(0f) }
            val dragXAnim = remember { Animatable(0f) }
            val dragYAnim = remember { Animatable(0f) }
            var activeDragSlideIndex by remember { mutableIntStateOf(safeIndex) }
            var isDraggingStory by remember { mutableStateOf(false) }
            var lastNavAxis by remember { mutableStateOf(StoryNavAxis.HORIZONTAL) }
            val stageSizePx = remember { mutableStateOf(IntSize.Zero) }
            var pausedByStaticSlide by remember(safeIndex) { mutableStateOf(false) }

            val holdScale by animateFloatAsState(
                targetValue = if (uiState.isHoldingPause && !reducedMotion) 0.986f else 1f,
                animationSpec = WrappedMotion.tactilePressSpring(),
                label = "story_hold_scale"
            )
            val chromeAlpha by animateFloatAsState(
                targetValue = if (uiState.isHoldingPause) 0.28f else 1f,
                animationSpec = tween(durationMillis = 180),
                label = "story_hold_chrome_alpha"
            )

            DisposableEffect(Unit) {
                onDispose {
                    wrappedViewModel.setHoldingPause(false)
                }
            }

            // Reset progress bar cleanly only when slide changes
            LaunchedEffect(safeIndex, slides.size) {
                progressAnim.snapTo(0f)
                if (!isDraggingStory) {
                    dragXAnim.snapTo(0f)
                    dragYAnim.snapTo(0f)
                    activeDragSlideIndex = safeIndex
                }
            }

            // Prefetch artwork of the upcoming slide cleanly
            LaunchedEffect(safeIndex, slides) {
                val nextUrl = nextArtworkUrlFor(slides, safeIndex + 1)
                if (!nextUrl.isNullOrBlank()) {
                    val req = ImageRequest.Builder(context)
                        .data(nextUrl)
                        .size(512, 512)
                        .build()
                    Coil.imageLoader(context).enqueue(req)
                }
            }

            // Auto-advance timer with genuine pause-in-place and resume support
            val isStaticInteractiveSlide = isInteractivePauseSlide(currentSlide, uiState)
            val isPausedByHoldOrSheet = uiState.isHoldingPause || uiState.top20SheetMode != null

            LaunchedEffect(
                safeIndex,
                slides.size,
                reducedMotion,
                uiState.isLoading,
                isStaticInteractiveSlide,
                isPausedByHoldOrSheet
            ) {
                if (slides.isEmpty() || uiState.isLoading) return@LaunchedEffect
                if (reducedMotion || isStaticInteractiveSlide) {
                    pausedByStaticSlide = isStaticInteractiveSlide
                    progressAnim.snapTo(1f)
                    return@LaunchedEffect
                }
                if (pausedByStaticSlide) {
                    pausedByStaticSlide = false
                    progressAnim.snapTo(0f)
                }
                if (isPausedByHoldOrSheet) {
                    return@LaunchedEffect
                }
                val slideDurationMs = when (val slide = currentSlide) {
                    is WrappedStorySlide.TopSongHeroSlide -> when {
                        slide.personal.topSongs.size >= 3 -> 13500
                        slide.personal.topSongs.size == 2 -> 9500
                        else -> 7000
                    }
                    else -> 7000
                }
                val remainingFraction = (1f - progressAnim.value).coerceIn(0f, 1f)
                if (remainingFraction <= 0.001f) {
                    if (safeIndex < slides.lastIndex) {
                        lastNavAxis = StoryNavAxis.HORIZONTAL
                        wrappedViewModel.nextSlide(slides.size)
                    }
                    return@LaunchedEffect
                }
                val remainingMs = (slideDurationMs * remainingFraction).roundToInt().coerceAtLeast(1)
                progressAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = remainingMs, easing = LinearEasing)
                )
                if (safeIndex < slides.lastIndex) {
                    lastNavAxis = StoryNavAxis.HORIZONTAL
                    wrappedViewModel.nextSlide(slides.size)
                }
            }

            val latestSlides by rememberUpdatedState(slides)
            val latestSafeIndex by rememberUpdatedState(safeIndex)
            val latestUsesHorizontalDrag by rememberUpdatedState(usesHorizontalDragGesture)
            val latestIsLoading by rememberUpdatedState(uiState.isLoading)
            val latestHasSheetOpen by rememberUpdatedState(uiState.top20SheetMode != null)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Full-screen Story Top Bar: Left Back Circle, Center Glass Music Emblem / Now Playing Pill, Right Sound & Close
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = chromeAlpha }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { wrappedViewModel.openOverviewHub() },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("wrapped_story_back_to_hub")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(WrappedPalette.StoryControlSurface)
                                .border(0.6.dp, WrappedPalette.StoryControlBorder, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Wrapped Hub",
                                tint = WrappedPalette.PureWhite,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (showNowPlayingTop) {
                            WrappedNowPlayingPill(
                                currentSong = currentPlaybackSong,
                                previewTrack = uiState.activePreviewSong,
                                previewSecondsRemaining = uiState.previewSecondsRemaining,
                                isPlaying = isPlaybackPlaying,
                                isMuted = uiState.isMuted,
                                reducedMotion = reducedMotion,
                                isPausedIntent = playbackIntent == PlaybackIntent.PAUSED,
                                onToggleMute = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    if (currentPlaybackSong != null) {
                                        if (isPlaybackPlaying || playbackIntent == PlaybackIntent.PLAY) {
                                            viewModel.playbackManager.pause(
                                                trigger = PlaybackTrigger.USER_PAUSE,
                                                manually = true
                                            )
                                        } else {
                                            if (uiState.isMuted) {
                                                wrappedViewModel.toggleMute()
                                            }
                                            viewModel.playbackManager.play(
                                                trigger = PlaybackTrigger.USER_RESUME
                                            )
                                        }
                                    } else {
                                        wrappedViewModel.toggleMute()
                                    }
                                }
                            )
                        } else {
                            WrappedBrandLogoMark()
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                wrappedViewModel.toggleMute()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("wrapped_story_sound_btn")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(WrappedPalette.StoryControlSurface)
                                    .border(0.6.dp, WrappedPalette.StoryControlBorder, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (uiState.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = if (uiState.isMuted) "Unmute audio" else "Mute audio",
                                    tint = WrappedPalette.PureWhite,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                wrappedViewModel.dismiss()
                                onDismiss()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("wrapped_story_close")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(WrappedPalette.StoryControlSurface)
                                    .border(0.6.dp, WrappedPalette.StoryControlBorder, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Exit Wrapped",
                                    tint = WrappedPalette.PureWhite,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Unified Story Content Stage:
                // Single-pass pointer handler supporting Left/Right/Up/Down swipes with velocity + live drag follow,
                // press-and-hold pause with tactile visual feedback, and tap left/right navigation without interfering with child controls.
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onSizeChanged { stageSizePx.value = it }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = true)
                                val downTimeMs = SystemClock.uptimeMillis()
                                var holdActivated = false
                                var dragAxis: StoryNavAxis? = null
                                var totalDx = 0f
                                var totalDy = 0f
                                var abortedByChild = false
                                var didTap = false
                                var tapX = down.position.x
                                var navigated = false
                                val velocityTracker = VelocityTracker()
                                velocityTracker.addPosition(down.uptimeMillis, down.position)
                                val touchSlop = viewConfiguration.touchSlop
                                val holdTimeoutMs = 170L

                                try {
                                    while (true) {
                                        val event = if (!holdActivated && dragAxis == null) {
                                            val elapsed = SystemClock.uptimeMillis() - downTimeMs
                                            val remaining = (holdTimeoutMs - elapsed).coerceAtLeast(1L)
                                            withTimeoutOrNull(remaining) {
                                                awaitPointerEvent(PointerEventPass.Main)
                                            } ?: run {
                                                if (!latestIsLoading && !latestHasSheetOpen && latestSlides.isNotEmpty()) {
                                                    holdActivated = true
                                                    wrappedViewModel.setHoldingPause(true)
                                                }
                                                continue
                                            }
                                        } else {
                                            awaitPointerEvent(PointerEventPass.Main)
                                        }

                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                            ?: break

                                        if (!change.pressed) {
                                            if (dragAxis == null && !holdActivated && !change.isConsumed && !abortedByChild) {
                                                didTap = true
                                                tapX = change.position.x
                                            }
                                            break
                                        }

                                        if (dragAxis == null) {
                                            if (change.isConsumed) {
                                                abortedByChild = true
                                                if (holdActivated) {
                                                    holdActivated = false
                                                    wrappedViewModel.setHoldingPause(false)
                                                }
                                                break
                                            }
                                            val delta = change.positionChange()
                                            totalDx += delta.x
                                            totalDy += delta.y
                                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                                            if (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop) {
                                                if (latestIsLoading || latestHasSheetOpen || latestSlides.isEmpty()) {
                                                    abortedByChild = true
                                                    break
                                                }
                                                if (abs(totalDx) >= abs(totalDy)) {
                                                    if (latestUsesHorizontalDrag) {
                                                        abortedByChild = true
                                                        if (holdActivated) {
                                                            holdActivated = false
                                                            wrappedViewModel.setHoldingPause(false)
                                                        }
                                                        break
                                                    }
                                                    dragAxis = StoryNavAxis.HORIZONTAL
                                                } else {
                                                    dragAxis = StoryNavAxis.VERTICAL
                                                }
                                                if (holdActivated) {
                                                    holdActivated = false
                                                    wrappedViewModel.setHoldingPause(false)
                                                }
                                                activeDragSlideIndex = latestSafeIndex
                                                isDraggingStory = true
                                            }
                                        } else {
                                            change.consume()
                                            val delta = change.positionChange()
                                            totalDx += delta.x
                                            totalDy += delta.y
                                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                                            val atStart = latestSafeIndex == 0
                                            val atEnd = latestSafeIndex >= latestSlides.lastIndex
                                            if (dragAxis == StoryNavAxis.HORIZONTAL) {
                                                val resistance = when {
                                                    atStart && totalDx > 0f -> 0.28f
                                                    atEnd && totalDx < 0f -> 0.36f
                                                    else -> 0.58f
                                                }
                                                val targetX = (totalDx * resistance).coerceIn(-360f, 360f)
                                                gestureScope.launch { dragXAnim.snapTo(targetX) }
                                            } else {
                                                val resistance = when {
                                                    atStart && totalDy > 0f -> 0.25f
                                                    atEnd && totalDy < 0f -> 0.34f
                                                    else -> 0.50f
                                                }
                                                val targetY = (totalDy * resistance).coerceIn(-320f, 320f)
                                                gestureScope.launch { dragYAnim.snapTo(targetY) }
                                            }
                                        }
                                    }

                                    val currentSlideList = latestSlides
                                    if (!latestIsLoading && !latestHasSheetOpen && currentSlideList.isNotEmpty()) {
                                        if (didTap) {
                                            lastNavAxis = StoryNavAxis.HORIZONTAL
                                            val stageW = stageSizePx.value.width.toFloat().coerceAtLeast(size.width.toFloat())
                                            if (tapX < stageW * 0.30f) {
                                                wrappedViewModel.previousSlide()
                                            } else {
                                                wrappedViewModel.nextSlide(currentSlideList.size)
                                            }
                                            navigated = true
                                        } else if (dragAxis != null) {
                                            val velocity = velocityTracker.calculateVelocity()
                                            val stageW = stageSizePx.value.width.toFloat().coerceAtLeast(size.width.toFloat())
                                            val stageH = stageSizePx.value.height.toFloat().coerceAtLeast(size.height.toFloat())

                                            val goNext: Boolean
                                            val goPrev: Boolean
                                            if (dragAxis == StoryNavAxis.HORIZONTAL) {
                                                val distThreshold = (stageW * 0.18f).coerceIn(90f, 220f)
                                                val velThreshold = 680f
                                                goNext = (totalDx < -distThreshold && velocity.x <= 250f) ||
                                                    (velocity.x < -velThreshold && totalDx < -24f)
                                                goPrev = (totalDx > distThreshold && velocity.x >= -250f) ||
                                                    (velocity.x > velThreshold && totalDx > 24f)
                                            } else {
                                                val distThreshold = (stageH * 0.14f).coerceIn(95f, 220f)
                                                val velThreshold = 680f
                                                goNext = (totalDy < -distThreshold && velocity.y <= 250f) ||
                                                    (velocity.y < -velThreshold && totalDy < -24f)
                                                goPrev = (totalDy > distThreshold && velocity.y >= -250f) ||
                                                    (velocity.y > velThreshold && totalDy > 24f)
                                            }

                                            if (goNext) {
                                                lastNavAxis = dragAxis
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                wrappedViewModel.nextSlide(currentSlideList.size)
                                                navigated = true
                                            } else if (goPrev) {
                                                lastNavAxis = dragAxis
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                wrappedViewModel.previousSlide()
                                                navigated = true
                                            }
                                        }
                                    }
                                } finally {
                                    isDraggingStory = false
                                    if (holdActivated) {
                                        wrappedViewModel.setHoldingPause(false)
                                    }
                                    if (!navigated && dragAxis != null) {
                                        gestureScope.launch {
                                            dragXAnim.animateTo(0f, WrappedMotion.storyGestureReturnSpring())
                                        }
                                        gestureScope.launch {
                                            dragYAnim.animateTo(0f, WrappedMotion.storyGestureReturnSpring())
                                        }
                                    }
                                }
                            }
                        }
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (uiState.isLoading && currentSlide == null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = WrappedPalette.LimeElectric, strokeWidth = 2.5.dp)
                            Text(
                                text = "Crafting your Glass Music story...",
                                style = WrappedTypography.body,
                                color = WrappedPalette.MutedSilver
                            )
                        }
                    } else if (currentSlide != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 560.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = safeIndex,
                                contentKey = { idx ->
                                    "${uiState.scopeMode}_${recap?.personal?.periodKey}_$idx"
                                },
                                transitionSpec = {
                                    val spec = if (reducedMotion) {
                                        fadeIn(tween(120)) togetherWith fadeOut(tween(120))
                                    } else {
                                        val dir = if (targetState >= initialState) 1 else -1
                                        if (lastNavAxis == StoryNavAxis.VERTICAL) {
                                            (fadeIn(WrappedMotion.storyFadeInTween()) +
                                                scaleIn(
                                                    initialScale = 0.945f,
                                                    animationSpec = WrappedMotion.storyScaleSpring()
                                                ) +
                                                slideInVertically(WrappedMotion.storySlideSpring()) { fullHeight ->
                                                    dir * (fullHeight * 0.24f).roundToInt()
                                                }) togetherWith
                                                (fadeOut(WrappedMotion.storyFadeOutTween()) +
                                                    scaleOut(
                                                        targetScale = 0.955f,
                                                        animationSpec = WrappedMotion.storyScaleSpring()
                                                    ) +
                                                    slideOutVertically(
                                                        tween(220, easing = WrappedMotion.LiquidEase)
                                                    ) { fullHeight ->
                                                        -dir * (fullHeight * 0.22f).roundToInt()
                                                    })
                                        } else {
                                            (fadeIn(WrappedMotion.storyFadeInTween()) +
                                                scaleIn(
                                                    initialScale = 0.945f,
                                                    animationSpec = WrappedMotion.storyScaleSpring()
                                                ) +
                                                slideInHorizontally(WrappedMotion.storySlideSpring()) { fullWidth ->
                                                    dir * (fullWidth * 0.30f).roundToInt()
                                                }) togetherWith
                                                (fadeOut(WrappedMotion.storyFadeOutTween()) +
                                                    scaleOut(
                                                        targetScale = 0.955f,
                                                        animationSpec = WrappedMotion.storyScaleSpring()
                                                    ) +
                                                    slideOutHorizontally(
                                                        tween(220, easing = WrappedMotion.LiquidEase)
                                                    ) { fullWidth ->
                                                        -dir * (fullWidth * 0.28f).roundToInt()
                                                    })
                                        }
                                    }
                                    spec.using(SizeTransform(clip = false))
                                },
                                label = "wrapped_slide_transition"
                            ) { slideIdx ->
                                val slideTarget = slides.getOrNull(slideIdx) ?: return@AnimatedContent
                                val isActiveTarget = slideIdx == safeIndex
                                val frozenDragX = remember(slideIdx, uiState.scopeMode, recap?.personal?.periodKey) {
                                    mutableFloatStateOf(0f)
                                }
                                val frozenDragY = remember(slideIdx, uiState.scopeMode, recap?.personal?.periodKey) {
                                    mutableFloatStateOf(0f)
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val liveX = if (isActiveTarget) {
                                                if (activeDragSlideIndex == safeIndex) {
                                                    val v = dragXAnim.value
                                                    frozenDragX.floatValue = v
                                                    v
                                                } else {
                                                    frozenDragX.floatValue = 0f
                                                    0f
                                                }
                                            } else {
                                                frozenDragX.floatValue
                                            }
                                            val liveY = if (isActiveTarget) {
                                                if (activeDragSlideIndex == safeIndex) {
                                                    val v = dragYAnim.value
                                                    frozenDragY.floatValue = v
                                                    v
                                                } else {
                                                    frozenDragY.floatValue = 0f
                                                    0f
                                                }
                                            } else {
                                                frozenDragY.floatValue
                                            }
                                            val w = size.width.coerceAtLeast(1f)
                                            val h = size.height.coerceAtLeast(1f)
                                            val dragFrac = max(abs(liveX) / w, abs(liveY) / h).coerceIn(0f, 1f)
                                            translationX = liveX
                                            translationY = liveY
                                            val s = (1f - dragFrac * 0.045f) * (if (isActiveTarget) holdScale else 1f)
                                            scaleX = s
                                            scaleY = s
                                            alpha = (1f - dragFrac * 0.16f).coerceIn(0.76f, 1f)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    WrappedStorySlideContent(
                                        slide = slideTarget,
                                        state = uiState,
                                        reducedMotion = reducedMotion,
                                        onSelectGenre = { genre -> wrappedViewModel.selectGenre(genre) },
                                        onRipOpenPack = {
                                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                            wrappedViewModel.ripOpenArtistPack()
                                        },
                                        onProceedToArtistCards = {
                                            lastNavAxis = StoryNavAxis.HORIZONTAL
                                            wrappedViewModel.nextSlide(slides.size)
                                        },
                                        onToggleArtistFlip = { rank ->
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            wrappedViewModel.toggleArtistCardFlip(rank)
                                        },
                                        onOpenTop20 = { mode -> wrappedViewModel.openTop20Sheet(mode) },
                                        onSelectThemeIndex = { idx -> wrappedViewModel.setPosterThemeIndex(idx) },
                                        onSelectPosterType = { pType -> wrappedViewModel.setPosterType(pType) },
                                        onSharePoster = { pType, pTheme ->
                                            coordinator.sharePoster(pType, pTheme) { _, msg ->
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        onPlayTopSong = playWrappedTopSong,
                                        onPlayGenre = playWrappedGenre,
                                        onPlayArtist = playWrappedArtist,
                                        onReplay = {
                                            lastNavAxis = StoryNavAxis.HORIZONTAL
                                            wrappedViewModel.replayWrapped()
                                        },
                                        onOpenOverview = { wrappedViewModel.openOverviewHub() },
                                        onOpenHistory = {
                                            wrappedViewModel.dismiss()
                                            onDismiss()
                                            onOpenHistory()
                                        },
                                        onClose = {
                                            wrappedViewModel.dismiss()
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Footer: Calm frosted Next / Prev circles flanking clean crisp "Share this story" pill + sleek progress track
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = chromeAlpha },
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (safeIndex >= slides.lastIndex) "Done" else "Next",
                                style = WrappedTypography.micro,
                                color = WrappedPalette.PureWhite.copy(alpha = 0.88f),
                                fontWeight = FontWeight.Medium
                            )
                            IconButton(
                                onClick = {
                                    if (slides.isNotEmpty()) {
                                        lastNavAxis = StoryNavAxis.HORIZONTAL
                                        wrappedViewModel.nextSlide(slides.size)
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("wrapped_next_slide_btn")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(WrappedPalette.StoryControlSurface)
                                        .border(0.6.dp, WrappedPalette.StoryControlBorder, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (safeIndex >= slides.lastIndex) Icons.Default.Check else Icons.Default.ArrowDownward,
                                        contentDescription = if (safeIndex >= slides.lastIndex) "Finish story" else "Next slide",
                                        tint = WrappedPalette.PureWhite,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }

                        if (showShareBottomPill) {
                            val activeTheme = WrappedPosterTheme.entries[
                                uiState.posterThemeIndex.coerceIn(0, WrappedPosterTheme.entries.lastIndex)
                            ]
                            val shareType = when (currentSlide) {
                                is WrappedStorySlide.TopSongHeroSlide,
                                is WrappedStorySlide.Top5SongsLeaderboard,
                                is WrappedStorySlide.MostReplayedSlide -> WrappedPosterType.TOP_SONGS
                                is WrappedStorySlide.ArtistEraIntroSlide,
                                is WrappedStorySlide.ArtistTradingCardsSlide,
                                is WrappedStorySlide.TopArtistsSummarySlide,
                                is WrappedStorySlide.ArtistLoyaltySlide -> WrappedPosterType.TOP_ARTISTS
                                is WrappedStorySlide.MusicPersonalitySlide,
                                is WrappedStorySlide.ListeningChemistrySlide -> WrappedPosterType.PERSONALITY
                                is WrappedStorySlide.PersonalVsGlobalCompareSlide -> WrappedPosterType.PERSONAL_VS_GLOBAL
                                else -> uiState.posterType
                            }
                            Button(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    coordinator.sharePoster(shareType, activeTheme) { _, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = WrappedPalette.PureWhite,
                                    contentColor = WrappedPalette.StoryCharcoal
                                ),
                                shape = RoundedCornerShape(999.dp),
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("wrapped_story_share_btn")
                            ) {
                                Text(
                                    text = "Share this story",
                                    style = WrappedTypography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Text(
                                text = when {
                                    uiState.isHoldingPause -> "Paused"
                                    slides.isNotEmpty() -> "${safeIndex + 1} / ${slides.size}"
                                    else -> ""
                                },
                                style = WrappedTypography.caption,
                                color = if (uiState.isHoldingPause) WrappedPalette.SpectralChartreuse else WrappedPalette.MutedSilver,
                                modifier = Modifier.padding(bottom = 14.dp)
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (safeIndex == 0) "Hub" else "Prev",
                                style = WrappedTypography.micro,
                                color = WrappedPalette.MutedSilver.copy(alpha = 0.9f),
                                fontWeight = FontWeight.Medium
                            )
                            IconButton(
                                onClick = {
                                    lastNavAxis = StoryNavAxis.HORIZONTAL
                                    wrappedViewModel.previousSlide()
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("wrapped_prev_slide_btn")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(WrappedPalette.StoryControlSurface.copy(alpha = 0.68f))
                                        .border(0.6.dp, WrappedPalette.BorderSoft, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowUpward,
                                        contentDescription = if (safeIndex == 0) "Back to Hub" else "Previous slide",
                                        tint = WrappedPalette.PureWhite.copy(alpha = 0.80f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    WrappedStoryProgressBar(
                        slideCount = slides.size,
                        currentIndex = safeIndex,
                        currentProgress = progressAnim.value
                    )
                }
            }

            AnimatedVisibility(
                visible = uiState.isHoldingPause,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 64.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(WrappedPalette.StoryControlSurface)
                        .border(0.6.dp, WrappedPalette.SpectralChartreuse.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Paused",
                        style = WrappedTypography.micro,
                        color = WrappedPalette.SpectralChartreuse,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Scrollable Expandable Top 20 Bottom Sheet (Songs or Artists)
        val activeSheetMode = uiState.top20SheetMode
        val activePersonal = recap?.personal
        if (activeSheetMode != null && activePersonal != null) {
            WrappedTop20BottomSheet(
                mode = activeSheetMode,
                topSongs = activePersonal.topSongs,
                topArtists = activePersonal.topArtists,
                expandedRank = uiState.expandedSheetRank,
                onToggleExpand = { rank -> wrappedViewModel.toggleExpandedSheetRank(rank) },
                onPlaySong = playWrappedTopSong,
                onDismiss = { wrappedViewModel.closeTop20Sheet() }
            )
        }
    }
}
