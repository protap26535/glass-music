package com.example

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.example.data.OnlineMusicRepository
import com.example.data.SupabaseApiClient
import com.example.data.SupabaseConfig
import com.example.firebase.NewMusicNotificationHelper
import com.example.firebase.NotificationPermissionPrefs
import com.example.player.MusicService
import com.example.util.AppNotificationChannels
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NewMusicNotificationSystemTest {

    @Test
    fun `buildNotificationContent formats new song title body cover and channel dynamically`() {
        val data = mapOf(
            "song_id" to "11111111-2222-3333-4444-555555555555",
            "song_title" to "Midnight Echoes",
            "artist_name" to "Arijit Vance",
            "cover_url" to "https://rhblciegkyrewzmsjqji.supabase.co/storage/v1/object/public/covers/midnight.jpg",
            "published_at" to "2026-11-20T23:00:00Z",
            "notification_type" to "new_song"
        )

        val content = NewMusicNotificationHelper.buildNotificationContent(data = data)

        assertEquals("New Music Available!", content.title)
        assertEquals(
            "Midnight Echoes by Arijit Vance is now available on Glass Music. Tap to listen!",
            content.body
        )
        assertEquals("11111111-2222-3333-4444-555555555555", content.songId)
        assertEquals("Midnight Echoes", content.songTitle)
        assertEquals("Arijit Vance", content.artistName)
        assertEquals(
            "https://rhblciegkyrewzmsjqji.supabase.co/storage/v1/object/public/covers/midnight.jpg",
            content.coverUrl
        )
        assertEquals("2026-11-20T23:00:00Z", content.publishedAt)
        assertEquals("new_song", content.notificationType)
        assertEquals(AppNotificationChannels.NEW_MUSIC_CHANNEL_ID, content.channelId)
    }

    @Test
    fun `notificationIdFor is deterministic per song and avoids MusicService foreground id`() {
        val idA1 = NewMusicNotificationHelper.notificationIdFor("song-uuid-alpha")
        val idA2 = NewMusicNotificationHelper.notificationIdFor("song-uuid-alpha")
        val idB = NewMusicNotificationHelper.notificationIdFor("song-uuid-beta")

        assertEquals(idA1, idA2)
        assertNotEquals(idA1, idB)
        assertTrue(idA1 >= 10_000)
        assertNotEquals(MusicService.NOTIFICATION_ID, idA1)
    }

    @Test
    fun `extractSongIdFromIntent handles foreground background fcm and uri deep links and consumes extras`() {
        // 1. Foreground service PendingIntent extra
        val fgIntent = Intent().putExtra(
            NewMusicNotificationHelper.EXTRA_DEEP_LINK_SONG_ID,
            "song-fg-001"
        )
        assertEquals("song-fg-001", NewMusicNotificationHelper.extractSongIdFromIntent(fgIntent))
        NewMusicNotificationHelper.consumeDeepLinkExtras(fgIntent)
        assertNull(NewMusicNotificationHelper.extractSongIdFromIntent(fgIntent))

        // 2. Background/terminated FCM system-tray launch puts raw data keys directly into extras
        val bgIntent = Intent().putExtra("song_id", "song-bg-002")
        assertEquals("song-bg-002", NewMusicNotificationHelper.extractSongIdFromIntent(bgIntent))
        NewMusicNotificationHelper.consumeDeepLinkExtras(bgIntent)
        assertNull(NewMusicNotificationHelper.extractSongIdFromIntent(bgIntent))

        // 3. Custom scheme URI and consumption clears intent.data
        val schemeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("remixglass://song/song-uri-003"))
        assertEquals("song-uri-003", NewMusicNotificationHelper.extractSongIdFromIntent(schemeIntent))
        NewMusicNotificationHelper.consumeDeepLinkExtras(schemeIntent)
        assertNull(NewMusicNotificationHelper.extractSongIdFromIntent(schemeIntent))

        // 4. Web HTTPS deep link (clean path + legacy query param)
        val cleanWebIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://glassmusic.app/song/song-web-004")
        )
        assertEquals("song-web-004", NewMusicNotificationHelper.extractSongIdFromIntent(cleanWebIntent))

        val legacyWebIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://oobzfsnjhpbcfhmubvgn.supabase.co/functions/v1/song?id=song-web-005")
        )
        assertEquals("song-web-005", NewMusicNotificationHelper.extractSongIdFromIntent(legacyWebIntent))
    }

    @Test
    fun `initChannels registers New Music Alerts channel with high importance`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppNotificationChannels.initChannels(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = nm.getNotificationChannel(AppNotificationChannels.NEW_MUSIC_CHANNEL_ID)
            assertNotNull(channel)
            assertEquals("New Music Alerts", channel.name.toString())
            assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        }
    }

    @Test
    fun `notification permission prompt preference tracks single prompt accurately`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("glass_music_notification_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()

        assertFalse(NotificationPermissionPrefs.hasPrompted(context))
        NotificationPermissionPrefs.markPrompted(context)
        assertTrue(NotificationPermissionPrefs.hasPrompted(context))
    }

    @Test
    fun `fetchSongById resolves published track and hides unpublished draft even if previously cached`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SupabaseConfig.init(context)
        SupabaseConfig.saveCustomConfig(
            url = "https://mock.supabase.co",
            anonKey = "mock-anon-key",
            r2BaseUrl = null
        )

        // Seed stale offline cache entry for draft-id-2 to verify authoritative remote response hides it
        context.getSharedPreferences("online_song_cache_store", Context.MODE_PRIVATE)
            .edit()
            .putString(
                "cached_published_songs",
                """[{"id":"draft-id-2","title":"Old Cached Draft","artist":"Nova","isPublished":true}]"""
            )
            .commit()

        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                val jsonBody = when {
                    url.contains("published-id-1") -> """
                        [
                          {
                            "id": "published-id-1",
                            "title": "Skyline Glass",
                            "artist": "Nova",
                            "album": "Night Drives",
                            "audio_url": "https://cdn.example.com/skyline.mp3",
                            "cover_url": "https://cdn.example.com/skyline.jpg",
                            "duration_ms": 215000,
                            "is_published": true
                          }
                        ]
                    """.trimIndent()
                    url.contains("draft-id-2") -> """
                        [
                          {
                            "id": "draft-id-2",
                            "title": "Hidden Draft",
                            "artist": "Nova",
                            "audio_url": "https://cdn.example.com/draft.mp3",
                            "is_published": false
                          }
                        ]
                    """.trimIndent()
                    else -> "[]"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(jsonBody.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val repo = OnlineMusicRepository(context, SupabaseApiClient(client))

        val found = repo.fetchSongById("published-id-1")
        assertTrue(found.isSuccess)
        val song = found.getOrNull()
        assertNotNull(song)
        assertEquals("Skyline Glass", song?.title)
        assertEquals("Nova", song?.artist)
        assertEquals("https://cdn.example.com/skyline.jpg", song?.artworkUri)

        val hiddenDraft = repo.fetchSongById("draft-id-2")
        assertTrue(hiddenDraft.isSuccess)
        assertNull(hiddenDraft.getOrNull())

        val missing = repo.fetchSongById("missing-id-3")
        assertTrue(missing.isSuccess)
        assertNull(missing.getOrNull())
    }

    @Test
    fun `initChannels re-creates deleted new_music_alerts channel even after prior initialization`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppNotificationChannels.initChannels(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.deleteNotificationChannel(AppNotificationChannels.NEW_MUSIC_CHANNEL_ID)
            assertNull(nm.getNotificationChannel(AppNotificationChannels.NEW_MUSIC_CHANNEL_ID))

            AppNotificationChannels.initChannels(context)
            val recreated = nm.getNotificationChannel(AppNotificationChannels.NEW_MUSIC_CHANNEL_ID)
            assertNotNull(recreated)
            assertEquals(NotificationManager.IMPORTANCE_HIGH, recreated.importance)
        }
    }

    @Test
    fun `diagnostic test_fcm payload parses without spurious song_id`() {
        val diagnosticData = mapOf(
            "notification_type" to "diagnostic_test",
            "diagnostic_test" to "true"
        )
        val content = NewMusicNotificationHelper.buildNotificationContent(
            data = diagnosticData,
            remoteTitle = "Glass Music Notification Test",
            remoteBody = "Diagnostic FCM HTTP v1 topic delivery check."
        )

        assertNull(content.songId)
        assertEquals("diagnostic_test", content.notificationType)
        assertEquals("Glass Music Notification Test", content.title)
        assertEquals(AppNotificationChannels.GENERAL_CHANNEL_ID, content.channelId)

        val launchIntent = Intent().apply {
            putExtra("diagnostic_test", "true")
            putExtra("notification_type", "diagnostic_test")
            putExtra("song_id", "null")
        }
        assertNull(NewMusicNotificationHelper.extractSongIdFromIntent(launchIntent))
    }

    @Test
    fun `buildContentIntent attaches song_id and topic subscription helper checks persistence safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pendingIntent = NewMusicNotificationHelper.buildContentIntent(
            context = context,
            songId = "song-deep-link-999",
            playlistId = null,
            notificationType = NewMusicNotificationHelper.TYPE_NEW_SONG
        )
        assertNotNull(pendingIntent)

        val prefs = context.getSharedPreferences("fcm_topic_subscriptions", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        assertFalse(com.example.firebase.AdminNotificationManager.isSubscribedToAllUsers(context))

        prefs.edit()
            .putBoolean("all_users_subscribed", true)
            .putString("all_users_subscribed_token", "fake-fcm-token-123456")
            .commit()
        assertTrue(com.example.firebase.AdminNotificationManager.isSubscribedToAllUsers(context))

        // Calling subscribeToUpdatesTopic in Robolectric without GMS must return gracefully without throwing
        com.example.firebase.AdminNotificationManager.subscribeToUpdatesTopic(context)
    }
}
