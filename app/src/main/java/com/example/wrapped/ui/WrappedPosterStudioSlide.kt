package com.example.wrapped.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.wrapped.PersonalWrappedData
import com.example.wrapped.WrappedShareManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PosterStudioSalmon = Color(0xFFF08080)
private val PosterStudioInkDark = Color(0xFF0A0A0C)

/**
 * Redesigned Shareable Poster Studio (Story 33/35).
 *
 * Generates the exact 1080x1920 standalone Spotify-style Glass Music Wrapped poster PNG,
 * renders a pixel-identical preview inside the story stage, and exports that exact
 * high-resolution bitmap directly to MediaStore Pictures/Glass Music or Android's Share Sheet.
 */
@Composable
internal fun WrappedSpotifyPosterStudioSlide(
    personal: PersonalWrappedData
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var posterBitmap by remember(personal.periodKey) { mutableStateOf<Bitmap?>(null) }
    var posterPreview by remember(personal.periodKey) { mutableStateOf<ImageBitmap?>(null) }
    var isRenderingPoster by remember(personal.periodKey) { mutableStateOf(true) }
    var isDownloading by remember { mutableStateOf(false) }
    var isSharing by remember { mutableStateOf(false) }
    var downloadedSuccess by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(personal) {
        isRenderingPoster = true
        runCatching {
            WrappedShareManager.renderSpotifyWrappedPosterBitmap(context, personal)
        }.onSuccess { bmp ->
            posterBitmap = bmp
            posterPreview = bmp.asImageBitmap()
        }.onFailure { err ->
            feedbackMessage = err.message ?: "Unable to render poster preview"
        }
        isRenderingPoster = false
    }

    LaunchedEffect(feedbackMessage) {
        if (feedbackMessage != null) {
            delay(3200L)
            feedbackMessage = null
        }
    }

    val handleDownload: () -> Unit = {
        val activeBitmap = posterBitmap
        if (activeBitmap != null && !isDownloading && !isSharing) {
            isDownloading = true
            scope.launch {
                val res = WrappedShareManager.saveCapturedPosterToGallery(
                    context = context,
                    capturedBitmap = activeBitmap,
                    periodKey = personal.periodKey
                )
                res.onSuccess { msg ->
                    downloadedSuccess = true
                    feedbackMessage = msg
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    val msg = err.message ?: "Unable to save poster"
                    feedbackMessage = msg
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                isDownloading = false
            }
        }
    }

    val handleShare: () -> Unit = {
        val activeBitmap = posterBitmap
        if (activeBitmap != null && !isDownloading && !isSharing) {
            isSharing = true
            scope.launch {
                val res = WrappedShareManager.shareCapturedPosterBitmap(
                    context = context,
                    capturedBitmap = activeBitmap,
                    personal = personal
                )
                res.onFailure { err ->
                    val msg = err.message ?: "Unable to share poster"
                    feedbackMessage = msg
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                isSharing = false
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("wrapped_poster_studio_slide"),
        contentAlignment = Alignment.Center
    ) {
        val availH = maxHeight
        val isCompactH = availH < 520.dp
        val posterAspect = 9f / 16f
        val reservedControlsH = if (isCompactH) 72.dp else 86.dp
        val maxPreviewH = (availH - reservedControlsH).coerceAtLeast(300.dp)
        val idealPreviewW = (maxPreviewH * posterAspect).coerceAtMost(324.dp)

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Pixel-identical standalone 1080x1920 poster preview (zero phone chrome or story buttons inside)
            Box(
                modifier = Modifier
                    .width(idealPreviewW)
                    .aspectRatio(posterAspect)
                    .shadow(22.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(PosterStudioInkDark)
                    .testTag("wrapped_poster_preview_card"),
                contentAlignment = Alignment.Center
            ) {
                val img = posterPreview
                if (img != null) {
                    Image(
                        bitmap = img,
                        contentDescription = "${personal.displayTitle} shareable summary poster",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (isRenderingPoster) {
                    CircularProgressIndicator(
                        color = PosterStudioSalmon,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    Text(
                        text = "Unable to generate poster",
                        fontFamily = DmSansBodyFontFamily,
                        fontSize = 13.sp,
                        color = PosterStudioSalmon
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (isCompactH) 10.dp else 14.dp))

            // Primary Download Poster & Share Poster Actions (48dp touch targets)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = handleDownload,
                    enabled = posterBitmap != null && !isDownloading && !isSharing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PosterStudioSalmon,
                        contentColor = PosterStudioInkDark,
                        disabledContainerColor = PosterStudioSalmon.copy(alpha = 0.45f),
                        disabledContentColor = PosterStudioInkDark
                    ),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("poster_studio_download_btn")
                ) {
                    if (isDownloading) {
                        CircularProgressIndicator(
                            color = PosterStudioInkDark,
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
                        text = if (downloadedSuccess) "Saved" else "Download Poster",
                        fontFamily = OutfitDisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = handleShare,
                    enabled = posterBitmap != null && !isDownloading && !isSharing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WrappedPalette.PureWhite,
                        contentColor = PosterStudioInkDark,
                        disabledContainerColor = WrappedPalette.PureWhite.copy(alpha = 0.45f),
                        disabledContentColor = PosterStudioInkDark
                    ),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(0.92f)
                        .height(48.dp)
                        .testTag("wrapped_share_poster_cta")
                ) {
                    if (isSharing) {
                        CircularProgressIndicator(
                            color = PosterStudioInkDark,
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
                        text = "Share Poster",
                        fontFamily = OutfitDisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (feedbackMessage != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = feedbackMessage ?: "",
                    fontFamily = DmSansBodyFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    color = PosterStudioSalmon,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
