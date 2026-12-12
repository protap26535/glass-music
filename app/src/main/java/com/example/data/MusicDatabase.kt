package com.example.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

// --- Entities ---

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val coverPath: String? = null,
    val order: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_songs",
    indices = [Index(value = ["playlistId"])]
)
data class PlaylistSongEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val songPath: String,
    val title: String,
    val artist: String,
    val duration: Long,
    val album: String,
    val order: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
    val artworkUri: String? = null,
    val audioUrl: String? = null,
    val isOnline: Boolean = false,
    val r2ObjectKey: String? = null
)

@Entity(
    tableName = "favorites",
    indices = [Index(value = ["addedAt"])]
)
data class FavoriteEntity(
    @PrimaryKey val songPath: String,
    val title: String,
    val artist: String,
    val duration: Long,
    val album: String,
    val addedAt: Long = System.currentTimeMillis(),
    val artworkUri: String? = null,
    val audioUrl: String? = null,
    val isOnline: Boolean = false,
    val genre: String = "Favorites"
)

@Entity(
    tableName = "playback_history",
    indices = [
        Index(value = ["lastPlayed"]),
        Index(value = ["playCount"])
    ]
)
data class PlaybackHistoryEntity(
    @PrimaryKey val songPath: String,
    val title: String,
    val artist: String,
    val duration: Long,
    val album: String,
    val playCount: Int = 1,
    val lastPlayed: Long = System.currentTimeMillis(),
    val sourceType: String = "LOCAL", // "LOCAL" or "CLOUD"
    val songId: String = "",
    val localUri: String? = null,
    val cloudAudioUrl: String? = null,
    val artworkUrl: String? = null,
    val artworkLocalCacheKey: String? = null
)

@Entity(tableName = "lyrics_cache")
data class LyricsCacheEntity(
    @PrimaryKey val songPath: String,
    val lyricsText: String,
    val isSynced: Boolean, // Karaoke LRC format or simple text
    val lastFetched: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "song_overrides",
    indices = [Index(value = ["filePath"])]
)
data class SongOverrideEntity(
    @PrimaryKey val uniqueId: String, // filePath|fileSize|duration
    val filePath: String,
    val fileSize: Long,
    val duration: Long,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val customCoverPath: String? = null,
    val customLrcPath: String? = null,
    val isHidden: Boolean = false
)

@Entity(
    tableName = "listening_events",
    indices = [
        Index(value = ["userId", "playedAtMs"]),
        Index(value = ["syncedToCloud"]),
        Index(value = ["songId", "playedAtMs"])
    ]
)
data class ListeningEventEntity(
    @PrimaryKey val eventId: String,
    val sessionId: String,
    val userId: String,
    val deviceId: String,
    val songId: String,
    val songPath: String,
    val songTitle: String,
    val artistId: String? = null,
    val artistName: String,
    val albumId: String? = null,
    val albumName: String,
    val genre: String,
    val artworkUri: String? = null,
    val audioUrl: String? = null,
    val isOnlineTrack: Boolean = false,
    val trackReleaseYear: Int = 0,
    val trackDurationMs: Long,
    val listenedMs: Long,
    val isQualifiedPlay: Boolean,
    val completed: Boolean,
    val playbackContext: String = "library",
    val contextPlaylistId: String? = null,
    val contextPlaylistName: String? = null,
    val playedAtMs: Long,
    val endedAtMs: Long,
    val syncedToCloud: Boolean = false,
    val eventType: String = "session_summary",
    val playbackPositionMs: Long = 0L,
    val listenedDeltaMs: Long = 0L,
    val lastPositionMs: Long = 0L,
    val pauseCount: Int = 0,
    val seekCount: Int = 0,
    val bufferCount: Int = 0,
    val playbackSource: String = "online",
    val isBackground: Boolean = false,
    val interruptionCount: Int = 0,
    val errorCount: Int = 0,
    val errorReason: String? = null,
    val syncStatus: String = "pending",
    val lifecycleMetadataJson: String = "{}",
    val migratedFromGuestId: String? = null
)

