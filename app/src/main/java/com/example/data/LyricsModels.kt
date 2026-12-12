package com.example.data

import com.example.ui.LrcLine
import com.example.util.LrcParser

enum class LyricsSource {
    NONE,
    LOCAL_OVERRIDE,
    REMOTE_LRC_URL,
    REMOTE_LYRICS_URL,
    EMBEDDED,
    LOCAL_FILE,
    CACHE_OR_AI
}

sealed interface LyricsLookupResult {
    data class Found(
        val rawText: String,
        val parseResult: LrcParser.ParseResult,
        val source: LyricsSource
    ) : LyricsLookupResult

    data class NotFound(
        val urlError: String? = null
    ) : LyricsLookupResult
}

sealed interface LyricsUiState {
    data object Idle : LyricsUiState
    data class Loading(val songKey: String) : LyricsUiState
    data class SyncedAvailable(
        val songKey: String,
        val lyricsText: String,
        val lrcLines: List<LrcLine>,
        val source: LyricsSource
    ) : LyricsUiState

    data class StaticAvailable(
        val songKey: String,
        val lyricsText: String,
        val source: LyricsSource
    ) : LyricsUiState

    data class Empty(
        val songKey: String,
        val errorMessage: String? = null
    ) : LyricsUiState

    data class Generating(
        val songKey: String
    ) : LyricsUiState
}

object LyricsContentValidator {

    private val placeholderPhrases = setOf(
        "loading lyrics...",
        "searching lyrics...",
        "no song playing",
        "lyrics unavailable for this track.",
        "lyrics unavailable for this online track.",
        "no synchronized lyrics found",
        "no synchronized lyrics available.",
        "no lyrics available.",
        "generating and fetching lyrics...",
        "could not find lyrics online.",
        "null"
    )

    fun isPlaceholderOrErrorText(text: String?): Boolean {
        if (text.isNullOrBlank()) return true
        val trimmed = text.trim()
        val lower = trimmed.lowercase()
        if (lower in placeholderPhrases) return true
        if (lower.startsWith("failed to fetch lyrics:")) return true
        return false
    }

    fun isLikelyHtmlOrJsonError(text: String?): Boolean {
        if (text.isNullOrBlank()) return true
        val trimmed = text.trimStart()
        val lower = trimmed.lowercase()
        if (lower.startsWith("<!doctype html") ||
            lower.startsWith("<html") ||
            lower.startsWith("<?xml")
        ) {
            return true
        }
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            if (lower.contains("\"statuscode\"") ||
                lower.contains("\"error\"") && lower.contains("\"message\"")
            ) {
                return true
            }
        }
        return false
    }

    fun isValidLyricsContent(text: String?): Boolean {
        if (isPlaceholderOrErrorText(text) || isLikelyHtmlOrJsonError(text)) return false
        val parsed = LrcParser.parse(text!!)
        if (parsed.isSynced && parsed.lrcLines.isNotEmpty()) {
            return parsed.lrcLines.any { it.text.isNotBlank() } || parsed.lrcLines.isNotEmpty()
        }
        return !isPlaceholderOrErrorText(parsed.lyricsText)
    }

    fun normalizeLyricsUrl(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val trimmed = rawUrl.trim()
        if (trimmed.equals("null", ignoreCase = true) || trimmed.equals("undefined", ignoreCase = true)) {
            return null
        }
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        val cleanPath = trimmed.trimStart('/').removePrefix("lyrics/")
        if (cleanPath.isBlank()) return null
        return SupabaseStorageRouter.buildPublicUrl(
            project = SupabaseStorageRouter.PROJECT_4,
            bucket = "lyrics",
            cleanPath = cleanPath
        )
    }

    fun candidateLyricsUrls(song: Song): List<Pair<String, LyricsSource>> {
        val candidates = mutableListOf<Pair<String, LyricsSource>>()
        normalizeLyricsUrl(song.lyricsLrcUrl)?.let { url ->
            candidates.add(url to LyricsSource.REMOTE_LRC_URL)
        }
        normalizeLyricsUrl(song.lyricsUrl)?.let { url ->
            if (candidates.none { it.first == url }) {
                candidates.add(url to LyricsSource.REMOTE_LYRICS_URL)
            }
        }
        return candidates
    }

    fun buildSongLyricsKey(song: Song): String {
        return "${song.path}|${song.id}|${song.lyricsLrcUrl.orEmpty()}|${song.lyricsUrl.orEmpty()}"
    }
}
