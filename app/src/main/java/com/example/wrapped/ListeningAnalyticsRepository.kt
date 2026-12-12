package com.example.wrapped

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.data.ListeningEventEntity
import com.example.data.ListeningSessionEntity
import com.example.data.MusicDao
import com.example.data.SongSourceType
import com.example.data.SupabaseApiClient
import com.example.data.SupabaseConfig
import com.example.firebase.FirebaseManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

sealed class ListeningSyncOutcome {
    data class Synced(val syncedCount: Int) : ListeningSyncOutcome()
    data object NothingToSync : ListeningSyncOutcome()
    data object AuthRequired : ListeningSyncOutcome()
    data object NotConfigured : ListeningSyncOutcome()
    data class RetryableFailure(val reason: String, val httpCode: Int? = null) : ListeningSyncOutcome()
}

data class LocalSyncDiagnostics(
    val pendingEvents: Int = 0,
    val syncedEvents: Int = 0,
    val totalEvents: Int = 0,
    val totalSessions: Int = 0,
    val lastSyncAtMs: Long = 0L,
    val lastSyncStatus: String = "Idle"
)

/**
 * Repository owning durable Room outbox persistence, crash-recovery draft checkpoints,
 * and batched Supabase `sync_events` uploads for Glass Music listening analytics.
 */
