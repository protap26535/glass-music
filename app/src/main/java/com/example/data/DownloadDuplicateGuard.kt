package com.example.data

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Provides stable, collision-safe song download identities, atomic deterministic file
 * resolution, persistent key-to-file tracking, and canonical deduplication of local songs.
 */
object DownloadIdentity {
    private val UNSAFE_FILENAME_CHARS = Regex("[\\\\/:*?\"<>|]")
    private val LEGACY_COUNTER_SUFFIX = Regex("""\s*\(\d+\)$""")
    private val UNKNOWN_ARTISTS = setOf("", "unknown", "unknown artist", "<unknown>")

    fun buildDownloadKey(song: Song): String {
        val rawId = song.id.trim()
        val isRemoteId = rawId.isNotBlank() &&
            rawId != song.path.trim() &&
            !rawId.startsWith("/") &&
            !rawId.startsWith("content://", ignoreCase = true) &&
            !rawId.startsWith("file://", ignoreCase = true)
        if (isRemoteId) {
            return "id:$rawId"
        }

        val audioUrl = song.audioUrl?.trim()
        if (!audioUrl.isNullOrBlank()) {
            return "url:${normalizeUrlKey(audioUrl)}"
        }

        val path = song.path.trim()
        if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
            return "url:${normalizeUrlKey(path)}"
        }

        val normTitle = song.title.trim().lowercase()
        val normArtist = song.artist.trim().lowercase()
        return "meta:$normTitle|$normArtist|${song.duration}"
    }

    fun normalizeUrlKey(rawUrl: String): String {
        return rawUrl.trim().substringBefore('#')
    }

    fun sanitizeFileNamePart(raw: String): String {
        return raw.replace(UNSAFE_FILENAME_CHARS, "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
    }

    fun buildBaseFileName(song: Song): String {
        val sanitizedTitle = sanitizeFileNamePart(song.title)
        val sanitizedArtist = sanitizeFileNamePart(song.artist)
        return when {
            sanitizedTitle.isBlank() -> "song_${shortKeyHash(buildDownloadKey(song))}"
            sanitizedArtist.isBlank() || sanitizedArtist.equals("Unknown Artist", ignoreCase = true) -> sanitizedTitle
            else -> "$sanitizedTitle - $sanitizedArtist"
        }
    }

    fun shortKeyHash(key: String): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
            digest.take(4).joinToString("") { "%02x".format(it) }
        } catch (_: Throwable) {
            key.hashCode().toUInt().toString(16)
        }
    }

    fun matchesSongMetadata(local: Song, target: Song): Boolean {
        val localTitle = local.title.trim()
        val targetTitle = target.title.trim()
        if (!localTitle.equals(targetTitle, ignoreCase = true)) return false

        val localArtist = local.artist.trim().lowercase()
        val targetArtist = target.artist.trim().lowercase()
        val artistMatches = when {
            targetArtist in UNKNOWN_ARTISTS && localArtist in UNKNOWN_ARTISTS -> true
            targetArtist in UNKNOWN_ARTISTS || localArtist in UNKNOWN_ARTISTS -> false
            else -> localArtist == targetArtist
        }
        if (!artistMatches) return false

        if (local.duration > 0 && target.duration > 0) {
            if (abs(local.duration - target.duration) > 3000L) return false
        }
        return true
    }

    internal fun stripLegacyCounterSuffix(nameWithoutExt: String): String {
        return nameWithoutExt.trim().replace(LEGACY_COUNTER_SUFFIX, "").trim()
    }
}

interface DownloadRegistryBacking {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
    fun allEntries(): Map<String, String>
}

class SharedPrefsDownloadRegistryBacking(context: Context) : DownloadRegistryBacking {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("downloaded_songs_registry", Context.MODE_PRIVATE)

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    override fun allEntries(): Map<String, String> {
        return prefs.all.mapNotNull { (k, v) ->
            val str = v as? String ?: return@mapNotNull null
            k to str
        }.toMap()
    }
}

