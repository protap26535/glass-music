package com.example.ui

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.AdminUploadState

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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val genreChips = remember {
        listOf("Acoustic", "Ambient", "Lo-Fi", "Synthwave", "Chill", "Electronic", "Pop", "Rock", "Classical", "Jazz", "Piano")
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 90.dp)
    ) {
        // --- Live Upload Status & Progress Feedback ---
        if (uploadState.isUploading || uploadState.error != null || uploadState.successMessage != null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(
                            cornerRadius = 20.dp,
                            borderWidth = 1.dp,
                            alpha = 0.12f,
                            tintColor = when {
                                uploadState.error != null -> Color(0xFFEF4444)
                                uploadState.successMessage != null -> Color(0xFF10B981)
                                else -> Color(0xFF38BDF8)
                            }
                        )
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when {
                            uploadState.isUploading -> {
                                CircularProgressIndicator(
                                    color = Color(0xFF38BDF8),
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                            uploadState.error != null -> {
                                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(22.dp))
                            }
                            uploadState.successMessage != null -> {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(22.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = when {
                                uploadState.isUploading -> "Uploading to Supabase..."
                                uploadState.error != null -> "Upload Failed"
                                else -> "Song Published Successfully!"
                            },
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (uploadState.isUploading) {
                        LinearProgressIndicator(
                            progress = { uploadState.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = Color(0xFF38BDF8),
                            trackColor = Color.White.copy(alpha = 0.15f)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = uploadState.currentStep,
                            color = Color.White.copy(alpha = 0.75f),
                            fontSize = 12.sp
                        )
                    } else if (uploadState.error != null) {
                        Text(
                            text = uploadState.error ?: "Unknown error",
                            color = Color(0xFFFCA5A5),
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onUploadClick,
                                modifier = Modifier.testTag("retry_upload_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry Upload", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else if (uploadState.successMessage != null) {
                        Text(
                            text = uploadState.successMessage ?: "Uploaded",
                            color = Color(0xFF6EE7B7),
                            fontSize = 12.5.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onPreviewInPlayer,
                                modifier = Modifier.weight(1f).testTag("preview_player_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Play Preview", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onResetForm,
                                modifier = Modifier.weight(1f).testTag("reset_form_button"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.4f))
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Upload New", color = Color.White, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // --- File Selector 1: MP3 Audio File ---
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.08f)
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF38BDF8).copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.AudioFile, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("1. MP3 Audio File *", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text("Destination: storage/music/", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
                        }
                    }

                    Button(
                        onClick = onPickAudio,
                        modifier = Modifier.testTag("audio_picker_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (audioUri != null) Color(0xFF10B981).copy(alpha = 0.25f) else Color(0xFF38BDF8).copy(alpha = 0.25f)
                        ),
                        border = BorderStroke(0.75.dp, if (audioUri != null) Color(0xFF10B981) else Color(0xFF38BDF8)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = if (audioUri != null) Icons.Default.Check else Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = if (audioUri != null) Color(0xFF10B981) else Color(0xFF38BDF8),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (audioUri != null) "Change File" else "Browse MP3",
                            color = if (audioUri != null) Color(0xFF10B981) else Color(0xFF38BDF8),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (audioUri != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.25f))
                            .padding(10.dp)
                    ) {
                        Column {
                            Text(
                                text = audioFileName,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (audioFileSize > 0) {
                                    val sizeMb = audioFileSize / (1024.0 * 1024.0)
                                    Text(
                                        text = String.format("%.2f MB", sizeMb),
                                        color = Color.White.copy(alpha = 0.6f),
                                        fontSize = 11.5.sp
                                    )
                                }
                                if (audioDurationMs > 0) {
                                    val minutes = (audioDurationMs / 1000) / 60
                                    val seconds = (audioDurationMs / 1000) % 60
                                    Text(
                                        text = String.format("%02d:%02d duration", minutes, seconds),
                                        color = Color(0xFF38BDF8),
                                        fontSize = 11.5.sp
                                    )
                                }
                                Text(
                                    text = "Auto-extracted tags",
                                    color = Color(0xFF10B981),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }

        // --- File Selector 2: Album Cover Artwork ---
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.08f)
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFC084FC).copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, tint = Color(0xFFC084FC), modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("2. Album Artwork", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text("Destination: storage/covers/", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (coverUri != null) {
                            IconButton(
                                onClick = onClearCover,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Clear Cover", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                            }
                        }
                        Button(
                            onClick = onPickCover,
                            modifier = Modifier.testTag("cover_picker_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (coverUri != null) Color(0xFFC084FC).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f)
                            ),
                            border = BorderStroke(0.75.dp, if (coverUri != null) Color(0xFFC084FC) else Color.White.copy(alpha = 0.3f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = Color(0xFFC084FC), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (coverUri != null) "Replace" else "Select Art",
                                color = Color.White,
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
                            .background(Color.Black.copy(alpha = 0.25f))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(coverUri).crossfade(true).build(),
                            contentDescription = "Cover Preview",
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = coverFileName ?: "cover.jpg",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Ready for upload",
                                color = Color(0xFF10B981),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        // --- File Selector 3: Optional Lyrics (.lrc) ---
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.08f)
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFF59E0B).copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Subtitles, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text("3. Lyrics (.lrc) • Optional", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text("Destination: storage/lyrics/", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (lyricsUri != null) {
                            IconButton(
                                onClick = onClearLyrics,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Clear Lyrics", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                            }
                        }
                        Button(
                            onClick = onPickLyrics,
                            modifier = Modifier.testTag("lyrics_picker_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (lyricsUri != null) Color(0xFFF59E0B).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f)
                            ),
                            border = BorderStroke(0.75.dp, if (lyricsUri != null) Color(0xFFF59E0B) else Color.White.copy(alpha = 0.3f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Description, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (lyricsUri != null) "Replace" else "Browse .lrc",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (lyricsUri != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.25f))
                            .padding(10.dp)
                    ) {
                        Column {
                            Text(
                                text = lyricsFileName ?: "lyrics.lrc",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (!lyricsSnippet.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = lyricsSnippet!!.take(120) + "...",
                                    color = Color.White.copy(alpha = 0.5f),
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            }
        }

        // --- Song Metadata Form Fields ---
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.08f)
                    .padding(16.dp)
            ) {
                Text(
                    text = "4. Song Metadata & Catalogue Info",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Pre-filled from audio tags, fully editable",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 11.5.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Song Title Field
                OutlinedTextField(
                    value = songTitle,
                    onValueChange = onTitleChange,
                    label = { Text("Song Title *") },
                    placeholder = { Text("e.g. Midnight Horizon") },
                    isError = titleError,
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF38BDF8),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                        focusedLabelColor = Color(0xFF38BDF8),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("song_title_input"),
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    )
                )
                if (titleError) {
                    Text("Title is required", color = Color(0xFFEF4444), fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Artist Name Field
                OutlinedTextField(
                    value = songArtist,
                    onValueChange = onArtistChange,
                    label = { Text("Artist Name *") },
                    placeholder = { Text("e.g. Neon Wave") },
                    isError = artistError,
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF38BDF8),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                        focusedLabelColor = Color(0xFF38BDF8),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("song_artist_input"),
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    )
                )
                if (artistError) {
                    Text("Artist name is required", color = Color(0xFFEF4444), fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Album Name Field
                OutlinedTextField(
                    value = songAlbum,
                    onValueChange = onAlbumChange,
                    label = { Text("Album Name") },
                    placeholder = { Text("e.g. Dreamscapes") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF38BDF8),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                        focusedLabelColor = Color(0xFF38BDF8),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("song_album_input"),
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Genre Field + Quick Chips
                OutlinedTextField(
                    value = songGenre,
                    onValueChange = onGenreChange,
                    label = { Text("Genre") },
                    placeholder = { Text("e.g. Lo-Fi, Ambient") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF38BDF8),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                        focusedLabelColor = Color(0xFF38BDF8),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("song_genre_input"),
                    shape = RoundedCornerShape(14.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(genreChips, key = { it }) { chip ->
                        val isSelected = songGenre.equals(chip, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSelected) Color(0xFF38BDF8).copy(alpha = 0.25f)
                                    else Color.White.copy(alpha = 0.07f)
                                )
                                .border(
                                    0.5.dp,
                                    if (isSelected) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.2f),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { onGenreChange(chip) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = chip,
                                color = if (isSelected) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.75f),
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Optional Description Field
                OutlinedTextField(
                    value = songDescription,
                    onValueChange = onDescriptionChange,
                    label = { Text("Description / Liner Notes (Optional)") },
                    placeholder = { Text("Notes about this track, acoustic tuning, story...") },
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF38BDF8),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                        focusedLabelColor = Color(0xFF38BDF8),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("song_description_input"),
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
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF38BDF8),
                    disabledContainerColor = Color(0xFF38BDF8).copy(alpha = 0.4f)
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp)
            ) {
                if (uploadState.isUploading) {
                    CircularProgressIndicator(
                        color = Color.Black,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Uploading to Supabase...",
                        color = Color.Black,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.CloudUpload,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Upload Song to Supabase",
                        color = Color.Black,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
