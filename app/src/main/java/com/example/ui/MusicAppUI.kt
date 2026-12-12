@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.ClipData
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.data.AudioSourceResolver
import com.example.ui.auth.AuthSheet
import com.example.ui.auth.UserProfileSheet
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asComposeRenderEffect
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.IntOffset
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.LyricsUiState
import com.example.data.PlaylistEntity
import com.example.data.Song
import com.example.player.MusicService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import java.io.File
import java.util.*
import androidx.compose.ui.composed
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// --- Premium Liquid Glass System ---

val LocalAmbientAccentColor = compositionLocalOf { Color(0xFF7C3AED) }

private val blurEffectCache = java.util.concurrent.ConcurrentHashMap<Float, androidx.compose.ui.graphics.RenderEffect>()
private val dominantGradientCache = android.util.LruCache<Int, Triple<Color, Color, Color>>(128)
private val revealedEntranceKeys = android.util.LruCache<String, Boolean>(512)

/**
 * Premium 3D Liquid Glass Container composable with subtle top-edge inner white refraction border.
 */
@Composable
fun GlassContainer(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    borderWidth: Dp = 0.75.dp,
    alpha: Float = 0.08f,
    level: GlassLevel = GlassLevel.PRIMARY,
    tintColor: Color = Color.White,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.liquidGlass(
            cornerRadius = cornerRadius,
            borderWidth = borderWidth,
            alpha = alpha,
            level = level,
            tintColor = tintColor
        ),
        content = content
    )
}

/**
 * Apple-inspired subtle scale and spring press feedback for interactive controls
 */
fun Modifier.pressScaleEffect(
    pressedScale: Float = 0.985f,
    pressedAlpha: Float = 0.96f
): Modifier = composed {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = if (isPressed) GestureSprings.TactilePressIn else GestureSprings.TactilePressOut,
        label = "press_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (isPressed) pressedAlpha else 1f,
        animationSpec = if (isPressed) {
            spring(dampingRatio = 0.92f, stiffness = 750f)
        } else {
            spring(dampingRatio = 0.90f, stiffness = 480f)
        },
        label = "press_alpha"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            this.alpha = alpha
        }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    waitForUpOrCancellation()
                    isPressed = false
                }
            }
        }
}

/**
 * Subtle staggered entrance animation for list items and grid cards.
 * Performance-optimized with GPU-friendly translation & alpha transforms.
 */
fun Modifier.staggeredEntranceEffect(
    index: Int = 0,
    baseDelayMs: Int = 0,
    offsetY: Dp = 14.dp,
    key: Any? = null
): Modifier = composed {
    val triggerKey = remember(key, index) { (key ?: "stagger_anim_$index").toString() }
    val alreadyRevealed = remember(triggerKey) { revealedEntranceKeys.get(triggerKey) == true }
    if (alreadyRevealed) {
        return@composed this
    }

    var hasEnteredViewport by remember(triggerKey) { mutableStateOf(false) }

    val animAlpha = remember(triggerKey) { Animatable(0f) }
    val animTranslationY = remember(triggerKey) { Animatable(offsetY.value) }
    val animScale = remember(triggerKey) { Animatable(0.985f) }

    LaunchedEffect(triggerKey, hasEnteredViewport) {
        if (!hasEnteredViewport) return@LaunchedEffect
        revealedEntranceKeys.put(triggerKey, true)

        animAlpha.snapTo(0f)
        animTranslationY.snapTo(offsetY.value)
        animScale.snapTo(0.985f)

        launch {
            animAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
            )
        }
        launch {
            animTranslationY.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
            )
        }
        launch {
            animScale.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
            )
        }
    }

    this
        .onPlaced {
            if (!hasEnteredViewport) {
                hasEnteredViewport = true
            }
        }
        .graphicsLayer {
            this.alpha = animAlpha.value
            this.translationY = animTranslationY.value
            this.scaleX = animScale.value
            this.scaleY = animScale.value
        }
}

// --- Custom Blur Modifier for Glass Backdrop ---
fun Modifier.dynamicBlur(radius: Float = 30f): Modifier = this.then(
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val effect = blurEffectCache[radius] ?: try {
            android.graphics.RenderEffect.createBlurEffect(
                radius, radius, android.graphics.Shader.TileMode.CLAMP
            ).asComposeRenderEffect().also { created ->
                blurEffectCache.putIfAbsent(radius, created)
            }
        } catch (e: Exception) {
            null
        }
        if (effect != null) {
            Modifier.graphicsLayer {
                renderEffect = effect
            }
        } else {
            Modifier
        }
    } else {
        Modifier
    }
)

// --- Custom Dominant Color Gradient Hook ---
data class DynamicGradientColors(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color
)

@Composable
fun rememberDominantGradient(
    artworkBytes: ByteArray?,
    fallbackColor: Color = Color(0xFF0F172A)
): Brush {
    var primaryColor by remember { mutableStateOf(fallbackColor) }
    var secondaryColor by remember { mutableStateOf(Color(0xFF1E293B)) }
    var tertiaryColor by remember { mutableStateOf(Color(0xFF020617)) }

    LaunchedEffect(artworkBytes) {
        if (artworkBytes != null) {
            val cacheKey = artworkBytes.size xor (artworkBytes.firstOrNull()?.toInt() ?: 0) xor ((artworkBytes.lastOrNull()?.toInt() ?: 0) shl 8)
            val cached = dominantGradientCache.get(cacheKey)
            if (cached != null) {
                primaryColor = cached.first
                secondaryColor = cached.second
                tertiaryColor = cached.third
                return@LaunchedEffect
            }

            withContext(Dispatchers.Default) {
                try {
                    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(artworkBytes, 0, artworkBytes.size, boundsOpts)
                    var sampleSize = 1
                    val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                    while (maxDim / (sampleSize * 2) >= 64) {
                        sampleSize *= 2
                    }
                    val decodeOpts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    val bitmap = BitmapFactory.decodeByteArray(artworkBytes, 0, artworkBytes.size, decodeOpts)
                    if (bitmap != null) {
                        // Color Bucket Clustering
                        val scaled = Bitmap.createScaledBitmap(bitmap, 32, 32, false)
                        val buckets = HashMap<Int, Int>()
                        
                        for (y in 0 until 32) {
                            for (x in 0 until 32) {
                                val pixel = scaled.getPixel(x, y)
                                val alpha = android.graphics.Color.alpha(pixel)
                                if (alpha < 150) continue
                                
                                val r = android.graphics.Color.red(pixel)
                                val g = android.graphics.Color.green(pixel)
                                val b = android.graphics.Color.blue(pixel)
                                
                                val bucketR = (r / 20) * 20
                                val bucketG = (g / 20) * 20
                                val bucketB = (b / 20) * 20
                                val key = (bucketR shl 16) or (bucketG shl 8) or bucketB
                                
                                buckets[key] = (buckets[key] ?: 0) + 1
                            }
                        }
                        
                        val sortedBuckets = buckets.entries.sortedByDescending { it.value }
                        
                        fun colorDistance(c1: Int, c2: Int): Double {
                            val r1 = (c1 shr 16) and 0xFF
                            val g1 = (c1 shr 8) and 0xFF
                            val b1 = c1 and 0xFF
                            val r2 = (c2 shr 16) and 0xFF
                            val g2 = (c2 shr 8) and 0xFF
                            val b2 = c2 and 0xFF
                            val dr = (r1 - r2).toDouble()
                            val dg = (g1 - g2).toDouble()
                            val db = (b1 - b2).toDouble()
                            return Math.sqrt(dr * dr + dg * dg + db * db)
                        }
                        
                        val dominantKey = sortedBuckets.firstOrNull()?.key ?: 0x0F172A
                        val domColor = Color(
                            ((dominantKey shr 16) and 0xFF),
                            ((dominantKey shr 8) and 0xFF),
                            (dominantKey and 0xFF)
                        )
                        
                        var secondaryKey = 0x1E293B
                        for (entry in sortedBuckets.drop(1)) {
                            if (colorDistance(entry.key, dominantKey) > 60.0) {
                                secondaryKey = entry.key
                                break
                            }
                        }
                        val secColor = Color(
                            ((secondaryKey shr 16) and 0xFF),
                            ((secondaryKey shr 8) and 0xFF),
                            (secondaryKey and 0xFF)
                        )
                        
                        var tertiaryKey = 0x0F172A
                        for (entry in sortedBuckets.drop(1)) {
                            if (entry.key != secondaryKey && 
                                colorDistance(entry.key, dominantKey) > 50.0 && 
                                colorDistance(entry.key, secondaryKey) > 50.0) {
                                tertiaryKey = entry.key
                                break
                            }
                        }
                        if (tertiaryKey == 0x0F172A && sortedBuckets.size > 2) {
                            tertiaryKey = sortedBuckets.getOrNull(2)?.key ?: 0x0F172A
                        }
                        val tertColor = Color(
                            ((tertiaryKey shr 16) and 0xFF),
                            ((tertiaryKey shr 8) and 0xFF),
                            (tertiaryKey and 0xFF)
                        )
                        
                        scaled.recycle()
                        bitmap.recycle()
                        
                        val result = Triple(domColor, secColor, tertColor)
                        dominantGradientCache.put(cacheKey, result)
                        primaryColor = domColor
                        secondaryColor = secColor
                        tertiaryColor = tertColor
                    }
                } catch (e: Exception) {
                    // Fail gracefully
                }
            }
        } else {
            primaryColor = fallbackColor
            secondaryColor = Color(0xFF1E293B)
            tertiaryColor = Color(0xFF020617)
        }
    }

    val animatedPrimary by animateColorAsState(
        targetValue = primaryColor,
        animationSpec = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
        label = "hook_grad_primary"
    )
    val animatedSecondary by animateColorAsState(
        targetValue = secondaryColor,
        animationSpec = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
        label = "hook_grad_secondary"
    )
    val animatedTertiary by animateColorAsState(
        targetValue = tertiaryColor,
        animationSpec = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
        label = "hook_grad_tertiary"
    )

    return remember(animatedPrimary, animatedSecondary, animatedTertiary) {
        Brush.verticalGradient(
            colors = listOf(
                animatedPrimary.copy(alpha = 0.35f),
                animatedSecondary.copy(alpha = 0.25f),
                animatedTertiary.copy(alpha = 0.15f)
            )
        )
    }
}

// --- Unique Song Placeholder ---
@Composable
fun UniqueSongPlaceholder(
    title: String,
    artist: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 20.sp
) {
    val hash = (title + artist).hashCode()
    val gradientColors = listOf(
        listOf(Color(0xFF8E24AA), Color(0xFF3F51B5)), // Purple to Indigo
        listOf(Color(0xFFFF1744), Color(0xFFD500F9)), // Red to Purple
        listOf(Color(0xFF00E676), Color(0xFF00B0FF)), // Green to Cyan
        listOf(Color(0xFFFF9100), Color(0xFFFF3D00)), // Amber to Orange
        listOf(Color(0xFF1DE9B6), Color(0xFF00E5FF)), // Teal to Cyan
        listOf(Color(0xFF3D5AFE), Color(0xFF00E5FF)), // Blue to Cyan
        listOf(Color(0xFFF50057), Color(0xFFFF8A80)), // Pink to Coral
        listOf(Color(0xFF311B92), Color(0xFF0091EA))  // Deep Purple to Blue
    )
    val colors = gradientColors[Math.abs(hash % gradientColors.size)]
    
    Box(
        modifier = modifier
            .background(
                brush = Brush.linearGradient(
                    colors = colors
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        val firstLetter = title.firstOrNull()?.toString()?.uppercase() ?: "?"
        Text(
            text = firstLetter,
            color = Color.White.copy(alpha = 0.8f),
            fontSize = fontSize,
            fontWeight = FontWeight.Bold
        )
    }
}

// --- Dynamic Song Artwork ---
@Composable
fun SongArtwork(
    song: Song,
    viewModel: MusicViewModel,
    modifier: Modifier = Modifier,
    placeholderFontSize: TextUnit = 20.sp,
    crossfadeDurationMs: Int = 0
) {
    val context = LocalContext.current
    val resolvedCoverUrl = remember(song.id, song.artworkUri, song.path) {
        val rawCoverUrl = song.coverUrl ?: song.artworkUri
        val res = AudioSourceResolver.resolveArtworkUri(song) ?: rawCoverUrl
        if (!res.isNullOrBlank() && !res.equals("null", ignoreCase = true)) {
            AudioSourceResolver.sanitizeArtworkUrl(res)
        } else {
            null
        }
    }

    if (!resolvedCoverUrl.isNullOrBlank() && !resolvedCoverUrl.equals("null", ignoreCase = true)) {
        val isImageErrorState = remember(resolvedCoverUrl) { mutableStateOf(false) }

        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            if (!isImageErrorState.value) {
                val imageRequest = remember(resolvedCoverUrl, crossfadeDurationMs, context) {
                    coil.request.ImageRequest.Builder(context)
                        .data(resolvedCoverUrl)
                        .apply {
                            if (crossfadeDurationMs > 0) crossfade(crossfadeDurationMs) else crossfade(false)
                        }
                        .listener(
                            onError = { _, _ ->
                                isImageErrorState.value = true
                            }
                        )
                        .build()
                }
                AsyncImage(
                    model = imageRequest,
                    contentDescription = "Album Artwork for ${song.title}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                UniqueSongPlaceholder(
                    title = song.title,
                    artist = song.artist,
                    modifier = Modifier.fillMaxSize(),
                    fontSize = placeholderFontSize
                )
            }
        }
        return
    }

    val cachedBytes = remember(song.path, song.artworkUri) {
        if (!song.isOnline) viewModel.getCachedArtworkFast(song.path) else null
    }
    val knownMissing = remember(song.path, song.artworkUri) {
        !song.isOnline && cachedBytes == null && viewModel.isArtworkKnownMissing(song.path)
    }
    var artworkBytes by remember(song.path, song.artworkUri) { mutableStateOf(cachedBytes) }
    var isLoading by remember(song.path, song.artworkUri) { mutableStateOf(!song.isOnline && cachedBytes == null && !knownMissing) }

    LaunchedEffect(song.path, song.artworkUri) {
        if (!song.isOnline && artworkBytes == null && !knownMissing) {
            isLoading = true
            artworkBytes = viewModel.getSongArtwork(song.path)
            isLoading = false
        }
    }

    Box(modifier = modifier) {
        if (crossfadeDurationMs > 0) {
            Crossfade(
                targetState = artworkBytes to isLoading,
                animationSpec = tween(durationMillis = crossfadeDurationMs, easing = FastOutSlowInEasing),
                label = "song_artwork_crossfade",
                modifier = Modifier.fillMaxSize()
            ) { (bytes, loading) ->
                SongArtworkByteContent(
                    bytes = bytes,
                    loading = loading,
                    song = song,
                    crossfadeDurationMs = crossfadeDurationMs,
                    placeholderFontSize = placeholderFontSize
                )
            }
        } else {
            SongArtworkByteContent(
                bytes = artworkBytes,
                loading = isLoading,
                song = song,
                crossfadeDurationMs = 0,
                placeholderFontSize = placeholderFontSize
            )
        }
    }
}

@Composable
private fun SongArtworkByteContent(
    bytes: ByteArray?,
    loading: Boolean,
    song: Song,
    crossfadeDurationMs: Int,
    placeholderFontSize: TextUnit
) {
    if (bytes != null) {
        val context = LocalContext.current
        val localRequest = remember(bytes.size, song.path, crossfadeDurationMs, context) {
            coil.request.ImageRequest.Builder(context)
                .data(bytes)
                .memoryCacheKey("embedded_${song.path}_${bytes.size}")
                .apply {
                    if (crossfadeDurationMs > 0) crossfade(crossfadeDurationMs) else crossfade(false)
                }
                .build()
        }
        AsyncImage(
            model = localRequest,
            contentDescription = "Album Artwork for ${song.title}",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else if (!loading) {
        UniqueSongPlaceholder(
            title = song.title,
            artist = song.artist,
            modifier = Modifier.fillMaxSize(),
            fontSize = placeholderFontSize
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White.copy(alpha = 0.05f))
        )
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun MusicAppUI(viewModel: MusicViewModel) {
    val context = LocalContext.current
    val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
    val isSearchActive by viewModel.isSearchActive.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val artworkColor by viewModel.artworkColor.collectAsStateWithLifecycle()
    val currentSong by viewModel.playbackManager.currentSong.collectAsStateWithLifecycle()
    
    // Bottom Sheet Player state
    var isPlayerSheetExpanded by rememberSaveable { mutableStateOf(false) }

    // More actions sheet state
    var selectedSongForMenu by remember { mutableStateOf<Song?>(null) }
    var showActionSheet by remember { mutableStateOf(false) }

    // User Profile and Auth bottom sheet states
    var showAuthSheet by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    
    val selectedOnlineArtist by viewModel.selectedOnlineArtist.collectAsStateWithLifecycle()
    val wrappedPublicationStatus by viewModel.wrappedCoordinator.publicationStatus.collectAsStateWithLifecycle()
    val isWrappedAvailable = wrappedPublicationStatus.isAnyWrappedAvailable
    LaunchedEffect(currentScreen, isWrappedAvailable) {
        if (currentScreen == "wrapped_history" && !isWrappedAvailable) {
            viewModel.clearWrappedFromBackStack()
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val uiCoroutineScope = rememberCoroutineScope()
    var isExitArmed by remember { mutableStateOf(false) }
    var exitResetJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val pendingOpenPlayerFromDeepLink by viewModel.pendingOpenPlayerFromDeepLink.collectAsStateWithLifecycle()
    LaunchedEffect(pendingOpenPlayerFromDeepLink) {
        if (pendingOpenPlayerFromDeepLink != null) {
            isPlayerSheetExpanded = true
            viewModel.consumePendingOpenPlayerFromDeepLink()
        }
    }

    val deepLinkFallbackMessage by viewModel.deepLinkFallbackMessage.collectAsStateWithLifecycle()
    LaunchedEffect(deepLinkFallbackMessage) {
        val msg = deepLinkFallbackMessage
        if (!msg.isNullOrBlank()) {
            viewModel.consumeDeepLinkFallbackMessage()
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = msg,
                duration = SnackbarDuration.Long
            )
        }
    }

    val disarmExitPrompt: () -> Unit = {
        exitResetJob?.cancel()
        exitResetJob = null
        isExitArmed = false
        snackbarHostState.currentSnackbarData?.dismiss()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                disarmExitPrompt()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val onMoreClickAction: (Song) -> Unit = { song ->
        selectedSongForMenu = song
        showActionSheet = true
    }

    // Start background playback service
    LaunchedEffect(Unit) {
        val intent = Intent(context, MusicService::class.java)
        context.startService(intent)
    }

    // Audio Storage permission handling (kept separate from POST_NOTIFICATIONS so notification denial never blocks playback)
    var permissionsGranted by remember { mutableStateOf(false) }
    val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    permissionsGranted = requiredPermissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        Log.i("GlassMusicFCM", "POST_NOTIFICATIONS permission result: granted=$isGranted")
        if (isGranted) {
            com.example.firebase.AdminNotificationManager.subscribeToUpdatesTopic(context, force = true)
        }
    }

    val requestNotificationPermissionOnce: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val alreadyGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            Log.d("GlassMusicFCM", "Notification permission check (API ${Build.VERSION.SDK_INT}): granted=$alreadyGranted")
            if (!alreadyGranted && !com.example.firebase.NotificationPermissionPrefs.hasPrompted(context)) {
                com.example.firebase.NotificationPermissionPrefs.markPrompted(context)
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permissionsGranted = results.values.all { it }
        requestNotificationPermissionOnce()
    }

    LaunchedEffect(Unit) {
        if (!permissionsGranted) {
            launcher.launch(requiredPermissions)
        } else {
            requestNotificationPermissionOnce()
        }
    }

    // Scoped Storage & Storage Access Framework launchers
    var showSafInstructionDialog by remember { mutableStateOf(false) }
    var safInitialUriForDialog by remember { mutableStateOf<android.net.Uri?>(null) }

    val mediaStorePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            Toast.makeText(context, "Access approved! Completing action...", Toast.LENGTH_SHORT).show()
            val event = viewModel.permissionRequestEvent
            if (event is PermissionRequest.MediaStoreWrite) {
                viewModel.retryPendingMetadataUpdate { success ->
                    if (success) Toast.makeText(context, "ID3 Tags updated successfully!", Toast.LENGTH_SHORT).show()
                    else Toast.makeText(context, "Failed to save tags.", Toast.LENGTH_SHORT).show()
                }
            } else if (event is PermissionRequest.MediaStoreDelete) {
                viewModel.retryPendingSongDeletion { success ->
                    if (success) Toast.makeText(context, "Song deleted successfully!", Toast.LENGTH_SHORT).show()
                    else Toast.makeText(context, "Failed to delete song.", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            Toast.makeText(context, "Permission denied. Cannot modify file.", Toast.LENGTH_LONG).show()
        }
        viewModel.permissionRequestEvent = null
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
                viewModel.handleSafPermissionGranted(uri) { success ->
                    if (success) {
                        Toast.makeText(context, "Folder access granted!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Access granted, but could not modify target file.", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to persist folder permission: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
        viewModel.permissionRequestEvent = null
    }

    val permissionRequest = viewModel.permissionRequestEvent
    LaunchedEffect(permissionRequest) {
        if (permissionRequest != null) {
            when (permissionRequest) {
                is PermissionRequest.MediaStoreWrite -> {
                    try {
                        mediaStorePermissionLauncher.launch(
                            androidx.activity.result.IntentSenderRequest.Builder(permissionRequest.intentSender).build()
                        )
                    } catch (e: Exception) {
                        Log.e("MusicAppUI", "Error launching MediaStore write request: ${e.message}")
                    }
                }
                is PermissionRequest.MediaStoreDelete -> {
                    try {
                        mediaStorePermissionLauncher.launch(
                            androidx.activity.result.IntentSenderRequest.Builder(permissionRequest.intentSender).build()
                        )
                    } catch (e: Exception) {
                        Log.e("MusicAppUI", "Error launching MediaStore delete request: ${e.message}")
                    }
                }
                is PermissionRequest.SafFolder -> {
                    safInitialUriForDialog = permissionRequest.uri
                    showSafInstructionDialog = true
                }
            }
        }
    }

    if (showSafInstructionDialog) {
        AlertDialog(
            onDismissRequest = { 
                showSafInstructionDialog = false 
                viewModel.permissionRequestEvent = null
            },
            containerColor = Color(0xFF1E1B4B),
            title = {
                Text("Folder Access Required", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "On Android 11 and above, Scoped Storage requires that you grant permission to the folder containing your music to edit or delete files.",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Instructions:\n1. Click 'Grant Access' below.\n2. In the system folder chooser, navigate to the folder where this song is stored (e.g. 'Music' or 'Download').\n3. Tap 'USE THIS FOLDER' and confirm.",
                        color = Color(0xFFC084FC),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSafInstructionDialog = false
                        try {
                            safTreeLauncher.launch(safInitialUriForDialog)
                        } catch (e: Exception) {
                            safTreeLauncher.launch(null)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC))
                ) {
                    Text("Grant Access", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { 
                        showSafInstructionDialog = false 
                        viewModel.permissionRequestEvent = null
                    }
                ) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.6f))
                }
            }
        )
    }

    val artworkColorSecondary by viewModel.artworkColorSecondary.collectAsStateWithLifecycle()
    val artworkColorTertiary by viewModel.artworkColorTertiary.collectAsStateWithLifecycle()
    val isWrappedStoryVisible by viewModel.wrappedCoordinator.isStoryVisible.collectAsStateWithLifecycle()

    val ambientBackdropState = rememberLiquidGlassBackdropState()
    val contentBackdropState = rememberLiquidGlassBackdropState()

    CompositionLocalProvider(
        LocalAmbientAccentColor provides artworkColor,
        LocalAmbientGlassBackdrop provides ambientBackdropState
    ) {
        Box(
            modifier = Modifier.fillMaxSize()
        ) {
        if (!permissionsGranted) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .liquidGlassBackdropSource(ambientBackdropState)
                    .background(Color(0xFF020512))
            ) {
                LiquidAmbientBackdrop(
                    isVisible = !isPlayerSheetExpanded,
                    artworkColor = artworkColor,
                    artworkColorSecondary = artworkColorSecondary,
                    artworkColorTertiary = artworkColorTertiary
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF03050E).copy(alpha = 0.40f),
                                    Color(0xFF03050E).copy(alpha = 0.70f),
                                    Color(0xFF020308).copy(alpha = 0.92f)
                                )
                            )
                        )
                )
            }
            PermissionPromptScreen {
                launcher.launch(requiredPermissions)
            }
        } else {
            // Dynamic bottom overlay measurement for responsive padding
            var bottomOverlayHeightPx by remember { mutableIntStateOf(0) }
            val density = LocalDensity.current
            val bottomOverlayHeightDp = remember(bottomOverlayHeightPx, density) {
                with(density) { bottomOverlayHeightPx.toDp() }
            }

            // Disarm double-back exit if user navigates away or opens an overlay
            LaunchedEffect(
                currentScreen,
                isPlayerSheetExpanded,
                selectedOnlineArtist,
                isSearchActive,
                showActionSheet,
                showAuthSheet,
                showProfileSheet,
                showSafInstructionDialog
            ) {
                if (
                    currentScreen != NavigationBackStack.ROOT_ROUTE ||
                    isPlayerSheetExpanded ||
                    selectedOnlineArtist != null ||
                    isSearchActive ||
                    showActionSheet ||
                    showAuthSheet ||
                    showProfileSheet ||
                    showSafInstructionDialog
                ) {
                    disarmExitPrompt()
                }
            }

            // Root Home BackHandler (Lowest Priority): 1st press arms exit + shows Snackbar for 2s;
            // while armed, disabled so 2nd press triggers native system predictive back / exit.
            BackHandler(
                enabled = currentScreen == NavigationBackStack.ROOT_ROUTE && !isExitArmed
            ) {
                isExitArmed = true
                exitResetJob?.cancel()
                exitResetJob = uiCoroutineScope.launch {
                    delay(DoubleBackExitTracker.EXIT_CONFIRM_WINDOW_MS)
                    isExitArmed = false
                    snackbarHostState.currentSnackbarData?.dismiss()
                }
                uiCoroutineScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = "Press back again to exit",
                        duration = SnackbarDuration.Indefinite
                    )
                }
            }

            var isPlaylistsDetailOpen by remember { mutableStateOf(false) }
            var skipPlayerExitSlide by remember { mutableStateOf(false) }
            val secondaryBackProgress = remember { Animatable(0f) }
            var secondaryBackEdgeSign by remember { mutableFloatStateOf(1f) }

            val topLevelTabs = GesturePhysics.TOP_LEVEL_TAB_ROUTES
            val isOnTopLevelTab = currentScreen in topLevelTabs
            val initialTabIndex = remember {
                topLevelTabs.indexOf(currentScreen).let { if (it >= 0) it else 0 }
            }
            val pagerState = rememberPagerState(
                initialPage = initialTabIndex,
                pageCount = { topLevelTabs.size }
            )
            var programmaticTargetPage by remember { mutableStateOf<Int?>(null) }
            val latestCurrentScreen by rememberUpdatedState(currentScreen)
            val tabView = androidx.compose.ui.platform.LocalView.current

            val tabScrollSpec = remember {
                spring<Float>(
                    dampingRatio = 0.92f,
                    stiffness = 440f,
                    visibilityThreshold = 0.001f
                )
            }

            LaunchedEffect(isPlayerSheetExpanded) {
                if (isPlayerSheetExpanded) {
                    skipPlayerExitSlide = false
                }
            }

            // Sync external route changes (Nav Bar taps, Back navigation, quick cards) -> HorizontalPager
            LaunchedEffect(currentScreen) {
                secondaryBackProgress.snapTo(0f)
                if (currentScreen != "playlists") {
                    isPlaylistsDetailOpen = false
                }
                val targetIndex = topLevelTabs.indexOf(currentScreen)
                if (targetIndex >= 0) {
                    val currentPage = pagerState.currentPage
                    val needsMove = pagerState.settledPage != targetIndex ||
                        (!pagerState.isScrollInProgress && abs(pagerState.currentPageOffsetFraction) > 0.001f)
                    if (needsMove && !(pagerState.isScrollInProgress && programmaticTargetPage == null)) {
                        programmaticTargetPage = targetIndex
                        try {
                            // Jump adjacent first for multi-tab clicks so distant tabs aren't cold-composed mid-flight
                            if (abs(targetIndex - currentPage) > 1) {
                                val adjacentPage = if (targetIndex > currentPage) targetIndex - 1 else targetIndex + 1
                                pagerState.scrollToPage(adjacentPage)
                            }
                            pagerState.animateScrollToPage(
                                page = targetIndex,
                                animationSpec = tabScrollSpec
                            )
                        } finally {
                            if (programmaticTargetPage == targetIndex) {
                                programmaticTargetPage = null
                            }
                        }
                    }
                }
            }

            // Sync user swipe commits -> ViewModel / NavigationBackStack (zero per-frame overhead)
            LaunchedEffect(pagerState) {
                var previousTargetPage = pagerState.currentPage
                snapshotFlow {
                    Triple(
                        pagerState.settledPage,
                        pagerState.isScrollInProgress,
                        pagerState.targetPage
                    )
                }
                    .distinctUntilChanged()
                    .collect { (settledPage, isScrolling, targetPage) ->
                        if (isScrolling && programmaticTargetPage == null && targetPage != previousTargetPage) {
                            previousTargetPage = targetPage
                            GestureHaptics.performThresholdDetent(tabView)
                        } else if (!isScrolling) {
                            previousTargetPage = settledPage
                            if (programmaticTargetPage == null) {
                                val targetRoute = topLevelTabs.getOrNull(settledPage) ?: return@collect
                                val screenNow = latestCurrentScreen
                                if (screenNow in topLevelTabs && screenNow != targetRoute) {
                                    viewModel.setScreen(targetRoute)
                                }
                            }
                        }
                    }
            }

            // Secondary Screen PredictiveBackHandler: previews pop and pops actual navigation back stack
            PredictiveBackHandler(enabled = currentScreen != NavigationBackStack.ROOT_ROUTE) { progress ->
                try {
                    progress.collect { backEvent ->
                        secondaryBackEdgeSign = if (backEvent.swipeEdge == 1) -1f else 1f
                        secondaryBackProgress.snapTo(backEvent.progress.coerceIn(0f, 1f))
                    }
                    secondaryBackProgress.snapTo(0f)
                    viewModel.navigateBack()
                } catch (e: CancellationException) {
                    secondaryBackProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = GestureSprings.PredictiveBackRecover
                    )
                    throw e
                }
            }

            val isTabSwipeEnabled = isOnTopLevelTab &&
                !isPlayerSheetExpanded &&
                !isWrappedStoryVisible &&
                selectedOnlineArtist == null &&
                !isSearchActive &&
                !showActionSheet &&
                !showAuthSheet &&
                !showProfileSheet &&
                !showSafInstructionDialog &&
                !isPlaylistsDetailOpen

            val saveableStateHolder = rememberSaveableStateHolder()

            // Captured Backdrop Layer: Ambient Backdrop + Scrollable Main Content + Artist Profile Overlay
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .liquidGlassBackdropSource(contentBackdropState)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .liquidGlassBackdropSource(ambientBackdropState)
                        .background(Color(0xFF020512))
                ) {
                    LiquidAmbientBackdrop(
                        isVisible = !isPlayerSheetExpanded,
                        artworkColor = artworkColor,
                        artworkColorSecondary = artworkColorSecondary,
                        artworkColorTertiary = artworkColorTertiary
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFF03050E).copy(alpha = 0.40f),
                                        Color(0xFF03050E).copy(alpha = 0.70f),
                                        Color(0xFF020308).copy(alpha = 0.92f)
                                    )
                                )
                            )
                    )
                }

                // Main content scaffold
                Column(modifier = Modifier.fillMaxSize()) {
                // Header & search area
                HeaderArea(
                    viewModel = viewModel,
                    onProfileClick = {
                        if (currentUser != null) showProfileSheet = true else showAuthSheet = true
                    }
                )

                val pagerFlingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    pagerSnapDistance = PagerSnapDistance.atMost(1),
                    snapAnimationSpec = tabScrollSpec,
                    snapPositionalThreshold = 0.25f
                )

                val pagerVisibilityAlpha by animateFloatAsState(
                    targetValue = if (isOnTopLevelTab) 1f else 0f,
                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                    label = "pager_visibility_alpha"
                )

                // Top-level HorizontalPager + Secondary Screen Overlay
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .graphicsLayer {
                            val backP = secondaryBackProgress.value
                            if (backP > 0f) {
                                val backScale = 1f - (backP * 0.04f)
                                val backTranslate = backP * 28.dp.toPx() * secondaryBackEdgeSign
                                translationX = backTranslate
                                scaleX = backScale
                                scaleY = backScale
                                alpha = 1f - (backP * 0.10f)
                            }
                        }
                ) {
                    // Keep top-level pager mounted with adjacent tabs pre-composed for zero-stutter 60/120fps swiping
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = pagerVisibilityAlpha
                                if (pagerVisibilityAlpha < 1f) {
                                    val s = 0.985f + (0.015f * pagerVisibilityAlpha)
                                    scaleX = s
                                    scaleY = s
                                }
                            }
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            userScrollEnabled = isTabSwipeEnabled,
                            key = { index -> topLevelTabs[index] },
                            flingBehavior = pagerFlingBehavior,
                            modifier = Modifier.fillMaxSize()
                        ) { pageIndex ->
                            val tabRoute = topLevelTabs[pageIndex]
                            Box(modifier = Modifier.fillMaxSize()) {
                                saveableStateHolder.SaveableStateProvider(key = tabRoute) {
                                    when (tabRoute) {
                                        "home" -> HomeScreen(
                                            viewModel = viewModel,
                                            onSongSelected = { isPlayerSheetExpanded = true },
                                            onMoreClick = onMoreClickAction,
                                            bottomPadding = bottomOverlayHeightDp,
                                            onOpenAuth = { showAuthSheet = true }
                                        )
                                        "songs" -> SongsScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, onMoreClick = onMoreClickAction, bottomPadding = bottomOverlayHeightDp)
                                        "albums" -> AlbumsScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, bottomPadding = bottomOverlayHeightDp)
                                        "artists" -> ArtistsScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, bottomPadding = bottomOverlayHeightDp)
                                        "playlists" -> PlaylistsScreen(
                                            viewModel = viewModel,
                                            onSongSelected = { isPlayerSheetExpanded = true },
                                            bottomPadding = bottomOverlayHeightDp,
                                            isTabActive = currentScreen == "playlists",
                                            onNestedDetailStateChanged = { isNested -> isPlaylistsDetailOpen = isNested }
                                        )
                                    }
                                }
                            }
                        }

                        // Prevent background pager from intercepting touches while a secondary screen is active
                        if (!isOnTopLevelTab) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent().changes.forEach { it.consume() }
                                            }
                                        }
                                    }
                            )
                        }
                    }

                    // Secondary routes (folders, settings, hidden_songs, song_request, admin_*)
                    AnimatedContent(
                        targetState = if (isOnTopLevelTab) null else currentScreen,
                        transitionSpec = {
                            if (targetState == null) {
                                EnterTransition.None togetherWith (
                                    slideOutHorizontally(
                                        animationSpec = GestureSprings.TabNavigationSlide,
                                        targetOffsetX = { fullWidth -> (fullWidth * 0.10f).toInt() }
                                    ) + fadeOut(
                                        animationSpec = tween(durationMillis = 150, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))
                                    ) + scaleOut(
                                        animationSpec = GestureSprings.TabNavigationScale,
                                        targetScale = 0.985f
                                    )
                                )
                            } else {
                                (slideInHorizontally(
                                    animationSpec = GestureSprings.TabNavigationSlide,
                                    initialOffsetX = { fullWidth -> (fullWidth * 0.10f).toInt() }
                                ) + fadeIn(
                                    animationSpec = tween(durationMillis = 200, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
                                ) + scaleIn(
                                    animationSpec = GestureSprings.TabNavigationScale,
                                    initialScale = 0.985f
                                )).togetherWith(
                                    slideOutHorizontally(
                                        animationSpec = GestureSprings.TabNavigationSlide,
                                        targetOffsetX = { fullWidth -> (-fullWidth * 0.08f).toInt() }
                                    ) + fadeOut(
                                        animationSpec = tween(durationMillis = 150, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))
                                    )
                                )
                            }
                        },
                        label = "secondary_screen_transitions"
                    ) { secondaryRoute ->
                        if (secondaryRoute != null) {
                            saveableStateHolder.SaveableStateProvider(key = secondaryRoute) {
                                when (secondaryRoute) {
                                    "folders" -> FoldersScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, bottomPadding = bottomOverlayHeightDp)
                                    "settings" -> SettingsScreen(
                                        viewModel = viewModel,
                                        onOpenAuth = { showAuthSheet = true },
                                        onOpenProfile = { showProfileSheet = true },
                                        bottomPadding = bottomOverlayHeightDp
                                    )
                                    "hidden_songs" -> HiddenSongsScreen(viewModel, bottomPadding = bottomOverlayHeightDp)
                                    "song_request" -> SongRequestScreen(viewModel, bottomPadding = bottomOverlayHeightDp)
                                    "admin_upload" -> AdminUploadScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, initialTab = 0, bottomPadding = bottomOverlayHeightDp)
                                    "admin_notifications" -> AdminUploadScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, initialTab = 3, bottomPadding = bottomOverlayHeightDp)
                                    "admin_requests" -> AdminUploadScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, initialTab = 4, bottomPadding = bottomOverlayHeightDp)
                                    "wrapped_history" -> if (isWrappedAvailable) {
                                        com.example.wrapped.ui.WrappedHistoryScreen(
                                            viewModel = viewModel,
                                            onBack = { viewModel.navigateBack() },
                                            onOpenPlaylist = { viewModel.setScreen("playlists") },
                                            bottomPadding = bottomOverlayHeightDp
                                        )
                                    } else {
                                        LaunchedEffect(Unit) {
                                            viewModel.clearWrappedFromBackStack()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Global Search BackHandler: Closes active search before popping screen history
            BackHandler(
                enabled = (isSearchActive || searchQuery.isNotEmpty()) &&
                    !isPlayerSheetExpanded &&
                    selectedOnlineArtist == null
            ) {
                viewModel.closeSearch()
            }

            // Online Artist Profile Screen Overlay (below MiniPlayer/NavBar at zIndex 5f and below FullScreenPlayer)
            if (selectedOnlineArtist != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(5f)
                ) {
                    ArtistProfileScreen(
                        artist = selectedOnlineArtist!!,
                        viewModel = viewModel,
                        onBack = { viewModel.selectOnlineArtist(null) },
                        onSongSelected = { isPlayerSheetExpanded = true },
                        onMoreClick = onMoreClickAction,
                        isBackEnabled = !isPlayerSheetExpanded
                    )
                }
            }
            } // End of contentBackdropState captured subtree

            // Bottom Overlay Container (Mini Player + Floating Navigation Bar)
            CompositionLocalProvider(LocalContentGlassBackdrop provides contentBackdropState) {
            AnimatedVisibility(
                visible = !isPlayerSheetExpanded,
                enter = slideInVertically(
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
                    initialOffsetY = { it / 3 }
                ) + fadeIn(animationSpec = tween(durationMillis = 200, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))),
                exit = slideOutVertically(
                    animationSpec = tween(durationMillis = 210, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)),
                    targetOffsetY = { it / 3 }
                ) + fadeOut(animationSpec = tween(durationMillis = 160, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .zIndex(10f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 10.dp)
                        .onSizeChanged { size ->
                            if (size.height > 0) {
                                bottomOverlayHeightPx = size.height
                            }
                        }
                ) {
                    // Mini Player (Visible if a song is loaded with smooth slide + fade)
                    AnimatedVisibility(
                        visible = currentSong != null,
                        enter = slideInVertically(
                            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                            initialOffsetY = { it / 2 }
                        ) + fadeIn(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
                        exit = slideOutVertically(
                            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                            targetOffsetY = { it / 2 }
                        ) + fadeOut(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
                    ) {
                        MiniPlayer(
                            viewModel = viewModel,
                            onClick = { isPlayerSheetExpanded = true }
                        )
                    }

                    if (currentSong != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    // Floating Custom Navigation Bar (1:1 GPU-tracked with pager swipe)
                    FloatingNavigationBar(
                        viewModel = viewModel,
                        pagerProgressProvider = {
                            (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                .coerceIn(0f, (topLevelTabs.size - 1).toFloat())
                        }
                    )
                }
            }

            // Elegant Exit Confirmation Snackbar positioned above bottom dock
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomOverlayHeightDp + 12.dp, start = 24.dp, end = 24.dp)
                    .zIndex(20f)
            ) { data ->
                Snackbar(
                    shape = RoundedCornerShape(20.dp),
                    containerColor = Color(0xFF14182B).copy(alpha = 0.94f),
                    contentColor = Color.White,
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .border(
                            width = 0.75.dp,
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(20.dp)
                        )
                        .testTag("exit_snackbar")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = data.visuals.message,
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            } // End LocalContentGlassBackdrop for bottom overlay

            // Full Screen Player Sheet Overlay
            AnimatedVisibility(
                visible = isPlayerSheetExpanded,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = GestureSprings.PlayerSheetExpand
                ) + fadeIn(animationSpec = tween(200, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))),
                exit = if (skipPlayerExitSlide) {
                    fadeOut(animationSpec = tween(durationMillis = 36))
                } else {
                    slideOutVertically(
                        targetOffsetY = { it },
                        animationSpec = tween(280, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))
                    ) + fadeOut(animationSpec = tween(210, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)))
                },
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(100f)
            ) {
                FullScreenPlayerScreen(
                    viewModel = viewModel,
                    isExpanded = isPlayerSheetExpanded,
                    onMinimize = {
                        skipPlayerExitSlide = false
                        isPlayerSheetExpanded = false
                    },
                    onInteractiveDismissComplete = {
                        skipPlayerExitSlide = true
                        isPlayerSheetExpanded = false
                    }
                )
            }

            // Interactive 9:16 Glass Music Wrapped Story Overlay
            AnimatedVisibility(
                visible = isWrappedStoryVisible && isWrappedAvailable,
                enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)),
                exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)),
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(105f)
            ) {
                com.example.wrapped.ui.WrappedStoryScreen(
                    viewModel = viewModel,
                    onDismiss = { viewModel.wrappedCoordinator.closeStory() },
                    onOpenHistory = { viewModel.setScreen("wrapped_history") },
                    onOpenAuth = { showAuthSheet = true },
                    onPlaySong = { song, queue ->
                        val idx = queue.indexOfFirst {
                            (song.id.isNotBlank() && it.id == song.id) ||
                                (song.path.isNotBlank() && it.path == song.path)
                        }.coerceAtLeast(0)
                        viewModel.playbackManager.setPlaybackOriginContext("wrapped")
                        viewModel.playbackManager.setQueue(queue, idx, autoPlay = true)
                    }
                )
            }

            // Modal overlays run in separate Dialog windows — clear backdrop locals to prevent cross-window GraphicsLayer draws
            CompositionLocalProvider(
                LocalContentGlassBackdrop provides null,
                LocalAmbientGlassBackdrop provides null
            ) {
                // More Actions Sheet Overlay
                if (showActionSheet && selectedSongForMenu != null) {
                    SongMoreActionsSheet(
                        song = selectedSongForMenu!!,
                        viewModel = viewModel,
                        onDismiss = { showActionSheet = false }
                    )
                }

                // Authentication Sheet Overlay
                if (showAuthSheet) {
                    AuthSheet(
                        viewModel = viewModel,
                        onDismiss = { showAuthSheet = false }
                    )
                }

                // User Profile Sheet Overlay
                if (showProfileSheet && currentUser != null) {
                    UserProfileSheet(
                        user = currentUser!!,
                        viewModel = viewModel,
                        onDismiss = { showProfileSheet = false }
                    )
                }
            }
        }
    }
}
}

