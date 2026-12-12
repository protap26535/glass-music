package com.example.wrapped

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.data.GuestAnalyticsStateEntity
import com.example.data.MusicDao
import com.example.data.SupabaseApiClient
import com.example.data.SupabaseConfig
import com.example.firebase.FirebaseManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

sealed class GuestMigrationOutcome {
    data class Migrated(val migratedEvents: Int) : GuestMigrationOutcome()
    data object NothingToMigrate : GuestMigrationOutcome()
    data object AuthRequired : GuestMigrationOutcome()
    data object NotConfigured : GuestMigrationOutcome()
    data class RetryableFailure(val reason: String, val httpCode: Int? = null) : GuestMigrationOutcome()
}

sealed class GuestMigrationStatus {
    data object Idle : GuestMigrationStatus()
    data class Migrating(val totalEvents: Int) : GuestMigrationStatus()
    data class Completed(val migratedEvents: Int) : GuestMigrationStatus()
    data class Failed(val reason: String) : GuestMigrationStatus()
}

/**
 * Manages:
 * 1. Persistent anonymous Guest UUID stored in Room (`guest_analytics_state`) & SharedPreferences.
 * 2. 7-day dismissible Guest Sign-In reminder state (auto-cleared on sign-in or 7-day snooze).
 * 3. Idempotent cloud migration of guest listening events to Supabase on sign-in, updating
 *    Room rows only after verified HTTP 200 `{ "ok": true }` confirmation.
 */
