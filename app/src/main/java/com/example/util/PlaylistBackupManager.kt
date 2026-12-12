package com.example.util

import android.content.Context
import android.util.Log
import com.example.data.MusicDao
import com.example.data.PlaylistEntity
import com.example.data.PlaylistSongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object PlaylistBackupManager {
    private const val TAG = "PlaylistBackupManager"
    private const val BACKUP_FILE_NAME = "glass_playlists_backup.json"

    suspend fun backupPlaylists(context: Context, musicDao: MusicDao) = withContext(Dispatchers.IO) {
        try {
            val playlists = musicDao.getAllPlaylists().first()
            val rootArray = JSONArray()

            for (playlist in playlists) {
                val pObj = JSONObject().apply {
                    put("id", playlist.id)
                    put("name", playlist.name)
                    put("coverPath", playlist.coverPath ?: JSONObject.NULL)
                    put("order", playlist.order)
                    put("createdAt", playlist.createdAt)

                    val songs = musicDao.getSongsForPlaylist(playlist.id).first()
                    val songsArray = JSONArray()
                    for (song in songs) {
                        val sObj = JSONObject().apply {
                            put("playlistId", song.playlistId)
                            put("songPath", song.songPath)
                            put("title", song.title)
                            put("artist", song.artist)
                            put("duration", song.duration)
                            put("album", song.album)
                            put("order", song.order)
                            put("addedAt", song.addedAt)
                            put("artworkUri", song.artworkUri ?: JSONObject.NULL)
                            put("audioUrl", song.audioUrl ?: JSONObject.NULL)
                            put("isOnline", song.isOnline)
                            put("r2ObjectKey", song.r2ObjectKey ?: JSONObject.NULL)
                        }
                        songsArray.put(sObj)
                    }
                    put("songs", songsArray)
                }
                rootArray.put(pObj)
            }

            val file = File(context.filesDir, BACKUP_FILE_NAME)
            file.writeText(rootArray.toString())
            Log.i(TAG, "Successfully backed up ${playlists.size} playlists to ${file.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to backup playlists", e)
        }
    }

    suspend fun restorePlaylistsIfNeeded(context: Context, musicDao: MusicDao) = withContext(Dispatchers.IO) {
        try {
            val currentPlaylists = musicDao.getAllPlaylists().first()
            val file = File(context.filesDir, BACKUP_FILE_NAME)

            if (currentPlaylists.isEmpty() && file.exists()) {
                val jsonString = file.readText()
                if (jsonString.isNotBlank()) {
                    val rootArray = JSONArray(jsonString)
                    for (i in 0 until rootArray.length()) {
                        val pObj = rootArray.getJSONObject(i)
                        val name = pObj.getString("name")
                        val coverPath = if (pObj.has("coverPath") && !pObj.isNull("coverPath")) pObj.getString("coverPath") else null
                        val order = pObj.optInt("order", 0)
                        val createdAt = pObj.optLong("createdAt", System.currentTimeMillis())

                        var playlistEntity = musicDao.getPlaylistByName(name)
                        val playlistId = if (playlistEntity != null) {
                            playlistEntity.id
                        } else {
                            musicDao.insertPlaylist(
                                PlaylistEntity(
                                    name = name,
                                    coverPath = coverPath,
                                    order = order,
                                    createdAt = createdAt
                                )
                            )
                        }

                        if (pObj.has("songs")) {
                            val songsArray = pObj.getJSONArray("songs")
                            for (j in 0 until songsArray.length()) {
                                val sObj = songsArray.getJSONObject(j)
                                val songPath = sObj.getString("songPath")
                                val title = sObj.getString("title")
                                val artist = sObj.getString("artist")
                                val duration = sObj.getLong("duration")
                                val album = sObj.getString("album")
                                val songOrder = sObj.optInt("order", j)
                                val addedAt = sObj.optLong("addedAt", System.currentTimeMillis())
                                val artworkUri = if (sObj.has("artworkUri") && !sObj.isNull("artworkUri")) sObj.getString("artworkUri") else null
                                val audioUrl = if (sObj.has("audioUrl") && !sObj.isNull("audioUrl")) sObj.getString("audioUrl") else null
                                val isOnline = sObj.optBoolean("isOnline", false)
                                val r2ObjectKey = if (sObj.has("r2ObjectKey") && !sObj.isNull("r2ObjectKey")) sObj.getString("r2ObjectKey") else null

                                val existingSongs = musicDao.getPlaylistSongsByPath(playlistId, songPath)
                                if (existingSongs.isEmpty()) {
                                    musicDao.insertPlaylistSong(
                                        PlaylistSongEntity(
                                            playlistId = playlistId,
                                            songPath = songPath,
                                            title = title,
                                            artist = artist,
                                            duration = duration,
                                            album = album,
                                            order = songOrder,
                                            addedAt = addedAt,
                                            artworkUri = artworkUri,
                                            audioUrl = audioUrl,
                                            isOnline = isOnline,
                                            r2ObjectKey = r2ObjectKey
                                        )
                                    )
                                }
                            }
                        }
                    }
                    Log.i(TAG, "Successfully restored playlists from backup!")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore playlists from backup", e)
        }
    }
}
