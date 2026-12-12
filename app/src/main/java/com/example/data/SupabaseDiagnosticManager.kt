package com.example.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

/**
 * Diagnostic record capturing connectivity and schema verification state for a Supabase project.
 */
data class SupabaseDiagnosticResult(
    val projectId: Int,
    val projectName: String,
    val baseUrl: String,
    val isConnected: Boolean,
    val httpStatusCode: Int,
    val latencyMs: Long,
    val details: String,
    val error: String? = null
)

/**
 * SupabaseDiagnosticManager
 *
 * Initializes connections to all five dedicated Supabase projects and performs
 * non-destructive verification queries using defined project URLs and publishable anon keys.
 *
 * Project Architecture:
 * - Project 1: Main Database (PostgreSQL Relational Catalogue)
 * - Project 2: Music Storage ('music' bucket)
 * - Project 3: Covers Storage ('covers' bucket)
 * - Project 4: Lyrics Storage ('lyrics' bucket)
 * - Project 5: Artist Image Storage ('artist-images' bucket)
 */
object SupabaseDiagnosticManager {
    private const val TAG = "SupabaseDiagnostic"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /**
     * Verifies connectivity and mapping across all five configured Supabase instances.
     * Performs read-only queries against system/media endpoints to verify active connectivity
     * and proper key/URL mapping without altering production state.
     */
    suspend fun verifyConnections(): List<SupabaseDiagnosticResult> = withContext(Dispatchers.IO) {
        val results = mutableListOf<SupabaseDiagnosticResult>()

        // 1. Verify Project 1 (Main Database)
        val mainProject = SupabaseStorageRouter.getMainProject()
        results.add(verifyMainDatabase(mainProject))

        // 2-5. Verify Media Storage Projects (Projects 2, 3, 4, 5)
        for (mediaProject in SupabaseStorageRouter.MEDIA_PROJECTS) {
            results.add(verifyStorageProject(mediaProject))
        }

        // Log consolidated diagnostic report
        logDiagnosticSummary(results)

        results
    }

    private fun verifyMainDatabase(project: SupabaseMediaProject): SupabaseDiagnosticResult {
        val start = System.currentTimeMillis()
        val url = "${project.baseUrl}/rest/v1/songs?select=id&limit=1"

        return try {
            val request = Request.Builder()
                .url(url)
                .header("apikey", project.publishableKey)
                .header("Authorization", "Bearer ${project.publishableKey}")
                .header("Accept", "application/json")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val duration = System.currentTimeMillis() - start
                val code = response.code
                val bodyStr = response.body?.string() ?: ""

                if (response.isSuccessful) {
                    SupabaseDiagnosticResult(
                        projectId = project.id,
                        projectName = project.name,
                        baseUrl = project.baseUrl,
                        isConnected = true,
                        httpStatusCode = code,
                        latencyMs = duration,
                        details = "Successfully queried songs table (HTTP 200). Record probe returned ${bodyStr.length} chars."
                    )
                } else {
                    SupabaseDiagnosticResult(
                        projectId = project.id,
                        projectName = project.name,
                        baseUrl = project.baseUrl,
                        isConnected = false,
                        httpStatusCode = code,
                        latencyMs = duration,
                        details = "Main Database returned HTTP $code",
                        error = bodyStr
                    )
                }
            }
        } catch (e: Exception) {
            val duration = System.currentTimeMillis() - start
            Log.e(TAG, "Project 1 Main Database connectivity error: ${e.message}", e)
            SupabaseDiagnosticResult(
                projectId = project.id,
                projectName = project.name,
                baseUrl = project.baseUrl,
                isConnected = false,
                httpStatusCode = 0,
                latencyMs = duration,
                details = "Network or configuration failure",
                error = e.message
            )
        }
    }

    private fun verifyStorageProject(project: SupabaseMediaProject): SupabaseDiagnosticResult {
        val start = System.currentTimeMillis()
        val targetBucket = when (project.id) {
            2 -> "music"
            3 -> "covers"
            4 -> "lyrics"
            5 -> "artist-images"
            else -> "music"
        }

        // Test non-destructive public media endpoint (expect 404 or 200, verifying bucket route & server response)
        val testUrl = "${project.baseUrl}/storage/v1/object/public/$targetBucket/.connectivity_probe"

        return try {
            val request = Request.Builder()
                .url(testUrl)
                .header("apikey", project.publishableKey)
                .header("Authorization", "Bearer ${project.publishableKey}")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                val duration = System.currentTimeMillis() - start
                val code = response.code
                val bodyStr = response.body?.string() ?: ""

                // 200 (found probe) or 400 with NoSuchKey (bucket exists, key not found) confirms bucket accessibility
                val isAccessible = response.isSuccessful || bodyStr.contains("NoSuchKey") || bodyStr.contains("Object not found")

                SupabaseDiagnosticResult(
                    projectId = project.id,
                    projectName = project.name,
                    baseUrl = project.baseUrl,
                    isConnected = isAccessible,
                    httpStatusCode = code,
                    latencyMs = duration,
                    details = "Storage bucket '$targetBucket' active. Gateway response: HTTP $code ($bodyStr)",
                    error = if (!isAccessible) bodyStr else null
                )
            }
        } catch (e: Exception) {
            val duration = System.currentTimeMillis() - start
            Log.e(TAG, "Project ${project.id} Storage connectivity error: ${e.message}", e)
            SupabaseDiagnosticResult(
                projectId = project.id,
                projectName = project.name,
                baseUrl = project.baseUrl,
                isConnected = false,
                httpStatusCode = 0,
                latencyMs = duration,
                details = "Storage connectivity failure",
                error = e.message
            )
        }
    }

    private fun logDiagnosticSummary(results: List<SupabaseDiagnosticResult>) {
        val summary = StringBuilder("\n=== GLASS MUSIC FIVE-SUPABASE CONNECTIVITY SUMMARY ===\n")
        var allOk = true
        for (r in results) {
            summary.append("[Project ${r.projectId} - ${r.projectName}]\n")
            summary.append("  URL: ${r.baseUrl}\n")
            summary.append("  Connected: ${r.isConnected} (HTTP ${r.httpStatusCode}, ${r.latencyMs}ms)\n")
            summary.append("  Details: ${r.details}\n")
            if (r.error != null) {
                summary.append("  Error: ${r.error}\n")
                allOk = false
            }
        }
        summary.append("========================================================\n")
        Log.i(TAG, summary.toString())
        println(summary.toString())
    }
}
