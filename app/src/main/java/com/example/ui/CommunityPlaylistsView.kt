@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.example.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.PublicPlaylist
import com.example.data.Song
import kotlinx.coroutines.launch

@Composable
fun CommunityPlaylistsView(
    viewModel: MusicViewModel,
    onSongSelected: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val communityPlaylists by viewModel.communityPlaylists.collectAsState()
    val isCommunityLoading by viewModel.isCommunityLoading.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val allSongs by viewModel.allSongs.collectAsState()

    var showCreateDialog by remember { mutableStateOf(false) }
    var expandedPlaylist by remember { mutableStateOf<PublicPlaylist?>(null) }
    var expandedPlaylistSongs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var isLoadingSongs by remember { mutableStateOf(false) }

    if (expandedPlaylist != null) {
        // Detailed songs view for this community playlist
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
            ) {
                IconButton(onClick = { expandedPlaylist = null }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = expandedPlaylist?.name ?: "",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Curated by ${expandedPlaylist?.ownerName ?: "Community"}",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                }

                // Share action
                IconButton(
                    onClick = {
                        val shareLink = viewModel.communityRepository.generateShareLink(
                            "playlist",
                            expandedPlaylist!!.id,
                            expandedPlaylist!!.name
                        )
                        val sendIntent = Intent().apply {
                            action = Intent.ACTION_SEND
                            putExtra(Intent.EXTRA_TEXT, "Check out '${expandedPlaylist!!.name}' on Remix Glass Music: $shareLink")
                            type = "text/plain"
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share Playlist"))
                        com.example.firebase.FirebaseManager.logShare("playlist", expandedPlaylist!!.id)
                    }
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share", tint = Color(0xFFA78BFA))
                }

                // Play All action
                Button(
                    onClick = {
                        viewModel.playCommunityPlaylist(expandedPlaylist!!)
                        onSongSelected()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Play", fontSize = 13.sp)
                }
            }

            if (isLoadingSongs) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF8B5CF6))
                }
            } else if (expandedPlaylistSongs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No songs loaded in this playlist yet.", color = Color.White.copy(alpha = 0.6f))
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    itemsIndexed(
                        items = expandedPlaylistSongs,
                        key = { index, song -> "${if (song.id.isNotBlank()) song.id else song.path}_$index" }
                    ) { index, song ->
                        val songId = if (song.id.isNotBlank()) song.id else song.path
                        var hasEnteredViewport by remember(songId) { mutableStateOf(false) }

                        val animAlpha = remember(songId) { Animatable(0f) }
                        val animTranslationY = remember(songId) { Animatable(14f) }
                        val animScale = remember(songId) { Animatable(0.985f) }

                        DisposableEffect(songId) {
                            onDispose {
                                hasEnteredViewport = false
                            }
                        }

                        LaunchedEffect(songId, hasEnteredViewport) {
                            if (!hasEnteredViewport) return@LaunchedEffect

                            animAlpha.snapTo(0f)
                            animTranslationY.snapTo(14f)
                            animScale.snapTo(0.985f)

                            launch {
                                animAlpha.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                                )
                            }
                            launch {
                                animTranslationY.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                                )
                            }
                            launch {
                                animScale.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .onPlaced {
                                    if (!hasEnteredViewport) {
                                        hasEnteredViewport = true
                                    }
                                }
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = animAlpha.value
                                    translationY = animTranslationY.value
                                    scaleX = animScale.value
                                    scaleY = animScale.value
                                }
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .clickable {
                                    viewModel.playbackManager.setQueue(expandedPlaylistSongs, expandedPlaylistSongs.indexOf(song), autoPlay = true)
                                    onSongSelected()
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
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
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = song.artist,
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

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
            // Action Banner: Create Community Playlist
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.horizontalGradient(listOf(Color(0xFF6D28D9).copy(alpha = 0.6f), Color(0xFF4F46E5).copy(alpha = 0.6f)))
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                    .clickable { showCreateDialog = true }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Color.White)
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
                Text(
                    text = "${communityPlaylists.size} Community Mixes",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.6f)
                )
                IconButton(
                    onClick = { viewModel.loadCommunityPlaylists() },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (isCommunityLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF8B5CF6))
                }
            } else if (communityPlaylists.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 60.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = Color.White.copy(alpha = 0.3f), modifier = Modifier.size(54.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("No community playlists yet", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Be the first to publish a public playlist to the cloud!", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    items(communityPlaylists, key = { it.id }) { playlist ->
                        CommunityPlaylistCard(
                            playlist = playlist,
                            isOwner = currentUser?.uid == playlist.ownerUid,
                            onPlay = {
                                viewModel.playCommunityPlaylist(playlist)
                                onSongSelected()
                            },
                            onOpen = {
                                expandedPlaylist = playlist
                                isLoadingSongs = true
                                coroutineScope.launch {
                                    val fetchedSongs = viewModel.communityRepository.fetchPlaylistSongs(playlist.id)
                                    expandedPlaylistSongs = fetchedSongs.ifEmpty {
                                        allSongs.filter { s -> playlist.songs.any { ps -> ps.id == s.id } }.ifEmpty {
                                            allSongs.take(playlist.songCount.coerceAtLeast(4))
                                        }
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
        CreateCommunityPlaylistDialog(
            allSongs = allSongs,
            onDismiss = { showCreateDialog = false },
            onCreate = { name, desc, songs ->
                viewModel.createCommunityPlaylist(
                    name = name,
                    description = desc,
                    coverUrl = songs.firstOrNull()?.artworkUri,
                    isPublic = true,
                    songs = songs
                ) { success, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    if (success) showCreateDialog = false
                }
            }
        )
    }
}

@Composable
fun CommunityPlaylistCard(
    playlist: PublicPlaylist,
    isOwner: Boolean,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
            .clickable { onOpen() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Cover
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF7C3AED), Color(0xFF2563EB)))),
            contentAlignment = Alignment.Center
        ) {
            if (!playlist.coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = playlist.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Default.QueueMusic, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "By ${playlist.ownerName} • ${playlist.songCount} tracks",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!playlist.description.isNullOrBlank()) {
                Text(
                    text = playlist.description,
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Share button
        IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Outlined.Share, contentDescription = "Share", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
        }

        // Play Button
        IconButton(
            onClick = onPlay,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color(0xFF7C3AED))
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(20.dp))
        }

        if (isOwner) {
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun CreateCommunityPlaylistDialog(
    allSongs: List<Song>,
    onDismiss: () -> Unit,
    onCreate: (name: String, description: String?, songs: List<Song>) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    val selectedSongs = remember { mutableStateListOf<Song>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E293B),
        title = { Text("Publish Community Playlist", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist Name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF8B5CF6)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (Optional)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF8B5CF6)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text("Select Songs (${selectedSongs.size} picked):", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                Spacer(modifier = Modifier.height(6.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                ) {
                    items(allSongs, key = { if (it.id.isNotBlank()) it.id else it.path }) { song ->
                        val songId = if (song.id.isNotBlank()) song.id else song.path
                        var hasEnteredViewport by remember(songId) { mutableStateOf(false) }

                        val animAlpha = remember(songId) { Animatable(0f) }
                        val animTranslationY = remember(songId) { Animatable(14f) }
                        val animScale = remember(songId) { Animatable(0.985f) }

                        DisposableEffect(songId) {
                            onDispose {
                                hasEnteredViewport = false
                            }
                        }

                        LaunchedEffect(songId, hasEnteredViewport) {
                            if (!hasEnteredViewport) return@LaunchedEffect

                            animAlpha.snapTo(0f)
                            animTranslationY.snapTo(14f)
                            animScale.snapTo(0.985f)

                            launch {
                                animAlpha.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                                )
                            }
                            launch {
                                animTranslationY.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                                )
                            }
                            launch {
                                animScale.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                                )
                            }
                        }

                        val isSelected = selectedSongs.contains(song)
                        Row(
                            modifier = Modifier
                                .onPlaced {
                                    if (!hasEnteredViewport) {
                                        hasEnteredViewport = true
                                    }
                                }
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = animAlpha.value
                                    translationY = animTranslationY.value
                                    scaleX = animScale.value
                                    scaleY = animScale.value
                                }
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) Color(0xFF7C3AED).copy(alpha = 0.25f) else Color.Transparent)
                                .clickable {
                                    if (isSelected) selectedSongs.remove(song) else selectedSongs.add(song)
                                }
                                .padding(vertical = 6.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = {
                                    if (it) selectedSongs.add(song) else selectedSongs.remove(song)
                                },
                                colors = CheckboxDefaults.colors(checkedColor = Color(0xFF7C3AED))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(song.title, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(song.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, description.ifBlank { null }, selectedSongs.toList()) },
                enabled = name.isNotBlank() && selectedSongs.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED))
            ) {
                Text("Publish to World")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White.copy(alpha = 0.7f))
            }
        }
    )
}
