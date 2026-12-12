package com.example.wrapped

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.ListeningEventEntity
import com.example.data.MusicDatabase
import com.example.data.MusicRepository
import com.example.data.OnlineArtist
import com.example.data.Song
import com.example.data.SongSourceType
import com.example.firebase.AppUser
import com.example.player.MusicPlaybackManager
import com.example.wrapped.ui.WrappedStorySlide
import com.example.wrapped.ui.buildGlobalSlides
import com.example.wrapped.ui.buildPersonalSlides
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WrappedProductionModeRestorationTest {

    private lateinit var context: Context
    private lateinit var db: MusicDatabase
    private lateinit var coordinatorScope: CoroutineScope

    @Before
    fun setup() {
        WrappedScheduleManager.resetClockAnchorForTests()
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("glass_wrapped_guest_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        context.getSharedPreferences("glass_wrapped_tracker_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        coordinatorScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @After
    fun tearDown() {
        coordinatorScope.cancel()
        WrappedScheduleManager.resetClockAnchorForTests()
        db.close()
    }

    private fun dhakaEpoch(year: Int, month: Int, day: Int, hour: Int = 20): Long =
        LocalDateTime.of(year, month, day, hour, 0)
            .atZone(WrappedScheduleManager.DHAKA_ZONE)
            .toInstant()
            .toEpochMilli()

    private fun makeSong(id: String, title: String, artist: String, genre: String, cover: String?, artistId: String): Song = Song(
        path = "https://cdn.glassmusic.test/$id.mp3",
        title = title,
        artist = artist,
        duration = 210_000L,
        album = "Album $title",
        year = 2026,
        genre = genre,
        artworkUri = cover,
        sourceType = SongSourceType.ONLINE,
        id = id,
        artistId = artistId,
        albumId = "alb-$id",
        audioUrl = "https://cdn.glassmusic.test/$id.mp3",
        isPublished = true
    )

    private fun makeEvent(
        eventId: String,
        userId: String,
        song: Song,
        playedAtMs: Long,
        listenedMs: Long = 145_000L,
        synced: Boolean = false
    ): ListeningEventEntity = ListeningEventEntity(
        eventId = eventId,
        sessionId = "sess-$eventId",
        userId = userId,
        deviceId = "pixel-prod-test",
        songId = song.id,
        songPath = song.path,
        songTitle = song.title,
        artistId = song.artistId,
        artistName = song.artist,
        albumId = song.albumId,
        albumName = song.album,
        genre = song.genre,
        artworkUri = song.artworkUri,
        audioUrl = song.audioUrl,
        isOnlineTrack = true,
        trackReleaseYear = 2026,
        trackDurationMs = song.duration,
        listenedMs = listenedMs,
        isQualifiedPlay = listenedMs >= 30_000L,
        completed = true,
        playedAtMs = playedAtMs,
        endedAtMs = playedAtMs + listenedMs,
        syncedToCloud = synced,
        eventType = "complete"
    )

    private suspend fun waitUntil(
        label: String = "condition",
        timeoutMs: Long = 5_000L,
        predicate: suspend () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            delay(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition '$label' was not satisfied within ${timeoutMs}ms", predicate())
    }

    @Test
    fun zeroEventsProducesEmptyPersonalRecapAndEmptyStorySlideInsteadOfDemoData() = runBlocking {
        val dao = db.musicDao()
        val userFlow = MutableStateFlow<AppUser?>(null)
        val offlineClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(503)
                    .message("Offline")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val jan3 = dhakaEpoch(2027, 1, 3, 12)
        WrappedScheduleManager.wallClockProvider = { jan3 }

        val coordinator = WrappedCoordinator(
            context = context,
            scope = coordinatorScope,
            musicDao = dao,
            musicRepository = MusicRepository(dao, context),
            playbackManager = MusicPlaybackManager.getInstance(context),
            currentUserFlow = userFlow,
            onlineArtistsProvider = { emptyList() },
            knownSongsProvider = { emptyList() },
            httpClient = offlineClient
        )

        val window = WrappedScheduleManager.yearlyWindowForYear(2026)
        coordinator.openWrappedWindow(window, scopeMode = "personal", startInOverview = false)
        waitUntil { !coordinator.isLoading.value && coordinator.activeRecap.value != null }

        val recap = coordinator.activeRecap.value!!
        assertTrue(recap.personal.isEmpty)
        assertEquals(0, recap.personal.totalQualifiedPlays)
        assertEquals(0L, recap.personal.totalListenMs)
        assertTrue(recap.personal.topSongs.isEmpty())
        assertTrue(recap.personal.topArtists.isEmpty())

        // No demo rows inserted into Room
        val guestId = coordinator.guestMigrationManager.getOrCreateGuestUuidSync()
        assertEquals(0, dao.getListeningEventCountForUser(guestId))

        // Slide sequence safely shows PersonalEmpty state
        val slides = buildPersonalSlides(recap.personal, recap.global, recap.personalVsGlobal)
        assertEquals(1, slides.size)
        assertTrue(slides.first() is WrappedStorySlide.PersonalEmpty)
    }

    @Test
    fun guestListeningPersistsLocallyAndMigratesCleanlyOnSignInWithCatalogArtworkRefresh() = runBlocking {
        val dao = db.musicDao()
        val userFlow = MutableStateFlow<AppUser?>(null)
        val songListFlow = MutableStateFlow<List<Song>>(emptyList())
        val artistListFlow = MutableStateFlow<List<OnlineArtist>>(emptyList())

        val songA = makeSong("song-aurora", "Aurora Drift", "Lina Ray", "Synthwave", cover = null, artistId = "art-lina")
        val songB = makeSong("song-velvet", "Velvet Tide", "Kael Thorne", "Indie", cover = null, artistId = "art-kael")

        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"ok":true}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val coordinator = WrappedCoordinator(
            context = context,
            scope = coordinatorScope,
            musicDao = dao,
            musicRepository = MusicRepository(dao, context),
            playbackManager = MusicPlaybackManager.getInstance(context),
            currentUserFlow = userFlow,
            onlineArtistsProvider = { artistListFlow.value },
            knownSongsProvider = { songListFlow.value },
            httpClient = mockClient,
            tokenProvider = { "mock-jwt" },
            supabaseUrlProvider = { "https://mock.supabase.co" },
            supabaseAnonKeyProvider = { "mock-anon" },
            isConfiguredProvider = { true }
        )

        val oct3 = dhakaEpoch(2026, 10, 3, 12)
        WrappedScheduleManager.wallClockProvider = { oct3 }

        val guestUid = coordinator.guestMigrationManager.getOrCreateGuestUuidSync()
        assertTrue(GuestDataMigrationManager.isGuestId(guestUid))

        val q3Window = WrappedScheduleManager.quarterlyWindowForQuarter(2026, 3)
        dao.insertListeningEvent(makeEvent("g-1", guestUid, songA, dhakaEpoch(2026, 9, 5, 21)))
        dao.insertListeningEvent(makeEvent("g-2", guestUid, songA, dhakaEpoch(2026, 9, 6, 22)))
        dao.insertListeningEvent(makeEvent("g-3", guestUid, songB, dhakaEpoch(2026, 9, 7, 14)))

        // Open real Q3 Wrapped as Guest -> computed purely from Room events
        coordinator.openWrappedWindow(q3Window, scopeMode = "personal", startInOverview = false)
        waitUntil("guest wrapped load") { !coordinator.isLoading.value && coordinator.activeRecap.value != null }

        val guestRecap = coordinator.activeRecap.value!!
        assertFalse(guestRecap.isFromCloud)
        assertEquals(3, guestRecap.personal.totalQualifiedPlays)
        assertEquals(435_000L, guestRecap.personal.totalListenMs)
        assertEquals("song-aurora", guestRecap.personal.topSongs.first().songId)
        assertEquals("Lina Ray", guestRecap.personal.topArtists.first().artistName)
        assertEquals(null, guestRecap.personal.topSongs.first().artworkUri)

        // Dynamic catalog refresh propagates real song cover & artist portrait onto active recap
        songListFlow.value = listOf(
            songA.copy(artworkUri = "https://cdn.glassmusic.test/covers/aurora-hd.jpg"),
            songB.copy(artworkUri = "https://cdn.glassmusic.test/covers/velvet-hd.jpg")
        )
        artistListFlow.value = listOf(
            OnlineArtist(id = "art-lina", name = "Lina Ray", imageUrl = "https://cdn.glassmusic.test/artists/lina.jpg", displayOrder = 1),
            OnlineArtist(id = "art-kael", name = "Kael Thorne", imageUrl = "https://cdn.glassmusic.test/artists/kael.jpg", displayOrder = 2)
        )
        coordinator.onCatalogUpdated()
        waitUntil("catalog artwork refresh: got=${coordinator.activeRecap.value?.personal?.topSongs?.firstOrNull()?.artworkUri}") {
            coordinator.activeRecap.value?.personal?.topSongs?.firstOrNull()?.artworkUri ==
                "https://cdn.glassmusic.test/covers/aurora-hd.jpg"
        }
        assertEquals(
            "https://cdn.glassmusic.test/artists/lina.jpg",
            coordinator.activeRecap.value!!.personal.topArtists.first().imageUrl
        )

        // Start coordinator & sign in with Firebase UID -> migrates guest Room events cleanly
        coordinator.start()
        userFlow.value = AppUser(
            uid = "firebase-user-777",
            email = "listener@glassmusic.app",
            displayName = "Aria Listener",
            photoUrl = null,
            isEmailVerified = true,
            providerId = "google.com",
            creationTimestamp = 1_700_000_000_000L
        )

        waitUntil("guest migration count=${dao.getListeningEventCountForUser("firebase-user-777")}") {
            dao.getListeningEventCountForUser("firebase-user-777") == 3
        }
        assertEquals(0, dao.getListeningEventCountForUser(guestUid))

        // Open Q3 Wrapped as authenticated user -> reads migrated real events seamlessly
        coordinator.openWrappedWindow(q3Window, scopeMode = "personal", startInOverview = false)
        waitUntil("auth wrapped load uid=${coordinator.activeRecap.value?.personal?.userId}") {
            !coordinator.isLoading.value &&
                coordinator.activeRecap.value?.personal?.userId == "firebase-user-777"
        }
        assertEquals(3, coordinator.activeRecap.value!!.personal.totalQualifiedPlays)
        assertNotNull(coordinator.activeRecap.value!!.personal.linkedPlaylistId)

        // Closing story clears playback state cleanly
        coordinator.closeStory()
        assertFalse(coordinator.isStoryVisible.value)
        assertEquals(null, coordinator.wrappedViewModel.uiState.value.activePlaybackPageKey())
    }

    @Test
    fun globalInsufficientDataYieldsInsufficientSlideAndAccountSwitchClearsStaleRecap() = runBlocking {
        val dao = db.musicDao()
        val userFlow = MutableStateFlow<AppUser?>(
            AppUser(
                uid = "user-one",
                email = "one@glassmusic.app",
                displayName = "User One",
                photoUrl = null,
                isEmailVerified = true,
                providerId = "google.com",
                creationTimestamp = 1_700_000_000_000L
            )
        )
        val jan4 = dhakaEpoch(2027, 1, 4, 12)
        WrappedScheduleManager.wallClockProvider = { jan4 }

        val insufficientClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val bodyJson = JSONObject().apply {
                    put("ok", true)
                    put("server_now_epoch_ms", jan4)
                    put("snapshot", JSONObject().apply {
                        put("period_type", "yearly")
                        put("period_key", "2026")
                        put("period_year", 2026)
                        put("display_title", "2026 Global Wrapped")
                        put("total_listeners", 1)
                        put("min_listeners_required", 3)
                        put("is_sufficient_data", false)
                    })
                }.toString()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(bodyJson.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val songOne = makeSong("s-one", "First Song", "Artist One", "Pop", "https://cdn.test/1.jpg", "a1")
        dao.insertListeningEvent(makeEvent("u1-e1", "user-one", songOne, dhakaEpoch(2026, 6, 15, 18)))

        val coordinator = WrappedCoordinator(
            context = context,
            scope = coordinatorScope,
            musicDao = dao,
            musicRepository = MusicRepository(dao, context),
            playbackManager = MusicPlaybackManager.getInstance(context),
            currentUserFlow = userFlow,
            onlineArtistsProvider = { emptyList() },
            knownSongsProvider = { listOf(songOne) },
            httpClient = insufficientClient,
            tokenProvider = { "mock-firebase-jwt" },
            supabaseUrlProvider = { "https://mock.supabase.co" },
            supabaseAnonKeyProvider = { "mock-anon-key" },
            isConfiguredProvider = { true }
        )

        val window = WrappedScheduleManager.yearlyWindowForYear(2026)
        coordinator.start()
        coordinator.openWrappedWindow(window, scopeMode = "global", startInOverview = false)
        waitUntil { !coordinator.isLoading.value && coordinator.activeRecap.value != null }

        val globalData = coordinator.activeRecap.value!!.global
        assertNotNull(globalData)
        assertFalse(globalData!!.isSufficientData)
        val globalSlides = buildGlobalSlides(globalData)
        assertEquals(1, globalSlides.size)
        assertTrue(globalSlides.first() is WrappedStorySlide.GlobalInsufficient)

        // Multi-user isolation: switching to user-two never displays user-one's tracks
        val prevRecap = coordinator.activeRecap.value
        userFlow.value = AppUser(
            uid = "user-two",
            email = "two@glassmusic.app",
            displayName = "User Two",
            photoUrl = null,
            isEmailVerified = true,
            providerId = "google.com",
            creationTimestamp = 1_700_000_000_000L
        )
        waitUntil {
            coordinator.activeRecap.value != null &&
                coordinator.activeRecap.value?.personal?.userId != prevRecap?.personal?.userId
        }
        assertTrue(coordinator.activeRecap.value!!.personal.isEmpty)
        assertNotEquals(
            prevRecap?.personal?.topSongs?.firstOrNull()?.songId,
            coordinator.activeRecap.value?.personal?.topSongs?.firstOrNull()?.songId
        )
    }

    @Test
    fun dhakaPublicationScheduleMatchesQuarterlyAndYearlyProductionRules() {
        // Quarterly publication window: Oct 3, 2026 (Asia/Dhaka) -> Q3 2026 active (Oct 1-7)
        val oct3 = dhakaEpoch(2026, 10, 3, 12)
        val oct3Status = WrappedScheduleManager.getPublicationStatus(oct3)
        assertEquals("2026-Q3", oct3Status.activeQuarterly?.periodKey)
        assertEquals(null, oct3Status.activeYearly)

        // Yearly publication window: Jan 5, 2027 (Asia/Dhaka) -> 2026 Yearly active (Jan 1 - Jan 10)
        val jan5 = dhakaEpoch(2027, 1, 5, 12)
        val jan5Status = WrappedScheduleManager.getPublicationStatus(jan5)
        assertEquals("2026", jan5Status.activeYearly?.periodKey)
        assertTrue(jan5Status.activeYearly!!.isActiveNow)

        // Expired after Jan 10: Jan 11, 2027 -> 2026 Yearly expired & unavailable
        val jan11 = dhakaEpoch(2027, 1, 11, 0)
        val jan11Status = WrappedScheduleManager.getPublicationStatus(jan11)
        assertEquals(null, jan11Status.activeYearly)
        assertFalse(jan11Status.isAnyWrappedAvailable)
        assertTrue(jan11Status.latestDueYearly.isArchivedNow)
    }

    @Test
    fun authenticatedProductionPipelineSyncsEventsFetchesQuarterlyAndYearlyWrappedAndBuildsRealSlides() = runBlocking {
        val dao = db.musicDao()
        val uid = "auth-prod-user-99"
        val userFlow = MutableStateFlow<AppUser?>(
            AppUser(
                uid = uid,
                email = "real@glassmusic.app",
                displayName = "Real Listener",
                photoUrl = null,
                isEmailVerified = true,
                providerId = "google.com",
                creationTimestamp = 1_700_000_000_000L
            )
        )

        val catalog = listOf(
            makeSong("s-1", "Midnight Glass", "Aria Vance", "Synthwave", "https://cdn.glassmusic.test/c1.jpg", "a-1"),
            makeSong("s-2", "Rainy Rooftop", "Kaelen Voss", "Acoustic", "https://cdn.glassmusic.test/c2.jpg", "a-2"),
            makeSong("s-3", "Neon Harbor", "Mira Solis", "Electronic", "https://cdn.glassmusic.test/c3.jpg", "a-3"),
            makeSong("s-4", "Silver Train", "Aria Vance", "Indie", "https://cdn.glassmusic.test/c4.jpg", "a-1"),
            makeSong("s-5", "Ocean Signal", "Kaelen Voss", "Rock", "https://cdn.glassmusic.test/c5.jpg", "a-2")
        )
        val artists = listOf(
            OnlineArtist(id = "a-1", name = "Aria Vance", imageUrl = "https://cdn.glassmusic.test/a1.jpg", displayOrder = 1),
            OnlineArtist(id = "a-2", name = "Kaelen Voss", imageUrl = "https://cdn.glassmusic.test/a2.jpg", displayOrder = 2),
            OnlineArtist(id = "a-3", name = "Mira Solis", imageUrl = "https://cdn.glassmusic.test/a3.jpg", displayOrder = 3)
        )

        val yearlyWindow = WrappedScheduleManager.yearlyWindowForYear(2026)
        val quarterlyWindow = WrappedScheduleManager.quarterlyWindowForQuarter(2026, 3)

        // All 6 real plays fall inside Q3 2026 (Jul-Sep) AND Yearly 2026 (Jan-Dec)
        val realEvents = listOf(
            makeEvent("p-1", uid, catalog[0], dhakaEpoch(2026, 7, 12, 22), listenedMs = 180_000L),
            makeEvent("p-2", uid, catalog[0], dhakaEpoch(2026, 8, 3, 23), listenedMs = 180_000L),
            makeEvent("p-3", uid, catalog[1], dhakaEpoch(2026, 8, 14, 15), listenedMs = 150_000L),
            makeEvent("p-4", uid, catalog[2], dhakaEpoch(2026, 9, 5, 19), listenedMs = 120_000L),
            makeEvent("p-5", uid, catalog[3], dhakaEpoch(2026, 9, 6, 10), listenedMs = 95_000L),
            makeEvent("p-6", uid, catalog[4], dhakaEpoch(2026, 9, 7, 13), listenedMs = 110_000L)
        )
        realEvents.forEach { dao.insertListeningEvent(it) }

        val yearlyExpected = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = uid,
            displayName = "Real Listener",
            window = yearlyWindow,
            eventsInWindow = realEvents,
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet()
        )
        val quarterlyExpected = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = uid,
            displayName = "Real Listener",
            window = quarterlyWindow,
            eventsInWindow = realEvents,
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet()
        )

        var serverNowMs = dhakaEpoch(2027, 1, 4, 12)
        WrappedScheduleManager.wallClockProvider = { serverNowMs }

        val syncedActions = mutableListOf<String>()
        val prodClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val buf = okio.Buffer()
                req.body?.writeTo(buf)
                val bodyObj = JSONObject(buf.readUtf8())
                val action = bodyObj.optString("action")
                syncedActions += action

                val responseJson = when (action) {
                    "get_publication_status" -> JSONObject().apply {
                        put("ok", true)
                        put("server_now_epoch_ms", serverNowMs)
                    }
                    "sync_events" -> JSONObject().apply {
                        put("ok", true)
                        put("server_now_epoch_ms", serverNowMs)
                        put("result", JSONObject().apply {
                            put("inserted", bodyObj.optJSONArray("events")?.length() ?: 0)
                            put("skipped", 0)
                        })
                    }
                    "get_my_wrapped" -> {
                        val pType = bodyObj.optString("period_type")
                        val pSnap = if (pType == "quarterly") {
                            WrappedAnalyticsCalculator.serializePersonalToJson(quarterlyExpected)
                        } else {
                            WrappedAnalyticsCalculator.serializePersonalToJson(yearlyExpected)
                        }
                        JSONObject().apply {
                            put("ok", true)
                            put("server_now_epoch_ms", serverNowMs)
                            put("personal_snapshot", pSnap)
                        }
                    }
                    "get_wrapped_history" -> {
                        val list = org.json.JSONArray()
                        val st = WrappedScheduleManager.getPublicationStatus(serverNowMs)
                        if (st.activeYearly != null) {
                            list.put(WrappedAnalyticsCalculator.serializePersonalToJson(yearlyExpected))
                        }
                        if (st.activeQuarterly != null) {
                            list.put(WrappedAnalyticsCalculator.serializePersonalToJson(quarterlyExpected))
                        }
                        JSONObject().apply {
                            put("ok", true)
                            put("server_now_epoch_ms", serverNowMs)
                            put("personal_snapshots", list)
                            put("global_snapshots", org.json.JSONArray())
                        }
                    }
                    "get_my_sync_diagnostics" -> JSONObject().apply {
                        put("ok", true)
                        put("server_now_epoch_ms", serverNowMs)
                        put("user_counts", JSONObject().apply {
                            put("listening_sessions", 6)
                            put("listening_events", 6)
                            put("personal_wrapped_snapshots", 2)
                            put("active_days", 6)
                        })
                    }
                    else -> JSONObject().put("ok", true).put("server_now_epoch_ms", serverNowMs)
                }

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseJson.toString().toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val coordinator = WrappedCoordinator(
            context = context,
            scope = coordinatorScope,
            musicDao = dao,
            musicRepository = MusicRepository(dao, context),
            playbackManager = MusicPlaybackManager.getInstance(context),
            currentUserFlow = userFlow,
            onlineArtistsProvider = { artists },
            knownSongsProvider = { catalog },
            httpClient = prodClient,
            tokenProvider = { "mock-firebase-jwt" },
            supabaseUrlProvider = { "https://mock.supabase.co" },
            supabaseAnonKeyProvider = { "mock-anon-key" },
            isConfiguredProvider = { true }
        )

        coordinator.start()
        waitUntil("initial cloud sync & preload") {
            dao.getPendingSyncCountForUser(uid) == 0 &&
                coordinator.activeRecap.value != null &&
                coordinator.historyItems.value.isNotEmpty()
        }
        assertTrue("sync_events" in syncedActions)
        assertTrue("get_my_wrapped" in syncedActions)

        // Yearly Wrapped from cloud matches real plays & builds story slides (Jan 1-10 active)
        coordinator.openWrappedWindow(yearlyWindow, scopeMode = "personal", startInOverview = false)
        waitUntil("yearly wrapped loaded") {
            !coordinator.isLoading.value &&
                coordinator.activeRecap.value?.personal?.periodType == WrappedPeriodType.YEARLY
        }
        val yearlyRecap = coordinator.activeRecap.value!!
        assertTrue(yearlyRecap.isFromCloud)
        assertEquals(6, yearlyRecap.personal.totalQualifiedPlays)
        assertEquals(835_000L, yearlyRecap.personal.totalListenMs)
        assertEquals("s-1", yearlyRecap.personal.topSongs.first().songId)
        assertEquals("https://cdn.glassmusic.test/c1.jpg", yearlyRecap.personal.topSongs.first().artworkUri)
        assertEquals("https://cdn.glassmusic.test/a1.jpg", yearlyRecap.personal.topArtists.first().imageUrl)

        val yearlySlides = buildPersonalSlides(yearlyRecap.personal, yearlyRecap.global, yearlyRecap.personalVsGlobal)
        assertTrue("Expected rich Yearly slide sequence, got ${yearlySlides.size}", yearlySlides.size >= 20)

        // Verify playable song resolution for Top Genre in production mode
        val topGenre = yearlyRecap.personal.genres.first()
        val playableFromGenre = coordinator.resolveTopSongForGenre(topGenre, yearlyRecap.personal)
        assertNotNull(playableFromGenre)
        assertTrue(coordinator.hasPlayableAudio(coordinator.buildPlayableSong(playableFromGenre!!, 2026)))

        // Quarterly Wrapped (Q3 2026) during active Q3 window (Oct 1-7) loads Quarterly recap cleanly
        serverNowMs = dhakaEpoch(2026, 10, 3, 12)
        WrappedScheduleManager.syncServerTime(serverNowMs)
        coordinator.refreshPublicationStatus()
        coordinator.openWrappedWindow(quarterlyWindow, scopeMode = "personal", startInOverview = false)
        waitUntil("quarterly wrapped loaded") {
            !coordinator.isLoading.value &&
                coordinator.activeRecap.value?.personal?.periodType == WrappedPeriodType.QUARTERLY
        }
        val quarterlyRecap = coordinator.activeRecap.value!!
        assertEquals("2026-Q3", quarterlyRecap.personal.periodKey)
        assertEquals(3, quarterlyRecap.personal.periodQuarter)
        assertEquals(6, quarterlyRecap.personal.totalQualifiedPlays)
        val quarterlySlides = buildPersonalSlides(quarterlyRecap.personal, quarterlyRecap.global, quarterlyRecap.personalVsGlobal)
        assertTrue("Expected rich Quarterly slide sequence, got ${quarterlySlides.size}", quarterlySlides.size >= 15)

        // forceSyncNow succeeds cleanly in production mode
        var syncCallbackResult: Pair<Boolean, String>? = null
        coordinator.forceSyncNow { ok, msg -> syncCallbackResult = ok to msg }
        waitUntil("forceSyncNow callback") { syncCallbackResult != null }
        assertTrue(syncCallbackResult!!.first)
    }
}
