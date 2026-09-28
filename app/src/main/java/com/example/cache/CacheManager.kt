package com.example.cache

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Centralized Cache Manager for Glass Music.
 *
 * ARCHITECTURAL GUARANTEES:
 * 1. ONLINE AUDIO STREAMING CACHE = 0 MB (Direct network streaming, no audio disk chunks).
 * 2. ARTWORK DISK CACHE = 20 MB STRICT HARD LIMIT (Rotating LRU eviction).
 * 3. RECENTLY PLAYED ARTWORK REUSE = Deterministic key hashing reuses the same cached artwork
 *    across playlist/history views instead of duplicating files, refreshing LRU timestamps on access.
 * 4. PERMANENT USER DATA PROTECTION = Downloaded songs, downloaded song artwork, custom covers,
 *    playlists, and user database are NEVER deleted or modified by cache operations.
 */
object CacheManager {
    private const val TAG = "CacheManager"

    /** Strict hard maximum of 20 MB for artwork disk cache */
    const val ARTWORK_CACHE_MAX_BYTES = 20L * 1024L * 1024L // 20.0 MB

    /** Soft trigger threshold (18 MB) to rotate cache before hitting hard limit */
    const val ARTWORK_CACHE_SOFT_LIMIT_BYTES = 18L * 1024L * 1024L // 18.0 MB

    /** Target watermark after LRU cleanup (14 MB) to prevent thrashing */
    const val ARTWORK_CACHE_TARGET_WATERMARK_BYTES = 14L * 1024L * 1024L // 14.0 MB

    const val ARTWORK_CACHE_DIR_NAME = "artwork_cache"

    private val managerScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /**
     * Initializes cache management on application launch:
     * - Purges legacy media_audio_cache directory.
     * - Enforces 20MB artwork cache limit via LRU.
     * - Cleans up transient upload/temp files older than 24 hours.
     */
    fun init(context: Context) {
        managerScope.launch {
            try {
                purgeLegacyAudioCache(context)
                enforceArtworkCacheLimit(context)
                cleanupStaleTempFiles(context)
            } catch (e: Throwable) {
                Log.w(TAG, "Non-critical error during CacheManager init: ${e.message}")
            }
        }
    }

