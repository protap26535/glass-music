package com.example.firebase

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.example.MainActivity
import com.example.data.SupabaseApiClient
import com.example.data.SupabaseStorageRouter
import com.example.util.AppNotificationChannels
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class NewMusicNotificationContent(
    val title: String,
    val body: String,
    val songId: String?,
    val songTitle: String?,
    val artistName: String?,
    val coverUrl: String?,
    val playlistId: String?,
    val notificationType: String?,
    val channelId: String,
    val publishedAt: String? = null
)

object NotificationPermissionPrefs {
    private const val PREFS_NAME = "glass_music_notification_prefs"
    private const val KEY_PROMPTED_POST_NOTIFICATIONS = "has_prompted_post_notifications"

    fun hasPrompted(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PROMPTED_POST_NOTIFICATIONS, false)
    }

    fun markPrompted(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PROMPTED_POST_NOTIFICATIONS, true)
            .apply()
    }
}

object NewMusicNotificationHelper {
    private const val TAG = "NewMusicNotifyHelper"

    const val TOPIC_ALL_USERS = "all_users"
    const val TYPE_NEW_SONG = "new_song"
    const val EXTRA_DEEP_LINK_SONG_ID = "DEEP_LINK_SONG_ID"
    const val EXTRA_SONG_ID = "song_id"
    const val EXTRA_PLAYLIST_ID = "DEEP_LINK_PLAYLIST_ID"
    const val EXTRA_NOTIFICATION_TYPE = "notification_type"
    const val DEFAULT_NEW_SONG_TITLE = "New Music Available!"

    fun buildNewSongBody(songTitle: String?, artistName: String?): String {
        val cleanTitle = songTitle?.trim().orEmpty()
        val cleanArtist = artistName?.trim().orEmpty()
        return when {
            cleanTitle.isNotEmpty() && cleanArtist.isNotEmpty() ->
                "$cleanTitle by $cleanArtist is now available on Glass Music. Tap to listen!"
            cleanTitle.isNotEmpty() ->
                "$cleanTitle is now available on Glass Music. Tap to listen!"
            else ->
                "A new track is now available on Glass Music. Tap to listen!"
        }
    }

