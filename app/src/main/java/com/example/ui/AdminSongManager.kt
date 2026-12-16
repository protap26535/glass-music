package com.example.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.AdminMediaHelper
import com.example.data.AudioSourceResolver
import com.example.data.Song
import com.example.util.LrcParser
import java.util.Locale

@Composable
fun AdminSongManager(
    viewModel: MusicViewModel,
    songs: List<Song>,
    isLoading: Boolean,
    onSongSelected: () -> Unit,
    onSwitchToUploadTab: () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 110.dp
) {
    val context = LocalContext.current
    val adminArtists by viewModel.adminArtists.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("all") } // "all", "live", "draft"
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

    val liveCount = remember(songs) { songs.count { it.isPublished } }
    val draftCount = remember(songs) { songs.count { !it.isPublished } }

    val filteredSongs = remember(songs, searchQuery, statusFilter) {
        val statusFiltered = when (statusFilter) {
            "live" -> songs.filter { it.isPublished }
            "draft" -> songs.filter { !it.isPublished }
            else -> songs
        }
        if (searchQuery.isBlank()) statusFiltered
        else {
            val q = searchQuery.trim().lowercase()
            statusFiltered.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q) ||
                    it.genre.lowercase().contains(q)
            }
        }
    }

    LaunchedEffect(songs) {
        val currentIds = songs.map { it.id }.toSet()
        selectedSongIds = selectedSongIds.intersect(currentIds)
    }

    // --- Dedicated Post-Upload Song Cover Editor Dialog ---
    if (songToEditCover != null) {
        val song = songToEditCover!!
        var newCoverUri by remember(song.id) { mutableStateOf<Uri?>(null) }
        var removeCover by remember(song.id) { mutableStateOf(false) }
        var isSaving by remember(song.id) { mutableStateOf(false) }

        val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                newCoverUri = uri
                removeCover = false
            }
        }

        val originalArtworkUrl = remember(song) {
            val res = AudioSourceResolver.resolveArtworkUri(song) ?: song.artworkUri ?: song.coverUrl
            if (!res.isNullOrBlank() && !res.equals("null", ignoreCase = true)) {
                AudioSourceResolver.sanitizeArtworkUrl(res)
            } else null
        }

        AlertDialog(
            onDismissRequest = { if (!isSaving) songToEditCover = null },
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Edit Song Cover", color = AdminPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${song.title} · ${song.artist}",
                        color = AdminPalette.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(160.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(AdminPalette.InsetSurface)
                            .border(0.75.dp, AdminPalette.BorderMedium, RoundedCornerShape(16.dp))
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
                                        .background(AdminPalette.AccentLavenderSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = song.title.take(1).uppercase(),
                                        color = AdminPalette.AccentLavender,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (removeCover) "Cover Removed\n(Fallback used)" else "No Cover Attached",
                                    color = AdminPalette.TextSecondary,
                                    fontSize = 11.5.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    val statusText = when {
                        removeCover -> "Cover artwork will be removed on save"
                        newCoverUri != null -> "New image selected (preview above)"
                        !originalArtworkUrl.isNullOrBlank() -> "Current cover image attached"
                        else -> "No cover currently assigned"
                    }
                    val statusColor = when {
                        removeCover -> AdminPalette.AccentDanger
                        newCoverUri != null -> AdminPalette.AccentSuccess
                        !originalArtworkUrl.isNullOrBlank() -> AdminPalette.AccentPrimary
                        else -> AdminPalette.TextSecondary
                    }
                    Text(text = statusText, color = statusColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { coverPicker.launch("image/*") },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AdminPalette.AccentLavender,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(11.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .testTag("pick_cover_button")
                        ) {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (newCoverUri != null || !originalArtworkUrl.isNullOrBlank()) "Replace Image" else "Upload Cover",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (!removeCover && (!originalArtworkUrl.isNullOrBlank() || newCoverUri != null)) {
                            OutlinedButton(
                                onClick = {
                                    removeCover = true
                                    newCoverUri = null
                                },
                                shape = RoundedCornerShape(11.dp),
                                modifier = Modifier
                                    .height(40.dp)
                                    .testTag("remove_cover_button"),
                                border = BorderStroke(0.75.dp, AdminPalette.AccentDanger.copy(alpha = 0.55f))
                            ) {
                                Text("Remove", color = AdminPalette.AccentDanger, fontSize = 12.sp)
                            }
                        } else if (removeCover) {
                            TextButton(
                                onClick = { removeCover = false },
                                modifier = Modifier.height(40.dp)
                            ) {
                                Text("Undo", color = AdminPalette.AccentPrimary, fontSize = 12.sp)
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
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentPrimary,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier.testTag("save_cover_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Saving...", fontSize = 12.sp)
                    } else {
                        Text("Save Cover", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!isSaving) songToEditCover = null }) {
                    Text("Cancel", color = AdminPalette.TextSecondary)
                }
            }
        )
    }

    // --- Dedicated Post-Upload Song Lyrics Editor Dialog ---
    if (songToEditLyrics != null) {
        val song = songToEditLyrics!!
        var lyricsText by remember(song.id) { mutableStateOf("") }
        var originalLoadedText by remember(song.id) { mutableStateOf<String?>(null) }
        var isLoadingLyrics by remember(song.id) { mutableStateOf(true) }
        var newLyricsUri by remember(song.id) { mutableStateOf<Uri?>(null) }
        var newLyricsFileName by remember(song.id) { mutableStateOf<String?>(null) }
        var removeLyrics by remember(song.id) { mutableStateOf(false) }
        var isSaving by remember(song.id) { mutableStateOf(false) }
        var selectedSubTab by remember(song.id) { mutableIntStateOf(0) }

        val lyricsPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                newLyricsUri = uri
                newLyricsFileName = AdminMediaHelper.getFileName(context, uri) ?: "lyrics.lrc"
                removeLyrics = false
                try {
                    val fullText = AdminMediaHelper.openStreamSafely(context, uri)?.bufferedReader()?.use { it.readText() }
                    if (!fullText.isNullOrBlank()) {
                        lyricsText = fullText
                    }
                } catch (_: Throwable) {}
            }
        }

        LaunchedEffect(song) {
            isLoadingLyrics = true
            viewModel.fetchLyricsTextForEditor(song) { fetched ->
                lyricsText = fetched
                originalLoadedText = fetched
                isLoadingLyrics = false
            }
        }

        val parseResult = remember(lyricsText) { LrcParser.parse(lyricsText) }

        AlertDialog(
            onDismissRequest = { if (!isSaving) songToEditLyrics = null },
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Edit Song Lyrics", color = AdminPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${song.title} · ${song.artist}",
                        color = AdminPalette.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = AdminPalette.AccentWarning, strokeWidth = 2.dp)
                            Text("Loading current lyrics...", color = AdminPalette.TextSecondary, fontSize = 12.5.sp)
                        }
                    } else {
                        val badgeColor = when {
                            removeLyrics -> AdminPalette.AccentDanger
                            parseResult.isSynced -> AdminPalette.AccentSuccess
                            lyricsText.isNotBlank() -> AdminPalette.AccentPrimary
                            else -> AdminPalette.TextSecondary
                        }
                        val badgeText = when {
                            removeLyrics -> "Lyrics will be removed"
                            parseResult.isSynced -> "Synced LRC (${parseResult.lrcLines.size} lines)"
                            lyricsText.isNotBlank() -> "Plain Text (${lyricsText.lines().size} lines)"
                            else -> "No lyrics attached"
                        }
                        AdminStatusPill(label = badgeText, color = badgeColor)

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AdminFilterPill(
                                label = "Editor",
                                isSelected = selectedSubTab == 0,
                                selectedColor = AdminPalette.AccentWarning,
                                onClick = { selectedSubTab = 0 }
                            )
                            AdminFilterPill(
                                label = "Preview (${parseResult.lrcLines.size})",
                                isSelected = selectedSubTab == 1,
                                selectedColor = AdminPalette.AccentSuccess,
                                onClick = { selectedSubTab = 1 }
                            )
                        }

                        if (selectedSubTab == 0) {
                            OutlinedTextField(
                                value = lyricsText,
                                onValueChange = {
                                    lyricsText = it
                                    removeLyrics = false
                                },
                                label = { Text("Lyrics Content (Plain text or [mm:ss.xx] LRC)") },
                                placeholder = { Text("[00:12.30]First line...\n[00:16.50]Second line...") },
                                minLines = 6,
                                maxLines = 10,
                                shape = RoundedCornerShape(12.dp),
                                colors = adminOutlinedFieldColors(AdminPalette.AccentWarning),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("lyrics_editor_field")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { lyricsPicker.launch("*/*") },
                                    modifier = Modifier
                                        .height(36.dp)
                                        .testTag("pick_lyrics_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(0.75.dp, AdminPalette.BorderMedium),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Upload .lrc / .txt", fontSize = 11.5.sp, color = AdminPalette.TextPrimary)
                                }

                                if (!removeLyrics && (lyricsText.isNotBlank() || !originalLoadedText.isNullOrBlank())) {
                                    TextButton(
                                        onClick = {
                                            removeLyrics = true
                                            lyricsText = ""
                                            newLyricsUri = null
                                        },
                                        modifier = Modifier
                                            .height(36.dp)
                                            .testTag("remove_lyrics_button")
                                    ) {
                                        Text("Remove Lyrics", color = AdminPalette.AccentDanger, fontSize = 11.5.sp)
                                    }
                                } else if (removeLyrics) {
                                    TextButton(
                                        onClick = {
                                            removeLyrics = false
                                            lyricsText = originalLoadedText ?: ""
                                        },
                                        modifier = Modifier.height(36.dp)
                                    ) {
                                        Text("Undo", color = AdminPalette.AccentPrimary, fontSize = 11.5.sp)
                                    }
                                }
                            }
                        } else {
                            if (parseResult.isSynced && parseResult.lrcLines.isNotEmpty()) {
                                Text("Synchronized Timeline", color = AdminPalette.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 240.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(AdminPalette.InsetSurface)
                                        .border(0.75.dp, AdminPalette.BorderHairline, RoundedCornerShape(12.dp))
                                        .padding(10.dp)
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
                                                text = String.format(Locale.getDefault(), "%02d:%02d.%02d", mins, secs, ms),
                                                color = AdminPalette.AccentSuccess,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = line.text,
                                                color = AdminPalette.TextPrimary,
                                                fontSize = 12.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            } else if (lyricsText.isNotBlank()) {
                                Text("Plain Text Preview", color = AdminPalette.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 240.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(AdminPalette.InsetSurface)
                                        .border(0.75.dp, AdminPalette.BorderHairline, RoundedCornerShape(12.dp))
                                        .padding(12.dp)
                                        .verticalScroll(rememberScrollState())
                                ) {
                                    Text(lyricsText, color = AdminPalette.TextPrimary.copy(alpha = 0.88f), fontSize = 12.sp, lineHeight = 18.sp)
                                }
                            } else {
                                Text("No lyrics to preview.", color = AdminPalette.TextTertiary, fontSize = 12.sp)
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
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentWarning,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier.testTag("save_lyrics_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Saving...", fontSize = 12.sp)
                    } else {
                        Text("Save Lyrics", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!isSaving) songToEditLyrics = null }) {
                    Text("Cancel", color = AdminPalette.TextSecondary)
                }
            }
        )
    }

    // --- Full Edit Song Media & Metadata Dialog ---
    if (songToEdit != null) {
        val editingSong = songToEdit!!
        var editTitle by remember(editingSong.id) { mutableStateOf(editingSong.title) }
        var editArtist by remember(editingSong.id) { mutableStateOf(editingSong.artist) }
        var editArtistId by remember(editingSong.id) { mutableStateOf(editingSong.artistId) }
        var showArtistDropdown by remember(editingSong.id) { mutableStateOf(false) }
        var editAlbum by remember(editingSong.id) { mutableStateOf(editingSong.album) }
        var editGenre by remember(editingSong.id) { mutableStateOf(editingSong.genre) }
        var editDescription by remember(editingSong.id) { mutableStateOf(editingSong.description ?: "") }
        var editPublished by remember(editingSong.id) { mutableStateOf(editingSong.isPublished) }

        var newCoverUri by remember(editingSong.id) { mutableStateOf<Uri?>(null) }
        var removeCover by remember(editingSong.id) { mutableStateOf(false) }
        var newLyricsUri by remember(editingSong.id) { mutableStateOf<Uri?>(null) }
        var newLyricsFileName by remember(editingSong.id) { mutableStateOf<String?>(null) }
        var lyricsText by remember(editingSong.id) { mutableStateOf("") }
        var removeLyrics by remember(editingSong.id) { mutableStateOf(false) }
        var isSaving by remember(editingSong.id) { mutableStateOf(false) }

        val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                newCoverUri = uri
                removeCover = false
            }
        }

        val lyricsPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                newLyricsUri = uri
                newLyricsFileName = AdminMediaHelper.getFileName(context, uri) ?: "lyrics.lrc"
                removeLyrics = false
                try {
                    lyricsText = AdminMediaHelper.previewLyricsSnippet(context, uri) ?: ""
                } catch (_: Throwable) {}
            }
        }

        val linkedArtist = remember(editArtistId, editArtist, adminArtists) {
            adminArtists.find { it.id == editArtistId }
                ?: adminArtists.find { it.name.equals(editArtist.trim(), ignoreCase = true) }
        }

        AlertDialog(
            onDismissRequest = { if (!isSaving) songToEdit = null },
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text("Edit Track & Metadata", color = AdminPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Cover Artwork", color = AdminPalette.AccentPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(AdminPalette.InsetSurface)
                                .border(0.75.dp, AdminPalette.BorderHairline, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            val displayCover = when {
                                removeCover -> null
                                newCoverUri != null -> newCoverUri
                                else -> {
                                    val url = AudioSourceResolver.resolveArtworkUri(editingSong) ?: editingSong.artworkUri ?: editingSong.coverUrl
                                    if (!url.isNullOrBlank() && !url.equals("null", ignoreCase = true)) {
                                        AudioSourceResolver.sanitizeArtworkUrl(url)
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
                                Icon(Icons.Default.Image, contentDescription = null, tint = AdminPalette.TextTertiary, modifier = Modifier.size(24.dp))
                            }
                        }

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(
                                onClick = { coverPicker.launch("image/*") },
                                modifier = Modifier.height(36.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.75.dp, AdminPalette.BorderMedium),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (newCoverUri != null || (!removeCover && !editingSong.coverUrl.isNullOrBlank())) "Replace Cover" else "Add Cover",
                                    fontSize = 12.sp,
                                    color = AdminPalette.TextPrimary
                                )
                            }
                            val hasExistingOrNewCover = (!removeCover && (newCoverUri != null || !editingSong.coverUrl.isNullOrBlank()))
                            if (hasExistingOrNewCover) {
                                TextButton(
                                    onClick = {
                                        removeCover = true
                                        newCoverUri = null
                                    },
                                    modifier = Modifier.height(28.dp),
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text("Remove Cover", color = AdminPalette.AccentDanger, fontSize = 11.5.sp)
                                }
                            } else if (removeCover) {
                                TextButton(
                                    onClick = { removeCover = false },
                                    modifier = Modifier.height(28.dp),
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text("Undo Remove", color = AdminPalette.AccentPrimary, fontSize = 11.5.sp)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = AdminPalette.BorderHairline, thickness = 0.75.dp)

                    Text("Song Lyrics (.lrc / Text)", color = AdminPalette.AccentPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    val hasLyrics = !removeLyrics && (!editingSong.lyricsUrl.isNullOrBlank() || !editingSong.lyricsLrcUrl.isNullOrBlank() || newLyricsUri != null || lyricsText.isNotBlank())
                    Text(
                        text = when {
                            removeLyrics -> "Lyrics will be removed"
                            newLyricsUri != null -> "Selected file: $newLyricsFileName"
                            lyricsText.isNotBlank() -> "Pasted lyrics text ready"
                            !editingSong.lyricsUrl.isNullOrBlank() -> "Current lyrics attached"
                            else -> "No lyrics attached"
                        },
                        color = if (hasLyrics) AdminPalette.AccentSuccess else AdminPalette.TextSecondary,
                        fontSize = 11.5.sp
                    )

                    OutlinedTextField(
                        value = lyricsText,
                        onValueChange = { lyricsText = it; removeLyrics = false },
                        label = { Text("Paste lyrics text or `.lrc` content") },
                        maxLines = 4,
                        shape = RoundedCornerShape(12.dp),
                        colors = adminOutlinedFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { lyricsPicker.launch("*/*") },
                            modifier = Modifier.height(36.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.75.dp, AdminPalette.BorderMedium),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(14.dp), tint = AdminPalette.TextPrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick .lrc / .txt", fontSize = 11.5.sp, color = AdminPalette.TextPrimary)
                        }
                        if (hasLyrics) {
                            TextButton(
                                onClick = {
                                    removeLyrics = true
                                    newLyricsUri = null
                                    lyricsText = ""
                                },
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text("Remove", color = AdminPalette.AccentDanger, fontSize = 11.5.sp)
                            }
                        } else if (removeLyrics) {
                            TextButton(
                                onClick = { removeLyrics = false },
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text("Undo", color = AdminPalette.AccentPrimary, fontSize = 11.5.sp)
                            }
                        }
                    }

                    HorizontalDivider(color = AdminPalette.BorderHairline, thickness = 0.75.dp)

                    Text("Metadata", color = AdminPalette.AccentPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)

                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Title") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = adminOutlinedFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )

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
                                        tint = AdminPalette.AccentPrimary
                                    )
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = adminOutlinedFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )

                        DropdownMenu(
                            expanded = showArtistDropdown,
                            onDismissRequest = { showArtistDropdown = false },
                            modifier = Modifier
                                .background(AdminPalette.ElevatedSurface)
                                .heightIn(max = 240.dp)
                        ) {
                            if (adminArtists.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("No registered artists found", color = AdminPalette.TextSecondary, fontSize = 12.sp) },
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
                                                    Icon(Icons.Default.Star, contentDescription = null, tint = AdminPalette.AccentWarning, modifier = Modifier.size(14.dp))
                                                }
                                                Text(artist.name, color = AdminPalette.TextPrimary, fontSize = 13.sp)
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

                        if (linkedArtist != null) {
                            Text(
                                text = "Linked to Artist Profile (${linkedArtist.name})",
                                color = AdminPalette.AccentSuccess,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                            )
                        } else if (editArtist.isNotBlank()) {
                            Text(
                                text = "Plain artist text · Tap dropdown arrow to link an artist profile",
                                color = AdminPalette.TextTertiary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = editAlbum,
                        onValueChange = { editAlbum = it },
                        label = { Text("Album") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = adminOutlinedFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editGenre,
                        onValueChange = { editGenre = it },
                        label = { Text("Genre") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = adminOutlinedFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editDescription,
                        onValueChange = { editDescription = it },
                        label = { Text("Description") },
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        colors = adminOutlinedFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AdminPalette.SubtleSurface)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Column {
                            Text("Published Live", color = AdminPalette.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                            Text("Visible to listeners in Online Library", color = AdminPalette.TextSecondary, fontSize = 11.sp)
                        }
                        Switch(
                            checked = editPublished,
                            onCheckedChange = { editPublished = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = AdminPalette.AccentSuccess,
                                checkedTrackColor = AdminPalette.AccentSuccessSoft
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
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentPrimary,
                        contentColor = Color.Black
                    )
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Save Changes", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { songToEdit = null }) {
                    Text("Cancel", color = AdminPalette.TextSecondary)
                }
            }
        )
    }

    // --- Delete Confirmation Dialog ---
    if (songToDelete != null) {
        val song = songToDelete!!
        var isDeleting by remember(song.id) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!isDeleting) songToDelete = null },
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text("Delete Song?", color = AdminPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    Text(
                        text = "Are you sure you want to permanently delete \"${song.title}\" by ${song.artist}?",
                        color = AdminPalette.TextPrimary.copy(alpha = 0.88f),
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { deleteStorageFiles = !deleteStorageFiles }
                            .padding(vertical = 4.dp)
                    ) {
                        Checkbox(
                            checked = deleteStorageFiles,
                            onCheckedChange = { deleteStorageFiles = it },
                            colors = CheckboxDefaults.colors(checkedColor = AdminPalette.AccentDangerSolid)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Also delete files from Storage (music, covers, lyrics)",
                            color = AdminPalette.TextSecondary,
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
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentDangerSolid,
                        contentColor = Color.White
                    )
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Delete", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { songToDelete = null }) {
                    Text("Cancel", color = AdminPalette.TextSecondary)
                }
            }
        )
    }

    // --- Bulk Delete Confirmation Dialog ---
    if (showBulkDeleteDialog) {
        AlertDialog(
            onDismissRequest = { if (!isBulkDeleting) showBulkDeleteDialog = false },
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text("Delete Selected Songs?", color = AdminPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    Text(
                        text = "Are you sure you want to permanently delete ${selectedSongIds.size} selected song(s)?",
                        color = AdminPalette.TextPrimary.copy(alpha = 0.88f),
                        fontSize = 13.5.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { bulkDeleteStorageFiles = !bulkDeleteStorageFiles }
                            .padding(vertical = 4.dp)
                    ) {
                        Checkbox(
                            checked = bulkDeleteStorageFiles,
                            onCheckedChange = { bulkDeleteStorageFiles = it },
                            colors = CheckboxDefaults.colors(checkedColor = AdminPalette.AccentDangerSolid)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Also delete files from Storage (music, covers, lyrics)",
                            color = AdminPalette.TextSecondary,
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
                        viewModel.deleteMultipleAdminSongs(songsToDelete, deleteStorageFiles = bulkDeleteStorageFiles) { _, msg ->
                            isBulkDeleting = false
                            showBulkDeleteDialog = false
                            selectedSongIds = emptySet()
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentDangerSolid,
                        contentColor = Color.White
                    )
                ) {
                    if (isBulkDeleting) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Delete All (${selectedSongIds.size})", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteDialog = false }) {
                    Text("Cancel", color = AdminPalette.TextSecondary)
                }
            }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // --- Search & Refresh Row ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AdminSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search tracks, artists, genres...",
                modifier = Modifier
                    .weight(1f)
                    .testTag("search_admin_songs_input")
            )

            AdminRefreshButton(
                isLoading = isLoading,
                onClick = { viewModel.loadAdminSongs() },
                modifier = Modifier.testTag("refresh_admin_songs_button")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // --- Status Filter Pills & Bulk Selection Bar ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AdminFilterPill(
                label = "All (${songs.size})",
                isSelected = statusFilter == "all",
                onClick = { statusFilter = "all" }
            )
            AdminFilterPill(
                label = "Live ($liveCount)",
                isSelected = statusFilter == "live",
                selectedColor = AdminPalette.AccentSuccess,
                onClick = { statusFilter = "live" }
            )
            AdminFilterPill(
                label = "Draft ($draftCount)",
                isSelected = statusFilter == "draft",
                selectedColor = AdminPalette.AccentWarning,
                onClick = { statusFilter = "draft" }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Showing ${filteredSongs.size} track${if (filteredSongs.size == 1) "" else "s"}",
                color = AdminPalette.TextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 2.dp)
            )

            if (filteredSongs.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            selectedSongIds = if (selectedSongIds.size == filteredSongs.size) {
                                emptySet()
                            } else {
                                filteredSongs.map { it.id }.toSet()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (selectedSongIds.size == filteredSongs.size && filteredSongs.isNotEmpty()) "Deselect All" else "Select All",
                            color = AdminPalette.AccentPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    if (selectedSongIds.isNotEmpty()) {
                        Button(
                            onClick = { showBulkDeleteDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AdminPalette.AccentDangerSolid,
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("Delete (${selectedSongIds.size})", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (filteredSongs.isEmpty() && !isLoading) {
            AdminEmptyStateCard(
                icon = Icons.Default.LibraryMusic,
                title = if (songs.isEmpty()) "Catalog Is Empty" else "No Matching Tracks",
                subtitle = if (songs.isEmpty()) {
                    "Upload your first track to build the online catalog."
                } else {
                    "Try adjusting your search query or visibility filter."
                },
                actionLabel = if (songs.isEmpty()) "Upload First Track" else null,
                onAction = if (songs.isEmpty()) onSwitchToUploadTab else null
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = bottomPadding + 20.dp)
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                cornerRadius = 16.dp,
                borderWidth = 0.75.dp,
                alpha = if (isSelected) 0.11f else 0.06f,
                refractBackdrop = false
            )
            .clickable { onSelectionChanged(!isSelected) }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // --- Tier 1: Identity & Primary Play Action ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = onSelectionChanged,
                colors = CheckboxDefaults.colors(
                    checkedColor = AdminPalette.AccentPrimary,
                    checkmarkColor = Color.Black,
                    uncheckedColor = AdminPalette.TextTertiary
                ),
                modifier = Modifier.size(22.dp)
            )

            Spacer(modifier = Modifier.width(10.dp))

            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(AdminPalette.InsetSurface)
                    .border(0.75.dp, AdminPalette.BorderHairline, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                val artUrl = remember(song) {
                    val res = AudioSourceResolver.resolveArtworkUri(song) ?: song.artworkUri ?: song.coverUrl
                    if (!res.isNullOrBlank() && !res.equals("null", ignoreCase = true)) {
                        AudioSourceResolver.sanitizeArtworkUrl(res)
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
                        contentDescription = song.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Text(
                        text = song.title.take(1).uppercase(),
                        color = AdminPalette.TextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = song.title,
                        color = AdminPalette.TextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    AdminStatusPill(
                        label = if (song.isPublished) "Live" else "Draft",
                        color = if (song.isPublished) AdminPalette.AccentSuccess else AdminPalette.AccentWarning
                    )
                }
                Text(
                    text = "${song.artist} · ${song.genre.ifBlank { "Music" }}",
                    color = AdminPalette.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = onPlayClick,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(AdminPalette.AccentPrimarySoft)
                    .border(0.75.dp, AdminPalette.AccentPrimary.copy(alpha = 0.35f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play Track",
                    tint = AdminPalette.AccentPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        HorizontalDivider(color = AdminPalette.BorderHairline, thickness = 0.5.dp)

        // --- Tier 2: Spacious Quick Actions Bar ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SongQuickActionPill(
                icon = if (song.isPublished) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                label = if (song.isPublished) "Live" else "Hidden",
                tint = if (song.isPublished) AdminPalette.AccentSuccess else AdminPalette.TextSecondary,
                onClick = onTogglePublish,
                modifier = Modifier.weight(1f)
            )
            SongQuickActionPill(
                icon = Icons.Default.Image,
                label = "Cover",
                tint = AdminPalette.AccentLavender,
                onClick = onEditCoverClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("edit_cover_btn_${song.id}")
            )
            SongQuickActionPill(
                icon = Icons.Default.Subtitles,
                label = "Lyrics",
                tint = AdminPalette.AccentWarning,
                onClick = onEditLyricsClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("edit_lyrics_btn_${song.id}")
            )
            SongQuickActionPill(
                icon = Icons.Default.Edit,
                label = "Edit",
                tint = AdminPalette.TextPrimary,
                onClick = onEditClick,
                modifier = Modifier.weight(1f)
            )
            Surface(
                onClick = onDeleteClick,
                shape = RoundedCornerShape(9.dp),
                color = AdminPalette.AccentDangerSoft,
                border = BorderStroke(0.5.dp, AdminPalette.AccentDanger.copy(alpha = 0.25f)),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete Song",
                        tint = AdminPalette.AccentDanger,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SongQuickActionPill(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = AdminPalette.SubtleSurface,
        border = BorderStroke(0.5.dp, AdminPalette.BorderHairline),
        modifier = modifier.height(34.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                color = AdminPalette.TextPrimary.copy(alpha = 0.85f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
