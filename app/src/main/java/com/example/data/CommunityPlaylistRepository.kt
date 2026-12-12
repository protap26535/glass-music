package com.example.data

import android.content.Context
import android.util.Log
import com.example.firebase.FirebaseManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

class CommunityPlaylistRepository(
    private val context: Context,
    private val apiClient: SupabaseApiClient = SupabaseApiClient.sharedInstance,
    private val httpClient: OkHttpClient = apiClient.client
) {
    private val TAG = "CommunityPlaylistRepo"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    @Volatile private var preferredPlaylistsTable: String? = null
    @Volatile private var preferredPlaylistSongsTable: String? = null

    private fun orderedPlaylistsEndpoints(baseUrl: String, querySuffix: String): List<Pair<String, String>> {
        val primary = listOf(
            "playlists" to "$baseUrl/rest/v1/playlists$querySuffix",
            "public_playlists" to "$baseUrl/rest/v1/public_playlists$querySuffix"
        )
        val pref = preferredPlaylistsTable ?: return primary
        return primary.sortedByDescending { it.first == pref }
    }

    private fun orderedPlaylistSongsEndpoints(baseUrl: String, querySuffix: String): List<Pair<String, String>> {
        val primary = listOf(
            "playlist_songs" to "$baseUrl/rest/v1/playlist_songs$querySuffix",
            "public_playlist_songs" to "$baseUrl/rest/v1/public_playlist_songs$querySuffix"
        )
        val pref = preferredPlaylistSongsTable ?: return primary
        return primary.sortedByDescending { it.first == pref }
    }

    private fun buildRequest(url: String, method: String = "GET", body: String? = null): Request {
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        val builder = Request.Builder()
            .url(url)
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $anonKey")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("Prefer", "return=representation")

        val userUid = FirebaseManager.getCurrentUserUid()
        if (!userUid.isNullOrBlank()) {
            builder.header("X-Firebase-UID", userUid)
        }

        when (method.uppercase()) {
            "POST" -> builder.post((body ?: "{}").toRequestBody(jsonMediaType))
            "DELETE" -> builder.delete((body ?: "").toRequestBody(jsonMediaType))
            "PATCH" -> builder.patch((body ?: "{}").toRequestBody(jsonMediaType))
            else -> builder.get()
        }

        return builder.build()
    }

    /**
     * Fetches all public playlists created by users from Supabase.
     * Supports both 'playlists' and 'public_playlists' tables.
     */
    suspend fun fetchPublicPlaylists(): List<PublicPlaylist> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (baseUrl.isBlank()) return@withContext emptyList()

        val orderedTables = orderedPlaylistsEndpoints(baseUrl, "?is_public=eq.true&order=created_at.desc")
        val endpointsToTry = orderedTables + listOf("playlists" to "$baseUrl/rest/v1/playlists?order=created_at.desc")

        for ((tableName, endpoint) in endpointsToTry) {
            try {
                val request = buildRequest(endpoint)
                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        preferredPlaylistsTable = tableName
                        val body = response.body?.string() ?: "[]"
                        val jsonArray = JSONArray(body)
                        val playlists = mutableListOf<PublicPlaylist>()

                        for (i in 0 until jsonArray.length()) {
                            val obj = jsonArray.getJSONObject(i)
                            val id = obj.optString("id", "")
                            if (id.isBlank()) continue

                            val ownerUid = when {
                                obj.has("owner_uid") && !obj.isNull("owner_uid") -> obj.optString("owner_uid")
                                obj.has("owner_id") && !obj.isNull("owner_id") -> obj.optString("owner_id")
                                obj.has("user_id") && !obj.isNull("user_id") -> obj.optString("user_id")
                                else -> "anonymous"
                            }

                            val ownerName = when {
                                obj.has("owner_name") && !obj.isNull("owner_name") -> obj.optString("owner_name")
                                obj.has("user_name") && !obj.isNull("user_name") -> obj.optString("user_name")
                                obj.has("created_by") && !obj.isNull("created_by") -> obj.optString("created_by")
                                else -> "Community Member"
                            }

                            val name = when {
                                obj.has("name") && !obj.isNull("name") -> obj.optString("name")
                                obj.has("title") && !obj.isNull("title") -> obj.optString("title")
                                else -> "Untitled Playlist"
                            }

                            val description = if (obj.has("description") && !obj.isNull("description")) obj.optString("description") else null
                            val rawCoverUrl = when {
                                obj.has("cover_url") && !obj.isNull("cover_url") -> obj.optString("cover_url")
                                obj.has("cover_path") && !obj.isNull("cover_path") -> obj.optString("cover_path")
                                else -> null
                            }?.trim()
                            val coverUrl = if (!rawCoverUrl.isNullOrBlank() && !rawCoverUrl.equals("null", ignoreCase = true)) {
                                if (!rawCoverUrl.startsWith("http://") && !rawCoverUrl.startsWith("https://")) {
                                    val clean = rawCoverUrl.trimStart('/').removePrefix("covers/")
                                    SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_3, "covers", clean)
                                } else rawCoverUrl
                            } else null
                            val isPublic = obj.optBoolean("is_public", true)
                            val songCount = obj.optInt("song_count", 0)
                            val createdAt = obj.optString("created_at")
                            val updatedAt = obj.optString("updated_at")

                            playlists.add(
                                PublicPlaylist(
                                    id = id,
                                    ownerUid = ownerUid,
                                    ownerName = ownerName,
                                    name = name,
                                    description = description,
                                    coverUrl = coverUrl,
                                    isPublic = isPublic,
                                    songCount = songCount,
                                    createdAt = createdAt,
                                    updatedAt = updatedAt
                                )
                            )
                        }
                        if (playlists.isNotEmpty() || response.code == 200) {
                            return@withContext playlists
                        }
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Failed query on $endpoint: ${e.message}")
            }
        }

        emptyList()
    }

    /**
     * Fetches all songs belonging to a specific public playlist.
     * Safely matches song references to cloud library songs.
     */
    suspend fun fetchPlaylistSongs(
        playlistId: String,
        knownSongs: List<Song> = emptyList()
    ): List<Song> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (baseUrl.isBlank() || playlistId.isBlank()) return@withContext emptyList()

        val songEndpoints = orderedPlaylistSongsEndpoints(baseUrl, "?playlist_id=eq.$playlistId&order=position.asc") +
            listOf("playlist_songs" to "$baseUrl/rest/v1/playlist_songs?playlist_id=eq.$playlistId")

        var songIds = listOf<String>()

        for ((tableName, endpoint) in songEndpoints) {
            try {
                val request = buildRequest(endpoint)
                httpClient.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful) {
                        preferredPlaylistSongsTable = tableName
                        val body = resp.body?.string() ?: "[]"
                        val jsonArray = JSONArray(body)
                        val ids = mutableListOf<String>()

                        for (i in 0 until jsonArray.length()) {
                            val obj = jsonArray.getJSONObject(i)
                            val songId = obj.optString("song_id", "")
                            if (songId.isNotBlank()) {
                                ids.add(songId)
                            }
                        }

                        if (ids.isNotEmpty() || jsonArray.length() == 0) {
                            songIds = ids
                            break
                        }
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Error fetching song ids from $endpoint: ${e.message}")
            }
        }

        if (songIds.isEmpty()) return@withContext emptyList()

        try {
            // Try already-loaded songs first to skip a redundant 300-row network round-trip
            if (knownSongs.isNotEmpty()) {
                val knownById = HashMap<String, Song>(knownSongs.size * 2)
                for (s in knownSongs) {
                    if (s.id.isNotBlank()) knownById[s.id] = s
                    if (s.path.isNotBlank()) knownById[s.path] = s
                }
                val quickResolved = songIds.mapNotNull { knownById[it] }
                if (quickResolved.size == songIds.size) {
                    return@withContext quickResolved
                }
            }

            // Fetch published cloud songs to resolve complete metadata and audio URLs
            val allPublishedRes = apiClient.fetchPublishedSongs(limit = 300)
            val allSongs = allPublishedRes.getOrDefault(emptyList())
            val songMap = HashMap<String, Song>(allSongs.size * 2)
            for (s in allSongs) {
                if (s.id.isNotBlank()) songMap[s.id] = s
                if (s.path.isNotBlank()) songMap[s.path] = s
            }

            // Gracefully map existing song references; deleted or missing songs are safely omitted without crashing
            songIds.mapNotNull { id -> songMap[id] }
        } catch (e: Throwable) {
            Log.e(TAG, "Error resolving songs for playlist $playlistId: ${e.message}", e)
            emptyList()
        }
    }

    /**
     * Creates a new public playlist in Supabase without uploading audio files.
     * Stores playlist metadata and referenced song IDs.
     */
    suspend fun createPublicPlaylist(
        name: String,
        description: String?,
        coverUrl: String?,
        isPublic: Boolean = true,
        songs: List<Song>
    ): Result<PublicPlaylist> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (baseUrl.isBlank()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        val currentUser = FirebaseManager.currentUser.value
        if (currentUser == null) {
            return@withContext Result.failure(Exception("Please sign in to publish a community playlist."))
        }

        val ownerUid = currentUser.uid
        val ownerName = currentUser.displayName ?: currentUser.email?.substringBefore("@") ?: "Community Member"
        val generatedId = UUID.randomUUID().toString()

        val playlistEndpoints = orderedPlaylistsEndpoints(baseUrl, "")

        var createdPlaylistId = generatedId
        var creationSuccess = false

        for ((tableName, endpoint) in playlistEndpoints) {
            try {
                val playlistJson = JSONObject().apply {
                    put("id", generatedId)
                    put("name", name.trim())
                    if (!description.isNullOrBlank()) put("description", description.trim())
                    if (!coverUrl.isNullOrBlank()) put("cover_url", coverUrl.trim())
                    put("owner_uid", ownerUid)
                    put("owner_name", ownerName)
                    put("is_public", isPublic)
                    put("song_count", songs.size)
                }

                val request = buildRequest(endpoint, "POST", playlistJson.toString())
                httpClient.newCall(request).execute().use { response ->
                    val respBody = response.body?.string() ?: ""

                    if (response.isSuccessful) {
                        preferredPlaylistsTable = tableName
                        creationSuccess = true
                        try {
                            if (respBody.startsWith("[")) {
                                val arr = JSONArray(respBody)
                                if (arr.length() > 0) {
                                    createdPlaylistId = arr.getJSONObject(0).optString("id", generatedId)
                                }
                            } else if (respBody.startsWith("{")) {
                                createdPlaylistId = JSONObject(respBody).optString("id", generatedId)
                            }
                        } catch (_: Throwable) {}
                    } else if (response.code != 404) {
                        Log.w(TAG, "POST $endpoint failed (${response.code}): $respBody")
                    }
                }
                if (creationSuccess) break
            } catch (e: Throwable) {
                Log.w(TAG, "Error posting to $endpoint: ${e.message}")
            }
        }

        if (!creationSuccess) {
            return@withContext Result.failure(Exception("Failed to save playlist metadata to Supabase."))
        }

        // Insert song references into playlist_songs
        if (songs.isNotEmpty()) {
            val songEndpoints = orderedPlaylistSongsEndpoints(baseUrl, "")

            val songItemsArray = JSONArray()
            var validPos = 0
            songs.forEach { song ->
                val songRefId = song.id.trim()
                if (songRefId.isNotBlank() && (songRefId.length == 36 || songRefId.contains("-"))) {
                    val itemObj = JSONObject().apply {
                        put("playlist_id", createdPlaylistId)
                        put("song_id", songRefId)
                        put("position", validPos++)
                    }
                    songItemsArray.put(itemObj)
                }
            }

            for ((tableName, sEndpoint) in songEndpoints) {
                try {
                    val songsRequest = buildRequest(sEndpoint, "POST", songItemsArray.toString())
                    val inserted = httpClient.newCall(songsRequest).execute().use { songsResponse ->
                        songsResponse.isSuccessful
                    }
                    if (inserted) {
                        preferredPlaylistSongsTable = tableName
                        break
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Error inserting songs into $sEndpoint: ${e.message}")
                }
            }
        }

        val createdPlaylist = PublicPlaylist(
            id = createdPlaylistId,
            ownerUid = ownerUid,
            ownerName = ownerName,
            name = name.trim(),
            description = description?.trim(),
            coverUrl = coverUrl?.trim(),
            isPublic = isPublic,
            songCount = songs.size,
            songs = songs
        )

        FirebaseManager.logPlaylistCreate(name, isPublic)
        Result.success(createdPlaylist)
    }

    /**
     * Updates an existing public playlist metadata and song list.
     */
    suspend fun updatePublicPlaylist(
        playlistId: String,
        name: String,
        description: String?,
        coverUrl: String?,
        songs: List<Song>
    ): Result<PublicPlaylist> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (baseUrl.isBlank() || playlistId.isBlank()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        val currentUser = FirebaseManager.currentUser.value
        if (currentUser == null) {
            return@withContext Result.failure(Exception("Please sign in to update this playlist."))
        }

        try {
            val updateJson = JSONObject().apply {
                put("name", name.trim())
                put("description", description?.trim() ?: JSONObject.NULL)
                put("cover_url", coverUrl?.trim() ?: JSONObject.NULL)
                put("song_count", songs.size)
            }

            val patchEndpoints = orderedPlaylistsEndpoints(baseUrl, "?id=eq.$playlistId")

            for ((tableName, endpoint) in patchEndpoints) {
                val ok = httpClient.newCall(buildRequest(endpoint, "PATCH", updateJson.toString())).execute().use { it.isSuccessful }
                if (ok) {
                    preferredPlaylistsTable = tableName
                    break
                }
            }

            // Remove existing song references and re-insert updated list
            val deleteEndpoints = orderedPlaylistSongsEndpoints(baseUrl, "?playlist_id=eq.$playlistId")
            for ((tableName, dEndpoint) in deleteEndpoints) {
                val deleted = httpClient.newCall(buildRequest(dEndpoint, "DELETE")).execute().use { it.isSuccessful }
                if (deleted) {
                    preferredPlaylistSongsTable = tableName
                    break
                }
            }

            if (songs.isNotEmpty()) {
                val songItemsArray = JSONArray()
                var validPos = 0
                songs.forEach { song ->
                    val songRefId = song.id.trim()
                    if (songRefId.isNotBlank() && (songRefId.length == 36 || songRefId.contains("-"))) {
                        val itemObj = JSONObject().apply {
                            put("playlist_id", playlistId)
                            put("song_id", songRefId)
                            put("position", validPos++)
                        }
                        songItemsArray.put(itemObj)
                    }
                }

                val insertEndpoints = orderedPlaylistSongsEndpoints(baseUrl, "")
                for ((tableName, iEndpoint) in insertEndpoints) {
                    val inserted = httpClient.newCall(buildRequest(iEndpoint, "POST", songItemsArray.toString())).execute().use { it.isSuccessful }
                    if (inserted) {
                        preferredPlaylistSongsTable = tableName
                        break
                    }
                }
            }

            val updated = PublicPlaylist(
                id = playlistId,
                ownerUid = currentUser.uid,
                ownerName = currentUser.displayName ?: currentUser.email?.substringBefore("@") ?: "Community Member",
                name = name.trim(),
                description = description?.trim(),
                coverUrl = coverUrl?.trim(),
                isPublic = true,
                songCount = songs.size,
                songs = songs
            )
            Result.success(updated)
        } catch (e: Throwable) {
            Log.e(TAG, "Error updating playlist $playlistId: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Deletes a playlist owned by the current user from Supabase.
     */
    suspend fun deletePublicPlaylist(playlistId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (baseUrl.isBlank() || playlistId.isBlank()) {
            return@withContext Result.failure(Exception("Invalid request."))
        }

        try {
            // First delete associated songs
            val songsEndpoints = orderedPlaylistSongsEndpoints(baseUrl, "?playlist_id=eq.$playlistId")
            for ((tableName, sEndpoint) in songsEndpoints) {
                val ok = httpClient.newCall(buildRequest(sEndpoint, "DELETE")).execute().use { it.isSuccessful }
                if (ok) {
                    preferredPlaylistSongsTable = tableName
                    break
                }
            }

            // Delete playlist
            val playlistEndpoints = orderedPlaylistsEndpoints(baseUrl, "?id=eq.$playlistId")
            var deleted = false
            for ((tableName, pEndpoint) in playlistEndpoints) {
                val ok = httpClient.newCall(buildRequest(pEndpoint, "DELETE")).execute().use { it.isSuccessful }
                if (ok) {
                    preferredPlaylistsTable = tableName
                    deleted = true
                    break
                }
            }

            if (deleted) {
                Result.success(Unit)
            } else {
                Result.failure(Exception("Failed to delete playlist from server"))
            }
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /**
     * Sync user favorite to Supabase cloud favorites table.
     */
    suspend fun syncCloudFavorite(song: Song, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val user = FirebaseManager.currentUser.value ?: return@withContext
        if (baseUrl.isBlank()) return@withContext

        try {
            val endpoint = "$baseUrl/rest/v1/user_favorites"
            if (isFavorite) {
                val json = JSONObject().apply {
                    put("user_uid", user.uid)
                    put("song_id", if (song.id.isNotBlank()) song.id else song.path)
                }
                httpClient.newCall(buildRequest(endpoint, "POST", json.toString())).execute().close()
            } else {
                val songRefId = if (song.id.isNotBlank()) song.id else song.path
                val deleteEndpoint = "$baseUrl/rest/v1/user_favorites?user_uid=eq.${user.uid}&song_id=eq.$songRefId"
                httpClient.newCall(buildRequest(deleteEndpoint, "DELETE")).execute().close()
            }
        } catch (_: Throwable) {}
    }

    /**
     * Uploads a custom playlist cover image to Supabase Storage ('covers' bucket)
     * distributed across media storage projects and returns the resulting public URL.
     */
    suspend fun uploadPlaylistCover(
        bytes: ByteArray,
        fileName: String,
        mimeType: String = "image/jpeg",
        routingKey: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanName = fileName.substringAfterLast("/").trim()
        val storagePath = "playlists/cover_${System.currentTimeMillis()}_$cleanName"
        val reservation = UploadRoundRobinRouter.reserveCoverSlot()
        val targetProject = reservation.targetProject
        val baseUrl = targetProject.baseUrl.trimEnd('/')
        val publishableKey = targetProject.publishableKey

        if (baseUrl.isBlank() || publishableKey.isBlank()) {
            UploadRoundRobinRouter.reportFailure(reservation, Exception("Supabase Storage is not configured."))
            return@withContext Result.failure(Exception("Supabase Storage is not configured."))
        }

        // Authenticate request: Ensure only authorized signed-in users can upload community playlist covers
        val idToken = FirebaseManager.getCurrentUserIdToken()
        if (idToken.isNullOrBlank()) {
            val unauthErr = "Authentication required: Please sign in before uploading a playlist cover."
            Log.w(TAG, "[COMMUNITY_PLAYLIST] [COVER UPLOAD BLOCKED] $unauthErr (Project: ${targetProject.name}, Bucket: covers, Path: $storagePath)")
            UploadRoundRobinRouter.reportFailure(reservation, SecurityException(unauthErr))
            return@withContext Result.failure(SecurityException(unauthErr))
        }

        try {
            val uploadUrl = "$baseUrl/storage/v1/object/covers/$storagePath"
            val requestBody = bytes.toRequestBody(mimeType.toMediaType())
            val requestBuilder = Request.Builder()
                .url(uploadUrl)
                .header("apikey", publishableKey)
                .header("Authorization", "Bearer $publishableKey")
                .header("Content-Type", mimeType)
                .header("x-upsert", "true")
                .header("X-Firebase-Auth", idToken)

            val currentUserUid = FirebaseManager.getCurrentUserUid()
            if (!currentUserUid.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-UID", currentUserUid)
            }

            Log.d(
                TAG,
                "[COMMUNITY_PLAYLIST] [COVER UPLOAD START] Project: ${targetProject.name} (ID: ${targetProject.id}, Host: ${targetProject.baseUrl}), Bucket: covers, Path: $storagePath, Slot: ${reservation.slotIndex}, Seq: ${reservation.sequenceNumber}"
            )

            val request = requestBuilder.post(requestBody).build()
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val publicUrl = SupabaseStorageRouter.buildPublicUrl(targetProject, "covers", storagePath)
                    UploadRoundRobinRouter.commitSuccess(reservation)
                    Log.i(
                        TAG,
                        "[COMMUNITY_PLAYLIST] [COVER UPLOAD SUCCESS] Project: ${targetProject.name}, Bucket: covers, Path: $storagePath, Public URL: $publicUrl"
                    )
                    Result.success(publicUrl)
                } else {
                    val errBody = response.body?.string() ?: ""
                    Log.w(
                        TAG,
                        "[COMMUNITY_PLAYLIST] [COVER UPLOAD FAILED] HTTP ${response.code} on Project: ${targetProject.name} (${targetProject.baseUrl}), Bucket: covers, Path: $storagePath: $errBody"
                    )
                    UploadRoundRobinRouter.reportFailure(reservation, Exception("HTTP ${response.code}: $errBody"))
                    val detailedErr = if (errBody.contains("row-level security", ignoreCase = true) || errBody.contains("violates", ignoreCase = true) || response.code == 403) {
                        "Storage RLS policy error on ${targetProject.name}: Upload rejected by Row-Level Security for 'covers' bucket (path: $storagePath)."
                    } else {
                        "Upload failed on ${targetProject.name} (HTTP ${response.code}): $errBody"
                    }
                    Result.failure(Exception(detailedErr))
                }
            }
        } catch (t: Throwable) {
            UploadRoundRobinRouter.reportFailure(reservation, t)
            Log.e(
                TAG,
                "[COMMUNITY_PLAYLIST] [COVER UPLOAD EXCEPTION] Project: ${targetProject.name} (${targetProject.baseUrl}), Bucket: covers, Path: $storagePath: ${t.message}",
                t
            )
            Result.failure(t)
        }
    }

    /**
     * Generates a shareable URL string for sharing songs or playlists.
     */
    fun generateShareLink(type: String, id: String, title: String): String {
        if (type == "song") {
            return com.example.util.SongShareUtil.getShareableSongUrlForId(id)
        }
        return "remixglass://$type/$id"
    }
}