// --- Permission Prompt ---
@Composable
fun PermissionPromptScreen(onRequest: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(cornerRadius = 32.dp, alpha = 0.12f)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.logo),
                contentDescription = "Glass Music App Icon",
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(18.dp))
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Welcome to Glass Music",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "We require permission to read music files from your device storage to power the offline music player.",
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onRequest,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("Grant Storage Access", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// --- Header Area (Dynamic Greeting + Search Bar) ---
@Composable
fun HeaderArea(
    viewModel: MusicViewModel,
    onProfileClick: () -> Unit = {}
) {
    val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
    val searchActive by viewModel.isSearchActive.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()

    // Dynamic greeting based on current local hour
    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when (hour) {
            in 0..11 -> "GOOD MORNING"
            in 12..16 -> "GOOD AFTERNOON"
            else -> "GOOD EVENING"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 22.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = greeting,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.45f),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp
                )
                Text(
                    text = currentScreen.replaceFirstChar { it.uppercase() },
                    fontSize = 32.sp,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = (-0.5).sp
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // User Profile / Sign In Button
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (currentUser != null)
                                Brush.linearGradient(listOf(Color(0xFF7C3AED).copy(alpha = 0.4f), Color(0xFF4F46E5).copy(alpha = 0.4f)))
                            else
                                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.04f)))
                        )
                        .border(
                            1.dp,
                            if (currentUser != null) Color(0xFFA78BFA).copy(alpha = 0.6f) else Color.White.copy(alpha = 0.15f),
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { onProfileClick() }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (currentUser != null) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(Color(0xFF8B5CF6), Color(0xFFEC4899)))),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = (currentUser?.displayName ?: currentUser?.email ?: "U").take(1).uppercase(),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = (currentUser?.displayName ?: "Profile").take(9),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = "Sign In",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Sign In",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                AnimatedSearchToggleButton(
                    active = searchActive,
                    onToggle = {
                        if (searchActive) viewModel.closeSearch() else viewModel.openSearch()
                    }
                )
            }
        }

        AnimatedVisibility(
            visible = searchActive,
            enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut()
        ) {
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.searchQuery.value = it },
                placeholder = {
                    Text(
                        "Search songs, artists, albums...",
                        color = Color.White.copy(alpha = 0.4f),
                        fontSize = 14.sp
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.5f),
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.searchQuery.value = "" }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear",
                                tint = Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_input")
                    .liquidGlass(cornerRadius = 20.dp, borderWidth = 1.dp, alpha = 0.10f, level = GlassLevel.FLOATING),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    cursorColor = Color(0xFFC084FC)
                ),
                shape = RoundedCornerShape(20.dp),
                singleLine = true
            )
        }
    }
}

// --- Floating Glass Navigation Bar (Apple Music-Inspired Fluid Liquid Glass Dock) ---
@Composable
fun FloatingNavigationBar(
    viewModel: MusicViewModel,
    pagerProgressProvider: (() -> Float)? = null
) {
    val currentScreen by viewModel.currentScreen.collectAsStateWithLifecycle()
    val view = androidx.compose.ui.platform.LocalView.current
    val items = remember {
        listOf(
            NavigationItem("home", Icons.Default.Home, "Home"),
            NavigationItem("songs", Icons.Default.MusicNote, "Songs"),
            NavigationItem("albums", Icons.Default.Album, "Albums"),
            NavigationItem("artists", Icons.Default.Person, "Artists"),
            NavigationItem("playlists", Icons.Default.QueueMusic, "Playlists")
        )
    }

    val selectedIndex = remember(currentScreen) {
        val idx = items.indexOfFirst { it.route == currentScreen }
        if (idx >= 0) idx else 0
    }
    val isOnPrimaryTab = remember(currentScreen) {
        items.any { it.route == currentScreen }
    }

    // Fallback spring progress when rendered standalone or on secondary screens
    val fallbackPillState = animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
        label = "nav_pill_fallback_slide"
    )
    val latestOnPrimaryTab by rememberUpdatedState(isOnPrimaryTab)
    val latestPagerProvider by rememberUpdatedState(pagerProgressProvider)

    // Read strictly inside graphicsLayer{} so drag & settle frames skip composition/layout completely
    val currentPillPosition = remember {
        {
            val provider = latestPagerProvider
            if (provider != null && latestOnPrimaryTab) {
                provider().coerceIn(0f, (items.size - 1).toFloat())
            } else {
                fallbackPillState.value.coerceIn(0f, (items.size - 1).toFloat())
            }
        }
    }

    // Cached brushes and shapes (allocated once instead of every recomposition)
    val haloShape = remember { RoundedCornerShape(30.dp) }
    val capsuleShape = remember { RoundedCornerShape(28.dp) }

    val haloBrush = remember {
        Brush.radialGradient(
            colors = listOf(
                Color(0xFFA855F7).copy(alpha = 0.22f),
                Color(0xFF7C3AED).copy(alpha = 0.10f),
                Color.Transparent
            )
        )
    }
    val capsuleBorderBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFF5EEFF).copy(alpha = 0.30f),
                Color(0xFFC084FC).copy(alpha = 0.16f),
                Color(0xFF7E22CE).copy(alpha = 0.06f)
            )
        )
    }

    // Outer Floating Glass Dock Container (Real Optical Liquid Glass Dock)
    Box(
        modifier = Modifier
            .testTag("bottom-navigation-bar")
            .padding(horizontal = 14.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .height(76.dp)
            .liquidGlass(
                cornerRadius = 38.dp,
                borderWidth = 0.75.dp,
                alpha = 0.16f,
                level = GlassLevel.FLOATING,
                tintColor = Color(0xFF110A1C)
            )
    ) {

        // Interactive Content Area with 5 Evenly Distributed Items
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 5.dp)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                val itemWidth = maxWidth / items.size
                val itemWidthPx = with(density) { itemWidth.toPx() }

                // Soft Radial Ambient Purple Glow Halo trailing behind the Active Capsule (GPU-translated)
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = currentPillPosition() * itemWidthPx
                        }
                        .width(itemWidth)
                        .fillMaxHeight()
                        .padding(horizontal = 2.dp, vertical = 2.dp)
                        .background(brush = haloBrush, shape = haloShape)
                )

                // Large Prominent Rounded Purple Liquid Lens Active Capsule (GPU-translated 1:1 with pager swipe)
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = currentPillPosition() * itemWidthPx
                        }
                        .width(itemWidth)
                        .fillMaxHeight()
                        .padding(horizontal = 3.dp, vertical = 2.dp)
                        .liquidGlassCapsuleLens(cornerRadius = 28.dp)
                        .border(width = 0.75.dp, brush = capsuleBorderBrush, shape = capsuleShape)
                )

                // Navigation Items Row
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEachIndexed { index, item ->
                        val isSelected = currentScreen == item.route
                        val interactionSource = remember { MutableInteractionSource() }
                        val isPressed by interactionSource.collectIsPressedAsState()

                        // Snappy Tactile Press Micro-Compression (0.985f scale) read inside graphicsLayer{}
                        val pressScaleState = animateFloatAsState(
                            targetValue = if (isPressed) 0.985f else 1f,
                            animationSpec = tween(
                                durationMillis = if (isPressed) 80 else 140,
                                easing = FastOutSlowInEasing
                            ),
                            label = "nav_item_press_scale_$index"
                        )
                        val pressAlphaState = animateFloatAsState(
                            targetValue = if (isPressed) 0.94f else 1f,
                            animationSpec = tween(
                                durationMillis = if (isPressed) 80 else 140,
                                easing = FastOutSlowInEasing
                            ),
                            label = "nav_item_press_alpha_$index"
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(haloShape)
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null
                                ) {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                    viewModel.setScreen(item.route)
                                }
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                // Centered Icon Container driven 100% in GPU draw/layer phase (0 recompositions)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .graphicsLayer {
                                            val focus = (1f - abs(currentPillPosition() - index.toFloat())).coerceIn(0f, 1f)
                                            val activeScale = 0.985f + (0.015f * focus)
                                            val combinedScale = activeScale * pressScaleState.value
                                            scaleX = combinedScale
                                            scaleY = combinedScale
                                            alpha = pressAlphaState.value
                                            translationY = (-0.75.dp.toPx()) * focus
                                        }
                                ) {
                                    // Inactive Icon Layer (soft/dimmer white)
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.55f),
                                        modifier = Modifier
                                            .size(26.dp)
                                            .graphicsLayer {
                                                val focus = (1f - abs(currentPillPosition() - index.toFloat())).coerceIn(0f, 1f)
                                                alpha = 1f - focus
                                            }
                                    )
                                    // Active Icon Layer (crisp solid white)
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.label,
                                        tint = Color.White,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .graphicsLayer {
                                                val focus = (1f - abs(currentPillPosition() - index.toFloat())).coerceIn(0f, 1f)
                                                alpha = focus
                                            }
                                    )
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                // Text Label synchronized on GPU thread with pill glide (0 per-frame recompositions)
                                Text(
                                    text = item.label,
                                    fontSize = 12.sp,
                                    color = Color.White,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    letterSpacing = 0.1.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.graphicsLayer {
                                        val focus = (1f - abs(currentPillPosition() - index.toFloat())).coerceIn(0f, 1f)
                                        val activeScale = 0.985f + (0.015f * focus)
                                        val combinedScale = activeScale * pressScaleState.value
                                        scaleX = combinedScale
                                        scaleY = combinedScale
                                        alpha = (0.55f + (0.45f * focus)) * pressAlphaState.value
                                        translationY = ((-0.75.dp.toPx()) * 0.35f) * focus
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

data class NavigationItem(val route: String, val icon: ImageVector, val label: String)

// --- Home Screen ---
@Composable
fun HomeScreen(
    viewModel: MusicViewModel,
    onSongSelected: () -> Unit,
    onMoreClick: (Song) -> Unit,
    bottomPadding: Dp = 110.dp,
    onOpenAuth: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val songs by viewModel.allSongs.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val favoritePaths by viewModel.favoritePaths.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val onlineResults by viewModel.onlineSearchResults.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val isAdmin = currentUser?.isAdmin == true && currentUser?.email?.equals(com.example.firebase.FirebaseManager.ADMIN_EMAIL, ignoreCase = true) == true
    val homeWrappedStatus by viewModel.wrappedCoordinator.publicationStatus.collectAsStateWithLifecycle()

    LaunchedEffect(query) {
        if (query.isNotBlank()) {
            viewModel.searchOnline(query)
        }
    }

    val songsByPath = remember(songs) { songs.associateBy { it.path } }

    val filteredSongs = remember(songs, query) {
        if (query.isBlank()) songs else songs.filter {
            it.title.contains(query, ignoreCase = true) || it.artist.contains(query, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp)
    ) {
        // Feature Quick Actions Card
        item {
            FeatureQuickGrid(viewModel)
        }

        // Online Streaming Spotlight (Supabase + Cloudflare R2)
        if (query.isBlank()) {
            item {
                OnlineStreamSpotlight(
                    viewModel = viewModel,
                    onSongSelected = onSongSelected
                )
            }
        }

        // Online Search Results (if searching)
        if (query.isNotBlank() && onlineResults.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudQueue,
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    SectionHeader("Online Streaming Matches (${onlineResults.size})")
                }
            }

            itemsIndexed(
                items = onlineResults,
                key = { _, s -> if (s.id.isNotBlank()) s.id else s.path },
                contentType = { _, _ -> "song_item" }
            ) { index, song ->
                SongListItem(
                    song = song,
                    index = index,
                    viewModel = viewModel,
                    isFavorite = song.path in favoritePaths,
                    modifier = Modifier,
                    onClick = {
                        viewModel.playOnlineSong(song, onlineResults)
                        onSongSelected()
                    },
                    onMoreClick = { onMoreClick(song) }
                )
            }
        }

        // Recently Played Section (Strictly Top 10 Rotating LRU)
        if (recentlyPlayed.isNotEmpty()) {
            item {
                SectionHeader("Recently Played")
                Spacer(modifier = Modifier.height(14.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(recentlyPlayed.take(10), key = { it.songPath }) { history ->
                        val reconstructed = history.toSong()
                        val matchingLocal = songsByPath[history.songPath]
                        val targetSong = matchingLocal ?: reconstructed

                        SongGlassCard(
                            title = history.title,
                            artist = history.artist,
                            song = targetSong,
                            viewModel = viewModel,
                            isFavorite = targetSong.path in favoritePaths,
                            onClick = {
                                if (targetSong.isOnline) {
                                    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                                    val net = cm?.activeNetwork
                                    val caps = net?.let { cm.getNetworkCapabilities(it) }
                                    val isConnected = caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

                                    if (isConnected) {
                                        viewModel.playbackManager.setPlaybackOriginContext("library")
                                        viewModel.playbackManager.setQueue(listOf(targetSong), 0)
                                        onSongSelected()
                                    } else {
                                        Toast.makeText(context, "Internet connection is required to play this online song.", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    val file = File(targetSong.path)
                                    val exists = file.exists() || targetSong.path.startsWith("content://")
                                    if (exists) {
                                        viewModel.playbackManager.setPlaybackOriginContext("library")
                                        viewModel.playbackManager.setQueue(listOf(targetSong), 0)
                                        onSongSelected()
                                    } else {
                                        Toast.makeText(context, "Song is no longer available on this device.", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // Glass Music Wrapped Horizontal Story Carousel Section (only visible inside active availability windows)
        if (query.isBlank() && homeWrappedStatus.isAnyWrappedAvailable) {
            item {
                com.example.wrapped.ui.WrappedHorizontalCarouselSection(
                    viewModel = viewModel,
                    onOpenHistory = { viewModel.setScreen("wrapped_history") },
                    onOpenAuth = onOpenAuth
                )
            }
        }

        // Favorites Row
        item {
            SectionHeader("Favorites")
            Spacer(modifier = Modifier.height(14.dp))
            if (favorites.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .liquidGlass(cornerRadius = 24.dp, borderWidth = 1.dp, alpha = 0.06f, level = GlassLevel.PRIMARY),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .liquidGlass(cornerRadius = 20.dp, alpha = 0.12f, level = GlassLevel.SECONDARY, isNestedGlass = true),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.FavoriteBorder,
                                contentDescription = null,
                                tint = Color(0xFFF43F5E).copy(alpha = 0.8f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = "No favorites yet",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Double-tap album artwork in the player to favorite",
                            color = Color.White.copy(alpha = 0.45f),
                            fontSize = 11.5.sp
                        )
                    }
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(favorites, key = { it.songPath }) { fav ->
                        val matchingSong = songsByPath[fav.songPath]
                        SongGlassCard(
                            title = fav.title,
                            artist = fav.artist,
                            song = matchingSong,
                            viewModel = viewModel,
                            isFavorite = true,
                            onClick = {
                                matchingSong?.let {
                                    viewModel.playbackManager.setPlaybackOriginContext("library")
                                    viewModel.playbackManager.setQueue(listOf(it), 0)
                                    onSongSelected()
                                }
                            }
                        )
                    }
                }
            }
        }

        // Recently Added / Device Library List
        item {
            SectionHeader("Your Local Library")
        }

        itemsIndexed(
            items = filteredSongs,
            key = { _, song -> if (song.id.isNotBlank()) song.id else song.path },
            contentType = { _, _ -> "song_item" }
        ) { index, song ->
            SongListItem(
                song = song,
                index = index,
                viewModel = viewModel,
                isFavorite = song.path in favoritePaths,
                modifier = Modifier,
                onClick = {
                    viewModel.playbackManager.setPlaybackOriginContext("library")
                    viewModel.playbackManager.setQueue(filteredSongs, index)
                    onSongSelected()
                },
                onMoreClick = {
                    onMoreClick(song)
                }
            )
        }
    }
}

@Composable
fun OnlineStreamSpotlight(
    viewModel: MusicViewModel,
    onSongSelected: () -> Unit
) {
    val featuredSongs by viewModel.onlineFeaturedSongs.collectAsStateWithLifecycle()
    val trendingSongs by viewModel.onlineTrendingSongs.collectAsStateWithLifecycle()
    val onlineArtists by viewModel.onlineArtists.collectAsStateWithLifecycle()
    val selectedGenre by viewModel.onlineGenreFilter.collectAsStateWithLifecycle()
    val allPublished by viewModel.allOnlinePublishedSongs.collectAsStateWithLifecycle()
    val isLoading by viewModel.isOnlineLoading.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val favoritePaths by viewModel.favoritePaths.collectAsStateWithLifecycle()
    val isAdmin = currentUser?.isAdmin == true && currentUser?.email?.equals(com.example.firebase.FirebaseManager.ADMIN_EMAIL, ignoreCase = true) == true
    val genres = remember { listOf("All", "Ambient", "Lo-Fi", "Synthwave", "Chill") }

    LaunchedEffect(Unit) {
        viewModel.onHomeScreenEntered()
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0284C7).copy(alpha = 0.25f))
                        .border(0.5.dp, Color(0xFF38BDF8).copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudQueue,
                        contentDescription = "Online Streaming",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                SectionHeader("Online Streaming")
            }

            if (isAdmin) {
                IconButton(
                    onClick = { viewModel.setScreen("admin_upload") },
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudUpload,
                        contentDescription = "Admin Upload",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Genre Filter Chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(genres, key = { it }) { genre ->
                val isSelected = genre == selectedGenre
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { viewModel.filterOnlineGenre(genre) }
                        .background(
                            if (isSelected) Color(0xFF0284C7).copy(alpha = 0.40f)
                            else Color.White.copy(alpha = 0.05f)
                        )
                        .border(
                            width = if (isSelected) 1.dp else 0.5.dp,
                            color = if (isSelected) Color(0xFF38BDF8).copy(alpha = 0.8f)
                            else Color.White.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = genre,
                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.65f),
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        val displaySongs = remember(selectedGenre, featuredSongs, trendingSongs, allPublished) {
            val list = if (selectedGenre == "All") featuredSongs else trendingSongs
            if (list.isNotEmpty()) {
                list
            } else if (selectedGenre == "All" && allPublished.isNotEmpty()) {
                allPublished.take(15)
            } else {
                emptyList()
            }
        }
        if (displaySongs.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(displaySongs, key = { if (it.id.isNotBlank()) it.id else it.path }) { song ->
                    SongGlassCard(
                        title = song.title,
                        artist = song.artist,
                        song = song,
                        viewModel = viewModel,
                        isFavorite = song.path in favoritePaths,
                        onClick = {
                            viewModel.playOnlineSong(song, displaySongs)
                            onSongSelected()
                        }
                    )
                }
            }
        } else if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = Color(0xFF38BDF8),
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.5.dp
                )
            }
        }

        // Online Artists Highlights
        if (onlineArtists.isNotEmpty() && selectedGenre == "All") {
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Featured Online Artists",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(onlineArtists, key = { it.id }) { artist ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(80.dp)
                            .clickable {
                                viewModel.selectOnlineArtist(artist)
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1E293B))
                                .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.4f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!artist.imageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = artist.imageUrl,
                                    contentDescription = artist.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = artist.name,
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FeatureQuickGrid(viewModel: MusicViewModel) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 26.dp, borderWidth = 1.dp, alpha = 0.09f, level = GlassLevel.PRIMARY)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        QuickGridItem(Icons.Default.Folder, "Folders") { viewModel.setScreen("folders") }
        QuickGridItem(Icons.Default.Album, "Albums") { viewModel.setScreen("albums") }
        QuickGridItem(Icons.Default.People, "Artists") { viewModel.setScreen("artists") }
        QuickGridItem(Icons.Default.Settings, "Settings") { viewModel.setScreen("settings") }
    }
}

@Composable
fun QuickGridItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    val coroutineScope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // Immediate 1.0 -> 0.94 tactile scale response on touch down, spring back on release
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1.0f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = 550f
        ),
        label = "quick_grid_press_scale_$label"
    )

    // Dedicated lightweight Animatable states for per-icon micro-interactions
    val rotationAnim = remember { Animatable(0f) }
    val translationYAnim = remember { Animatable(0f) }
    val highlightSweepAnim = remember { Animatable(0f) }
    val glowPulseAnim = remember { Animatable(0f) }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)

                when (label) {
                    "Folders" -> {
                        coroutineScope.launch {
                            // Subtle tilt and spring-back
                            rotationAnim.animateTo(
                                targetValue = -7f,
                                animationSpec = tween(durationMillis = 80, easing = FastOutSlowInEasing)
                            )
                            rotationAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f)
                            )
                        }
                        coroutineScope.launch {
                            glowPulseAnim.snapTo(1f)
                            glowPulseAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                            )
                        }
                    }
                    "Albums" -> {
                        coroutineScope.launch {
                            // Micro disc spin rotation
                            rotationAnim.animateTo(
                                targetValue = rotationAnim.value + 45f,
                                animationSpec = spring(dampingRatio = 0.75f, stiffness = 320f)
                            )
                        }
                        coroutineScope.launch {
                            highlightSweepAnim.snapTo(0f)
                            highlightSweepAnim.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                            )
                        }
                    }
                    "Artists" -> {
                        coroutineScope.launch {
                            // Playful upward nudge and spring-back
                            translationYAnim.animateTo(
                                targetValue = -4f,
                                animationSpec = tween(durationMillis = 70, easing = FastOutSlowInEasing)
                            )
                            translationYAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(dampingRatio = 0.62f, stiffness = 450f)
                            )
                        }
                        coroutineScope.launch {
                            glowPulseAnim.snapTo(1f)
                            glowPulseAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                            )
                        }
                    }
                    "Settings" -> {
                        coroutineScope.launch {
                            // Smooth gear rotation increment
                            rotationAnim.animateTo(
                                targetValue = rotationAnim.value + 60f,
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                            )
                        }
                        coroutineScope.launch {
                            glowPulseAnim.snapTo(0.85f)
                            glowPulseAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                            )
                        }
                    }
                }

                onClick()
            }
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .liquidGlass(
                    cornerRadius = 18.dp,
                    borderWidth = 1.dp,
                    alpha = 0.14f,
                    level = GlassLevel.SECONDARY,
                    tintColor = Color(0xFFC084FC),
                    isNestedGlass = true
                ),
            contentAlignment = Alignment.Center
        ) {
            // Soft Glass Highlight Sweep / Glow Pulse Overlay on Tap
            if (glowPulseAnim.value > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(18.dp))
                        .graphicsLayer { alpha = glowPulseAnim.value * 0.28f }
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFE9D5FF),
                                    Color(0xFFC084FC).copy(alpha = 0.4f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            if (highlightSweepAnim.value > 0f && highlightSweepAnim.value < 1f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(18.dp))
                        .graphicsLayer {
                            alpha = (1f - (highlightSweepAnim.value - 0.5f).let { if (it < 0) -it else it } * 2f) * 0.35f
                        }
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.45f),
                                    Color.Transparent
                                ),
                                start = androidx.compose.ui.geometry.Offset(
                                    x = highlightSweepAnim.value * 120f,
                                    y = 0f
                                ),
                                end = androidx.compose.ui.geometry.Offset(
                                    x = highlightSweepAnim.value * 120f + 60f,
                                    y = 120f
                                )
                            )
                        )
                )
            }

            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color(0xFFD8B4FE),
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        rotationZ = rotationAnim.value + (if (label == "Folders" && isPressed) -4f else 0f)
                        translationY = translationYAnim.value
                    }
            )
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp
        )
    }
}

