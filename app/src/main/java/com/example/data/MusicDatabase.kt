package com.example.data

import androidx.room.*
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
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "favorites")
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

@Entity(tableName = "playback_history")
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

@Entity(tableName = "song_overrides")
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
}

// --- Database ---

@Database(
    entities = [
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        FavoriteEntity::class,
        PlaybackHistoryEntity::class,
        LyricsCacheEntity::class,
        SongOverrideEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun musicDao(): MusicDao
}
