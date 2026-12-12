package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.BuildConfig

object SupabaseConfig {
    private const val PREFS_NAME = "glass_music_supabase_config"
    private const val KEY_URL = "custom_supabase_url"
    private const val KEY_ANON_KEY = "custom_supabase_anon_key"
    private const val KEY_R2_BASE_URL = "custom_r2_base_url"
    private const val KEY_SHARE_BASE_URL = "custom_share_base_url"

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        logDiagnosticConfig()
    }

    fun logDiagnosticConfig() {
        val url = getSupabaseUrl()
        val key = getSupabaseAnonKey()
        val urlConfigured = url.isNotBlank() && (url.startsWith("https://") || url.startsWith("http://"))
        val anonKeyConfigured = key.isNotBlank()
        val anonKeyLength = key.length
        val logMsg = "[SUPABASE_CONFIG]\nurlConfigured=$urlConfigured\nanonKeyConfigured=$anonKeyConfigured\nanonKeyLength=$anonKeyLength"
        println(logMsg)
        android.util.Log.i("SUPABASE_CONFIG", logMsg)
    }

    fun getSupabaseUrl(): String {
        val custom = prefs?.getString(KEY_URL, null)
        if (!custom.isNullOrBlank()) return custom
        return try {
            val key = BuildConfig.SUPABASE_URL
            if (key.isNotBlank() && !key.contains("placeholder") && !key.contains("your-project")) key else ""
        } catch (e: Throwable) {
            ""
        }
    }

    fun getSupabaseAnonKey(): String {
        val custom = prefs?.getString(KEY_ANON_KEY, null)
        if (!custom.isNullOrBlank()) return custom
        return try {
            val key = BuildConfig.SUPABASE_ANON_KEY
            if (key.isNotBlank() && !key.contains("placeholder") && !key.contains("your-anon-key")) key else ""
        } catch (e: Throwable) {
            ""
        }
    }

    /**
     * Retrieves the configured Cloudflare R2 public base URL / CDN domain.
     * Optional: returns empty string if not configured.
     * When configured later via BuildConfig (e.g. .env / Secrets) or UI settings,
     * it is dynamically picked up without requiring code changes.
     */
    fun getR2PublicBaseUrl(): String {
        val custom = prefs?.getString(KEY_R2_BASE_URL, null)
        if (!custom.isNullOrBlank()) return custom.trim().trimEnd('/')
        return try {
            val key = BuildConfig.R2_PUBLIC_BASE_URL
            if (key.isNotBlank() &&
                !key.equals("optional", ignoreCase = true) &&
                !key.equals("unset", ignoreCase = true) &&
                !key.equals("none", ignoreCase = true) &&
                !key.contains("placeholder") &&
                !key.contains("your-bucket-id") &&
                !key.contains("demo") &&
                (key.startsWith("https://") || key.startsWith("http://"))
            ) {
                key.trim().trimEnd('/')
            } else {
                ""
            }
        } catch (e: Throwable) {
            ""
        }
    }

    /**
     * Checks if Cloudflare R2 public media base URL is configured.
     */
    fun isR2Configured(): Boolean {
        val url = getR2PublicBaseUrl()
        return url.isNotBlank() && (url.startsWith("https://") || url.startsWith("http://"))
    }

    /**
     * Optional custom web share domain (e.g., https://glassmusic.app) configured via BuildConfig
     * or custom preferences. Returns empty string when not yet provisioned.
     */
    fun getShareBaseUrl(): String {
        val custom = prefs?.getString(KEY_SHARE_BASE_URL, null)
        if (!custom.isNullOrBlank()) {
            val trimmed = custom.trim().trimEnd('/')
            if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
                return trimmed
            }
        }
        return try {
            val configured = BuildConfig.SHARE_BASE_URL.trim().trimEnd('/')
            if (configured.isNotBlank() &&
                !configured.equals("optional", ignoreCase = true) &&
                !configured.contains("placeholder") &&
                (configured.startsWith("https://") || configured.startsWith("http://"))
            ) {
                configured
            } else {
                ""
            }
        } catch (_: Throwable) {
            ""
        }
    }

    fun isConfigured(): Boolean {
        val url = getSupabaseUrl()
        val key = getSupabaseAnonKey()
        return (url.startsWith("https://") || url.startsWith("http://")) && key.isNotBlank()
    }

    fun saveCustomConfig(url: String?, anonKey: String?, r2BaseUrl: String?) {
        prefs?.edit()?.apply {
            if (url != null) putString(KEY_URL, url.trim())
            if (anonKey != null) putString(KEY_ANON_KEY, anonKey.trim())
            if (r2BaseUrl != null) {
                val trimmed = r2BaseUrl.trim()
                if (trimmed.isNotBlank()) {
                    putString(KEY_R2_BASE_URL, trimmed)
                } else {
                    remove(KEY_R2_BASE_URL)
                }
            }
            apply()
        }
    }

    fun saveShareBaseUrl(shareBaseUrl: String?) {
        prefs?.edit()?.apply {
            val trimmed = shareBaseUrl?.trim()?.trimEnd('/').orEmpty()
            if (trimmed.isNotBlank()) {
                putString(KEY_SHARE_BASE_URL, trimmed)
            } else {
                remove(KEY_SHARE_BASE_URL)
            }
            apply()
        }
    }

    fun clearCustomConfig() {
        prefs?.edit()?.clear()?.apply()
    }

    fun buildStoragePublicUrl(bucket: String, fileName: String): String {
        val baseUrl = getSupabaseUrl().trimEnd('/')
        val cleanPath = fileName.trimStart('/')
        return "$baseUrl/storage/v1/object/public/$bucket/$cleanPath"
    }
}
