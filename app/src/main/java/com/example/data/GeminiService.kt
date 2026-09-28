package com.example.data

import android.util.Log
import com.example.BuildConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

object GeminiService {
    private const val TAG = "GeminiService"
    
    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    data class GeminiLyricsResponse(
        val isSynced: Boolean,
        val lyricsText: String
    )

    data class GeminiArtistResponse(
        val bio: String,
        val genre: String,
        val releaseYear: Int,
        val imageUrl: String? = null
    )

    private fun getApiKey(): String {
        return try {
            // Retrieve key securely from BuildConfig injected via secrets
            BuildConfig.GEMINI_API_KEY
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read GEMINI_API_KEY from BuildConfig: ${e.message}")
            ""
        }
    }

    suspend fun fetchLyricsOnline(title: String, artist: String): GeminiLyricsResponse? = withContext(Dispatchers.IO) {
        val apiKey = getApiKey()
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            Log.w(TAG, "Gemini API key is not configured. Skipping online lyrics search.")
            return@withContext null
        }

        val prompt = """
            Search and fetch the lyrics of the song "$title" by "$artist".
            If synchronized lyrics in [mm:ss.xx] LRC format are available, output them in LRC format.
            If LRC format is unavailable, output standard lyrics.
            Return the result strictly as a JSON object with these fields:
            - "isSynced": a boolean indicating if LRC format with timestamps is provided.
            - "lyricsText": the string of lyrics.
            Do not wrap in markdown or block code syntax. Return raw JSON.
        """.trimIndent()

        try {
            val responseText = makeGeminiCall(apiKey, prompt) ?: return@withContext null
            val cleanJson = cleanResponseJson(responseText)
            val jsonObject = JSONObject(cleanJson)
            val isSynced = jsonObject.optBoolean("isSynced", false)
            val lyricsText = jsonObject.optString("lyricsText", "")
            if (lyricsText.isNotBlank()) {
                GeminiLyricsResponse(isSynced, lyricsText)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching lyrics via Gemini: ${e.message}", e)
            null
        }
    }

    suspend fun fetchArtistMetadataOnline(title: String, artist: String): GeminiArtistResponse? = withContext(Dispatchers.IO) {
        val apiKey = getApiKey()
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            Log.w(TAG, "Gemini API key is not configured. Skipping online metadata search.")
            return@withContext null
        }

        val prompt = """
            Provide metadata for the song "$title" by "$artist".
            We need a brief bio or description of the artist, the musical genre, and the original release year of this track.
            Provide a royalty-free Unsplash image URL that matches the artist's style or genre as "imageUrl" (e.g. static search like https://images.unsplash.com/... or a representative artist placeholder graphic).
            Return the result strictly as a JSON object with these fields:
            - "bio": short 1-2 sentence description of the artist.
            - "genre": primary genre.
            - "releaseYear": integer release year (use current/best estimate if unknown).
            - "imageUrl": representative visual image URL (or null).
            Do not wrap in markdown or block code syntax. Return raw JSON.
        """.trimIndent()

        try {
            val responseText = makeGeminiCall(apiKey, prompt) ?: return@withContext null
            val cleanJson = cleanResponseJson(responseText)
            val jsonObject = JSONObject(cleanJson)
            GeminiArtistResponse(
                bio = jsonObject.optString("bio", "Local independent artist"),
                genre = jsonObject.optString("genre", "Acoustic"),
                releaseYear = jsonObject.optInt("releaseYear", 2026),
                imageUrl = jsonObject.optString("imageUrl").takeIf { it.isNotEmpty() }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching artist metadata via Gemini: ${e.message}", e)
            null
        }
    }

    private fun makeGeminiCall(apiKey: String, prompt: String): String? {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key=$apiKey"
        
        // Construct standard Gemini content request JSON body
        val jsonBody = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply {
                            put("text", prompt)
                        })
                    })
                })
            })
        }

        val requestBody = jsonBody.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url(url)
            .post(requestBody)
            .build()

        val maxAttempts = 3
        var lastException: Exception? = null

        for (attempt in 1..maxAttempts) {
            try {
                Log.d(TAG, "Making Gemini API call (attempt $attempt of $maxAttempts)...")
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val errBody = response.body?.string() ?: ""
                        Log.e(TAG, "Gemini API call failed with code: ${response.code}, body: $errBody")
                        // If it's a non-recoverable error (like client issue 4xx, except maybe 429), return immediately
                        if (response.code in listOf(400, 401, 403, 404)) {
                            return null
                        }
                        if (attempt < maxAttempts) {
                            try {
                                Thread.sleep(attempt * 1000L)
                            } catch (ie: InterruptedException) {
                                Thread.currentThread().interrupt()
                                break
                            }
                            continue
                        }
                        return null
                    }
                    val body = response.body?.string() ?: return null
                    
                    // Extract text from standard candidate response
                    val root = JSONObject(body)
                    val candidates = root.optJSONArray("candidates")
                    val firstCandidate = candidates?.optJSONObject(0)
                    val content = firstCandidate?.optJSONObject("content")
                    val parts = content?.optJSONArray("parts")
                    return parts?.optJSONObject(0)?.optString("text")
                }
            } catch (e: Exception) {
                lastException = e
                Log.w(TAG, "Attempt $attempt failed with exception: ${e.message}")
                if (attempt < maxAttempts) {
                    try {
                        Thread.sleep(attempt * 1000L)
                    } catch (ie: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                }
            }
        }

        Log.e(TAG, "All $maxAttempts attempts to call Gemini API failed. Last error: ${lastException?.message}", lastException)
        return null
    }

    private fun cleanResponseJson(text: String): String {
        var clean = text.trim()
        if (clean.startsWith("```json")) {
            clean = clean.removePrefix("```json")
        } else if (clean.startsWith("```")) {
            clean = clean.removePrefix("```")
        }
        if (clean.endsWith("```")) {
            clean = clean.removeSuffix("```")
        }
        return clean.trim()
    }
}