@Composable
fun SectionHeader(title: String) {
    Text(
        text = title,
        color = Color.White,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.SansSerif,
        letterSpacing = (-0.4).sp,
        lineHeight = 28.sp
    )
}

@Composable
fun SongGlassCard(
    title: String,
    artist: String,
    song: Song?,
    viewModel: MusicViewModel,
    isFavorite: Boolean? = null,
    onClick: () -> Unit
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val cardShape = remember { RoundedCornerShape(22.dp) }
    Column(
        modifier = Modifier
            .width(138.dp)
            .pressScaleEffect()
            .clickable {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
    ) {
        Box(
            modifier = Modifier
                .size(138.dp)
                .shadow(
                    elevation = 8.dp,
                    shape = cardShape,
                    ambientColor = Color.Black.copy(alpha = 0.30f),
                    spotColor = Color.Black.copy(alpha = 0.45f)
                )
                .clip(cardShape)
                .background(Color(0xFF121526).copy(alpha = 0.45f))
                .border(
                    width = 0.75.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.20f),
                            Color.White.copy(alpha = 0.04f)
                        )
                    ),
                    shape = cardShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (song != null) {
                SongArtwork(
                    song = song,
                    viewModel = viewModel,
                    modifier = Modifier.fillMaxSize()
                )

                val isFav = if (isFavorite != null) {
                    isFavorite
                } else {
                    val favoritePaths by viewModel.favoritePaths.collectAsStateWithLifecycle()
                    song.path in favoritePaths
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.50f))
                        .clickable {
                            viewModel.toggleFavorite(song, !isFav)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (isFav) "Favorited" else "Favorite",
                        tint = if (isFav) Color(0xFFF43F5E) else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(15.dp)
                    )
                }

                if (song.isOnline) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0F172A).copy(alpha = 0.82f))
                            .border(0.5.dp, Color(0xFF38BDF8).copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CloudQueue,
                                contentDescription = "Online Stream",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(10.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "STREAM",
                                color = Color(0xFF38BDF8),
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }
                }
            } else {
                UniqueSongPlaceholder(
                    title = title,
                    artist = artist,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = artist,
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
    }
}

// --- Common Song List Item ---
@Composable
fun SongListItem(
    song: Song,
    index: Int = 0,
    viewModel: MusicViewModel,
    modifier: Modifier = Modifier,
    isFavorite: Boolean? = null,
    onClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val songId = if (song.id.isNotBlank()) song.id else song.path
    val view = androidx.compose.ui.platform.LocalView.current
    val rowShape = remember { RoundedCornerShape(18.dp) }
    val artworkShape = remember { RoundedCornerShape(14.dp) }

    Row(
        modifier = modifier
            .staggeredEntranceEffect(index = index, offsetY = 10.dp, key = "song:$songId")
            .fillMaxWidth()
            .clip(rowShape)
            .pressScaleEffect(0.98f)
            .liquidGlass(cornerRadius = 18.dp, borderWidth = 0.75.dp, alpha = 0.04f, level = GlassLevel.SECONDARY)
            .clickable {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
            .padding(vertical = 10.dp, horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .shadow(
                    elevation = 4.dp,
                    shape = artworkShape,
                    ambientColor = Color.Black.copy(alpha = 0.25f),
                    spotColor = Color.Black.copy(alpha = 0.35f)
                )
                .clip(artworkShape)
                .border(0.75.dp, Color.White.copy(alpha = 0.2f), artworkShape),
            contentAlignment = Alignment.Center
        ) {
            SongArtwork(
                song = song,
                viewModel = viewModel,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 19.sp,
                letterSpacing = (-0.1).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (song.isOnline) {
                    Icon(
                        imageVector = Icons.Default.CloudQueue,
                        contentDescription = "Online Stream",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier
                            .size(14.dp)
                            .padding(end = 4.dp)
                    )
                }
                Text(
                    text = song.artist,
                    color = if (song.isOnline) Color(0xFFBAE6FD).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.50f),
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    letterSpacing = 0.1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Text(
            text = song.formattedDuration,
            color = Color.White.copy(alpha = 0.40f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(end = 4.dp)
        )

        val isFav = if (isFavorite != null) {
            isFavorite
        } else {
            val favoritePaths by viewModel.favoritePaths.collectAsStateWithLifecycle()
            song.path in favoritePaths
        }

        IconButton(
            onClick = {
                viewModel.toggleFavorite(song, !isFav)
            },
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = if (isFav) "Favorited" else "Favorite",
                tint = if (isFav) Color(0xFFF43F5E) else Color.White.copy(alpha = 0.40f),
                modifier = Modifier.size(19.dp)
            )
        }

        IconButton(
            onClick = onMoreClick,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = "Actions",
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// --- Liquid Glass Pull to Refresh Container ---
@Composable
fun LiquidGlassPullToRefresh(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val view = androidx.compose.ui.platform.LocalView.current
    val triggerDistance = 64.dp
    val triggerPx = with(density) { triggerDistance.toPx() }
    val maxDragPx = with(density) { 120.dp.toPx() }

    var pullDistance by remember { mutableFloatStateOf(0f) }
    var hasTriggeredHaptic by remember { mutableStateOf(false) }

    val animatedOffset by animateFloatAsState(
        targetValue = if (isRefreshing) triggerPx else pullDistance,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "pull_to_refresh_offset"
    )

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y < 0 && pullDistance > 0f) {
                    val consumed = available.y.coerceAtLeast(-pullDistance)
                    pullDistance += consumed
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0) {
                    val resistance = (1f - (pullDistance / maxDragPx).coerceIn(0f, 0.85f)) * 0.5f
                    val newDistance = (pullDistance + available.y * resistance).coerceIn(0f, maxDragPx)
                    val consumedY = newDistance - pullDistance
                    pullDistance = newDistance

                    if (pullDistance >= triggerPx && !hasTriggeredHaptic && !isRefreshing) {
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        hasTriggeredHaptic = true
                    } else if (pullDistance < triggerPx) {
                        hasTriggeredHaptic = false
                    }

                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pullDistance >= triggerPx && !isRefreshing) {
                    onRefresh()
                }
                pullDistance = 0f
                hasTriggeredHaptic = false
                return Velocity.Zero
            }
        }
    }

    val pullProgress = (animatedOffset / triggerPx).coerceIn(0f, 1f)
    val indicatorVisible = animatedOffset > 6.dp.value || isRefreshing

    val pullBackdropState = rememberLiquidGlassBackdropState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropSource(pullBackdropState)
                .graphicsLayer {
                    translationY = animatedOffset * 0.42f
                }
        ) {
            content()
        }

        if (indicatorVisible) {
            val scale = (0.75f + 0.25f * pullProgress).coerceIn(0.75f, 1f)
            val alpha = (pullProgress * 1.3f).coerceIn(0f, 1f)

            CompositionLocalProvider(LocalContentGlassBackdrop provides pullBackdropState) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset { IntOffset(0, (animatedOffset * 0.7f - 6.dp.toPx()).toInt()) }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            this.alpha = alpha
                        }
                        .clip(RoundedCornerShape(22.dp))
                        .liquidGlass(
                            cornerRadius = 22.dp,
                            borderWidth = 1.dp,
                            alpha = 0.34f,
                            level = GlassLevel.FLOATING
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (isRefreshing) {
                        RefreshSyncSpinIcon()
                    } else {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = "Sync Library",
                            tint = Color(0xFFC084FC),
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer { rotationZ = pullProgress * 280f }
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            isRefreshing -> "Syncing library..."
                            pullDistance >= triggerPx -> "Release to refresh"
                            else -> "Pull to refresh"
                        },
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-0.1).sp
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun RefreshSyncSpinIcon() {
    val infiniteTransition = rememberInfiniteTransition(label = "refresh_spin")
    val spinningAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin_angle"
    )
    Icon(
        imageVector = Icons.Default.Sync,
        contentDescription = "Sync Library",
        tint = Color(0xFFC084FC),
        modifier = Modifier
            .size(16.dp)
            .graphicsLayer { rotationZ = spinningAngle }
    )
}

// --- Songs Screen is implemented in SongsView.kt ---

// --- Albums Screen ---
@Composable
fun AlbumsScreen(viewModel: MusicViewModel, onSongSelected: () -> Unit, bottomPadding: Dp = 110.dp) {
    val songs by viewModel.allSongs.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val albums = remember(songs) {
        songs.groupBy { it.album }
    }
    val gridState = rememberLazyGridState()
    val albumNames = remember(albums) { albums.keys.toList() }

    LiquidGlassPullToRefresh(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refreshLibrary() }
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = bottomPadding + 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(albumNames, key = { _, albumName -> albumName }) { index, albumName ->
                val albumSongs = albums[albumName] ?: emptyList()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .staggeredEntranceEffect(index = index, baseDelayMs = 45, offsetY = 14.dp, key = albumName)
                        .clip(RoundedCornerShape(24.dp))
                        .pressScaleEffect(pressedScale = 0.985f)
                        .clickable {
                            viewModel.playbackManager.setPlaybackOriginContext("album")
                            viewModel.playbackManager.setQueue(albumSongs, 0)
                            onSongSelected()
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF121526).copy(alpha = 0.45f))
                            .border(
                                width = 0.75.dp,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.18f),
                                        Color.White.copy(alpha = 0.04f)
                                    )
                                ),
                                shape = RoundedCornerShape(24.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val firstSong = albumSongs.firstOrNull()
                        if (firstSong != null) {
                            SongArtwork(
                                song = firstSong,
                                viewModel = viewModel,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Image(
                                painter = painterResource(id = R.drawable.logo),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(24.dp))
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = albumName,
                        color = Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 18.sp,
                        letterSpacing = (-0.2).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = "${albumSongs.size} Songs",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 12.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        }
    }
}

