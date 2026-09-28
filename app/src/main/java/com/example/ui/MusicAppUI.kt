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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asComposeRenderEffect
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.example.R
import com.example.data.PlaylistEntity
import com.example.data.Song
import com.example.player.MusicService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.*
import androidx.compose.ui.composed
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlin.math.cos
import kotlin.math.sin

// --- Premium Liquid Glass System ---

val LocalAmbientAccentColor = compositionLocalOf { Color(0xFF7C3AED) }

enum class GlassLevel {
    PRIMARY,    // Large major cards & containers
    SECONDARY,  // Smaller controls, chips, secondary cards
    FLOATING    // Floating dock, mini player, search bars, modals
}

private val topEdgeRefractionBrush = Brush.horizontalGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.03f),
        Color.White.copy(alpha = 0.10f),
        Color.White.copy(alpha = 0.10f),
        Color.White.copy(alpha = 0.03f)
    )
)

private val blurEffectCache = HashMap<Float, androidx.compose.ui.graphics.RenderEffect?>()
private val dominantGradientCache = java.util.Collections.synchronizedMap(HashMap<Int, Triple<Color, Color, Color>>())

private data class GlassDepthParams(
    val baseColor: Color,
    val topHighlightAlpha: Float,
    val topBorderAlpha: Float,
    val sideBorderAlpha: Float,
    val bottomBorderAlpha: Float,
    val bottomShadowAlpha: Float,
    val shadowElevation: Dp,
    val ambientGlowAlpha: Float,
    val spotShadowAlpha: Float
)

/**
 * High-end Liquid Glass modifier with clean translucent dark glass material,
 * micro shadows, subtle inner top-left specular highlights, and physical edge refraction depth.
 */
