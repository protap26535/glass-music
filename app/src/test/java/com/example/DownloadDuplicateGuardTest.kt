package com.example

import com.example.data.DownloadIdentity
import com.example.data.DownloadRegistryBacking
import com.example.data.DownloadRegistryStore
import com.example.data.LocalSongDeduplicator
import com.example.data.Song
import com.example.data.SongSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadDuplicateGuardTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryRegistryBacking : DownloadRegistryBacking {
        private val map = mutableMapOf<String, String>()
        override fun getString(key: String): String? = map[key]
        override fun putString(key: String, value: String) {
            map[key] = value
        }
        override fun remove(key: String) {
            map.remove(key)
        }
        override fun allEntries(): Map<String, String> = map.toMap()
    }

    private fun onlineSong(
        id: String,
        title: String,
        artist: String,
        audioUrl: String,
        duration: Long = 210_000L
    ): Song {
        return Song(
            path = audioUrl,
            title = title,
            artist = artist,
            duration = duration,
            album = "Online Album",
            sourceType = SongSourceType.ONLINE,
            id = id,
            audioUrl = audioUrl
        )
    }

    @Test
    fun `1_single_download_creates_one_file_and_deduplicates_across_custom_and_dir_scans`() {
        val backing = InMemoryRegistryBacking()
        val registry = DownloadRegistryStore(backing)
        val musicDir = tempFolder.newFolder("files", "Music")

        val song = onlineSong(
            id = "uuid-osru-1",
            title = "Osru",
            artist = "Tanveer Evan",
            audioUrl = "https://cdn.example.com/osru.mp3"
        )
        val key = DownloadIdentity.buildDownloadKey(song)
        val targetFile = registry.resolveTargetFile(musicDir, song, key, "mp3")
        targetFile.writeBytes(ByteArray(4096) { 1 })
        registry.registerCompletedDownload(key, targetFile.absolutePath)

        // Simulate customScannedFolderSongs + musicDir scan both seeing the downloaded file
        val fromCustomList = song.copy(
            path = targetFile.absolutePath,
            sourceType = SongSourceType.LOCAL,
            id = targetFile.absolutePath
        )
        val fromDirScan = Song(
            path = targetFile.canonicalPath,
            title = "Osru",
            artist = "Tanveer Evan",
            duration = 210_000L,
            album = "Downloaded",
            sourceType = SongSourceType.LOCAL,
            id = targetFile.canonicalPath
        )

        val merged = LocalSongDeduplicator.deduplicate(
            songs = listOf(fromCustomList, fromDirScan),
            registeredDownloadPaths = registry.getAllRegisteredPaths()
        )

        assertEquals(1, merged.size)
        assertEquals(1, musicDir.listFiles()?.count { it.isFile } ?: 0)
        assertEquals(targetFile.canonicalPath, LocalSongDeduplicator.canonicalizePath(merged[0].path))
    }

    @Test
    fun `2_and_6_idempotent_target_resolution_never_creates_duplicate_copy_on_repeat_request`() {
        val backing = InMemoryRegistryBacking()
        val registry = DownloadRegistryStore(backing)
        val musicDir = tempFolder.newFolder("files", "Music")

        val song = onlineSong(
            id = "uuid-song-2",
            title = "Midnight",
            artist = "Glass",
            audioUrl = "https://cdn.example.com/midnight.mp3"
        )
        val key = DownloadIdentity.buildDownloadKey(song)

        val firstFile = registry.resolveTargetFile(musicDir, song, key, "mp3")
        firstFile.writeBytes(ByteArray(2048) { 7 })
        registry.registerCompletedDownload(key, firstFile.absolutePath)

        // Repeated download attempts must resolve to the exact same existing file, never "Midnight - Glass (1).mp3"
        val secondAttemptFile = registry.resolveTargetFile(musicDir, song, key, "mp3")
        assertEquals(firstFile.canonicalPath, secondAttemptFile.canonicalPath)
        assertNotNull(registry.getExistingFileForKey(key))
        assertEquals(1, musicDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `3_two_different_songs_with_identical_title_and_artist_remain_separate_and_both_appear_once`() {
        val backing = InMemoryRegistryBacking()
        val registry = DownloadRegistryStore(backing)
        val musicDir = tempFolder.newFolder("files", "Music")

        val songA = onlineSong(
            id = "uuid-memories-studio",
            title = "Memories",
            artist = "Echo",
            audioUrl = "https://cdn.example.com/memories_1.mp3",
            duration = 195_000L
        )
        val songB = onlineSong(
            id = "uuid-memories-live",
            title = "Memories",
            artist = "Echo",
            audioUrl = "https://cdn.example.com/memories_2.mp3",
            duration = 260_000L
        )

        val keyA = DownloadIdentity.buildDownloadKey(songA)
        val keyB = DownloadIdentity.buildDownloadKey(songB)
        assertNotEquals(keyA, keyB)

        val fileA = registry.resolveTargetFile(musicDir, songA, keyA, "mp3")
        fileA.writeBytes(ByteArray(3000) { 1 })
        registry.registerCompletedDownload(keyA, fileA.absolutePath)

        val fileB = registry.resolveTargetFile(musicDir, songB, keyB, "mp3")
        fileB.writeBytes(ByteArray(5000) { 2 })
        registry.registerCompletedDownload(keyB, fileB.absolutePath)

        assertNotEquals(fileA.canonicalPath, fileB.canonicalPath)
        assertFalse(DownloadIdentity.matchesSongMetadata(
            songA.copy(path = fileA.absolutePath, sourceType = SongSourceType.LOCAL),
            songB
        ))

        val localSongs = listOf(
            songA.copy(path = fileA.absolutePath, sourceType = SongSourceType.LOCAL, id = fileA.absolutePath),
            songB.copy(path = fileB.absolutePath, sourceType = SongSourceType.LOCAL, id = fileB.absolutePath)
        )
        val deduplicated = LocalSongDeduplicator.deduplicate(
            songs = localSongs,
            registeredDownloadPaths = registry.getAllRegisteredPaths()
        )
        assertEquals(2, deduplicated.size)
    }

    @Test
    fun `4_app_restart_preserves_registry_and_rescan_produces_zero_duplicates`() {
        val persistentBacking = InMemoryRegistryBacking()
        val musicDir = tempFolder.newFolder("files", "Music")
        val song = onlineSong(
            id = "uuid-restart-1",
            title = "Horizon",
            artist = "Aria",
            audioUrl = "https://cdn.example.com/horizon.mp3"
        )
        val key = DownloadIdentity.buildDownloadKey(song)

        // Session 1: download completes
        val session1Registry = DownloadRegistryStore(persistentBacking)
        val downloadedFile = session1Registry.resolveTargetFile(musicDir, song, key, "mp3")
        downloadedFile.writeBytes(ByteArray(4096) { 3 })
        session1Registry.registerCompletedDownload(key, downloadedFile.absolutePath)

        // Session 2 (after app restart): fresh DownloadRegistryStore backed by same SharedPrefs
        val session2Registry = DownloadRegistryStore(persistentBacking)
        val existingOnRestart = session2Registry.getExistingFileForKey(key)
        assertNotNull(existingOnRestart)
        assertEquals(downloadedFile.canonicalPath, existingOnRestart!!.canonicalPath)

        // Rescan emits entries again -> deduplicated to 1
        val scanPass1 = Song(
            path = downloadedFile.absolutePath,
            title = "Horizon",
            artist = "Aria",
            duration = 210_000L,
            album = "Downloaded",
            sourceType = SongSourceType.LOCAL,
            id = downloadedFile.absolutePath
        )
        val scanPass2 = scanPass1.copy()
        val result = LocalSongDeduplicator.deduplicate(
            songs = listOf(scanPass1, scanPass2),
            registeredDownloadPaths = session2Registry.getAllRegisteredPaths()
        )
        assertEquals(1, result.size)
    }

    @Test
    fun `5_existing_legacy_mediastore_and_external_dir_duplicates_shown_once_without_deleting_files`() {
        val backing = InMemoryRegistryBacking()
        val registry = DownloadRegistryStore(backing)

        val appMusicDir = tempFolder.newFolder("Android", "data", "com.aistudio", "files", "Music")
        val publicMirrorDir = tempFolder.newFolder("Music", "GlassMusic")

        val payload = ByteArray(8192) { 9 }
        val appCopy = File(appMusicDir, "Osru - Tanveer Evan.mp3").apply { writeBytes(payload) }
        val legacyMirrorCopy = File(publicMirrorDir, "Osru - Tanveer Evan.mp3").apply { writeBytes(payload) }
        val legacyDoubleTapCopy = File(appMusicDir, "Osru - Tanveer Evan (1).mp3").apply { writeBytes(payload) }

        registry.registerCompletedDownload("id:uuid-osru", appCopy.absolutePath)

        val scannedSongs = listOf(
            Song(
                path = legacyMirrorCopy.absolutePath,
                title = "Osru",
                artist = "Tanveer Evan",
                duration = 316_000L,
                album = "GlassMusic",
                sourceType = SongSourceType.LOCAL,
                id = legacyMirrorCopy.absolutePath
            ),
            Song(
                path = appCopy.absolutePath,
                title = "Osru",
                artist = "Tanveer Evan",
                duration = 316_000L,
                album = "Downloaded",
                sourceType = SongSourceType.LOCAL,
                id = appCopy.absolutePath
            ),
            Song(
                path = legacyDoubleTapCopy.absolutePath,
                title = "Osru",
                artist = "Tanveer Evan",
                duration = 316_000L,
                album = "Downloaded",
                sourceType = SongSourceType.LOCAL,
                id = legacyDoubleTapCopy.absolutePath
            )
        )

        val deduplicated = LocalSongDeduplicator.deduplicate(
            songs = scannedSongs,
            registeredDownloadPaths = registry.getAllRegisteredPaths()
        )

        // Only 1 entry shown, preferring the registered app Music copy
        assertEquals(1, deduplicated.size)
        assertEquals(appCopy.canonicalPath, LocalSongDeduplicator.canonicalizePath(deduplicated[0].path))

        // Original audio files on disk are NOT automatically deleted
        assertTrue(appCopy.exists())
        assertTrue(legacyMirrorCopy.exists())
        assertTrue(legacyDoubleTapCopy.exists())
    }

    @Test
    fun `7_stale_registry_entry_pruned_when_user_deletes_file_and_title_substring_does_not_collide`() {
        val backing = InMemoryRegistryBacking()
        val registry = DownloadRegistryStore(backing)
        val musicDir = tempFolder.newFolder("files", "Music")

        val loveStory = onlineSong(
            id = "uuid-love-story",
            title = "Love Story",
            artist = "Artist One",
            audioUrl = "https://cdn.example.com/love_story.mp3"
        )
        val love = onlineSong(
            id = "uuid-love",
            title = "Love",
            artist = "Artist Two",
            audioUrl = "https://cdn.example.com/love.mp3"
        )

        val keyLoveStory = DownloadIdentity.buildDownloadKey(loveStory)
        val keyLove = DownloadIdentity.buildDownloadKey(love)
        val loveStoryFile = registry.resolveTargetFile(musicDir, loveStory, keyLoveStory, "mp3")
        loveStoryFile.writeBytes(ByteArray(1024) { 4 })
        registry.registerCompletedDownload(keyLoveStory, loveStoryFile.absolutePath)

        // Different song whose title is a substring ("Love") must NOT falsely match "Love Story"
        assertNull(registry.getExistingFileForKey(keyLove))
        assertFalse(DownloadIdentity.matchesSongMetadata(
            loveStory.copy(path = loveStoryFile.absolutePath, sourceType = SongSourceType.LOCAL),
            love
        ))

        // If user deletes Love Story from disk, stale mapping prunes cleanly so re-download works
        assertTrue(loveStoryFile.delete())
        assertNull(registry.getExistingFileForKey(keyLoveStory))
    }
}
