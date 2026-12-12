package com.example.wrapped.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.firebase.FirebaseManager
import com.example.ui.GlassLevel
import com.example.ui.MusicViewModel
import com.example.ui.liquidGlass
import com.example.wrapped.WrappedHistoryItem
import com.example.wrapped.WrappedPeriodType
import com.example.wrapped.WrappedScheduleManager
import com.example.wrapped.WrappedShareManager

@Composable
fun WrappedHistoryScreen(
    viewModel: MusicViewModel,
    onBack: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    bottomPadding: Dp = 110.dp
) {
    val context = LocalContext.current
    val coordinator = viewModel.wrappedCoordinator
    val historyItems by coordinator.historyItems.collectAsStateWithLifecycle()
    val isHistoryLoading by coordinator.isHistoryLoading.collectAsStateWithLifecycle()
    val publicationStatus by coordinator.publicationStatus.collectAsStateWithLifecycle()
    val adminSettings by coordinator.adminSettings.collectAsStateWithLifecycle()
    val diagnostics by coordinator.diagnostics.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val isAdmin = currentUser?.isAdmin == true &&
        FirebaseManager.isAdminEmail(currentUser?.email)

    var selectedFilter by remember { mutableStateOf("All") }

    LaunchedEffect(Unit) {
        coordinator.revalidateAvailability(forceNetworkCheck = true)
        coordinator.refreshHistory()
        coordinator.refreshDiagnostics()
        if (isAdmin) {
            coordinator.loadAdminSettings()
        }
    }

    LaunchedEffect(publicationStatus.isAnyWrappedAvailable) {
        if (!publicationStatus.isAnyWrappedAvailable) {
            onBack()
        }
    }

    if (!publicationStatus.isAnyWrappedAvailable || publicationStatus.activeWindow == null) {
        return
    }

    val filteredItems = remember(historyItems, selectedFilter) {
        when (selectedFilter) {
            "Personal" -> historyItems.filter { it.scope == "personal" }
            "Global" -> historyItems.filter { it.scope == "global" }
            "Yearly" -> historyItems.filter { it.periodType == WrappedPeriodType.YEARLY }
            "Quarterly" -> historyItems.filter { it.periodType == WrappedPeriodType.QUARTERLY }
            else -> historyItems
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
            .testTag("wrapped_history_screen"),
        contentPadding = PaddingValues(bottom = bottomPadding + 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .liquidGlass(cornerRadius = 24.dp, alpha = 0.14f, level = GlassLevel.FLOATING, refractBackdrop = false)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = WrappedPalette.PureWhite)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Wrapped",
                                fontFamily = WrappedDisplayFontFamily,
                                fontWeight = FontWeight.Black,
                                fontSize = 23.sp,
                                color = WrappedPalette.LimeElectric
                            )
                            Text(
                                text = "History",
                                style = WrappedTypography.headline,
                                color = WrappedPalette.PureWhite
                            )
                        }
                        Text(
                            text = "Asia/Dhaka • ${publicationStatus.dhakaNowDisplay}",
                            style = WrappedTypography.caption,
                            color = WrappedPalette.MutedSilver
                        )
                    }
                }
                IconButton(
                    onClick = { coordinator.refreshHistory() },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(WrappedPalette.GlassControl)
                        .border(0.8.dp, WrappedPalette.BorderHairline, CircleShape)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh History", tint = WrappedPalette.PureWhite)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                publicationStatus.activeYearly?.let { yearly ->
                    QuickRecapButton(
                        title = yearly.displayTitle,
                        badge = "Active • ${yearly.daysRemaining}d left",
                        accentColor = WrappedPalette.LimeElectric,
                        onClick = { coordinator.openWrappedWindow(yearly, "personal") },
                        modifier = Modifier.weight(1f).testTag("open_yearly_wrapped_btn")
                    )
                }
                publicationStatus.activeQuarterly?.let { quarterly ->
                    QuickRecapButton(
                        title = quarterly.displayTitle,
                        badge = "Active • ${quarterly.daysRemaining}d left",
                        accentColor = WrappedPalette.AquaCyan,
                        onClick = { coordinator.openWrappedWindow(quarterly, "personal") },
                        modifier = Modifier.weight(1f).testTag("open_quarterly_wrapped_btn")
                    )
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("All", "Personal", "Global", "Yearly", "Quarterly")) { filter ->
                    val selected = filter == selectedFilter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) WrappedPalette.PureWhite else WrappedPalette.GlassSurface)
                            .border(
                                width = 0.9.dp,
                                color = if (selected) WrappedPalette.PureWhite else WrappedPalette.BorderHairline,
                                shape = RoundedCornerShape(999.dp)
                            )
                            .clickable { selectedFilter = filter }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = filter,
                            style = WrappedTypography.caption,
                            color = if (selected) WrappedPalette.BgDeep else WrappedPalette.PureWhite,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(WrappedPalette.GlassSurface)
                    .border(0.9.dp, WrappedPalette.BorderHairline, RoundedCornerShape(20.dp))
                    .padding(16.dp)
                    .testTag("wrapped_sync_diagnostics_card"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Listening Analytics Sync",
                        style = WrappedTypography.cardTitle,
                        color = WrappedPalette.PureWhite
                    )
                    Text(
                        text = if (diagnostics.pendingRoomEvents == 0) "Synced" else "${diagnostics.pendingRoomEvents} Pending",
                        style = WrappedTypography.caption,
                        color = if (diagnostics.pendingRoomEvents == 0) WrappedPalette.LiquidGreen else WrappedPalette.WarmAmber,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Device Outbox: ${diagnostics.syncedRoomEvents} synced / ${diagnostics.totalRoomEvents} events (${diagnostics.totalRoomSessions} sessions)",
                    style = WrappedTypography.caption,
                    color = WrappedPalette.MutedSilver
                )
                if (diagnostics.cloudEventsCount != null || diagnostics.cloudPersonalSnapshotsCount != null) {
                    Text(
                        text = "Supabase Cloud: ${diagnostics.cloudSessionsCount ?: 0} sessions • ${diagnostics.cloudEventsCount ?: 0} events • ${diagnostics.cloudPersonalSnapshotsCount ?: 0} snapshots • ${diagnostics.cloudActiveDaysCount ?: 0} active days",
                        style = WrappedTypography.caption,
                        color = WrappedPalette.AquaCyan
                    )
                    if (diagnostics.cloudSongStatsCount != null) {
                        val hoursSegment = diagnostics.cloudHourlyStatsCount?.let { " • $it hours" } ?: ""
                        Text(
                            text = "Cloud Stats Tables: ${diagnostics.cloudSongStatsCount} songs • ${diagnostics.cloudArtistStatsCount ?: 0} artists • ${diagnostics.cloudAlbumStatsCount ?: 0} albums • ${diagnostics.cloudGenreStatsCount ?: 0} genres$hoursSegment",
                            style = WrappedTypography.caption,
                            color = WrappedPalette.AquaCyan.copy(alpha = 0.85f)
                        )
                    }
                }
                if (diagnostics.lastSyncStatus.isNotBlank() && diagnostics.lastSyncStatus != "Idle") {
                    Text(
                        text = "Last Sync: ${diagnostics.lastSyncStatus}",
                        style = WrappedTypography.micro,
                        color = WrappedPalette.MutedSilver,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = {
                        coordinator.forceSyncNow { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = !diagnostics.isRefreshing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WrappedPalette.GlassElevated,
                        contentColor = WrappedPalette.PureWhite
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("wrapped_force_sync_btn")
                ) {
                    Text(
                        text = if (diagnostics.isRefreshing) "Syncing Listening Data..." else "Sync & Rebuild Wrapped",
                        style = WrappedTypography.caption,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (isAdmin) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(WrappedPalette.GlassSurface)
                        .border(0.9.dp, WrappedPalette.PeriwinkleViolet.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = WrappedPalette.AquaCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Admin Global Wrapped Controls", style = WrappedTypography.cardTitle, color = WrappedPalette.PureWhite)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Exclude Admin Plays from Global", style = WrappedTypography.bodyMedium, color = WrappedPalette.PureWhite)
                            Text("Prevents admin uploads/testing from skewing community charts", style = WrappedTypography.caption, color = WrappedPalette.MutedSilver)
                        }
                        Switch(
                            checked = adminSettings.excludeAdminFromGlobal,
                            onCheckedChange = { checked ->
                                coordinator.updateAdminSettings(checked, adminSettings.minGlobalListeners) { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                    if (diagnostics.adminCloudItemsCount != null || diagnostics.adminCloudGlobalSnapshotsCount != null) {
                        Text(
                            text = "Cloud Items: ${diagnostics.adminCloudItemsCount ?: 0} • Global Snapshots: ${diagnostics.adminCloudGlobalSnapshotsCount ?: 0}",
                            style = WrappedTypography.caption,
                            color = WrappedPalette.AquaCyan
                        )
                    }
                    diagnostics.recentJobs.take(3).forEach { jobSummary ->
                        Text(
                            text = "• $jobSummary",
                            style = WrappedTypography.micro,
                            color = WrappedPalette.MutedSilver,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = {
                            coordinator.triggerDueJobsNow { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WrappedPalette.GlassElevated,
                            contentColor = WrappedPalette.PureWhite
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Text("Run Due Publication & Archival Check", style = WrappedTypography.caption, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (isHistoryLoading && filteredItems.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = WrappedPalette.LimeElectric)
                }
            }
        } else if (filteredItems.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(WrappedPalette.GlassSurface)
                        .border(0.9.dp, WrappedPalette.BorderHairline, RoundedCornerShape(22.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.History, contentDescription = null, tint = WrappedPalette.AquaCyan, modifier = Modifier.size(36.dp))
                    Text("No Active Wrapped Snapshot Yet", style = WrappedTypography.cardTitle, color = WrappedPalette.PureWhite)
                    Text(
                        "Quarterly Wrapped is active Apr 1–7, Jul 1–7, and Oct 1–7. Yearly Wrapped is active Jan 1–10 (Asia/Dhaka).",
                        style = WrappedTypography.caption,
                        color = WrappedPalette.MutedSilver
                    )
                }
            }
        } else {
            items(filteredItems, key = { it.id }) { item ->
                WrappedHistoryCard(
                    item = item,
                    onReplay = {
                        val window = when (item.periodType) {
                            WrappedPeriodType.YEARLY -> WrappedScheduleManager.yearlyWindowForYear(item.periodYear)
                            WrappedPeriodType.QUARTERLY -> WrappedScheduleManager.quarterlyWindowForQuarter(
                                dataYear = item.periodYear,
                                quarter = (item.periodQuarter ?: item.periodMonth ?: 1).coerceIn(1, 3)
                            )
                            @Suppress("DEPRECATION")
                            WrappedPeriodType.MONTHLY -> null
                        }
                        if (window != null && WrappedScheduleManager.isWindowAccessibleNow(window)) {
                            coordinator.openWrappedWindow(window, item.scope)
                        } else {
                            onBack()
                        }
                    },
                    onOpenPlaylist = item.linkedPlaylistId?.let { pid -> { onOpenPlaylist(pid) } }
                )
            }
        }
    }
}

@Composable
private fun QuickRecapButton(
    title: String,
    badge: String,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(WrappedPalette.GlassSurface)
            .border(0.9.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.height(8.dp))
        Text(title, style = WrappedTypography.cardTitle, color = WrappedPalette.PureWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(badge, style = WrappedTypography.caption, color = WrappedPalette.MutedSilver)
    }
}

@Composable
private fun WrappedHistoryCard(
    item: WrappedHistoryItem,
    onReplay: () -> Unit,
    onOpenPlaylist: (() -> Unit)?
) {
    val accent = if (item.scope == "global") WrappedPalette.PeriwinkleViolet else WrappedPalette.LimeElectric
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(WrappedPalette.GlassSurface)
            .border(0.9.dp, WrappedPalette.BorderHairline, RoundedCornerShape(20.dp))
            .clickable(onClick = onReplay)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(WrappedPalette.BgElevated),
                contentAlignment = Alignment.Center
            ) {
                if (!item.heroArtworkUri.isNullOrBlank()) {
                    AsyncImage(model = item.heroArtworkUri, contentDescription = item.displayTitle, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(
                        imageVector = if (item.scope == "global") Icons.Default.Public else Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = accent
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.displayTitle, style = WrappedTypography.cardTitle, color = WrappedPalette.PureWhite, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.subtitle, style = WrappedTypography.caption, color = WrappedPalette.MutedSilver)
                Text(
                    "${WrappedShareManager.formatDurationPretty(item.totalListenMs)} • ${item.totalPlays} plays",
                    style = WrappedTypography.caption,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            }
            Icon(Icons.Default.PlayArrow, contentDescription = "Open Wrapped", tint = accent)
        }
        if (item.topTitle != null || onOpenPlaylist != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.topTitle?.let { "#1 $it" } ?: "",
                    style = WrappedTypography.caption,
                    color = WrappedPalette.OffWhite.copy(alpha = 0.85f),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (onOpenPlaylist != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(WrappedPalette.GlassElevated)
                            .border(0.7.dp, WrappedPalette.AquaCyan.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenPlaylist)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = WrappedPalette.AquaCyan, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Playlist", style = WrappedTypography.micro, color = WrappedPalette.PureWhite, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
