package com.example.wrapped

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.MusicDatabase
import com.example.data.Song
import com.example.data.SongSourceType
import com.example.player.PlaybackState
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WrappedEndToEndPipelineTest {

    private lateinit var context: Context
    private lateinit var db: MusicDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun track(id: String, title: String, artist: String, album: String, genre: String, durationMs: Long): Song =
        Song(
            path = "https://cdn.example.com/$id.mp3",
            title = title,
            artist = artist,
            duration = durationMs,
            album = album,
            year = 2026,
            genre = genre,
            artworkUri = "https://cdn.example.com/$id.jpg",
            sourceType = SongSourceType.ONLINE,
            id = id,
            artistId = "artist-$artist",
            albumId = "album-$album",
            audioUrl = "https://cdn.example.com/$id.mp3",
            isPublished = true
        )

    @Test
    fun completeAndSkipPlaybackFlowSyncsToEdgeApiWithStandardLifecycleAndDiagnostics() = runBlocking {
        val dao = db.musicDao()
        var elapsedMs = 10_000L
        var wallMs = 1_765_000_000_000L
        var seq = 0

        val acc = ListeningSessionAccumulator(
            deviceId = "pixel-e2e",
            elapsedClockMs = { elapsedMs },
            wallClockMs = { wallMs },
            idGenerator = { "e2e-${++seq}" }
        )

        val song1 = track("s-complete", "Starlight Horizon", "Nova", "Cosmos", "Synthwave", 180_000L)
        val song2 = track("s-skip", "Neon Drift", "Vesper", "Afterhours", "Electronic", 200_000L)

        // Play song1: 20s play -> 25s pause (ignored) -> seek + 20s play -> complete
        acc.onTrackStarted(song1, userId = "uid-e2e", trackDurationMs = 180_000L, isPlaying = true)
        elapsedMs += 20_000L
        wallMs += 20_000L
        acc.onPlaybackStateChanged(PlaybackState.PAUSED, isPlaying = false, trackDurationMs = 180_000L, playbackPositionMs = 20_000L)
        elapsedMs += 25_000L
        wallMs += 25_000L
        acc.onPlaybackStateChanged(PlaybackState.PLAYING, isPlaying = true, trackDurationMs = 180_000L, playbackPositionMs = 20_000L)
        acc.onSeekPerformed(positionMs = 95_000L)
        elapsedMs += 20_000L
        wallMs += 20_000L
        val ev1 = acc.onTrackCompleted()
        assertNotNull(ev1)
        assertEquals("complete", ev1!!.eventType)
        assertEquals(40_000L, ev1.listenedMs)
        assertTrue(ev1.isQualifiedPlay)
        assertTrue(ev1.lifecycleMetadataJson.contains("\"playback_position_ms\""))
        assertTrue(ev1.lifecycleMetadataJson.contains("\"listened_delta_ms\""))
        assertTrue(ev1.lifecycleMetadataJson.contains("\"occurred_at\""))

        // Play song2: 35s play -> skip
        acc.onTrackStarted(song2, userId = "uid-e2e", trackDurationMs = 200_000L, isPlaying = true, playbackContext = "playlist", contextPlaylistId = "pl-1", contextPlaylistName = "Focus")
        elapsedMs += 35_000L
        wallMs += 35_000L
        val ev2 = acc.onTrackSkipped(positionMs = 35_000L)
        assertNotNull(ev2)
        assertEquals("skip", ev2!!.eventType)
        assertEquals(35_000L, ev2.listenedMs)
        assertTrue(ev2.isQualifiedPlay)

        var serverReturnsOkFalse = true
        val uploadedRequests = mutableListOf<JSONObject>()
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val buf = Buffer()
            req.body?.writeTo(buf)
            uploadedRequests += JSONObject(buf.readUtf8())
            val body = if (serverReturnsOkFalse) {
                """{"ok":false,"error":"temporary backend validation"}"""
            } else {
                """{"ok":true,"result":{"inserted":2,"skipped":0,"refreshed_snapshots":2,"user_song_stats_count":2,"user_artist_stats_count":2,"user_album_stats_count":2,"user_genre_stats_count":2,"user_daily_stats_count":1}}"""
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }

        val repo = ListeningAnalyticsRepository(
            context = context,
            musicDao = dao,
            httpClient = OkHttpClient.Builder().addInterceptor(interceptor).build(),
            tokenProvider = { "firebase-jwt-test" },
            supabaseUrlProvider = { "https://oobzfsnjhpbcfhmubvgn.supabase.co" },
            supabaseAnonKeyProvider = { "anon-test-key" },
            isConfiguredProvider = { true }
        )

        assertTrue(repo.saveListeningEvent(ev1))
        assertTrue(repo.saveListeningEvent(ev2))
        assertEquals(2, dao.getPendingSyncCountForUser("uid-e2e"))

        // Even with HTTP 200, ok=false MUST NOT mark Room rows as synced
        val failOutcome = repo.syncPendingEventsDetailed("uid-e2e")
        assertTrue(failOutcome is ListeningSyncOutcome.RetryableFailure)
        assertEquals(2, dao.getPendingSyncCountForUser("uid-e2e"))
        assertTrue((failOutcome as ListeningSyncOutcome.RetryableFailure).reason.contains("temporary backend validation"))

        // Retry with ok=true -> both events & sessions marked synced, 0 remaining
        serverReturnsOkFalse = false
        val okOutcome = repo.syncPendingEventsDetailed("uid-e2e")
        assertTrue(okOutcome is ListeningSyncOutcome.Synced)
        assertEquals(2, (okOutcome as ListeningSyncOutcome.Synced).syncedCount)
        assertEquals(0, dao.getPendingSyncCountForUser("uid-e2e"))
        assertEquals(2, dao.getSyncedEventCountForUser("uid-e2e"))

        // Verify payload sent BOTH 'complete' and 'skip' event types
        val sentEvents = uploadedRequests.last().getJSONArray("events")
        assertEquals(2, sentEvents.length())
        val sentTypes = listOf(
            sentEvents.getJSONObject(0).getString("event_type"),
            sentEvents.getJSONObject(1).getString("event_type")
        ).toSet()
        assertEquals(setOf("complete", "skip"), sentTypes)

        // Second sync is a clean noop (duplicate upload protection)
        val secondOutcome = repo.syncPendingEventsDetailed("uid-e2e")
        assertEquals(ListeningSyncOutcome.NothingToSync, secondOutcome)
    }

    @Test
    fun clearDraftIfSessionPreservesNewerActiveDraft() = runBlocking {
        val dao = db.musicDao()
        val repo = ListeningAnalyticsRepository(context = context, musicDao = dao)
        val newerSong = track("s-new", "New Song", "Artist", "Album", "Pop", 180_000L)

        repo.writeDraftSnapshot(
            ListeningSessionAccumulator.ActiveSessionSnapshot(
                sessionId = "sess-2",
                recoveryEventId = "sess-2_recovered",
                userId = "uid-1",
                song = newerSong,
                trackDurationMs = 180_000L,
                startedAtWallMs = 1_765_000_000_000L,
                accumulatedMs = 12_000L,
                isCurrentlyPlaying = true
            )
        )

        // Completing an older session save MUST NOT wipe sess-2's recovery draft
        repo.clearDraftIfSession("sess-1")
        val recovered = repo.recoverDraftIfAny("uid-1")
        assertTrue(recovered)
        assertEquals(1, dao.getListeningEventCountForUser("uid-1"))
    }
}
