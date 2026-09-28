package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
    var songToDelete by remember { mutableStateOf<Song?>(null) }
    var deleteStorageFiles by remember { mutableStateOf(true) }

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

    // Edit Song Metadata Dialog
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
        var isSaving by remember { mutableStateOf(false) }

        // Find linked artist if available
        val linkedArtist = remember(editArtistId, editArtist, adminArtists) {
            adminArtists.find { it.id == editArtistId }
                ?: adminArtists.find { it.name.equals(editArtist.trim(), ignoreCase = true) }
        }

        AlertDialog(
            onDismissRequest = { if (!isSaving) songToEdit = null },
            containerColor = Color(0xFF13172B),
            title = {
                Text("Edit Song Metadata", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                        viewModel.updateAdminSongMetadata(
                            songId = editingSong.id,
                            title = editTitle,
                            artist = editArtist,
                            album = editAlbum,
                            genre = editGenre,
                            description = editDescription,
                            isPublished = editPublished,
                            artistId = editArtistId ?: linkedArtist?.id
                        ) { success, msg ->
                            isSaving = false
                            if (success) {
                                Toast.makeText(context, "Metadata updated", Toast.LENGTH_SHORT).show()
                                songToEdit = null
                            } else {
                                Toast.makeText(context, "Update failed: $msg", Toast.LENGTH_SHORT).show()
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

        // Songs count indicator
        Text(
            text = "Total Supabase Tracks: ${filteredSongs.size}",
            color = Color.White.copy(alpha = 0.5f),
            fontSize = 11.5.sp,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
        )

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
                    AdminSongRow(
                        song = song,
                        onPlayClick = {
                            viewModel.playOnlineSong(song, filteredSongs)
                            onSongSelected()
                        },
                        onTogglePublish = {
                            viewModel.togglePublishSong(song) { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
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
    onPlayClick: () -> Unit,
    onTogglePublish: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val context = LocalContext.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 16.dp, borderWidth = 0.5.dp, alpha = 0.06f)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Thumbnail artwork
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.3f))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(song.artworkUri)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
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
