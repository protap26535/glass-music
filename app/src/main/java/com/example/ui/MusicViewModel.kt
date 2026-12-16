package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.palette.graphics.Palette
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.player.MusicPlaybackManager
import com.example.util.LrcParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MusicViewModel(application: Application) : AndroidViewModel(application) {
    private val TAG = "MusicViewModel"
    private val database: MusicDatabase by lazy {
        MusicDatabase.getInstance(application)
    }
    private val repository: MusicRepository by lazy {
        MusicRepository(database.musicDao(), application)
    }
    val onlineRepository: OnlineMusicRepository by lazy {
        OnlineMusicRepository(application)
    }
    val communityRepository: CommunityPlaylistRepository by lazy {
        CommunityPlaylistRepository(application)
    }
    val playbackManager = MusicPlaybackManager.getInstance(application)

    // User & Firebase Auth state
    val currentUser = com.example.firebase.FirebaseManager.currentUser
    val authError = com.example.firebase.FirebaseManager.authError

    val wrappedCoordinator: com.example.wrapped.WrappedCoordinator by lazy {
        com.example.wrapped.WrappedCoordinator(
            context = application,
            scope = viewModelScope,
            musicDao = database.musicDao(),
            musicRepository = repository,
            playbackManager = playbackManager,
            currentUserFlow = currentUser,
            onlineArtistsProvider = { _onlineArtists.value + _adminArtists.value },
            knownSongsProvider = {
                (_allSongs.value + _allOnlinePublishedSongs.value + _onlineFeaturedSongs.value + _onlineTrendingSongs.value)
                    .distinctBy { it.id.ifBlank { it.path } }
            },
            onlineAlbumsProvider = { _onlineAlbums.value },
            playlistsProvider = { playlists.value }
        )
    }

    // Community Playlists state
    private val _communityPlaylists = MutableStateFlow<List<PublicPlaylist>>(emptyList())
    val communityPlaylists: StateFlow<List<PublicPlaylist>> = _communityPlaylists.asStateFlow()

    private val _isCommunityLoading = MutableStateFlow(false)
    val isCommunityLoading: StateFlow<Boolean> = _isCommunityLoading.asStateFlow()

    // Cache state (Online Audio = 0.0 MB, Artwork <= 20 MB)
    private val _audioCacheSize = MutableStateFlow("0.0 MB")
    val audioCacheSize: StateFlow<String> = _audioCacheSize.asStateFlow()

    private val _artworkCacheSize = MutableStateFlow("0.0 MB")
    val artworkCacheSize: StateFlow<String> = _artworkCacheSize.asStateFlow()

    private val _totalDisposableCacheSize = MutableStateFlow("0.0 MB")
    val totalDisposableCacheSize: StateFlow<String> = _totalDisposableCacheSize.asStateFlow()

    // Songs Section Source State
    enum class SongsSourceView { LOCAL, ONLINE }

    private val _songsSourceView = MutableStateFlow(SongsSourceView.LOCAL)
    val songsSourceView: StateFlow<SongsSourceView> = _songsSourceView.asStateFlow()

    fun setSongsSourceView(view: SongsSourceView) {
        _songsSourceView.value = view
        if (view == SongsSourceView.ONLINE && _allOnlinePublishedSongs.value.isEmpty()) {
            loadAllOnlinePublishedSongs()
        }
    }

    private val _allOnlinePublishedSongs = MutableStateFlow<List<Song>>(emptyList())
    val allOnlinePublishedSongs: StateFlow<List<Song>> = _allOnlinePublishedSongs.asStateFlow()

    private val _isOnlineLibraryLoading = MutableStateFlow(false)
    val isOnlineLibraryLoading: StateFlow<Boolean> = _isOnlineLibraryLoading.asStateFlow()

    private val _onlineLibraryError = MutableStateFlow<String?>(null)
    val onlineLibraryError: StateFlow<String?> = _onlineLibraryError.asStateFlow()

    val onlineSearchQuery = MutableStateFlow("")
    val localSearchQuery = MutableStateFlow("")

    private val _onlineLibraryFilteredSongs = MutableStateFlow<List<Song>>(emptyList())
    val onlineLibraryFilteredSongs: StateFlow<List<Song>> = _onlineLibraryFilteredSongs.asStateFlow()

    // UI state streams
    private val _allSongs = MutableStateFlow<List<Song>>(emptyList())
    val allSongs: StateFlow<List<Song>> = _allSongs.asStateFlow()

    // Online Streaming state streams
    private val _onlineFeaturedSongs = MutableStateFlow<List<Song>>(emptyList())
    val onlineFeaturedSongs: StateFlow<List<Song>> = _onlineFeaturedSongs.asStateFlow()
    val onlineSongs: StateFlow<List<Song>> = _onlineFeaturedSongs.asStateFlow()

    private val _onlineTrendingSongs = MutableStateFlow<List<Song>>(emptyList())
    val onlineTrendingSongs: StateFlow<List<Song>> = _onlineTrendingSongs.asStateFlow()

    private val _onlineArtists = MutableStateFlow<List<OnlineArtist>>(emptyList())
    val onlineArtists: StateFlow<List<OnlineArtist>> = _onlineArtists.asStateFlow()

    private val _selectedOnlineArtist = MutableStateFlow<OnlineArtist?>(null)
    val selectedOnlineArtist: StateFlow<OnlineArtist?> = _selectedOnlineArtist.asStateFlow()

    private val _selectedArtistSongs = MutableStateFlow<List<Song>>(emptyList())
    val selectedArtistSongs: StateFlow<List<Song>> = _selectedArtistSongs.asStateFlow()

    private val _isSelectedArtistSongsLoading = MutableStateFlow(false)
    val isSelectedArtistSongsLoading: StateFlow<Boolean> = _isSelectedArtistSongsLoading.asStateFlow()

    fun selectOnlineArtist(artist: OnlineArtist?) {
        _selectedOnlineArtist.value = artist
        if (artist != null && onlineRepository.isValidUuid(artist.id)) {
            loadSongsForArtist(artist.id)
        } else {
            _selectedArtistSongs.value = emptyList()
        }
    }

    fun loadSongsForArtist(artistId: String) {
        if (!onlineRepository.isValidUuid(artistId)) {
            android.util.Log.e("ArtistProfile", "loadSongsForArtist: invalid artist UUID '$artistId'")
            return
        }
        viewModelScope.launch {
            _selectedArtistSongs.value = emptyList()
            _isSelectedArtistSongsLoading.value = true
            try {
                android.util.Log.d("ArtistProfile", "loadSongsForArtist START: Querying songs.artist_id = '$artistId'")
                val res = onlineRepository.fetchSongsByArtistId(artistId)
                if (res.isSuccess) {
                    val songs = res.getOrNull() ?: emptyList()
                    _selectedArtistSongs.value = songs
                    android.util.Log.i("ArtistProfile", "loadSongsForArtist SUCCESS: loaded ${songs.size} songs for artist '$artistId'")
                } else {
                    android.util.Log.e("ArtistProfile", "loadSongsForArtist FAILED: ${res.exceptionOrNull()?.message}")
                }
            } catch (e: Exception) {
                android.util.Log.e("ArtistProfile", "loadSongsForArtist EXCEPTION: ${e.message}", e)
            } finally {
                _isSelectedArtistSongsLoading.value = false
            }
        }
    }

    private val _onlineAlbums = MutableStateFlow<List<OnlineAlbum>>(emptyList())
    val onlineAlbums: StateFlow<List<OnlineAlbum>> = _onlineAlbums.asStateFlow()

    private val _onlineSearchResults = MutableStateFlow<List<Song>>(emptyList())
    val onlineSearchResults: StateFlow<List<Song>> = _onlineSearchResults.asStateFlow()

    private val _isOnlineLoading = MutableStateFlow(false)
    val isOnlineLoading: StateFlow<Boolean> = _isOnlineLoading.asStateFlow()

    private val _onlineGenreFilter = MutableStateFlow("All")
    val onlineGenreFilter: StateFlow<String> = _onlineGenreFilter.asStateFlow()

    private val _supabaseStatus = MutableStateFlow<SupabaseConnectionStatus?>(null)
    val supabaseStatus: StateFlow<SupabaseConnectionStatus?> = _supabaseStatus.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    // ==========================================
    // ADMIN MEDIA UPLOAD & SONG MANAGEMENT
    // ==========================================
    private val _adminSongs = MutableStateFlow<List<Song>>(emptyList())
    val adminSongs: StateFlow<List<Song>> = _adminSongs.asStateFlow()

    private val _isAdminLoading = MutableStateFlow(false)
    val isAdminLoading: StateFlow<Boolean> = _isAdminLoading.asStateFlow()

    // ==========================================
    // ADMIN FEATURED ARTISTS MANAGEMENT
    // ==========================================
    private val _adminArtists = MutableStateFlow<List<OnlineArtist>>(emptyList())
    val adminArtists: StateFlow<List<OnlineArtist>> = _adminArtists.asStateFlow()

    private val _isAdminArtistsLoading = MutableStateFlow(false)
    val isAdminArtistsLoading: StateFlow<Boolean> = _isAdminArtistsLoading.asStateFlow()

    // ==========================================
    // SONG REQUESTS (USER SUBMISSIONS & ADMIN MANAGEMENT)
    // ==========================================
    private val _isSubmittingRequest = MutableStateFlow(false)
    val isSubmittingRequest: StateFlow<Boolean> = _isSubmittingRequest.asStateFlow()

    private val _requestSubmissionSuccess = MutableStateFlow<Boolean>(false)
    val requestSubmissionSuccess: StateFlow<Boolean> = _requestSubmissionSuccess.asStateFlow()

    private val _adminSongRequests = MutableStateFlow<List<SongRequest>>(emptyList())
    val adminSongRequests: StateFlow<List<SongRequest>> = _adminSongRequests.asStateFlow()

    private val _isAdminRequestsLoading = MutableStateFlow(false)
    val isAdminRequestsLoading: StateFlow<Boolean> = _isAdminRequestsLoading.asStateFlow()

    private val _adminUploadState = MutableStateFlow(AdminUploadState())
    val adminUploadState: StateFlow<AdminUploadState> = _adminUploadState.asStateFlow()

    val playlists: StateFlow<List<PlaylistEntity>> = repository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favorites: StateFlow<List<FavoriteEntity>> = repository.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoritePaths: StateFlow<Set<String>> = favorites
        .map { list -> list.mapTo(HashSet(list.size * 2)) { it.songPath } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val recentlyPlayed: StateFlow<List<PlaybackHistoryEntity>> = repository.recentlyPlayed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mostPlayed: StateFlow<List<PlaybackHistoryEntity>> = repository.mostPlayed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Search query & active state
    val searchQuery = MutableStateFlow("")
    private val _isSearchActive = MutableStateFlow(false)
    val isSearchActive: StateFlow<Boolean> = _isSearchActive.asStateFlow()

    // Active screen navigation state with history back stack
    private val navigationBackStack = NavigationBackStack(NavigationBackStack.ROOT_ROUTE)
    private val _backStack = MutableStateFlow(navigationBackStack.asList())
    val backStack: StateFlow<List<String>> = _backStack.asStateFlow()

    private val _currentScreen = MutableStateFlow(navigationBackStack.current) // "home", "songs", "albums", "artists", "folders", "playlists", "settings"
    val currentScreen: StateFlow<String> = _currentScreen.asStateFlow()

    val canNavigateBack: Boolean
        get() = navigationBackStack.canGoBack

    // Lyrics State (managed by race-free LyricsCoordinator)
    private val lyricsCoordinator: LyricsCoordinator by lazy {
        LyricsCoordinator(
            scope = viewModelScope,
            resolveLyrics = { song -> repository.resolveLyrics(song) },
            aiLyricsGenerator = { title, artist -> GeminiService.fetchLyricsResult(title, artist) },
            saveLocalLyrics = { song, lyricsText, isSynced ->
                repository.saveGeneratedLyrics(song, lyricsText, isSynced)
            },
            clearLocalCache = { song -> repository.clearLyricsCache(song) },
            saveBackendLyrics = { song, lyricsText, isSynced ->
                persistAiLyricsToBackendIfAuthorized(song, lyricsText, isSynced)
            },
            onSongUpdated = { updatedSong ->
                playbackManager.updateSongInQueue(updatedSong)
            }
        )
    }

    val lyricsUiState: StateFlow<LyricsUiState>
        get() = lyricsCoordinator.lyricsUiState

    val currentLyrics: StateFlow<String>
        get() = lyricsCoordinator.currentLyrics

    val isLyricsSynced: StateFlow<Boolean>
        get() = lyricsCoordinator.isLyricsSynced

    val lrcLines: StateFlow<List<LrcLine>>
        get() = lyricsCoordinator.lrcLines

    private val sharedPrefs = application.getSharedPreferences("glass_music_prefs", android.content.Context.MODE_PRIVATE)

    private val _lyricsOffsetMs = MutableStateFlow(sharedPrefs.getLong("lyrics_offset_ms", 0L))
    val lyricsOffsetMs: StateFlow<Long> = _lyricsOffsetMs.asStateFlow()

    fun updateLyricsOffset(offsetMs: Long) {
        _lyricsOffsetMs.value = offsetMs
        sharedPrefs.edit().putLong("lyrics_offset_ms", offsetMs).apply()
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        val newOffset = _lyricsOffsetMs.value + deltaMs
        updateLyricsOffset(newOffset)
    }

    val isGeneratingLyrics: StateFlow<Boolean>
        get() = lyricsCoordinator.isGeneratingLyrics

    val lyricsError: StateFlow<String?>
        get() = lyricsCoordinator.lyricsError

    // Dynamic Artwork Colors (neutral charcoal/graphite/silver-gray until artwork is extracted)
    private val _artworkColor = MutableStateFlow(Color(0xFF3A3D42))
    val artworkColor: StateFlow<Color> = _artworkColor.asStateFlow()

    private val _artworkColorSecondary = MutableStateFlow(Color(0xFF282B30))
    val artworkColorSecondary: StateFlow<Color> = _artworkColorSecondary.asStateFlow()

    private val _artworkColorTertiary = MutableStateFlow(Color(0xFF52565E))
    val artworkColorTertiary: StateFlow<Color> = _artworkColorTertiary.asStateFlow()

    private var colorExtractionJob: Job? = null

    private val _artworkBitmap = MutableStateFlow<Bitmap?>(null)
    val artworkBitmap: StateFlow<Bitmap?> = _artworkBitmap.asStateFlow()

    init {
        playbackManager.onSongSkipped = { song ->
            onlineRepository.recommender.recordSongSkipped(song, currentUser.value?.uid)
        }
        playbackManager.onSongCompleted = { song ->
            onlineRepository.recommender.recordSongCompleted(song, currentUser.value?.uid)
        }
        loadSongs()
        loadOnlineMusic()
        loadCommunityPlaylists()
        refreshCacheSize()
        observeCurrentSong()
        wrappedCoordinator.onWrappedBecameUnavailable = {
            clearWrappedFromBackStack()
        }
        wrappedCoordinator.start()
    }

    override fun onCleared() {
        wrappedCoordinator.flushAnalytics()
        super.onCleared()
    }

    fun playWrappedSongs(personal: com.example.wrapped.PersonalWrappedData, startIndex: Int = 0) {
        val queue = wrappedCoordinator.buildPlayableSongsForPersonal(personal)
        if (queue.isNotEmpty()) {
            playbackManager.setPlaybackOriginContext("wrapped")
            playbackManager.setQueue(queue, startIndex.coerceIn(0, queue.lastIndex), autoPlay = true)
        }
    }

    private var lastHomeScreenVisitTime = 0L

    fun onHomeScreenEntered() {
        val now = System.currentTimeMillis()
        if (now - lastHomeScreenVisitTime > 2000L) {
            lastHomeScreenVisitTime = now
            refreshHomeRecommendations()
        }
    }

    fun refreshHomeRecommendations() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val uid = currentUser.value?.uid
                val history = recentlyPlayed.value
                val favs = favorites.value
                val currentGenre = _onlineGenreFilter.value
                coroutineScope {
                    val featuredDeferred = async {
                        onlineRepository.getFeaturedSongs(
                            userId = uid,
                            roomRecentlyPlayed = history,
                            roomFavorites = favs,
                            recordHistory = true
                        )
                    }
                    val secondaryDeferred = async {
                        if (currentGenre != "All") {
                            onlineRepository.getSongsByGenre(
                                genre = currentGenre,
                                userId = uid,
                                roomRecentlyPlayed = history,
                                roomFavorites = favs
                            )
                        } else {
                            onlineRepository.getTrendingSongs(
                                userId = uid,
                                roomRecentlyPlayed = history,
                                roomFavorites = favs
                            )
                        }
                    }
                    val featured = featuredDeferred.await()
                    if (featured.isNotEmpty()) {
                        _onlineFeaturedSongs.value = featured
                    }
                    val secondary = secondaryDeferred.await()
                    if (secondary.isNotEmpty()) {
                        _onlineTrendingSongs.value = secondary
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "refreshHomeRecommendations error: ${e.message}", e)
            }
        }
    }

    private var onlineSearchJob: Job? = null
    private var onlineLibrarySearchJob: Job? = null

    fun loadOnlineMusic(forceRefresh: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            _isOnlineLoading.value = true
            _isOnlineLibraryLoading.value = true
            _onlineLibraryError.value = null
            try {
                if (forceRefresh) {
                    onlineRepository.invalidateCatalogCache()
                }
                coroutineScope {
                    // Launch independent artists and albums requests concurrently with the song catalog
                    val artistsDeferred = async { onlineRepository.getFeaturedArtists() }
                    val albumsDeferred = async { onlineRepository.getAlbums() }
                    val catalogRes = onlineRepository.getAllPublishedSongs(limit = 300, forceRefresh = forceRefresh)

                    if (catalogRes.isSuccess) {
                        val catalogList = catalogRes.getOrNull() ?: emptyList()
                        _allOnlinePublishedSongs.value = catalogList
                        if (onlineSearchQuery.value.isBlank()) {
                            _onlineLibraryFilteredSongs.value = catalogList
                        }
                        _onlineLibraryError.value = null
                    } else {
                        val ex = catalogRes.exceptionOrNull()
                        val errorMsg = if (ex is java.net.UnknownHostException || ex is java.io.IOException) {
                            "No Internet Connection"
                        } else {
                            ex?.message ?: "Unable to load online library"
                        }
                        _onlineLibraryError.value = errorMsg
                    }
                    // Unblock the online Songs library tab immediately once the catalog is resolved
                    _isOnlineLibraryLoading.value = false

                    val uid = currentUser.value?.uid
                    val history = recentlyPlayed.value
                    val favs = favorites.value
                    val featuredDeferred = async {
                        onlineRepository.getFeaturedSongs(
                            userId = uid,
                            roomRecentlyPlayed = history,
                            roomFavorites = favs,
                            recordHistory = true
                        )
                    }
                    val trendingDeferred = async {
                        onlineRepository.getTrendingSongs(
                            userId = uid,
                            roomRecentlyPlayed = history,
                            roomFavorites = favs
                        )
                    }

                    _onlineFeaturedSongs.value = featuredDeferred.await()
                    _onlineTrendingSongs.value = trendingDeferred.await()
                    _onlineArtists.value = artistsDeferred.await()
                    _onlineAlbums.value = albumsDeferred.await()
                    wrappedCoordinator.onCatalogUpdated()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load online music: ${e.message}", e)
            } finally {
                _isOnlineLoading.value = false
                _isOnlineLibraryLoading.value = false
            }
        }
        loadAdminArtists()
    }

    fun searchOnline(query: String) {
        onlineSearchJob?.cancel()
        if (query.isBlank()) {
            _onlineSearchResults.value = emptyList()
            return
        }
        onlineSearchJob = viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(250L)
            _isOnlineLoading.value = true
            try {
                _onlineSearchResults.value = onlineRepository.searchSongs(query)
            } catch (e: Exception) {
                Log.e(TAG, "Online search failed: ${e.message}", e)
            } finally {
                _isOnlineLoading.value = false
            }
        }
    }

    fun filterOnlineGenre(genre: String) {
        _onlineGenreFilter.value = genre
        viewModelScope.launch(Dispatchers.IO) {
            _isOnlineLoading.value = true
            try {
                val uid = currentUser.value?.uid
                val history = recentlyPlayed.value
                val favs = favorites.value
                val songs = if (genre == "All") {
                    _onlineFeaturedSongs.value.ifEmpty {
                        onlineRepository.getFeaturedSongs(
                            userId = uid,
                            roomRecentlyPlayed = history,
                            roomFavorites = favs,
                            recordHistory = false
                        )
                    }
                } else {
                    onlineRepository.getSongsByGenre(
                        genre = genre,
                        userId = uid,
                        roomRecentlyPlayed = history,
                        roomFavorites = favs
                    )
                }
                _onlineTrendingSongs.value = songs
            } catch (e: Exception) {
                Log.e(TAG, "Filter genre failed: ${e.message}", e)
            } finally {
                _isOnlineLoading.value = false
            }
        }
    }

    fun testSupabaseConnection(onResult: ((Boolean, String) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = onlineRepository.testConnection()
            if (res.isSuccess) {
                val status = res.getOrNull()!!
                _supabaseStatus.value = status
                withContext(Dispatchers.Main) {
                    onResult?.invoke(true, status.message)
                }
            } else {
                val msg = res.exceptionOrNull()?.message ?: "Connection failed"
                _supabaseStatus.value = SupabaseConnectionStatus(false, SupabaseConfig.getSupabaseUrl(), msg)
                withContext(Dispatchers.Main) {
                    onResult?.invoke(false, msg)
                }
            }
        }
    }

    fun saveSupabaseConfig(url: String, anonKey: String, cdnUrl: String) {
        SupabaseConfig.saveCustomConfig(url, anonKey, cdnUrl)
        loadOnlineMusic(forceRefresh = true)
        testSupabaseConnection()
    }

    fun loadAllOnlinePublishedSongs(force: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            _isOnlineLibraryLoading.value = true
            _onlineLibraryError.value = null
            try {
                val res = onlineRepository.getAllPublishedSongs(limit = 300, forceRefresh = force)
                if (res.isSuccess) {
                    val list = res.getOrNull() ?: emptyList()
                    _allOnlinePublishedSongs.value = list
                    _onlineLibraryFilteredSongs.value = list
                    Log.d("ONLINE_ROOT", "[ONLINE_ROOT] VIEWMODEL_RESULT=${list.size}")
                    _onlineLibraryError.value = null
                } else {
                    val ex = res.exceptionOrNull()
                    val errorMsg = if (ex is java.net.UnknownHostException || ex is java.io.IOException) {
                        "No Internet Connection"
                    } else {
                        ex?.message ?: "Unable to load online library"
                    }
                    _onlineLibraryError.value = errorMsg
                    Log.d("ONLINE_ROOT", "[ONLINE_ROOT] VIEWMODEL_RESULT=0 (error: $errorMsg)")
                }
            } catch (e: Exception) {
                _onlineLibraryError.value = e.message ?: "No Internet Connection"
                Log.d("ONLINE_ROOT", "[ONLINE_ROOT] VIEWMODEL_RESULT=0 (exception: ${e.message})")
            } finally {
                _isOnlineLibraryLoading.value = false
            }
        }
    }

    fun searchOnlinePublishedLibrary(query: String) {
        onlineSearchQuery.value = query
        onlineLibrarySearchJob?.cancel()
        if (query.isBlank()) {
            _onlineLibraryFilteredSongs.value = _allOnlinePublishedSongs.value
            return
        }
        val localMatches = _allOnlinePublishedSongs.value.filter {
            it.title.contains(query, ignoreCase = true) ||
            it.artist.contains(query, ignoreCase = true) ||
            it.album.contains(query, ignoreCase = true) ||
            it.genre.contains(query, ignoreCase = true)
        }
        _onlineLibraryFilteredSongs.value = localMatches

        onlineLibrarySearchJob = viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(250L)
            _isOnlineLibraryLoading.value = true
            try {
                val remoteMatches = try {
                    onlineRepository.searchSongs(query)
                } catch (_: Throwable) {
                    emptyList()
                }
                if (remoteMatches.isNotEmpty()) {
                    val combined = (localMatches + remoteMatches).distinctBy { it.id.ifBlank { it.path } }
                    _onlineLibraryFilteredSongs.value = combined
                }
            } catch (e: Exception) {
                Log.e(TAG, "Online library search error: ${e.message}", e)
            } finally {
                _isOnlineLibraryLoading.value = false
            }
        }
    }

    fun scanLocalDirectory(treeUri: android.net.Uri, onComplete: ((Int) -> Unit)? = null) {
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                val added = repository.scanDirectoryUri(treeUri)
                repository.triggerLocalRefresh()
                onComplete?.invoke(added)
            } catch (e: Exception) {
                Log.e(TAG, "Failed scanning local directory: ${e.message}", e)
                onComplete?.invoke(0)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun playOnlineSong(song: Song, queue: List<Song> = emptyList()) {
        val playQueue = if (queue.isNotEmpty()) queue else listOf(song)
        val idx = playQueue.indexOfFirst { it.id == song.id || it.path == song.path }.coerceAtLeast(0)
        playbackManager.setPlaybackOriginContext("library")
        playbackManager.setQueue(playQueue, idx, autoPlay = true)
    }

    private val _pendingOpenPlayerFromDeepLink = MutableStateFlow<Long?>(null)
    val pendingOpenPlayerFromDeepLink: StateFlow<Long?> = _pendingOpenPlayerFromDeepLink.asStateFlow()

    private val _deepLinkFallbackMessage = MutableStateFlow<String?>(null)
    val deepLinkFallbackMessage: StateFlow<String?> = _deepLinkFallbackMessage.asStateFlow()

    fun consumePendingOpenPlayerFromDeepLink() {
        _pendingOpenPlayerFromDeepLink.value = null
    }

    fun consumeDeepLinkFallbackMessage() {
        _deepLinkFallbackMessage.value = null
    }

    private var lastDeepLinkSongId: String? = null
    private var lastDeepLinkHandledAtMs: Long = 0L
    private var deepLinkPlaybackJob: Job? = null

    fun playSongById(songId: String) {
        val cleanId = songId.trim()
        if (cleanId.isBlank()) return

        val now = System.currentTimeMillis()
        if (cleanId == lastDeepLinkSongId && (now - lastDeepLinkHandledAtMs) < 1500L) {
            Log.d("GlassMusicPublish", "Skipped duplicate deep-link playback within 1.5s for songId=$cleanId")
            return
        }
        lastDeepLinkSongId = cleanId
        lastDeepLinkHandledAtMs = now
        Log.i("GlassMusicPublish", "Deep-link resolution started for songId=$cleanId")

        // Avoid duplicate playback initialization if this exact song is already active
        if (playbackManager.currentSong.value?.id == cleanId) {
            Log.d("GlassMusicPublish", "Song $cleanId already active; opening player sheet")
            _pendingOpenPlayerFromDeepLink.value = System.nanoTime()
            return
        }

        deepLinkPlaybackJob?.cancel()
        deepLinkPlaybackJob = viewModelScope.launch {
            val inMemoryMatch = findLoadedSongById(cleanId)
            val resolvedSong = if (inMemoryMatch != null) {
                Log.d("GlassMusicPublish", "Resolved deep-link songId=$cleanId from in-memory catalog")
                inMemoryMatch
            } else {
                Log.d("GlassMusicPublish", "Fetching deep-link songId=$cleanId directly from Supabase")
                val directRes = onlineRepository.fetchSongById(cleanId)
                val fetched = directRes.getOrNull()
                if (fetched != null) {
                    if (fetched.isOnline && _allOnlinePublishedSongs.value.none { it.id == fetched.id }) {
                        _allOnlinePublishedSongs.value = listOf(fetched) + _allOnlinePublishedSongs.value
                    }
                    if (_onlineFeaturedSongs.value.isEmpty()) {
                        loadOnlineMusic()
                    }
                    fetched
                } else {
                    if (directRes.isFailure) {
                        Log.w("GlassMusicPublish", "Direct fetchSongById($cleanId) failed: ${directRes.exceptionOrNull()?.message}")
                    }
                    // Last check in case startup catalog load populated lists concurrently
                    findLoadedSongById(cleanId)
                }
            }

            if (resolvedSong != null) {
                val catalog = if (resolvedSong.isOnline) {
                    (_allOnlinePublishedSongs.value + _onlineFeaturedSongs.value + _onlineTrendingSongs.value)
                        .distinctBy { it.id.ifBlank { it.path } }
                } else {
                    _allSongs.value.distinctBy { it.id.ifBlank { it.path } }
                }
                val queue = if (catalog.any { it.id == resolvedSong.id }) catalog else listOf(resolvedSong) + catalog
                Log.i("GlassMusicPublish", "Starting playback for deep-link song '${resolvedSong.title}' ($cleanId)")
                playOnlineSong(resolvedSong, queue)
                _pendingOpenPlayerFromDeepLink.value = System.nanoTime()
            } else {
                Log.w("GlassMusicPublish", "Deep-link target song unavailable: id=$cleanId")
                navigateTo(NavigationBackStack.ROOT_ROUTE)
                _pendingOpenPlayerFromDeepLink.value = null
                _deepLinkFallbackMessage.value = "This song is currently unavailable. Explore more tracks on Glass Music."
            }
        }
    }

    private fun findLoadedSongById(songId: String): Song? {
        return _allOnlinePublishedSongs.value.firstOrNull { it.id == songId }
            ?: _onlineFeaturedSongs.value.firstOrNull { it.id == songId }
            ?: _onlineTrendingSongs.value.firstOrNull { it.id == songId }
            ?: _adminSongs.value.firstOrNull { it.id == songId }
            ?: _allSongs.value.firstOrNull { it.id == songId }
    }

    private var loadSongsJob: Job? = null

    private fun loadSongs() {
        if (loadSongsJob?.isActive == true) {
            repository.triggerLocalRefresh()
            return
        }
        loadSongsJob?.cancel()
        loadSongsJob = viewModelScope.launch(Dispatchers.IO) {
            repository.loadAllSongs().collect { songs ->
                _allSongs.value = songs
            }
        }
    }

    private var lastObservedSongPath: String? = null
    private fun observeCurrentSong() {
        viewModelScope.launch {
            playbackManager.currentSong.collect { song ->
                if (song != null) {
                    val isNewTrack = lastObservedSongPath != song.path
                    lastObservedSongPath = song.path
                    if (isNewTrack) {
                        // Record play history only when switching tracks
                        repository.recordSongPlayed(song)
                        if (song.isOnline) {
                            onlineRepository.recordRecentlyPlayed(song, 0L)
                        }
                        onlineRepository.recommender.recordSongPlayed(song, currentUser.value?.uid)

                        // Extract dynamic artwork & colors
                        extractArtworkAndColors(song)
                    }

                    // Resolve/refresh lyrics via coordinator (deduplicates unchanged songs)
                    lyricsCoordinator.onActiveSongChanged(song)
                } else {
                    lastObservedSongPath = null
                    colorExtractionJob?.cancel()
                    _artworkColor.value = Color(0xFF3A3D42)
                    _artworkColorSecondary.value = Color(0xFF282B30)
                    _artworkColorTertiary.value = Color(0xFF52565E)
                    _artworkBitmap.value = null
                    lyricsCoordinator.onActiveSongChanged(null)
                }
            }
        }
    }

    // Bounded byte-aware LRU cache for embedded artwork to prevent unbounded heap growth
    private val artworkCacheMaxBytes = ((Runtime.getRuntime().maxMemory() / 16L).toInt()).coerceIn(2 * 1024 * 1024, 8 * 1024 * 1024)
    private val artworkCache = object : android.util.LruCache<String, ByteArray>(artworkCacheMaxBytes) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size.coerceAtLeast(1)
    }
    private val missingArtworkCache = android.util.LruCache<String, Boolean>(512)

    // Bounded LRU cache for dynamic palette colors to make track switching instantaneous
    private val songColorsCache = android.util.LruCache<String, Triple<Color, Color, Color>>(256)

    fun getCachedArtworkFast(songPath: String): ByteArray? = artworkCache.get(songPath)

    fun isArtworkKnownMissing(songPath: String): Boolean = missingArtworkCache.get(songPath) == true

    suspend fun getSongArtwork(songPath: String): ByteArray? {
        artworkCache.get(songPath)?.let { return it }
        if (missingArtworkCache.get(songPath) == true) {
            return null
        }
        val bytes = repository.getEmbeddedArtwork(songPath)
        if (bytes != null && bytes.isNotEmpty()) {
            artworkCache.put(songPath, bytes)
        } else {
            missingArtworkCache.put(songPath, true)
        }
        return bytes
    }

    fun generateLyrics(song: Song) {
        lyricsCoordinator.generateLyrics(song) { playbackManager.currentSong.value }
    }

    private suspend fun persistAiLyricsToBackendIfAuthorized(
        song: Song,
        lyricsText: String,
        isSynced: Boolean
    ): Song? {
        if (!song.isOnline) return null
        if (!song.lyricsUrl.isNullOrBlank() || !song.lyricsLrcUrl.isNullOrBlank()) return null
        if (!com.example.firebase.FirebaseManager.isAdmin()) return null
        if (!onlineRepository.isValidUuid(song.id)) return null

        return try {
            val ext = if (isSynced) "lrc" else "txt"
            val sanitizedName = AdminMediaHelper.sanitizeStorageFileName("${song.title}_ai_lyrics", ext)
            val mime = if (isSynced) "application/x-subrip" else "text/plain"
            val uploadRes = onlineRepository.uploadStorageFile(
                bucket = "lyrics",
                path = sanitizedName,
                bytes = lyricsText.toByteArray(Charsets.UTF_8),
                mimeType = mime,
                routingKey = sanitizedName
            )
            val uploadedUrl = uploadRes.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
            val updateRes = onlineRepository.updateSong(
                song.id,
                mapOf(
                    "lyrics_url" to uploadedUrl,
                    "lyrics_lrc_url" to uploadedUrl
                )
            )
            if (updateRes.isSuccess) {
                song.copy(lyricsUrl = uploadedUrl, lyricsLrcUrl = uploadedUrl)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Optional backend lyrics sync skipped: ${e.message}")
            null
        }
    }

    private fun decodeDownsampledPaletteBitmap(bytes: ByteArray, targetSizePx: Int = 64): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var inSampleSize = 1
            if (bounds.outWidth > targetSizePx || bounds.outHeight > targetSizePx) {
                val halfW = bounds.outWidth / 2
                val halfH = bounds.outHeight / 2
                while ((halfW / inSampleSize) >= targetSizePx && (halfH / inSampleSize) >= targetSizePx) {
                    inSampleSize *= 2
                }
            }
            val opts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                this.inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractArtworkAndColors(song: Song) {
        // Fast path: instant cached color restore
        songColorsCache.get(song.path)?.let { cachedColors ->
            colorExtractionJob?.cancel()
            _artworkColor.value = cachedColors.first
            _artworkColorSecondary.value = cachedColors.second
            _artworkColorTertiary.value = cachedColors.third
            return
        }

        colorExtractionJob?.cancel()
        colorExtractionJob = viewModelScope.launch {
            val canReadLocalEmbedded = !song.isOnline ||
                song.path.startsWith("/") ||
                song.path.startsWith("file://", ignoreCase = true) ||
                song.path.startsWith("content://", ignoreCase = true)

            val bytes = if (canReadLocalEmbedded) getSongArtwork(song.path) else null
            if (bytes != null) {
                val colors = withContext(Dispatchers.Default) {
                    val sampled = decodeDownsampledPaletteBitmap(bytes, targetSizePx = 64) ?: return@withContext null
                    try {
                        extractMaterialPaletteColors(sampled)
                    } finally {
                        if (!sampled.isRecycled) {
                            sampled.recycle()
                        }
                    }
                }
                if (colors != null) {
                    songColorsCache.put(song.path, colors)
                    if (lastObservedSongPath == song.path) {
                        _artworkColor.value = colors.first
                        _artworkColorSecondary.value = colors.second
                        _artworkColorTertiary.value = colors.third
                    }
                    return@launch
                }
            }

            // Online / URL artwork color extraction reusing Coil's existing cache (no redundant full-res decode)
            val rawCoverUrl = if (song.isOnline) {
                AudioSourceResolver.resolveArtworkUri(song) ?: song.coverUrl ?: song.artworkUri
            } else {
                val localUri = song.coverUrl ?: song.artworkUri
                localUri?.takeIf {
                    it.startsWith("http://", ignoreCase = true) ||
                        it.startsWith("https://", ignoreCase = true) ||
                        it.startsWith("content://", ignoreCase = true) ||
                        it.startsWith("file://", ignoreCase = true)
                }
            }
            val sanitizedCoverUrl = if (!rawCoverUrl.isNullOrBlank() && !rawCoverUrl.equals("null", ignoreCase = true)) {
                AudioSourceResolver.sanitizeArtworkUrl(rawCoverUrl)
            } else {
                null
            }
            if (!sanitizedCoverUrl.isNullOrBlank()) {
                val onlineColors = withContext(Dispatchers.IO) {
                    try {
                        val appContext = getApplication<Application>()
                        val loader = coil.Coil.imageLoader(appContext)
                        val request = coil.request.ImageRequest.Builder(appContext)
                            .data(sanitizedCoverUrl)
                            .size(64, 64)
                            .allowHardware(false)
                            .build()
                        val result = loader.execute(request)
                        if (result is coil.request.SuccessResult) {
                            val bmp = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                            if (bmp != null && !bmp.isRecycled) {
                                withContext(Dispatchers.Default) {
                                    extractMaterialPaletteColors(bmp)
                                }
                            } else {
                                null
                            }
                        } else {
                            null
                        }
                    } catch (_: Throwable) {
                        null
                    }
                }
                if (onlineColors != null) {
                    songColorsCache.put(song.path, onlineColors)
                    if (lastObservedSongPath == song.path) {
                        _artworkColor.value = onlineColors.first
                        _artworkColorSecondary.value = onlineColors.second
                        _artworkColorTertiary.value = onlineColors.third
                    }
                    return@launch
                }
            }

            // Neutral charcoal/graphite fallback when artwork is unavailable (never fixed emerald/purple)
            val fallbackColors = Triple(
                Color(0xFF3A3D42),
                Color(0xFF282B30),
                Color(0xFF52565E)
            )
            // Only cache fallback for local songs; online tracks may load artwork once reconnected
            if (!song.isOnline) {
                songColorsCache.put(song.path, fallbackColors)
            }
            if (lastObservedSongPath == song.path) {
                _artworkColor.value = fallbackColors.first
                _artworkColorSecondary.value = fallbackColors.second
                _artworkColorTertiary.value = fallbackColors.third
            }
        }
    }

    private fun extractMaterialPaletteColors(bitmap: Bitmap): Triple<Color, Color, Color> {
        return try {
            // Downscale to fast 48x48 sample for instantaneous palette calculation
            val sampleBitmap = if (bitmap.width > 48 || bitmap.height > 48) {
                Bitmap.createScaledBitmap(bitmap, 48, 48, false)
            } else {
                bitmap
            }
            try {
                // Analyze overall chromaticity so grayscale / B&W covers with tiny corner badges stay neutral
                val w = sampleBitmap.width.coerceAtLeast(1)
                val h = sampleBitmap.height.coerceAtLeast(1)
                val pixels = IntArray(w * h)
                sampleBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                val hsv = FloatArray(3)
                var validCount = 0
                var chromaticCount = 0
                var satSum = 0f
                var lumaSum = 0f
                for (px in pixels) {
                    if (android.graphics.Color.alpha(px) < 128) continue
                    validCount++
                    android.graphics.Color.colorToHSV(px, hsv)
                    satSum += hsv[1]
                    val r = android.graphics.Color.red(px) / 255f
                    val g = android.graphics.Color.green(px) / 255f
                    val b = android.graphics.Color.blue(px) / 255f
                    lumaSum += 0.299f * r + 0.587f * g + 0.114f * b
                    if (hsv[1] > 0.14f && hsv[2] > 0.08f && !(hsv[2] > 0.94f && hsv[1] < 0.10f)) {
                        chromaticCount++
                    }
                }
                if (validCount == 0) {
                    return Triple(Color(0xFF3A3D42), Color(0xFF282B30), Color(0xFF52565E))
                }
                val chromaticRatio = chromaticCount.toFloat() / validCount.toFloat()
                val avgSat = satSum / validCount.toFloat()
                val avgLuma = (lumaSum / validCount.toFloat()).coerceIn(0.08f, 0.92f)
                if (chromaticRatio < 0.06f || avgSat < 0.07f) {
                    val pV = (0.26f + avgLuma * 0.24f).coerceIn(0.24f, 0.52f)
                    val sV = (0.18f + avgLuma * 0.16f).coerceIn(0.16f, 0.36f)
                    val tV = (0.42f + avgLuma * 0.24f).coerceIn(0.38f, 0.68f)
                    return Triple(
                        Color.hsv(0f, 0f, pV),
                        Color.hsv(0f, 0f, sV),
                        Color.hsv(0f, 0f, tV)
                    )
                }

                val palette = Palette.from(sampleBitmap)
                    .maximumColorCount(16)
                    .clearFilters()
                    .generate()

                val swatchesByPop = palette.swatches.sortedByDescending { it.population }
                val maxPop = (swatchesByPop.firstOrNull()?.population ?: 1).coerceAtLeast(1)

                fun isChromatic(swatch: Palette.Swatch?, minSat: Float = 0.16f): Boolean {
                    if (swatch == null) return false
                    val hsl = swatch.hsl
                    return hsl[1] >= minSat && hsl[2] in 0.10f..0.88f
                }

                fun isSignificant(swatch: Palette.Swatch?, minFraction: Float = 0.06f): Boolean {
                    return swatch != null && swatch.population >= (maxPop * minFraction)
                }

                fun colorRgbDistance(c1: Int, c2: Int): Float {
                    val dr = ((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF)
                    val dg = ((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF)
                    val db = (c1 and 0xFF) - (c2 and 0xFF)
                    return kotlin.math.sqrt((dr * dr + dg * dg + db * db).toFloat())
                }

                val dominantSwatch = palette.dominantSwatch
                val vibrantSwatch = palette.vibrantSwatch
                val lightVibrantSwatch = palette.lightVibrantSwatch
                val darkVibrantSwatch = palette.darkVibrantSwatch
                val mutedSwatch = palette.mutedSwatch
                val darkMutedSwatch = palette.darkMutedSwatch
                val lightMutedSwatch = palette.lightMutedSwatch

                // 1. Primary: prefer dominant chromatic area; if background is near-black/gray, pick strongest significant chromatic swatch
                val primarySwatch = when {
                    isChromatic(dominantSwatch, minSat = 0.18f) -> dominantSwatch
                    isChromatic(vibrantSwatch) && isSignificant(vibrantSwatch) -> vibrantSwatch
                    isChromatic(mutedSwatch) && isSignificant(mutedSwatch) -> mutedSwatch
                    isChromatic(darkVibrantSwatch) && isSignificant(darkVibrantSwatch) -> darkVibrantSwatch
                    isChromatic(lightVibrantSwatch) && isSignificant(lightVibrantSwatch) -> lightVibrantSwatch
                    else -> swatchesByPop.firstOrNull { isChromatic(it) && isSignificant(it, 0.04f) }
                        ?: swatchesByPop.firstOrNull { isChromatic(it, minSat = 0.10f) }
                        ?: dominantSwatch
                        ?: swatchesByPop.firstOrNull()
                }

                val primaryInt = primarySwatch?.rgb ?: 0xFF3A3D42.toInt()
                val primaryColor = Color(primaryInt)

                // 2. Secondary: complementary/supporting swatch distinct from primary
                val secondaryCandidates = listOfNotNull(
                    mutedSwatch,
                    darkVibrantSwatch,
                    darkMutedSwatch,
                    lightVibrantSwatch,
                    vibrantSwatch,
                    lightMutedSwatch
                ) + swatchesByPop
                val secondarySwatch = secondaryCandidates.firstOrNull { candidate ->
                    candidate.rgb != primaryInt &&
                        isSignificant(candidate, 0.04f) &&
                        colorRgbDistance(candidate.rgb, primaryInt) >= 42f
                } ?: secondaryCandidates.firstOrNull { candidate ->
                    candidate.rgb != primaryInt && colorRgbDistance(candidate.rgb, primaryInt) >= 24f
                }

                val secondaryColor = if (secondarySwatch != null) {
                    Color(secondarySwatch.rgb)
                } else {
                    val pHsv = rgbToHsv(primaryColor)
                    Color.hsv(pHsv[0], (pHsv[1] * 0.90f).coerceIn(0f, 1f), (pHsv[2] * 0.72f).coerceIn(0.14f, 0.75f))
                }

                // 3. Tertiary: highlight / accent tone distinct from primary & secondary
                val secondaryInt = secondarySwatch?.rgb ?: primaryInt
                val tertiaryCandidates = listOfNotNull(
                    lightVibrantSwatch,
                    vibrantSwatch,
                    lightMutedSwatch,
                    darkVibrantSwatch,
                    mutedSwatch
                ) + swatchesByPop
                val tertiarySwatch = tertiaryCandidates.firstOrNull { candidate ->
                    candidate.rgb != primaryInt &&
                        candidate.rgb != secondaryInt &&
                        isSignificant(candidate, 0.03f) &&
                        colorRgbDistance(candidate.rgb, primaryInt) >= 36f
                }

                val tertiaryColor = if (tertiarySwatch != null) {
                    Color(tertiarySwatch.rgb)
                } else {
                    val pHsv = rgbToHsv(primaryColor)
                    Color.hsv(pHsv[0], (pHsv[1] * 0.85f).coerceIn(0f, 1f), kotlin.math.max(pHsv[2], 0.56f))
                }

                Triple(primaryColor, secondaryColor, tertiaryColor)
            } finally {
                if (sampleBitmap != bitmap && !sampleBitmap.isRecycled) {
                    sampleBitmap.recycle()
                }
            }
        } catch (e: Exception) {
            extractThreeColors(bitmap)
        }
    }

    private fun extractThreeColors(bitmap: Bitmap): Triple<Color, Color, Color> {
        return try {
            // Scale down to 32x32 for fast processing
            val scaled = Bitmap.createScaledBitmap(bitmap, 32, 32, false)
            val buckets = HashMap<Int, Int>()
            
            // Count frequencies of rounded colors
            for (y in 0 until 32) {
                for (x in 0 until 32) {
                    val pixel = scaled.getPixel(x, y)
                    val alpha = android.graphics.Color.alpha(pixel)
                    if (alpha < 150) continue // Skip highly transparent pixels
                    
                    val r = android.graphics.Color.red(pixel)
                    val g = android.graphics.Color.green(pixel)
                    val b = android.graphics.Color.blue(pixel)
                    
                    // Round to nearest multiple of 20 to group similar colors
                    val bucketR = (r / 20) * 20
                    val bucketG = (g / 20) * 20
                    val bucketB = (b / 20) * 20
                    val key = (bucketR shl 16) or (bucketG shl 8) or bucketB
                    
                    buckets[key] = (buckets[key] ?: 0) + 1
                }
            }
            
            // Sort buckets by frequency
            val sortedBuckets = buckets.entries.sortedByDescending { it.value }
            
            // Function to compute color distance (Euclidean in RGB)
            fun colorDistance(c1: Int, c2: Int): Double {
                val r1 = (c1 shr 16) and 0xFF
                val g1 = (c1 shr 8) and 0xFF
                val b1 = c1 and 0xFF
                val r2 = (c2 shr 16) and 0xFF
                val g2 = (c2 shr 8) and 0xFF
                val b2 = c2 and 0xFF
                val dr = (r1 - r2).toDouble()
                val dg = (g1 - g2).toDouble()
                val db = (b1 - b2).toDouble()
                return Math.sqrt(dr * dr + dg * dg + db * db)
            }
            
            // Get dominant color (neutral charcoal if image had no opaque pixels)
            val dominantKey = sortedBuckets.firstOrNull()?.key ?: 0x3A3D42
            val domColor = Color(
                ((dominantKey shr 16) and 0xFF),
                ((dominantKey shr 8) and 0xFF),
                (dominantKey and 0xFF)
            )
            
            // Get secondary color (must be sufficiently distinct from dominant color)
            var secondaryKey = dominantKey
            for (entry in sortedBuckets.drop(1)) {
                if (colorDistance(entry.key, dominantKey) > 60.0) {
                    secondaryKey = entry.key
                    break
                }
            }
            val secColor = Color(
                ((secondaryKey shr 16) and 0xFF),
                ((secondaryKey shr 8) and 0xFF),
                (secondaryKey and 0xFF)
            )
            
            // Get tertiary color (must be sufficiently distinct from both dominant and secondary)
            var tertiaryKey = secondaryKey
            for (entry in sortedBuckets.drop(1)) {
                if (entry.key != secondaryKey && 
                    colorDistance(entry.key, dominantKey) > 50.0 && 
                    colorDistance(entry.key, secondaryKey) > 50.0) {
                    tertiaryKey = entry.key
                    break
                }
            }
            if (tertiaryKey == secondaryKey && sortedBuckets.size > 2) {
                tertiaryKey = sortedBuckets.getOrNull(2)?.key ?: secondaryKey
            }
            val tertColor = Color(
                ((tertiaryKey shr 16) and 0xFF),
                ((tertiaryKey shr 8) and 0xFF),
                (tertiaryKey and 0xFF)
            )
            
            scaled.recycle()
            Triple(domColor, secColor, tertColor)
        } catch (e: Exception) {
            Triple(Color(0xFF3A3D42), Color(0xFF282B30), Color(0xFF52565E))
        }
    }

    private fun fetchLyrics(song: Song, forceRefresh: Boolean = false) {
        lyricsCoordinator.onActiveSongChanged(song, forceRefresh = forceRefresh)
    }

    private fun parseLrc(lrcText: String): List<LrcLine> {
        return LrcParser.parse(lrcText).lrcLines
    }

    // Search visibility helpers
    fun setSearchActive(active: Boolean) {
        _isSearchActive.value = active
        if (!active) {
            searchQuery.value = ""
        }
    }

    fun openSearch() {
        _isSearchActive.value = true
    }

    fun closeSearch() {
        _isSearchActive.value = false
        searchQuery.value = ""
    }

    fun onAppResumed() {
        wrappedCoordinator.onAppResumed()
    }

    fun clearWrappedFromBackStack() {
        if (navigationBackStack.removeRoute("wrapped_history")) {
            _currentScreen.value = navigationBackStack.current
            _backStack.value = navigationBackStack.asList()
        }
    }

    // Navigation triggers
    fun setScreen(screen: String) {
        navigateTo(screen)
    }

    fun navigateTo(screen: String) {
        if (screen.trim() == "wrapped_history" && !wrappedCoordinator.isWrappedCurrentlyAvailable()) {
            clearWrappedFromBackStack()
            return
        }
        if (_selectedOnlineArtist.value != null) {
            _selectedOnlineArtist.value = null
        }
        if (navigationBackStack.navigateTo(screen)) {
            _currentScreen.value = navigationBackStack.current
            _backStack.value = navigationBackStack.asList()
        }
    }

    fun navigateBack(): Boolean {
        if (_selectedOnlineArtist.value != null) {
            _selectedOnlineArtist.value = null
            return true
        }
        if (!navigationBackStack.pop()) {
            return false
        }
        _currentScreen.value = navigationBackStack.current
        _backStack.value = navigationBackStack.asList()
        return true
    }

    // Favorites click
    fun toggleFavorite(song: Song, isFav: Boolean) {
        viewModelScope.launch {
            repository.toggleFavorite(song, isFav)
            onlineRepository.recommender.recordSongFavorited(song, isFav, currentUser.value?.uid)
        }
    }

    // Playlist Operations with Callbacks and Validation
    fun createPlaylist(name: String, coverPath: String? = null, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val resultId = repository.createPlaylist(name, coverPath)
            onResult(resultId != -1L)
        }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch {
            repository.deletePlaylist(id)
        }
    }

    fun renamePlaylist(id: Long, name: String, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val success = repository.renamePlaylist(id, name)
            onResult(success)
        }
    }

    fun updatePlaylistCover(id: Long, coverPath: String?) {
        viewModelScope.launch {
            repository.updatePlaylistCover(id, coverPath)
        }
    }

    fun reorderPlaylists(playlistsList: List<PlaylistEntity>) {
        viewModelScope.launch {
            repository.updatePlaylistOrder(playlistsList)
        }
    }

    fun addSongToPlaylist(playlistId: Long, song: Song, allowDuplicate: Boolean = false, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val success = repository.addSongToPlaylist(playlistId, song, allowDuplicate)
            onResult(success)
        }
    }

    fun addSongsToPlaylist(playlistId: Long, songs: List<Song>, allowDuplicate: Boolean = false, onResult: (added: Int, skipped: Int) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            var added = 0
            var skipped = 0
            for (song in songs) {
                val success = repository.addSongToPlaylist(playlistId, song, allowDuplicate)
                if (success) added++ else skipped++
            }
            onResult(added, skipped)
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, songPath: String) {
        viewModelScope.launch {
            repository.removeSongFromPlaylist(playlistId, songPath)
        }
    }

    fun removeSongFromPlaylistById(playlistSongId: Long) {
        viewModelScope.launch {
            repository.removeSongFromPlaylistById(playlistSongId)
        }
    }

    fun reorderSongsInPlaylist(playlistId: Long, songsList: List<PlaylistSongEntity>) {
        viewModelScope.launch {
            repository.updatePlaylistSongOrder(songsList)
        }
    }

    fun getPlaylistSongs(playlistId: Long): Flow<List<PlaylistSongEntity>> {
        return repository.getSongsForPlaylist(playlistId)
    }

    fun refreshSongs() {
        loadSongs()
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            _isRefreshing.value = true
            loadSongs()
            loadOnlineMusic(forceRefresh = true)
            loadAdminArtists()
            kotlinx.coroutines.delay(750)
            _isRefreshing.value = false
        }
    }

    val hiddenSongs: StateFlow<List<Song>> = repository.loadHiddenSongs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun restoreSong(song: Song) {
        viewModelScope.launch {
            repository.restoreSong(song.path)
            refreshSongs()
        }
    }

    // Scoped Storage Support States
    var pendingMetadataUpdate: PendingMetadataUpdate? = null
    var pendingSongDeletion: Song? = null
    var permissionRequestEvent by androidx.compose.runtime.mutableStateOf<PermissionRequest?>(null)

    fun updateSongMetadata(
        song: Song,
        title: String,
        artist: String,
        album: String,
        genre: String,
        year: Int,
        newCoverBytes: ByteArray?,
        onComplete: (Boolean) -> Unit,
        resetCover: Boolean = false
    ) {
        viewModelScope.launch {
            try {
                val success = repository.updateSongMetadata(
                    song.path,
                    title,
                    artist,
                    album,
                    genre,
                    year,
                    newCoverBytes,
                    resetCover
                )
                if (success) {
                    // Remove memory cache for this artwork path
                    artworkCache.remove(song.path)
                    missingArtworkCache.remove(song.path)
                    songColorsCache.remove(song.path)
                    
                    // Refresh full on-disk library
                    refreshSongs()

                    // Create updated Song object
                    val updatedSong = Song(
                        path = song.path,
                        title = title,
                        artist = artist,
                        duration = song.duration,
                        album = album,
                        year = year,
                        genre = genre
                    )

                    // Update within the active playback manager's queues and current playing slot
                    playbackManager.updateSongInQueue(updatedSong)
                    
                    // Extract dynamic artwork & colors again if currently playing
                    val currentPlaying = playbackManager.currentSong.value
                    if (currentPlaying != null && currentPlaying.path == song.path) {
                        extractArtworkAndColors(updatedSong)
                    }
                    onComplete(true)
                } else {
                    onComplete(false)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error updating metadata: ${e.message}", e)
                onComplete(false)
            }
        }
    }

    fun associateLrcFile(song: Song, lrcPath: String?, onComplete: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val success = repository.updateSongLrcPath(song.path, lrcPath)
                if (success) {
                    val active = playbackManager.currentSong.value
                    if (active != null && (active.path == song.path || (song.id.isNotBlank() && active.id == song.id))) {
                        fetchLyrics(active, forceRefresh = true)
                    }
                    onComplete(true)
                } else {
                    onComplete(false)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error associating LRC file: ${e.message}", e)
                onComplete(false)
            }
        }
    }

    fun importLyrics(
        song: Song,
        uri: android.net.Uri,
        contentResolver: android.content.ContentResolver,
        onComplete: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val content = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { inputStream ->
                        inputStream.bufferedReader().use { it.readText() }
                    }
                }
                if (!content.isNullOrBlank()) {
                    var extension = "lrc"
                    try {
                        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                            val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            if (nameIndex != -1 && cursor.moveToFirst()) {
                                val displayName = cursor.getString(nameIndex)
                                if (displayName.endsWith(".txt", ignoreCase = true)) {
                                    extension = "txt"
                                }
                            }
                        }
                    } catch (e: Exception) {
                        // ignore
                    }

                    val targetDir = File(getApplication<Application>().filesDir, "custom_lyrics").apply { mkdirs() }
                    val targetFile = File(targetDir, "lyrics_${song.path.hashCode()}.$extension")
                    withContext(Dispatchers.IO) {
                        targetFile.writeText(content)
                    }

                    val success = repository.updateSongLrcPath(song.path, targetFile.absolutePath)
                    if (success) {
                        val active = playbackManager.currentSong.value
                        if (active != null && (active.path == song.path || (song.id.isNotBlank() && active.id == song.id))) {
                            fetchLyrics(active, forceRefresh = true)
                        }
                        onComplete(true)
                    } else {
                        onComplete(false)
                    }
                } else {
                    onComplete(false)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error importing lyrics file: ${e.message}", e)
                onComplete(false)
            }
        }
    }

    fun deleteSong(song: Song, onComplete: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                // Remove from the playback queue first
                playbackManager.removeSongFromQueue(song.path)
                
                // Delete actual file and rescan
                val success = repository.deleteSongFile(song.path)
                if (success) {
                    artworkCache.remove(song.path)
                    missingArtworkCache.remove(song.path)
                    songColorsCache.remove(song.path)
                    refreshSongs()
                }
                onComplete(success)
            } catch (e: Exception) {
                Log.e(TAG, "Error deleting song: ${e.message}", e)
                onComplete(false)
            }
        }
    }

    fun retryPendingMetadataUpdate(onComplete: (Boolean) -> Unit) {
        val pending = pendingMetadataUpdate ?: return onComplete(false)
        pendingMetadataUpdate = null
        updateSongMetadata(
            pending.song,
            pending.title,
            pending.artist,
            pending.album,
            pending.genre,
            pending.year,
            pending.newCoverBytes,
            onComplete
        )
    }

    fun retryPendingSongDeletion(onComplete: (Boolean) -> Unit) {
        val pending = pendingSongDeletion ?: return onComplete(false)
        pendingSongDeletion = null
        deleteSong(pending, onComplete)
    }

    fun handleSafPermissionGranted(treeUri: android.net.Uri, onComplete: (Boolean) -> Unit) {
        StorageHelper.saveSafTreePermission(getApplication(), treeUri)
        if (pendingMetadataUpdate != null) {
            retryPendingMetadataUpdate(onComplete)
        } else if (pendingSongDeletion != null) {
            retryPendingSongDeletion(onComplete)
        } else {
            onComplete(true)
        }
    }

    fun clearLyricsCache(song: Song, onComplete: () -> Unit) {
        lyricsCoordinator.clearLyricsAndRefresh(song) { playbackManager.currentSong.value }
        onComplete()
    }

    fun loadAdminArtists() {
        viewModelScope.launch {
            _isAdminArtistsLoading.value = true
            try {
                val list = onlineRepository.getArtists()
                _adminArtists.value = list
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load admin artists: ${e.message}", e)
            } finally {
                _isAdminArtistsLoading.value = false
            }
        }
    }

    fun createArtist(
        name: String,
        selectedPhotoUri: Uri? = null,
        photoUrl: String? = null,
        context: Context? = null,
        isFeatured: Boolean = true,
        displayOrder: Int = 0,
        bio: String? = null,
        selectedSongIds: List<String> = emptyList(),
        onResult: (Boolean, String) -> Unit
    ) {
        val trimmedName = name.trim()
        if (trimmedName.isBlank()) {
            onResult(false, "Artist name is required")
            return
        }
        viewModelScope.launch {
            try {
                // Step 1: Create the Artist database row FIRST (without the pending image)
                val initialPhotoUrl = if (selectedPhotoUri == null) photoUrl?.trim()?.ifBlank { null } else null
                val res = onlineRepository.createArtist(trimmedName, initialPhotoUrl, isFeatured, displayOrder, bio)
                if (res.isSuccess) {
                    val createdArtist = res.getOrNull()
                    val newArtistId = createdArtist?.id
                    if (newArtistId == null || !onlineRepository.isValidUuid(newArtistId)) {
                        onResult(false, "Artist record created, but invalid artist ID received from database.")
                        return@launch
                    }

                    var finalPhotoUrl = initialPhotoUrl

                    // Step 2: Upload photo using real Supabase-generated UUID if photo was selected
                    if (selectedPhotoUri != null && context != null) {
                        val uploadRes = onlineRepository.uploadArtistImage(context, selectedPhotoUri, newArtistId)
                        if (uploadRes.isSuccess) {
                            val uploadedUrl = uploadRes.getOrNull()
                            if (!uploadedUrl.isNullOrBlank()) {
                                finalPhotoUrl = uploadedUrl
                                // Step 3: Update artist record with the real image URL
                                val updateRes = onlineRepository.updateArtist(
                                    id = newArtistId,
                                    name = trimmedName,
                                    photoUrl = finalPhotoUrl,
                                    isFeatured = isFeatured,
                                    displayOrder = displayOrder,
                                    bio = bio
                                )
                                if (updateRes.isFailure) {
                                    android.util.Log.w("MusicViewModel", "Failed to update artist image URL: ${updateRes.exceptionOrNull()?.message}")
                                }
                            }
                        } else {
                            android.util.Log.w("MusicViewModel", "Failed to upload artist photo: ${uploadRes.exceptionOrNull()?.message}")
                        }
                    }

                    // Step 4: Link selected songs to this real artist UUID
                    if (selectedSongIds.isNotEmpty()) {
                        android.util.Log.i("ArtistSongAssignment", "SONG ASSIGNMENT START (from createArtist): newArtistId = '$newArtistId', count = ${selectedSongIds.size}")
                        val allSongs = (_adminSongs.value + _allOnlinePublishedSongs.value).distinctBy { it.id.ifBlank { it.path } }
                        val assignRes = onlineRepository.updateArtistSongAssignments(newArtistId, selectedSongIds, allSongs, trimmedName)
                        if (assignRes.isFailure) {
                            android.util.Log.e("ArtistSongAssignment", "SONG ASSIGNMENT FAILED (from createArtist): ${assignRes.exceptionOrNull()?.message}")
                            loadAdminArtists()
                            loadAdminSongs()
                            loadOnlineMusic()
                            loadAllOnlinePublishedSongs(force = true)
                            onResult(false, "Artist added, but song assignment failed: ${assignRes.exceptionOrNull()?.message}")
                            return@launch
                        }
                        android.util.Log.i("ArtistSongAssignment", "SONG ASSIGNMENT SUCCESS (from createArtist)")
                    } else {
                        android.util.Log.i("ArtistSongAssignment", "SONG ASSIGNMENT SKIPPED (selectedSongIds is empty)")
                    }
                    loadAdminArtists()
                    loadAdminSongs() // Refresh songs to get new assignments
                    loadOnlineMusic()
                    loadAllOnlinePublishedSongs(force = true)
                    loadSongsForArtist(newArtistId)
                    onResult(true, "Artist added successfully!")
                } else {
                    onResult(false, res.exceptionOrNull()?.message ?: "Failed to create artist")
                }
            } catch (t: Throwable) {
                onResult(false, t.message ?: "Failed to create artist")
            }
        }
    }

    fun updateArtist(
        id: String,
        name: String,
        selectedPhotoUri: Uri? = null,
        currentPhotoUrl: String? = null,
        context: Context? = null,
        isFeatured: Boolean,
        displayOrder: Int,
        bio: String? = null,
        selectedSongIds: List<String> = emptyList(),
        onResult: (Boolean, String) -> Unit
    ) {
        val targetUuid = id.trim()
        if (!onlineRepository.isValidUuid(targetUuid)) {
            onResult(false, "Invalid artist ID. Please reload artists and try again.")
            return
        }
        val trimmedName = name.trim()
        if (trimmedName.isBlank()) {
            onResult(false, "Artist name is required")
            return
        }
        android.util.Log.i("ArtistSongAssignment", "ARTIST UPDATE START: id = '$targetUuid', name = '$trimmedName', selectedSongCount = ${selectedSongIds.size}")
        viewModelScope.launch {
            try {
                var finalPhotoUrl = currentPhotoUrl?.trim()?.ifBlank { null }

                // If user selected a new photo, upload it with the verified real artist ID
                if (selectedPhotoUri != null && context != null) {
                    val uploadRes = onlineRepository.uploadArtistImage(context, selectedPhotoUri, targetUuid)
                    if (uploadRes.isSuccess) {
                        val uploadedUrl = uploadRes.getOrNull()
                        if (!uploadedUrl.isNullOrBlank()) {
                            finalPhotoUrl = uploadedUrl
                        }
                    } else {
                        onResult(false, "Photo upload failed: ${uploadRes.exceptionOrNull()?.message}")
                        return@launch
                    }
                }

                val res = onlineRepository.updateArtist(targetUuid, trimmedName, finalPhotoUrl, isFeatured, displayOrder, bio)
                if (res.isSuccess) {
                    android.util.Log.i("ArtistSongAssignment", "ARTIST UPDATE SUCCESS: targetUuid = '$targetUuid'")
                    android.util.Log.i("ArtistSongAssignment", "SONG ASSIGNMENT START: count = ${selectedSongIds.size}, ids = $selectedSongIds")
                    val allSongs = (_adminSongs.value + _allOnlinePublishedSongs.value).distinctBy { it.id.ifBlank { it.path } }
                    val assignRes = onlineRepository.updateArtistSongAssignments(targetUuid, selectedSongIds, allSongs, trimmedName)
                    if (assignRes.isFailure) {
                        android.util.Log.e("ArtistSongAssignment", "SONG ASSIGNMENT FAILED: ${assignRes.exceptionOrNull()?.message}")
                        loadAdminArtists()
                        loadAdminSongs()
                        loadOnlineMusic()
                        loadAllOnlinePublishedSongs(force = true)
                        onResult(false, "Artist saved, but song assignments failed: ${assignRes.exceptionOrNull()?.message}")
                        return@launch
                    }
                    android.util.Log.i("ArtistSongAssignment", "SONG ASSIGNMENT SUCCESS: artistId = '$targetUuid'")
                    loadAdminArtists()
                    loadAdminSongs() // Refresh songs to get new assignments
                    loadOnlineMusic()
                    loadAllOnlinePublishedSongs(force = true)
                    loadSongsForArtist(targetUuid)
                    onResult(true, "Artist updated successfully!")
                } else {
                    android.util.Log.e("ArtistSongAssignment", "ARTIST UPDATE FAILED: ${res.exceptionOrNull()?.message}")
                    onResult(false, res.exceptionOrNull()?.message ?: "Failed to update artist")
                }
            } catch (t: Throwable) {
                android.util.Log.e("ArtistSongAssignment", "ARTIST UPDATE EXCEPTION: ${t.message}", t)
                onResult(false, t.message ?: "Failed to update artist")
            }
        }
    }

    fun toggleArtistFeatured(artist: OnlineArtist, onResult: (Boolean, String) -> Unit) {
        if (!onlineRepository.isValidUuid(artist.id)) {
            onResult(false, "Invalid artist ID. Please reload artists and try again.")
            return
        }
        viewModelScope.launch {
            val newFeatured = !artist.isFeatured
            val res = onlineRepository.toggleArtistFeatured(artist.id, newFeatured)
            if (res.isSuccess) {
                _adminArtists.value = _adminArtists.value.map {
                    if (it.id == artist.id) it.copy(isFeatured = newFeatured) else it
                }
                loadAdminArtists()
                loadOnlineMusic()
                val status = if (newFeatured) "added to Featured" else "removed from Featured"
                onResult(true, "Artist $status")
            } else {
                onResult(false, res.exceptionOrNull()?.message ?: "Failed to toggle featured status")
            }
        }
    }

    fun deleteArtist(artist: OnlineArtist, onResult: (Boolean, String) -> Unit) {
        if (!onlineRepository.isValidUuid(artist.id)) {
            onResult(false, "Invalid artist ID. Please reload artists and try again.")
            return
        }
        viewModelScope.launch {
            val res = onlineRepository.deleteArtist(artist.id, artist.imageUrl)
            if (res.isSuccess) {
                _adminArtists.value = _adminArtists.value.filter { it.id != artist.id }
                loadAdminArtists()
                loadAdminSongs()
                loadOnlineMusic()
                loadAllOnlinePublishedSongs(force = true)
                onResult(true, "Artist record deleted.")
            } else {
                onResult(false, res.exceptionOrNull()?.message ?: "Failed to delete artist")
            }
        }
    }

    fun reorderAdminArtists(fromIndex: Int, toIndex: Int, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        val currentList = _adminArtists.value.toMutableList()
        if (fromIndex !in currentList.indices || toIndex !in currentList.indices) return
        val item = currentList.removeAt(fromIndex)
        currentList.add(toIndex, item)
        val reindexed = currentList.mapIndexed { index, art -> art.copy(displayOrder = index) }
        _adminArtists.value = reindexed

        viewModelScope.launch {
            val res = onlineRepository.reorderArtists(reindexed.map { it.id })
            if (res.isSuccess) {
                loadOnlineMusic()
                onResult(true, "Order updated")
            } else {
                onResult(false, res.exceptionOrNull()?.message ?: "Failed to update order")
            }
        }
    }

    fun uploadArtistImage(context: Context, uri: Uri, artistId: String? = null, onResult: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val res = onlineRepository.uploadArtistImage(context, uri, artistId)
            onResult(res)
        }
    }

    var preselectedSongForRequest by mutableStateOf<Song?>(null)
        private set

    fun setSongForRequest(song: Song?) {
        preselectedSongForRequest = song
    }

    fun clearSongForRequest() {
        preselectedSongForRequest = null
    }

    fun resetRequestSubmissionState() {
        _isSubmittingRequest.value = false
        _requestSubmissionSuccess.value = false
    }

    fun submitSongRequest(
        songName: String,
        artistName: String,
        message: String,
        songId: String? = null,
        onResult: (Boolean, String) -> Unit
    ) {
        if (songName.isBlank()) {
            onResult(false, "Song name is required.")
            return
        }

        viewModelScope.launch {
            _isSubmittingRequest.value = true
            try {
                val user = currentUser.value
                val userId = user?.uid
                val userEmail = user?.email
                val effectiveSongId = songId ?: preselectedSongForRequest?.id
                val res = onlineRepository.submitSongRequest(
                    songName = songName.trim(),
                    artistName = artistName.trim(),
                    message = message.trim(),
                    userId = userId,
                    userEmail = userEmail,
                    songId = effectiveSongId
                )
                if (res.isSuccess) {
                    _requestSubmissionSuccess.value = true
                    preselectedSongForRequest = null
                    onResult(true, "Song request submitted")
                    if (com.example.firebase.FirebaseManager.isAdmin()) {
                        loadAdminSongRequests()
                    }
                } else {
                    val errMsg = res.exceptionOrNull()?.message ?: "Failed to submit song request"
                    onResult(false, errMsg)
                }
            } catch (e: Exception) {
                Log.e(TAG, "submitSongRequest error: ${e.message}", e)
                onResult(false, e.message ?: "An unexpected error occurred")
            } finally {
                _isSubmittingRequest.value = false
            }
        }
    }

    fun loadAdminSongRequests(filterStatus: String? = null, searchQuery: String? = null) {
        if (!com.example.firebase.FirebaseManager.isAdmin()) {
            _adminSongRequests.value = emptyList()
            _isAdminRequestsLoading.value = false
            return
        }
        viewModelScope.launch {
            _isAdminRequestsLoading.value = true
            try {
                val res = onlineRepository.fetchSongRequests(filterStatus, searchQuery)
                if (res.isSuccess) {
                    _adminSongRequests.value = res.getOrNull() ?: emptyList()
                } else {
                    Log.e(TAG, "Failed to load song requests: ${res.exceptionOrNull()?.message}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error loading song requests: ${e.message}", e)
            } finally {
                _isAdminRequestsLoading.value = false
            }
        }
    }

    fun updateAdminSongRequestStatus(requestId: String, newStatus: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isAdminRequestsLoading.value = true
            try {
                val res = onlineRepository.updateSongRequestStatus(requestId, newStatus)
                if (res.isSuccess) {
                    _adminSongRequests.value = _adminSongRequests.value.map {
                        if (it.id == requestId) it.copy(status = newStatus) else it
                    }
                    onResult(true, "Request marked as ${newStatus.replaceFirstChar { it.uppercase() }}")
                } else {
                    onResult(false, res.exceptionOrNull()?.message ?: "Failed to update request")
                }
            } catch (e: Exception) {
                onResult(false, e.message ?: "Error updating request")
            } finally {
                _isAdminRequestsLoading.value = false
            }
        }
    }

    fun deleteAdminSongRequest(requestId: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isAdminRequestsLoading.value = true
            try {
                val res = onlineRepository.deleteSongRequest(requestId)
                if (res.isSuccess) {
                    _adminSongRequests.value = _adminSongRequests.value.filterNot { it.id == requestId }
                    onResult(true, "Request deleted successfully")
                } else {
                    onResult(false, res.exceptionOrNull()?.message ?: "Failed to delete request")
                }
            } catch (e: Exception) {
                onResult(false, e.message ?: "Error deleting request")
            } finally {
                _isAdminRequestsLoading.value = false
            }
        }
    }

    fun resetAdminUploadState() {
        _adminUploadState.value = AdminUploadState(status = UploadStep.IDLE)
    }

    fun loadAdminSongs(searchQuery: String? = null) {
        if (!com.example.firebase.FirebaseManager.isAdmin()) {
            _adminSongs.value = emptyList()
            _isAdminLoading.value = false
            return
        }
        viewModelScope.launch {
            _isAdminLoading.value = true
            try {
                val res = onlineRepository.fetchAllAdminSongs(searchQuery)
                if (res.isSuccess) {
                    _adminSongs.value = res.getOrNull() ?: emptyList()
                } else {
                    Log.e(TAG, "Failed to load admin songs: ${res.exceptionOrNull()?.message}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error loading admin songs: ${e.message}", e)
            } finally {
                _isAdminLoading.value = false
            }
        }
    }

    fun checkDuplicateSong(title: String, artist: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val res = onlineRepository.checkDuplicateSong(title, artist)
            onResult(res.getOrDefault(false))
        }
    }

    fun uploadSongToSupabase(
        context: Context,
        audioUri: Uri,
        audioFileName: String,
        coverUri: Uri?,
        coverFileName: String?,
        lyricsUri: Uri?,
        lyricsFileName: String?,
        title: String,
        artist: String,
        album: String,
        genre: String,
        description: String?,
        durationMs: Long,
        onResult: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        if (_adminUploadState.value.isUploading) return // Prevent concurrent duplicate uploads

        viewModelScope.launch(Dispatchers.IO) {
            AdminMediaHelper.logDiagnostic("UPLOAD_START", "Starting upload pipeline for track '$title' by '$artist'")
            AdminMediaHelper.logDiagnostic("FILE_SELECTED", "Selected audio URI: $audioUri (filename: $audioFileName)")

            withContext(Dispatchers.Main) {
                _adminUploadState.value = AdminUploadState(
                    status = UploadStep.VALIDATING,
                    isUploading = true,
                    progress = 0.05f,
                    currentStep = "Validating and preparing audio file on device..."
                )
            }

            var tempAudioFile: File? = null
            var tempCoverFile: File? = null
            var tempLyricsFile: File? = null

            try {
                // Step 1: Copy audio stream to private cache file safely without loading entire MP3 into heap
                val copyResult = AdminMediaHelper.copyUriToTempFileWithResult(context, audioUri, "audio", "mp3")
                val file = copyResult.getOrNull()
                if (copyResult.isFailure || file == null || !file.exists() || file.length() == 0L) {
                    val rawErr = copyResult.exceptionOrNull()?.message ?: "File is empty or inaccessible"
                    val err = "Could not read audio file: $rawErr"
                    AdminMediaHelper.logDiagnostic("UPLOAD_ERROR", err)
                    withContext(Dispatchers.Main) {
                        _adminUploadState.value = AdminUploadState(
                            status = UploadStep.ERROR,
                            isUploading = false,
                            error = err
                        )
                        onResult(false, err)
                    }
                    return@launch
                }
                tempAudioFile = file

                AdminMediaHelper.logDiagnostic("FILE_VALIDATED", "Audio file verified on disk (${tempAudioFile.length()} bytes)")

                // Step 2: Upload audio file using persistent round-robin distribution (Projects 2, 3, 4, 5)
                val sanitizedAudioName = AdminMediaHelper.sanitizeStorageFileName(audioFileName, "mp3")
                val audioReservation = UploadRoundRobinRouter.reserveAudioSlot()
                val audioMediaProject = audioReservation.targetProject
                AdminMediaHelper.logDiagnostic("AUDIO_UPLOAD_START", "Uploading audio (Slot ${audioReservation.slotIndex}, Seq ${audioReservation.sequenceNumber}) to 'music' bucket on ${audioMediaProject.name} as '$sanitizedAudioName'")

                withContext(Dispatchers.Main) {
                    _adminUploadState.value = AdminUploadState(
                        status = UploadStep.UPLOADING_AUDIO,
                        isUploading = true,
                        progress = 0.20f,
                        currentStep = "Uploading MP3 to ${audioMediaProject.name} ('music/' bucket)..."
                    )
                }

                val audioUploadRes = onlineRepository.uploadStorageFile(
                    bucket = "music",
                    path = sanitizedAudioName,
                    file = tempAudioFile,
                    mimeType = "audio/mpeg",
                    targetProject = audioMediaProject
                )

                if (audioUploadRes.isFailure) {
                    val ex = audioUploadRes.exceptionOrNull()
                    val err = ex?.message ?: "Audio upload failed."
                    UploadRoundRobinRouter.reportFailure(audioReservation, ex)
                    AdminMediaHelper.logDiagnostic("UPLOAD_ERROR", "Audio upload failed on ${audioMediaProject.name}: $err")
                    withContext(Dispatchers.Main) {
                        _adminUploadState.value = AdminUploadState(
                            status = UploadStep.ERROR,
                            isUploading = false,
                            error = err
                        )
                        onResult(false, err)
                    }
                    return@launch
                }

                val publicAudioUrl = audioUploadRes.getOrNull()
                if (publicAudioUrl.isNullOrBlank()) {
                    val err = "Supabase returned an empty public URL for uploaded audio."
                    UploadRoundRobinRouter.reportFailure(audioReservation, Exception(err))
                    AdminMediaHelper.logDiagnostic("UPLOAD_ERROR", err)
                    withContext(Dispatchers.Main) {
                        _adminUploadState.value = AdminUploadState(
                            status = UploadStep.ERROR,
                            isUploading = false,
                            error = err
                        )
                        onResult(false, err)
                    }
                    return@launch
                }

                // Advance round-robin counter upon confirmed successful upload
                UploadRoundRobinRouter.commitSuccess(audioReservation)

                AdminMediaHelper.logDiagnostic("AUDIO_UPLOAD_SUCCESS", "Public audio URL generated: $publicAudioUrl")

                // Step 3: Optional Cover Art Upload using independent Round Robin distribution
                var publicCoverUrl: String? = null
                if (coverUri != null) {
                    val coverReservation = UploadRoundRobinRouter.reserveCoverSlot()
                    val coverMediaProject = coverReservation.targetProject
                    withContext(Dispatchers.Main) {
                        _adminUploadState.value = AdminUploadState(
                            status = UploadStep.UPLOADING_COVER,
                            isUploading = true,
                            progress = 0.50f,
                            currentStep = "Uploading album cover (Slot ${coverReservation.slotIndex}) to ${coverMediaProject.name} ('covers/' bucket)..."
                        )
                    }

                    AdminMediaHelper.logDiagnostic("COVER_UPLOAD_START", "Preparing cover upload for URI: $coverUri on ${coverMediaProject.name} (Slot ${coverReservation.slotIndex}, Seq ${coverReservation.sequenceNumber})")
                    tempCoverFile = AdminMediaHelper.copyUriToTempFile(context, coverUri, "cover", "jpg")
                    if (tempCoverFile != null && tempCoverFile.exists() && tempCoverFile.length() > 0L) {
                        val sanitizedCoverName = AdminMediaHelper.sanitizeStorageFileName(coverFileName ?: "cover.jpg", "jpg")
                        val coverMime = AdminMediaHelper.getMimeType(context, coverUri) ?: "image/jpeg"
                        val coverRes = onlineRepository.uploadStorageFile(
                            bucket = "covers",
                            path = sanitizedCoverName,
                            file = tempCoverFile,
                            mimeType = coverMime,
                            targetProject = coverMediaProject
                        )
                        if (coverRes.isSuccess && !coverRes.getOrNull().isNullOrBlank()) {
                            publicCoverUrl = coverRes.getOrNull()
                            UploadRoundRobinRouter.commitSuccess(coverReservation)
                            AdminMediaHelper.logDiagnostic("COVER_UPLOAD_SUCCESS", "Cover uploaded: $publicCoverUrl")
                        } else {
                            val coverErr = coverRes.exceptionOrNull()?.message ?: "Cover upload unsuccessful"
                            UploadRoundRobinRouter.reportFailure(coverReservation, coverRes.exceptionOrNull())
                            AdminMediaHelper.logDiagnostic("UPLOAD_ERROR", "Optional cover upload skipped: $coverErr")
                        }
                    } else {
                        UploadRoundRobinRouter.reportFailure(coverReservation, Exception("Failed to copy cover temp file"))
                    }
                }

                // Step 4: Optional Lyrics Upload using independent Round Robin distribution
                var publicLyricsUrl: String? = null
                if (lyricsUri != null) {
                    val lyricsReservation = UploadRoundRobinRouter.reserveLyricsSlot()
                    val lyricsMediaProject = lyricsReservation.targetProject
                    withContext(Dispatchers.Main) {
                        _adminUploadState.value = AdminUploadState(
                            status = UploadStep.UPLOADING_LYRICS,
                            isUploading = true,
                            progress = 0.70f,
                            currentStep = "Uploading synced lyrics (Slot ${lyricsReservation.slotIndex}) to ${lyricsMediaProject.name} ('lyrics/' bucket)..."
                        )
                    }

                    AdminMediaHelper.logDiagnostic("LYRICS_UPLOAD_START", "Preparing lyrics upload for URI: $lyricsUri on ${lyricsMediaProject.name} (Slot ${lyricsReservation.slotIndex}, Seq ${lyricsReservation.sequenceNumber})")
                    tempLyricsFile = AdminMediaHelper.copyUriToTempFile(context, lyricsUri, "lyrics", "lrc")
                    if (tempLyricsFile != null && tempLyricsFile.exists() && tempLyricsFile.length() > 0L) {
                        val sanitizedLrcName = AdminMediaHelper.sanitizeStorageFileName(lyricsFileName ?: "lyrics.lrc", "lrc")
                        val lyricsRes = onlineRepository.uploadStorageFile(
                            bucket = "lyrics",
                            path = sanitizedLrcName,
                            file = tempLyricsFile,
                            mimeType = "text/plain",
                            targetProject = lyricsMediaProject
                        )
                        if (lyricsRes.isSuccess && !lyricsRes.getOrNull().isNullOrBlank()) {
                            publicLyricsUrl = lyricsRes.getOrNull()
                            UploadRoundRobinRouter.commitSuccess(lyricsReservation)
                            AdminMediaHelper.logDiagnostic("LYRICS_UPLOAD_SUCCESS", "Lyrics uploaded: $publicLyricsUrl")
                        } else {
                            val lyricsErr = lyricsRes.exceptionOrNull()?.message ?: "Lyrics upload unsuccessful"
                            UploadRoundRobinRouter.reportFailure(lyricsReservation, lyricsRes.exceptionOrNull())
                            AdminMediaHelper.logDiagnostic("UPLOAD_ERROR", "Optional lyrics upload skipped: $lyricsErr")
                        }
                    } else {
                        UploadRoundRobinRouter.reportFailure(lyricsReservation, Exception("Failed to copy lyrics temp file"))
                    }
                }

                // Step 5: Save metadata row to public.songs
                AdminMediaHelper.logDiagnostic("DATABASE_INSERT_START", "Inserting track metadata into public.songs")
                withContext(Dispatchers.Main) {
                    _adminUploadState.value = AdminUploadState(
                        status = UploadStep.SAVING_DATABASE,
                        isUploading = true,
                        progress = 0.85f,
                        currentStep = "Saving song metadata to PostgreSQL catalogue..."
                    )
                }

                val cleanArtist = artist.trim()
                val matchedArtist = _adminArtists.value.find { it.name.equals(cleanArtist, ignoreCase = true) }
                val resolvedArtistId = if (matchedArtist != null && onlineRepository.isValidUuid(matchedArtist.id)) {
                    matchedArtist.id
                } else {
                    null
                }

                val metadataMap = mutableMapOf<String, Any?>(
                    "title" to title.trim(),
                    "artist" to cleanArtist,
                    "album" to album.trim().ifBlank { "Single" },
                    "genre" to genre.trim().ifBlank { "Acoustic" },
                    "audio_url" to publicAudioUrl,
                    "cover_url" to publicCoverUrl,
                    "lyrics_url" to publicLyricsUrl,
                    "lyrics_lrc_url" to publicLyricsUrl,
                    "duration" to durationMs,
                    "duration_ms" to durationMs,
                    "is_published" to true,
                    "is_featured" to false,
                    "artist_id" to resolvedArtistId
                )
                if (!description.isNullOrBlank()) {
                    metadataMap["description"] = description.trim()
                }

                Log.i("GlassMusicPublish", "Publishing uploaded song '${title.trim()}' by '$cleanArtist' (is_published=true)")
                val insertRes = onlineRepository.insertSong(metadataMap)
                if (insertRes.isFailure) {
                    val err = insertRes.exceptionOrNull()?.message ?: "Database insert failed"
                    Log.e("GlassMusicPublish", "Song publish insert failed for '${title.trim()}': $err")
                    AdminMediaHelper.logDiagnostic("UPLOAD_ERROR", "Database insert failed: $err")
                    withContext(Dispatchers.Main) {
                        _adminUploadState.value = AdminUploadState(
                            status = UploadStep.ERROR,
                            isUploading = false,
                            error = err
                        )
                        onResult(false, err)
                    }
                    return@launch
                }

                val songId = insertRes.getOrNull()?.ifBlank { null } ?: java.util.UUID.randomUUID().toString()
                Log.i("GlassMusicPublish", "Song published successfully into public.songs: songId=$songId, title='${title.trim()}' (server trigger expected to enqueue new_song notification)")
                AdminMediaHelper.logDiagnostic("DATABASE_INSERT_SUCCESS", "Song created successfully with ID: $songId")

                val insertedSong = Song(
                    path = publicAudioUrl,
                    title = title.trim(),
                    artist = artist.trim(),
                    duration = durationMs,
                    album = album.trim().ifBlank { "Single" },
                    genre = genre.trim().ifBlank { "Acoustic" },
                    artworkUri = publicCoverUrl,
                    sourceType = SongSourceType.ONLINE,
                    id = songId,
                    audioUrl = publicAudioUrl,
                    lyricsUrl = publicLyricsUrl,
                    lyricsLrcUrl = publicLyricsUrl,
                    isPublished = true,
                    description = description?.trim()
                )

                // Step 6: Success state & catalog refresh
                withContext(Dispatchers.Main) {
                    _adminUploadState.value = AdminUploadState(
                        status = UploadStep.SUCCESS,
                        isUploading = false,
                        progress = 1.0f,
                        currentStep = "Upload Complete!",
                        successMessage = "Song '$title' successfully uploaded and published to Glass Music!",
                        uploadedSong = insertedSong
                    )
                    loadOnlineMusic()
                    loadAllOnlinePublishedSongs(force = true)
                    loadAdminSongs()
                    onResult(true, "Song published successfully!")
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Unhandled upload exception: ${t.message}", t)
                AdminMediaHelper.logDiagnostic("UPLOAD_ERROR", "Unhandled upload exception: ${t.message}")

                val userFriendlyError = when {
                    t is java.net.UnknownHostException -> "No internet connection. Please verify your network."
                    t is java.net.SocketTimeoutException -> "Upload timed out. Connection was too slow."
                    t is SecurityException -> "Permission denied when reading file. Please reselect the file."
                    t is OutOfMemoryError -> "File is too large for device memory."
                    t is java.io.FileNotFoundException -> "Selected file could not be found."
                    else -> t.message ?: "Upload encountered an error."
                }

                withContext(Dispatchers.Main) {
                    _adminUploadState.value = AdminUploadState(
                        status = UploadStep.ERROR,
                        isUploading = false,
                        error = userFriendlyError
                    )
                    onResult(false, userFriendlyError)
                }
            } finally {
                // Clean up temp files from private cache
                try { tempAudioFile?.delete() } catch (t: Throwable) {}
                try { tempCoverFile?.delete() } catch (t: Throwable) {}
                try { tempLyricsFile?.delete() } catch (t: Throwable) {}
            }
        }
    }

    fun updateAdminSongMetadata(
        songId: String,
        title: String,
        artist: String,
        album: String,
        genre: String,
        description: String?,
        isPublished: Boolean,
        artistId: String? = null,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val updates = mutableMapOf<String, Any?>(
                "title" to title.trim(),
                "artist" to artist.trim(),
                "album" to album.trim(),
                "genre" to genre.trim(),
                "is_published" to isPublished
            )
            val cleanArtistId = if (!artistId.isNullOrBlank() && onlineRepository.isValidUuid(artistId)) {
                artistId.trim()
            } else {
                null
            }
            updates["artist_id"] = cleanArtistId
            if (description != null) {
                updates["description"] = description.trim()
            }
            Log.i("GlassMusicPublish", "Updating song metadata: songId=$songId, isPublished=$isPublished")
            val res = onlineRepository.updateSong(songId, updates)
            if (res.isSuccess) {
                Log.i("GlassMusicPublish", "Updated song metadata succeeded: songId=$songId, isPublished=$isPublished")
                loadAdminSongs()
                loadOnlineMusic()
                loadAllOnlinePublishedSongs(force = true)
                onResult(true, "Metadata updated.")
            } else {
                val err = res.exceptionOrNull()?.message ?: "Update failed."
                Log.e("GlassMusicPublish", "Updated song metadata failed: songId=$songId, error=$err")
                onResult(false, err)
            }
        }
    }

    fun updateAdminSongMediaAndMetadata(
        songId: String,
        title: String,
        artist: String,
        album: String,
        genre: String,
        description: String?,
        isPublished: Boolean,
        artistId: String? = null,
        newCoverUri: android.net.Uri? = null,
        removeCover: Boolean = false,
        newLyricsUri: android.net.Uri? = null,
        lyricsText: String? = null,
        removeLyrics: Boolean = false,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val context = getApplication<android.app.Application>().applicationContext
            val updates = mutableMapOf<String, Any?>(
                "title" to title.trim(),
                "artist" to artist.trim(),
                "album" to album.trim(),
                "genre" to genre.trim(),
                "is_published" to isPublished
            )
            val cleanArtistId = if (!artistId.isNullOrBlank() && onlineRepository.isValidUuid(artistId)) {
                artistId.trim()
            } else {
                null
            }
            updates["artist_id"] = cleanArtistId
            if (description != null) {
                updates["description"] = description.trim()
            }

            // Handle Cover Art
            if (removeCover) {
                updates["cover_url"] = null
            } else if (newCoverUri != null) {
                try {
                    val coverBytes = AdminMediaHelper.openStreamSafely(context, newCoverUri)?.use { it.readBytes() }
                    if (coverBytes != null && coverBytes.isNotEmpty()) {
                        val coverFileName = AdminMediaHelper.getFileName(context, newCoverUri)
                        val coverExt = coverFileName.substringAfterLast(".", "jpg")
                        val sanitizedCoverName = AdminMediaHelper.sanitizeStorageFileName("${title}_cover", coverExt)
                        val mime = AdminMediaHelper.getMimeType(context, newCoverUri) ?: "image/jpeg"
                        val uploadRes = onlineRepository.uploadStorageFile("covers", sanitizedCoverName, coverBytes, mime, routingKey = sanitizedCoverName)
                        if (uploadRes.isSuccess) {
                            val coverUrl = uploadRes.getOrNull()
                            if (!coverUrl.isNullOrBlank()) {
                                updates["cover_url"] = coverUrl
                            }
                        } else {
                            onResult(false, "Failed to upload cover: ${uploadRes.exceptionOrNull()?.message}")
                            return@launch
                        }
                    }
                } catch (t: Throwable) {
                    onResult(false, "Cover upload error: ${t.message}")
                    return@launch
                }
            }

            // Handle Lyrics
            if (removeLyrics) {
                updates["lyrics_url"] = null
                updates["lyrics_lrc_url"] = null
            } else if (!lyricsText.isNullOrBlank()) {
                try {
                    val lyricsBytes = lyricsText.toByteArray(Charsets.UTF_8)
                    val sanitizedName = AdminMediaHelper.sanitizeStorageFileName("${title}_lyrics", "lrc")
                    val uploadRes = onlineRepository.uploadStorageFile("lyrics", sanitizedName, lyricsBytes, "text/plain", routingKey = sanitizedName)
                    if (uploadRes.isSuccess) {
                        val url = uploadRes.getOrNull()
                        if (!url.isNullOrBlank()) {
                            updates["lyrics_url"] = url
                            updates["lyrics_lrc_url"] = url
                        }
                    } else {
                        onResult(false, "Failed to upload lyrics: ${uploadRes.exceptionOrNull()?.message}")
                        return@launch
                    }
                } catch (t: Throwable) {
                    onResult(false, "Lyrics upload error: ${t.message}")
                    return@launch
                }
            } else if (newLyricsUri != null) {
                try {
                    val lyricsBytes = AdminMediaHelper.openStreamSafely(context, newLyricsUri)?.use { it.readBytes() }
                    if (lyricsBytes != null && lyricsBytes.isNotEmpty()) {
                        val lyricsFileName = AdminMediaHelper.getFileName(context, newLyricsUri)
                        val ext = lyricsFileName.substringAfterLast(".", "lrc")
                        val sanitizedName = AdminMediaHelper.sanitizeStorageFileName("${title}_lyrics", ext)
                        val mime = AdminMediaHelper.getMimeType(context, newLyricsUri) ?: "text/plain"
                        val uploadRes = onlineRepository.uploadStorageFile("lyrics", sanitizedName, lyricsBytes, mime, routingKey = sanitizedName)
                        if (uploadRes.isSuccess) {
                            val url = uploadRes.getOrNull()
                            if (!url.isNullOrBlank()) {
                                updates["lyrics_url"] = url
                                updates["lyrics_lrc_url"] = url
                            }
                        } else {
                            onResult(false, "Failed to upload lyrics: ${uploadRes.exceptionOrNull()?.message}")
                            return@launch
                        }
                    }
                } catch (t: Throwable) {
                    onResult(false, "Lyrics file upload error: ${t.message}")
                    return@launch
                }
            }

            Log.i("GlassMusicPublish", "Updating song media/metadata: songId=$songId, isPublished=$isPublished")
            val res = onlineRepository.updateSong(songId, updates)
            if (res.isSuccess) {
                Log.i("GlassMusicPublish", "Updated song media/metadata succeeded: songId=$songId, isPublished=$isPublished")
                if (removeLyrics || !lyricsText.isNullOrBlank() || newLyricsUri != null) {
                    repository.clearLyricsCache(songId)
                }
                loadAdminSongs()
                loadOnlineMusic()
                loadAllOnlinePublishedSongs(force = true)
                onResult(true, "Song media and metadata updated successfully.")
            } else {
                val err = res.exceptionOrNull()?.message ?: "Update failed."
                Log.e("GlassMusicPublish", "Updated song media/metadata failed: songId=$songId, error=$err")
                onResult(false, err)
            }
        }
    }

    /**
     * Dedicated post-upload Cover Artwork updater.
     * Allows adding, replacing, or removing cover art without re-uploading audio.
     */
    fun updateSongCover(
        song: Song,
        newCoverUri: android.net.Uri?,
        removeCover: Boolean,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val context = getApplication<android.app.Application>().applicationContext
            val updates = mutableMapOf<String, Any?>()
            var newCoverUrl: String? = null

            if (removeCover) {
                updates["cover_url"] = null
            } else if (newCoverUri != null) {
                try {
                    val coverBytes = AdminMediaHelper.openStreamSafely(context, newCoverUri)?.use { it.readBytes() }
                    if (coverBytes == null || coverBytes.isEmpty()) {
                        onResult(false, "Could not read cover image file data")
                        return@launch
                    }
                    val coverFileName = AdminMediaHelper.getFileName(context, newCoverUri)
                    val coverExt = coverFileName.substringAfterLast(".", "jpg")
                    val sanitizedCoverName = AdminMediaHelper.sanitizeStorageFileName("${song.title}_cover", coverExt)
                    val mime = AdminMediaHelper.getMimeType(context, newCoverUri) ?: "image/jpeg"
                    val uploadRes = onlineRepository.uploadStorageFile("covers", sanitizedCoverName, coverBytes, mime, routingKey = sanitizedCoverName)
                    if (uploadRes.isSuccess) {
                        val url = uploadRes.getOrNull()
                        if (!url.isNullOrBlank()) {
                            newCoverUrl = url
                            updates["cover_url"] = url
                        } else {
                            onResult(false, "Upload succeeded but returned empty URL")
                            return@launch
                        }
                    } else {
                        onResult(false, "Failed to upload cover: ${uploadRes.exceptionOrNull()?.message}")
                        return@launch
                    }
                } catch (t: Throwable) {
                    onResult(false, "Cover upload error: ${t.message}")
                    return@launch
                }
            } else {
                onResult(false, "No changes to cover artwork")
                return@launch
            }

            val res = onlineRepository.updateSong(song.id, updates)
            if (res.isSuccess) {
                val updatedSong = song.copy(
                    artworkUri = if (removeCover) null else newCoverUrl
                )
                withContext(Dispatchers.Main) {
                    playbackManager.updateSongInQueue(updatedSong)
                }
                loadAdminSongs()
                loadOnlineMusic()
                loadAllOnlinePublishedSongs(force = true)
                onResult(true, if (removeCover) "Cover removed successfully" else "Cover updated successfully")
            } else {
                onResult(false, res.exceptionOrNull()?.message ?: "Database update failed")
            }
        }
    }

    /**
     * Dedicated post-upload Lyrics updater.
     * Allows adding, editing, replacing, or removing lyrics/synced LRC independently of audio.
     */
    fun updateSongLyrics(
        song: Song,
        newLyricsUri: android.net.Uri?,
        lyricsText: String?,
        removeLyrics: Boolean,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val context = getApplication<android.app.Application>().applicationContext
            val updates = mutableMapOf<String, Any?>()
            var newLyricsUrl: String? = null

            if (removeLyrics) {
                updates["lyrics_url"] = null
                updates["lyrics_lrc_url"] = null
            } else if (!lyricsText.isNullOrBlank()) {
                try {
                    val lyricsBytes = lyricsText.toByteArray(Charsets.UTF_8)
                    val sanitizedName = AdminMediaHelper.sanitizeStorageFileName("${song.title}_lyrics", "lrc")
                    val uploadRes = onlineRepository.uploadStorageFile("lyrics", sanitizedName, lyricsBytes, "text/plain", routingKey = sanitizedName)
                    if (uploadRes.isSuccess) {
                        val url = uploadRes.getOrNull()
                        if (!url.isNullOrBlank()) {
                            newLyricsUrl = url
                            updates["lyrics_url"] = url
                            updates["lyrics_lrc_url"] = url
                        } else {
                            onResult(false, "Upload succeeded but returned empty URL")
                            return@launch
                        }
                    } else {
                        onResult(false, "Failed to upload lyrics: ${uploadRes.exceptionOrNull()?.message}")
                        return@launch
                    }
                } catch (t: Throwable) {
                    onResult(false, "Lyrics upload error: ${t.message}")
                    return@launch
                }
            } else if (newLyricsUri != null) {
                try {
                    val lyricsBytes = AdminMediaHelper.openStreamSafely(context, newLyricsUri)?.use { it.readBytes() }
                    if (lyricsBytes == null || lyricsBytes.isEmpty()) {
                        onResult(false, "Could not read lyrics file data")
                        return@launch
                    }
                    val lyricsFileName = AdminMediaHelper.getFileName(context, newLyricsUri)
                    val ext = lyricsFileName.substringAfterLast(".", "lrc")
                    val sanitizedName = AdminMediaHelper.sanitizeStorageFileName("${song.title}_lyrics", ext)
                    val mime = AdminMediaHelper.getMimeType(context, newLyricsUri) ?: "text/plain"
                    val uploadRes = onlineRepository.uploadStorageFile("lyrics", sanitizedName, lyricsBytes, mime, routingKey = sanitizedName)
                    if (uploadRes.isSuccess) {
                        val url = uploadRes.getOrNull()
                        if (!url.isNullOrBlank()) {
                            newLyricsUrl = url
                            updates["lyrics_url"] = url
                            updates["lyrics_lrc_url"] = url
                        } else {
                            onResult(false, "Upload succeeded but returned empty URL")
                            return@launch
                        }
                    } else {
                        onResult(false, "Failed to upload lyrics file: ${uploadRes.exceptionOrNull()?.message}")
                        return@launch
                    }
                } catch (t: Throwable) {
                    onResult(false, "Lyrics file upload error: ${t.message}")
                    return@launch
                }
            } else {
                onResult(false, "No changes to lyrics")
                return@launch
            }

            val res = onlineRepository.updateSong(song.id, updates)
            if (res.isSuccess) {
                // Invalidate Room offline lyrics cache for this song path
                repository.clearLyricsCache(song.path)
                repository.clearLyricsCache(song.id)

                val updatedSong = song.copy(
                    lyricsUrl = if (removeLyrics) null else newLyricsUrl,
                    lyricsLrcUrl = if (removeLyrics) null else newLyricsUrl
                )
                withContext(Dispatchers.Main) {
                    playbackManager.updateSongInQueue(updatedSong)
                    val currentPlaying = playbackManager.currentSong.value
                    if (currentPlaying?.id == song.id || currentPlaying?.path == song.path) {
                        fetchLyrics(updatedSong, forceRefresh = true)
                    }
                }

                loadAdminSongs()
                loadOnlineMusic()
                loadAllOnlinePublishedSongs(force = true)
                onResult(true, if (removeLyrics) "Lyrics removed successfully" else "Lyrics updated successfully")
            } else {
                onResult(false, res.exceptionOrNull()?.message ?: "Database update failed")
            }
        }
    }

    /**
     * Asynchronously loads raw lyrics text from Supabase storage for the admin editor.
     */
    fun fetchLyricsTextForEditor(song: Song, onLoaded: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val rawLrc = song.lyricsLrcUrl ?: song.lyricsUrl
            if (rawLrc.isNullOrBlank() || rawLrc.equals("null", ignoreCase = true)) {
                withContext(Dispatchers.Main) { onLoaded("") }
                return@launch
            }
            val lrcUrl = if (!rawLrc.startsWith("http://") && !rawLrc.startsWith("https://")) {
                SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_4, "lyrics", rawLrc.trimStart('/').removePrefix("lyrics/"))
            } else rawLrc
            val fetched = SupabaseApiClient.sharedInstance.fetchUrlText(lrcUrl)
            withContext(Dispatchers.Main) {
                onLoaded(fetched ?: "")
            }
        }
    }

    fun togglePublishSong(song: Song, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val newStatus = !song.isPublished
            Log.i("GlassMusicPublish", "Toggling publish status: songId=${song.id}, title='${song.title}', from=${song.isPublished} to=$newStatus")
            val res = onlineRepository.updateSong(song.id, mapOf("is_published" to newStatus))
            if (res.isSuccess) {
                Log.i("GlassMusicPublish", "Publish toggle succeeded: songId=${song.id}, isPublished=$newStatus")
                loadAdminSongs()
                loadOnlineMusic()
                loadAllOnlinePublishedSongs(force = true)
                val statusText = if (newStatus) "published" else "unpublished (draft)"
                onResult(true, "Song $statusText.")
            } else {
                val err = res.exceptionOrNull()?.message ?: "Failed to update publication status."
                Log.e("GlassMusicPublish", "Publish toggle failed: songId=${song.id}, error=$err")
                onResult(false, err)
            }
        }
    }

    fun deleteAdminSong(song: Song, deleteStorageFiles: Boolean = true, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Safely remove song from active playback queue
                withContext(Dispatchers.Main) {
                    playbackManager.removeSongFromQueue(song.path)
                    playbackManager.removeSongFromQueue(song.id)
                }

                // Delete from DB first
                val dbRes = onlineRepository.deleteSong(song.id)
                if (dbRes.isFailure) {
                    val err = dbRes.exceptionOrNull()?.message ?: "Failed to delete song record from database."
                    withContext(Dispatchers.Main) {
                        onResult(false, err)
                    }
                    return@launch
                }

                // Delete storage files safely if requested
                if (deleteStorageFiles) {
                    song.audioUrl?.let { audioUrl ->
                        onlineRepository.deleteStorageFile("music", audioUrl)
                    }
                    song.artworkUri?.let { coverUrl ->
                        onlineRepository.deleteStorageFile("covers", coverUrl)
                    }
                    val lyrics = song.lyricsLrcUrl ?: song.lyricsUrl
                    lyrics?.let { lrcUrl ->
                        onlineRepository.deleteStorageFile("lyrics", lrcUrl)
                    }
                }

                loadAdminSongs()
                loadOnlineMusic()
                loadAllOnlinePublishedSongs(force = true)
                withContext(Dispatchers.Main) {
                    onResult(true, "Song and media files deleted.")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error during song deletion: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    onResult(false, e.message ?: "Deletion error")
                }
            }
        }
    }

    fun deleteMultipleAdminSongs(songsToDelete: List<Song>, deleteStorageFiles: Boolean = true, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            var successCount = 0
            var failCount = 0

            // Safely remove songs from active playback queue
            withContext(Dispatchers.Main) {
                for (song in songsToDelete) {
                    playbackManager.removeSongFromQueue(song.path)
                    playbackManager.removeSongFromQueue(song.id)
                }
            }

            for (song in songsToDelete) {
                try {
                    val dbRes = onlineRepository.deleteSong(song.id)
                    if (dbRes.isSuccess) {
                        if (deleteStorageFiles) {
                            song.audioUrl?.let { onlineRepository.deleteStorageFile("music", it) }
                            song.artworkUri?.let { onlineRepository.deleteStorageFile("covers", it) }
                            val lyrics = song.lyricsLrcUrl ?: song.lyricsUrl
                            lyrics?.let { onlineRepository.deleteStorageFile("lyrics", it) }
                        }
                        successCount++
                    } else {
                        failCount++
                    }
                } catch (e: Exception) {
                    failCount++
                    Log.e(TAG, "Error deleting song ${song.title}: ${e.message}")
                }
            }

            loadAdminSongs()
            loadOnlineMusic()
            loadAllOnlinePublishedSongs(force = true)

            withContext(Dispatchers.Main) {
                if (failCount == 0) {
                    onResult(true, "Successfully deleted $successCount selected song(s).")
                } else {
                    onResult(successCount > 0, "Deleted $successCount, failed $failCount song(s).")
                }
            }
        }
    }

    // --- Cache Operations (0 MB Audio, <=20 MB Artwork) ---

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            val artMb = com.example.cache.CacheManager.getArtworkCacheSizeFormatted(getApplication())
            val totalMb = com.example.cache.CacheManager.getTotalDisposableCacheSizeFormatted(getApplication())
            _audioCacheSize.value = com.example.cache.CacheManager.getAudioCacheSizeFormatted() // Always 0.0 MB
            _artworkCacheSize.value = artMb
            _totalDisposableCacheSize.value = totalMb
        }
    }

    fun clearDisposableCache(onComplete: (() -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            com.example.cache.CacheManager.clearAllDisposableCache(getApplication())
            refreshCacheSize()
            withContext(Dispatchers.Main) {
                onComplete?.invoke()
            }
        }
    }

    fun clearAudioCache(onComplete: (() -> Unit)? = null) {
        clearDisposableCache(onComplete)
    }

    // --- Community / Public Playlists Operations ---

    fun loadCommunityPlaylists() {
        viewModelScope.launch(Dispatchers.IO) {
            _isCommunityLoading.value = true
            try {
                val list = communityRepository.fetchPublicPlaylists()
                _communityPlaylists.value = list
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load community playlists: ${e.message}", e)
            } finally {
                _isCommunityLoading.value = false
            }
        }
    }

    fun createCommunityPlaylist(
        name: String,
        description: String?,
        coverUrl: String?,
        isPublic: Boolean = true,
        songs: List<Song>,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            _isCommunityLoading.value = true
            val result = communityRepository.createPublicPlaylist(name, description, coverUrl, isPublic, songs)
            _isCommunityLoading.value = false
            if (result.isSuccess) {
                loadCommunityPlaylists()
                onResult(true, "Playlist published to community!")
            } else {
                onResult(false, result.exceptionOrNull()?.message ?: "Failed to create playlist")
            }
        }
    }

    fun deleteCommunityPlaylist(playlistId: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val result = communityRepository.deletePublicPlaylist(playlistId)
            if (result.isSuccess) {
                loadCommunityPlaylists()
                onResult(true, "Playlist deleted.")
            } else {
                onResult(false, result.exceptionOrNull()?.message ?: "Failed to delete playlist")
            }
        }
    }

    fun playCommunityPlaylist(playlist: PublicPlaylist, startIndex: Int = 0) {
        viewModelScope.launch {
            val songs = if (playlist.songs.isNotEmpty()) {
                playlist.songs
            } else {
                communityRepository.fetchPlaylistSongs(playlist.id, _allOnlinePublishedSongs.value)
            }
            if (songs.isNotEmpty()) {
                playbackManager.setPlaybackOriginContext("playlist", playlist.id, playlist.name)
                playbackManager.setQueue(songs, startIndex.coerceIn(0, songs.size - 1), autoPlay = true)
                com.example.firebase.FirebaseManager.logEvent("play_community_playlist", mapOf("playlist_id" to playlist.id, "title" to playlist.name))
            }
        }
    }

    fun updateCommunityPlaylist(
        playlistId: String,
        name: String,
        description: String?,
        coverUrl: String?,
        songs: List<Song>,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            _isCommunityLoading.value = true
            val result = communityRepository.updatePublicPlaylist(playlistId, name, description, coverUrl, songs)
            _isCommunityLoading.value = false
            if (result.isSuccess) {
                loadCommunityPlaylists()
                onResult(true, "Playlist updated!")
            } else {
                onResult(false, result.exceptionOrNull()?.message ?: "Failed to update playlist")
            }
        }
    }

    fun saveCommunityPlaylistToLocal(playlist: PublicPlaylist, songs: List<Song>, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val resolvedSongs = if (songs.isNotEmpty()) songs else communityRepository.fetchPlaylistSongs(playlist.id, _allOnlinePublishedSongs.value)
            if (resolvedSongs.isEmpty()) {
                onResult(false, "No playable tracks found in playlist")
                return@launch
            }
            val newPlaylistId = repository.createPlaylist(playlist.name, playlist.coverUrl)
            if (newPlaylistId > 0) {
                resolvedSongs.forEach { song ->
                    repository.addSongToPlaylist(newPlaylistId, song, allowDuplicate = false)
                }
                onResult(true, "Saved '${playlist.name}' to My Playlists!")
            } else {
                onResult(false, "Failed to save playlist to local storage")
            }
        }
    }

    fun syncFavorite(song: Song, isFavorite: Boolean) {
        viewModelScope.launch {
            communityRepository.syncCloudFavorite(song, isFavorite)
            com.example.firebase.FirebaseManager.logSongFavorite(song, isFavorite)
        }
    }

    // --- Authentication Operations ---

    fun signUp(email: String, pass: String, displayName: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val result = com.example.firebase.FirebaseManager.signUpWithEmail(email, pass, displayName)
            if (result.isSuccess) {
                onResult(true, null)
            } else {
                onResult(false, result.exceptionOrNull()?.message)
            }
        }
    }

    fun signIn(email: String, pass: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val result = com.example.firebase.FirebaseManager.signInWithEmail(email, pass)
            if (result.isSuccess) {
                onResult(true, null)
            } else {
                onResult(false, result.exceptionOrNull()?.message)
            }
        }
    }

    fun signInWithCredential(credential: com.google.firebase.auth.AuthCredential, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val result = com.example.firebase.FirebaseManager.signInWithCredential(credential)
            if (result.isSuccess) {
                onResult(true, null)
            } else {
                onResult(false, result.exceptionOrNull()?.message)
            }
        }
    }

    fun signInWithGoogle(idToken: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val result = com.example.firebase.FirebaseManager.signInWithGoogleIdToken(idToken)
            if (result.isSuccess) {
                onResult(true, null)
            } else {
                onResult(false, result.exceptionOrNull()?.message)
            }
        }
    }



    fun sendPasswordReset(email: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val result = com.example.firebase.FirebaseManager.sendPasswordReset(email)
            if (result.isSuccess) {
                onResult(true, "Password reset email sent! Check your inbox.")
            } else {
                onResult(false, result.exceptionOrNull()?.message)
            }
        }
    }

    fun updateDisplayName(name: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val result = com.example.firebase.FirebaseManager.updateDisplayName(name)
            if (result.isSuccess) {
                onResult(true, "Display name updated!")
            } else {
                onResult(false, result.exceptionOrNull()?.message)
            }
        }
    }

    fun signOut() {
        com.example.firebase.FirebaseManager.signOut()
    }

    fun deleteAccount(onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val result = com.example.firebase.FirebaseManager.deleteAccount()
            if (result.isSuccess) {
                onResult(true, "Account deleted.")
            } else {
                onResult(false, result.exceptionOrNull()?.message)
            }
        }
    }

    // --- Song Download ---
    private val _downloadStates = kotlinx.coroutines.flow.MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloadStates: kotlinx.coroutines.flow.StateFlow<Map<String, DownloadState>> = _downloadStates.asStateFlow()
    private val activeDownloadKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private fun getSongDownloadKey(song: Song): String {
        return DownloadIdentity.buildDownloadKey(song)
    }

    private fun findExistingDownloadedFile(song: Song, key: String): File? {
        repository.downloadRegistry.getExistingFileForKey(key)?.let { return it }

        // Check existing local song list using metadata + registry ownership (never title-only)
        val localMatch = _allSongs.value.firstOrNull { localSong ->
            if (localSong.isOnline) return@firstOrNull false
            val ownerKey = repository.downloadRegistry.findKeyForPath(localSong.path)
            if (ownerKey != null && ownerKey != key) return@firstOrNull false
            DownloadIdentity.matchesSongMetadata(localSong, song)
        }
        if (localMatch != null && !localMatch.path.startsWith("content://")) {
            val file = File(localMatch.path)
            if (file.exists() && file.isFile && file.length() > 0L) {
                return file
            }
        }

        // Legacy fallback check in app download directory by exact deterministic base filename only
        val musicDir = getApplication<Application>().getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC)
        if (musicDir != null && musicDir.exists()) {
            val expectedBase = DownloadIdentity.buildBaseFileName(song)
            val audioExts = setOf("mp3", "m4a", "flac", "wav", "aac", "ogg")
            val legacyMatch = musicDir.listFiles()?.firstOrNull { f ->
                if (!f.isFile || f.length() <= 0L) return@firstOrNull false
                if (f.extension.lowercase() !in audioExts) return@firstOrNull false
                val ownerKey = repository.downloadRegistry.findKeyForPath(f.absolutePath)
                if (ownerKey != null && ownerKey != key) return@firstOrNull false
                f.nameWithoutExtension.equals(expectedBase, ignoreCase = true)
            }
            if (legacyMatch != null) return legacyMatch
        }
        return null
    }

    fun isSongDownloaded(song: Song): Boolean {
        val key = getSongDownloadKey(song)
        if (_downloadStates.value[key] is DownloadState.Downloaded) {
            return true
        }
        if (repository.downloadRegistry.hasKeyRegistered(key)) {
            return true
        }
        return _allSongs.value.any { localSong ->
            !localSong.isOnline &&
                (repository.downloadRegistry.findKeyForPath(localSong.path) == key ||
                    DownloadIdentity.matchesSongMetadata(localSong, song))
        }
    }

    fun getDownloadState(song: Song): DownloadState {
        val key = getSongDownloadKey(song)
        if (activeDownloadKeys.contains(key)) {
            return _downloadStates.value[key] ?: DownloadState.Downloading(0f)
        }
        val state = _downloadStates.value[key]
        if (state != null && state !is DownloadState.Idle) {
            if (state !is DownloadState.Downloaded || isSongDownloaded(song)) {
                return state
            }
        }
        if (isSongDownloaded(song)) {
            return DownloadState.Downloaded
        }
        return DownloadState.Idle
    }

    fun downloadSong(song: Song, onResult: (Boolean, String) -> Unit) {
        val key = getSongDownloadKey(song)

        // Synchronously prevent duplicate/concurrent download launches on rapid button taps
        if (!activeDownloadKeys.add(key)) {
            onResult(true, "Download already in progress")
            return
        }

        viewModelScope.launch {
            var tempPartFile: File? = null
            try {
                val existingFile = withContext(Dispatchers.IO) {
                    findExistingDownloadedFile(song, key)
                }
                if (existingFile != null) {
                    _downloadStates.update { it + (key to DownloadState.Downloaded) }
                    val canonicalPath = LocalSongDeduplicator.canonicalizePath(existingFile.absolutePath)
                    val localSong = song.copy(
                        path = canonicalPath,
                        sourceType = SongSourceType.LOCAL,
                        id = canonicalPath
                    )
                    repository.addDownloadedSong(localSong, key)
                    onResult(true, "Song is already downloaded")
                    return@launch
                }

                _downloadStates.update { it + (key to DownloadState.Downloading(0f)) }
                val rawUrl = if (!song.audioUrl.isNullOrBlank()) song.audioUrl else AudioSourceResolver.resolveOnlineAudioUrl(song)
                if (rawUrl.isNullOrBlank()) {
                    _downloadStates.update { it + (key to DownloadState.Error("Audio URL unavailable")) }
                    onResult(false, "Audio URL is unavailable for this song.")
                    return@launch
                }
                val sanitizedUrl = AudioSourceResolver.sanitizeAudioUrl(rawUrl)

                val completedFile = withContext(Dispatchers.IO) {
                    // Re-check inside IO in case another path finished first
                    findExistingDownloadedFile(song, key)?.let { alreadyDone ->
                        return@withContext alreadyDone
                    }

                    val rawExt = sanitizedUrl.substringBefore("?").substringAfterLast('.', "").lowercase()
                    val validExt = if (rawExt in setOf("mp3", "m4a", "flac", "wav", "aac", "ogg")) rawExt else "mp3"

                    val musicDir = getApplication<Application>().getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC)
                        ?: File(getApplication<Application>().filesDir, "music")
                    if (!musicDir.exists()) {
                        musicDir.mkdirs()
                    }

                    val targetFile = repository.downloadRegistry.resolveTargetFile(
                        musicDir = musicDir,
                        song = song,
                        downloadKey = key,
                        ext = validExt
                    )
                    if (targetFile.exists() && targetFile.length() > 0L &&
                        repository.downloadRegistry.findKeyForPath(targetFile.absolutePath) == key
                    ) {
                        return@withContext targetFile
                    }

                    val partFile = File(musicDir, "${targetFile.name}.${DownloadIdentity.shortKeyHash(key)}.part")
                    tempPartFile = partFile
                    if (partFile.exists()) {
                        partFile.delete()
                    }

                    val url = java.net.URL(sanitizedUrl)
                    val connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 15000
                        readTimeout = 30000
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", "GlassMusicApp/1.0")
                        connect()
                    }

                    try {
                        if (connection.responseCode !in 200..299) {
                            throw java.io.IOException("HTTP error ${connection.responseCode}: ${connection.responseMessage}")
                        }

                        val totalBytes = connection.contentLengthLong
                        var bytesReadTotal = 0L
                        var lastReportedPct = -1
                        var lastUpdateMs = 0L
                        connection.inputStream.use { input ->
                            java.io.FileOutputStream(partFile).use { output ->
                                val buffer = ByteArray(8192)
                                var bytesRead: Int
                                while (input.read(buffer).also { bytesRead = it } != -1) {
                                    output.write(buffer, 0, bytesRead)
                                    bytesReadTotal += bytesRead
                                    if (totalBytes > 0) {
                                        val progress = (bytesReadTotal.toFloat() / totalBytes).coerceIn(0f, 1f)
                                        val pct = (progress * 100).toInt()
                                        val nowMs = System.currentTimeMillis()
                                        if (pct > lastReportedPct && (nowMs - lastUpdateMs >= 80L || pct == 100)) {
                                            lastReportedPct = pct
                                            lastUpdateMs = nowMs
                                            _downloadStates.update { it + (key to DownloadState.Downloading(progress)) }
                                        }
                                    }
                                }
                                output.flush()
                            }
                        }
                        if (bytesReadTotal <= 0L) {
                            throw java.io.IOException("Downloaded audio file was empty")
                        }
                    } finally {
                        connection.disconnect()
                    }

                    if (!partFile.renameTo(targetFile)) {
                        partFile.inputStream().use { input ->
                            java.io.FileOutputStream(targetFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                        partFile.delete()
                    }
                    tempPartFile = null
                    targetFile
                }

                val canonicalPath = LocalSongDeduplicator.canonicalizePath(completedFile.absolutePath)
                val localSong = song.copy(
                    path = canonicalPath,
                    sourceType = SongSourceType.LOCAL,
                    id = canonicalPath
                )
                repository.addDownloadedSong(localSong, key)

                _downloadStates.update { it + (key to DownloadState.Downloaded) }
                onResult(true, "Downloaded successfully")
            } catch (e: Exception) {
                try {
                    tempPartFile?.takeIf { it.exists() }?.delete()
                } catch (_: Throwable) {}
                Log.e(TAG, "Failed to download song: ${e.message}", e)
                _downloadStates.update { it + (key to DownloadState.Error(e.message ?: "Download failed")) }
                onResult(false, "Download failed: ${e.message ?: "Network error"}")
            } finally {
                activeDownloadKeys.remove(key)
            }
        }
    }
}

sealed class DownloadState {
    object Idle : DownloadState()
    data class Downloading(val progress: Float = 0f) : DownloadState()
    object Downloaded : DownloadState()
    data class Error(val message: String) : DownloadState()
}

data class PendingMetadataUpdate(
    val song: Song,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val year: Int,
    val newCoverBytes: ByteArray?
)

sealed class PermissionRequest {
    data class MediaStoreWrite(val intentSender: android.content.IntentSender, val uri: android.net.Uri) : PermissionRequest()
    data class MediaStoreDelete(val intentSender: android.content.IntentSender, val uri: android.net.Uri) : PermissionRequest()
    data class SafFolder(val uri: android.net.Uri?) : PermissionRequest()
}

@Immutable
data class LrcLine(
    val timestampMs: Long,
    val text: String
)
