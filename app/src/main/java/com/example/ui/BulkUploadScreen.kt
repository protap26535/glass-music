package com.example.ui

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.BulkItemStatus
import com.example.data.BulkTrackItem
import com.example.data.BulkUploadEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun BulkUploadScreen(
    viewModel: MusicViewModel,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 110.dp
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
            } catch (_: Throwable) {}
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

    var editingTrackIndex by remember { mutableStateOf<Int?>(null) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
            } catch (_: Throwable) {}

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
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = bottomPadding + 24.dp)
    ) {
        // --- Header Card ---
        item {
            AdminSurfaceCard(alpha = 0.09f) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AdminIconBadge(
                        icon = Icons.Default.DriveFolderUpload,
                        tint = AdminPalette.AccentPrimary,
                        size = 44.dp,
                        iconSize = 22.dp,
                        cornerRadius = 12.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bulk Folder Import",
                            color = AdminPalette.TextPrimary,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Scan a folder, auto-pair covers & LRC files, and batch publish",
                            color = AdminPalette.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = {
                        if (!isUploading) {
                            folderPickerLauncher.launch(null)
                        }
                    },
                    enabled = !isUploading && !isScanning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("bulk_select_folder_button"),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentPrimary,
                        contentColor = Color.Black,
                        disabledContainerColor = AdminPalette.AccentPrimary.copy(alpha = 0.35f)
                    )
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.Black,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = scanProgressText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (scannedTracks.isEmpty()) "Select Music Folder" else "Choose Different Folder",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                    }
                }
            }
        }

        // --- Summary & Action Controls ---
        if (scannedTracks.isNotEmpty()) {
            item {
                AdminSurfaceCard(
                    cornerRadius = 16.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${scannedTracks.size} Tracks Discovered",
                                color = AdminPalette.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "$selectedCount selected · $completedCount uploaded" +
                                    if (duplicatesCount > 0) " · $duplicatesCount duplicate" else "",
                                color = AdminPalette.TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }

                        TextButton(
                            onClick = {
                                val allSelected = scannedTracks.all { it.isSelected }
                                scannedTracks = scannedTracks.map { it.copy(isSelected = !allSelected) }
                            },
                            enabled = !isUploading
                        ) {
                            Text(
                                text = if (scannedTracks.all { it.isSelected }) "Deselect All" else "Select All",
                                color = AdminPalette.AccentPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // --- Overall Upload Progress Bar ---
            if (isUploading || completedCount > 0) {
                item {
                    AdminSurfaceCard(
                        cornerRadius = 16.dp,
                        tintColor = AdminPalette.AccentSuccess,
                        alpha = 0.09f,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isUploading) "Uploading Track ${currentUploadIndex + 1} of $selectedCount" else "Batch Upload Complete",
                                color = AdminPalette.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp
                            )
                            Text(
                                text = "$completedCount / $selectedCount",
                                color = AdminPalette.AccentSuccess,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        val progressFraction = if (selectedCount > 0) completedCount.toFloat() / selectedCount.toFloat() else 0f
                        LinearProgressIndicator(
                            progress = { progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = AdminPalette.AccentSuccess,
                            trackColor = Color.White.copy(alpha = 0.12f)
                        )

                        if (isUploading) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = {
                                    activeUploadJob?.cancel()
                                    isUploading = false
                                    Toast.makeText(context, "Bulk upload paused", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(38.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.75.dp, AdminPalette.AccentDanger.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = AdminPalette.AccentDangerSoft,
                                    contentColor = AdminPalette.AccentDanger
                                )
                            ) {
                                Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Cancel Bulk Upload", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                                } catch (_: Throwable) {}

                                isUploading = true
                                activeUploadJob = coroutineScope.launch {
                                    for ((idx, item) in scannedTracks.withIndex()) {
                                        if (!item.isSelected || item.status == BulkItemStatus.COMPLETED) continue
                                        currentUploadIndex = idx

                                        val res = BulkUploadEngine.uploadTrack(context, item, repository) { status, msg ->
                                            scannedTracks = scannedTracks.toMutableList().also { list ->
                                                list[idx] = list[idx].copy(status = status, progressMessage = msg)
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
                                .height(48.dp)
                                .testTag("bulk_start_upload_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AdminPalette.AccentSuccess,
                                contentColor = Color.Black,
                                disabledContainerColor = AdminPalette.AccentSuccess.copy(alpha = 0.3f)
                            )
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Start Upload ($selectedCount)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }

                        if (failedCount > 0) {
                            OutlinedButton(
                                onClick = {
                                    scannedTracks = scannedTracks.map {
                                        if (it.status == BulkItemStatus.FAILED) {
                                            it.copy(status = BulkItemStatus.PENDING, isSelected = true)
                                        } else it
                                    }
                                },
                                modifier = Modifier.height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(0.75.dp, AdminPalette.AccentWarning.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = AdminPalette.AccentWarning)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retry ($failedCount)", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // --- Scanned Tracks List ---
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
            item {
                AdminEmptyStateCard(
                    icon = Icons.Default.QueueMusic,
                    title = "No Tracks Loaded",
                    subtitle = "Select a folder on your device containing MP3 files, artwork, and optional .lrc lyrics."
                )
            }
        }
    }

    // --- Metadata Edit Dialog ---
    if (editingTrackIndex != null) {
        val index = editingTrackIndex!!
        val track = scannedTracks.getOrNull(index)
        if (track != null) {
            var editTitle by remember(track.id) { mutableStateOf(track.title) }
            var editArtist by remember(track.id) { mutableStateOf(track.artist) }
            var editAlbum by remember(track.id) { mutableStateOf(track.album) }
            var editGenre by remember(track.id) { mutableStateOf(track.genre) }

            AlertDialog(
                onDismissRequest = { editingTrackIndex = null },
                containerColor = AdminPalette.DialogSurface,
                shape = RoundedCornerShape(22.dp),
                title = {
                    Text(
                        text = "Edit Track Metadata",
                        color = AdminPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = editTitle,
                            onValueChange = { editTitle = it },
                            label = { Text("Song Title") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = adminOutlinedFieldColors()
                        )
                        OutlinedTextField(
                            value = editArtist,
                            onValueChange = { editArtist = it },
                            label = { Text("Artist") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = adminOutlinedFieldColors()
                        )
                        OutlinedTextField(
                            value = editAlbum,
                            onValueChange = { editAlbum = it },
                            label = { Text("Album") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = adminOutlinedFieldColors()
                        )
                        OutlinedTextField(
                            value = editGenre,
                            onValueChange = { editGenre = it },
                            label = { Text("Genre") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = adminOutlinedFieldColors()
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
                        shape = RoundedCornerShape(11.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AdminPalette.AccentPrimary,
                            contentColor = Color.Black
                        )
                    ) {
                        Text("Save Changes", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { editingTrackIndex = null }) {
                        Text("Cancel", color = AdminPalette.TextSecondary)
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
        String.format(Locale.getDefault(), "%d:%02d", durationSec / 60, durationSec % 60)
    } else {
        "--:--"
    }
    val sizeMbStr = String.format(Locale.getDefault(), "%.1f MB", track.audioSizeBytes / (1024f * 1024f))
    val formatStr = track.audioFileName.substringAfterLast(".", "MP3").uppercase(Locale.ROOT)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(
                cornerRadius = 16.dp,
                borderWidth = 0.75.dp,
                alpha = if (track.isSelected) 0.11f else 0.055f,
                refractBackdrop = false
            )
            .clickable { onToggleSelect() }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = track.isSelected,
                onCheckedChange = { onToggleSelect() },
                colors = CheckboxDefaults.colors(
                    checkedColor = AdminPalette.AccentPrimary,
                    checkmarkColor = Color.Black,
                    uncheckedColor = AdminPalette.TextTertiary
                )
            )

            Spacer(modifier = Modifier.width(4.dp))

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AdminPalette.InsetSurface)
                    .border(0.75.dp, AdminPalette.BorderHairline, RoundedCornerShape(10.dp)),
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
                        tint = AdminPalette.TextTertiary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = AdminPalette.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} · ${track.album.ifBlank { "Single" }}",
                    color = AdminPalette.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$formatStr · $sizeMbStr · $durationStr" +
                        if (track.genre.isNotBlank()) " · ${track.genre}" else "",
                    color = AdminPalette.TextTertiary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            IconButton(
                onClick = onToggleAudioPreview,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (isPreviewing) AdminPalette.AccentPrimary else AdminPalette.SubtleSurface)
                    .border(0.75.dp, AdminPalette.BorderHairline, CircleShape)
            ) {
                Icon(
                    imageVector = if (isPreviewing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPreviewing) "Pause Preview" else "Play Preview",
                    tint = if (isPreviewing) Color.Black else AdminPalette.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            IconButton(
                onClick = onEditMetadata,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(AdminPalette.SubtleSurface)
                    .border(0.75.dp, AdminPalette.BorderHairline, CircleShape)
            ) {
                Icon(
                    Icons.Default.Edit,
                    contentDescription = "Edit Metadata",
                    tint = AdminPalette.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (track.coverUri != null) {
                TrackStatusBadge(label = "Artwork", color = AdminPalette.AccentLavender, icon = Icons.Default.Image)
            }
            if (track.lyricsUri != null) {
                TrackStatusBadge(label = "LRC", color = AdminPalette.AccentPrimary, icon = Icons.Default.Notes)
            }
            if (track.isDuplicate) {
                TrackStatusBadge(label = "Duplicate", color = AdminPalette.AccentWarning, icon = Icons.Default.Warning)
            }

            Spacer(modifier = Modifier.weight(1f))

            when (track.status) {
                BulkItemStatus.PENDING -> {
                    Text("Ready", color = AdminPalette.TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
                BulkItemStatus.PREPARING,
                BulkItemStatus.UPLOADING_AUDIO,
                BulkItemStatus.UPLOADING_COVER,
                BulkItemStatus.UPLOADING_LYRICS,
                BulkItemStatus.INSERTING_DATABASE -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                            color = AdminPalette.AccentPrimary
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = track.progressMessage.ifBlank { "Uploading..." },
                            color = AdminPalette.AccentPrimary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                BulkItemStatus.COMPLETED -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = AdminPalette.AccentSuccess, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Uploaded", color = AdminPalette.AccentSuccess, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                BulkItemStatus.FAILED -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Error, contentDescription = null, tint = AdminPalette.AccentDanger, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Failed", color = AdminPalette.AccentDanger, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                BulkItemStatus.SKIPPED -> {
                    Text("Skipped", color = AdminPalette.TextTertiary, fontSize = 11.sp)
                }
            }
        }

        if (!track.errorMessage.isNullOrBlank()) {
            Text(
                text = track.errorMessage ?: "",
                color = AdminPalette.AccentDanger,
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 48.dp)
            )
        }
    }
}

@Composable
fun TrackStatusBadge(
    label: String,
    color: Color,
    icon: ImageVector
) {
    AdminStatusPill(
        label = label,
        color = color,
        icon = icon
    )
}
