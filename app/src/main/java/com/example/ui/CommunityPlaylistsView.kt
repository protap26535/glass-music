package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import android.view.HapticFeedbackConstants
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.PublicPlaylist
import com.example.data.Song
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Format total playlist duration in "HH:MM:SS" or "MM:SS" or readable "X min"
 */
fun formatTotalPlaylistDuration(totalMillis: Long): String {
    if (totalMillis <= 0L) return "0:00"
    val totalSecs = totalMillis / 1000
    val hours = totalSecs / 3600
    val minutes = (totalSecs % 3600) / 60
    val seconds = totalSecs % 60
    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%d:%02d", minutes, seconds)
    }
}

/**
 * Creates a glowing, premium shimmer brush for loading skeleton placeholders.
 */
@Composable
fun rememberShimmerBrush(
    baseColor: Color = Color.White.copy(alpha = 0.05f),
    highlightColor: Color = Color.White.copy(alpha = 0.16f),
    durationMillis: Int = 1300
): Brush {
    val transition = rememberInfiniteTransition(label = "ShimmerTransition")
    val translateAnim by transition.animateFloat(
        initialValue = -300f,
        targetValue = 1300f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ShimmerTranslate"
    )

    return Brush.linearGradient(
        colors = listOf(
            baseColor,
            highlightColor,
            baseColor
        ),
        start = Offset(translateAnim - 300f, translateAnim - 300f),
        end = Offset(translateAnim, translateAnim)
    )
}

/**
 * Skeleton placeholder that mirrors the exact dimensions and hierarchy of a CommunityPlaylistCard.
 */
@Composable
fun CommunityPlaylistCardSkeleton(
    shimmerBrush: Brush = rememberShimmerBrush()
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.03f))
            .border(
                0.75.dp,
                Color.White.copy(alpha = 0.06f),
                RoundedCornerShape(18.dp)
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Square cover placeholder (66.dp)
        Box(
            modifier = Modifier
                .size(66.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(shimmerBrush)
        )

        Spacer(modifier = Modifier.width(14.dp))

        // Text & hierarchy placeholders
        Column(modifier = Modifier.weight(1f)) {
            // Playlist title placeholder
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .height(16.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(shimmerBrush)
            )

            Spacer(modifier = Modifier.height(7.dp))

            // Creator subtitle placeholder
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.48f)
                    .height(13.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(shimmerBrush)
            )

            Spacer(modifier = Modifier.height(7.dp))

            // Tracks & duration placeholder
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.35f)
                    .height(11.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(shimmerBrush)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Play button placeholder
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(shimmerBrush)
        )

        Spacer(modifier = Modifier.width(6.dp))

        // Options icon placeholder
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(shimmerBrush)
        )
    }
}

/**
 * Skeleton placeholder for individual track rows inside the Community Mix detail screen.
 */
@Composable
fun CommunityDetailTrackSkeleton(
    shimmerBrush: Brush = rememberShimmerBrush()
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.03f))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Track number placeholder
        Box(
            modifier = Modifier
                .width(20.dp)
                .height(12.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(shimmerBrush)
        )

        Spacer(modifier = Modifier.width(8.dp))

        // Artwork thumbnail (44.dp)
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(shimmerBrush)
        )

        Spacer(modifier = Modifier.width(12.dp))

        // Title and artist placeholders
        Column(modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.65f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(shimmerBrush)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.4f)
                    .height(11.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(shimmerBrush)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Duration placeholder
        Box(
            modifier = Modifier
                .width(32.dp)
                .height(11.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(shimmerBrush)
        )
    }
}

