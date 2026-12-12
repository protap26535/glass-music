package com.example.data

import java.util.Locale

/**
 * Data class representing a Supabase project configured for media storage or database.
 */
data class SupabaseMediaProject(
    val id: Int,
    val name: String,
    val baseUrl: String,
    val publishableKey: String
)

/**
 * Dedicated Multi-Project Supabase Storage Routing Layer for Glass Music.
 *
 * Architecture:
 * - Project 1: Main PostgreSQL database containing songs, artists, albums, song requests, admin data, and media URLs.
 * - Project 2: Dedicated Music Audio Storage ('music' bucket) for MP3 & audio streams.
 * - Project 3: Dedicated Cover Artwork Storage ('covers' bucket) for song covers & community mix covers.
 * - Project 4: Dedicated Lyrics Storage ('lyrics' bucket) for synchronized lyrics & LRC text files.
 * - Project 5: Dedicated Artist Image Storage ('artist-images' bucket) for artist profile photographs.
 *
 * Routing Strategy:
 * - Deterministic, non-random routing by media type and bucket:
 *   - Audio (MP3) -> Project 2, bucket 'music'
 *   - Cover Art -> Project 3, bucket 'covers'
 *   - Synced Lyrics -> Project 4, bucket 'lyrics'
 *   - Artist Images -> Project 5, bucket 'artist-images'
 *   - Metadata & Relational Records -> Project 1
 * - Generated URLs are absolute canonical HTTPS URLs pointing directly to each dedicated project.
 * - During playback and streaming, audio and artwork URLs are loaded directly from the stored URLs.
 * - Deletions resolve the hosting project from the URL host to authenticate with matching publishable keys.
 */
object SupabaseStorageRouter {
    private const val TAG = "SupabaseStorageRouter"

    // Project 2 — Music Storage (Bucket: 'music')
    val PROJECT_2 = SupabaseMediaProject(
        id = 2,
        name = "Music Storage (Project 2)",
        baseUrl = "https://kbczjhwbfbnjejesrxye.supabase.co",
        publishableKey = "sb_publishable_fT3iXr4wW3gRrrcRCUdhiA_RuahRgkP"
    )

    // Project 3 — Cover Artwork Storage (Bucket: 'covers')
    val PROJECT_3 = SupabaseMediaProject(
        id = 3,
        name = "Cover Artwork Storage (Project 3)",
        baseUrl = "https://rhblciegkyrewzmsjqji.supabase.co",
        publishableKey = "sb_publishable_e0-IZteXaBSrSOpZ4fG7hA_L29fxqon"
    )

    // Project 4 — Lyrics Storage (Bucket: 'lyrics')
    val PROJECT_4 = SupabaseMediaProject(
        id = 4,
        name = "Lyrics Storage (Project 4)",
        baseUrl = "https://jfveyjyybzhsjfmyciiz.supabase.co",
        publishableKey = "sb_publishable_kwHwt2InVtu_BYpzuzSxQQ_p3FizQ83"
    )

    // Project 5 — Artist Image Storage (Bucket: 'artist-images')
    val PROJECT_5 = SupabaseMediaProject(
        id = 5,
        name = "Artist Image Storage (Project 5)",
        baseUrl = "https://xaznsjmntchzolguloqo.supabase.co",
        publishableKey = "sb_publishable_K79uwaRwrMjiQZ9jOnotVw_20XWbbWc"
    )

    val MEDIA_PROJECTS = listOf(PROJECT_2, PROJECT_3, PROJECT_4, PROJECT_5)

    private fun extractHost(url: String): String {
        val withoutScheme = if (url.contains("://")) url.substringAfter("://") else url
        return withoutScheme
            .substringBefore("/")
            .substringBefore("?")
            .substringBefore("#")
            .substringBefore(":")
            .trim()
            .lowercase(Locale.ROOT)
    }

    private fun logDebug(message: String) {
        try {
            android.util.Log.d(TAG, message)
        } catch (_: Throwable) {
            println("[$TAG] $message")
        }
    }