fun Modifier.liquidGlass(
    cornerRadius: Dp = 24.dp,
    borderWidth: Dp = 0.75.dp,
    alpha: Float = 0.08f,
    level: GlassLevel = GlassLevel.PRIMARY,
    tintColor: Color = Color.White
): Modifier = composed {
    val ambientAccent = LocalAmbientAccentColor.current

    val params = when (level) {
        GlassLevel.PRIMARY -> GlassDepthParams(
            baseColor = if (tintColor == Color.White) Color(0xFF111425).copy(alpha = alpha) else tintColor.copy(alpha = alpha),
            topHighlightAlpha = 0.07f,
            topBorderAlpha = 0.18f,
            sideBorderAlpha = 0.08f,
            bottomBorderAlpha = 0.02f,
            bottomShadowAlpha = 0.03f,
            shadowElevation = 8.dp,
            ambientGlowAlpha = 0.12f,
            spotShadowAlpha = 0.22f
        )
        GlassLevel.SECONDARY -> GlassDepthParams(
            baseColor = if (tintColor == Color.White) Color(0xFF13172B).copy(alpha = alpha) else tintColor.copy(alpha = alpha),
            topHighlightAlpha = 0.10f,
            topBorderAlpha = 0.22f,
            sideBorderAlpha = 0.09f,
            bottomBorderAlpha = 0.03f,
            bottomShadowAlpha = 0.04f,
            shadowElevation = 5.dp,
            ambientGlowAlpha = 0.16f,
            spotShadowAlpha = 0.26f
        )
        GlassLevel.FLOATING -> GlassDepthParams(
            baseColor = if (tintColor == Color.White) Color(0xFF140A1E).copy(alpha = alpha) else tintColor.copy(alpha = alpha),
            topHighlightAlpha = 0.14f,
            topBorderAlpha = 0.28f,
            sideBorderAlpha = 0.12f,
            bottomBorderAlpha = 0.04f,
            bottomShadowAlpha = 0.06f,
            shadowElevation = 16.dp,
            ambientGlowAlpha = 0.24f,
            spotShadowAlpha = 0.36f
        )
    }

    val dynamicAmbientShadow = if (tintColor != Color.White) {
        tintColor.copy(alpha = params.ambientGlowAlpha)
    } else {
        ambientAccent.copy(alpha = params.ambientGlowAlpha)
    }

    this
        .shadow(
            elevation = params.shadowElevation,
            shape = RoundedCornerShape(cornerRadius),
            ambientColor = dynamicAmbientShadow,
            spotColor = Color.Black.copy(alpha = params.spotShadowAlpha)
        )
        .background(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = params.topHighlightAlpha),
                    params.baseColor,
                    params.baseColor
                )
            ),
            shape = RoundedCornerShape(cornerRadius)
        )
        .border(
            width = borderWidth,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = params.topBorderAlpha),
                    Color.White.copy(alpha = params.sideBorderAlpha),
                    Color.White.copy(alpha = params.bottomBorderAlpha)
                ),
                start = Offset(0f, 0f),
                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
            ),
            shape = RoundedCornerShape(cornerRadius)
        )
        .drawWithContent {
            drawContent()
            val r = cornerRadius.toPx()
            val w = size.width
            val h = size.height
            if (w > 0 && h > 0) {
                val corner = r.coerceAtMost(minOf(w, h) / 2f)
                val inset = 1f

                // 1. Physical Glass Thickness: Top-edge specular refraction arc
                val topEdgePath = Path().apply {
                    moveTo(inset, corner)
                    quadraticBezierTo(inset, inset, corner, inset)
                    lineTo(w - corner, inset)
                    quadraticBezierTo(w - inset, inset, w - inset, corner)
                }
                drawPath(
                    path = topEdgePath,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = params.topBorderAlpha * 0.25f),
                            Color.White.copy(alpha = params.topBorderAlpha * 0.85f),
                            Color.White.copy(alpha = params.topBorderAlpha * 0.85f),
                            Color.White.copy(alpha = params.topBorderAlpha * 0.20f)
                        ),
                        startX = 0f,
                        endX = w
                    ),
                    style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
                )

                // 2. Subtle Inner Highlight: Light physically hitting upper/upper-left and softly feathering inward
                val highlightHeight = (h * 0.38f).coerceAtMost(52.dp.toPx())
                if (highlightHeight > 0) {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = params.topHighlightAlpha),
                                Color.White.copy(alpha = params.topHighlightAlpha * 0.30f),
                                Color.Transparent
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(w * 0.5f, highlightHeight)
                        ),
                        size = androidx.compose.ui.geometry.Size(w, highlightHeight)
                    )
                }

                // 3. Subtle Bottom Glass Edge Shadow: Simulates light absorption and physical depth at lower bevel
                val bottomDepthHeight = (h * 0.18f).coerceAtMost(22.dp.toPx())
                if (bottomDepthHeight > 0) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = params.bottomShadowAlpha)
                            ),
                            startY = h - bottomDepthHeight,
                            endY = h
                        ),
                        topLeft = Offset(0f, h - bottomDepthHeight),
                        size = androidx.compose.ui.geometry.Size(w, bottomDepthHeight)
                    )
                }
            }
        }
}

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
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "press_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (isPressed) pressedAlpha else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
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
    val triggerKey = key ?: remember(index) { "stagger_anim_$index" }
    var hasEnteredViewport by remember(triggerKey) { mutableStateOf(false) }

    val animAlpha = remember(triggerKey) { Animatable(0f) }
    val animTranslationY = remember(triggerKey) { Animatable(offsetY.value) }
    val animScale = remember(triggerKey) { Animatable(0.985f) }

    DisposableEffect(triggerKey) {
        onDispose {
            hasEnteredViewport = false
        }
    }

    LaunchedEffect(triggerKey, hasEnteredViewport) {
        if (!hasEnteredViewport) return@LaunchedEffect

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
        val effect = blurEffectCache.getOrPut(radius) {
            try {
                android.graphics.RenderEffect.createBlurEffect(
                    radius, radius, android.graphics.Shader.TileMode.CLAMP
                ).asComposeRenderEffect()
            } catch (e: Exception) {
                null
            }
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
            val cached = dominantGradientCache[cacheKey]
            if (cached != null) {
                primaryColor = cached.first
                secondaryColor = cached.second
                tertiaryColor = cached.third
                return@LaunchedEffect
            }

            withContext(Dispatchers.Default) {
                try {
                    val bitmap = BitmapFactory.decodeByteArray(artworkBytes, 0, artworkBytes.size)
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
                        dominantGradientCache[cacheKey] = result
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
    placeholderFontSize: TextUnit = 20.sp
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val rawCoverUrl = song.coverUrl ?: song.artworkUri
    val resolvedCoverUrl = remember(song) {
        AudioSourceResolver.resolveArtworkUri(song) ?: rawCoverUrl
    }

    if (!resolvedCoverUrl.isNullOrBlank() && !resolvedCoverUrl.equals("null", ignoreCase = true)) {
        var isImageError by remember(resolvedCoverUrl) { mutableStateOf(false) }

        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            if (!isImageError) {
                AsyncImage(
                    model = coil.request.ImageRequest.Builder(context)
                        .data(resolvedCoverUrl)
                        .crossfade(true)
                        .listener(
                            onSuccess = { _, _ ->
                                Log.d("SongArtwork", "[COVER]\ncover URL: $resolvedCoverUrl\nload status: success\nerror: none")
                            },
                            onError = { _, result ->
                                Log.e("SongArtwork", "[COVER]\ncover URL: $resolvedCoverUrl\nload status: failed\nerror: ${result.throwable.message}")
                                isImageError = true
                            }
                        )
                        .build(),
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

    var artworkBytes by remember(song.path) { mutableStateOf<ByteArray?>(null) }
    var isLoading by remember(song.path) { mutableStateOf(!song.isOnline) }

    LaunchedEffect(song.path) {
        if (!song.isOnline) {
            isLoading = true
            artworkBytes = viewModel.getSongArtwork(song.path)
            isLoading = false
        }
    }

    Box(modifier = modifier) {
        Crossfade(
            targetState = artworkBytes to isLoading,
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
            label = "song_artwork_crossfade",
            modifier = Modifier.fillMaxSize()
        ) { (bytes, loading) ->
            if (bytes != null) {
                AsyncImage(
                    model = bytes,
                    contentDescription = "Album Artwork",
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
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun MusicAppUI(viewModel: MusicViewModel) {
    val context = LocalContext.current
    val currentScreen by viewModel.currentScreen.collectAsState()
    val artworkColor by viewModel.artworkColor.collectAsState()
    val currentSong by viewModel.playbackManager.currentSong.collectAsState()
    
    // Bottom Sheet Player state
    var isPlayerSheetExpanded by remember { mutableStateOf(false) }

    // More actions sheet state
    var selectedSongForMenu by remember { mutableStateOf<Song?>(null) }
    var showActionSheet by remember { mutableStateOf(false) }

    // User Profile and Auth bottom sheet states
    var showAuthSheet by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    val currentUser by viewModel.currentUser.collectAsState()
    
    val selectedOnlineArtist by viewModel.selectedOnlineArtist.collectAsState()

    val onMoreClickAction: (Song) -> Unit = { song ->
        selectedSongForMenu = song
        showActionSheet = true
    }

    // Start background playback service
    LaunchedEffect(Unit) {
        val intent = Intent(context, MusicService::class.java)
        context.startService(intent)
    }

    // Permission handling
    var permissionsGranted by remember { mutableStateOf(false) }
    val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    permissionsGranted = requiredPermissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permissionsGranted = results.values.all { it }
    }

    LaunchedEffect(Unit) {
        if (!permissionsGranted) {
            launcher.launch(requiredPermissions)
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

    val artworkColorSecondary by viewModel.artworkColorSecondary.collectAsState()
    val artworkColorTertiary by viewModel.artworkColorTertiary.collectAsState()

    // Animated Ambient Background Colors with slower, fluid interpolation
    val ambientTransitionSpec = tween<Color>(
        durationMillis = 2400,
        easing = FastOutSlowInEasing
    )

    val animatedBgColorPrimary by animateColorAsState(
        targetValue = artworkColor,
        animationSpec = ambientTransitionSpec,
        label = "animated_color_primary"
    )
    val animatedBgColorSecondary by animateColorAsState(
        targetValue = artworkColorSecondary,
        animationSpec = ambientTransitionSpec,
        label = "animated_color_secondary"
    )
    val animatedBgColorTertiary by animateColorAsState(
        targetValue = artworkColorTertiary,
        animationSpec = ambientTransitionSpec,
        label = "animated_color_tertiary"
    )

    CompositionLocalProvider(LocalAmbientAccentColor provides animatedBgColorPrimary) {
        Box(
            modifier = Modifier.fillMaxSize()
        ) {
            // Real-Time Dynamic Blurred Backdrop
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF020512))
        ) {
            val infiniteTransition = rememberInfiniteTransition(label = "liquid_bg")
            
            val blob1X by infiniteTransition.animateFloat(
                initialValue = 0.1f,
                targetValue = 0.35f,
                animationSpec = infiniteRepeatable(
                    animation = tween(12000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "blob1_x"
            )
            val blob1Y by infiniteTransition.animateFloat(
                initialValue = 0.15f,
                targetValue = 0.35f,
                animationSpec = infiniteRepeatable(
                    animation = tween(14000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "blob1_y"
            )
            
            val blob2X by infiniteTransition.animateFloat(
                initialValue = 0.9f,
                targetValue = 0.65f,
                animationSpec = infiniteRepeatable(
                    animation = tween(16000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "blob2_x"
            )
            val blob2Y by infiniteTransition.animateFloat(
                initialValue = 0.85f,
                targetValue = 0.6f,
                animationSpec = infiniteRepeatable(
                    animation = tween(13000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "blob2_y"
            )

            val blob3X by infiniteTransition.animateFloat(
                initialValue = 0.4f,
                targetValue = 0.65f,
                animationSpec = infiniteRepeatable(
                    animation = tween(18000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "blob3_x"
            )
            val blob3Y by infiniteTransition.animateFloat(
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
                // Primary blob (subtle atmospheric ambient glow)
                drawCircle(
                    color = animatedBgColorPrimary.copy(alpha = 0.16f),
                    radius = size.width * 0.70f,
                    center = Offset(size.width * blob1X, size.height * blob1Y)
                )
                // Secondary blob
                drawCircle(
                    color = animatedBgColorSecondary.copy(alpha = 0.14f),
                    radius = size.width * 0.65f,
                    center = Offset(size.width * blob2X, size.height * blob2Y)
                )
                // Tertiary blob
                drawCircle(
                    color = animatedBgColorTertiary.copy(alpha = 0.12f),
                    radius = size.width * 0.60f,
                    center = Offset(size.width * blob3X, size.height * blob3Y)
                )
            }

            // Dark luxury contrast overlay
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
        if (!permissionsGranted) {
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

            // Main content scaffold
            Column(modifier = Modifier.fillMaxSize()) {
                // Header & search area
                HeaderArea(
                    viewModel = viewModel,
                    onProfileClick = {
                        if (currentUser != null) showProfileSheet = true else showAuthSheet = true
                    }
                )

                // Active content area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val screenOrder = remember {
                        listOf("home", "songs", "albums", "artists", "playlists", "folders", "settings", "hidden_songs", "song_request", "admin_upload", "admin_notifications", "admin_requests")
                    }
                    AnimatedContent(
                        targetState = currentScreen,
                        transitionSpec = {
                            val initialIdx = screenOrder.indexOf(initialState).let { if (it >= 0) it else 0 }
                            val targetIdx = screenOrder.indexOf(targetState).let { if (it >= 0) it else 0 }
                            val direction = if (targetIdx >= initialIdx) 1 else -1

                            (slideInHorizontally(
                                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                                initialOffsetX = { fullWidth -> (fullWidth * 0.08f * direction).toInt() }
                            ) + fadeIn(
                                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                            ) + scaleIn(
                                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                                initialScale = 0.985f
                            )).togetherWith(
                                slideOutHorizontally(
                                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                                    targetOffsetX = { fullWidth -> (-fullWidth * 0.08f * direction).toInt() }
                                ) + fadeOut(
                                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                                ) + scaleOut(
                                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                                    targetScale = 0.985f
                                )
                            )
                        },
                        label = "screen_transitions"
                    ) { screen ->
                        when (screen) {
                            "home" -> HomeScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, onMoreClick = onMoreClickAction, bottomPadding = bottomOverlayHeightDp)
                            "songs" -> SongsScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, onMoreClick = onMoreClickAction, bottomPadding = bottomOverlayHeightDp)
                            "albums" -> AlbumsScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, bottomPadding = bottomOverlayHeightDp)
                            "artists" -> ArtistsScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, bottomPadding = bottomOverlayHeightDp)
                            "folders" -> FoldersScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, bottomPadding = bottomOverlayHeightDp)
                            "playlists" -> PlaylistsScreen(viewModel, onSongSelected = { isPlayerSheetExpanded = true }, bottomPadding = bottomOverlayHeightDp)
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
                        }
                    }
                }
            }

            // Bottom Overlay Container (Mini Player + Floating Navigation Bar)
            AnimatedVisibility(
                visible = !isPlayerSheetExpanded,
                enter = slideInVertically(
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                    initialOffsetY = { it }
                ) + fadeIn(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
                exit = slideOutVertically(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    targetOffsetY = { it }
                ) + fadeOut(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)),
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

                    // Floating Custom Navigation Bar
                    FloatingNavigationBar(viewModel = viewModel)
                }
            }

            // Full Screen Player Sheet Overlay
            AnimatedVisibility(
                visible = isPlayerSheetExpanded,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f)
                ) + fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(260, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing)),
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(100f)
            ) {
                FullScreenPlayerScreen(
                    viewModel = viewModel,
                    onMinimize = { isPlayerSheetExpanded = false }
                )
            }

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

            // Online Artist Profile Screen Overlay
            if (selectedOnlineArtist != null) {
                ArtistProfileScreen(
                    artist = selectedOnlineArtist!!,
                    viewModel = viewModel,
                    onBack = { viewModel.selectOnlineArtist(null) },
                    onSongSelected = { isPlayerSheetExpanded = true },
                    onMoreClick = onMoreClickAction
                )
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
    val currentScreen by viewModel.currentScreen.collectAsState()
    var searchActive by remember { mutableStateOf(false) }
    val query by viewModel.searchQuery.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()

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
                    onToggle = { searchActive = !searchActive }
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
fun FloatingNavigationBar(viewModel: MusicViewModel) {
    val currentScreen by viewModel.currentScreen.collectAsState()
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

    // Outer Floating Glass Dock Container (Spacious, prominent rounded pill matching reference design)
    Box(
        modifier = Modifier
            .testTag("bottom-navigation-bar")
            .padding(horizontal = 14.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .height(76.dp)
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(38.dp),
                ambientColor = Color.Black.copy(alpha = 0.35f),
                spotColor = Color.Black.copy(alpha = 0.50f)
            )
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF140A1E),
                        Color(0xFF090B16)
                    )
                ),
                shape = RoundedCornerShape(38.dp)
            )
            .border(
                width = 0.75.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.22f),
                        Color(0xFFC084FC).copy(alpha = 0.14f),
                        Color.White.copy(alpha = 0.04f)
                    )
                ),
                shape = RoundedCornerShape(38.dp)
            )
    ) {
        // Inner Specular Light Ridge along the upper curvature for physical glass refraction
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(1.dp)
                .border(
                    width = 0.5.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.14f),
                            Color.Transparent,
                            Color(0xFF8B5CF6).copy(alpha = 0.06f)
                        )
                    ),
                    shape = RoundedCornerShape(37.dp)
                )
        )

        // Top Subtle Ambient Purple Glow across the dock's upper edge
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.5.dp)
                .padding(horizontal = 38.dp)
                .align(Alignment.TopCenter)
                .background(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFFC084FC).copy(alpha = 0.30f),
                            Color(0xFFE9D5FF).copy(alpha = 0.45f),
                            Color(0xFFC084FC).copy(alpha = 0.30f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Interactive Content Area with 5 Evenly Distributed Items
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 5.dp)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val totalWidth = maxWidth
                val itemWidth = totalWidth / items.size

                // 240ms Smooth Fluid Transition for Selected Capsule Glide
                val animatedPillOffset by animateDpAsState(
                    targetValue = itemWidth * selectedIndex,
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                    label = "nav_pill_slide"
                )

                // Soft Radial Ambient Purple Glow Halo trailing behind the Active Capsule
                Box(
                    modifier = Modifier
                        .offset(x = animatedPillOffset)
                        .width(itemWidth)
                        .fillMaxHeight()
                        .padding(horizontal = 2.dp, vertical = 2.dp)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFA855F7).copy(alpha = 0.22f),
                                    Color(0xFF7C3AED).copy(alpha = 0.10f),
                                    Color.Transparent
                                )
                            ),
                            shape = RoundedCornerShape(30.dp)
                        )
                )

                // Large Prominent Rounded Purple Glass Active Capsule (Reference Design)
                Box(
                    modifier = Modifier
                        .offset(x = animatedPillOffset)
                        .width(itemWidth)
                        .fillMaxHeight()
                        .padding(horizontal = 3.dp, vertical = 2.dp)
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF9333EA).copy(alpha = 0.40f),
                                    Color(0xFF6B21A8).copy(alpha = 0.46f),
                                    Color(0xFF4C1D95).copy(alpha = 0.50f)
                                )
                            ),
                            shape = RoundedCornerShape(28.dp)
                        )
                        .border(
                            width = 0.75.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFFF5EEFF).copy(alpha = 0.45f),
                                    Color(0xFFC084FC).copy(alpha = 0.25f),
                                    Color(0xFF7E22CE).copy(alpha = 0.10f)
                                )
                            ),
                            shape = RoundedCornerShape(28.dp)
                        )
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

                        // Snappy Tactile Press Micro-Compression (0.985f scale)
                        val pressScale by animateFloatAsState(
                            targetValue = if (isPressed) 0.985f else 1f,
                            animationSpec = tween(
                                durationMillis = if (isPressed) 80 else 140,
                                easing = FastOutSlowInEasing
                            ),
                            label = "nav_item_press_scale_$index"
                        )
                        val pressAlpha by animateFloatAsState(
                            targetValue = if (isPressed) 0.94f else 1f,
                            animationSpec = tween(
                                durationMillis = if (isPressed) 80 else 140,
                                easing = FastOutSlowInEasing
                            ),
                            label = "nav_item_press_alpha_$index"
                        )

                        // Fluid Active State Progress (240ms Ease-Out)
                        val activeProgress by animateFloatAsState(
                            targetValue = if (isSelected) 1f else 0f,
                            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                            label = "nav_active_progress_$index"
                        )

                        // Subtle Micro-Scale Animation for Active State Transition
                        val activeScaleProgress by animateFloatAsState(
                            targetValue = if (isSelected) 1f else 0f,
                            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                            label = "nav_active_scale_$index"
                        )
                        val activeScale = 0.985f + (0.015f * activeScaleProgress)
                        val iconLift = -0.75.dp * activeProgress
                        val itemColor = Color.White.copy(alpha = 0.55f + (0.45f * activeProgress))

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(30.dp))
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
                                // Centered Icon Container with Lift, 0.95x->1.05x Scale & Tactile Compression
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .graphicsLayer {
                                            scaleX = activeScale * pressScale
                                            scaleY = activeScale * pressScale
                                            alpha = pressAlpha
                                            translationY = iconLift.toPx()
                                        }
                                ) {
                                    // Inactive Icon Layer (soft/dimmer white)
                                    if (activeProgress < 0.99f) {
                                        Icon(
                                            imageVector = item.icon,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.55f),
                                            modifier = Modifier
                                                .size(26.dp)
                                                .graphicsLayer {
                                                    alpha = 1f - activeProgress
                                                }
                                        )
                                    }
                                    // Active Icon Layer (crisp solid white)
                                    if (activeProgress > 0.01f) {
                                        Icon(
                                            imageVector = item.icon,
                                            contentDescription = item.label,
                                            tint = Color.White,
                                            modifier = Modifier
                                                .size(26.dp)
                                                .graphicsLayer {
                                                    alpha = activeProgress
                                                }
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                // Text Label directly below the icon (0.95x->1.05x Scale synchronized with sliding capsule)
                                Text(
                                    text = item.label,
                                    fontSize = 12.sp,
                                    color = itemColor,
                                    fontWeight = if (activeProgress > 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                                    letterSpacing = 0.1.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = activeScale * pressScale
                                        scaleY = activeScale * pressScale
                                        alpha = pressAlpha
                                        translationY = (iconLift * 0.35f).toPx()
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
    bottomPadding: Dp = 110.dp
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val songs by viewModel.allSongs.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val onlineResults by viewModel.onlineSearchResults.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val isAdmin = currentUser?.isAdmin == true && currentUser?.email?.equals(com.example.firebase.FirebaseManager.ADMIN_EMAIL, ignoreCase = true) == true

    LaunchedEffect(query) {
        if (query.isNotBlank()) {
            viewModel.searchOnline(query)
        }
    }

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
                key = { _, s -> if (s.id.isNotBlank()) s.id else s.path }
            ) { index, song ->
                SongListItem(
                    song = song,
                    index = index,
                    viewModel = viewModel,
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
                        val matchingLocal = songs.find { it.path == history.songPath }
                        val targetSong = matchingLocal ?: reconstructed

                        SongGlassCard(
                            title = history.title,
                            artist = history.artist,
                            song = targetSong,
                            viewModel = viewModel,
                            onClick = {
                                if (targetSong.isOnline) {
                                    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                                    val net = cm?.activeNetwork
                                    val caps = net?.let { cm.getNetworkCapabilities(it) }
                                    val isConnected = caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

                                    if (isConnected) {
                                        viewModel.playbackManager.setQueue(listOf(targetSong), 0)
                                        onSongSelected()
                                    } else {
                                        Toast.makeText(context, "Internet connection is required to play this online song.", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    val file = File(targetSong.path)
                                    val exists = file.exists() || targetSong.path.startsWith("content://")
                                    if (exists) {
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
                                .liquidGlass(cornerRadius = 20.dp, alpha = 0.12f, level = GlassLevel.SECONDARY),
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
                        val matchingSong = songs.find { it.path == fav.songPath }
                        SongGlassCard(
                            title = fav.title,
                            artist = fav.artist,
                            song = matchingSong,
                            viewModel = viewModel,
                            onClick = {
                                matchingSong?.let {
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
            key = { _, song -> if (song.id.isNotBlank()) song.id else song.path }
        ) { index, song ->
            SongListItem(
                song = song,
                index = index,
                viewModel = viewModel,
                modifier = Modifier,
                onClick = {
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
    val featuredSongs by viewModel.onlineFeaturedSongs.collectAsState()
    val trendingSongs by viewModel.onlineTrendingSongs.collectAsState()
    val onlineArtists by viewModel.onlineArtists.collectAsState()
    val selectedGenre by viewModel.onlineGenreFilter.collectAsState()
    val allPublished by viewModel.allOnlinePublishedSongs.collectAsState()
    val isLoading by viewModel.isOnlineLoading.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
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
                    tintColor = Color(0xFFC084FC)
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
    onClick: () -> Unit
) {
    val view = androidx.compose.ui.platform.LocalView.current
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
                    shape = RoundedCornerShape(22.dp),
                    ambientColor = Color.Black.copy(alpha = 0.30f),
                    spotColor = Color.Black.copy(alpha = 0.45f)
                )
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF121526).copy(alpha = 0.45f))
                .border(
                    width = 0.75.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.20f),
                            Color.White.copy(alpha = 0.04f)
                        )
                    ),
                    shape = RoundedCornerShape(22.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (song != null) {
                SongArtwork(
                    song = song,
                    viewModel = viewModel,
                    modifier = Modifier.fillMaxSize()
                )

                val favorites by viewModel.favorites.collectAsState()
                val isFav = remember(favorites, song.path) {
                    favorites.any { it.songPath == song.path }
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
    onClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val songId = if (song.id.isNotBlank()) song.id else song.path
    val coroutineScope = rememberCoroutineScope()

    val animAlpha = remember(songId) { Animatable(0f) }
    val animTranslationY = remember(songId) { Animatable(14f) }
    val animScale = remember(songId) { Animatable(0.985f) }

    var isVisibleInViewport by remember(songId) { mutableStateOf(false) }
    var animationJob by remember(songId) { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    DisposableEffect(songId) {
        onDispose {
            animationJob?.cancel()
            isVisibleInViewport = false
        }
    }

    val view = androidx.compose.ui.platform.LocalView.current

    Row(
        modifier = modifier
            .onGloballyPositioned { coordinates ->
                if (!coordinates.isAttached) return@onGloballyPositioned

                val parentCoords = coordinates.parentLayoutCoordinates
                val parentHeight = if (parentCoords != null && parentCoords.isAttached) {
                    parentCoords.size.height.toFloat()
                } else 0f

                val boundsInParent = if (parentCoords != null && parentCoords.isAttached) {
                    coordinates.boundsInParent()
                } else null

                val boundsInWindow = coordinates.boundsInWindow()
                val windowHeight = view.height.toFloat()

                val isVisibleInParent = if (boundsInParent != null && parentHeight > 0f) {
                    boundsInParent.bottom > 0f && boundsInParent.top < parentHeight
                } else true

                val isVisibleInWindow = if (windowHeight > 0f) {
                    boundsInWindow.bottom > 0f && boundsInWindow.top < windowHeight
                } else true

                val isCurrentlyVisible = isVisibleInParent && isVisibleInWindow

                if (isCurrentlyVisible && !isVisibleInViewport) {
                    isVisibleInViewport = true
                    animationJob?.cancel()
                    animationJob = coroutineScope.launch {
                        animAlpha.snapTo(0f)
                        animTranslationY.snapTo(14f)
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
                } else if (!isCurrentlyVisible && isVisibleInViewport) {
                    isVisibleInViewport = false
                    animationJob?.cancel()
                    animationJob = coroutineScope.launch {
                        animAlpha.snapTo(0f)
                        animTranslationY.snapTo(14f)
                        animScale.snapTo(0.985f)
                    }
                }
            }
            .graphicsLayer {
                alpha = animAlpha.value
                translationY = animTranslationY.value
                scaleX = animScale.value
                scaleY = animScale.value
            }
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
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
                    shape = RoundedCornerShape(14.dp),
                    ambientColor = Color.Black.copy(alpha = 0.25f),
                    spotColor = Color.Black.copy(alpha = 0.35f)
                )
                .clip(RoundedCornerShape(14.dp))
                .border(0.75.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(14.dp)),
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

        val favorites by viewModel.favorites.collectAsState()
        val isFav = remember(favorites, song.path) {
            favorites.any { it.songPath == song.path }
        }

        IconButton(
            onClick = {
                viewModel.toggleFavorite(song, !isFav)
            },
            modifier = Modifier
                .size(36.dp)
                .pressScaleEffect()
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
            modifier = Modifier
                .size(36.dp)
                .pressScaleEffect()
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

    val pullProgress = (animatedOffset / triggerPx).coerceIn(0f, 1f)
    val indicatorVisible = animatedOffset > 6.dp.value || isRefreshing

    Box(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = animatedOffset * 0.42f
                }
        ) {
            content()
        }

        if (indicatorVisible) {
            val scale = (0.75f + 0.25f * pullProgress).coerceIn(0.75f, 1f)
            val alpha = (pullProgress * 1.3f).coerceIn(0f, 1f)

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
                        alpha = 0.16f,
                        level = GlassLevel.PRIMARY
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    val rotation = if (isRefreshing) spinningAngle else pullProgress * 280f
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = "Sync Library",
                        tint = Color(0xFFC084FC),
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = rotation }
                    )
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

// --- Songs Screen is implemented in SongsView.kt ---

// --- Albums Screen ---
@Composable
fun AlbumsScreen(viewModel: MusicViewModel, onSongSelected: () -> Unit, bottomPadding: Dp = 110.dp) {
    val songs by viewModel.allSongs.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val albums = remember(songs) {
        songs.groupBy { it.album }
    }
    val gridState = rememberLazyGridState()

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
            itemsIndexed(albums.keys.toList(), key = { _, albumName -> albumName }) { index, albumName ->
                val albumSongs = albums[albumName] ?: emptyList()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .staggeredEntranceEffect(index = index, baseDelayMs = 45, offsetY = 14.dp, key = albumName)
                        .clip(RoundedCornerShape(24.dp))
                        .pressScaleEffect(pressedScale = 0.985f)
                        .clickable {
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
    onMoreClick: (Song) -> Unit
) {
    val selectedArtistSongs by viewModel.selectedArtistSongs.collectAsState()
    val isSongsLoading by viewModel.isSelectedArtistSongsLoading.collectAsState()
    val allOnlinePublishedSongs by viewModel.allOnlinePublishedSongs.collectAsState()
    val adminSongs by viewModel.adminSongs.collectAsState()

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
    val filteredSongs = artistSongs.filter {
        it.title.contains(searchQuery, ignoreCase = true)
    }

    BackHandler(onBack = onBack)

    Box(
        modifier = Modifier
            .fillMaxSize()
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
                        var hasEnteredViewport by remember(itemId) { mutableStateOf(false) }

                        val animAlpha = remember(itemId) { Animatable(0f) }
                        val animTranslationY = remember(itemId) { Animatable(14f) }
                        val animScale = remember(itemId) { Animatable(0.985f) }

                        DisposableEffect(itemId) {
                            onDispose {
                                hasEnteredViewport = false
                            }
                        }

                        LaunchedEffect(itemId, hasEnteredViewport) {
                            if (!hasEnteredViewport) return@LaunchedEffect

                            animAlpha.snapTo(0f)
                            animTranslationY.snapTo(14f)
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

                        Row(
                            modifier = Modifier
                                .onPlaced {
                                    if (!hasEnteredViewport) {
                                        hasEnteredViewport = true
                                    }
                                }
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = animAlpha.value
                                    translationY = animTranslationY.value
                                    scaleX = animScale.value
                                    scaleY = animScale.value
                                }
                                .liquidGlass(cornerRadius = 16.dp, alpha = 0.06f)
                                .clickable {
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
    val artists by viewModel.adminArtists.collectAsState()
    val songs by viewModel.allSongs.collectAsState()
    val onlineSongs by viewModel.allOnlinePublishedSongs.collectAsState()
    val adminSongs by viewModel.adminSongs.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val isLoading by viewModel.isAdminArtistsLoading.collectAsState()
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        viewModel.loadAdminArtists()
        viewModel.loadAllOnlinePublishedSongs(force = false)
        viewModel.loadAdminSongs()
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
    val songs by viewModel.allSongs.collectAsState()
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
                            tintColor = Color(0xFFC084FC)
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
    return Song(
        path = this.songPath,
        title = this.title,
        artist = this.artist,
        duration = this.duration,
        album = this.album,
        genre = "Playlist"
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
    onSongSelected: () -> Unit
) {
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val allSongs by viewModel.allSongs.collectAsState()

    val playlistSongs = remember { mutableStateListOf<Song>() }
    val customPlaylistSongs = remember { mutableStateListOf<com.example.data.PlaylistSongEntity>() }

    var playlistName by remember { mutableStateOf("") }
    var playlistCoverPath by remember { mutableStateOf<String?>(null) }
    val isCustom = selected is SelectedPlaylist.Custom

    when (selected) {
        is SelectedPlaylist.Custom -> {
            val dbSongs by viewModel.getPlaylistSongs(selected.playlist.id).collectAsState(initial = emptyList())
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
    var searchQuery by remember { mutableStateOf("") }

    val filteredSongs = playlistSongs.filter {
        it.title.contains(searchQuery, ignoreCase = true) ||
        it.artist.contains(searchQuery, ignoreCase = true)
    }

    val totalDurationMs = playlistSongs.sumOf { it.duration }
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

                    val playlists by viewModel.playlists.collectAsState()
                    val nameExists = playlists.any { it.name.equals(newName, ignoreCase = true) && (selected as? SelectedPlaylist.Custom)?.playlist?.id != it.id }
                    if (nameExists) {
                        Text("A playlist with this name already exists", color = Color(0xFFFCA5A5), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                val playlists by viewModel.playlists.collectAsState()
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
                val filteredLibrary = allSongs.filter {
                    it.title.contains(addSearchQuery, ignoreCase = true) ||
                    it.artist.contains(addSearchQuery, ignoreCase = true)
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
                            var hasEnteredViewport by remember(songId) { mutableStateOf(false) }

                            val animAlpha = remember(songId) { Animatable(0f) }
                            val animTranslationY = remember(songId) { Animatable(14f) }
                            val animScale = remember(songId) { Animatable(0.985f) }

                            DisposableEffect(songId) {
                                onDispose {
                                    hasEnteredViewport = false
                                }
                            }

                            LaunchedEffect(songId, hasEnteredViewport) {
                                if (!hasEnteredViewport) return@LaunchedEffect

                                animAlpha.snapTo(0f)
                                animTranslationY.snapTo(14f)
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

                            val isSelected = selectedSongs.contains(song)
                            val alreadyInPlaylist = playlistSongs.any { it.path == song.path }

                            Row(
                                modifier = Modifier
                                    .onPlaced {
                                        if (!hasEnteredViewport) {
                                            hasEnteredViewport = true
                                        }
                                    }
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        alpha = animAlpha.value
                                        translationY = animTranslationY.value
                                        scaleX = animScale.value
                                        scaleY = animScale.value
                                    }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        // Top Action Bar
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

        // Header Card (Liquid Glass)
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

        Spacer(modifier = Modifier.height(12.dp))

        // Advanced Queue operations
        Row(
            modifier = Modifier.fillMaxWidth(),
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

        Spacer(modifier = Modifier.height(12.dp))

        // Actions & Search Row
        Row(
            modifier = Modifier.fillMaxWidth(),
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

        Spacer(modifier = Modifier.height(16.dp))

        // Playlist Tracks List
        if (filteredSongs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (searchQuery.isNotEmpty()) "No matching tracks found" else "Playlist is empty",
                    color = Color.White.copy(alpha = 0.4f),
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(
                    items = filteredSongs,
                    key = { index, song -> "${if (song.id.isNotBlank()) song.id else song.path}_$index" }
                ) { index, song ->
                    val itemId = "${if (song.id.isNotBlank()) song.id else song.path}_$index"
                    var hasEnteredViewport by remember(itemId) { mutableStateOf(false) }

                    val animAlpha = remember(itemId) { Animatable(0f) }
                    val animTranslationY = remember(itemId) { Animatable(14f) }
                    val animScale = remember(itemId) { Animatable(0.985f) }

                    DisposableEffect(itemId) {
                        onDispose {
                            hasEnteredViewport = false
                        }
                    }

                    LaunchedEffect(itemId, hasEnteredViewport) {
                        if (!hasEnteredViewport) return@LaunchedEffect

                        animAlpha.snapTo(0f)
                        animTranslationY.snapTo(14f)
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

                    Row(
                        modifier = Modifier
                            .onPlaced {
                                if (!hasEnteredViewport) {
                                    hasEnteredViewport = true
                                }
                            }
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = animAlpha.value
                                translationY = animTranslationY.value
                                scaleX = animScale.value
                                scaleY = animScale.value
                            }
                            .liquidGlass(cornerRadius = 16.dp, alpha = 0.06f)
                            .clickable {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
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
}

// --- Playlists Screen ---
@Composable
fun PlaylistsScreen(viewModel: MusicViewModel, onSongSelected: () -> Unit, bottomPadding: Dp = 110.dp) {
    val playlists by viewModel.playlists.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsState()
    val mostPlayed by viewModel.mostPlayed.collectAsState()

    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current

    var selectedPlaylist by remember { mutableStateOf<SelectedPlaylist?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var isPlaylistReorderMode by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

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

    val recentlyAddedSongs = remember(allSongs) {
        allSongs.sortedByDescending {
            try { File(it.path).lastModified() } catch (e: Exception) { 0L }
        }.take(30)
    }

    val neverPlayedSongs = remember(allSongs, recentlyPlayed) {
        val playedPaths = recentlyPlayed.map { it.songPath }.toSet()
        allSongs.filter { it.path !in playedPaths }
    }

    val lastPlayedSongs = remember(recentlyPlayed) {
        recentlyPlayed.map { it.toSong() }.take(15)
    }

    // List of Smart Playlists
    val smartPlaylists = listOf(
        SelectedPlaylist.Smart(
            id = "favorites",
            name = "Favorites",
            songs = favoriteSongs,
            icon = Icons.Default.Favorite,
            brush = Brush.linearGradient(colors = listOf(Color(0xFFEF4444), Color(0xFFB91C1C)))
        ),
        SelectedPlaylist.Smart(
            id = "recent",
            name = "Recently Played",
            songs = recentSongs,
            icon = Icons.Default.History,
            brush = Brush.linearGradient(colors = listOf(Color(0xFF14B8A6), Color(0xFF0F766E)))
        ),
        SelectedPlaylist.Smart(
            id = "most",
            name = "Most Played",
            songs = mostPlayedSongs,
            icon = Icons.Default.Star,
            brush = Brush.linearGradient(colors = listOf(Color(0xFFF59E0B), Color(0xFFB45309)))
        ),
        SelectedPlaylist.Smart(
            id = "added",
            name = "Recently Added",
            songs = recentlyAddedSongs,
            icon = Icons.Default.CalendarToday,
            brush = Brush.linearGradient(colors = listOf(Color(0xFF8B5CF6), Color(0xFF6D28D9)))
        ),
        SelectedPlaylist.Smart(
            id = "last",
            name = "Last Played",
            songs = lastPlayedSongs,
            icon = Icons.Default.PlayArrow,
            brush = Brush.linearGradient(colors = listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8)))
        ),
        SelectedPlaylist.Smart(
            id = "never",
            name = "Never Played",
            songs = neverPlayedSongs,
            icon = Icons.Default.MusicNote,
            brush = Brush.linearGradient(colors = listOf(Color(0xFF6B7280), Color(0xFF374151)))
        )
    )

    if (selectedPlaylist != null) {
        PlaylistDetailView(
            selected = selectedPlaylist!!,
            viewModel = viewModel,
            onBack = { selectedPlaylist = null },
            onSongSelected = onSongSelected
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
        val filteredSmartPlaylists = smartPlaylists.filter {
            it.name.contains(searchQuery, ignoreCase = true)
        }

        val filteredCustomPlaylists = playlists.filter {
            it.name.contains(searchQuery, ignoreCase = true)
        }

        // Sub-Tab Switcher: My Playlists vs Community Mixes
        var playlistSubTab by remember { mutableStateOf(0) }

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
                    onSongSelected = onSongSelected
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
                                        selectedPlaylist = smart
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
                            .height(140.dp)
                            .liquidGlass(cornerRadius = 24.dp, alpha = 0.05f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (searchQuery.isNotEmpty()) "No matching playlists found" else "No custom playlists yet",
                            color = Color.White.copy(alpha = 0.4f)
                        )
                    }
                }
            } else {
                itemsIndexed(filteredCustomPlaylists, key = { _, playlist -> playlist.id }) { index, playlist ->
                    // Gather songs in the playlist to show proper Cover Collage, song count, and duration
                    val playlistSongsFlow = remember(playlist.id) { viewModel.getPlaylistSongs(playlist.id) }
                    val playlistSongsList by playlistSongsFlow.collectAsState(initial = emptyList())
                    val songsList = playlistSongsList.map { it.toSong() }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressScaleEffect(0.985f)
                            .liquidGlass(cornerRadius = 20.dp, alpha = 0.08f)
                            .clickable {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                selectedPlaylist = SelectedPlaylist.Custom(playlist, songsList)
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
    val currentUser by viewModel.currentUser.collectAsState()
    val isAdmin = currentUser?.isAdmin == true && currentUser?.email?.equals(com.example.firebase.FirebaseManager.ADMIN_EMAIL, ignoreCase = true) == true
    val audioCacheSize by viewModel.audioCacheSize.collectAsState()
    val artworkCacheSize by viewModel.artworkCacheSize.collectAsState()
    val totalDisposableCacheSize by viewModel.totalDisposableCacheSize.collectAsState()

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
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 330.dp)
                .liquidGlass(cornerRadius = 28.dp, alpha = 0.16f),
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
                                level = GlassLevel.SECONDARY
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
    val supabaseStatus by viewModel.supabaseStatus.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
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

        AlertDialog(
            onDismissRequest = { showConfigDialog = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .padding(20.dp)
                .widthIn(max = 360.dp)
                .liquidGlass(cornerRadius = 28.dp, alpha = 0.18f),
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

// --- Mini Player (Bottom sliding) ---
@Composable
fun MiniPlayer(viewModel: MusicViewModel, onClick: () -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    val currentSong by viewModel.playbackManager.currentSong.collectAsState()
    val isPlaying by viewModel.playbackManager.isPlaying.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 6.dp)
            .pressScaleEffect(0.99f)
            .liquidGlass(cornerRadius = 26.dp, borderWidth = 1.dp, alpha = 0.98f, level = GlassLevel.FLOATING, tintColor = Color(0xFF140A1E))
            .clickable {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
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
                borderWidth = 1.dp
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

@Composable
fun MiniPlayerProgressBar(viewModel: MusicViewModel, modifier: Modifier = Modifier) {
    val progress by viewModel.playbackManager.currentProgress.collectAsState()
    val duration by viewModel.playbackManager.duration.collectAsState()
    val progressPercent = if (duration > 0) (progress.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

    if (duration > 0) {
        Box(
            modifier = modifier
                .fillMaxWidth(progressPercent)
                .height(2.5.dp)
                .clip(RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp))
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
    level: GlassLevel = GlassLevel.FLOATING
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
                alpha = 0.20f,
                level = level,
                tintColor = containerColor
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
            .liquidGlass(cornerRadius = size / 2, alpha = 0.08f, level = GlassLevel.SECONDARY)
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
    onMinimize: () -> Unit
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val currentSong by viewModel.playbackManager.currentSong.collectAsState()
    val isPlaying by viewModel.playbackManager.isPlaying.collectAsState()
    val isShuffle by viewModel.playbackManager.isShuffle.collectAsState()
    val isRepeat by viewModel.playbackManager.isRepeat.collectAsState()
    val playbackSpeed by viewModel.playbackManager.playbackSpeed.collectAsState()
    val lrcLines by viewModel.lrcLines.collectAsState()
    val isLyricsSynced by viewModel.isLyricsSynced.collectAsState()
    val rawLyrics by viewModel.currentLyrics.collectAsState()
    val playbackError by viewModel.playbackManager.playbackErrorMessage.collectAsState()

    val artworkColor by viewModel.artworkColor.collectAsState()
    val artworkColorSecondary by viewModel.artworkColorSecondary.collectAsState()
    val artworkColorTertiary by viewModel.artworkColorTertiary.collectAsState()

    val playerAmbientSpec = tween<Color>(
        durationMillis = 2400,
        easing = FastOutSlowInEasing
    )

    val animatedBgColorPrimary by animateColorAsState(
        targetValue = artworkColor,
        animationSpec = playerAmbientSpec,
        label = "player_bg_primary"
    )
    val animatedBgColorSecondary by animateColorAsState(
        targetValue = artworkColorSecondary,
        animationSpec = playerAmbientSpec,
        label = "player_bg_secondary"
    )
    val animatedBgColorTertiary by animateColorAsState(
        targetValue = artworkColorTertiary,
        animationSpec = playerAmbientSpec,
        label = "player_bg_tertiary"
    )

    var showFxSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showLyricsView by remember { mutableStateOf(false) }
    var showMoreActionsSheet by remember { mutableStateOf(false) }
    var showEditMetadataDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showSongInfoDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        // Real-Time Dynamic Blurred Backdrop for Player Screen
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF020512))
        ) {
            val infiniteTransition = rememberInfiniteTransition(label = "player_liquid_bg")
            
            val blob1X by infiniteTransition.animateFloat(
                initialValue = 0.1f,
                targetValue = 0.35f,
                animationSpec = infiniteRepeatable(
                    animation = tween(14000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "player_blob1_x"
            )
            val blob1Y by infiniteTransition.animateFloat(
                initialValue = 0.2f,
                targetValue = 0.4f,
                animationSpec = infiniteRepeatable(
                    animation = tween(16000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "player_blob1_y"
            )
            
            val blob2X by infiniteTransition.animateFloat(
                initialValue = 0.9f,
                targetValue = 0.65f,
                animationSpec = infiniteRepeatable(
                    animation = tween(18000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "player_blob2_x"
            )
            val blob2Y by infiniteTransition.animateFloat(
                initialValue = 0.8f,
                targetValue = 0.55f,
                animationSpec = infiniteRepeatable(
                    animation = tween(15000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "player_blob2_y"
            )

            val blob3X by infiniteTransition.animateFloat(
                initialValue = 0.35f,
                targetValue = 0.6f,
                animationSpec = infiniteRepeatable(
                    animation = tween(20000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "player_blob3_x"
            )
            val blob3Y by infiniteTransition.animateFloat(
                initialValue = 0.7f,
                targetValue = 0.4f,
                animationSpec = infiniteRepeatable(
                    animation = tween(17000, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "player_blob3_y"
            )

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .dynamicBlur(36f)
            ) {
                // Primary blob (atmospheric)
                drawCircle(
                    color = animatedBgColorPrimary.copy(alpha = 0.20f),
                    radius = size.width * 0.75f,
                    center = Offset(size.width * blob1X, size.height * blob1Y)
                )
                // Secondary blob
                drawCircle(
                    color = animatedBgColorSecondary.copy(alpha = 0.16f),
                    radius = size.width * 0.70f,
                    center = Offset(size.width * blob2X, size.height * blob2Y)
                )
                // Tertiary blob
                drawCircle(
                    color = animatedBgColorTertiary.copy(alpha = 0.14f),
                    radius = size.width * 0.65f,
                    center = Offset(size.width * blob3X, size.height * blob3Y)
                )
            }

            // Dark luxury contrast overlay
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF040612).copy(alpha = 0.45f),
                                Color(0xFF040612).copy(alpha = 0.75f),
                                Color(0xFF020309).copy(alpha = 0.94f)
                            )
                        )
                    )
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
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
                    Text("PLAYING FROM", fontSize = 11.sp, color = Color.White.copy(alpha = 0.4f), fontWeight = FontWeight.Bold)
                    Text(currentSong?.album ?: "Unknown Album", fontSize = 14.sp, color = Color.White, fontWeight = FontWeight.Bold)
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
                        (fadeIn(animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)) +
                         scaleIn(animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing), initialScale = 0.98f))
                            .togetherWith(
                                fadeOut(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)) +
                                scaleOut(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing), targetScale = 0.98f)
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
                            // Real-Time Canvas Audio Visualizer
                            CanvasAudioVisualizer(isPlaying = isPlaying)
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
                            Box(
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF38BDF8).copy(alpha = 0.20f))
                                    .border(0.5.dp, Color(0xFF38BDF8).copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.CloudQueue,
                                        contentDescription = "Online Stream",
                                        tint = Color(0xFF38BDF8),
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "STREAM",
                                        color = Color(0xFF38BDF8),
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
                    val favorites by viewModel.favorites.collectAsState()
                    val isFav = remember(favorites, currentSong) {
                        favorites.any { it.songPath == currentSong?.path }
                    }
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

            // Progress Slider
            PlayerProgressScrubber(viewModel = viewModel)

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
                    }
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
                    }
                )
            }

            // Speed & Timer Utilities Bar with Responsive Separated Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 20.dp, alpha = 0.08f, level = GlassLevel.SECONDARY)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Playback speed control
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(14.dp))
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
                        .padding(horizontal = 10.dp, vertical = 6.dp),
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
                            maxLines = 1
                        )
                    }
                }

                // Subtle vertical divider for physical separation
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(20.dp)
                        .background(Color.White.copy(alpha = 0.10f))
                )

                // Sleep Timer control
                val remainingMs by viewModel.playbackManager.sleepTimeRemaining.collectAsState()
                val stopOnCurrentSongEnd by viewModel.playbackManager.stopOnCurrentSongEnd.collectAsState()
                val isTimerActive = remainingMs > 0 || stopOnCurrentSongEnd

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .pressScaleEffect(0.97f)
                        .clickable {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            showSleepTimerSheet = true
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = "Sleep Timer",
                            tint = if (isTimerActive) Color(0xFFC084FC) else Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (stopOnCurrentSongEnd) "Song End" else if (remainingMs > 0) formatMs(remainingMs) else "Off",
                            color = if (isTimerActive) Color(0xFFC084FC) else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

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
    var scale by remember { mutableFloatStateOf(1f) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val animatedDragX by animateFloatAsState(
        targetValue = dragOffsetX,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium),
        label = "artwork_drag_x"
    )
    val animatedDragY by animateFloatAsState(
        targetValue = dragOffsetY,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium),
        label = "artwork_drag_y"
    )

    val breathScale = remember { Animatable(1f) }
    val glowOpacity = remember { Animatable(0.4f) }
    val artworkColor by viewModel.artworkColor.collectAsState()
    val animatedArtworkColor by animateColorAsState(
        targetValue = artworkColor,
        animationSpec = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
        label = "rotating_artwork_color"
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
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(280.dp)
        ) {
            // Backlight dynamic liquid atmospheric glow halo
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .graphicsLayer {
                        scaleX = breathScale.value * 1.08f
                        scaleY = breathScale.value * 1.08f
                        translationX = animatedDragX * 0.35f
                        translationY = animatedDragY * 0.35f
                        alpha = (glowOpacity.value * 0.65f).coerceIn(0f, 1f)
                    }
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                animatedArtworkColor.copy(alpha = 0.35f),
                                Color.Transparent
                            )
                        )
                    )
            )

            // Main Floating Glass Artwork Card with Smooth Physics Gestures
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .graphicsLayer {
                        scaleX = scale * breathScale.value
                        scaleY = scale * breathScale.value
                        translationX = animatedDragX
                        translationY = animatedDragY
                        rotationZ = (animatedDragX / 22f).coerceIn(-8f, 8f)
                    }
                    .pointerInput(song?.path) {
                        detectDragGestures(
                            onDragStart = { },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragOffsetX = (dragOffsetX + dragAmount.x).coerceIn(-180f, 180f)
                                dragOffsetY = (dragOffsetY + dragAmount.y).coerceIn(-180f, 180f)
                            },
                            onDragEnd = {
                                val threshold = 55f
                                val absX = kotlin.math.abs(dragOffsetX)
                                val absY = kotlin.math.abs(dragOffsetY)
                                if (absX > threshold && absX > absY * 1.25f) {
                                    if (dragOffsetX < 0) {
                                        onSwipeLeft()
                                    } else {
                                        onSwipeRight()
                                    }
                                } else if (absY > threshold && absY > absX * 1.25f) {
                                    if (dragOffsetY < 0) {
                                        onSwipeUp()
                                    } else {
                                        onSwipeDown()
                                    }
                                } else if (absX < 20f && absY < 20f) {
                                    onClick()
                                }
                                dragOffsetX = 0f
                                dragOffsetY = 0f
                            },
                            onDragCancel = {
                                dragOffsetX = 0f
                                dragOffsetY = 0f
                            }
                        )
                    }
                    .shadow(
                        elevation = 14.dp,
                        shape = RoundedCornerShape(32.dp),
                        ambientColor = animatedArtworkColor.copy(alpha = 0.28f),
                        spotColor = Color.Black.copy(alpha = 0.45f)
                    )
                    .clip(RoundedCornerShape(32.dp))
                    .border(
                        width = 0.75.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.28f),
                                Color.White.copy(alpha = 0.10f),
                                Color.White.copy(alpha = 0.03f)
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
                        ),
                        shape = RoundedCornerShape(32.dp)
                    )
                    .drawWithContent {
                        drawContent()
                        // Top-left physical glass inner highlight reflection
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.12f),
                                    Color.White.copy(alpha = 0.04f),
                                    Color.Transparent
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(size.width * 0.65f, size.height * 0.45f)
                            )
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                // Safe zoom reset
                LaunchedEffect(scale) {
                    if (scale > 1f) {
                        delay(220)
                        scale = 1f
                    }
                }

                AnimatedContent(
                    targetState = song,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing))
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
                            placeholderFontSize = 72.sp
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
    modifier: Modifier = Modifier
) {
    val progress by viewModel.playbackManager.currentProgress.collectAsState()
    val duration by viewModel.playbackManager.duration.collectAsState()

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

    val formattedProgress = remember(displayProgressMs) { formatMs(displayProgressMs) }
    val formattedDuration = remember(safeDuration) { formatMs(safeDuration) }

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
                activeTrackColor = Color(0xFFC084FC),
                inactiveTrackColor = Color.White.copy(alpha = 0.15f),
                thumbColor = Color.White
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = formattedProgress, color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
            Text(text = formattedDuration, color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
        }
    }
}

// --- Canvas Audio Visualizer ---
@Composable
fun CanvasAudioVisualizer(isPlaying: Boolean) {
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
                color = Color(0xFFC084FC).copy(alpha = 0.20f),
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

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(vertical = 12.dp)
    ) {
        val width = size.width
        val height = size.height
        val midY = height / 2f

        // Draw multiple overlapping glowing fluid sine-waves
        for (waveIndex in 0..2) {
            val alpha = when (waveIndex) {
                0 -> 0.45f
                1 -> 0.3f
                else -> 0.15f
            }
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
                color = if (waveIndex == 0) Color(0xFFC084FC).copy(alpha = alpha) else Color(0xFF22D3EE).copy(alpha = alpha),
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
    
    // Scan parent directory for .lrc files
    val localLrcFiles = remember(song.path) {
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
                                    .liquidGlass(cornerRadius = 12.dp, alpha = 0.08f)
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
    val rawLyrics by viewModel.currentLyrics.collectAsState()
    val lrcLines by viewModel.lrcLines.collectAsState()
    val isLyricsSynced by viewModel.isLyricsSynced.collectAsState()
    val isGenerating by viewModel.isGeneratingLyrics.collectAsState()
    val lyricsError by viewModel.lyricsError.collectAsState()
    val currentProgress by viewModel.playbackManager.currentProgress.collectAsState()
    val artworkColor by viewModel.artworkColor.collectAsState()
    val artworkColorSecondary by viewModel.artworkColorSecondary.collectAsState()

    var lyricsDragOffsetX by remember { mutableFloatStateOf(0f) }
    var lyricsDragOffsetY by remember { mutableFloatStateOf(0f) }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xFF09090B))
    ) {
        // Immersive Dynamic Artwork-Driven Accent Glow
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

        // Apple-inspired Liquid Glass layer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlass(cornerRadius = 28.dp, alpha = 0.08f)
        )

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
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(song?.path) {
                        detectDragGestures(
                            onDragStart = { },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                lyricsDragOffsetX = (lyricsDragOffsetX + dragAmount.x).coerceIn(-160f, 160f)
                                lyricsDragOffsetY = (lyricsDragOffsetY + dragAmount.y).coerceIn(-160f, 160f)
                            },
                            onDragEnd = {
                                val threshold = 55f
                                val absX = kotlin.math.abs(lyricsDragOffsetX)
                                val absY = kotlin.math.abs(lyricsDragOffsetY)
                                if (absY > threshold && lyricsDragOffsetY > 0 && absY > absX * 1.25f) {
                                    onSwipeDown()
                                } else if (absX > threshold && absX > absY * 1.25f) {
                                    if (lyricsDragOffsetX < 0) onSwipeLeft() else onSwipeRight()
                                }
                                lyricsDragOffsetX = 0f
                                lyricsDragOffsetY = 0f
                            },
                            onDragCancel = {
                                lyricsDragOffsetX = 0f
                                lyricsDragOffsetY = 0f
                            }
                        )
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isLyricsSynced) "Karaoke Sync Mode" else "Static Text Lyrics",
                        color = artworkColor, // Dynamic Active Highlight Color
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (lyricsError != null) {
                        Text(
                            text = lyricsError ?: "",
                            color = Color.Red.copy(alpha = 0.8f),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                
                IconButton(onClick = onBackClick) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (!isLyricsSynced) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No synchronized lyrics available.",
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
                                enabled = !isGenerating,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF8A2EFF)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth(0.7f)
                                    .height(48.dp)
                            ) {
                                if (isGenerating) {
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
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = Color.White
                                ),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth(0.7f)
                                    .height(48.dp)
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
            } else {
                // Spotify/Apple Music Quality Premium Karaoke Synced Lyrics Engine with Smooth Centered Auto-Scroll
                val offset by viewModel.lyricsOffsetMs.collectAsState()
                val adjustedProgress = currentProgress + offset
                
                // Optimized O(log N) Binary Search for active lyrics index
                val activeIndex = remember(lrcLines, adjustedProgress) {
                    if (lrcLines.isEmpty()) 0
                    else {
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
                        candidate
                    }
                }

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
                                        val nextLineStartMs = lrcLines.getOrNull(index + 1)?.timestampMs ?: (currentLineStartMs + 4500L)
                                        val lineDuration = (nextLineStartMs - currentLineStartMs).coerceAtLeast(100L)
                                        val elapsed = (adjustedProgress - currentLineStartMs).coerceAtLeast(0L)

                                        WordHighlightText(
                                            text = line.text,
                                            elapsedMs = elapsed,
                                            durationMs = lineDuration,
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


// --- Word Highlight Helper Composable ---
@Composable
fun WordHighlightText(
    text: String,
    elapsedMs: Long,
    durationMs: Long,
    artworkColor: Color
) {
    val words = remember(text) { text.split("\\s+".toRegex()).filter { it.isNotBlank() } }
    if (words.isEmpty()) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        return
    }

    val progressFraction = (elapsedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val activeWordIndex = (progressFraction * words.size).toInt().coerceIn(0, words.size)

    val annotatedString = remember(words, activeWordIndex, artworkColor) {
        androidx.compose.ui.text.buildAnnotatedString {
            words.forEachIndexed { index, word ->
                val isHighlighted = index < activeWordIndex
                val isCurrent = index == activeWordIndex
                
                val color = if (isHighlighted) {
                    artworkColor
                } else if (isCurrent) {
                    Color.White
                } else {
                    Color.White.copy(alpha = 0.60f)
                }
                
                val fontWeight = if (isHighlighted || isCurrent) FontWeight.Bold else FontWeight.SemiBold
                
                pushStyle(androidx.compose.ui.text.SpanStyle(color = color, fontWeight = fontWeight))
                append(word)
                pop()
                if (index < words.size - 1) {
                    append(" ")
                }
            }
        }
    }

    Text(
        text = annotatedString,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        style = androidx.compose.ui.text.TextStyle(
            shadow = Shadow(
                color = artworkColor.copy(alpha = 0.35f),
                offset = Offset(0f, 0f),
                blurRadius = 12f
            )
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

// --- Audio FX & Equalizer Sheet Dialog ---
@Composable
fun AudioFxDialog(
    viewModel: MusicViewModel,
    onDismiss: () -> Unit
) {
    val eqEnabled by viewModel.playbackManager.isEqualizerEnabled.collectAsState()
    val bassStrength by viewModel.playbackManager.bassBoostStrength.collectAsState()
    val virtualStrength by viewModel.playbackManager.virtualizerStrength.collectAsState()
    val loudnessGain by viewModel.playbackManager.loudnessGain.collectAsState()
    val reverbPreset by viewModel.playbackManager.reverbPreset.collectAsState()

    val playbackSpeed by viewModel.playbackManager.playbackSpeed.collectAsState()
    val playbackPitch by viewModel.playbackManager.playbackPitch.collectAsState()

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
    val remainingMs by viewModel.playbackManager.sleepTimeRemaining.collectAsState()
    val stopOnCurrentSongEnd by viewModel.playbackManager.stopOnCurrentSongEnd.collectAsState()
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
    val favorites by viewModel.favorites.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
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
                .liquidGlass(cornerRadius = 28.dp, alpha = 0.14f)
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
                val downloadStates by viewModel.downloadStates.collectAsState()
                val downloadState = viewModel.getDownloadState(song)
                val isDownloaded = downloadState is DownloadState.Downloaded || viewModel.isSongDownloaded(song)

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
    val favorites by viewModel.favorites.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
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
                .liquidGlass(cornerRadius = 28.dp, alpha = 0.14f)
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
                    text = "Share Song File",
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

                // Find Lyrics / Download Lyrics (Gemini Integration)
                ActionRowItem(
                    icon = Icons.Default.Lyrics,
                    text = "Find & Download Lyrics (AI)",
                    onClick = {
                        viewModel.generateLyrics(song)
                        Toast.makeText(context, "AI is searching lyrics online...", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                )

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
                ActionRowItem(
                    icon = Icons.Default.FileUpload,
                    text = "Import Lyrics (.txt/.lrc)",
                    onClick = {
                        filePickerLauncher.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
                    }
                )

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
    try {
        val shareText = buildString {
            append("🎵 ")
            append(song.title)
            if (song.artist.isNotBlank() && song.artist != "<unknown>") {
                append(" — ")
                append(song.artist)
            }
            if (song.album.isNotBlank() && song.album != "<unknown>" && song.album != song.title) {
                append("\nAlbum: ")
                append(song.album)
            }
        }

        var audioUri: Uri? = null
        var mimeType = "audio/*"

        if (song.path.isNotBlank()) {
            if (song.path.startsWith("content://")) {
                val parsed = Uri.parse(song.path)
                audioUri = parsed
                val resolvedMime = context.contentResolver.getType(parsed)
                if (!resolvedMime.isNullOrBlank()) {
                    mimeType = resolvedMime
                }
            } else {
                val file = File(song.path)
                if (file.exists() && file.isFile) {
                    val ext = file.extension.lowercase()
                    if (ext.isNotBlank()) {
                        val mapped = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                        if (!mapped.isNullOrBlank()) {
                            mimeType = mapped
                        }
                    }
                    try {
                        audioUri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file
                        )
                    } catch (e: Exception) {
                        Log.w("ShareTrack", "FileProvider uri resolution failed: ${e.message}")
                    }
                }
            }
        }

        val shareIntent = if (audioUri != null) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, audioUri)
                putExtra(Intent.EXTRA_TEXT, shareText)
                putExtra(Intent.EXTRA_SUBJECT, "${song.title} - ${song.artist}")
                putExtra(Intent.EXTRA_TITLE, song.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri(song.title, audioUri)
            }
        } else {
            // Fallback to text info if file is unavailable
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
                putExtra(Intent.EXTRA_SUBJECT, "${song.title} - ${song.artist}")
                putExtra(Intent.EXTRA_TITLE, song.title)
            }
        }

        val chooser = Intent.createChooser(shareIntent, "Share Track").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    } catch (e: Exception) {
        Log.e("ShareTrack", "Failed to launch native share sheet", e)
        try {
            val textIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "${song.title} - ${song.artist}")
                putExtra(Intent.EXTRA_SUBJECT, song.title)
            }
            context.startActivity(Intent.createChooser(textIntent, "Share Track").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (inner: Exception) {
            Toast.makeText(context, "Could not open share sheet: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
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
    val hiddenSongs by viewModel.hiddenSongs.collectAsState()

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
                onClick = { viewModel.setScreen("settings") },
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
                    var hasEnteredViewport by remember(songId) { mutableStateOf(false) }

                    val animAlpha = remember(songId) { Animatable(0f) }
                    val animTranslationY = remember(songId) { Animatable(14f) }
                    val animScale = remember(songId) { Animatable(0.985f) }

                    DisposableEffect(songId) {
                        onDispose {
                            hasEnteredViewport = false
                        }
                    }

                    LaunchedEffect(songId, hasEnteredViewport) {
                        if (!hasEnteredViewport) return@LaunchedEffect

                        animAlpha.snapTo(0f)
                        animTranslationY.snapTo(14f)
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

                    Row(
                        modifier = Modifier
                            .onPlaced {
                                if (!hasEnteredViewport) {
                                    hasEnteredViewport = true
                                }
                            }
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = animAlpha.value
                                translationY = animTranslationY.value
                                scaleX = animScale.value
                                scaleY = animScale.value
                            }
                            .liquidGlass(cornerRadius = 16.dp, alpha = 0.08f)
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

