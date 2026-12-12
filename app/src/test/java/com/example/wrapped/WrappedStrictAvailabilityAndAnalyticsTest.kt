package com.example.wrapped

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.ListeningEventEntity
import com.example.data.ListeningSessionEntity
import com.example.data.MusicDatabase
import com.example.data.MusicRepository
import com.example.data.Song
import com.example.data.SongSourceType
import com.example.data.WrappedSnapshotCacheEntity
import com.example.firebase.AppUser
import com.example.player.MusicPlaybackManager
import com.example.player.PlaybackState
import com.example.ui.NavigationBackStack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WrappedStrictAvailabilityAndAnalyticsTest {

    private lateinit var context: Context
    private lateinit var db: MusicDatabase
    private lateinit var scope: CoroutineScope

    @Before
    fun setup() {
        WrappedScheduleManager.resetClockAnchorForTests()
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("glass_wrapped_guest_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @After
    fun tearDown() {
        scope.cancel()
        WrappedScheduleManager.resetClockAnchorForTests()
        db.close()
    }

    private fun dhakaEpoch(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute)
            .atZone(WrappedScheduleManager.DHAKA_ZONE)
            .toInstant()
            .toEpochMilli()

    private fun makeSong(id: String, durationMs: Long = 180_000L): Song = Song(
        path = "https://cdn.glassmusic.test/$id.mp3",
        title = "Song $id",
        artist = "Artist $id",
        duration = durationMs,
        album = "Album $id",
        year = 2026,
        genre = "Indie",
        artworkUri = "https://cdn.glassmusic.test/$id.jpg",
        sourceType = SongSourceType.ONLINE,
        id = id,
        artistId = "art-$id",
        albumId = "alb-$id",
        audioUrl = "https://cdn.glassmusic.test/$id.mp3",
        isPublished = true
    )

    private fun makeListeningEvent(
        id: String,
        userId: String,
        playedAtMs: Long,
        listenedMs: Long = 120_000L
    ): ListeningEventEntity = ListeningEventEntity(
        eventId = id,
        sessionId = "sess-$id",
        userId = userId,
        deviceId = "dev-strict",
        songId = "song-$id",
        songPath = "https://cdn.glassmusic.test/$id.mp3",
        songTitle = "Title $id",
        artistName = "Artist $id",
        albumName = "Album $id",
        genre = "Synthwave",
        trackDurationMs = 180_000L,
        listenedMs = listenedMs,
        isQualifiedPlay = true,
        completed = true,
        playedAtMs = playedAtMs,
        endedAtMs = playedAtMs + listenedMs,
        syncedToCloud = false
    )

    @Test
    fun exactDhakaWindowsAllowOnlyJan1To10YearlyAndAprJulOct1To7Quarterly() {
        // Yearly 2026: active Jan 1..10 2027, expires Jan 11 2027 00:00 Asia/Dhaka
        val jan1 = dhakaEpoch(2027, 1, 1, 0, 0)
        val jan10Late = dhakaEpoch(2027, 1, 10, 23, 59)
        val jan11Midnight = dhakaEpoch(2027, 1, 11, 0, 0)

        assertEquals("2026", WrappedScheduleManager.getPublicationStatus(jan1).activeYearly?.periodKey)
        assertNull(WrappedScheduleManager.getPublicationStatus(jan1).activeQuarterly)
        assertEquals("2026", WrappedScheduleManager.getPublicationStatus(jan10Late).activeYearly?.periodKey)
        assertFalse(WrappedScheduleManager.getPublicationStatus(jan11Midnight).isAnyWrappedAvailable)

        // Q1: Apr 1..7 active, Apr 8 00:00 expired
        assertEquals("2026-Q1", WrappedScheduleManager.getPublicationStatus(dhakaEpoch(2026, 4, 1, 0, 0)).activeQuarterly?.periodKey)
        assertEquals("2026-Q1", WrappedScheduleManager.getPublicationStatus(dhakaEpoch(2026, 4, 7, 23, 59)).activeQuarterly?.periodKey)
        assertFalse(WrappedScheduleManager.getPublicationStatus(dhakaEpoch(2026, 4, 8, 0, 0)).isAnyWrappedAvailable)

        // Q2: Jul 1..7 active, Jul 8 00:00 expired
        assertEquals("2026-Q2", WrappedScheduleManager.getPublicationStatus(dhakaEpoch(2026, 7, 1, 0, 0)).activeQuarterly?.periodKey)
        assertEquals("2026-Q2", WrappedScheduleManager.getPublicationStatus(dhakaEpoch(2026, 7, 7, 23, 59)).activeQuarterly?.periodKey)
        assertFalse(WrappedScheduleManager.getPublicationStatus(dhakaEpoch(2026, 7, 8, 0, 0)).isAnyWrappedAvailable)

        // Q3: Oct 1..7 active, Oct 8 00:00 expired
        assertEquals("2026-Q3", WrappedScheduleManager.getPublicationStatus(dhakaEpoch(2026, 10, 1, 0, 0)).activeQuarterly?.periodKey)
        assertEquals("2026-Q3", WrappedScheduleManager.getPublicationStatus(dhakaEpoch(2026, 10, 7, 23, 59)).activeQuarterly?.periodKey)
        assertFalse(WrappedScheduleManager.getPublicationStatus(dhakaEpoch(2026, 10, 8, 0, 0)).isAnyWrappedAvailable)

        // Quarterly timeline spans strictly the 3 months of that quarter
        val q2Window = WrappedScheduleManager.quarterlyWindowForQuarter(2026, 2)
        val q2Personal = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = "u1",
            displayName = "Aria",
            window = q2Window,
            eventsInWindow = listOf(makeListeningEvent("q2-1", "u1", dhakaEpoch(2026, 5, 10, 18))),
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet()
        )
        assertEquals(listOf(4, 5, 6), q2Personal.timeline.map { it.month })
        assertEquals(2, q2Personal.periodQuarter)
    }

    @Test
    fun zeroArchivePolicyEvictsRoomSnapshotCacheOutsideActiveWindowsWithoutTouchingListeningData() = runBlocking {
        val dao = db.musicDao()
        val repo = WrappedRepository(
            context = context,
            musicDao = dao,
            musicRepository = MusicRepository(dao, context)
        )

        // Real listening events + sessions recorded continuously during Dec (inactive period)
        val decEvent = makeListeningEvent("dec-1", "u-archive-test", dhakaEpoch(2026, 12, 10, 19))
        dao.insertListeningEvent(decEvent)
        dao.upsertListeningSession(
            ListeningSessionEntity(
                sessionId = decEvent.sessionId,
                userId = decEvent.userId,
                deviceId = decEvent.deviceId,
                songId = decEvent.songId,
                startedAtMs = decEvent.playedAtMs,
                endedAtMs = decEvent.endedAtMs,
                actualListenedMs = decEvent.listenedMs,
                songDurationMs = decEvent.trackDurationMs,
                qualifiedPlay = true,
                completed = true
            )
        )

        // Pre-populate stale/legacy Wrapped snapshot caches (Yearly, Q3, legacy Monthly)
        dao.upsertWrappedSnapshotCache(
            WrappedSnapshotCacheEntity(
                cacheKey = "personal|u-archive-test|yearly|2025",
                userId = "u-archive-test",
                scope = "personal",
                periodType = "yearly",
                periodKey = "2025",
                periodYear = 2025,
                periodMonth = null,
                isArchived = true,
                isImmutable = true,
                payloadJson = "{}"
            )
        )
        dao.upsertWrappedSnapshotCache(
            WrappedSnapshotCacheEntity(
                cacheKey = "personal|u-archive-test|monthly|2026-11",
                userId = "u-archive-test",
                scope = "personal",
                periodType = "monthly",
                periodKey = "2026-11",
                periodYear = 2026,
                periodMonth = 11,
                isArchived = false,
                isImmutable = false,
                payloadJson = "{}"
            )
        )

        // Clock is Dec 10, 2026 -> inactive period (Q4 has no Wrapped)
        WrappedScheduleManager.wallClockProvider = { dhakaEpoch(2026, 12, 10, 20) }

        val history = repo.loadWrappedHistory(
            userId = "u-archive-test",
            displayName = "Aria",
            onlineArtists = emptyList(),
            knownSongs = emptyList()
        )
        assertTrue("History must be empty outside active windows", history.isEmpty())

        val q3Window = WrappedScheduleManager.quarterlyWindowForQuarter(2026, 3)
        val thrown = runCatching {
            repo.loadWrappedRecap(
                window = q3Window,
                userId = "u-archive-test",
                displayName = "Aria",
                onlineArtists = emptyList(),
                knownSongs = emptyList()
            )
        }.exceptionOrNull()
        assertTrue(thrown is WrappedUnavailableException)

        // Wrapped cache purged, while listening_events & listening_sessions stay 100% intact
        assertTrue(dao.getWrappedSnapshotsHistoryCache("u-archive-test").isEmpty())
        assertEquals(1, dao.getListeningEventCountForUser("u-archive-test"))
        assertEquals(1, dao.getListeningSessionsForUser("u-archive-test").size)
    }

    @Test
    fun server410RejectionSyncsClockBlocksLocalFallbackAndTriggersCoordinatorDismissal() = runBlocking {
        val dao = db.musicDao()
        val uid = "uid-server-gate"
        val userFlow = kotlinx.coroutines.flow.MutableStateFlow<AppUser?>(
            AppUser(
                uid = uid,
                email = "listener@glassmusic.app",
                displayName = "Listener",
                photoUrl = null,
                isEmailVerified = true,
                providerId = "google.com",
                creationTimestamp = 1_700_000_000_000L
            )
        )

        // Even if device clock claims Oct 3 (active Q3), server responds 410 with real date Oct 8 00:01
        val tamperedDeviceOct3 = dhakaEpoch(2026, 10, 3, 12)
        val trueServerOct8 = dhakaEpoch(2026, 10, 8, 0, 1)
        WrappedScheduleManager.wallClockProvider = { tamperedDeviceOct3 }

        // Put valid local events for Q3 so local fallback WOULD succeed if not strictly gated
        dao.insertListeningEvent(makeListeningEvent("q3-real", uid, dhakaEpoch(2026, 8, 15, 19)))

        val rejectClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val body = """{"ok":false,"code":"WRAPPED_EXPIRED","expired":true,"server_now_epoch_ms":$trueServerOct8,"error":"Q3 2026 Wrapped expired"}"""
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(410)
                    .message("Gone")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val repo = WrappedRepository(
            context = context,
            musicDao = dao,
            musicRepository = MusicRepository(dao, context),
            httpClient = rejectClient,
            tokenProvider = { "jwt-ok" },
            supabaseUrlProvider = { "https://oobzfsnjhpbcfhmubvgn.supabase.co" },
            supabaseAnonKeyProvider = { "anon" },
            isConfiguredProvider = { true }
        )

        val ex = runCatching {
            repo.loadWrappedRecap(
                window = WrappedScheduleManager.quarterlyWindowForQuarter(2026, 3),
                userId = uid,
                displayName = "Listener",
                onlineArtists = emptyList(),
                knownSongs = emptyList()
            )
        }.exceptionOrNull()

        assertTrue("Expected WrappedUnavailableException, got $ex", ex is WrappedUnavailableException)
        assertTrue((ex as WrappedUnavailableException).isExpired)
        assertTrue(WrappedScheduleManager.isServerTimeSynced())
        assertFalse(WrappedScheduleManager.getPublicationStatus().isAnyWrappedAvailable)

        // Coordinator immediately clears UI/backstack callback when availability lapses
        var navPurged = false
        val coordinator = WrappedCoordinator(
            context = context,
            scope = scope,
            musicDao = dao,
            musicRepository = MusicRepository(dao, context),
            playbackManager = MusicPlaybackManager.getInstance(context),
            currentUserFlow = userFlow,
            onlineArtistsProvider = { emptyList() },
            knownSongsProvider = { emptyList() },
            httpClient = rejectClient,
            tokenProvider = { "jwt-ok" },
            supabaseUrlProvider = { "https://oobzfsnjhpbcfhmubvgn.supabase.co" },
            supabaseAnonKeyProvider = { "anon" },
            isConfiguredProvider = { true }
        )
        coordinator.onWrappedBecameUnavailable = { navPurged = true }
        coordinator.revalidateAvailability(forceNetworkCheck = false)

        assertTrue(navPurged)
        assertFalse(coordinator.isStoryVisible.value)
        assertNull(coordinator.activeRecap.value)
        // Listening event remains untouched!
        assertEquals(1, dao.getListeningEventCountForUser(uid))
    }

    @Test
    fun navigationBackStackRemovesWrappedHistoryRouteWhenWindowExpires() {
        val backStack = NavigationBackStack()
        backStack.navigateTo("settings")
        backStack.navigateTo("wrapped_history")
        assertEquals(listOf("home", "settings", "wrapped_history"), backStack.asList())

        assertTrue(backStack.removeRoute("wrapped_history"))
        assertEquals("settings", backStack.current)
        assertEquals(listOf("home", "settings"), backStack.asList())
        assertFalse(backStack.removeRoute("home"))
    }

    @Test
    fun continuousAnalytics365DaysCapturesAllEventsWithoutPerSecondRoomWrites() = runBlocking {
        val dao = db.musicDao()
        var elapsed = 1_000L
        var wall = dhakaEpoch(2026, 12, 10, 21) // Inactive Wrapped day -> capture MUST still work!
        var seq = 0

        val acc = ListeningSessionAccumulator(
            deviceId = "pixel-365",
            elapsedClockMs = { elapsed },
            wallClockMs = { wall },
            idGenerator = { "cont-${++seq}" }
        )

        val repo = ListeningAnalyticsRepository(context = context, musicDao = dao)
        val song = makeSong("s-365", durationMs = 200_000L)

        // Start track, play 20s, pause 40s (excluded), seek forward, play 15s -> total 35s qualified
        acc.onTrackStarted(song, userId = "uid-365", trackDurationMs = 200_000L, isPlaying = true)
        // Before flush/end: 0 Room writes (no per-second DB spam!)
        assertEquals(0, dao.getListeningEventCountForUser("uid-365"))

        elapsed += 20_000L
        wall += 20_000L
        acc.onPlaybackStateChanged(PlaybackState.PAUSED, isPlaying = false, trackDurationMs = 200_000L, playbackPositionMs = 20_000L)
        elapsed += 40_000L
        wall += 40_000L
        acc.onPlaybackStateChanged(PlaybackState.PLAYING, isPlaying = true, trackDurationMs = 200_000L, playbackPositionMs = 20_000L)
        acc.onSeekPerformed(120_000L)
        elapsed += 15_000L
        wall += 15_000L

        val completedEv = acc.onTrackCompleted()
        assertNotNull(completedEv)
        assertEquals(35_000L, completedEv!!.listenedMs)
        assertTrue(completedEv.isQualifiedPlay)
        assertEquals("complete", completedEv.eventType)

        assertTrue(repo.saveListeningEvent(completedEv))
        // Queue next + early skip after 8s -> captured cleanly as non-qualified skip event
        acc.onTrackStarted(song, userId = "uid-365", trackDurationMs = 200_000L, isPlaying = true)
        elapsed += 8_000L
        wall += 8_000L
        acc.onQueueAction("queue_next", 8_000L)
        val skipEv = acc.onTrackSkipped(8_000L)
        assertNotNull(skipEv)
        assertFalse(skipEv!!.isQualifiedPlay)
        assertEquals("skip", skipEv.eventType)
        assertTrue(skipEv.lifecycleMetadataJson.contains("\"queue_next\""))
        assertTrue(repo.saveListeningEvent(skipEv))

        assertEquals(2, dao.getListeningEventCountForUser("uid-365"))
        assertEquals(2, dao.getPendingSyncCountForUser("uid-365"))
    }
}