class ListeningAnalyticsRepository(
    context: Context,
    private val musicDao: MusicDao,
    private val httpClient: OkHttpClient = SupabaseApiClient.sharedHttpClient,
    private val tokenProvider: suspend (Boolean) -> String? = { forceRefresh ->
        FirebaseManager.getCurrentUserIdToken(forceRefresh = forceRefresh)
    },
    private val supabaseUrlProvider: () -> String = { SupabaseConfig.getSupabaseUrl() },
    private val supabaseAnonKeyProvider: () -> String = { SupabaseConfig.getSupabaseAnonKey() },
    private val isConfiguredProvider: () -> Boolean = { SupabaseConfig.isConfigured() }
) {
    companion object {
        private const val TAG = "WRAPPED_PIPELINE"
        private const val PREFS_NAME = "glass_wrapped_tracker_prefs"
        private const val KEY_DEVICE_ID = "analytics_device_id"
        private const val KEY_RECOVERY_DRAFT = "active_session_draft_json"
        private const val KEY_LAST_SYNC_AT = "last_sync_at_ms"
        private const val KEY_LAST_SYNC_STATUS = "last_sync_status"
        private const val EDGE_FUNCTION_PATH = "/functions/v1/wrapped-api"

        internal fun eventToJson(raw: ListeningEventEntity): JSONObject {
            val ev = WrappedDataValidator.sanitizeEvent(raw)
            val metadataObj = runCatching {
                val rawMeta = ev.lifecycleMetadataJson.trim()
                if (rawMeta.startsWith("{")) JSONObject(rawMeta) else JSONObject()
            }.getOrDefault(JSONObject())
            return JSONObject().apply {
                put("event_id", ev.eventId)
                put("session_id", ev.sessionId)
                put("device_id", ev.deviceId)
                put("song_id", ev.songId)
                put("song_title", ev.songTitle)
                put("artist_id", ev.artistId ?: JSONObject.NULL)
                put("artist_name", ev.artistName)
                put("album_id", ev.albumId ?: JSONObject.NULL)
                put("album_name", ev.albumName)
                put("genre", ev.genre)
                put("artwork_url", ev.artworkUri ?: JSONObject.NULL)
                put("is_online_track", ev.isOnlineTrack)
                put("track_release_year", ev.trackReleaseYear)
                put("track_duration_ms", ev.trackDurationMs)
                put("listened_ms", ev.listenedMs)
                put("is_qualified_play", ev.isQualifiedPlay)
                put("completed", ev.completed)
                put("playback_context", ev.playbackContext.ifBlank { "library" })
                put("context_playlist_id", ev.contextPlaylistId ?: JSONObject.NULL)
                put("context_playlist_name", ev.contextPlaylistName ?: JSONObject.NULL)
                put("event_type", ev.eventType.ifBlank { "session_summary" })
                put("playback_position_ms", ev.playbackPositionMs)
                put("listened_delta_ms", ev.listenedDeltaMs)
                put("last_position_ms", ev.lastPositionMs)
                put("pause_count", ev.pauseCount)
                put("seek_count", ev.seekCount)
                put("buffer_count", ev.bufferCount)
                put("playback_source", ev.playbackSource.ifBlank { if (ev.isOnlineTrack) "online" else "local" })
                put("is_background", ev.isBackground)
                put("interruption_count", ev.interruptionCount)
                put("error_count", ev.errorCount)
                put("error_reason", ev.errorReason ?: JSONObject.NULL)
                put("metadata", metadataObj)
                put("played_at", Instant.ofEpochMilli(ev.playedAtMs).toString())
                put("ended_at", Instant.ofEpochMilli(ev.endedAtMs).toString())
            }
        }
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val syncMutex = Mutex()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    val deviceId: String = prefs.getString(KEY_DEVICE_ID, null)
        ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_DEVICE_ID, it).apply()
        }

    private fun buildSessionEntity(event: ListeningEventEntity): ListeningSessionEntity = ListeningSessionEntity(
        sessionId = event.sessionId,
        userId = event.userId,
        deviceId = event.deviceId,
        songId = event.songId,
        startedAtMs = event.playedAtMs,
        endedAtMs = event.endedAtMs,
        actualListenedMs = event.listenedMs,
        songDurationMs = event.trackDurationMs,
        qualifiedPlay = event.isQualifiedPlay,
        completed = event.completed,
        lastPositionMs = event.lastPositionMs,
        playbackContext = event.playbackContext,
        contextPlaylistId = event.contextPlaylistId,
        contextPlaylistName = event.contextPlaylistName,
        pauseCount = event.pauseCount,
        seekCount = event.seekCount,
        bufferCount = event.bufferCount,
        playbackSource = event.playbackSource.ifBlank { if (event.isOnlineTrack) "online" else "local" },
        isBackground = event.isBackground,
        interruptionCount = event.interruptionCount,
        errorCount = event.errorCount,
        errorReason = event.errorReason,
        syncStatus = if (event.syncedToCloud) "synced" else event.syncStatus.ifBlank { "pending" },
        updatedAtMs = System.currentTimeMillis()
    )

    suspend fun saveListeningEvent(event: ListeningEventEntity): Boolean = withContext(Dispatchers.IO) {
        try {
            val sanitized = WrappedDataValidator.sanitizeEvent(event)
            musicDao.insertListeningEvent(sanitized)
            musicDao.upsertListeningSession(buildSessionEntity(sanitized))
            Log.i(
                TAG,
                "Room save OK: eventId=${sanitized.eventId}, sessionId=${sanitized.sessionId}, type=${sanitized.eventType}, song='${sanitized.songTitle}', context='${sanitized.playbackContext}', listenedMs=${sanitized.listenedMs}, qualified=${sanitized.isQualifiedPlay}"
            )
            true
        } catch (e: Exception) {
            Log.e(TAG, "Room save FAILED for eventId=${event.eventId}: ${e.message}", e)
            false
        }
    }

    suspend fun getLocalDiagnostics(userId: String?): LocalSyncDiagnostics = withContext(Dispatchers.IO) {
        val uid = userId?.takeIf { it.isNotBlank() } ?: ListeningAnalyticsTracker.LOCAL_GUEST_USER_ID
        val pending = runCatching { musicDao.getPendingSyncCountForUser(uid) }.getOrDefault(0)
        val synced = runCatching { musicDao.getSyncedEventCountForUser(uid) }.getOrDefault(0)
        val total = runCatching { musicDao.getListeningEventCountForUser(uid) }.getOrDefault(pending + synced)
        val sessions = runCatching { musicDao.getListeningSessionCountForUser(uid) }.getOrDefault(0)
        LocalSyncDiagnostics(
            pendingEvents = pending,
            syncedEvents = synced,
            totalEvents = total,
            totalSessions = sessions,
            lastSyncAtMs = prefs.getLong(KEY_LAST_SYNC_AT, 0L),
            lastSyncStatus = prefs.getString(KEY_LAST_SYNC_STATUS, "Idle") ?: "Idle"
        )
    }

    suspend fun hasPendingEventsForUser(userId: String?): Boolean = withContext(Dispatchers.IO) {
        val uid = userId?.takeIf { it.isNotBlank() && it != ListeningAnalyticsTracker.LOCAL_GUEST_USER_ID }
            ?: return@withContext false
        runCatching { musicDao.getUnsyncedListeningEventsForUser(uid, limit = 1).isNotEmpty() }
            .getOrDefault(false)
    }

    suspend fun recoverDraftIfAny(userIdFallback: String?): Boolean = withContext(Dispatchers.IO) {
        val raw = prefs.getString(KEY_RECOVERY_DRAFT, null) ?: return@withContext false
        clearDraft()
        try {
            val obj = JSONObject(raw)
            val listenedMs = obj.optLong("listenedMs", 0L)
            if (listenedMs < ListeningSessionAccumulator.MIN_NOISE_FLOOR_MS) return@withContext false
            val durationMs = obj.optLong("trackDurationMs", 0L)
            val startedMs = obj.optLong("startedAtWallMs", System.currentTimeMillis() - listenedMs)
            val savedMs = obj.optLong("savedAtWallMs", startedMs + listenedMs)
            val lastPosMs = obj.optLong("lastPositionMs", listenedMs)
            val entity = WrappedDataValidator.sanitizeEvent(
                ListeningEventEntity(
                    eventId = obj.getString("eventId"),
                    sessionId = obj.getString("sessionId"),
                    userId = obj.optString("userId").ifBlank { userIdFallback ?: ListeningAnalyticsTracker.LOCAL_GUEST_USER_ID },
                    deviceId = deviceId,
                    songId = obj.getString("songId"),
                    songPath = obj.getString("songPath"),
                    songTitle = obj.optString("songTitle", "Untitled Track"),
                    artistId = obj.optString("artistId").ifBlank { null },
                    artistName = obj.optString("artistName", "Unknown Artist"),
                    albumId = obj.optString("albumId").ifBlank { null },
                    albumName = obj.optString("albumName", "Unknown Album"),
                    genre = obj.optString("genre", "Unknown"),
                    artworkUri = obj.optString("artworkUri").ifBlank { null },
                    audioUrl = obj.optString("audioUrl").ifBlank { null },
                    isOnlineTrack = obj.optBoolean("isOnline", false),
                    trackReleaseYear = obj.optInt("trackReleaseYear", 0),
                    trackDurationMs = durationMs,
                    listenedMs = listenedMs,
                    isQualifiedPlay = ListeningSessionAccumulator.computeQualifiedPlay(listenedMs, durationMs, completed = false),
                    completed = false,
                    playbackContext = obj.optString("playbackContext", "library").ifBlank { "library" },
                    contextPlaylistId = obj.optString("contextPlaylistId").ifBlank { null },
                    contextPlaylistName = obj.optString("contextPlaylistName").ifBlank { null },
                    playedAtMs = startedMs,
                    endedAtMs = savedMs,
                    syncedToCloud = false,
                    eventType = "session_summary",
                    playbackPositionMs = lastPosMs,
                    listenedDeltaMs = listenedMs,
                    lastPositionMs = lastPosMs,
                    pauseCount = obj.optInt("pauseCount", 0),
                    seekCount = obj.optInt("seekCount", 0),
                    bufferCount = obj.optInt("bufferCount", 0),
                    playbackSource = obj.optString("playbackSource", if (obj.optBoolean("isOnline", false)) "online" else "local").ifBlank { "local" },
                    isBackground = obj.optBoolean("isBackground", false),
                    interruptionCount = obj.optInt("interruptionCount", 0),
                    errorCount = obj.optInt("errorCount", 0),
                    errorReason = obj.optString("errorReason").ifBlank { null },
                    syncStatus = "pending"
                )
            )
            musicDao.insertListeningEvent(entity)
            musicDao.upsertListeningSession(buildSessionEntity(entity))
            true
        } catch (e: Exception) {
            Log.w(TAG, "Skipped invalid recovery draft: ${e.message}")
            false
        }
    }

    fun writeDraftSnapshot(snap: ListeningSessionAccumulator.ActiveSessionSnapshot) {
        try {
            val s = snap.song
            val obj = JSONObject().apply {
                put("eventId", snap.recoveryEventId)
                put("sessionId", snap.sessionId)
                put("userId", snap.userId)
                put("songId", stableSongKey(s))
                put("songPath", s.path)
                put("songTitle", s.title)
                put("artistId", s.artistId ?: "")
                put("artistName", s.artist)
                put("albumId", s.albumId ?: "")
                put("albumName", s.album)
                put("genre", s.genre)
                put("artworkUri", s.coverUrl ?: s.artworkUri ?: "")
                put("audioUrl", s.audioUrl ?: "")
                put("isOnline", s.isOnline || s.sourceType == SongSourceType.ONLINE)
                put("trackReleaseYear", s.year)
                put("trackDurationMs", snap.trackDurationMs)
                put("listenedMs", snap.accumulatedMs)
                put("lastPositionMs", snap.lastPositionMs)
                put("pauseCount", snap.pauseCount)
                put("seekCount", snap.seekCount)
                put("bufferCount", snap.bufferCount)
                put("playbackSource", snap.playbackSource)
                put("isBackground", snap.isBackground)
                put("interruptionCount", snap.interruptionCount)
                put("errorCount", snap.errorCount)
                put("errorReason", snap.errorReason ?: "")
                put("playbackContext", snap.playbackContext)
                put("contextPlaylistId", snap.contextPlaylistId ?: "")
                put("contextPlaylistName", snap.contextPlaylistName ?: "")
                put("startedAtWallMs", snap.startedAtWallMs)
                put("savedAtWallMs", System.currentTimeMillis())
            }
            prefs.edit().putString(KEY_RECOVERY_DRAFT, obj.toString()).apply()
        } catch (_: Throwable) {
        }
    }

    fun clearDraft() {
        prefs.edit().remove(KEY_RECOVERY_DRAFT).apply()
    }

    fun clearDraftIfSession(sessionId: String) {
        val raw = prefs.getString(KEY_RECOVERY_DRAFT, null) ?: return
        val draftSessionId = runCatching { JSONObject(raw).optString("sessionId", "") }.getOrDefault("")
        if (draftSessionId.isBlank() || draftSessionId == sessionId) {
            clearDraft()
        }
    }

    /**
     * Uploads unsynced listening events for the currently signed-in user to Supabase.
     * Authenticated UID is derived server-side from X-Firebase-Auth; deduplicated via `event_id`.
     */
    suspend fun syncPendingEvents(userId: String?): Int = when (val outcome = syncPendingEventsDetailed(userId)) {
        is ListeningSyncOutcome.Synced -> outcome.syncedCount
        else -> 0
    }

    suspend fun syncPendingEventsDetailed(userId: String?): ListeningSyncOutcome = syncMutex.withLock {
        val uid = userId?.takeIf { it.isNotBlank() && it != ListeningAnalyticsTracker.LOCAL_GUEST_USER_ID }
            ?: return@withLock ListeningSyncOutcome.AuthRequired

        return@withLock withContext(Dispatchers.IO) {
            try {
                if (musicDao.getUnsyncedListeningEventsForUser(uid, limit = 1).isEmpty()) {
                    return@withContext ListeningSyncOutcome.NothingToSync
                }

                if (!isConfiguredProvider()) {
                    return@withContext ListeningSyncOutcome.NotConfigured
                }
                val baseUrl = supabaseUrlProvider().trimEnd('/')
                val anonKey = supabaseAnonKeyProvider()
                if (baseUrl.isBlank() || anonKey.isBlank()) {
                    return@withContext ListeningSyncOutcome.NotConfigured
                }

                var refreshedToken = false
                var idToken = tokenProvider(false)?.takeIf { it.isNotBlank() }
                if (idToken == null) {
                    idToken = tokenProvider(true)?.takeIf { it.isNotBlank() }
                    refreshedToken = true
                }
                if (idToken == null) {
                    Log.w(TAG, "Cloud listening sync deferred: Firebase ID token unavailable")
                    recordSyncOutcome("Deferred: Firebase auth token unavailable")
                    return@withContext ListeningSyncOutcome.RetryableFailure(
                        reason = "Firebase ID token unavailable",
                        httpCode = 401
                    )
                }

                var totalSynced = 0
                var failureOutcome: ListeningSyncOutcome.RetryableFailure? = null

                while (true) {
                    val batch = musicDao.getUnsyncedListeningEventsForUser(uid, limit = 100)
                    if (batch.isEmpty()) break

                    Log.i(TAG, "Sync start: uploading ${batch.size} listening event(s) to $EDGE_FUNCTION_PATH")

                    val eventsJson = JSONArray()
                    batch.forEach { raw ->
                        eventsJson.put(eventToJson(raw))
                    }

                    val bodyString = JSONObject()
                        .put("action", "sync_events")
                        .put("events", eventsJson)
                        .toString()

                    fun buildRequest(activeToken: String): Request = Request.Builder()
                        .url("$baseUrl$EDGE_FUNCTION_PATH")
                        .header("apikey", anonKey)
                        .header("Authorization", "Bearer $anonKey")
                        .header("X-Firebase-Auth", activeToken)
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json")
                        .post(bodyString.toRequestBody(jsonMediaType))
                        .build()

                    fun handleResponse(resp: okhttp3.Response): Pair<Boolean, ListeningSyncOutcome.RetryableFailure?> {
                        val rawBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                        val parsedJson = runCatching {
                            if (rawBody.isNotBlank()) JSONObject(rawBody) else null
                        }.getOrNull()

                        val okFlag = parsedJson?.optBoolean("ok", true) ?: true
                        if (resp.isSuccessful && okFlag) {
                            val resultObj = parsedJson?.optJSONObject("result")
                            val inserted = resultObj?.optInt("inserted", batch.size) ?: batch.size
                            val skipped = resultObj?.optInt("skipped", 0) ?: 0
                            val snapshots = resultObj?.optInt("refreshed_snapshots", 0) ?: 0
                            val songStats = resultObj?.optInt("user_song_stats_count", -1) ?: -1
                            Log.i(
                                TAG,
                                "Sync HTTP ${resp.code} OK: batch=${batch.size}, inserted=$inserted, skipped=$skipped, snapshots=$snapshots, songStats=$songStats"
                            )
                            return true to null
                        }

                        val errMsg = parsedJson?.optString("error")
                            ?.takeIf { it.isNotBlank() }
                            ?: rawBody.take(160).ifBlank { "HTTP ${resp.code}" }
                        Log.w(TAG, "Sync HTTP ${resp.code} failed: $errMsg")
                        return false to ListeningSyncOutcome.RetryableFailure(
                            reason = "HTTP ${resp.code}: $errMsg",
                            httpCode = resp.code
                        )
                    }

                    var attemptToken = idToken!!
                    var batchSucceeded = false
                    var batchFailure: ListeningSyncOutcome.RetryableFailure? = null

                    try {
                        httpClient.newCall(buildRequest(attemptToken)).execute().use { resp ->
                            if (resp.code == 401 && !refreshedToken) {
                                Log.w(TAG, "Sync received HTTP 401; refreshing Firebase ID token once")
                                refreshedToken = true
                                val refreshed = tokenProvider(true)?.takeIf { it.isNotBlank() }
                                if (refreshed != null) {
                                    idToken = refreshed
                                    attemptToken = refreshed
                                    httpClient.newCall(buildRequest(attemptToken)).execute().use { retryResp ->
                                        val (ok, fail) = handleResponse(retryResp)
                                        batchSucceeded = ok
                                        batchFailure = fail
                                    }
                                } else {
                                    Log.w(TAG, "Sync deferred: HTTP 401 and Firebase token refresh returned null")
                                    batchFailure = ListeningSyncOutcome.RetryableFailure(
                                        reason = "HTTP 401 token refresh failed",
                                        httpCode = 401
                                    )
                                }
                            } else {
                                val (ok, fail) = handleResponse(resp)
                                batchSucceeded = ok
                                batchFailure = fail
                            }
                        }
                    } catch (t: Throwable) {
                        Log.w(TAG, "Sync network/exception failure: ${t.message}")
                        batchFailure = ListeningSyncOutcome.RetryableFailure(
                            reason = t.message ?: "Network error",
                            httpCode = null
                        )
                    }

                    if (batchSucceeded) {
                        musicDao.markListeningEventsSynced(batch.map { it.eventId })
                        musicDao.markListeningSessionsSynced(batch.map { it.sessionId }.distinct())
                        totalSynced += batch.size
                    } else {
                        failureOutcome = batchFailure ?: ListeningSyncOutcome.RetryableFailure("Unknown sync error")
                        break
                    }
                }

                when {
                    failureOutcome != null -> {
                        recordSyncOutcome("Deferred: ${failureOutcome!!.reason}")
                        failureOutcome!!
                    }
                    totalSynced > 0 -> {
                        recordSyncOutcome("Synced $totalSynced events")
                        ListeningSyncOutcome.Synced(totalSynced)
                    }
                    else -> ListeningSyncOutcome.NothingToSync
                }
            } catch (e: Exception) {
                Log.w(TAG, "syncPendingEvents exception: ${e.message}")
                recordSyncOutcome("Error: ${e.message ?: "Sync exception"}")
                ListeningSyncOutcome.RetryableFailure(e.message ?: "Sync exception")
            }
        }
    }

    private fun recordSyncOutcome(status: String) {
        prefs.edit()
            .putLong(KEY_LAST_SYNC_AT, System.currentTimeMillis())
            .putString(KEY_LAST_SYNC_STATUS, status)
            .apply()
    }
}