@Entity(
    tableName = "listening_sessions",
    indices = [
        Index(value = ["userId", "startedAtMs"]),
        Index(value = ["syncStatus"])
    ]
)
data class ListeningSessionEntity(
    @PrimaryKey val sessionId: String,
    val userId: String,
    val deviceId: String,
    val songId: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val actualListenedMs: Long,
    val songDurationMs: Long,
    val qualifiedPlay: Boolean,
    val completed: Boolean,
    val lastPositionMs: Long = 0L,
    val playbackContext: String = "library",
    val contextPlaylistId: String? = null,
    val contextPlaylistName: String? = null,
    val pauseCount: Int = 0,
    val seekCount: Int = 0,
    val bufferCount: Int = 0,
    val playbackSource: String = "online",
    val isBackground: Boolean = false,
    val interruptionCount: Int = 0,
    val errorCount: Int = 0,
    val errorReason: String? = null,
    val syncStatus: String = "pending",
    val updatedAtMs: Long = System.currentTimeMillis(),
    val migratedFromGuestId: String? = null
)

@Entity(tableName = "guest_analytics_state")
data class GuestAnalyticsStateEntity(
    @PrimaryKey val id: Int = 1,
    val guestUuid: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastSignInReminderAtMs: Long = 0L,
    val reminderDismissCount: Int = 0,
    val lastMigratedToUid: String? = null,
    val lastMigratedAtMs: Long = 0L,
    val totalMigratedEvents: Int = 0
)

