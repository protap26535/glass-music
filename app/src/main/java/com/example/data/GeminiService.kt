package com.example.data

import com.example.BuildConfig
import com.example.util.LrcParser
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

sealed interface GeminiLyricsResult {
    data class Success(
        val isSynced: Boolean,
        val lyricsText: String
    ) : GeminiLyricsResult

    data class NotFound(
        val reason: String
    ) : GeminiLyricsResult

    data class Error(
        val reason: String,
        val isRetryable: Boolean = false
    ) : GeminiLyricsResult
}

internal data class GeminiHttpResponse(
    val statusCode: Int,
    val body: String
)

internal fun interface GeminiHttpTransport {
    fun postGenerateContent(url: String, jsonBody: String): GeminiHttpResponse
}

object GeminiService {
    private const val TAG = "GeminiService"
    private val SUPPORTED_MODELS = listOf("gemini-3.8-flash", "gemini-3.5-flash", "gemini-2.5-flash")
    private val SUGGESTED_MODEL_REGEX = Regex("""(?:use|try)\s+models/([a-zA-Z0-9._-]+)""", RegexOption.IGNORE_CASE)

    private val moshi: Moshi = Moshi.Builder().build()
    private val jsonMapAdapter: JsonAdapter<Map<String, Any?>> = moshi.adapter(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val defaultTransport = GeminiHttpTransport { url, jsonBody ->
        val requestBody = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(url)
            .post(requestBody)
            .build()
        client.newCall(request).execute().use { response ->
            GeminiHttpResponse(
                statusCode = response.code,
                body = response.body?.string() ?: ""
            )
        }
    }

    internal var httpTransport: GeminiHttpTransport = defaultTransport
    internal var apiKeyProvider: () -> String = { readApiKeyFromBuildConfig() }
    internal var retryDelayMsProvider: (Int) -> Long = { attempt -> attempt * 900L }

    internal fun resetTestingOverrides() {
        httpTransport = defaultTransport
        apiKeyProvider = { readApiKeyFromBuildConfig() }
        retryDelayMsProvider = { attempt -> attempt * 900L }
    }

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

    private fun logDebug(msg: String) {
        try {
            android.util.Log.d(TAG, msg)
        } catch (_: Throwable) {
        }
    }

    private fun logWarn(msg: String) {
        try {
            android.util.Log.w(TAG, msg)
        } catch (_: Throwable) {
        }
    }

    private fun logError(msg: String, tr: Throwable? = null) {
        try {
            android.util.Log.e(TAG, msg, tr)
        } catch (_: Throwable) {
        }
    }

    private fun readApiKeyFromBuildConfig(): String {
        return try {
            BuildConfig.GEMINI_API_KEY.trim()
        } catch (e: Throwable) {
            logError("Failed to read GEMINI_API_KEY from BuildConfig: ${e.message}")
            ""
        }
    }

    private fun getApiKey(): String = apiKeyProvider().trim()

    private fun isKeyMissing(apiKey: String): Boolean {
        return apiKey.isBlank() ||
            apiKey == "MY_GEMINI_API_KEY" ||
            apiKey.equals("null", ignoreCase = true)
    }

    suspend fun fetchLyricsResult(title: String, artist: String): GeminiLyricsResult = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        if (cleanTitle.isBlank() ||
            cleanTitle.equals("Unknown", ignoreCase = true) ||
            cleanTitle.equals("Unknown Title", ignoreCase = true)
        ) {
            return@withContext GeminiLyricsResult.NotFound("Track title is missing, so accurate lyrics cannot be identified.")
        }

        val apiKey = getApiKey()
        if (isKeyMissing(apiKey)) {
            logWarn("Gemini API key is not configured. Skipping AI lyrics generation.")
            return@withContext GeminiLyricsResult.Error(
                reason = "AI lyrics service is not configured. Add GEMINI_API_KEY in Secrets to enable AI lyrics.",
                isRetryable = false
            )
        }

        val artistDescriptor = if (
            cleanArtist.isBlank() ||
            cleanArtist.equals("Unknown Artist", ignoreCase = true) ||
            cleanArtist.equals("Online Artist", ignoreCase = true)
        ) {
            "the original performing artist (artist metadata unavailable)"
        } else {
            "\"$cleanArtist\""
        }

        val prompt = """
            Retrieve the actual lyrics for the real song titled "$cleanTitle" by $artistDescriptor.
            Strict accuracy rules:
            1. Only return real, verified lyrics belonging to "$cleanTitle" by $artistDescriptor.
            2. NEVER invent, fabricate, guess, or write placeholder/synthetic lyrics if you do not know the actual lyrics, or if the track is instrumental, or if the song cannot be confidently identified.
            3. If synchronized [mm:ss.xx] LRC lyrics for this exact recording are accurately known, provide them with "isSynced": true; otherwise provide accurate plain-text lyrics with "isSynced": false.
            4. If the actual lyrics are unknown or unavailable, set "found": false, "isSynced": false, and "lyricsText": "".
            Return strictly a raw JSON object (no markdown fences) with exact keys:
            {
              "found": true or false,
              "isSynced": true or false,
              "lyricsText": "lyrics string or empty string"
            }
        """.trimIndent()

        return@withContext when (val callResult = makeGeminiCall(apiKey, prompt, useJsonMimeType = true)) {
            is ApiCallResult.Success -> parseLyricsJsonResponse(callResult.text, cleanTitle)
            is ApiCallResult.Failure -> GeminiLyricsResult.Error(callResult.reason, callResult.isRetryable)
        }
    }