    /**
     * Returns the Main Database project (Project 1).
     */
    fun getMainProject(): SupabaseMediaProject {
        return SupabaseMediaProject(
            id = 1,
            name = "Main Database (Project 1)",
            baseUrl = SupabaseConfig.getSupabaseUrl().trimEnd('/'),
            publishableKey = SupabaseConfig.getSupabaseAnonKey()
        )
    }

    /**
     * Deterministically routes storage operations by bucket / media type:
     * - 'music' -> Project 2
     * - 'covers' -> Project 3
     * - 'lyrics' -> Project 4
     * - 'artist-images', 'artists' -> Project 5
     */
    fun getStorageProjectForBucket(bucket: String): SupabaseMediaProject {
        val normalized = bucket.trim().lowercase(Locale.ROOT)
        val selected = when (normalized) {
            "music" -> PROJECT_2
            "covers" -> PROJECT_3
            "lyrics" -> PROJECT_4
            "artist-images", "artists" -> PROJECT_5
            else -> PROJECT_2
        }
        logDebug("[STORAGE ROUTING] bucket='$normalized' -> ${selected.name} (${selected.baseUrl})")
        return selected
    }

    fun getAudioStorageProject(): SupabaseMediaProject = PROJECT_2
    fun getCoverStorageProject(): SupabaseMediaProject = PROJECT_3
    fun getLyricsStorageProject(): SupabaseMediaProject = PROJECT_4
    fun getArtistImageStorageProject(): SupabaseMediaProject = PROJECT_5

    /**
     * Deterministically selects the target media storage project.
     * Prioritizes bucket if provided or matches routingKey to the corresponding media project.
     */
    fun selectStorageProject(routingKey: String, bucket: String? = null): SupabaseMediaProject {
        if (!bucket.isNullOrBlank()) {
            return getStorageProjectForBucket(bucket)
        }
        val normalized = routingKey.trim().lowercase(Locale.ROOT)
        return when {
            normalized == "covers" || normalized.contains("cover") -> PROJECT_3
            normalized == "lyrics" || normalized.contains("lyric") -> PROJECT_4
            normalized == "artist-images" || normalized.contains("artist") -> PROJECT_5
            normalized == "music" || normalized.contains("audio") || normalized.contains("song") -> PROJECT_2
            else -> getStorageProjectForBucket(normalized)
        }
    }

    /**
     * Resolves which Supabase project a given URL or storage path belongs to.
     * Used for safe deletion and URL inspection across Projects 2–5 and Project 1.
     */
    fun findProjectForUrl(urlOrPath: String): SupabaseMediaProject {
        val trimmed = urlOrPath.trim()
        for (project in MEDIA_PROJECTS) {
            val host = extractHost(project.baseUrl)
            if (host.isNotBlank() && trimmed.contains(host)) {
                return project
            }
        }
        val mainHost = extractHost(getMainProject().baseUrl)
        if (mainHost.isNotBlank() && trimmed.contains(mainHost)) {
            return getMainProject()
        }
        return getMainProject()
    }

    /**
     * Constructs the canonical public storage URL for a file in a given project and bucket.
     */
    fun buildPublicUrl(project: SupabaseMediaProject, bucket: String, cleanPath: String): String {
        val base = project.baseUrl.trimEnd('/')
        val path = cleanPath.trimStart('/')
        return "$base/storage/v1/object/public/$bucket/$path"
    }

    /**
     * Returns matching HTTP headers for a given URL if it targets one of our Supabase projects.
     */
    fun getHeadersForUrl(url: String): Map<String, String> {
        val project = findProjectForUrl(url)
        val host = extractHost(project.baseUrl)
        return if (host.isNotBlank() && url.contains(host) && project.publishableKey.isNotBlank()) {
            mapOf(
                "apikey" to project.publishableKey,
                "Authorization" to "Bearer ${project.publishableKey}"
            )
        } else {
            emptyMap()
        }
    }
}

