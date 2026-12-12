package com.example.ui

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SongRequest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminSongRequestsManager(
    viewModel: MusicViewModel,
    modifier: Modifier = Modifier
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

    // Filter requests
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
        modifier = modifier
            .fillMaxSize()
            .padding(vertical = 6.dp)
    ) {
        // --- Top Bar Controls (Search + Refresh) ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text("Search requests...", color = Color.White.copy(alpha = 0.35f), fontSize = 13.5.sp)
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = Color(0xFFC084FC),
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                        }
                    }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFFC084FC),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                    focusedContainerColor = Color.White.copy(alpha = 0.05f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.03f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("admin_requests_search")
            )

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = {
                    viewModel.loadAdminSongRequests()
                    Toast.makeText(context, "Refreshing requests...", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .testTag("admin_requests_refresh")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color(0xFFC084FC),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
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
                    selectedColor = Color(0xFF9333EA),
                    onClick = { selectedStatusFilter = "all" }
                )
            }
            item {
                StatusFilterChip(
                    label = "Pending ($pendingCount)",
                    isSelected = selectedStatusFilter == "pending",
                    selectedColor = Color(0xFFF59E0B),
                    onClick = { selectedStatusFilter = "pending" }
                )
            }
            item {
                StatusFilterChip(
                    label = "Approved ($approvedCount)",
                    isSelected = selectedStatusFilter == "approved",
                    selectedColor = Color(0xFF10B981),
                    onClick = { selectedStatusFilter = "approved" }
                )
            }
            item {
                StatusFilterChip(
                    label = "Rejected ($rejectedCount)",
                    isSelected = selectedStatusFilter == "rejected",
                    selectedColor = Color(0xFFEF4444),
                    onClick = { selectedStatusFilter = "rejected" }
                )
            }
        }

        // --- Content List ---
        if (filteredRequests.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MusicOff,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.3f),
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (requests.isEmpty()) "No song requests submitted yet." else "No requests match your filter.",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredRequests, key = { it.id }) { req ->
                    SongRequestItemCard(
                        request = req,
                        onApprove = {
                            viewModel.updateAdminSongRequestStatus(req.id, "approved") { success, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onReject = {
                            viewModel.updateAdminSongRequestStatus(req.id, "rejected") { success, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDelete = { requestToDelete = req },
                        onClick = { selectedRequestForDetails = req }
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(30.dp))
                }
            }
        }
    }

    // --- Details Dialog ---
    if (selectedRequestForDetails != null) {
        val req = selectedRequestForDetails!!
        AlertDialog(
            onDismissRequest = { selectedRequestForDetails = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .padding(20.dp)
                .widthIn(max = 380.dp)
                .liquidGlass(cornerRadius = 24.dp, alpha = 0.16f),
            title = null,
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Song Request Details",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        StatusBadge(status = req.status)
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Song name & artist
                    Text(
                        text = req.songName,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (req.artistName.isNotBlank()) req.artistName else "Unknown Artist",
                        color = Color(0xFFC084FC),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Message box if provided
                    if (req.message.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
                                .padding(12.dp)
                        ) {
                            Column {
                                Text(
                                    text = "Requester Message:",
                                    color = Color.White.copy(alpha = 0.5f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = req.message,
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 13.5.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    // Metadata
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!req.songId.isNullOrBlank()) {
                            Row {
                                Text("Song Reference ID: ", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                                Text(
                                    text = req.songId,
                                    color = Color(0xFFC084FC),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        Row {
                            Text("Submitted by: ", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                            Text(
                                text = req.userEmail ?: if (!req.userId.isNullOrBlank()) "User ID: ${req.userId}" else "Guest User",
                                color = Color(0xFF38BDF8),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        if (req.createdAt.isNotBlank()) {
                            Row {
                                Text("Date: ", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                                Text(req.createdAt, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Status Actions
                    Text(
                        text = "Change Status",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 13.sp,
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
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                            shape = RoundedCornerShape(12.dp),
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
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                            shape = RoundedCornerShape(12.dp),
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
                    Text("Close", color = Color.White.copy(alpha = 0.8f))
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
                    Text("Delete", color = Color(0xFFF87171))
                }
            },
            containerColor = Color.Transparent,
            tonalElevation = 0.dp
        )
    }

    // --- Delete Confirmation Dialog ---
    if (requestToDelete != null) {
        val toDel = requestToDelete!!
        AlertDialog(
            onDismissRequest = { requestToDelete = null },
            title = {
                Text("Delete Song Request?", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "Are you sure you want to delete the request for \"${toDel.songName}\"? This action cannot be undone.",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteAdminSongRequest(toDel.id) { success, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            requestToDelete = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { requestToDelete = null }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            },
            containerColor = Color(0xFF1E293B),
            shape = RoundedCornerShape(20.dp)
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
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (isSelected) selectedColor.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.05f)
            )
            .border(
                1.dp,
                if (isSelected) selectedColor.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.1f),
                RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.65f),
            fontSize = 12.5.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
fun StatusBadge(status: String) {
    val (bgColor, textColor, label) = when (status.lowercase()) {
        "approved" -> Triple(Color(0xFF10B981).copy(alpha = 0.2f), Color(0xFF34D399), "Approved")
        "rejected" -> Triple(Color(0xFFEF4444).copy(alpha = 0.2f), Color(0xFFF87171), "Rejected")
        else -> Triple(Color(0xFFF59E0B).copy(alpha = 0.2f), Color(0xFFFBBF24), "Pending")
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(0.75.dp, textColor.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun SongRequestItemCard(
    request: SongRequest,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onDelete: () -> Unit,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(cornerRadius = 18.dp, alpha = 0.08f)
            .clickable { onClick() }
            .padding(14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = request.songName,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (request.artistName.isNotBlank()) request.artistName else "Artist not specified",
                        color = Color(0xFFC084FC),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!request.songId.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Ref: ${request.songId.take(8)}...",
                            color = Color(0xFF38BDF8),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Normal
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))
                StatusBadge(status = request.status)
            }

            if (request.message.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "\"${request.message}\"",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Submitter & Action Buttons Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (!request.userEmail.isNullOrBlank()) Icons.Default.Email else Icons.Default.PersonOutline,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.4f),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = request.userEmail ?: if (!request.userId.isNullOrBlank()) "User ID: ${request.userId.take(8)}..." else "Guest",
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 11.5.sp
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Approve button
                    if (!request.status.equals("approved", ignoreCase = true)) {
                        IconButton(
                            onClick = onApprove,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF10B981).copy(alpha = 0.15f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Approve",
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Reject button
                    if (!request.status.equals("rejected", ignoreCase = true)) {
                        IconButton(
                            onClick = onReject,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444).copy(alpha = 0.15f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Reject",
                                tint = Color(0xFFF87171),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Delete button
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.06f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete",
                            tint = Color.White.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