    suspend fun fetchLyricsOnline(title: String, artist: String): GeminiLyricsResponse? {
        return when (val res = fetchLyricsResult(title, artist)) {
            is GeminiLyricsResult.Success -> GeminiLyricsResponse(res.isSynced, res.lyricsText)
            is GeminiLyricsResult.NotFound, is GeminiLyricsResult.Error -> null
        }
    }

    internal fun parseLyricsJsonResponse(responseText: String, expectedTitle: String): GeminiLyricsResult {
        return try {
            val cleanJson = cleanResponseJson(responseText)
            if (cleanJson.isBlank()) {
                return GeminiLyricsResult.Error("AI service returned an empty response.", isRetryable = true)
            }
            val jsonMap = jsonMapAdapter.fromJson(cleanJson)
                ?: return GeminiLyricsResult.Error("Unable to parse lyrics response from AI service.", isRetryable = true)
            val found = (jsonMap["found"] as? Boolean) ?: true
            val rawLyricsText = (jsonMap["lyricsText"] as? String)?.trim().orEmpty()

            if (!found || rawLyricsText.isBlank()) {
                return GeminiLyricsResult.NotFound(
                    "Verified lyrics could not be found for \"$expectedTitle\"."
                )
            }

            if (isFabricatedOrRefusalText(rawLyricsText)) {
                return GeminiLyricsResult.NotFound(
                    "No verified lyrics available for \"$expectedTitle\"."
                )
            }

            val parsed = LrcParser.parse(rawLyricsText)
            val finalSynced = parsed.isSynced && parsed.lrcLines.isNotEmpty()
            val normalizedText = if (finalSynced) rawLyricsText else parsed.lyricsText
            if (LyricsContentValidator.isPlaceholderOrErrorText(normalizedText) ||
                normalizedText.length < 12
            ) {
                return GeminiLyricsResult.NotFound(
                    "No verified lyrics available for \"$expectedTitle\"."
                )
            }

            GeminiLyricsResult.Success(
                isSynced = finalSynced,
                lyricsText = normalizedText
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError("Failed to parse Gemini lyrics JSON: ${e.message}", e)
            GeminiLyricsResult.Error("Unable to parse lyrics response from AI service.", isRetryable = true)
        }
    }

    private fun isFabricatedOrRefusalText(text: String): Boolean {
        val lower = text.trim().lowercase()
        if (LyricsContentValidator.isPlaceholderOrErrorText(lower)) return true
        val refusalSnippets = listOf(
            "lyrics not found",
            "lyrics are not available",
            "lyrics are unavailable",
            "cannot provide the lyrics",
            "unable to provide lyrics",
            "i don't have the lyrics",
            "i do not have the lyrics",
            "as an ai",
            "copyrighted lyrics",
            "instrumental track"
        )
        return refusalSnippets.any { lower.contains(it) } && lower.lines().size <= 3
    }

    suspend fun fetchArtistMetadataOnline(title: String, artist: String): GeminiArtistResponse? = withContext(Dispatchers.IO) {
        val apiKey = getApiKey()
        if (isKeyMissing(apiKey)) {
            logWarn("Gemini API key is not configured. Skipping online metadata search.")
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
            val callResult = makeGeminiCall(apiKey, prompt, useJsonMimeType = true)
            if (callResult !is ApiCallResult.Success) return@withContext null
            val cleanJson = cleanResponseJson(callResult.text)
            val jsonMap = jsonMapAdapter.fromJson(cleanJson) ?: return@withContext null
            GeminiArtistResponse(
                bio = (jsonMap["bio"] as? String)?.takeIf { it.isNotBlank() } ?: "Local independent artist",
                genre = (jsonMap["genre"] as? String)?.takeIf { it.isNotBlank() } ?: "Acoustic",
                releaseYear = (jsonMap["releaseYear"] as? Number)?.toInt() ?: 2026,
                imageUrl = (jsonMap["imageUrl"] as? String)?.takeIf { it.isNotEmpty() }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError("Error fetching artist metadata via Gemini: ${e.message}", e)
            null
        }
    }

    private sealed interface ApiCallResult {
        data class Success(val text: String) : ApiCallResult
        data class Failure(val reason: String, val isRetryable: Boolean) : ApiCallResult
    }

    private suspend fun makeGeminiCall(
        apiKey: String,
        prompt: String,
        useJsonMimeType: Boolean
    ): ApiCallResult {
        val generationConfig = buildMap<String, Any> {
            put("temperature", 0.2)
            if (useJsonMimeType) {
                put("responseMimeType", "application/json")
            }
        }
        val requestPayload = mapOf(
            "contents" to listOf(
                mapOf("parts" to listOf(mapOf("text" to prompt)))
            ),
            "generationConfig" to generationConfig
        )
        val jsonBody = jsonMapAdapter.toJson(requestPayload)

        var lastFailure = ApiCallResult.Failure("Unable to reach AI lyrics service.", isRetryable = true)

        val modelsQueue = ArrayDeque(SUPPORTED_MODELS)
        val attemptedModels = mutableSetOf<String>()

        while (modelsQueue.isNotEmpty()) {
            val model = modelsQueue.removeFirst()
            if (!attemptedModels.add(model)) continue
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val maxAttempts = 2

            for (attempt in 1..maxAttempts) {
                try {
                    logDebug("Calling Gemini model=$model (attempt $attempt of $maxAttempts)...")
                    val response = httpTransport.postGenerateContent(url, jsonBody)
                    val code = response.statusCode
                    val body = response.body

                    if (code in 200..299) {
                        if (body.isBlank()) {
                            lastFailure = ApiCallResult.Failure("AI service returned an empty response.", isRetryable = true)
                            continue
                        }
                        val root = jsonMapAdapter.fromJson(body)
                        val candidates = root?.get("candidates") as? List<*>
                        val firstCandidate = candidates?.firstOrNull() as? Map<*, *>
                        val finishReason = firstCandidate?.get("finishReason") as? String ?: ""
                        val content = firstCandidate?.get("content") as? Map<*, *>
                        val parts = content?.get("parts") as? List<*>
                        val firstPart = parts?.firstOrNull() as? Map<*, *>
                        val extractedText = (firstPart?.get("text") as? String)?.trim().orEmpty()

                        if (extractedText.isNotBlank()) {
                            return ApiCallResult.Success(extractedText)
                        }

                        if (finishReason.equals("RECITATION", ignoreCase = true) ||
                            finishReason.equals("SAFETY", ignoreCase = true)
                        ) {
                            return ApiCallResult.Failure(
                                "Lyrics could not be generated for this track due to content restrictions.",
                                isRetryable = false
                            )
                        }
                        lastFailure = ApiCallResult.Failure("AI service returned no lyrics content.", isRetryable = true)
                    } else {
                        logError("Gemini API call failed with code=$code, model=$model, body=$body")
                        when (code) {
                            401, 403 -> {
                                return ApiCallResult.Failure(
                                    "Invalid or unauthorized Gemini API key (HTTP $code).",
                                    isRetryable = false
                                )
                            }
                            400 -> {
                                return ApiCallResult.Failure(
                                    "Invalid request to AI lyrics service (HTTP 400).",
                                    isRetryable = false
                                )
                            }
                            404 -> {
                                // Enqueue any replacement model suggested by the API before trying remaining fallbacks
                                SUGGESTED_MODEL_REGEX.findAll(body)
                                    .map { it.groupValues[1] }
                                    .filter { it != model && it !in attemptedModels && it !in modelsQueue }
                                    .toList()
                                    .asReversed()
                                    .forEach { suggested -> modelsQueue.addFirst(suggested) }
                                lastFailure = ApiCallResult.Failure(
                                    "AI lyrics model unavailable (HTTP 404).",
                                    isRetryable = false
                                )
                                break
                            }
                            429 -> {
                                lastFailure = ApiCallResult.Failure(
                                    "AI lyrics rate limit exceeded. Please wait a moment and try again.",
                                    isRetryable = true
                                )
                            }
                            else -> {
                                lastFailure = ApiCallResult.Failure(
                                    "AI lyrics service error (HTTP $code). Please try again.",
                                    isRetryable = code >= 500
                                )
                            }
                        }
                        if (attempt < maxAttempts) {
                            val waitMs = retryDelayMsProvider(attempt)
                            if (waitMs > 0) delay(waitMs)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SocketTimeoutException) {
                    logWarn("Gemini request timed out on attempt $attempt: ${e.message}")
                    lastFailure = ApiCallResult.Failure(
                        "AI lyrics request timed out. Please check your internet connection.",
                        isRetryable = true
                    )
                    if (attempt < maxAttempts) {
                        val waitMs = retryDelayMsProvider(attempt)
                        if (waitMs > 0) delay(waitMs)
                    }
                } catch (e: UnknownHostException) {
                    logWarn("Network unreachable for Gemini: ${e.message}")
                    return ApiCallResult.Failure(
                        "No internet connection. Please connect and try again.",
                        isRetryable = true
                    )
                } catch (e: IOException) {
                    logWarn("Network I/O error calling Gemini: ${e.message}")
                    lastFailure = ApiCallResult.Failure(
                        "Network error while contacting AI lyrics service.",
                        isRetryable = true
                    )
                    if (attempt < maxAttempts) {
                        val waitMs = retryDelayMsProvider(attempt)
                        if (waitMs > 0) delay(waitMs)
                    }
                } catch (e: Exception) {
                    logError("Unexpected Gemini error: ${e.message}", e)
                    lastFailure = ApiCallResult.Failure(
                        "Unexpected error while fetching AI lyrics: ${e.message ?: "Unknown error"}",
                        isRetryable = true
                    )
                    break
                }
            }
        }

        return lastFailure
    }

    internal fun cleanResponseJson(text: String): String {
        var clean = text.trim()
        if (clean.startsWith("```json", ignoreCase = true)) {
            clean = clean.removePrefix("```json")
        } else if (clean.startsWith("```")) {
            clean = clean.removePrefix("```")
        }
        if (clean.endsWith("```")) {
            clean = clean.removeSuffix("```")
        }
        clean = clean.trim()
        val firstBrace = clean.indexOf('{')
        val lastBrace = clean.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            clean = clean.substring(firstBrace, lastBrace + 1)
        }
        return clean.trim()
    }
}
