package com.example.ui

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.AdminUploadState
import java.util.Locale

@Composable
fun AdminUploadForm(
    audioUri: Uri?,
    audioFileName: String,
    audioFileSize: Long,
    audioDurationMs: Long,
    audioMimeType: String?,
    coverUri: Uri?,
    coverFileName: String?,
    lyricsUri: Uri?,
    lyricsFileName: String?,
    lyricsSnippet: String?,
    songTitle: String,
    onTitleChange: (String) -> Unit,
    titleError: Boolean,
    songArtist: String,
    onArtistChange: (String) -> Unit,
    artistError: Boolean,
    songAlbum: String,
    onAlbumChange: (String) -> Unit,
    songGenre: String,
    onGenreChange: (String) -> Unit,
    songDescription: String,
    onDescriptionChange: (String) -> Unit,
    uploadState: AdminUploadState,
    onPickAudio: () -> Unit,
    onPickCover: () -> Unit,
    onPickLyrics: () -> Unit,
    onClearCover: () -> Unit,
    onClearLyrics: () -> Unit,
    onUploadClick: () -> Unit,
    onResetForm: () -> Unit,
    onPreviewInPlayer: () -> Unit,
    onViewOnlineLibrary: () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 110.dp
) {
    val context = LocalContext.current
    val genreChips = remember {
        listOf("Acoustic", "Ambient", "Lo-Fi", "Synthwave", "Chill", "Electronic", "Pop", "Rock", "Classical", "Jazz", "Piano")
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = bottomPadding + 20.dp)
    ) {
        // --- Live Upload Status & Progress Feedback ---
        if (uploadState.isUploading || uploadState.error != null || uploadState.successMessage != null) {
            item {
                val statusTint = when {
                    uploadState.error != null -> AdminPalette.AccentDangerSolid
                    uploadState.successMessage != null -> AdminPalette.AccentSuccess
                    else -> AdminPalette.AccentPrimary
                }
                AdminSurfaceCard(
                    cornerRadius = 18.dp,
                    tintColor = statusTint,
                    alpha = 0.12f,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when {
                            uploadState.isUploading -> {
                                CircularProgressIndicator(
                                    color = AdminPalette.AccentPrimary,
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                            uploadState.error != null -> {
                                Icon(
                                    Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = AdminPalette.AccentDanger,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            else -> {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = AdminPalette.AccentSuccess,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Text(
                            text = when {
                                uploadState.isUploading -> "Uploading Track..."
                                uploadState.error != null -> "Upload Failed"
                                else -> "Track Published"
                            },
                            color = AdminPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (uploadState.isUploading) {
                        LinearProgressIndicator(
                            progress = { uploadState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = AdminPalette.AccentPrimary,
                            trackColor = Color.White.copy(alpha = 0.14f)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = uploadState.currentStep,
                            color = AdminPalette.TextSecondary,
                            fontSize = 12.sp
                        )
                    } else if (uploadState.error != null) {
                        Text(
                            text = uploadState.error ?: "Unknown error",
                            color = AdminPalette.AccentDanger,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onUploadClick,
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .testTag("retry_upload_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AdminPalette.AccentDangerSolid,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry Upload", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else if (uploadState.successMessage != null) {
                        Text(
                            text = uploadState.successMessage ?: "Uploaded",
                            color = AdminPalette.AccentSuccess,
                            fontSize = 12.5.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onPreviewInPlayer,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .testTag("preview_player_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AdminPalette.AccentSuccess,
                                    contentColor = Color.Black
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Play Preview", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onResetForm,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .testTag("reset_form_button"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.75.dp, AdminPalette.BorderMedium),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = AdminPalette.TextPrimary)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Upload New", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }

        // --- Step 1: Audio File ---
        item {
            AdminSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        AdminIconBadge(
                            icon = Icons.Default.AudioFile,
                            tint = if (audioUri != null) AdminPalette.AccentSuccess else AdminPalette.AccentPrimary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "01 · Audio Track *",
                                color = AdminPalette.TextPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "MP3 audio • Auto-reads ID3 tags",
                                color = AdminPalette.TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    val hasAudio = audioUri != null
                    Button(
                        onClick = onPickAudio,
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .testTag("audio_picker_button"),
                        shape = RoundedCornerShape(11.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (hasAudio) AdminPalette.AccentSuccessSoft else AdminPalette.AccentPrimarySoft,
                            contentColor = if (hasAudio) AdminPalette.AccentSuccess else AdminPalette.AccentPrimary
                        ),
                        border = BorderStroke(
                            0.75.dp,
                            (if (hasAudio) AdminPalette.AccentSuccess else AdminPalette.AccentPrimary).copy(alpha = 0.55f)
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = if (hasAudio) Icons.Default.Check else Icons.Default.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (hasAudio) "Change" else "Browse MP3",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (audioUri != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AdminPalette.InsetSurface)
                            .border(0.75.dp, AdminPalette.BorderHairline, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = audioFileName,
                            color = AdminPalette.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (audioFileSize > 0) {
                                val sizeMb = audioFileSize / (1024.0 * 1024.0)
                                AdminStatusPill(
                                    label = String.format(Locale.getDefault(), "%.2f MB", sizeMb),
                                    color = AdminPalette.TextSecondary
                                )
                            }
                            if (audioDurationMs > 0) {
                                val minutes = (audioDurationMs / 1000) / 60
                                val seconds = (audioDurationMs / 1000) % 60
                                AdminStatusPill(
                                    label = String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds),
                                    color = AdminPalette.AccentPrimary
                                )
                            }
                            AdminStatusPill(
                                label = "Tags Extracted",
                                color = AdminPalette.AccentSuccess
                            )
                        }
                    }
                }
            }
        }

        // --- Step 2: Album Cover Artwork ---
        item {
            AdminSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        AdminIconBadge(
                            icon = Icons.Default.Image,
                            tint = AdminPalette.AccentLavender
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "02 · Cover Artwork",
                                color = AdminPalette.TextPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Optional • JPG, PNG, or WEBP",
                                color = AdminPalette.TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (coverUri != null) {
                            IconButton(
                                onClick = onClearCover,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Clear Cover",
                                    tint = AdminPalette.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Button(
                            onClick = onPickCover,
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .testTag("cover_picker_button"),
                            shape = RoundedCornerShape(11.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (coverUri != null) AdminPalette.AccentLavenderSoft else AdminPalette.SubtleSurface,
                                contentColor = if (coverUri != null) AdminPalette.AccentLavender else AdminPalette.TextPrimary
                            ),
                            border = BorderStroke(
                                0.75.dp,
                                if (coverUri != null) AdminPalette.AccentLavender.copy(alpha = 0.55f) else AdminPalette.BorderHairline
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                Icons.Default.AddPhotoAlternate,
                                contentDescription = null,
                                tint = AdminPalette.AccentLavender,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (coverUri != null) "Replace" else "Select Art",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (coverUri != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AdminPalette.InsetSurface)
                            .border(0.75.dp, AdminPalette.BorderHairline, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(coverUri).crossfade(true).build(),
                            contentDescription = "Cover Preview",
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = coverFileName ?: "cover.jpg",
                                color = AdminPalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Ready for upload",
                                color = AdminPalette.AccentSuccess,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // --- Step 3: Optional Lyrics (.lrc) ---
        item {
            AdminSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        AdminIconBadge(
                            icon = Icons.Default.Subtitles,
                            tint = AdminPalette.AccentWarning
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "03 · Lyrics (.lrc)",
                                color = AdminPalette.TextPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Optional • Synced LRC or plain text",
                                color = AdminPalette.TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (lyricsUri != null) {
                            IconButton(
                                onClick = onClearLyrics,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Clear Lyrics",
                                    tint = AdminPalette.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Button(
                            onClick = onPickLyrics,
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .testTag("lyrics_picker_button"),
                            shape = RoundedCornerShape(11.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (lyricsUri != null) AdminPalette.AccentWarningSoft else AdminPalette.SubtleSurface,
                                contentColor = if (lyricsUri != null) AdminPalette.AccentWarning else AdminPalette.TextPrimary
                            ),
                            border = BorderStroke(
                                0.75.dp,
                                if (lyricsUri != null) AdminPalette.AccentWarning.copy(alpha = 0.55f) else AdminPalette.BorderHairline
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                Icons.Default.Description,
                                contentDescription = null,
                                tint = AdminPalette.AccentWarning,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (lyricsUri != null) "Replace" else "Browse .lrc",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (lyricsUri != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AdminPalette.InsetSurface)
                            .border(0.75.dp, AdminPalette.BorderHairline, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = lyricsFileName ?: "lyrics.lrc",
                            color = AdminPalette.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!lyricsSnippet.isNullOrBlank()) {
                            Text(
                                text = lyricsSnippet.take(140) + if (lyricsSnippet.length > 140) "..." else "",
                                color = AdminPalette.TextSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 3,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }

        // --- Step 4: Song Metadata Form Fields ---
        item {
            AdminSurfaceCard {
                AdminSectionHeader(
                    title = "04 · Track Details",
                    subtitle = "Pre-filled from audio tags when available"
                )

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = songTitle,
                    onValueChange = onTitleChange,
                    label = { Text("Song Title *") },
                    placeholder = { Text("e.g. Midnight Horizon") },
                    isError = titleError,
                    singleLine = true,
                    colors = adminOutlinedFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("song_title_input"),
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    )
                )
                if (titleError) {
                    Text(
                        text = "Title is required",
                        color = AdminPalette.AccentDanger,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = songArtist,
                    onValueChange = onArtistChange,
                    label = { Text("Artist Name *") },
                    placeholder = { Text("e.g. Neon Wave") },
                    isError = artistError,
                    singleLine = true,
                    colors = adminOutlinedFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("song_artist_input"),
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    )
                )
                if (artistError) {
                    Text(
                        text = "Artist name is required",
                        color = AdminPalette.AccentDanger,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = songAlbum,
                    onValueChange = onAlbumChange,
                    label = { Text("Album Name") },
                    placeholder = { Text("e.g. Dreamscapes (defaults to Single)") },
                    singleLine = true,
                    colors = adminOutlinedFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("song_album_input"),
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = songGenre,
                    onValueChange = onGenreChange,
                    label = { Text("Genre") },
                    placeholder = { Text("e.g. Lo-Fi, Ambient") },
                    singleLine = true,
                    colors = adminOutlinedFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("song_genre_input"),
                    shape = RoundedCornerShape(14.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(genreChips, key = { it }) { chip ->
                        AdminFilterPill(
                            label = chip,
                            isSelected = songGenre.equals(chip, ignoreCase = true),
                            onClick = { onGenreChange(chip) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = songDescription,
                    onValueChange = onDescriptionChange,
                    label = { Text("Description / Liner Notes (Optional)") },
                    placeholder = { Text("Notes about this track, acoustic tuning, or story...") },
                    minLines = 2,
                    maxLines = 4,
                    colors = adminOutlinedFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("song_description_input"),
                    shape = RoundedCornerShape(14.dp)
                )
            }
        }

        // --- Upload Action Button ---
        item {
            Button(
                onClick = onUploadClick,
                enabled = !uploadState.isUploading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("upload_song_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AdminPalette.AccentPrimary,
                    contentColor = Color.Black,
                    disabledContainerColor = AdminPalette.AccentPrimary.copy(alpha = 0.4f),
                    disabledContentColor = Color.Black.copy(alpha = 0.6f)
                )
            ) {
                if (uploadState.isUploading) {
                    CircularProgressIndicator(
                        color = Color.Black,
                        modifier = Modifier.size(19.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Uploading to Supabase...",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.CloudUpload,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Publish Track to Catalog",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
