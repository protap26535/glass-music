package com.example.wrapped

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ListeningEventEntity
import com.example.data.ListeningSessionEntity
import com.example.data.MusicDatabase
import com.example.data.MusicRepository
import com.example.data.OnlineArtist
import com.example.data.Song
import com.example.data.SongSourceType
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WrappedGuestMigrationAndMetricsTest {

    private lateinit var context: Context
    private lateinit var db: MusicDatabase

    @Before
    fun setup() {
        WrappedScheduleManager.resetClockAnchorForTests()
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("glass_wrapped_guest_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        WrappedScheduleManager.resetClockAnchorForTests()
        db.close()
    }

    private fun dhakaEpoch(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute)
            .atZone(WrappedScheduleManager.DHAKA_ZONE)
            .toInstant()
            .toEpochMilli()

    private fun makeSong(
        id: String,
        title: String = "Track $id",
        artist: String = "Artist $id",
        artworkUri: String? = "https://cdn.example.com/$id.jpg"
    ) = Song(
        path = "https://cdn.example.com/$id.mp3",
        title = title,
        artist = artist,
        duration = 200_000L,
        album = "Album $id",
        year = 2025,
        genre = "Synthwave",
        artworkUri = artworkUri,
        sourceType = SongSourceType.ONLINE,
        id = id,
        artistId = "artist-$id",
        albumId = "album-$id",
        audioUrl = "https://cdn.example.com/$id.mp3",
        isPublished = true
    )

    private fun makeEvent(
        eventId: String,
        userId: String,
        songId: String = "song-1",
        title: String = "Midnight Track",
        artist: String = "Luna",
        listenedMs: Long = 120_000L,
        playedAtMs: Long = dhakaEpoch(2026, 11, 6, 20), // Friday evening
        completed: Boolean = true,
        eventType: String = "complete",
        artworkUri: String? = "https://old.cdn.example.com/$songId.jpg"
    ) = ListeningEventEntity(
        eventId = eventId,
        sessionId = "sess-$eventId",
        userId = userId,
        deviceId = "pixel-test",
        songId = songId,
        songPath = "https://cdn.example.com/$songId.mp3",
        songTitle = title,
        artistId = "artist-$artist",
        artistName = artist,
        albumId = "alb-$artist",
        albumName = "Album $artist",
        genre = "Synthwave",
        artworkUri = artworkUri,
        audioUrl = "https://cdn.example.com/$songId.mp3",
        isOnlineTrack = true,
        trackDurationMs = 200_000L,
        listenedMs = listenedMs,
        isQualifiedPlay = true,
        completed = completed,
        playedAtMs = playedAtMs,
        endedAtMs = playedAtMs + listenedMs,
        syncedToCloud = false,
        eventType = eventType
    )

    @Test
    fun guestUuidPersistsAcrossInstancesAndOfflineWrappedAggregatesWithoutCloud() = runBlocking {
        val dao = db.musicDao()
        var nowMs = dhakaEpoch(2026, 11, 1, 10)
        val manager1 = GuestDataMigrationManager(context = context, musicDao = dao, clockMs = { nowMs })
        val guestId1 = manager1.getOrCreateGuestUuid()
        assertTrue(guestId1.startsWith("guest_"))

        // Second manager instance backed by the same Room DB & prefs resolves identical guest UUID
        val manager2 = GuestDataMigrationManager(context = context, musicDao = dao, clockMs = { nowMs })
        val guestId2 = manager2.getOrCreateGuestUuid()
        assertEquals(guestId1, guestId2)

        // Set authoritative clock inside Q3 2026 publication window (Oct 1 - Oct 7, Asia/Dhaka)
        val oct3 = dhakaEpoch(2026, 10, 3, 12)
        WrappedScheduleManager.wallClockProvider = { oct3 }

        // Record offline guest events in Sep 2026 (Q3) using persistent guest_<uuid> and legacy alias
        val t1 = dhakaEpoch(2026, 9, 6, 18) // Sunday in Q3
        dao.insertListeningEvent(makeEvent("g-ev-1", guestId1, songId = "s1", title = "Guest Anthem", playedAtMs = t1))
        dao.insertListeningEvent(makeEvent("g-ev-2", ListeningAnalyticsTracker.LOCAL_GUEST_USER_ID, songId = "s2", title = "Legacy Track", playedAtMs = t1 + 300_000L))

        val repo = WrappedRepository(
            context = context,
            musicDao = dao,
            musicRepository = MusicRepository(dao, context),
            guestMigrationManager = manager2
        )
        val recap = repo.loadWrappedRecap(
            window = WrappedScheduleManager.quarterlyWindowForQuarter(2026, 3),
            userId = null,
            displayName = "Guest",
            onlineArtists = emptyList(),
            knownSongs = emptyList()
        )
        assertFalse(recap.personal.isEmpty)
        assertFalse(recap.isFromCloud)
        assertEquals(2, recap.personal.totalQualifiedPlays)
        assertEquals(240_000L, recap.personal.totalListenMs)
        assertEquals(2, recap.personal.topSongs.size)
    }

    @Test
    fun sevenDayGuestSignInReminderRespectsThresholdEventsDismissalAndAuthClear() = runBlocking {
        val dao = db.musicDao()
        val startMs = dhakaEpoch(2026, 11, 1, 9)
        var nowMs = startMs
        val manager = GuestDataMigrationManager(context = context, musicDao = dao, clockMs = { nowMs })

        val guestId = manager.getOrCreateGuestUuid()

        // 1. Day 0, 0 events -> hidden
        assertFalse(manager.evaluateReminderEligibility(isAuthenticated = false))
        assertFalse(manager.shouldShowSignInReminder.value)

        // 2. Day 8, still 0 events -> stays hidden
        nowMs = startMs + GuestDataMigrationManager.SEVEN_DAYS_MS + 60_000L
        assertFalse(manager.evaluateReminderEligibility(isAuthenticated = false))
        assertFalse(manager.shouldShowSignInReminder.value)

        // 3. Record 1 guest event at Day 2 -> Day 6 still hidden, Day 7+ shows banner
        nowMs = startMs + GuestDataMigrationManager.SEVEN_DAYS_MS - 1_000L
        dao.insertListeningEvent(makeEvent("rem-ev-1", guestId, playedAtMs = startMs + 3_600_000L))
        assertFalse(manager.evaluateReminderEligibility(isAuthenticated = false))

        nowMs = startMs + GuestDataMigrationManager.SEVEN_DAYS_MS
        assertTrue(manager.evaluateReminderEligibility(isAuthenticated = false))
        assertTrue(manager.shouldShowSignInReminder.value)

        // 4. Dismiss -> hidden immediately & snoozed for another full 7 days
        manager.dismissSignInReminder()
        assertFalse(manager.shouldShowSignInReminder.value)

        nowMs += GuestDataMigrationManager.SEVEN_DAYS_MS - 5_000L
        assertFalse(manager.evaluateReminderEligibility(isAuthenticated = false))

        nowMs += 5_000L
        assertTrue(manager.evaluateReminderEligibility(isAuthenticated = false))

        // 5. Evaluating with authenticated = true immediately clears reminder
        assertFalse(manager.evaluateReminderEligibility(isAuthenticated = true))
        assertFalse(manager.shouldShowSignInReminder.value)
    }

    @Test
    fun verifiedMigrationOnlyUpdatesRoomOnOkTruePreservesEventIdsAndRetriesSafelyOnFailure() = runBlocking {
        val dao = db.musicDao()
        var nowMs = dhakaEpoch(2026, 11, 10, 12)
        var mode = "io_error"
        var capturedPayloads = mutableListOf<JSONObject>()
        var refreshCalls = 0

        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val buf = Buffer()
            req.body?.writeTo(buf)
            capturedPayloads += JSONObject(buf.readUtf8())
            when (mode) {
                "io_error" -> throw IOException("No network")
                "http_500" -> Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(500)
                    .message("Server Error")
                    .body("""{"ok":false,"error":"temporary db lock"}""".toResponseBody("application/json".toMediaType()))
                    .build()
                "401_then_200" -> {
                    if (req.header("X-Firebase-Auth") == "stale-jwt") {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(401)
                            .message("Unauthorized")
                            .body("""{"ok":false,"error":"expired"}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    } else {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("""{"ok":true,"result":{"migrated":2,"duplicates":0}}""".toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                }
                else -> error("Unexpected mode $mode")
            }
        }

        val manager = GuestDataMigrationManager(
            context = context,
            musicDao = dao,
            httpClient = OkHttpClient.Builder().addInterceptor(interceptor).build(),
            tokenProvider = { force ->
                if (force) {
                    refreshCalls++
                    "fresh-jwt"
                } else {
                    "stale-jwt"
                }
            },
            supabaseUrlProvider = { "https://oobzfsnjhpbcfhmubvgn.supabase.co" },
            supabaseAnonKeyProvider = { "anon-key" },
            isConfiguredProvider = { true },
            clockMs = { nowMs }
        )

        val guestId = manager.getOrCreateGuestUuid()
        val ev1 = makeEvent("mig-ev-1", guestId, songId = "s-mig-1")
        val ev2 = makeEvent("mig-ev-2", guestId, songId = "s-mig-2")
        dao.insertListeningEvent(ev1)
        dao.insertListeningEvent(ev2)
        dao.upsertListeningSession(
            ListeningSessionEntity(
                sessionId = ev1.sessionId,
                userId = guestId,
                deviceId = "pixel-test",
                songId = ev1.songId,
                startedAtMs = ev1.playedAtMs,
                endedAtMs = ev1.endedAtMs,
                actualListenedMs = ev1.listenedMs,
                songDurationMs = ev1.trackDurationMs,
                qualifiedPlay = true,
                completed = true
            )
        )

        // 1. Offline failure leaves Room guest rows completely untouched
        val offlineRes = manager.onAuthenticatedUserSignedIn("firebase-uid-999")
        assertTrue(offlineRes is GuestMigrationOutcome.RetryableFailure)
        assertEquals(2, dao.getGuestListeningEventCount(listOf(guestId)))
        assertEquals(0, dao.getListeningEventCountForUser("firebase-uid-999"))
        assertNull(dao.getGuestListeningEvents(listOf(guestId), 10).first().migratedFromGuestId)

        // 2. HTTP 500 also preserves Room guest rows untouched
        mode = "http_500"
        val errRes = manager.migrateGuestDataIfNeeded("firebase-uid-999")
        assertTrue(errRes is GuestMigrationOutcome.RetryableFailure)
        assertEquals(2, dao.getGuestListeningEventCount(listOf(guestId)))

        // 3. Network returns -> 401 triggers token refresh -> 200 ok=true -> Room finalized atomically
        mode = "401_then_200"
        val okRes = manager.migrateGuestDataIfNeeded("firebase-uid-999")
        assertTrue(okRes is GuestMigrationOutcome.Migrated)
        assertEquals(2, (okRes as GuestMigrationOutcome.Migrated).migratedEvents)
        assertEquals(1, refreshCalls)
        assertEquals(0, dao.getGuestListeningEventCount(listOf(guestId)))
        assertEquals(2, dao.getListeningEventCountForUser("firebase-uid-999"))

        val migratedEvents = dao.getListeningEventsInRange("firebase-uid-999", 0L, Long.MAX_VALUE)
        assertEquals(setOf("mig-ev-1", "mig-ev-2"), migratedEvents.map { it.eventId }.toSet())
        assertTrue(migratedEvents.all { it.migratedFromGuestId == guestId && it.syncedToCloud && it.syncStatus == "synced" })

        val migratedSessions = dao.getListeningSessionsForUser("firebase-uid-999")
        assertEquals(1, migratedSessions.size)
        assertEquals(guestId, migratedSessions.first().migratedFromGuestId)

        // Payload matches Edge Function contract
        val sentPayload = capturedPayloads.last()
        assertEquals("migrate_guest_events", sentPayload.getString("action"))
        assertEquals(guestId, sentPayload.getString("guest_user_id"))
        assertEquals(2, sentPayload.getJSONArray("events").length())

        // 4. Subsequent sign-in check finds 0 pending guest events -> NothingToMigrate (no duplicate upload)
        val countBefore = capturedPayloads.size
        assertEquals(GuestMigrationOutcome.NothingToMigrate, manager.migrateGuestDataIfNeeded("firebase-uid-999"))
        assertEquals(countBefore, capturedPayloads.size)
    }

    @Test
    fun accountIsolationPreventsCrossUserLeakAcrossUserAUserBAndGuest() = runBlocking {
        val dao = db.musicDao()
        val manager = GuestDataMigrationManager(context = context, musicDao = dao)
        val guestId = manager.getOrCreateGuestUuid()

        val oct3 = dhakaEpoch(2026, 10, 3, 12)
        WrappedScheduleManager.wallClockProvider = { oct3 }

        val t = dhakaEpoch(2026, 9, 7, 19)
        dao.insertListeningEvent(makeEvent("iso-a1", "user-alpha", songId = "song-alpha", title = "Alpha Song", playedAtMs = t))
        dao.insertListeningEvent(makeEvent("iso-b1", "user-beta", songId = "song-beta", title = "Beta Song", playedAtMs = t))
        dao.insertListeningEvent(makeEvent("iso-g1", guestId, songId = "song-guest", title = "Guest Song", playedAtMs = t))

        val repo = WrappedRepository(
            context = context,
            musicDao = dao,
            musicRepository = MusicRepository(dao, context),
            guestMigrationManager = manager
        )
        val window = WrappedScheduleManager.quarterlyWindowForQuarter(2026, 3)

        val alphaRecap = repo.loadWrappedRecap(window, "user-alpha", "Alpha", emptyList(), emptyList())
        assertEquals(listOf("song-alpha"), alphaRecap.personal.topSongs.map { it.songId })

        val betaRecap = repo.loadWrappedRecap(window, "user-beta", "Beta", emptyList(), emptyList())
        assertEquals(listOf("song-beta"), betaRecap.personal.topSongs.map { it.songId })

        val guestRecap = repo.loadWrappedRecap(window, null, "Guest", emptyList(), emptyList())
        assertEquals(listOf("song-guest"), guestRecap.personal.topSongs.map { it.songId })
    }

    @Test
    fun accumulatorCapturesQueueNextQueuePreviousAndReplayLifecycleEvents() {
        var elapsed = 1_000L
        var wall = dhakaEpoch(2026, 11, 8, 15)
        var seq = 0
        val acc = ListeningSessionAccumulator(
            deviceId = "pixel-test",
            elapsedClockMs = { elapsed },
            wallClockMs = { wall },
            idGenerator = { "acc-${++seq}" }
        )

        val song1 = makeSong("q1", "First Orbit")
        val song2 = makeSong("q2", "Second Orbit")
        acc.onTrackStarted(song1, "u1", 200_000L, isPlaying = true)
        elapsed += 35_000L
        wall += 35_000L

        // Queue next logs queue_next lifecycle point and emits ended session accurately
        acc.onQueueAction(actionType = "queue_next", positionMs = 35_000L)
        val evNext = acc.onTrackSkipped(positionMs = 35_000L)
        assertNotNull(evNext)
        assertEquals(35_000L, evNext!!.listenedMs)
        assertTrue(evNext.lifecycleMetadataJson.contains("\"queue_next\""))

        // Start song2, manually/repeat replay, flush completed session
        acc.onTrackStarted(song2, "u1", 200_000L, isPlaying = true)
        elapsed += 45_000L
        wall += 45_000L
        acc.onTrackReplayed(positionMs = 45_000L)
        val replayEv = acc.onTrackCompleted()
        assertNotNull(replayEv)
        assertEquals("complete", replayEv!!.eventType)
        assertEquals(45_000L, replayEv.listenedMs)
        assertTrue(replayEv.completed)
        assertTrue(replayEv.lifecycleMetadataJson.contains("\"replay\""))

        // Start song2 again and hit queue_previous before stopping
        acc.onTrackStarted(song2, "u1", 200_000L, isPlaying = true)
        elapsed += 12_000L
        wall += 12_000L
        acc.onQueueAction(actionType = "queue_previous", positionMs = 12_000L)
        val prevEv = acc.onPlaybackStopped()
        assertNotNull(prevEv)
        assertEquals(12_000L, prevEv!!.listenedMs)
        assertFalse(prevEv.isQualifiedPlay)
        assertTrue(prevEv.lifecycleMetadataJson.contains("\"queue_previous\""))
    }

    @Test
    fun calculatorComputesWeekendVsWeekdayMostCompletedMostSkippedMostReplayedConsecutiveAndHeatmap() {
        val window = WrappedScheduleManager.quarterlyWindowForQuarter(2026, 3)
        // Friday Sep 4, 2026 (weekday): 2 back-to-back sessions within 5m
        val fri1 = dhakaEpoch(2026, 9, 4, 19, 0)
        val fri2 = fri1 + 150_000L // within 15m gap -> consecutive streak = 2
        // Saturday Sep 5, 2026 (weekend): 3 back-to-back sessions + skips
        val sat1 = dhakaEpoch(2026, 9, 5, 14, 0)
        val sat2 = sat1 + 220_000L
        val sat3 = sat2 + 220_000L

        val events = listOf(
            // Song Completed Champion (2 completions, 200s total)
            makeEvent("w1", "u1", songId = "s-comp", title = "Finish Line", artist = "Alpha", listenedMs = 100_000L, playedAtMs = fri1, completed = true, eventType = "complete"),
            makeEvent("w2", "u1", songId = "s-comp", title = "Finish Line", artist = "Alpha", listenedMs = 100_000L, playedAtMs = fri2, completed = true, eventType = "complete"),
            // Weekend Replay Artist Champion ("Beta" repeated twice + explicit replay)
            makeEvent("w3", "u1", songId = "s-rep", title = "Endless Echo", artist = "Beta", listenedMs = 150_000L, playedAtMs = sat1, completed = true, eventType = "replay"),
            makeEvent("w4", "u1", songId = "s-rep", title = "Endless Echo", artist = "Beta", listenedMs = 150_000L, playedAtMs = sat2, completed = false, eventType = "session_summary"),
            // Skip Champion ("Skippy" skipped twice)
            makeEvent("w5", "u1", songId = "s-skip", title = "Quick Skip", artist = "Gamma", listenedMs = 40_000L, playedAtMs = sat3, completed = false, eventType = "skip"),
            makeEvent("w6", "u1", songId = "s-skip", title = "Quick Skip", artist = "Gamma", listenedMs = 60_000L, playedAtMs = sat3 + 90_000L, completed = false, eventType = "skip")
        )

        val personal = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = "u1",
            displayName = "Listener",
            window = window,
            eventsInWindow = events,
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet()
        )

        // Weekday (Friday) = 200_000ms, Weekend (Saturday) = 400_000ms
        assertEquals(200_000L, personal.habits.weekdayListenMs)
        assertEquals(400_000L, personal.habits.weekendListenMs)
        assertEquals(33.3f, personal.habits.weekdayRatioPercent, 0.2f)
        assertEquals(66.7f, personal.habits.weekendRatioPercent, 0.2f)

        assertEquals("s-comp", personal.mostCompletedSong?.songId)
        assertEquals("s-skip", personal.mostSkippedSong?.songId)
        assertEquals("Beta", personal.mostReplayedArtist?.artistName)

        // Saturday has 4 closely spaced sessions within 15m of each other
        assertEquals(4, personal.consecutiveSessionsMax)

        // Daily heatmap has 2 distinct days (2026-09-04 and 2026-09-05)
        assertEquals(2, personal.dailyHeatmap.size)
        assertEquals("2026-09-04", personal.dailyHeatmap[0].date)
        assertEquals(200_000L, personal.dailyHeatmap[0].listenMs)
        assertEquals("2026-09-05", personal.dailyHeatmap[1].date)
        assertEquals(400_000L, personal.dailyHeatmap[1].listenMs)
        assertEquals(5, personal.calculationVersion)
        assertEquals(3, personal.timeline.size)
    }

    @Test
    fun dynamicArtworkRefreshUpdatesStaleUrlsAndHandlesMissingArtworkGracefully() {
        val window = WrappedScheduleManager.quarterlyWindowForQuarter(2026, 3)
        val staleEvent = makeEvent(
            eventId = "art-1",
            userId = "u-art",
            songId = "song-fresh",
            title = "Refreshed Cover Track",
            artist = "Nova",
            playedAtMs = dhakaEpoch(2026, 9, 5, 20),
            artworkUri = "https://stale.old-domain.invalid/old.jpg"
        )
        val missingArtEvent = makeEvent(
            eventId = "art-2",
            userId = "u-art",
            songId = "song-no-art",
            title = "Minimalist Track",
            artist = "Silent Cover",
            playedAtMs = dhakaEpoch(2026, 9, 5, 21),
            artworkUri = null
        )

        val freshCatalogSong = makeSong(
            id = "song-fresh",
            title = "Refreshed Cover Track",
            artist = "Nova",
            artworkUri = "https://fresh.r2.dev/cover-new.jpg"
        )

        val computed = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = "u-art",
            displayName = "ArtFan",
            window = window,
            eventsInWindow = listOf(staleEvent, missingArtEvent),
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet(),
            artistImageLookup = mapOf("nova" to "https://fresh.r2.dev/artist-nova.jpg"),
            catalogSongLookup = mapOf("song-fresh" to freshCatalogSong)
        )

        val serialized = WrappedJsonCodec.serializePersonalToJson(computed)
        // Parse snapshot using catalog override to verify stale cached artwork URL gets refreshed cleanly
        val rehydrated = WrappedJsonCodec.parsePersonalSnapshotJson(
            snapshotObj = serialized,
            artistImageLookup = mapOf("nova" to "https://fresh.r2.dev/artist-nova-v2.jpg"),
            catalogSongLookup = mapOf(
                "song-fresh" to freshCatalogSong.copy(artworkUri = "https://fresh.r2.dev/cover-v2.jpg")
            )
        )

        val refreshedTop = rehydrated.topSongs.first { it.songId == "song-fresh" }
        assertEquals("https://fresh.r2.dev/cover-v2.jpg", refreshedTop.artworkUri)
        val missingTop = rehydrated.topSongs.first { it.songId == "song-no-art" }
        assertNull(missingTop.artworkUri)

        val novaArtist = rehydrated.topArtists.first { it.artistName == "Nova" }
        assertEquals("https://fresh.r2.dev/artist-nova-v2.jpg", novaArtist.imageUrl)
        val missingArtist = rehydrated.topArtists.first { it.artistName == "Silent Cover" }
        assertNull(missingArtist.imageUrl)
    }
}
