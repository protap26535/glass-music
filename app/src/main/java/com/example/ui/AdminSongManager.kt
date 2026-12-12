package com.example.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.Song

@Composable
fun AdminSongManager(
    viewModel: MusicViewModel,
    songs: List<Song>,
    isLoading: Boolean,
    onSongSelected: () -> Unit,
    onSwitchToUploadTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val adminArtists by viewModel.adminArtists.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var songToEdit by remember { mutableStateOf<Song?>(null) }
    var songToEditCover by remember { mutableStateOf<Song?>(null) }
    var songToEditLyrics by remember { mutableStateOf<Song?>(null) }
    var songToDelete by remember { mutableStateOf<Song?>(null) }
    var deleteStorageFiles by remember { mutableStateOf(true) }

    // Bulk selection and deletion state
    var selectedSongIds by remember { mutableStateOf(setOf<String>()) }
    var showBulkDeleteDialog by remember { mutableStateOf(false) }
    var bulkDeleteStorageFiles by remember { mutableStateOf(true) }
    var isBulkDeleting by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.loadAdminArtists()
    }

    val filteredSongs = remember(songs, searchQuery) {
        if (searchQuery.isBlank()) songs
        else {
            val q = searchQuery.trim().lowercase()
            songs.filter {
                it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q) ||
                it.genre.lowercase().contains(q)
            }
        }
    }

    // Clear selection for IDs that no longer exist in current songs list
    LaunchedEffect(songs) {
        val currentIds = songs.map { it.id }.toSet()
        selectedSongIds = selectedSongIds.intersect(currentIds)
    }

    // --- Dedicated Post-Upload Song Cover Editor Dialog ---
    if (songToEditCover != null) {
        val song = songToEditCover!!
        var newCoverUri by remember { mutableStateOf<Uri?>(null) }
        var removeCover by remember { mutableStateOf(false) }
        var isSaving by remember { mutableStateOf(false) }

        val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                newCoverUri = uri
                removeCover = false
            }
        }

        val originalArtworkUrl = remember(song) {
            val res = com.example.data.AudioSourceResolver.resolveArtworkUri(song) ?: song.artworkUri ?: song.coverUrl
            if (!res.isNullOrBlank() && !res.equals("null", ignoreCase = true)) {
                com.example.data.AudioSourceResolver.sanitizeArtworkUrl(res)
            } else null
        }

        AlertDialog(
            onDismissRequest = { if (!isSaving) songToEditCover = null },
            containerColor = Color(0xFF13172B),
            title = {
                Column {
                    Text("Edit Song Cover", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("${song.title} • ${song.artist}", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Visual Preview Box
                    Box(
                        modifier = Modifier
                            .size(160.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.45f))
                            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                            .testTag("cover_artwork_preview_box"),
                        contentAlignment = Alignment.Center
                    ) {
                        val displayModel: Any? = when {
                            removeCover -> null
                            newCoverUri != null -> newCoverUri
                            !originalArtworkUrl.isNullOrBlank() -> originalArtworkUrl
                            else -> null
                        }

                        if (displayModel != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(context).data(displayModel).crossfade(true).build(),
                                contentDescription = "Cover preview",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFC084FC).copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = song.title.take(1).uppercase(),
                                        color = Color(0xFFC084FC),
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (removeCover) "Cover Removed\n(Fallback used)" else "No Cover Attached",
                                    color = Color.White.copy(alpha = 0.5f),
                                    fontSize = 11.sp,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }

                    // Status Indicator
                    val statusText = when {
                        removeCover -> "Cover artwork will be removed on save"
                        newCoverUri != null -> "New image selected (preview above)"
                        !originalArtworkUrl.isNullOrBlank() -> "Current cover image attached"
                        else -> "No cover currently assigned"
                    }
                    val statusColor = when {
                        removeCover -> Color(0xFFEF4444)
                        newCoverUri != null -> Color(0xFF10B981)
                        !originalArtworkUrl.isNullOrBlank() -> Color(0xFF38BDF8)
                        else -> Color.White.copy(alpha = 0.5f)
                    }
                    Text(text = statusText, color = statusColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)

                    // Control Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { coverPicker.launch("image/*") },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(38.dp).testTag("pick_cover_button")
                        ) {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (newCoverUri != null || !originalArtworkUrl.isNullOrBlank()) "Replace Image" else "Upload Cover", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        if (!removeCover && (!originalArtworkUrl.isNullOrBlank() || newCoverUri != null)) {
                            OutlinedButton(
                                onClick = {
                                    removeCover = true
                                    newCoverUri = null
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(38.dp).testTag("remove_cover_button"),
                                border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.6f))
                            ) {
                                Text("Remove", color = Color(0xFFEF4444), fontSize = 12.sp)
                            }
                        } else if (removeCover) {
                            TextButton(
                                onClick = { removeCover = false },
                                modifier = Modifier.height(38.dp)
                            ) {
                                Text("Undo", color = Color(0xFF38BDF8), fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                val hasChanges = newCoverUri != null || (removeCover && !originalArtworkUrl.isNullOrBlank())
                Button(
                    onClick = {
                        isSaving = true
                        viewModel.updateSongCover(song, newCoverUri, removeCover) { success, msg ->
                            isSaving = false
                            if (success) {
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                songToEditCover = null
                            } else {
                                Toast.makeText(context, "Error: $msg", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    enabled = hasChanges && !isSaving,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8)),
                    modifier = Modifier.testTag("save_cover_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Saving...", color = Color.Black, fontSize = 12.sp)
                    } else {
                        Text("Save Cover", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!isSaving) songToEditCover = null }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            }
        )
    }

    // --- Dedicated Post-Upload Song Lyrics Editor Dialog ---
    if (songToEditLyrics != null) {
        val song = songToEditLyrics!!
        var lyricsText by remember { mutableStateOf("") }
        var originalLoadedText by remember { mutableStateOf<String?>(null) }
        var isLoadingLyrics by remember { mutableStateOf(true) }
        var newLyricsUri by remember { mutableStateOf<Uri?>(null) }
        var newLyricsFileName by remember { mutableStateOf<String?>(null) }
        var removeLyrics by remember { mutableStateOf(false) }
        var isSaving by remember { mutableStateOf(false) }
        var selectedSubTab by remember { mutableIntStateOf(0) } // 0 = Editor, 1 = Synced Preview

        val lyricsPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                newLyricsUri = uri
                newLyricsFileName = com.example.data.AdminMediaHelper.getFileName(context, uri) ?: "lyrics.lrc"
                removeLyrics = false
                try {
                    val fullText = com.example.data.AdminMediaHelper.openStreamSafely(context, uri)?.bufferedReader()?.use { it.readText() }
                    if (!fullText.isNullOrBlank()) {
                        lyricsText = fullText
                    }
                } catch (_: Throwable) {}
            }
        }

        // Asynchronously load existing lyrics for the song
        LaunchedEffect(song) {
            isLoadingLyrics = true
            viewModel.fetchLyricsTextForEditor(song) { fetched ->
                lyricsText = fetched
                originalLoadedText = fetched
                isLoadingLyrics = false
            }
        }

        // Live parse for synced preview
        val parseResult = remember(lyricsText) {
            com.example.util.LrcParser.parse(lyricsText)
        }

        AlertDialog(
            onDismissRequest = { if (!isSaving) songToEditLyrics = null },
            containerColor = Color(0xFF13172B),
            title = {
                Column {
                    Text("Edit Song Lyrics", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("${song.title} • ${song.artist}", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 500.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isLoadingLyrics) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color(0xFFF59E0B), strokeWidth = 2.dp)
                            Text("Loading current lyrics from storage...", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                        }
                    } else {
                        // Lyrics status chips & view toggles
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val badgeColor = when {
                                removeLyrics -> Color(0xFFEF4444)
                                parseResult.isSynced -> Color(0xFF10B981)
                                lyricsText.isNotBlank() -> Color(0xFF38BDF8)
                                else -> Color.White.copy(alpha = 0.5f)
                            }
                            val badgeText = when {
                                removeLyrics -> "Lyrics will be removed"
                                parseResult.isSynced -> "Synced LRC (${parseResult.lrcLines.size} lines)"
                                lyricsText.isNotBlank() -> "Plain Text (${lyricsText.lines().size} lines)"
                                else -> "No lyrics attached"
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(badgeColor.copy(alpha = 0.15f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(badgeText, color = badgeColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }

                            // Sub-tabs: Edit vs Preview
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                FilterChip(
                                    selected = selectedSubTab == 0,
                                    onClick = { selectedSubTab = 0 },
                                    label = { Text("Edit", fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFFF59E0B).copy(alpha = 0.2f),
                                        selectedLabelColor = Color(0xFFF59E0B)
                                    )
                                )
                                FilterChip(
                                    selected = selectedSubTab == 1,
                                    onClick = { selectedSubTab = 1 },
                                    label = { Text("Preview (${parseResult.lrcLines.size})", fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFF10B981).copy(alpha = 0.2f),
                                        selectedLabelColor = Color(0xFF10B981)
                                    )
                                )
                            }
                        }

                        if (selectedSubTab == 0) {
                            // Editor view
                            OutlinedTextField(
                                value = lyricsText,
                                onValueChange = {
                                    lyricsText = it
                                    removeLyrics = false
                                },
                                label = { Text("Lyrics Content (Plain text or [mm:ss.xx] LRC)") },
                                placeholder = { Text("[00:12.30]First line of synced lyrics...\n[00:16.50]Second line...") },
                                minLines = 6,
                                maxLines = 10,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("lyrics_editor_field")
                            )

                            // Quick actions
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { lyricsPicker.launch("*/*") },
                                    modifier = Modifier.height(34.dp).testTag("pick_lyrics_button"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                                ) {
                                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Upload .lrc / .txt", fontSize = 11.5.sp)
                                }

                                if (!removeLyrics && (lyricsText.isNotBlank() || !originalLoadedText.isNullOrBlank())) {
                                    TextButton(
                                        onClick = {
                                            removeLyrics = true
                                            lyricsText = ""
                                            newLyricsUri = null
                                        },
                                        modifier = Modifier.height(34.dp).testTag("remove_lyrics_button")
                                    ) {
                                        Text("Remove Lyrics", color = Color(0xFFEF4444), fontSize = 11.5.sp)
                                    }
                                } else if (removeLyrics) {
                                    TextButton(
                                        onClick = {
                                            removeLyrics = false
                                            lyricsText = originalLoadedText ?: ""
                                        },
                                        modifier = Modifier.height(34.dp)
                                    ) {
                                        Text("Undo", color = Color(0xFF38BDF8), fontSize = 11.5.sp)
                                    }
                                }
                            }
                        } else {
                            // Synced LRC preview view
                            if (parseResult.isSynced && parseResult.lrcLines.isNotEmpty()) {
                                Text("Synchronized Lyrics Timeline:", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 240.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.Black.copy(alpha = 0.35f))
                                        .padding(8.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    parseResult.lrcLines.forEach { line ->
                                        val mins = line.timestampMs / 60000
                                        val secs = (line.timestampMs % 60000) / 1000
                                        val ms = (line.timestampMs % 1000) / 10
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = String.format("%02d:%02d.%02d", mins, secs, ms),
                                                color = Color(0xFF10B981),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = line.text,
                                                color = Color.White,
                                                fontSize = 11.5.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            } else if (lyricsText.isNotBlank()) {
                                Text("Plain Text Lyrics Preview:", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 240.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.Black.copy(alpha = 0.35f))
                                        .padding(10.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    Text(lyricsText, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, lineHeight = 18.sp)
                                }
                            } else {
                                Text("No lyrics to preview.", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                val hasChanges = removeLyrics || (lyricsText.isNotBlank() && lyricsText != originalLoadedText) || newLyricsUri != null
                Button(
                    onClick = {
                        isSaving = true
                        viewModel.updateSongLyrics(song, newLyricsUri, lyricsText.takeIf { it.isNotBlank() }, removeLyrics) { success, msg ->
                            isSaving = false
                            if (success) {
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                songToEditLyrics = null
                            } else {
                                Toast.makeText(context, "Error: $msg", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    enabled = hasChanges && !isSaving,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                    modifier = Modifier.testTag("save_lyrics_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Saving...", color = Color.Black, fontSize = 12.sp)
                    } else {
                        Text("Save Lyrics", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!isSaving) songToEditLyrics = null }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            }
        )
    }

    // Edit Song Media & Metadata Dialog
    if (songToEdit != null) {
        val editingSong = songToEdit!!
        var editTitle by remember { mutableStateOf(editingSong.title) }
        var editArtist by remember { mutableStateOf(editingSong.artist) }
        var editArtistId by remember { mutableStateOf(editingSong.artistId) }
        var showArtistDropdown by remember { mutableStateOf(false) }
        var editAlbum by remember { mutableStateOf(editingSong.album) }
        var editGenre by remember { mutableStateOf(editingSong.genre) }
        var editDescription by remember { mutableStateOf(editingSong.description ?: "") }
        var editPublished by remember { mutableStateOf(editingSong.isPublished) }

        // Media management states
        var newCoverUri by remember { mutableStateOf<Uri?>(null) }
        var removeCover by remember { mutableStateOf(false) }
        var newLyricsUri by remember { mutableStateOf<Uri?>(null) }
        var newLyricsFileName by remember { mutableStateOf<String?>(null) }
        var lyricsText by remember { mutableStateOf("") }
        var removeLyrics by remember { mutableStateOf(false) }
        var isSaving by remember { mutableStateOf(false) }

        val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                newCoverUri = uri
                removeCover = false
            }
        }

        val lyricsPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                newLyricsUri = uri
                newLyricsFileName = com.example.data.AdminMediaHelper.getFileName(context, uri) ?: "lyrics.lrc"
                removeLyrics = false
                try {
                    lyricsText = com.example.data.AdminMediaHelper.previewLyricsSnippet(context, uri) ?: ""
                } catch (_: Throwable) {}
            }
        }

        // Find linked artist if available
        val linkedArtist = remember(editArtistId, editArtist, adminArtists) {
            adminArtists.find { it.id == editArtistId }
                ?: adminArtists.find { it.name.equals(editArtist.trim(), ignoreCase = true) }
        }

        AlertDialog(
            onDismissRequest = { if (!isSaving) songToEdit = null },
            containerColor = Color(0xFF13172B),
            title = {
                Text("Edit Song Media & Metadata", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // --- Cover Art Section ---
                    Text("Cover Artwork", color = Color(0xFF38BDF8), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.4f)),
                            contentAlignment = Alignment.Center
                        ) {
                            val displayCover = when {
                                removeCover -> null
                                newCoverUri != null -> newCoverUri
                                else -> {
                                    val url = com.example.data.AudioSourceResolver.resolveArtworkUri(editingSong) ?: editingSong.artworkUri ?: editingSong.coverUrl
                                    if (!url.isNullOrBlank() && !url.equals("null", ignoreCase = true)) {
                                        com.example.data.AudioSourceResolver.sanitizeArtworkUrl(url)
                                    } else null
                                }
                            }
                            if (displayCover != null) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context).data(displayCover).crossfade(true).build(),
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(Icons.Default.Image, contentDescription = null, tint = Color.White.copy(alpha = 0.4f), modifier = Modifier.size(24.dp))
                            }
                        }

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { coverPicker.launch("image/*") },
                                modifier = Modifier.height(34.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                            ) {
                                Text(if (newCoverUri != null || (!removeCover && !editingSong.coverUrl.isNullOrBlank())) "Replace Cover" else "Add Cover", fontSize = 11.5.sp)
                            }
                            val hasExistingOrNewCover = (!removeCover && (newCoverUri != null || !editingSong.coverUrl.isNullOrBlank()))
                            if (hasExistingOrNewCover) {
                                TextButton(
                                    onClick = {
                                        removeCover = true
                                        newCoverUri = null
                                    },
                                    modifier = Modifier.height(28.dp),
                                    contentPadding = PaddingValues(4.dp)
                                ) {
                                    Text("Remove Cover", color = Color(0xFFEF4444), fontSize = 11.sp)
                                }
                            } else if (removeCover) {
                                TextButton(
                                    onClick = { removeCover = false },
                                    modifier = Modifier.height(28.dp),
                                    contentPadding = PaddingValues(4.dp)
                                ) {
                                    Text("Undo Remove", color = Color(0xFF38BDF8), fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f), thickness = 1.dp)

                    // --- Lyrics Section ---
                    Text("Song Lyrics (.lrc / Text)", color = Color(0xFF38BDF8), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    val hasLyrics = !removeLyrics && (!editingSong.lyricsUrl.isNullOrBlank() || !editingSong.lyricsLrcUrl.isNullOrBlank() || newLyricsUri != null || lyricsText.isNotBlank())
                    Text(
                        text = when {
                            removeLyrics -> "Lyrics will be removed"
                            newLyricsUri != null -> "Selected file: $newLyricsFileName"
                            lyricsText.isNotBlank() -> "Pasted lyrics text ready"
                            !editingSong.lyricsUrl.isNullOrBlank() -> "Current lyrics attached in Supabase"
                            else -> "No lyrics attached"
                        },
                        color = if (hasLyrics) Color(0xFF34D399) else Color.White.copy(alpha = 0.5f),
                        fontSize = 11.5.sp
                    )

                    OutlinedTextField(
                        value = lyricsText,
                        onValueChange = { lyricsText = it; removeLyrics = false },
                        label = { Text("Paste lyrics text or `.lrc` content") },
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { lyricsPicker.launch("*/*") },
                            modifier = Modifier.height(34.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pick .lrc / .txt File", fontSize = 11.5.sp)
                        }
                        if (hasLyrics) {
                            TextButton(
                                onClick = {
                                    removeLyrics = true
                                    newLyricsUri = null
                                    lyricsText = ""
                                },
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text("Remove Lyrics", color = Color(0xFFEF4444), fontSize = 11.5.sp)
                            }
                        } else if (removeLyrics) {
                            TextButton(
                                onClick = { removeLyrics = false },
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text("Undo Remove", color = Color(0xFF38BDF8), fontSize = 11.5.sp)
                            }
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f), thickness = 1.dp)

                    // --- Metadata Fields ---
                    Text("Metadata", color = Color(0xFF38BDF8), fontSize = 13.sp, fontWeight = FontWeight.Bold)

                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Title") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    // --- Artist Field with Dropdown / Linkage ---
                    Column(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = editArtist,
                            onValueChange = { input ->
                                editArtist = input
                                val match = adminArtists.find { it.name.equals(input.trim(), ignoreCase = true) }
                                editArtistId = match?.id
                            },
                            label = { Text("Artist") },
                            trailingIcon = {
                                IconButton(onClick = { showArtistDropdown = !showArtistDropdown }) {
                                    Icon(
                                        imageVector = if (showArtistDropdown) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                                        contentDescription = "Select Artist",
                                        tint = Color(0xFF38BDF8)
                                    )
                                }
                            },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Dropdown of existing artists
                        DropdownMenu(
                            expanded = showArtistDropdown,
                            onDismissRequest = { showArtistDropdown = false },
                            modifier = Modifier
                                .background(Color(0xFF1E293B))
                                .heightIn(max = 240.dp)
                        ) {
                            if (adminArtists.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("No registered artists found", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp) },
                                    onClick = { showArtistDropdown = false }
                                )
                            } else {
                                adminArtists.forEach { artist ->
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                if (artist.isFeatured) {
                                                    Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(14.dp))
                                                }
                                                Text(artist.name, color = Color.White, fontSize = 13.sp)
                                            }
                                        },
                                        onClick = {
                                            editArtist = artist.name
                                            editArtistId = artist.id
                                            showArtistDropdown = false
                                        }
                                    )
                                }
                            }
                        }

                        // Linkage indicator badge
                        if (linkedArtist != null) {
                            Text(
                                text = "✓ Linked to Artist Profile (${linkedArtist.name})",
                                color = Color(0xFF34D399),
                                fontSize = 11.sp,
                                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                            )
                        } else if (editArtist.isNotBlank()) {
                            Text(
                                text = "Standard artist text. (Tap dropdown arrow to link to registered artist)",
                                color = Color.White.copy(alpha = 0.5f),
                                fontSize = 11.sp,
                                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = editAlbum,
                        onValueChange = { editAlbum = it },
                        label = { Text("Album") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editGenre,
                        onValueChange = { editGenre = it },
                        label = { Text("Genre") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editDescription,
                        onValueChange = { editDescription = it },
                        label = { Text("Description") },
                        maxLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    ) {
                        Text("Published Live", color = Color.White, fontSize = 14.sp)
                        Switch(
                            checked = editPublished,
                            onCheckedChange = { editPublished = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF10B981),
                                checkedTrackColor = Color(0xFF10B981).copy(alpha = 0.4f)
                            )
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        isSaving = true
                        viewModel.updateAdminSongMediaAndMetadata(
                            songId = editingSong.id,
                            title = editTitle,
                            artist = editArtist,
                            album = editAlbum,
                            genre = editGenre,
                            description = editDescription,
                            isPublished = editPublished,
                            artistId = editArtistId ?: linkedArtist?.id,
                            newCoverUri = newCoverUri,
                            removeCover = removeCover,
                            newLyricsUri = newLyricsUri,
                            lyricsText = lyricsText.takeIf { it.isNotBlank() },
                            removeLyrics = removeLyrics
                        ) { success, msg ->
                            isSaving = false
                            if (success) {
                                Toast.makeText(context, "Song updated successfully", Toast.LENGTH_SHORT).show()
                                songToEdit = null
                            } else {
                                Toast.makeText(context, "Update failed: $msg", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8))
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Save Changes", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { songToEdit = null }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            }
        )
    }

    // Delete Confirmation Dialog
    if (songToDelete != null) {
        val song = songToDelete!!
        var isDeleting by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!isDeleting) songToDelete = null },
            containerColor = Color(0xFF13172B),
            title = {
                Text("Delete Song?", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    Text(
                        text = "Are you sure you want to permanently delete \"${song.title}\" by ${song.artist}?",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.5.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { deleteStorageFiles = !deleteStorageFiles }
                    ) {
                        Checkbox(
                            checked = deleteStorageFiles,
                            onCheckedChange = { deleteStorageFiles = it },
                            colors = CheckboxDefaults.colors(checkedColor = Color(0xFFEF4444))
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Also delete files from Storage (music, covers, lyrics)",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        isDeleting = true
                        viewModel.deleteAdminSong(song, deleteStorageFiles = deleteStorageFiles) { success, msg ->
                            isDeleting = false
                            if (success) {
                                Toast.makeText(context, "Song deleted", Toast.LENGTH_SHORT).show()
                                songToDelete = null
                            } else {
                                Toast.makeText(context, "Delete failed: $msg", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { songToDelete = null }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            }
        )
    }

    // Bulk Delete Confirmation Dialog
    if (showBulkDeleteDialog) {
        AlertDialog(
            onDismissRequest = { if (!isBulkDeleting) showBulkDeleteDialog = false },
            containerColor = Color(0xFF13172B),
            title = {
                Text("Delete Selected Songs?", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    Text(
                        text = "Are you sure you want to permanently delete ${selectedSongIds.size} selected song(s)?",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.5.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { bulkDeleteStorageFiles = !bulkDeleteStorageFiles }
                    ) {
                        Checkbox(
                            checked = bulkDeleteStorageFiles,
                            onCheckedChange = { bulkDeleteStorageFiles = it },
                            colors = CheckboxDefaults.colors(checkedColor = Color(0xFFEF4444))
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Also delete files from Storage (music, covers, lyrics)",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        isBulkDeleting = true
                        val songsToDelete = filteredSongs.filter { selectedSongIds.contains(it.id) }
                        viewModel.deleteMultipleAdminSongs(songsToDelete, deleteStorageFiles = bulkDeleteStorageFiles) { success, msg ->
                            isBulkDeleting = false
                            showBulkDeleteDialog = false
                            selectedSongIds = emptySet()
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    if (isBulkDeleting) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Delete All (${selectedSongIds.size})", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteDialog = false }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Search & Refresh Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search songs, artists, genres...", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFF38BDF8),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("search_admin_songs_input"),
                shape = RoundedCornerShape(14.dp)
            )

            IconButton(
                onClick = { viewModel.loadAdminSongs() },
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .testTag("refresh_admin_songs_button")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = Color(0xFF38BDF8), modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Songs count & Bulk Selection Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Total Supabase Tracks: ${filteredSongs.size}",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 11.5.sp,
                modifier = Modifier.padding(start = 4.dp)
            )

            if (filteredSongs.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            if (selectedSongIds.size == filteredSongs.size) {
                                selectedSongIds = emptySet()
                            } else {
                                selectedSongIds = filteredSongs.map { it.id }.toSet()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (selectedSongIds.size == filteredSongs.size && filteredSongs.isNotEmpty()) "Deselect All" else "Select All",
                            color = Color(0xFF38BDF8),
                            fontSize = 11.5.sp
                        )
                    }

                    if (selectedSongIds.isNotEmpty()) {
                        Button(
                            onClick = { showBulkDeleteDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("Delete (${selectedSongIds.size})", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (filteredSongs.isEmpty() && !isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 40.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = Color.White.copy(alpha = 0.3f), modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("No songs found in Supabase", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onSwitchToUploadTab,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Upload First Track", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 90.dp)
            ) {
                items(filteredSongs, key = { it.id }) { song ->
                    val isSelected = selectedSongIds.contains(song.id)
                    AdminSongRow(
                        song = song,
                        isSelected = isSelected,
                        onSelectionChanged = { checked ->
                            selectedSongIds = if (checked) selectedSongIds + song.id else selectedSongIds - song.id
                        },
                        onPlayClick = {
                            viewModel.playOnlineSong(song, filteredSongs)
                            onSongSelected()
                        },
                        onTogglePublish = {
                            viewModel.togglePublishSong(song) { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onEditCoverClick = { songToEditCover = song },
                        onEditLyricsClick = { songToEditLyrics = song },
                        onEditClick = { songToEdit = song },
                        onDeleteClick = { songToDelete = song }
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminSongRow(
    song: Song,
    isSelected: Boolean,
    onSelectionChanged: (Boolean) -> Unit,
    onPlayClick: () -> Unit,
    onTogglePublish: () -> Unit,
    onEditCoverClick: () -> Unit,
    onEditLyricsClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val context = LocalContext.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 16.dp, borderWidth = 0.5.dp, alpha = 0.06f)
            .clickable { onSelectionChanged(!isSelected) }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = isSelected,
            onCheckedChange = onSelectionChanged,
            colors = CheckboxDefaults.colors(checkedColor = Color(0xFF38BDF8)),
            modifier = Modifier.size(24.dp)
        )

        Spacer(modifier = Modifier.width(6.dp))

        // Thumbnail artwork
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.3f)),
            contentAlignment = Alignment.Center
        ) {
            val artUrl = remember(song) {
                val res = com.example.data.AudioSourceResolver.resolveArtworkUri(song) ?: song.artworkUri ?: song.coverUrl
                if (!res.isNullOrBlank() && !res.equals("null", ignoreCase = true)) {
                    com.example.data.AudioSourceResolver.sanitizeArtworkUrl(res)
                } else null
            }
            var hasArtError by remember(artUrl) { mutableStateOf(false) }

            if (!artUrl.isNullOrBlank() && !hasArtError) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(artUrl)
                        .crossfade(true)
                        .listener(onError = { _, _ -> hasArtError = true })
                        .build(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Text(
                    text = song.title.take(1).uppercase(),
                    color = Color.White.copy(alpha = 0.7f),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        // Title and artist
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = song.title,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(6.dp))
                // Published badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (song.isPublished) Color(0xFF10B981).copy(alpha = 0.2f) else Color(0xFFF59E0B).copy(alpha = 0.2f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = if (song.isPublished) "Live" else "Draft",
                        color = if (song.isPublished) Color(0xFF10B981) else Color(0xFFF59E0B),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = "${song.artist} • ${song.genre}",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Action Buttons
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            // Play preview in existing ExoPlayer
            IconButton(onClick = onPlayClick, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color(0xFF38BDF8), modifier = Modifier.size(20.dp))
            }

            // Toggle publish
            IconButton(onClick = onTogglePublish, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (song.isPublished) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = "Toggle Visibility",
                    tint = if (song.isPublished) Color(0xFF10B981) else Color.White.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }

            // Edit Cover
            IconButton(
                onClick = onEditCoverClick,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("edit_cover_btn_${song.id}")
            ) {
                Icon(Icons.Default.Image, contentDescription = "Edit Cover", tint = Color(0xFFC084FC), modifier = Modifier.size(17.dp))
            }

            // Edit Lyrics
            IconButton(
                onClick = onEditLyricsClick,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("edit_lyrics_btn_${song.id}")
            ) {
                Icon(Icons.Default.Subtitles, contentDescription = "Edit Lyrics", tint = Color(0xFFF59E0B), modifier = Modifier.size(17.dp))
            }

            // Edit
            IconButton(onClick = onEditClick, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Edit, contentDescription = "Edit", tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(17.dp))
            }

            // Delete
            IconButton(onClick = onDeleteClick, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFEF4444).copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
            }
        }
    }
}
