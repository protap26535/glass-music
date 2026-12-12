package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class OnlineMusicRepository(
    private val context: Context,
    private val apiClient: SupabaseApiClient = SupabaseApiClient.sharedInstance
) {
    private val TAG = "OnlineMusicRepository"
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val recommender by lazy { OnlineSongRecommender(context) }
    private val songCachePrefs by lazy {
        context.getSharedPreferences("online_song_cache_store", Context.MODE_PRIVATE)
    }

    private val catalogMutex = Mutex()
    @Volatile
    private var inFlightCatalogFetch: Deferred<Result<List<Song>>>? = null
    @Volatile
    private var memoryCatalogSongs: List<Song>? = null
    @Volatile
    private var memoryCatalogTimestampMs: Long = 0L
    @Volatile
    private var memoryCatalogLimit: Int = 0
    @Volatile
    private var lastSavedCatalogSignature: Int = 0

    private val artistsMutex = Mutex()
    @Volatile
    private var inFlightArtistsFetch: Deferred<List<OnlineArtist>>? = null
    @Volatile
    private var memoryArtists: List<OnlineArtist>? = null
    @Volatile
    private var memoryArtistsTimestampMs: Long = 0L

    fun invalidateCatalogCache() {
        memoryCatalogSongs = null
        memoryCatalogTimestampMs = 0L
        memoryArtists = null
        memoryArtistsTimestampMs = 0L
    }

    suspend fun fetchSongById(songId: String): Result<Song?> = withContext(Dispatchers.IO) {
        val cleanId = songId.trim()
        if (cleanId.isBlank()) return@withContext Result.success(null)

        val memHit = memoryCatalogSongs?.firstOrNull { it.id == cleanId && it.isPublished }
        if (memHit != null) {
            Log.d("GlassMusicBackend", "fetchSongById($cleanId): memory cache hit")
            return@withContext Result.success(memHit)
        }

        val remoteRes = apiClient.fetchSongById(cleanId)
        if (remoteRes.isSuccess) {
            val found = remoteRes.getOrNull()
            Log.d(
                "GlassMusicBackend",
                "fetchSongById($cleanId): authoritative remote result (found=${found != null}, published=${found?.isPublished})"
            )
            return@withContext Result.success(found)
        }

        val offlineCached = getCachedPublishedSongs().firstOrNull { it.id == cleanId && it.isPublished }
        if (offlineCached != null) {
            Log.d("GlassMusicBackend", "fetchSongById($cleanId): resolved from offline cache fallback")
            return@withContext Result.success(offlineCached)
        }
        remoteRes
    }

    private fun computeCatalogSignature(songs: List<Song>): Int {
        var hash = songs.size
        for (s in songs) {
            hash = 31 * hash + s.id.hashCode()
            hash = 31 * hash + s.title.hashCode()
            hash = 31 * hash + (s.artworkUri?.hashCode() ?: 0)
            hash = 31 * hash + (s.audioUrl?.hashCode() ?: 0)
        }
        return hash
    }

    private fun saveCachedPublishedSongs(songs: List<Song>) {
        if (songs.isEmpty()) return
        val signature = computeCatalogSignature(songs)
        if (signature == lastSavedCatalogSignature) return
        try {
            val array = org.json.JSONArray()
            songs.forEach { s ->
                val obj = org.json.JSONObject()
                obj.put("id", s.id)
                obj.put("path", s.path)
                obj.put("title", s.title)
                obj.put("artist", s.artist)
                obj.put("duration", s.duration)
                obj.put("album", s.album)
                obj.put("year", s.year)
                obj.put("genre", s.genre)
                obj.put("artworkUri", s.artworkUri ?: "")
                obj.put("audioUrl", s.audioUrl ?: "")
                obj.put("lyricsUrl", s.lyricsUrl ?: "")
                obj.put("lyricsLrcUrl", s.lyricsLrcUrl ?: "")
                obj.put("isFeatured", s.isFeatured)
                obj.put("isPublished", s.isPublished)
                obj.put("description", s.description ?: "")
                obj.put("artistId", s.artistId ?: "")
                obj.put("albumId", s.albumId ?: "")
                array.put(obj)
            }
            songCachePrefs.edit().putString("cached_published_songs", array.toString()).apply()
            lastSavedCatalogSignature = signature
        } catch (e: Exception) {
            Log.w(TAG, "saveCachedPublishedSongs failed: ${e.message}")
        }
    }

    fun getCachedPublishedSongs(): List<Song> {
        return try {
            val jsonStr = songCachePrefs.getString("cached_published_songs", "[]") ?: "[]"
            val array = org.json.JSONArray(jsonStr)
            val list = mutableListOf<Song>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    Song(
                        path = obj.optString("path", obj.optString("id")),
                        title = obj.optString("title", "Unknown"),
                        artist = obj.optString("artist", "Unknown Artist"),
                        duration = obj.optLong("duration", 0L),
                        album = obj.optString("album", "Online Stream"),
                        year = obj.optInt("year", 0),
                        genre = obj.optString("genre", "Acoustic"),
                        artworkUri = obj.optString("artworkUri").ifBlank { null },
                        sourceType = SongSourceType.ONLINE,
                        id = obj.optString("id"),
                        audioUrl = obj.optString("audioUrl").ifBlank { null },
                        lyricsUrl = obj.optString("lyricsUrl").ifBlank { null },
                        lyricsLrcUrl = obj.optString("lyricsLrcUrl").ifBlank { null },
                        isFeatured = obj.optBoolean("isFeatured", false),
                        isPublished = obj.optBoolean("isPublished", true),
                        description = obj.optString("description").ifBlank { null },
                        artistId = obj.optString("artistId").ifBlank { null },
                        albumId = obj.optString("albumId").ifBlank { null }
                    )
                )
            }
            list
        } catch (e: Exception) {
            Log.w(TAG, "getCachedPublishedSongs failed: ${e.message}")
            emptyList()
        }
    }

    suspend fun getFeaturedSongs(
        userId: String? = null,
        roomRecentlyPlayed: List<PlaybackHistoryEntity> = emptyList(),
        roomFavorites: List<FavoriteEntity> = emptyList(),
        recordHistory: Boolean = true
    ): List<Song> = withContext(Dispatchers.IO) {
        val allSongsRes = getAllPublishedSongs(limit = 300)
        val allSongs = if (allSongsRes.isSuccess && allSongsRes.getOrNull()?.isNotEmpty() == true) {
            allSongsRes.getOrNull()!!
        } else {
            getCachedPublishedSongs()
        }
        if (allSongs.isNotEmpty()) {
            recommender.recommendSongs(
                availableSongs = allSongs,
                category = "All",
                userId = userId,
                roomRecentlyPlayed = roomRecentlyPlayed,
                roomFavorites = roomFavorites,
                recordHistory = recordHistory
            )
        } else {
            emptyList()
        }
    }

    suspend fun getTrendingSongs(
        userId: String? = null,
        roomRecentlyPlayed: List<PlaybackHistoryEntity> = emptyList(),
        roomFavorites: List<FavoriteEntity> = emptyList()
    ): List<Song> = withContext(Dispatchers.IO) {
        val allSongsRes = getAllPublishedSongs(limit = 300)
        val allSongs = if (allSongsRes.isSuccess && allSongsRes.getOrNull()?.isNotEmpty() == true) {
            allSongsRes.getOrNull()!!
        } else {
            getCachedPublishedSongs()
        }
        if (allSongs.isNotEmpty()) {
            recommender.recommendSongs(
                availableSongs = allSongs,
                category = "All",
                userId = userId,
                roomRecentlyPlayed = roomRecentlyPlayed,
                roomFavorites = roomFavorites,
                recordHistory = false
            )
        } else {
            emptyList()
        }
    }

    suspend fun getNewReleases(): List<Song> = withContext(Dispatchers.IO) {
        val allSongsRes = getAllPublishedSongs(limit = 300)
        val allSongs = if (allSongsRes.isSuccess && allSongsRes.getOrNull()?.isNotEmpty() == true) {
            allSongsRes.getOrNull()!!
        } else {
            getCachedPublishedSongs()
        }
        allSongs.take(30)
    }

    /**
     * Direct test function performing a minimal raw HTTP GET request to Supabase
     * 'rest/v1/songs?select=*' using current configuration.
     * Logs raw response and HTTP status code, and prints to console.
     */
    suspend fun testDirectSupabaseSongsQuery(): Pair<Int, String> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        val urlStr = "$baseUrl/rest/v1/songs?select=*"

        println("[SUPABASE_TEST] Starting direct test request to: $urlStr")
        Log.d("SUPABASE_TEST", "[SUPABASE_TEST] Starting direct test request to: $urlStr")

        if (baseUrl.isBlank() || anonKey.isBlank()) {
            val msg = "SupabaseConfig is not configured: URL='$baseUrl', anonKey.length=${anonKey.length}"
            println("[SUPABASE_TEST] Error: $msg")
            Log.e("SUPABASE_TEST", "[SUPABASE_TEST] Error: $msg")
            return@withContext Pair(-1, msg)
        }

        try {
            val url = java.net.URL(urlStr)
            val connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("apikey", anonKey)
                setRequestProperty("Authorization", "Bearer $anonKey")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 15000
                readTimeout = 15000
                instanceFollowRedirects = true
            }

            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val rawResponse = stream?.bufferedReader()?.use { it.readText() } ?: ""

            println("[SUPABASE_TEST] HTTP STATUS: $statusCode")
            println("[SUPABASE_TEST] RAW RESPONSE: $rawResponse")
            Log.d("SUPABASE_TEST", "[SUPABASE_TEST] HTTP STATUS: $statusCode")
            Log.d("SUPABASE_TEST", "[SUPABASE_TEST] RAW RESPONSE: $rawResponse")

            Pair(statusCode, rawResponse)
        } catch (e: Exception) {
            val errorMsg = "Exception during direct request: ${e.message}"
            println("[SUPABASE_TEST] $errorMsg")
            Log.e("SUPABASE_TEST", "[SUPABASE_TEST] $errorMsg", e)
            Pair(-1, errorMsg)
        }
    }

    suspend fun getAllPublishedSongs(
        limit: Int = 300,
        forceRefresh: Boolean = false
    ): Result<List<Song>> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured()) {
            val cached = getCachedPublishedSongs()
            Log.d("ONLINE_ROOT", "[ONLINE_ROOT] REPOSITORY_RESULT=${cached.size} (cached fallback)")
            return@withContext Result.success(cached)
        }

        val now = System.currentTimeMillis()
        val memSongs = memoryCatalogSongs
        if (!forceRefresh && memSongs != null && limit <= memoryCatalogLimit && (now - memoryCatalogTimestampMs) < 20_000L) {
            return@withContext Result.success(memSongs)
        }

        val deferred = catalogMutex.withLock {
            val existing = inFlightCatalogFetch
            if (!forceRefresh && existing != null && existing.isActive) {
                existing
            } else {
                val created = repositoryScope.async {
                    val result = apiClient.fetchPublishedSongs(limit = limit)
                    val count = result.getOrNull()?.size ?: -1
                    Log.d("ONLINE_ROOT", "[ONLINE_ROOT] REPOSITORY_RESULT=$count")
                    if (result.isSuccess) {
                        val songs = result.getOrNull() ?: emptyList()
                        memoryCatalogSongs = songs
                        memoryCatalogTimestampMs = System.currentTimeMillis()
                        memoryCatalogLimit = limit
                        if (songs.isNotEmpty()) {
                            saveCachedPublishedSongs(songs)
                        }
                        Result.success(songs)
                    } else {
                        result
                    }
                }
                inFlightCatalogFetch = created
                created
            }
        }

        try {
            deferred.await()
        } finally {
            catalogMutex.withLock {
                if (inFlightCatalogFetch === deferred) {
                    inFlightCatalogFetch = null
                }
            }
        }
    }

    suspend fun getSongsByGenre(
        genre: String,
        userId: String? = null,
        roomRecentlyPlayed: List<PlaybackHistoryEntity> = emptyList(),
        roomFavorites: List<FavoriteEntity> = emptyList()
    ): List<Song> = withContext(Dispatchers.IO) {
        val allSongsRes = getAllPublishedSongs(limit = 300)
        val allSongs = if (allSongsRes.isSuccess && allSongsRes.getOrNull()?.isNotEmpty() == true) {
            allSongsRes.getOrNull()!!
        } else {
            getCachedPublishedSongs()
        }
        if (allSongs.isNotEmpty()) {
            recommender.recommendSongs(
                availableSongs = allSongs,
                category = genre,
                userId = userId,
                roomRecentlyPlayed = roomRecentlyPlayed,
                roomFavorites = roomFavorites,
                recordHistory = false
            )
        } else {
            emptyList()
        }
    }

    suspend fun searchSongs(query: String): List<Song> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        if (SupabaseConfig.isConfigured()) {
            val result = apiClient.searchSongs(query)
            if (result.isSuccess) {
                return@withContext result.getOrNull() ?: emptyList()
            }
        }
        emptyList()
    }

    suspend fun getFeaturedArtists(): List<OnlineArtist> = withContext(Dispatchers.IO) {
        val allArtists = getArtists()
        val featured = allArtists.filter { it.isFeatured }
        if (featured.isNotEmpty()) featured else allArtists
    }

    suspend fun getArtists(forceRefresh: Boolean = false): List<OnlineArtist> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured()) return@withContext emptyList()

        val now = System.currentTimeMillis()
        val cached = memoryArtists
        if (!forceRefresh && cached != null && (now - memoryArtistsTimestampMs) < 20_000L) {
            return@withContext cached
        }

        val deferred = artistsMutex.withLock {
            val existing = inFlightArtistsFetch
            if (!forceRefresh && existing != null && existing.isActive) {
                existing
            } else {
                val created = repositoryScope.async {
                    val result = apiClient.fetchArtists()
                    if (result.isSuccess) {
                        val list = result.getOrNull() ?: emptyList()
                        memoryArtists = list
                        memoryArtistsTimestampMs = System.currentTimeMillis()
                        list
                    } else {
                        memoryArtists ?: emptyList()
                    }
                }
                inFlightArtistsFetch = created
                created
            }
        }

        try {
            deferred.await()
        } finally {
            artistsMutex.withLock {
                if (inFlightArtistsFetch === deferred) {
                    inFlightArtistsFetch = null
                }
            }
        }
    }

    fun isValidUuid(str: String?): Boolean = apiClient.isValidUuid(str)

    suspend fun createArtist(
        name: String,
        photoUrl: String?,
        isFeatured: Boolean = true,
        displayOrder: Int = 0,
        bio: String? = null
    ): Result<OnlineArtist> = withContext(Dispatchers.IO) {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return@withContext Result.failure(authCheck.exceptionOrNull()!!)
        apiClient.createArtist(name, photoUrl, isFeatured, displayOrder, bio, authCheck.getOrNull()).also {
            if (it.isSuccess) memoryArtists = null
        }
    }

    suspend fun updateArtist(
        id: String,
        name: String,
        photoUrl: String?,
        isFeatured: Boolean,
        displayOrder: Int,
        bio: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!apiClient.isValidUuid(id)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid artist ID. Please reload artists and try again."))
        }
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return@withContext Result.failure(authCheck.exceptionOrNull()!!)
        val updates = mutableMapOf<String, Any?>(
            "name" to name.trim(),
            "is_featured" to isFeatured,
            "display_order" to displayOrder,
            "image_url" to (if (photoUrl.isNullOrBlank()) null else photoUrl.trim()),
            "bio" to (if (bio.isNullOrBlank()) null else bio.trim())
        )
        apiClient.updateArtist(id, updates, authCheck.getOrNull()).also {
            if (it.isSuccess) memoryArtists = null
        }
    }

    suspend fun fetchSongsByArtistId(artistId: String): Result<List<Song>> = apiClient.fetchSongsByArtistId(artistId)

    suspend fun fetchSongIdsByArtistId(artistId: String): Result<List<String>> = apiClient.fetchSongIdsByArtistId(artistId)

    suspend fun updateArtistSongAssignments(
        artistId: String,
        selectedSongIds: List<String>,
        allAdminSongs: List<Song> = emptyList(),
        artistName: String? = null
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        Log.i("ArtistSongAssignment", "SONG ASSIGNMENT START: artistId = '$artistId', artistName = '$artistName'")
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) {
            Log.e("ArtistSongAssignment", "SONG ASSIGNMENT FAILED: auth check failed")
            return@withContext Result.failure(authCheck.exceptionOrNull()!!)
        }
        val token = authCheck.getOrNull()

        // Validate artist ID: must strictly be a valid UUID
        if (!apiClient.isValidUuid(artistId)) {
            Log.e("ArtistSongAssignment", "SONG ASSIGNMENT FAILED: Invalid artist UUID '$artistId'")
            return@withContext Result.failure(IllegalArgumentException("Invalid artist ID. Please reload artists and try again."))
        }
        val validArtistUuid = artistId.trim()

        try {
            // Validate all selected songs have valid UUIDs
            val invalidSongIds = selectedSongIds.filter { !apiClient.isValidUuid(it) }
            if (invalidSongIds.isNotEmpty()) {
                Log.e("ArtistSongAssignment", "SONG ASSIGNMENT FAILED: Invalid song UUIDs: $invalidSongIds")
                return@withContext Result.failure(IllegalArgumentException("One or more selected songs have invalid IDs: $invalidSongIds"))
            }

            val validSelectedIds = selectedSongIds.map { it.trim() }.distinct()
            Log.i("ArtistSongAssignment", "SONG ASSIGNMENT COUNT = ${validSelectedIds.size}")
            Log.i("ArtistSongAssignment", "SONG ASSIGNMENT IDS = $validSelectedIds")

            // Query authoritative currently assigned song UUIDs directly from database
            val dbAssignedRes = apiClient.fetchSongIdsByArtistId(validArtistUuid)
            val currentlyAssigned = if (dbAssignedRes.isSuccess) {
                dbAssignedRes.getOrNull() ?: emptyList()
            } else {
                allAdminSongs
                    .filter { apiClient.isValidUuid(it.id) && it.artistId == validArtistUuid }
                    .map { it.id.trim() }
                    .distinct()
            }
            Log.i("ArtistSongAssignment", "SONG ASSIGNMENT: currently in DB for artist = $currentlyAssigned")

            // Songs to assign (all selected songs)
            val toAssign = validSelectedIds

            // Songs to unassign (currently assigned to this artist UUID, but not selected anymore)
            val toUnassign = currentlyAssigned.filter { it !in validSelectedIds }

            Log.i("ArtistSongAssignment", "SONG ASSIGNMENT: toAssign = $toAssign, toUnassign = $toUnassign")

            if (toAssign.isEmpty() && toUnassign.isEmpty()) {
                Log.i("ArtistSongAssignment", "SONG ASSIGNMENT SUCCESS (nothing to change, both toAssign and toUnassign are empty)")
                return@withContext Result.success(true)
            }

            // Execute assignments sequentially to ensure reliability and clear logging
            for (songId in toAssign) {
                val updates = mutableMapOf<String, Any?>("artist_id" to validArtistUuid)
                if (!artistName.isNullOrBlank()) {
                    updates["artist"] = artistName.trim()
                }
                Log.i("ArtistSongAssignment", "SONG ASSIGNMENT: Updating song $songId -> artist_id $validArtistUuid")
                val res = apiClient.updateSong(songId, updates, token)
                if (res.isFailure) {
                    val err = res.exceptionOrNull() ?: Exception("Failed to assign song $songId")
                    Log.e("ArtistSongAssignment", "SONG ASSIGNMENT FAILED: song $songId update error: ${err.message}", err)
                    return@withContext Result.failure(err)
                }
            }

            for (songId in toUnassign) {
                Log.i("ArtistSongAssignment", "SONG ASSIGNMENT: Unassigning song $songId -> artist_id null")
                val res = apiClient.updateSong(songId, mapOf("artist_id" to null), token)
                if (res.isFailure) {
                    val err = res.exceptionOrNull() ?: Exception("Failed to unassign song $songId")
                    Log.e("ArtistSongAssignment", "SONG ASSIGNMENT FAILED: song $songId unassign error: ${err.message}", err)
                    return@withContext Result.failure(err)
                }
            }

            Log.i("ArtistSongAssignment", "SONG ASSIGNMENT SUCCESS: successfully updated ${toAssign.size} assigned and ${toUnassign.size} unassigned songs for artist $validArtistUuid")
            Result.success(true)
        } catch (e: Exception) {
            Log.e("ArtistSongAssignment", "SONG ASSIGNMENT EXCEPTION: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun toggleArtistFeatured(id: String, isFeatured: Boolean): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!apiClient.isValidUuid(id)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid artist ID. Please reload artists and try again."))
        }
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return@withContext Result.failure(authCheck.exceptionOrNull()!!)
        val res = apiClient.updateArtist(id, mapOf("is_featured" to isFeatured), authCheck.getOrNull())
        if (res.isSuccess) {
            memoryArtists = null
            Result.success(true)
        } else {
            Result.failure(res.exceptionOrNull() ?: Exception("Failed to toggle featured status"))
        }
    }

    suspend fun deleteArtist(id: String, photoUrl: String? = null): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!apiClient.isValidUuid(id)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid artist ID. Please reload artists and try again."))
        }
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return@withContext Result.failure(authCheck.exceptionOrNull()!!)
        apiClient.deleteArtist(id, photoUrl, authCheck.getOrNull()).also {
            if (it.isSuccess) memoryArtists = null
        }
    }

    suspend fun reorderArtists(orderedArtistIds: List<String>): Result<Boolean> = withContext(Dispatchers.IO) {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return@withContext Result.failure(authCheck.exceptionOrNull()!!)
        for (i in orderedArtistIds.indices) {
            val id = orderedArtistIds[i]
            if (apiClient.isValidUuid(id)) {
                apiClient.updateArtist(id, mapOf("display_order" to i), authCheck.getOrNull())
            }
        }
        memoryArtists = null
        Result.success(true)
    }

    suspend fun uploadArtistImage(context: Context, imageUri: Uri, artistId: String? = null): Result<String> = withContext(Dispatchers.IO) {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return@withContext Result.failure(authCheck.exceptionOrNull()!!)
        val reservation = UploadRoundRobinRouter.reserveArtistSlot()
        val targetProject = reservation.targetProject
        try {
            val bytes = context.contentResolver.openInputStream(imageUri)?.use { it.readBytes() }
                ?: run {
                    val ex = Exception("Failed to read image data")
                    UploadRoundRobinRouter.reportFailure(reservation, ex)
                    return@withContext Result.failure(ex)
                }
            val targetFolder = if (!artistId.isNullOrBlank() && apiClient.isValidUuid(artistId)) artistId.trim() else java.util.UUID.randomUUID().toString()
            val fileName = "artists/$targetFolder/artist_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(8)}.jpg"
            val routingKey = artistId ?: targetFolder
            Log.i(TAG, "[ARTIST IMAGE UPLOAD] Uploading artist photo to ${targetProject.name} (Slot ${reservation.slotIndex}, Seq ${reservation.sequenceNumber})")
            val uploadRes = apiClient.uploadArtistPhoto(
                bytes = bytes,
                fileName = fileName,
                mimeType = "image/jpeg",
                firebaseIdToken = authCheck.getOrNull(),
                routingKey = routingKey,
                targetProject = targetProject
            )
            if (uploadRes.isSuccess) {
                UploadRoundRobinRouter.commitSuccess(reservation)
                Log.i(TAG, "[ARTIST IMAGE UPLOAD SUCCESS] URL=${uploadRes.getOrNull()} on ${targetProject.name}")
            } else {
                UploadRoundRobinRouter.reportFailure(reservation, uploadRes.exceptionOrNull())
            }
            uploadRes
        } catch (t: Throwable) {
            UploadRoundRobinRouter.reportFailure(reservation, t)
            Result.failure(t)
        }
    }

    suspend fun getAlbums(): List<OnlineAlbum> = withContext(Dispatchers.IO) {
        if (SupabaseConfig.isConfigured()) {
            val result = apiClient.fetchAlbums()
            if (result.isSuccess && result.getOrNull()?.isNotEmpty() == true) {
                return@withContext result.getOrNull()!!
            }
            // Dynamically derive albums from real published songs (coalesced with catalog cache)
            val songsRes = getAllPublishedSongs(limit = 300)
            if (songsRes.isSuccess) {
                val songs = songsRes.getOrNull() ?: emptyList()
                val albumMap = songs.groupBy { (it.album.ifBlank { "Single" }) to it.artist }
                return@withContext albumMap.map { (key, songList) ->
                    val (albumTitle, artistName) = key
                    OnlineAlbum(
                        id = "album-${albumTitle.hashCode()}-${artistName.hashCode()}",
                        title = albumTitle,
                        artistId = null,
                        artistName = artistName,
                        coverUrl = songList.firstOrNull { it.artworkUri != null }?.artworkUri,
                        releaseDate = null
                    )
                }
            }
        }
        emptyList()
    }

    suspend fun recordRecentlyPlayed(song: Song, positionMs: Long) = withContext(Dispatchers.IO) {
        if (song.isOnline && SupabaseConfig.isConfigured()) {
            apiClient.recordRecentlyPlayed(
                userId = "anonymous-guest-user",
                songId = song.id,
                positionMs = positionMs
            )
        }
    }

    suspend fun syncFavorite(song: Song, isFav: Boolean) = withContext(Dispatchers.IO) {
        if (song.isOnline && SupabaseConfig.isConfigured()) {
            apiClient.syncFavorite(
                userId = "anonymous-guest-user",
                songId = song.id,
                isFav = isFav
            )
        }
    }

    suspend fun fetchOnlineLyricsLrc(lrcUrl: String): String? = withContext(Dispatchers.IO) {
        apiClient.fetchUrlText(lrcUrl)
    }

    private suspend fun verifyAdminAccess(): Result<String> {
        val authResult = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (authResult.isFailure) {
            val ex = authResult.exceptionOrNull() ?: SecurityException("Admin access required")
            Log.e(TAG, "Blocked unauthorized admin operation: ${ex.message}")
            return Result.failure(ex)
        }
        return authResult
    }

    suspend fun testConnection(): Result<SupabaseConnectionStatus> {
        return apiClient.testConnection()
    }

    suspend fun uploadStorageFile(
        bucket: String,
        path: String,
        file: java.io.File,
        mimeType: String,
        routingKey: String? = null,
        targetProject: SupabaseMediaProject? = null
    ): Result<String> {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return Result.failure(authCheck.exceptionOrNull()!!)
        return apiClient.uploadStorageFile(bucket, path, file, mimeType, authCheck.getOrNull(), routingKey, targetProject)
    }

    suspend fun uploadStorageFile(
        bucket: String,
        path: String,
        bytes: ByteArray,
        mimeType: String,
        routingKey: String? = null,
        targetProject: SupabaseMediaProject? = null
    ): Result<String> {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return Result.failure(authCheck.exceptionOrNull()!!)
        return apiClient.uploadStorageFile(bucket, path, bytes, mimeType, authCheck.getOrNull(), routingKey, targetProject)
    }

    suspend fun deleteStorageFile(bucket: String, pathOrUrl: String): Result<Boolean> {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return Result.failure(authCheck.exceptionOrNull()!!)
        return apiClient.deleteStorageFile(bucket, pathOrUrl, authCheck.getOrNull())
    }

    suspend fun checkDuplicateSong(title: String, artist: String): Result<Boolean> {
        return apiClient.checkDuplicateSong(title, artist)
    }

    suspend fun insertSong(metadata: Map<String, Any?>): Result<String> {
        Log.i("GlassMusicBackend", "insertSong started (is_published=${metadata["is_published"]}, title=${metadata["title"]})")
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) {
            Log.e("GlassMusicBackend", "insertSong blocked: ${authCheck.exceptionOrNull()?.message}")
            return Result.failure(authCheck.exceptionOrNull()!!)
        }
        return apiClient.insertSong(metadata, authCheck.getOrNull()).also {
            if (it.isSuccess) {
                invalidateCatalogCache()
                Log.i("GlassMusicBackend", "insertSong succeeded: songId=${it.getOrNull()}")
            } else {
                Log.e("GlassMusicBackend", "insertSong failed: ${it.exceptionOrNull()?.message}")
            }
        }
    }

    suspend fun updateSong(songId: String, updates: Map<String, Any?>): Result<Boolean> {
        Log.i("GlassMusicBackend", "updateSong started (songId=$songId, fields=${updates.keys}, is_published=${updates["is_published"]})")
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) {
            Log.e("GlassMusicBackend", "updateSong blocked: ${authCheck.exceptionOrNull()?.message}")
            return Result.failure(authCheck.exceptionOrNull()!!)
        }
        return apiClient.updateSong(songId, updates, authCheck.getOrNull()).also {
            if (it.isSuccess) {
                invalidateCatalogCache()
                Log.i("GlassMusicBackend", "updateSong succeeded: songId=$songId")
            } else {
                Log.e("GlassMusicBackend", "updateSong failed: songId=$songId, error=${it.exceptionOrNull()?.message}")
            }
        }
    }

    suspend fun deleteSong(songId: String): Result<Boolean> {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return Result.failure(authCheck.exceptionOrNull()!!)
        return apiClient.deleteSong(songId, authCheck.getOrNull()).also {
            if (it.isSuccess) invalidateCatalogCache()
        }
    }

    suspend fun fetchAllAdminSongs(searchQuery: String? = null): Result<List<Song>> {
        if (!com.example.firebase.FirebaseManager.isAdmin()) {
            return fetchPublishedFallback(searchQuery)
        }
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) {
            return fetchPublishedFallback(searchQuery)
        }
        val token = authCheck.getOrNull()
        val res = apiClient.fetchAllAdminSongs(searchQuery, token)
        if (res.isSuccess) {
            return res
        }
        val fallback = fetchPublishedFallback(searchQuery)
        return if (fallback.isSuccess) fallback else res
    }

    private suspend fun fetchPublishedFallback(searchQuery: String?): Result<List<Song>> {
        val fallback = apiClient.fetchPublishedSongs(limit = 300)
        if (fallback.isSuccess && !searchQuery.isNullOrBlank()) {
            val q = searchQuery.trim()
            val filtered = (fallback.getOrNull() ?: emptyList()).filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.artist.contains(q, ignoreCase = true) ||
                    it.album.contains(q, ignoreCase = true) ||
                    it.genre.contains(q, ignoreCase = true)
            }
            return Result.success(filtered)
        }
        return fallback
    }

    // --- Song Requests ---

    private val songRequestsPrefs by lazy {
        context.getSharedPreferences("song_requests_store", Context.MODE_PRIVATE)
    }

    private fun getLocalCachedRequests(): List<SongRequest> {
        return try {
            val jsonStr = songRequestsPrefs.getString("cached_requests", "[]") ?: "[]"
            val array = org.json.JSONArray(jsonStr)
            val list = mutableListOf<SongRequest>()
            for (i in 0 until array.length()) {
                list.add(apiClient.parseSongRequestFromJson(array.getJSONObject(i)))
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveLocalCachedRequests(requests: List<SongRequest>) {
        try {
            val array = org.json.JSONArray()
            requests.forEach { r ->
                val obj = org.json.JSONObject().apply {
                    put("id", r.id)
                    put("song_name", r.songName)
                    put("artist_name", r.artistName)
                    put("message", r.message)
                    if (r.userId != null) put("user_id", r.userId)
                    if (r.userEmail != null) put("user_email", r.userEmail)
                    put("status", r.status)
                    put("created_at", r.createdAt)
                }
                array.put(obj)
            }
            songRequestsPrefs.edit().putString("cached_requests", array.toString()).apply()
        } catch (t: Throwable) {
            Log.w(TAG, "saveLocalCachedRequests error: ${t.message}")
        }
    }

    /**
     * Submits a new song request.
     * Open to all users (guest, signed-out, or signed-in).
     */
    suspend fun submitSongRequest(
        songName: String,
        artistName: String,
        message: String,
        userId: String?,
        userEmail: String?,
        songId: String? = null
    ): Result<SongRequest> = withContext(Dispatchers.IO) {
        val remoteResult = apiClient.submitSongRequest(songName, artistName, message, userId, userEmail, songId)
        if (remoteResult.isSuccess) {
            val req = remoteResult.getOrNull()!!
            // Also store locally for instant offline availability
            val current = getLocalCachedRequests().toMutableList()
            current.removeAll { it.id == req.id }
            current.add(0, req)
            saveLocalCachedRequests(current)
            return@withContext remoteResult
        } else {
            val ex = remoteResult.exceptionOrNull()
            Log.e(TAG, "Supabase request submission failed: ${ex?.message}")
            return@withContext remoteResult
        }
    }

    /**
     * Admin only: Fetches song requests.
     */
    suspend fun fetchSongRequests(
        filterStatus: String? = null,
        searchQuery: String? = null
    ): Result<List<SongRequest>> = withContext(Dispatchers.IO) {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return@withContext Result.failure(authCheck.exceptionOrNull()!!)

        val remoteRes = apiClient.fetchSongRequests(filterStatus, searchQuery, authCheck.getOrNull())
        val localList = getLocalCachedRequests()
        if (remoteRes.isSuccess) {
            val remoteList = remoteRes.getOrNull() ?: emptyList()
            // Merge remote with any unique local requests
            val combined = (remoteList + localList).distinctBy { it.id }
            val filtered = combined.filter { req ->
                val matchesStatus = filterStatus.isNullOrBlank() || filterStatus.equals("all", ignoreCase = true) || req.status.equals(filterStatus, ignoreCase = true)
                val matchesSearch = searchQuery.isNullOrBlank() || req.songName.contains(searchQuery, ignoreCase = true) || req.artistName.contains(searchQuery, ignoreCase = true) || (req.userEmail?.contains(searchQuery, ignoreCase = true) == true)
                matchesStatus && matchesSearch
            }
            return@withContext Result.success(filtered)
        } else {
            Log.w(TAG, "fetchSongRequests remote failure, fallback to local: ${remoteRes.exceptionOrNull()?.message}")
            val filtered = localList.filter { req ->
                val matchesStatus = filterStatus.isNullOrBlank() || filterStatus.equals("all", ignoreCase = true) || req.status.equals(filterStatus, ignoreCase = true)
                val matchesSearch = searchQuery.isNullOrBlank() || req.songName.contains(searchQuery, ignoreCase = true) || req.artistName.contains(searchQuery, ignoreCase = true) || (req.userEmail?.contains(searchQuery, ignoreCase = true) == true)
                matchesStatus && matchesSearch
            }
            return@withContext Result.success(filtered)
        }
    }

    /**
     * Admin only: Updates request status.
     */
    suspend fun updateSongRequestStatus(requestId: String, newStatus: String): Result<Boolean> = withContext(Dispatchers.IO) {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return@withContext Result.failure(authCheck.exceptionOrNull()!!)

        // Update local cache
        val local = getLocalCachedRequests().toMutableList()
        val idx = local.indexOfFirst { it.id == requestId }
        if (idx >= 0) {
            local[idx] = local[idx].copy(status = newStatus)
            saveLocalCachedRequests(local)
        }

        // Try remote update
        val remoteRes = apiClient.updateSongRequestStatus(requestId, newStatus, authCheck.getOrNull())
        if (remoteRes.isSuccess) {
            Result.success(true)
        } else {
            // Local update was saved
            Result.success(true)
        }
    }

    /**
     * Admin only: Deletes request.
     */
    suspend fun deleteSongRequest(requestId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return@withContext Result.failure(authCheck.exceptionOrNull()!!)

        // Delete from local cache
        val local = getLocalCachedRequests().toMutableList()
        local.removeAll { it.id == requestId }
        saveLocalCachedRequests(local)

        // Try remote delete
        val remoteRes = apiClient.deleteSongRequest(requestId, authCheck.getOrNull())
        if (remoteRes.isSuccess) {
            Result.success(true)
        } else {
            Result.success(true)
        }
    }
}
