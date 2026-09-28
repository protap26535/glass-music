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
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MusicViewModel(application: Application) : AndroidViewModel(application) {
    private val TAG = "MusicViewModel"
    private val database: MusicDatabase by lazy {
        androidx.room.Room.databaseBuilder(
            application,
            MusicDatabase::class.java,
            "glass_music_database"
        ).fallbackToDestructiveMigration().build()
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

    val recentlyPlayed: StateFlow<List<PlaybackHistoryEntity>> = repository.recentlyPlayed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mostPlayed: StateFlow<List<PlaybackHistoryEntity>> = repository.mostPlayed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Search query
    val searchQuery = MutableStateFlow("")

    // Active screen navigation state
    private val _currentScreen = MutableStateFlow("home") // "home", "songs", "albums", "artists", "folders", "playlists", "settings"
    val currentScreen: StateFlow<String> = _currentScreen.asStateFlow()

    // Lyrics State
    private val _currentLyrics = MutableStateFlow("Loading lyrics...")
    val currentLyrics: StateFlow<String> = _currentLyrics.asStateFlow()

    private val _isLyricsSynced = MutableStateFlow(false)
    val isLyricsSynced: StateFlow<Boolean> = _isLyricsSynced.asStateFlow()

    private val _lrcLines = MutableStateFlow<List<LrcLine>>(emptyList())
    val lrcLines: StateFlow<List<LrcLine>> = _lrcLines.asStateFlow()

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

    private val _isGeneratingLyrics = MutableStateFlow(false)
    val isGeneratingLyrics: StateFlow<Boolean> = _isGeneratingLyrics.asStateFlow()

    private val _lyricsError = MutableStateFlow<String?>(null)
    val lyricsError: StateFlow<String?> = _lyricsError.asStateFlow()

    // Dynamic Artwork Colors
    private val _artworkColor = MutableStateFlow(Color(0xFF0F172A)) // Default deep slate
    val artworkColor: StateFlow<Color> = _artworkColor.asStateFlow()

    private val _artworkColorSecondary = MutableStateFlow(Color(0xFF1E293B))
    val artworkColorSecondary: StateFlow<Color> = _artworkColorSecondary.asStateFlow()

    private val _artworkColorTertiary = MutableStateFlow(Color(0xFF0F172A))
    val artworkColorTertiary: StateFlow<Color> = _artworkColorTertiary.asStateFlow()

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
        loadAllOnlinePublishedSongs(force = true)
        loadCommunityPlaylists()
        refreshCacheSize()
        observeCurrentSong()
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
                val featured = onlineRepository.getFeaturedSongs(
                    userId = uid,
                    roomRecentlyPlayed = history,
                    roomFavorites = favs,
                    recordHistory = true
                )
                if (featured.isNotEmpty()) {
                    _onlineFeaturedSongs.value = featured
                }
                val currentGenre = _onlineGenreFilter.value
                if (currentGenre != "All") {
                    val genreSongs = onlineRepository.getSongsByGenre(
                        genre = currentGenre,
                        userId = uid,
                        roomRecentlyPlayed = history,
                        roomFavorites = favs
                    )
                    if (genreSongs.isNotEmpty()) {
                        _onlineTrendingSongs.value = genreSongs
                    }
                } else {
                    val trending = onlineRepository.getTrendingSongs(
                        userId = uid,
                        roomRecentlyPlayed = history,
                        roomFavorites = favs
                    )
                    if (trending.isNotEmpty()) {
                        _onlineTrendingSongs.value = trending
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "refreshHomeRecommendations error: ${e.message}", e)
            }
        }
    }

    fun loadOnlineMusic() {
        viewModelScope.launch(Dispatchers.IO) {
            _isOnlineLoading.value = true
            try {
                val uid = currentUser.value?.uid
                val history = recentlyPlayed.value
                val favs = favorites.value
                _onlineFeaturedSongs.value = onlineRepository.getFeaturedSongs(
                    userId = uid,
                    roomRecentlyPlayed = history,
                    roomFavorites = favs,
                    recordHistory = true
                )
                _onlineTrendingSongs.value = onlineRepository.getTrendingSongs(
                    userId = uid,
                    roomRecentlyPlayed = history,
                    roomFavorites = favs
                )
                _onlineArtists.value = onlineRepository.getFeaturedArtists()
                _onlineAlbums.value = onlineRepository.getAlbums()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load online music: ${e.message}", e)
            } finally {
                _isOnlineLoading.value = false
            }
        }
        loadAllOnlinePublishedSongs(force = true)
        loadAdminArtists()
    }

    fun searchOnline(query: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (query.isBlank()) {
                _onlineSearchResults.value = emptyList()
                return@launch
            }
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
        loadOnlineMusic()
        loadAllOnlinePublishedSongs(force = true)
        testSupabaseConnection()
    }

    fun loadAllOnlinePublishedSongs(force: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            _isOnlineLibraryLoading.value = true
            _onlineLibraryError.value = null
            if (force) {
                onlineRepository.testDirectSupabaseSongsQuery()
            }
            try {
                val res = onlineRepository.getAllPublishedSongs(limit = 300)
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
        viewModelScope.launch(Dispatchers.IO) {
            if (query.isBlank()) {
                _onlineLibraryFilteredSongs.value = _allOnlinePublishedSongs.value
                return@launch
            }
            _isOnlineLibraryLoading.value = true
            try {
                val localMatches = _allOnlinePublishedSongs.value.filter {
                    it.title.contains(query, ignoreCase = true) ||
                    it.artist.contains(query, ignoreCase = true) ||
                    it.album.contains(query, ignoreCase = true) ||
                    it.genre.contains(query, ignoreCase = true)
                }
                val remoteMatches = try {
                    onlineRepository.searchSongs(query)
                } catch (t: Throwable) {
                    emptyList()
                }
                val combined = (localMatches + remoteMatches).distinctBy { it.id.ifBlank { it.path } }
                _onlineLibraryFilteredSongs.value = combined
            } catch (e: Exception) {
                Log.e(TAG, "Online library search error: ${e.message}", e)
                _onlineLibraryFilteredSongs.value = _allOnlinePublishedSongs.value.filter {
                    it.title.contains(query, ignoreCase = true) ||
                    it.artist.contains(query, ignoreCase = true) ||
                    it.album.contains(query, ignoreCase = true) ||
                    it.genre.contains(query, ignoreCase = true)
                }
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
        playbackManager.setQueue(playQueue, idx, autoPlay = true)
    }

    fun playSongById(songId: String) {
        viewModelScope.launch {
            val allOnline = _onlineFeaturedSongs.value + _onlineTrendingSongs.value + _adminSongs.value
            val song = allOnline.find { it.id == songId } ?: _allSongs.value.find { it.id == songId }
            if (song != null) {
                playOnlineSong(song)
            } else {
                kotlinx.coroutines.delay(1200)
                val retriedAll = _onlineFeaturedSongs.value + _onlineTrendingSongs.value + _adminSongs.value
                val retried = retriedAll.find { it.id == songId } ?: _allSongs.value.find { it.id == songId }
                if (retried != null) {
                    playOnlineSong(retried)
                }
            }
        }
    }

    private fun loadSongs() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.loadAllSongs().collect { songs ->
                _allSongs.value = songs
            }
        }
    }

    private var lyricsJob: Job? = null
    private fun observeCurrentSong() {
        viewModelScope.launch {
            playbackManager.currentSong.collect { song ->
                if (song != null) {
                    // Record play history
                    repository.recordSongPlayed(song)
                    if (song.isOnline) {
                        onlineRepository.recordRecentlyPlayed(song, 0L)
                    }
                    onlineRepository.recommender.recordSongPlayed(song, currentUser.value?.uid)
                    
                    // Extract dynamic artwork & colors
                    extractArtworkAndColors(song)

                    // Fetch lyrics
                    fetchLyrics(song)
                } else {
                    _artworkColor.value = Color(0xFF0F172A)
                    _artworkColorSecondary.value = Color(0xFF1E293B)
                    _artworkColorTertiary.value = Color(0xFF0F172A)
                    _artworkBitmap.value = null
                    _currentLyrics.value = "No song playing"
                    _isLyricsSynced.value = false
                    _lrcLines.value = emptyList()
                }
            }
        }
    }

    // Memory cache for embedded artwork to prevent redundant disk reads & UI freezes
    private val artworkCache = java.util.Collections.synchronizedMap(HashMap<String, ByteArray?>())
    // Memory cache for dynamic palette colors to make track switching instantaneous
    private val songColorsCache = java.util.Collections.synchronizedMap(HashMap<String, Triple<Color, Color, Color>>())

    suspend fun getSongArtwork(songPath: String): ByteArray? {
        if (artworkCache.containsKey(songPath)) {
            return artworkCache[songPath]
        }
        val bytes = repository.getEmbeddedArtwork(songPath)
        artworkCache[songPath] = bytes
        return bytes
    }

    fun generateLyrics(song: Song) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            _isGeneratingLyrics.value = true
            _lyricsError.value = null
            _currentLyrics.value = "Generating and fetching lyrics..."
            _isLyricsSynced.value = false
            _lrcLines.value = emptyList()

            try {
                // Force online refetch from Gemini and update cache
                val online = GeminiService.fetchLyricsOnline(song.title, song.artist)
                if (online != null) {
                    database.musicDao().cacheLyrics(
                        LyricsCacheEntity(
                            songPath = song.path,
                            lyricsText = online.lyricsText,
                            isSynced = online.isSynced
                        )
                    )
                    _currentLyrics.value = online.lyricsText
                    _isLyricsSynced.value = online.isSynced
                    if (online.isSynced) {
                        _lrcLines.value = parseLrc(online.lyricsText)
                    }
                } else {
                    _lyricsError.value = "Could not find lyrics online."
                    _currentLyrics.value = "Lyrics unavailable for this track."
                }
            } catch (e: Exception) {
                _lyricsError.value = "Error: ${e.message}"
                _currentLyrics.value = "Failed to fetch lyrics: ${e.message}"
            } finally {
                _isGeneratingLyrics.value = false
            }
        }
    }

    private fun extractArtworkAndColors(song: Song) {
        // Fast path: instant cached color restore
        songColorsCache[song.path]?.let { cachedColors ->
            _artworkColor.value = cachedColors.first
            _artworkColorSecondary.value = cachedColors.second
            _artworkColorTertiary.value = cachedColors.third
        }

        viewModelScope.launch {
            val bytes = getSongArtwork(song.path)
            if (bytes != null) {
                val bitmap = withContext(Dispatchers.Default) {
                    try {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } catch (e: Exception) {
                        null
                    }
                }
                if (bitmap != null) {
                    _artworkBitmap.value = bitmap
                    val colors = withContext(Dispatchers.Default) {
                        extractMaterialPaletteColors(bitmap)
                    }
                    songColorsCache[song.path] = colors
                    _artworkColor.value = colors.first
                    _artworkColorSecondary.value = colors.second
                    _artworkColorTertiary.value = colors.third
                    return@launch
                }
            }
            // Fallback: dynamic background color based on unique placeholder color to keep beautiful Glass aesthetic!
            _artworkBitmap.value = null
            val hash = (song.title + song.artist).hashCode()
            val gradientColors = listOf(
                Color(0xFF8E24AA), Color(0xFFFF1744), Color(0xFF00E676), Color(0xFFFF9100),
                Color(0xFF1DE9B6), Color(0xFF3D5AFE), Color(0xFFF50057), Color(0xFF311B92)
            )
            val baseColor = gradientColors[Math.abs(hash % gradientColors.size)]
            val secondColor = gradientColors[Math.abs((hash + 1) % gradientColors.size)]
            val thirdColor = gradientColors[Math.abs((hash + 2) % gradientColors.size)]
            
            val fallbackColors = Triple(
                baseColor.copy(alpha = 0.35f),
                secondColor.copy(alpha = 0.35f),
                thirdColor.copy(alpha = 0.35f)
            )
            songColorsCache[song.path] = fallbackColors
            _artworkColor.value = fallbackColors.first
            _artworkColorSecondary.value = fallbackColors.second
            _artworkColorTertiary.value = fallbackColors.third
        }
    }

    private fun extractMaterialPaletteColors(bitmap: Bitmap): Triple<Color, Color, Color> {
        return try {
            // Downscale to fast 48x48 sample for instantaneous palette calculation
            val sampleBitmap = if (bitmap.width > 64 || bitmap.height > 64) {
                Bitmap.createScaledBitmap(bitmap, 48, 48, false)
            } else {
                bitmap
            }
            val palette = Palette.from(sampleBitmap)
                .maximumColorCount(16)
                .clearFilters()
                .generate()
            if (sampleBitmap != bitmap) {
                sampleBitmap.recycle()
            }

            // Material You tonal swatch extraction
            val dominantSwatch = palette.dominantSwatch
            val vibrantSwatch = palette.vibrantSwatch
            val lightVibrantSwatch = palette.lightVibrantSwatch
            val darkVibrantSwatch = palette.darkVibrantSwatch
            val mutedSwatch = palette.mutedSwatch
            val darkMutedSwatch = palette.darkMutedSwatch
            val lightMutedSwatch = palette.lightMutedSwatch

            // 1. Dominant / Vibrant Primary
            val primaryInt = vibrantSwatch?.rgb
                ?: dominantSwatch?.rgb
                ?: lightVibrantSwatch?.rgb
                ?: mutedSwatch?.rgb
                ?: 0xFF7C3AED.toInt()

            // 2. Secondary Harmonic Tone
            val secondaryInt = mutedSwatch?.rgb
                ?: lightVibrantSwatch?.rgb
                ?: darkVibrantSwatch?.rgb
                ?: dominantSwatch?.rgb
                ?: 0xFF4F46E5.toInt()

            // 3. Tertiary Atmospheric Tone
            val tertiaryInt = darkVibrantSwatch?.rgb
                ?: darkMutedSwatch?.rgb
                ?: dominantSwatch?.rgb
                ?: 0xFF1E1B4B.toInt()

            Triple(
                Color(primaryInt),
                Color(secondaryInt),
                Color(tertiaryInt)
            )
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
            
            // Get dominant color
            val dominantKey = sortedBuckets.firstOrNull()?.key ?: 0x0F172A
            val domColor = Color(
                ((dominantKey shr 16) and 0xFF),
                ((dominantKey shr 8) and 0xFF),
                (dominantKey and 0xFF)
            )
            
            // Get secondary color (must be sufficiently distinct from dominant color)
            var secondaryKey = 0x1E293B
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
            var tertiaryKey = 0x0F172A
            for (entry in sortedBuckets.drop(1)) {
                if (entry.key != secondaryKey && 
                    colorDistance(entry.key, dominantKey) > 50.0 && 
                    colorDistance(entry.key, secondaryKey) > 50.0) {
                    tertiaryKey = entry.key
                    break
                }
            }
            if (tertiaryKey == 0x0F172A && sortedBuckets.size > 2) {
                // Fallback to third most frequent
                tertiaryKey = sortedBuckets.getOrNull(2)?.key ?: 0x0F172A
            }
            val tertColor = Color(
                ((tertiaryKey shr 16) and 0xFF),
                ((tertiaryKey shr 8) and 0xFF),
                (tertiaryKey and 0xFF)
            )
            
            scaled.recycle()
            Triple(domColor, secColor, tertColor)
        } catch (e: Exception) {
            Triple(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF020617))
        }
    }

    private fun fetchLyrics(song: Song) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            _currentLyrics.value = "Searching lyrics..."
            _isLyricsSynced.value = false
            _lrcLines.value = emptyList()

            val lrcUrl = song.lyricsLrcUrl ?: song.lyricsUrl
            val (lyricsText, isSynced) = repository.getLyrics(song)
            val parseResult = LrcParser.parse(lyricsText)
            _currentLyrics.value = parseResult.lyricsText
            _isLyricsSynced.value = parseResult.isSynced
            _lrcLines.value = parseResult.lrcLines

            val status = if (parseResult.isSynced) "success" else if (lyricsText.isNotBlank() && lyricsText != "Lyrics unavailable for this online track.") "plain_text" else "failed"
            val activeLyric = parseResult.lrcLines.firstOrNull()?.text ?: ""
            Log.d("LyricsSync", "[LYRICS]\nLRC URL: $lrcUrl\nfetch status: $status\nnumber of parsed lines: ${parseResult.lrcLines.size}\ncurrent active lyric: $activeLyric")
        }
    }

    private fun parseLrc(lrcText: String): List<LrcLine> {
        return LrcParser.parse(lrcText).lrcLines
    }

    // Navigation trigger
    fun setScreen(screen: String) {
        _currentScreen.value = screen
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
            loadOnlineMusic()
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
                    // Reload lyrics immediately
                    fetchLyrics(song)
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
                        fetchLyrics(song)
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
        viewModelScope.launch {
            repository.clearLyricsCache(song.path)
            val currentPlaying = playbackManager.currentSong.value
            if (currentPlaying != null && currentPlaying.path == song.path) {
                fetchLyrics(currentPlaying)
            }
            onComplete()
        }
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

    fun resetRequestSubmissionState() {
        _isSubmittingRequest.value = false
        _requestSubmissionSuccess.value = false
    }

    fun submitSongRequest(
        songName: String,
        artistName: String,
        message: String,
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
                val res = onlineRepository.submitSongRequest(
                    songName = songName.trim(),
                    artistName = artistName.trim(),
                    message = message.trim(),
                    userId = userId,
                    userEmail = userEmail
                )
                if (res.isSuccess) {
                    _requestSubmissionSuccess.value = true
                    onResult(true, "Song request submitted")
                    if (user?.isAdmin == true) {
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

                // Step 2: Upload audio file to Supabase 'music' bucket using stream from file
                val sanitizedAudioName = AdminMediaHelper.sanitizeStorageFileName(audioFileName, "mp3")
                AdminMediaHelper.logDiagnostic("AUDIO_UPLOAD_START", "Uploading audio to 'music' bucket as '$sanitizedAudioName'")

                withContext(Dispatchers.Main) {
                    _adminUploadState.value = AdminUploadState(
                        status = UploadStep.UPLOADING_AUDIO,
                        isUploading = true,
                        progress = 0.20f,
                        currentStep = "Uploading MP3 to Supabase 'music/' bucket..."
                    )
                }

                val audioUploadRes = onlineRepository.uploadStorageFile(
                    bucket = "music",
                    path = sanitizedAudioName,
                    file = tempAudioFile,
                    mimeType = "audio/mpeg"
                )

                if (audioUploadRes.isFailure) {
                    val err = audioUploadRes.exceptionOrNull()?.message ?: "Audio upload failed."
                    AdminMediaHelper.logDiagnostic("UPLOAD_ERROR", "Audio upload failed: $err")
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

                AdminMediaHelper.logDiagnostic("AUDIO_UPLOAD_SUCCESS", "Public audio URL generated: $publicAudioUrl")

                // Step 3: Optional Cover Art Upload
                var publicCoverUrl: String? = null
                if (coverUri != null) {
                    withContext(Dispatchers.Main) {
                        _adminUploadState.value = AdminUploadState(
                            status = UploadStep.UPLOADING_COVER,
                            isUploading = true,
                            progress = 0.50f,
                            currentStep = "Uploading album cover to Supabase 'covers/' bucket..."
                        )
                    }

                    AdminMediaHelper.logDiagnostic("COVER_UPLOAD_START", "Preparing cover upload for URI: $coverUri")
                    tempCoverFile = AdminMediaHelper.copyUriToTempFile(context, coverUri, "cover", "jpg")
                    if (tempCoverFile != null && tempCoverFile.exists() && tempCoverFile.length() > 0L) {
                        val sanitizedCoverName = AdminMediaHelper.sanitizeStorageFileName(coverFileName ?: "cover.jpg", "jpg")
                        val coverMime = AdminMediaHelper.getMimeType(context, coverUri) ?: "image/jpeg"
                        val coverRes = onlineRepository.uploadStorageFile(
                            bucket = "covers",
                            path = sanitizedCoverName,
                            file = tempCoverFile,
                            mimeType = coverMime
                        )
                        if (coverRes.isSuccess && !coverRes.getOrNull().isNullOrBlank()) {
                            publicCoverUrl = coverRes.getOrNull()
                            AdminMediaHelper.logDiagnostic("COVER_UPLOAD_SUCCESS", "Cover uploaded: $publicCoverUrl")
                        } else {
                            val coverErr = coverRes.exceptionOrNull()?.message ?: "Cover upload unsuccessful"
                            AdminMediaHelper.logDiagnostic("UPLOAD_ERROR", "Optional cover upload skipped: $coverErr")
                        }
                    }
                }

                // Step 4: Optional Lyrics Upload
                var publicLyricsUrl: String? = null
                if (lyricsUri != null) {
                    withContext(Dispatchers.Main) {
                        _adminUploadState.value = AdminUploadState(
                            status = UploadStep.UPLOADING_LYRICS,
                            isUploading = true,
                            progress = 0.70f,
                            currentStep = "Uploading synced lyrics to Supabase 'lyrics/' bucket..."
                        )
                    }

                    AdminMediaHelper.logDiagnostic("LYRICS_UPLOAD_START", "Preparing lyrics upload for URI: $lyricsUri")
                    tempLyricsFile = AdminMediaHelper.copyUriToTempFile(context, lyricsUri, "lyrics", "lrc")
                    if (tempLyricsFile != null && tempLyricsFile.exists() && tempLyricsFile.length() > 0L) {
                        val sanitizedLrcName = AdminMediaHelper.sanitizeStorageFileName(lyricsFileName ?: "lyrics.lrc", "lrc")
                        val lyricsRes = onlineRepository.uploadStorageFile(
                            bucket = "lyrics",
                            path = sanitizedLrcName,
                            file = tempLyricsFile,
                            mimeType = "text/plain"
                        )
                        if (lyricsRes.isSuccess && !lyricsRes.getOrNull().isNullOrBlank()) {
                            publicLyricsUrl = lyricsRes.getOrNull()
                            AdminMediaHelper.logDiagnostic("LYRICS_UPLOAD_SUCCESS", "Lyrics uploaded: $publicLyricsUrl")
                        } else {
                            val lyricsErr = lyricsRes.exceptionOrNull()?.message ?: "Lyrics upload unsuccessful"
                            AdminMediaHelper.logDiagnostic("UPLOAD_ERROR", "Optional lyrics upload skipped: $lyricsErr")
                        }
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

                val insertRes = onlineRepository.insertSong(metadataMap)
                if (insertRes.isFailure) {
                    val err = insertRes.exceptionOrNull()?.message ?: "Database insert failed"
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
            val res = onlineRepository.updateSong(songId, updates)
            if (res.isSuccess) {
                loadAdminSongs()
                loadOnlineMusic()
                loadAllOnlinePublishedSongs(force = true)
                onResult(true, "Metadata updated.")
            } else {
                onResult(false, res.exceptionOrNull()?.message ?: "Update failed.")
            }
        }
    }

    fun togglePublishSong(song: Song, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val newStatus = !song.isPublished
            val res = onlineRepository.updateSong(song.id, mapOf("is_published" to newStatus))
            if (res.isSuccess) {
                loadAdminSongs()
                loadOnlineMusic()
                loadAllOnlinePublishedSongs(force = true)
                val statusText = if (newStatus) "published" else "unpublished (draft)"
                onResult(true, "Song $statusText.")
            } else {
                onResult(false, res.exceptionOrNull()?.message ?: "Failed to update publication status.")
            }
        }
    }

    fun deleteAdminSong(song: Song, deleteStorageFiles: Boolean = true, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Delete from DB first
                val dbRes = onlineRepository.deleteSong(song.id)
                if (dbRes.isFailure) {
                    val err = dbRes.exceptionOrNull()?.message ?: "Failed to delete song record from database."
                    onResult(false, err)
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
                onResult(true, "Song and media files deleted.")
            } catch (e: Exception) {
                Log.e(TAG, "Error during song deletion: ${e.message}", e)
                onResult(false, e.message ?: "Deletion error")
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
                communityRepository.fetchPlaylistSongs(playlist.id)
            }
            if (songs.isNotEmpty()) {
                playbackManager.setQueue(songs, startIndex.coerceIn(0, songs.size - 1), autoPlay = true)
                com.example.firebase.FirebaseManager.logEvent("play_community_playlist", mapOf("playlist_id" to playlist.id, "title" to playlist.name))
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

    private fun getSongDownloadKey(song: Song): String {
        return song.audioUrl?.takeIf { it.isNotBlank() } ?: "${song.title}_${song.artist}_${song.id}"
    }

    fun isSongDownloaded(song: Song): Boolean {
        val key = getSongDownloadKey(song)
        if (_downloadStates.value[key] is DownloadState.Downloaded) return true

        // Check if matching song already exists in local songs list
        val localMatches = _allSongs.value.any { localSong ->
            !localSong.isOnline &&
            localSong.title.trim().equals(song.title.trim(), ignoreCase = true) &&
            (localSong.artist.trim().equals(song.artist.trim(), ignoreCase = true) || song.artist.isBlank() || localSong.artist.isBlank())
        }
        if (localMatches) return true

        // Check if physical file exists in musicDir
        val musicDir = getApplication<Application>().getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC)
        if (musicDir != null && musicDir.exists()) {
            val sanitizedTitle = song.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
            val files = musicDir.listFiles()
            if (files != null && sanitizedTitle.isNotBlank()) {
                val fileExists = files.any { f ->
                    f.isFile && f.length() > 0 && f.nameWithoutExtension.contains(sanitizedTitle, ignoreCase = true)
                }
                if (fileExists) return true
            }
        }
        return false
    }

    fun getDownloadState(song: Song): DownloadState {
        val key = getSongDownloadKey(song)
        val state = _downloadStates.value[key]
        if (state != null && state !is DownloadState.Idle) {
            return state
        }
        if (isSongDownloaded(song)) {
            return DownloadState.Downloaded
        }
        return DownloadState.Idle
    }

    fun downloadSong(song: Song, onResult: (Boolean, String) -> Unit) {
        val key = getSongDownloadKey(song)
        if (isSongDownloaded(song)) {
            _downloadStates.value = _downloadStates.value + (key to DownloadState.Downloaded)
            onResult(true, "Song is already downloaded")
            return
        }

        viewModelScope.launch {
            try {
                _downloadStates.value = _downloadStates.value + (key to DownloadState.Downloading(0f))
                val rawUrl = if (!song.audioUrl.isNullOrBlank()) song.audioUrl else AudioSourceResolver.resolveOnlineAudioUrl(song)
                if (rawUrl.isNullOrBlank()) {
                    _downloadStates.value = _downloadStates.value + (key to DownloadState.Error("Audio URL unavailable"))
                    onResult(false, "Audio URL is unavailable for this song.")
                    return@launch
                }
                val sanitizedUrl = AudioSourceResolver.sanitizeAudioUrl(rawUrl)

                withContext(Dispatchers.IO) {
                    val url = java.net.URL(sanitizedUrl)
                    val connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 15000
                        readTimeout = 30000
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", "GlassMusicApp/1.0")
                        connect()
                    }

                    if (connection.responseCode !in 200..299) {
                        throw java.io.IOException("HTTP error ${connection.responseCode}: ${connection.responseMessage}")
                    }

                    val totalBytes = connection.contentLengthLong
                    val rawExt = sanitizedUrl.substringBefore("?").substringAfterLast('.', "").lowercase()
                    val validExt = if (listOf("mp3", "m4a", "flac", "wav", "aac", "ogg").contains(rawExt)) rawExt else "mp3"
                    val sanitizedTitle = song.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
                    val sanitizedArtist = song.artist.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
                    val baseName = if (sanitizedTitle.isNotBlank()) {
                        if (sanitizedArtist.isNotBlank()) "${sanitizedTitle} - ${sanitizedArtist}" else sanitizedTitle
                    } else {
                        "song_${System.currentTimeMillis()}"
                    }

                    val musicDir = getApplication<Application>().getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC)
                        ?: File(getApplication<Application>().filesDir, "music")
                    if (!musicDir.exists()) {
                        musicDir.mkdirs()
                    }

                    var targetFile = File(musicDir, "$baseName.$validExt")
                    var counter = 1
                    while (targetFile.exists()) {
                        targetFile = File(musicDir, "$baseName ($counter).$validExt")
                        counter++
                    }

                    connection.inputStream.use { input ->
                        java.io.FileOutputStream(targetFile).use { output ->
                            val buffer = ByteArray(8192)
                            var bytesReadTotal = 0L
                            var bytesRead: Int
                            while (input.read(buffer).also { bytesRead = it } != -1) {
                                output.write(buffer, 0, bytesRead)
                                bytesReadTotal += bytesRead
                                if (totalBytes > 0) {
                                    val progress = (bytesReadTotal.toFloat() / totalBytes).coerceIn(0f, 1f)
                                    _downloadStates.value = _downloadStates.value + (key to DownloadState.Downloading(progress))
                                }
                            }
                            output.flush()
                        }
                    }

                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val values = android.content.ContentValues().apply {
                                put(MediaStore.Audio.Media.DISPLAY_NAME, targetFile.name)
                                put(MediaStore.Audio.Media.TITLE, song.title)
                                put(MediaStore.Audio.Media.ARTIST, song.artist)
                                put(MediaStore.Audio.Media.ALBUM, song.album)
                                put(MediaStore.Audio.Media.MIME_TYPE, if (validExt == "mp3") "audio/mpeg" else "audio/$validExt")
                                put(MediaStore.Audio.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_MUSIC + "/GlassMusic")
                                put(MediaStore.Audio.Media.IS_PENDING, 1)
                            }
                            val uri = getApplication<Application>().contentResolver.insert(
                                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values
                            )
                            if (uri != null) {
                                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { os ->
                                    java.io.FileInputStream(targetFile).use { fis ->
                                        fis.copyTo(os)
                                    }
                                }
                                values.clear()
                                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                                getApplication<Application>().contentResolver.update(uri, values, null, null)
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Optional MediaStore sync: ${e.message}")
                    }

                    val localSong = song.copy(
                        path = targetFile.absolutePath,
                        sourceType = SongSourceType.LOCAL,
                        id = targetFile.absolutePath
                    )
                    repository.addDownloadedSong(localSong)
                }

                _downloadStates.value = _downloadStates.value + (key to DownloadState.Downloaded)
                onResult(true, "Downloaded successfully")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to download song: ${e.message}", e)
                _downloadStates.value = _downloadStates.value + (key to DownloadState.Error(e.message ?: "Download failed"))
                onResult(false, "Download failed: ${e.message ?: "Network error"}")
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

data class LrcLine(
    val timestampMs: Long,
    val text: String
)
