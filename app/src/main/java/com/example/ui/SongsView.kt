@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.example.ui

import android.content.Context
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.Song
import com.example.ui.MusicViewModel.SongsSourceView

/**
 * Main Entry Composable for the "Songs" Navigation Tab.
 *
 * Provides a compact, premium segmented control at the top:
 * [ 📱 Local Music ] | [ ☁ Online Music ]
 *
 * Directly displays the active music library below without large landing cards.
 */
@Composable
fun SongsScreen(
    viewModel: MusicViewModel,
    onSongSelected: () -> Unit,
    onMoreClick: (Song) -> Unit,
    bottomPadding: Dp = 110.dp
) {
    val sourceView by viewModel.songsSourceView.collectAsStateWithLifecycle()
    val tabSaveableStateHolder = rememberSaveableStateHolder()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        // --- Compact Segmented Control (Top Switcher) ---
        MusicSourceSegmentedControl(
            selectedSource = sourceView,
            onSourceSelected = { newSource ->
                viewModel.setSongsSourceView(newSource)
            }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // --- Active Music Library Area ---
        AnimatedContent(
            targetState = sourceView,
            transitionSpec = {
                val isGoingRight = targetState == SongsSourceView.ONLINE
                (slideInHorizontally(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    initialOffsetX = { if (isGoingRight) it / 6 else -it / 6 }
                ) + fadeIn(tween(180))).togetherWith(
                    slideOutHorizontally(
                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                        targetOffsetX = { if (isGoingRight) -it / 6 else it / 6 }
                    ) + fadeOut(tween(140))
                )
            },
            label = "songs_source_content_transition",
            modifier = Modifier.weight(1f)
        ) { currentSource ->
            tabSaveableStateHolder.SaveableStateProvider(key = currentSource.name) {
                when (currentSource) {
                    SongsSourceView.LOCAL -> {
                        LocalMusicLibraryView(
                            viewModel = viewModel,
                            onSongSelected = onSongSelected,
                            onMoreClick = onMoreClick,
                            bottomPadding = bottomPadding
                        )
                    }
                    SongsSourceView.ONLINE -> {
                        OnlineMusicLibraryView(
                            viewModel = viewModel,
                            onSongSelected = onSongSelected,
                            onMoreClick = onMoreClick,
                            bottomPadding = bottomPadding
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// 1. COMPACT SEGMENTED CONTROL (SOURCE SWITCHER)
// =========================================================================

@Composable
fun MusicSourceSegmentedControl(
    selectedSource: SongsSourceView,
    onSourceSelected: (SongsSourceView) -> Unit
) {
    val view = LocalView.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(
                1.dp,
                Color.White.copy(alpha = 0.10f),
                RoundedCornerShape(18.dp)
            )
            .padding(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Local Music Tab
            SegmentTabItem(
                title = "Local Music",
                icon = Icons.Default.PhoneAndroid,
                isSelected = selectedSource == SongsSourceView.LOCAL,
                activeGradient = listOf(Color(0xFF8B5CF6), Color(0xFF6D28D9)),
                activeBorderColor = Color(0xFFA855F7).copy(alpha = 0.60f),
                modifier = Modifier.weight(1f),
                onClick = {
                    if (selectedSource != SongsSourceView.LOCAL) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onSourceSelected(SongsSourceView.LOCAL)
                    }
                }
            )

            // Online Music Tab
            SegmentTabItem(
                title = "Online Music",
                icon = Icons.Default.CloudQueue,
                isSelected = selectedSource == SongsSourceView.ONLINE,
                activeGradient = listOf(Color(0xFF0284C7), Color(0xFF0369A1)),
                activeBorderColor = Color(0xFF38BDF8).copy(alpha = 0.60f),
                modifier = Modifier.weight(1f),
                onClick = {
                    if (selectedSource != SongsSourceView.ONLINE) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onSourceSelected(SongsSourceView.ONLINE)
                    }
                }
            )
        }
    }
}

@Composable
fun SegmentTabItem(
    title: String,
    icon: ImageVector,
    isSelected: Boolean,
    activeGradient: List<Color>,
    activeBorderColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (isSelected) {
                    Modifier
                        .shadow(
                            elevation = 6.dp,
                            shape = RoundedCornerShape(14.dp),
                            ambientColor = Color.Black.copy(alpha = 0.35f),
                            spotColor = activeGradient.first().copy(alpha = 0.40f)
                        )
                        .background(Brush.horizontalGradient(activeGradient))
                        .border(1.dp, activeBorderColor, RoundedCornerShape(14.dp))
                } else {
                    Modifier.background(Color.Transparent)
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.15f)),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) Color.White else Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.60f),
                letterSpacing = (-0.2).sp
            )
        }
    }
}

// =========================================================================
// 2. LOCAL MUSIC LIBRARY VIEW
// =========================================================================