// --- Artist Profile Screen ---
@Composable
fun ArtistProfileScreen(
    artist: com.example.data.OnlineArtist,
    viewModel: MusicViewModel,
    onBack: () -> Unit,
    onSongSelected: () -> Unit,
    onMoreClick: (Song) -> Unit,
    isBackEnabled: Boolean = true
) {
    val selectedArtistSongs by viewModel.selectedArtistSongs.collectAsStateWithLifecycle()
    val isSongsLoading by viewModel.isSelectedArtistSongsLoading.collectAsStateWithLifecycle()
    val allOnlinePublishedSongs by viewModel.allOnlinePublishedSongs.collectAsStateWithLifecycle()
    val adminSongs by viewModel.adminSongs.collectAsStateWithLifecycle()

    // Requirement 11: Authoritative query SELECT * FROM public.songs WHERE artist_id = '<ARTIST_UUID>'
    LaunchedEffect(artist.id) {
        viewModel.loadSongsForArtist(artist.id)
    }

    val artistSongs = remember(artist.id, selectedArtistSongs, allOnlinePublishedSongs, adminSongs) {
        if (selectedArtistSongs.isNotEmpty()) {
            selectedArtistSongs
        } else {
            (allOnlinePublishedSongs + adminSongs)
                .distinctBy { it.id.ifBlank { it.path } }
                .filter { it.artistId == artist.id }
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    val filteredSongs = remember(artistSongs, searchQuery) {
        if (searchQuery.isBlank()) artistSongs
        else artistSongs.filter { it.title.contains(searchQuery, ignoreCase = true) }
    }

    val predictiveProgress = remember { Animatable(0f) }
    var predictiveEdgeSign by remember { mutableFloatStateOf(1f) }
    val latestOnBack by rememberUpdatedState(onBack)

    PredictiveBackHandler(enabled = isBackEnabled) { progress ->
        try {
            progress.collect { backEvent ->
                predictiveEdgeSign = if (backEvent.swipeEdge == 1) -1f else 1f
                predictiveProgress.snapTo(backEvent.progress.coerceIn(0f, 1f))
            }
            predictiveProgress.snapTo(0f)
            latestOnBack()
        } catch (e: CancellationException) {
            predictiveProgress.animateTo(
                targetValue = 0f,
                animationSpec = GestureSprings.PredictiveBackRecover
            )
            throw e
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = predictiveProgress.value
                val s = 1f - (p * 0.045f)
                scaleX = s
                scaleY = s
                translationX = p * 32.dp.toPx() * predictiveEdgeSign
                alpha = 1f - (p * 0.14f)
            }
            .background(Color(0xFF0F172A))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header Section
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
            ) {
                // Background Gradient from Cover
                if (!artist.imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = artist.imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0.4f }
                    )
                }
                
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xFF0F172A)),
                                startY = 100f
                            )
                        )
                )

                // Back Button
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .padding(top = 40.dp, start = 12.dp)
                        .background(Color.Black.copy(alpha = 0.3f), CircleShape)
                        .align(Alignment.TopStart)
                ) {
                    Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                }

                // Content
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 24.dp, vertical = 20.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(100.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1E293B))
                        ) {
                            if (!artist.imageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = artist.imageUrl,
                                    contentDescription = artist.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.5f),
                                    modifier = Modifier.align(Alignment.Center).size(48.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Column {
                            if (artist.isFeatured) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFFFBBF24).copy(alpha = 0.2f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(12.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Featured Artist", color = Color(0xFFFBBF24), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                            Text(
                                text = artist.name,
                                color = Color.White,
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${artistSongs.size} Songs",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 14.sp
                            )
                            if (!artist.bio.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = artist.bio,
                                    color = Color.White.copy(alpha = 0.75f),
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Controls & Search
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search ${artist.name}...", fontSize = 14.sp) },
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Search, contentDescription = "Search", tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color.White.copy(alpha = 0.5f))
                            }
                        }
                    } else null,
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFF1E293B),
                        unfocusedContainerColor = Color(0xFF1E293B),
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                )

                Spacer(modifier = Modifier.width(16.dp))

                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF38BDF8))
                        .clickable(enabled = artistSongs.isNotEmpty()) {
                            viewModel.playbackManager.setPlaybackOriginContext("artist")
                            viewModel.playbackManager.setQueue(artistSongs, 0, autoPlay = true)
                            onSongSelected()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play All",
                        tint = Color.Black,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            // Songs List
            if (isSongsLoading && artistSongs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF38BDF8), modifier = Modifier.size(36.dp), strokeWidth = 3.dp)
                }
            } else if (filteredSongs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.MusicOff, contentDescription = null, tint = Color.White.copy(alpha = 0.3f), modifier = Modifier.size(64.dp))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(if (searchQuery.isNotEmpty()) "No songs found" else "No songs assigned yet", color = Color.White.copy(alpha = 0.5f))
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    contentPadding = PaddingValues(bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    itemsIndexed(filteredSongs, key = { _, s -> if (s.id.isNotBlank()) s.id else s.path }) { index, song ->
                        val itemId = if (song.id.isNotBlank()) song.id else song.path

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .staggeredEntranceEffect(index = index, offsetY = 14.dp, key = "artist:$itemId")
                                .liquidGlass(cornerRadius = 16.dp, alpha = 0.06f, refractBackdrop = false)
                                .clickable {
                                    viewModel.playbackManager.setPlaybackOriginContext("artist")
                                    viewModel.playbackManager.setQueue(filteredSongs, index, autoPlay = true)
                                    onSongSelected()
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${index + 1}",
                                color = Color.White.copy(alpha = 0.4f),
                                fontSize = 12.sp,
                                modifier = Modifier.width(24.dp),
                                textAlign = TextAlign.Center
                            )
                            SongArtwork(
                                song = song,
                                viewModel = viewModel,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = song.title,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = song.artist,
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onMoreClick(song) }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- Artists Screen ---
@Composable
fun ArtistsScreen(viewModel: MusicViewModel, onSongSelected: () -> Unit, bottomPadding: Dp = 110.dp) {
    val artists by viewModel.adminArtists.collectAsStateWithLifecycle()
    val songs by viewModel.allSongs.collectAsStateWithLifecycle()
    val onlineSongs by viewModel.allOnlinePublishedSongs.collectAsStateWithLifecycle()
    val adminSongs by viewModel.adminSongs.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val isLoading by viewModel.isAdminArtistsLoading.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val isAdmin = currentUser?.isAdmin == true &&
        com.example.firebase.FirebaseManager.isAdminEmail(currentUser?.email)

    LaunchedEffect(isAdmin) {
        viewModel.loadAdminArtists()
        viewModel.loadAllOnlinePublishedSongs(force = false)
        if (isAdmin) {
            viewModel.loadAdminSongs()
        }
    }

    val allKnownSongs = remember(songs, onlineSongs, adminSongs) {
        (onlineSongs + adminSongs + songs).distinctBy { it.id.ifBlank { it.path } }
    }

    // Map song counts strictly by artist_id = artist.id
    val artistSongCounts = remember(artists, allKnownSongs) {
        artists.associate { artist ->
            artist.id to allKnownSongs.filter { it.artistId == artist.id }
        }
    }

    LiquidGlassPullToRefresh(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refreshLibrary() }
    ) {
        if (artists.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isLoading) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color(0xFF38BDF8), modifier = Modifier.size(36.dp), strokeWidth = 3.dp)
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("Loading artists...", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(cornerRadius = 24.dp, alpha = 0.08f)
                            .padding(28.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.5f),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "No artists yet",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Artists added in Admin will appear here with their catalog.",
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                contentPadding = PaddingValues(bottom = bottomPadding + 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(artists, key = { _, artist -> artist.id }) { index, artist ->
                    val artistSongs = artistSongCounts[artist.id] ?: emptyList()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .staggeredEntranceEffect(index = index, baseDelayMs = 45, offsetY = 12.dp, key = artist.id)
                            .clip(RoundedCornerShape(20.dp))
                            .pressScaleEffect(pressedScale = 0.985f)
                            .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.06f, level = GlassLevel.SECONDARY)
                            .clickable {
                                viewModel.selectOnlineArtist(artist)
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Artist Photo
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!artist.imageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = artist.imageUrl,
                                    contentDescription = artist.name,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.White.copy(alpha = 0.1f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = null,
                                        tint = Color(0xFFC084FC),
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = artist.name,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    lineHeight = 20.sp,
                                    letterSpacing = (-0.2).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (artist.isFeatured) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFFFBBF24).copy(alpha = 0.2f))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text("Featured", color = Color(0xFFFBBF24), fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            if (!artist.bio.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = artist.bio,
                                    color = Color.White.copy(alpha = 0.5f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${artistSongs.size} Tracks",
                                color = Color.White.copy(alpha = 0.45f),
                                fontSize = 12.5.sp,
                                lineHeight = 16.sp
                            )
                        }
                        if (artistSongs.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    viewModel.playbackManager.setPlaybackOriginContext("artist")
                                    viewModel.playbackManager.setQueue(artistSongs, 0)
                                    onSongSelected()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Play ${artist.name}",
                                    tint = Color.White.copy(alpha = 0.8f),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- Folders Screen ---
@Composable
fun FoldersScreen(viewModel: MusicViewModel, onSongSelected: () -> Unit, bottomPadding: Dp = 110.dp) {
    val songs by viewModel.allSongs.collectAsStateWithLifecycle()
    val folders = remember(songs) {
        songs.groupBy { song ->
            File(song.path).parentFile?.name ?: "Root Storage"
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(folders.keys.toList(), key = { it }) { folderName ->
            val folderSongs = folders[folderName] ?: emptyList()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .pressScaleEffect(0.98f)
                    .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.06f, level = GlassLevel.SECONDARY)
                    .clickable {
                        viewModel.playbackManager.setPlaybackOriginContext("library")
                        viewModel.playbackManager.setQueue(folderSongs, 0)
                        onSongSelected()
                    }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .liquidGlass(
                            cornerRadius = 14.dp,
                            borderWidth = 0.75.dp,
                            alpha = 0.12f,
                            level = GlassLevel.SECONDARY,
                            tintColor = Color(0xFFC084FC),
                            isNestedGlass = true
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = Color(0xFFD8B4FE),
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folderName,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 20.sp,
                        letterSpacing = (-0.2).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${folderSongs.size} Audio files",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp
                    )
                }
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.4f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

// --- Helper Entity Mappers ---
fun com.example.data.FavoriteEntity.toSong(): Song {
    val isCloud = this.isOnline ||
            this.songPath.startsWith("http://") ||
            this.songPath.startsWith("https://")
    return Song(
        id = this.songPath,
        path = this.songPath,
        title = this.title,
        artist = this.artist,
        duration = this.duration,
        album = this.album,
        genre = this.genre,
        artworkUri = this.artworkUri,
        audioUrl = this.audioUrl ?: if (isCloud) this.songPath else null,
        sourceType = if (isCloud) com.example.data.SongSourceType.ONLINE else com.example.data.SongSourceType.LOCAL
    )
}

fun com.example.data.PlaybackHistoryEntity.toSong(): Song {
    val isCloud = this.sourceType.equals("CLOUD", ignoreCase = true) ||
            this.songPath.startsWith("http://") ||
            this.songPath.startsWith("https://")
    return Song(
        id = if (this.songId.isNotBlank()) this.songId else this.songPath,
        path = this.localUri ?: this.songPath,
        title = this.title,
        artist = this.artist,
        duration = this.duration,
        album = this.album,
        genre = if (isCloud) "Cloud Stream" else "Local History",
        artworkUri = this.artworkUrl,
        audioUrl = this.cloudAudioUrl ?: if (isCloud) this.songPath else null,
        sourceType = if (isCloud) com.example.data.SongSourceType.ONLINE else com.example.data.SongSourceType.LOCAL
    )
}

fun com.example.data.PlaylistSongEntity.toSong(): Song {
    val isCloud = this.isOnline ||
            this.songPath.startsWith("http://") ||
            this.songPath.startsWith("https://")
    return Song(
        id = if (this.r2ObjectKey?.isNotBlank() == true) this.r2ObjectKey else this.songPath,
        path = this.audioUrl ?: this.songPath,
        title = this.title,
        artist = this.artist,
        duration = this.duration,
        album = this.album,
        genre = "Playlist",
        artworkUri = this.artworkUri,
        audioUrl = this.audioUrl ?: if (isCloud) this.songPath else null,
        r2ObjectKey = this.r2ObjectKey,
        sourceType = if (isCloud) com.example.data.SongSourceType.ONLINE else com.example.data.SongSourceType.LOCAL
    )
}

// --- Playlist Cover Collage ---
@Composable
fun PlaylistCoverCollage(
    songs: List<Song>,
    viewModel: MusicViewModel,
    coverPath: String?,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.clip(RoundedCornerShape(16.dp))) {
        if (!coverPath.isNullOrBlank()) {
            AsyncImage(
                model = coverPath,
                contentDescription = "Playlist Cover",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (songs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFFC084FC).copy(alpha = 0.4f), Color(0xFF6366F1).copy(alpha = 0.4f))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlaylistPlay,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }
        } else if (songs.size < 4) {
            SongArtwork(
                song = songs.first(),
                viewModel = viewModel,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.weight(1f)) {
                    SongArtwork(song = songs[0], viewModel = viewModel, modifier = Modifier.weight(1f).fillMaxHeight())
                    SongArtwork(song = songs[1], viewModel = viewModel, modifier = Modifier.weight(1f).fillMaxHeight())
                }
                Row(modifier = Modifier.weight(1f)) {
                    SongArtwork(song = songs[2], viewModel = viewModel, modifier = Modifier.weight(1f).fillMaxHeight())
                    SongArtwork(song = songs[3], viewModel = viewModel, modifier = Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

// --- Playlist Representation ---
sealed class SelectedPlaylist {
    data class Custom(val playlist: PlaylistEntity, val songs: List<Song>) : SelectedPlaylist()
    data class Smart(val id: String, val name: String, val songs: List<Song>, val icon: ImageVector, val brush: Brush) : SelectedPlaylist()
}

fun <T> List<T>.swapElements(index1: Int, index2: Int): List<T> {
    if (index1 < 0 || index1 >= this.size || index2 < 0 || index2 >= this.size) return this
    val newList = this.toMutableList()
    val tmp = newList[index1]
    newList[index1] = newList[index2]
    newList[index2] = tmp
    return newList
}

// --- Playlist Detail View ---
@Composable
fun PlaylistDetailView(
    selected: SelectedPlaylist,
    viewModel: MusicViewModel,
    onBack: () -> Unit,
    onSongSelected: () -> Unit,
    isBackEnabled: Boolean = true
) {
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val allSongs by viewModel.allSongs.collectAsStateWithLifecycle()

    val playlistSongs = remember { mutableStateListOf<Song>() }
    val customPlaylistSongs = remember { mutableStateListOf<com.example.data.PlaylistSongEntity>() }

    var playlistName by remember { mutableStateOf("") }
    var playlistCoverPath by remember { mutableStateOf<String?>(null) }
    val isCustom = selected is SelectedPlaylist.Custom

    when (selected) {
        is SelectedPlaylist.Custom -> {
            val dbSongs by viewModel.getPlaylistSongs(selected.playlist.id).collectAsStateWithLifecycle(initialValue = emptyList())
            LaunchedEffect(dbSongs) {
                customPlaylistSongs.clear()
                customPlaylistSongs.addAll(dbSongs)
                playlistSongs.clear()
                playlistSongs.addAll(dbSongs.map { it.toSong() })
            }
            LaunchedEffect(selected.playlist) {
                playlistName = selected.playlist.name
                playlistCoverPath = selected.playlist.coverPath
            }
        }
        is SelectedPlaylist.Smart -> {
            LaunchedEffect(selected.songs) {
                playlistSongs.clear()
                playlistSongs.addAll(selected.songs)
            }
            playlistName = selected.name
        }
    }

    var isReorderMode by remember { mutableStateOf(false) }
    var showAddSongsSheet by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    BackHandler(enabled = isBackEnabled, onBack = onBack)

    val filteredSongs by remember {
        derivedStateOf {
            if (searchQuery.isBlank()) playlistSongs.toList()
            else playlistSongs.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                it.artist.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    val totalDurationMs by remember {
        derivedStateOf { playlistSongs.sumOf { it.duration } }
    }
    val formattedTotalDuration = remember(totalDurationMs) {
        val totalSecs = totalDurationMs / 1000
        val hrs = totalSecs / 3600
        val mins = (totalSecs % 3600) / 60
        if (hrs > 0) {
            String.format("%dh %dm", hrs, mins)
        } else {
            String.format("%dm", mins)
        }
    }

    // Cover Image Picker
    val coverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        uri?.let {
            if (selected is SelectedPlaylist.Custom) {
                viewModel.updatePlaylistCover(selected.playlist.id, it.toString())
                Toast.makeText(context, "Cover updated successfully!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Rename dialog
    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Playlist", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text("New Playlist Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.White.copy(alpha = 0.05f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )

                    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
                    val nameExists = playlists.any { it.name.equals(newName, ignoreCase = true) && (selected as? SelectedPlaylist.Custom)?.playlist?.id != it.id }
                    if (nameExists) {
                        Text("A playlist with this name already exists", color = Color(0xFFFCA5A5), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                val playlists by viewModel.playlists.collectAsStateWithLifecycle()
                val nameExists = playlists.any { it.name.equals(newName, ignoreCase = true) && (selected as? SelectedPlaylist.Custom)?.playlist?.id != it.id }
                Button(
                    onClick = {
                        if (newName.isNotBlank() && !nameExists && selected is SelectedPlaylist.Custom) {
                            viewModel.renamePlaylist(selected.playlist.id, newName) { success ->
                                if (success) {
                                    Toast.makeText(context, "Playlist renamed successfully!", Toast.LENGTH_SHORT).show()
                                    showRenameDialog = false
                                } else {
                                    Toast.makeText(context, "Duplicate name error!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    enabled = newName.isNotBlank() && !nameExists,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC))
                ) {
                    Text("Rename", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel", color = Color.White.copy(alpha = 0.6f)) }
            },
            containerColor = Color(0xFF0F172A)
        )
    }

    // Add songs dialog
    if (showAddSongsSheet) {
        AlertDialog(
            onDismissRequest = { showAddSongsSheet = false },
            title = { Text("Add Songs to Playlist", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                var addSearchQuery by remember { mutableStateOf("") }
                val filteredLibrary = remember(allSongs, addSearchQuery) {
                    if (addSearchQuery.isBlank()) allSongs
                    else allSongs.filter {
                        it.title.contains(addSearchQuery, ignoreCase = true) ||
                        it.artist.contains(addSearchQuery, ignoreCase = true)
                    }
                }
                val selectedSongs = remember { mutableStateListOf<Song>() }
                var allowDuplicates by remember { mutableStateOf(false) }

                Column(modifier = Modifier.fillMaxWidth().height(400.dp)) {
                    OutlinedTextField(
                        value = addSearchQuery,
                        onValueChange = { addSearchQuery = it },
                        placeholder = { Text("Search songs in library...", color = Color.White.copy(alpha = 0.4f)) },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.White.copy(alpha = 0.05f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = allowDuplicates,
                            onCheckedChange = { allowDuplicates = it },
                            colors = CheckboxDefaults.colors(checkedColor = Color(0xFFC084FC))
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Allow duplicate songs", color = Color.White, fontSize = 14.sp)
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(filteredLibrary, key = { song -> if (song.id.isNotBlank()) song.id else song.path }) { song ->
                            val songId = if (song.id.isNotBlank()) song.id else song.path
                            val isSelected = selectedSongs.contains(song)
                            val alreadyInPlaylist = playlistSongs.any { it.path == song.path }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .staggeredEntranceEffect(offsetY = 14.dp, key = "add:$songId")
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                                    .clickable {
                                        if (isSelected) selectedSongs.remove(song) else selectedSongs.add(song)
                                    }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SongArtwork(song = song, viewModel = viewModel, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)))
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(song.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(song.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (alreadyInPlaylist && !allowDuplicates) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("(Already in playlist)", color = Color(0xFFFCA5A5), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = {
                                        if (isSelected) selectedSongs.remove(song) else selectedSongs.add(song)
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = Color(0xFFC084FC))
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showAddSongsSheet = false }) {
                            Text("Cancel", color = Color.White.copy(alpha = 0.6f))
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Button(
                            onClick = {
                                if (selectedSongs.isNotEmpty() && selected is SelectedPlaylist.Custom) {
                                    viewModel.addSongsToPlaylist(
                                        selected.playlist.id,
                                        selectedSongs,
                                        allowDuplicates
                                    ) { added, skipped ->
                                        Toast.makeText(
                                            context,
                                            "Added $added songs! ${if (skipped > 0) "Skipped $skipped duplicates." else ""}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        showAddSongsSheet = false
                                    }
                                } else {
                                    showAddSongsSheet = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC))
                        ) {
                            Text("Add Selected (${selectedSongs.size})", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {},
            containerColor = Color(0xFF0F172A)
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top Action Bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AnimatedTactileIconButton(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    iconSize = 24.dp
                )

                Text(
                    text = if (isCustom) "Custom Playlist" else "Smart Playlist",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Row {
                    if (isCustom) {
                        AnimatedTactileIconButton(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Rename",
                            onClick = {
                                newName = playlistName
                                showRenameDialog = true
                            },
                            iconSize = 22.dp,
                            rotationDeg = 20f
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
            }
        }

        // Header Card (Liquid Glass)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 24.dp, alpha = 0.08f)
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Cover Collage with picker trigger
                    Box(
                        modifier = Modifier
                            .size(110.dp)
                            .clickable(enabled = isCustom) {
                                coverPickerLauncher.launch("image/*")
                            }
                    ) {
                        PlaylistCoverCollage(
                            songs = playlistSongs,
                            viewModel = viewModel,
                            coverPath = playlistCoverPath,
                            modifier = Modifier.fillMaxSize()
                        )

                        if (isCustom) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.3f))
                                    .padding(6.dp),
                                contentAlignment = Alignment.BottomEnd
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PhotoCamera,
                                    contentDescription = "Change Cover",
                                    tint = Color.White.copy(alpha = 0.8f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playlistName,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "$formattedTotalDuration • ${playlistSongs.size} tracks",
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 13.sp
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Play Button
                            IconButton(
                                onClick = {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                    if (playlistSongs.isNotEmpty()) {
                                        val ctxId = if (selected is SelectedPlaylist.Custom) selected.playlist.id.toString() else (selected as SelectedPlaylist.Smart).id
                                        viewModel.playbackManager.setPlaybackOriginContext("playlist", ctxId, playlistName)
                                        viewModel.playbackManager.setQueue(playlistSongs, 0)
                                        onSongSelected()
                                    } else {
                                        Toast.makeText(context, "Playlist is empty!", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFC084FC))
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.Black)
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            // Shuffle Button
                            IconButton(
                                onClick = {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                    if (playlistSongs.isNotEmpty()) {
                                        val ctxId = if (selected is SelectedPlaylist.Custom) selected.playlist.id.toString() else (selected as SelectedPlaylist.Smart).id
                                        viewModel.playbackManager.setPlaybackOriginContext("playlist", ctxId, playlistName)
                                        viewModel.playbackManager.setQueue(playlistSongs.shuffled(), 0)
                                        onSongSelected()
                                    } else {
                                        Toast.makeText(context, "Playlist is empty!", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.1f))
                                    .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                            ) {
                                Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Advanced Queue operations
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        if (playlistSongs.isNotEmpty()) {
                            playlistSongs.forEach { viewModel.playbackManager.addToQueue(it) }
                            Toast.makeText(context, "Added ${playlistSongs.size} songs to queue", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Queue, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Queue", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        if (playlistSongs.isNotEmpty()) {
                            val reversed = playlistSongs.reversed()
                            reversed.forEach { viewModel.playbackManager.playNext(it) }
                            Toast.makeText(context, "${playlistSongs.size} songs set to play next", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Play Next", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Actions & Search Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Search Inside Playlist
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search songs in playlist...", color = Color.White.copy(alpha = 0.4f), fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(16.dp)) },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.White.copy(alpha = 0.05f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.width(8.dp))

                if (isCustom) {
                    // Add Songs trigger
                    IconButton(
                        onClick = { showAddSongsSheet = true },
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFC084FC).copy(alpha = 0.15f))
                    ) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = "Add Songs", tint = Color(0xFFC084FC))
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // Reorder Mode toggle
                    IconButton(
                        onClick = { isReorderMode = !isReorderMode },
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isReorderMode) Color(0xFFC084FC) else Color.White.copy(alpha = 0.08f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapVert,
                            contentDescription = "Reorder",
                            tint = if (isReorderMode) Color.Black else Color.White
                        )
                    }
                }
            }
        }

        // Playlist Tracks List or Empty State
        if (filteredSongs.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.05f))
                                .border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.QueueMusic,
                                contentDescription = null,
                                tint = Color(0xFFC084FC),
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (searchQuery.isNotEmpty()) "No matching tracks found" else "This playlist is empty",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (searchQuery.isNotEmpty()) "Try searching with a different keyword." else "Add songs from your library to fill this custom playlist.",
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = filteredSongs,
                key = { index, song -> "${if (song.id.isNotBlank()) song.id else song.path}_$index" }
            ) { index, song ->
                val itemId = "${if (song.id.isNotBlank()) song.id else song.path}_$index"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .staggeredEntranceEffect(index = index, offsetY = 14.dp, key = "pl:$itemId")
                        .liquidGlass(cornerRadius = 16.dp, alpha = 0.06f, refractBackdrop = false)
                        .clickable {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            val ctxId = if (selected is SelectedPlaylist.Custom) selected.playlist.id.toString() else (selected as SelectedPlaylist.Smart).id
                            viewModel.playbackManager.setPlaybackOriginContext("playlist", ctxId, playlistName)
                            viewModel.playbackManager.setQueue(filteredSongs, index)
                            onSongSelected()
                        }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${index + 1}",
                        color = Color.White.copy(alpha = 0.4f),
                        fontSize = 12.sp,
                        modifier = Modifier.width(24.dp),
                        textAlign = TextAlign.Center
                    )

                    SongArtwork(
                        song = song,
                        viewModel = viewModel,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = song.artist,
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Reorder controls when reorder mode is active
                    if (isReorderMode && isCustom) {
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                val swapped = customPlaylistSongs.swapElements(index, index - 1)
                                viewModel.reorderSongsInPlaylist(selected.playlist.id, swapped)
                            },
                            enabled = index > 0,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up", tint = if (index > 0) Color.White else Color.White.copy(alpha = 0.2f), modifier = Modifier.size(16.dp))
                        }

                        IconButton(
                            onClick = {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                val swapped = customPlaylistSongs.swapElements(index, index + 1)
                                viewModel.reorderSongsInPlaylist(selected.playlist.id, swapped)
                            },
                            enabled = index < customPlaylistSongs.size - 1,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down", tint = if (index < customPlaylistSongs.size - 1) Color.White else Color.White.copy(alpha = 0.2f), modifier = Modifier.size(16.dp))
                        }
                    } else if (isCustom) {
                        // Delete from playlist only
                        IconButton(onClick = {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            val record = customPlaylistSongs.getOrNull(index)
                            if (record != null) {
                                viewModel.removeSongFromPlaylistById(record.id)
                                Toast.makeText(context, "Removed from playlist", Toast.LENGTH_SHORT).show()
                            }
                        }) {
                            Icon(imageVector = Icons.Default.Delete, contentDescription = "Remove", tint = Color.Red.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
                        }
                    } else {
                        Text(
                            text = song.formattedDuration,
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

// --- Playlists Screen ---
@Composable
fun PlaylistsScreen(
    viewModel: MusicViewModel,
    onSongSelected: () -> Unit,
    bottomPadding: Dp = 110.dp,
    isTabActive: Boolean = true,
    onNestedDetailStateChanged: (Boolean) -> Unit = {}
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val allSongs by viewModel.allSongs.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val mostPlayed by viewModel.mostPlayed.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current

    var selectedPlaylistKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var isPlaylistReorderMode by remember { mutableStateOf(false) }
    var isCommunityDetailOpen by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val latestOnNestedDetailStateChanged by rememberUpdatedState(onNestedDetailStateChanged)
    LaunchedEffect(isTabActive, selectedPlaylistKey, isPlaylistReorderMode, isCommunityDetailOpen) {
        latestOnNestedDetailStateChanged(
            isTabActive && (selectedPlaylistKey != null || isPlaylistReorderMode || isCommunityDetailOpen)
        )
    }
    DisposableEffect(Unit) {
        onDispose { latestOnNestedDetailStateChanged(false) }
    }

    // Dynamic smart playlist songs computation
    val favoriteSongs = remember(favorites) {
        favorites.map { it.toSong() }
    }

    val recentSongs = remember(recentlyPlayed) {
        recentlyPlayed.map { it.toSong() }
    }

    val mostPlayedSongs = remember(mostPlayed) {
        mostPlayed.map { it.toSong() }
    }

    val recentlyAddedSongs by produceState(initialValue = emptyList<Song>(), key1 = allSongs) {
        value = withContext(Dispatchers.IO) {
            allSongs.sortedByDescending {
                try { File(it.path).lastModified() } catch (e: Exception) { 0L }
            }.take(30)
        }
    }

    val neverPlayedSongs = remember(allSongs, recentlyPlayed) {
        val playedPaths = recentlyPlayed.map { it.songPath }.toSet()
        allSongs.filter { it.path !in playedPaths }
    }

    val lastPlayedSongs = remember(recentlyPlayed) {
        recentlyPlayed.map { it.toSong() }.take(15)
    }

    val favBrush = remember { Brush.linearGradient(colors = listOf(Color(0xFFEF4444), Color(0xFFB91C1C))) }
    val recentBrush = remember { Brush.linearGradient(colors = listOf(Color(0xFF14B8A6), Color(0xFF0F766E))) }
    val mostBrush = remember { Brush.linearGradient(colors = listOf(Color(0xFFF59E0B), Color(0xFFB45309))) }
    val addedBrush = remember { Brush.linearGradient(colors = listOf(Color(0xFF8B5CF6), Color(0xFF6D28D9))) }
    val lastBrush = remember { Brush.linearGradient(colors = listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8))) }
    val neverBrush = remember { Brush.linearGradient(colors = listOf(Color(0xFF6B7280), Color(0xFF374151))) }

    // List of Smart Playlists
    val smartPlaylists = remember(
        favoriteSongs,
        recentSongs,
        mostPlayedSongs,
        recentlyAddedSongs,
        lastPlayedSongs,
        neverPlayedSongs
    ) {
        listOf(
            SelectedPlaylist.Smart(
                id = "favorites",
                name = "Favorites",
                songs = favoriteSongs,
                icon = Icons.Default.Favorite,
                brush = favBrush
            ),
            SelectedPlaylist.Smart(
                id = "recent",
                name = "Recently Played",
                songs = recentSongs,
                icon = Icons.Default.History,
                brush = recentBrush
            ),
            SelectedPlaylist.Smart(
                id = "most",
                name = "Most Played",
                songs = mostPlayedSongs,
                icon = Icons.Default.Star,
                brush = mostBrush
            ),
            SelectedPlaylist.Smart(
                id = "added",
                name = "Recently Added",
                songs = recentlyAddedSongs,
                icon = Icons.Default.CalendarToday,
                brush = addedBrush
            ),
            SelectedPlaylist.Smart(
                id = "last",
                name = "Last Played",
                songs = lastPlayedSongs,
                icon = Icons.Default.PlayArrow,
                brush = lastBrush
            ),
            SelectedPlaylist.Smart(
                id = "never",
                name = "Never Played",
                songs = neverPlayedSongs,
                icon = Icons.Default.MusicNote,
                brush = neverBrush
            )
        )
    }

    val selectedPlaylist = remember(selectedPlaylistKey, smartPlaylists, playlists) {
        val key = selectedPlaylistKey ?: return@remember null
        when {
            key.startsWith("smart:") -> {
                val id = key.removePrefix("smart:")
                smartPlaylists.firstOrNull { it.id == id }
            }
            key.startsWith("custom:") -> {
                val id = key.removePrefix("custom:").toLongOrNull() ?: return@remember null
                val entity = playlists.firstOrNull { it.id == id } ?: return@remember null
                SelectedPlaylist.Custom(entity, emptyList())
            }
            else -> null
        }
    }

    if (selectedPlaylist != null) {
        PlaylistDetailView(
            selected = selectedPlaylist,
            viewModel = viewModel,
            onBack = { selectedPlaylistKey = null },
            onSongSelected = onSongSelected,
            isBackEnabled = isTabActive
        )
    } else {
        // Create Custom Playlist Dialog
        if (showCreateDialog) {
            var coverPathState by remember { mutableStateOf<String?>(null) }
            val imagePickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.GetContent()
            ) { uri: android.net.Uri? ->
                uri?.let {
                    coverPathState = it.toString()
                }
            }

            AlertDialog(
                onDismissRequest = { showCreateDialog = false },
                title = { Text("Create Playlist", color = Color.White, fontWeight = FontWeight.Bold) },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = newPlaylistName,
                            onValueChange = { newPlaylistName = it },
                            placeholder = { Text("Playlist Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.White.copy(alpha = 0.05f),
                                unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )

                        val nameExists = playlists.any { it.name.equals(newPlaylistName, ignoreCase = true) }
                        if (nameExists) {
                            Text("A playlist with this name already exists", color = Color(0xFFFCA5A5), fontSize = 12.sp, modifier = Modifier.padding(bottom = 12.dp))
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .clickable { imagePickerLauncher.launch("image/*") }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (coverPathState != null) {
                                AsyncImage(
                                    model = coverPathState,
                                    contentDescription = "Selected Cover",
                                    modifier = Modifier.size(50.dp).clip(RoundedCornerShape(8.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.1f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = Color.White.copy(alpha = 0.6f))
                                }
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Playlist Cover Image", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(if (coverPathState != null) "Custom cover selected" else "Optional custom image", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
                            }
                        }
                    }
                },
                confirmButton = {
                    val nameExists = playlists.any { it.name.equals(newPlaylistName, ignoreCase = true) }
                    Button(
                        onClick = {
                            if (newPlaylistName.isNotBlank() && !nameExists) {
                                viewModel.createPlaylist(newPlaylistName, coverPathState) { success ->
                                    if (success) {
                                        Toast.makeText(context, "Playlist created successfully!", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Failed to create playlist.", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                newPlaylistName = ""
                                showCreateDialog = false
                            }
                        },
                        enabled = newPlaylistName.isNotBlank() && !nameExists,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC))
                    ) {
                        Text("Create", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCreateDialog = false }) { Text("Cancel", color = Color.White.copy(alpha = 0.6f)) }
                },
                containerColor = Color(0xFF0F172A)
            )
        }

        // Filter search logic
        val filteredSmartPlaylists = remember(smartPlaylists, searchQuery) {
            if (searchQuery.isBlank()) smartPlaylists
            else smartPlaylists.filter { it.name.contains(searchQuery, ignoreCase = true) }
        }

        val filteredCustomPlaylists = remember(playlists, searchQuery) {
            if (searchQuery.isBlank()) playlists
            else playlists.filter { it.name.contains(searchQuery, ignoreCase = true) }
        }

        // Sub-Tab Switcher: My Playlists vs Community Mixes
        var playlistSubTab by rememberSaveable { mutableIntStateOf(0) }

        BackHandler(enabled = isTabActive && isPlaylistReorderMode) {
            isPlaylistReorderMode = false
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .height(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            if (playlistSubTab == 0)
                                Brush.horizontalGradient(listOf(Color(0xFF7C3AED), Color(0xFF6366F1)))
                            else
                                Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .clickable {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            playlistSubTab = 0
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "My Playlists",
                        fontWeight = if (playlistSubTab == 0) FontWeight.Bold else FontWeight.Medium,
                        color = Color.White,
                        fontSize = 13.sp
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            if (playlistSubTab == 1)
                                Brush.horizontalGradient(listOf(Color(0xFF7C3AED), Color(0xFF6366F1)))
                            else
                                Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .clickable {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            playlistSubTab = 1
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Community Mixes",
                            fontWeight = if (playlistSubTab == 1) FontWeight.Bold else FontWeight.Medium,
                            color = Color.White,
                            fontSize = 13.sp
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFEC4899))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text("LIVE", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            if (playlistSubTab == 1) {
                CommunityPlaylistsView(
                    viewModel = viewModel,
                    onSongSelected = onSongSelected,
                    onDetailOpenChanged = { isOpen -> isCommunityDetailOpen = isOpen },
                    isBackEnabled = isTabActive
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    contentPadding = PaddingValues(bottom = bottomPadding + 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
            // Search Bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search playlists instantly...", color = Color.White.copy(alpha = 0.4f)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.5f)) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.White.copy(alpha = 0.05f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    shape = RoundedCornerShape(16.dp)
                )
            }

            // Create Custom Playlist Header Action
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { showCreateDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = null, tint = Color.Black)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Create Playlist", color = Color.Black, fontWeight = FontWeight.Bold)
                    }

                    if (playlists.isNotEmpty()) {
                        IconButton(
                            onClick = { isPlaylistReorderMode = !isPlaylistReorderMode },
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isPlaylistReorderMode) Color(0xFFC084FC) else Color.White.copy(alpha = 0.08f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = "Reorder Playlists",
                                tint = if (isPlaylistReorderMode) Color.Black else Color.White
                            )
                        }
                    }
                }
            }

            // Smart Playlists Section
            if (filteredSmartPlaylists.isNotEmpty()) {
                item {
                    Text(
                        text = "Smart Playlists",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(filteredSmartPlaylists, key = { it.name }) { smart ->
                            Box(
                                modifier = Modifier
                                    .width(150.dp)
                                    .height(110.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .pressScaleEffect(0.985f)
                                    .background(smart.brush)
                                    .clickable {
                                        view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                        selectedPlaylistKey = "smart:${smart.id}"
                                    }
                                    .padding(14.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Icon(
                                        imageVector = smart.icon,
                                        contentDescription = smart.name,
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Column {
                                        Text(
                                            text = smart.name,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${smart.songs.size} tracks",
                                            color = Color.White.copy(alpha = 0.7f),
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Custom User Playlists Section
            item {
                Text(
                    text = "My Playlists",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (filteredCustomPlaylists.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .liquidGlass(cornerRadius = 24.dp, alpha = 0.06f)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlaylistAdd,
                                contentDescription = null,
                                tint = Color(0xFFC084FC),
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (searchQuery.isNotEmpty()) "No matching playlists found" else "No playlists created yet",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (searchQuery.isNotEmpty()) "Try a different search term." else "Tap 'Create Playlist' above to start your custom collection.",
                                color = Color.White.copy(alpha = 0.5f),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(filteredCustomPlaylists, key = { _, playlist -> playlist.id }) { index, playlist ->
                    // Gather songs in the playlist to show proper Cover Collage, song count, and duration
                    val playlistSongsFlow = remember(playlist.id) { viewModel.getPlaylistSongs(playlist.id) }
                    val playlistSongsList by playlistSongsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
                    val songsList = remember(playlistSongsList) { playlistSongsList.map { it.toSong() } }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressScaleEffect(0.985f)
                            .liquidGlass(cornerRadius = 20.dp, alpha = 0.08f)
                            .clickable {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                selectedPlaylistKey = "custom:${playlist.id}"
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlaylistCoverCollage(
                            songs = songsList,
                            viewModel = viewModel,
                            coverPath = playlist.coverPath,
                            modifier = Modifier.size(64.dp)
                        )

                        Spacer(modifier = Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = playlist.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text(text = "${songsList.size} songs", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                        }

                        if (isPlaylistReorderMode) {
                            IconButton(
                                onClick = {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                    val nextList = filteredCustomPlaylists.swapElements(index, index - 1)
                                    viewModel.reorderPlaylists(nextList)
                                },
                                enabled = index > 0
                            ) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up", tint = if (index > 0) Color.White else Color.White.copy(alpha = 0.2f))
                            }

                            IconButton(
                                onClick = {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                    val nextList = filteredCustomPlaylists.swapElements(index, index + 1)
                                    viewModel.reorderPlaylists(nextList)
                                },
                                enabled = index < filteredCustomPlaylists.size - 1
                            ) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down", tint = if (index < filteredCustomPlaylists.size - 1) Color.White else Color.White.copy(alpha = 0.2f))
                            }
                        } else {
                            IconButton(onClick = {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                viewModel.deletePlaylist(playlist.id)
                                Toast.makeText(context, "Playlist deleted", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete", tint = Color.Red.copy(alpha = 0.7f))
                            }
                        }
                    }
                }
            }
        }
        }
    }
}
}

// --- Settings Screen ---
@Composable
fun SettingsScreen(
    viewModel: MusicViewModel,
    onOpenAuth: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    bottomPadding: Dp = 110.dp
) {
    val context = LocalContext.current
    var showAboutDialog by remember { mutableStateOf(false) }
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val isAdmin = currentUser?.isAdmin == true && currentUser?.email?.equals(com.example.firebase.FirebaseManager.ADMIN_EMAIL, ignoreCase = true) == true
    val audioCacheSize by viewModel.audioCacheSize.collectAsStateWithLifecycle()
    val artworkCacheSize by viewModel.artworkCacheSize.collectAsStateWithLifecycle()
    val totalDisposableCacheSize by viewModel.totalDisposableCacheSize.collectAsStateWithLifecycle()
    val settingsWrappedStatus by viewModel.wrappedCoordinator.publicationStatus.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refreshCacheSize()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Firebase Cloud Profile / Auth Section
        item {
            Text("Account & Community", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 24.dp, alpha = 0.12f, borderWidth = 1.dp)
                    .padding(18.dp)
            ) {
                if (currentUser != null) {
                    val user = currentUser!!
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFF8B5CF6), Color(0xFFEC4899))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = (user.displayName ?: user.email ?: "U").take(1).uppercase(),
                                    color = Color.White,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = user.displayName ?: "Remix Listener",
                                    color = Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = user.email ?: "Signed In via Firebase",
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 13.sp
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onOpenProfile,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Manage Profile", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }

                            OutlinedButton(
                                onClick = { viewModel.signOut() },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                            ) {
                                Text("Sign Out", fontSize = 13.sp)
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.CloudQueue,
                                    contentDescription = null,
                                    tint = Color(0xFFA78BFA),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Join Remix Glass Community",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Create public playlists & sync favorites across devices",
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Button(
                            onClick = onOpenAuth,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sign In or Register", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text("General Settings", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (isAdmin) {
            item {
                SettingRow(Icons.Default.CloudUpload, "Admin Media Upload & Studio") {
                    viewModel.setScreen("admin_upload")
                }
            }
            item {
                SettingRow(Icons.Default.NotificationsActive, "Admin Notifications") {
                    viewModel.setScreen("admin_notifications")
                }
            }
            item {
                SettingRow(Icons.Default.PendingActions, "Song Requests Management") {
                    viewModel.setScreen("admin_requests")
                }
            }
        }
        item {
            SettingRow(Icons.Default.Speed, "Playback Speed") {
                Toast.makeText(context, "Adjustable inside the full player screen!", Toast.LENGTH_SHORT).show()
            }
        }
        item {
            SettingRow(Icons.Default.VisibilityOff, "Hidden Songs") {
                viewModel.setScreen("hidden_songs")
            }
        }
        item {
            SettingRow(Icons.Default.GraphicEq, "Equalizer Effects") {
                Toast.makeText(context, "Accessible directly in active player controls!", Toast.LENGTH_SHORT).show()
            }
        }

        if (settingsWrappedStatus.isAnyWrappedAvailable) {
            item {
                SettingRow(Icons.Default.AutoAwesome, "Music Wrapped & History") {
                    viewModel.setScreen("wrapped_history")
                }
            }
        }

        item {
            SettingRow(Icons.Default.Info, "About Glass Music") {
                showAboutDialog = true
            }
        }
        item {
            SettingRow(
                icon = Icons.Default.MusicNote,
                label = "Song Request",
                subtitle = "Request a song to be added to the online library"
            ) {
                viewModel.setScreen("song_request")
            }
        }

        if (isAdmin) {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text("Online Streaming", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))
                OnlineStreamingSettingsCard(viewModel = viewModel)
            }
        }
    }

    if (showAboutDialog) {
        val context = LocalContext.current
        CompositionLocalProvider(
            LocalContentGlassBackdrop provides null,
            LocalAmbientGlassBackdrop provides null
        ) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 330.dp)
                .liquidGlass(cornerRadius = 28.dp, alpha = 0.18f, refractBackdrop = false),
            title = null,
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.logo),
                        contentDescription = "Glass Music App Icon",
                        modifier = Modifier
                            .size(80.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Glass Music",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "v1.0.0",
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "A Premium, Apple-inspired Liquid Glass Music Player with dynamic color extraction, lyrics sync, AI-powered descriptions, and local/offline playback support.",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.85f)
                            .height(0.75.dp)
                            .background(Color.White.copy(alpha = 0.12f))
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "Created by",
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "PROTAP",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "College Student • Creator of Glass Music",
                        color = Color(0xFFC084FC),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Instagram Row / Button
                    val instagramUrl = "https://www.instagram.com/protap_barmon?utm_source=qr"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .pressScaleEffect(pressedScale = 0.97f)
                            .liquidGlass(
                                cornerRadius = 16.dp,
                                borderWidth = 0.75.dp,
                                alpha = 0.10f,
                                level = GlassLevel.SECONDARY,
                                isNestedGlass = true
                            )
                            .clickable {
                                try {
                                    val uri = Uri.parse(instagramUrl)
                                    val appIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                                        setPackage("com.instagram.android")
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    val webIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    try {
                                        context.startActivity(appIntent)
                                    } catch (e: Exception) {
                                        context.startActivity(webIntent)
                                    }
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Could not open Instagram profile", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            Color(0xFF833AB4),
                                            Color(0xFFFD1D1D),
                                            Color(0xFFFCAF45)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_instagram),
                                contentDescription = "Instagram",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Follow on Instagram",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "@protap_barmon",
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 11.sp
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.OpenInNew,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.45f),
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                }
            },
            confirmButton = {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    TextButton(
                        onClick = { showAboutDialog = false },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFC084FC))
                    ) {
                        Text("Close", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            },
            containerColor = Color.Transparent,
            tonalElevation = 0.dp
        )
        }
    }
}

@Composable
fun SettingRow(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 20.dp, alpha = 0.08f)
            .clickable { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = Color(0xFFC084FC))
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(imageVector = Icons.Default.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.4f))
    }
}

@Composable
fun OnlineStreamingSettingsCard(viewModel: MusicViewModel) {
    val context = LocalContext.current
    val supabaseStatus by viewModel.supabaseStatus.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val isAdmin = currentUser?.isAdmin == true && currentUser?.email?.equals(com.example.firebase.FirebaseManager.ADMIN_EMAIL, ignoreCase = true) == true
    if (!isAdmin) return

    var isTestingConnection by remember { mutableStateOf(false) }
    var showConfigDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 24.dp, borderWidth = 1.dp, alpha = 0.08f, level = GlassLevel.PRIMARY)
            .padding(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0284C7).copy(alpha = 0.25f))
                        .border(0.75.dp, Color(0xFF38BDF8).copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudSync,
                        contentDescription = "Cloud Streaming",
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Supabase + Cloudflare R2",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Lossless Online Audio Streaming",
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 11.5.sp
                    )
                }
            }

            // Connection Indicator Chip
            val isConnected = supabaseStatus?.isConnected ?: true
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isConnected) Color(0xFF10B981).copy(alpha = 0.18f)
                        else Color(0xFFEF4444).copy(alpha = 0.18f)
                    )
                    .border(
                        0.5.dp,
                        if (isConnected) Color(0xFF10B981).copy(alpha = 0.6f)
                        else Color(0xFFEF4444).copy(alpha = 0.6f),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (isConnected) Color(0xFF10B981) else Color(0xFFEF4444))
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isConnected) "Active" else "Offline",
                        color = if (isConnected) Color(0xFF10B981) else Color(0xFFEF4444),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Info breakdown
        val currentUrl = com.example.data.SupabaseConfig.getSupabaseUrl()
        val currentR2 = com.example.data.SupabaseConfig.getR2PublicBaseUrl()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.25f))
                .padding(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Backend Host:", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
                Text(
                    text = if (currentUrl.isNotBlank()) (currentUrl.replace("https://", "").take(26) + if (currentUrl.length > 26) "..." else "") else "Default Catalog",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("R2 Media CDN:", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
                Text(
                    text = if (currentR2.isNotBlank()) (currentR2.replace("https://", "").take(26) + if (currentR2.length > 26) "..." else "") else "Optional (Not Set)",
                    color = if (currentR2.isNotBlank()) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.45f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (supabaseStatus != null && !supabaseStatus!!.message.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Status: ${supabaseStatus!!.message}",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 10.5.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Action Buttons Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Test Connection Button
            Button(
                onClick = {
                    isTestingConnection = true
                    viewModel.testSupabaseConnection { success, msg ->
                        isTestingConnection = false
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF0284C7).copy(alpha = 0.35f),
                    contentColor = Color.White
                ),
                border = BorderStroke(0.75.dp, Color(0xFF38BDF8).copy(alpha = 0.5f)),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                if (isTestingConnection) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(imageVector = Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Test Ping", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Configure Endpoints Button (Admin only)
            if (isAdmin) {
                Button(
                    onClick = { showConfigDialog = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.10f),
                        contentColor = Color.White
                    ),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.2f)),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(imageVector = Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Endpoints", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Sync Catalog Button
            IconButton(
                onClick = {
                    viewModel.loadOnlineMusic()
                    Toast.makeText(context, "Refreshing online catalog...", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(14.dp))
            ) {
                Icon(imageVector = Icons.Default.Refresh, contentDescription = "Sync", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }

        if (isAdmin) {
            Spacer(modifier = Modifier.height(10.dp))

            // Open Admin Media Studio Button
            Button(
                onClick = { viewModel.setScreen("admin_upload") },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF38BDF8).copy(alpha = 0.20f),
                    contentColor = Color(0xFF38BDF8)
                ),
                border = BorderStroke(0.75.dp, Color(0xFF38BDF8).copy(alpha = 0.5f))
            ) {
                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Admin Media Studio & Upload", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showConfigDialog) {
        var editUrl by remember { mutableStateOf(com.example.data.SupabaseConfig.getSupabaseUrl()) }
        var editKey by remember { mutableStateOf(com.example.data.SupabaseConfig.getSupabaseAnonKey()) }
        var editR2 by remember { mutableStateOf(com.example.data.SupabaseConfig.getR2PublicBaseUrl()) }

        CompositionLocalProvider(
            LocalContentGlassBackdrop provides null,
            LocalAmbientGlassBackdrop provides null
        ) {
        AlertDialog(
            onDismissRequest = { showConfigDialog = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .padding(20.dp)
                .widthIn(max = 360.dp)
                .liquidGlass(cornerRadius = 28.dp, alpha = 0.22f, refractBackdrop = false),
            title = {
                Text("Supabase & R2 Settings", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Supabase provides track metadata and playlist sync. Cloudflare R2 is optional: when configured later, your public media base URL will be used automatically without requiring code changes.",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 12.sp
                    )

                    OutlinedTextField(
                        value = editUrl,
                        onValueChange = { editUrl = it },
                        label = { Text("Supabase URL", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF38BDF8),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.3f)
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = editKey,
                        onValueChange = { editKey = it },
                        label = { Text("Supabase Anon Key", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF38BDF8),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.3f)
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = editR2,
                        onValueChange = { editR2 = it },
                        label = { Text("Cloudflare R2 Base URL (Optional)", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp) },
                        placeholder = { Text("e.g. https://media.myproject.com", color = Color.White.copy(alpha = 0.35f), fontSize = 12.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF38BDF8),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.3f)
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveSupabaseConfig(editUrl, editKey, editR2)
                        showConfigDialog = false
                        Toast.makeText(context, "Saved online configuration!", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                ) {
                    Text("Save & Connect", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfigDialog = false }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            },
            containerColor = Color(0xFF0F172A).copy(alpha = 0.95f),
            tonalElevation = 0.dp
        )
        }
    }
}

// --- Mini Player (Bottom sliding) ---
@Composable
fun MiniPlayer(viewModel: MusicViewModel, onClick: () -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    val currentSong by viewModel.playbackManager.currentSong.collectAsStateWithLifecycle()
    val isPlaying by viewModel.playbackManager.isPlaying.collectAsStateWithLifecycle()
    val miniDragChannel = remember { FluidDragChannel(0f) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 6.dp)
            .miniPlayerSwipeToExpand(
                dragChannel = miniDragChannel,
                onExpand = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val dragY = miniDragChannel.value
                    val dragUpPx = (-dragY).coerceAtLeast(0f)
                    val expandFrac = GesturePhysics.computeNormalizedProgress(dragUpPx, 44.dp.toPx())
                    val s = 1f + (expandFrac * 0.016f)
                    translationY = dragY
                    scaleX = s
                    scaleY = s
                }
                .pressScaleEffect(0.99f)
                .liquidGlass(cornerRadius = 26.dp, borderWidth = 1.dp, alpha = 0.18f, level = GlassLevel.FLOATING, tintColor = Color(0xFF140A1E))
                .clickable {
                    GestureHaptics.performConfirm(view)
                    onClick()
                }
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Thumbnail with smooth crossfade
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(0.75.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
            ) {
                AnimatedContent(
                    targetState = currentSong?.path ?: "",
                    transitionSpec = {
                        fadeIn(animationSpec = tween(240, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing))
                    },
                    label = "mini_player_artwork_crossfade",
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (currentSong != null) {
                        SongArtwork(
                            song = currentSong!!,
                            viewModel = viewModel,
                            modifier = Modifier.fillMaxSize(),
                            placeholderFontSize = 14.sp
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.logo),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = (currentSong?.title ?: "No Song Loaded") to (currentSong?.artist ?: "Unknown Artist"),
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                         slideInVertically(animationSpec = tween(220, easing = FastOutSlowInEasing)) { it / 3 })
                            .togetherWith(
                                fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
                                slideOutVertically(animationSpec = tween(180, easing = FastOutSlowInEasing)) { -it / 3 }
                            )
                    },
                    label = "mini_player_text_anim"
                ) { (title, artist) ->
                    Column {
                        Text(
                            text = title,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = artist,
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            AnimatedSkipButton(
                isNext = false,
                onClick = { viewModel.playbackManager.handlePrevious() },
                size = 38.dp,
                iconSize = 22.dp,
                tint = Color.White.copy(alpha = 0.85f)
            )

            AnimatedPlayPauseButton(
                isPlaying = isPlaying,
                onToggle = {
                    if (isPlaying) viewModel.playbackManager.pause(manually = true) else viewModel.playbackManager.play()
                },
                size = 40.dp,
                iconSize = 22.dp,
                borderWidth = 1.dp,
                isNestedGlass = true
            )

            AnimatedSkipButton(
                isNext = true,
                onClick = { viewModel.playbackManager.handleNext() },
                size = 38.dp,
                iconSize = 22.dp,
                tint = Color.White.copy(alpha = 0.85f)
            )
        }

        // Delicate glowing liquid progress bar along the bottom edge
        MiniPlayerProgressBar(
            viewModel = viewModel,
            modifier = Modifier.align(Alignment.BottomStart)
        )
        }
    }
}

@Composable
fun MiniPlayerProgressBar(viewModel: MusicViewModel, modifier: Modifier = Modifier) {
    val progress by viewModel.playbackManager.currentProgress.collectAsStateWithLifecycle()
    val duration by viewModel.playbackManager.duration.collectAsStateWithLifecycle()
    val progressPercent = if (duration > 0) (progress.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

    if (duration > 0) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .clip(RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = progressPercent
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .background(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFFC084FC),
                                Color(0xFFE879F9),
                                Color.White
                            )
                        )
                    )
            )
        }
    }
}

// --- Animated Play / Pause Button with Seamless Cross-fade, Morph Rotation & Spring Settling ---
@Composable
fun AnimatedPlayPauseButton(
    isPlaying: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    iconSize: Dp = 28.dp,
    tintColor: Color = Color.White,
    containerColor: Color = Color(0xFFC084FC),
    borderWidth: Dp = 1.2.dp,
    level: GlassLevel = GlassLevel.FLOATING,
    isNestedGlass: Boolean = false
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val playProgress by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.75f,
            stiffness = 420f
        ),
        label = "play_pause_progress"
    )

    val scaleBounce by animateFloatAsState(
        targetValue = if (isPlaying) 1.04f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "play_pause_scale"
    )

    Box(
        modifier = modifier
            .size(size)
            .pressScaleEffect(0.982f)
            .liquidGlass(
                cornerRadius = size / 2,
                borderWidth = borderWidth,
                alpha = 0.22f,
                level = level,
                tintColor = containerColor,
                isNestedGlass = isNestedGlass
            )
            .clickable {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                onToggle()
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    scaleX = scaleBounce
                    scaleY = scaleBounce
                    rotationZ = 45f * (1f - playProgress)
                },
            contentAlignment = Alignment.Center
        ) {
            // Play Icon (Cross-fades out as it starts playing)
            if (playProgress < 0.99f) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play",
                    tint = tintColor,
                    modifier = Modifier
                        .size(iconSize)
                        .graphicsLayer {
                            alpha = (1f - playProgress).coerceIn(0f, 1f)
                            scaleX = 0.75f + 0.25f * (1f - playProgress)
                            scaleY = 0.75f + 0.25f * (1f - playProgress)
                        }
                )
            }
            // Pause Icon (Cross-fades in as it starts playing)
            if (playProgress > 0.01f) {
                Icon(
                    imageVector = Icons.Default.Pause,
                    contentDescription = "Pause",
                    tint = tintColor,
                    modifier = Modifier
                        .size(iconSize)
                        .graphicsLayer {
                            alpha = playProgress.coerceIn(0f, 1f)
                            scaleX = 0.75f + 0.25f * playProgress
                            scaleY = 0.75f + 0.25f * playProgress
                        }
                )
            }
        }
    }
}

// --- Animated Skip Button (Previous / Next with Tactile Directional Spring Motion) ---
@Composable
fun AnimatedSkipButton(
    isNext: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 26.dp,
    tint: Color = Color.White,
    withGlass: Boolean = false
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val nudge = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()

    val baseModifier = if (withGlass) {
        modifier
            .size(size)
            .pressScaleEffect(0.982f)
            .liquidGlass(cornerRadius = size / 2, alpha = 0.14f, level = GlassLevel.SECONDARY, refractBackdrop = true)
    } else {
        modifier
            .size(size)
            .pressScaleEffect(0.982f)
    }

    IconButton(
        onClick = {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            coroutineScope.launch {
                val shift = if (isNext) 4.dp.value else -4.dp.value
                nudge.snapTo(shift)
                nudge.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 550f))
            }
            onClick()
        },
        modifier = baseModifier
    ) {
        Icon(
            imageVector = if (isNext) Icons.Default.SkipNext else Icons.Default.SkipPrevious,
            contentDescription = if (isNext) "Next" else "Previous",
            tint = tint,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    translationX = nudge.value
                }
        )
    }
}

// --- Animated Search Toggle Button (Smooth 90-degree Rotation & Morph) ---
@Composable
fun AnimatedSearchToggleButton(
    active: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val progress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.75f,
            stiffness = 400f
        ),
        label = "search_toggle_progress"
    )

    IconButton(
        onClick = {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            onToggle()
        },
        modifier = modifier
            .size(46.dp)
            .pressScaleEffect(0.982f)
            .liquidGlass(
                cornerRadius = 23.dp,
                alpha = if (active) 0.22f else 0.12f,
                level = GlassLevel.FLOATING,
                tintColor = if (active) Color(0xFFC084FC) else Color.White
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    rotationZ = 90f * progress
                }
        ) {
            if (progress < 0.99f) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = Color.White,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer {
                            alpha = (1f - progress).coerceIn(0f, 1f)
                        }
                )
            }
            if (progress > 0.01f) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Color(0xFFC084FC),
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer {
                            alpha = progress.coerceIn(0f, 1f)
                        }
                )
            }
        }
    }
}

// --- Tactile Interactive Icon with Micro-Rotation / Directional Spring Response ---
@Composable
fun AnimatedTactileIconButton(
    imageVector: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 24.dp,
    tint: Color = Color.White,
    rotationDeg: Float = 0f,
    directionalY: Dp = 0.dp
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val coroutineScope = rememberCoroutineScope()
    val rotationAnim = remember { Animatable(0f) }
    val transYAnim = remember { Animatable(0f) }

    IconButton(
        onClick = {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            if (rotationDeg != 0f) {
                coroutineScope.launch {
                    rotationAnim.snapTo(rotationDeg)
                    rotationAnim.animateTo(0f, spring(dampingRatio = 0.60f, stiffness = 480f))
                }
            }
            if (directionalY != 0.dp) {
                coroutineScope.launch {
                    transYAnim.snapTo(directionalY.value)
                    transYAnim.animateTo(0f, spring(dampingRatio = 0.60f, stiffness = 480f))
                }
            }
            onClick()
        },
        modifier = modifier.pressScaleEffect(0.982f)
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    rotationZ = rotationAnim.value
                    translationY = transYAnim.value
                }
        )
    }
}

// --- Animated Shuffle Button with Smooth Spring & Rotation Transitions ---
@Composable
fun AnimatedShuffleButton(
    isShuffle: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = Color(0xFFC084FC)
) {
    val view = androidx.compose.ui.platform.LocalView.current
    var rotationAngleTarget by remember { mutableStateOf(0f) }

    // Smooth spring rotation on click
    val animatedRotation by animateFloatAsState(
        targetValue = rotationAngleTarget,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "shuffle_rotation"
    )

    // Bouncy scale feedback on state toggle
    val scale by animateFloatAsState(
        targetValue = if (isShuffle) 1.12f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "shuffle_scale"
    )

    // Tint color transition
    val tintColor by animateColorAsState(
        targetValue = if (isShuffle) activeColor else Color.White.copy(alpha = 0.45f),
        animationSpec = tween(durationMillis = 280),
        label = "shuffle_tint"
    )

    // Background active capsule alpha & scale
    val bgAlpha by animateFloatAsState(
        targetValue = if (isShuffle) 0.22f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "shuffle_bg_alpha"
    )

    val bgScale by animateFloatAsState(
        targetValue = if (isShuffle) 1.0f else 0.5f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "shuffle_bg_scale"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(50.dp)
            .clip(CircleShape)
            .pressScaleEffect(0.982f)
            .clickable {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                rotationAngleTarget += 180f
                onToggle()
            }
    ) {
        // Glowing Radial Backdrop Halo when Active
        Box(
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer {
                    scaleX = bgScale * 1.25f
                    scaleY = bgScale * 1.25f
                    alpha = bgAlpha
                }
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            activeColor,
                            Color.Transparent
                        )
                    ),
                    shape = CircleShape
                )
        )

        // Glassy Pill Background Container
        Box(
            modifier = Modifier
                .size(40.dp)
                .graphicsLayer {
                    scaleX = bgScale
                    scaleY = bgScale
                    alpha = if (isShuffle) 0.2f else 0f
                }
                .background(activeColor, CircleShape)
                .border(
                    width = 1.dp,
                    color = activeColor.copy(alpha = 0.4f),
                    shape = CircleShape
                )
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(2.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Shuffle,
                contentDescription = "Shuffle",
                tint = tintColor,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        rotationZ = animatedRotation
                    }
            )

            // Active State Indicator Dot
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .graphicsLayer {
                        alpha = if (isShuffle) 1f else 0f
                        scaleX = if (isShuffle) 1f else 0f
                        scaleY = if (isShuffle) 1f else 0f
                    }
                    .background(activeColor, CircleShape)
            )
        }
    }
}

// --- Animated Repeat Button with Smooth Spring & Rotation Transitions ---
@Composable
fun AnimatedRepeatButton(
    isRepeat: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = Color(0xFFC084FC)
) {
    val view = androidx.compose.ui.platform.LocalView.current
    var rotationAngleTarget by remember { mutableStateOf(0f) }

    // Smooth spring 360-degree rotation on click
    val animatedRotation by animateFloatAsState(
        targetValue = rotationAngleTarget,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "repeat_rotation"
    )

    // Bouncy scale feedback on state toggle
    val scale by animateFloatAsState(
        targetValue = if (isRepeat) 1.12f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "repeat_scale"
    )

    // Tint color transition
    val tintColor by animateColorAsState(
        targetValue = if (isRepeat) activeColor else Color.White.copy(alpha = 0.45f),
        animationSpec = tween(durationMillis = 280),
        label = "repeat_tint"
    )

    // Background active capsule alpha & scale
    val bgAlpha by animateFloatAsState(
        targetValue = if (isRepeat) 0.22f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "repeat_bg_alpha"
    )

    val bgScale by animateFloatAsState(
        targetValue = if (isRepeat) 1.0f else 0.5f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "repeat_bg_scale"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(50.dp)
            .clip(CircleShape)
            .pressScaleEffect(0.982f)
            .clickable {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                rotationAngleTarget += 360f
                onToggle()
            }
    ) {
        // Glowing Radial Backdrop Halo when Active
        Box(
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer {
                    scaleX = bgScale * 1.25f
                    scaleY = bgScale * 1.25f
                    alpha = bgAlpha
                }
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            activeColor,
                            Color.Transparent
                        )
                    ),
                    shape = CircleShape
                )
        )

        // Glassy Pill Background Container
        Box(
            modifier = Modifier
                .size(40.dp)
                .graphicsLayer {
                    scaleX = bgScale
                    scaleY = bgScale
                    alpha = if (isRepeat) 0.2f else 0f
                }
                .background(activeColor, CircleShape)
                .border(
                    width = 1.dp,
                    color = activeColor.copy(alpha = 0.4f),
                    shape = CircleShape
                )
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(2.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Repeat,
                contentDescription = "Repeat",
                tint = tintColor,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        rotationZ = animatedRotation
                    }
            )

            // Active State Indicator Dot
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .graphicsLayer {
                        alpha = if (isRepeat) 1f else 0f
                        scaleX = if (isRepeat) 1f else 0f
                        scaleY = if (isRepeat) 1f else 0f
                    }
                    .background(activeColor, CircleShape)
            )
        }
    }
}

// --- Animated Heart Micro-Interaction Component ---
@Composable
fun AnimatedHeartButton(
    isFavorite: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 24.dp
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val shockwaveScale = remember { Animatable(0.4f) }
    val shockwaveAlpha = remember { Animatable(0f) }

    LaunchedEffect(isFavorite) {
        if (isFavorite) {
            shockwaveScale.snapTo(0.6f)
            shockwaveAlpha.snapTo(0.85f)
            shockwaveScale.animateTo(1.6f, animationSpec = tween(380, easing = FastOutSlowInEasing))
            shockwaveAlpha.animateTo(0f, animationSpec = tween(380, easing = FastOutSlowInEasing))
        }
    }

    val heartScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.12f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "heart_scale"
    )

    val heartColor by animateColorAsState(
        targetValue = if (isFavorite) Color(0xFFF43F5E) else Color.White.copy(alpha = 0.55f),
        animationSpec = tween(durationMillis = 280),
        label = "heart_color"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .pressScaleEffect(0.982f)
            .clickable {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                onToggle()
            }
    ) {
        // Radiant Shockwave Pulse Ring on Favorite
        if (shockwaveAlpha.value > 0.01f) {
            Box(
                modifier = Modifier
                    .size(iconSize * 1.5f)
                    .graphicsLayer {
                        scaleX = shockwaveScale.value
                        scaleY = shockwaveScale.value
                        alpha = shockwaveAlpha.value
                    }
                    .border(1.5.dp, Color(0xFFF43F5E), CircleShape)
            )
        }

        Icon(
            imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            contentDescription = if (isFavorite) "Favorited" else "Favorite",
            tint = heartColor,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    scaleX = heartScale
                    scaleY = heartScale
                }
        )
    }
}

// --- Full Screen Media Player Overlay Screen ---
@Composable
fun FullScreenPlayerScreen(
    viewModel: MusicViewModel,
    isExpanded: Boolean = true,
    onMinimize: () -> Unit,
    onInteractiveDismissComplete: () -> Unit = onMinimize
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val playerScope = rememberCoroutineScope()
    val currentSong by viewModel.playbackManager.currentSong.collectAsStateWithLifecycle()
    val isPlaying by viewModel.playbackManager.isPlaying.collectAsStateWithLifecycle()
    val isShuffle by viewModel.playbackManager.isShuffle.collectAsStateWithLifecycle()
    val isRepeat by viewModel.playbackManager.isRepeat.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackManager.playbackSpeed.collectAsStateWithLifecycle()
    val lrcLines by viewModel.lrcLines.collectAsStateWithLifecycle()
    val isLyricsSynced by viewModel.isLyricsSynced.collectAsStateWithLifecycle()
    val rawLyrics by viewModel.currentLyrics.collectAsStateWithLifecycle()
    val playbackError by viewModel.playbackManager.playbackErrorMessage.collectAsStateWithLifecycle()

    val artworkColor by viewModel.artworkColor.collectAsStateWithLifecycle()
    val artworkColorSecondary by viewModel.artworkColorSecondary.collectAsStateWithLifecycle()
    val artworkColorTertiary by viewModel.artworkColorTertiary.collectAsStateWithLifecycle()

    val ambientPalette = remember(artworkColor, artworkColorSecondary, artworkColorTertiary) {
        buildDynamicPlayerAmbientPalette(
            primary = artworkColor,
            secondary = artworkColorSecondary,
            tertiary = artworkColorTertiary
        )
    }

    val playerAmbientSpec = remember {
        tween<Color>(
            durationMillis = 1200,
            easing = FastOutSlowInEasing
        )
    }

    val animatedBaseTopState = animateColorAsState(
        targetValue = ambientPalette.baseTop,
        animationSpec = playerAmbientSpec,
        label = "player_bg_base_top"
    )
    val animatedBaseMidState = animateColorAsState(
        targetValue = ambientPalette.baseMid,
        animationSpec = playerAmbientSpec,
        label = "player_bg_base_mid"
    )
    val animatedBaseBottomState = animateColorAsState(
        targetValue = ambientPalette.baseBottom,
        animationSpec = playerAmbientSpec,
        label = "player_bg_base_bottom"
    )
    val animatedPrimaryGlowState = animateColorAsState(
        targetValue = ambientPalette.primaryGlow,
        animationSpec = playerAmbientSpec,
        label = "player_bg_primary_glow"
    )
    val animatedSecondaryToneState = animateColorAsState(
        targetValue = ambientPalette.secondaryTone,
        animationSpec = playerAmbientSpec,
        label = "player_bg_secondary_tone"
    )
    val animatedAccentHighlightState = animateColorAsState(
        targetValue = ambientPalette.accentHighlight,
        animationSpec = playerAmbientSpec,
        label = "player_bg_accent_highlight"
    )
    val animatedBottomDepthState = animateColorAsState(
        targetValue = ambientPalette.bottomDepth,
        animationSpec = playerAmbientSpec,
        label = "player_bg_bottom_depth"
    )
    val animatedAccentTintState = animateColorAsState(
        targetValue = ambientPalette.accentTint,
        animationSpec = playerAmbientSpec,
        label = "player_bg_accent_tint"
    )
    val animatedAccentSecondaryState = animateColorAsState(
        targetValue = ambientPalette.accentSecondary,
        animationSpec = playerAmbientSpec,
        label = "player_bg_accent_secondary"
    )
    val animatedPlayButtonTintState = animateColorAsState(
        targetValue = ambientPalette.playButtonTint,
        animationSpec = playerAmbientSpec,
        label = "player_bg_play_button_tint"
    )
    val animatedControlBorderTintState = animateColorAsState(
        targetValue = ambientPalette.controlBorderTint,
        animationSpec = playerAmbientSpec,
        label = "player_bg_control_border_tint"
    )

    var showFxSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showLyricsView by remember { mutableStateOf(false) }
    var showMoreActionsSheet by remember { mutableStateOf(false) }
    var showEditMetadataDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showSongInfoDialog by remember { mutableStateOf(false) }

    val playerDragChannel = remember { FluidDragChannel(0f) }
    val playerPredictiveBackProgress = remember { Animatable(0f) }
    var playerPredictiveEdgeSign by remember { mutableFloatStateOf(1f) }
    var playerContainerHeightPx by remember { mutableFloatStateOf(0f) }
    val latestOnMinimize by rememberUpdatedState(onMinimize)
    val latestOnInteractiveDismissComplete by rememberUpdatedState(onInteractiveDismissComplete)

    LaunchedEffect(isExpanded) {
        if (isExpanded) {
            playerDragChannel.snapImmediate(playerScope, 0f)
            playerPredictiveBackProgress.snapTo(0f)
        }
    }

    val hasAnyPlayerOverlay = showFxSheet || showSleepTimerSheet || showMoreActionsSheet ||
        showEditMetadataDialog || showDeleteDialog || showSongInfoDialog

    PredictiveBackHandler(enabled = isExpanded) { progress ->
        try {
            progress.collect { backEvent ->
                playerPredictiveEdgeSign = if (backEvent.swipeEdge == 1) -1f else 1f
                playerPredictiveBackProgress.snapTo(backEvent.progress.coerceIn(0f, 1f))
            }
            playerPredictiveBackProgress.snapTo(0f)
            if (showLyricsView) {
                showLyricsView = false
            } else {
                latestOnMinimize()
            }
        } catch (e: CancellationException) {
            playerPredictiveBackProgress.animateTo(
                targetValue = 0f,
                animationSpec = GestureSprings.PredictiveBackRecover
            )
            throw e
        }
    }

    // Outer stationary hit box avoids translationY feedback loops during continuous vertical drag
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { playerContainerHeightPx = it.height.toFloat() }
            .playerVerticalDismissGesture(
                enabled = isExpanded && !hasAnyPlayerOverlay,
                dragChannel = playerDragChannel,
                containerHeightPx = { playerContainerHeightPx },
                onInteractiveDismissComplete = latestOnInteractiveDismissComplete
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val dragY = playerDragChannel.value.coerceAtLeast(0f)
                    val backP = playerPredictiveBackProgress.value
                    val backY = backP * 56.dp.toPx()
                    translationY = dragY + backY
                    translationX = backP * 24.dp.toPx() * playerPredictiveEdgeSign
                    val dragScale = if (size.height > 0f) {
                        1f - ((dragY / size.height).coerceIn(0f, 1f) * 0.032f)
                    } else 1f
                    val backScale = 1f - (backP * 0.045f)
                    scaleX = dragScale * backScale
                    scaleY = dragScale * backScale
                    alpha = GesturePhysics.computePlayerCollapseAlpha(dragY, size.height) * (1f - backP * 0.12f)
                }
        ) {
        val playerBackdropState = rememberLiquidGlassBackdropState()
        // Real-Time Artwork-Derived Dynamic Ambient Backdrop for Player Screen
        PlayerArtworkAmbientBackdrop(
            isExpanded = isExpanded,
            backdropState = playerBackdropState,
            baseTopState = animatedBaseTopState,
            baseMidState = animatedBaseMidState,
            baseBottomState = animatedBaseBottomState,
            primaryGlowState = animatedPrimaryGlowState,
            secondaryToneState = animatedSecondaryToneState,
            accentHighlightState = animatedAccentHighlightState,
            bottomDepthState = animatedBottomDepthState
        )
        CompositionLocalProvider(
            LocalContentGlassBackdrop provides playerBackdropState,
            LocalAmbientGlassBackdrop provides playerBackdropState,
            LocalAmbientAccentColor provides animatedAccentTintState.value
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedTactileIconButton(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Minimize",
                    onClick = onMinimize,
                    iconSize = 32.dp,
                    directionalY = 4.dp
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("PLAYING FROM", fontSize = 11.sp, color = Color.White.copy(alpha = 0.48f), fontWeight = FontWeight.Bold)
                    Text(currentSong?.album ?: "Unknown Album", fontSize = 14.sp, color = Color.White.copy(alpha = 0.94f), fontWeight = FontWeight.Bold)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedTactileIconButton(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Audio FX",
                        onClick = { showFxSheet = true },
                        iconSize = 24.dp,
                        rotationDeg = 35f
                    )
                    AnimatedTactileIconButton(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More Options",
                        onClick = { showMoreActionsSheet = true },
                        iconSize = 24.dp,
                        rotationDeg = 15f
                    )
                }
            }

            // Main View Toggle (Album Art vs Lyrics Panel with Smooth Spatial Fade & Scale Transition)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = showLyricsView,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(durationMillis = 220, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))) +
                         scaleIn(animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f), initialScale = 0.975f))
                            .togetherWith(
                                fadeOut(animationSpec = tween(durationMillis = 170, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))) +
                                scaleOut(animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f), targetScale = 0.975f)
                            )
                    },
                    label = "artwork_lyrics_switch"
                ) { isLyrics ->
                    if (isLyrics) {
                        // Full Screen Glowing Synchronized Lyrics
                        LyricsPanel(
                            song = currentSong,
                            viewModel = viewModel,
                            onBackClick = { showLyricsView = false },
                            onSwipeLeft = {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                                viewModel.playbackManager.handleNext()
                            },
                            onSwipeRight = {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                                viewModel.playbackManager.handlePrevious()
                            },
                            onSwipeDown = {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                                showLyricsView = false
                            }
                        )
                    } else {
                        // Apple Floating Glass Artwork
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            RotatingGlassArtwork(
                                isPlaying = isPlaying,
                                song = currentSong,
                                viewModel = viewModel,
                                onClick = { 
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                                    showLyricsView = true 
                                },
                                onSwipeLeft = {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                                    viewModel.playbackManager.handleNext()
                                },
                                onSwipeRight = {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                                    viewModel.playbackManager.handlePrevious()
                                },
                                onSwipeUp = {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                                    showLyricsView = true
                                },
                                onSwipeDown = {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                                    onMinimize()
                                }
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            // Real-Time Canvas Audio Visualizer (synchronized with current artwork palette)
                            CanvasAudioVisualizer(
                                isPlaying = isPlaying,
                                primaryAccent = animatedAccentTintState.value,
                                secondaryAccent = animatedAccentSecondaryState.value
                            )
                        }
                    }
                }
            }

            // Metadata Area with Dynamic Heart Favorite Micro-interaction
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.Start
                ) {
                    Text(
                        text = currentSong?.title ?: "Unknown Title",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        lineHeight = 29.sp,
                        letterSpacing = (-0.4).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (currentSong?.isOnline == true) {
                            val badgeAccent = animatedControlBorderTintState.value
                            Box(
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(animatedAccentTintState.value.copy(alpha = 0.16f))
                                    .border(0.5.dp, badgeAccent.copy(alpha = 0.44f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.CloudQueue,
                                        contentDescription = "Online Stream",
                                        tint = badgeAccent,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "STREAM",
                                        color = badgeAccent,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.5.sp
                                    )
                                }
                            }
                        }
                        Text(
                            text = currentSong?.artist ?: "Unknown Artist",
                            fontSize = 16.sp,
                            color = Color.White.copy(alpha = 0.55f),
                            fontWeight = FontWeight.Normal,
                            lineHeight = 20.sp,
                            letterSpacing = 0.1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (currentSong != null) {
                    val favoritePaths by viewModel.favoritePaths.collectAsStateWithLifecycle()
                    val isFav = currentSong?.path in favoritePaths
                    AnimatedHeartButton(
                        isFavorite = isFav,
                        onToggle = {
                            viewModel.toggleFavorite(currentSong!!, !isFav)
                        },
                        size = 46.dp,
                        iconSize = 26.dp
                    )
                }
            }

            AnimatedVisibility(visible = !playbackError.isNullOrBlank()) {
                Text(
                    text = playbackError ?: "",
                    color = Color(0xFFF87171),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Progress Slider (synchronized with current artwork accent)
            PlayerProgressScrubber(
                viewModel = viewModel,
                accentColor = animatedAccentTintState.value
            )

            // Primary Playback Buttons Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedShuffleButton(
                    isShuffle = isShuffle,
                    onToggle = {
                        viewModel.playbackManager.toggleShuffle()
                    },
                    activeColor = animatedAccentTintState.value
                )

                AnimatedSkipButton(
                    isNext = false,
                    onClick = { viewModel.playbackManager.handlePrevious() },
                    size = 56.dp,
                    iconSize = 32.dp,
                    withGlass = true
                )

                AnimatedPlayPauseButton(
                    isPlaying = isPlaying,
                    onToggle = {
                        if (isPlaying) viewModel.playbackManager.pause(manually = true) else viewModel.playbackManager.play()
                    },
                    size = 76.dp,
                    iconSize = 38.dp,
                    containerColor = animatedPlayButtonTintState.value,
                    borderWidth = 1.5.dp
                )

                AnimatedSkipButton(
                    isNext = true,
                    onClick = { viewModel.playbackManager.handleNext() },
                    size = 56.dp,
                    iconSize = 32.dp,
                    withGlass = true
                )

                AnimatedRepeatButton(
                    isRepeat = isRepeat,
                    onToggle = {
                        viewModel.playbackManager.toggleRepeat()
                    },
                    activeColor = animatedAccentTintState.value
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Speed & Timer Utilities Bar with Responsive Separated Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 20.dp, alpha = 0.14f, level = GlassLevel.SECONDARY, refractBackdrop = true)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Playback speed control
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .pressScaleEffect(0.97f)
                        .clickable {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            val nextSpeed = when (playbackSpeed) {
                                1.0f -> 1.25f
                                1.25f -> 1.5f
                                1.5f -> 2.0f
                                else -> 1.0f
                            }
                            viewModel.playbackManager.setPlaybackSpeed(nextSpeed)
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = "Playback Speed",
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${playbackSpeed}x",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Subtle vertical divider for physical separation
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .width(1.dp)
                        .height(18.dp)
                        .background(Color.White.copy(alpha = 0.10f))
                )

                // Sleep Timer control
                val remainingMs by viewModel.playbackManager.sleepTimeRemaining.collectAsStateWithLifecycle()
                val stopOnCurrentSongEnd by viewModel.playbackManager.stopOnCurrentSongEnd.collectAsStateWithLifecycle()
                val isTimerActive = remainingMs > 0 || stopOnCurrentSongEnd

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .pressScaleEffect(0.97f)
                        .clickable {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            showSleepTimerSheet = true
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = "Sleep Timer",
                            tint = if (isTimerActive) animatedAccentTintState.value else Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (stopOnCurrentSongEnd) "Song End" else if (remainingMs > 0) formatMs(remainingMs) else "Off",
                            color = if (isTimerActive) animatedAccentTintState.value else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        }

        // Modal sheets/dialogs render in separate Dialog windows — clear backdrop locals
        CompositionLocalProvider(
            LocalContentGlassBackdrop provides null,
            LocalAmbientGlassBackdrop provides null
        ) {
            // Equalizer & Audio FX Bottom Sheet Dialog
            if (showFxSheet) {
                AudioFxDialog(viewModel = viewModel, onDismiss = { showFxSheet = false })
            }

            // Sleep Timer Selection Dialog
            if (showSleepTimerSheet) {
                SleepTimerDialog(viewModel = viewModel, onDismiss = { showSleepTimerSheet = false })
            }

            if (showMoreActionsSheet && currentSong != null) {
                NowPlayingMoreActionsSheet(
                    song = currentSong!!,
                    viewModel = viewModel,
                    onDismiss = { showMoreActionsSheet = false },
                    onEditMetadata = { showEditMetadataDialog = true },
                    onDeleteSong = { showDeleteDialog = true },
                    onShowSongInfo = { showSongInfoDialog = true }
                )
            }

            if (showEditMetadataDialog && currentSong != null) {
                EditMetadataDialog(
                    song = currentSong!!,
                    viewModel = viewModel,
                    onDismiss = { showEditMetadataDialog = false }
                )
            }

            if (showDeleteDialog && currentSong != null) {
                DeleteSongConfirmationDialog(
                    song = currentSong!!,
                    viewModel = viewModel,
                    onConfirm = {
                        showDeleteDialog = false
                        onMinimize()
                    },
                    onDismiss = { showDeleteDialog = false }
                )
            }

            if (showSongInfoDialog && currentSong != null) {
                SongInfoDialog(
                    song = currentSong!!,
                    onDismiss = { showSongInfoDialog = false }
                )
            }
        }
        }
    }
}

