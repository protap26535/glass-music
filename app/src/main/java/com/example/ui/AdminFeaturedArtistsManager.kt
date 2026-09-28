package com.example.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.DeleteOutline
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
import com.example.data.OnlineArtist

@Composable
fun AdminFeaturedArtistsManager(
    viewModel: MusicViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val adminArtists by viewModel.adminArtists.collectAsState()
    val adminSongs by viewModel.adminSongs.collectAsState()
    val allOnlinePublishedSongs by viewModel.allOnlinePublishedSongs.collectAsState()
    val isAdminLoading by viewModel.isAdminLoading.collectAsState()
    val isOnlineLibraryLoading by viewModel.isOnlineLibraryLoading.collectAsState()
    val onlineLibraryError by viewModel.onlineLibraryError.collectAsState()
    val isLoading by viewModel.isAdminArtistsLoading.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var filterFeaturedOnly by remember { mutableStateOf(false) }

    // Dialog states
    var showAddDialog by remember { mutableStateOf(false) }
    var artistToEdit by remember { mutableStateOf<OnlineArtist?>(null) }
    var artistToDelete by remember { mutableStateOf<OnlineArtist?>(null) }
    var isSavingArtist by remember { mutableStateOf(false) }
    var isDeletingArtist by remember { mutableStateOf(false) }

    val availableSongs = remember(adminSongs, allOnlinePublishedSongs) {
        (adminSongs + allOnlinePublishedSongs).distinctBy { it.id.ifBlank { it.path } }
    }

    LaunchedEffect(Unit) {
        viewModel.loadAdminArtists()
        viewModel.loadAdminSongs()
        viewModel.loadAllOnlinePublishedSongs(force = false)
    }

    val filteredArtists = remember(adminArtists, searchQuery, filterFeaturedOnly) {
        var list = adminArtists.sortedWith(
            compareBy<OnlineArtist> { !it.isFeatured }
                .thenBy { it.displayOrder }
                .thenBy { it.name.lowercase() }
        )
        if (filterFeaturedOnly) {
            list = list.filter { it.isFeatured }
        }
        if (searchQuery.isNotBlank()) {
            val q = searchQuery.trim().lowercase()
            list = list.filter { it.name.lowercase().contains(q) }
        }
        list
    }

    // --- Add Artist Dialog ---
    if (showAddDialog) {
        ArtistEditorDialog(
            title = "Add Featured Artist",
            artistId = null,
            initialName = "",
            initialPhotoUrl = "",
            initialIsFeatured = true,
            initialDisplayOrder = (adminArtists.maxOfOrNull { it.displayOrder } ?: -1) + 1,
            initialBio = "",
            isSaving = isSavingArtist,
            allAdminSongs = availableSongs,
            isLoadingSongs = isAdminLoading || isOnlineLibraryLoading,
            songsError = onlineLibraryError,
            viewModel = viewModel,
            onDismiss = { if (!isSavingArtist) showAddDialog = false },
            onSave = { name, selectedPhotoUri, photoUrl, isFeatured, displayOrder, bio, selectedSongIds ->
                isSavingArtist = true
                viewModel.createArtist(
                    name = name,
                    selectedPhotoUri = selectedPhotoUri,
                    context = context,
                    isFeatured = isFeatured,
                    displayOrder = displayOrder,
                    bio = bio.ifBlank { null },
                    selectedSongIds = selectedSongIds
                ) { success, msg ->
                    isSavingArtist = false
                    if (success) {
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        showAddDialog = false
                    } else {
                        Toast.makeText(context, "Error: $msg", Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }

    // --- Edit Artist Dialog ---
    if (artistToEdit != null) {
        val target = artistToEdit!!
        ArtistEditorDialog(
            title = "Edit Artist",
            artistId = target.id,
            initialName = target.name,
            initialPhotoUrl = target.imageUrl ?: "",
            initialIsFeatured = target.isFeatured,
            initialDisplayOrder = target.displayOrder,
            initialBio = target.bio ?: "",
            isSaving = isSavingArtist,
            allAdminSongs = availableSongs,
            isLoadingSongs = isAdminLoading || isOnlineLibraryLoading,
            songsError = onlineLibraryError,
            viewModel = viewModel,
            onDismiss = { if (!isSavingArtist) artistToEdit = null },
            onDelete = {
                artistToDelete = target
                artistToEdit = null
            },
            onSave = { name, selectedPhotoUri, photoUrl, isFeatured, displayOrder, bio, selectedSongIds ->
                isSavingArtist = true
                viewModel.updateArtist(
                    id = target.id,
                    name = name,
                    selectedPhotoUri = selectedPhotoUri,
                    currentPhotoUrl = photoUrl.ifBlank { null },
                    context = context,
                    isFeatured = isFeatured,
                    displayOrder = displayOrder,
                    bio = bio.ifBlank { null },
                    selectedSongIds = selectedSongIds
                ) { success, msg ->
                    isSavingArtist = false
                    if (success) {
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        artistToEdit = null
                    } else {
                        Toast.makeText(context, "Error: $msg", Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }

    // --- Delete Confirmation Dialog ---
    if (artistToDelete != null) {
        val target = artistToDelete!!
        AlertDialog(
            onDismissRequest = { if (!isDeletingArtist) artistToDelete = null },
            containerColor = Color(0xFF13172B),
            title = {
                Text("Delete Artist Record?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            },
            text = {
                Text(
                    text = "Are you sure you want to delete '${target.name}' from the artists registry?\n\nNOTE: Existing songs belonging to this artist will NOT be deleted, but will no longer be linked to this artist ID.",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        isDeletingArtist = true
                        viewModel.deleteArtist(target) { success, msg ->
                            isDeletingArtist = false
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            artistToDelete = null
                        }
                    },
                    enabled = !isDeletingArtist,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    if (isDeletingArtist) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Deleting...", color = Color.White, fontWeight = FontWeight.Bold)
                    } else {
                        Text("Delete Artist", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { if (!isDeletingArtist) artistToDelete = null },
                    enabled = !isDeletingArtist
                ) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            }
        )
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // --- Top Action Bar ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Featured Online Artists",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Control Home screen carousel & ordering",
                    color = Color(0xFF38BDF8),
                    fontSize = 11.5.sp
                )
            }

            Button(
                onClick = { showAddDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8)),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("add_artist_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Artist", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        // --- Search and Filters ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search artists...", color = Color.White.copy(alpha = 0.4f), fontSize = 13.sp) },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "Clear", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color.White.copy(alpha = 0.05f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.03f),
                    focusedBorderColor = Color(0xFF38BDF8),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.12f)
                ),
                modifier = Modifier.weight(1f)
            )

            // Featured Filter Chip
            FilterChip(
                selected = filterFeaturedOnly,
                onClick = { filterFeaturedOnly = !filterFeaturedOnly },
                label = {
                    Text(
                        text = if (filterFeaturedOnly) "Featured" else "All",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFF38BDF8).copy(alpha = 0.2f),
                    selectedLabelColor = Color(0xFF38BDF8),
                    containerColor = Color.White.copy(alpha = 0.05f),
                    labelColor = Color.White.copy(alpha = 0.7f)
                ),
                shape = RoundedCornerShape(10.dp)
            )
        }

        // --- Artist List ---
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Color(0xFF38BDF8), modifier = Modifier.size(36.dp))
            }
        } else if (filteredArtists.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .liquidGlass(cornerRadius = 16.dp, borderWidth = 0.75.dp, alpha = 0.05f)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.3f),
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (searchQuery.isNotBlank()) "No artists match '$searchQuery'" else "No artists found",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tap '+ Add Artist' to register and feature an artist on Home screen.",
                        color = Color.White.copy(alpha = 0.4f),
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 90.dp)
            ) {
                itemsIndexed(filteredArtists, key = { _, artist -> artist.id }) { index, artist ->
                    ArtistRowItem(
                        artist = artist,
                        canMoveUp = index > 0,
                        canMoveDown = index < filteredArtists.size - 1,
                        onMoveUp = {
                            val originalIndex = adminArtists.indexOfFirst { it.id == artist.id }
                            if (originalIndex > 0) {
                                viewModel.reorderAdminArtists(originalIndex, originalIndex - 1)
                            }
                        },
                        onMoveDown = {
                            val originalIndex = adminArtists.indexOfFirst { it.id == artist.id }
                            if (originalIndex in 0 until adminArtists.size - 1) {
                                viewModel.reorderAdminArtists(originalIndex, originalIndex + 1)
                            }
                        },
                        onToggleFeatured = {
                            viewModel.toggleArtistFeatured(artist) { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onEdit = { artistToEdit = artist },
                        onDelete = { artistToDelete = artist }
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistRowItem(
    artist: OnlineArtist,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleFeatured: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 16.dp, borderWidth = 0.75.dp, alpha = 0.08f)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // --- Circular Photo ---
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Color(0xFF1E293B))
                .border(
                    width = 1.dp,
                    color = if (artist.isFeatured) Color(0xFF38BDF8).copy(alpha = 0.6f) else Color.White.copy(alpha = 0.15f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (!artist.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(artist.imageUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = artist.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        // --- Name & Badges ---
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = artist.name,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Status Badge
                Surface(
                    color = if (artist.isFeatured) Color(0xFF10B981).copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (artist.isFeatured) "FEATURED" else "HIDDEN",
                        color = if (artist.isFeatured) Color(0xFF34D399) else Color.White.copy(alpha = 0.5f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Order Badge
                Surface(
                    color = Color(0xFF38BDF8).copy(alpha = 0.15f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "#${artist.displayOrder + 1}",
                        color = Color(0xFF38BDF8),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // --- Reorder Up/Down Controls ---
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Move Up",
                    tint = if (canMoveUp) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.2f),
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Move Down",
                    tint = if (canMoveDown) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.2f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // --- Action Buttons ---
        // Quick Toggle Featured button
        IconButton(
            onClick = onToggleFeatured,
            modifier = Modifier
                .size(32.dp)
                .background(
                    if (artist.isFeatured) Color(0xFF10B981).copy(alpha = 0.15f) else Color.White.copy(alpha = 0.05f),
                    CircleShape
                )
        ) {
            Icon(
                imageVector = if (artist.isFeatured) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = if (artist.isFeatured) "Remove from Featured" else "Add to Featured",
                tint = if (artist.isFeatured) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.4f),
                modifier = Modifier.size(17.dp)
            )
        }

        // Edit button
        IconButton(
            onClick = onEdit,
            modifier = Modifier
                .size(32.dp)
                .background(Color.White.copy(alpha = 0.08f), CircleShape)
        ) {
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = "Edit Artist",
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }

        // Delete button
        IconButton(
            onClick = onDelete,
            modifier = Modifier
                .size(32.dp)
                .background(Color(0xFFEF4444).copy(alpha = 0.12f), CircleShape)
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "Delete Artist",
                tint = Color(0xFFF87171),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun ArtistEditorDialog(
    title: String,
    artistId: String?,
    initialName: String,
    initialPhotoUrl: String,
    initialIsFeatured: Boolean,
    initialDisplayOrder: Int,
    initialBio: String = "",
    isSaving: Boolean,
    allAdminSongs: List<com.example.data.Song>,
    isLoadingSongs: Boolean,
    songsError: String?,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onSave: (name: String, selectedPhotoUri: Uri?, photoUrl: String, isFeatured: Boolean, displayOrder: Int, bio: String, selectedSongIds: List<String>) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initialName) }
    var photoUrl by remember { mutableStateOf(initialPhotoUrl) }
    var selectedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var bio by remember { mutableStateOf(initialBio) }
    var isFeatured by remember { mutableStateOf(initialIsFeatured) }
    var displayOrderText by remember { mutableStateOf(initialDisplayOrder.toString()) }
    var nameError by remember { mutableStateOf(false) }

    // Song Selection State: only songs linked to this artist's valid UUID
    var showSongSelector by remember { mutableStateOf(false) }
    var hasUserModifiedSelection by remember(artistId) { mutableStateOf(false) }
    var selectedSongIds by remember(artistId) {
        val initialAssigned = if (!artistId.isNullOrBlank() && viewModel.onlineRepository.isValidUuid(artistId)) {
            allAdminSongs.filter { song -> song.artistId == artistId && viewModel.onlineRepository.isValidUuid(song.id) }.map { it.id }.toSet()
        } else {
            emptySet()
        }
        mutableStateOf(initialAssigned)
    }

    // Authoritative initial load from Supabase database for Edit mode (Requirement 12)
    LaunchedEffect(artistId) {
        if (!artistId.isNullOrBlank() && viewModel.onlineRepository.isValidUuid(artistId)) {
            val dbRes = viewModel.onlineRepository.fetchSongIdsByArtistId(artistId)
            if (dbRes.isSuccess) {
                val dbIds = dbRes.getOrNull()?.toSet() ?: emptySet()
                if (!hasUserModifiedSelection) {
                    selectedSongIds = dbIds
                    android.util.Log.i("ArtistSongAssignment", "EDIT SCREEN INITIAL STATE: Loaded ${dbIds.size} songs from DB for artist '$artistId': $dbIds")
                } else {
                    android.util.Log.i("ArtistSongAssignment", "EDIT SCREEN INITIAL STATE: Selection already modified by user, preserving: $selectedSongIds")
                }
            }
            viewModel.loadAdminSongs()
            viewModel.loadAllOnlinePublishedSongs(force = true)
        }
    }

    LaunchedEffect(showSongSelector) {
        if (showSongSelector && allAdminSongs.isEmpty()) {
            viewModel.loadAdminSongs()
            viewModel.loadAllOnlinePublishedSongs(force = true)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedPhotoUri = uri
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        containerColor = Color(0xFF13172B),
        title = {
            Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // --- Photo Avatar & Upload Action ---
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1E293B))
                            .border(1.5.dp, Color(0xFF38BDF8), CircleShape)
                            .clickable { photoPicker.launch("image/*") },
                        contentAlignment = Alignment.Center
                    ) {
                        val previewModel: Any? = selectedPhotoUri ?: photoUrl.ifBlank { null }
                        if (previewModel != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(previewModel)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Artist Preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.AddAPhoto,
                                contentDescription = "Upload Photo",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Button(
                            onClick = { photoPicker.launch("image/*") },
                            enabled = !isSaving,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.1f)),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(imageVector = Icons.Default.CloudUpload, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (selectedPhotoUri != null || photoUrl.isNotBlank()) "Change Photo" else "Select Photo", color = Color.White, fontSize = 12.5.sp)
                        }
                        if (selectedPhotoUri != null || photoUrl.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    selectedPhotoUri = null
                                    photoUrl = ""
                                },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("Remove Photo", color = Color(0xFFF87171), fontSize = 11.5.sp)
                            }
                        }
                    }
                }

                // --- Artist Name ---
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = false
                    },
                    label = { Text("Artist Name *") },
                    isError = nameError,
                    supportingText = if (nameError) { { Text("Artist name cannot be empty", color = Color(0xFFF87171)) } } else null,
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // --- Direct Photo URL ---
                OutlinedTextField(
                    value = photoUrl,
                    onValueChange = { photoUrl = it },
                    label = { Text("Photo URL (or selected above)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // --- Artist Bio ---
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it },
                    label = { Text("Artist Bio (Optional)") },
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // --- Featured Toggle ---
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Featured on Home Screen", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        Text("Show in 'Featured Online Artists' carousel", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
                    }
                    Switch(
                        checked = isFeatured,
                        onCheckedChange = { isFeatured = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF10B981),
                            checkedTrackColor = Color(0xFF10B981).copy(alpha = 0.4f)
                        )
                    )
                }

                // --- Display Order ---
                OutlinedTextField(
                    value = displayOrderText,
                    onValueChange = { displayOrderText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Display Order (0 = first)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // --- Artist Songs ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text("Artist Songs", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("Choose which online songs belong to this artist", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${selectedSongIds.size} songs assigned", color = Color(0xFF38BDF8), fontSize = 13.sp)
                        Button(
                            onClick = { showSongSelector = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.15f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Manage Songs", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.trim().isBlank()) {
                        nameError = true
                        return@Button
                    }
                    val order = displayOrderText.toIntOrNull() ?: 0
                    val currentSongList = selectedSongIds.toList()
                    android.util.Log.i("ArtistSongAssignment", "SAVE BUTTON CLICKED: artist.id = '${artistId ?: "NEW"}', artist.name = '${name.trim()}'")
                    android.util.Log.i("ArtistSongAssignment", "SELECTED SONG COUNT = ${currentSongList.size}")
                    android.util.Log.i("ArtistSongAssignment", "SELECTED SONG IDS = $currentSongList")
                    onSave(name.trim(), selectedPhotoUri, photoUrl.trim(), isFeatured, order, bio.trim(), currentSongList)
                },
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8))
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving...", color = Color.Black, fontWeight = FontWeight.Bold)
                } else {
                    Text(if (artistId != null) "Save Changes" else "Add Artist", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (artistId != null && onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        enabled = !isSaving
                    ) {
                        Text("Delete", color = Color(0xFFEF4444), fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !isSaving
                ) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            }
        }
    )

    // --- Nested Song Selector Dialog ---
    if (showSongSelector) {
        var songSearchQuery by remember { mutableStateOf("") }
        // Filter options: "All Songs", "Assigned", "Unassigned"
        var songFilter by remember { mutableStateOf("All Songs") }

        AlertDialog(
            onDismissRequest = { showSongSelector = false },
            containerColor = Color(0xFF1E293B),
            modifier = Modifier.fillMaxHeight(0.85f).fillMaxWidth(0.95f),
            title = {
                Text("Manage Artist Songs", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Search
                    OutlinedTextField(
                        value = songSearchQuery,
                        onValueChange = { songSearchQuery = it },
                        placeholder = { Text("Search songs...", color = Color.White.copy(alpha = 0.5f)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search", tint = Color.White.copy(alpha = 0.6f)) },
                        trailingIcon = {
                            if (songSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { songSearchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF38BDF8),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            cursorColor = Color(0xFF38BDF8)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    
                    // Filters
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("All Songs", "Assigned", "Unassigned").forEach { opt ->
                            val selected = songFilter == opt
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (selected) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.1f))
                                    .clickable { songFilter = opt }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = opt,
                                    color = if (selected) Color.Black else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    val filteredSongs = remember(allAdminSongs, songSearchQuery, songFilter, selectedSongIds) {
                        allAdminSongs.filter { s ->
                            if (!viewModel.onlineRepository.isValidUuid(s.id)) return@filter false
                            val matchSearch = if (songSearchQuery.isBlank()) {
                                true
                            } else {
                                val q = songSearchQuery.trim()
                                s.title.contains(q, ignoreCase = true) || s.artist.contains(q, ignoreCase = true)
                            }
                            val matchFilter = when (songFilter) {
                                "Assigned" -> selectedSongIds.contains(s.id)
                                "Unassigned" -> (s.artistId.isNullOrBlank() || s.artist.isBlank() || s.artist.equals("Unknown Artist", ignoreCase = true) || s.artist.equals("Online Artist", ignoreCase = true)) && !selectedSongIds.contains(s.id)
                                else -> true
                            }
                            matchSearch && matchFilter
                        }.sortedBy { it.title.lowercase() }
                    }

                    if (isLoadingSongs && allAdminSongs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(
                                    color = Color(0xFF38BDF8),
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    "Loading songs...",
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 13.sp
                                )
                            }
                        }
                    } else if (songsError != null && allAdminSongs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    "Unable to load songs",
                                    color = Color(0xFFF87171),
                                    fontSize = 13.5.sp
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        viewModel.loadAdminSongs()
                                        viewModel.loadAllOnlinePublishedSongs(force = true)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8)),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                                ) {
                                    Text("Retry", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    } else if (filteredSongs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            val emptyMsg = when {
                                allAdminSongs.isEmpty() -> "No online songs found"
                                songSearchQuery.isNotBlank() -> "No songs matching \"$songSearchQuery\""
                                songFilter == "Assigned" -> "No songs assigned to this artist yet"
                                songFilter == "Unassigned" -> "No unassigned songs found"
                                else -> "No online songs found"
                            }
                            Text(
                                emptyMsg,
                                color = Color.White.copy(alpha = 0.5f),
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredSongs, key = { it.id.ifBlank { it.path } }) { song ->
                                val isSelected = selectedSongIds.contains(song.id)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) Color(0xFF38BDF8).copy(alpha = 0.15f) else Color.White.copy(alpha = 0.03f))
                                        .clickable {
                                            val newSet = selectedSongIds.toMutableSet()
                                            if (isSelected) newSet.remove(song.id) else newSet.add(song.id)
                                            selectedSongIds = newSet
                                            hasUserModifiedSelection = true
                                            android.util.Log.i("ArtistSongAssignment", "SONG SELECTION TOGGLE: song.id = '${song.id}', title = '${song.title}', checked = ${!isSelected}")
                                            android.util.Log.i("ArtistSongAssignment", "SELECTED SONG COUNT = ${newSet.size}")
                                            android.util.Log.i("ArtistSongAssignment", "SELECTED SONG IDS = ${newSet.toList()}")
                                        }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // [Checkbox]
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { checked ->
                                            val newSet = selectedSongIds.toMutableSet()
                                            if (checked) newSet.add(song.id) else newSet.remove(song.id)
                                            selectedSongIds = newSet
                                            hasUserModifiedSelection = true
                                            android.util.Log.i("ArtistSongAssignment", "SONG SELECTION TOGGLE: song.id = '${song.id}', title = '${song.title}', checked = $checked")
                                            android.util.Log.i("ArtistSongAssignment", "SELECTED SONG COUNT = ${newSet.size}")
                                            android.util.Log.i("ArtistSongAssignment", "SELECTED SONG IDS = ${newSet.toList()}")
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = Color(0xFF38BDF8),
                                            uncheckedColor = Color.White.copy(alpha = 0.5f),
                                            checkmarkColor = Color.Black
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))

                                    // [Cover]
                                    val coverUrl = song.coverUrl
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF334155)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!coverUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = coverUrl,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.MusicNote,
                                                contentDescription = null,
                                                tint = Color.White.copy(alpha = 0.4f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))

                                    // [Song Title] & [Artist Name]
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = song.title,
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = song.artist.ifBlank { "Unknown Artist" },
                                            color = Color.White.copy(alpha = 0.6f),
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showSongSelector = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8))
                ) {
                    Text("Done", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}
