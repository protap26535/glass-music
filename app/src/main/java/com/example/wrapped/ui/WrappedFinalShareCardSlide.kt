package com.example.wrapped.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint as NativePaint
import android.graphics.Path as NativePath
import android.graphics.Shader
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.wrapped.PersonalWrappedData
import com.example.wrapped.WrappedShareManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val CoralPosterInk = Color(0xFFF08080)
private val PosterMatteBlack = Color(0xFF0A0A0C)

/**
 * Spotify Wrapped-inspired Final Summary Share Card on the last story page,
 * featuring matte textured dark canvas, RGB chromatic glitch top waves,
 * #1 most-played album artwork, #F08080 coral-pink Top 5 Artists/Songs two-column grid,
 * Minutes Listened & Top Genre metrics, Glass Music footer, and high-res Gallery Download & Share.
 */
@Composable
internal fun WrappedFinalShareCardSlide(
    personal: PersonalWrappedData,
    onReplay: () -> Unit,
    reducedMotion: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val posterGraphicsLayer = rememberGraphicsLayer()

    var isDownloading by remember { mutableStateOf(false) }
    var isSharing by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var downloadedSuccess by remember { mutableStateOf(false) }

    LaunchedEffect(feedbackMessage) {
        if (feedbackMessage != null) {
            delay(3000L)
            feedbackMessage = null
        }
    }

    val captureAndRun: (isDownload: Boolean) -> Unit = { isDownload ->
        if (!isDownloading && !isSharing) {
            if (isDownload) isDownloading = true else isSharing = true
            scope.launch {
                try {
                    val bitmap = posterGraphicsLayer.toImageBitmap().asAndroidBitmap()
                    if (isDownload) {
                        val res = WrappedShareManager.saveCapturedPosterToGallery(
                            context = context,
                            capturedBitmap = bitmap,
                            periodKey = personal.periodKey
                        )
                        res.onSuccess { msg ->
                            downloadedSuccess = true
                            feedbackMessage = msg
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            val msg = err.message ?: "Unable to save image"
                            feedbackMessage = msg
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        val res = WrappedShareManager.shareCapturedPosterBitmap(
                            context = context,
                            capturedBitmap = bitmap,
                            personal = personal
                        )
                        res.onFailure { err ->
                            val msg = err.message ?: "Unable to share image"
                            feedbackMessage = msg
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (t: Throwable) {
                    val msg = t.message ?: "Could not render recap card"
                    feedbackMessage = msg
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                } finally {
                    isDownloading = false
                    isSharing = false
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("wrapped_final_share_slide"),
        contentAlignment = Alignment.Center
    ) {
        val availH = maxHeight
        val isCompactH = availH < 520.dp
        val cardAspectRatio = 0.575f
        val reservedControlsH = if (isCompactH) 72.dp else 84.dp
        val maxCardH = (availH - reservedControlsH).coerceAtLeast(320.dp)
        val idealCardW = (maxCardH * cardAspectRatio).coerceAtMost(332.dp)

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Rounded framed preview on stage; inner Box captured edge-to-edge cleanly without outer border/clip artifacts
            Box(
                modifier = Modifier
                    .width(idealCardW)
                    .aspectRatio(cardAspectRatio)
                    .shadow(22.dp, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp))
                    .background(PosterMatteBlack)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            posterGraphicsLayer.record {
                                this@drawWithContent.drawContent()
                            }
                            drawLayer(posterGraphicsLayer)
                        }
                        .testTag("final_recap_poster_card")
                ) {
                    FinalRecapPosterContent(
                        personal = personal,
                        cardWidthDp = idealCardW.value,
                        reducedMotion = reducedMotion
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (isCompactH) 8.dp else 12.dp))

            // Primary Download Image + Share Image + Compact Replay actions (48dp touch targets)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { captureAndRun(true) },
                    enabled = !isDownloading && !isSharing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoralPosterInk,
                        contentColor = PosterMatteBlack,
                        disabledContainerColor = CoralPosterInk.copy(alpha = 0.55f),
                        disabledContentColor = PosterMatteBlack
                    ),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("final_recap_download_btn")
                ) {
                    if (isDownloading) {
                        CircularProgressIndicator(
                            color = PosterMatteBlack,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(17.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (downloadedSuccess) Icons.Default.Check else Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (downloadedSuccess) "Saved" else "Download Image",
                        fontFamily = OutfitDisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = { captureAndRun(false) },
                    enabled = !isDownloading && !isSharing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WrappedPalette.PureWhite,
                        contentColor = PosterMatteBlack,
                        disabledContainerColor = WrappedPalette.PureWhite.copy(alpha = 0.55f),
                        disabledContentColor = PosterMatteBlack
                    ),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(0.82f)
                        .height(48.dp)
                        .testTag("final_recap_share_btn")
                ) {
                    if (isSharing) {
                        CircularProgressIndicator(
                            color = PosterMatteBlack,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(17.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Share Image",
                        fontFamily = OutfitDisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(WrappedPalette.StoryControlSurface)
                        .testTag("final_recap_replay_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Button(
                        onClick = onReplay,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = WrappedPalette.PureWhite
                        ),
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay,
                            contentDescription = "Replay Wrapped story",
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            if (feedbackMessage != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = feedbackMessage ?: "",
                    fontFamily = DmSansBodyFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = CoralPosterInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FinalRecapPosterContent(
    personal: PersonalWrappedData,
    cardWidthDp: Float,
    reducedMotion: Boolean
) {
    val context = LocalContext.current
    val scale = (cardWidthDp / 276f).coerceIn(0.80f, 1.25f)

    val top5Artists = remember(personal.topArtists) { personal.topArtists.take(5) }
    val top5Songs = remember(personal.topSongs) { personal.topSongs.take(5) }
    val topArtworkUri = remember(personal) {
        personal.topSongs.firstNotNullOfOrNull { it.artworkUri?.takeIf(String::isNotBlank) }
            ?: personal.topArtists.firstNotNullOfOrNull { it.imageUrl?.takeIf(String::isNotBlank) }
    }
    val totalMinutes = remember(personal.totalListenMs) {
        (personal.totalListenMs / 60_000L).coerceAtLeast(if (personal.totalListenMs > 0L) 1L else 0L)
    }
    val topGenre = remember(personal.genres) {
        personal.genres.firstOrNull()?.genre?.takeIf(String::isNotBlank) ?: "Eclectic"
    }

    // Deterministic fine film grain tile shader created once
    val grainShader = remember { createFilmGrainShader() }
    val wavePaint = remember {
        NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            style = NativePaint.Style.FILL
        }
    }
    val grainPaint = remember {
        NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            shader = grainShader
        }
    }
    val scanlinePaint = remember {
        NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            style = NativePaint.Style.STROKE
        }
    }
    val wavePath = remember { NativePath() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PosterMatteBlack)
    ) {
        // 1. Matte black background + top RGB Chromatic Glitch Waves + fine film grain texture
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas

                // Base matte black canvas
                native.drawColor(PosterMatteBlack.toArgb())

                // Upper RGB spectral glitch aurora waves (sweeping diagonally like reference)
                drawRainbowGlitchSweep(
                    native = native,
                    path = wavePath,
                    paint = wavePaint,
                    w = w,
                    h = h
                )

                // Subtle CRT / horizontal chromatic distortion streaks over upper rainbow region
                scanlinePaint.strokeWidth = 1.15.dp.toPx()
                val streakStep = 3.2.dp.toPx()
                var yPos = 0f
                var idx = 0
                while (yPos < h * 0.56f) {
                    val darkAlpha = if (idx % 3 == 0) 54 else 22
                    scanlinePaint.color = android.graphics.Color.argb(darkAlpha, 8, 8, 10)
                    native.drawLine(0f, yPos, w, yPos, scanlinePaint)
                    yPos += streakStep
                    idx++
                }

                // Smooth fade-out at y ~ 46%..56% so rainbow glitch melts organically into black lower half
                wavePaint.shader = LinearGradient(
                    0f, h * 0.41f, 0f, h * 0.57f,
                    intArrayOf(
                        android.graphics.Color.TRANSPARENT,
                        PosterMatteBlack.copy(alpha = 0.85f).toArgb(),
                        PosterMatteBlack.toArgb()
                    ),
                    floatArrayOf(0f, 0.65f, 1f),
                    Shader.TileMode.CLAMP
                )
                wavePaint.maskFilter = null
                native.drawRect(0f, h * 0.40f, w, h * 0.58f, wavePaint)
                wavePaint.shader = null

                // Tactile analog film grain overlay across the entire poster (reference signature!)
                native.drawRect(0f, 0f, w, h, grainPaint)
            }
        }

        // 2. Centered #1 Album Artwork + Two-Column Coral-Pink Recap Layout + Minimal Footer
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = (22f * scale).dp, vertical = (18f * scale).dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.weight(0.18f))

            // Prominent #1 Song Album Cover centered inside the RGB rainbow distortion zone
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.68f)
                    .aspectRatio(1f)
                    .shadow(16.dp, RoundedCornerShape(2.dp))
                    .background(Color(0xFF141418)),
                contentAlignment = Alignment.Center
            ) {
                if (!topArtworkUri.isNullOrBlank()) {
                    val req = remember(topArtworkUri, context) {
                        ImageRequest.Builder(context)
                            .data(topArtworkUri)
                            .size(512, 512)
                            .allowHardware(false)
                            .build()
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = personal.topSongs.firstOrNull()?.title ?: "Top Song Cover",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = CoralPosterInk,
                        modifier = Modifier.size((48f * scale).dp)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.24f))

            // Two-Column Top 5 Artists | Top 5 Songs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy((14f * scale).dp),
                verticalAlignment = Alignment.Top
            ) {
                // Left Column — Top Artists
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy((2.5f * scale).dp)
                ) {
                    Text(
                        text = "Top Artists",
                        fontFamily = DmSansBodyFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = (10.5f * scale).sp,
                        color = CoralPosterInk.copy(alpha = 0.92f)
                    )
                    Spacer(modifier = Modifier.height((2f * scale).dp))
                    if (top5Artists.isEmpty()) {
                        Text(
                            text = "—",
                            fontFamily = OutfitDisplayFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = (13f * scale).sp,
                            color = CoralPosterInk
                        )
                    } else {
                        top5Artists.forEach { artist ->
                            PosterRankRow(
                                rank = artist.rank,
                                label = artist.artistName,
                                scale = scale
                            )
                        }
                    }
                }

                // Right Column — Top Songs
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy((2.5f * scale).dp)
                ) {
                    Text(
                        text = "Top Songs",
                        fontFamily = DmSansBodyFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = (10.5f * scale).sp,
                        color = CoralPosterInk.copy(alpha = 0.92f)
                    )
                    Spacer(modifier = Modifier.height((2f * scale).dp))
                    if (top5Songs.isEmpty()) {
                        Text(
                            text = "—",
                            fontFamily = OutfitDisplayFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = (13f * scale).sp,
                            color = CoralPosterInk
                        )
                    } else {
                        top5Songs.forEach { song ->
                            PosterRankRow(
                                rank = song.rank,
                                label = song.title,
                                scale = scale
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height((16f * scale).dp))

            // Bottom Statistics Row: Minutes Listened | Top Genre
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy((14f * scale).dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Minutes Listened",
                        fontFamily = DmSansBodyFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = (10.5f * scale).sp,
                        color = CoralPosterInk.copy(alpha = 0.92f)
                    )
                    Spacer(modifier = Modifier.height((2f * scale).dp))
                    Text(
                        text = String.format(Locale.US, "%,d", totalMinutes),
                        fontFamily = OutfitDisplayFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = (22f * scale).sp,
                        lineHeight = (24f * scale).sp,
                        letterSpacing = (-0.5).sp,
                        color = CoralPosterInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Top Genre",
                        fontFamily = DmSansBodyFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = (10.5f * scale).sp,
                        color = CoralPosterInk.copy(alpha = 0.92f)
                    )
                    Spacer(modifier = Modifier.height((2f * scale).dp))
                    val genreSize = when {
                        topGenre.length > 16 -> 16f * scale
                        topGenre.length > 12 -> 18.5f * scale
                        else -> 21.5f * scale
                    }
                    Text(
                        text = topGenre,
                        fontFamily = OutfitDisplayFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = genreSize.sp,
                        lineHeight = (genreSize + 3f).sp,
                        letterSpacing = (-0.4).sp,
                        color = CoralPosterInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.24f))

            // Minimal Branding Footer: Left Coral Glass Music Emblem | Right GLASS MUSIC WRAPPED
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Canvas(modifier = Modifier.size((24f * scale).dp)) {
                    val r = size.minDimension * 0.5f
                    val center = Offset(r, r)
                    drawCircle(color = CoralPosterInk, radius = r, center = center)
                    // 3 acoustic soundwave bars carved in matte black inside the coral disc
                    val strokeW = size.minDimension * 0.11f
                    drawArc(
                        color = PosterMatteBlack,
                        startAngle = 205f,
                        sweepAngle = 130f,
                        useCenter = false,
                        topLeft = Offset(r * 0.34f, r * 0.44f),
                        size = androidx.compose.ui.geometry.Size(r * 1.32f, r * 1.1f),
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = PosterMatteBlack,
                        startAngle = 210f,
                        sweepAngle = 120f,
                        useCenter = false,
                        topLeft = Offset(r * 0.46f, r * 0.72f),
                        size = androidx.compose.ui.geometry.Size(r * 1.08f, r * 0.9f),
                        style = Stroke(width = strokeW * 0.88f, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = PosterMatteBlack,
                        startAngle = 214f,
                        sweepAngle = 112f,
                        useCenter = false,
                        topLeft = Offset(r * 0.58f, r * 1.0f),
                        size = androidx.compose.ui.geometry.Size(r * 0.84f, r * 0.72f),
                        style = Stroke(width = strokeW * 0.78f, cap = StrokeCap.Round)
                    )
                }

                Text(
                    text = "GLASS MUSIC WRAPPED",
                    fontFamily = OutfitDisplayFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = (11.5f * scale).sp,
                    letterSpacing = 0.7.sp,
                    color = CoralPosterInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PosterRankRow(
    rank: Int,
    label: String,
    scale: Float
) {
    val textSize = (12.8f * scale).sp
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$rank",
            fontFamily = OutfitDisplayFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = textSize,
            color = CoralPosterInk,
            modifier = Modifier.width((14f * scale).dp)
        )
        Text(
            text = label,
            fontFamily = OutfitDisplayFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = textSize,
            lineHeight = (15.5f * scale).sp,
            color = CoralPosterInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun drawRainbowGlitchSweep(
    native: android.graphics.Canvas,
    path: NativePath,
    paint: NativePaint,
    w: Float,
    h: Float
) {
    // 1. Primary broad diagonal rainbow ribbon arcing behind the top album cover
    path.reset()
    path.moveTo(-w * 0.25f, h * 0.04f)
    path.cubicTo(w * 0.12f, h * 0.01f, w * 0.58f, h * 0.06f, w * 1.18f, h * 0.22f)
    path.lineTo(w * 1.18f, h * 0.44f)
    path.cubicTo(w * 0.72f, h * 0.54f, w * 0.18f, h * 0.52f, -w * 0.25f, h * 0.34f)
    path.close()

    paint.shader = LinearGradient(
        -w * 0.08f, h * 0.10f,
        w * 0.92f, h * 0.44f,
        intArrayOf(
            Color(0xFFFF1A0E).copy(alpha = 0.88f).toArgb(),
            Color(0xFF1DFC3C).copy(alpha = 0.92f).toArgb(),
            Color(0xFF00CFFF).copy(alpha = 0.94f).toArgb(),
            Color(0xFF2845FF).copy(alpha = 0.90f).toArgb(),
            Color(0xFFE62B4A).copy(alpha = 0.78f).toArgb()
        ),
        floatArrayOf(0.05f, 0.28f, 0.52f, 0.74f, 0.96f),
        Shader.TileMode.CLAMP
    )
    paint.maskFilter = BlurMaskFilter(w * 0.095f, BlurMaskFilter.Blur.NORMAL)
    native.drawPath(path, paint)

    // 2. Upper-left chromatic glitch flare (red -> green -> cyan distortion fold)
    path.reset()
    path.moveTo(-w * 0.18f, -h * 0.04f)
    path.cubicTo(w * 0.18f, h * 0.04f, w * 0.36f, h * 0.15f, w * 0.22f, h * 0.26f)
    path.cubicTo(w * 0.04f, h * 0.28f, -w * 0.12f, h * 0.20f, -w * 0.22f, h * 0.12f)
    path.close()

    paint.shader = LinearGradient(
        -w * 0.10f, h * 0.02f,
        w * 0.30f, h * 0.22f,
        intArrayOf(
            Color(0xFFFF2A16).copy(alpha = 0.85f).toArgb(),
            Color(0xFF19F54B).copy(alpha = 0.92f).toArgb(),
            Color(0xFF007BFF).copy(alpha = 0.88f).toArgb()
        ),
        null,
        Shader.TileMode.CLAMP
    )
    paint.maskFilter = BlurMaskFilter(w * 0.075f, BlurMaskFilter.Blur.NORMAL)
    native.drawPath(path, paint)

    // 3. Lower-right & underside prism glow cradling the bottom edge of the album cover
    path.reset()
    path.moveTo(w * 0.02f, h * 0.43f)
    path.cubicTo(w * 0.35f, h * 0.48f, w * 0.78f, h * 0.38f, w * 1.15f, h * 0.16f)
    path.lineTo(w * 1.18f, h * 0.36f)
    path.cubicTo(w * 0.82f, h * 0.52f, w * 0.38f, h * 0.54f, -w * 0.06f, h * 0.49f)
    path.close()

    paint.shader = LinearGradient(
        w * 0.15f, h * 0.48f,
        w * 0.98f, h * 0.26f,
        intArrayOf(
            Color(0xFF22FF3C).copy(alpha = 0.90f).toArgb(),
            Color(0xFF00D0FF).copy(alpha = 0.92f).toArgb(),
            Color(0xFF3949FF).copy(alpha = 0.86f).toArgb(),
            Color(0xFFFF361D).copy(alpha = 0.82f).toArgb()
        ),
        null,
        Shader.TileMode.CLAMP
    )
    paint.maskFilter = BlurMaskFilter(w * 0.082f, BlurMaskFilter.Blur.NORMAL)
    native.drawPath(path, paint)

    paint.shader = null
    paint.maskFilter = null
}

private fun createFilmGrainShader(): BitmapShader {
    val size = 160
    val pixels = IntArray(size * size)
    var seed = 0x5A17C93B
    for (i in pixels.indices) {
        // Fast deterministic LCG noise for organic monochrome film grain
        seed = seed * 1664525 + 1013904223
        val v = (seed ushr 24) and 0xFF
        pixels[i] = when {
            v > 218 -> android.graphics.Color.argb(30, 255, 255, 255)
            v < 36 -> android.graphics.Color.argb(36, 0, 0, 0)
            v in 140..170 -> android.graphics.Color.argb(14, 220, 220, 220)
            else -> android.graphics.Color.TRANSPARENT
        }
    }
    val tile = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    return BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
}