class DownloadRegistryStore(
    private val backing: DownloadRegistryBacking
) {
    private val lock = Any()

    fun hasKeyRegistered(downloadKey: String): Boolean = synchronized(lock) {
        backing.getString(keyPref(downloadKey)) != null
    }

    fun getExistingFileForKey(downloadKey: String): File? = synchronized(lock) {
        val storedPath = backing.getString(keyPref(downloadKey)) ?: return null
        val file = File(storedPath)
        if (file.exists() && file.isFile && file.length() > 0L) {
            return file
        }
        // Prune stale pointer if the user deleted the file externally
        backing.remove(keyPref(downloadKey))
        backing.remove(pathPref(LocalSongDeduplicator.canonicalizePath(storedPath)))
        null
    }

    fun findKeyForPath(localPath: String): String? = synchronized(lock) {
        val canonical = LocalSongDeduplicator.canonicalizePath(localPath)
        return backing.getString(pathPref(canonical)) ?: backing.getString(pathPref(localPath))
    }

    fun getAllRegisteredPaths(): Set<String> = synchronized(lock) {
        backing.allEntries()
            .filterKeys { it.startsWith(PREFIX_KEY) }
            .values
            .map { LocalSongDeduplicator.canonicalizePath(it) }
            .toSet()
    }

    fun registerCompletedDownload(downloadKey: String, localPath: String) = synchronized(lock) {
        val canonical = LocalSongDeduplicator.canonicalizePath(localPath)
        backing.putString(keyPref(downloadKey), canonical)
        backing.putString(pathPref(canonical), downloadKey)
    }

    fun resolveTargetFile(musicDir: File, song: Song, downloadKey: String, ext: String): File = synchronized(lock) {
        getExistingFileForKey(downloadKey)?.let { return it }

        val baseName = DownloadIdentity.buildBaseFileName(song)
        val primaryCandidate = File(musicDir, "$baseName.$ext")
        if (!primaryCandidate.exists() || primaryCandidate.length() == 0L) {
            return primaryCandidate
        }

        val ownerKey = findKeyForPath(primaryCandidate.absolutePath)
        if (ownerKey == downloadKey) {
            return primaryCandidate
        }

        // If another distinct song owns "$baseName.$ext" (e.g. identical title+artist for different ID),
        // disambiguate deterministically by the song's unique key hash rather than creating (1), (2) copies.
        val hashSuffix = DownloadIdentity.shortKeyHash(downloadKey)
        val deterministicCandidate = File(musicDir, "${baseName}_$hashSuffix.$ext")
        if (!deterministicCandidate.exists() || deterministicCandidate.length() == 0L ||
            findKeyForPath(deterministicCandidate.absolutePath) == downloadKey
        ) {
            return deterministicCandidate
        }
        deterministicCandidate
    }

    companion object {
        private const val PREFIX_KEY = "k:"
        private const val PREFIX_PATH = "p:"

        private fun keyPref(downloadKey: String): String = "$PREFIX_KEY$downloadKey"
        private fun pathPref(canonicalPath: String): String = "$PREFIX_PATH$canonicalPath"
    }
}

object LocalSongDeduplicator {
    private data class ContentMirrorKey(
        val baseNameWithoutCounter: String,
        val extension: String,
        val fileSize: Long
    )

