package com.example.ui

import com.example.data.Song

/**
 * Pure state and business-logic helpers for the Publish / Edit Community Playlist dialog.
 * Keeps song identity, deduplication, ordering, search filtering, and publish validation
 * deterministic and easily unit-testable.
 */
object CommunityPlaylistEditorLogic {

    data class ToggleResult(
        val songs: List<Song>,
        val added: Boolean,
        val affectedSong: Song
    )

    data class RemoveResult(
        val songs: List<Song>,
        val removedSong: Song?,
        val removedIndex: Int
    )

    /**
     * Produces a stable, collision-resistant unique identifier for a [Song].
     * Prefers the backend cloud song UUID/ID (case-normalized) and only falls back
     * to audioUrl/path/metadata when [Song.id] is blank.
     */
    fun stableSongKey(song: Song): String {
        val cleanId = song.id.trim()
        if (cleanId.isNotBlank()) {
            return "id:${cleanId.lowercase()}"
        }
        val cleanAudioUrl = song.audioUrl?.trim().orEmpty()
        if (cleanAudioUrl.isNotBlank()) {
            return "url:$cleanAudioUrl"
        }
        val cleanPath = song.path.trim()
        if (cleanPath.isNotBlank()) {
            return "path:$cleanPath"
        }
        return "meta:${song.title.trim().lowercase()}|${song.artist.trim().lowercase()}|${song.duration}"
    }

    /**
     * Deduplicates a list of songs while preserving the original order of first appearance.
     */
    fun deduplicateSongs(songs: List<Song>): List<Song> {
        if (songs.isEmpty()) return emptyList()
        val seen = HashSet<String>(songs.size)
        val result = ArrayList<Song>(songs.size)
        for (song in songs) {
            if (seen.add(stableSongKey(song))) {
                result.add(song)
            }
        }
        return result
    }

    /**
     * Returns true when [song] is already represented in [selectedKeys].
     */
    fun isSongSelected(selectedKeys: Set<String>, song: Song): Boolean {
        return selectedKeys.contains(stableSongKey(song))
    }

    /**
     * Toggles [song] inside [currentSelected] without ever creating duplicate entries.
     */
    fun toggleSong(currentSelected: List<Song>, song: Song): ToggleResult {
        val targetKey = stableSongKey(song)
        val alreadySelected = currentSelected.any { stableSongKey(it) == targetKey }
        return if (alreadySelected) {
            ToggleResult(
                songs = currentSelected.filterNot { stableSongKey(it) == targetKey },
                added = false,
                affectedSong = song
            )
        } else {
            ToggleResult(
                songs = currentSelected + song,
                added = true,
                affectedSong = song
            )
        }
    }

    /**
     * Ensures [song] is added at most once; if already present, returns the list unchanged.
     */
    fun addSongIfAbsent(currentSelected: List<Song>, song: Song): List<Song> {
        val targetKey = stableSongKey(song)
        return if (currentSelected.any { stableSongKey(it) == targetKey }) {
            currentSelected
        } else {
            currentSelected + song
        }
    }

    fun moveSongUp(currentSelected: List<Song>, index: Int): List<Song> {
        if (index <= 0 || index >= currentSelected.size) return currentSelected
        val mutable = currentSelected.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(index - 1, item)
        return mutable
    }

    fun moveSongDown(currentSelected: List<Song>, index: Int): List<Song> {
        if (index < 0 || index >= currentSelected.lastIndex) return currentSelected
        val mutable = currentSelected.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(index + 1, item)
        return mutable
    }

    fun removeSongAt(currentSelected: List<Song>, index: Int): RemoveResult {
        if (index < 0 || index >= currentSelected.size) {
            return RemoveResult(currentSelected, null, -1)
        }
        val mutable = currentSelected.toMutableList()
        val removed = mutable.removeAt(index)
        return RemoveResult(mutable, removed, index)
    }

    fun restoreSongAt(currentSelected: List<Song>, song: Song, originalIndex: Int): List<Song> {
        val targetKey = stableSongKey(song)
        if (currentSelected.any { stableSongKey(it) == targetKey }) {
            return currentSelected
        }
        val mutable = currentSelected.toMutableList()
        val safeIndex = originalIndex.coerceIn(0, mutable.size)
        mutable.add(safeIndex, song)
        return mutable
    }

    fun filterCloudSongs(catalog: List<Song>, query: String): List<Song> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return catalog
        return catalog.filter { song ->
            song.title.contains(trimmed, ignoreCase = true) ||
                song.artist.contains(trimmed, ignoreCase = true) ||
                song.album.contains(trimmed, ignoreCase = true)
        }
    }

    fun totalDurationMs(songs: List<Song>): Long {
        return songs.sumOf { it.duration.coerceAtLeast(0L) }
    }

    fun hasValidTracks(songs: List<Song>): Boolean {
        return songs.any { it.title.isNotBlank() && (it.id.isNotBlank() || it.path.isNotBlank()) }
    }

    fun canPublish(
        name: String,
        selectedSongs: List<Song>,
        isUploadingCover: Boolean,
        isPublishing: Boolean
    ): Boolean {
        return name.trim().isNotBlank() &&
            hasValidTracks(selectedSongs) &&
            !isUploadingCover &&
            !isPublishing
    }

    fun validationHint(
        name: String,
        selectedSongs: List<Song>
    ): String? {
        return when {
            name.trim().isBlank() && selectedSongs.isEmpty() ->
                "Enter a playlist name and select at least 1 track."
            name.trim().isBlank() ->
                "Enter a playlist name to continue."
            !hasValidTracks(selectedSongs) ->
                "Select at least 1 track from the Cloud Library."
            else -> null
        }
    }
}
