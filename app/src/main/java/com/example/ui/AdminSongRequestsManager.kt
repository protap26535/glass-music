package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SongRequest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminSongRequestsManager(
    viewModel: MusicViewModel,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 110.dp
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val requests by viewModel.adminSongRequests.collectAsStateWithLifecycle()
    val isLoading by viewModel.isAdminRequestsLoading.collectAsStateWithLifecycle()

    var selectedStatusFilter by remember { mutableStateOf("all") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedRequestForDetails by remember { mutableStateOf<SongRequest?>(null) }
    var requestToDelete by remember { mutableStateOf<SongRequest?>(null) }

    LaunchedEffect(Unit) {
        viewModel.loadAdminSongRequests()
    }

    val filteredRequests = remember(requests, selectedStatusFilter, searchQuery) {
        requests.filter { req ->
            val matchesFilter = when (selectedStatusFilter) {
                "all" -> true
                else -> req.status.equals(selectedStatusFilter, ignoreCase = true)
            }
            val matchesQuery = if (searchQuery.isBlank()) true else {
                req.songName.contains(searchQuery, ignoreCase = true) ||
                    req.artistName.contains(searchQuery, ignoreCase = true) ||
                    (req.userEmail?.contains(searchQuery, ignoreCase = true) == true) ||
                    req.message.contains(searchQuery, ignoreCase = true)
            }
            matchesFilter && matchesQuery
        }
    }

    val pendingCount = remember(requests) { requests.count { it.status.equals("pending", ignoreCase = true) } }
    val approvedCount = remember(requests) { requests.count { it.status.equals("approved", ignoreCase = true) } }
    val rejectedCount = remember(requests) { requests.count { it.status.equals("rejected", ignoreCase = true) } }

    Column(
        modifier = modifier.fillMaxSize()
    ) {
        // --- Top Bar Controls (Search + Refresh) ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AdminSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search song requests...",
                accentColor = AdminPalette.AccentLavender,
                onSearchAction = { focusManager.clearFocus() },
                modifier = Modifier
                    .weight(1f)
                    .testTag("admin_requests_search")
            )

            AdminRefreshButton(
                isLoading = isLoading,
                accentColor = AdminPalette.AccentLavender,
                onClick = {
                    viewModel.loadAdminSongRequests()
                    Toast.makeText(context, "Refreshing requests...", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.testTag("admin_requests_refresh")
            )
        }

        // --- Filter Chips Row ---
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                StatusFilterChip(
                    label = "All (${requests.size})",
                    isSelected = selectedStatusFilter == "all",
                    selectedColor = AdminPalette.AccentLavender,
                    onClick = { selectedStatusFilter = "all" }
                )
            }
            item {
                StatusFilterChip(
                    label = "Pending ($pendingCount)",
                    isSelected = selectedStatusFilter == "pending",
                    selectedColor = AdminPalette.AccentWarning,
                    onClick = { selectedStatusFilter = "pending" }
                )
            }
            item {
                StatusFilterChip(
                    label = "Approved ($approvedCount)",
                    isSelected = selectedStatusFilter == "approved",
                    selectedColor = AdminPalette.AccentSuccess,
                    onClick = { selectedStatusFilter = "approved" }
                )
            }
            item {
                StatusFilterChip(
                    label = "Rejected ($rejectedCount)",
                    isSelected = selectedStatusFilter == "rejected",
                    selectedColor = AdminPalette.AccentDanger,
                    onClick = { selectedStatusFilter = "rejected" }
                )
            }
        }

        // --- Content List ---
        if (filteredRequests.isEmpty()) {
            AdminEmptyStateCard(
                icon = Icons.Default.MusicOff,
                title = if (requests.isEmpty()) "No Song Requests Yet" else "No Matching Requests",
                subtitle = if (requests.isEmpty()) {
                    "Listener submissions from Settings will appear here for review."
                } else {
                    "Try selecting another status filter or clearing your search."
                }
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = bottomPadding + 20.dp)
            ) {
                items(filteredRequests, key = { it.id }) { req ->
                    SongRequestItemCard(
                        request = req,
                        onApprove = {
                            viewModel.updateAdminSongRequestStatus(req.id, "approved") { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onReject = {
                            viewModel.updateAdminSongRequestStatus(req.id, "rejected") { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDelete = { requestToDelete = req },
                        onClick = { selectedRequestForDetails = req }
                    )
                }
            }
        }
    }

    // --- Details Dialog ---
    if (selectedRequestForDetails != null) {
        val req = selectedRequestForDetails!!
        AlertDialog(
            onDismissRequest = { selectedRequestForDetails = null },
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Song Request Details",
                        color = AdminPalette.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    StatusBadge(status = req.status)
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = req.songName,
                        color = AdminPalette.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (req.artistName.isNotBlank()) req.artistName else "Unknown Artist",
                        color = AdminPalette.AccentLavender,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    if (req.message.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(13.dp))
                                .background(AdminPalette.InsetSurface)
                                .border(0.75.dp, AdminPalette.BorderHairline, RoundedCornerShape(13.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "Requester Note",
                                color = AdminPalette.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = req.message,
                                color = AdminPalette.TextPrimary.copy(alpha = 0.9f),
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (!req.songId.isNullOrBlank()) {
                            Row {
                                Text("Reference ID: ", color = AdminPalette.TextSecondary, fontSize = 12.sp)
                                Text(
                                    text = req.songId,
                                    color = AdminPalette.AccentLavender,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        Row {
                            Text("Submitted by: ", color = AdminPalette.TextSecondary, fontSize = 12.sp)
                            Text(
                                text = req.userEmail ?: if (!req.userId.isNullOrBlank()) "User ID: ${req.userId}" else "Guest User",
                                color = AdminPalette.AccentPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        if (req.createdAt.isNotBlank()) {
                            Row {
                                Text("Date: ", color = AdminPalette.TextSecondary, fontSize = 12.sp)
                                Text(req.createdAt, color = AdminPalette.TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Text(
                        text = "Update Status",
                        color = AdminPalette.TextSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.updateAdminSongRequestStatus(req.id, "approved") { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    selectedRequestForDetails = null
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AdminPalette.AccentSuccess,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(11.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Approve", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = {
                                viewModel.updateAdminSongRequestStatus(req.id, "rejected") { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    selectedRequestForDetails = null
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AdminPalette.AccentDangerSolid,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(11.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reject", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedRequestForDetails = null }) {
                    Text("Close", color = AdminPalette.TextPrimary)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val toDel = selectedRequestForDetails
                        selectedRequestForDetails = null
                        if (toDel != null) requestToDelete = toDel
                    }
                ) {
                    Text("Delete", color = AdminPalette.AccentDanger)
                }
            }
        )
    }

    // --- Delete Confirmation Dialog ---
    if (requestToDelete != null) {
        val toDel = requestToDelete!!
        AlertDialog(
            onDismissRequest = { requestToDelete = null },
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text("Delete Song Request?", color = AdminPalette.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            },
            text = {
                Text(
                    "Are you sure you want to delete the request for \"${toDel.songName}\"? This action cannot be undone.",
                    color = AdminPalette.TextSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteAdminSongRequest(toDel.id) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            requestToDelete = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentDangerSolid,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(11.dp)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { requestToDelete = null }) {
                    Text("Cancel", color = AdminPalette.TextSecondary)
                }
            }
        )
    }
}

@Composable
fun StatusFilterChip(
    label: String,
    isSelected: Boolean,
    selectedColor: Color,
    onClick: () -> Unit
) {
    AdminFilterPill(
        label = label,
        isSelected = isSelected,
        selectedColor = selectedColor,
        onClick = onClick
    )
}

@Composable
fun StatusBadge(status: String) {
    val (color, label) = when (status.lowercase()) {
        "approved" -> AdminPalette.AccentSuccess to "Approved"
        "rejected" -> AdminPalette.AccentDanger to "Rejected"
        else -> AdminPalette.AccentWarning to "Pending"
    }
    AdminStatusPill(label = label, color = color)
}

@Composable
fun SongRequestItemCard(
    request: SongRequest,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onDelete: () -> Unit,
    onClick: () -> Unit
) {
    AdminSurfaceCard(
        cornerRadius = 16.dp,
        alpha = 0.07f,
        contentPadding = PaddingValues(14.dp),
        modifier = Modifier.clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = request.songName,
                    color = AdminPalette.TextPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (request.artistName.isNotBlank()) request.artistName else "Artist not specified",
                    color = AdminPalette.AccentLavender,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!request.songId.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Ref · ${request.songId.take(8)}...",
                        color = AdminPalette.AccentPrimary,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))
            StatusBadge(status = request.status)
        }

        if (request.message.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "\"${request.message}\"",
                color = AdminPalette.TextSecondary,
                fontSize = 12.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = AdminPalette.BorderHairline, thickness = 0.5.dp)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (!request.userEmail.isNullOrBlank()) Icons.Default.Email else Icons.Default.PersonOutline,
                    contentDescription = null,
                    tint = AdminPalette.TextTertiary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = request.userEmail ?: if (!request.userId.isNullOrBlank()) "User ID: ${request.userId.take(8)}..." else "Guest",
                    color = AdminPalette.TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!request.status.equals("approved", ignoreCase = true)) {
                    IconButton(
                        onClick = onApprove,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(AdminPalette.AccentSuccessSoft)
                            .border(0.5.dp, AdminPalette.AccentSuccess.copy(alpha = 0.35f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Approve",
                            tint = AdminPalette.AccentSuccess,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (!request.status.equals("rejected", ignoreCase = true)) {
                    IconButton(
                        onClick = onReject,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(AdminPalette.AccentDangerSoft)
                            .border(0.5.dp, AdminPalette.AccentDanger.copy(alpha = 0.35f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Reject",
                            tint = AdminPalette.AccentDanger,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(AdminPalette.SubtleSurface)
                        .border(0.5.dp, AdminPalette.BorderHairline, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete",
                        tint = AdminPalette.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
