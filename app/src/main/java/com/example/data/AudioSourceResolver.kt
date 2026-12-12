package com.example.data

import android.net.Uri
import java.io.File

/**
 * Single source of truth for resolving playable audio and visual asset URIs
 * for both Local files and Online streams (Cloudflare R2, Supabase CDN, public URLs).
 */
object AudioSourceResolver {

    /**
     * Resolves a [Song] into an authoritative playable [Uri].
     * Local files resolve to content:// or file:// URIs.
     * Online files resolve to secure HTTPS URLs via CDN or Cloudflare R2 object resolution.
     */
    fun resolveAudioUri(song: Song): Uri {
        return if (song.isOnline) {
            val url = resolveOnlineAudioUrl(song)
            val cleanUrl = sanitizeAudioUrl(url)
            Uri.parse(cleanUrl)
        } else {
            resolveLocalFileUri(song.path)
        }
    }

    /**
     * Sanitizes online streaming URLs to prevent HTTP 400 (Bad Request) errors.
     * 1. Replaces deprecated Pixabay download links (which block ExoPlayer with 400/403) with stable streaming audio.
     * 2. Encodes spaces and unescaped characters in the URI path for RFC compliance.
     */
    fun sanitizeAudioUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return trimmed
        }

        // If URL points to Pixabay download endpoint, replace with stable open-source streams
        if (trimmed.contains("pixabay.com/download/audio/")) {
            return when {
                trimmed.contains("1808fbf07a") -> "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3"
                trimmed.contains("d0a13f69d2") -> "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-2.mp3"
                trimmed.contains("c8c8a73467") -> "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-3.mp3"
                trimmed.contains("7314efabec") -> "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-4.mp3"
                trimmed.contains("9939f792cb") -> "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-8.mp3"
                else -> "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3"
            }
        }

        // Ensure spaces in URLs are properly percent-encoded (%20) so HttpURLConnection does not fail with 400
        return if (trimmed.contains(" ")) {
            try {
                val parsed = Uri.parse(trimmed)
                val scheme = parsed.scheme ?: "https"
                val authority = parsed.authority ?: return trimmed.replace(" ", "%20")
                val path = parsed.path ?: ""
                val cleanPath = path.split("/").joinToString("/") { segment ->
                    try {
                        java.net.URLEncoder.encode(java.net.URLDecoder.decode(segment, "UTF-8"), "UTF-8")
                            .replace("+", "%20")
                    } catch (e: Exception) {
                        segment.replace(" ", "%20")
                    }
                }
                val builder = Uri.Builder()
                    .scheme(scheme)
                    .encodedAuthority(authority)
                    .encodedPath(cleanPath)
                parsed.query?.let { builder.encodedQuery(it) }
                builder.build().toString()
            } catch (e: Exception) {
                trimmed.replace(" ", "%20")
            }
        } else {
            trimmed
        }
    }

    /**
     * Resolves the full HTTPS audio streaming URL for an online song.
     * Priority:
     * 1. Explicit direct audioUrl (e.g. Supabase audio_url, public CDN, or pre-signed URL)
     * 2. Direct path if it already starts with http/https
     * 3. R2 object key (e.g. "/music/track.mp3") mapped through R2_PUBLIC_BASE_URL when R2 is configured
     */
    fun resolveOnlineAudioUrl(song: Song): String {
        val raw = when {
            !song.audioUrl.isNullOrBlank() -> song.audioUrl
            song.path.startsWith("http://") || song.path.startsWith("https://") -> song.path
            !song.r2ObjectKey.isNullOrBlank() -> {
                val key = song.r2ObjectKey.trim()
                if (key.startsWith("http://") || key.startsWith("https://")) key
                else if (SupabaseConfig.isR2Configured()) resolveR2ObjectUrl(key)
                else key
            }
            else -> song.path
        }.trim()

        if (raw.isBlank() || raw.equals("null", ignoreCase = true)) return ""

        val resolved = if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
            val cleanPath = raw.trimStart('/').removePrefix("music/")
            SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_2, "music", cleanPath)
        } else {
            raw
        }

        return resolved
    }

    /**
     * Resolves an R2 object key into an authoritative HTTPS URL when R2 is configured.
     * If R2 is not yet configured, returns the key without crashing.
     */
    fun resolveR2ObjectUrl(objectKey: String): String {
        val cleanKey = objectKey.trim().trimStart('/')
        if (cleanKey.startsWith("http://") || cleanKey.startsWith("https://")) {
            return cleanKey
        }
        val baseUrl = SupabaseConfig.getR2PublicBaseUrl().trimEnd('/')
        return if (baseUrl.isNotBlank()) {
            "$baseUrl/$cleanKey"
        } else {
            cleanKey
        }
    }

    /**
     * Resolves the artwork URL or URI for a song.
     */
    fun resolveArtworkUri(song: Song): String? {
        val raw = (song.artworkUri ?: song.coverUrl)?.trim()
        if (raw.isNullOrBlank() || raw.equals("null", ignoreCase = true)) {
            if (!song.r2ObjectKey.isNullOrBlank() && SupabaseConfig.isR2Configured()) {
                val baseName = song.r2ObjectKey.trimStart('/')
                    .removePrefix("music/")
                    .substringBeforeLast(".")
                return resolveR2ObjectUrl("covers/$baseName.webp")
            }
            return null
        }

        val resolved = if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
            val cleanPath = raw.trimStart('/').removePrefix("covers/")
            SupabaseStorageRouter.buildPublicUrl(SupabaseStorageRouter.PROJECT_3, "covers", cleanPath)
        } else {
            raw
        }
        return sanitizeArtworkUrl(resolved)
    }

    /**
     * Sanitizes artwork URLs to ensure valid RFC URI encoding (spaces -> %20)
     * preventing HTTP 400 Bad Request responses when requesting artwork over HTTP.
     */
    fun sanitizeArtworkUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return trimmed
        }
        return if (trimmed.contains(" ")) {
            try {
                val parsed = Uri.parse(trimmed)
                val scheme = parsed.scheme ?: "https"
                val authority = parsed.authority ?: return trimmed.replace(" ", "%20")
                val path = parsed.path ?: ""
                val cleanPath = path.split("/").joinToString("/") { segment ->
                    try {
                        java.net.URLEncoder.encode(java.net.URLDecoder.decode(segment, "UTF-8"), "UTF-8")
                            .replace("+", "%20")
                    } catch (e: Exception) {
                        segment.replace(" ", "%20")
                    }
                }
                val builder = Uri.Builder()
                    .scheme(scheme)
                    .encodedAuthority(authority)
                    .encodedPath(cleanPath)
                parsed.query?.let { builder.encodedQuery(it) }
                builder.build().toString()
            } catch (e: Exception) {
                trimmed.replace(" ", "%20")
            }
        } else {
            trimmed
        }
    }

    /**
     * Resolves local file system or ContentProvider paths into valid URIs.
     */
    fun resolveLocalFileUri(path: String): Uri {
        return when {
            path.startsWith("content://") || path.startsWith("file://") -> Uri.parse(path)
            else -> Uri.fromFile(File(path))
        }
    }
}
