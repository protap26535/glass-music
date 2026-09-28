package com.example.ui

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.BulkItemStatus
import com.example.data.BulkTrackItem
import com.example.data.BulkUploadEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun BulkUploadScreen(
    viewModel: MusicViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val repository = viewModel.onlineRepository

    var selectedFolderUri by remember { mutableStateOf<Uri?>(null) }
    var scannedTracks by remember { mutableStateOf<List<BulkTrackItem>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }
    var scanProgressText by remember { mutableStateOf("Scanning...") }
    var isUploading by remember { mutableStateOf(false) }
    var currentUploadIndex by remember { mutableIntStateOf(0) }
    var activeUploadJob by remember { mutableStateOf<Job?>(null) }

    // Audio preview player for listening before upload
    val previewPlayer = remember { MediaPlayer() }
    var previewingTrackId by remember { mutableStateOf<String?>(null) }
    var isPreviewPlaying by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            try {
                previewPlayer.stop()
                previewPlayer.release()
            } catch (t: Throwable) {}
        }
    }

    fun toggleAudioPreview(track: BulkTrackItem) {
        try {
            if (previewingTrackId == track.id && isPreviewPlaying) {
                previewPlayer.stop()
                previewPlayer.reset()
                previewingTrackId = null
                isPreviewPlaying = false
            } else {
                previewPlayer.reset()
                previewPlayer.setDataSource(context, track.audioUri)
                previewPlayer.prepare()
                previewPlayer.start()
                previewingTrackId = track.id
                isPreviewPlaying = true
                previewPlayer.setOnCompletionListener {
                    previewingTrackId = null
                    isPreviewPlaying = false
                }
            }
        } catch (t: Throwable) {
            Toast.makeText(context, "Cannot preview audio: ${t.message}", Toast.LENGTH_SHORT).show()
            previewingTrackId = null
            isPreviewPlaying = false
        }
    }

    // Dialog for editing an individual track before upload
    var editingTrackIndex by remember { mutableStateOf<Int?>(null) }

    // Folder Picker via Storage Access Framework
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                // Persist read permission across sessions
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
            } catch (t: Throwable) {
                // Ignore if not supported on the provider
            }
            selectedFolderUri = uri
            isScanning = true
            scanProgressText = "Scanning directory..."
            coroutineScope.launch {
                try {
                    val tracks = BulkUploadEngine.scanDirectoryForTracks(context, uri, repository) { _, statusText ->
                        scanProgressText = statusText
                    }
                    scannedTracks = tracks
                    Toast.makeText(context, "Scanned ${tracks.size} audio tracks", Toast.LENGTH_SHORT).show()
                } catch (t: Throwable) {
                    Toast.makeText(context, "Scan failed: ${t.message}", Toast.LENGTH_LONG).show()
                } finally {
                    isScanning = false
                }
            }
        }
    }

    val selectedCount = scannedTracks.count { it.isSelected }
    val completedCount = scannedTracks.count { it.status == BulkItemStatus.COMPLETED }
    val failedCount = scannedTracks.count { it.status == BulkItemStatus.FAILED }
    val duplicatesCount = scannedTracks.count { it.isDuplicate }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 140.dp)
    ) {
        // --- Header Card ---
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.12f)
                    .padding(16.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF38BDF8), Color(0xFF6366F1))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.DriveFolderUpload,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Bulk Folder Music Upload",
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Batch scan audio, auto-match covers & lyrics, upload to Supabase",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 12.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Select Folder Button
                    Button(
                        onClick = {
                            if (!isUploading) {
                                folderPickerLauncher.launch(null)
                            }
                        },
                        enabled = !isUploading && !isScanning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("bulk_select_folder_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF38BDF8),
                            contentColor = Color.Black
                        )
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(scanProgressText, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (scannedTracks.isEmpty()) "Select Music Folder" else "Choose Different Folder",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }

        // --- Summary & Action Controls (if tracks found) ---
        if (scannedTracks.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(cornerRadius = 16.dp, borderWidth = 0.75.dp, alpha = 0.08f)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "${scannedTracks.size} Tracks Found",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "$selectedCount selected • $completedCount completed" + if (duplicatesCount > 0) " • $duplicatesCount duplicates" else "",
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 11.5.sp
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(
                            onClick = {
                                val allSelected = scannedTracks.all { it.isSelected }
                                scannedTracks = scannedTracks.map { it.copy(isSelected = !allSelected) }
                            },
                            enabled = !isUploading
                        ) {
                            Text(
                                text = if (scannedTracks.all { it.isSelected }) "Deselect" else "Select All",
                                color = Color(0xFF38BDF8),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // --- Overall Upload Progress Bar (when active or finished) ---
            if (isUploading || completedCount > 0) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(cornerRadius = 16.dp, borderWidth = 0.75.dp, alpha = 0.12f)
                            .padding(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isUploading) "Uploading Track ${currentUploadIndex + 1} of $selectedCount" else "Upload Complete!",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "$completedCount / $selectedCount",
                                    color = Color(0xFF34D399),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }

                            val progressFraction = if (selectedCount > 0) completedCount.toFloat() / selectedCount.toFloat() else 0f
                            LinearProgressIndicator(
                                progress = { progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = Color(0xFF34D399),
                                trackColor = Color.White.copy(alpha = 0.1f),
                            )

                            if (isUploading) {
                                Button(
                                    onClick = {
                                        activeUploadJob?.cancel()
                                        isUploading = false
                                        Toast.makeText(context, "Bulk upload paused", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.fillMaxWidth().height(36.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444).copy(alpha = 0.2f), contentColor = Color(0xFFEF4444))
                                ) {
                                    Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Cancel Bulk Upload", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // --- Primary Upload Action Buttons ---
            if (!isUploading) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val itemsToUpload = scannedTracks.filter { it.isSelected && it.status != BulkItemStatus.COMPLETED }
                                if (itemsToUpload.isEmpty()) {
                                    Toast.makeText(context, "No uncompleted tracks selected for upload", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }

                                try {
                                    if (isPreviewPlaying) {
                                        previewPlayer.stop()
                                        previewPlayer.reset()
                                        previewingTrackId = null
                                        isPreviewPlaying = false
                                    }
                                } catch (t: Throwable) {}

                                isUploading = true
                                activeUploadJob = coroutineScope.launch {
                                    for ((idx, item) in scannedTracks.withIndex()) {
                                        if (!item.isSelected || item.status == BulkItemStatus.COMPLETED) continue
                                        currentUploadIndex = idx

                                        val res = BulkUploadEngine.uploadTrack(context, item, repository) { status, msg ->
                                            scannedTracks = scannedTracks.toMutableList().also { list ->
                                                val updated = list[idx].copy(status = status, progressMessage = msg)
                                                list[idx] = updated
                                            }
                                        }

                                        if (res.isSuccess) {
                                            scannedTracks = scannedTracks.toMutableList().also { list ->
                                                list[idx] = list[idx].copy(
                                                    status = BulkItemStatus.COMPLETED,
                                                    uploadedSongId = res.getOrNull(),
                                                    progressMessage = "Uploaded successfully!"
                                                )
                                            }
                                        } else {
                                            scannedTracks = scannedTracks.toMutableList().also { list ->
                                                list[idx] = list[idx].copy(
                                                    status = BulkItemStatus.FAILED,
                                                    errorMessage = res.exceptionOrNull()?.message
                                                )
                                            }
                                        }
                                    }
                                    isUploading = false
                                    viewModel.loadOnlineMusic()
                                    viewModel.loadAllOnlinePublishedSongs(force = true)
                                    viewModel.loadAdminSongs()
                                    val query = viewModel.searchQuery.value
                                    if (query.isNotBlank()) {
                                        viewModel.searchOnline(query)
                                        viewModel.searchOnlinePublishedLibrary(query)
                                    }
                                    Toast.makeText(context, "Bulk upload finished!", Toast.LENGTH_LONG).show()
                                }
                            },
                            enabled = selectedCount > 0,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("bulk_start_upload_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF10B981),
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Start Upload ($selectedCount)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            )
                        }

                        if (failedCount > 0) {
                            OutlinedButton(
                                onClick = {
                                    scannedTracks = scannedTracks.map {
                                        if (it.status == BulkItemStatus.FAILED) it.copy(status = BulkItemStatus.PENDING, isSelected = true) else it
                                    }
                                },
                                modifier = Modifier.height(46.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFF59E0B))
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retry ($failedCount)", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // --- Scanned Tracks List: ALL DETECTED TRACKS IN VERTICAL LIST ---
            itemsIndexed(
                items = scannedTracks,
                key = { _, track -> track.id }
            ) { index, track ->
                BulkTrackCard(
                    track = track,
                    isPreviewing = (previewingTrackId == track.id && isPreviewPlaying),
                    onToggleAudioPreview = { toggleAudioPreview(track) },
                    onToggleSelect = {
                        if (!isUploading) {
                            scannedTracks = scannedTracks.toMutableList().also { list ->
                                list[index] = list[index].copy(isSelected = !track.isSelected)
                            }
                        }
                    },
                    onEditMetadata = {
                        if (!isUploading) {
                            editingTrackIndex = index
                        }
                    }
                )
            }
        } else if (!isScanning) {
            // Empty state helper
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.06f)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.QueueMusic,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "No Tracks Loaded",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Tap 'Select Music Folder' above to choose a directory containing audio files on your device.",
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 12.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    // --- Metadata Edit Dialog ---
    if (editingTrackIndex != null) {
        val index = editingTrackIndex!!
        val track = scannedTracks.getOrNull(index)
        if (track != null) {
            var editTitle by remember { mutableStateOf(track.title) }
            var editArtist by remember { mutableStateOf(track.artist) }
            var editAlbum by remember { mutableStateOf(track.album) }
            var editGenre by remember { mutableStateOf(track.genre) }

            AlertDialog(
                onDismissRequest = { editingTrackIndex = null },
                containerColor = Color(0xFF0F172A),
                title = {
                    Text("Edit Track Metadata", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = editTitle,
                            onValueChange = { editTitle = it },
                            label = { Text("Song Title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF38BDF8)
                            )
                        )
                        OutlinedTextField(
                            value = editArtist,
                            onValueChange = { editArtist = it },
                            label = { Text("Artist") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF38BDF8)
                            )
                        )
                        OutlinedTextField(
                            value = editAlbum,
                            onValueChange = { editAlbum = it },
                            label = { Text("Album") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF38BDF8)
                            )
                        )
                        OutlinedTextField(
                            value = editGenre,
                            onValueChange = { editGenre = it },
                            label = { Text("Genre") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFF38BDF8)
                            )
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            scannedTracks = scannedTracks.toMutableList().also { list ->
                                list[index] = list[index].copy(
                                    title = editTitle.trim(),
                                    artist = editArtist.trim(),
                                    album = editAlbum.trim(),
                                    genre = editGenre.trim()
                                )
                            }
                            editingTrackIndex = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8), contentColor = Color.Black)
                    ) {
                        Text("Save Changes", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { editingTrackIndex = null }) {
                        Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                    }
                }
            )
        }
    }
}

@Composable
fun BulkTrackCard(
    track: BulkTrackItem,
    isPreviewing: Boolean,
    onToggleAudioPreview: () -> Unit,
    onToggleSelect: () -> Unit,
    onEditMetadata: () -> Unit,
    modifier: Modifier = Modifier
) {
    val durationSec = track.audioDurationMs / 1000
    val durationStr = if (durationSec > 0) {
        String.format(java.util.Locale.getDefault(), "%d:%02d", durationSec / 60, durationSec % 60)
    } else {
        "--:--"
    }
    val sizeMbStr = String.format(java.util.Locale.getDefault(), "%.1f MB", track.audioSizeBytes / (1024f * 1024f))
    val formatStr = track.audioFileName.substringAfterLast(".", "MP3").uppercase(java.util.Locale.ROOT)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(
                cornerRadius = 16.dp,
                borderWidth = 0.75.dp,
                alpha = if (track.isSelected) 0.14f else 0.06f
            )
            .clickable { onToggleSelect() }
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = track.isSelected,
                    onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = Color(0xFF38BDF8),
                        checkmarkColor = Color.Black,
                        uncheckedColor = Color.White.copy(alpha = 0.4f)
                    )
                )

                Spacer(modifier = Modifier.width(4.dp))

                // Artwork Thumbnail
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (track.coverUri != null) {
                        AsyncImage(
                            model = track.coverUri,
                            contentDescription = "Cover preview",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(
                            Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} • ${track.album.ifBlank { "Single" }}",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$formatStr • $sizeMbStr • $durationStr" + if (track.genre.isNotBlank()) " • ${track.genre}" else "",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Audio preview button
                IconButton(
                    onClick = onToggleAudioPreview,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (isPreviewing) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.1f))
                ) {
                    Icon(
                        imageVector = if (isPreviewing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPreviewing) "Pause Preview" else "Play Preview",
                        tint = if (isPreviewing) Color.Black else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(2.dp))

                // Edit metadata button
                IconButton(
                    onClick = onEditMetadata,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.06f))
                ) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "Edit Metadata",
                        tint = Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Badges row: Companion cover, lyrics, duplicate status, and upload status
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (track.coverUri != null) {
                    TrackStatusBadge(label = "Artwork", color = Color(0xFFEC4899), icon = Icons.Default.Image)
                }
                if (track.lyricsUri != null) {
                    TrackStatusBadge(label = "LRC", color = Color(0xFF8B5CF6), icon = Icons.Default.Notes)
                }
                if (track.isDuplicate) {
                    TrackStatusBadge(label = "Duplicate", color = Color(0xFFF59E0B), icon = Icons.Default.Warning)
                }

                Spacer(modifier = Modifier.weight(1f))

                when (track.status) {
                    BulkItemStatus.PENDING -> {
                        Text("Pending", color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp)
                    }
                    BulkItemStatus.PREPARING,
                    BulkItemStatus.UPLOADING_AUDIO,
                    BulkItemStatus.UPLOADING_COVER,
                    BulkItemStatus.UPLOADING_LYRICS,
                    BulkItemStatus.INSERTING_DATABASE -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp, color = Color(0xFF38BDF8))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(track.progressMessage.ifBlank { "Uploading..." }, color = Color(0xFF38BDF8), fontSize = 11.sp)
                        }
                    }
                    BulkItemStatus.COMPLETED -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Completed", color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    BulkItemStatus.FAILED -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Error, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Upload failed", color = Color(0xFFEF4444), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    BulkItemStatus.SKIPPED -> {
                        Text("Skipped", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp)
                    }
                }
            }

            if (!track.errorMessage.isNullOrBlank()) {
                Text(
                    text = track.errorMessage ?: "",
                    color = Color(0xFFEF4444),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(start = 48.dp)
                )
            }
        }
    }
}

@Composable
fun TrackStatusBadge(
    label: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(11.dp))
        Spacer(modifier = Modifier.width(3.dp))
        Text(label, color = color, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}
