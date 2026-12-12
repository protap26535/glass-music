package com.example.ui

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.Song
import com.example.firebase.AdminNotificationManager
import com.example.firebase.FirebaseManager
import com.example.firebase.PushNotificationRecord
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * AdminNotificationScreen
 *
 * Dedicated admin push notification broadcast studio:
 * - Allows inputting notification title and body
 * - Selects target audience (All Users / Specific recipient)
 * - Attaches optional deep links (songs) and rich media banners
 * - Triggers secure calls to Cloud Function (authenticated via Firebase Admin ID token)
 *   to dispatch Firebase Cloud Messaging (FCM) notifications.
 */
@Composable
fun AdminNotificationScreen(
    viewModel: MusicViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val onlineSongs: List<Song> by viewModel.onlineFeaturedSongs.collectAsStateWithLifecycle()
    val currentUser by FirebaseManager.currentUser.collectAsStateWithLifecycle()

    // Form inputs
    var notificationTitle by remember { mutableStateOf("") }
    var notificationBody by remember { mutableStateOf("") }
    var notificationImageUrl by remember { mutableStateOf("") }

    // Target Audience Selection: "all_users" or "specific"
    var targetAudience by remember { mutableStateOf("all_users") }
    var specificRecipient by remember { mutableStateOf("") }

    // Deep link picker
    var selectedSong by remember { mutableStateOf<Song?>(null) }
    var showSongPickerDialog by remember { mutableStateOf(false) }

    // Cloud Function endpoint configuration modal & state
    var showEndpointConfigDialog by remember { mutableStateOf(false) }
    var currentEndpointUrl by remember { mutableStateOf(AdminNotificationManager.getCloudFunctionUrl(context)) }
    var tempEndpointInput by remember { mutableStateOf(currentEndpointUrl) }

    // History and progress states
    var isSending by remember { mutableStateOf(false) }
    var historyList by remember { mutableStateOf(AdminNotificationManager.getLocalNotificationHistory(context)) }
    var lastDispatchResult by remember { mutableStateOf<String?>(null) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp)
    ) {
        // --- Header Badge Card ---
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.12f)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFF59E0B), Color(0xFFEF4444))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.NotificationsActive,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Admin Notification Studio",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF10B981).copy(alpha = 0.2f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "FCM Cloud",
                                color = Color(0xFF10B981),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        text = "Securely dispatch push notifications via Cloud Functions to listeners",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 11.5.sp
                    )
                }
                IconButton(
                    onClick = {
                        tempEndpointInput = currentEndpointUrl
                        showEndpointConfigDialog = true
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = "Cloud Function Config",
                        tint = Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // --- Notification Composer Box ---
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(cornerRadius = 20.dp, borderWidth = 0.75.dp, alpha = 0.10f)
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Compose Push Notification",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "Admin: ${FirebaseManager.ADMIN_EMAIL.take(15)}...",
                        color = Color(0xFFF59E0B),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Notification Title
                OutlinedTextField(
                    value = notificationTitle,
                    onValueChange = { notificationTitle = it },
                    label = { Text("Notification Title *") },
                    placeholder = { Text("e.g., 🔥 Exclusive Drop: Midnight Acoustic") },
                    singleLine = true,
                    trailingIcon = {
                        if (notificationTitle.isNotEmpty()) {
                            IconButton(onClick = { notificationTitle = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notification_title_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFF59E0B),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedLabelColor = Color(0xFFF59E0B),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                    )
                )

                // Message Body
                OutlinedTextField(
                    value = notificationBody,
                    onValueChange = { notificationBody = it },
                    label = { Text("Message Body *") },
                    placeholder = { Text("Stream the newest remastered acoustic mix right now in studio fidelity...") },
                    minLines = 3,
                    maxLines = 5,
                    trailingIcon = {
                        if (notificationBody.isNotEmpty()) {
                            IconButton(onClick = { notificationBody = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notification_body_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFF59E0B),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedLabelColor = Color(0xFFF59E0B),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                    )
                )

                // Target Audience Selector (All Users / Specific)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Target Audience",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = targetAudience == "all_users",
                            onClick = { targetAudience = "all_users" },
                            label = { Text("All Users (Topic)", fontSize = 12.sp) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.People,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            modifier = Modifier.testTag("target_all_users_chip"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFFF59E0B).copy(alpha = 0.25f),
                                selectedLabelColor = Color(0xFFF59E0B),
                                selectedLeadingIconColor = Color(0xFFF59E0B)
                            )
                        )

                        FilterChip(
                            selected = targetAudience == "specific",
                            onClick = { targetAudience = "specific" },
                            label = { Text("Specific Recipient", fontSize = 12.sp) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Person,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            modifier = Modifier.testTag("target_specific_chip"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF38BDF8).copy(alpha = 0.25f),
                                selectedLabelColor = Color(0xFF38BDF8),
                                selectedLeadingIconColor = Color(0xFF38BDF8)
                            )
                        )
                    }

                    // Specific Recipient Input Field (shown when "Specific" is selected)
                    AnimatedVisibility(
                        visible = targetAudience == "specific",
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = specificRecipient,
                                onValueChange = { specificRecipient = it },
                                label = { Text("Recipient Identifier (Email, UID, or FCM Token) *") },
                                placeholder = { Text("e.g., listener@domain.com or fcm_token...") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("specific_recipient_input"),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = Color(0xFF38BDF8),
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                    focusedLabelColor = Color(0xFF38BDF8),
                                    unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                                )
                            )

                            // Quick helper chips
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SuggestionChip(
                                    onClick = { specificRecipient = FirebaseManager.ADMIN_EMAIL },
                                    label = { Text("Admin Account", fontSize = 10.5.sp) },
                                    colors = SuggestionChipDefaults.suggestionChipColors(
                                        containerColor = Color.White.copy(alpha = 0.06f),
                                        labelColor = Color(0xFF38BDF8)
                                    )
                                )
                                SuggestionChip(
                                    onClick = { specificRecipient = "topic:vip_listeners" },
                                    label = { Text("VIP Listeners Topic", fontSize = 10.5.sp) },
                                    colors = SuggestionChipDefaults.suggestionChipColors(
                                        containerColor = Color.White.copy(alpha = 0.06f),
                                        labelColor = Color.White.copy(alpha = 0.8f)
                                    )
                                )
                            }
                        }
                    }
                }

                // Deep Link Picker (Song)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .clickable { showSongPickerDialog = true }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Link,
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (selectedSong != null) "Attached Track: ${selectedSong?.title}" else "Attach Song Deep Link (Optional)",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (selectedSong != null) "Tapping notification opens & streams this song immediately" else "Tap to choose a track from your library",
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 11.sp
                        )
                    }
                    if (selectedSong != null) {
                        IconButton(
                            onClick = { selectedSong = null },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Clear",
                                tint = Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Image Banner URL (Optional)
                OutlinedTextField(
                    value = notificationImageUrl,
                    onValueChange = { notificationImageUrl = it },
                    label = { Text("Banner Image URL (Optional)") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    trailingIcon = {
                        if (notificationImageUrl.isNotEmpty()) {
                            IconButton(onClick = { notificationImageUrl = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFF59E0B),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedLabelColor = Color(0xFFF59E0B),
                        unfocusedLabelColor = Color.White.copy(alpha = 0.6f)
                    )
                )

                // Cloud Function Endpoint indicator
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.04f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.CloudQueue,
                        contentDescription = null,
                        tint = Color(0xFF10B981),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Cloud Function: ${currentEndpointUrl.take(45)}...",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Edit",
                        color = Color(0xFF38BDF8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            tempEndpointInput = currentEndpointUrl
                            showEndpointConfigDialog = true
                        }
                    )
                }

                if (!lastDispatchResult.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF10B981).copy(alpha = 0.15f))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = lastDispatchResult!!,
                            color = Color(0xFF34D399),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Dispatch via Cloud Function
                    Button(
                        onClick = {
                            if (notificationTitle.isBlank() || notificationBody.isBlank()) {
                                Toast.makeText(context, "Please enter both Title and Body", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            if (targetAudience == "specific" && specificRecipient.isBlank()) {
                                Toast.makeText(context, "Please specify a recipient email, UID, or token", Toast.LENGTH_SHORT).show()
                                return@Button
                            }

                            isSending = true
                            coroutineScope.launch {
                                val res = AdminNotificationManager.sendAdminNotificationViaCloudFunction(
                                    context = context,
                                    title = notificationTitle,
                                    body = notificationBody,
                                    target = targetAudience,
                                    specificRecipient = if (targetAudience == "specific") specificRecipient else null,
                                    imageUrl = notificationImageUrl,
                                    songId = selectedSong?.id,
                                    songTitle = selectedSong?.title
                                )
                                isSending = false
                                if (res.isSuccess) {
                                    val record = res.getOrNull()
                                    lastDispatchResult = "Status: ${record?.status ?: "Dispatched"}"
                                    Toast.makeText(context, "Notification dispatched via Cloud Function!", Toast.LENGTH_LONG).show()
                                    notificationTitle = ""
                                    notificationBody = ""
                                    notificationImageUrl = ""
                                    selectedSong = null
                                    historyList = AdminNotificationManager.getLocalNotificationHistory(context)
                                } else {
                                    val err = res.exceptionOrNull()?.message ?: "Unknown error"
                                    lastDispatchResult = "Dispatch error: $err"
                                    Toast.makeText(context, "Dispatch error: $err", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        enabled = !isSending && notificationTitle.isNotBlank() && notificationBody.isNotBlank() &&
                                !(targetAudience == "specific" && specificRecipient.isBlank()),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .testTag("dispatch_notification_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFF59E0B),
                            contentColor = Color.Black,
                            disabledContainerColor = Color(0xFFF59E0B).copy(alpha = 0.3f),
                            disabledContentColor = Color.Black.copy(alpha = 0.5f)
                        )
                    ) {
                        if (isSending) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Dispatching...", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        } else {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (targetAudience == "specific") "Send to Recipient" else "Broadcast All",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    // Test locally on device
                    OutlinedButton(
                        onClick = {
                            if (notificationTitle.isBlank()) {
                                Toast.makeText(context, "Enter a title to test notification", Toast.LENGTH_SHORT).show()
                                return@OutlinedButton
                            }
                            AdminNotificationManager.postDeviceTestNotification(
                                context = context,
                                title = notificationTitle,
                                message = notificationBody.ifBlank { "Test notification preview from Admin Studio." },
                                songId = selectedSong?.id
                            )
                            Toast.makeText(context, "Test notification dispatched to your status bar!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .height(46.dp)
                            .testTag("test_device_notification_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Icon(Icons.Default.Vibration, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Device Test", fontSize = 12.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // --- Notification History Section ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Dispatch History (${historyList.size})",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            if (historyList.isNotEmpty()) {
                TextButton(
                    onClick = { showClearHistoryDialog = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text("Clear All", color = Color(0xFFEF4444), fontSize = 12.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (historyList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlass(cornerRadius = 16.dp, borderWidth = 0.75.dp, alpha = 0.05f)
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.NotificationsNone,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.3f),
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "No previous notifications dispatched yet.",
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val dateFormat = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
                historyList.forEach { record ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(cornerRadius = 14.dp, borderWidth = 0.75.dp, alpha = 0.08f)
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = record.title,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = dateFormat.format(Date(record.timestamp)),
                                    color = Color.White.copy(alpha = 0.45f),
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                text = record.message,
                                color = Color.White.copy(alpha = 0.75f),
                                fontSize = 12.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(
                                                if (record.target.contains("Specific", ignoreCase = true))
                                                    Color(0xFF38BDF8).copy(alpha = 0.2f)
                                                else
                                                    Color(0xFFF59E0B).copy(alpha = 0.2f)
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = record.target,
                                            color = if (record.target.contains("Specific", ignoreCase = true)) Color(0xFF38BDF8) else Color(0xFFF59E0B),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (!record.songTitle.isNullOrBlank()) {
                                        Text(
                                            text = "• 🎵 ${record.songTitle}",
                                            color = Color(0xFF38BDF8),
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                TextButton(
                                    onClick = {
                                        AdminNotificationManager.postDeviceTestNotification(
                                            context = context,
                                            title = record.title,
                                            message = record.message,
                                            songId = record.songId
                                        )
                                        Toast.makeText(context, "Dispatched notification preview!", Toast.LENGTH_SHORT).show()
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Text("Re-test", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // --- Song Deep Link Picker Modal ---
    if (showSongPickerDialog) {
        AlertDialog(
            onDismissRequest = { showSongPickerDialog = false },
            containerColor = Color(0xFF0F172A),
            title = {
                Text(
                    text = "Select Song for Deep Link",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 350.dp)
                ) {
                    if (onlineSongs.isEmpty()) {
                        Text(
                            text = "No online songs available in library to link.",
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 13.sp
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(onlineSongs, key = { if (it.id.isNotBlank()) it.id else it.path }) { song: Song ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selectedSong?.id == song.id) Color(0xFF38BDF8).copy(alpha = 0.2f) else Color.White.copy(alpha = 0.05f))
                                        .clickable {
                                            selectedSong = song
                                            showSongPickerDialog = false
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(song.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                                        Text(song.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSongPickerDialog = false }) {
                    Text("Close", color = Color.White.copy(alpha = 0.7f))
                }
            }
        )
    }

    // --- Cloud Function Configuration Dialog ---
    if (showEndpointConfigDialog) {
        AlertDialog(
            onDismissRequest = { showEndpointConfigDialog = false },
            containerColor = Color(0xFF0F172A),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Cloud Function Endpoint", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Configures the backend Cloud Function URL triggered by the Admin area to dispatch FCM notifications.",
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 12.5.sp
                    )

                    OutlinedTextField(
                        value = tempEndpointInput,
                        onValueChange = { tempEndpointInput = it },
                        label = { Text("Cloud Function URL") },
                        placeholder = { Text("https://us-central1-...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF10B981),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                        )
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "🔐 Security: Requests include your Firebase ID Token in the 'Authorization: Bearer' header. Only protapbarmon865@gmail.com can trigger dispatches.",
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 11.sp
                        )
                    }

                    TextButton(
                        onClick = {
                            tempEndpointInput = AdminNotificationManager.DEFAULT_CLOUD_FUNCTION_URL
                        }
                    ) {
                        Text("Reset to Default URL", color = Color(0xFF38BDF8), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = tempEndpointInput.trim()
                        if (clean.isNotBlank()) {
                            AdminNotificationManager.setCloudFunctionUrl(context, clean)
                            currentEndpointUrl = clean
                            Toast.makeText(context, "Cloud Function endpoint saved", Toast.LENGTH_SHORT).show()
                        }
                        showEndpointConfigDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                ) {
                    Text("Save", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEndpointConfigDialog = false }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            }
        )
    }

    // --- Clear History Confirmation Modal ---
    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = Color(0xFF13172B),
            title = { Text("Clear Dispatch History?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = { Text("This removes all saved push notification dispatch records from local history.", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        AdminNotificationManager.clearLocalNotificationHistory(context)
                        historyList = emptyList()
                        showClearHistoryDialog = false
                        Toast.makeText(context, "History cleared", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Clear All", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.7f))
                }
            }
        )
    }
}

/**
 * Backward compatibility alias for AdminNotificationsScreen (plural).
 */
@Composable
fun AdminNotificationsScreen(
    viewModel: MusicViewModel,
    modifier: Modifier = Modifier
) {
    AdminNotificationScreen(viewModel = viewModel, modifier = modifier)
}