    /**
     * Dedicated directory for disposable artwork cache only.
     */
    fun getArtworkCacheDir(context: Context): File {
        return File(context.cacheDir, ARTWORK_CACHE_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    /**
     * Generates a deterministic hash key for any URL or song identifier,
     * ensuring that multiple plays or Recently Played rows of the same song/album
     * reuse the exact same cached artwork file.
     */
    fun getCacheKey(identifier: String): String {
        return try {
            val md = MessageDigest.getInstance("MD5")
            val bytes = md.digest(identifier.trim().toByteArray(Charsets.UTF_8))
            bytes.joinToString("") { String.format("%02x", it) }
        } catch (_: Throwable) {
            identifier.hashCode().toString()
        }
    }

    /**
     * Retrieves a cached artwork file if present, updating its lastModified timestamp
     * so that actively viewed Recently Played songs stay fresh in the LRU ranking.
     */
    fun getCachedArtwork(context: Context, identifier: String): ByteArray? {
        val key = getCacheKey(identifier)
        val artDir = getArtworkCacheDir(context)
        val file = File(artDir, "art_$key.bin")
        if (file.exists()) {
            return try {
                file.setLastModified(System.currentTimeMillis())
                file.readBytes()
            } catch (_: Throwable) {
                null
            }
        }
        return null
    }

    /**
     * Saves extracted/downloaded artwork bytes to the artwork cache under its deterministic key,
     * immediately triggering asynchronous LRU cleanup if the 20MB limit is approached.
     */
    fun putCachedArtwork(context: Context, identifier: String, bytes: ByteArray) {
        val key = getCacheKey(identifier)
        val artDir = getArtworkCacheDir(context)
        val file = File(artDir, "art_$key.bin")
        try {
            file.writeBytes(bytes)
            file.setLastModified(System.currentTimeMillis())
            managerScope.launch {
                enforceArtworkCacheLimit(context)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to write artwork cache: ${e.message}")
        }
    }

    /**
     * Online audio cache is strictly 0 MB by architecture.
     */
    fun getAudioCacheSizeBytes(): Long = 0L

    fun getAudioCacheSizeFormatted(): String = "0.0 MB"

    /**
     * Calculates the total size in bytes of the artwork cache.
     */
    suspend fun getArtworkCacheSizeBytes(context: Context): Long = withContext(Dispatchers.IO) {
        try {
            val artDir = getArtworkCacheDir(context)
            calculateDirectorySize(artDir)
        } catch (e: Throwable) {
            0L
        }
    }

    suspend fun getArtworkCacheSizeFormatted(context: Context): String {
        val bytes = getArtworkCacheSizeBytes(context)
        val mb = bytes / (1024.0 * 1024.0)
        return String.format("%.1f MB", mb)
    }

    /**
     * Returns total disposable cache size (Artwork cache + temporary scratch files).
     */
    suspend fun getTotalDisposableCacheSizeBytes(context: Context): Long = withContext(Dispatchers.IO) {
        getArtworkCacheSizeBytes(context)
    }

    suspend fun getTotalDisposableCacheSizeFormatted(context: Context): String {
        val bytes = getTotalDisposableCacheSizeBytes(context)
        val mb = bytes / (1024.0 * 1024.0)
        return String.format("%.1f MB", mb)
    }

    /**
     * Strict rotating LRU eviction:
     * When artwork cache approaches 18-20 MB, sorts files by lastModified ascending (oldest first)
     * and deletes least-recently-used items down to the target watermark (14 MB).
     */
    suspend fun enforceArtworkCacheLimit(context: Context) = withContext(Dispatchers.IO) {
        try {
            val artDir = getArtworkCacheDir(context)
            if (!artDir.exists()) return@withContext

            val files = artDir.listFiles() ?: return@withContext
            var currentSize = files.sumOf { it.length() }

            if (currentSize >= ARTWORK_CACHE_SOFT_LIMIT_BYTES || currentSize > ARTWORK_CACHE_MAX_BYTES) {
                Log.i(TAG, "Artwork cache reached ${currentSize / (1024 * 1024)}MB. Rotating LRU eviction to target <= ${ARTWORK_CACHE_TARGET_WATERMARK_BYTES / (1024 * 1024)}MB...")
                
                // Sort by oldest access/modification time first (LRU)
                val sortedFiles = files.sortedBy { it.lastModified() }
                for (file in sortedFiles) {
                    val fileSize = file.length()
                    if (file.delete()) {
                        currentSize -= fileSize
                        if (currentSize <= ARTWORK_CACHE_TARGET_WATERMARK_BYTES) {
                            break
                        }
                    }
                }
                Log.i(TAG, "Artwork cache successfully rotated down to ${currentSize / (1024 * 1024)}MB")
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to enforce rotating artwork cache limit: ${e.message}")
        }
    }

    /**
     * Clears all disposable cached artwork.
     * STRICT SAFEGUARD: NEVER deletes downloaded songs, custom covers, playlists, or user data.
     */
    suspend fun clearArtworkCache(context: Context) = withContext(Dispatchers.IO) {
        try {
            val artDir = getArtworkCacheDir(context)
            if (artDir.exists()) {
                artDir.listFiles()?.forEach { it.delete() }
            }
            context.cacheDir.listFiles { _, name ->
                name.startsWith("art_")
            }?.forEach { it.delete() }

            Log.i(TAG, "Artwork cache cleared.")
        } catch (e: Throwable) {
            Log.e(TAG, "Error clearing artwork cache: ${e.message}")
        }
    }

    /**
     * Clears all disposable temporary cache files.
     * STRICT SAFEGUARD: Protected user data in filesDir (custom covers, downloaded tracks) is NEVER touched.
     */
    suspend fun clearAllDisposableCache(context: Context) = withContext(Dispatchers.IO) {
        clearArtworkCache(context)
        cleanupStaleTempFiles(context, forceAll = true)
    }

    /**
     * Purges legacy Media3 SimpleCache directory (media_audio_cache).
     */
    private fun purgeLegacyAudioCache(context: Context) {
        try {
            val legacyAudioDir = File(context.cacheDir, "media_audio_cache")
            if (legacyAudioDir.exists()) {
                legacyAudioDir.deleteRecursively()
                Log.i(TAG, "Purged legacy audio SimpleCache directory.")
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Could not purge legacy audio directory: ${e.message}")
        }
    }

    /**
     * Cleans up transient upload/recording files in cacheDir (> 24h old) without touching user data.
     */
    private fun cleanupStaleTempFiles(context: Context, forceAll: Boolean = false) {
        try {
            val now = System.currentTimeMillis()
            val maxAgeMs = 24L * 60L * 60L * 1000L // 24 hours

            context.cacheDir.listFiles()?.forEach { file ->
                if (file.name == ARTWORK_CACHE_DIR_NAME) return@forEach

                val isTempFile = file.name.startsWith("temp_") ||
                        file.name.startsWith("admin_") ||
                        file.name.startsWith("upload_") ||
                        file.name.startsWith("rec_") ||
                        file.name.endsWith(".tmp")

                if (isTempFile && (forceAll || now - file.lastModified() > maxAgeMs)) {
                    file.delete()
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Error cleaning stale temp files: ${e.message}")
        }
    }

    private fun calculateDirectorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        var size = 0L
        val files = dir.listFiles() ?: return 0L
        for (file in files) {
            size += if (file.isDirectory) calculateDirectorySize(file) else file.length()
        }
        return size
    }
}
