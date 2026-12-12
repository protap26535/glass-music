package com.example.data

import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

class SupabaseApiClient(
    private val httpClient: OkHttpClient = sharedHttpClient
) {
    internal val client: OkHttpClient get() = httpClient
    private val TAG = "SupabaseApiClient"

    companion object {
        val sharedHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectionPool(okhttp3.ConnectionPool(8, 5, TimeUnit.MINUTES))
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }

        val sharedInstance: SupabaseApiClient by lazy {
            SupabaseApiClient(sharedHttpClient)
        }
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun isValidUuid(str: String?): Boolean {
        if (str.isNullOrBlank()) return false
        val trimmed = str.trim()
        if (trimmed.length != 36) return false
        return try {
            java.util.UUID.fromString(trimmed)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun buildRequest(url: String, method: String = "GET", body: String? = null): Request {
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        val builder = Request.Builder()
            .url(url)
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $anonKey")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")

        when (method.uppercase()) {
            "POST" -> builder.post((body ?: "{}").toRequestBody(jsonMediaType))
            "DELETE" -> builder.delete((body ?: "").toRequestBody(jsonMediaType))
            "PATCH" -> builder.patch((body ?: "{}").toRequestBody(jsonMediaType))
            else -> builder.get()
        }

        return builder.build()
    }

    fun parseSongFromJson(obj: JSONObject): Song {
        val id = obj.optString("id")
        val title = obj.optString("title", "Untitled Track")
        val genreVal = obj.optString("genre", "Acoustic")

        val rawCoverUrl = if (obj.has("cover_url") && !obj.isNull("cover_url")) {
            val s = obj.optString("cover_url").trim()
            if (s.isNotBlank() && !s.equals("null", ignoreCase = true)) s else null
        } else if (obj.has("artwork_url") && !obj.isNull("artwork_url")) {
            val s = obj.optString("artwork_url").trim()
            if (s.isNotBlank() && !s.equals("null", ignoreCase = true)) s else null
        } else null

        val rawAudioUrl = if (obj.has("audio_url") && !obj.isNull("audio_url")) {
            val s = obj.optString("audio_url").trim()
            if (s.isNotBlank() && !s.equals("null", ignoreCase = true)) s else null
        } else if (obj.has("storage_url") && !obj.isNull("storage_url")) {
            val s = obj.optString("storage_url").trim()
            if (s.isNotBlank() && !s.equals("null", ignoreCase = true)) s else null
        } else null

        val r2Key = if (obj.has("r2_object_key") && !obj.isNull("r2_object_key")) {
            val s = obj.optString("r2_object_key").trim()
            if (s.isNotBlank() && !s.equals("null", ignoreCase = true)) s else null
        } else null

        val durationMs = if (obj.has("duration_ms") && !obj.isNull("duration_ms")) {
            obj.optLong("duration_ms", 180000L)
        } else if (obj.has("duration") && !obj.isNull("duration")) {
            val d = obj.optLong("duration", 180L)
            if (d < 10000) d * 1000L else d
        } else {
            180000L
        }

        val rawLyricsUrl = if (obj.has("lyrics_url") && !obj.isNull("lyrics_url")) {
            val s = obj.optString("lyrics_url").trim()
            if (s.isNotBlank() && !s.equals("null", ignoreCase = true)) s else null
        } else null

        val rawLyricsLrcUrl = if (obj.has("lyrics_lrc_url") && !obj.isNull("lyrics_lrc_url")) {
            val s = obj.optString("lyrics_lrc_url").trim()
            if (s.isNotBlank() && !s.equals("null", ignoreCase = true)) s else rawLyricsUrl
        } else rawLyricsUrl

        val isFeatured = obj.optBoolean("is_featured", false)
        val isPublished = obj.optBoolean("is_published", true)
        val description = if (obj.has("description") && !obj.isNull("description")) obj.optString("description") else null

        // Convert relative paths or internal storage keys into full URLs
        val audioUrl = rawAudioUrl?.let {
            if (!it.startsWith("http://") && !it.startsWith("https://")) {
                val clean = it.trimStart('/').removePrefix("music/")
                SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_2, "music", clean)
            } else it
        }

        val coverUrl = rawCoverUrl?.let {
            if (!it.startsWith("http://") && !it.startsWith("https://")) {
                val clean = it.trimStart('/').removePrefix("covers/")
                SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_3, "covers", clean)
            } else it
        }

        val lyricsUrl = rawLyricsUrl?.let {
            if (!it.startsWith("http://") && !it.startsWith("https://")) {
                val clean = it.trimStart('/').removePrefix("lyrics/")
                SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_4, "lyrics", clean)
            } else it
        }

        val lyricsLrcUrl = rawLyricsLrcUrl?.let {
            if (!it.startsWith("http://") && !it.startsWith("https://")) {
                val clean = it.trimStart('/').removePrefix("lyrics/")
                SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_4, "lyrics", clean)
            } else it
        }

        Log.d("SupabaseDatabase", "[DATABASE]\nsong ID: $id\naudio_url: $audioUrl\ncover_url: $coverUrl\nlyrics_lrc_url: $lyricsLrcUrl")

        // Parse artist name & ID: check joined relational object first, then direct column
        var artistName = "Online Artist"
        var artistId: String? = null
        if (obj.has("artists") && !obj.isNull("artists")) {
            val artistObj = obj.optJSONObject("artists")
            if (artistObj != null) {
                val aName = if (artistObj.has("artist_name") && !artistObj.isNull("artist_name")) {
                    artistObj.optString("artist_name")
                } else {
                    artistObj.optString("name", "")
                }
                if (aName.isNotBlank()) {
                    artistName = aName
                }
                val aId = artistObj.optString("id", "")
                if (aId.isNotBlank()) {
                    artistId = aId
                }
            }
        }
        if (artistName == "Online Artist" && obj.has("artist") && !obj.isNull("artist") && obj.optString("artist").isNotBlank()) {
            artistName = obj.optString("artist")
        }
        if (artistId == null && obj.has("artist_id") && !obj.isNull("artist_id") && obj.optString("artist_id").isNotBlank()) {
            artistId = obj.optString("artist_id")
        }
        if (artistId != null && !isValidUuid(artistId)) {
            Log.w(TAG, "Discarded non-UUID artist_id '$artistId' on song '$title' ($id)")
            artistId = null
        }

        // Parse album title & album UUID: check direct column first, then joined relational object
        var albumTitle = "Cloud Album"
        var albumId: String? = null
        if (obj.has("album") && !obj.isNull("album") && obj.optString("album").isNotBlank()) {
            albumTitle = obj.optString("album")
        }
        if (obj.has("albums") && !obj.isNull("albums")) {
            val albumObj = obj.optJSONObject("albums")
            if (albumObj != null) {
                if (albumTitle == "Cloud Album" && albumObj.has("title")) {
                    albumTitle = albumObj.optString("title", albumTitle)
                }
                val relAlbumId = albumObj.optString("id", "").trim()
                if (relAlbumId.isNotBlank()) {
                    albumId = relAlbumId
                }
            }
        }
        if (albumId == null && obj.has("album_id") && !obj.isNull("album_id")) {
            val rawAlbumId = obj.optString("album_id", "").trim()
            if (rawAlbumId.isNotBlank()) {
                albumId = rawAlbumId
            }
        }
        if (albumId != null && !isValidUuid(albumId)) {
            albumId = null
        }

        val parsedYear = when {
            obj.has("release_year") && !obj.isNull("release_year") -> obj.optInt("release_year", 2026)
            obj.has("year") && !obj.isNull("year") -> obj.optInt("year", 2026)
            else -> 2026
        }.let { if (it in 1940..2100) it else 2026 }

        return Song(
            path = audioUrl ?: r2Key ?: id,
            title = title,
            artist = artistName,
            duration = durationMs,
            album = albumTitle,
            year = parsedYear,
            genre = genreVal,
            artworkUri = coverUrl,
            sourceType = SongSourceType.ONLINE,
            id = id,
            audioUrl = audioUrl,
            r2ObjectKey = r2Key,
            lyricsUrl = lyricsUrl,
            lyricsLrcUrl = lyricsLrcUrl,
            isFeatured = isFeatured,
            isPublished = isPublished,
            description = description,
            artistId = artistId,
            albumId = albumId
        )
    }

    suspend fun testConnection(): Result<SupabaseConnectionStatus> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (baseUrl.isBlank()) {
            return@withContext Result.failure(Exception("Supabase URL is not configured."))
        }

        try {
            val testUrl = "$baseUrl/rest/v1/songs?select=id&limit=1"
            val request = buildRequest(testUrl)
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(
                        SupabaseConnectionStatus(
                            isConnected = true,
                            projectUrl = baseUrl,
                            message = "Connected to Supabase PostgreSQL catalogue successfully."
                        )
                    )
                } else {
                    Result.failure(Exception("Supabase returned HTTP ${response.code}: ${response.message}"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to connect to Supabase: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun fetchPublishedSongs(
        featuredOnly: Boolean = false,
        genre: String? = null,
        limit: Int = 300
    ): Result<List<Song>> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (!SupabaseConfig.isConfigured()) {
            val err = "Supabase is not configured (missing URL or Anon Key)."
            Log.e("ONLINE_ROOT", "[ONLINE_ROOT] HTTP_STATUS=0 (Not Configured)")
            Log.e("ONLINE_ROOT", "[ONLINE_ROOT] SUPABASE ERROR = $err")
            return@withContext Result.failure(Exception(err))
        }

        try {
            val url = "$baseUrl/rest/v1/songs?select=*"
            val request = buildRequest(url)
            val response = httpClient.newCall(request).execute()

            response.use { resp ->
                Log.d("ONLINE_ROOT", "[ONLINE_ROOT] HTTP_STATUS=${resp.code}")
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string() ?: ""
                    Log.e("ONLINE_ROOT", "[ONLINE_ROOT] RAW_RESPONSE=$errBody")
                    return@withContext Result.failure(Exception("HTTP ${resp.code}: $errBody"))
                }
                val bodyStr = resp.body?.string() ?: "[]"
                Log.d("ONLINE_ROOT", "[ONLINE_ROOT] RAW_RESPONSE_LENGTH=${bodyStr.length}")

                val jsonArray = JSONArray(bodyStr)
                val songs = mutableListOf<Song>()

                for (i in 0 until jsonArray.length()) {
                    try {
                        val songObj = jsonArray.getJSONObject(i)
                        val isPublished = if (songObj.has("is_published") && !songObj.isNull("is_published")) {
                            songObj.optBoolean("is_published", true)
                        } else true

                        if (!isPublished) continue

                        songs.add(parseSongFromJson(songObj))
                    } catch (t: Throwable) {
                        Log.w("ONLINE_ROOT", "Error parsing song at $i: ${t.message}")
                    }
                }

                Log.d("ONLINE_ROOT", "[ONLINE_ROOT] PARSED_SONG_COUNT=${jsonArray.length()}")
                Log.d("ONLINE_ROOT", "[ONLINE_ROOT] PUBLISHED_SONG_COUNT=${songs.size}")
                Result.success(songs)
            }
        } catch (e: Exception) {
            Log.e("ONLINE_ROOT", "[ONLINE_ROOT] Exception fetching songs: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun fetchSongById(songId: String): Result<Song?> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val cleanId = songId.trim()
        if (!SupabaseConfig.isConfigured() || cleanId.isBlank()) {
            return@withContext Result.failure(Exception("Supabase is not configured or song ID is blank."))
        }

        try {
            val encodedId = java.net.URLEncoder.encode(cleanId, "UTF-8")
            val url = "$baseUrl/rest/v1/songs?id=eq.$encodedId&select=*&limit=1"
            val request = buildRequest(url)
            httpClient.newCall(request).execute().use { resp ->
                Log.d("GlassMusicBackend", "Supabase fetchSongById($cleanId) HTTP ${resp.code}")
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string() ?: ""
                    Log.w("GlassMusicBackend", "Supabase fetchSongById($cleanId) error HTTP ${resp.code}: $errBody")
                    return@withContext Result.failure(Exception("HTTP ${resp.code}: $errBody"))
                }
                val bodyStr = resp.body?.string() ?: "[]"
                val jsonArray = JSONArray(bodyStr)
                if (jsonArray.length() == 0) {
                    Log.w("GlassMusicBackend", "Supabase fetchSongById($cleanId) returned 0 rows")
                    return@withContext Result.success(null)
                }
                val songObj = jsonArray.getJSONObject(0)
                val parsed = parseSongFromJson(songObj)
                if (!parsed.isPublished && !com.example.firebase.FirebaseManager.isAdmin()) {
                    Log.w("GlassMusicBackend", "Supabase fetchSongById($cleanId) hidden because is_published=false")
                    return@withContext Result.success(null)
                }
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Log.w("GlassMusicBackend", "fetchSongById($cleanId) failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun searchSongs(query: String, limit: Int = 100): Result<List<Song>> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (!SupabaseConfig.isConfigured() || query.isBlank()) {
            return@withContext Result.failure(Exception("Supabase is not configured or query is blank."))
        }

        try {
            // Clean query to prevent breaking PostgREST or filter syntax
            val cleanQuery = query.trim()
                .replace("(", " ")
                .replace(")", " ")
                .replace(",", " ")
                .replace(";", " ")
                .replace("\"", " ")
                .trim()
            if (cleanQuery.isBlank()) {
                return@withContext Result.success(emptyList())
            }

            val encodedQuery = java.net.URLEncoder.encode(cleanQuery, "UTF-8").replace("+", "%20")

            var url = "$baseUrl/rest/v1/songs?select=*&or=(title.ilike.*$encodedQuery*,artist.ilike.*$encodedQuery*,album.ilike.*$encodedQuery*,genre.ilike.*$encodedQuery*)&order=created_at.desc&limit=$limit"
            var request = buildRequest(url)
            var response = httpClient.newCall(request).execute()

            // If order=created_at.desc fails with 400, retry without order
            if (!response.isSuccessful && response.code == 400) {
                response.close()
                url = "$baseUrl/rest/v1/songs?select=*&or=(title.ilike.*$encodedQuery*,artist.ilike.*$encodedQuery*,album.ilike.*$encodedQuery*,genre.ilike.*$encodedQuery*)&limit=$limit"
                request = buildRequest(url)
                response = httpClient.newCall(request).execute()
            }

            response.use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string() ?: ""
                    Log.e(TAG, "Supabase searchSongs error HTTP ${resp.code}: $errBody")
                    return@withContext Result.failure(Exception("HTTP ${resp.code}: $errBody"))
                }
                val bodyStr = resp.body?.string() ?: "[]"
                val jsonArray = JSONArray(bodyStr)
                val songs = mutableListOf<Song>()
                for (i in 0 until jsonArray.length()) {
                    try {
                        val songObj = jsonArray.getJSONObject(i)
                        val isPublished = if (songObj.has("is_published") && !songObj.isNull("is_published")) {
                            songObj.optBoolean("is_published", true)
                        } else true
                        if (isPublished) {
                            songs.add(parseSongFromJson(songObj))
                        }
                    } catch (t: Throwable) {
                        Log.w(TAG, "Error parsing search item: ${t.message}")
                    }
                }
                Log.d(TAG, "Supabase searchSongs query '$query' returned ${songs.size} matching songs")
                Result.success(songs)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error searching online songs: ${e.message}", e)
            Result.failure(e)
        }
    }

    fun parseArtistFromJson(obj: JSONObject): OnlineArtist {
        val id = obj.optString("id")
        val name = when {
            obj.has("artist_name") && !obj.isNull("artist_name") && obj.optString("artist_name").isNotBlank() -> obj.optString("artist_name")
            obj.has("name") && !obj.isNull("name") && obj.optString("name").isNotBlank() -> obj.optString("name")
            else -> "Unknown Artist"
        }
        val photoUrl = when {
            obj.has("artist_photo_url") && !obj.isNull("artist_photo_url") && obj.optString("artist_photo_url").isNotBlank() -> obj.optString("artist_photo_url")
            obj.has("image_url") && !obj.isNull("image_url") && obj.optString("image_url").isNotBlank() -> obj.optString("image_url")
            else -> null
        }?.trim()
        val resolvedPhotoUrl = if (!photoUrl.isNullOrBlank() && !photoUrl.equals("null", ignoreCase = true)) {
            if (!photoUrl.startsWith("http://") && !photoUrl.startsWith("https://")) {
                val clean = photoUrl.trimStart('/').removePrefix("artist-images/")
                SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_5, "artist-images", clean)
            } else photoUrl
        } else null

        val isFeatured = when {
            obj.has("is_featured") && !obj.isNull("is_featured") -> obj.optBoolean("is_featured", true)
            else -> true
        }
        val displayOrder = when {
            obj.has("display_order") && !obj.isNull("display_order") -> obj.optInt("display_order", 0)
            else -> 0
        }
        val bio = if (obj.has("bio") && !obj.isNull("bio")) obj.optString("bio") else null
        val createdAt = if (obj.has("created_at") && !obj.isNull("created_at")) obj.optString("created_at") else null
        val updatedAt = if (obj.has("updated_at") && !obj.isNull("updated_at")) obj.optString("updated_at") else null

        return OnlineArtist(
            id = id,
            name = name,
            imageUrl = resolvedPhotoUrl,
            bio = bio,
            isFeatured = isFeatured,
            displayOrder = displayOrder,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    suspend fun fetchArtists(limit: Int = 50): Result<List<OnlineArtist>> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        try {
            val url = "$baseUrl/rest/v1/artists?select=*&order=display_order.asc,name.asc&limit=$limit"
            val request = buildRequest(url)
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val fallbackUrl = "$baseUrl/rest/v1/artists?select=*&limit=$limit"
                    val fallbackReq = buildRequest(fallbackUrl)
                    httpClient.newCall(fallbackReq).execute().use { fbResponse ->
                        if (!fbResponse.isSuccessful) {
                            return@withContext Result.failure(Exception("HTTP ${fbResponse.code}: ${fbResponse.message}"))
                        }
                        val bodyStr = fbResponse.body?.string() ?: "[]"
                        val jsonArray = JSONArray(bodyStr)
                        val artists = mutableListOf<OnlineArtist>()
                        for (i in 0 until jsonArray.length()) {
                            val art = parseArtistFromJson(jsonArray.getJSONObject(i))
                            if (isValidUuid(art.id)) {
                                artists.add(art)
                            }
                        }
                        return@withContext Result.success(artists)
                    }
                }
                val bodyStr = response.body?.string() ?: "[]"
                val jsonArray = JSONArray(bodyStr)
                val artists = mutableListOf<OnlineArtist>()
                for (i in 0 until jsonArray.length()) {
                    val art = parseArtistFromJson(jsonArray.getJSONObject(i))
                    if (isValidUuid(art.id)) {
                        artists.add(art)
                    }
                }
                Result.success(artists)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetches only Featured Artists for Home Screen, ordered by display_order.
     */
    suspend fun fetchFeaturedArtists(limit: Int = 30): Result<List<OnlineArtist>> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        try {
            val url = "$baseUrl/rest/v1/artists?select=*&is_featured=eq.true&order=display_order.asc,created_at.desc&limit=$limit"
            val request = buildRequest(url)
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val code = response.code
                    val body = response.body?.string() ?: ""
                    return@withContext Result.failure(Exception("Failed to fetch featured artists (HTTP $code): $body"))
                }
                val bodyStr = response.body?.string() ?: "[]"
                val jsonArray = JSONArray(bodyStr)
                val artists = mutableListOf<OnlineArtist>()
                for (i in 0 until jsonArray.length()) {
                    val art = parseArtistFromJson(jsonArray.getJSONObject(i))
                    if (isValidUuid(art.id)) {
                        artists.add(art)
                    }
                }
                Result.success(artists)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Admin only: Creates a new artist in the public.artists table.
     * Generates a new row, retrieves the PostgreSQL-generated UUID,
     * and strictly validates the returned UUID.
     */
    suspend fun createArtist(
        name: String,
        photoUrl: String?,
        isFeatured: Boolean = true,
        displayOrder: Int = 0,
        bio: String? = null,
        firebaseIdToken: String? = null
    ): Result<OnlineArtist> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (adminCheck.isFailure) {
            return@withContext Result.failure(adminCheck.exceptionOrNull() ?: SecurityException("Admin authorization required to create artist"))
        }

        val trimmedName = name.trim()
        if (trimmedName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Artist name cannot be empty."))
        }

        try {
            val effectiveToken = firebaseIdToken ?: adminCheck.getOrNull()

            val url = "$baseUrl/rest/v1/artists"
            val json = JSONObject().apply {
                put("name", trimmedName)
                if (!photoUrl.isNullOrBlank()) {
                    put("image_url", photoUrl.trim())
                } else {
                    put("image_url", JSONObject.NULL)
                }
                if (!bio.isNullOrBlank()) {
                    put("bio", bio.trim())
                } else {
                    put("bio", JSONObject.NULL)
                }
                put("is_featured", isFeatured)
                put("display_order", displayOrder)
            }

            val requestBuilder = Request.Builder()
                .url(url)
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $anonKey")
                .header("Content-Type", "application/json")
                .header("Prefer", "return=representation")
            if (!effectiveToken.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-Auth", effectiveToken)
            }
            val req = requestBuilder.post(json.toString().toRequestBody(jsonMediaType)).build()
            httpClient.newCall(req).execute().use { resp ->
                val respBody = resp.body?.string() ?: ""
                if (resp.isSuccessful) {
                    val arr = JSONArray(respBody)
                    if (arr.length() > 0) {
                        val parsed = parseArtistFromJson(arr.getJSONObject(0))
                        if (isValidUuid(parsed.id)) {
                            return@withContext Result.success(parsed)
                        } else {
                            return@withContext Result.failure(IllegalStateException("Database returned an invalid artist UUID: '${parsed.id}'"))
                        }
                    }
                    return@withContext Result.failure(IllegalStateException("No artist record returned by database after insert."))
                } else {
                    return@withContext Result.failure(Exception("Failed to create artist (HTTP ${resp.code}): $respBody"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Admin only: Updates an existing artist's metadata.
     * Requires a valid UUID. Never creates a replacement artist or falls back to name.
     */
    suspend fun updateArtist(
        artistId: String,
        updates: Map<String, Any?>,
        firebaseIdToken: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        val targetUuid = artistId.trim()
        if (!isValidUuid(targetUuid)) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid artist ID. Please reload artists and try again.")
            )
        }

        val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (adminCheck.isFailure) {
            return@withContext Result.failure(adminCheck.exceptionOrNull() ?: SecurityException("Admin authorization required to update artist"))
        }

        try {
            val effectiveToken = firebaseIdToken ?: adminCheck.getOrNull()

            val json = JSONObject()
            updates.forEach { (k, v) ->
                when {
                    v == null -> json.put(k, JSONObject.NULL)
                    k == "image_url" -> {
                        val str = v.toString().trim()
                        if (str.isBlank() || str.equals("null", ignoreCase = true)) {
                            json.put(k, JSONObject.NULL)
                        } else {
                            json.put(k, str)
                        }
                    }
                    k == "display_order" -> {
                        val num = when (v) {
                            is Number -> v.toInt()
                            is String -> v.toIntOrNull() ?: 0
                            else -> 0
                        }
                        json.put(k, num)
                    }
                    k == "is_featured" -> {
                        val b = when (v) {
                            is Boolean -> v
                            is String -> v.toBooleanStrictOrNull() ?: true
                            else -> true
                        }
                        json.put(k, b)
                    }
                    k == "name" -> {
                        val str = v.toString().trim()
                        if (str.isNotBlank()) {
                            json.put(k, str)
                        }
                    }
                    k == "bio" -> {
                        val str = v.toString().trim()
                        if (str.isBlank() || str.equals("null", ignoreCase = true)) {
                            json.put(k, JSONObject.NULL)
                        } else {
                            json.put(k, str)
                        }
                    }
                    else -> json.put(k, v)
                }
            }

            val url = "$baseUrl/rest/v1/artists?id=eq.$targetUuid"
            val requestBuilder = Request.Builder()
                .url(url)
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $anonKey")
                .header("Content-Type", "application/json")
            if (!effectiveToken.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-Auth", effectiveToken)
            }
            val request = requestBuilder.patch(json.toString().toRequestBody(jsonMediaType)).build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(targetUuid)
                } else {
                    val bodyStr = response.body?.string() ?: ""
                    Log.e(TAG, "Update artist failed (HTTP ${response.code}): $bodyStr")
                    Result.failure(Exception("Update artist failed (HTTP ${response.code}): $bodyStr"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error updating artist: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Admin only: Deletes an artist record.
     * 1. Validates artist UUID strictly.
     * 2. Safely unlinks songs (sets songs.artist_id = NULL) without deleting the songs.
     * 3. Deletes the artist row from public.artists.
     * 4. Deletes associated photo from artist-images storage if photoUrl provided.
     */
    suspend fun deleteArtist(
        artistId: String,
        photoUrl: String? = null,
        firebaseIdToken: String? = null
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        val targetUuid = artistId.trim()
        if (!isValidUuid(targetUuid)) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid artist ID. Please reload artists and try again.")
            )
        }

        val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (adminCheck.isFailure) {
            return@withContext Result.failure(adminCheck.exceptionOrNull() ?: SecurityException("Admin authorization required to delete artist"))
        }

        val effectiveToken = firebaseIdToken ?: adminCheck.getOrNull()

        try {
            // Step 1: Safely unlink songs associated with this artist_id before deleting the artist
            try {
                val unassignUrl = "$baseUrl/rest/v1/songs?artist_id=eq.$targetUuid"
                val unassignJson = JSONObject().apply {
                    put("artist_id", JSONObject.NULL)
                }
                val unassignReqBuilder = Request.Builder()
                    .url(unassignUrl)
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer $anonKey")
                    .header("Content-Type", "application/json")
                if (!effectiveToken.isNullOrBlank()) {
                    unassignReqBuilder.header("X-Firebase-Auth", effectiveToken)
                }
                val unassignReq = unassignReqBuilder.patch(unassignJson.toString().toRequestBody(jsonMediaType)).build()
                httpClient.newCall(unassignReq).execute().close()
            } catch (t: Throwable) {
                Log.w(TAG, "Notice: Unable to unlink songs before artist deletion: ${t.message}")
            }

            // Step 2: Delete artist row from public.artists
            val url = "$baseUrl/rest/v1/artists?id=eq.$targetUuid"
            val requestBuilder = Request.Builder()
                .url(url)
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $anonKey")
            if (!effectiveToken.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-Auth", effectiveToken)
            }
            val request = requestBuilder.delete().build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    // Step 3: Remove image file from artist-images storage if it exists
                    if (!photoUrl.isNullOrBlank()) {
                        try {
                            deleteStorageFile("artist-images", photoUrl, effectiveToken)
                        } catch (_: Throwable) {}
                    }
                    Result.success(true)
                } else {
                    val bodyStr = response.body?.string() ?: ""
                    if (response.code == 404 && bodyStr.contains("PGRST205")) {
                        Result.failure(Exception("The 'artists' table was not found in Supabase (PGRST205)."))
                    } else {
                        Log.e(TAG, "Delete artist failed (HTTP ${response.code}): $bodyStr")
                        Result.failure(Exception("Delete artist failed (HTTP ${response.code}): $bodyStr"))
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error deleting artist: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Admin only: Uploads an artist photo to Supabase storage.
     * Uses 'artist-images' bucket under artists/ safe path.
     */
    suspend fun uploadArtistPhoto(
        bytes: ByteArray,
        fileName: String,
        mimeType: String = "image/jpeg",
        firebaseIdToken: String? = null,
        routingKey: String? = null,
        targetProject: SupabaseMediaProject? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val safeFileName = if (fileName.startsWith("artists/")) fileName else "artists/$fileName"
        val project = targetProject ?: SupabaseStorageRouter.PROJECT_5
        val primaryRes = uploadStorageFile("artist-images", safeFileName, bytes, mimeType, firebaseIdToken, routingKey ?: safeFileName, project)
        if (primaryRes.isSuccess) {
            return@withContext primaryRes
        }
        val err = primaryRes.exceptionOrNull()?.message ?: ""
        if (err.contains("Bucket not found", ignoreCase = true) || err.contains("NoSuchBucket", ignoreCase = true) || err.contains("404")) {
            return@withContext Result.failure(Exception("Storage bucket 'artist-images' missing or not found on ${project.name}. Please ensure public 'artist-images' bucket exists."))
        }
        primaryRes
    }

    suspend fun fetchAlbums(limit: Int = 30): Result<List<OnlineAlbum>> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        try {
            val url = "$baseUrl/rest/v1/albums?select=*,artists(name)&order=created_at.desc&limit=$limit"
            val request = buildRequest(url)
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}: ${response.message}"))
                }
                val bodyStr = response.body?.string() ?: "[]"
                val jsonArray = JSONArray(bodyStr)
                val albums = mutableListOf<OnlineAlbum>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    var artistName = "Online Artist"
                    if (obj.has("artists") && !obj.isNull("artists")) {
                        val aObj = obj.optJSONObject("artists")
                        if (aObj != null && aObj.has("name")) {
                            artistName = aObj.optString("name", artistName)
                        }
                    }
                    albums.add(
                        OnlineAlbum(
                            id = obj.optString("id"),
                            title = obj.optString("title", "Unknown Album"),
                            artistId = obj.optString("artist_id", null),
                            artistName = artistName,
                            coverUrl = obj.optString("cover_url", null),
                            releaseDate = obj.optString("release_date", null)
                        )
                    )
                }
                Result.success(albums)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordRecentlyPlayed(userId: String, songId: String, positionMs: Long): Result<Boolean> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (!SupabaseConfig.isConfigured()) return@withContext Result.success(false)

        try {
            val url = "$baseUrl/rest/v1/recently_played"
            val json = JSONObject().apply {
                put("user_id", userId)
                put("song_id", songId)
                put("position_ms", positionMs)
            }
            val request = buildRequest(url, method = "POST", body = json.toString())
            httpClient.newCall(request).execute().use { response ->
                Result.success(response.isSuccessful)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncFavorite(userId: String, songId: String, isFav: Boolean): Result<Boolean> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (!SupabaseConfig.isConfigured()) return@withContext Result.success(false)

        try {
            if (isFav) {
                val url = "$baseUrl/rest/v1/favorites"
                val json = JSONObject().apply {
                    put("user_id", userId)
                    put("song_id", songId)
                }
                val request = buildRequest(url, method = "POST", body = json.toString())
                httpClient.newCall(request).execute().use { response ->
                    Result.success(response.isSuccessful)
                }
            } else {
                val url = "$baseUrl/rest/v1/favorites?user_id=eq.$userId&song_id=eq.$songId"
                val request = buildRequest(url, method = "DELETE")
                httpClient.newCall(request).execute().use { response ->
                    Result.success(response.isSuccessful)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchUrlText(url: String): String? = withContext(Dispatchers.IO) {
        try {
            val trimmed = url.trim()
            if (trimmed.isBlank() ||
                (!trimmed.startsWith("http://", ignoreCase = true) &&
                 !trimmed.startsWith("https://", ignoreCase = true))
            ) {
                return@withContext null
            }

            val reqBuilder = Request.Builder().url(trimmed)
            val headers = SupabaseStorageRouter.getHeadersForUrl(trimmed)
            for ((k, v) in headers) {
                reqBuilder.header(k, v)
            }

            httpClient.newCall(reqBuilder.get().build()).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "fetchUrlText HTTP ${response.code} for $trimmed")
                    return@withContext null
                }
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("text/html") || contentType.contains("application/json")) {
                    Log.w(TAG, "fetchUrlText rejected non-lyrics Content-Type '$contentType' for $trimmed")
                    return@withContext null
                }
                val text = response.body?.string()
                if (text.isNullOrBlank() ||
                    LyricsContentValidator.isLikelyHtmlOrJsonError(text) ||
                    LyricsContentValidator.isPlaceholderOrErrorText(text)
                ) {
                    Log.w(TAG, "fetchUrlText rejected invalid/error payload for $trimmed")
                    null
                } else {
                    text
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch text from URL $url: ${e.message}")
            null
        }
    }

    // ==========================================
    // ADMIN STORAGE & CATALOGUE OPERATIONS
    // ==========================================

    /**
     * Generates a signed URL for a file in Supabase Storage with custom validity (default 10 years).
     */
    suspend fun createSignedUrl(
        bucket: String,
        path: String,
        expiresInSeconds: Long = 315360000L // 10 years
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured in settings."))
        }

        try {
            val cleanPath = path.trimStart('/')
            val signUrl = "$baseUrl/storage/v1/object/sign/$bucket/$cleanPath"
            val jsonBody = JSONObject().apply {
                put("expiresIn", expiresInSeconds)
            }
            val request = Request.Builder()
                .url(signUrl)
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $anonKey")
                .header("Content-Type", "application/json")
                .post(jsonBody.toString().toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val bodyStr = response.body?.string() ?: ""
                    val obj = JSONObject(bodyStr)
                    val signedPath = obj.optString("signedURL")
                    if (signedPath.isNotBlank()) {
                        val fullSignedUrl = if (signedPath.startsWith("http")) signedPath else "$baseUrl/storage/v1$signedPath"
                        return@withContext Result.success(fullSignedUrl)
                    }
                }
                Result.failure(Exception("Failed to generate signed URL: HTTP ${response.code}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Resolves the authoritative publicly accessible URL for an uploaded storage item.
     * Uses 10-year signed URL if bucket is private, falling back to standard public URL.
     */
    suspend fun resolvePublicUrlForStorage(bucket: String, cleanPath: String): String {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val signedRes = createSignedUrl(bucket, cleanPath, 315360000L)
        if (signedRes.isSuccess) {
            val signed = signedRes.getOrNull()
            if (!signed.isNullOrBlank()) {
                return signed
            }
        }
        return "$baseUrl/storage/v1/object/public/$bucket/$cleanPath"
    }

    /**
     * Uploads a file directly to a Supabase Storage bucket using streaming from a File.
     * Prevents heap OutOfMemoryError for large MP3 tracks.
     * Deterministically routes uploads across Projects 2–5 using SupabaseStorageRouter.
     */
    suspend fun uploadStorageFile(
        bucket: String,
        path: String,
        file: File,
        mimeType: String,
        firebaseIdToken: String? = null,
        routingKey: String? = null,
        targetProject: SupabaseMediaProject? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanPath = path.trimStart('/')
        val project = targetProject ?: SupabaseStorageRouter.getStorageProjectForBucket(bucket)
        val baseUrl = project.baseUrl.trimEnd('/')
        val publishableKey = project.publishableKey

        // Enforce admin verification before proceeding
        val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (adminCheck.isFailure) {
            val err = "Admin authorization required to upload files to Supabase Storage: ${adminCheck.exceptionOrNull()?.message}"
            Log.e("SupabaseUpload", err)
            return@withContext Result.failure(adminCheck.exceptionOrNull() ?: SecurityException(err))
        }

        if (baseUrl.isBlank() || publishableKey.isBlank()) {
            val errMsg = "Supabase Storage project ${project.name} is not configured."
            Log.e("SupabaseUpload", "[STORAGE UPLOAD ERROR] $errMsg")
            return@withContext Result.failure(Exception(errMsg))
        }

        try {
            val uploadUrl = "$baseUrl/storage/v1/object/$bucket/$cleanPath"
            val requestBody = file.asRequestBody(mimeType.toMediaType())
            val effectiveToken = firebaseIdToken ?: adminCheck.getOrNull()
            val requestBuilder = Request.Builder()
                .url(uploadUrl)
                .header("apikey", publishableKey)
                .header("Authorization", "Bearer $publishableKey")
                .header("Content-Type", mimeType)
                .header("x-upsert", "true")
            if (!effectiveToken.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-Auth", effectiveToken)
            }
            val request = requestBuilder.post(requestBody).build()

            Log.d("SupabaseUpload", "[STORAGE UPLOAD START]\nProject: ${project.name} (ID: ${project.id})\nHost: ${Uri.parse(baseUrl).host}\nBucket: $bucket\nPath: $cleanPath")

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val publicUrl = SupabaseStorageRouter.buildPublicUrl(project, bucket, cleanPath)
                    Log.d("SupabaseUpload", "[STORAGE UPLOAD SUCCESS]\nProject: ${project.name}\nBucket: $bucket\nPath: $cleanPath\nURL: $publicUrl")
                    Log.d("StorageUpload", "[UPLOAD]\nfile name: $cleanPath\nbucket: $bucket\nproject: ${project.name}\ngenerated public URL: $publicUrl")
                    Result.success(publicUrl)
                } else {
                    val errorBody = response.body?.string() ?: ""
                    val errorMsg = try {
                        val errJson = JSONObject(errorBody)
                        errJson.optString("message", errJson.optString("error", "HTTP ${response.code}"))
                    } catch (t: Throwable) {
                        "HTTP ${response.code}: ${response.message}"
                    }
                    val detailedMsg = if (errorMsg.contains("row-level security", ignoreCase = true) || errorMsg.contains("violates", ignoreCase = true)) {
                        "Storage RLS policy error on ${project.name}: Upload rejected by Row-Level Security for bucket '$bucket'. Configure INSERT storage policy in the Supabase Dashboard SQL Editor for ${project.name}."
                    } else if (errorMsg.contains("not found", ignoreCase = true) || response.code == 404) {
                        "Storage bucket '$bucket' not found on ${project.name}. Please ensure bucket '$bucket' exists in ${project.name} Storage."
                    } else {
                        "Storage upload to '${project.name}/$bucket' failed (HTTP ${response.code}): $errorMsg"
                    }
                    Log.e("SupabaseUpload", "[STORAGE UPLOAD FAILED]\nProject: ${project.name}\nBucket: $bucket\nCode: ${response.code}\nError: $detailedMsg")
                    Result.failure(Exception(detailedMsg))
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Storage file upload exception on ${project.name}: ${t.message}", t)
            Log.e("SupabaseUpload", "[STORAGE UPLOAD EXCEPTION]\nProject: ${project.name}\nBucket: $bucket\nError: ${t.message}")
            Result.failure(Exception("Upload exception on ${project.name}: ${t.message}", t))
        }
    }

    /**
     * Uploads in-memory bytes directly to a Supabase Storage bucket.
     * Deterministically routes uploads across Projects 2–5 using SupabaseStorageRouter.
     */
    suspend fun uploadStorageFile(
        bucket: String,
        path: String,
        bytes: ByteArray,
        mimeType: String,
        firebaseIdToken: String? = null,
        routingKey: String? = null,
        targetProject: SupabaseMediaProject? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanPath = path.trimStart('/')
        val project = targetProject ?: SupabaseStorageRouter.getStorageProjectForBucket(bucket)
        val baseUrl = project.baseUrl.trimEnd('/')
        val publishableKey = project.publishableKey

        // Enforce admin verification before proceeding
        val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (adminCheck.isFailure) {
            val err = "Admin authorization required to upload files to Supabase Storage: ${adminCheck.exceptionOrNull()?.message}"
            Log.e("SupabaseUpload", err)
            return@withContext Result.failure(adminCheck.exceptionOrNull() ?: SecurityException(err))
        }

        if (baseUrl.isBlank() || publishableKey.isBlank()) {
            val errMsg = "Supabase Storage project ${project.name} is not configured."
            Log.e("SupabaseUpload", "[STORAGE UPLOAD ERROR] $errMsg")
            return@withContext Result.failure(Exception(errMsg))
        }

        try {
            val uploadUrl = "$baseUrl/storage/v1/object/$bucket/$cleanPath"
            val requestBody = bytes.toRequestBody(mimeType.toMediaType())
            val effectiveToken = firebaseIdToken ?: adminCheck.getOrNull()
            val requestBuilder = Request.Builder()
                .url(uploadUrl)
                .header("apikey", publishableKey)
                .header("Authorization", "Bearer $publishableKey")
                .header("Content-Type", mimeType)
                .header("x-upsert", "true")
            if (!effectiveToken.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-Auth", effectiveToken)
            }
            val request = requestBuilder.post(requestBody).build()

            Log.d("SupabaseUpload", "[STORAGE UPLOAD START]\nProject: ${project.name} (ID: ${project.id})\nHost: ${Uri.parse(baseUrl).host}\nBucket: $bucket\nPath: $cleanPath")

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val publicUrl = SupabaseStorageRouter.buildPublicUrl(project, bucket, cleanPath)
                    Log.d("SupabaseUpload", "[STORAGE UPLOAD SUCCESS]\nProject: ${project.name}\nBucket: $bucket\nPath: $cleanPath\nURL: $publicUrl")
                    Log.d("StorageUpload", "[UPLOAD]\nfile name: $cleanPath\nbucket: $bucket\nproject: ${project.name}\ngenerated public URL: $publicUrl")
                    Result.success(publicUrl)
                } else {
                    val errorBody = response.body?.string() ?: ""
                    val errorMsg = try {
                        val errJson = JSONObject(errorBody)
                        errJson.optString("message", errJson.optString("error", "HTTP ${response.code}"))
                    } catch (t: Throwable) {
                        "HTTP ${response.code}: ${response.message}"
                    }
                    val detailedMsg = if (errorMsg.contains("row-level security", ignoreCase = true) || errorMsg.contains("violates", ignoreCase = true)) {
                        "Storage RLS policy error on ${project.name}: Upload rejected by Row-Level Security for bucket '$bucket'. Configure INSERT storage policy in the Supabase Dashboard SQL Editor for ${project.name}."
                    } else if (errorMsg.contains("not found", ignoreCase = true) || response.code == 404) {
                        "Storage bucket '$bucket' not found on ${project.name}. Please ensure bucket '$bucket' exists in ${project.name} Storage."
                    } else {
                        "Storage upload to '${project.name}/$bucket' failed (HTTP ${response.code}): $errorMsg"
                    }
                    Log.e("SupabaseUpload", "[STORAGE UPLOAD FAILED]\nProject: ${project.name}\nBucket: $bucket\nCode: ${response.code}\nError: $detailedMsg")
                    Result.failure(Exception(detailedMsg))
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Storage upload exception on ${project.name}: ${t.message}", t)
            Log.e("SupabaseUpload", "[STORAGE UPLOAD EXCEPTION]\nProject: ${project.name}\nBucket: $bucket\nError: ${t.message}")
            Result.failure(Exception("Upload exception on ${project.name}: ${t.message}", t))
        }
    }

    /**
     * Safely removes an object from Supabase Storage.
     * Identifies the hosting project from the URL to ensure files on Projects 2–5
     * are deleted correctly with matching publishable keys.
     */
    suspend fun deleteStorageFile(bucket: String, pathOrUrl: String, firebaseIdToken: String? = null): Result<Boolean> = withContext(Dispatchers.IO) {
        if (pathOrUrl.isBlank()) {
            return@withContext Result.success(true)
        }

        val project = SupabaseStorageRouter.findProjectForUrl(pathOrUrl)
        val baseUrl = project.baseUrl.trimEnd('/')
        val publishableKey = project.publishableKey

        // Enforce admin verification before proceeding
        val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (adminCheck.isFailure) {
            return@withContext Result.failure(adminCheck.exceptionOrNull() ?: SecurityException("Admin authorization required to delete storage objects"))
        }

        try {
            var relativePath = pathOrUrl
            val publicMarker = "/storage/v1/object/public/$bucket/"
            val objectMarker = "/storage/v1/object/$bucket/"
            if (relativePath.contains(publicMarker)) {
                relativePath = relativePath.substringAfter(publicMarker)
            } else if (relativePath.contains(objectMarker)) {
                relativePath = relativePath.substringAfter(objectMarker)
            }
            relativePath = relativePath.trimStart('/')

            // 1. Direct object DELETE
            val deleteUrl = "$baseUrl/storage/v1/object/$bucket/$relativePath"
            val effectiveToken = firebaseIdToken ?: adminCheck.getOrNull()
            val requestBuilder = Request.Builder()
                .url(deleteUrl)
                .header("apikey", publishableKey)
                .header("Authorization", "Bearer $publishableKey")
            if (!effectiveToken.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-Auth", effectiveToken)
            }
            val request = requestBuilder.delete().build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Log.d("StorageDelete", "[STORAGE DELETE SUCCESS] Project: ${project.name}, Path: $relativePath")
                    return@withContext Result.success(true)
                }
            }

            // 2. Fallback prefix DELETE
            val prefixUrl = "$baseUrl/storage/v1/object/$bucket"
            val jsonPayload = JSONObject().apply {
                put("prefixes", JSONArray().apply { put(relativePath) })
            }
            val prefixRequest = Request.Builder()
                .url(prefixUrl)
                .header("apikey", publishableKey)
                .header("Authorization", "Bearer $publishableKey")
                .header("Content-Type", "application/json")
                .delete(jsonPayload.toString().toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(prefixRequest).execute().use { resp ->
                Result.success(resp.isSuccessful)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Safe storage file deletion on ${project.name} encountered: ${e.message}")
            Result.success(true)
        }
    }

    /**
     * Checks if a song with matching title and artist already exists in Supabase.
     */
    suspend fun checkDuplicateSong(title: String, artist: String): Result<Boolean> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (!SupabaseConfig.isConfigured() || title.isBlank()) {
            return@withContext Result.success(false)
        }

        try {
            val encodedTitle = java.net.URLEncoder.encode(title.trim(), "UTF-8")
            val encodedArtist = java.net.URLEncoder.encode(artist.trim(), "UTF-8")
            val url = "$baseUrl/rest/v1/songs?title=ilike.$encodedTitle&artist=ilike.$encodedArtist&select=id&limit=1"
            val request = buildRequest(url)
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.success(false)
                }
                val bodyStr = response.body?.string() ?: "[]"
                val jsonArray = JSONArray(bodyStr)
                Result.success(jsonArray.length() > 0)
            }
        } catch (e: Exception) {
            Result.success(false)
        }
    }

    /**
     * Inserts a new song into the Supabase songs table.
     * Automatically adapts if optional table columns do not exist.
     */
    suspend fun insertSong(metadata: Map<String, Any?>, firebaseIdToken: String? = null): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (adminCheck.isFailure) {
            return@withContext Result.failure(adminCheck.exceptionOrNull() ?: SecurityException("Admin authorization required to insert song"))
        }

        try {
            val url = "$baseUrl/rest/v1/songs"
            val json = JSONObject()
            metadata.forEach { (k, v) ->
                when {
                    v == null -> json.put(k, JSONObject.NULL)
                    k == "artist_id" || k == "album_id" || k == "id" -> {
                        val str = v.toString().trim()
                        if (str.isBlank() || str.equals("null", ignoreCase = true) || !isValidUuid(str)) {
                            json.put(k, JSONObject.NULL)
                        } else {
                            json.put(k, str)
                        }
                    }
                    k == "duration" || k == "duration_ms" || k == "display_order" -> {
                        when (v) {
                            is Number -> json.put(k, v)
                            is String -> {
                                val num = v.toLongOrNull()
                                if (num != null) json.put(k, num) else json.put(k, JSONObject.NULL)
                            }
                            else -> json.put(k, JSONObject.NULL)
                        }
                    }
                    k == "is_published" || k == "is_featured" -> {
                        when (v) {
                            is Boolean -> json.put(k, v)
                            is String -> json.put(k, v.toBooleanStrictOrNull() ?: true)
                            else -> json.put(k, true)
                        }
                    }
                    else -> json.put(k, v)
                }
            }

            var currentJson = json
            var attempts = 0
            val effectiveToken = firebaseIdToken ?: adminCheck.getOrNull()
            while (attempts < 3) {
                attempts++
                val requestBuilder = Request.Builder()
                    .url(url)
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer $anonKey")
                    .header("Content-Type", "application/json")
                    .header("Prefer", "return=representation")
                if (!effectiveToken.isNullOrBlank()) {
                    requestBuilder.header("X-Firebase-Auth", effectiveToken)
                }
                val request = requestBuilder.post(currentJson.toString().toRequestBody(jsonMediaType)).build()

                val (isSuccess, code, bodyStr) = httpClient.newCall(request).execute().use { response ->
                    Triple(response.isSuccessful, response.code, response.body?.string() ?: "")
                }

                if (isSuccess) {
                    val array = try { JSONArray(bodyStr) } catch (t: Throwable) { null }
                    val insertedId = if (array != null && array.length() > 0) {
                        array.getJSONObject(0).optString("id", "")
                    } else {
                        try { JSONObject(bodyStr).optString("id", "") } catch (t: Throwable) { "" }
                    }
                    Log.i("GlassMusicBackend", "Supabase POST /rest/v1/songs HTTP $code -> songId=$insertedId")
                    return@withContext Result.success(insertedId)
                }

                // If error is due to a missing optional column (e.g. column "lyrics_lrc_url" or "description" not in user schema)
                val missingColMatch = "column \"([^\"]+)\" of relation \"songs\" does not exist".toRegex().find(bodyStr)
                    ?: "Could not find the '([^']+)' column of 'songs'".toRegex().find(bodyStr)
                    ?: "Could not find the column '([^']+)'".toRegex().find(bodyStr)
                    ?: "column \"([^\"]+)\" does not exist".toRegex().find(bodyStr)
                if (missingColMatch != null) {
                    val missingCol = missingColMatch.groupValues[1]
                    Log.w(TAG, "Table schema does not have column '$missingCol', removing and retrying insert...")
                    val updated = JSONObject()
                    val keys = currentJson.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        if (key != missingCol) {
                            updated.put(key, currentJson.get(key))
                        }
                    }
                    currentJson = updated
                    continue
                } else {
                    Log.e("GlassMusicBackend", "Supabase insertSong failed (HTTP $code): $bodyStr")
                    return@withContext Result.failure(Exception("Failed to insert song (HTTP $code): $bodyStr"))
                }
            }
            Result.failure(Exception("Failed to insert song after retries"))
        } catch (t: Throwable) {
            Log.e("GlassMusicBackend", "Error inserting song: ${t.message}", t)
            Result.failure(Exception(t.message ?: "Failed to save song metadata to database", t))
        }
    }

    /**
     * Fetches all songs linked to a specific artist UUID using:
     * SELECT * FROM public.songs WHERE artist_id = '<ARTIST_UUID>' ORDER BY created_at DESC
     */
    suspend fun fetchSongsByArtistId(artistId: String): Result<List<Song>> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }
        val targetUuid = artistId.trim()
        if (!isValidUuid(targetUuid)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid artist UUID: '$targetUuid'"))
        }

        try {
            val url = "$baseUrl/rest/v1/songs?artist_id=eq.$targetUuid&order=created_at.desc"
            Log.d(TAG, "fetchSongsByArtistId QUERY: $url")
            val request = Request.Builder()
                .url(url)
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $anonKey")
                .header("Accept", "application/json")
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val bodyStr = resp.body?.string() ?: "[]"
                if (resp.isSuccessful) {
                    val jsonArray = JSONArray(bodyStr)
                    val songs = mutableListOf<Song>()
                    for (i in 0 until jsonArray.length()) {
                        val parsed = parseSongFromJson(jsonArray.getJSONObject(i))
                        if (parsed != null && isValidUuid(parsed.id)) {
                            songs.add(parsed)
                        }
                    }
                    Log.i(TAG, "fetchSongsByArtistId SUCCESS: artistId = $targetUuid, songs count = ${songs.size}")
                    Result.success(songs)
                } else {
                    Log.e(TAG, "fetchSongsByArtistId FAILED (HTTP ${resp.code}): $bodyStr")
                    Result.failure(Exception("HTTP ${resp.code}: $bodyStr"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "fetchSongsByArtistId exception: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Fetches exact song UUIDs linked to an artist from public.songs:
     * SELECT id FROM public.songs WHERE artist_id = '<ARTIST_UUID>'
     */
    suspend fun fetchSongIdsByArtistId(artistId: String): Result<List<String>> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }
        val targetUuid = artistId.trim()
        if (!isValidUuid(targetUuid)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid artist UUID: '$targetUuid'"))
        }

        try {
            val url = "$baseUrl/rest/v1/songs?artist_id=eq.$targetUuid&select=id"
            Log.d(TAG, "fetchSongIdsByArtistId QUERY: $url")
            val request = Request.Builder()
                .url(url)
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $anonKey")
                .header("Accept", "application/json")
                .build()

            httpClient.newCall(request).execute().use { resp ->
                val bodyStr = resp.body?.string() ?: "[]"
                if (resp.isSuccessful) {
                    val jsonArray = JSONArray(bodyStr)
                    val ids = mutableListOf<String>()
                    for (i in 0 until jsonArray.length()) {
                        val id = jsonArray.getJSONObject(i).optString("id", "").trim()
                        if (isValidUuid(id)) {
                            ids.add(id)
                        }
                    }
                    Log.i(TAG, "fetchSongIdsByArtistId SUCCESS: artistId = $targetUuid, song ids count = ${ids.size}, ids = $ids")
                    Result.success(ids)
                } else {
                    Log.e(TAG, "fetchSongIdsByArtistId FAILED (HTTP ${resp.code}): $bodyStr")
                    Result.failure(Exception("HTTP ${resp.code}: $bodyStr"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "fetchSongIdsByArtistId exception: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Updates an existing song's metadata in the Supabase songs table.
     */
    suspend fun updateSong(songId: String, updates: Map<String, Any?>, firebaseIdToken: String? = null): Result<Boolean> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        if (!isValidUuid(songId)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid song ID format (expected UUID, got '$songId')"))
        }

        val effectiveToken = if (!firebaseIdToken.isNullOrBlank()) {
            firebaseIdToken
        } else {
            val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
            if (adminCheck.isFailure) {
                return@withContext Result.failure(adminCheck.exceptionOrNull() ?: SecurityException("Admin authorization required to update song"))
            }
            adminCheck.getOrNull()
        }

        try {
            val url = "$baseUrl/rest/v1/songs?id=eq.$songId"
            val json = JSONObject()
            updates.forEach { (k, v) ->
                when {
                    v == null -> json.put(k, JSONObject.NULL)
                    k == "artist_id" || k == "album_id" || k == "id" -> {
                        val str = v.toString().trim()
                        if (str.isBlank() || str.equals("null", ignoreCase = true) || !isValidUuid(str)) {
                            json.put(k, JSONObject.NULL)
                        } else {
                            json.put(k, str)
                        }
                    }
                    k == "duration" || k == "duration_ms" || k == "display_order" -> {
                        when (v) {
                            is Number -> json.put(k, v)
                            is String -> {
                                val num = v.toLongOrNull()
                                if (num != null) json.put(k, num) else json.put(k, JSONObject.NULL)
                            }
                            else -> json.put(k, JSONObject.NULL)
                        }
                    }
                    k == "is_published" || k == "is_featured" -> {
                        when (v) {
                            is Boolean -> json.put(k, v)
                            is String -> json.put(k, v.toBooleanStrictOrNull() ?: true)
                            else -> json.put(k, true)
                        }
                    }
                    else -> {
                        val str = v.toString()
                        json.put(k, str)
                    }
                }
            }
            val requestBuilder = Request.Builder()
                .url(url)
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $anonKey")
                .header("Content-Type", "application/json")
                .header("Prefer", "return=representation")
            if (!effectiveToken.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-Auth", effectiveToken)
            }
            val targetArtistId = if (json.has("artist_id") && !json.isNull("artist_id")) json.getString("artist_id") else "null"
            Log.i(TAG, "SONG UPDATE REQUEST: song UUID = $songId, artist UUID = $targetArtistId, payload = $json")

            val request = requestBuilder.patch(json.toString().toRequestBody(jsonMediaType)).build()

            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string() ?: ""
                Log.i(TAG, "SONG UPDATE RESPONSE: song UUID = $songId, artist UUID = $targetArtistId, HTTP status = ${response.code}, Supabase response = $bodyStr")

                if (response.isSuccessful || response.code == 200 || response.code == 204) {
                    Log.i("GlassMusicBackend", "Supabase PATCH /rest/v1/songs?id=eq.$songId HTTP ${response.code}")
                    Result.success(true)
                } else {
                    Log.e("GlassMusicBackend", "Supabase updateSong failed (HTTP ${response.code}): $bodyStr")
                    // If table does not yet have artist_id column, retry without artist_id
                    if (response.code == 400 && bodyStr.contains("artist_id") && updates.containsKey("artist_id")) {
                        Log.w(TAG, "songs table missing artist_id column. Retrying update without artist_id...")
                        val fallbackUpdates = updates.filterKeys { it != "artist_id" }
                        return@withContext updateSong(songId, fallbackUpdates, firebaseIdToken)
                    }
                    Result.failure(Exception("Update song failed (HTTP ${response.code}): $bodyStr"))
                }
            }
        } catch (e: Exception) {
            Log.e("GlassMusicBackend", "Error updating song: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Deletes a song record from Supabase songs table by ID.
     */
    suspend fun deleteSong(songId: String, firebaseIdToken: String? = null): Result<Boolean> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (adminCheck.isFailure) {
            return@withContext Result.failure(adminCheck.exceptionOrNull() ?: SecurityException("Admin authorization required to delete song"))
        }

        try {
            val url = "$baseUrl/rest/v1/songs?id=eq.$songId"
            val effectiveToken = firebaseIdToken ?: adminCheck.getOrNull()
            val requestBuilder = Request.Builder()
                .url(url)
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $anonKey")
            if (!effectiveToken.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-Auth", effectiveToken)
            }
            val request = requestBuilder.delete().build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(true)
                } else {
                    val bodyStr = response.body?.string() ?: ""
                    Result.failure(Exception("Delete failed (HTTP ${response.code}): $bodyStr"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetches all songs for admin management (including published and unpublished).
     */
    suspend fun fetchAllAdminSongs(searchQuery: String? = null, firebaseIdToken: String? = null): Result<List<Song>> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        val effectiveToken = firebaseIdToken ?: adminCheck.getOrNull()

        try {
            val queryParams = StringBuilder("select=*")
            if (!searchQuery.isNullOrBlank()) {
                val cleanQuery = searchQuery.trim()
                    .replace("(", " ")
                    .replace(")", " ")
                    .replace(",", " ")
                    .replace(";", " ")
                    .replace("\"", " ")
                    .trim()
                if (cleanQuery.isNotBlank()) {
                    val encoded = java.net.URLEncoder.encode(cleanQuery, "UTF-8").replace("+", "%20")
                    queryParams.append("&or=(title.ilike.*$encoded*,artist.ilike.*$encoded*,album.ilike.*$encoded*,genre.ilike.*$encoded*)")
                }
            }
            queryParams.append("&order=created_at.desc&limit=300")

            var url = "$baseUrl/rest/v1/songs?$queryParams"
            val requestBuilder = Request.Builder()
                .url(url)
                .header("apikey", SupabaseConfig.getSupabaseAnonKey())
                .header("Authorization", "Bearer ${SupabaseConfig.getSupabaseAnonKey()}")
            if (!effectiveToken.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-Auth", effectiveToken)
            }
            var request = requestBuilder.build()
            var response = httpClient.newCall(request).execute()

            // Fallback 1: If order=created_at.desc fails with 400 (created_at column doesn't exist), retry without order
            if (!response.isSuccessful && response.code == 400) {
                response.close()
                val fallbackParams = StringBuilder("select=*")
                if (!searchQuery.isNullOrBlank()) {
                    val cleanQuery = searchQuery.trim().replace("(", " ").replace(")", " ").replace(",", " ").trim()
                    if (cleanQuery.isNotBlank()) {
                        val encoded = java.net.URLEncoder.encode(cleanQuery, "UTF-8").replace("+", "%20")
                        fallbackParams.append("&or=(title.ilike.*$encoded*,artist.ilike.*$encoded*,album.ilike.*$encoded*,genre.ilike.*$encoded*)")
                    }
                }
                fallbackParams.append("&limit=300")
                url = "$baseUrl/rest/v1/songs?$fallbackParams"
                request = requestBuilder.url(url).build()
                response = httpClient.newCall(request).execute()
            }

            // Fallback 2: Broad select if still 400
            if (!response.isSuccessful && response.code == 400) {
                response.close()
                url = "$baseUrl/rest/v1/songs?select=*&limit=300"
                request = requestBuilder.url(url).build()
                response = httpClient.newCall(request).execute()
            }

            response.use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string() ?: ""
                    Log.e(TAG, "Error fetching admin songs HTTP ${resp.code}: $errBody")
                    // Fallback to fetchPublishedSongs if admin request failed
                    val pubRes = fetchPublishedSongs(limit = 300)
                    if (pubRes.isSuccess) {
                        return@withContext pubRes
                    }
                    return@withContext Result.failure(Exception("HTTP ${resp.code}: $errBody"))
                }
                val bodyStr = resp.body?.string() ?: "[]"
                val jsonArray = JSONArray(bodyStr)
                val songs = mutableListOf<Song>()
                for (i in 0 until jsonArray.length()) {
                    try {
                        songs.add(parseSongFromJson(jsonArray.getJSONObject(i)))
                    } catch (t: Throwable) {
                        Log.w(TAG, "Error parsing admin song at index $i: ${t.message}")
                    }
                }
                Result.success(songs)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching admin songs: ${e.message}", e)
            val pubRes = fetchPublishedSongs(limit = 300)
            if (pubRes.isSuccess) {
                return@withContext pubRes
            }
            Result.failure(e)
        }
    }

    fun parseSongRequestFromJson(obj: JSONObject): SongRequest {
        val id = obj.optString("id", "")
        val songId = when {
            obj.has("song_id") && !obj.isNull("song_id") && obj.optString("song_id").isNotBlank() -> obj.optString("song_id")
            obj.has("songId") && !obj.isNull("songId") && obj.optString("songId").isNotBlank() -> obj.optString("songId")
            else -> null
        }
        val songName = when {
            obj.has("song_title") && !obj.isNull("song_title") && obj.optString("song_title").isNotBlank() -> obj.optString("song_title")
            obj.has("song_name") && !obj.isNull("song_name") && obj.optString("song_name").isNotBlank() -> obj.optString("song_name")
            obj.has("title") && !obj.isNull("title") && obj.optString("title").isNotBlank() -> obj.optString("title")
            obj.has("name") && !obj.isNull("name") && obj.optString("name").isNotBlank() -> obj.optString("name")
            obj.has("song") && !obj.isNull("song") && obj.optString("song").isNotBlank() -> obj.optString("song")
            obj.has("track_name") && !obj.isNull("track_name") && obj.optString("track_name").isNotBlank() -> obj.optString("track_name")
            else -> ""
        }
        val artistName = when {
            obj.has("artist_name") && !obj.isNull("artist_name") && obj.optString("artist_name").isNotBlank() -> obj.optString("artist_name")
            obj.has("artist") && !obj.isNull("artist") && obj.optString("artist").isNotBlank() -> obj.optString("artist")
            obj.has("artist_title") && !obj.isNull("artist_title") && obj.optString("artist_title").isNotBlank() -> obj.optString("artist_title")
            else -> ""
        }
        val message = when {
            obj.has("message") && !obj.isNull("message") -> obj.optString("message")
            obj.has("notes") && !obj.isNull("notes") -> obj.optString("notes")
            obj.has("description") && !obj.isNull("description") -> obj.optString("description")
            obj.has("details") && !obj.isNull("details") -> obj.optString("details")
            obj.has("comment") && !obj.isNull("comment") -> obj.optString("comment")
            else -> ""
        }
        val userId = when {
            obj.has("user_id") && !obj.isNull("user_id") && obj.optString("user_id").isNotBlank() -> obj.optString("user_id")
            obj.has("userId") && !obj.isNull("userId") && obj.optString("userId").isNotBlank() -> obj.optString("userId")
            obj.has("user") && !obj.isNull("user") && obj.optString("user").isNotBlank() -> obj.optString("user")
            else -> null
        }
        val userEmail = when {
            obj.has("user_email") && !obj.isNull("user_email") && obj.optString("user_email").isNotBlank() -> obj.optString("user_email")
            obj.has("email") && !obj.isNull("email") && obj.optString("email").isNotBlank() -> obj.optString("email")
            obj.has("userEmail") && !obj.isNull("userEmail") && obj.optString("userEmail").isNotBlank() -> obj.optString("userEmail")
            else -> null
        }
        val status = obj.optString("status", "pending")
        val createdAt = obj.optString("created_at", "")
        val coverUrl = when {
            obj.has("cover_url") && !obj.isNull("cover_url") && obj.optString("cover_url").isNotBlank() -> obj.optString("cover_url")
            obj.has("cover") && !obj.isNull("cover") && obj.optString("cover").isNotBlank() -> obj.optString("cover")
            else -> null
        }

        return SongRequest(
            id = id,
            songId = songId,
            songName = songName,
            artistName = artistName,
            message = message,
            userId = userId,
            userEmail = userEmail,
            status = status,
            createdAt = createdAt,
            coverUrl = coverUrl
        )
    }

    /**
     * Submits a user song request to Supabase public.song_requests table.
     * Open to all users: guests, signed-out, and signed-in.
     * Accurately associates the requested song reference and metadata.
     */
    suspend fun submitSongRequest(
        songName: String,
        artistName: String,
        message: String,
        userId: String?,
        userEmail: String?,
        songId: String? = null
    ): Result<SongRequest> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured yet."))
        }

        val trimmedSong = songName.trim()
        val trimmedArtist = artistName.trim()
        val trimmedMsg = message.trim()
        val trimmedUid = userId?.trim()
        val trimmedEmail = userEmail?.trim()
        val trimmedSongId = songId?.trim()?.takeIf { it.isNotBlank() }

        // Candidate payload variations in priority order to adapt to verified schema column names
        val candidatePayloads = mutableListOf<JSONObject>().apply {
            // Variant 1: Exact live schema (song_title, artist_name, song_id, message, user_id, status)
            add(JSONObject().apply {
                put("song_title", trimmedSong)
                if (trimmedArtist.isNotBlank()) put("artist_name", trimmedArtist)
                if (!trimmedSongId.isNullOrBlank()) put("song_id", trimmedSongId)
                if (trimmedMsg.isNotBlank()) put("message", trimmedMsg)
                if (!trimmedUid.isNullOrBlank()) put("user_id", trimmedUid)
                put("status", "pending")
            })
            // Variant 2: song_title & artist_name with song_id without user_id
            add(JSONObject().apply {
                put("song_title", trimmedSong)
                if (trimmedArtist.isNotBlank()) put("artist_name", trimmedArtist)
                if (!trimmedSongId.isNullOrBlank()) put("song_id", trimmedSongId)
                if (trimmedMsg.isNotBlank()) put("message", trimmedMsg)
                put("status", "pending")
            })
            // Variant 3: Extended schema (song_name, song_title, artist_name, user_email)
            add(JSONObject().apply {
                put("song_title", trimmedSong)
                put("song_name", trimmedSong)
                if (trimmedArtist.isNotBlank()) put("artist_name", trimmedArtist)
                if (!trimmedSongId.isNullOrBlank()) put("song_id", trimmedSongId)
                if (trimmedMsg.isNotBlank()) put("message", trimmedMsg)
                if (!trimmedUid.isNullOrBlank()) put("user_id", trimmedUid)
                if (!trimmedEmail.isNullOrBlank()) put("user_email", trimmedEmail)
                put("status", "pending")
            })
            // Variant 4: Standard title & artist
            add(JSONObject().apply {
                put("title", trimmedSong)
                if (trimmedArtist.isNotBlank()) put("artist", trimmedArtist)
                if (!trimmedSongId.isNullOrBlank()) put("song_id", trimmedSongId)
                if (trimmedMsg.isNotBlank()) put("message", trimmedMsg)
                if (!trimmedUid.isNullOrBlank()) put("user_id", trimmedUid)
                put("status", "pending")
            })
            // Variant 5: Minimal song_title only
            add(JSONObject().apply {
                put("song_title", trimmedSong)
                if (trimmedArtist.isNotBlank()) put("artist_name", trimmedArtist)
                if (!trimmedSongId.isNullOrBlank()) put("song_id", trimmedSongId)
                put("status", "pending")
            })
        }

        var lastErrorMsg: String? = null
        for (payload in candidatePayloads) {
            try {
                val url = "$baseUrl/rest/v1/song_requests"
                val request = Request.Builder()
                    .url(url)
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer $anonKey")
                    .header("Content-Type", "application/json")
                    .header("Prefer", "return=representation")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string() ?: ""
                    if (response.isSuccessful) {
                        if (bodyStr.startsWith("[")) {
                            val arr = JSONArray(bodyStr)
                            if (arr.length() > 0) {
                                return@withContext Result.success(parseSongRequestFromJson(arr.getJSONObject(0)))
                            }
                        } else if (bodyStr.startsWith("{")) {
                            return@withContext Result.success(parseSongRequestFromJson(JSONObject(bodyStr)))
                        }
                        val nowStr = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date())
                        return@withContext Result.success(
                            SongRequest(
                                id = java.util.UUID.randomUUID().toString(),
                                songId = trimmedSongId,
                                songName = trimmedSong,
                                artistName = trimmedArtist,
                                message = trimmedMsg,
                                userId = trimmedUid,
                                userEmail = trimmedEmail,
                                status = "pending",
                                createdAt = nowStr
                            )
                        )
                    }

                    // If it's a column schema error (PGRST204 or column not found), seamlessly try next candidate
                    val isSchemaError = response.code == 400 && (bodyStr.contains("PGRST204") || bodyStr.contains("Could not find the") || bodyStr.contains("schema cache"))
                    if (isSchemaError) {
                        Log.w(TAG, "submitSongRequest schema mismatch with payload keys ${payload.names()}, trying next schema variation...")
                        lastErrorMsg = bodyStr
                        return@use
                    } else {
                        Log.e(TAG, "submitSongRequest failed: HTTP ${response.code} $bodyStr")
                        val errorMsg = try {
                            val obj = JSONObject(bodyStr)
                            obj.optString("message", "Error ${response.code}: $bodyStr")
                        } catch (_: Throwable) {
                            "Error ${response.code}: $bodyStr"
                        }
                        lastErrorMsg = errorMsg
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "submitSongRequest candidate payload failed: ${e.message}")
                lastErrorMsg = e.message
            }
        }

        val finalError = lastErrorMsg ?: "Failed to submit song request to Supabase"
        Log.e(TAG, "All candidate payloads for submitSongRequest failed: $finalError")
        Result.failure(Exception(finalError))
    }

    /**
     * Admin only: Fetches all song requests with optional status filtering and search.
     */
    suspend fun fetchSongRequests(
        filterStatus: String? = null,
        searchQuery: String? = null,
        firebaseIdToken: String? = null
    ): Result<List<SongRequest>> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (adminCheck.isFailure) {
            return@withContext Result.failure(adminCheck.exceptionOrNull() ?: SecurityException("Admin authorization required to fetch requests"))
        }

        try {
            val queryParams = StringBuilder("select=*&order=created_at.desc&limit=150")
            if (!filterStatus.isNullOrBlank() && !filterStatus.equals("all", ignoreCase = true)) {
                queryParams.append("&status=eq.${filterStatus.trim().lowercase()}")
            }

            val url = "$baseUrl/rest/v1/song_requests?$queryParams"
            val effectiveToken = firebaseIdToken ?: adminCheck.getOrNull()
            val requestBuilder = Request.Builder()
                .url(url)
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $anonKey")
            if (!effectiveToken.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-Auth", effectiveToken)
            }
            val request = requestBuilder.build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errBody = response.body?.string() ?: ""
                    return@withContext Result.failure(Exception("HTTP ${response.code}: $errBody"))
                }
                val bodyStr = response.body?.string() ?: "[]"
                val jsonArray = JSONArray(bodyStr)
                val list = mutableListOf<SongRequest>()
                for (i in 0 until jsonArray.length()) {
                    list.add(parseSongRequestFromJson(jsonArray.getJSONObject(i)))
                }

                // In-memory filter for searchQuery to guarantee compatibility across all column naming variants
                val filtered = if (!searchQuery.isNullOrBlank()) {
                    val query = searchQuery.trim()
                    list.filter { req ->
                        req.songName.contains(query, ignoreCase = true) ||
                        req.artistName.contains(query, ignoreCase = true) ||
                        (req.userEmail?.contains(query, ignoreCase = true) == true) ||
                        req.message.contains(query, ignoreCase = true)
                    }
                } else {
                    list
                }

                Result.success(filtered)
            }
        } catch (e: Exception) {
            Log.e(TAG, "fetchSongRequests error: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Admin only: Updates a song request status (e.g. 'approved', 'rejected', 'pending').
     */
    suspend fun updateSongRequestStatus(
        requestId: String,
        newStatus: String,
        firebaseIdToken: String? = null
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (adminCheck.isFailure) {
            return@withContext Result.failure(adminCheck.exceptionOrNull() ?: SecurityException("Admin authorization required to update request"))
        }

        try {
            val payload = JSONObject().apply {
                put("status", newStatus.trim().lowercase())
            }
            val url = "$baseUrl/rest/v1/song_requests?id=eq.$requestId"
            val effectiveToken = firebaseIdToken ?: adminCheck.getOrNull()
            val requestBuilder = Request.Builder()
                .url(url)
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $anonKey")
                .header("Content-Type", "application/json")
            if (!effectiveToken.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-Auth", effectiveToken)
            }
            val request = requestBuilder.patch(payload.toString().toRequestBody(jsonMediaType)).build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(true)
                } else {
                    val bodyStr = response.body?.string() ?: ""
                    Result.failure(Exception("HTTP ${response.code}: $bodyStr"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "updateSongRequestStatus error: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Admin only: Deletes a song request.
     */
    suspend fun deleteSongRequest(
        requestId: String,
        firebaseIdToken: String? = null
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/')
        val anonKey = SupabaseConfig.getSupabaseAnonKey()
        if (!SupabaseConfig.isConfigured()) {
            return@withContext Result.failure(Exception("Supabase is not configured."))
        }

        val adminCheck = com.example.firebase.FirebaseManager.verifyAdminAuthorization()
        if (adminCheck.isFailure) {
            return@withContext Result.failure(adminCheck.exceptionOrNull() ?: SecurityException("Admin authorization required to delete request"))
        }

        try {
            val url = "$baseUrl/rest/v1/song_requests?id=eq.$requestId"
            val effectiveToken = firebaseIdToken ?: adminCheck.getOrNull()
            val requestBuilder = Request.Builder()
                .url(url)
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $anonKey")
            if (!effectiveToken.isNullOrBlank()) {
                requestBuilder.header("X-Firebase-Auth", effectiveToken)
            }
            val request = requestBuilder.delete().build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(true)
                } else {
                    val bodyStr = response.body?.string() ?: ""
                    Result.failure(Exception("HTTP ${response.code}: $bodyStr"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "deleteSongRequest error: ${e.message}", e)
            Result.failure(e)
        }
    }
}