@Composable
fun LocalMusicLibraryView(
    viewModel: MusicViewModel,
    onSongSelected: () -> Unit,
    onMoreClick: (Song) -> Unit,
    bottomPadding: Dp = 110.dp
) {
    val context = LocalContext.current
    val songs by viewModel.allSongs.collectAsStateWithLifecycle()
    val favoritePaths by viewModel.favoritePaths.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val globalSearchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    var isSortAlphabetical by rememberSaveable { mutableStateOf(true) }

    // SAF Folder Picker Launcher
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}

            viewModel.scanLocalDirectory(treeUri) { addedCount ->
                Toast.makeText(
                    context,
                    if (addedCount > 0) "Added $addedCount tracks from folder" else "No new audio files found in selected folder",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // Filter and Sort strictly local songs with global search query
    val filteredSongs = remember(songs, globalSearchQuery, isSortAlphabetical) {
        val list = if (globalSearchQuery.isBlank()) {
            songs
        } else {
            songs.filter {
                it.title.contains(globalSearchQuery, ignoreCase = true) ||
                it.artist.contains(globalSearchQuery, ignoreCase = true) ||
                it.album.contains(globalSearchQuery, ignoreCase = true) ||
                it.genre.contains(globalSearchQuery, ignoreCase = true)
            }
        }
        if (isSortAlphabetical && list.size > 1) {
            list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { (it.title ?: "").trim() })
        } else {
            list
        }
    }

    LiquidGlassPullToRefresh(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.refreshLibrary() }
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)
        ) {
            // --- Stats & Quick Actions Bar ---
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Local Music",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "${filteredSongs.size} songs available",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.55f)
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Select Folder from Storage
                        IconButton(
                            onClick = { folderPickerLauncher.launch(null) },
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.06f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = "Select Folder",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        // Rescan Device Storage
                        IconButton(
                            onClick = {
                                viewModel.refreshLibrary()
                                Toast.makeText(context, "Scanning local storage...", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.06f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Rescan Storage",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        // Sort Alphabetical Toggle
                        IconButton(
                            onClick = { isSortAlphabetical = !isSortAlphabetical },
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (isSortAlphabetical) Color(0xFFA855F7).copy(alpha = 0.20f) else Color.White.copy(alpha = 0.06f))
                                .border(
                                    0.5.dp,
                                    if (isSortAlphabetical) Color(0xFFA855F7) else Color.White.copy(alpha = 0.12f),
                                    CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = "Sort A-Z",
                                tint = if (isSortAlphabetical) Color(0xFFA855F7) else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // --- Empty State ---
            if (filteredSongs.isEmpty()) {
                item {
                    EmptySongsView(
                        title = if (globalSearchQuery.isNotEmpty()) "No Matching Songs" else "No Local Songs Found",
                        subtitle = if (globalSearchQuery.isNotEmpty())
                            "Try searching with another song title, artist, or album."
                        else
                            "Scan your device for audio files or select a music folder from storage.",
                        buttonText = "Select Music Folder",
                        buttonIcon = Icons.Default.FolderOpen,
                        onButtonClick = { folderPickerLauncher.launch(null) }
                    )
                }
            } else {
                // --- Song List Items ---
                itemsIndexed(
                    items = filteredSongs,
                    key = { _, song -> if (song.id.isNotBlank()) song.id else song.path },
                    contentType = { _, _ -> "song_item" }
                ) { index, song ->
                    SongListItem(
                        song = song,
                        index = index,
                        viewModel = viewModel,
                        isFavorite = song.path in favoritePaths,
                        modifier = Modifier,
                        onClick = {
                            viewModel.playbackManager.setPlaybackOriginContext("library")
                            viewModel.playbackManager.setQueue(filteredSongs, index)
                            onSongSelected()
                        },
                        onMoreClick = { onMoreClick(song) }
                    )
                }
            }
        }
    }
}

// =========================================================================
// 3. ONLINE MUSIC LIBRARY VIEW
// =========================================================================

@Composable
fun OnlineMusicLibraryView(
    viewModel: MusicViewModel,
    onSongSelected: () -> Unit,
    onMoreClick: (Song) -> Unit,
    bottomPadding: Dp = 110.dp
) {
    val onlineSongs by viewModel.allOnlinePublishedSongs.collectAsStateWithLifecycle()
    val filteredOnlineSongs by viewModel.onlineLibraryFilteredSongs.collectAsStateWithLifecycle()
    val favoritePaths by viewModel.favoritePaths.collectAsStateWithLifecycle()
    val isLoading by viewModel.isOnlineLibraryLoading.collectAsStateWithLifecycle()
    val errorMsg by viewModel.onlineLibraryError.collectAsStateWithLifecycle()
    val globalSearchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()

    var selectedGenre by rememberSaveable { mutableStateOf("All") }
    val genres = remember {
        listOf("All", "Electronic", "Ambient", "Pop", "Rock", "Acoustic", "Hip-Hop", "R&B", "Jazz")
    }

    LaunchedEffect(Unit) {
        if (onlineSongs.isEmpty()) {
            viewModel.loadAllOnlinePublishedSongs()
        }
    }

    // Sync global search with online published library
    LaunchedEffect(globalSearchQuery) {
        if (globalSearchQuery.isNotBlank() || filteredOnlineSongs.size != onlineSongs.size) {
            viewModel.searchOnlinePublishedLibrary(globalSearchQuery)
        }
    }

    val displaySongs = remember(filteredOnlineSongs, onlineSongs, selectedGenre, globalSearchQuery) {
        val baseList = if (globalSearchQuery.isBlank()) {
            if (onlineSongs.isNotEmpty()) onlineSongs else filteredOnlineSongs
        } else {
            if (filteredOnlineSongs.isNotEmpty()) {
                filteredOnlineSongs
            } else {
                onlineSongs.filter {
                    it.title.contains(globalSearchQuery, ignoreCase = true) ||
                    it.artist.contains(globalSearchQuery, ignoreCase = true) ||
                    it.album.contains(globalSearchQuery, ignoreCase = true) ||
                    it.genre.contains(globalSearchQuery, ignoreCase = true)
                }
            }
        }
        val result = if (selectedGenre == "All") {
            baseList
        } else {
            baseList.filter {
                it.genre.equals(selectedGenre, ignoreCase = true) || it.genre.contains(selectedGenre, ignoreCase = true)
            }
        }
        if (result.size > 1) {
            result.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { (it.title ?: "").trim() })
        } else {
            result
        }
    }

    LiquidGlassPullToRefresh(
        isRefreshing = isLoading,
        onRefresh = { viewModel.loadAllOnlinePublishedSongs(force = true) }
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)
        ) {
            // --- Stats & Actions Bar ---
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Online Music",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "${displaySongs.size} cloud tracks",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.55f)
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF38BDF8)
                            )
                        }

                        // Refresh Catalog
                        IconButton(
                            onClick = { viewModel.loadAllOnlinePublishedSongs(force = true) },
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.06f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh Catalog",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // --- Genre Filter Chips ---
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(genres, key = { it }) { genre ->
                        val isSelected = genre == selectedGenre
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .then(
                                    if (isSelected) {
                                        Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF0284C7), Color(0xFF0EA5E9))))
                                    } else {
                                        Modifier.background(Color.White.copy(alpha = 0.05f))
                                    }
                                )
                                .border(
                                    1.dp,
                                    if (isSelected) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.10f),
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { selectedGenre = genre }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = genre,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.70f)
                            )
                        }
                    }
                }
            }

            // --- Network Offline / Error State ---
            if (errorMsg != null && displaySongs.isEmpty()) {
                item {
                    EmptySongsView(
                        title = "No Internet Connection",
                        subtitle = "Unable to load online music. Please check your connection and tap retry.",
                        buttonText = "Try Again",
                        buttonIcon = Icons.Default.Refresh,
                        onButtonClick = { viewModel.loadAllOnlinePublishedSongs(force = true) }
                    )
                }
            } else if (displaySongs.isEmpty() && !isLoading) {
                item {
                    EmptySongsView(
                        title = if (globalSearchQuery.isNotEmpty()) "No Matching Online Songs" else "No Online Songs Found",
                        subtitle = if (globalSearchQuery.isNotEmpty())
                            "No tracks found matching \"$globalSearchQuery\"."
                        else
                            "No songs available in the \"$selectedGenre\" genre.",
                        buttonText = "Refresh Catalog",
                        buttonIcon = Icons.Default.Refresh,
                        onButtonClick = {
                            viewModel.searchQuery.value = ""
                            selectedGenre = "All"
                            viewModel.loadAllOnlinePublishedSongs(force = true)
                        }
                    )
                }
            } else {
                // --- Online Song List Items ---
                itemsIndexed(
                    items = displaySongs,
                    key = { _, song -> if (song.id.isNotBlank()) song.id else song.path },
                    contentType = { _, _ -> "song_item" }
                ) { index, song ->
                    SongListItem(
                        song = song,
                        index = index,
                        viewModel = viewModel,
                        isFavorite = song.path in favoritePaths,
                        modifier = Modifier,
                        onClick = {
                            viewModel.playbackManager.setPlaybackOriginContext("library")
                            viewModel.playbackManager.setQueue(displaySongs, index)
                            onSongSelected()
                        },
                        onMoreClick = { onMoreClick(song) }
                    )
                }
            }
        }
    }
}

// =========================================================================
// 4. CLEAN EMPTY STATE COMPONENT
// =========================================================================

@Composable
fun EmptySongsView(
    title: String,
    subtitle: String,
    buttonText: String,
    buttonIcon: ImageVector,
    onButtonClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.06f))
                .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = buttonIcon,
                contentDescription = null,
                tint = Color(0xFFA855F7),
                modifier = Modifier.size(24.dp)
            )
        }

        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center
        )

        Text(
            text = subtitle,
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.55f),
            textAlign = TextAlign.Center,
            lineHeight = 16.sp
        )

        Button(
            onClick = onButtonClick,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF7C3AED),
                contentColor = Color.White
            ),
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Icon(imageVector = buttonIcon, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = buttonText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
