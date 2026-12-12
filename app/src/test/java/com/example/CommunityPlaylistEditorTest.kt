package com.example

import com.example.data.Song
import com.example.data.SongSourceType
import com.example.ui.CommunityPlaylistEditorLogic
import com.example.ui.formatTotalPlaylistDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityPlaylistEditorTest {

    private fun makeCloudSong(
        id: String,
        title: String = "Track $id",
        artist: String = "Artist $id",
        album: String = "Album $id",
        durationMs: Long = 180_000L,
        path: String = "https://cdn.example.com/audio/$id.mp3",
        audioUrl: String? = path,
        artworkUri: String? = "https://cdn.example.com/art/$id.jpg"
    ): Song {
        return Song(
            path = path,
            title = title,
            artist = artist,
            duration = durationMs,
            album = album,
            artworkUri = artworkUri,
            sourceType = SongSourceType.ONLINE,
            id = id,
            audioUrl = audioUrl
        )
    }

    @Test
    fun `stableSongKey normalizes non-blank IDs and disambiguates blank IDs`() {
        val songUpper = makeCloudSong(id = "ABC-123")
        val songLower = makeCloudSong(id = "  abc-123  ")
        assertEquals(
            CommunityPlaylistEditorLogic.stableSongKey(songUpper),
            CommunityPlaylistEditorLogic.stableSongKey(songLower)
        )

        val blankIdUrlA = makeCloudSong(
            id = "",
            title = "Same Title",
            path = "https://cdn.example.com/a.mp3"
        )
        val blankIdUrlB = makeCloudSong(
            id = "   ",
            title = "Same Title",
            path = "https://cdn.example.com/b.mp3"
        )
        assertNotEquals(
            CommunityPlaylistEditorLogic.stableSongKey(blankIdUrlA),
            CommunityPlaylistEditorLogic.stableSongKey(blankIdUrlB)
        )
    }

    @Test
    fun `deduplicateSongs and addSongIfAbsent prevent duplicates while keeping first order`() {
        val s1 = makeCloudSong(id = "uuid-1", title = "First")
        val s1Duplicate = makeCloudSong(id = "UUID-1", title = "First (Dup)")
        val s2 = makeCloudSong(id = "uuid-2", title = "Second")
        val s3 = makeCloudSong(id = "uuid-3", title = "Third")

        val deduped = CommunityPlaylistEditorLogic.deduplicateSongs(listOf(s1, s2, s1Duplicate, s3, s2))
        assertEquals(listOf(s1, s2, s3), deduped)

        val afterAddDuplicate = CommunityPlaylistEditorLogic.addSongIfAbsent(deduped, s1Duplicate)
        assertEquals(3, afterAddDuplicate.size)

        val s4 = makeCloudSong(id = "uuid-4", title = "Fourth")
        val afterAddNew = CommunityPlaylistEditorLogic.addSongIfAbsent(deduped, s4)
        assertEquals(4, afterAddNew.size)
        assertEquals(s4, afterAddNew.last())
    }

    @Test
    fun `toggleSong adds once and removes on second toggle`() {
        val s1 = makeCloudSong(id = "uuid-1")
        val s2 = makeCloudSong(id = "uuid-2")

        val step1 = CommunityPlaylistEditorLogic.toggleSong(emptyList(), s1)
        assertTrue(step1.added)
        assertEquals(listOf(s1), step1.songs)

        val step2 = CommunityPlaylistEditorLogic.toggleSong(step1.songs, s2)
        assertTrue(step2.added)
        assertEquals(listOf(s1, s2), step2.songs)

        // Toggling s1 (even via uppercase ID copy) removes it cleanly without leaving duplicates
        val step3 = CommunityPlaylistEditorLogic.toggleSong(step2.songs, s1.copy(id = "UUID-1"))
        assertFalse(step3.added)
        assertEquals(listOf(s2), step3.songs)
    }

    @Test
    fun `reordering tracks respects first and last bounds without corruption`() {
        val s1 = makeCloudSong(id = "1")
        val s2 = makeCloudSong(id = "2")
        val s3 = makeCloudSong(id = "3")
        val initial = listOf(s1, s2, s3)

        // First item cannot move up; last item cannot move down
        assertEquals(initial, CommunityPlaylistEditorLogic.moveSongUp(initial, 0))
        assertEquals(initial, CommunityPlaylistEditorLogic.moveSongDown(initial, 2))
        assertEquals(initial, CommunityPlaylistEditorLogic.moveSongUp(initial, 99))

        val movedUp = CommunityPlaylistEditorLogic.moveSongUp(initial, 1)
        assertEquals(listOf(s2, s1, s3), movedUp)

        val movedDown = CommunityPlaylistEditorLogic.moveSongDown(movedUp, 1)
        assertEquals(listOf(s2, s3, s1), movedDown)
    }

    @Test
    fun `removing and undoing track restores original position without duplicates`() {
        val s1 = makeCloudSong(id = "1")
        val s2 = makeCloudSong(id = "2")
        val s3 = makeCloudSong(id = "3")
        val initial = listOf(s1, s2, s3)

        val removeMid = CommunityPlaylistEditorLogic.removeSongAt(initial, 1)
        assertEquals(listOf(s1, s3), removeMid.songs)
        assertEquals(s2, removeMid.removedSong)
        assertEquals(1, removeMid.removedIndex)

        val restored = CommunityPlaylistEditorLogic.restoreSongAt(
            currentSelected = removeMid.songs,
            song = removeMid.removedSong!!,
            originalIndex = removeMid.removedIndex
        )
        assertEquals(initial, restored)

        // Restoring again is a safe no-op (prevents duplicate restore)
        val restoredAgain = CommunityPlaylistEditorLogic.restoreSongAt(restored, s2, 1)
        assertEquals(initial, restoredAgain)

        // Invalid index removal returns original list safely
        val invalidRemove = CommunityPlaylistEditorLogic.removeSongAt(initial, -1)
        assertNull(invalidRemove.removedSong)
        assertEquals(initial, invalidRemove.songs)
    }

    @Test
    fun `selection counts of 1, 3, 10, and 35 songs compute exact duration and format`() {
        val oneSong = listOf(makeCloudSong(id = "1", durationMs = 215_000L))
        assertEquals(215_000L, CommunityPlaylistEditorLogic.totalDurationMs(oneSong))
        assertEquals("3:35", formatTotalPlaylistDuration(215_000L))

        val threeSongs = (1..3).map { makeCloudSong(id = "$it", durationMs = 200_000L) }
        assertEquals("10:00", formatTotalPlaylistDuration(CommunityPlaylistEditorLogic.totalDurationMs(threeSongs)))

        val tenSongs = (1..10).map { makeCloudSong(id = "$it", durationMs = 180_000L) }
        assertEquals("30:00", formatTotalPlaylistDuration(CommunityPlaylistEditorLogic.totalDurationMs(tenSongs)))

        val thirtyFiveSongs = (1..35).map { makeCloudSong(id = "$it", durationMs = 240_000L) }
        val totalMs35 = CommunityPlaylistEditorLogic.totalDurationMs(thirtyFiveSongs)
        assertEquals(35 * 240_000L, totalMs35)
        assertEquals("2:20:00", formatTotalPlaylistDuration(totalMs35))
        assertEquals("0:00", formatTotalPlaylistDuration(0L))
    }

    @Test
    fun `search filtering matches title, artist, album, long titles, and preserves selection`() {
        val longTitleSong = makeCloudSong(
            id = "long-1",
            title = "An Exceptionally Long Ambient Symphony Movement In Deep Space Midnight Horizon Remix",
            artist = "The Atmospheric Electronic Collective Orchestra",
            album = "Nocturnal Reflections Deluxe"
        )
        val jazzSong = makeCloudSong(
            id = "jazz-1",
            title = "Blue Velvet",
            artist = "Miles Quartet",
            album = "Midnight Sessions"
        )
        val catalog = listOf(longTitleSong, jazzSong)

        assertEquals(catalog, CommunityPlaylistEditorLogic.filterCloudSongs(catalog, "   "))
        assertEquals(listOf(longTitleSong), CommunityPlaylistEditorLogic.filterCloudSongs(catalog, "symphony"))
        assertEquals(listOf(jazzSong), CommunityPlaylistEditorLogic.filterCloudSongs(catalog, "quartet"))
        assertEquals(listOf(jazzSong), CommunityPlaylistEditorLogic.filterCloudSongs(catalog, "Sessions"))
        assertTrue(CommunityPlaylistEditorLogic.filterCloudSongs(catalog, "nonexistent").isEmpty())

        // Selected key lookup remains true regardless of active search filter
        val selectedKeys = setOf(CommunityPlaylistEditorLogic.stableSongKey(longTitleSong))
        assertTrue(CommunityPlaylistEditorLogic.isSongSelected(selectedKeys, longTitleSong))
        assertFalse(CommunityPlaylistEditorLogic.isSongSelected(selectedKeys, jazzSong))
    }

    @Test
    fun `publish validation prevents blank names, empty tracks, cover upload conflicts, and double submit`() {
        val validSongs = listOf(makeCloudSong(id = "track-1"))
        val invalidSongOnlyBlank = listOf(
            Song(path = "", title = "", artist = "", duration = 0L, album = "", id = "")
        )

        assertFalse(CommunityPlaylistEditorLogic.canPublish("", validSongs, isUploadingCover = false, isPublishing = false))
        assertFalse(CommunityPlaylistEditorLogic.canPublish("   ", validSongs, isUploadingCover = false, isPublishing = false))
        assertFalse(CommunityPlaylistEditorLogic.canPublish("My Mix", emptyList(), isUploadingCover = false, isPublishing = false))
        assertFalse(CommunityPlaylistEditorLogic.canPublish("My Mix", invalidSongOnlyBlank, isUploadingCover = false, isPublishing = false))
        assertFalse(CommunityPlaylistEditorLogic.canPublish("My Mix", validSongs, isUploadingCover = true, isPublishing = false))
        assertFalse(CommunityPlaylistEditorLogic.canPublish("My Mix", validSongs, isUploadingCover = false, isPublishing = true))

        assertTrue(CommunityPlaylistEditorLogic.canPublish("My Mix", validSongs, isUploadingCover = false, isPublishing = false))

        assertEquals(
            "Enter a playlist name and select at least 1 track.",
            CommunityPlaylistEditorLogic.validationHint("", emptyList())
        )
        assertEquals(
            "Enter a playlist name to continue.",
            CommunityPlaylistEditorLogic.validationHint("   ", validSongs)
        )
        assertEquals(
            "Select at least 1 track from the Cloud Library.",
            CommunityPlaylistEditorLogic.validationHint("My Mix", emptyList())
        )
        assertNull(CommunityPlaylistEditorLogic.validationHint("My Mix", validSongs))
    }
}
