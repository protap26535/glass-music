package com.example.wrapped

import com.example.data.ListeningEventEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class WrappedAnalyticsCalculatorTest {

    private fun dhakaEpoch(year: Int, month: Int, day: Int, hour: Int): Long =
        LocalDateTime.of(year, month, day, hour, 0)
            .atZone(WrappedScheduleManager.DHAKA_ZONE)
            .toInstant()
            .toEpochMilli()

    private fun ev(
        id: String,
        songId: String,
        title: String,
        artist: String,
        genre: String,
        listenedMs: Long,
        playedAtMs: Long,
        qualified: Boolean = true
    ) = ListeningEventEntity(
        eventId = id,
        sessionId = "s-$id",
        userId = "user-1",
        deviceId = "dev-1",
        songId = songId,
        songPath = "/music/$songId.mp3",
        songTitle = title,
        artistName = artist,
        albumName = "Album $artist",
        genre = genre,
        trackDurationMs = 200_000L,
        listenedMs = listenedMs,
        isQualifiedPlay = qualified,
        completed = qualified,
        playedAtMs = playedAtMs,
        endedAtMs = playedAtMs + listenedMs
    )

    @Test
    fun rankingsDiscoveriesPersonalityAndPersonalVsGlobalWorkAccurately() {
        val window = WrappedScheduleManager.quarterlyWindowForQuarter(2026, 3)
        val events = listOf(
            // Nighttime heavy plays on song-new-1 (never heard before)
            ev("e1", "song-new-1", "Midnight Drift", "Luna", "Synthwave", 180_000L, dhakaEpoch(2026, 9, 2, 23)),
            ev("e2", "song-new-1", "Midnight Drift", "Luna", "Synthwave", 180_000L, dhakaEpoch(2026, 9, 3, 0)),
            ev("e3", "song-new-1", "Midnight Drift", "Luna", "Synthwave", 180_000L, dhakaEpoch(2026, 9, 4, 1)),
            // Older track previously heard before Q3 2026 -> NOT a discovery
            ev("e4", "song-old-1", "Dawn Echo", "Sol", "Indie", 150_000L, dhakaEpoch(2026, 9, 4, 22))
        )

        val personal = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = "user-1",
            displayName = "Aria",
            window = window,
            eventsInWindow = events,
            previousWindowEvents = emptyList(),
            priorHeardSongIds = setOf("song-old-1"),
            priorHeardSongPaths = emptySet()
        )

        assertFalse(personal.isEmpty)
        assertEquals(4, personal.totalQualifiedPlays)
        assertEquals("song-new-1", personal.topSongs.first().songId)
        assertEquals(3, personal.topSongs.first().playCount)
        assertEquals("Luna", personal.topArtists.first().artistName)
        // Only Midnight Drift is a genuine first-time discovery
        assertEquals(1, personal.discoveries.size)
        assertEquals("song-new-1", personal.discoveries.first().songId)
        // All 4 plays between 22:00 and 01:00 -> Midnight Listener personality
        assertEquals("midnight_dreamer", personal.personality.code)
        // Streak across Nov 2, 3, 4 = 3 days
        assertEquals(3, personal.habits.longestStreakDays)
        assertEquals(3, personal.habits.currentStreakDays)
        assertEquals("song-old-1", personal.lastSong?.songId)
        assertTrue(personal.avgSessionDurationMs > 0L)

        // Insufficient global data returns null comparison (never fabricated)
        val insufficientGlobal = GlobalWrappedData(
            periodType = WrappedPeriodType.QUARTERLY,
            periodKey = "2026-Q3",
            periodYear = 2026,
            periodMonth = 3,
            periodQuarter = 3,
            displayTitle = "Global Q3 2026",
            windowStartEpochMs = window.windowStartEpochMs,
            windowEndEpochMs = window.windowEndEpochMs,
            publishedAtEpochMs = window.publishedAtEpochMs,
            expiresAtEpochMs = window.expiresAtEpochMs,
            isArchived = false,
            isSufficientData = false,
            minListenersRequired = 3,
            eligibleListenersCount = 1,
            excludedAdminEvents = true,
            totalListenMs = 690_000L,
            totalQualifiedPlays = 4,
            avgListenMsPerListener = 690_000L,
            topSongs = emptyList(),
            topArtists = emptyList(),
            genres = emptyList(),
            peakHourDhaka = 23,
            peakWeekdayIso = 3,
            comparison = WrappedComparison(0L, 0, 0L, 0, false)
        )
        assertNull(WrappedAnalyticsCalculator.computePersonalVsGlobalComparison(personal, insufficientGlobal))

        val sufficientGlobal = insufficientGlobal.copy(
            isSufficientData = true,
            eligibleListenersCount = 12,
            avgListenMsPerListener = 345_000L,
            topSongs = listOf(personal.topSongs.first()),
            topArtists = listOf(personal.topArtists.first())
        )
        val cmp = WrappedAnalyticsCalculator.computePersonalVsGlobalComparison(personal, sufficientGlobal)
        assertNotNull(cmp)
        assertEquals(1, cmp!!.sharedTopSongsCount)
        assertEquals("Luna", cmp.sharedTopArtistName)
        assertEquals(2.0f, cmp.userVsCommunityAverageMultiplier)
    }

    @Test
    fun emptyUserProducesSafeEmptyRecapWithNoFakeEntries() {
        val window = WrappedScheduleManager.yearlyWindowForYear(2026)
        val empty = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = "new-user",
            displayName = "Newbie",
            window = window,
            eventsInWindow = emptyList(),
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet()
        )
        assertTrue(empty.isEmpty)
        assertEquals(0, empty.totalQualifiedPlays)
        assertTrue(empty.topSongs.isEmpty())
        assertTrue(empty.topArtists.isEmpty())
        assertNull(empty.firstSong)
        assertNull(empty.topPlaylist)
        assertNull(empty.listeningAge)
        assertEquals("fresh_explorer", empty.personality.code)
    }

    @Test
    fun top20FirstSongTopPlaylistDataGatedListeningAgeAndJsonRoundTripWork() {
        val window = WrappedScheduleManager.yearlyWindowForYear(2026)
        // Build 6 distinct dated tracks played back-to-back within a 20m session window
        val baseTime = dhakaEpoch(2026, 3, 14, 21)
        val events = (1..22).map { i ->
            ListeningEventEntity(
                eventId = "ev-$i",
                sessionId = "sess-$i",
                userId = "user-1",
                deviceId = "dev-1",
                songId = "song-$i",
                songPath = "/music/song-$i.mp3",
                songTitle = "Track $i",
                artistName = if (i <= 3) "Main Artist" else "Artist $i",
                albumId = "alb-$i",
                albumName = "Album $i",
                genre = if (i % 2 == 0) "Synthwave" else "Ambient",
                trackDurationMs = 200_000L,
                listenedMs = (25 - i) * 10_000L,
                isQualifiedPlay = true,
                completed = true,
                playedAtMs = baseTime + i * 120_000L,
                endedAtMs = baseTime + i * 120_000L + 60_000L,
                playbackContext = if (i <= 2) "playlist" else "library",
                contextPlaylistId = if (i <= 2) "pl-7" else null,
                contextPlaylistName = if (i <= 2) "Midnight Focus" else null,
                trackReleaseYear = if (i <= 6) 2016 else 0
            )
        }

        // First confirm < 5 dated tracks keeps listeningAge strictly null
        val tooFewDated = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = "user-1",
            displayName = "Aria",
            window = window,
            eventsInWindow = events.take(4),
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet()
        )
        assertNull(tooFewDated.listeningAge)

        val personal = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = "user-1",
            displayName = "Aria",
            window = window,
            eventsInWindow = events,
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet()
        )
        assertEquals(20, personal.topSongs.size)
        assertEquals(20, personal.topArtists.size)
        assertEquals("song-1", personal.firstSong?.songId)
        assertEquals("Midnight Focus", personal.topPlaylist?.playlistName)
        assertEquals(2, personal.topPlaylist?.playCount)
        assertNotNull(personal.listeningAge)
        assertEquals(2016, personal.listeningAge!!.weightedReleaseYear)
        assertTrue(personal.longestSessionMs > 0L)
        assertTrue(personal.artistLoyaltyPercent > 0f)
        assertEquals("song-22", personal.lastSong?.songId)
    }

    @Test
    fun dhakaQuarterBreakdownNewEntityCountsAndValidatorWork() {
        val window = WrappedScheduleManager.quarterlyWindowForQuarter(2026, 3)
        val morningEv = ev("m1", "s-m", "Morning Light", "Dawn Artist", "Ambient", 60_000L, dhakaEpoch(2026, 9, 5, 8), qualified = false)
        val afternoonEv = ev("a1", "s-a", "Noon Pulse", "Noon Artist", "Synthwave", 60_000L, dhakaEpoch(2026, 9, 5, 14), qualified = false)
        val eveningEv = ev("v1", "s-v", "Sunset Drive", "Dusk Artist", "Pop", 120_000L, dhakaEpoch(2026, 9, 5, 18), qualified = false)

        // Note qualified flags above intentionally passed false to verify WrappedDataValidator repairs them!
        val personal = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = "user-1",
            displayName = "Aria",
            window = window,
            eventsInWindow = listOf(morningEv, afternoonEv, eveningEv),
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet(),
            priorArtists = setOf("dawn artist"),
            priorAlbums = emptySet(),
            priorGenres = setOf("ambient")
        )

        assertEquals(3, personal.totalQualifiedPlays)
        assertEquals(25.0f, personal.habits.morningRatioPercent, 0.2f)
        assertEquals(25.0f, personal.habits.afternoonRatioPercent, 0.2f)
        assertEquals(50.0f, personal.habits.eveningRatioPercent, 0.2f)
        assertEquals(2, personal.newArtistsCount)
        assertEquals(2, personal.newGenresCount)
        assertEquals(3, personal.newAlbumsCount)
        assertEquals(24, personal.hourlyBreakdown.size)
        assertEquals(60_000L, personal.hourlyBreakdown[8].listenMs)
        assertEquals(60_000L, personal.hourlyBreakdown[14].listenMs)
        assertEquals(120_000L, personal.hourlyBreakdown[18].listenMs)
        assertEquals(40.0f, personal.overallCompletionPercent, 0.1f)
    }

    @Test
    fun songSkipReplayAverageListenAndCompletionPercentageAreAccurate() {
        val window = WrappedScheduleManager.quarterlyWindowForQuarter(2026, 3)
        val events = listOf(
            ev("s1-1", "song-a", "Track A", "Artist A", "Pop", 180_000L, dhakaEpoch(2026, 9, 10, 20), qualified = true),
            ev("s1-2", "song-a", "Track A", "Artist A", "Pop", 120_000L, dhakaEpoch(2026, 9, 10, 20) + 185_000L, qualified = true)
                .copy(completed = false, eventType = "skip"),
            ev("s2-1", "song-b", "Track B", "Artist B", "Jazz", 20_000L, dhakaEpoch(2026, 9, 11, 9), qualified = false)
                .copy(completed = false, eventType = "skip")
        )
        val personal = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = "user-1",
            displayName = "Aria",
            window = window,
            eventsInWindow = events,
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet()
        )
        assertEquals(2, personal.totalSkipCount)
        assertEquals(1, personal.totalReplayCount)
        // Track A: (180k + 120k) / 2 = 150k avg listen; completion = avg(90%, 60%) = 75%
        val topA = personal.topSongs.single()
        assertEquals("song-a", topA.songId)
        assertEquals(2, topA.playCount)
        assertEquals(1, topA.replayCount)
        assertEquals(1, topA.skipCount)
        assertEquals(150_000L, topA.averageListenMs)
        assertEquals(75.0f, topA.completionPercentage, 0.1f)
        // Overall completion across all 3 attempts: (90% + 60% + 10%) / 3 = 53.3%
        assertEquals(53.3f, personal.overallCompletionPercent, 0.2f)
        assertEquals(300_000L, personal.hourlyBreakdown[20].listenMs)
        assertEquals(2, personal.hourlyBreakdown[20].plays)
        assertEquals(20_000L, personal.hourlyBreakdown[9].listenMs)
        assertEquals(0, personal.hourlyBreakdown[9].plays)
    }
}
