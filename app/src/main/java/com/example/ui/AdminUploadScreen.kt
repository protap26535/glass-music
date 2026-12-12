package com.example.ui

import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AdminMediaHelper
import com.example.data.Song
import com.example.data.SupabaseConfig
import com.example.firebase.FirebaseManager
import kotlinx.coroutines.launch

@Composable
fun AdminUploadScreen(
    viewModel: MusicViewModel,
    onSongSelected: () -> Unit,
    initialTab: Int = 0,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 110.dp
) {
    val currentUser by viewModel.currentUser.collectAsState()
    val isAdmin = currentUser?.isAdmin == true && currentUser?.email?.equals(FirebaseManager.ADMIN_EMAIL, ignoreCase = true) == true

    if (!isAdmin) {
        AdminAccessDeniedView(
            onReturnToSettings = { viewModel.navigateBack() },
            modifier = modifier
        )
        return
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    // Active Admin Tab: 0 = Single Upload, 1 = Bulk Upload, 2 = Manage, 3 = Notifications, 4 = Setup & SQL
    var selectedTab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab) }

    // Media file selection state
    var audioUri by remember { mutableStateOf<Uri?>(null) }
    var audioFileName by remember { mutableStateOf("") }
    var audioFileSize by remember { mutableLongStateOf(0L) }
    var audioDurationMs by remember { mutableLongStateOf(0L) }
    var audioMimeType by remember { mutableStateOf<String?>(null) }

    var coverUri by remember { mutableStateOf<Uri?>(null) }
    var coverFileName by remember { mutableStateOf<String?>(null) }

    var lyricsUri by remember { mutableStateOf<Uri?>(null) }
    var lyricsFileName by remember { mutableStateOf<String?>(null) }
    var lyricsSnippet by remember { mutableStateOf<String?>(null) }

    // Metadata form fields
    var songTitle by remember { mutableStateOf("") }
    var songArtist by remember { mutableStateOf("") }
    var songAlbum by remember { mutableStateOf("") }
    var songGenre by remember { mutableStateOf("Acoustic") }
    var songDescription by remember { mutableStateOf("") }

    // Validation state
    var titleError by remember { mutableStateOf(false) }
    var artistError by remember { mutableStateOf(false) }

    // Duplicate detection modal state
    var duplicateDetectedSong by remember { mutableStateOf<Song?>(null) }
    var showDuplicateDialog by remember { mutableStateOf(false) }

    // Observables from MusicViewModel
    val uploadState by viewModel.adminUploadState.collectAsState()
    val adminSongs by viewModel.adminSongs.collectAsState()
    val adminSongRequests by viewModel.adminSongRequests.collectAsState()
    val adminArtists by viewModel.adminArtists.collectAsState()
    val isAdminLoading by viewModel.isAdminLoading.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.loadAdminArtists()
    }

    // Activity Result Launchers
    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Throwable) {}

            val name = AdminMediaHelper.getFileName(context, uri) ?: "audio.mp3"
            val mime = AdminMediaHelper.getMimeType(context, uri) ?: "audio/mpeg"
            val size = AdminMediaHelper.getFileSize(context, uri)

            Log.d("FilePicker", "[FILE PICKER]\nselected URI: $uri\nselected file name: $name\nMIME type: $mime\nsize: $size")
            AdminMediaHelper.logDiagnostic("FILE_SELECTED", "User selected audio file: $name ($size bytes)")

            if (!AdminMediaHelper.isMp3File(name, mime)) {
                Toast.makeText(context, "Selected file is not recognized as MP3 audio. Proceeding anyway.", Toast.LENGTH_SHORT).show()
            }

            audioUri = uri
            audioFileName = name
            audioFileSize = size
            audioMimeType = mime

            try {
                // Auto-extract metadata tags & embedded artwork safely
                val metadata = AdminMediaHelper.extractAudioMetadata(context, uri)
                if (metadata.title.isNotBlank()) songTitle = metadata.title
                if (metadata.artist.isNotBlank()) songArtist = metadata.artist
                if (metadata.album.isNotBlank()) songAlbum = metadata.album
                if (metadata.genre.isNotBlank()) songGenre = metadata.genre
                if (metadata.durationMs > 0) audioDurationMs = metadata.durationMs

                // Extract embedded cover art if no cover chosen yet
                if (coverUri == null && metadata.embeddedPicture != null && metadata.embeddedPicture.isNotEmpty()) {
                    val baseTitle = if (metadata.title.isNotBlank()) metadata.title else "cover"
                    val tempArtUri = AdminMediaHelper.savePictureBytesToTempFile(context, metadata.embeddedPicture, baseTitle)
                    if (tempArtUri != null) {
                        coverUri = tempArtUri
                        coverFileName = "Embedded Artwork"
                    }
                }
            } catch (t: Throwable) {
                Log.w("AdminUploadScreen", "Metadata extraction error (safe to ignore): ${t.message}")
            }
            titleError = false
            artistError = false
        }
    }

    val coverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val name = AdminMediaHelper.getFileName(context, uri) ?: "cover.jpg"
                val mime = AdminMediaHelper.getMimeType(context, uri)
                if (!AdminMediaHelper.isImageFile(name, mime)) {
                    Toast.makeText(context, "Please choose an image file (JPG, PNG, WEBP)", Toast.LENGTH_SHORT).show()
                    return@rememberLauncherForActivityResult
                }
                coverUri = uri
                coverFileName = name
                AdminMediaHelper.logDiagnostic("FILE_SELECTED", "User selected cover: $name")
            } catch (t: Throwable) {
                Log.w("AdminUploadScreen", "Cover selection error: ${t.message}")
            }
        }
    }

    val lyricsPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val name = AdminMediaHelper.getFileName(context, uri) ?: "lyrics.lrc"
                lyricsUri = uri
                lyricsFileName = name
                lyricsSnippet = AdminMediaHelper.previewLyricsSnippet(context, uri)
                AdminMediaHelper.logDiagnostic("FILE_SELECTED", "User selected lyrics: $name")
            } catch (t: Throwable) {
                Log.w("AdminUploadScreen", "Lyrics selection error: ${t.message}")
            }
        }
    }

    fun resetForm() {
        audioUri = null
        audioFileName = ""
        audioFileSize = 0L
        audioDurationMs = 0L
        audioMimeType = null
        coverUri = null
        coverFileName = null
        lyricsUri = null
        lyricsFileName = null
        lyricsSnippet = null
        songTitle = ""
        songArtist = ""
        songAlbum = ""
        songGenre = "Acoustic"
        songDescription = ""
        titleError = false
        artistError = false
        showDuplicateDialog = false
        viewModel.resetAdminUploadState()
    }

    fun startUploadProcess(skipDuplicateCheck: Boolean = false) {
        focusManager.clearFocus()

        if (audioUri == null) {
            Toast.makeText(context, "Please select an MP3 audio file first", Toast.LENGTH_SHORT).show()
            return
        }
        val cleanTitle = songTitle.trim()
        val cleanArtist = songArtist.trim()

        if (cleanTitle.isBlank()) {
            titleError = true
            Toast.makeText(context, "Song title cannot be empty", Toast.LENGTH_SHORT).show()
            return
        }
        if (cleanArtist.isBlank()) {
            artistError = true
            Toast.makeText(context, "Artist name cannot be empty", Toast.LENGTH_SHORT).show()
            return
        }

        if (!SupabaseConfig.isConfigured()) {
            Toast.makeText(context, "Supabase is not configured yet. Check Settings!", Toast.LENGTH_LONG).show()
            return
        }

        if (!skipDuplicateCheck) {
            viewModel.checkDuplicateSong(cleanTitle, cleanArtist) { isDuplicate ->
                if (isDuplicate) {
                    showDuplicateDialog = true
                } else {
                    viewModel.uploadSongToSupabase(
                        context = context,
                        audioUri = audioUri!!,
                        audioFileName = audioFileName,
                        coverUri = coverUri,
                        coverFileName = coverFileName,
                        lyricsUri = lyricsUri,
                        lyricsFileName = lyricsFileName,
                        title = cleanTitle,
                        artist = cleanArtist,
                        album = songAlbum.trim().ifBlank { "Single" },
                        genre = songGenre.trim().ifBlank { "Acoustic" },
                        description = songDescription.trim().ifBlank { null },
                        durationMs = audioDurationMs
                    )
                }
            }
        } else {
            viewModel.uploadSongToSupabase(
                context = context,
                audioUri = audioUri!!,
                audioFileName = audioFileName,
                coverUri = coverUri,
                coverFileName = coverFileName,
                lyricsUri = lyricsUri,
                lyricsFileName = lyricsFileName,
                title = cleanTitle,
                artist = cleanArtist,
                album = songAlbum.trim().ifBlank { "Single" },
                genre = songGenre.trim().ifBlank { "Acoustic" },
                description = songDescription.trim().ifBlank { null },
                durationMs = audioDurationMs
            )
        }
    }

    // Duplicate Song Confirmation Modal
    if (showDuplicateDialog) {
        AlertDialog(
            onDismissRequest = { showDuplicateDialog = false },
            containerColor = Color(0xFF13172B),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Duplicate Track Detected", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column {
                    Text(
                        text = "A track with title \"${songTitle.trim()}\" by \"${songArtist.trim()}\" already exists in your Supabase catalogue.",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.5.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Do you still want to upload this song as a new entry?",
                        color = Color(0xFF38BDF8),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDuplicateDialog = false
                        startUploadProcess(skipDuplicateCheck = true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8))
                ) {
                    Text("Upload Anyway", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDuplicateDialog = false }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0F172A),
                        Color(0xFF060913),
                        Color(0xFF020617)
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            // --- Screen Header ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { viewModel.navigateBack() },
                        modifier = Modifier
                            .size(38.dp)
                            .background(Color.White.copy(alpha = 0.08f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Admin Media Studio",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Supabase Storage & Catalogue",
                            color = Color(0xFF38BDF8),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Quick Library Shortcut
                IconButton(
                    onClick = { viewModel.setScreen("songs") },
                    modifier = Modifier
                        .size(38.dp)
                        .background(Color.White.copy(alpha = 0.08f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = "Open Library",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            // --- Tab Navigation Switcher ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 16.dp, borderWidth = 0.75.dp, alpha = 0.08f)
                    .padding(4.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AdminTabButton(
                    title = "Single",
                    icon = Icons.Default.CloudUpload,
                    isSelected = selectedTab == 0,
                    modifier = Modifier.testTag("admin_upload_tab"),
                    onClick = { selectedTab = 0 }
                )
                AdminTabButton(
                    title = "Bulk Folder",
                    icon = Icons.Default.DriveFolderUpload,
                    isSelected = selectedTab == 1,
                    modifier = Modifier.testTag("admin_bulk_tab"),
                    onClick = { selectedTab = 1 }
                )
                AdminTabButton(
                    title = "Manage (${adminSongs.size})",
                    icon = Icons.Default.FolderSpecial,
                    isSelected = selectedTab == 2,
                    modifier = Modifier.testTag("admin_manage_tab"),
                    onClick = {
                        selectedTab = 2
                        viewModel.loadAdminSongs()
                    }
                )
                AdminTabButton(
                    title = "Featured Artists (${adminArtists.size})",
                    icon = Icons.Default.PeopleAlt,
                    isSelected = selectedTab == 3,
                    modifier = Modifier.testTag("admin_artists_tab"),
                    onClick = {
                        selectedTab = 3
                        viewModel.loadAdminArtists()
                    }
                )
                AdminTabButton(
                    title = "Push Alerts",
                    icon = Icons.Default.NotificationsActive,
                    isSelected = selectedTab == 4,
                    modifier = Modifier.testTag("admin_notifications_tab"),
                    onClick = { selectedTab = 4 }
                )
                AdminTabButton(
                    title = "Requests (${adminSongRequests.size})",
                    icon = Icons.Default.MusicNote,
                    isSelected = selectedTab == 5,
                    modifier = Modifier.testTag("admin_requests_tab"),
                    onClick = {
                        selectedTab = 5
                        viewModel.loadAdminSongRequests()
                    }
                )
                AdminTabButton(
                    title = "Endpoints & SQL",
                    icon = Icons.Default.Code,
                    isSelected = selectedTab == 6,
                    modifier = Modifier.testTag("admin_setup_tab"),
                    onClick = { selectedTab = 6 }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // --- Tab Content Animated Transition ---
            AnimatedContent(
                targetState = selectedTab,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                transitionSpec = {
                    fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(180))
                },
                label = "admin_tabs"
            ) { tab ->
                when (tab) {
                    0 -> AdminUploadForm(
                        audioUri = audioUri,
                        audioFileName = audioFileName,
                        audioFileSize = audioFileSize,
                        audioDurationMs = audioDurationMs,
                        audioMimeType = audioMimeType,
                        coverUri = coverUri,
                        coverFileName = coverFileName,
                        lyricsUri = lyricsUri,
                        lyricsFileName = lyricsFileName,
                        lyricsSnippet = lyricsSnippet,
                        songTitle = songTitle,
                        onTitleChange = {
                            songTitle = it
                            titleError = false
                        },
                        titleError = titleError,
                        songArtist = songArtist,
                        onArtistChange = {
                            songArtist = it
                            artistError = false
                        },
                        artistError = artistError,
                        songAlbum = songAlbum,
                        onAlbumChange = { songAlbum = it },
                        songGenre = songGenre,
                        onGenreChange = { songGenre = it },
                        songDescription = songDescription,
                        onDescriptionChange = { songDescription = it },
                        uploadState = uploadState,
                        onPickAudio = { audioPicker.launch("audio/*") },
                        onPickCover = { coverPicker.launch("image/*") },
                        onPickLyrics = { lyricsPicker.launch("*/*") },
                        onClearCover = {
                            coverUri = null
                            coverFileName = null
                        },
                        onClearLyrics = {
                            lyricsUri = null
                            lyricsFileName = null
                            lyricsSnippet = null
                        },
                        onUploadClick = { startUploadProcess() },
                        onResetForm = { resetForm() },
                        onPreviewInPlayer = {
                            uploadState.uploadedSong?.let { song ->
                                viewModel.playOnlineSong(song)
                                onSongSelected()
                            }
                        },
                        onViewOnlineLibrary = { viewModel.setScreen("songs") }
                    )
                    1 -> BulkUploadScreen(
                        viewModel = viewModel
                    )
                    2 -> AdminSongManager(
                        viewModel = viewModel,
                        songs = adminSongs,
                        isLoading = isAdminLoading,
                        onSongSelected = onSongSelected,
                        onSwitchToUploadTab = { selectedTab = 0 }
                    )
                    3 -> AdminFeaturedArtistsManager(
                        viewModel = viewModel
                    )
                    4 -> AdminNotificationScreen(
                        viewModel = viewModel
                    )
                    5 -> AdminSongRequestsManager(
                        viewModel = viewModel
                    )
                    6 -> AdminSetupInstructions()
                }
            }
        }
    }
}

@Composable
fun AdminAccessDeniedView(
    onReturnToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F19))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(cornerRadius = 24.dp, borderWidth = 1.dp, alpha = 0.12f)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFEF4444).copy(alpha = 0.15f))
                        .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.4f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Access Denied",
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(32.dp)
                    )
                }

                Text(
                    text = "Access Denied",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                )

                Text(
                    text = "Administrator privileges are required to access Admin Media Studio & Push Notifications. Please sign in with the authorized administrator account (${FirebaseManager.ADMIN_EMAIL}).",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 13.5.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(6.dp))

                Button(
                    onClick = onReturnToSettings,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = Color.White
                    ),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Return to Settings", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun AdminTabButton(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isSelected) Color(0xFF38BDF8).copy(alpha = 0.25f) else Color.Transparent,
            contentColor = if (isSelected) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.7f)
        ),
        border = if (isSelected) BorderStroke(0.75.dp, Color(0xFF38BDF8).copy(alpha = 0.6f)) else null,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(text = title, fontSize = 11.5.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium)
    }
}