    fun canonicalizePath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("content://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        return try {
            val canonical = File(trimmed).canonicalPath
            if (canonical.startsWith("/sdcard/")) {
                "/storage/emulated/0/" + canonical.removePrefix("/sdcard/")
            } else {
                canonical
            }
        } catch (_: Throwable) {
            if (trimmed.startsWith("/sdcard/")) {
                "/storage/emulated/0/" + trimmed.removePrefix("/sdcard/")
            } else {
                trimmed
            }
        }
    }

    internal fun isAppDownloadPath(path: String): Boolean {
        val normalized = path.replace('\\', '/').lowercase()
        return normalized.contains("/files/music/") ||
            normalized.contains("/music/glassmusic/") ||
            normalized.contains("/app_music/")
    }

    fun deduplicate(
        songs: List<Song>,
        fileSizeProvider: (String) -> Long = { path ->
            if (path.startsWith("content://")) 0L else File(path).let { if (it.exists()) it.length() else 0L }
        },
        registeredDownloadPaths: Set<String> = emptySet()
    ): List<Song> {
        if (songs.size <= 1) return songs

        val result = mutableListOf<Song>()
        val pathToIndex = LinkedHashMap<String, Int>()
        val mirrorKeyToIndices = HashMap<ContentMirrorKey, MutableList<Int>>()
        val normalizedRegistered = registeredDownloadPaths.map { canonicalizePath(it) }.toSet()

        for (song in songs) {
            val canonicalPath = canonicalizePath(song.path)
            if (canonicalPath.isEmpty()) continue

            // 1. Canonical file path / URI identity
            val existingByPathIdx = pathToIndex[canonicalPath]
            if (existingByPathIdx != null) {
                val existing = result[existingByPathIdx]
                result[existingByPathIdx] = choosePreferredSong(existing, song, normalizedRegistered)
                continue
            }

            // 2. Content mirror deduplication (safely catches pre-existing duplicate physical copies
            // such as MediaStore Music/GlassMusic/<file> vs Android/data/.../files/Music/<file>)
            val fileSize = if (!song.path.startsWith("content://")) fileSizeProvider(song.path) else 0L
            if (fileSize > 0L) {
                val file = File(canonicalPath)
                val ext = file.extension.lowercase()
                val rawBase = file.nameWithoutExtension
                val mirrorBase = if (isAppDownloadPath(canonicalPath)) {
                    DownloadIdentity.stripLegacyCounterSuffix(rawBase).lowercase()
                } else {
                    rawBase.trim().lowercase()
                }
                val mirrorKey = ContentMirrorKey(mirrorBase, ext, fileSize)
                val matchingIndices = mirrorKeyToIndices[mirrorKey]
                val matchedIdx = matchingIndices?.firstOrNull { idx ->
                    val existing = result[idx]
                    val existingCanonical = canonicalizePath(existing.path)
                    val sameExactFileName = File(existingCanonical).name.equals(file.name, ignoreCase = true)
                    val bothAppDownloadCopies = isAppDownloadPath(existingCanonical) && isAppDownloadPath(canonicalPath)
                    val oneAppDownloadMirror = isAppDownloadPath(existingCanonical) || isAppDownloadPath(canonicalPath)
                    val durationClose = existing.duration <= 0L || song.duration <= 0L ||
                        abs(existing.duration - song.duration) <= 2500L
                    durationClose && ((sameExactFileName && oneAppDownloadMirror) || bothAppDownloadCopies)
                }

                if (matchedIdx != null) {
                    val existing = result[matchedIdx]
                    result[matchedIdx] = choosePreferredSong(existing, song, normalizedRegistered)
                    continue
                }

                val newIdx = result.size
                result.add(song)
                pathToIndex[canonicalPath] = newIdx
                mirrorKeyToIndices.getOrPut(mirrorKey) { mutableListOf() }.add(newIdx)
            } else {
                val newIdx = result.size
                result.add(song)
                pathToIndex[canonicalPath] = newIdx
            }
        }
        return result
    }

    private fun choosePreferredSong(
        current: Song,
        candidate: Song,
        registeredPaths: Set<String>
    ): Song {
        val currentCanonical = canonicalizePath(current.path)
        val candidateCanonical = canonicalizePath(candidate.path)

        val currentPriority = priorityScore(current, currentCanonical, registeredPaths)
        val candidatePriority = priorityScore(candidate, candidateCanonical, registeredPaths)

        return if (candidatePriority > currentPriority) candidate else current
    }

    private fun priorityScore(song: Song, canonicalPath: String, registeredPaths: Set<String>): Int {
        var score = 0
        if (canonicalPath in registeredPaths) score += 100
        if (canonicalPath.replace('\\', '/').lowercase().contains("/files/music/")) score += 50
        if (!DownloadIdentity.stripLegacyCounterSuffix(File(canonicalPath).nameWithoutExtension)
                .equals(File(canonicalPath).nameWithoutExtension, ignoreCase = true)
        ) {
            score -= 10
        }
        if (song.title.isNotBlank()) score += 5
        if (!song.artist.equals("Unknown Artist", ignoreCase = true)) score += 2
        return score
    }
}
