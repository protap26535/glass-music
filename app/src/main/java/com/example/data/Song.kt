package com.example.data

import androidx.compose.runtime.Immutable
import java.io.Serializable

enum class SongSourceType {
    LOCAL,
    ONLINE
}

@Immutable
data class Song(
    val path: String,
    val title: String,
    val artist: String,
    val duration: Long, // milliseconds
    val album: String,
    val year: Int = 0,
    val genre: String = "Acoustic",
    val artworkUri: String? = null,
    val sourceType: SongSourceType = SongSourceType.LOCAL,
    val id: String = path,
    val audioUrl: String? = null,
    val r2ObjectKey: String? = null,
    val lyricsUrl: String? = null,
    val lyricsLrcUrl: String? = null,
    val isFeatured: Boolean = false,
    val isPublished: Boolean = true,
    val description: String? = null,
    val artistId: String? = null,
    val albumId: String? = null
) : Serializable {
    val durationSeconds: Long
        get() = duration / 1000

    val formattedDuration: String
        get() {
            val totalSecs = durationSeconds
            val mins = totalSecs / 60
            val secs = totalSecs % 60
            return String.format("%d:%02d", mins, secs)
        }

    val isOnline: Boolean
        get() = sourceType == SongSourceType.ONLINE || path.startsWith("http://") || path.startsWith("https://")

    val coverUrl: String?
        get() = artworkUri
}