class GuestDataMigrationManager(
    context: Context,
    private val musicDao: MusicDao,
    private val httpClient: OkHttpClient = SupabaseApiClient.sharedHttpClient,
    private val tokenProvider: suspend (Boolean) -> String? = { forceRefresh ->
        FirebaseManager.getCurrentUserIdToken(forceRefresh = forceRefresh)
    },
    private val supabaseUrlProvider: () -> String = { SupabaseConfig.getSupabaseUrl() },
    private val supabaseAnonKeyProvider: () -> String = { SupabaseConfig.getSupabaseAnonKey() },
    private val isConfiguredProvider: () -> Boolean = { SupabaseConfig.isConfigured() },
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        private const val TAG = "WRAPPED_GUEST"
        private const val PREFS_NAME = "glass_wrapped_guest_prefs"
        private const val KEY_GUEST_UUID = "guest_uuid"
        private const val KEY_GUEST_CREATED_AT = "guest_created_at_ms"
        private const val EDGE_FUNCTION_PATH = "/functions/v1/wrapped-api"
        const val SEVEN_DAYS_MS = 7L * 24L * 60L * 60L * 1000L

        fun isGuestId(userId: String?): Boolean {
            val clean = userId?.trim().orEmpty()
            return clean.isBlank() ||
                clean == ListeningAnalyticsTracker.LOCAL_GUEST_USER_ID ||
                clean.startsWith("guest_", ignoreCase = true)
        }
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val stateMutex = Mutex()
    private val migrationMutex = Mutex()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var cachedGuestUuid: String? = prefs.getString(KEY_GUEST_UUID, null)

    private val _shouldShowSignInReminder = MutableStateFlow(false)
    val shouldShowSignInReminder: StateFlow<Boolean> = _shouldShowSignInReminder.asStateFlow()

    private val _migrationStatus = MutableStateFlow<GuestMigrationStatus>(GuestMigrationStatus.Idle)
    val migrationStatus: StateFlow<GuestMigrationStatus> = _migrationStatus.asStateFlow()

    /**
     * Fast non-blocking accessor used by passive playback callbacks so exoplayer/main paths
     * never block waiting on disk queries, while syncing consistently with Room.
     */
    fun getOrCreateGuestUuidSync(): String {
        cachedGuestUuid?.takeIf { it.isNotBlank() }?.let { return it }
        synchronized(this) {
            cachedGuestUuid?.takeIf { it.isNotBlank() }?.let { return it }
            val existingPref = prefs.getString(KEY_GUEST_UUID, null)?.takeIf { it.isNotBlank() }
            val resolved = existingPref ?: "guest_${UUID.randomUUID()}"
            val now = clockMs()
            val createdAt = prefs.getLong(KEY_GUEST_CREATED_AT, 0L).takeIf { it > 0L } ?: now
            prefs.edit()
                .putString(KEY_GUEST_UUID, resolved)
                .putLong(KEY_GUEST_CREATED_AT, createdAt)
                .apply()
            cachedGuestUuid = resolved
            return resolved
        }
    }

    suspend fun getOrCreateGuestUuid(): String = stateMutex.withLock {
        withContext(Dispatchers.IO) {
            ensureGuestStateLocked().guestUuid
        }
    }

    suspend fun getCandidateGuestIds(): List<String> = stateMutex.withLock {
        withContext(Dispatchers.IO) {
            candidateGuestIdsLocked()
        }
    }

    suspend fun evaluateReminderEligibility(
        isAuthenticated: Boolean,
        hasRecordedEventsOverride: Boolean? = null
    ): Boolean = stateMutex.withLock {
        if (isAuthenticated) {
            _shouldShowSignInReminder.value = false
            return@withLock false
        }
        val (eligible, _, _) = withContext(Dispatchers.IO) {
            val state = ensureGuestStateLocked()
            val hasEvents = hasRecordedEventsOverride
                ?: (musicDao.getGuestListeningEventCount(candidateGuestIdsLocked()) > 0)
            val anchorMs = maxOf(state.createdAtMs, state.lastSignInReminderAtMs)
            val elapsedMs = (clockMs() - anchorMs).coerceAtLeast(0L)
            Triple(hasEvents && elapsedMs >= SEVEN_DAYS_MS, state, hasEvents)
        }
        _shouldShowSignInReminder.value = eligible
        eligible
    }

    suspend fun dismissSignInReminder() = stateMutex.withLock {
        _shouldShowSignInReminder.value = false
        withContext(Dispatchers.IO) {
            val current = ensureGuestStateLocked()
            val updated = current.copy(
                lastSignInReminderAtMs = clockMs(),
                reminderDismissCount = current.reminderDismissCount + 1
            )
            musicDao.upsertGuestAnalyticsState(updated)
        }
    }

    suspend fun onAuthenticatedUserSignedIn(authenticatedUid: String): GuestMigrationOutcome {
        if (isGuestId(authenticatedUid)) {
            evaluateReminderEligibility(isAuthenticated = false)
            return GuestMigrationOutcome.AuthRequired
        }
        _shouldShowSignInReminder.value = false
        stateMutex.withLock {
            withContext(Dispatchers.IO) {
                val current = ensureGuestStateLocked()
                musicDao.upsertGuestAnalyticsState(
                    current.copy(lastSignInReminderAtMs = clockMs())
                )
            }
        }
        return migrateGuestDataIfNeeded(authenticatedUid)
    }

    suspend fun onUserSignedOut() {
        _migrationStatus.value = GuestMigrationStatus.Idle
        evaluateReminderEligibility(isAuthenticated = false)
    }

    suspend fun migrateGuestDataIfNeeded(authenticatedUid: String): GuestMigrationOutcome = migrationMutex.withLock {
        val uid = authenticatedUid.trim()
        if (isGuestId(uid)) {
            return@withLock GuestMigrationOutcome.AuthRequired
        }

        return@withLock withContext(Dispatchers.IO) {
            val guestIds = getCandidateGuestIds()
            val initialTotal = musicDao.getGuestListeningEventCount(guestIds)
            if (initialTotal <= 0) {
                return@withContext GuestMigrationOutcome.NothingToMigrate
            }

            if (!isConfiguredProvider()) {
                return@withContext GuestMigrationOutcome.NotConfigured
            }
            val baseUrl = supabaseUrlProvider().trimEnd('/')
            val anonKey = supabaseAnonKeyProvider()
            if (baseUrl.isBlank() || anonKey.isBlank()) {
                return@withContext GuestMigrationOutcome.NotConfigured
            }

            _migrationStatus.value = GuestMigrationStatus.Migrating(initialTotal)

            var refreshedToken = false
            var idToken = tokenProvider(false)?.takeIf { it.isNotBlank() }
            if (idToken == null) {
                idToken = tokenProvider(true)?.takeIf { it.isNotBlank() }
                refreshedToken = true
            }
            if (idToken == null) {
                val msg = "Firebase authentication token unavailable for migration"
                _migrationStatus.value = GuestMigrationStatus.Failed(msg)
                return@withContext GuestMigrationOutcome.RetryableFailure(msg, httpCode = 401)
            }

            var totalMigrated = 0
            val canonicalGuestId = ensureGuestStateLocked().guestUuid
            var failure: GuestMigrationOutcome.RetryableFailure? = null

            while (true) {
                val pendingGuestEvents = musicDao.getGuestListeningEvents(guestIds, limit = 100)
                if (pendingGuestEvents.isEmpty()) break

                val sourceGuestGroupId = pendingGuestEvents.first().userId.ifBlank { canonicalGuestId }
                val chunk = pendingGuestEvents.filter { it.userId == sourceGuestGroupId }.ifEmpty { pendingGuestEvents }

                val eventsJson = JSONArray()
                chunk.forEach { ev ->
                    eventsJson.put(ListeningAnalyticsRepository.eventToJson(ev))
                }

                val bodyString = JSONObject()
                    .put("action", "migrate_guest_events")
                    .put("guest_user_id", sourceGuestGroupId)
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

                fun handleResponse(resp: okhttp3.Response): Pair<Boolean, GuestMigrationOutcome.RetryableFailure?> {
                    val rawBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                    val parsed = runCatching { if (rawBody.isNotBlank()) JSONObject(rawBody) else null }.getOrNull()
                    val okFlag = parsed?.optBoolean("ok", false) == true
                    if (resp.isSuccessful && okFlag) {
                        return true to null
                    }
                    val errMsg = parsed?.optString("error")?.takeIf { it.isNotBlank() }
                        ?: rawBody.take(160).ifBlank { "HTTP ${resp.code}" }
                    return false to GuestMigrationOutcome.RetryableFailure("HTTP ${resp.code}: $errMsg", resp.code)
                }

                var succeeded = false
                var chunkFailure: GuestMigrationOutcome.RetryableFailure? = null
                try {
                    httpClient.newCall(buildRequest(idToken!!)).execute().use { resp ->
                        if (resp.code == 401 && !refreshedToken) {
                            refreshedToken = true
                            val refreshed = tokenProvider(true)?.takeIf { it.isNotBlank() }
                            if (refreshed != null) {
                                idToken = refreshed
                                httpClient.newCall(buildRequest(refreshed)).execute().use { retryResp ->
                                    val (ok, fail) = handleResponse(retryResp)
                                    succeeded = ok
                                    chunkFailure = fail
                                }
                            } else {
                                chunkFailure = GuestMigrationOutcome.RetryableFailure("HTTP 401 token refresh failed", 401)
                            }
                        } else {
                            val (ok, fail) = handleResponse(resp)
                            succeeded = ok
                            chunkFailure = fail
                        }
                    }
                } catch (t: Throwable) {
                    chunkFailure = GuestMigrationOutcome.RetryableFailure(t.message ?: "Network error", null)
                }

                if (succeeded) {
                    musicDao.finalizeMigratedGuestBatch(
                        eventIds = chunk.map { it.eventId },
                        sessionIds = chunk.map { it.sessionId }.distinct(),
                        authenticatedUid = uid,
                        updatedAtMs = clockMs()
                    )
                    totalMigrated += chunk.size
                } else {
                    failure = chunkFailure ?: GuestMigrationOutcome.RetryableFailure("Guest migration failed")
                    break
                }
            }

            if (totalMigrated > 0) {
                stateMutex.withLock {
                    val current = ensureGuestStateLocked()
                    musicDao.upsertGuestAnalyticsState(
                        current.copy(
                            lastMigratedToUid = uid,
                            lastMigratedAtMs = clockMs(),
                            totalMigratedEvents = current.totalMigratedEvents + totalMigrated
                        )
                    )
                }
            }

            if (failure != null) {
                Log.w(TAG, "Guest migration deferred: ${failure!!.reason} (migrated=$totalMigrated)")
                _migrationStatus.value = GuestMigrationStatus.Failed(failure!!.reason)
                return@withContext failure!!
            }

            Log.i(TAG, "Guest migration completed cleanly: $totalMigrated events moved to $uid")
            _migrationStatus.value = GuestMigrationStatus.Completed(totalMigrated)
            GuestMigrationOutcome.Migrated(totalMigrated)
        }
    }

    private suspend fun ensureGuestStateLocked(): GuestAnalyticsStateEntity {
        val existingDb = musicDao.getGuestAnalyticsState()
        if (existingDb != null && existingDb.guestUuid.isNotBlank()) {
            cachedGuestUuid = existingDb.guestUuid
            prefs.edit()
                .putString(KEY_GUEST_UUID, existingDb.guestUuid)
                .putLong(KEY_GUEST_CREATED_AT, existingDb.createdAtMs)
                .apply()
            return existingDb
        }
        val prefUuid = prefs.getString(KEY_GUEST_UUID, null)?.takeIf { it.isNotBlank() }
        val resolvedUuid = prefUuid ?: "guest_${UUID.randomUUID()}"
        val resolvedCreated = prefs.getLong(KEY_GUEST_CREATED_AT, 0L).takeIf { it > 0L } ?: clockMs()
        val created = GuestAnalyticsStateEntity(
            id = 1,
            guestUuid = resolvedUuid,
            createdAtMs = resolvedCreated
        )
        musicDao.upsertGuestAnalyticsState(created)
        cachedGuestUuid = resolvedUuid
        prefs.edit()
            .putString(KEY_GUEST_UUID, resolvedUuid)
            .putLong(KEY_GUEST_CREATED_AT, resolvedCreated)
            .apply()
        return created
    }

    private suspend fun candidateGuestIdsLocked(): List<String> {
        val state = ensureGuestStateLocked()
        return linkedSetOf(
            state.guestUuid,
            ListeningAnalyticsTracker.LOCAL_GUEST_USER_ID
        ).apply {
            prefs.getString(KEY_GUEST_UUID, null)?.takeIf { it.isNotBlank() }?.let(::add)
        }.toList()
    }
}
