package com.example.wrapped

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.ListeningEventEntity
import com.example.data.MusicDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WrappedSecurityAndMigrationTest {

    @Test
    fun roomMigration6To7PreservesExistingPlaylistsAndIsolatesUsers() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            val dbName = "wrapped_migration_test_${System.nanoTime()}.db"

            // Simulate v6 database with existing user playlist data
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `coverPath` TEXT, `order` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_songs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `playlistId` INTEGER NOT NULL, `songPath` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `duration` INTEGER NOT NULL, `album` TEXT NOT NULL, `order` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, `artworkUri` TEXT, `audioUrl` TEXT, `isOnline` INTEGER NOT NULL DEFAULT 0, `r2ObjectKey` TEXT)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `favorites` (`songPath` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `duration` INTEGER NOT NULL, `album` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, `artworkUri` TEXT, `audioUrl` TEXT, `isOnline` INTEGER NOT NULL, `genre` TEXT NOT NULL, PRIMARY KEY(`songPath`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `playback_history` (`songPath` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `duration` INTEGER NOT NULL, `album` TEXT NOT NULL, `playCount` INTEGER NOT NULL, `lastPlayed` INTEGER NOT NULL, `sourceType` TEXT NOT NULL, `songId` TEXT NOT NULL, `localUri` TEXT, `cloudAudioUrl` TEXT, `artworkUrl` TEXT, `artworkLocalCacheKey` TEXT, PRIMARY KEY(`songPath`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `lyrics_cache` (`songPath` TEXT NOT NULL, `lyricsText` TEXT NOT NULL, `isSynced` INTEGER NOT NULL, `lastFetched` INTEGER NOT NULL, PRIMARY KEY(`songPath`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `song_overrides` (`uniqueId` TEXT NOT NULL, `filePath` TEXT NOT NULL, `fileSize` INTEGER NOT NULL, `duration` INTEGER NOT NULL, `title` TEXT, `artist` TEXT, `album` TEXT, `genre` TEXT, `year` INTEGER, `customCoverPath` TEXT, `customLrcPath` TEXT, `isHidden` INTEGER NOT NULL, PRIMARY KEY(`uniqueId`))")

                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_songs_playlistId` ON `playlist_songs` (`playlistId`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorites_addedAt` ON `favorites` (`addedAt`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_lastPlayed` ON `playback_history` (`lastPlayed`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_playCount` ON `playback_history` (`playCount`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_overrides_filePath` ON `song_overrides` (`filePath`)")

                            db.execSQL("INSERT INTO `playlists` (`id`, `name`, `coverPath`, `order`, `createdAt`) VALUES (1, 'My Favorite Mix', NULL, 0, 1000)")
                            db.execSQL("INSERT INTO `playlist_songs` (`playlistId`, `songPath`, `title`, `artist`, `duration`, `album`, `order`, `addedAt`, `isOnline`) VALUES (1, 'https://cdn/track.mp3', 'Cloud Track', 'Artist', 180000, 'Album', 0, 1000, 1)")
                        }
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                    })
                    .build()
            )
            helper.writableDatabase.close()

            val roomDb = Room.databaseBuilder(context, MusicDatabase::class.java, dbName)
                .addMigrations(
                    MusicDatabase.MIGRATION_6_7,
                    MusicDatabase.MIGRATION_7_8,
                    MusicDatabase.MIGRATION_8_9,
                    MusicDatabase.MIGRATION_9_10,
                    MusicDatabase.MIGRATION_10_11
                )
                .allowMainThreadQueries()
                .build()

            val dao = roomDb.musicDao()
            val preservedPlaylist = dao.getPlaylistByName("My Favorite Mix")
            assertEquals(1L, preservedPlaylist?.id)
            assertEquals(1, dao.getPlaylistSongsByPath(1L, "https://cdn/track.mp3").size)

            // Verify duplicate eventId is ignored, v9 columns persist, and users remain strictly isolated
            val eventUserA = ListeningEventEntity(
                eventId = "evt-dup-1",
                sessionId = "sess-1",
                userId = "user-A",
                deviceId = "dev",
                songId = "song-1",
                songPath = "/a.mp3",
                songTitle = "User A Track",
                artistName = "Artist A",
                albumId = "alb-1",
                albumName = "Album A",
                genre = "Pop",
                trackDurationMs = 180_000L,
                listenedMs = 45_000L,
                isQualifiedPlay = true,
                completed = false,
                playedAtMs = 100_000L,
                endedAtMs = 145_000L,
                playbackContext = "playlist",
                contextPlaylistId = "1",
                contextPlaylistName = "My Favorite Mix",
                trackReleaseYear = 2024,
                eventType = "skip",
                pauseCount = 2,
                seekCount = 1,
                bufferCount = 0,
                playbackSource = "online",
                isBackground = true,
                interruptionCount = 2,
                errorCount = 1,
                errorReason = "Timeout"
            )
            val firstInsert = dao.insertListeningEvent(eventUserA)
            val duplicateInsert = dao.insertListeningEvent(eventUserA.copy(userId = "user-B"))
            assertTrue(firstInsert > 0)
            assertEquals(-1L, duplicateInsert)

            dao.upsertListeningSession(
                com.example.data.ListeningSessionEntity(
                    sessionId = "sess-1",
                    userId = "user-A",
                    deviceId = "dev",
                    songId = "song-1",
                    startedAtMs = 100_000L,
                    endedAtMs = 145_000L,
                    actualListenedMs = 45_000L,
                    songDurationMs = 180_000L,
                    qualifiedPlay = true,
                    completed = false,
                    pauseCount = 2,
                    seekCount = 1,
                    playbackSource = "online",
                    isBackground = true,
                    interruptionCount = 2,
                    errorCount = 1,
                    errorReason = "Timeout"
                )
            )
            val userASessions = dao.getListeningSessionsForUser("user-A")
            assertEquals(1, userASessions.size)
            assertEquals("online", userASessions.first().playbackSource)
            assertTrue(userASessions.first().isBackground)
            assertEquals(2, userASessions.first().interruptionCount)
            assertEquals(1, userASessions.first().errorCount)
            assertEquals("Timeout", userASessions.first().errorReason)
            assertEquals(0, dao.getListeningSessionsForUser("user-B").size)

            val savedEvents = dao.getListeningEventsInRange("user-A", 0L, 200_000L)
            assertEquals(1, savedEvents.size)
            assertEquals("playlist", savedEvents.first().playbackContext)
            assertEquals("My Favorite Mix", savedEvents.first().contextPlaylistName)
            assertEquals(2024, savedEvents.first().trackReleaseYear)
            assertEquals("skip", savedEvents.first().eventType)
            assertEquals(2, savedEvents.first().pauseCount)
            assertEquals("online", savedEvents.first().playbackSource)
            assertTrue(savedEvents.first().isBackground)
            assertEquals(2, savedEvents.first().interruptionCount)
            assertEquals(1, savedEvents.first().errorCount)
            assertEquals("Timeout", savedEvents.first().errorReason)
            assertEquals(0, dao.getListeningEventCountForUser("user-B"))
            roomDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun roomMigration10To11CreatesGuestStateAndMigratedFromColumnWithoutDataLoss() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            val dbName = "wrapped_migration_10_11_${System.nanoTime()}.db"

            // Simulate v10 database by creating v6 and letting framework upgrade through 10 via SupportSQLiteOpenHelper,
            // or create v10 tables directly matching Room v10 schema.
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(10) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `coverPath` TEXT, `order` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_songs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `playlistId` INTEGER NOT NULL, `songPath` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `duration` INTEGER NOT NULL, `album` TEXT NOT NULL, `order` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, `artworkUri` TEXT, `audioUrl` TEXT, `isOnline` INTEGER NOT NULL DEFAULT 0, `r2ObjectKey` TEXT)")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `favorites` (`songPath` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `duration` INTEGER NOT NULL, `album` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, `artworkUri` TEXT, `audioUrl` TEXT, `isOnline` INTEGER NOT NULL, `genre` TEXT NOT NULL, PRIMARY KEY(`songPath`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `playback_history` (`songPath` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `duration` INTEGER NOT NULL, `album` TEXT NOT NULL, `playCount` INTEGER NOT NULL, `lastPlayed` INTEGER NOT NULL, `sourceType` TEXT NOT NULL, `songId` TEXT NOT NULL, `localUri` TEXT, `cloudAudioUrl` TEXT, `artworkUrl` TEXT, `artworkLocalCacheKey` TEXT, PRIMARY KEY(`songPath`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `lyrics_cache` (`songPath` TEXT NOT NULL, `lyricsText` TEXT NOT NULL, `isSynced` INTEGER NOT NULL, `lastFetched` INTEGER NOT NULL, PRIMARY KEY(`songPath`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `song_overrides` (`uniqueId` TEXT NOT NULL, `filePath` TEXT NOT NULL, `fileSize` INTEGER NOT NULL, `duration` INTEGER NOT NULL, `title` TEXT, `artist` TEXT, `album` TEXT, `genre` TEXT, `year` INTEGER, `customCoverPath` TEXT, `customLrcPath` TEXT, `isHidden` INTEGER NOT NULL, PRIMARY KEY(`uniqueId`))")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_songs_playlistId` ON `playlist_songs` (`playlistId`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorites_addedAt` ON `favorites` (`addedAt`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_lastPlayed` ON `playback_history` (`lastPlayed`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_playCount` ON `playback_history` (`playCount`)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_overrides_filePath` ON `song_overrides` (`filePath`)")

                            MusicDatabase.MIGRATION_6_7.migrate(db)
                            MusicDatabase.MIGRATION_7_8.migrate(db)
                            MusicDatabase.MIGRATION_8_9.migrate(db)
                            MusicDatabase.MIGRATION_9_10.migrate(db)

                            db.execSQL(
                                """
                                INSERT INTO `listening_events` (
                                    `eventId`, `sessionId`, `userId`, `deviceId`, `songId`, `songPath`,
                                    `songTitle`, `artistId`, `artistName`, `albumName`, `genre`,
                                    `isOnlineTrack`, `trackDurationMs`, `listenedMs`, `isQualifiedPlay`,
                                    `completed`, `playedAtMs`, `endedAtMs`, `syncedToCloud`
                                ) VALUES (
                                    'evt-v10-1', 'sess-v10-1', 'local_device', 'dev-1', 'song-v10', '/v10.mp3',
                                    'Legacy Guest Track', NULL, 'Guest Artist', 'Guest Album', 'Indie',
                                    0, 180000, 90000, 1, 1, 500000, 590000, 0
                                )
                                """.trimIndent()
                            )
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                    })
                    .build()
            )
            helper.writableDatabase.close()

            val roomDb = Room.databaseBuilder(context, MusicDatabase::class.java, dbName)
                .addMigrations(MusicDatabase.MIGRATION_10_11)
                .allowMainThreadQueries()
                .build()

            val dao = roomDb.musicDao()
            val guestEvents = dao.getGuestListeningEvents(listOf("local_device"), 20)
            assertEquals(1, guestEvents.size)
            assertEquals("evt-v10-1", guestEvents.first().eventId)
            assertEquals(null, guestEvents.first().migratedFromGuestId)

            dao.upsertGuestAnalyticsState(
                com.example.data.GuestAnalyticsStateEntity(
                    id = 1,
                    guestUuid = "guest_abc123",
                    createdAtMs = 1_760_000_000_000L
                )
            )
            assertEquals("guest_abc123", dao.getGuestAnalyticsState()?.guestUuid)
            roomDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun posterSanitizationNeverExposesEmailsOrRawUids() {
        val personal = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = "AbCdEfGhIjKlMnOpQrStUvWxYz12",
            displayName = "protap.private@gmail.com",
            window = WrappedScheduleManager.yearlyWindowForYear(2026),
            eventsInWindow = emptyList(),
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet()
        )
        val header = WrappedShareManager.buildSanitizedPosterHeader(personal)
        assertFalse(header.listenerLabel.contains("@"))
        assertFalse(header.listenerLabel.contains("gmail"))
        assertFalse(header.listenerLabel.contains("AbCdEfGhIjKlMnOpQrStUvWxYz12"))
        assertEquals("Glass Listener", WrappedShareManager.sanitizeListenerDisplayName("AbCdEfGhIjKlMnOpQrStUvWxYz12"))
        assertEquals("Glass Music • Wrapped", header.brandingFooter)
        assertEquals(4, WrappedPosterTheme.entries.size)
        assertTrue(WrappedPosterType.entries.contains(WrappedPosterType.PERSONAL_VS_GLOBAL))
    }

    @Test
    fun jsonCodecRoundTripPreservesNewWrappedFields() {
        val window = WrappedScheduleManager.yearlyWindowForYear(2026)
        val base = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
            userId = "user-1",
            displayName = "Aria",
            window = window,
            eventsInWindow = (1..6).map { i ->
                ListeningEventEntity(
                    eventId = "ev-rt-$i",
                    sessionId = "s-rt-$i",
                    userId = "user-1",
                    deviceId = "dev",
                    songId = "song-$i",
                    songPath = "/song-$i.mp3",
                    songTitle = "Track $i",
                    artistName = "Artist $i",
                    albumId = "alb-$i",
                    albumName = "Album $i",
                    genre = "Synthwave",
                    trackDurationMs = 200_000L,
                    listenedMs = if (i == 3) 40_000L else 100_000L,
                    isQualifiedPlay = true,
                    completed = i != 3,
                    playedAtMs = window.windowStartEpochMs + i * 60_000L,
                    endedAtMs = window.windowStartEpochMs + i * 60_000L + 100_000L,
                    playbackContext = if (i == 1) "playlist" else "library",
                    contextPlaylistId = if (i == 1) "pl-1" else null,
                    contextPlaylistName = if (i == 1) "Neon Mix" else null,
                    trackReleaseYear = 2018,
                    eventType = if (i == 3) "skip" else "complete"
                )
            } + listOf(
                ListeningEventEntity(
                    eventId = "ev-rt-1b",
                    sessionId = "s-rt-1b",
                    userId = "user-1",
                    deviceId = "dev",
                    songId = "song-1",
                    songPath = "/song-1.mp3",
                    songTitle = "Track 1",
                    artistName = "Artist 1",
                    albumId = "alb-1",
                    albumName = "Album 1",
                    genre = "Synthwave",
                    trackDurationMs = 200_000L,
                    listenedMs = 100_000L,
                    isQualifiedPlay = true,
                    completed = true,
                    playedAtMs = window.windowStartEpochMs + 90_000L,
                    endedAtMs = window.windowStartEpochMs + 190_000L,
                    playbackContext = "playlist",
                    contextPlaylistId = "pl-1",
                    contextPlaylistName = "Neon Mix",
                    trackReleaseYear = 2018,
                    eventType = "complete"
                )
            ),
            previousWindowEvents = emptyList(),
            priorHeardSongIds = emptySet(),
            priorHeardSongPaths = emptySet()
        ).copy(
            audioTwin = WrappedAudioTwin(
                hasMatch = true,
                matchScorePercent = 91,
                sharedArtists = listOf("Artist 1"),
                sharedGenres = listOf("Synthwave")
            )
        )
        val json = WrappedJsonCodec.serializePersonalToJson(base)
        val decoded = WrappedJsonCodec.parsePersonalSnapshotJson(json)
        assertEquals("song-1", decoded.firstSong?.songId)
        assertEquals("song-6", decoded.lastSong?.songId)
        assertEquals("Neon Mix", decoded.topPlaylist?.playlistName)
        assertEquals(2018, decoded.listeningAge?.weightedReleaseYear)
        assertEquals(base.habits.currentStreakDays, decoded.habits.currentStreakDays)
        assertEquals(base.avgSessionDurationMs, decoded.avgSessionDurationMs)
        assertEquals(base.newArtistsCount, decoded.newArtistsCount)
        assertEquals(1, decoded.totalSkipCount)
        assertEquals(1, decoded.totalReplayCount)
        assertEquals(base.overallCompletionPercent, decoded.overallCompletionPercent, 0.1f)
        assertEquals(24, decoded.hourlyBreakdown.size)
        assertEquals(base.totalListenMs, decoded.hourlyBreakdown.sumOf { it.listenMs })
        val decodedTop1 = decoded.topSongs.first()
        assertEquals("song-1", decodedTop1.songId)
        assertEquals(1, decodedTop1.replayCount)
        assertEquals(100_000L, decodedTop1.averageListenMs)
        assertEquals(50.0f, decodedTop1.completionPercentage, 0.1f)
        assertTrue(decoded.audioTwin?.hasMatch == true)
        assertEquals(91, decoded.audioTwin?.matchScorePercent)
        assertEquals(5, decoded.calculationVersion)
        assertEquals(base.habits.weekendRatioPercent, decoded.habits.weekendRatioPercent, 0.1f)
        assertEquals(base.habits.weekdayRatioPercent, decoded.habits.weekdayRatioPercent, 0.1f)
        assertEquals(base.mostCompletedSong?.songId, decoded.mostCompletedSong?.songId)
        assertEquals(base.mostSkippedSong?.songId, decoded.mostSkippedSong?.songId)
        assertEquals(base.mostReplayedArtist?.artistName, decoded.mostReplayedArtist?.artistName)
        assertEquals(base.consecutiveSessionsMax, decoded.consecutiveSessionsMax)
        assertEquals(base.dailyHeatmap.size, decoded.dailyHeatmap.size)
        assertTrue(decoded.dailyHeatmap.isNotEmpty())
    }
}
