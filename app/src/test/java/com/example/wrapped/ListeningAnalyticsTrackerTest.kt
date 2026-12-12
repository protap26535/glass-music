package com.example.wrapped

import com.example.data.Song
import com.example.data.SongSourceType
import com.example.player.PlaybackState
import com.example.player.PlaybackTrigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningAnalyticsTrackerTest {

    private fun sampleSong(id: String = "song-1", durationMs: Long = 200_000L): Song = Song(
        path = "https://cdn.example.com/$id.mp3",
        title = "Glass Echoes",
        artist = "Nova Pulse",
        duration = durationMs,
        album = "Midnight Reflection",
        year = 2026,
        genre = "Synthwave",
        artworkUri = "https://cdn.example.com/$id.jpg",
        sourceType = SongSourceType.ONLINE,
        id = id,
        audioUrl = "https://cdn.example.com/$id.mp3",
        isPublished = true
    )

    @Test
    fun pauseBufferingAndSeekDoNotInflateListeningTime() {
        var elapsedMs = 1_000L
        var wallMs = 1_700_000_000_000L
        var seq = 0
        val acc = ListeningSessionAccumulator(
            deviceId = "pixel-test",
            elapsedClockMs = { elapsedMs },
            wallClockMs = { wallMs },
            idGenerator = { "id-${++seq}" }
        )
        val song = sampleSong(durationMs = 240_000L)

        acc.onTrackStarted(song, userId = "user-a", trackDurationMs = 240_000L, isPlaying = true)

        // Play for 18 seconds
        elapsedMs += 18_000L
        wallMs += 18_000L
        acc.onPlaybackStateChanged(PlaybackState.PAUSED, isPlaying = false, trackDurationMs = 240_000L)

        // Paused for 60 seconds -> MUST NOT count
        elapsedMs += 60_000L
        wallMs += 60_000L

        // Buffering for 25 seconds -> MUST NOT count
        acc.onPlaybackStateChanged(PlaybackState.BUFFERING, isPlaying = false, trackDurationMs = 240_000L)
        elapsedMs += 25_000L
        wallMs += 25_000L

        // Resume + seek jump forward 120 seconds in track, listen 17 real seconds
        acc.onPlaybackStateChanged(PlaybackState.PLAYING, isPlaying = true, trackDurationMs = 240_000L)
        acc.onSeekPerformed()
        elapsedMs += 17_000L
        wallMs += 17_000L

        val event = acc.onPlaybackStopped()
        assertNotNull(event)
        // Exact real playback = 18s + 17s = 35s
        assertEquals(35_000L, event!!.listenedMs)
        assertTrue(event.isQualifiedPlay)
        assertFalse(event.completed)
        assertEquals("user-a", event.userId)
    }

    @Test
    fun shortTapIsIgnoredAndQualifiedPlayThresholdsAreEnforced() {
        var elapsedMs = 100L
        val acc = ListeningSessionAccumulator(
            elapsedClockMs = { elapsedMs },
            wallClockMs = { 1_700_000_000_000L + elapsedMs }
        )
        val normalSong = sampleSong(id = "long-track", durationMs = 200_000L)
        acc.onTrackStarted(normalSong, "user-1", 200_000L, isPlaying = true)
        elapsedMs += 2_000L // 2s accidental tap
        assertNull(acc.onPlaybackStopped())

        // Listen 20s on a 200s song -> saved as duration event, NOT qualified (<30s and <50%)
        acc.onTrackStarted(normalSong, "user-1", 200_000L, isPlaying = true)
        elapsedMs += 20_000L
        val unqualified = acc.onPlaybackStopped()
        assertNotNull(unqualified)
        assertEquals(20_000L, unqualified!!.listenedMs)
        assertFalse(unqualified.isQualifiedPlay)

        // Listen 12s on a short 20s song -> >= 50% (10s) => qualified!
        val shortSong = sampleSong(id = "short-track", durationMs = 20_000L)
        acc.onTrackStarted(shortSong, "user-1", 20_000L, isPlaying = true)
        elapsedMs += 12_000L
        val shortQualified = acc.onTrackCompleted()
        assertNotNull(shortQualified)
        assertTrue(shortQualified!!.isQualifiedPlay)
        assertTrue(shortQualified.completed)
    }

    @Test
    fun repeatedPlaysProduceDistinctEventsAndUserSwitchIsolatesSessions() {
        var elapsedMs = 0L
        val acc = ListeningSessionAccumulator(
            elapsedClockMs = { elapsedMs },
            wallClockMs = { 1_700_000_000_000L + elapsedMs }
        )
        val song = sampleSong()

        acc.onTrackStarted(song, "user-A", 200_000L, isPlaying = true)
        elapsedMs += 35_000L
        val play1 = acc.onTrackCompleted()
        assertNotNull(play1)

        // Play same song again on repeat
        acc.onTrackStarted(song, "user-A", 200_000L, isPlaying = true)
        elapsedMs += 32_000L
        // User switches account mid-playback -> flushes user-A cleanly
        val play2ForUserA = acc.onUserAccountChanged("user-B")
        assertNotNull(play2ForUserA)
        assertEquals("user-A", play2ForUserA!!.userId)
        assertNotEquals(play1!!.eventId, play2ForUserA.eventId)
        assertNotEquals(play1.sessionId, play2ForUserA.sessionId)

        elapsedMs += 40_000L
        val playForUserB = acc.onTrackCompleted()
        assertNotNull(playForUserB)
        assertEquals("user-B", playForUserB!!.userId)
    }

    @Test
    fun playlistContextAndTrackReleaseYearAreCapturedWithoutInflatingDuration() {
        var elapsedMs = 0L
        val acc = ListeningSessionAccumulator(
            elapsedClockMs = { elapsedMs },
            wallClockMs = { 1_700_000_000_000L + elapsedMs }
        )
        val song = sampleSong(id = "ctx-song", durationMs = 190_000L).copy(year = 2019)
        acc.onTrackStarted(
            song = song,
            userId = "user-ctx",
            trackDurationMs = 190_000L,
            isPlaying = true,
            playbackContext = "playlist",
            contextPlaylistId = "pl-42",
            contextPlaylistName = "Late Night Neon"
        )
        elapsedMs += 42_000L
        val ev = acc.onPlaybackStopped()
        assertNotNull(ev)
        assertEquals("playlist", ev!!.playbackContext)
        assertEquals("pl-42", ev.contextPlaylistId)
        assertEquals("Late Night Neon", ev.contextPlaylistName)
        assertEquals(2019, ev.trackReleaseYear)
        assertEquals(42_000L, ev.listenedMs)
    }

    @Test
    fun qualifiedPlayPolicyMatchesSqlAcrossStandardShortUltraShortAndUnknownDurations() {
        // Standard track (210s): strictly 30s threshold
        assertFalse(ListeningSessionAccumulator.computeQualifiedPlay(29_999L, 210_000L, completed = false))
        assertTrue(ListeningSessionAccumulator.computeQualifiedPlay(30_000L, 210_000L, completed = false))
        assertFalse(ListeningSessionAccumulator.computeQualifiedPlay(15_000L, 210_000L, completed = true))

        // Short track (20s): half track = 10s
        assertFalse(ListeningSessionAccumulator.computeQualifiedPlay(9_999L, 20_000L, completed = true))
        assertTrue(ListeningSessionAccumulator.computeQualifiedPlay(10_000L, 20_000L, completed = false))

        // Short boundary track (6s): threshold = max(3s, 3s) = 3s
        assertFalse(ListeningSessionAccumulator.computeQualifiedPlay(2_999L, 6_000L, completed = true))
        assertTrue(ListeningSessionAccumulator.computeQualifiedPlay(3_000L, 6_000L, completed = false))

        // Ultra-short track (2s interlude): requires completion AND >= max(1s, duration/2)
        assertTrue(ListeningSessionAccumulator.computeQualifiedPlay(1_000L, 2_000L, completed = true))
        assertFalse(ListeningSessionAccumulator.computeQualifiedPlay(1_000L, 2_000L, completed = false))
        // Ultra-short 5s track seek-skipped after 1.5s (< 2.5s half) -> not qualified even if completed
        assertFalse(ListeningSessionAccumulator.computeQualifiedPlay(1_500L, 5_000L, completed = true))
        assertTrue(ListeningSessionAccumulator.computeQualifiedPlay(2_500L, 5_000L, completed = true))

        // Unknown duration (0ms): >= 30s OR (completed && >= 3s)
        assertFalse(ListeningSessionAccumulator.computeQualifiedPlay(29_999L, 0L, completed = false))
        assertTrue(ListeningSessionAccumulator.computeQualifiedPlay(30_000L, 0L, completed = false))
        assertTrue(ListeningSessionAccumulator.computeQualifiedPlay(3_000L, 0L, completed = true))
        assertFalse(ListeningSessionAccumulator.computeQualifiedPlay(2_999L, 0L, completed = true))

        // 45s track (> 30s): requires full 30s, not 22.5s
        assertFalse(ListeningSessionAccumulator.computeQualifiedPlay(25_000L, 45_000L, completed = false))
        assertTrue(ListeningSessionAccumulator.computeQualifiedPlay(30_000L, 45_000L, completed = false))
    }

    @Test
    fun lifecycleCountersAlbumIdAndSkipEventTypeAreCapturedAccurately() {
        var elapsedMs = 0L
        var wallMs = 1_760_000_000_000L
        var seq = 0
        val acc = ListeningSessionAccumulator(
            deviceId = "pixel-test",
            elapsedClockMs = { elapsedMs },
            wallClockMs = { wallMs },
            idGenerator = { "id-${++seq}" }
        )
        val song = sampleSong(id = "s-life", durationMs = 180_000L).copy(albumId = "alb-uuid-1")
        acc.onTrackStarted(song, userId = "user-life", trackDurationMs = 180_000L, isPlaying = true)

        elapsedMs += 15_000L
        wallMs += 15_000L
        acc.onPlaybackStateChanged(PlaybackState.PAUSED, isPlaying = false, trackDurationMs = 180_000L, playbackPositionMs = 15_000L)
        acc.onPlaybackStateChanged(PlaybackState.BUFFERING, isPlaying = false, trackDurationMs = 180_000L, playbackPositionMs = 15_000L)
        acc.onPlaybackStateChanged(PlaybackState.PLAYING, isPlaying = true, trackDurationMs = 180_000L, playbackPositionMs = 15_000L)
        acc.onSeekPerformed(positionMs = 60_000L)

        elapsedMs += 20_000L
        wallMs += 20_000L
        val skippedEv = acc.onTrackSkipped(positionMs = 80_000L)

        assertNotNull(skippedEv)
        assertEquals("alb-uuid-1", skippedEv!!.albumId)
        assertEquals("skip", skippedEv.eventType)
        assertEquals(35_000L, skippedEv.listenedMs)
        assertTrue(skippedEv.isQualifiedPlay)
        assertEquals(1, skippedEv.pauseCount)
        assertEquals(1, skippedEv.bufferCount)
        assertEquals(1, skippedEv.seekCount)
        assertEquals(80_000L, skippedEv.lastPositionMs)
        assertTrue(skippedEv.lifecycleMetadataJson.contains("\"event_type\":\"seek\""))
    }

    @Test
    fun audioFocusInterruptionAndPlaybackErrorsAreTrackedWithoutInflatingDuration() {
        var elapsedMs = 0L
        var wallMs = 1_760_000_000_000L
        var seq = 0
        val acc = ListeningSessionAccumulator(
            deviceId = "pixel-test",
            elapsedClockMs = { elapsedMs },
            wallClockMs = { wallMs },
            idGenerator = { "id-${++seq}" }
        )
        val onlineSong = sampleSong(id = "online-1", durationMs = 200_000L)
        acc.onTrackStarted(
            song = onlineSong,
            userId = "user-focus",
            trackDurationMs = 200_000L,
            isPlaying = true,
            isBackground = false
        )

        // Play 12s foreground, then lose audio focus while going to background
        elapsedMs += 12_000L
        wallMs += 12_000L
        acc.onPlaybackStateChanged(
            state = PlaybackState.PAUSED,
            isPlaying = false,
            trackDurationMs = 200_000L,
            playbackPositionMs = 12_000L,
            trigger = PlaybackTrigger.AUDIO_FOCUS_LOSS,
            isBackground = true
        )

        // Interrupted for 45s -> must NOT add duration
        elapsedMs += 45_000L
        wallMs += 45_000L

        // Audio focus regained -> plays 10s more, then hits network error
        acc.onPlaybackStateChanged(
            state = PlaybackState.PLAYING,
            isPlaying = true,
            trackDurationMs = 200_000L,
            playbackPositionMs = 12_000L,
            trigger = PlaybackTrigger.AUDIO_FOCUS_GAIN,
            isBackground = true
        )
        elapsedMs += 10_000L
        wallMs += 10_000L

        val errorEvent = acc.onPlaybackError(reason = "HTTP 504 gateway timeout", positionMs = 22_000L)
        assertNotNull(errorEvent)
        assertEquals("error", errorEvent!!.eventType)
        assertEquals(22_000L, errorEvent.listenedMs)
        assertFalse(errorEvent.isQualifiedPlay)
        assertEquals("online", errorEvent.playbackSource)
        assertTrue(errorEvent.isBackground)
        assertEquals(1, errorEvent.interruptionCount)
        assertEquals(1, errorEvent.pauseCount)
        assertEquals(1, errorEvent.errorCount)
        assertEquals("HTTP 504 gateway timeout", errorEvent.errorReason)
        assertTrue(errorEvent.lifecycleMetadataJson.contains("\"event_type\":\"interrupted\""))
        assertTrue(errorEvent.lifecycleMetadataJson.contains("\"event_type\":\"resume_after_interruption\""))
        assertTrue(errorEvent.lifecycleMetadataJson.contains("\"event_type\":\"error\""))

        // Local file error under 3s noise floor is safely discarded
        val localSong = Song(
            path = "/storage/emulated/0/Music/local.mp3",
            title = "Local Groove",
            artist = "Indie Band",
            duration = 160_000L,
            album = "Offline Tape",
            genre = "Indie",
            sourceType = SongSourceType.LOCAL,
            id = "local-1"
        )
        acc.onTrackStarted(localSong, userId = "user-focus", trackDurationMs = 160_000L, isPlaying = true)
        elapsedMs += 1_500L
        assertNull(acc.onPlaybackError(reason = "Decoder error", positionMs = 1_500L))

        // Valid local playback captures playbackSource = "local" and logs track_change when switched
        acc.onTrackStarted(localSong, userId = "user-focus", trackDurationMs = 160_000L, isPlaying = true)
        elapsedMs += 35_000L
        val switchedOut = acc.onTrackStarted(onlineSong, userId = "user-focus", trackDurationMs = 200_000L, isPlaying = true)
        assertNotNull(switchedOut)
        assertEquals("local", switchedOut!!.playbackSource)
        assertEquals(35_000L, switchedOut.listenedMs)
        assertTrue(switchedOut.isQualifiedPlay)
        assertTrue(switchedOut.lifecycleMetadataJson.contains("\"event_type\":\"track_change\""))
    }
}