    fun buildNotificationContent(
        data: Map<String, String>,
        remoteTitle: String? = null,
        remoteBody: String? = null,
        remoteImageUrl: String? = null
    ): NewMusicNotificationContent {
        val notificationType = (data["notification_type"] ?: data["type"])?.trim()?.takeIf { it.isNotEmpty() }
        val songId = data["song_id"]?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val songTitle = data["song_title"]?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val artistName = data["artist_name"]?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val playlistId = data["playlist_id"]?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

        val rawCover = data["cover_url"]?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: remoteImageUrl?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

        val isNewSong = notificationType.equals(TYPE_NEW_SONG, ignoreCase = true) ||
            (!songId.isNullOrBlank() && (!songTitle.isNullOrBlank() || !artistName.isNullOrBlank()))

        val resolvedTitle = remoteTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: data["title"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (isNewSong) DEFAULT_NEW_SONG_TITLE else "Glass Music"

        val resolvedBody = remoteBody?.trim()?.takeIf { it.isNotEmpty() }
            ?: data["body"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (isNewSong) buildNewSongBody(songTitle, artistName) else "New music awaits you on Glass Music."

        val channelId = if (isNewSong || songId != null) {
            AppNotificationChannels.NEW_MUSIC_CHANNEL_ID
        } else {
            AppNotificationChannels.GENERAL_CHANNEL_ID
        }

        val publishedAt = data["published_at"]?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

        return NewMusicNotificationContent(
            title = resolvedTitle,
            body = resolvedBody,
            songId = songId,
            songTitle = songTitle,
            artistName = artistName,
            coverUrl = rawCover,
            playlistId = playlistId,
            notificationType = notificationType,
            channelId = channelId,
            publishedAt = publishedAt
        )
    }

    /**
     * Generates a deterministic positive notification ID outside MusicService's foreground ID (8012)
     * so duplicate deliveries for the same song_id replace rather than stack.
     */
    fun notificationIdFor(songId: String?, fallbackKey: String? = null): Int {
        val key = songId?.trim()?.takeIf { it.isNotEmpty() }
            ?: fallbackKey?.trim()?.takeIf { it.isNotEmpty() }
        return if (key != null) {
            (key.hashCode() and 0x00FFFFFF) + 10_000
        } else {
            ((System.currentTimeMillis().toInt() and 0x00FFFFFF) + 10_000)
        }
    }

    fun extractSongIdFromIntent(intent: Intent?): String? {
        if (intent == null) return null
        val directExtra = intent.getStringExtra(EXTRA_DEEP_LINK_SONG_ID)
            ?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        if (directExtra != null) return directExtra

        val fcmDataExtra = intent.getStringExtra(EXTRA_SONG_ID)
            ?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        if (fcmDataExtra != null) return fcmDataExtra

        val uri = intent.data ?: return null
        val queryId = (uri.getQueryParameter("id") ?: uri.getQueryParameter("song_id"))
            ?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        if (queryId != null) return queryId

        val segments = uri.pathSegments.orEmpty()
        val candidate = when {
            uri.host.equals("song", ignoreCase = true) -> segments.firstOrNull()
            else -> {
                val songIndex = segments.indexOfLast { it.equals("song", ignoreCase = true) }
                if (songIndex >= 0 && songIndex + 1 < segments.size) {
                    segments[songIndex + 1]
                } else {
                    null
                }
            }
        }
        return candidate
            ?.trim()
            ?.takeIf {
                it.isNotEmpty() &&
                    !it.equals("null", ignoreCase = true) &&
                    !it.equals("default-cover.png", ignoreCase = true) &&
                    !it.equals(".well-known", ignoreCase = true)
            }
    }

    fun consumeDeepLinkExtras(intent: Intent?) {
        if (intent == null) return
        intent.removeExtra(EXTRA_DEEP_LINK_SONG_ID)
        intent.removeExtra(EXTRA_SONG_ID)
        intent.data = null
    }

    fun buildContentIntent(
        context: Context,
        songId: String?,
        playlistId: String?,
        notificationType: String?
    ): PendingIntent {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (!songId.isNullOrBlank()) {
                putExtra(EXTRA_DEEP_LINK_SONG_ID, songId)
                putExtra(EXTRA_SONG_ID, songId)
            }
            if (!playlistId.isNullOrBlank()) {
                putExtra(EXTRA_PLAYLIST_ID, playlistId)
            }
            if (!notificationType.isNullOrBlank()) {
                putExtra(EXTRA_NOTIFICATION_TYPE, notificationType)
            }
        }
        val requestCode = notificationIdFor(songId, playlistId)
        return PendingIntent.getActivity(
            context,
            requestCode,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun fetchDownsampledCoverBitmap(coverUrl: String?, maxDimensionPx: Int = 512): Bitmap? {
        val cleanUrl = coverUrl?.trim()?.takeIf {
            it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
        } ?: return null

        return try {
            val client = SupabaseApiClient.sharedHttpClient.newBuilder()
                .callTimeout(5, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()

            val reqBuilder = Request.Builder().url(cleanUrl).get()
            val headers = SupabaseStorageRouter.getHeadersForUrl(cleanUrl)
            for ((k, v) in headers) {
                reqBuilder.header(k, v)
            }

            client.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) return null
                val bytes = response.body?.bytes() ?: return null
                if (bytes.isEmpty()) return null

                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

                var sampleSize = 1
                while (bounds.outWidth / sampleSize > maxDimensionPx || bounds.outHeight / sampleSize > maxDimensionPx) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed loading notification cover image: ${t.message}")
            null
        }
    }
}
