package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

class OnlineMusicRepository(
    private val context: Context,
    private val apiClient: SupabaseApiClient = SupabaseApiClient()
) {
    private val TAG = "OnlineMusicRepository"
    val recommender by lazy { OnlineSongRecommender(context) }
    private val songCachePrefs by lazy {
        context.getSharedPreferences("online_song_cache_store", Context.MODE_PRIVATE)
    }

    private fun saveCachedPublishedSongs(songs: List<Song>) {
        if (songs.isEmpty()) return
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
                array.put(obj)
            }
            songCachePrefs.edit().putString("cached_published_songs", array.toString()).apply()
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
                        artistId = obj.optString("artistId").ifBlank { null }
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

    suspend fun getAllPublishedSongs(limit: Int = 300): Result<List<Song>> = withContext(Dispatchers.IO) {
        if (SupabaseConfig.isConfigured()) {
            val result = apiClient.fetchPublishedSongs(limit = limit)
            val count = result.getOrNull()?.size ?: -1
            Log.d("ONLINE_ROOT", "[ONLINE_ROOT] REPOSITORY_RESULT=$count")
            if (result.isSuccess) {
                val songs = result.getOrNull() ?: emptyList()
                if (songs.isNotEmpty()) {
                    saveCachedPublishedSongs(songs)
                }
                return@withContext Result.success(songs)
            }
            return@withContext result
        }
        val cached = getCachedPublishedSongs()
        Log.d("ONLINE_ROOT", "[ONLINE_ROOT] REPOSITORY_RESULT=${cached.size} (cached fallback)")
        Result.success(cached)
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
        if (SupabaseConfig.isConfigured()) {
            val result = apiClient.fetchFeaturedArtists()
            if (result.isSuccess && result.getOrNull()?.isNotEmpty() == true) {
                return@withContext result.getOrNull()!!
            }
            // Fallback to getArtists()
            return@withContext getArtists()
        }
        emptyList()
    }

    suspend fun getArtists(): List<OnlineArtist> = withContext(Dispatchers.IO) {
        if (SupabaseConfig.isConfigured()) {
            val result = apiClient.fetchArtists()
            if (result.isSuccess) {
                return@withContext result.getOrNull() ?: emptyList()
            }
        }
        emptyList()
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
        apiClient.createArtist(name, photoUrl, isFeatured, displayOrder, bio, authCheck.getOrNull())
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
        apiClient.updateArtist(id, updates, authCheck.getOrNull())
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
        if (res.isSuccess) Result.success(true) else Result.failure(res.exceptionOrNull() ?: Exception("Failed to toggle featured status"))
    }

    suspend fun deleteArtist(id: String, photoUrl: String? = null): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!apiClient.isValidUuid(id)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid artist ID. Please reload artists and try again."))
        }
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return@withContext Result.failure(authCheck.exceptionOrNull()!!)
        apiClient.deleteArtist(id, photoUrl, authCheck.getOrNull())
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
        Result.success(true)
    }

    suspend fun uploadArtistImage(context: Context, imageUri: Uri, artistId: String? = null): Result<String> = withContext(Dispatchers.IO) {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return@withContext Result.failure(authCheck.exceptionOrNull()!!)
        try {
            val bytes = context.contentResolver.openInputStream(imageUri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(Exception("Failed to read image data"))
            val targetFolder = if (!artistId.isNullOrBlank() && apiClient.isValidUuid(artistId)) artistId.trim() else java.util.UUID.randomUUID().toString()
            val fileName = "artists/$targetFolder/artist_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(8)}.jpg"
            apiClient.uploadArtistPhoto(bytes, fileName, "image/jpeg", authCheck.getOrNull())
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun getAlbums(): List<OnlineAlbum> = withContext(Dispatchers.IO) {
        if (SupabaseConfig.isConfigured()) {
            val result = apiClient.fetchAlbums()
            if (result.isSuccess && result.getOrNull()?.isNotEmpty() == true) {
                return@withContext result.getOrNull()!!
            }
            // Dynamically derive albums from real published songs
            val songsRes = apiClient.fetchPublishedSongs(limit = 300)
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
        mimeType: String
    ): Result<String> {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return Result.failure(authCheck.exceptionOrNull()!!)
        return apiClient.uploadStorageFile(bucket, path, file, mimeType, authCheck.getOrNull())
    }

    suspend fun uploadStorageFile(
        bucket: String,
        path: String,
        bytes: ByteArray,
        mimeType: String
    ): Result<String> {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return Result.failure(authCheck.exceptionOrNull()!!)
        return apiClient.uploadStorageFile(bucket, path, bytes, mimeType, authCheck.getOrNull())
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
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return Result.failure(authCheck.exceptionOrNull()!!)
        return apiClient.insertSong(metadata, authCheck.getOrNull())
    }

    suspend fun updateSong(songId: String, updates: Map<String, Any?>): Result<Boolean> {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return Result.failure(authCheck.exceptionOrNull()!!)
        return apiClient.updateSong(songId, updates, authCheck.getOrNull())
    }

    suspend fun deleteSong(songId: String): Result<Boolean> {
        val authCheck = verifyAdminAccess()
        if (authCheck.isFailure) return Result.failure(authCheck.exceptionOrNull()!!)
        return apiClient.deleteSong(songId, authCheck.getOrNull())
    }

    suspend fun fetchAllAdminSongs(searchQuery: String? = null): Result<List<Song>> {
        val authCheck = verifyAdminAccess()
        val token = authCheck.getOrNull()
        val res = apiClient.fetchAllAdminSongs(searchQuery, token)
        if (res.isSuccess) {
            return res
        }
        val fallback = apiClient.fetchPublishedSongs(limit = 300)
        return if (fallback.isSuccess) fallback else res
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
        userEmail: String?
    ): Result<SongRequest> = withContext(Dispatchers.IO) {
        val remoteResult = apiClient.submitSongRequest(songName, artistName, message, userId, userEmail)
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
            Log.w(TAG, "Supabase request submission failed (${ex?.message}), caching locally...")
            // If table hasn't been created yet or offline, save locally
            val nowStr = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date())
            val localReq = SongRequest(
                id = java.util.UUID.randomUUID().toString(),
                songName = songName.trim(),
                artistName = artistName.trim(),
                message = message.trim(),
                userId = userId,
                userEmail = userEmail,
                status = "pending",
                createdAt = nowStr
            )
            val current = getLocalCachedRequests().toMutableList()
            current.add(0, localReq)
            saveLocalCachedRequests(current)
            return@withContext Result.success(localReq)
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
