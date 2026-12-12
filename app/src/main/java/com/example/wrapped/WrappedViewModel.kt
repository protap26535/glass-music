package com.example.wrapped

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@Immutable
data class WrappedUiState(
    val isVisible: Boolean = false,
    val showOverviewHub: Boolean = true,
    val scopeMode: String = "personal",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val recap: WrappedCombinedRecap? = null,
    val currentSlideIndex: Int = 0,
    val isHoldingPause: Boolean = false,
    val isMuted: Boolean = false,
    val selectedGenre: String? = null,
    val flippedArtistRanks: Set<Int> = emptySet(),
    val artistPackOpened: Boolean = false,
    val artistCarouselIndex: Int = 0,
    val top20SheetMode: Top20SheetMode? = null,
    val expandedSheetRank: Int? = null,
    val posterThemeIndex: Int = 0,
    val posterType: WrappedPosterType = WrappedPosterType.YEAR_SUMMARY,
    val activePreviewSong: WrappedTopSong? = null,
    val previewSecondsRemaining: Int = 0
) {
    fun activePlaybackPageKey(): String? {
        if (!isVisible) return null
        val periodKey = recap?.personal?.periodKey ?: "default"
        return if (showOverviewHub) {
            "overview:$scopeMode:$periodKey"
        } else {
            "slide:$scopeMode:$periodKey:$currentSlideIndex"
        }
    }
}

/**
 * Dedicated MVVM ViewModel / State holder driving the Glass Music Wrapped Overview Hub,
 * interactive 35-slide storytelling state, Top 20 sheets, 3D artist trading cards,
 * and poster theme switching.
 */
