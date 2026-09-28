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
import java.util.concurrent.TimeUnit

class CommunityPlaylistRepository(
    private val context: Context,
    private val apiClient: SupabaseApiClient = SupabaseApiClient()
) {
    private val TAG = "CommunityPlaylistRepo"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun buildRequest(url: String, method: String = "GET", body: String? = null): Request {
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        val builder = Request.Builder()
            .url(url)
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $anonKey")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("Prefer", "return=representation")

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
     */
    suspend fun fetchPublicPlaylists(): List<PublicPlaylist> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (baseUrl.isBlank()) return@withContext emptyList()

        val endpoint = "$baseUrl/rest/v1/playlists?is_public=eq.true&order=created_at.desc"
        try {
            val request = buildRequest(endpoint)
            val response = httpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                val errBody = response.body?.string() ?: ""
                Log.w(TAG, "Failed to fetch public playlists: HTTP ${response.code} - $errBody")
                return@withContext emptyList()
            }

            val body = response.body?.string() ?: "[]"
            val jsonArray = JSONArray(body)
            val playlists = mutableListOf<PublicPlaylist>()

            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val id = obj.optString("id")
                val ownerUid = obj.optString("owner_uid", "anonymous")
                val ownerName = obj.optString("owner_name", "Community Member")
                val name = obj.optString("name", "Untitled Playlist")
                val description = if (obj.has("description") && !obj.isNull("description")) obj.optString("description") else null
                val coverUrl = if (obj.has("cover_url") && !obj.isNull("cover_url")) obj.optString("cover_url") else null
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
            playlists
        } catch (e: Throwable) {
            Log.e(TAG, "Error fetching public playlists: ${e.message}", e)
            emptyList()
        }
    }

    /**
     * Fetches all songs belonging to a specific public playlist.
     */
    suspend fun fetchPlaylistSongs(playlistId: String): List<Song> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (baseUrl.isBlank() || playlistId.isBlank()) return@withContext emptyList()

        // Fetch playlist songs joined or referencing song_id
        val endpoint = "$baseUrl/rest/v1/playlist_songs?playlist_id=eq.$playlistId&order=position.asc"
        try {
            val request = buildRequest(endpoint)
            val response = httpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                return@withContext emptyList()
            }

            val body = response.body?.string() ?: "[]"
            val jsonArray = JSONArray(body)
            val songIds = mutableListOf<String>()

            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val songId = obj.optString("song_id")
                if (songId.isNotBlank()) {
                    songIds.add(songId)
                }
            }

            if (songIds.isEmpty()) return@withContext emptyList()

            // Fetch actual song records from Supabase songs table
            val allSongs = apiClient.fetchPublishedSongs().getOrDefault(emptyList())
            val songMap = allSongs.associateBy { it.id }

            songIds.mapNotNull { id -> songMap[id] }
        } catch (e: Throwable) {
            Log.e(TAG, "Error fetching songs for playlist $playlistId: ${e.message}", e)
            emptyList()
        }
    }

    /**
     * Creates a new public playlist in Supabase.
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
        val ownerUid = currentUser?.uid ?: "anonymous_${System.currentTimeMillis()}"
        val ownerName = currentUser?.displayName ?: "Glass Music User"

        val endpoint = "$baseUrl/rest/v1/playlists"
        try {
            val playlistJson = JSONObject().apply {
                put("name", name)
                if (description != null) put("description", description)
                if (coverUrl != null) put("cover_url", coverUrl)
                put("owner_uid", ownerUid)
                put("owner_name", ownerName)
                put("is_public", isPublic)
                put("song_count", songs.size)
            }

            val request = buildRequest(endpoint, "POST", playlistJson.toString())
            val response = httpClient.newCall(request).execute()
            val respBody = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                return@withContext Result.failure(Exception("Failed to create playlist: HTTP ${response.code} - $respBody"))
            }

            val createdArray = JSONArray(respBody)
            val createdObj = createdArray.getJSONObject(0)
            val playlistId = createdObj.getString("id")

            // Insert songs into playlist_songs
            if (songs.isNotEmpty()) {
                val songsEndpoint = "$baseUrl/rest/v1/playlist_songs"
                val songItemsArray = JSONArray()
                songs.forEachIndexed { index, song ->
                    val itemObj = JSONObject().apply {
                        put("playlist_id", playlistId)
                        put("song_id", song.id)
                        put("position", index)
                    }
                    songItemsArray.put(itemObj)
                }

                val songsRequest = buildRequest(songsEndpoint, "POST", songItemsArray.toString())
                httpClient.newCall(songsRequest).execute()
            }

            val createdPlaylist = PublicPlaylist(
                id = playlistId,
                ownerUid = ownerUid,
                ownerName = ownerName,
                name = name,
                description = description,
                coverUrl = coverUrl,
                isPublic = isPublic,
                songCount = songs.size,
                songs = songs
            )

            FirebaseManager.logPlaylistCreate(name, isPublic)
            Result.success(createdPlaylist)
        } catch (e: Throwable) {
            Log.e(TAG, "Error creating public playlist: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Deletes a playlist owned by the current user.
     */
    suspend fun deletePublicPlaylist(playlistId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (baseUrl.isBlank() || playlistId.isBlank()) {
            return@withContext Result.failure(Exception("Invalid request."))
        }

        try {
            // First delete associated songs
            val songsEndpoint = "$baseUrl/rest/v1/playlist_songs?playlist_id=eq.$playlistId"
            httpClient.newCall(buildRequest(songsEndpoint, "DELETE")).execute()

            // Delete playlist
            val playlistEndpoint = "$baseUrl/rest/v1/playlists?id=eq.$playlistId"
            val response = httpClient.newCall(buildRequest(playlistEndpoint, "DELETE")).execute()

            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(Exception("HTTP ${response.code}: Failed to delete playlist"))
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
                    put("song_id", song.id)
                }
                httpClient.newCall(buildRequest(endpoint, "POST", json.toString())).execute()
            } else {
                val deleteEndpoint = "$baseUrl/rest/v1/user_favorites?user_uid=eq.${user.uid}&song_id=eq.${song.id}"
                httpClient.newCall(buildRequest(deleteEndpoint, "DELETE")).execute()
            }
        } catch (_: Throwable) {}
    }

    /**
     * Generates a deep link string for sharing songs or playlists.
     */
    fun generateShareLink(type: String, id: String, title: String): String {
        return "remixglass://$type/$id"
    }
}
