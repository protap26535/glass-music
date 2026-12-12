package com.example.wrapped

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import coil.Coil
import coil.request.ImageRequest
import com.example.data.MusicDao
import com.example.data.MusicRepository
import com.example.data.OnlineAlbum
import com.example.data.OnlineArtist
import com.example.data.PlaylistEntity
import com.example.data.Song
import com.example.data.SongSourceType
import com.example.data.SupabaseApiClient
import com.example.data.SupabaseConfig
import com.example.firebase.AppUser
import com.example.firebase.FirebaseManager
import com.example.player.MusicPlaybackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

class WrappedCoordinator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val musicDao: MusicDao,
    private val musicRepository: MusicRepository,
    private val playbackManager: MusicPlaybackManager,
    private val currentUserFlow: StateFlow<AppUser?>,
    private val onlineArtistsProvider: () -> List<OnlineArtist>,
    private val knownSongsProvider: () -> List<Song>,
    private val onlineAlbumsProvider: () -> List<OnlineAlbum> = { emptyList() },
    private val playlistsProvider: () -> List<PlaylistEntity> = { emptyList() },
    httpClient: OkHttpClient = SupabaseApiClient.sharedHttpClient,
    tokenProvider: suspend (Boolean) -> String? = { forceRefresh ->
        FirebaseManager.getCurrentUserIdToken(forceRefresh = forceRefresh)
    },
    supabaseUrlProvider: () -> String = { SupabaseConfig.getSupabaseUrl() },
    supabaseAnonKeyProvider: () -> String = { SupabaseConfig.getSupabaseAnonKey() },
    isConfiguredProvider: () -> Boolean = { SupabaseConfig.isConfigured() }
) {
    val analyticsRepository = ListeningAnalyticsRepository(
        context = context,
        musicDao = musicDao,
        httpClient = httpClient,
        tokenProvider = tokenProvider,
        supabaseUrlProvider = supabaseUrlProvider,
        supabaseAnonKeyProvider = supabaseAnonKeyProvider,
        isConfiguredProvider = isConfiguredProvider
    )

    val guestMigrationManager = GuestDataMigrationManager(
        context = context,
        musicDao = musicDao,
        httpClient = httpClient,
        tokenProvider = tokenProvider,
        supabaseUrlProvider = supabaseUrlProvider,
        supabaseAnonKeyProvider = supabaseAnonKeyProvider,
        isConfiguredProvider = isConfiguredProvider
    )

    val repository = WrappedRepository(
        context = context,
        musicDao = musicDao,
        musicRepository = musicRepository,
        analyticsRepository = analyticsRepository,
        httpClient = httpClient,
        guestMigrationManager = guestMigrationManager,
        tokenProvider = tokenProvider,
        supabaseUrlProvider = supabaseUrlProvider,
        supabaseAnonKeyProvider = supabaseAnonKeyProvider,
        isConfiguredProvider = isConfiguredProvider
    )

    val analyticsTracker = ListeningAnalyticsTracker(
        context = context,
        musicDao = musicDao,
        playbackManager = playbackManager,
        currentUserIdProvider = { currentUserFlow.value?.uid },
        analyticsRepository = analyticsRepository,
        guestIdProvider = { guestMigrationManager.getOrCreateGuestUuidSync() },
        onEventsCommitted = {
            scope.launch(Dispatchers.IO) {
                val activeUid = currentUserFlow.value?.uid
                if (activeUid.isNullOrBlank()) {
                    guestMigrationManager.evaluateReminderEligibility(isAuthenticated = false)
                } else {
                    syncOrSchedulePendingEvents(activeUid)
                }
            }
        }
    )

    val shouldShowGuestSignInReminder: StateFlow<Boolean> = guestMigrationManager.shouldShowSignInReminder
    val guestMigrationStatus: StateFlow<GuestMigrationStatus> = guestMigrationManager.migrationStatus

    private val _publicationStatus = MutableStateFlow(WrappedScheduleManager.getPublicationStatus())
    val publicationStatus: StateFlow<WrappedPublicationStatus> = _publicationStatus.asStateFlow()

    private val _activeRecap = MutableStateFlow<WrappedCombinedRecap?>(null)
    val activeRecap: StateFlow<WrappedCombinedRecap?> = _activeRecap.asStateFlow()

    private val _activeScopeMode = MutableStateFlow("personal")
    val activeScopeMode: StateFlow<String> = _activeScopeMode.asStateFlow()

    private val _isStoryVisible = MutableStateFlow(false)
    val isStoryVisible: StateFlow<Boolean> = _isStoryVisible.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _historyItems = MutableStateFlow<List<WrappedHistoryItem>>(emptyList())
    val historyItems: StateFlow<List<WrappedHistoryItem>> = _historyItems.asStateFlow()

    private val _isHistoryLoading = MutableStateFlow(false)
    val isHistoryLoading: StateFlow<Boolean> = _isHistoryLoading.asStateFlow()

    private val _adminSettings = MutableStateFlow(WrappedAdminSettings())
    val adminSettings: StateFlow<WrappedAdminSettings> = _adminSettings.asStateFlow()

    private val _diagnostics = MutableStateFlow(WrappedDiagnosticsSummary())
    val diagnostics: StateFlow<WrappedDiagnosticsSummary> = _diagnostics.asStateFlow()

    private val _heroAmbientColors = MutableStateFlow(
        Triple(Color(0xFF3A3D42), Color(0xFF282B30), Color(0xFF52565E))
    )
    val heroAmbientColors: StateFlow<Triple<Color, Color, Color>> = _heroAmbientColors.asStateFlow()

    val wrappedViewModel: WrappedViewModel by lazy { WrappedViewModel(this) }

    private var initialized = false
    private var boundaryTimerJob: Job? = null
    private var networkCallbackRegistered = false
    var onWrappedBecameUnavailable: (() -> Unit)? = null

    fun isWrappedCurrentlyAvailable(): Boolean =
        WrappedScheduleManager.getPublicationStatus().isAnyWrappedAvailable

    fun dismissGuestSignInReminder() {
        scope.launch {
            guestMigrationManager.dismissSignInReminder()
        }
    }

    fun start() {
        if (initialized) return
        initialized = true
        analyticsTracker.start()
        refreshPublicationStatus()
        registerNetworkReconnectObserver()

        scope.launch {
            revalidateAvailability(forceNetworkCheck = true)
        }

        scope.launch {
            var lastUid: String? = "__uninitialized__"
            currentUserFlow
                .map { it?.uid }
                .distinctUntilChanged()
                .collect { uid ->
                    val accountSwitched = lastUid != "__uninitialized__" && lastUid != uid
                    lastUid = uid
                    analyticsTracker.onAuthUserChanged(uid)
                    if (accountSwitched) {
                        _activeRecap.value = null
                        pushStateToViewModel()
                    }
                    if (!uid.isNullOrBlank()) {
                        val migrationOutcome = guestMigrationManager.onAuthenticatedUserSignedIn(uid)
                        if (migrationOutcome is GuestMigrationOutcome.RetryableFailure) {
                            WrappedSyncScheduler.enqueuePendingSync(context, replaceExisting = false)
                        }
                        syncOrSchedulePendingEvents(uid)
                    } else {
                        guestMigrationManager.onUserSignedOut()
                    }
                    preloadActiveRecapInternal(forceRefresh = false)
                    refreshHistory()
                }
        }
    }

    fun onAppResumed() {
        scope.launch {
            revalidateAvailability(forceNetworkCheck = true)
            runCatching { analyticsTracker.recoverOrphanDraftIfAny() }
            val uid = currentUserFlow.value?.uid
            if (!uid.isNullOrBlank()) {
                val migrationOutcome = guestMigrationManager.onAuthenticatedUserSignedIn(uid)
                if (migrationOutcome is GuestMigrationOutcome.RetryableFailure) {
                    WrappedSyncScheduler.enqueuePendingSync(context, replaceExisting = false)
                }
                syncOrSchedulePendingEvents(uid)
            }
        }
    }

    suspend fun revalidateAvailability(forceNetworkCheck: Boolean = true) {
        if (forceNetworkCheck) {
            runCatching { repository.fetchAuthoritativePublicationStatus() }
        }
        refreshPublicationStatus()
        val status = _publicationStatus.value
        if (!status.isAnyWrappedAvailable) {
            runCatching { repository.evictExpiredWrappedSnapshotsCache() }
            _activeRecap.value = null
            _historyItems.value = emptyList()
            if (_isStoryVisible.value) {
                closeStory()
            } else {
                pushStateToViewModel()
            }
            onWrappedBecameUnavailable?.invoke()
        }
    }

    private fun registerNetworkReconnectObserver() {
        if (networkCallbackRegistered) return
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(
                request,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        scope.launch {
                            revalidateAvailability(forceNetworkCheck = true)
                            val uid = currentUserFlow.value?.uid
                            if (!uid.isNullOrBlank()) {
                                val migrationOutcome = guestMigrationManager.onAuthenticatedUserSignedIn(uid)
                                if (migrationOutcome is GuestMigrationOutcome.RetryableFailure) {
                                    WrappedSyncScheduler.enqueuePendingSync(context, replaceExisting = false)
                                }
                                syncOrSchedulePendingEvents(uid)
                            }
                        }
                    }
                }
            )
            networkCallbackRegistered = true
        }
    }

    private fun scheduleBoundaryExpirationTimer() {
        boundaryTimerJob?.cancel()
        val active = _publicationStatus.value.activeWindow ?: return
        boundaryTimerJob = scope.launch {
            while (isActive) {
                val remaining = active.expiresAtEpochMs - WrappedScheduleManager.currentAuthoritativeEpochMs()
                if (remaining <= 0L) {
                    revalidateAvailability(forceNetworkCheck = true)
                    break
                }
                delay((remaining + 150L).coerceAtMost(3_600_000L))
            }
        }
    }

    fun onCatalogUpdated() {
        scope.launch {
            preloadActiveRecapInternal(forceRefresh = false)
            refreshHistory()
        }
    }

    private suspend fun preloadActiveRecapInternal(forceRefresh: Boolean = false) {
        refreshPublicationStatus()
        val status = _publicationStatus.value
        val activeRecapCurrent = _activeRecap.value
        val candidate = if (_isStoryVisible.value && activeRecapCurrent != null) {
            val p = activeRecapCurrent.personal
            WrappedWindowInfo(
                periodType = p.periodType,
                periodKey = p.periodKey,
                periodYear = p.periodYear,
                periodMonth = p.periodMonth,
                displayTitle = p.displayTitle,
                subtitle = "",
                windowStartEpochMs = p.windowStartEpochMs,
                windowEndEpochMs = p.windowEndEpochMs,
                publishedAtEpochMs = p.publishedAtEpochMs,
                expiresAtEpochMs = p.expiresAtEpochMs,
                isActiveNow = !p.isArchived,
                isArchivedNow = p.isArchived,
                daysRemaining = 0,
                periodQuarter = p.periodQuarter
            ).takeIf { WrappedScheduleManager.isWindowAccessibleNow(it) }
        } else {
            status.activeWindow
        }

        val target = candidate
        if (target == null || !status.isAnyWrappedAvailable) {
            runCatching { repository.evictExpiredWrappedSnapshotsCache() }
            _activeRecap.value = null
            if (_isStoryVisible.value) {
                closeStory()
            } else {
                pushStateToViewModel()
            }
            return
        }

        val user = currentUserFlow.value
        val safeDisplayName = WrappedShareManager.sanitizeListenerDisplayName(user?.displayName ?: user?.email)
        val result = runCatching {
            repository.loadWrappedRecap(
                window = target,
                userId = user?.uid,
                displayName = safeDisplayName,
                onlineArtists = onlineArtistsProvider(),
                knownSongs = knownSongsProvider(),
                forceRefresh = forceRefresh
            )
        }
        val err = result.exceptionOrNull()
        if (err is WrappedUnavailableException) {
            refreshPublicationStatus()
            _activeRecap.value = null
            _historyItems.value = emptyList()
            if (_isStoryVisible.value) closeStory() else pushStateToViewModel()
            onWrappedBecameUnavailable?.invoke()
            return
        }
        val recap = result.getOrNull() ?: return

        _activeRecap.value = recap
        extractHeroAmbientColors(recap)
        pushStateToViewModel()
    }

    private suspend fun syncOrSchedulePendingEvents(userId: String?) {
        val uid = userId?.takeIf { !GuestDataMigrationManager.isGuestId(it) }
            ?: run {
                Log.d("WRAPPED_PIPELINE", "Sync skipped: guest/signed-out local session")
                return
            }
        val outcome = analyticsRepository.syncPendingEventsDetailed(uid)
        val hasRemaining = analyticsRepository.hasPendingEventsForUser(uid)
        if (outcome is ListeningSyncOutcome.RetryableFailure || hasRemaining) {
            Log.d("WRAPPED_PIPELINE", "Scheduling WorkManager retry/drain for pending Room events")
            WrappedSyncScheduler.enqueuePendingSync(context, replaceExisting = false)
        }
        refreshDiagnostics()
    }

    fun refreshPublicationStatus() {
        _publicationStatus.value = WrappedScheduleManager.getPublicationStatus()
        scheduleBoundaryExpirationTimer()
    }

    fun openActiveOrLatestWrapped(
        preferYearly: Boolean? = null,
        scopeMode: String = "personal",
        forceRefresh: Boolean = false,
        startInOverview: Boolean = true
    ) {
        refreshPublicationStatus()
        val status = _publicationStatus.value
        val target = when {
            preferYearly == true -> status.activeYearly
            preferYearly == false -> status.activeQuarterly
            else -> status.activeWindow
        }
        if (target == null || !WrappedScheduleManager.isWindowAccessibleNow(target)) {
            _activeRecap.value = null
            _historyItems.value = emptyList()
            closeStory()
            onWrappedBecameUnavailable?.invoke()
            return
        }
        openWrappedWindow(target, scopeMode, forceRefresh, startInOverview)
    }

    fun openWrappedWindow(
        window: WrappedWindowInfo,
        scopeMode: String = "personal",
        forceRefresh: Boolean = false,
        startInOverview: Boolean = true
    ) {
        if (!WrappedScheduleManager.isWindowAccessibleNow(window)) {
            refreshPublicationStatus()
            _activeRecap.value = null
            _historyItems.value = emptyList()
            _errorMessage.value = null
            closeStory()
            scope.launch { repository.evictExpiredWrappedSnapshotsCache() }
            onWrappedBecameUnavailable?.invoke()
            return
        }

        val resolvedScope = if (scopeMode == "global") "global" else "personal"
        _activeScopeMode.value = resolvedScope
        _isStoryVisible.value = true
        _isLoading.value = true
        _errorMessage.value = null
        if (startInOverview && resolvedScope == "personal") {
            wrappedViewModel.openOverviewHub()
        } else {
            wrappedViewModel.startStoryFromSlide(0, resolvedScope)
        }
        pushStateToViewModel()

        scope.launch {
            try {
                val user = currentUserFlow.value
                val safeDisplayName = WrappedShareManager.sanitizeListenerDisplayName(user?.displayName ?: user?.email)
                val recap = repository.loadWrappedRecap(
                    window = window,
                    userId = user?.uid,
                    displayName = safeDisplayName,
                    onlineArtists = onlineArtistsProvider(),
                    knownSongs = knownSongsProvider(),
                    forceRefresh = forceRefresh
                )
                if (!WrappedScheduleManager.isWindowAccessibleNow(window)) {
                    throw WrappedUnavailableException(
                        code = "WRAPPED_EXPIRED",
                        isExpired = true,
                        message = "${window.displayTitle} has expired."
                    )
                }
                _activeRecap.value = recap
                extractHeroAmbientColors(recap)
                refreshHistory()
            } catch (unavail: WrappedUnavailableException) {
                refreshPublicationStatus()
                _activeRecap.value = null
                _historyItems.value = emptyList()
                _errorMessage.value = null
                closeStory()
                onWrappedBecameUnavailable?.invoke()
            } catch (t: Throwable) {
                _errorMessage.value = t.message ?: "Unable to load Wrapped right now."
            } finally {
                _isLoading.value = false
                pushStateToViewModel()
            }
        }
    }

    fun switchStoryScope(scopeMode: String) {
        _activeScopeMode.value = if (scopeMode == "global") "global" else "personal"
        pushStateToViewModel()
    }

    fun markWrappedPlaybackOwner(ownerPageKey: String?) {
        playbackManager.setWrappedPlaybackOwner(ownerPageKey)
    }

    fun onActiveWrappedPageChanged(activePageKey: String?) {
        val stopped = playbackManager.stopWrappedPlayback(activeStoryOwnerKey = activePageKey)
        if (stopped) {
            wrappedViewModel.clearTrackPreview()
        }
    }

    fun closeStory() {
        _isStoryVisible.value = false
        onActiveWrappedPageChanged(null)
        pushStateToViewModel()
    }

    private fun pushStateToViewModel() {
        wrappedViewModel.syncFromCoordinator(
            isVisible = _isStoryVisible.value,
            isLoading = _isLoading.value,
            errorMessage = _errorMessage.value,
            recap = _activeRecap.value,
            scopeMode = _activeScopeMode.value
        )
    }

    fun refreshHistory() {
        scope.launch {
            _isHistoryLoading.value = true
            try {
                val user = currentUserFlow.value
                val safeDisplayName = WrappedShareManager.sanitizeListenerDisplayName(user?.displayName ?: user?.email)
                val items = repository.loadWrappedHistory(
                    userId = user?.uid,
                    displayName = safeDisplayName,
                    onlineArtists = onlineArtistsProvider(),
                    knownSongs = knownSongsProvider()
                )
                _historyItems.value = items
                refreshDiagnostics()
            } finally {
                _isHistoryLoading.value = false
            }
        }
    }

    fun refreshDiagnostics() {
        scope.launch {
            val user = currentUserFlow.value
            val summary = repository.loadDiagnostics(
                userId = user?.uid,
                isAdmin = user?.isAdmin == true
            )
            _diagnostics.value = summary
        }
    }

    fun forceSyncNow(onResult: ((Boolean, String) -> Unit)? = null) {
        scope.launch {
            _diagnostics.value = _diagnostics.value.copy(isRefreshing = true)
            try {
                analyticsTracker.flushNowSuspend()
                val user = currentUserFlow.value
                val uid = user?.uid
                if (uid.isNullOrBlank()) {
                    refreshDiagnostics()
                    onResult?.invoke(false, "Sign in with Google to sync listening history to Supabase")
                    return@launch
                }
                val outcome = analyticsRepository.syncPendingEventsDetailed(uid)
                val msg = when (outcome) {
                    is ListeningSyncOutcome.Synced -> "Synced ${outcome.syncedCount} listening events to Supabase"
                    ListeningSyncOutcome.NothingToSync -> "All local listening events are already synced"
                    ListeningSyncOutcome.AuthRequired -> "Sign in required for cloud sync"
                    ListeningSyncOutcome.NotConfigured -> "Supabase URL/Key not configured"
                    is ListeningSyncOutcome.RetryableFailure -> {
                        WrappedSyncScheduler.enqueuePendingSync(context, replaceExisting = true)
                        "Queued for retry: ${outcome.reason}"
                    }
                }
                Log.i("WRAPPED_PIPELINE", "forceSyncNow completed: $msg")
                refreshHistory()
                refreshDiagnostics()
                _activeRecap.value?.let { current ->
                    val window = WrappedWindowInfo(
                        periodType = current.personal.periodType,
                        periodKey = current.personal.periodKey,
                        periodYear = current.personal.periodYear,
                        periodMonth = current.personal.periodMonth,
                        displayTitle = current.personal.displayTitle,
                        subtitle = "",
                        windowStartEpochMs = current.personal.windowStartEpochMs,
                        windowEndEpochMs = current.personal.windowEndEpochMs,
                        publishedAtEpochMs = current.personal.publishedAtEpochMs,
                        expiresAtEpochMs = current.personal.expiresAtEpochMs,
                        isActiveNow = !current.personal.isArchived,
                        isArchivedNow = current.personal.isArchived,
                        daysRemaining = 0,
                        periodQuarter = current.personal.periodQuarter
                    )
                    if (WrappedScheduleManager.isWindowAccessibleNow(window)) {
                        openWrappedWindow(
                            window = window,
                            scopeMode = _activeScopeMode.value,
                            forceRefresh = true,
                            startInOverview = wrappedViewModel.uiState.value.showOverviewHub
                        )
                    } else {
                        _activeRecap.value = null
                        closeStory()
                    }
                }
                onResult?.invoke(outcome !is ListeningSyncOutcome.RetryableFailure, msg)
            } finally {
                _diagnostics.value = _diagnostics.value.copy(isRefreshing = false)
            }
        }
    }

    fun buildPlayableSongsForPersonal(personal: PersonalWrappedData): List<Song> =
        buildPlayableSongs(personal.topSongs, personal.periodYear)

    fun buildPlayableSongs(topSongs: List<WrappedTopSong>, fallbackYear: Int): List<Song> {
        val known = knownSongsProvider()
        val byId = known.filter { it.id.isNotBlank() }.associateBy { it.id }
        val byPath = known.filter { it.path.isNotBlank() }.associateBy { it.path }
        return topSongs.map { ts ->
            buildPlayableSong(ts, fallbackYear, byId, byPath, known)
        }
    }

    fun buildPlayableSong(
        ts: WrappedTopSong,
        fallbackYear: Int,
        byId: Map<String, Song> = knownSongsProvider().filter { it.id.isNotBlank() }.associateBy { it.id },
        byPath: Map<String, Song> = knownSongsProvider().filter { it.path.isNotBlank() }.associateBy { it.path },
        knownSongs: List<Song> = knownSongsProvider()
    ): Song = resolvePlayableSong(ts, fallbackYear, byId, byPath, knownSongs)

    fun hasPlayableAudio(song: Song): Boolean = Companion.hasPlayableAudio(song)

    fun resolveTopSongForGenre(
        genreStat: WrappedGenreStat,
        personal: PersonalWrappedData
    ): WrappedTopSong? = Companion.resolveTopSongForGenre(genreStat, personal, knownSongsProvider())

    fun resolveTopSongForArtist(
        artist: WrappedTopArtist,
        personal: PersonalWrappedData
    ): WrappedTopSong? = Companion.resolveTopSongForArtist(artist, personal, knownSongsProvider())

    companion object {
        fun resolvePlayableSong(
            ts: WrappedTopSong,
            fallbackYear: Int,
            byId: Map<String, Song>,
            byPath: Map<String, Song>,
            knownSongs: List<Song>
        ): Song {
            val directMatch = ts.songId.takeIf { it.isNotBlank() }?.let { byId[it] }
                ?: ts.songPath.takeIf { it.isNotBlank() }?.let { byPath[it] }
            if (directMatch != null) return directMatch

            val normTitle = ts.title.trim()
            val normArtist = ts.artistName.trim()
            val metadataMatch = if (normTitle.isNotBlank()) {
                knownSongs.firstOrNull { song ->
                    song.title.trim().equals(normTitle, ignoreCase = true) &&
                        (normArtist.isBlank() || song.artist.trim().equals(normArtist, ignoreCase = true))
                }
            } else null
            if (metadataMatch != null) return metadataMatch

            return Song(
                path = ts.songPath.ifBlank { ts.audioUrl ?: ts.songId },
                title = ts.title,
                artist = ts.artistName,
                duration = ts.trackDurationMs,
                album = ts.albumName,
                year = fallbackYear,
                genre = ts.genre,
                artworkUri = ts.artworkUri,
                sourceType = if (ts.isOnline) SongSourceType.ONLINE else SongSourceType.LOCAL,
                id = ts.songId,
                audioUrl = ts.audioUrl,
                isPublished = true,
                artistId = ts.artistId
            )
        }

        fun hasPlayableAudio(song: Song): Boolean {
            if (song.isOnline) {
                val hasAudioUrl = !song.audioUrl.isNullOrBlank() && !song.audioUrl.equals("null", ignoreCase = true)
                val hasR2Key = !song.r2ObjectKey.isNullOrBlank()
                val hasHttpPath = song.path.startsWith("http://", ignoreCase = true) ||
                    song.path.startsWith("https://", ignoreCase = true)
                val hasCustomPath = song.path.isNotBlank() && song.path != song.id
                return hasAudioUrl || hasR2Key || hasHttpPath || hasCustomPath
            }
            return song.path.isNotBlank() && song.path != song.id
        }

        fun resolveTopSongForGenre(
            genreStat: WrappedGenreStat,
            personal: PersonalWrappedData,
            catalogSongs: List<Song>
        ): WrappedTopSong? {
            val direct = genreStat.topSong
            if (direct != null) return direct

            val targetGenre = genreStat.genre.trim()
            val fromTopSongs = personal.topSongs.firstOrNull {
                it.genre.trim().equals(targetGenre, ignoreCase = true)
            }
            if (fromTopSongs != null) return fromTopSongs

            val matchedCatalogSong = catalogSongs.firstOrNull {
                it.genre.trim().equals(targetGenre, ignoreCase = true) && hasPlayableAudio(it)
            } ?: catalogSongs.firstOrNull {
                targetGenre.isNotBlank() &&
                    it.genre.contains(targetGenre, ignoreCase = true) &&
                    hasPlayableAudio(it)
            }
            return matchedCatalogSong?.toWrappedTopSong(rank = 1)
        }

        fun resolveTopSongForArtist(
            artist: WrappedTopArtist,
            personal: PersonalWrappedData,
            catalogSongs: List<Song>
        ): WrappedTopSong? {
            val topSongs = personal.topSongs
            val byTopSongId = artist.topSongId?.takeIf { it.isNotBlank() }?.let { sid ->
                topSongs.firstOrNull { it.songId == sid }
            }
            if (byTopSongId != null) return byTopSongId

            val byArtistInTop = topSongs.firstOrNull {
                (!artist.artistId.isNullOrBlank() && it.artistId == artist.artistId) ||
                    it.artistName.trim().equals(artist.artistName.trim(), ignoreCase = true)
            }
            if (byArtistInTop != null) return byArtistInTop

            val byTopSongIdInCatalog = artist.topSongId?.takeIf { it.isNotBlank() }?.let { sid ->
                catalogSongs.firstOrNull { it.id == sid || it.path == sid }
            }
            if (byTopSongIdInCatalog != null) return byTopSongIdInCatalog.toWrappedTopSong(rank = 1)

            val byArtistInCatalog = catalogSongs.firstOrNull { song ->
                hasPlayableAudio(song) && (
                    (!artist.artistId.isNullOrBlank() && song.artistId == artist.artistId) ||
                        song.artist.trim().equals(artist.artistName.trim(), ignoreCase = true)
                    )
            }
            if (byArtistInCatalog != null) return byArtistInCatalog.toWrappedTopSong(rank = 1)

            val byTitle = artist.topSongTitle?.takeIf { it.isNotBlank() }?.let { title ->
                topSongs.firstOrNull { it.title.trim().equals(title.trim(), ignoreCase = true) }
            }
            return byTitle ?: topSongs.firstOrNull()
        }

        private fun Song.toWrappedTopSong(rank: Int): WrappedTopSong = WrappedTopSong(
            rank = rank,
            songId = id.ifBlank { path },
            songPath = path.ifBlank { audioUrl ?: id },
            title = title.ifBlank { "Untitled Track" },
            artistId = artistId,
            artistName = artist.ifBlank { "Unknown Artist" },
            albumName = album.ifBlank { "Single" },
            genre = genre.ifBlank { "Music" },
            artworkUri = coverUrl?.takeIf { it.isNotBlank() } ?: artworkUri,
            audioUrl = audioUrl,
            isOnline = isOnline,
            trackDurationMs = duration,
            playCount = 1,
            listenMs = duration.coerceAtLeast(0L)
        )
    }

    fun sharePoster(posterType: WrappedPosterType, onComplete: (Boolean, String) -> Unit) =
        sharePoster(posterType, WrappedPosterTheme.AURORA, onComplete)

    fun sharePoster(
        posterType: WrappedPosterType,
        theme: WrappedPosterTheme = WrappedPosterTheme.AURORA,
        onComplete: (Boolean, String) -> Unit
    ) {
        val recap = _activeRecap.value
        if (recap == null) {
            onComplete(false, "Wrapped summary is still loading")
            return
        }
        scope.launch {
            val res = WrappedShareManager.generateAndSharePoster(context, recap, posterType, theme)
            if (res.isSuccess) {
                onComplete(true, "Poster ready to share")
            } else {
                onComplete(false, res.exceptionOrNull()?.message ?: "Could not create poster")
            }
        }
    }

    fun loadAdminSettings() {
        scope.launch {
            repository.loadAdminSettings().getOrNull()?.let {
                _adminSettings.value = it
            }
        }
    }

    fun updateAdminSettings(
        excludeAdminFromGlobal: Boolean,
        minGlobalListeners: Int,
        onResult: (Boolean, String) -> Unit
    ) {
        scope.launch {
            val res = repository.updateAdminSettings(excludeAdminFromGlobal, minGlobalListeners)
            if (res.isSuccess) {
                _adminSettings.value = res.getOrThrow()
                onResult(true, "Wrapped global privacy settings updated")
            } else {
                onResult(false, res.exceptionOrNull()?.message ?: "Update failed")
            }
        }
    }

    fun triggerDueJobsNow(onResult: (Boolean, String) -> Unit) {
        scope.launch {
            val res = repository.triggerDueWrappedJobs()
            if (res.isSuccess) {
                refreshPublicationStatus()
                refreshHistory()
                onResult(true, "Due Wrapped snapshots refreshed")
            } else {
                onResult(false, res.exceptionOrNull()?.message ?: "Scheduler check failed")
            }
        }
    }

    fun flushAnalytics() {
        analyticsTracker.flushBlocking()
    }

    private fun extractHeroAmbientColors(recap: WrappedCombinedRecap) {
        val artworkUri = recap.personal.topSongs.firstNotNullOfOrNull { it.artworkUri?.takeIf(String::isNotBlank) }
            ?: recap.personal.topArtists.firstNotNullOfOrNull { it.imageUrl?.takeIf(String::isNotBlank) }
            ?: recap.global?.topSongs?.firstNotNullOfOrNull { it.artworkUri?.takeIf(String::isNotBlank) }

        if (artworkUri.isNullOrBlank()) {
            _heroAmbientColors.value = Triple(Color(0xFF3A3D42), Color(0xFF282B30), Color(0xFF52565E))
            return
        }
        scope.launch(Dispatchers.IO) {
            val bmp = try {
                val req = ImageRequest.Builder(context)
                    .data(artworkUri)
                    .size(64, 64)
                    .allowHardware(false)
                    .build()
                val res = Coil.imageLoader(context).execute(req)
                (res.drawable as? BitmapDrawable)?.bitmap
            } catch (_: Throwable) {
                null
            } ?: return@launch

            val extracted = withContext(Dispatchers.Default) {
                deriveAmbientTriple(bmp)
            }
            _heroAmbientColors.value = extracted
        }
    }

    private fun deriveAmbientTriple(bitmap: Bitmap): Triple<Color, Color, Color> {
        val palette = Palette.from(bitmap).maximumColorCount(12).generate()
        val pInt = palette.getVibrantColor(palette.getDarkVibrantColor(palette.getMutedColor(0x3A3D42)))
        val sInt = palette.getDarkMutedColor(palette.getDarkVibrantColor(0x282B30))
        val tInt = palette.getLightVibrantColor(palette.getVibrantColor(0x52565E))
        return Triple(Color(pInt), Color(sInt), Color(tInt))
    }
}
