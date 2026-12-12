package com.example.data

import com.example.util.EmbeddedArtworkExtractor
import com.example.util.LrcParser
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File

class MusicRepository(
    private val musicDao: MusicDao,
    private val context: Context
) {
    private val TAG = "MusicRepository"
    private val cachedFileSizes = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val customCoverOverrides = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile
    private var overridesIndexReady = false

    init {
        CoroutineScope(Dispatchers.IO).launch {
            com.example.util.PlaylistBackupManager.restorePlaylistsIfNeeded(context, musicDao)
            com.example.util.PlaylistBackupManager.backupPlaylists(context, musicDao)
        }
    }

    private suspend fun triggerBackup() {
        com.example.util.PlaylistBackupManager.backupPlaylists(context, musicDao)
    }

    companion object {
        private val SUPPORTED_AUDIO_EXTENSIONS = setOf("mp3", "m4a", "flac", "wav", "aac", "ogg")
    }

    // Exposed Flows from Room DB
    val playlists: Flow<List<PlaylistEntity>> = musicDao.getAllPlaylists()
    val favorites: Flow<List<FavoriteEntity>> = musicDao.getAllFavorites()
    val recentlyPlayed: Flow<List<PlaybackHistoryEntity>> = musicDao.getRecentlyPlayed()
    val mostPlayed: Flow<List<PlaybackHistoryEntity>> = musicDao.getMostPlayed()

    // Playlist Operations
    suspend fun getPlaylistByName(name: String): PlaylistEntity? = withContext(Dispatchers.IO) {
        musicDao.getPlaylistByName(name)
    }

    suspend fun createPlaylist(name: String, coverPath: String? = null): Long = withContext(Dispatchers.IO) {
        // Validate duplicates
        val existing = musicDao.getPlaylistByName(name)
        if (existing != null) {
            return@withContext -1L
        }
        val id = musicDao.insertPlaylist(PlaylistEntity(name = name, coverPath = coverPath))
        triggerBackup()
        id
    }

    suspend fun deletePlaylist(id: Long) = withContext(Dispatchers.IO) {
        musicDao.deletePlaylist(id)
        musicDao.clearPlaylistSongs(id)
        triggerBackup()
    }

    suspend fun renamePlaylist(id: Long, name: String): Boolean = withContext(Dispatchers.IO) {
        val existing = musicDao.getPlaylistByName(name)
        if (existing != null && existing.id != id) {
            return@withContext false
        }
        musicDao.renamePlaylist(id, name)
        triggerBackup()
        true
    }

    suspend fun updatePlaylistCover(id: Long, coverPath: String?) = withContext(Dispatchers.IO) {
        musicDao.updatePlaylistCover(id, coverPath)
        triggerBackup()
    }

    suspend fun updatePlaylistOrder(playlists: List<PlaylistEntity>) = withContext(Dispatchers.IO) {
        musicDao.updatePlaylistOrdersBatch(playlists.map { it.id })
        triggerBackup()
    }

    fun getSongsForPlaylist(playlistId: Long): Flow<List<PlaylistSongEntity>> = 
        musicDao.getSongsForPlaylist(playlistId)

    suspend fun getPlaylistSongsByPath(playlistId: Long, songPath: String): List<PlaylistSongEntity> = withContext(Dispatchers.IO) {
        musicDao.getPlaylistSongsByPath(playlistId, songPath)
    }

    suspend fun addSongToPlaylist(playlistId: Long, song: Song, allowDuplicate: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (!allowDuplicate) {
            val existing = musicDao.getPlaylistSongsByPath(playlistId, song.path)
            if (existing.isNotEmpty()) {
                return@withContext false
            }
        }
        // Get current songs to compute the next order value
        // We're ordering by `order` ASC, let's put it at the end
        musicDao.insertPlaylistSong(
            PlaylistSongEntity(
                playlistId = playlistId,
                songPath = song.path,
                title = song.title,
                artist = song.artist,
                duration = song.duration,
                album = song.album,
                order = 9999, // Let's set a default or compute it later
                artworkUri = song.coverUrl ?: song.artworkUri,
                audioUrl = song.audioUrl ?: if (song.isOnline) song.path else null,
                isOnline = song.isOnline,
                r2ObjectKey = song.r2ObjectKey
            )
        )
        triggerBackup()
        true
    }

    suspend fun removeSongFromPlaylist(playlistId: Long, songPath: String) = withContext(Dispatchers.IO) {
        musicDao.removeSongFromPlaylist(playlistId, songPath)
        triggerBackup()
    }

    suspend fun removeSongFromPlaylistById(id: Long) = withContext(Dispatchers.IO) {
        musicDao.deletePlaylistSongById(id)
        triggerBackup()
    }

    suspend fun updatePlaylistSongOrder(songs: List<PlaylistSongEntity>) = withContext(Dispatchers.IO) {
        musicDao.updatePlaylistSongOrdersBatch(songs.map { it.id })
        triggerBackup()
    }

    // Favorites Operations
    fun isFavorite(songPath: String): Flow<Boolean> = musicDao.isFavorite(songPath)

    suspend fun toggleFavorite(song: Song, isFav: Boolean) = withContext(Dispatchers.IO) {
        if (isFav) {
            musicDao.addFavorite(
                FavoriteEntity(
                    songPath = song.path,
                    title = song.title,
                    artist = song.artist,
                    duration = song.duration,
                    album = song.album,
                    addedAt = System.currentTimeMillis(),
                    artworkUri = song.coverUrl ?: song.artworkUri,
                    audioUrl = song.audioUrl,
                    isOnline = song.isOnline,
                    genre = song.genre
                )
            )
        } else {
            musicDao.removeFavorite(song.path)
        }
    }

    // History Logger (Strictly Top 10 Rotating LRU)
    suspend fun recordSongPlayed(song: Song) = withContext(Dispatchers.IO) {
        val existing = musicDao.getHistoryEntry(song.path)
        val count = (existing?.playCount ?: 0) + 1
        val isOnline = song.isOnline
        val sourceType = if (isOnline) "CLOUD" else "LOCAL"
        val artworkUrl = if (isOnline) (song.coverUrl ?: song.artworkUri) else null
        val cloudAudioUrl = if (isOnline) (song.audioUrl ?: song.path) else null
        val localUri = if (!isOnline) song.path else null
        val cacheKey = artworkUrl?.let { com.example.cache.ArtworkCacheManager.computeCacheKey(it) }

        musicDao.insertOrUpdateHistory(
            PlaybackHistoryEntity(
                songPath = song.path,
                title = song.title,
                artist = song.artist,
                duration = song.duration,
                album = song.album,
                playCount = count,
                lastPlayed = System.currentTimeMillis(),
                sourceType = sourceType,
                songId = song.id.toString(),
                localUri = localUri,
                cloudAudioUrl = cloudAudioUrl,
                artworkUrl = artworkUrl,
                artworkLocalCacheKey = cacheKey
            )
        )
        musicDao.trimRecentlyPlayedToLimit()
    }

    val downloadRegistry: DownloadRegistryStore by lazy {
        DownloadRegistryStore(SharedPrefsDownloadRegistryBacking(context))
    }

    private val customScannedFolderSongs = java.util.concurrent.CopyOnWriteArrayList<Song>()
    private val _refreshTrigger = kotlinx.coroutines.flow.MutableStateFlow(0)

    suspend fun addDownloadedSong(song: Song, downloadKey: String? = null) = withContext(Dispatchers.IO) {
        val canonicalPath = LocalSongDeduplicator.canonicalizePath(song.path)
        val normalizedSong = if (canonicalPath != song.path) {
            song.copy(path = canonicalPath, id = canonicalPath)
        } else {
            song
        }
        if (!downloadKey.isNullOrBlank()) {
            downloadRegistry.registerCompletedDownload(downloadKey, normalizedSong.path)
        }
        val existingIdx = customScannedFolderSongs.indexOfFirst {
            LocalSongDeduplicator.canonicalizePath(it.path) == canonicalPath
        }
        if (existingIdx >= 0) {
            customScannedFolderSongs[existingIdx] = normalizedSong
        } else {
            customScannedFolderSongs.add(normalizedSong)
        }
        triggerLocalRefresh()
    }

    // Audio scanning & gathering flow
    fun loadAllSongs(): Flow<List<Song>> {
        val rawSongsFlow: Flow<List<Song>> = _refreshTrigger.map {
            val songs = queryMediaStore().toMutableList()
            val knownCanonicalPaths = songs
                .map { LocalSongDeduplicator.canonicalizePath(it.path) }
                .toMutableSet()

            // Append any tracks scanned from user-selected storage access framework folders or downloads
            for (customSong in customScannedFolderSongs) {
                val customCanonical = LocalSongDeduplicator.canonicalizePath(customSong.path)
                val fileExists = if (customCanonical.startsWith("content://")) {
                    true
                } else {
                    File(customCanonical).let { it.exists() && it.length() > 0L }
                }
                if (fileExists && knownCanonicalPaths.add(customCanonical)) {
                    songs.add(customSong)
                }
            }
            // Check app external music directory for downloaded audio
            try {
                val musicDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC)
                if (musicDir != null && musicDir.exists()) {
                    musicDir.listFiles()?.forEach { file ->
                        val fileLen = file.length()
                        if (file.isFile && fileLen > 0L && SUPPORTED_AUDIO_EXTENSIONS.contains(file.extension.lowercase())) {
                            val fileCanonical = LocalSongDeduplicator.canonicalizePath(file.absolutePath)
                            cachedFileSizes[file.absolutePath] = fileLen
                            cachedFileSizes[fileCanonical] = fileLen
                            if (knownCanonicalPaths.add(fileCanonical)) {
                                val meta = AdminMediaHelper.extractAudioMetadata(context, Uri.fromFile(file))
                                val title = if (meta.title.isNotBlank()) meta.title else file.nameWithoutExtension
                                val artist = if (meta.artist.isNotBlank()) meta.artist else "Unknown Artist"
                                val album = if (meta.album.isNotBlank()) meta.album else "Downloaded"
                                val duration = if (meta.durationMs > 0) meta.durationMs else 180000L
                                songs.add(
                                    Song(
                                        path = fileCanonical,
                                        title = title,
                                        artist = artist,
                                        album = album,
                                        duration = duration,
                                        genre = "Downloaded",
                                        sourceType = SongSourceType.LOCAL,
                                        id = fileCanonical
                                    )
                                )
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error loading downloaded songs: ${e.message}")
            }
            val deduplicated = LocalSongDeduplicator.deduplicate(
                songs = songs,
                registeredDownloadPaths = downloadRegistry.getAllRegisteredPaths()
            ).toMutableList()
            if (deduplicated.isEmpty()) {
                val generated = AudioSynthesizer.generatePremiumDefaultTracks(context)
                deduplicated.addAll(generated)
            }
            deduplicated.toList()
        }.flowOn(Dispatchers.IO)

        return rawSongsFlow.combine(musicDao.getAllSongOverrides()) { rawSongs: List<Song>, overrides: List<SongOverrideEntity> ->
            val freshCovers = HashMap<String, String>()
            for (o in overrides) {
                val cp = o.customCoverPath
                if (!cp.isNullOrBlank()) {
                    freshCovers[o.filePath] = cp
                }
            }
            customCoverOverrides.clear()
            customCoverOverrides.putAll(freshCovers)
            overridesIndexReady = true

            if (overrides.isEmpty()) {
                return@combine rawSongs
            }
            val overridesMap = overrides.associateBy { it.uniqueId }
            rawSongs.mapNotNull { song ->
                val size = getOrComputeFileSize(song.path)
                val uniqueId = "${song.path}|$size|${song.duration}"
                val override = overridesMap[uniqueId]
                
                if (override != null) {
                    if (override.isHidden) {
                        null // Filter out hidden songs
                    } else {
                        song.copy(
                            title = override.title ?: song.title,
                            artist = override.artist ?: song.artist,
                            album = override.album ?: song.album,
                            genre = override.genre ?: song.genre,
                            year = override.year ?: song.year
                        )
                    }
                } else {
                    song
                }
            }
        }.flowOn(Dispatchers.IO)
    }

    private fun getOrComputeFileSize(path: String): Long {
        cachedFileSizes[path]?.let { return it }
        val computed = if (path.startsWith("content://")) {
            AdminMediaHelper.getFileSize(context, Uri.parse(path))
        } else {
            File(path).length()
        }
        cachedFileSizes[path] = computed
        return computed
    }

    // Load hidden songs
    fun loadHiddenSongs(): Flow<List<Song>> {
        val rawSongsFlow: Flow<List<Song>> = flow {
            val songs = queryMediaStore().toMutableList()
            if (songs.isEmpty()) {
                val generated = AudioSynthesizer.generatePremiumDefaultTracks(context)
                songs.addAll(generated)
            }
            emit(songs.toList())
        }.flowOn(Dispatchers.IO)

        return rawSongsFlow.combine(musicDao.getAllSongOverrides()) { rawSongs: List<Song>, overrides: List<SongOverrideEntity> ->
            if (overrides.none { it.isHidden }) return@combine emptyList()
            val overridesMap = overrides.associateBy { it.uniqueId }
            rawSongs.mapNotNull { song ->
                val size = getOrComputeFileSize(song.path)
                val uniqueId = "${song.path}|$size|${song.duration}"
                val override = overridesMap[uniqueId]
                
                if (override != null && override.isHidden) {
                    song.copy(
                        title = override.title ?: song.title,
                        artist = override.artist ?: song.artist,
                        album = override.album ?: song.album,
                        genre = override.genre ?: song.genre,
                        year = override.year ?: song.year
                    )
                } else {
                    null
                }
            }
        }.flowOn(Dispatchers.IO)
    }

    private fun queryMediaStore(): List<Song> {
        val list = mutableListOf<Song>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.SIZE
        )
        
        // Filter to real songs, exclude voice recordings or tiny sounds
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 3000"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        try {
            context.contentResolver.query(uri, projection, selection, null, sortOrder)?.use { cursor ->
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                val yearCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)

                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataCol) ?: ""
                    if (path.isNotEmpty()) {
                        val file = File(path)
                        if (file.exists()) {
                            val extension = file.extension.lowercase()
                            if (SUPPORTED_AUDIO_EXTENSIONS.contains(extension)) {
                                if (sizeCol >= 0) {
                                    val msSize = cursor.getLong(sizeCol)
                                    if (msSize > 0L) {
                                        cachedFileSizes[path] = msSize
                                    }
                                }
                                val rawTitle = cursor.getString(titleCol)
                                val rawArtist = cursor.getString(artistCol)
                                val rawAlbum = cursor.getString(albumCol)

                                val title = if (rawTitle.isNullOrBlank() || rawTitle.trim() == "<unknown>") {
                                    file.nameWithoutExtension
                                } else {
                                    rawTitle.trim()
                                }
                                val artist = if (rawArtist.isNullOrBlank() || rawArtist.trim() == "<unknown>") {
                                    "Unknown Artist"
                                } else {
                                    rawArtist.trim()
                                }
                                val album = if (rawAlbum.isNullOrBlank() || rawAlbum.trim() == "<unknown>") {
                                    "Unknown Album"
                                } else {
                                    rawAlbum.trim()
                                }

                                var duration = cursor.getLong(durationCol)
                                if (duration <= 0) {
                                    val retriever = MediaMetadataRetriever()
                                    try {
                                        retriever.setDataSource(path)
                                        val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                                        duration = durStr?.toLongOrNull() ?: 0L
                                    } catch (e: Exception) {
                                        // ignore
                                    } finally {
                                        try {
                                            retriever.release()
                                        } catch (e: Exception) {}
                                    }
                                }

                                list.add(
                                    Song(
                                        path = path,
                                        title = title,
                                        artist = artist,
                                        album = album,
                                        duration = duration,
                                        year = cursor.getInt(yearCol),
                                        genre = "Local Music"
                                    )
                                )
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error querying MediaStore: ${e.message}", e)
        }
        return list
    }

    // Artwork Extraction (Retrieves raw JPEG/PNG bytes embeded in files with disk caching)
    suspend fun getEmbeddedArtwork(songPath: String): ByteArray? = withContext(Dispatchers.IO) {
        // Fast O(1) in-memory override lookup avoids SQLite IPC for songs without custom covers
        val customCoverPath = if (overridesIndexReady) {
            customCoverOverrides[songPath]
        } else {
            musicDao.getSongOverrideByPath(songPath)?.customCoverPath
        }
        if (!customCoverPath.isNullOrBlank()) {
            val customCoverFile = File(customCoverPath)
            if (customCoverFile.exists()) {
                try {
                    return@withContext customCoverFile.readBytes()
                } catch (e: Exception) {
                    Log.e("MusicRepository", "Failed to read custom cover file: ${e.message}")
                }
            }
        }

        // Local Disk Cache Check in dedicated 20MB rotating LRU artwork_cache
        val cachedBytes = com.example.cache.CacheManager.getCachedArtwork(context, songPath)
        if (cachedBytes != null && cachedBytes.isNotEmpty()) {
            return@withContext cachedBytes
        }

        val artDir = com.example.cache.CacheManager.getArtworkCacheDir(context)
        val cacheKey = com.example.cache.CacheManager.getCacheKey(songPath)
        val noneCacheFile = File(artDir, "art_none_$cacheKey.bin")
        if (noneCacheFile.exists()) {
            return@withContext null
        }

        val bytes = if (songPath.startsWith("content://")) {
            try {
                AdminMediaHelper.extractAudioMetadata(context, Uri.parse(songPath)).embeddedPicture
            } catch (e: Exception) {
                null
            }
        } else {
            val file = File(songPath)
            if (file.exists()) {
                EmbeddedArtworkExtractor.extractArtwork(file)
            } else {
                null
            }
        }
        if (bytes != null && bytes.isNotEmpty()) {
            try {
                com.example.cache.CacheManager.putCachedArtwork(context, songPath, bytes)
                if (noneCacheFile.exists()) noneCacheFile.delete()
            } catch (e: Exception) {
                // ignore cache write failures
            }
            bytes
        } else {
            try {
                noneCacheFile.createNewFile()
            } catch (e: Exception) {
                // ignore
            }
            null
        }
    }

    // Full Lyrics System (Hybrid Flow)
    private val lyricsResolver by lazy {
        HybridLyricsResolver(
            getOverrideByPath = { path -> musicDao.getSongOverrideByPath(path) },
            getCachedLyrics = { path -> musicDao.getCachedLyrics(path) },
            cacheLyrics = { entity -> musicDao.cacheLyrics(entity) },
            deleteCachedLyrics = { path -> musicDao.deleteCachedLyrics(path) },
            readFileText = { path -> readLrcFromFilePath(path) },
            findLocalLyricsFile = { path -> findLocalLyricsFile(path) },
            extractEmbeddedLyrics = { path -> extractEmbeddedLyrics(path) },
            fetchUrlText = { url -> SupabaseApiClient.sharedInstance.fetchUrlText(url) }
        )
    }

    fun isLrcFormat(text: String): Boolean {
        return LrcParser.parse(text).isSynced
    }

    suspend fun resolveLyrics(song: Song): LyricsLookupResult = withContext(Dispatchers.IO) {
        lyricsResolver.resolveLyrics(song)
    }

    suspend fun hasExistingLyrics(song: Song): Boolean = withContext(Dispatchers.IO) {
        lyricsResolver.hasExistingLyrics(song)
    }

    suspend fun saveGeneratedLyrics(song: Song, lyricsText: String, isSynced: Boolean): Boolean = withContext(Dispatchers.IO) {
        lyricsResolver.saveGeneratedLyrics(song, lyricsText, isSynced)
    }

    suspend fun getLyrics(song: Song): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        when (val result = lyricsResolver.resolveLyrics(song)) {
            is LyricsLookupResult.Found -> Pair(result.rawText, result.parseResult.isSynced)
            is LyricsLookupResult.NotFound -> {
                val msg = if (song.isOnline) {
                    "Lyrics unavailable for this online track."
                } else {
                    "Lyrics unavailable for this track."
                }
                Pair(msg, false)
            }
        }
    }

    private fun readLrcFromFilePath(filePath: String): String? {
        val file = File(filePath)
        return if (file.exists() && file.canRead()) {
            try {
                readTextWithEncoding(file.readBytes())
            } catch (e: Exception) {
                null
            }
        } else null
    }

    private fun extractEmbeddedLyrics(songPath: String): String? {
        val file = File(songPath)
        if (!file.exists() || !file.canRead() || file.length() < 10) return null
        val retriever = MediaMetadataRetriever()
        val retrieverLyrics = try {
            retriever.setDataSource(songPath)
            // METADATA_KEY_LYRICS is key 1000 in Android MediaMetadataRetriever
            val lyrics = retriever.extractMetadata(1000)
            if (!lyrics.isNullOrBlank()) lyrics else null
        } catch (e: Throwable) {
            null
        } finally {
            try {
                retriever.release()
            } catch (e: Throwable) {}
        }
        if (!retrieverLyrics.isNullOrBlank()) {
            return retrieverLyrics
        }
        return EmbeddedArtworkExtractor.extractEmbeddedLyrics(file)
    }

    private fun readTextWithEncoding(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            // UTF-16 LE BOM: FF FE
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            // UTF-16 BE BOM: FE FF
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }
        if (bytes.size >= 3) {
            // UTF-8 BOM: EF BB BF
            if (bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
                return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            }
        }
        return String(bytes, Charsets.UTF_8)
    }

    private fun findLocalLyricsFile(songPath: String): Pair<String, Boolean>? {
        val file = File(songPath)
        val parent = file.parentFile ?: return null
        val baseName = file.nameWithoutExtension

        // --- Method A: Direct File API ---
        if (parent.exists() && parent.isDirectory) {
            val files = parent.listFiles()
            if (files != null) {
                // Find .lrc file first (case-insensitive name match)
                val lrcFile = files.find { f ->
                    f.isFile && f.name.equals("$baseName.lrc", ignoreCase = true)
                }
                if (lrcFile != null && lrcFile.canRead()) {
                    try {
                        val bytes = lrcFile.readBytes()
                        val text = readTextWithEncoding(bytes)
                        if (text.isNotBlank()) {
                            return Pair(text, true)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error reading direct LRC file: ${e.message}", e)
                    }
                }

                // Find .txt file next
                val txtFile = files.find { f ->
                    f.isFile && f.name.equals("$baseName.txt", ignoreCase = true)
                }
                if (txtFile != null && txtFile.canRead()) {
                    try {
                        val bytes = txtFile.readBytes()
                        val text = readTextWithEncoding(bytes)
                        if (text.isNotBlank()) {
                            return Pair(text, false)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error reading direct TXT file: ${e.message}", e)
                    }
                }
            }
        }

        // --- Method B: Storage Access Framework (SAF) Fallback ---
        // If direct file access is restricted by Scoped Storage, try SAF
        try {
            val treeUri = StorageHelper.getSavedSafTreeUri(context)
            if (treeUri != null) {
                val parentDocId = getDocumentIdFromPath(parent.absolutePath)
                if (parentDocId != null) {
                    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                    val projection = arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME
                    )
                    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                        val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        
                        var matchedLrcId: String? = null
                        var matchedTxtId: String? = null
                        
                        if (idCol != -1 && nameCol != -1) {
                            while (cursor.moveToNext()) {
                                val docId = cursor.getString(idCol)
                                val displayName = cursor.getString(nameCol) ?: continue
                                
                                if (displayName.equals("$baseName.lrc", ignoreCase = true)) {
                                    matchedLrcId = docId
                                    break // LRC takes priority
                                } else if (displayName.equals("$baseName.txt", ignoreCase = true)) {
                                    matchedTxtId = docId
                                }
                            }
                        }
                        
                        if (matchedLrcId != null) {
                            val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, matchedLrcId)
                            val text = readTextFromUri(context, fileUri)
                            if (!text.isNullOrBlank()) {
                                return Pair(text, true)
                            }
                        }
                        if (matchedTxtId != null) {
                            val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, matchedTxtId)
                            val text = readTextFromUri(context, fileUri)
                            if (!text.isNullOrBlank()) {
                                return Pair(text, false)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error finding lyrics via SAF: ${e.message}", e)
        }

        return null
    }

    private fun readTextFromUri(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                val bytes = inputStream.readBytes()
                readTextWithEncoding(bytes)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error reading text from URI $uri: ${e.message}", e)
            null
        }
    }

    private fun getDocumentIdFromPath(absolutePath: String): String? {
        return when {
            absolutePath.startsWith("/storage/emulated/0/") -> {
                "primary:" + absolutePath.substring("/storage/emulated/0/".length)
            }
            absolutePath.startsWith("/sdcard/") -> {
                "primary:" + absolutePath.substring("/sdcard/".length)
            }
            else -> {
                val storagePrefix = "/storage/"
                if (absolutePath.startsWith(storagePrefix)) {
                    val subPath = absolutePath.substring(storagePrefix.length)
                    val firstSlash = subPath.indexOf('/')
                    if (firstSlash != -1) {
                        val volumeId = subPath.substring(0, firstSlash)
                        val relativePath = subPath.substring(firstSlash + 1)
                        "$volumeId:$relativePath"
                    } else {
                        null
                    }
                } else {
                    null
                }
            }
        }
    }

    suspend fun updateSongMetadata(
        songPath: String,
        title: String,
        artist: String,
        album: String,
        genre: String,
        year: Int,
        newCoverBytes: ByteArray? = null,
        resetCover: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = File(songPath)
            val size = file.length()
            var duration = 0L
            val retriever = MediaMetadataRetriever()
            try {
                if (file.exists()) {
                    retriever.setDataSource(songPath)
                    val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    duration = durStr?.toLongOrNull() ?: 0L
                }
            } catch (e: Exception) {
                // ignore
            } finally {
                try { retriever.release() } catch (e: Exception) {}
            }

            val uniqueId = "$songPath|$size|$duration"
            val existingOverride = musicDao.getSongOverride(uniqueId)

            var customCoverPath = existingOverride?.customCoverPath

            if (resetCover) {
                if (customCoverPath != null) {
                    val customCoverFile = File(customCoverPath)
                    if (customCoverFile.exists()) {
                        customCoverFile.delete()
                    }
                }
                customCoverPath = null

                val artDir = com.example.cache.CacheManager.getArtworkCacheDir(context)
                val cacheKey = songPath.hashCode().toString()
                val cacheFile = File(artDir, "art_$cacheKey.bin")
                val noneCacheFile = File(artDir, "art_none_$cacheKey.bin")
                if (cacheFile.exists()) {
                    cacheFile.delete()
                }
                if (noneCacheFile.exists()) {
                    noneCacheFile.delete()
                }
            } else if (newCoverBytes != null) {
                val coversDir = File(context.filesDir, "custom_covers").apply { mkdirs() }
                val fileName = "cover_${uniqueId.hashCode()}.jpg"
                val customCoverFile = File(coversDir, fileName)
                customCoverFile.writeBytes(newCoverBytes)
                customCoverPath = customCoverFile.absolutePath

                com.example.cache.CacheManager.putCachedArtwork(context, songPath, newCoverBytes)
            }

            val updatedOverride = SongOverrideEntity(
                uniqueId = uniqueId,
                filePath = songPath,
                fileSize = size,
                duration = duration,
                title = title,
                artist = artist,
                album = album,
                genre = genre,
                year = year,
                customCoverPath = customCoverPath,
                customLrcPath = existingOverride?.customLrcPath,
                isHidden = existingOverride?.isHidden ?: false
            )

            musicDao.insertSongOverride(updatedOverride)
            if (customCoverPath != null) {
                customCoverOverrides[songPath] = customCoverPath
            } else {
                customCoverOverrides.remove(songPath)
            }
            true
        } catch (e: Exception) {
            Log.e("MusicRepository", "Error updating local metadata override: ${e.message}", e)
            false
        }
    }

    suspend fun updateSongLrcPath(songPath: String, customLrcPath: String?): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = File(songPath)
            val size = if (file.exists()) file.length() else 0L
            var duration = 0L
            val retriever = MediaMetadataRetriever()
            try {
                if (file.exists()) {
                    retriever.setDataSource(songPath)
                    val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    duration = durStr?.toLongOrNull() ?: 0L
                }
            } catch (e: Exception) {
                // ignore
            } finally {
                try { retriever.release() } catch (e: Exception) {}
            }

            val uniqueId = "$songPath|$size|$duration"
            val existingOverride = musicDao.getSongOverride(uniqueId)
                ?: musicDao.getSongOverrideByPath(songPath)

            val updatedOverride = SongOverrideEntity(
                uniqueId = existingOverride?.uniqueId ?: uniqueId,
                filePath = songPath,
                fileSize = size,
                duration = duration,
                title = existingOverride?.title,
                artist = existingOverride?.artist,
                album = existingOverride?.album,
                genre = existingOverride?.genre,
                year = existingOverride?.year,
                customCoverPath = existingOverride?.customCoverPath,
                customLrcPath = customLrcPath,
                isHidden = existingOverride?.isHidden ?: false
            )

            musicDao.insertSongOverride(updatedOverride)
            musicDao.deleteCachedLyrics(songPath)
            true
        } catch (e: Exception) {
            Log.e("MusicRepository", "Error updating local LRC path: ${e.message}", e)
            false
        }
    }

    suspend fun hideSong(songPath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = File(songPath)
            val size = file.length()
            var duration = 0L
            val retriever = MediaMetadataRetriever()
            try {
                if (file.exists()) {
                    retriever.setDataSource(songPath)
                    val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    duration = durStr?.toLongOrNull() ?: 0L
                }
            } catch (e: Exception) {
                // ignore
            } finally {
                try { retriever.release() } catch (e: Exception) {}
            }

            val uniqueId = "$songPath|$size|$duration"
            val existingOverride = musicDao.getSongOverride(uniqueId)

            val updatedOverride = SongOverrideEntity(
                uniqueId = uniqueId,
                filePath = songPath,
                fileSize = size,
                duration = duration,
                title = existingOverride?.title,
                artist = existingOverride?.artist,
                album = existingOverride?.album,
                genre = existingOverride?.genre,
                year = existingOverride?.year,
                customCoverPath = existingOverride?.customCoverPath,
                isHidden = true
            )
            musicDao.insertSongOverride(updatedOverride)
            true
        } catch (e: Exception) {
            Log.e("MusicRepository", "Error hiding song: ${e.message}", e)
            false
        }
    }

    suspend fun restoreSong(songPath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = File(songPath)
            val size = file.length()
            var duration = 0L
            val retriever = MediaMetadataRetriever()
            try {
                if (file.exists()) {
                    retriever.setDataSource(songPath)
                    val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    duration = durStr?.toLongOrNull() ?: 0L
                }
            } catch (e: Exception) {
                // ignore
            } finally {
                try { retriever.release() } catch (e: Exception) {}
            }

            val uniqueId = "$songPath|$size|$duration"
            val existingOverride = musicDao.getSongOverride(uniqueId)
            if (existingOverride != null) {
                val updatedOverride = existingOverride.copy(isHidden = false)
                musicDao.insertSongOverride(updatedOverride)
            }
            true
        } catch (e: Exception) {
            Log.e("MusicRepository", "Error restoring song: ${e.message}", e)
            false
        }
    }

    suspend fun deleteSongFile(songPath: String): Boolean = withContext(Dispatchers.IO) {
        hideSong(songPath)
    }

    suspend fun clearLyricsCache(songPath: String) = withContext(Dispatchers.IO) {
        lyricsResolver.clearCache(songPath)
    }

    suspend fun clearLyricsCache(song: Song) = withContext(Dispatchers.IO) {
        lyricsResolver.clearCache(song.path, song.id)
    }

    fun triggerLocalRefresh() {
        _refreshTrigger.update { it + 1 }
    }

    suspend fun scanDirectoryUri(treeUri: android.net.Uri): Int = withContext(Dispatchers.IO) {
        try {
            val rootDoc = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext 0
            val docList = mutableListOf<androidx.documentfile.provider.DocumentFile>()
            collectAudioDocsRecursively(rootDoc, docList, maxDepth = 5)

            var addedCount = 0
            for (doc in docList) {
                try {
                    val meta = AdminMediaHelper.extractAudioMetadata(context, doc.uri)
                    val fileName = AdminMediaHelper.getFileName(context, doc.uri)
                    val baseTitle = if (meta.title.isNotBlank()) meta.title else fileName.substringBeforeLast(".")
                    val artist = if (meta.artist.isNotBlank()) meta.artist else "Unknown Artist"
                    val album = if (meta.album.isNotBlank()) meta.album else "Local Storage"
                    val genre = if (meta.genre.isNotBlank()) meta.genre else "Local"
                    val duration = if (meta.durationMs > 0) meta.durationMs else 180000L

                    val song = Song(
                        path = doc.uri.toString(),
                        title = baseTitle,
                        artist = artist,
                        duration = duration,
                        album = album,
                        genre = genre,
                        sourceType = SongSourceType.LOCAL,
                        id = doc.uri.toString()
                    )
                    val canonical = LocalSongDeduplicator.canonicalizePath(song.path)
                    if (customScannedFolderSongs.none { LocalSongDeduplicator.canonicalizePath(it.path) == canonical }) {
                        customScannedFolderSongs.add(song)
                        addedCount++
                    }
                } catch (e: Exception) {
                    Log.w("MusicRepository", "Failed to parse local audio document: ${e.message}")
                }
            }
            if (addedCount > 0) {
                triggerLocalRefresh()
            }
            addedCount
        } catch (e: Exception) {
            Log.e("MusicRepository", "Error scanning directory URI: ${e.message}", e)
            0
        }
    }

    private fun collectAudioDocsRecursively(
        doc: androidx.documentfile.provider.DocumentFile,
        collector: MutableList<androidx.documentfile.provider.DocumentFile>,
        maxDepth: Int,
        currentDepth: Int = 0
    ) {
        if (currentDepth > maxDepth) return
        if (doc.isDirectory) {
            val children = doc.listFiles()
            for (child in children) {
                if (child.isDirectory) {
                    collectAudioDocsRecursively(child, collector, maxDepth, currentDepth + 1)
                } else if (child.isFile) {
                    val name = child.name ?: ""
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (SUPPORTED_AUDIO_EXTENSIONS.contains(ext)) {
                        collector.add(child)
                    }
                }
            }
        }
    }
}