// --- Liquid Glass Album Artwork Card ---
@Composable
fun RotatingGlassArtwork(
    isPlaying: Boolean,
    song: Song?,
    viewModel: MusicViewModel,
    onClick: () -> Unit,
    onSwipeLeft: () -> Unit = {},
    onSwipeRight: () -> Unit = {},
    onSwipeUp: () -> Unit = {},
    onSwipeDown: () -> Unit = {}
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val scope = rememberCoroutineScope()
    val cooldownGuard = remember { SwipeCooldownGuard(cooldownMs = 220L) }

    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnSwipeLeft by rememberUpdatedState(onSwipeLeft)
    val latestOnSwipeRight by rememberUpdatedState(onSwipeRight)
    val latestOnSwipeUp by rememberUpdatedState(onSwipeUp)
    val latestOnSwipeDown by rememberUpdatedState(onSwipeDown)

    val dragX = remember { FluidDragChannel(0f) }
    val dragY = remember { FluidDragChannel(0f) }
    // -1 = swiped left (next), +1 = swiped right (previous), 0 = neutral crossfade
    var trackSwipeDirection by remember { mutableIntStateOf(0) }

    LaunchedEffect(song?.path) {
        if (trackSwipeDirection != 0) {
            delay(360)
            trackSwipeDirection = 0
        }
    }

    val thresholds = GesturePhysics.DEFAULT_THRESHOLDS
    val swipeDistancePx = with(density) { thresholds.artworkSwipeDistanceDp.dp.toPx() }
    val swipeVelocityPx = with(density) { thresholds.artworkSwipeVelocityDpPerSec.dp.toPx() }
    val minDragForVelocityPx = with(density) { thresholds.artworkMinDragForVelocityDp.dp.toPx() }
    val freeHorizontalDragPx = with(density) { 44.dp.toPx() }
    val maxHorizontalOverflowPx = with(density) { 82.dp.toPx() }
    val freeUpDragPx = with(density) { 30.dp.toPx() }
    val maxUpOverflowPx = with(density) { 54.dp.toPx() }
    val maxVelocityPx = with(density) { 4200.dp.toPx() }

    val breathScale = remember { Animatable(1f) }
    val glowOpacity = remember { Animatable(0.4f) }
    val artworkColor by viewModel.artworkColor.collectAsStateWithLifecycle()
    val artworkColorSecondary by viewModel.artworkColorSecondary.collectAsStateWithLifecycle()
    val artworkColorTertiary by viewModel.artworkColorTertiary.collectAsStateWithLifecycle()
    val ambientPalette = remember(artworkColor, artworkColorSecondary, artworkColorTertiary) {
        buildDynamicPlayerAmbientPalette(
            primary = artworkColor,
            secondary = artworkColorSecondary,
            tertiary = artworkColorTertiary
        )
    }
    val animatedPrimaryGlow by animateColorAsState(
        targetValue = ambientPalette.primaryGlow,
        animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
        label = "rotating_artwork_primary_glow"
    )
    val animatedAccentHighlight by animateColorAsState(
        targetValue = ambientPalette.accentHighlight,
        animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
        label = "rotating_artwork_accent_highlight"
    )
    val animatedSecondaryTone by animateColorAsState(
        targetValue = ambientPalette.secondaryTone,
        animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
        label = "rotating_artwork_secondary_tone"
    )
    val animatedBottomDepth by animateColorAsState(
        targetValue = ambientPalette.bottomDepth,
        animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
        label = "rotating_artwork_bottom_depth"
    )
    val animatedControlBorderTint by animateColorAsState(
        targetValue = ambientPalette.controlBorderTint,
        animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
        label = "rotating_artwork_border_tint"
    )

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            // Gentle organic breathing scale pulse on active playback
            breathScale.animateTo(
                targetValue = 1.03f,
                animationSpec = infiniteRepeatable(
                    animation = tween(2800, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                )
            )
        } else {
            breathScale.animateTo(1.0f, tween(400))
        }
    }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            // Atmospheric dynamic artwork backlight glow
            glowOpacity.animateTo(
                targetValue = 0.85f,
                animationSpec = infiniteRepeatable(
                    animation = tween(2800, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                )
            )
        } else {
            glowOpacity.animateTo(0.35f, tween(400))
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth()
    ) {
        // Stationary gesture wrapper prevents translation/rotation feedback loops
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(280.dp)
                .pointerInput(touchSlop) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pointerId = down.id
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)
                        val detentX = GestureDetentTracker(engageThresholdPx = swipeDistancePx)
                        val detentY = GestureDetentTracker(engageThresholdPx = swipeDistancePx * 0.88f)

                        var totalDx = 0f
                        var totalDy = 0f
                        var rawOffsetX = 0f
                        var rawOffsetY = 0f
                        var baseOffsetX = 0f
                        var baseOffsetY = 0f
                        var lockedAxis = SwipeAxis.NONE
                        var movedBeyondSlop = false
                        var cancelled = false

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull()
                            if (change == null) {
                                cancelled = true
                                break
                            }
                            if (!change.pressed) {
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                break
                            }

                            val delta = change.positionChange()
                            totalDx += delta.x
                            totalDy += delta.y

                            if (lockedAxis == SwipeAxis.NONE) {
                                if (change.isConsumed) {
                                    cancelled = true
                                    break
                                }
                                if (kotlin.math.hypot(totalDx.toDouble(), totalDy.toDouble()) >= touchSlop) {
                                    movedBeyondSlop = true
                                }
                                val detected = GesturePhysics.detectLockedAxis(
                                    totalDx = totalDx,
                                    totalDy = totalDy,
                                    touchSlopPx = touchSlop,
                                    biasRatio = thresholds.axisLockRatio
                                )
                                when {
                                    detected == SwipeAxis.HORIZONTAL -> {
                                        lockedAxis = SwipeAxis.HORIZONTAL
                                        baseOffsetX = dragX.beginDrag()
                                        rawOffsetX = totalDx
                                        change.consume()
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        val rubberX = GesturePhysics.computeElasticDragOffset(
                                            rawOffsetPx = baseOffsetX + rawOffsetX,
                                            freeTravelPx = freeHorizontalDragPx,
                                            maxOverflowPx = maxHorizontalOverflowPx,
                                            tightness = 1.0f
                                        )
                                        dragX.updateDrag(rubberX)
                                        if (detentX.update(kotlin.math.abs(rawOffsetX))) {
                                            GestureHaptics.performThresholdDetent(view)
                                        }
                                    }
                                    detected == SwipeAxis.VERTICAL && totalDy < 0f -> {
                                        // Swipe up opens Lyrics panel
                                        lockedAxis = SwipeAxis.VERTICAL
                                        baseOffsetY = dragY.beginDrag().coerceAtMost(0f)
                                        rawOffsetY = totalDy
                                        change.consume()
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        val rubberY = GesturePhysics.computeElasticDragOffset(
                                            rawOffsetPx = (baseOffsetY + rawOffsetY).coerceAtMost(0f),
                                            freeTravelPx = freeUpDragPx,
                                            maxOverflowPx = maxUpOverflowPx,
                                            tightness = 1.1f
                                        )
                                        dragY.updateDrag(rubberY)
                                        if (detentY.update(kotlin.math.abs(rawOffsetY))) {
                                            GestureHaptics.performThresholdDetent(view)
                                        }
                                    }
                                    detected == SwipeAxis.VERTICAL && totalDy > 0f -> {
                                        // Leave downward swipe unconsumed so FullScreenPlayerScreen collapses smoothly
                                        cancelled = true
                                        break
                                    }
                                }
                            } else if (lockedAxis == SwipeAxis.HORIZONTAL) {
                                change.consume()
                                rawOffsetX += delta.x
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val rubberX = GesturePhysics.computeElasticDragOffset(
                                    rawOffsetPx = baseOffsetX + rawOffsetX,
                                    freeTravelPx = freeHorizontalDragPx,
                                    maxOverflowPx = maxHorizontalOverflowPx,
                                    tightness = 1.0f
                                )
                                dragX.updateDrag(rubberX)
                                if (detentX.update(kotlin.math.abs(rawOffsetX))) {
                                    GestureHaptics.performThresholdDetent(view)
                                }
                            } else if (lockedAxis == SwipeAxis.VERTICAL) {
                                change.consume()
                                rawOffsetY += delta.y
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val clampedUp = (baseOffsetY + rawOffsetY).coerceAtMost(0f)
                                val rubberY = GesturePhysics.computeElasticDragOffset(
                                    rawOffsetPx = clampedUp,
                                    freeTravelPx = freeUpDragPx,
                                    maxOverflowPx = maxUpOverflowPx,
                                    tightness = 1.1f
                                )
                                dragY.updateDrag(rubberY)
                                if (detentY.update(kotlin.math.abs(rawOffsetY))) {
                                    GestureHaptics.performThresholdDetent(view)
                                }
                            }
                        }

                        var releaseVx = 0f
                        var releaseVy = 0f

                        if (!cancelled) {
                            val vel = velocityTracker.calculateVelocity()
                            releaseVx = GesturePhysics.clampReleaseVelocity(vel.x, maxVelocityPx)
                            releaseVy = GesturePhysics.clampReleaseVelocity(vel.y, maxVelocityPx)
                            when (lockedAxis) {
                                SwipeAxis.HORIZONTAL -> {
                                    val dir = GesturePhysics.evaluateSwipeDirection(
                                        totalDx = rawOffsetX,
                                        totalDy = 0f,
                                        vx = releaseVx,
                                        vy = 0f,
                                        distanceThresholdPx = swipeDistancePx,
                                        velocityThresholdPxPerSec = swipeVelocityPx,
                                        minDragForVelocityPx = minDragForVelocityPx,
                                        allowLeft = true,
                                        allowRight = true,
                                        allowUp = false,
                                        allowDown = false,
                                        biasRatio = 1.0f
                                    )
                                    if (dir == SwipeDirection.LEFT && cooldownGuard.tryConsume()) {
                                        if (!detentX.isEngaged) GestureHaptics.performConfirm(view)
                                        trackSwipeDirection = -1
                                        latestOnSwipeLeft()
                                    } else if (dir == SwipeDirection.RIGHT && cooldownGuard.tryConsume()) {
                                        if (!detentX.isEngaged) GestureHaptics.performConfirm(view)
                                        trackSwipeDirection = 1
                                        latestOnSwipeRight()
                                    }
                                }
                                SwipeAxis.VERTICAL -> {
                                    val dir = GesturePhysics.evaluateSwipeDirection(
                                        totalDx = 0f,
                                        totalDy = rawOffsetY,
                                        vx = 0f,
                                        vy = releaseVy,
                                        distanceThresholdPx = swipeDistancePx * 0.88f,
                                        velocityThresholdPxPerSec = swipeVelocityPx,
                                        minDragForVelocityPx = minDragForVelocityPx,
                                        allowLeft = false,
                                        allowRight = false,
                                        allowUp = true,
                                        allowDown = false,
                                        biasRatio = 1.0f
                                    )
                                    if (dir == SwipeDirection.UP && cooldownGuard.tryConsume()) {
                                        if (!detentY.isEngaged) GestureHaptics.performConfirm(view)
                                        latestOnSwipeUp()
                                    }
                                }
                                SwipeAxis.NONE -> {
                                    if (!movedBeyondSlop) {
                                        latestOnClick()
                                    }
                                }
                            }
                        }

                        if (dragX.value != 0f) {
                            dragX.settleTo(
                                scope = scope,
                                targetPx = 0f,
                                velocityPxPerSec = releaseVx * 0.45f,
                                animationSpec = GestureSprings.ArtworkReturn
                            )
                        }
                        if (dragY.value != 0f) {
                            dragY.settleTo(
                                scope = scope,
                                targetPx = 0f,
                                velocityPxPerSec = releaseVy * 0.45f,
                                animationSpec = GestureSprings.ArtworkReturn
                            )
                        }
                    }
                }
        ) {
            // Backlight artwork-derived atmospheric glow halo (rendered behind preserved 260.dp artwork)
            Spacer(
                modifier = Modifier
                    .size(260.dp)
                    .graphicsLayer {
                        scaleX = breathScale.value * 1.06f
                        scaleY = breathScale.value * 1.06f
                        translationX = dragX.value * 0.35f
                        translationY = dragY.value * 0.35f
                        alpha = (glowOpacity.value * 0.74f).coerceIn(0f, 1f)
                    }
                    .drawWithCache {
                        val haloRadius = size.width * 0.90f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val haloBrush = Brush.radialGradient(
                            0.0f to animatedAccentHighlight.copy(alpha = 0.30f),
                            0.36f to animatedPrimaryGlow.copy(alpha = 0.26f),
                            0.68f to animatedSecondaryTone.copy(alpha = 0.12f),
                            1.0f to Color.Transparent,
                            center = center,
                            radius = haloRadius
                        )
                        onDrawBehind {
                            drawCircle(
                                brush = haloBrush,
                                radius = haloRadius,
                                center = center
                            )
                        }
                    }
            )

            // Main Floating Glass Artwork Card with Smooth Physics Gestures
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .graphicsLayer {
                        val dx = dragX.value
                        val dy = dragY.value
                        val dragFrac = GesturePhysics.computeNormalizedProgress(dx, swipeDistancePx)
                        val dragScale = 1f - (dragFrac * 0.03f)
                        scaleX = breathScale.value * dragScale
                        scaleY = breathScale.value * dragScale
                        translationX = dx
                        translationY = dy
                        rotationZ = (dx / 24.dp.toPx() * 2.2f).coerceIn(-7f, 7f)
                    }
                    .shadow(
                        elevation = 18.dp,
                        shape = RoundedCornerShape(32.dp),
                        ambientColor = animatedPrimaryGlow.copy(alpha = 0.42f),
                        spotColor = animatedBottomDepth.copy(alpha = 0.65f)
                    )
                    .clip(RoundedCornerShape(32.dp))
                    .border(
                        width = 0.75.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                lerp(Color.White, animatedControlBorderTint, 0.22f).copy(alpha = 0.32f),
                                Color.White.copy(alpha = 0.10f),
                                animatedPrimaryGlow.copy(alpha = 0.14f)
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                        ),
                        shape = RoundedCornerShape(32.dp)
                    )
                    .drawWithCache {
                        val highlightBrush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.12f),
                                Color.White.copy(alpha = 0.04f),
                                Color.Transparent
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(size.width * 0.65f, size.height * 0.45f)
                        )
                        onDrawWithContent {
                            drawContent()
                            // Top-left physical glass inner highlight reflection
                            drawRect(brush = highlightBrush)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = song,
                    transitionSpec = {
                        when (trackSwipeDirection) {
                            -1 -> {
                                // Swiped left -> Next track glides in from right with spring physics
                                (slideInHorizontally(
                                    animationSpec = GestureSprings.ArtworkContentSlide,
                                    initialOffsetX = { fullWidth -> (fullWidth * 0.30f).toInt() }
                                ) + fadeIn(
                                    animationSpec = GestureSprings.ArtworkContentFade
                                ) + scaleIn(
                                    animationSpec = GestureSprings.ArtworkContentScale,
                                    initialScale = 0.93f
                                )).togetherWith(
                                    slideOutHorizontally(
                                        animationSpec = GestureSprings.ArtworkContentSlide,
                                        targetOffsetX = { fullWidth -> (-fullWidth * 0.28f).toInt() }
                                    ) + fadeOut(
                                        animationSpec = tween(durationMillis = 190, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))
                                    ) + scaleOut(
                                        animationSpec = GestureSprings.ArtworkContentScale,
                                        targetScale = 0.93f
                                    )
                                )
                            }
                            1 -> {
                                // Swiped right -> Previous track glides in from left with spring physics
                                (slideInHorizontally(
                                    animationSpec = GestureSprings.ArtworkContentSlide,
                                    initialOffsetX = { fullWidth -> (-fullWidth * 0.30f).toInt() }
                                ) + fadeIn(
                                    animationSpec = GestureSprings.ArtworkContentFade
                                ) + scaleIn(
                                    animationSpec = GestureSprings.ArtworkContentScale,
                                    initialScale = 0.93f
                                )).togetherWith(
                                    slideOutHorizontally(
                                        animationSpec = GestureSprings.ArtworkContentSlide,
                                        targetOffsetX = { fullWidth -> (fullWidth * 0.28f).toInt() }
                                    ) + fadeOut(
                                        animationSpec = tween(durationMillis = 190, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))
                                    ) + scaleOut(
                                        animationSpec = GestureSprings.ArtworkContentScale,
                                        targetScale = 0.93f
                                    )
                                )
                            }
                            else -> {
                                fadeIn(animationSpec = tween(durationMillis = 320, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))) togetherWith
                                fadeOut(animationSpec = tween(durationMillis = 240, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)))
                            }
                        }
                    },
                    label = "full_player_artwork_crossfade",
                    modifier = Modifier.fillMaxSize()
                ) { targetSong ->
                    if (targetSong != null) {
                        SongArtwork(
                            song = targetSong,
                            viewModel = viewModel,
                            modifier = Modifier
                                .size(260.dp)
                                .clip(RoundedCornerShape(32.dp)),
                            placeholderFontSize = 72.sp,
                            crossfadeDurationMs = 160
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.logo),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(260.dp)
                                .clip(RoundedCornerShape(32.dp))
                        )
                    }
                }
            }
        }
    }
}

