package com.example.data

import com.example.util.LrcParser
import kotlinx.coroutines.CancellationException

/**
 * Pure-Kotlin hybrid lyrics resolver responsible for:
 * 1. Checking all existing lyrics sources (user overrides, persisted cache, remote URLs with
 *    lyrics_lrc_url -> lyrics_url fallback, embedded audio tags, and local .lrc/.txt files).
 * 2. Filtering out sentinel/placeholder strings and HTML/JSON error pages.
 * 3. Saving and clearing persisted lyrics safely without overwriting existing lyrics.
 */
class HybridLyricsResolver(
    private val getOverrideByPath: suspend (String) -> SongOverrideEntity?,
    private val getCachedLyrics: suspend (String) -> LyricsCacheEntity?,
    private val cacheLyrics: suspend (LyricsCacheEntity) -> Unit,
    private val deleteCachedLyrics: suspend (String) -> Unit,
    private val readFileText: (String) -> String?,
    private val findLocalLyricsFile: (String) -> Pair<String, Boolean>?,
    private val extractEmbeddedLyrics: (String) -> String?,
    private val fetchUrlText: suspend (String) -> String?
) {

    suspend fun resolveLyrics(song: Song): LyricsLookupResult {
        // 1. User-linked local/online override (.lrc / .txt explicitly imported or linked)
        val override = getOverrideByPath(song.path)
            ?: song.id.takeIf { it.isNotBlank() && it != song.path }?.let { getOverrideByPath(it) }
        if (override != null) {
            if (!override.customLrcPath.isNullOrBlank()) {
                val customText = readFileText(override.customLrcPath)
                if (LyricsContentValidator.isValidLyricsContent(customText)) {
                    val text = customText!!
                    val parsed = LrcParser.parse(text)
                    return LyricsLookupResult.Found(text, parsed, LyricsSource.LOCAL_OVERRIDE)
                }
            }
            if (!song.isOnline) {
                val overriddenFileLyrics = findLocalLyricsFile(override.filePath)
                if (overriddenFileLyrics != null &&
                    LyricsContentValidator.isValidLyricsContent(overriddenFileLyrics.first)
                ) {
                    val parsed = LrcParser.parse(overriddenFileLyrics.first)
                    return LyricsLookupResult.Found(
                        rawText = overriddenFileLyrics.first,
                        parseResult = parsed,
                        source = LyricsSource.LOCAL_OVERRIDE
                    )
                }
            }
        }

        // 2. Persisted Room cache (offline copy of remote lyrics or saved AI-generated lyrics)
        val cached = getCachedLyrics(song.path)
            ?: song.id.takeIf { it.isNotBlank() && it != song.path }?.let { getCachedLyrics(it) }
        if (cached != null && LyricsContentValidator.isValidLyricsContent(cached.lyricsText)) {
            val parsed = LrcParser.parse(cached.lyricsText)
            return LyricsLookupResult.Found(
                rawText = cached.lyricsText,
                parseResult = parsed,
                source = LyricsSource.CACHE_OR_AI
            )
        }

        // 3. Remote lyrics URLs (try lyrics_lrc_url first, then fall back to lyrics_url)
        var lastUrlError: String? = null
        val urlCandidates = LyricsContentValidator.candidateLyricsUrls(song)
        for ((url, source) in urlCandidates) {
            val fetchedText = try {
                fetchUrlText(url)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (LyricsContentValidator.isValidLyricsContent(fetchedText)) {
                val text = fetchedText!!
                val parsed = LrcParser.parse(text)
                cacheLyrics(
                    LyricsCacheEntity(
                        songPath = song.path,
                        lyricsText = text,
                        isSynced = parsed.isSynced
                    )
                )
                return LyricsLookupResult.Found(text, parsed, source)
            } else {
                lastUrlError = "Unable to load lyrics from remote URL."
            }
        }

        // 4. Local audio sources (embedded tags + adjacent .lrc/.txt files)
        if (!song.isOnline) {
            val embedded = extractEmbeddedLyrics(song.path)
            if (LyricsContentValidator.isValidLyricsContent(embedded)) {
                val text = embedded!!
                val parsed = LrcParser.parse(text)
                return LyricsLookupResult.Found(text, parsed, LyricsSource.EMBEDDED)
            }

            val localLyrics = findLocalLyricsFile(song.path)
            if (localLyrics != null && LyricsContentValidator.isValidLyricsContent(localLyrics.first)) {
                val parsed = LrcParser.parse(localLyrics.first)
                return LyricsLookupResult.Found(localLyrics.first, parsed, LyricsSource.LOCAL_FILE)
            }
        }

        return LyricsLookupResult.NotFound(urlError = lastUrlError)
    }

    suspend fun hasExistingLyrics(song: Song): Boolean {
        return resolveLyrics(song) is LyricsLookupResult.Found
    }

    suspend fun saveGeneratedLyrics(song: Song, lyricsText: String, isSynced: Boolean): Boolean {
        if (!LyricsContentValidator.isValidLyricsContent(lyricsText)) {
            return false
        }
        cacheLyrics(
            LyricsCacheEntity(
                songPath = song.path,
                lyricsText = lyricsText,
                isSynced = isSynced
            )
        )
        return true
    }

    suspend fun clearCache(songPath: String, songId: String? = null) {
        deleteCachedLyrics(songPath)
        if (!songId.isNullOrBlank() && songId != songPath) {
            deleteCachedLyrics(songId)
        }
    }
}
