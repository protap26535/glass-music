package com.example.ui

import com.example.data.GeminiLyricsResult
import com.example.data.LyricsContentValidator
import com.example.data.LyricsLookupResult
import com.example.data.LyricsSource
import com.example.data.LyricsUiState
import com.example.data.Song
import com.example.util.LrcParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Coordinates lyrics availability detection, loading states, AI generation,
 * caching/persistence, and race-free song switching for the player UI.
 */
class LyricsCoordinator(
    private val scope: CoroutineScope,
    private val resolveLyrics: suspend (Song) -> LyricsLookupResult,
    private val aiLyricsGenerator: suspend (title: String, artist: String) -> GeminiLyricsResult,
    private val saveLocalLyrics: suspend (Song, String, Boolean) -> Boolean,
    private val clearLocalCache: suspend (Song) -> Unit,
    private val saveBackendLyrics: (suspend (Song, String, Boolean) -> Song?)? = null,
    private val onSongUpdated: ((Song) -> Unit)? = null,
    private val generationTimeoutMs: Long = 45_000L
) {
    private val _lyricsUiState = MutableStateFlow<LyricsUiState>(LyricsUiState.Idle)
    val lyricsUiState: StateFlow<LyricsUiState> = _lyricsUiState.asStateFlow()

    private val _currentLyrics = MutableStateFlow("No song playing")
    val currentLyrics: StateFlow<String> = _currentLyrics.asStateFlow()

    private val _isLyricsSynced = MutableStateFlow(false)
    val isLyricsSynced: StateFlow<Boolean> = _isLyricsSynced.asStateFlow()

    private val _lrcLines = MutableStateFlow<List<LrcLine>>(emptyList())
    val lrcLines: StateFlow<List<LrcLine>> = _lrcLines.asStateFlow()

    private val _isGeneratingLyrics = MutableStateFlow(false)
    val isGeneratingLyrics: StateFlow<Boolean> = _isGeneratingLyrics.asStateFlow()

    private val _lyricsError = MutableStateFlow<String?>(null)
    val lyricsError: StateFlow<String?> = _lyricsError.asStateFlow()

    private var fetchJob: Job? = null
    private var generateJob: Job? = null
    private var currentSongKey: String? = null
    private var currentSongRef: Song? = null

    fun onActiveSongChanged(song: Song?, forceRefresh: Boolean = false) {
        if (song == null) {
            fetchJob?.cancel()
            generateJob?.cancel()
            currentSongKey = null
            currentSongRef = null
            _isGeneratingLyrics.value = false
            _lyricsError.value = null
            _currentLyrics.value = "No song playing"
            _isLyricsSynced.value = false
            _lrcLines.value = emptyList()
            _lyricsUiState.value = LyricsUiState.Idle
            return
        }

        val songKey = LyricsContentValidator.buildSongLyricsKey(song)
        currentSongRef = song

        // Avoid redundant repeated DB/network requests if already loaded/loading for the same song
        if (!forceRefresh && currentSongKey == songKey) {
            val state = _lyricsUiState.value
            if (state !is LyricsUiState.Idle) {
                return
            }
        }

        currentSongKey = songKey
        fetchJob?.cancel()
        if (generateJob?.isActive == true) {
            generateJob?.cancel()
            _isGeneratingLyrics.value = false
        }

        fetchJob = scope.launch {
            _lyricsError.value = null
            _currentLyrics.value = "Searching lyrics..."
            _isLyricsSynced.value = false
            _lrcLines.value = emptyList()
            _lyricsUiState.value = LyricsUiState.Loading(songKey)

            try {
                val result = resolveLyrics(song)
                ensureActive()

                // Discard stale completion if active song changed during I/O
                if (currentSongKey != songKey) return@launch

                applyLookupResult(song, songKey, result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (currentSongKey != songKey) return@launch
                _currentLyrics.value = "Lyrics unavailable for this track."
                _isLyricsSynced.value = false
                _lrcLines.value = emptyList()
                _lyricsError.value = e.message ?: "Failed to check lyrics availability."
                _lyricsUiState.value = LyricsUiState.Empty(
                    songKey = songKey,
                    errorMessage = _lyricsError.value
                )
            }
        }
    }

    fun generateLyrics(song: Song, activeSongProvider: () -> Song?) {
        val songKey = LyricsContentValidator.buildSongLyricsKey(song)

        // Prevent multiple simultaneous generation requests cleanly
        if (!_isGeneratingLyrics.compareAndSet(false, true)) {
            return
        }

        // Cancel any in-flight availability check for the same song to avoid racing states
        fetchJob?.cancel()
        currentSongKey = songKey
        currentSongRef = song
        _lyricsError.value = null

        val launchedJob = scope.launch {
            try {
                // Always verify all existing lyrics sources BEFORE triggering AI generation
                val existing = resolveLyrics(song)
                ensureActive()

                if (existing is LyricsLookupResult.Found) {
                    if (isStillActiveSong(song, songKey, activeSongProvider)) {
                        applyLookupResult(song, songKey, existing)
                    }
                    return@launch
                }

                if (isStillActiveSong(song, songKey, activeSongProvider)) {
                    _currentLyrics.value = "Generating and fetching lyrics..."
                    _isLyricsSynced.value = false
                    _lrcLines.value = emptyList()
                    _lyricsUiState.value = LyricsUiState.Generating(songKey)
                }

                val aiResult = withTimeout(generationTimeoutMs) {
                    aiLyricsGenerator(song.title, song.artist)
                }
                ensureActive()

                when (aiResult) {
                    is GeminiLyricsResult.Success -> {
                        val parsed = LrcParser.parse(aiResult.lyricsText)
                        val isSynced = parsed.isSynced && parsed.lrcLines.isNotEmpty()
                        val displayText = if (isSynced) parsed.lyricsText else parsed.lyricsText
                        val storedText = if (isSynced) aiResult.lyricsText else parsed.lyricsText

                        if (!LyricsContentValidator.isValidLyricsContent(storedText)) {
                            if (isStillActiveSong(song, songKey, activeSongProvider)) {
                                applyEmptyFailure(songKey, "AI did not return valid lyrics for this track.")
                            }
                            return@launch
                        }

                        // Persist locally first so lyrics remain available across restarts
                        saveLocalLyrics(song, storedText, isSynced)

                        // Optionally persist to backend when supported & without overwriting existing URLs
                        val updatedSong = if (
                            song.isOnline &&
                            song.lyricsUrl.isNullOrBlank() &&
                            song.lyricsLrcUrl.isNullOrBlank()
                        ) {
                            saveBackendLyrics?.invoke(song, storedText, isSynced)
                        } else {
                            null
                        }

                        val activeTarget = updatedSong ?: song
                        val activeKey = LyricsContentValidator.buildSongLyricsKey(activeTarget)

                        if (isStillActiveSong(song, songKey, activeSongProvider)) {
                            currentSongKey = activeKey
                            currentSongRef = activeTarget
                            _lyricsError.value = null
                            _currentLyrics.value = displayText
                            _isLyricsSynced.value = isSynced
                            _lrcLines.value = parsed.lrcLines
                            _lyricsUiState.value = if (isSynced) {
                                LyricsUiState.SyncedAvailable(
                                    songKey = activeKey,
                                    lyricsText = displayText,
                                    lrcLines = parsed.lrcLines,
                                    source = LyricsSource.CACHE_OR_AI
                                )
                            } else {
                                LyricsUiState.StaticAvailable(
                                    songKey = activeKey,
                                    lyricsText = displayText,
                                    source = LyricsSource.CACHE_OR_AI
                                )
                            }
                        }

                        if (updatedSong != null) {
                            onSongUpdated?.invoke(updatedSong)
                        }
                    }

                    is GeminiLyricsResult.NotFound -> {
                        if (isStillActiveSong(song, songKey, activeSongProvider)) {
                            applyEmptyFailure(songKey, aiResult.reason)
                        }
                    }

                    is GeminiLyricsResult.Error -> {
                        if (isStillActiveSong(song, songKey, activeSongProvider)) {
                            applyEmptyFailure(songKey, aiResult.reason)
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                if (isStillActiveSong(song, songKey, activeSongProvider)) {
                    applyEmptyFailure(
                        songKey,
                        "AI lyrics request timed out. Please check your connection and try again."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isStillActiveSong(song, songKey, activeSongProvider)) {
                    applyEmptyFailure(
                        songKey,
                        e.message ?: "Failed to generate AI lyrics."
                    )
                }
            } finally {
                _isGeneratingLyrics.value = false
            }
        }
        generateJob = launchedJob
    }

    fun clearLyricsAndRefresh(song: Song, activeSongProvider: () -> Song?) {
        scope.launch {
            clearLocalCache(song)
            val active = activeSongProvider()
            if (active != null && (active.path == song.path || (active.id.isNotBlank() && active.id == song.id))) {
                onActiveSongChanged(active, forceRefresh = true)
            }
        }
    }

    private fun applyLookupResult(
        song: Song,
        songKey: String,
        result: LyricsLookupResult
    ) {
        when (result) {
            is LyricsLookupResult.Found -> {
                val parsed = result.parseResult
                val isSynced = parsed.isSynced && parsed.lrcLines.isNotEmpty()
                _lyricsError.value = null
                _currentLyrics.value = parsed.lyricsText
                _isLyricsSynced.value = isSynced
                _lrcLines.value = parsed.lrcLines
                _lyricsUiState.value = if (isSynced) {
                    LyricsUiState.SyncedAvailable(
                        songKey = songKey,
                        lyricsText = parsed.lyricsText,
                        lrcLines = parsed.lrcLines,
                        source = result.source
                    )
                } else {
                    LyricsUiState.StaticAvailable(
                        songKey = songKey,
                        lyricsText = parsed.lyricsText,
                        source = result.source
                    )
                }
            }

            is LyricsLookupResult.NotFound -> {
                val defaultMsg = if (song.isOnline) {
                    "Lyrics unavailable for this online track."
                } else {
                    "Lyrics unavailable for this track."
                }
                _currentLyrics.value = defaultMsg
                _isLyricsSynced.value = false
                _lrcLines.value = emptyList()
                _lyricsError.value = result.urlError
                _lyricsUiState.value = LyricsUiState.Empty(
                    songKey = songKey,
                    errorMessage = result.urlError
                )
            }
        }
    }

    private fun applyEmptyFailure(songKey: String, errorMessage: String) {
        _currentLyrics.value = "Lyrics unavailable for this track."
        _isLyricsSynced.value = false
        _lrcLines.value = emptyList()
        _lyricsError.value = errorMessage
        _lyricsUiState.value = LyricsUiState.Empty(
            songKey = songKey,
            errorMessage = errorMessage
        )
    }

    private fun isStillActiveSong(
        targetSong: Song,
        expectedKey: String,
        activeSongProvider: () -> Song?
    ): Boolean {
        val active = activeSongProvider() ?: return currentSongKey == expectedKey
        return active.path == targetSong.path ||
            (targetSong.id.isNotBlank() && active.id == targetSong.id)
    }
}
