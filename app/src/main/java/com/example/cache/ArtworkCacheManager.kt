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
 * Dedicated Artwork Cache Manager for Glass Music.
 *
 * SPECIFICATION & RESPONSIBILITIES:
 * - getArtwork(context, identifier)
 * - putArtwork(context, identifier, bytes)
 * - hasArtwork(context, identifier)
 * - removeArtwork(context, identifier)
 * - clearArtworkCache(context)
 * - getArtworkCacheSize(context)
 * - enforceMaxSize(context)
 * - getCacheEntryCount(context)
 *
 * HARD LIMIT: 20 MB (20 * 1024 * 1024 bytes) with rotating LRU eviction.
 * SAFEGUARD: NEVER touches downloaded songs, custom covers, playlists, or user data.
 */
object ArtworkCacheManager {
    private const val TAG = "ArtworkCacheManager"

    /** Hard limit of 20 MB */
    const val MAX_ARTWORK_CACHE_SIZE: Long = 20L * 1024L * 1024L // 20.0 MB (20,971,520 bytes)

    /** Rotating trigger threshold (18 MB) */
    const val SOFT_LIMIT_BYTES: Long = 18L * 1024L * 1024L // 18.0 MB

    /** Rotating target watermark (14 MB) */
    const val TARGET_WATERMARK_BYTES: Long = 14L * 1024L * 1024L // 14.0 MB

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun getCacheDir(context: Context): File {
        return File(context.cacheDir, "artwork_cache").apply {
            if (!exists()) mkdirs()
        }
    }

    /**
     * Deterministic hashing (MD5/SHA-256) ensures duplicate URLs or song covers
     * reuse the exact same cached artwork file.
     */
    fun computeCacheKey(identifier: String): String {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            val hash = md.digest(identifier.trim().toByteArray(Charsets.UTF_8))
            hash.joinToString("") { String.format("%02x", it) }
        } catch (_: Throwable) {
            identifier.hashCode().toString()
        }
    }

    /**
     * Retrieves cached artwork bytes and touches lastModified for LRU freshness.
     */
    fun getArtwork(context: Context, identifier: String): ByteArray? {
        val key = computeCacheKey(identifier)
        val file = File(getCacheDir(context), "art_$key.bin")
        if (file.exists() && file.length() > 0) {
            try {
                file.setLastModified(System.currentTimeMillis())
                return file.readBytes()
            } catch (e: Throwable) {
                Log.w(TAG, "Failed reading artwork cache: ${e.message}")
            }
        }
        return null
    }

    /**
     * Saves artwork bytes and triggers rotating LRU eviction if approaching 20 MB.
     */
    fun putArtwork(context: Context, identifier: String, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val key = computeCacheKey(identifier)
        val file = File(getCacheDir(context), "art_$key.bin")
        try {
            file.writeBytes(bytes)
            file.setLastModified(System.currentTimeMillis())
            scope.launch {
                enforceMaxSize(context)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed writing artwork cache: ${e.message}")
        }
    }

    /**
     * Checks if artwork exists in the cache.
     */
    fun hasArtwork(context: Context, identifier: String): Boolean {
        val key = computeCacheKey(identifier)
        val file = File(getCacheDir(context), "art_$key.bin")
        return file.exists() && file.length() > 0
    }

    /**
     * Removes an artwork entry from cache.
     */
    fun removeArtwork(context: Context, identifier: String): Boolean {
        val key = computeCacheKey(identifier)
        val file = File(getCacheDir(context), "art_$key.bin")
        return file.exists() && file.delete()
    }

    /**
     * Clears all disposable artwork cache.
     * STRICT SAFEGUARD: User downloads and custom covers are NEVER deleted.
     */
    suspend fun clearArtworkCache(context: Context) = withContext(Dispatchers.IO) {
        try {
            val dir = getCacheDir(context)
            dir.listFiles()?.forEach { it.delete() }
            Log.i(TAG, "Artwork cache cleared.")
        } catch (e: Throwable) {
            Log.e(TAG, "Error clearing artwork cache: ${e.message}")
        }
    }

    /**
     * Returns the total artwork cache size in bytes.
     */
    fun getArtworkCacheSize(context: Context): Long {
        val dir = getCacheDir(context)
        if (!dir.exists()) return 0L
        return dir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    /**
     * Returns total number of cached artwork entries.
     */
    fun getCacheEntryCount(context: Context): Int {
        val dir = getCacheDir(context)
        if (!dir.exists()) return 0
        return dir.listFiles { file -> file.isFile && file.name.startsWith("art_") }?.size ?: 0
    }

    /**
     * Enforces the 20 MB maximum limit with rotating LRU eviction.
     */
    suspend fun enforceMaxSize(context: Context) = withContext(Dispatchers.IO) {
        try {
            val dir = getCacheDir(context)
            if (!dir.exists()) return@withContext

            val files = dir.listFiles() ?: return@withContext
            var currentSize = files.sumOf { it.length() }

            if (currentSize >= SOFT_LIMIT_BYTES || currentSize > MAX_ARTWORK_CACHE_SIZE) {
                Log.i(TAG, "Artwork cache (${currentSize / (1024 * 1024)}MB) reached rotating threshold. Trimming LRU...")
                val sorted = files.sortedBy { it.lastModified() }
                for (f in sorted) {
                    val len = f.length()
                    if (f.delete()) {
                        currentSize -= len
                        if (currentSize <= TARGET_WATERMARK_BYTES) break
                    }
                }
                Log.i(TAG, "Artwork cache rotated down to ${currentSize / (1024 * 1024)}MB")
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to enforce artwork cache max size: ${e.message}")
        }
    }
}
