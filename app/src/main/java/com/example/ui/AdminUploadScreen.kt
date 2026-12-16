package com.example.ui

import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AdminMediaHelper
import com.example.data.Song
import com.example.data.SupabaseConfig
import com.example.firebase.FirebaseManager

@Composable
fun AdminUploadScreen(
    viewModel: MusicViewModel,
    onSongSelected: () -> Unit,
    initialTab: Int = 0,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 110.dp
) {
    val currentUser by viewModel.currentUser.collectAsState()
    val isAdmin = currentUser?.isAdmin == true &&
        currentUser?.email?.equals(FirebaseManager.ADMIN_EMAIL, ignoreCase = true) == true

    if (!isAdmin) {
        AdminAccessDeniedView(
            onReturnToSettings = { viewModel.navigateBack() },
            modifier = modifier
        )
        return
    }

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    // Active Admin Tab: 0 = Single, 1 = Bulk, 2 = Catalog, 3 = Artists, 4 = Alerts, 5 = Requests, 6 = Setup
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

    val liveSongsCount = remember(adminSongs) { adminSongs.count { it.isPublished } }
    val featuredArtistsCount = remember(adminArtists) { adminArtists.count { it.isFeatured } }
    val pendingRequestsCount = remember(adminSongRequests) {
        adminSongRequests.count { it.status.equals("pending", ignoreCase = true) }
    }

    LaunchedEffect(Unit) {
        viewModel.loadAdminSongs()
        viewModel.loadAdminArtists()
        viewModel.loadAdminSongRequests()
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
                val metadata = AdminMediaHelper.extractAudioMetadata(context, uri)
                if (metadata.title.isNotBlank()) songTitle = metadata.title
                if (metadata.artist.isNotBlank()) songArtist = metadata.artist
                if (metadata.album.isNotBlank()) songAlbum = metadata.album
                if (metadata.genre.isNotBlank()) songGenre = metadata.genre
                if (metadata.durationMs > 0) audioDurationMs = metadata.durationMs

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
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AdminIconBadge(
                        icon = Icons.Default.Warning,
                        tint = AdminPalette.AccentWarning,
                        size = 34.dp,
                        iconSize = 18.dp
                    )
                    Text(
                        text = "Duplicate Track Detected",
                        color = AdminPalette.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "A track titled \"${songTitle.trim()}\" by ${songArtist.trim()} already exists in your catalog.",
                        color = AdminPalette.TextPrimary.copy(alpha = 0.88f),
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp
                    )
                    Text(
                        text = "Would you like to upload this track as a separate catalog entry anyway?",
                        color = AdminPalette.AccentPrimary,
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
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentPrimary,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Upload Anyway", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDuplicateDialog = false }) {
                    Text("Cancel", color = AdminPalette.TextSecondary)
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
                        AdminPalette.CanvasTop,
                        AdminPalette.CanvasMid,
                        AdminPalette.CanvasBottom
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
            // --- Refined Studio Header ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        onClick = { viewModel.navigateBack() },
                        shape = CircleShape,
                        color = AdminPalette.SubtleSurface,
                        border = BorderStroke(0.75.dp, AdminPalette.BorderHairline),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = AdminPalette.TextPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Admin Media Studio",
                            color = AdminPalette.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Catalog, Artists & Cloud Operations",
                            color = AdminPalette.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    onClick = { viewModel.setScreen("songs") },
                    shape = RoundedCornerShape(12.dp),
                    color = AdminPalette.SubtleSurface,
                    border = BorderStroke(0.75.dp, AdminPalette.BorderHairline),
                    modifier = Modifier.heightIn(min = 38.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "Open Library",
                            tint = AdminPalette.AccentPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Library",
                            color = AdminPalette.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // --- Compact Studio Overview KPI Strip ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AdminOverviewStatTile(
                    label = "Catalog",
                    value = "${adminSongs.size}",
                    detail = "$liveSongsCount live",
                    accentColor = AdminPalette.AccentPrimary,
                    isActive = selectedTab == 2,
                    onClick = {
                        selectedTab = 2
                        viewModel.loadAdminSongs()
                    },
                    modifier = Modifier.weight(1f)
                )
                AdminOverviewStatTile(
                    label = "Artists",
                    value = "${adminArtists.size}",
                    detail = "$featuredArtistsCount featured",
                    accentColor = AdminPalette.AccentLavender,
                    isActive = selectedTab == 3,
                    onClick = {
                        selectedTab = 3
                        viewModel.loadAdminArtists()
                    },
                    modifier = Modifier.weight(1f)
                )
                AdminOverviewStatTile(
                    label = "Requests",
                    value = "${adminSongRequests.size}",
                    detail = if (pendingRequestsCount > 0) "$pendingRequestsCount pending" else "All clear",
                    accentColor = if (pendingRequestsCount > 0) AdminPalette.AccentWarning else AdminPalette.AccentSuccess,
                    isActive = selectedTab == 5,
                    onClick = {
                        selectedTab = 5
                        viewModel.loadAdminSongRequests()
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // --- Segmented Pill Navigation Switcher ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(
                        cornerRadius = 16.dp,
                        borderWidth = 0.75.dp,
                        alpha = 0.07f,
                        refractBackdrop = false
                    )
                    .padding(5.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                AdminTabButton(
                    title = "Upload",
                    icon = Icons.Default.CloudUpload,
                    isSelected = selectedTab == 0,
                    modifier = Modifier.testTag("admin_upload_tab"),
                    onClick = { selectedTab = 0 }
                )
                AdminTabButton(
                    title = "Bulk",
                    icon = Icons.Default.DriveFolderUpload,
                    isSelected = selectedTab == 1,
                    modifier = Modifier.testTag("admin_bulk_tab"),
                    onClick = { selectedTab = 1 }
                )
                AdminTabButton(
                    title = "Catalog",
                    count = adminSongs.size,
                    icon = Icons.Default.FolderSpecial,
                    isSelected = selectedTab == 2,
                    modifier = Modifier.testTag("admin_manage_tab"),
                    onClick = {
                        selectedTab = 2
                        viewModel.loadAdminSongs()
                    }
                )
                AdminTabButton(
                    title = "Artists",
                    count = adminArtists.size,
                    icon = Icons.Default.PeopleAlt,
                    isSelected = selectedTab == 3,
                    modifier = Modifier.testTag("admin_artists_tab"),
                    onClick = {
                        selectedTab = 3
                        viewModel.loadAdminArtists()
                    }
                )
                AdminTabButton(
                    title = "Alerts",
                    icon = Icons.Default.NotificationsActive,
                    isSelected = selectedTab == 4,
                    modifier = Modifier.testTag("admin_notifications_tab"),
                    onClick = { selectedTab = 4 }
                )
                AdminTabButton(
                    title = "Requests",
                    count = pendingRequestsCount.takeIf { it > 0 } ?: adminSongRequests.size,
                    highlightCount = pendingRequestsCount > 0,
                    icon = Icons.Default.MusicNote,
                    isSelected = selectedTab == 5,
                    modifier = Modifier.testTag("admin_requests_tab"),
                    onClick = {
                        selectedTab = 5
                        viewModel.loadAdminSongRequests()
                    }
                )
                AdminTabButton(
                    title = "Setup & SQL",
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
                    fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(160))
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
                        onViewOnlineLibrary = { viewModel.setScreen("songs") },
                        bottomPadding = bottomPadding
                    )
                    1 -> BulkUploadScreen(
                        viewModel = viewModel,
                        bottomPadding = bottomPadding
                    )
                    2 -> AdminSongManager(
                        viewModel = viewModel,
                        songs = adminSongs,
                        isLoading = isAdminLoading,
                        onSongSelected = onSongSelected,
                        onSwitchToUploadTab = { selectedTab = 0 },
                        bottomPadding = bottomPadding
                    )
                    3 -> AdminFeaturedArtistsManager(
                        viewModel = viewModel,
                        bottomPadding = bottomPadding
                    )
                    4 -> AdminNotificationScreen(
                        viewModel = viewModel,
                        bottomPadding = bottomPadding
                    )
                    5 -> AdminSongRequestsManager(
                        viewModel = viewModel,
                        bottomPadding = bottomPadding
                    )
                    6 -> AdminSetupInstructions(
                        bottomPadding = bottomPadding
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminOverviewStatTile(
    label: String,
    value: String,
    detail: String,
    accentColor: Color,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isActive) accentColor.copy(alpha = 0.12f) else AdminPalette.SubtleSurface
            )
            .border(
                width = if (isActive) 1.dp else 0.75.dp,
                color = if (isActive) accentColor.copy(alpha = 0.45f) else AdminPalette.BorderHairline,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = AdminPalette.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
        }
        Text(
            text = value,
            color = AdminPalette.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp
        )
        Text(
            text = detail,
            color = accentColor.copy(alpha = 0.9f),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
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
            .background(
                Brush.verticalGradient(
                    colors = listOf(AdminPalette.CanvasTop, AdminPalette.CanvasBottom)
                )
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        AdminSurfaceCard(
            cornerRadius = 24.dp,
            alpha = 0.10f,
            contentPadding = PaddingValues(26.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(AdminPalette.AccentDangerSoft)
                        .border(1.dp, AdminPalette.AccentDanger.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Access Denied",
                        tint = AdminPalette.AccentDanger,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Text(
                    text = "Access Denied",
                    color = AdminPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                )

                Text(
                    text = "Administrator privileges are required to access Admin Media Studio & Push Notifications. Please sign in with the authorized administrator account (${FirebaseManager.ADMIN_EMAIL}).",
                    color = AdminPalette.TextSecondary,
                    fontSize = 13.5.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onReturnToSettings,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.ElevatedSurface,
                        contentColor = AdminPalette.TextPrimary
                    ),
                    border = BorderStroke(0.75.dp, AdminPalette.BorderMedium),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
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
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
    highlightCount: Boolean = false
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 38.dp),
        shape = RoundedCornerShape(11.dp),
        color = if (isSelected) AdminPalette.AccentPrimarySoft else Color.Transparent,
        border = if (isSelected) BorderStroke(0.75.dp, AdminPalette.AccentPrimary.copy(alpha = 0.55f)) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) AdminPalette.AccentPrimary else AdminPalette.TextSecondary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = title,
                color = if (isSelected) AdminPalette.AccentPrimary else AdminPalette.TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
            if (count != null && count > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            when {
                                highlightCount -> AdminPalette.AccentWarningSoft
                                isSelected -> AdminPalette.AccentPrimary.copy(alpha = 0.22f)
                                else -> Color.White.copy(alpha = 0.09f)
                            }
                        )
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = count.toString(),
                        color = when {
                            highlightCount -> AdminPalette.AccentWarning
                            isSelected -> AdminPalette.AccentPrimary
                            else -> AdminPalette.TextSecondary
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