// --- Player Progress Scrubber Composable (Isolated for High-Refresh Performance) ---
@Composable
fun PlayerProgressScrubber(
    viewModel: MusicViewModel,
    modifier: Modifier = Modifier,
    accentColor: Color = LocalAmbientAccentColor.current
) {
    val progress by viewModel.playbackManager.currentProgress.collectAsStateWithLifecycle()
    val duration by viewModel.playbackManager.duration.collectAsStateWithLifecycle()

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val safeDuration = remember(duration) { duration.coerceAtLeast(0L) }
    val displayFraction = if (isDragging) {
        dragFraction
    } else {
        if (safeDuration > 0) (progress.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f) else 0f
    }

    val displayProgressMs = if (isDragging) {
        (dragFraction * safeDuration).toLong().coerceIn(0L, safeDuration)
    } else {
        progress.coerceIn(0L, if (safeDuration > 0) safeDuration else Long.MAX_VALUE)
    }

    val displaySeconds = displayProgressMs / 1000L
    val formattedProgress = remember(displaySeconds) { formatMs(displaySeconds * 1000L) }
    val safeDurationSeconds = safeDuration / 1000L
    val formattedDuration = remember(safeDurationSeconds) { formatMs(safeDuration) }

    Column(modifier = modifier.fillMaxWidth()) {
        Slider(
            value = displayFraction,
            onValueChange = { fraction ->
                isDragging = true
                dragFraction = fraction.coerceIn(0f, 1f)
            },
            onValueChangeFinished = {
                val targetMs = (dragFraction * safeDuration).toLong().coerceIn(0L, safeDuration)
                viewModel.playbackManager.seekTo(targetMs)
                isDragging = false
            },
            colors = SliderDefaults.colors(
                activeTrackColor = accentColor,
                inactiveTrackColor = Color.White.copy(alpha = 0.14f),
                thumbColor = Color.White
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = formattedProgress, color = Color.White.copy(alpha = 0.56f), fontSize = 12.sp)
            Text(text = formattedDuration, color = Color.White.copy(alpha = 0.56f), fontSize = 12.sp)
        }
    }
}

