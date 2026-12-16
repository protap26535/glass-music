package com.example.ui

import android.net.Uri
import android.util.Log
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.OnlineArtist
import com.example.data.Song

@Composable
fun AdminFeaturedArtistsManager(
    viewModel: MusicViewModel,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 110.dp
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
            onSave = { name, selectedPhotoUri, _, isFeatured, displayOrder, bio, selectedSongIds ->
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
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text("Delete Artist Record?", color = AdminPalette.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            },
            text = {
                Text(
                    text = "Are you sure you want to delete '${target.name}' from the artists registry?\n\nExisting songs belonging to this artist will NOT be deleted, but will no longer be linked to this artist profile.",
                    color = AdminPalette.TextPrimary.copy(alpha = 0.85f),
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        isDeletingArtist = true
                        viewModel.deleteArtist(target) { _, msg ->
                            isDeletingArtist = false
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            artistToDelete = null
                        }
                    },
                    enabled = !isDeletingArtist,
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentDangerSolid,
                        contentColor = Color.White
                    )
                ) {
                    if (isDeletingArtist) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Deleting...", fontWeight = FontWeight.Bold)
                    } else {
                        Text("Delete Artist", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { if (!isDeletingArtist) artistToDelete = null },
                    enabled = !isDeletingArtist
                ) {
                    Text("Cancel", color = AdminPalette.TextSecondary)
                }
            }
        )
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // --- Top Action Bar ---
        AdminSectionHeader(
            title = "Featured Online Artists",
            subtitle = "Manage Home screen carousel & display order",
            trailing = {
                Button(
                    onClick = { showAddDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentPrimary,
                        contentColor = Color.Black
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .testTag("add_artist_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Artist", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            }
        )

        // --- Search and Filter Controls ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AdminSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search artists...",
                modifier = Modifier.weight(1f)
            )

            AdminFilterPill(
                label = if (filterFeaturedOnly) "Featured" else "All",
                isSelected = filterFeaturedOnly,
                onClick = { filterFeaturedOnly = !filterFeaturedOnly }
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
                CircularProgressIndicator(color = AdminPalette.AccentPrimary, modifier = Modifier.size(34.dp))
            }
        } else if (filteredArtists.isEmpty()) {
            AdminEmptyStateCard(
                icon = Icons.Default.Person,
                title = if (searchQuery.isNotBlank()) "No Artists Match '$searchQuery'" else "No Artists Registered",
                subtitle = "Tap 'Add Artist' above to create a profile and feature them on the Home screen.",
                actionLabel = if (searchQuery.isBlank()) "Add First Artist" else null,
                onAction = if (searchQuery.isBlank()) { { showAddDialog = true } } else null
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = bottomPadding + 20.dp)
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                cornerRadius = 16.dp,
                borderWidth = 0.75.dp,
                alpha = 0.07f,
                refractBackdrop = false
            )
            .clickable { onEdit() }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // --- Tier 1: Avatar, Name, Badges & Feature Star ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(AdminPalette.InsetSurface)
                    .border(
                        width = 1.dp,
                        color = if (artist.isFeatured) AdminPalette.AccentPrimary.copy(alpha = 0.55f) else AdminPalette.BorderHairline,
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
                        tint = AdminPalette.TextTertiary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = artist.name,
                    color = AdminPalette.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AdminStatusPill(
                        label = if (artist.isFeatured) "FEATURED" else "HIDDEN",
                        color = if (artist.isFeatured) AdminPalette.AccentSuccess else AdminPalette.TextSecondary
                    )
                    AdminStatusPill(
                        label = "#${artist.displayOrder + 1}",
                        color = AdminPalette.AccentPrimary
                    )
                }
            }

            IconButton(
                onClick = onToggleFeatured,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (artist.isFeatured) AdminPalette.AccentWarningSoft else AdminPalette.SubtleSurface
                    )
                    .border(
                        0.75.dp,
                        if (artist.isFeatured) AdminPalette.AccentWarning.copy(alpha = 0.35f) else AdminPalette.BorderHairline,
                        CircleShape
                    )
            ) {
                Icon(
                    imageVector = if (artist.isFeatured) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = if (artist.isFeatured) "Remove from Featured" else "Add to Featured",
                    tint = if (artist.isFeatured) AdminPalette.AccentWarning else AdminPalette.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        HorizontalDivider(color = AdminPalette.BorderHairline, thickness = 0.5.dp)

        // --- Tier 2: Reorder & Management Actions ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                    shape = RoundedCornerShape(9.dp),
                    color = AdminPalette.SubtleSurface,
                    border = BorderStroke(0.5.dp, AdminPalette.BorderHairline),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Move Up",
                            tint = if (canMoveUp) AdminPalette.AccentPrimary else AdminPalette.TextTertiary.copy(alpha = 0.35f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Surface(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                    shape = RoundedCornerShape(9.dp),
                    color = AdminPalette.SubtleSurface,
                    border = BorderStroke(0.5.dp, AdminPalette.BorderHairline),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Move Down",
                            tint = if (canMoveDown) AdminPalette.AccentPrimary else AdminPalette.TextTertiary.copy(alpha = 0.35f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onEdit,
                    shape = RoundedCornerShape(9.dp),
                    color = AdminPalette.SubtleSurface,
                    border = BorderStroke(0.5.dp, AdminPalette.BorderHairline),
                    modifier = Modifier.height(34.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit Artist",
                            tint = AdminPalette.TextPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Edit & Songs",
                            color = AdminPalette.TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Surface(
                    onClick = onDelete,
                    shape = RoundedCornerShape(9.dp),
                    color = AdminPalette.AccentDangerSoft,
                    border = BorderStroke(0.5.dp, AdminPalette.AccentDanger.copy(alpha = 0.25f)),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete Artist",
                            tint = AdminPalette.AccentDanger,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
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
    allAdminSongs: List<Song>,
    isLoadingSongs: Boolean,
    songsError: String?,
    viewModel: MusicViewModel,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onSave: (name: String, selectedPhotoUri: Uri?, photoUrl: String, isFeatured: Boolean, displayOrder: Int, bio: String, selectedSongIds: List<String>) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var photoUrl by remember { mutableStateOf(initialPhotoUrl) }
    var selectedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var bio by remember { mutableStateOf(initialBio) }
    var isFeatured by remember { mutableStateOf(initialIsFeatured) }
    var displayOrderText by remember { mutableStateOf(initialDisplayOrder.toString()) }
    var nameError by remember { mutableStateOf(false) }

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

    LaunchedEffect(artistId) {
        if (!artistId.isNullOrBlank() && viewModel.onlineRepository.isValidUuid(artistId)) {
            val dbRes = viewModel.onlineRepository.fetchSongIdsByArtistId(artistId)
            if (dbRes.isSuccess) {
                val dbIds = dbRes.getOrNull()?.toSet() ?: emptySet()
                if (!hasUserModifiedSelection) {
                    selectedSongIds = dbIds
                    Log.i("ArtistSongAssignment", "EDIT SCREEN INITIAL STATE: Loaded ${dbIds.size} songs from DB for artist '$artistId': $dbIds")
                } else {
                    Log.i("ArtistSongAssignment", "EDIT SCREEN INITIAL STATE: Selection already modified by user, preserving: $selectedSongIds")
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
        containerColor = AdminPalette.DialogSurface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(title, color = AdminPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(AdminPalette.InsetSurface)
                            .border(1.25.dp, AdminPalette.AccentPrimary.copy(alpha = 0.7f), CircleShape)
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
                                tint = AdminPalette.AccentPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Button(
                            onClick = { photoPicker.launch("image/*") },
                            enabled = !isSaving,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AdminPalette.SubtleSurface,
                                contentColor = AdminPalette.TextPrimary
                            ),
                            border = BorderStroke(0.75.dp, AdminPalette.BorderMedium),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(imageVector = Icons.Default.CloudUpload, contentDescription = null, tint = AdminPalette.AccentPrimary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (selectedPhotoUri != null || photoUrl.isNotBlank()) "Change Photo" else "Select Photo", fontSize = 12.5.sp)
                        }
                        if (selectedPhotoUri != null || photoUrl.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    selectedPhotoUri = null
                                    photoUrl = ""
                                },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text("Remove Photo", color = AdminPalette.AccentDanger, fontSize = 11.5.sp)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = false
                    },
                    label = { Text("Artist Name *") },
                    isError = nameError,
                    supportingText = if (nameError) {
                        { Text("Artist name cannot be empty", color = AdminPalette.AccentDanger) }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = adminOutlinedFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = photoUrl,
                    onValueChange = { photoUrl = it },
                    label = { Text("Photo URL (or selected above)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = adminOutlinedFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it },
                    label = { Text("Artist Bio (Optional)") },
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    colors = adminOutlinedFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AdminPalette.SubtleSurface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Featured on Home Screen", color = AdminPalette.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        Text("Show in 'Featured Online Artists' carousel", color = AdminPalette.TextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = isFeatured,
                        onCheckedChange = { isFeatured = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = AdminPalette.AccentSuccess,
                            checkedTrackColor = AdminPalette.AccentSuccessSoft
                        )
                    )
                }

                OutlinedTextField(
                    value = displayOrderText,
                    onValueChange = { displayOrderText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Display Order (0 = first)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = adminOutlinedFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AdminPalette.SubtleSurface)
                        .border(0.75.dp, AdminPalette.BorderHairline, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Text("Artist Songs", color = AdminPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("Choose which online songs belong to this artist", color = AdminPalette.TextSecondary, fontSize = 11.5.sp)
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${selectedSongIds.size} songs assigned", color = AdminPalette.AccentPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Button(
                            onClick = { showSongSelector = true },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AdminPalette.AccentPrimarySoft,
                                contentColor = AdminPalette.AccentPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Manage Songs", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                    Log.i("ArtistSongAssignment", "SAVE BUTTON CLICKED: artist.id = '${artistId ?: "NEW"}', artist.name = '${name.trim()}'")
                    Log.i("ArtistSongAssignment", "SELECTED SONG COUNT = ${currentSongList.size}")
                    Log.i("ArtistSongAssignment", "SELECTED SONG IDS = $currentSongList")
                    onSave(name.trim(), selectedPhotoUri, photoUrl.trim(), isFeatured, order, bio.trim(), currentSongList)
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(11.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AdminPalette.AccentPrimary,
                    contentColor = Color.Black
                )
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving...", fontWeight = FontWeight.Bold)
                } else {
                    Text(if (artistId != null) "Save Changes" else "Add Artist", fontWeight = FontWeight.Bold)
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
                        Text("Delete", color = AdminPalette.AccentDanger, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !isSaving
                ) {
                    Text("Cancel", color = AdminPalette.TextSecondary)
                }
            }
        }
    )

    // --- Nested Song Selector Dialog ---
    if (showSongSelector) {
        var songSearchQuery by remember { mutableStateOf("") }
        var songFilter by remember { mutableStateOf("All Songs") }

        AlertDialog(
            onDismissRequest = { showSongSelector = false },
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxHeight(0.85f)
                .fillMaxWidth(0.95f),
            title = {
                Text("Manage Artist Songs", color = AdminPalette.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(modifier = Modifier.fillMaxSize()) {
                    AdminSearchField(
                        query = songSearchQuery,
                        onQueryChange = { songSearchQuery = it },
                        placeholder = "Search songs...",
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("All Songs", "Assigned", "Unassigned").forEach { opt ->
                            AdminFilterPill(
                                label = opt,
                                isSelected = songFilter == opt,
                                onClick = { songFilter = opt }
                            )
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
                                    color = AdminPalette.AccentPrimary,
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Loading songs...", color = AdminPalette.TextSecondary, fontSize = 13.sp)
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
                                Text("Unable to load songs", color = AdminPalette.AccentDanger, fontSize = 13.5.sp)
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        viewModel.loadAdminSongs()
                                        viewModel.loadAllOnlinePublishedSongs(force = true)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AdminPalette.AccentPrimary,
                                        contentColor = Color.Black
                                    ),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                                ) {
                                    Text("Retry", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                            Text(emptyMsg, color = AdminPalette.TextSecondary, fontSize = 13.sp)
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
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isSelected) AdminPalette.AccentPrimarySoft else AdminPalette.SubtleSurface)
                                        .border(
                                            0.5.dp,
                                            if (isSelected) AdminPalette.AccentPrimary.copy(alpha = 0.45f) else AdminPalette.BorderHairline,
                                            RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            val newSet = selectedSongIds.toMutableSet()
                                            if (isSelected) newSet.remove(song.id) else newSet.add(song.id)
                                            selectedSongIds = newSet
                                            hasUserModifiedSelection = true
                                            Log.i("ArtistSongAssignment", "SONG SELECTION TOGGLE: song.id = '${song.id}', title = '${song.title}', checked = ${!isSelected}")
                                            Log.i("ArtistSongAssignment", "SELECTED SONG COUNT = ${newSet.size}")
                                            Log.i("ArtistSongAssignment", "SELECTED SONG IDS = ${newSet.toList()}")
                                        }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { checked ->
                                            val newSet = selectedSongIds.toMutableSet()
                                            if (checked) newSet.add(song.id) else newSet.remove(song.id)
                                            selectedSongIds = newSet
                                            hasUserModifiedSelection = true
                                            Log.i("ArtistSongAssignment", "SONG SELECTION TOGGLE: song.id = '${song.id}', title = '${song.title}', checked = $checked")
                                            Log.i("ArtistSongAssignment", "SELECTED SONG COUNT = ${newSet.size}")
                                            Log.i("ArtistSongAssignment", "SELECTED SONG IDS = ${newSet.toList()}")
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = AdminPalette.AccentPrimary,
                                            uncheckedColor = AdminPalette.TextTertiary,
                                            checkmarkColor = Color.Black
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))

                                    val coverUrl = song.coverUrl
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(AdminPalette.InsetSurface),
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
                                                tint = AdminPalette.TextTertiary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = song.title,
                                            color = AdminPalette.TextPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = song.artist.ifBlank { "Unknown Artist" },
                                            color = AdminPalette.TextSecondary,
                                            fontSize = 11.5.sp,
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
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentPrimary,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}