class WrappedViewModel(
    private val coordinator: WrappedCoordinator
) {
    private val _uiState = MutableStateFlow(WrappedUiState())
    val uiState: StateFlow<WrappedUiState> = _uiState.asStateFlow()

    val publicationStatus: StateFlow<WrappedPublicationStatus> = coordinator.publicationStatus
    val historyItems: StateFlow<List<WrappedHistoryItem>> = coordinator.historyItems
    val isHistoryLoading: StateFlow<Boolean> = coordinator.isHistoryLoading
    val diagnostics: StateFlow<WrappedDiagnosticsSummary> = coordinator.diagnostics
    val shouldShowGuestSignInReminder: StateFlow<Boolean> = coordinator.shouldShowGuestSignInReminder
    val guestMigrationStatus: StateFlow<GuestMigrationStatus> = coordinator.guestMigrationStatus

    fun dismissGuestSignInReminder() = coordinator.dismissGuestSignInReminder()

    fun refreshDiagnostics() = coordinator.refreshDiagnostics()

    fun forceSyncNow(onResult: ((Boolean, String) -> Unit)? = null) = coordinator.forceSyncNow(onResult)

    private fun updateStateWithLifecycleSync(transform: (WrappedUiState) -> WrappedUiState) {
        var previousKey: String? = null
        var nextKey: String? = null
        _uiState.update { prev ->
            previousKey = prev.activePlaybackPageKey()
            val updated = transform(prev)
            nextKey = updated.activePlaybackPageKey()
            if (previousKey != nextKey) {
                updated.copy(
                    activePreviewSong = null,
                    previewSecondsRemaining = 0
                )
            } else {
                updated
            }
        }
        if (previousKey != nextKey) {
            coordinator.onActiveWrappedPageChanged(nextKey)
        }
    }

    fun syncFromCoordinator(
        isVisible: Boolean,
        isLoading: Boolean,
        errorMessage: String?,
        recap: WrappedCombinedRecap?,
        scopeMode: String
    ) {
        updateStateWithLifecycleSync { prev ->
            val periodChanged = prev.recap?.personal?.periodKey != recap?.personal?.periodKey ||
                prev.scopeMode != scopeMode
            prev.copy(
                isVisible = isVisible,
                isLoading = isLoading,
                errorMessage = errorMessage,
                recap = recap,
                scopeMode = scopeMode,
                currentSlideIndex = if (periodChanged) 0 else prev.currentSlideIndex,
                selectedGenre = if (periodChanged) null else prev.selectedGenre,
                flippedArtistRanks = if (periodChanged) emptySet() else prev.flippedArtistRanks,
                artistPackOpened = if (periodChanged) false else prev.artistPackOpened,
                artistCarouselIndex = if (periodChanged) 0 else prev.artistCarouselIndex,
                top20SheetMode = if (!isVisible) null else prev.top20SheetMode,
                expandedSheetRank = if (!isVisible) null else prev.expandedSheetRank,
                posterType = when (recap?.personal?.periodType) {
                    WrappedPeriodType.QUARTERLY -> WrappedPosterType.QUARTERLY_SUMMARY
                    @Suppress("DEPRECATION")
                    WrappedPeriodType.MONTHLY -> WrappedPosterType.MONTHLY_SUMMARY
                    else -> WrappedPosterType.YEAR_SUMMARY
                }
            )
        }
    }

    fun openOverviewHub() {
        updateStateWithLifecycleSync { it.copy(showOverviewHub = true, top20SheetMode = null) }
    }

    fun startStoryFromSlide(index: Int = 0, scopeMode: String? = null) {
        if (scopeMode != null) {
            coordinator.switchStoryScope(scopeMode)
        }
        updateStateWithLifecycleSync {
            it.copy(
                showOverviewHub = false,
                currentSlideIndex = index.coerceAtLeast(0),
                isHoldingPause = false,
                top20SheetMode = null
            )
        }
    }

    fun goToSlide(index: Int, totalSlides: Int) {
        if (totalSlides <= 0) return
        updateStateWithLifecycleSync { it.copy(currentSlideIndex = index.coerceIn(0, totalSlides - 1)) }
    }

    fun nextSlide(totalSlides: Int) {
        val current = _uiState.value.currentSlideIndex
        if (current < totalSlides - 1) {
            updateStateWithLifecycleSync { it.copy(currentSlideIndex = current + 1) }
        } else {
            openOverviewHub()
        }
    }

    fun previousSlide() {
        val current = _uiState.value.currentSlideIndex
        if (current > 0) {
            updateStateWithLifecycleSync { it.copy(currentSlideIndex = current - 1) }
        } else {
            openOverviewHub()
        }
    }

    fun setHoldingPause(paused: Boolean) {
        _uiState.update { it.copy(isHoldingPause = paused) }
    }

    fun toggleMute() {
        _uiState.update { it.copy(isMuted = !it.isMuted) }
    }

    fun triggerTrackPreview(song: WrappedTopSong, durationSec: Int = 15) {
        _uiState.update {
            it.copy(
                activePreviewSong = song,
                previewSecondsRemaining = durationSec.coerceIn(1, 30),
                isMuted = false
            )
        }
    }

    fun decrementPreviewSecond() {
        _uiState.update { state ->
            val next = (state.previewSecondsRemaining - 1).coerceAtLeast(0)
            state.copy(
                previewSecondsRemaining = next,
                activePreviewSong = if (next == 0) null else state.activePreviewSong
            )
        }
    }

    fun clearTrackPreview() {
        _uiState.update { it.copy(activePreviewSong = null, previewSecondsRemaining = 0) }
    }

    fun selectGenre(genre: String?) {
        _uiState.update {
            it.copy(selectedGenre = if (it.selectedGenre == genre) null else genre)
        }
    }

    fun ripOpenArtistPack() {
        _uiState.update { it.copy(artistPackOpened = true) }
    }

    fun toggleArtistCardFlip(rank: Int) {
        _uiState.update { state ->
            val nextSet = if (rank in state.flippedArtistRanks) {
                state.flippedArtistRanks - rank
            } else {
                state.flippedArtistRanks + rank
            }
            state.copy(flippedArtistRanks = nextSet)
        }
    }

    fun setArtistCarouselIndex(index: Int) {
        _uiState.update { it.copy(artistCarouselIndex = index.coerceAtLeast(0)) }
    }

    fun openTop20Sheet(mode: Top20SheetMode) {
        _uiState.update { it.copy(top20SheetMode = mode, expandedSheetRank = null) }
    }

    fun closeTop20Sheet() {
        _uiState.update { it.copy(top20SheetMode = null, expandedSheetRank = null) }
    }

    fun toggleExpandedSheetRank(rank: Int) {
        _uiState.update {
            it.copy(expandedSheetRank = if (it.expandedSheetRank == rank) null else rank)
        }
    }

    fun setPosterThemeIndex(index: Int) {
        val size = WrappedPosterTheme.entries.size
        _uiState.update { it.copy(posterThemeIndex = ((index % size) + size) % size) }
    }

    fun setPosterType(type: WrappedPosterType) {
        _uiState.update { it.copy(posterType = type) }
    }

    fun replayWrapped() {
        startStoryFromSlide(0, "personal")
    }

    fun dismiss() {
        updateStateWithLifecycleSync { it.copy(showOverviewHub = true, top20SheetMode = null) }
        coordinator.closeStory()
    }
}
