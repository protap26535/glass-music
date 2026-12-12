package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import com.example.data.Song
import com.example.data.SupabaseConfig
import com.example.firebase.FirebaseManager

object SongShareUtil {
    private const val TAG = "SongShareUtil"
    const val DEFAULT_FALLBACK_BASE_URL = "https://oobzfsnjhpbcfhmubvgn.supabase.co"

    /**
     * Generates a clean, permanent shareable web URL for a song ID.
     *
     * Uses custom web domain (SHARE_BASE_URL, e.g. https://glassmusic.app/song/<uuid>) when
     * configured; otherwise uses the active Supabase Edge Function clean path URL
     * (https://.../functions/v1/song/<uuid>).
     */
    fun getShareableSongUrlForId(rawSongId: String): String {
        val cleanId = rawSongId.trim()
        val encodedId = Uri.encode(cleanId)
        val customShareDomain = SupabaseConfig.getShareBaseUrl().trim().trimEnd('/')
        if (customShareDomain.isNotBlank() &&
            (customShareDomain.startsWith("https://") || customShareDomain.startsWith("http://"))
        ) {
            return "$customShareDomain/song/$encodedId"
        }

        val configuredUrl = SupabaseConfig.getSupabaseUrl().trim().trimEnd('/')
        val baseUrl = if (configuredUrl.isNotBlank() &&
            (configuredUrl.startsWith("https://") || configuredUrl.startsWith("http://"))
        ) {
            configuredUrl
        } else {
            DEFAULT_FALLBACK_BASE_URL
        }
        return "$baseUrl/functions/v1/song/$encodedId"
    }

    /**
     * Generates the clean, permanent shareable URL for a [Song], preserving its original ID.
     */
    fun getShareableSongUrl(song: Song): String {
        val songId = if (song.id.isNotBlank()) song.id.trim() else song.path.trim()
        return getShareableSongUrlForId(songId)
    }

    /**
     * Formats clean, professional Spotify-style share text without emojis or technical clutter.
     */
    fun formatShareText(song: Song): String {
        val shareUrl = getShareableSongUrl(song)
        val cleanTitle = song.title.trim().ifBlank { "this track" }
        val cleanArtist = song.artist.trim()
        val hasKnownArtist = cleanArtist.isNotBlank() &&
            !cleanArtist.equals("<unknown>", ignoreCase = true) &&
            !cleanArtist.equals("unknown", ignoreCase = true)

        return if (hasKnownArtist) {
            "Listen to $cleanTitle by $cleanArtist on Glass Music:\n$shareUrl"
        } else {
            "Listen to $cleanTitle on Glass Music:\n$shareUrl"
        }
    }

    /**
     * Launches Android's native share sheet with `Intent.ACTION_SEND` (`text/plain`)
     * containing the clean track invitation and permanent Open Graph song URL.
     */
    fun shareTrack(context: Context, song: Song) {
        val cleanTitle = song.title.trim().ifBlank { "Track" }
        val cleanArtist = song.artist.trim()
        val hasKnownArtist = cleanArtist.isNotBlank() &&
            !cleanArtist.equals("<unknown>", ignoreCase = true) &&
            !cleanArtist.equals("unknown", ignoreCase = true)
        val subjectLine = if (hasKnownArtist) "$cleanTitle — $cleanArtist" else cleanTitle
        val shareText = formatShareText(song)

        try {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
                putExtra(Intent.EXTRA_SUBJECT, subjectLine)
                putExtra(Intent.EXTRA_TITLE, subjectLine)
            }

            val chooser = Intent.createChooser(shareIntent, "Share Song").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            try {
                FirebaseManager.logShare("song", song.id)
            } catch (_: Throwable) {
                // Non-fatal analytics hook
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch native share sheet", e)
            try {
                val fallbackIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shareText)
                }
                context.startActivity(Intent.createChooser(fallbackIntent, "Share Song").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: Exception) {
                Toast.makeText(context, "Unable to open share sheet.", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
