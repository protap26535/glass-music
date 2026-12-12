package com.example.wrapped

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.BackoffPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.ListeningEventEntity
import com.example.data.MusicDatabase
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WrappedProductionReadinessTest {

    private lateinit var context: Context
    private lateinit var db: MusicDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @After
    fun tearDown() {
        ListeningAnalyticsSyncWorker.testRepositoryFactory = null
        ListeningAnalyticsSyncWorker.testUidProvider = null
        db.close()
    }

    @Test
    fun workRequestEnforcesConnectedNetworkAndExponentialBackoff() {
        val request = WrappedSyncScheduler.buildSyncWorkRequest()
        assertEquals(NetworkType.CONNECTED, request.workSpec.constraints.requiredNetworkType)
        assertEquals(BackoffPolicy.EXPONENTIAL, request.workSpec.backoffPolicy)
        assertEquals(30_000L, request.workSpec.backoffDelayDuration)

        WrappedSyncScheduler.enqueuePendingSync(context, replaceExisting = false)
        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WrappedSyncScheduler.UNIQUE_SYNC_WORK_NAME)
            .get()
        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.ENQUEUED, infos.first().state)
    }

    @Test
    fun workerRetriesOnOfflineAnd500ThenRefreshes401TokenAndPreventsDuplicateUploads() = runBlocking {
        val dao = db.musicDao()
        val event = ListeningEventEntity(
            eventId = "evt-offline-1",
            sessionId = "sess-offline-1",
            userId = "firebase-uid-123",
            deviceId = "pixel-test",
            songId = "22222222-2222-2222-2222-222222222222",
            songPath = "https://cdn.example.com/track.mp3",
            songTitle = "Midnight Signals",
            artistId = "artist-77",
            artistName = "Echo Horizon",
            albumId = "alb-9",
            albumName = "City Lights",
            genre = "Synthwave",
            artworkUri = "https://cdn.example.com/cover.jpg",
            audioUrl = "https://cdn.example.com/track.mp3",
            isOnlineTrack = true,
            trackReleaseYear = 2025,
            trackDurationMs = 180_000L,
            listenedMs = 64_000L,
            isQualifiedPlay = true,
            completed = false,
            playbackContext = "playlist",
            contextPlaylistId = "pl-10",
            contextPlaylistName = "Late Night Vibes",
            playedAtMs = 1_760_000_000_000L,
            endedAtMs = 1_760_000_064_000L,
            syncedToCloud = false,
            eventType = "session_summary",
            pauseCount = 2,
            seekCount = 1,
            bufferCount = 1,
            playbackSource = "online",
            isBackground = true,
            interruptionCount = 1,
            errorCount = 1,
            errorReason = "Temporary network drop"
        )
        dao.insertListeningEvent(event)
        dao.upsertListeningSession(
            com.example.data.ListeningSessionEntity(
                sessionId = event.sessionId,
                userId = event.userId,
                deviceId = event.deviceId,
                songId = event.songId,
                startedAtMs = event.playedAtMs,
                endedAtMs = event.endedAtMs,
                actualListenedMs = event.listenedMs,
                songDurationMs = event.trackDurationMs,
                qualifiedPlay = event.isQualifiedPlay,
                completed = event.completed,
                pauseCount = event.pauseCount,
                seekCount = event.seekCount,
                bufferCount = event.bufferCount,
                playbackSource = event.playbackSource,
                isBackground = event.isBackground,
                interruptionCount = event.interruptionCount,
                errorCount = event.errorCount,
                errorReason = event.errorReason
            )
        )

        var mode = "offline"
        var httpCallCount = 0
        val capturedPayloads = mutableListOf<String>()
        val capturedTokens = mutableListOf<String?>()
        val capturedApiKeys = mutableListOf<String?>()

        val interceptor = Interceptor { chain ->
            val req = chain.request()
            httpCallCount++
            capturedTokens += req.header("X-Firebase-Auth")
            capturedApiKeys += req.header("apikey")
            val buf = Buffer()
            req.body?.writeTo(buf)
            capturedPayloads += buf.readUtf8()

            when (mode) {
                "offline" -> throw IOException("No network")
                "500" -> Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(500)
                    .message("Internal Server Error")
                    .body("{\"error\":\"db temporary\"}".toResponseBody("application/json".toMediaType()))
                    .build()
                "401_then_200" -> {
                    val token = req.header("X-Firebase-Auth")
                    if (token == "stale-token") {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(401)
                            .message("Unauthorized")
                            .body("{\"error\":\"Token expired\"}".toResponseBody("application/json".toMediaType()))
                            .build()
                    } else {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("{\"ok\":true,\"result\":{\"inserted\":1,\"skipped\":0}}".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                }
                else -> error("Unexpected mode")
            }
        }

        val testClient = OkHttpClient.Builder().addInterceptor(interceptor).build()
        var refreshCount = 0
        val repo = ListeningAnalyticsRepository(
            context = context,
            musicDao = dao,
            httpClient = testClient,
            tokenProvider = { forceRefresh ->
                if (forceRefresh) {
                    refreshCount++
                    "fresh-token"
                } else {
                    "stale-token"
                }
            },
            supabaseUrlProvider = { "https://oobzfsnjhpbcfhmubvgn.supabase.co" },
            supabaseAnonKeyProvider = { "public-anon-test-key" },
            isConfiguredProvider = { true }
        )

        ListeningAnalyticsSyncWorker.testUidProvider = { "firebase-uid-123" }
        ListeningAnalyticsSyncWorker.testRepositoryFactory = { repo }

        // 1. Offline failure -> Result.retry() and Room remains unsynced
        val workerOffline = TestListenableWorkerBuilder<ListeningAnalyticsSyncWorker>(context).build()
        assertEquals(ListenableWorker.Result.retry(), workerOffline.doWork())
        assertEquals(1, dao.getUnsyncedListeningEventsForUser("firebase-uid-123", 10).size)

        // 2. Server 500 -> Result.retry() and Room remains unsynced
        mode = "500"
        val worker500 = TestListenableWorkerBuilder<ListeningAnalyticsSyncWorker>(context).build()
        assertEquals(ListenableWorker.Result.retry(), worker500.doWork())
        assertEquals(1, dao.getUnsyncedListeningEventsForUser("firebase-uid-123", 10).size)

        // 3. Expired token -> 401 -> refreshes token once -> 200 -> Room marked synced
        mode = "401_then_200"
        val workerSuccess = TestListenableWorkerBuilder<ListeningAnalyticsSyncWorker>(context).build()
        assertEquals(ListenableWorker.Result.success(), workerSuccess.doWork())
        assertEquals(1, refreshCount)
        assertTrue(dao.getUnsyncedListeningEventsForUser("firebase-uid-123", 10).isEmpty())

        // Verify payload & headers match wrapped-api Edge Function contract
        val lastBody = JSONObject(capturedPayloads.last())
        assertEquals("sync_events", lastBody.getString("action"))
        val evJson = lastBody.getJSONArray("events").getJSONObject(0)
        assertEquals("evt-offline-1", evJson.getString("event_id"))
        assertEquals("playlist", evJson.getString("playback_context"))
        assertEquals("Late Night Vibes", evJson.getString("context_playlist_name"))
        assertEquals(2025, evJson.getInt("track_release_year"))
        assertEquals("session_summary", evJson.getString("event_type"))
        assertEquals(2, evJson.getInt("pause_count"))
        assertEquals(1, evJson.getInt("seek_count"))
        assertEquals(1, evJson.getInt("buffer_count"))
        assertEquals("online", evJson.getString("playback_source"))
        assertTrue(evJson.getBoolean("is_background"))
        assertEquals(1, evJson.getInt("interruption_count"))
        assertEquals(1, evJson.getInt("error_count"))
        assertEquals("Temporary network drop", evJson.getString("error_reason"))
        assertEquals("fresh-token", capturedTokens.last())
        assertEquals("public-anon-test-key", capturedApiKeys.last())
        assertFalse(evJson.has("user_id")) // Server derives UID from verified Firebase JWT
        assertEquals("synced", dao.getListeningSessionsForUser("firebase-uid-123").first().syncStatus)

        // 4. Re-running worker does NOT upload duplicate events
        val callsBeforeDuplicateCheck = httpCallCount
        val workerNoop = TestListenableWorkerBuilder<ListeningAnalyticsSyncWorker>(context).build()
        assertEquals(ListenableWorker.Result.success(), workerNoop.doWork())
        assertEquals(callsBeforeDuplicateCheck, httpCallCount)
    }

    @Test
    fun workerSkipsWithoutErrorWhenUserIsSignedOut() = runBlocking {
        var repoBuilt = false
        ListeningAnalyticsSyncWorker.testUidProvider = { null }
        ListeningAnalyticsSyncWorker.testRepositoryFactory = {
            repoBuilt = true
            ListeningAnalyticsRepository(context, db.musicDao())
        }
        val worker = TestListenableWorkerBuilder<ListeningAnalyticsSyncWorker>(context).build()
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertFalse(repoBuilt)
    }
}