// --- Canvas Audio Visualizer ---
@Composable
fun CanvasAudioVisualizer(
    isPlaying: Boolean,
    primaryAccent: Color = LocalAmbientAccentColor.current,
    secondaryAccent: Color = primaryAccent.copy(alpha = 0.78f)
) {
    if (!isPlaying) {
        // Resting static wave to save GPU & CPU cycles when paused
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(vertical = 12.dp)
        ) {
            val width = size.width
            val midY = size.height / 2f
            drawLine(
                color = primaryAccent.copy(alpha = 0.24f),
                start = Offset(0f, midY),
                end = Offset(width, midY),
                strokeWidth = 2.dp.toPx()
            )
        }
        return
    }

    val infiniteTransition = rememberInfiniteTransition(label = "visualizer_anim")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 2f * Math.PI.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    val path1 = remember { Path() }
    val path2 = remember { Path() }
    val path3 = remember { Path() }
    val reusablePaths = remember { listOf(path1, path2, path3) }
    val wave0Color = primaryAccent.copy(alpha = 0.58f)
    val wave1Color = secondaryAccent.copy(alpha = 0.36f)
    val wave2Color = lerp(primaryAccent, Color.White, 0.35f).copy(alpha = 0.18f)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(vertical = 12.dp)
    ) {
        val width = size.width
        val height = size.height
        val midY = height / 2f

        // Draw multiple overlapping glowing fluid sine-waves synchronized with artwork accents
        for (waveIndex in 0..2) {
            val amp = 15.dp.toPx() - (waveIndex * 4.dp.toPx())
            val freq = (2f * Math.PI.toFloat()) / width * (waveIndex + 1.2f)

            val p = reusablePaths[waveIndex]
            p.reset()
            p.moveTo(0f, midY)
            var x = 0
            val step = 8
            while (x <= width.toInt()) {
                val y = midY + amp * sin(freq * x + phase + (waveIndex * 1.5f))
                p.lineTo(x.toFloat(), y)
                x += step
            }
            p.lineTo(width, midY)

            drawPath(
                path = p,
                color = when (waveIndex) {
                    0 -> wave0Color
                    1 -> wave1Color
                    else -> wave2Color
                },
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

// --- Synchronized LRC Lyrics Panel ---
@Composable
fun AssociateLrcDialog(
    song: Song,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit
) {
    var customPathInput by remember { mutableStateOf("") }
    val context = LocalContext.current

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLyrics(song, uri, context.contentResolver) { success ->
                if (success) {
                    Toast.makeText(context, "Lyrics imported successfully!", Toast.LENGTH_SHORT).show()
                    onDismiss()
                } else {
                    Toast.makeText(context, "Failed to import lyrics.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    // Scan parent directory for .lrc files off Main thread
    var localLrcFiles by remember(song.path) { mutableStateOf<List<File>>(emptyList()) }
    LaunchedEffect(song.path) {
        localLrcFiles = withContext(Dispatchers.IO) {
            try {
                val file = File(song.path)
                val parent = file.parentFile
                if (parent != null && parent.exists() && parent.isDirectory) {
                    parent.listFiles { f -> f.extension.lowercase() == "lrc" }?.toList() ?: emptyList()
                } else {
                    emptyList()
                }
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Link Lyrics (.lrc / .txt)",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Select a lyric file (.txt or .lrc) from your device storage, or link an existing one.",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 13.sp
                )

                Button(
                    onClick = {
                        filePickerLauncher.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC)),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(imageVector = Icons.Default.FileUpload, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose Lyric File (.txt/.lrc)", color = Color.White, fontWeight = FontWeight.Bold)
                }

                if (localLrcFiles.isNotEmpty()) {
                    Text(
                        "Found in same folder:",
                        color = Color(0xFFC084FC),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        localLrcFiles.forEach { lrcFile ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidGlass(cornerRadius = 12.dp, alpha = 0.12f, refractBackdrop = false)
                                    .clickable {
                                        viewModel.associateLrcFile(song, lrcFile.absolutePath) { success ->
                                            if (success) {
                                                Toast.makeText(context, "Lyrics linked successfully!", Toast.LENGTH_SHORT).show()
                                                onDismiss()
                                            } else {
                                                Toast.makeText(context, "Failed to link lyrics.", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Description,
                                        contentDescription = null,
                                        tint = Color(0xFFC084FC),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = lrcFile.name,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    "Link",
                                    color = Color(0xFFC084FC),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Or enter absolute path:",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = customPathInput,
                        onValueChange = { customPathInput = it },
                        placeholder = { Text("/sdcard/Music/song.lrc", color = Color.White.copy(alpha = 0.4f)) },
                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFFC084FC),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                        )
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (customPathInput.isNotBlank()) {
                        viewModel.associateLrcFile(song, customPathInput.trim()) { success ->
                            if (success) {
                                Toast.makeText(context, "Lyrics linked successfully!", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            } else {
                                Toast.makeText(context, "Failed to link lyrics. Make sure file exists.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    } else {
                        Toast.makeText(context, "Please enter a valid path or select a file.", Toast.LENGTH_SHORT).show()
                    }
                }
            ) {
                Text("Link Path", color = Color(0xFFC084FC), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White.copy(alpha = 0.6f))
            }
        },
        containerColor = Color(0xFF13111C).copy(alpha = 0.95f),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(24.dp))
    )
}

@Composable
fun LyricsPanel(
    song: Song?,
    viewModel: MusicViewModel,
    onBackClick: () -> Unit,
    onSwipeLeft: () -> Unit = {},
    onSwipeRight: () -> Unit = {},
    onSwipeDown: () -> Unit = {}
) {
    val lyricsUiState by viewModel.lyricsUiState.collectAsStateWithLifecycle()
    val rawLyrics by viewModel.currentLyrics.collectAsStateWithLifecycle()
    val lrcLines by viewModel.lrcLines.collectAsStateWithLifecycle()
    val isLyricsSynced by viewModel.isLyricsSynced.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGeneratingLyrics.collectAsStateWithLifecycle()
    val lyricsError by viewModel.lyricsError.collectAsStateWithLifecycle()
    val artworkColor by viewModel.artworkColor.collectAsStateWithLifecycle()
    val artworkColorSecondary by viewModel.artworkColorSecondary.collectAsStateWithLifecycle()

    val lyricsDragX = remember { FluidDragChannel(0f) }
    val lyricsDragY = remember { FluidDragChannel(0f) }
    val lyricsScope = rememberCoroutineScope()
    val lyricsDensity = LocalDensity.current
    val lyricsTouchSlop = LocalViewConfiguration.current.touchSlop
    val lyricsCooldown = remember { SwipeCooldownGuard(cooldownMs = 220L) }
    val latestOnSwipeLeft by rememberUpdatedState(onSwipeLeft)
    val latestOnSwipeRight by rememberUpdatedState(onSwipeRight)
    val latestOnSwipeDown by rememberUpdatedState(onSwipeDown)

    val lyricsThresholds = GesturePhysics.DEFAULT_THRESHOLDS
    val lyricsSwipeDistancePx = with(lyricsDensity) { lyricsThresholds.lyricsSwipeDistanceDp.dp.toPx() }
    val lyricsSwipeVelocityPx = with(lyricsDensity) { lyricsThresholds.lyricsSwipeVelocityDpPerSec.dp.toPx() }
    val lyricsMinDragVelocityPx = with(lyricsDensity) { 22.dp.toPx() }
    val lyricsMaxVelPx = with(lyricsDensity) { 4200.dp.toPx() }

    val animatedArtworkColor by animateColorAsState(
        targetValue = artworkColor,
        animationSpec = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
        label = "lyrics_dominant_glow"
    )
    val animatedArtworkColorSecondary by animateColorAsState(
        targetValue = artworkColorSecondary,
        animationSpec = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
        label = "lyrics_secondary_glow"
    )
    
    var showAssociateDialog by remember { mutableStateOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current

    if (showAssociateDialog && song != null) {
        AssociateLrcDialog(
            song = song,
            viewModel = viewModel,
            onDismiss = { showAssociateDialog = false }
        )
    }

    // Outer stationary wrapper prevents translation feedback jitter and lets LazyColumn consume vertical scroll first
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(lyricsTouchSlop) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    val detentX = GestureDetentTracker(engageThresholdPx = lyricsSwipeDistancePx)
                    val detentY = GestureDetentTracker(engageThresholdPx = lyricsSwipeDistancePx)

                    var totalDx = 0f
                    var totalDy = 0f
                    var rawDx = 0f
                    var rawDy = 0f
                    var baseDx = 0f
                    var baseDy = 0f
                    var lockedAxis = SwipeAxis.NONE
                    var cancelled = false

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull()
                        if (change == null) {
                            cancelled = true
                            break
                        }
                        if (!change.pressed) {
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            break
                        }

                        val delta = change.positionChange()
                        totalDx += delta.x
                        totalDy += delta.y

                        if (lockedAxis == SwipeAxis.NONE) {
                            if (change.isConsumed) {
                                cancelled = true
                                break
                            }
                            val detected = GesturePhysics.detectLockedAxis(
                                totalDx = totalDx,
                                totalDy = totalDy,
                                touchSlopPx = lyricsTouchSlop,
                                biasRatio = lyricsThresholds.axisLockRatio
                            )
                            if (detected == SwipeAxis.HORIZONTAL) {
                                lockedAxis = SwipeAxis.HORIZONTAL
                                baseDx = lyricsDragX.beginDrag()
                                rawDx = totalDx
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val elasticX = GesturePhysics.computeElasticDragOffset(
                                    rawOffsetPx = baseDx + rawDx,
                                    freeTravelPx = lyricsSwipeDistancePx * 0.70f,
                                    maxOverflowPx = lyricsSwipeDistancePx * 0.85f,
                                    tightness = 1.05f
                                )
                                lyricsDragX.updateDrag(elasticX)
                                if (detentX.update(kotlin.math.abs(rawDx))) {
                                    GestureHaptics.performThresholdDetent(view)
                                }
                            } else if (detected == SwipeAxis.VERTICAL && totalDy > 0f) {
                                lockedAxis = SwipeAxis.VERTICAL
                                baseDy = lyricsDragY.beginDrag().coerceAtLeast(0f)
                                rawDy = totalDy
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val elasticY = GesturePhysics.computeElasticDragOffset(
                                    rawOffsetPx = (baseDy + rawDy).coerceAtLeast(0f),
                                    freeTravelPx = lyricsSwipeDistancePx * 0.75f,
                                    maxOverflowPx = lyricsSwipeDistancePx * 1.05f,
                                    tightness = 1.0f
                                )
                                lyricsDragY.updateDrag(elasticY)
                                if (detentY.update(kotlin.math.abs(rawDy))) {
                                    GestureHaptics.performThresholdDetent(view)
                                }
                            } else if (detected == SwipeAxis.VERTICAL && totalDy < 0f) {
                                cancelled = true
                                break
                            }
                        } else {
                            change.consume()
                            rawDx += delta.x
                            rawDy += delta.y
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            if (lockedAxis == SwipeAxis.HORIZONTAL) {
                                val elasticX = GesturePhysics.computeElasticDragOffset(
                                    rawOffsetPx = baseDx + rawDx,
                                    freeTravelPx = lyricsSwipeDistancePx * 0.70f,
                                    maxOverflowPx = lyricsSwipeDistancePx * 0.85f,
                                    tightness = 1.05f
                                )
                                lyricsDragX.updateDrag(elasticX)
                                if (detentX.update(kotlin.math.abs(rawDx))) {
                                    GestureHaptics.performThresholdDetent(view)
                                }
                            } else {
                                val elasticY = GesturePhysics.computeElasticDragOffset(
                                    rawOffsetPx = (baseDy + rawDy).coerceAtLeast(0f),
                                    freeTravelPx = lyricsSwipeDistancePx * 0.75f,
                                    maxOverflowPx = lyricsSwipeDistancePx * 1.05f,
                                    tightness = 1.0f
                                )
                                lyricsDragY.updateDrag(elasticY)
                                if (detentY.update(kotlin.math.abs(rawDy))) {
                                    GestureHaptics.performThresholdDetent(view)
                                }
                            }
                        }
                    }

                    var releaseVx = 0f
                    var releaseVy = 0f

                    if (!cancelled) {
                        val vel = velocityTracker.calculateVelocity()
                        releaseVx = GesturePhysics.clampReleaseVelocity(vel.x, lyricsMaxVelPx)
                        releaseVy = GesturePhysics.clampReleaseVelocity(vel.y, lyricsMaxVelPx)
                        when (lockedAxis) {
                            SwipeAxis.VERTICAL -> {
                                val dir = GesturePhysics.evaluateSwipeDirection(
                                    totalDx = 0f,
                                    totalDy = rawDy,
                                    vx = 0f,
                                    vy = releaseVy,
                                    distanceThresholdPx = lyricsSwipeDistancePx,
                                    velocityThresholdPxPerSec = lyricsSwipeVelocityPx,
                                    minDragForVelocityPx = lyricsMinDragVelocityPx,
                                    allowLeft = false,
                                    allowRight = false,
                                    allowUp = false,
                                    allowDown = true,
                                    biasRatio = 1.0f
                                )
                                if (dir == SwipeDirection.DOWN && lyricsCooldown.tryConsume()) {
                                    if (!detentY.isEngaged) GestureHaptics.performConfirm(view)
                                    latestOnSwipeDown()
                                }
                            }
                            SwipeAxis.HORIZONTAL -> {
                                val dir = GesturePhysics.evaluateSwipeDirection(
                                    totalDx = rawDx,
                                    totalDy = 0f,
                                    vx = releaseVx,
                                    vy = 0f,
                                    distanceThresholdPx = lyricsSwipeDistancePx,
                                    velocityThresholdPxPerSec = lyricsSwipeVelocityPx,
                                    minDragForVelocityPx = lyricsMinDragVelocityPx,
                                    allowLeft = true,
                                    allowRight = true,
                                    allowUp = false,
                                    allowDown = false,
                                    biasRatio = 1.0f
                                )
                                if (dir == SwipeDirection.LEFT && lyricsCooldown.tryConsume()) {
                                    if (!detentX.isEngaged) GestureHaptics.performConfirm(view)
                                    latestOnSwipeLeft()
                                } else if (dir == SwipeDirection.RIGHT && lyricsCooldown.tryConsume()) {
                                    if (!detentX.isEngaged) GestureHaptics.performConfirm(view)
                                    latestOnSwipeRight()
                                }
                            }
                            SwipeAxis.NONE -> Unit
                        }
                    }

                    if (lyricsDragX.value != 0f) {
                        lyricsDragX.settleTo(
                            scope = lyricsScope,
                            targetPx = 0f,
                            velocityPxPerSec = releaseVx * 0.40f,
                            animationSpec = GestureSprings.ArtworkReturn
                        )
                    }
                    if (lyricsDragY.value != 0f) {
                        lyricsDragY.settleTo(
                            scope = lyricsScope,
                            targetPx = 0f,
                            velocityPxPerSec = releaseVy * 0.40f,
                            animationSpec = GestureSprings.ArtworkReturn
                        )
                    }
                }
            }
    ) {
        val lyricsGlowBackdrop = rememberLiquidGlassBackdropState()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = lyricsDragX.value * 0.35f
                    translationY = lyricsDragY.value.coerceAtLeast(0f) * 0.55f
                }
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF09090B))
        ) {
        // Immersive Dynamic Artwork-Driven Accent Glow captured for Liquid Glass refraction
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropSource(lyricsGlowBackdrop)
                .background(Color(0xFF09090B))
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .dynamicBlur(90f)
            ) {
                drawCircle(
                    color = animatedArtworkColor.copy(alpha = 0.22f), // Dynamic Dominant Glow
                    radius = size.width * 0.7f,
                    center = Offset(size.width * 0.15f, size.height * 0.35f)
                )
                drawCircle(
                    color = animatedArtworkColorSecondary.copy(alpha = 0.18f), // Dynamic Secondary Glow
                    radius = size.width * 0.6f,
                    center = Offset(size.width * 0.85f, size.height * 0.75f)
                )
            }
        }

        // Apple-inspired Real Liquid Glass layer refracting artwork glow backdrop
        CompositionLocalProvider(LocalContentGlassBackdrop provides lyricsGlowBackdrop) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .liquidGlass(cornerRadius = 28.dp, alpha = 0.18f, level = GlassLevel.FLOATING)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            // Subtle minimalist drag pill & header with gestures
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.20f))
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (lyricsUiState) {
                            is LyricsUiState.SyncedAvailable -> "Karaoke Sync Mode"
                            is LyricsUiState.StaticAvailable -> "Static Text Lyrics"
                            is LyricsUiState.Loading -> "Searching Lyrics..."
                            is LyricsUiState.Generating -> "Generating AI Lyrics..."
                            is LyricsUiState.Empty, is LyricsUiState.Idle -> "Static Text Lyrics"
                        },
                        color = artworkColor, // Dynamic Active Highlight Color
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (lyricsError != null) {
                        Text(
                            text = lyricsError ?: "",
                            color = Color.Red.copy(alpha = 0.8f),
                            fontSize = 10.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                
                IconButton(onClick = onBackClick) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (val uiState = lyricsUiState) {
                is LyricsUiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                            .testTag("lyrics_loading_container"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(32.dp),
                                color = artworkColor,
                                strokeWidth = 2.5.dp
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Searching lyrics...",
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                is LyricsUiState.Idle -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No song playing",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                is LyricsUiState.StaticAvailable -> {
                    val staticLines = remember(uiState.lyricsText) {
                        uiState.lyricsText.lines().filter { it.isNotBlank() }
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("static_lyrics_list")
                    ) {
                        itemsIndexed(
                            items = staticLines,
                            key = { index, line -> "static_${index}_${line.hashCode()}" }
                        ) { _, line ->
                            Text(
                                text = line,
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = 21.sp,
                                lineHeight = 29.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                is LyricsUiState.Empty, is LyricsUiState.Generating -> {
                    val generatingActive = isGenerating || uiState is LyricsUiState.Generating
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                            .testTag("lyrics_empty_container"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (generatingActive) "Generating lyrics with AI..." else "No synchronized lyrics available.",
                                color = Color.White,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = LocalTextStyle.current.copy(
                                    shadow = Shadow(
                                        color = artworkColor.copy(alpha = 0.8f), // Dynamic dominant glow for static fallback
                                        offset = Offset(0f, 0f),
                                        blurRadius = 20f
                                    )
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(32.dp))
                            if (song != null) {
                                Button(
                                    onClick = { viewModel.generateLyrics(song) },
                                    enabled = !generatingActive,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF8A2EFF)
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth(0.7f)
                                        .height(48.dp)
                                        .testTag("generate_ai_lyrics_button")
                                ) {
                                    if (generatingActive) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Searching with AI...", color = Color.White)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = Color(0xFF22D3EE)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Generate AI Lyrics", color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                OutlinedButton(
                                    onClick = { showAssociateDialog = true },
                                    enabled = !generatingActive,
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = Color.White
                                    ),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth(0.7f)
                                        .height(48.dp)
                                        .testTag("import_lyrics_file_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FileUpload,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.8f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Import Lyrics File", color = Color.White)
                                }
                            }
                        }
                    }
                }

                is LyricsUiState.SyncedAvailable -> {
                // Spotify/Apple Music Quality Premium Karaoke Synced Lyrics Engine with Smooth Centered Auto-Scroll
                val offset by viewModel.lyricsOffsetMs.collectAsStateWithLifecycle()
                val trackDurationMs by viewModel.playbackManager.duration.collectAsStateWithLifecycle()
                val synchronizedTimestampState = rememberSynchronizedLyricTimestampState(
                    progressFlow = viewModel.playbackManager.currentProgress,
                    isPlayingFlow = viewModel.playbackManager.isPlaying,
                    playbackSpeedFlow = viewModel.playbackManager.playbackSpeed,
                    offsetMs = offset
                )
                val activeIndex by remember(lrcLines, offset) {
                    viewModel.playbackManager.currentProgress
                        .map { progress -> findActiveLyricIndex(lrcLines, progress + offset) }
                        .distinctUntilChanged()
                }.collectAsStateWithLifecycle(
                    initialValue = findActiveLyricIndex(
                        lrcLines,
                        viewModel.playbackManager.currentProgress.value + offset
                    )
                )

                val listState = rememberLazyListState()

                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val containerHeight = maxHeight
                        val centerPadding = (containerHeight / 2 - 28.dp).coerceAtLeast(0.dp)

                        // Smoothly animate scroll to keep active lyric line centered
                        LaunchedEffect(activeIndex) {
                            if (lrcLines.isNotEmpty() && activeIndex in lrcLines.indices) {
                                val activeLineText = lrcLines[activeIndex].text
                                Log.d("LyricsSync", "[LYRICS]\nLRC URL: ${song?.lyricsLrcUrl ?: song?.lyricsUrl}\nfetch status: active\nnumber of parsed lines: ${lrcLines.size}\ncurrent active lyric: $activeLineText")
                                listState.animateScrollToItem(
                                    index = activeIndex,
                                    scrollOffset = 0
                                )
                            }
                        }

                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(top = centerPadding, bottom = centerPadding),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(
                                items = lrcLines,
                                key = { index, line -> "${index}_${line.timestampMs}" }
                            ) { index, line ->
                                val isActive = index == activeIndex
                                val relativeDistance = index - activeIndex

                                val targetAlpha = when {
                                    isActive -> 1f
                                    relativeDistance == 1 -> 0.58f
                                    relativeDistance == 2 -> 0.38f
                                    relativeDistance > 2 -> 0.22f
                                    relativeDistance == -1 -> 0.44f
                                    relativeDistance == -2 -> 0.28f
                                    else -> 0.16f
                                }

                                val animatedAlpha by animateFloatAsState(
                                    targetValue = targetAlpha,
                                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                                    label = "lyric_alpha_$index"
                                )

                                val animatedScale by animateFloatAsState(
                                    targetValue = if (isActive) 1.04f else 0.96f,
                                    animationSpec = spring(
                                        dampingRatio = 0.76f,
                                        stiffness = 320f
                                    ),
                                    label = "lyric_scale_$index"
                                )

                                val glowAlpha by animateFloatAsState(
                                    targetValue = if (isActive) 0.20f else 0f,
                                    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                                    label = "lyric_glow_$index"
                                )

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            alpha = animatedAlpha
                                            scaleX = animatedScale
                                            scaleY = animatedScale
                                        }
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                                            viewModel.playbackManager.seekTo(line.timestampMs)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    // Soft ambient artwork glow under the active line
                                    if (glowAlpha > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .size(width = 280.dp, height = 70.dp)
                                                .graphicsLayer { alpha = glowAlpha }
                                                .background(
                                                    brush = Brush.radialGradient(
                                                        colors = listOf(
                                                            artworkColor.copy(alpha = 0.35f),
                                                            Color.Transparent
                                                        )
                                                    )
                                                )
                                        )
                                    }

                                    if (isActive) {
                                        val currentLineStartMs = line.timestampMs
                                        val nextLineStartMs = lrcLines.getOrNull(index + 1)?.timestampMs
                                            ?: if (trackDurationMs > currentLineStartMs) {
                                                currentLineStartMs + (trackDurationMs - currentLineStartMs).coerceIn(1800L, 6500L)
                                            } else {
                                                currentLineStartMs + 4500L
                                            }

                                        SynchronizedLyricRevealText(
                                            text = line.text,
                                            lineStartMs = currentLineStartMs,
                                            lineEndMs = nextLineStartMs.coerceAtLeast(currentLineStartMs + 100L),
                                            timestampProvider = { synchronizedTimestampState.value },
                                            artworkColor = artworkColor
                                        )
                                    } else {
                                        Text(
                                            text = line.text,
                                            color = Color.White,
                                            fontSize = 22.sp,
                                            lineHeight = 28.sp,
                                            fontWeight = if (kotlin.math.abs(relativeDistance) <= 1) FontWeight.SemiBold else FontWeight.Medium,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
        }
    }
}


// --- Word Highlight Helper Composable ---
@Composable
fun WordHighlightText(
    text: String,
    elapsedMs: Long,
    durationMs: Long,
    artworkColor: Color
) {
    SynchronizedLyricRevealText(
        text = text,
        lineStartMs = 0L,
        lineEndMs = durationMs.coerceAtLeast(100L),
        timestampProvider = { elapsedMs.coerceAtLeast(0L) },
        artworkColor = artworkColor
    )
}

// --- Audio FX & Equalizer Sheet Dialog ---
@Composable
fun AudioFxDialog(
    viewModel: MusicViewModel,
    onDismiss: () -> Unit
) {
    val eqEnabled by viewModel.playbackManager.isEqualizerEnabled.collectAsStateWithLifecycle()
    val bassStrength by viewModel.playbackManager.bassBoostStrength.collectAsStateWithLifecycle()
    val virtualStrength by viewModel.playbackManager.virtualizerStrength.collectAsStateWithLifecycle()
    val loudnessGain by viewModel.playbackManager.loudnessGain.collectAsStateWithLifecycle()
    val reverbPreset by viewModel.playbackManager.reverbPreset.collectAsStateWithLifecycle()

    val playbackSpeed by viewModel.playbackManager.playbackSpeed.collectAsStateWithLifecycle()
    val playbackPitch by viewModel.playbackManager.playbackPitch.collectAsStateWithLifecycle()

    val view = androidx.compose.ui.platform.LocalView.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Sound FX & Tuning", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Switch(
                    checked = eqEnabled,
                    onCheckedChange = { viewModel.playbackManager.setEqualizerEnabled(it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFC084FC))
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                // SECTION 1: MASTER SOUND FX
                Text(
                    text = "MASTER AUDIO EFFECTS",
                    color = Color(0xFFC084FC),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )

                // Bass Boost
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Bass Boost Strength", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                        Text("${(bassStrength / 10)}%", color = Color(0xFFC084FC), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = bassStrength.toFloat(),
                        onValueChange = { viewModel.playbackManager.setBassBoostStrength(it.toInt()) },
                        valueRange = 0f..1000f,
                        enabled = eqEnabled,
                        colors = SliderDefaults.colors(activeTrackColor = Color(0xFFC084FC))
                    )
                }

                // Virtualizer
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Liquid Virtualizer", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                        Text("${(virtualStrength / 10)}%", color = Color(0xFF22D3EE), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = virtualStrength.toFloat(),
                        onValueChange = { viewModel.playbackManager.setVirtualizerStrength(it.toInt()) },
                        valueRange = 0f..1000f,
                        enabled = eqEnabled,
                        colors = SliderDefaults.colors(activeTrackColor = Color(0xFF22D3EE))
                    )
                }

                // Loudness Enhancer
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Loudness Enhancer", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                        Text("${(loudnessGain / 10)} dB", color = Color(0xFFF43F5E), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = loudnessGain.toFloat(),
                        onValueChange = { viewModel.playbackManager.setLoudnessGain(it.toInt()) },
                        valueRange = 0f..1000f,
                        enabled = eqEnabled,
                        colors = SliderDefaults.colors(activeTrackColor = Color(0xFFF43F5E))
                    )
                }

                // Reverb Presets Row
                Column {
                    Text("Preset Reverb Environment", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    val reverbNames = listOf("None", "Small Room", "Medium Room", "Large Room", "Medium Hall", "Large Hall", "Plate")
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(reverbNames, key = { _, name -> name }) { idx, name ->
                            val isSelected = reverbPreset.toInt() == idx
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSelected && eqEnabled) Color(0xFFC084FC) 
                                        else if (isSelected) Color(0xFFC084FC).copy(alpha = 0.4f)
                                        else Color.White.copy(alpha = 0.06f)
                                    )
                                    .clickable(enabled = eqEnabled) {
                                        view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                        viewModel.playbackManager.setReverbPreset(idx.toShort())
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = name,
                                    color = if (isSelected && eqEnabled) Color.Black else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Divider(color = Color.White.copy(alpha = 0.08f))

                // SECTION 2: TIMBRE & SPEED
                Text(
                    text = "PITCH & TEMPO CONTROLS",
                    color = Color(0xFF22D3EE),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )

                // Playback Speed
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Playback Speed", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(String.format("%.2fx", playbackSpeed), color = Color(0xFF22D3EE), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Reset",
                                color = Color.White.copy(alpha = 0.4f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    viewModel.playbackManager.setPlaybackSpeed(1.0f)
                                }
                            )
                        }
                    }
                    Slider(
                        value = playbackSpeed,
                        onValueChange = { viewModel.playbackManager.setPlaybackSpeed(it) },
                        valueRange = 0.5f..2.0f,
                        colors = SliderDefaults.colors(activeTrackColor = Color(0xFF22D3EE))
                    )
                }

                // Playback Pitch
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Playback Pitch", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(String.format("%.2fx", playbackPitch), color = Color(0xFF34D399), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Reset",
                                color = Color.White.copy(alpha = 0.4f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    viewModel.playbackManager.setPlaybackPitch(1.0f)
                                }
                            )
                        }
                    }
                    Slider(
                        value = playbackPitch,
                        onValueChange = { viewModel.playbackManager.setPlaybackPitch(it) },
                        valueRange = 0.5f..2.0f,
                        colors = SliderDefaults.colors(activeTrackColor = Color(0xFF34D399))
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = Color(0xFFC084FC), fontWeight = FontWeight.Bold)
            }
        },
        containerColor = Color(0xFF0F172A),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(24.dp))
    )
}

