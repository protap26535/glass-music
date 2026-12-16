package com.example.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.Song
import com.example.firebase.AdminNotificationManager
import com.example.firebase.FirebaseManager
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
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 110.dp
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val onlineSongs: List<Song> by viewModel.onlineFeaturedSongs.collectAsStateWithLifecycle()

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

    val dateFormat = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = bottomPadding + 24.dp)
    ) {
        // --- Header Card ---
        item {
            AdminSurfaceCard(alpha = 0.09f) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AdminIconBadge(
                        icon = Icons.Default.NotificationsActive,
                        tint = AdminPalette.AccentWarning,
                        size = 44.dp,
                        iconSize = 22.dp,
                        cornerRadius = 12.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Push Broadcast Studio",
                                color = AdminPalette.TextPrimary,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            AdminStatusPill(
                                label = "FCM Cloud",
                                color = AdminPalette.AccentSuccess
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Dispatch authenticated push notifications to listeners",
                            color = AdminPalette.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(
                        onClick = {
                            tempEndpointInput = currentEndpointUrl
                            showEndpointConfigDialog = true
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "Cloud Function Config",
                            tint = AdminPalette.TextSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        // --- Notification Composer Box ---
        item {
            AdminSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Compose Push Notification",
                        color = AdminPalette.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = FirebaseManager.ADMIN_EMAIL.substringBefore("@"),
                        color = AdminPalette.AccentWarning,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = notificationTitle,
                    onValueChange = { notificationTitle = it },
                    label = { Text("Notification Title *") },
                    placeholder = { Text("e.g., Exclusive Drop: Midnight Acoustic") },
                    singleLine = true,
                    shape = RoundedCornerShape(13.dp),
                    trailingIcon = {
                        if (notificationTitle.isNotEmpty()) {
                            IconButton(onClick = { notificationTitle = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = AdminPalette.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notification_title_input"),
                    colors = adminOutlinedFieldColors(AdminPalette.AccentWarning)
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = notificationBody,
                    onValueChange = { notificationBody = it },
                    label = { Text("Message Body *") },
                    placeholder = { Text("Stream the newest remastered acoustic mix right now...") },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(13.dp),
                    trailingIcon = {
                        if (notificationBody.isNotEmpty()) {
                            IconButton(onClick = { notificationBody = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = AdminPalette.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notification_body_input"),
                    colors = adminOutlinedFieldColors(AdminPalette.AccentWarning)
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Target Audience Selector
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Target Audience",
                        color = AdminPalette.TextSecondary,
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
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("target_all_users_chip"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AdminPalette.AccentWarningSoft,
                                selectedLabelColor = AdminPalette.AccentWarning,
                                selectedLeadingIconColor = AdminPalette.AccentWarning,
                                containerColor = AdminPalette.SubtleSurface,
                                labelColor = AdminPalette.TextSecondary,
                                iconColor = AdminPalette.TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = targetAudience == "all_users",
                                borderColor = AdminPalette.BorderHairline,
                                selectedBorderColor = AdminPalette.AccentWarning.copy(alpha = 0.55f)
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
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("target_specific_chip"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AdminPalette.AccentPrimarySoft,
                                selectedLabelColor = AdminPalette.AccentPrimary,
                                selectedLeadingIconColor = AdminPalette.AccentPrimary,
                                containerColor = AdminPalette.SubtleSurface,
                                labelColor = AdminPalette.TextSecondary,
                                iconColor = AdminPalette.TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = targetAudience == "specific",
                                borderColor = AdminPalette.BorderHairline,
                                selectedBorderColor = AdminPalette.AccentPrimary.copy(alpha = 0.55f)
                            )
                        )
                    }

                    AnimatedVisibility(
                        visible = targetAudience == "specific",
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = specificRecipient,
                                onValueChange = { specificRecipient = it },
                                label = { Text("Recipient Identifier (Email, UID, or FCM Token) *") },
                                placeholder = { Text("e.g., listener@domain.com or fcm_token...") },
                                singleLine = true,
                                shape = RoundedCornerShape(13.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("specific_recipient_input"),
                                colors = adminOutlinedFieldColors()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SuggestionChip(
                                    onClick = { specificRecipient = FirebaseManager.ADMIN_EMAIL },
                                    label = { Text("Admin Account", fontSize = 11.sp) },
                                    colors = SuggestionChipDefaults.suggestionChipColors(
                                        containerColor = AdminPalette.SubtleSurface,
                                        labelColor = AdminPalette.AccentPrimary
                                    ),
                                    border = SuggestionChipDefaults.suggestionChipBorder(
                                        enabled = true,
                                        borderColor = AdminPalette.BorderHairline
                                    )
                                )
                                SuggestionChip(
                                    onClick = { specificRecipient = "topic:vip_listeners" },
                                    label = { Text("VIP Listeners Topic", fontSize = 11.sp) },
                                    colors = SuggestionChipDefaults.suggestionChipColors(
                                        containerColor = AdminPalette.SubtleSurface,
                                        labelColor = AdminPalette.TextSecondary
                                    ),
                                    border = SuggestionChipDefaults.suggestionChipBorder(
                                        enabled = true,
                                        borderColor = AdminPalette.BorderHairline
                                    )
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Deep Link Picker
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(AdminPalette.SubtleSurface)
                        .border(0.75.dp, AdminPalette.BorderHairline, RoundedCornerShape(13.dp))
                        .clickable { showSongPickerDialog = true }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AdminIconBadge(
                        icon = Icons.Default.Link,
                        tint = AdminPalette.AccentPrimary,
                        size = 32.dp,
                        iconSize = 16.dp,
                        cornerRadius = 9.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (selectedSong != null) "Attached: ${selectedSong?.title}" else "Attach Song Deep Link (Optional)",
                            color = AdminPalette.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (selectedSong != null) "Tapping notification opens & streams this track" else "Choose a track from your online library",
                            color = AdminPalette.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    if (selectedSong != null) {
                        IconButton(
                            onClick = { selectedSong = null },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Clear",
                                tint = AdminPalette.TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    } else {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = AdminPalette.TextTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = notificationImageUrl,
                    onValueChange = { notificationImageUrl = it },
                    label = { Text("Banner Image URL (Optional)") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    shape = RoundedCornerShape(13.dp),
                    trailingIcon = {
                        if (notificationImageUrl.isNotEmpty()) {
                            IconButton(onClick = { notificationImageUrl = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = AdminPalette.TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = adminOutlinedFieldColors(AdminPalette.AccentWarning)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Cloud Function Endpoint indicator
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AdminPalette.InsetSurface)
                        .border(0.5.dp, AdminPalette.BorderHairline, RoundedCornerShape(10.dp))
                        .clickable {
                            tempEndpointInput = currentEndpointUrl
                            showEndpointConfigDialog = true
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.CloudQueue,
                        contentDescription = null,
                        tint = AdminPalette.AccentSuccess,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = currentEndpointUrl,
                        color = AdminPalette.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Configure",
                        color = AdminPalette.AccentPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (!lastDispatchResult.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    val isError = lastDispatchResult!!.startsWith("Dispatch error", ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isError) AdminPalette.AccentDangerSoft else AdminPalette.AccentSuccessSoft)
                            .border(
                                0.5.dp,
                                (if (isError) AdminPalette.AccentDanger else AdminPalette.AccentSuccess).copy(alpha = 0.35f),
                                RoundedCornerShape(10.dp)
                            )
                            .padding(10.dp)
                    ) {
                        Text(
                            text = lastDispatchResult!!,
                            color = if (isError) AdminPalette.AccentDanger else AdminPalette.AccentSuccess,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                            .height(48.dp)
                            .testTag("dispatch_notification_button"),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AdminPalette.AccentWarning,
                            contentColor = Color.Black,
                            disabledContainerColor = AdminPalette.AccentWarning.copy(alpha = 0.3f),
                            disabledContentColor = Color.Black.copy(alpha = 0.55f)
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
                                text = if (targetAudience == "specific") "Send to Recipient" else "Broadcast All",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }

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
                            .height(48.dp)
                            .testTag("test_device_notification_button"),
                        shape = RoundedCornerShape(13.dp),
                        border = BorderStroke(0.75.dp, AdminPalette.BorderMedium),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AdminPalette.TextPrimary)
                    ) {
                        Icon(Icons.Default.Vibration, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Test", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        // --- Notification History Header ---
        item {
            Spacer(modifier = Modifier.height(4.dp))
            AdminSectionHeader(
                title = "Dispatch History (${historyList.size})",
                subtitle = "Recent broadcasts sent from this device",
                trailing = if (historyList.isNotEmpty()) {
                    {
                        TextButton(
                            onClick = { showClearHistoryDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("Clear All", color = AdminPalette.AccentDanger, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                } else null
            )
        }

        if (historyList.isEmpty()) {
            item {
                AdminEmptyStateCard(
                    icon = Icons.Default.NotificationsNone,
                    title = "No Broadcasts Yet",
                    subtitle = "Dispatched push notifications will be logged here for quick re-testing."
                )
            }
        } else {
            items(historyList, key = { "${it.timestamp}_${it.title}" }) { record ->
                AdminSurfaceCard(
                    cornerRadius = 15.dp,
                    alpha = 0.065f,
                    contentPadding = PaddingValues(13.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = record.title,
                            color = AdminPalette.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = dateFormat.format(Date(record.timestamp)),
                            color = AdminPalette.TextTertiary,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = record.message,
                        color = AdminPalette.TextSecondary,
                        fontSize = 12.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 17.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            val isSpecific = record.target.contains("Specific", ignoreCase = true)
                            AdminStatusPill(
                                label = record.target,
                                color = if (isSpecific) AdminPalette.AccentPrimary else AdminPalette.AccentWarning
                            )
                            if (!record.songTitle.isNullOrBlank()) {
                                Text(
                                    text = "· ${record.songTitle}",
                                    color = AdminPalette.AccentPrimary,
                                    fontSize = 11.5.sp,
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
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("Re-test", color = AdminPalette.AccentPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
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
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Text(
                    text = "Select Song for Deep Link",
                    color = AdminPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.5.sp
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
                            color = AdminPalette.TextSecondary,
                            fontSize = 13.sp
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(onlineSongs, key = { if (it.id.isNotBlank()) it.id else it.path }) { song: Song ->
                                val isChosen = selectedSong?.id == song.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(if (isChosen) AdminPalette.AccentPrimarySoft else AdminPalette.SubtleSurface)
                                        .border(
                                            0.5.dp,
                                            if (isChosen) AdminPalette.AccentPrimary.copy(alpha = 0.45f) else AdminPalette.BorderHairline,
                                            RoundedCornerShape(11.dp)
                                        )
                                        .clickable {
                                            selectedSong = song
                                            showSongPickerDialog = false
                                        }
                                        .padding(11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = AdminPalette.AccentPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(song.title, color = AdminPalette.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(song.artist, color = AdminPalette.TextSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    Text("Close", color = AdminPalette.TextSecondary)
                }
            }
        )
    }

    // --- Cloud Function Configuration Dialog ---
    if (showEndpointConfigDialog) {
        AlertDialog(
            onDismissRequest = { showEndpointConfigDialog = false },
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdminIconBadge(icon = Icons.Default.Security, tint = AdminPalette.AccentSuccess, size = 32.dp, iconSize = 16.dp)
                    Text("Cloud Function Endpoint", color = AdminPalette.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.5.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Configures the backend Cloud Function URL triggered by the Admin area to dispatch FCM notifications.",
                        color = AdminPalette.TextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )

                    OutlinedTextField(
                        value = tempEndpointInput,
                        onValueChange = { tempEndpointInput = it },
                        label = { Text("Cloud Function URL") },
                        placeholder = { Text("https://us-central1-...") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = adminOutlinedFieldColors(AdminPalette.AccentSuccess)
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(AdminPalette.InsetSurface)
                            .border(0.5.dp, AdminPalette.BorderHairline, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "Security: Requests include your Firebase ID Token in the Authorization header. Only ${FirebaseManager.ADMIN_EMAIL} can trigger dispatches.",
                            color = AdminPalette.TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }

                    TextButton(
                        onClick = {
                            tempEndpointInput = AdminNotificationManager.DEFAULT_CLOUD_FUNCTION_URL
                        },
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text("Reset to Default URL", color = AdminPalette.AccentPrimary, fontSize = 12.sp)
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
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentSuccess,
                        contentColor = Color.Black
                    )
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEndpointConfigDialog = false }) {
                    Text("Cancel", color = AdminPalette.TextSecondary)
                }
            }
        )
    }

    // --- Clear History Confirmation Modal ---
    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = AdminPalette.DialogSurface,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Clear Dispatch History?", color = AdminPalette.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.5.sp) },
            text = {
                Text(
                    "This removes all saved push notification dispatch records from local history.",
                    color = AdminPalette.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        AdminNotificationManager.clearLocalNotificationHistory(context)
                        historyList = emptyList()
                        showClearHistoryDialog = false
                        Toast.makeText(context, "History cleared", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AdminPalette.AccentDangerSolid,
                        contentColor = Color.White
                    )
                ) {
                    Text("Clear All", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel", color = AdminPalette.TextSecondary)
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
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 110.dp
) {
    AdminNotificationScreen(
        viewModel = viewModel,
        modifier = modifier,
        bottomPadding = bottomPadding
    )
}