@Entity(
    tableName = "wrapped_snapshots_cache",
    indices = [
        Index(value = ["userId", "scope", "periodType", "periodYear", "periodMonth"])
    ]
)
data class WrappedSnapshotCacheEntity(
    @PrimaryKey val cacheKey: String,
    val userId: String,
    val scope: String, // "personal" | "global"
    val periodType: String, // "monthly" | "yearly"
    val periodKey: String,
    val periodYear: Int,
    val periodMonth: Int? = null,
    val isArchived: Boolean = false,
    val isImmutable: Boolean = true,
    val linkedPlaylistId: Long? = null,
    val payloadJson: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

// --- DAOs ---

@Dao
interface MusicDao {
    // Playlists
    @Query("SELECT * FROM playlists ORDER BY `order` ASC, name ASC")
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE name = :name LIMIT 1")
    suspend fun getPlaylistByName(name: String): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("UPDATE playlists SET name = :name WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String)

    @Query("UPDATE playlists SET coverPath = :coverPath WHERE id = :playlistId")
    suspend fun updatePlaylistCover(playlistId: Long, coverPath: String?)

    @Query("UPDATE playlists SET `order` = :order WHERE id = :playlistId")
    suspend fun updatePlaylistOrder(playlistId: Long, order: Int)

    @Transaction
    suspend fun updatePlaylistOrdersBatch(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { index, playlistId ->
            updatePlaylistOrder(playlistId, index)
        }
    }

    // Playlist Songs
    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId ORDER BY `order` ASC, addedAt ASC")
    fun getSongsForPlaylist(playlistId: Long): Flow<List<PlaylistSongEntity>>

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId AND songPath = :songPath")
    suspend fun getPlaylistSongsByPath(playlistId: Long, songPath: String): List<PlaylistSongEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistSong(song: PlaylistSongEntity)

    @Query("DELETE FROM playlist_songs WHERE id = :id")
    suspend fun deletePlaylistSongById(id: Long)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songPath = :songPath")
    suspend fun removeSongFromPlaylist(playlistId: Long, songPath: String)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun clearPlaylistSongs(playlistId: Long)

    @Query("DELETE FROM playlist_songs WHERE songPath = :songPath")
    suspend fun deletePlaylistSongByPathGlobally(songPath: String)

    @Query("UPDATE playlist_songs SET `order` = :order WHERE id = :id")
    suspend fun updatePlaylistSongOrder(id: Long, order: Int)

    @Transaction
    suspend fun updatePlaylistSongOrdersBatch(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { index, id ->
            updatePlaylistSongOrder(id, index)
        }
    }

    // Favorites
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun getAllFavorites(): Flow<List<FavoriteEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE songPath = :songPath)")
    fun isFavorite(songPath: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE songPath = :songPath")
    suspend fun removeFavorite(songPath: String)

    // History & Statistics (Strictly 10 Latest Played)
    @Query("SELECT * FROM playback_history ORDER BY lastPlayed DESC LIMIT 10")
    fun getRecentlyPlayed(): Flow<List<PlaybackHistoryEntity>>

    @Query("DELETE FROM playback_history WHERE songPath NOT IN (SELECT songPath FROM playback_history ORDER BY lastPlayed DESC LIMIT 10)")
    suspend fun trimRecentlyPlayedToLimit()

    @Query("SELECT * FROM playback_history ORDER BY playCount DESC LIMIT 30")
    fun getMostPlayed(): Flow<List<PlaybackHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateHistory(history: PlaybackHistoryEntity)

    @Query("SELECT * FROM playback_history WHERE songPath = :songPath")
    suspend fun getHistoryEntry(songPath: String): PlaybackHistoryEntity?

    // Lyrics Cache
    @Query("SELECT * FROM lyrics_cache WHERE songPath = :songPath")
    suspend fun getCachedLyrics(songPath: String): LyricsCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun cacheLyrics(lyrics: LyricsCacheEntity)

    @Query("DELETE FROM lyrics_cache WHERE songPath = :songPath")
    suspend fun deleteCachedLyrics(songPath: String)

    // Song Overrides
    @Query("SELECT * FROM song_overrides")
    fun getAllSongOverrides(): Flow<List<SongOverrideEntity>>

    @Query("SELECT * FROM song_overrides WHERE uniqueId = :uniqueId LIMIT 1")
    suspend fun getSongOverride(uniqueId: String): SongOverrideEntity?

    @Query("SELECT * FROM song_overrides WHERE filePath = :filePath LIMIT 1")
    suspend fun getSongOverrideByPath(filePath: String): SongOverrideEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSongOverride(override: SongOverrideEntity)

    @Query("UPDATE song_overrides SET isHidden = :isHidden WHERE uniqueId = :uniqueId")
    suspend fun updateHiddenStatus(uniqueId: String, isHidden: Boolean)

    @Query("DELETE FROM song_overrides WHERE uniqueId = :uniqueId")
    suspend fun deleteSongOverride(uniqueId: String)

    // Wrapped Listening Events (Durable Analytics & Sync Outbox)
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertListeningEvent(event: ListeningEventEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertListeningEvents(events: List<ListeningEventEntity>)

    @Query("SELECT * FROM listening_events WHERE userId = :userId AND syncedToCloud = 0 ORDER BY playedAtMs ASC LIMIT :limit")
    suspend fun getUnsyncedListeningEventsForUser(userId: String, limit: Int = 100): List<ListeningEventEntity>

    @Query("UPDATE listening_events SET syncedToCloud = 1, syncStatus = 'synced' WHERE eventId IN (:eventIds)")
    suspend fun markListeningEventsSynced(eventIds: List<String>)

    @Query("SELECT * FROM listening_events WHERE userId = :userId AND playedAtMs >= :startMs AND playedAtMs < :endMs ORDER BY playedAtMs ASC")
    suspend fun getListeningEventsInRange(userId: String, startMs: Long, endMs: Long): List<ListeningEventEntity>

    @Query("SELECT DISTINCT songId FROM listening_events WHERE userId = :userId AND playedAtMs < :beforeMs AND isQualifiedPlay = 1")
    suspend fun getHeardSongIdsBefore(userId: String, beforeMs: Long): List<String>

    @Query("SELECT DISTINCT songPath FROM listening_events WHERE userId = :userId AND playedAtMs < :beforeMs AND isQualifiedPlay = 1")
    suspend fun getHeardSongPathsBefore(userId: String, beforeMs: Long): List<String>

    @Query("SELECT COUNT(*) FROM listening_events WHERE userId = :userId")
    suspend fun getListeningEventCountForUser(userId: String): Int

    @Query("SELECT COUNT(*) FROM listening_events WHERE userId = :userId AND syncedToCloud = 0")
    suspend fun getPendingSyncCountForUser(userId: String): Int

    @Query("SELECT COUNT(*) FROM listening_events WHERE userId = :userId AND syncedToCloud = 1")
    suspend fun getSyncedEventCountForUser(userId: String): Int

    @Query("SELECT COUNT(*) FROM listening_events WHERE syncedToCloud = 0")
    suspend fun getPendingEventCountTotal(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertListeningSession(session: ListeningSessionEntity)

    @Query("SELECT * FROM listening_sessions WHERE userId = :userId ORDER BY startedAtMs DESC LIMIT :limit")
    suspend fun getListeningSessionsForUser(userId: String, limit: Int = 100): List<ListeningSessionEntity>

    @Query("SELECT COUNT(*) FROM listening_sessions WHERE userId = :userId")
    suspend fun getListeningSessionCountForUser(userId: String): Int

    @Query("UPDATE listening_sessions SET syncStatus = 'synced', updatedAtMs = :updatedAtMs WHERE sessionId IN (:sessionIds)")
    suspend fun markListeningSessionsSynced(sessionIds: List<String>, updatedAtMs: Long = System.currentTimeMillis())

    // Wrapped Immutable Snapshot Cache
    @Query("SELECT * FROM wrapped_snapshots_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getWrappedSnapshotCache(cacheKey: String): WrappedSnapshotCacheEntity?

    @Query("SELECT * FROM wrapped_snapshots_cache WHERE (scope = 'global' OR userId = :userId) ORDER BY periodYear DESC, periodMonth DESC")
    suspend fun getWrappedSnapshotsHistoryCache(userId: String): List<WrappedSnapshotCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWrappedSnapshotCache(snapshot: WrappedSnapshotCacheEntity)

    @Query("UPDATE wrapped_snapshots_cache SET linkedPlaylistId = :playlistId WHERE cacheKey = :cacheKey")
    suspend fun updateWrappedLinkedPlaylist(cacheKey: String, playlistId: Long)

    @Query("DELETE FROM wrapped_snapshots_cache WHERE cacheKey = :cacheKey")
    suspend fun deleteWrappedSnapshotCacheByKey(cacheKey: String)

    @Query("DELETE FROM wrapped_snapshots_cache WHERE cacheKey NOT IN (:keepKeys)")
    suspend fun deleteWrappedSnapshotsCacheNotMatching(keepKeys: List<String>)

    @Query("DELETE FROM wrapped_snapshots_cache WHERE periodKey != :activeKey OR periodType != :activeType")
    suspend fun deleteWrappedSnapshotsCacheOutsideActive(activeKey: String, activeType: String)

    @Query("DELETE FROM wrapped_snapshots_cache")
    suspend fun deleteAllWrappedSnapshotsCache()

    // Persistent Guest Identity, 7-Day Reminder & Post-Sign-In Migration Helpers
    @Query("SELECT * FROM guest_analytics_state WHERE id = 1 LIMIT 1")
    suspend fun getGuestAnalyticsState(): GuestAnalyticsStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGuestAnalyticsState(state: GuestAnalyticsStateEntity)

    @Query("SELECT * FROM listening_events WHERE userId IN (:guestIds) ORDER BY playedAtMs ASC LIMIT :limit")
    suspend fun getGuestListeningEvents(guestIds: List<String>, limit: Int = 200): List<ListeningEventEntity>

    @Query("SELECT COUNT(*) FROM listening_events WHERE userId IN (:guestIds)")
    suspend fun getGuestListeningEventCount(guestIds: List<String>): Int

    @Query(
        """
        UPDATE listening_events
        SET userId = :authenticatedUid,
            migratedFromGuestId = userId,
            syncedToCloud = 1,
            syncStatus = 'synced'
        WHERE eventId IN (:eventIds)
        """
    )
    suspend fun reassignMigratedListeningEvents(eventIds: List<String>, authenticatedUid: String)

    @Query(
        """
        UPDATE listening_sessions
        SET userId = :authenticatedUid,
            migratedFromGuestId = userId,
            syncStatus = 'synced',
            updatedAtMs = :updatedAtMs
        WHERE sessionId IN (:sessionIds)
        """
    )
    suspend fun reassignMigratedListeningSessions(
        sessionIds: List<String>,
        authenticatedUid: String,
        updatedAtMs: Long = System.currentTimeMillis()
    )

    @Transaction
    suspend fun finalizeMigratedGuestBatch(
        eventIds: List<String>,
        sessionIds: List<String>,
        authenticatedUid: String,
        updatedAtMs: Long = System.currentTimeMillis()
    ) {
        if (eventIds.isNotEmpty()) {
            reassignMigratedListeningEvents(eventIds, authenticatedUid)
        }
        if (sessionIds.isNotEmpty()) {
            reassignMigratedListeningSessions(sessionIds, authenticatedUid, updatedAtMs)
        }
    }
}

// --- Database ---

@Database(
    entities = [
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        FavoriteEntity::class,
        PlaybackHistoryEntity::class,
        LyricsCacheEntity::class,
        SongOverrideEntity::class,
        ListeningEventEntity::class,
        ListeningSessionEntity::class,
        WrappedSnapshotCacheEntity::class,
        GuestAnalyticsStateEntity::class
    ],
    version = 11,
    exportSchema = false
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun musicDao(): MusicDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `coverPath` TEXT, `order` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_songs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `playlistId` INTEGER NOT NULL, `songPath` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `duration` INTEGER NOT NULL, `album` TEXT NOT NULL, `order` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL)")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {}
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {}
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorites_addedAt` ON `favorites` (`addedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_lastPlayed` ON `playback_history` (`lastPlayed`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_playCount` ON `playback_history` (`playCount`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_overrides_filePath` ON `song_overrides` (`filePath`)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlist_songs ADD COLUMN artworkUri TEXT")
                db.execSQL("ALTER TABLE playlist_songs ADD COLUMN audioUrl TEXT")
                db.execSQL("ALTER TABLE playlist_songs ADD COLUMN isOnline INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlist_songs ADD COLUMN r2ObjectKey TEXT")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `listening_events` (
                        `eventId` TEXT NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `deviceId` TEXT NOT NULL,
                        `songId` TEXT NOT NULL,
                        `songPath` TEXT NOT NULL,
                        `songTitle` TEXT NOT NULL,
                        `artistId` TEXT,
                        `artistName` TEXT NOT NULL,
                        `albumName` TEXT NOT NULL,
                        `genre` TEXT NOT NULL,
                        `artworkUri` TEXT,
                        `audioUrl` TEXT,
                        `isOnlineTrack` INTEGER NOT NULL,
                        `trackDurationMs` INTEGER NOT NULL,
                        `listenedMs` INTEGER NOT NULL,
                        `isQualifiedPlay` INTEGER NOT NULL,
                        `completed` INTEGER NOT NULL,
                        `playedAtMs` INTEGER NOT NULL,
                        `endedAtMs` INTEGER NOT NULL,
                        `syncedToCloud` INTEGER NOT NULL,
                        PRIMARY KEY(`eventId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_events_userId_playedAtMs` ON `listening_events` (`userId`, `playedAtMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_events_syncedToCloud` ON `listening_events` (`syncedToCloud`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_events_songId_playedAtMs` ON `listening_events` (`songId`, `playedAtMs`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `wrapped_snapshots_cache` (
                        `cacheKey` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `scope` TEXT NOT NULL,
                        `periodType` TEXT NOT NULL,
                        `periodKey` TEXT NOT NULL,
                        `periodYear` INTEGER NOT NULL,
                        `periodMonth` INTEGER,
                        `isArchived` INTEGER NOT NULL,
                        `isImmutable` INTEGER NOT NULL,
                        `linkedPlaylistId` INTEGER,
                        `payloadJson` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`cacheKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_wrapped_snapshots_cache_userId_scope_periodType_periodYear_periodMonth` ON `wrapped_snapshots_cache` (`userId`, `scope`, `periodType`, `periodYear`, `periodMonth`)")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `albumId` TEXT")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `playbackContext` TEXT NOT NULL DEFAULT 'library'")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `contextPlaylistId` TEXT")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `contextPlaylistName` TEXT")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `trackReleaseYear` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `eventType` TEXT NOT NULL DEFAULT 'session_summary'")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `playbackPositionMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `listenedDeltaMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `lastPositionMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `pauseCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `seekCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `bufferCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'pending'")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `lifecycleMetadataJson` TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("UPDATE `listening_events` SET `syncStatus` = CASE WHEN `syncedToCloud` = 1 THEN 'synced' ELSE 'pending' END")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `listening_sessions` (
                        `sessionId` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `deviceId` TEXT NOT NULL,
                        `songId` TEXT NOT NULL,
                        `startedAtMs` INTEGER NOT NULL,
                        `endedAtMs` INTEGER NOT NULL,
                        `actualListenedMs` INTEGER NOT NULL,
                        `songDurationMs` INTEGER NOT NULL,
                        `qualifiedPlay` INTEGER NOT NULL,
                        `completed` INTEGER NOT NULL,
                        `lastPositionMs` INTEGER NOT NULL,
                        `playbackContext` TEXT NOT NULL,
                        `contextPlaylistId` TEXT,
                        `contextPlaylistName` TEXT,
                        `pauseCount` INTEGER NOT NULL,
                        `seekCount` INTEGER NOT NULL,
                        `bufferCount` INTEGER NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`sessionId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_sessions_userId_startedAtMs` ON `listening_sessions` (`userId`, `startedAtMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_sessions_syncStatus` ON `listening_sessions` (`syncStatus`)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `playbackSource` TEXT NOT NULL DEFAULT 'online'")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `isBackground` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `interruptionCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `errorCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `errorReason` TEXT")

                db.execSQL("ALTER TABLE `listening_sessions` ADD COLUMN `playbackSource` TEXT NOT NULL DEFAULT 'online'")
                db.execSQL("ALTER TABLE `listening_sessions` ADD COLUMN `isBackground` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `listening_sessions` ADD COLUMN `interruptionCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `listening_sessions` ADD COLUMN `errorCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `listening_sessions` ADD COLUMN `errorReason` TEXT")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `listening_events` ADD COLUMN `migratedFromGuestId` TEXT")
                db.execSQL("ALTER TABLE `listening_sessions` ADD COLUMN `migratedFromGuestId` TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `guest_analytics_state` (
                        `id` INTEGER NOT NULL,
                        `guestUuid` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `lastSignInReminderAtMs` INTEGER NOT NULL,
                        `reminderDismissCount` INTEGER NOT NULL,
                        `lastMigratedToUid` TEXT,
                        `lastMigratedAtMs` INTEGER NOT NULL,
                        `totalMigratedEvents` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var INSTANCE: MusicDatabase? = null

        fun getInstance(context: android.content.Context): MusicDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MusicDatabase::class.java,
                    "glass_music_database"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11
                    )
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