@Composable
fun SleepTimerDialog(
    viewModel: MusicViewModel,
    onDismiss: () -> Unit
) {
    val remainingMs by viewModel.playbackManager.sleepTimeRemaining.collectAsStateWithLifecycle()
    val stopOnCurrentSongEnd by viewModel.playbackManager.stopOnCurrentSongEnd.collectAsStateWithLifecycle()
    val isTimerActive = remainingMs > 0 || stopOnCurrentSongEnd
    
    var customMinutesStr by remember { mutableStateOf("") }
    
    val view = androidx.compose.ui.platform.LocalView.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Sleep Timer", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (isTimerActive) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Active Sleep Timer",
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (stopOnCurrentSongEnd) "Stop at End of Song" else formatMs(remainingMs),
                                color = Color(0xFFC084FC),
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Black
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                    viewModel.playbackManager.stopSleepTimer()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Turn Off Timer", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Text("Select Duration", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                
                // Pre-defined quick selections row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(5, 15, 30, 45, 60).forEach { mins ->
                        val isSelected = !stopOnCurrentSongEnd && (remainingMs > 0 && Math.abs(remainingMs - mins * 60 * 1000L) < 5000L)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) Color(0xFFC084FC) else Color(0xFF1E293B))
                                .clickable {
                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                    viewModel.playbackManager.startSleepTimer(mins)
                                    onDismiss()
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${mins}m",
                                color = if (isSelected) Color.Black else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Custom duration input field
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customMinutesStr,
                        onValueChange = { newValue ->
                            if (newValue.isEmpty() || (newValue.all { it.isDigit() } && newValue.length <= 3)) {
                                customMinutesStr = newValue
                            }
                        },
                        label = { Text("Custom (mins)", color = Color.White.copy(alpha = 0.5f)) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFFC084FC),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.3f),
                            focusedLabelColor = Color(0xFFC084FC)
                        ),
                        modifier = Modifier.weight(1f),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                        )
                    )
                    Button(
                        onClick = {
                            val mins = customMinutesStr.toIntOrNull()
                            if (mins != null && mins > 0) {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                viewModel.playbackManager.startSleepTimer(mins)
                                onDismiss()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC)),
                        enabled = customMinutesStr.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text("Set", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }

                Divider(modifier = Modifier.fillMaxWidth(), color = Color.White.copy(alpha = 0.1f))

                // End of song option
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            viewModel.playbackManager.startSleepTimerAtSongEnd()
                            onDismiss()
                        }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = if (stopOnCurrentSongEnd) Color(0xFFC084FC) else Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("When Current Song Ends", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("Stop playback at the end of this track", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                        }
                    }
                    RadioButton(
                        selected = stopOnCurrentSongEnd,
                        onClick = {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            viewModel.playbackManager.startSleepTimerAtSongEnd()
                            onDismiss()
                        },
                        colors = RadioButtonDefaults.colors(selectedColor = Color(0xFFC084FC))
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = Color(0xFFC084FC), fontWeight = FontWeight.Bold)
            }
        },
        containerColor = Color(0xFF0F172A)
    )
}

// --- Utils ---
private fun formatMs(milliseconds: Long): String {
    val totalSecs = milliseconds / 1000
    val mins = totalSecs / 60
    val secs = totalSecs % 60
    return String.format("%d:%02d", mins, secs)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMoreActionsSheet(
    song: Song,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val isFav = favorites.any { it.songPath == song.path }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLyrics(song, uri, context.contentResolver) { success ->
                if (success) {
                    Toast.makeText(context, "Lyrics imported successfully!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Failed to import lyrics.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    if (showDeleteDialog) {
        DeleteSongConfirmationDialog(
            song = song,
            viewModel = viewModel,
            onConfirm = {
                showDeleteDialog = false
                onDismiss()
            },
            onDismiss = { showDeleteDialog = false }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        dragHandle = null,
        scrimColor = Color.Black.copy(alpha = 0.5f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .liquidGlass(cornerRadius = 28.dp, alpha = 0.20f, refractBackdrop = false)
                .padding(20.dp)
        ) {
            // Header: Cover + Title + Artist
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    SongArtwork(
                        song = song,
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = song.artist,
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Divider(color = Color.White.copy(alpha = 0.1f))
            Spacer(modifier = Modifier.height(12.dp))

            // Action Items
            ActionRowItem(
                icon = Icons.Default.PlayArrow,
                text = "Play Next",
                onClick = {
                    viewModel.playbackManager.playNext(song)
                    Toast.makeText(context, "Will play next: ${song.title}", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
            )

            ActionRowItem(
                icon = Icons.Default.Queue,
                text = "Add to Queue",
                onClick = {
                    viewModel.playbackManager.addToQueue(song)
                    Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
            )

            ActionRowItem(
                icon = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                text = if (isFav) "Favorited" else "Favorite",
                iconTint = if (isFav) Color(0xFFFF2D55) else Color.White,
                onClick = {
                    viewModel.toggleFavorite(song, !isFav)
                    Toast.makeText(context, if (isFav) "Removed from favorites" else "Added to favorites", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
            )

            if (song.isOnline) {
                val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
                val downloadState = remember(downloadStates, song.id, song.path) {
                    viewModel.getDownloadState(song)
                }
                val isDownloaded = remember(downloadState, song.id, song.path) {
                    downloadState is DownloadState.Downloaded || viewModel.isSongDownloaded(song)
                }

                when {
                    isDownloaded -> {
                        ActionRowItem(
                            icon = Icons.Default.Check,
                            text = "Downloaded",
                            iconTint = Color(0xFF4ADE80),
                            onClick = {
                                Toast.makeText(context, "Song is already downloaded for offline playback", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }
                        )
                    }
                    downloadState is DownloadState.Downloading -> {
                        val progressPct = (downloadState.progress * 100).toInt()
                        ActionRowItem(
                            icon = Icons.Default.Download,
                            text = if (progressPct > 0) "Downloading ($progressPct%)..." else "Downloading...",
                            iconTint = Color(0xFF60A5FA),
                            onClick = {
                                Toast.makeText(context, "Download in progress...", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    downloadState is DownloadState.Error -> {
                        ActionRowItem(
                            icon = Icons.Default.Refresh,
                            text = "Download Failed (Retry)",
                            iconTint = Color(0xFFFF453A),
                            onClick = {
                                Toast.makeText(context, "Retrying download for ${song.title}...", Toast.LENGTH_SHORT).show()
                                viewModel.downloadSong(song) { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                                onDismiss()
                            }
                        )
                    }
                    else -> {
                        ActionRowItem(
                            icon = Icons.Default.Download,
                            text = "Download Song",
                            onClick = {
                                Toast.makeText(context, "Downloading ${song.title}...", Toast.LENGTH_SHORT).show()
                                viewModel.downloadSong(song) { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                                onDismiss()
                            }
                        )
                    }
                }
            }

            ActionRowItem(
                icon = Icons.Default.PlaylistAdd,
                text = "Add to Playlist",
                onClick = {
                    showPlaylistDialog = true
                }
            )

            ActionRowItem(
                icon = Icons.Default.FileUpload,
                text = "Import Lyrics (.txt/.lrc)",
                onClick = {
                    filePickerLauncher.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
                }
            )

            ActionRowItem(
                icon = Icons.Default.Info,
                text = "Song Details",
                onClick = {
                    Toast.makeText(
                        context,
                        "Format: ${song.path.substringAfterLast('.', "Unknown")}\nDuration: ${song.formattedDuration}\nAlbum: ${song.album}",
                        Toast.LENGTH_LONG
                    ).show()
                    onDismiss()
                }
            )
            
            ActionRowItem(
                icon = Icons.Default.Share,
                text = "Share Track",
                onClick = {
                    onDismiss()
                    shareTrack(context, song)
                }
            )

            ActionRowItem(
                icon = Icons.Default.Delete,
                text = "Remove from Library",
                iconTint = Color(0xFFFF453A),
                onClick = {
                    showDeleteDialog = true
                }
            )
        }
    }

    if (showPlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showPlaylistDialog = false },
            title = { Text("Select Playlist", color = Color.White, fontWeight = FontWeight.Bold) },
            containerColor = Color(0xFF1E1B4B),
            text = {
                if (playlists.isEmpty()) {
                    Text("No playlists created yet. Create one from the playlists tab!", color = Color.White.copy(alpha = 0.7f))
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        playlists.forEach { playlist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.addSongToPlaylist(playlist.id, song)
                                        Toast.makeText(context, "Added to playlist ${playlist.name}", Toast.LENGTH_SHORT).show()
                                        showPlaylistDialog = false
                                        onDismiss()
                                    }
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(imageVector = Icons.Default.PlaylistPlay, contentDescription = null, tint = Color(0xFFC084FC))
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(text = playlist.name, color = Color.White, fontSize = 16.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPlaylistDialog = false }) {
                    Text("Cancel", color = Color(0xFFC084FC))
                }
            }
        )
    }
}

@Composable
fun ActionRowItem(
    icon: ImageVector,
    text: String,
    iconTint: Color = Color.White,
    onClick: () -> Unit
) {
    val view = androidx.compose.ui.platform.LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .pressScaleEffect(0.985f)
            .clickable {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
            .padding(vertical = 12.dp, horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = text,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = text,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

// --- Now Playing Apple Liquid Glass Actions Sheet ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingMoreActionsSheet(
    song: Song,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit,
    onEditMetadata: () -> Unit,
    onDeleteSong: () -> Unit,
    onShowSongInfo: () -> Unit
) {
    val context = LocalContext.current
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val isFav = favorites.any { it.songPath == song.path }
    var showPlaylistDialog by remember { mutableStateOf(false) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLyrics(song, uri, context.contentResolver) { success ->
                if (success) {
                    Toast.makeText(context, "Lyrics imported successfully!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Failed to import lyrics.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        dragHandle = null,
        scrimColor = Color.Black.copy(alpha = 0.5f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .liquidGlass(cornerRadius = 28.dp, alpha = 0.20f, refractBackdrop = false)
                .padding(20.dp)
        ) {
            // Header: Cover + Title + Artist
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    SongArtwork(
                        song = song,
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = song.artist,
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            Divider(color = Color.White.copy(alpha = 0.1f))
            Spacer(modifier = Modifier.height(8.dp))

            // Scrollable list of 17 options
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Play Next
                ActionRowItem(
                    icon = Icons.Default.PlayArrow,
                    text = "Play Next",
                    onClick = {
                        viewModel.playbackManager.playNext(song)
                        Toast.makeText(context, "Will play next: ${song.title}", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                )

                // Add to Queue
                ActionRowItem(
                    icon = Icons.Default.Queue,
                    text = "Add to Queue",
                    onClick = {
                        viewModel.playbackManager.addToQueue(song)
                        Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                )

                // Favorite
                ActionRowItem(
                    icon = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    text = if (isFav) "Remove from Favorites" else "Add to Favorites",
                    iconTint = if (isFav) Color(0xFFFF2D55) else Color.White,
                    onClick = {
                        viewModel.toggleFavorite(song, !isFav)
                        Toast.makeText(context, if (isFav) "Removed from favorites" else "Added to favorites", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                )

                // Add to Playlist
                ActionRowItem(
                    icon = Icons.Default.PlaylistAdd,
                    text = "Add to Playlist",
                    onClick = {
                        showPlaylistDialog = true
                    }
                )

                // Song Information / View Metadata
                ActionRowItem(
                    icon = Icons.Default.Info,
                    text = "Song Information & Metadata",
                    onClick = {
                        onDismiss()
                        onShowSongInfo()
                    }
                )

                // Edit Song Metadata (title, artist, album, genre, year, cover)
                ActionRowItem(
                    icon = Icons.Default.Edit,
                    text = "Edit Song Tags & Cover",
                    onClick = {
                        onDismiss()
                        onEditMetadata()
                    }
                )

                // Open File Location
                ActionRowItem(
                    icon = Icons.Default.Folder,
                    text = "Open File Location",
                    onClick = {
                        val folder = File(song.path).parent ?: "Unknown"
                        try {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            val clip = android.content.ClipData.newPlainText("Folder Location", folder)
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, "Folder path copied:\n$folder", Toast.LENGTH_LONG).show()
                        } catch (e: Exception) {
                            Toast.makeText(context, "Folder: $folder", Toast.LENGTH_LONG).show()
                        }
                        onDismiss()
                    }
                )

                // Share Song
                ActionRowItem(
                    icon = Icons.Default.Share,
                    text = "Share Song",
                    onClick = {
                        onDismiss()
                        shareTrack(context, song)
                    }
                )

                // Set as Ringtone
                ActionRowItem(
                    icon = Icons.Default.MusicNote,
                    text = "Set as Ringtone",
                    onClick = {
                        onDismiss()
                        setAsRingtone(context, song)
                    }
                )

                // Find Lyrics / Download Lyrics (Gemini Integration) - shown only when no lyrics exist
                val sheetLyricsState by viewModel.lyricsUiState.collectAsStateWithLifecycle()
                val sheetHasExistingLyrics = sheetLyricsState is LyricsUiState.SyncedAvailable ||
                    sheetLyricsState is LyricsUiState.StaticAvailable ||
                    sheetLyricsState is LyricsUiState.Loading
                if (!sheetHasExistingLyrics) {
                    ActionRowItem(
                        icon = Icons.Default.Lyrics,
                        text = "Find & Download Lyrics (AI)",
                        onClick = {
                            viewModel.generateLyrics(song)
                            Toast.makeText(context, "AI is searching lyrics online...", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                    )
                }

                // Clear Lyrics Cache
                ActionRowItem(
                    icon = Icons.Default.CleaningServices,
                    text = "Clear Lyrics Cache",
                    onClick = {
                        viewModel.clearLyricsCache(song) {
                            Toast.makeText(context, "Lyrics cache cleared", Toast.LENGTH_SHORT).show()
                        }
                        onDismiss()
                    }
                )

                // Import Lyrics
                if (!sheetHasExistingLyrics) {
                    ActionRowItem(
                        icon = Icons.Default.FileUpload,
                        text = "Import Lyrics (.txt/.lrc)",
                        onClick = {
                            filePickerLauncher.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
                        }
                    )
                }

                // Remove from Library
                ActionRowItem(
                    icon = Icons.Default.Delete,
                    text = "Remove from Library",
                    iconTint = Color(0xFFFF453A),
                    onClick = {
                        onDismiss()
                        onDeleteSong()
                    }
                )
            }
        }
    }

    if (showPlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showPlaylistDialog = false },
            title = { Text("Select Playlist", color = Color.White, fontWeight = FontWeight.Bold) },
            containerColor = Color(0xFF131A26),
            text = {
                if (playlists.isEmpty()) {
                    Text("No playlists created yet. Create one from the playlists tab!", color = Color.White.copy(alpha = 0.7f))
                } else {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        playlists.forEach { playlist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.addSongToPlaylist(playlist.id, song)
                                        Toast.makeText(context, "Added to playlist ${playlist.name}", Toast.LENGTH_SHORT).show()
                                        showPlaylistDialog = false
                                        onDismiss()
                                    }
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(imageVector = Icons.Default.PlaylistPlay, contentDescription = null, tint = Color(0xFFC084FC))
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(text = playlist.name, color = Color.White, fontSize = 16.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPlaylistDialog = false }) {
                    Text("Cancel", color = Color(0xFFC084FC))
                }
            }
        )
    }
}

// --- ID3 Edit Metadata Dialog with programmatic gradient cover art generation ---
@Composable
fun EditMetadataDialog(
    song: Song,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.artist) }
    var album by remember { mutableStateOf(song.album) }
    var genre by remember { mutableStateOf(song.genre) }
    var yearStr by remember { mutableStateOf(song.year.toString()) }
    var selectedCoverBytes by remember { mutableStateOf<ByteArray?>(null) }
    var resetCover by remember { mutableStateOf(false) }
    var coverChangeLabel by remember { mutableStateOf("Original embedded cover") }
    var isSaving by remember { mutableStateOf(false) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                val bytes = inputStream?.readBytes()
                if (bytes != null) {
                    selectedCoverBytes = bytes
                    resetCover = false
                    coverChangeLabel = "Selected gallery photo"
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to read image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val gradientPresets = listOf(
        Pair("Cosmic Dust", Pair(0xFF8E24AA.toInt(), 0xFFFF1744.toInt())),
        Pair("Mystic Teal", Pair(0xFF1DE9B6.toInt(), 0xFF3D5AFE.toInt())),
        Pair("Lemon Twist", Pair(0xFFFF9100.toInt(), 0xFF00E676.toInt())),
        Pair("Crimson Flare", Pair(0xFFF50057.toInt(), 0xFFD500F9.toInt())),
        Pair("Ocean Breeze", Pair(0xFF00E5FF.toInt(), 0xFF311B92.toInt())),
        Pair("Cyber Forest", Pair(0xFF00E676.toInt(), 0xFF3F51B5.toInt()))
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        title = {
            Text("Edit Song Metadata", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Changes are stored inside the app database and will not affect the original MP3 files.", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Song Title") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedLabelColor = Color(0xFFC084FC),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f),
                        focusedBorderColor = Color(0xFFC084FC),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text("Artist Name") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedLabelColor = Color(0xFFC084FC),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f),
                        focusedBorderColor = Color(0xFFC084FC),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = album,
                    onValueChange = { album = it },
                    label = { Text("Album Name") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedLabelColor = Color(0xFFC084FC),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f),
                        focusedBorderColor = Color(0xFFC084FC),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = genre,
                    onValueChange = { genre = it },
                    label = { Text("Genre") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedLabelColor = Color(0xFFC084FC),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f),
                        focusedBorderColor = Color(0xFFC084FC),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = yearStr,
                    onValueChange = { yearStr = it },
                    label = { Text("Year") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedLabelColor = Color(0xFFC084FC),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f),
                        focusedBorderColor = Color(0xFFC084FC),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(4.dp))
                Divider(color = Color.White.copy(alpha = 0.1f))

                // Cover section
                Text("Album Cover Image", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("Active: $coverChangeLabel", color = Color(0xFFC084FC), fontSize = 12.sp, fontWeight = FontWeight.Medium)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { imagePickerLauncher.launch("image/*") },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.1f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(imageVector = Icons.Default.PhotoLibrary, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Gallery", color = Color.White, fontSize = 12.sp)
                    }

                    Button(
                        onClick = {
                            selectedCoverBytes = null
                            resetCover = true
                            coverChangeLabel = "Revert to original cover"
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF453A).copy(alpha = 0.2f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Reset Cover", color = Color(0xFFFF453A), fontSize = 12.sp)
                    }
                }

                Text("Or choose programmed Liquid Glass gradient preset:", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                
                // Presets Row
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(gradientPresets, key = { it.first }) { preset ->
                        Box(
                            modifier = Modifier
                                .size(width = 110.dp, height = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(Color(preset.second.first), Color(preset.second.second))
                                    )
                                )
                                .clickable {
                                    val generatedArt = generateGradientArtworkBytes(preset.second.first, preset.second.second)
                                    selectedCoverBytes = generatedArt
                                    resetCover = false
                                    coverChangeLabel = "Preset: ${preset.first}"
                                }
                                .border(
                                    width = if (coverChangeLabel == "Preset: ${preset.first}") 2.dp else 0.dp,
                                    color = Color.White,
                                    shape = RoundedCornerShape(8.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                preset.first,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .background(Color.Black.copy(alpha = 0.4f))
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isSaving) return@Button
                    isSaving = true
                    val yearInt = yearStr.toIntOrNull() ?: song.year
                    viewModel.updateSongMetadata(
                        song = song,
                        title = title,
                        artist = artist,
                        album = album,
                        genre = genre,
                        year = yearInt,
                        newCoverBytes = selectedCoverBytes,
                        resetCover = resetCover,
                        onComplete = { success ->
                            isSaving = false
                            if (success) {
                                Toast.makeText(context, "Metadata override saved successfully!", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            } else {
                                Toast.makeText(context, "Failed to save metadata override.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC))
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp))
                } else {
                    Text("Save Changes", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White.copy(alpha = 0.6f))
            }
        }
    )
}

// --- Dynamic Gradient Image Producer ---
fun generateGradientArtworkBytes(color1: Int, color2: Int): ByteArray {
    val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val paint = android.graphics.Paint()
    val shader = android.graphics.LinearGradient(
        0f, 0f, 512f, 512f,
        color1, color2,
        android.graphics.Shader.TileMode.CLAMP
    )
    paint.shader = shader
    canvas.drawRect(0f, 0f, 512f, 512f, paint)
    val stream = java.io.ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream)
    val bytes = stream.toByteArray()
    bitmap.recycle()
    return bytes
}

// --- View Metadata & Song Information Dialog ---
@Composable
fun SongInfoDialog(
    song: Song,
    onDismiss: () -> Unit
) {
    val file = File(song.path)
    val sizeMb = if (file.exists()) {
        String.format("%.2f MB", file.length().toFloat() / (1024f * 1024f))
    } else {
        "Unknown Size"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF131A26),
        title = {
            Text("Song Information & Metadata", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InfoItem(label = "Title", value = song.title)
                InfoItem(label = "Artist", value = song.artist)
                InfoItem(label = "Album", value = song.album)
                InfoItem(label = "Duration", value = song.formattedDuration)
                InfoItem(label = "Genre", value = song.genre)
                InfoItem(label = "Year", value = if (song.year > 0) song.year.toString() else "Unknown")
                InfoItem(label = "File Size", value = sizeMb)
                InfoItem(label = "Format", value = song.path.substringAfterLast('.', "mp3").uppercase())
                InfoItem(label = "Full File Path", value = song.path)
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC))
            ) {
                Text("Close", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun InfoItem(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = value, color = Color.White, fontSize = 14.sp)
        Spacer(modifier = Modifier.height(4.dp))
        Divider(color = Color.White.copy(alpha = 0.05f))
    }
}

// --- Delete Song Confirmation Dialog ---
@Composable
fun DeleteSongConfirmationDialog(
    song: Song,
    viewModel: MusicViewModel,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E1414),
        title = {
            Text("Remove from Library", color = Color.White, fontWeight = FontWeight.Bold)
        },
        text = {
            Text(
                text = "Are you sure you want to remove \"${song.title}\" from your library?\n\nThe original audio file will remain untouched in your device storage.",
                color = Color.White.copy(alpha = 0.8f)
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    viewModel.deleteSong(song) { success ->
                        if (success) {
                            Toast.makeText(context, "Removed song from library", Toast.LENGTH_SHORT).show()
                            onConfirm()
                        } else {
                            Toast.makeText(context, "Failed to remove song.", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF453A))
            ) {
                Text("Remove", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White.copy(alpha = 0.6f))
            }
        }
    )
}

// --- Share Track Implementation ---
fun shareTrack(context: Context, song: Song) {
    com.example.util.SongShareUtil.shareTrack(context, song)
}

// --- Set As Ringtone Implementation ---
fun setAsRingtone(context: Context, song: Song) {
    val file = File(song.path)
    if (!file.exists()) {
        Toast.makeText(context, "Song file not found", Toast.LENGTH_SHORT).show()
        return
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !android.provider.Settings.System.canWrite(context)) {
        try {
            val intent = Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = android.net.Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Toast.makeText(context, "Grant Write Settings permission, then try again", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(context, "Please enable modify system settings in Android settings", Toast.LENGTH_SHORT).show()
        }
    } else {
        try {
            val contentValues = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DATA, file.absolutePath)
                put(android.provider.MediaStore.MediaColumns.TITLE, song.title)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "audio/mp3")
                put(android.provider.MediaStore.Audio.Media.IS_RINGTONE, true)
                put(android.provider.MediaStore.Audio.Media.IS_NOTIFICATION, false)
                put(android.provider.MediaStore.Audio.Media.IS_ALARM, false)
                put(android.provider.MediaStore.Audio.Media.IS_MUSIC, true)
            }
            val uri = android.provider.MediaStore.Audio.Media.getContentUriForPath(file.absolutePath)
            if (uri != null) {
                try {
                    context.contentResolver.delete(uri, "${android.provider.MediaStore.MediaColumns.DATA} = ?", arrayOf(file.absolutePath))
                } catch (e: Exception) {}
                
                val newUri = context.contentResolver.insert(uri, contentValues)
                if (newUri != null) {
                    android.media.RingtoneManager.setActualDefaultRingtoneUri(context, android.media.RingtoneManager.TYPE_RINGTONE, newUri)
                    Toast.makeText(context, "Set as default ringtone successfully!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Failed to insert into media provider", Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Failed to set ringtone: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
fun HiddenSongsScreen(viewModel: MusicViewModel, bottomPadding: Dp = 110.dp) {
    val hiddenSongs by viewModel.hiddenSongs.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        // Header with Back button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { viewModel.navigateBack() },
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back to Settings",
                    tint = Color.White
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                "Hidden Songs",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (hiddenSongs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VisibilityOff,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.3f),
                        modifier = Modifier.size(64.dp)
                    )
                    Text(
                        "No hidden songs found",
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 15.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = bottomPadding + 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(hiddenSongs, key = { if (it.id.isNotBlank()) it.id else it.path }) { song ->
                    val songId = if (song.id.isNotBlank()) song.id else song.path

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .staggeredEntranceEffect(offsetY = 14.dp, key = "hid:$songId")
                            .liquidGlass(cornerRadius = 16.dp, alpha = 0.08f, refractBackdrop = false)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Artwork Thumbnail
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                        ) {
                            SongArtwork(
                                song = song,
                                viewModel = viewModel,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        // Title / Artist
                        Column(
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = song.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = song.artist,
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Restore Button
                        Button(
                            onClick = { viewModel.restoreSong(song) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFC084FC).copy(alpha = 0.15f),
                                contentColor = Color(0xFFC084FC)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Restore,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Restore", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidAmbientBackdrop(
    isVisible: Boolean,
    artworkColor: Color,
    artworkColorSecondary: Color,
    artworkColorTertiary: Color
) {
    if (!isVisible) return

    val ambientTransitionSpec = remember {
        tween<Color>(
            durationMillis = 2400,
            easing = FastOutSlowInEasing
        )
    }

    val colorPrimaryState = animateColorAsState(
        targetValue = artworkColor,
        animationSpec = ambientTransitionSpec,
        label = "animated_color_primary"
    )
    val colorSecondaryState = animateColorAsState(
        targetValue = artworkColorSecondary,
        animationSpec = ambientTransitionSpec,
        label = "animated_color_secondary"
    )
    val colorTertiaryState = animateColorAsState(
        targetValue = artworkColorTertiary,
        animationSpec = ambientTransitionSpec,
        label = "animated_color_tertiary"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "liquid_bg")

    val blob1X = infiniteTransition.animateFloat(
        initialValue = 0.1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "blob1_x"
    )
    val blob1Y = infiniteTransition.animateFloat(
        initialValue = 0.15f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(14000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "blob1_y"
    )

    val blob2X = infiniteTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(16000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "blob2_x"
    )
    val blob2Y = infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(13000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "blob2_y"
    )

    val blob3X = infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(18000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "blob3_x"
    )
    val blob3Y = infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(15000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "blob3_y"
    )

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .dynamicBlur(32f)
    ) {
        drawCircle(
            color = colorPrimaryState.value.copy(alpha = 0.16f),
            radius = size.width * 0.70f,
            center = Offset(size.width * blob1X.value, size.height * blob1Y.value)
        )
        drawCircle(
            color = colorSecondaryState.value.copy(alpha = 0.14f),
            radius = size.width * 0.65f,
            center = Offset(size.width * blob2X.value, size.height * blob2Y.value)
        )
        drawCircle(
            color = colorTertiaryState.value.copy(alpha = 0.12f),
            radius = size.width * 0.60f,
            center = Offset(size.width * blob3X.value, size.height * blob3Y.value)
        )
    }
}

private fun findActiveLyricIndex(lrcLines: List<LrcLine>, adjustedProgress: Long): Int {
    if (lrcLines.isEmpty()) return 0
    var low = 0
    var high = lrcLines.size - 1
    var candidate = 0
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lrcLines[mid].timestampMs <= adjustedProgress) {
            candidate = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return candidate
}