@Composable
fun CommunityPlaylistsView(
    viewModel: MusicViewModel,
    onSongSelected: () -> Unit,
    onOpenAuth: () -> Unit = {},
    onDetailOpenChanged: (Boolean) -> Unit = {},
    isBackEnabled: Boolean = true
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val communityPlaylists by viewModel.communityPlaylists.collectAsStateWithLifecycle()
    val isCommunityLoading by viewModel.isCommunityLoading.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val localSongs by viewModel.allSongs.collectAsStateWithLifecycle()
    val onlineSongs by viewModel.allOnlinePublishedSongs.collectAsStateWithLifecycle()
    val isOnlineLibraryLoading by viewModel.isOnlineLibraryLoading.collectAsStateWithLifecycle()

    // Deduplicated cloud catalog specifically for community playlist creation/editing
    val cloudCatalogSongs = remember(onlineSongs) {
        CommunityPlaylistEditorLogic.deduplicateSongs(onlineSongs)
    }

    // Combined songs prioritizing published cloud catalog for detail fallback resolution
    val allSongs = remember(localSongs, onlineSongs) {
        val list = mutableListOf<Song>()
        list.addAll(onlineSongs)
        localSongs.forEach { s ->
            if (list.none { it.id == s.id && s.id.isNotBlank() }) {
                list.add(s)
            }
        }
        list
    }

    // Cache of playlist durations calculated from songs
    val playlistDurations = remember { mutableStateMapOf<String, Long>() }

    // Precalculate durations for known playlists if they contain embedded songs
    LaunchedEffect(communityPlaylists) {
        communityPlaylists.forEach { p ->
            if (p.songs.isNotEmpty()) {
                val dur = p.songs.sumOf { it.duration }
                playlistDurations[p.id] = dur
            }
        }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var playlistToEdit by remember { mutableStateOf<PublicPlaylist?>(null) }
    var expandedPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedPlaylist by remember { mutableStateOf<PublicPlaylist?>(null) }
    var expandedPlaylistSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var isLoadingSongs by remember { mutableStateOf(false) }

    val latestOnDetailOpenChanged by rememberUpdatedState(onDetailOpenChanged)
    LaunchedEffect(expandedPlaylistId, expandedPlaylist) {
        latestOnDetailOpenChanged(expandedPlaylistId != null || expandedPlaylist != null)
    }
    DisposableEffect(Unit) {
        onDispose { latestOnDetailOpenChanged(false) }
    }

    LaunchedEffect(Unit) {
        viewModel.loadCommunityPlaylists()
    }

    LaunchedEffect(expandedPlaylistId, communityPlaylists) {
        val targetId = expandedPlaylistId
        if (targetId != null && expandedPlaylist?.id != targetId) {
            val found = communityPlaylists.firstOrNull { it.id == targetId }
            if (found != null) {
                expandedPlaylist = found
                isLoadingSongs = true
                val fetchedSongs = viewModel.communityRepository.fetchPlaylistSongs(found.id, onlineSongs)
                val resolved = fetchedSongs.ifEmpty {
                    allSongs.filter { s -> found.songs.any { ps -> ps.id == s.id } }
                }
                expandedPlaylistSongs = resolved
                if (resolved.isNotEmpty()) {
                    playlistDurations[found.id] = resolved.sumOf { it.duration }
                }
                isLoadingSongs = false
            }
        } else if (targetId == null && expandedPlaylist != null) {
            expandedPlaylist = null
        }
    }

    if (expandedPlaylist != null) {
        val currentExpanded = expandedPlaylist!!
        val isOwner = currentUser?.uid == currentExpanded.ownerUid
        val totalExpandedDuration = remember(expandedPlaylistSongs) {
            expandedPlaylistSongs.sumOf { it.duration }
        }

        val view = LocalView.current
        val shimmer = rememberShimmerBrush()
        var detailSearchQuery by rememberSaveable(currentExpanded.id) { mutableStateOf("") }
        var isDetailReorderMode by remember { mutableStateOf(false) }

        // BackHandler to smoothly return to Community Mix list
        BackHandler(enabled = isBackEnabled) {
            expandedPlaylistId = null
            expandedPlaylist = null
        }

        val filteredDetailSongs = remember(expandedPlaylistSongs, detailSearchQuery) {
            if (detailSearchQuery.isBlank()) {
                expandedPlaylistSongs
            } else {
                expandedPlaylistSongs.filter {
                    it.title.contains(detailSearchQuery, ignoreCase = true) ||
                    it.artist.contains(detailSearchQuery, ignoreCase = true) ||
                    it.album.contains(detailSearchQuery, ignoreCase = true)
                }
            }
        }

        val formattedExpandedDuration = remember(totalExpandedDuration) {
            val totalSecs = totalExpandedDuration / 1000
            val hrs = totalSecs / 3600
            val mins = (totalSecs % 3600) / 60
            if (hrs > 0) {
                String.format("%dh %dm", hrs, mins)
            } else {
                String.format("%dm", mins)
            }
        }

        // Detailed songs view for Community Mix matching Custom Playlist page exactly
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top Action Bar
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AnimatedTactileIconButton(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        onClick = {
                            expandedPlaylistId = null
                            expandedPlaylist = null
                        },
                        iconSize = 24.dp
                    )

                    Text(
                        text = "Community Mix",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Save to My Playlists Action
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                viewModel.saveCommunityPlaylistToLocal(currentExpanded, expandedPlaylistSongs) { success, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.PlaylistAdd,
                                contentDescription = "Save to My Playlists",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        // Share action
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                val shareLink = viewModel.communityRepository.generateShareLink(
                                    "playlist",
                                    currentExpanded.id,
                                    currentExpanded.name
                                )
                                val sendIntent = Intent().apply {
                                    action = Intent.ACTION_SEND
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Check out '${currentExpanded.name}' on Remix Glass Music: $shareLink"
                                    )
                                    type = "text/plain"
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Playlist"))
                                com.example.firebase.FirebaseManager.logShare("playlist", currentExpanded.id)
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Share,
                                contentDescription = "Share",
                                tint = Color(0xFFA78BFA),
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (isOwner) {
                            AnimatedTactileIconButton(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit Playlist",
                                onClick = {
                                    playlistToEdit = currentExpanded
                                },
                                iconSize = 22.dp,
                                rotationDeg = 20f
                            )
                        }
                    }
                }
            }

            // Header Card (Liquid Glass)
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(cornerRadius = 24.dp, alpha = 0.08f)
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Large square playlist cover
                        Box(
                            modifier = Modifier
                                .size(110.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF7C3AED), Color(0xFF2563EB))
                                    )
                                )
                                .shadow(elevation = 8.dp, shape = RoundedCornerShape(16.dp))
                                .clickable(enabled = isOwner) {
                                    playlistToEdit = currentExpanded
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (!currentExpanded.coverUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = ImageRequest.Builder(LocalContext.current)
                                        .data(currentExpanded.coverUrl)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = currentExpanded.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.QueueMusic,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(44.dp)
                                    )
                                }
                            }

                            // Camera/cover indicator when owner
                            if (isOwner) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.28f))
                                        .padding(6.dp),
                                    contentAlignment = Alignment.BottomEnd
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PhotoCamera,
                                        contentDescription = "Change Cover",
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentExpanded.name,
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(2.dp))

                            Text(
                                text = "Curated by ${currentExpanded.ownerName}",
                                color = Color(0xFFA78BFA),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(3.dp))

                            val displayDuration = if (totalExpandedDuration > 0L) formattedExpandedDuration else "${currentExpanded.songCount} tracks"
                            Text(
                                text = "$displayDuration • ${expandedPlaylistSongs.size.coerceAtLeast(currentExpanded.songCount)} tracks",
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 13.sp
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Main Play Button
                                IconButton(
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                        if (expandedPlaylistSongs.isNotEmpty()) {
                                            viewModel.playCommunityPlaylist(currentExpanded)
                                            onSongSelected()
                                        } else {
                                            Toast.makeText(context, "Playlist is empty!", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFC084FC))
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.Black)
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                // Shuffle Button
                                IconButton(
                                    onClick = {
                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                        if (expandedPlaylistSongs.isNotEmpty()) {
                                            viewModel.playbackManager.setPlaybackOriginContext("playlist", currentExpanded.id, currentExpanded.name)
                                            viewModel.playbackManager.setQueue(expandedPlaylistSongs.shuffled(), 0, autoPlay = true)
                                            onSongSelected()
                                        } else {
                                            Toast.makeText(context, "Playlist is empty!", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.1f))
                                        .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                                ) {
                                    Icon(
                                        Icons.Default.Shuffle,
                                        contentDescription = "Shuffle",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Action Row: Add Queue + Play Next
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            if (expandedPlaylistSongs.isNotEmpty()) {
                                expandedPlaylistSongs.forEach { viewModel.playbackManager.addToQueue(it) }
                                Toast.makeText(context, "Added ${expandedPlaylistSongs.size} songs to queue", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "No songs in playlist to add", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Queue, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Queue", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            if (expandedPlaylistSongs.isNotEmpty()) {
                                val reversed = expandedPlaylistSongs.reversed()
                                reversed.forEach { viewModel.playbackManager.playNext(it) }
                                Toast.makeText(context, "${expandedPlaylistSongs.size} songs set to play next", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "No songs in playlist to play next", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play Next", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Search / Add / Reorder area
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Search Inside Playlist
                    OutlinedTextField(
                        value = detailSearchQuery,
                        onValueChange = { detailSearchQuery = it },
                        placeholder = { Text("Search songs in playlist...", color = Color.White.copy(alpha = 0.4f), fontSize = 12.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
                        },
                        trailingIcon = {
                            if (detailSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { detailSearchQuery = "" }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear", tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(14.dp))
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.White.copy(alpha = 0.05f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )

                    if (isOwner) {
                        Spacer(modifier = Modifier.width(8.dp))

                        // Add Songs trigger (opens edit dialog)
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                playlistToEdit = currentExpanded
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFC084FC).copy(alpha = 0.15f))
                        ) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = "Add Songs", tint = Color(0xFFC084FC))
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Reorder Mode toggle
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                isDetailReorderMode = !isDetailReorderMode
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDetailReorderMode) Color(0xFFC084FC) else Color.White.copy(alpha = 0.08f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = "Reorder",
                                tint = if (isDetailReorderMode) Color.Black else Color.White
                            )
                        }
                    }
                }
            }

            // Playlist Tracks List or Loading/Empty State
            if (isLoadingSongs) {
                items(6) {
                    CommunityDetailTrackSkeleton(shimmerBrush = shimmer)
                }
            } else if (filteredDetailSongs.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (detailSearchQuery.isNotEmpty()) "No matching tracks found" else "Playlist is empty",
                            color = Color.White.copy(alpha = 0.4f),
                            fontSize = 14.sp
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = filteredDetailSongs,
                    key = { index, song -> "${if (song.id.isNotBlank()) song.id else song.path}_$index" }
                ) { index, song ->
                    val itemId = "${if (song.id.isNotBlank()) song.id else song.path}_$index"

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .staggeredEntranceEffect(index = index, offsetY = 14.dp, key = "community:$itemId")
                            .liquidGlass(cornerRadius = 16.dp, alpha = 0.06f)
                            .clickable {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                viewModel.playbackManager.setPlaybackOriginContext("playlist", currentExpanded.id, currentExpanded.name)
                                viewModel.playbackManager.setQueue(filteredDetailSongs, index, autoPlay = true)
                                onSongSelected()
                            }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${index + 1}",
                            color = Color.White.copy(alpha = 0.4f),
                            fontSize = 12.sp,
                            modifier = Modifier.width(24.dp),
                            textAlign = TextAlign.Center
                        )

                        // Artwork thumbnail
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF334155)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!song.artworkUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = song.artworkUri,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White)
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = song.artist,
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Reorder controls when reorder mode is active (owner only)
                        if (isDetailReorderMode && isOwner) {
                            IconButton(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    val mutableList = expandedPlaylistSongs.toMutableList()
                                    if (index > 0 && index < mutableList.size) {
                                        val item = mutableList.removeAt(index)
                                        mutableList.add(index - 1, item)
                                        expandedPlaylistSongs = mutableList
                                        viewModel.updateCommunityPlaylist(
                                            playlistId = currentExpanded.id,
                                            name = currentExpanded.name,
                                            description = currentExpanded.description,
                                            coverUrl = currentExpanded.coverUrl,
                                            songs = mutableList
                                        ) { _, _ -> }
                                    }
                                },
                                enabled = index > 0,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.ArrowUpward,
                                    contentDescription = "Move Up",
                                    tint = if (index > 0) Color.White else Color.White.copy(alpha = 0.2f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    val mutableList = expandedPlaylistSongs.toMutableList()
                                    if (index < mutableList.size - 1) {
                                        val item = mutableList.removeAt(index)
                                        mutableList.add(index + 1, item)
                                        expandedPlaylistSongs = mutableList
                                        viewModel.updateCommunityPlaylist(
                                            playlistId = currentExpanded.id,
                                            name = currentExpanded.name,
                                            description = currentExpanded.description,
                                            coverUrl = currentExpanded.coverUrl,
                                            songs = mutableList
                                        ) { _, _ -> }
                                    }
                                },
                                enabled = index < filteredDetailSongs.size - 1,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.ArrowDownward,
                                    contentDescription = "Move Down",
                                    tint = if (index < filteredDetailSongs.size - 1) Color.White else Color.White.copy(alpha = 0.2f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else if (isOwner) {
                            // Delete/remove from community playlist (owner only)
                            IconButton(onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                val mutableList = expandedPlaylistSongs.toMutableList()
                                val songToRemove = filteredDetailSongs.getOrNull(index)
                                if (songToRemove != null) {
                                    mutableList.removeAll { it.id == songToRemove.id || it.path == songToRemove.path }
                                    expandedPlaylistSongs = mutableList
                                    viewModel.updateCommunityPlaylist(
                                        playlistId = currentExpanded.id,
                                        name = currentExpanded.name,
                                        description = currentExpanded.description,
                                        coverUrl = currentExpanded.coverUrl,
                                        songs = mutableList
                                    ) { success, _ ->
                                        if (success) {
                                            Toast.makeText(context, "Removed from playlist", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Remove",
                                    tint = Color.Red.copy(alpha = 0.6f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            Text(
                                text = song.formattedDuration,
                                color = Color.White.copy(alpha = 0.5f),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    } else {
        // List of all Community Playlists
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            // Action Banner: Share a Public Playlist
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF6D28D9).copy(alpha = 0.65f), Color(0xFF4F46E5).copy(alpha = 0.65f))
                        )
                    )
                    .border(
                        1.dp,
                        Brush.horizontalGradient(listOf(Color(0xFFA78BFA).copy(alpha = 0.4f), Color(0xFF818CF8).copy(alpha = 0.2f))),
                        RoundedCornerShape(18.dp)
                    )
                    .clickable {
                        if (currentUser == null) {
                            Toast.makeText(context, "Please sign in to publish a community playlist", Toast.LENGTH_SHORT).show()
                            onOpenAuth()
                        } else {
                            showCreateDialog = true
                        }
                    }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFF8B5CF6), Color(0xFF6366F1)))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Share a Public Playlist",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Publish your custom mix for all listeners worldwide",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }

                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.7f))
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Refresh & Count Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${communityPlaylists.size} Community Mixes",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF8B5CF6).copy(alpha = 0.25f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "CLOUD",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFA78BFA)
                        )
                    }
                }

                IconButton(
                    onClick = { viewModel.loadCommunityPlaylists() },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Refresh",
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (isCommunityLoading) {
                // Shimmer skeleton loaders for community playlist cards while fetching
                val shimmer = rememberShimmerBrush()
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    items(6) {
                        CommunityPlaylistCardSkeleton(shimmerBrush = shimmer)
                    }
                }
            } else if (communityPlaylists.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 60.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.05f))
                                .border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.LibraryMusic,
                                contentDescription = null,
                                tint = Color(0xFFA78BFA).copy(alpha = 0.6f),
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            "No community playlists yet",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            "Be the first to publish a public playlist to the cloud!",
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    items(communityPlaylists, key = { it.id }) { playlist ->
                        CommunityPlaylistCard(
                            playlist = playlist,
                            durationMillis = playlistDurations[playlist.id] ?: 0L,
                            isOwner = currentUser?.uid == playlist.ownerUid,
                            onPlay = {
                                viewModel.playCommunityPlaylist(playlist)
                                onSongSelected()
                            },
                            onOpen = {
                                expandedPlaylistId = playlist.id
                                expandedPlaylist = playlist
                                isLoadingSongs = true
                                coroutineScope.launch {
                                    val fetchedSongs = viewModel.communityRepository.fetchPlaylistSongs(playlist.id, onlineSongs)
                                    val resolved = fetchedSongs.ifEmpty {
                                        allSongs.filter { s -> playlist.songs.any { ps -> ps.id == s.id } }
                                    }
                                    expandedPlaylistSongs = resolved
                                    if (resolved.isNotEmpty()) {
                                        playlistDurations[playlist.id] = resolved.sumOf { it.duration }
                                    }
                                    isLoadingSongs = false
                                }
                            },
                            onShare = {
                                val shareLink = viewModel.communityRepository.generateShareLink(
                                    "playlist",
                                    playlist.id,
                                    playlist.name
                                )
                                val sendIntent = Intent().apply {
                                    action = Intent.ACTION_SEND
                                    putExtra(Intent.EXTRA_TEXT, "Listen to '${playlist.name}' on Remix Glass Music: $shareLink")
                                    type = "text/plain"
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Playlist"))
                                com.example.firebase.FirebaseManager.logShare("playlist", playlist.id)
                            },
                            onDelete = {
                                viewModel.deleteCommunityPlaylist(playlist.id) { success, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // Create Community Playlist Dialog
    if (showCreateDialog) {
        CreateOrEditCommunityPlaylistDialog(
            allSongs = cloudCatalogSongs,
            initialPlaylist = null,
            initialSongs = emptyList(),
            isCatalogLoading = isOnlineLibraryLoading,
            onRefreshCatalog = { viewModel.loadAllOnlinePublishedSongs(force = true) },
            viewModel = viewModel,
            onDismiss = { showCreateDialog = false },
            onSave = { name, desc, coverUrl, songs, onComplete ->
                viewModel.createCommunityPlaylist(
                    name = name,
                    description = desc,
                    coverUrl = coverUrl,
                    isPublic = true,
                    songs = songs
                ) { success, msg ->
                    onComplete(success, msg)
                    if (success) {
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        showCreateDialog = false
                    }
                }
            }
        )
    }

    // Edit Community Playlist Dialog
    if (playlistToEdit != null) {
        val toEdit = playlistToEdit!!
        val preloadedSongs = remember(toEdit, expandedPlaylist?.id, expandedPlaylistSongs) {
            when {
                toEdit.songs.isNotEmpty() -> toEdit.songs
                expandedPlaylist?.id == toEdit.id -> expandedPlaylistSongs
                else -> emptyList()
            }
        }
        CreateOrEditCommunityPlaylistDialog(
            allSongs = cloudCatalogSongs,
            initialPlaylist = toEdit,
            initialSongs = preloadedSongs,
            isCatalogLoading = isOnlineLibraryLoading,
            onRefreshCatalog = { viewModel.loadAllOnlinePublishedSongs(force = true) },
            viewModel = viewModel,
            onDismiss = { playlistToEdit = null },
            onSave = { name, desc, coverUrl, songs, onComplete ->
                viewModel.updateCommunityPlaylist(
                    playlistId = toEdit.id,
                    name = name,
                    description = desc,
                    coverUrl = coverUrl,
                    songs = songs
                ) { success, msg ->
                    onComplete(success, msg)
                    if (success) {
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        playlistToEdit = null
                        if (expandedPlaylist?.id == toEdit.id) {
                            expandedPlaylist = toEdit.copy(
                                name = name,
                                description = desc,
                                coverUrl = coverUrl,
                                songCount = songs.size,
                                songs = songs
                            )
                            expandedPlaylistSongs = songs
                        }
                    }
                }
            }
        )
    }
}

/**
 * Polished Community Playlist Card
 * [ COVER ]  Playlist Name
 *            By Creator
 *            X tracks • HH:MM
 *                                  [Play]
 *                                  [...]
 */
@Composable
fun CommunityPlaylistCard(
    playlist: PublicPlaylist,
    durationMillis: Long = 0L,
    isOwner: Boolean,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var showOptionsMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.06f),
                        Color.White.copy(alpha = 0.02f)
                    )
                )
            )
            .border(
                0.75.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.05f)
                    )
                ),
                RoundedCornerShape(18.dp)
            )
            .clickable { onOpen() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // --- 1. COVER IMAGE (Square, rounded corners, real image with graceful fallback) ---
        Box(
            modifier = Modifier
                .size(66.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF7C3AED), Color(0xFF2563EB))
                    )
                )
                .shadow(elevation = 4.dp, shape = RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (!playlist.coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(playlist.coverUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = playlist.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Default.QueueMusic,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Public indicator badge overlay on cover
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 3.dp, vertical = 1.dp)
            ) {
                Icon(
                    Icons.Default.Public,
                    contentDescription = "Public",
                    tint = Color(0xFFA78BFA),
                    modifier = Modifier.size(10.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        // --- 2. HIERARCHY: Playlist name → Creator → Track count / duration ---
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = "By ${playlist.ownerName}",
                color = Color(0xFFA78BFA),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            val durationText = if (durationMillis > 0L) " • ${formatTotalPlaylistDuration(durationMillis)}" else ""
            Text(
                text = "${playlist.songCount} tracks$durationText",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!playlist.description.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = playlist.description,
                    color = Color.White.copy(alpha = 0.4f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        // --- 3. ACTIONS: Play button + Options dropdown ---
        // Play Button
        IconButton(
            onClick = onPlay,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF7C3AED), Color(0xFF6366F1))
                    )
                )
                .shadow(2.dp, CircleShape)
        ) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = "Play",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        // More Options Button with DropdownMenu
        Box {
            IconButton(
                onClick = { showOptionsMenu = true },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = "More options",
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }

            DropdownMenu(
                expanded = showOptionsMenu,
                onDismissRequest = { showOptionsMenu = false },
                modifier = Modifier
                    .background(Color(0xFF1E293B))
                    .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
            ) {
                DropdownMenuItem(
                    text = { Text("Play All", color = Color.White) },
                    leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFFA78BFA)) },
                    onClick = {
                        showOptionsMenu = false
                        onPlay()
                    }
                )
                DropdownMenuItem(
                    text = { Text("View Tracks", color = Color.White) },
                    leadingIcon = { Icon(Icons.Default.QueueMusic, contentDescription = null, tint = Color(0xFF38BDF8)) },
                    onClick = {
                        showOptionsMenu = false
                        onOpen()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Share Link", color = Color.White) },
                    leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null, tint = Color(0xFFA78BFA)) },
                    onClick = {
                        showOptionsMenu = false
                        onShare()
                    }
                )
                if (isOwner) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                    DropdownMenuItem(
                        text = { Text("Delete Playlist", color = Color(0xFFEF4444)) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF4444)) },
                        onClick = {
                            showOptionsMenu = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

/**
 * Full-featured Create or Edit Community Playlist Dialog.
 * Structured with a pinned header, single unified LazyColumn body (eliminating nested scroll conflicts),
 * and a pinned non-overlapping bottom action bar that respects safe areas and IME keyboard insets.
 */
@Composable
fun CreateOrEditCommunityPlaylistDialog(
    allSongs: List<Song>,
    initialPlaylist: PublicPlaylist? = null,
    initialSongs: List<Song> = initialPlaylist?.songs ?: emptyList(),
    isCatalogLoading: Boolean = false,
    onRefreshCatalog: () -> Unit = {},
    viewModel: MusicViewModel,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        description: String?,
        coverUrl: String?,
        songs: List<Song>,
        onComplete: (Boolean, String) -> Unit
    ) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()

    var name by remember(initialPlaylist?.id) { mutableStateOf(initialPlaylist?.name ?: "") }
    var description by remember(initialPlaylist?.id) { mutableStateOf(initialPlaylist?.description ?: "") }
    var searchQuery by rememberSaveable(initialPlaylist?.id) { mutableStateOf("") }

    var selectedSongs by remember(initialPlaylist?.id) {
        mutableStateOf(CommunityPlaylistEditorLogic.deduplicateSongs(initialSongs))
    }

    // Ensure cloud catalog is loaded if opened before visiting Online Songs
    LaunchedEffect(Unit) {
        if (allSongs.isEmpty()) {
            onRefreshCatalog()
        }
    }

    // Hydrate existing playlist tracks when editing if caller didn't pre-populate them
    LaunchedEffect(initialPlaylist?.id) {
        if (initialPlaylist != null && selectedSongs.isEmpty()) {
            val fetched = viewModel.communityRepository.fetchPlaylistSongs(initialPlaylist.id, allSongs)
            if (fetched.isNotEmpty()) {
                selectedSongs = CommunityPlaylistEditorLogic.deduplicateSongs(fetched)
            }
        }
    }

    var customCoverUrl by remember(initialPlaylist?.id) { mutableStateOf(initialPlaylist?.coverUrl ?: "") }
    var isUploadingCover by remember { mutableStateOf(false) }
    var coverErrorMessage by remember { mutableStateOf<String?>(null) }
    var isPublishing by remember { mutableStateOf(false) }
    var publishErrorMessage by remember { mutableStateOf<String?>(null) }

    // Undo buffer for accidental track removal from Selected Tracks
    var recentlyRemoved by remember { mutableStateOf<Pair<Song, Int>?>(null) }
    var selectionFeedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    LaunchedEffect(recentlyRemoved) {
        if (recentlyRemoved != null) {
            delay(4500L)
            recentlyRemoved = null
        }
    }

    LaunchedEffect(selectionFeedback) {
        if (selectionFeedback != null) {
            delay(2000L)
            selectionFeedback = null
        }
    }

    // Cover image picker contract
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                isUploadingCover = true
                coverErrorMessage = null
                try {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }
                    if (bytes != null && bytes.isNotEmpty()) {
                        val fileName = "custom_${System.currentTimeMillis()}.jpg"
                        val uploadResult = viewModel.communityRepository.uploadPlaylistCover(
                            bytes = bytes,
                            fileName = fileName,
                            mimeType = "image/jpeg"
                        )
                        if (uploadResult.isSuccess) {
                            val uploadedUrl = uploadResult.getOrNull()
                            if (!uploadedUrl.isNullOrBlank()) {
                                customCoverUrl = uploadedUrl
                                Toast.makeText(context, "Cover uploaded successfully!", Toast.LENGTH_SHORT).show()
                            } else {
                                coverErrorMessage = "Cover upload returned an empty URL."
                            }
                        } else {
                            val err = uploadResult.exceptionOrNull()?.message ?: "Upload failed"
                            coverErrorMessage = "Cover upload failed: $err"
                            Toast.makeText(context, coverErrorMessage, Toast.LENGTH_LONG).show()
                        }
                    } else {
                        coverErrorMessage = "Selected image file was empty or unreadable."
                    }
                } catch (t: Throwable) {
                    coverErrorMessage = "Error reading image: ${t.message ?: "Unknown error"}"
                    Toast.makeText(context, coverErrorMessage, Toast.LENGTH_SHORT).show()
                } finally {
                    isUploadingCover = false
                }
            }
        }
    }

    val dedupedCatalog = remember(allSongs) {
        CommunityPlaylistEditorLogic.deduplicateSongs(allSongs)
    }

    val selectedSongKeys by remember {
        derivedStateOf {
            selectedSongs.mapTo(HashSet(selectedSongs.size)) {
                CommunityPlaylistEditorLogic.stableSongKey(it)
            }
        }
    }

    val totalSelectedDurationMs by remember {
        derivedStateOf {
            CommunityPlaylistEditorLogic.totalDurationMs(selectedSongs)
        }
    }

    val effectiveCoverUrl by remember {
        derivedStateOf {
            if (customCoverUrl.isNotBlank()) {
                customCoverUrl
            } else {
                selectedSongs.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri
            }
        }
    }

    val filteredSongs by remember(dedupedCatalog) {
        derivedStateOf {
            CommunityPlaylistEditorLogic.filterCloudSongs(dedupedCatalog, searchQuery)
        }
    }

    val canPublishNow = CommunityPlaylistEditorLogic.canPublish(
        name = name,
        selectedSongs = selectedSongs,
        isUploadingCover = isUploadingCover,
        isPublishing = isPublishing
    )
    val validationHint = remember(name, selectedSongs) {
        CommunityPlaylistEditorLogic.validationHint(name, selectedSongs)
    }
    val canDismissDialog = !isPublishing && !isUploadingCover

    val toggleCloudSong: (Song) -> Unit = remember {
        { song ->
            if (!isPublishing) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                val result = CommunityPlaylistEditorLogic.toggleSong(selectedSongs, song)
                selectedSongs = result.songs
                publishErrorMessage = null
                recentlyRemoved = null
                selectionFeedback = if (result.added) {
                    "Added \"${song.title}\"" to true
                } else {
                    "Removed \"${song.title}\"" to false
                }
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (canDismissDialog) {
                onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = canDismissDialog,
            dismissOnClickOutside = canDismissDialog
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .fillMaxHeight(0.92f)
                    .testTag("publish_community_playlist_dialog")
                    .liquidGlass(cornerRadius = 26.dp, alpha = 0.22f, level = GlassLevel.FLOATING, refractBackdrop = false),
                color = Color.Transparent,
                shape = RoundedCornerShape(26.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // =====================================================
                    // 1. PINNED HEADER BAR
                    // =====================================================
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.06f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .padding(start = 20.dp, end = 10.dp, top = 14.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (initialPlaylist != null) "Edit Community Playlist" else "Publish Community Playlist",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (selectedSongs.isEmpty()) {
                                    "Pick cloud tracks to build your mix"
                                } else {
                                    val trackWord = if (selectedSongs.size == 1) "track" else "tracks"
                                    "${selectedSongs.size} $trackWord • ${formatTotalPlaylistDuration(totalSelectedDurationMs)}"
                                },
                                color = Color(0xFFA78BFA).copy(alpha = 0.9f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = {
                                if (canDismissDialog) onDismiss()
                            },
                            enabled = canDismissDialog,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("publish_dialog_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = if (canDismissDialog) Color.White.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.3f)
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.09f))

                    // =====================================================
                    // 2. SINGLE UNIFIED SCROLLABLE BODY (NO NESTED SCROLL)
                    // =====================================================
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("publish_dialog_scroll_body"),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // --- A. COVER SELECTION CARD ---
                        item(key = "cover_section") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(80.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(Color(0xFF7C3AED), Color(0xFF2563EB))
                                                )
                                            )
                                            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(14.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isUploadingCover) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(28.dp),
                                                color = Color.White,
                                                strokeWidth = 2.5.dp
                                            )
                                        } else if (!effectiveCoverUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(LocalContext.current)
                                                    .data(effectiveCoverUrl)
                                                    .crossfade(true)
                                                    .build(),
                                                contentDescription = "Playlist cover preview",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    Icons.Default.QueueMusic,
                                                    contentDescription = null,
                                                    tint = Color.White.copy(alpha = 0.85f),
                                                    modifier = Modifier.size(30.dp)
                                                )
                                                Text(
                                                    "No Cover",
                                                    fontSize = 9.sp,
                                                    color = Color.White.copy(alpha = 0.65f)
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(14.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (effectiveCoverUrl.isNullOrBlank()) "Choose Playlist Cover" else "Playlist Cover",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = when {
                                                isUploadingCover -> "Uploading cover image..."
                                                customCoverUrl.isNotBlank() -> "Custom cover uploaded"
                                                !effectiveCoverUrl.isNullOrBlank() -> "Using first selected track artwork"
                                                else -> "Upload image or auto-use first track art"
                                            },
                                            color = Color.White.copy(alpha = 0.58f),
                                            fontSize = 11.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )

                                        Spacer(modifier = Modifier.height(8.dp))

                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Button(
                                                onClick = { imagePicker.launch("image/*") },
                                                enabled = !isUploadingCover && !isPublishing,
                                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier.heightIn(min = 36.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.CloudUpload,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    if (customCoverUrl.isNotBlank()) "Change" else "Upload",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }

                                            if (customCoverUrl.isNotBlank()) {
                                                OutlinedButton(
                                                    onClick = {
                                                        customCoverUrl = ""
                                                        coverErrorMessage = null
                                                    },
                                                    enabled = !isUploadingCover && !isPublishing,
                                                    shape = RoundedCornerShape(10.dp),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White.copy(alpha = 0.8f)),
                                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                                    modifier = Modifier.heightIn(min = 36.dp)
                                                ) {
                                                    Text("Reset", fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                }

                                AnimatedVisibility(visible = coverErrorMessage != null) {
                                    Text(
                                        text = coverErrorMessage.orEmpty(),
                                        color = Color(0xFFFCA5A5),
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                }
                            }
                        }

                        // --- B. PLAYLIST METADATA INPUTS ---
                        item(key = "metadata_fields") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = name,
                                    onValueChange = {
                                        name = it
                                        publishErrorMessage = null
                                    },
                                    enabled = !isPublishing,
                                    label = { Text("Playlist Name *", color = Color.White.copy(alpha = 0.7f)) },
                                    placeholder = { Text("e.g. Midnight Liquid Vibes", color = Color.White.copy(alpha = 0.35f)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        disabledTextColor = Color.White.copy(alpha = 0.6f),
                                        focusedBorderColor = Color(0xFF8B5CF6),
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                        focusedContainerColor = Color.White.copy(alpha = 0.04f),
                                        unfocusedContainerColor = Color.White.copy(alpha = 0.02f)
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("playlist_name_input")
                                )

                                OutlinedTextField(
                                    value = description,
                                    onValueChange = {
                                        description = it
                                        publishErrorMessage = null
                                    },
                                    enabled = !isPublishing,
                                    label = { Text("Description (Optional)", color = Color.White.copy(alpha = 0.7f)) },
                                    placeholder = { Text("Tell listeners the mood or vibe...", color = Color.White.copy(alpha = 0.35f)) },
                                    minLines = 1,
                                    maxLines = 3,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        disabledTextColor = Color.White.copy(alpha = 0.6f),
                                        focusedBorderColor = Color(0xFF8B5CF6),
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                        focusedContainerColor = Color.White.copy(alpha = 0.04f),
                                        unfocusedContainerColor = Color.White.copy(alpha = 0.02f)
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("playlist_description_input")
                                )
                            }
                        }

                        // --- C. SELECTED TRACKS SECTION HEADER + UNDO BANNER ---
                        item(key = "selected_tracks_header") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Selected Tracks",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    if (selectedSongs.isNotEmpty()) Color(0xFF7C3AED).copy(alpha = 0.28f)
                                                    else Color.White.copy(alpha = 0.08f)
                                                )
                                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "${selectedSongs.size}",
                                                color = if (selectedSongs.isNotEmpty()) Color(0xFFC4B5FD) else Color.White.copy(alpha = 0.6f),
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    if (selectedSongs.isNotEmpty()) {
                                        Text(
                                            text = "Total ${formatTotalPlaylistDuration(totalSelectedDurationMs)}",
                                            color = Color(0xFFA78BFA),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.testTag("selected_tracks_total_duration")
                                        )
                                    }
                                }

                                AnimatedVisibility(
                                    visible = recentlyRemoved != null,
                                    enter = fadeIn() + expandVertically(),
                                    exit = fadeOut() + shrinkVertically()
                                ) {
                                    recentlyRemoved?.let { (removedSong, removedIdx) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 8.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF1E293B))
                                                .border(1.dp, Color(0xFFA78BFA).copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Removed \"${removedSong.title}\"",
                                                color = Color.White.copy(alpha = 0.88f),
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            TextButton(
                                                onClick = {
                                                    selectedSongs = CommunityPlaylistEditorLogic.restoreSongAt(
                                                        selectedSongs,
                                                        removedSong,
                                                        removedIdx
                                                    )
                                                    recentlyRemoved = null
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 32.dp)
                                                    .testTag("undo_remove_track_button")
                                            ) {
                                                Text(
                                                    text = "Undo",
                                                    color = Color(0xFFC084FC),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // --- D. SELECTED TRACKS ITEMS OR EMPTY STATE ---
                        if (selectedSongs.isEmpty()) {
                            item(key = "selected_tracks_empty") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = 0.035f))
                                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                                        .padding(horizontal = 14.dp, vertical = 14.dp)
                                ) {
                                    Text(
                                        text = "No songs added yet. Search and tap songs from the Cloud Library below.",
                                        color = Color.White.copy(alpha = 0.55f),
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(
                                items = selectedSongs,
                                key = { _, song -> "selected_${CommunityPlaylistEditorLogic.stableSongKey(song)}" }
                            ) { index, song ->
                                val songKey = CommunityPlaylistEditorLogic.stableSongKey(song)
                                SelectedPlaylistTrackRow(
                                    index = index,
                                    totalCount = selectedSongs.size,
                                    song = song,
                                    songKey = songKey,
                                    enabled = !isPublishing,
                                    modifier = Modifier.animateItem(),
                                    onMoveUp = {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        selectedSongs = CommunityPlaylistEditorLogic.moveSongUp(selectedSongs, index)
                                    },
                                    onMoveDown = {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        selectedSongs = CommunityPlaylistEditorLogic.moveSongDown(selectedSongs, index)
                                    },
                                    onRemove = {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        val res = CommunityPlaylistEditorLogic.removeSongAt(selectedSongs, index)
                                        selectedSongs = res.songs
                                        if (res.removedSong != null) {
                                            recentlyRemoved = res.removedSong to res.removedIndex
                                        }
                                        selectionFeedback = "Removed \"${song.title}\"" to false
                                    }
                                )
                            }
                        }

                        // --- E. CLOUD LIBRARY HEADER & SEARCH FIELD ---
                        item(key = "cloud_library_search_header") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Add Songs from Cloud Library",
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )

                                    val countLabel = if (searchQuery.isNotBlank()) {
                                        "${filteredSongs.size} of ${dedupedCatalog.size}"
                                    } else {
                                        "${dedupedCatalog.size} available"
                                    }
                                    Text(
                                        text = countLabel,
                                        color = Color.White.copy(alpha = 0.55f),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    enabled = !isPublishing,
                                    placeholder = {
                                        Text(
                                            "Search title, artist, or album...",
                                            fontSize = 13.sp,
                                            color = Color.White.copy(alpha = 0.45f)
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Search,
                                            contentDescription = "Search cloud songs",
                                            tint = Color.White.copy(alpha = 0.65f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    trailingIcon = {
                                        if (searchQuery.isNotEmpty()) {
                                            IconButton(
                                                onClick = { searchQuery = "" },
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .testTag("clear_cloud_search_button")
                                            ) {
                                                Icon(
                                                    Icons.Default.Clear,
                                                    contentDescription = "Clear search",
                                                    tint = Color.White.copy(alpha = 0.7f),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedBorderColor = Color(0xFF8B5CF6),
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                        focusedContainerColor = Color.White.copy(alpha = 0.04f),
                                        unfocusedContainerColor = Color.White.copy(alpha = 0.02f)
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("cloud_library_search_input")
                                )

                                AnimatedVisibility(
                                    visible = selectionFeedback != null,
                                    enter = fadeIn() + expandVertically(),
                                    exit = fadeOut() + shrinkVertically()
                                ) {
                                    selectionFeedback?.let { (message, wasAdded) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (wasAdded) Color(0xFF7C3AED).copy(alpha = 0.18f)
                                                    else Color.White.copy(alpha = 0.06f)
                                                )
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (wasAdded) Icons.Default.CheckCircle else Icons.Outlined.RemoveCircleOutline,
                                                contentDescription = null,
                                                tint = if (wasAdded) Color(0xFFC4B5FD) else Color.White.copy(alpha = 0.7f),
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = message,
                                                color = Color.White.copy(alpha = 0.9f),
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // --- F. CLOUD LIBRARY SONGS LIST / EMPTY STATES ---
                        if (isCatalogLoading && dedupedCatalog.isEmpty()) {
                            item(key = "cloud_library_loading") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = 0.03f))
                                        .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(14.dp))
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(24.dp),
                                        color = Color(0xFFA78BFA),
                                        strokeWidth = 2.5.dp
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Loading Cloud Library...",
                                        color = Color.White.copy(alpha = 0.65f),
                                        fontSize = 12.5.sp
                                    )
                                }
                            }
                        } else if (dedupedCatalog.isEmpty()) {
                            item(key = "cloud_library_empty") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = 0.03f))
                                        .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(14.dp))
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        Icons.Default.LibraryMusic,
                                        contentDescription = null,
                                        tint = Color(0xFFA78BFA).copy(alpha = 0.7f),
                                        modifier = Modifier.size(30.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "Cloud Library is currently empty",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Published cloud tracks will appear here when available.",
                                        color = Color.White.copy(alpha = 0.55f),
                                        fontSize = 11.5.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    OutlinedButton(
                                        onClick = onRefreshCatalog,
                                        shape = RoundedCornerShape(10.dp),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Refresh Library", fontSize = 12.sp)
                                    }
                                }
                            }
                        } else if (filteredSongs.isEmpty()) {
                            item(key = "cloud_library_no_results") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = 0.03f))
                                        .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(14.dp))
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        Icons.Default.SearchOff,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.5f),
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "No matching songs for \"${searchQuery.trim()}\"",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Try searching another song title, artist, or album.",
                                        color = Color.White.copy(alpha = 0.55f),
                                        fontSize = 11.5.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    TextButton(onClick = { searchQuery = "" }) {
                                        Text("Clear Search", color = Color(0xFFC084FC), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        } else {
                            items(
                                items = filteredSongs,
                                key = { song -> "catalog_${CommunityPlaylistEditorLogic.stableSongKey(song)}" }
                            ) { song ->
                                val songKey = CommunityPlaylistEditorLogic.stableSongKey(song)
                                val isSelected = selectedSongKeys.contains(songKey)
                                CloudLibrarySongPickerRow(
                                    song = song,
                                    songKey = songKey,
                                    isSelected = isSelected,
                                    enabled = !isPublishing,
                                    onToggle = { toggleCloudSong(song) }
                                )
                            }
                        }
                    }

                    // =====================================================
                    // 3. PINNED NON-OVERLAPPING BOTTOM ACTION BAR
                    // =====================================================
                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0B0F1F))
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnimatedVisibility(
                            visible = publishErrorMessage != null,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFFEF4444).copy(alpha = 0.16f))
                                    .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("publish_error_banner"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFFCA5A5),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = publishErrorMessage.orEmpty(),
                                    color = Color(0xFFFCA5A5),
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (publishErrorMessage == null && validationHint != null && !isPublishing) {
                            Text(
                                text = validationHint,
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("publish_validation_hint")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (canDismissDialog) onDismiss()
                                },
                                enabled = canDismissDialog,
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    Color.White.copy(alpha = if (canDismissDialog) 0.18f else 0.08f)
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = Color.White.copy(alpha = 0.85f),
                                    disabledContentColor = Color.White.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("cancel_publish_button")
                            ) {
                                Text("Cancel", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                            }

                            Button(
                                onClick = {
                                    if (canPublishNow && !isPublishing) {
                                        focusManager.clearFocus()
                                        isPublishing = true
                                        publishErrorMessage = null
                                        onSave(
                                            name.trim(),
                                            description.trim().ifBlank { null },
                                            effectiveCoverUrl?.trim(),
                                            selectedSongs.toList()
                                        ) { success, msg ->
                                            isPublishing = false
                                            if (!success) {
                                                publishErrorMessage = msg.ifBlank {
                                                    "Could not publish playlist. Please try again."
                                                }
                                            }
                                        }
                                    }
                                },
                                enabled = canPublishNow,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF7C3AED),
                                    contentColor = Color.White,
                                    disabledContainerColor = Color(0xFF7C3AED).copy(alpha = 0.35f),
                                    disabledContentColor = Color.White.copy(alpha = 0.5f)
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("publish_playlist_button")
                            ) {
                                if (isPublishing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(17.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                } else {
                                    Icon(
                                        Icons.Default.Public,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(7.dp))
                                }
                                Text(
                                    text = when {
                                        initialPlaylist != null && isPublishing -> "Saving..."
                                        initialPlaylist != null -> "Save Changes"
                                        isPublishing -> "Publishing..."
                                        else -> "Publish Playlist"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectedPlaylistTrackRow(
    index: Int,
    totalCount: Int,
    song: Song,
    songKey: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    val canMoveUp = enabled && index > 0
    val canMoveDown = enabled && index < totalCount - 1

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.055f))
            .border(0.75.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(12.dp))
            .padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp)
            .testTag("selected_track_row_$songKey"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${index + 1}",
            color = Color(0xFFA78BFA),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp)
        )

        Spacer(modifier = Modifier.width(6.dp))

        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0xFF1E293B)),
            contentAlignment = Alignment.Center
        ) {
            if (!song.artworkUri.isNullOrBlank()) {
                AsyncImage(
                    model = song.artworkUri,
                    contentDescription = "Artwork for ${song.title}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = "${song.artist} • ${song.formattedDuration}",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(4.dp))

        // Fixed-width reorder slots prevent horizontal shifting on first/last tracks
        IconButton(
            onClick = onMoveUp,
            enabled = canMoveUp,
            modifier = Modifier
                .size(34.dp)
                .testTag("move_up_$songKey")
        ) {
            Icon(
                imageVector = Icons.Default.ArrowUpward,
                contentDescription = "Move track up",
                tint = if (canMoveUp) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.18f),
                modifier = Modifier.size(16.dp)
            )
        }

        IconButton(
            onClick = onMoveDown,
            enabled = canMoveDown,
            modifier = Modifier
                .size(34.dp)
                .testTag("move_down_$songKey")
        ) {
            Icon(
                imageVector = Icons.Default.ArrowDownward,
                contentDescription = "Move track down",
                tint = if (canMoveDown) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.18f),
                modifier = Modifier.size(16.dp)
            )
        }

        Box(
            modifier = Modifier
                .padding(horizontal = 3.dp)
                .width(1.dp)
                .height(20.dp)
                .background(Color.White.copy(alpha = 0.12f))
        )

        IconButton(
            onClick = onRemove,
            enabled = enabled,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0xFFEF4444).copy(alpha = 0.10f))
                .testTag("remove_selected_$songKey")
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Remove track",
                tint = if (enabled) Color(0xFFF87171) else Color(0xFFF87171).copy(alpha = 0.35f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun CloudLibrarySongPickerRow(
    song: Song,
    songKey: String,
    isSelected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    val containerColor = if (isSelected) {
        Color(0xFF7C3AED).copy(alpha = 0.20f)
    } else {
        Color.White.copy(alpha = 0.04f)
    }
    val borderColor = if (isSelected) {
        Color(0xFFA78BFA).copy(alpha = 0.55f)
    } else {
        Color.White.copy(alpha = 0.07f)
    }
    val secondaryText = remember(song.artist, song.album) {
        val cleanAlbum = song.album.trim()
        if (cleanAlbum.isNotBlank() &&
            !cleanAlbum.equals("Cloud Album", ignoreCase = true) &&
            !cleanAlbum.equals("Single", ignoreCase = true)
        ) {
            "${song.artist} • $cleanAlbum"
        } else {
            song.artist
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("cloud_song_row_$songKey"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF1E293B)),
            contentAlignment = Alignment.Center
        ) {
            if (!song.artworkUri.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(song.artworkUri)
                        .crossfade(true)
                        .build(),
                    contentDescription = "Artwork for ${song.title}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                color = Color.White,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = secondaryText,
                color = Color.White.copy(alpha = 0.62f),
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = song.formattedDuration,
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium
        )

        Spacer(modifier = Modifier.width(10.dp))

        if (isSelected) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF7C3AED).copy(alpha = 0.35f))
                    .border(0.75.dp, Color(0xFFC4B5FD).copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Selected",
                    tint = Color(0xFFC4B5FD),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Added",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else {
            Icon(
                imageVector = Icons.Outlined.AddCircleOutline,
                contentDescription = "Add song",
                tint = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
