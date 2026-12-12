package com.example.wrapped

import com.example.data.ListeningEventEntity
import com.example.data.OnlineArtist
import com.example.data.Song
import com.example.data.SongSourceType
import com.example.player.MusicPlaybackManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WrappedInStoryPlaybackTest {

    private fun sampleCatalog(): List<Song> = listOf(
        Song(
            id = "s-acoustic",
            path = "https://cdn.glassmusic.test/acoustic.mp3",
            audioUrl = "https://cdn.glassmusic.test/acoustic.mp3",
            title = "Quiet Morning",
            artist = "Aria Vance",
            artistId = "a-1",
            album = "Sunrise",
            genre = "Acoustic",
            sourceType = SongSourceType.ONLINE,
            duration = 210_000L
        ),
        Song(
            id = "s-rock",
            path = "https://cdn.glassmusic.test/rock.mp3",
            audioUrl = "https://cdn.glassmusic.test/rock.mp3",
            title = "Thunder Road",
            artist = "Kaelen Voss",
            artistId = "a-2",
            album = "Static",
            genre = "Rock",
            sourceType = SongSourceType.ONLINE,
            duration = 195_000L
        ),
        Song(
            id = "s-pop",
            path = "https://cdn.glassmusic.test/pop.mp3",
            audioUrl = "https://cdn.glassmusic.test/pop.mp3",
            title = "Neon Skyline",
            artist = "Mira Solis",
            artistId = "a-3",
            album = "City Glow",
            genre = "Pop",
            sourceType = SongSourceType.ONLINE,
            duration = 200_000L
        )
    )

    private fun eventFor(
        eventId: String,
        song: Song,
        playedAtMs: Long,
        listenedMs: Long = 160_000L
    ): ListeningEventEntity = ListeningEventEntity(
        eventId = eventId,
        sessionId = "sess-$eventId",
        userId = "tester-uid",
        deviceId = "test-device",
        songId = song.id,
        songPath = song.path,
        songTitle = song.title,
        artistId = song.artistId,
        artistName = song.artist,
        albumName = song.album,
        genre = song.genre,
        artworkUri = song.artworkUri,
        audioUrl = song.audioUrl,
        isOnlineTrack = song.isOnline,
        trackDurationMs = song.duration,
        listenedMs = listenedMs,
        isQualifiedPlay = true,
        completed = true,
        playedAtMs = playedAtMs,
        endedAtMs = playedAtMs + listenedMs
    )

    private fun sampleRecap(
        catalog: List<Song>,
        artists: List<OnlineArtist> = listOf(
            OnlineArtist(id = "a-1", name = "Aria Vance", displayOrder = 1),
            OnlineArtist(id = "a-2", name = "Kaelen Voss", displayOrder = 2),
            OnlineArtist(id = "a-3", name = "Mira Solis", displayOrder = 3)
        )
    ): WrappedCombinedRecap {
        val window = WrappedScheduleManager.yearlyWindowForYear(2026)
        val baseTs = window.windowStartEpochMs + 86_400_000L
        val events = catalog.flatMapIndexed { idx, song ->
            val count = (catalog.size - idx) + 1
            (0 until count).map { play ->
                eventFor(
                    eventId = "evt-${song.id}-$play",
                    song = song,
                    playedAtMs = baseTs + (idx * 10 + play) * 300_000L
                )
            }
        }
        val personal = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = "tester-uid",
            displayName = "Tester",
            window = window,
            eventsInWindow = events,
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet(),
            artistImageLookup = artists.mapNotNull { a -> a.imageUrl?.let { a.name.lowercase() to it } }.toMap(),
            catalogSongLookup = catalog.associateBy { it.id }
        )
        return WrappedCombinedRecap(personal = personal, global = null, personalVsGlobal = null, isFromCloud = false)
    }

    private fun samplePersonal(catalog: List<Song>): PersonalWrappedData = sampleRecap(catalog).personal

    @Test
    fun genreResolutionFindsMostPlayedGenreTrackEvenWithCatalogFallback() {
        val catalog = sampleCatalog()
        val personal = samplePersonal(catalog)

        val rockStat = personal.genres.first { it.genre.equals("Rock", ignoreCase = true) }
        val resolvedDirect = WrappedCoordinator.resolveTopSongForGenre(rockStat, personal, catalog)
        assertNotNull(resolvedDirect)
        assertEquals("s-rock", resolvedDirect?.songId)

        // When genreStat.topSong and personal.topSongs lack the track, catalog fallback still resolves it
        val strippedPersonal = personal.copy(topSongs = personal.topSongs.filterNot { it.genre == "Rock" })
        val strippedRock = rockStat.copy(topSong = null)
        val resolvedCatalog = WrappedCoordinator.resolveTopSongForGenre(strippedRock, strippedPersonal, catalog)
        assertNotNull(resolvedCatalog)
        assertEquals("s-rock", resolvedCatalog?.songId)
        assertEquals("Rock", resolvedCatalog?.genre)
    }

    @Test
    fun artistResolutionMatchesArtistTopSongAndFallsBackToCatalog() {
        val catalog = sampleCatalog()
        val personal = samplePersonal(catalog)
        val kaelen = personal.topArtists.first { it.artistName == "Kaelen Voss" }

        val resolved = WrappedCoordinator.resolveTopSongForArtist(kaelen, personal, catalog)
        assertNotNull(resolved)
        assertEquals("Kaelen Voss", resolved?.artistName)
        assertEquals("s-rock", resolved?.songId)

        // When topSongs omits Kaelen's song, fallback still finds Kaelen's track in catalog rather than Aria's
        val strippedPersonal = personal.copy(topSongs = personal.topSongs.filterNot { it.artistName == "Kaelen Voss" })
        val resolvedFromCatalog = WrappedCoordinator.resolveTopSongForArtist(
            kaelen.copy(topSongId = null, topSongTitle = null),
            strippedPersonal,
            catalog
        )
        assertNotNull(resolvedFromCatalog)
        assertEquals("s-rock", resolvedFromCatalog?.songId)
        assertEquals("Kaelen Voss", resolvedFromCatalog?.artistName)
    }

    @Test
    fun unavailableAudioIsDetectedGracefullyWithoutCrashing() {
        val missingOnline = Song(
            id = "missing-1",
            path = "missing-1",
            audioUrl = null,
            r2ObjectKey = null,
            title = "Broken Stream",
            artist = "Unknown",
            duration = 180_000L,
            album = "Unknown",
            sourceType = SongSourceType.ONLINE
        )
        val missingLocal = Song(
            id = "missing-local",
            path = "",
            title = "Empty Local",
            artist = "Unknown",
            duration = 180_000L,
            album = "Unknown",
            sourceType = SongSourceType.LOCAL
        )
        val validOnline = sampleCatalog().first()
        val validLocal = Song(
            id = "local-1",
            path = "/storage/emulated/0/Music/track.mp3",
            title = "Local Track",
            artist = "Artist",
            duration = 180_000L,
            album = "Local Album",
            sourceType = SongSourceType.LOCAL
        )

        assertFalse(WrappedCoordinator.hasPlayableAudio(missingOnline))
        assertFalse(WrappedCoordinator.hasPlayableAudio(missingLocal))
        assertTrue(WrappedCoordinator.hasPlayableAudio(validOnline))
        assertTrue(WrappedCoordinator.hasPlayableAudio(validLocal))
    }

    @Test
    fun artistTopSongMappingPrefersOwnCatalogSongOverFallback() {
        val catalog = sampleCatalog()
        val extraArtist = OnlineArtist(id = "a-4", name = "Hidden Gem", displayOrder = 4)
        val hiddenSong = Song(
            id = "s-hidden",
            path = "https://cdn.glassmusic.test/hidden.mp3",
            audioUrl = "https://cdn.glassmusic.test/hidden.mp3",
            title = "Hidden Track",
            artist = "Hidden Gem",
            artistId = "a-4",
            album = "Vault",
            genre = "Indie",
            sourceType = SongSourceType.ONLINE,
            duration = 180_000L
        )
        val recap = sampleRecap(
            catalog = catalog + hiddenSong,
            artists = listOf(
                OnlineArtist(id = "a-1", name = "Aria Vance", displayOrder = 1),
                extraArtist
            )
        )
        val hiddenTopArtist = recap.personal.topArtists.firstOrNull { it.artistName == "Hidden Gem" }
        assertNotNull(hiddenTopArtist)
        val resolved = WrappedCoordinator.resolveTopSongForArtist(hiddenTopArtist!!, recap.personal, catalog + hiddenSong)
        assertEquals("s-hidden", resolved?.songId)
    }

    @Test
    fun playableSongFallbackMatchesTitleAndArtistWhenIdsDiffer() {
        val catalog = sampleCatalog()
        val byId = catalog.associateBy { it.id }
        val byPath = catalog.associateBy { it.path }

        val remappedTopSong = WrappedTopSong(
            rank = 1,
            songId = "legacy-cloud-id",
            songPath = "",
            title = "Thunder Road",
            artistId = "a-2",
            artistName = "Kaelen Voss",
            albumName = "Static",
            genre = "Rock",
            artworkUri = null,
            audioUrl = null,
            isOnline = true,
            trackDurationMs = 195_000L,
            playCount = 10,
            listenMs = 1_950_000L
        )

        val resolved = WrappedCoordinator.resolvePlayableSong(
            ts = remappedTopSong,
            fallbackYear = 2026,
            byId = byId,
            byPath = byPath,
            knownSongs = catalog
        )
        assertEquals("s-rock", resolved.id)
        assertEquals("https://cdn.glassmusic.test/rock.mp3", resolved.audioUrl)
        assertTrue(WrappedCoordinator.hasPlayableAudio(resolved))
    }

    @Test
    fun resolveTopSongReturnsNullOnlyWhenGenreHasNoPlayableTrackAnywhere() {
        val catalog = sampleCatalog()
        val personal = samplePersonal(catalog).copy(topSongs = emptyList())
        val ghostGenre = WrappedGenreStat(genre = "Baroque", listenMs = 1000L, playCount = 1, percentage = 5f, topSong = null)

        val resolved = WrappedCoordinator.resolveTopSongForGenre(ghostGenre, personal, catalog)
        assertNull(resolved)
    }

    @Test
    fun wrappedPlaybackStopsWhenLeavingOwningStoryOrClosingWrapped() {
        val ownerSlide = "slide:personal:2026:5"

        // Staying on the same owning Story Page does not stop playback
        assertFalse(
            MusicPlaybackManager.shouldStopWrappedPlayback(
                originContextType = "wrapped",
                currentOwnerKey = ownerSlide,
                activeStoryOwnerKey = ownerSlide
            )
        )

        // Navigating to Next/Previous/Direct Story Page stops previous story playback
        assertTrue(
            MusicPlaybackManager.shouldStopWrappedPlayback(
                originContextType = "wrapped",
                currentOwnerKey = ownerSlide,
                activeStoryOwnerKey = "slide:personal:2026:6"
            )
        )
        assertTrue(
            MusicPlaybackManager.shouldStopWrappedPlayback(
                originContextType = "wrapped",
                currentOwnerKey = ownerSlide,
                activeStoryOwnerKey = "slide:personal:2026:4"
            )
        )

        // Returning to Overview Hub or Closing Wrapped stops Wrapped playback
        assertTrue(
            MusicPlaybackManager.shouldStopWrappedPlayback(
                originContextType = "wrapped",
                currentOwnerKey = ownerSlide,
                activeStoryOwnerKey = "overview:personal:2026"
            )
        )
        assertTrue(
            MusicPlaybackManager.shouldStopWrappedPlayback(
                originContextType = "wrapped",
                currentOwnerKey = ownerSlide,
                activeStoryOwnerKey = null
            )
        )
    }

    @Test
    fun externalPlaybackIsNeverInterruptedByWrappedStoryNavigationOrClose() {
        for (origin in listOf("library", "playlist", "album", "artist")) {
            assertFalse(
                MusicPlaybackManager.shouldStopWrappedPlayback(
                    originContextType = origin,
                    currentOwnerKey = null,
                    activeStoryOwnerKey = "slide:personal:2026:6"
                )
            )
            assertFalse(
                MusicPlaybackManager.shouldStopWrappedPlayback(
                    originContextType = origin,
                    currentOwnerKey = null,
                    activeStoryOwnerKey = null
                )
            )
        }
    }

    @Test
    fun wrappedUiStateActivePlaybackPageKeyDistinguishesEveryNavigationTarget() {
        val recap = sampleRecap(sampleCatalog())

        val closed = WrappedUiState(isVisible = false, recap = recap)
        assertNull(closed.activePlaybackPageKey())

        val overview = WrappedUiState(isVisible = true, showOverviewHub = true, recap = recap)
        val slide0 = overview.copy(showOverviewHub = false, currentSlideIndex = 0)
        val slide1 = slide0.copy(currentSlideIndex = 1)
        val slide1Global = slide1.copy(scopeMode = "global")
        val slide1WithSheet = slide1.copy(top20SheetMode = Top20SheetMode.SONGS)

        assertNotEquals(overview.activePlaybackPageKey(), slide0.activePlaybackPageKey())
        assertNotEquals(slide0.activePlaybackPageKey(), slide1.activePlaybackPageKey())
        assertNotEquals(slide1.activePlaybackPageKey(), slide1Global.activePlaybackPageKey())
        // Opening Top 20 sheet on the same slide keeps the same playback owner key
        assertEquals(slide1.activePlaybackPageKey(), slide1WithSheet.activePlaybackPageKey())
    }
}
