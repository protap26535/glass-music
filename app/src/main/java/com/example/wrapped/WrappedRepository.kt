package com.example.wrapped

import android.content.Context
import android.util.Log
import com.example.data.MusicDao
import com.example.data.MusicRepository
import com.example.data.OnlineArtist
import com.example.data.Song
import com.example.data.SongSourceType
import com.example.data.SupabaseApiClient
import com.example.data.SupabaseConfig
import com.example.data.WrappedSnapshotCacheEntity
import com.example.firebase.FirebaseManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class WrappedUnavailableException(
    val code: String,
    val isExpired: Boolean,
    override val message: String
) : IllegalStateException(message)

/**
 * Coordinates Wrapped cloud synchronization (`wrapped-api` Edge Function),
 * Room offline cache & fallback computation, Wrapped History, Admin settings,
 * and idempotent Wrapped playlist creation inside existing Room playlists.
 *
 * Availability guarantee:
 * - Syncs authoritative server time (`server_now_epoch_ms` + HTTP `Date` fallback).
 * - Never serves expired, Q4, monthly, or archived Wrapped reports.
 * - Keeps continuous listening event sync & analytics running 365 days/year.
 */
class WrappedRepository(
    private val context: Context,
    private val musicDao: MusicDao,
    private val musicRepository: MusicRepository,
    val analyticsRepository: ListeningAnalyticsRepository = ListeningAnalyticsRepository(context, musicDao),
    private val httpClient: OkHttpClient = SupabaseApiClient.sharedHttpClient,
    private val guestMigrationManager: GuestDataMigrationManager? = null,
    private val tokenProvider: suspend (Boolean) -> String? = { forceRefresh ->
        FirebaseManager.getCurrentUserIdToken(forceRefresh = forceRefresh)
    },
    private val supabaseUrlProvider: () -> String = { SupabaseConfig.getSupabaseUrl() },
    private val supabaseAnonKeyProvider: () -> String = { SupabaseConfig.getSupabaseAnonKey() },
    private val isConfiguredProvider: () -> Boolean = { SupabaseConfig.isConfigured() }
) {
    companion object {
        private const val TAG = "WRAPPED_PIPELINE"
        private const val EDGE_FUNCTION_PATH = "/functions/v1/wrapped-api"
    }

    private suspend fun resolveEffectiveUserId(userId: String?): String {
        val clean = userId?.trim()?.takeIf { it.isNotBlank() }
        if (clean != null && !GuestDataMigrationManager.isGuestId(clean)) {
            return clean
        }
        return guestMigrationManager?.getOrCreateGuestUuid()
            ?: clean
            ?: ListeningAnalyticsTracker.LOCAL_GUEST_USER_ID
    }

    private suspend fun queryEventsInRangeForActor(
        effectiveUid: String,
        startMs: Long,
        endMs: Long
    ): List<com.example.data.ListeningEventEntity> {
        if (!GuestDataMigrationManager.isGuestId(effectiveUid)) {
            return musicDao.getListeningEventsInRange(effectiveUid, startMs, endMs)
        }
        val ids = guestMigrationManager?.getCandidateGuestIds()
            ?.plus(effectiveUid)
            ?.distinct()
            ?: listOf(effectiveUid, ListeningAnalyticsTracker.LOCAL_GUEST_USER_ID).distinct()
        return ids.flatMap { id ->
            musicDao.getListeningEventsInRange(id, startMs, endMs)
        }
    }

    private suspend fun countEventsForActor(effectiveUid: String): Int {
        if (!GuestDataMigrationManager.isGuestId(effectiveUid)) {
            return musicDao.getListeningEventCountForUser(effectiveUid)
        }
        val ids = guestMigrationManager?.getCandidateGuestIds()
            ?.plus(effectiveUid)
            ?.distinct()
            ?: listOf(effectiveUid, ListeningAnalyticsTracker.LOCAL_GUEST_USER_ID).distinct()
        return musicDao.getGuestListeningEventCount(ids)
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun wrappedApiUrl(): String? {
        if (!isConfiguredProvider()) return null
        val base = supabaseUrlProvider().trimEnd('/')
        if (base.isBlank()) return null
        return "$base$EDGE_FUNCTION_PATH"
    }

    private suspend fun postWrappedApi(
        payload: JSONObject,
        requireFirebaseAuth: Boolean
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val url = wrappedApiUrl() ?: return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
        val anonKey = supabaseAnonKeyProvider()
        var idToken = tokenProvider(false)
        if (requireFirebaseAuth && idToken.isNullOrBlank()) {
            idToken = tokenProvider(true)
        }
        if (requireFirebaseAuth && idToken.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException("Sign in required for cloud sync"))
        }

        val payloadString = payload.toString()

        fun buildReq(token: String?): Request {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("apikey", anonKey)
                .header("Authorization", "Bearer $anonKey")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .post(payloadString.toRequestBody(jsonMediaType))
            if (!token.isNullOrBlank()) {
                reqBuilder.header("X-Firebase-Auth", token)
            }
            return reqBuilder.build()
        }

        val actionName = payload.optString("action", "unknown")

        fun executeAndParse(req: Request): Pair<Int, Result<JSONObject>> {
            return httpClient.newCall(req).execute().use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                val json = try {
                    if (rawBody.isNotBlank()) JSONObject(rawBody) else JSONObject()
                } catch (_: Throwable) {
                    JSONObject().put("raw", rawBody)
                }

                // Always extract server time (even on 403/410) to defeat device clock tampering
                val serverMs = json.optLong("server_now_epoch_ms", 0L).takeIf { it > 1_600_000_000_000L }
                    ?: resp.header("Date")?.let { rawDate ->
                        runCatching {
                            ZonedDateTime.parse(rawDate, DateTimeFormatter.RFC_1123_DATE_TIME)
                                .toInstant()
                                .toEpochMilli()
                        }.getOrNull()
                    }
                if (serverMs != null) {
                    WrappedScheduleManager.syncServerTime(serverMs)
                }

                if (resp.isSuccessful) {
                    Log.d(TAG, "wrapped-api action='$actionName' HTTP ${resp.code} OK")
                    resp.code to Result.success(json)
                } else {
                    val code = json.optString("code", "").trim()
                    val errMsg = json.optString("error").ifBlank { "HTTP ${resp.code}" }
                    Log.w(TAG, "wrapped-api action='$actionName' HTTP ${resp.code} code='$code' error: $errMsg")
                    val err: Throwable = if (resp.code == 403 || resp.code == 410 || code.startsWith("WRAPPED_")) {
                        val expired = resp.code == 410 ||
                            json.optBoolean("expired", false) ||
                            code == "WRAPPED_EXPIRED"
                        WrappedUnavailableException(
                            code = code.ifBlank { if (expired) "WRAPPED_EXPIRED" else "WRAPPED_NOT_AVAILABLE" },
                            isExpired = expired,
                            message = errMsg
                        )
                    } else {
                        IllegalStateException(errMsg)
                    }
                    resp.code to Result.failure(err)
                }
            }
        }

        try {
            val (code, firstResult) = executeAndParse(buildReq(idToken))
            if (code == 401 && !idToken.isNullOrBlank()) {
                val refreshed = tokenProvider(true)
                if (!refreshed.isNullOrBlank()) {
                    return@withContext executeAndParse(buildReq(refreshed)).second
                }
            }
            firstResult
        } catch (t: Throwable) {
            Log.w(TAG, "wrapped-api action='$actionName' exception: ${t.message}")
            Result.failure(t)
        }
    }

    suspend fun syncPendingEvents(userId: String?): Int = analyticsRepository.syncPendingEvents(userId)

    suspend fun evictExpiredWrappedSnapshotsCache() = withContext(Dispatchers.IO) {
        val status = WrappedScheduleManager.getPublicationStatus()
        val active = status.activeWindow
        if (!status.isAnyWrappedAvailable || active == null) {
            musicDao.deleteAllWrappedSnapshotsCache()
        } else {
            musicDao.deleteWrappedSnapshotsCacheOutsideActive(
                activeKey = active.periodKey,
                activeType = active.periodType.wireValue
            )
        }
    }

    suspend fun fetchAuthoritativePublicationStatus(): Result<WrappedPublicationStatus> = withContext(Dispatchers.IO) {
        postWrappedApi(
            payload = JSONObject().put("action", "get_publication_status"),
            requireFirebaseAuth = false
        ).map { json ->
            val serverNowMs = json.optLong("server_now_epoch_ms", 0L)
                .takeIf { it > 1_600_000_000_000L }
                ?: WrappedScheduleManager.currentAuthoritativeEpochMs()
            WrappedScheduleManager.syncServerTime(serverNowMs)
            WrappedScheduleManager.getPublicationStatus(
                nowEpochMs = serverNowMs,
                isServerTimeVerified = true
            )
        }
    }

    private fun buildUnavailableException(window: WrappedWindowInfo): WrappedUnavailableException {
        val nowMs = WrappedScheduleManager.currentAuthoritativeEpochMs()
        val expired = nowMs >= window.expiresAtEpochMs
        @Suppress("DEPRECATION")
        val code = when {
            window.periodType == WrappedPeriodType.MONTHLY -> "WRAPPED_PERIOD_DISABLED"
            expired -> "WRAPPED_EXPIRED"
            else -> "WRAPPED_NOT_AVAILABLE"
        }
        val msg = if (expired) {
            "${window.displayTitle} has expired and is no longer available."
        } else {
            "${window.displayTitle} is not currently available."
        }
        return WrappedUnavailableException(code = code, isExpired = expired, message = msg)
    }

    suspend fun loadWrappedRecap(
        window: WrappedWindowInfo,
        userId: String?,
        displayName: String,
        onlineArtists: List<OnlineArtist>,
        knownSongs: List<Song>,
        forceRefresh: Boolean = false
    ): WrappedCombinedRecap = withContext(Dispatchers.IO) {
        val effectiveUid = resolveEffectiveUserId(userId)
        val isGuest = GuestDataMigrationManager.isGuestId(effectiveUid)
        val personalCacheKey = "personal|$effectiveUid|${window.periodType.wireValue}|${window.periodKey}"
        val globalCacheKey = "global|all|${window.periodType.wireValue}|${window.periodKey}"

        // Strict schedule gate before any read/cache/computation
        if (!WrappedScheduleManager.isWindowAccessibleNow(window)) {
            musicDao.deleteWrappedSnapshotCacheByKey(personalCacheKey)
            musicDao.deleteWrappedSnapshotCacheByKey(globalCacheKey)
            evictExpiredWrappedSnapshotsCache()
            throw buildUnavailableException(window)
        }

        val artistImgLookup = buildArtistImageLookup(onlineArtists)
        val songLookup = buildCatalogSongLookup(knownSongs)

        if (!isGuest) {
            syncPendingEvents(effectiveUid)
        }

        val cachedPersonalRow = musicDao.getWrappedSnapshotCache(personalCacheKey)
        val cachedGlobalRow = musicDao.getWrappedSnapshotCache(globalCacheKey)

        var cloudPersonal: PersonalWrappedData? = null
        var cloudGlobal: GlobalWrappedData? = null
        var isFromCloud = false
        var serverRejectedError: WrappedUnavailableException? = null

        if (!isGuest) {
            val res = postWrappedApi(
                payload = JSONObject().apply {
                    put("action", "get_my_wrapped")
                    put("period_type", window.periodType.wireValue)
                    put("period_year", window.periodYear)
                    if (window.periodQuarter != null) {
                        put("period_quarter", window.periodQuarter)
                        put("period_month", window.periodQuarter)
                    } else if (window.periodMonth != null) {
                        put("period_month", window.periodMonth)
                    }
                    put("force", forceRefresh)
                },
                requireFirebaseAuth = true
            )
            if (res.isSuccess) {
                // Re-verify accessibility after syncing server clock
                if (!WrappedScheduleManager.isWindowAccessibleNow(window)) {
                    musicDao.deleteWrappedSnapshotCacheByKey(personalCacheKey)
                    musicDao.deleteWrappedSnapshotCacheByKey(globalCacheKey)
                    evictExpiredWrappedSnapshotsCache()
                    throw buildUnavailableException(window)
                }
                val json = res.getOrNull()
                val pObj = json?.optJSONObject("personal_snapshot")
                val gObj = json?.optJSONObject("global_snapshot")
                val twinObj = json?.optJSONObject("audio_twin")
                if (pObj != null) {
                    isFromCloud = true
                    val parsedP = WrappedAnalyticsCalculator.parsePersonalSnapshotJson(
                        snapshotObj = pObj,
                        displayNameFallback = displayName,
                        linkedPlaylistId = cachedPersonalRow?.linkedPlaylistId,
                        artistImageLookup = artistImgLookup,
                        catalogSongLookup = songLookup,
                        audioTwinOverride = twinObj
                    )
                    cloudPersonal = parsedP
                    musicDao.upsertWrappedSnapshotCache(
                        WrappedSnapshotCacheEntity(
                            cacheKey = personalCacheKey,
                            userId = effectiveUid,
                            scope = "personal",
                            periodType = parsedP.periodType.wireValue,
                            periodKey = parsedP.periodKey,
                            periodYear = parsedP.periodYear,
                            periodMonth = parsedP.periodQuarter ?: parsedP.periodMonth,
                            isArchived = false,
                            isImmutable = false,
                            linkedPlaylistId = parsedP.linkedPlaylistId ?: cachedPersonalRow?.linkedPlaylistId,
                            payloadJson = WrappedAnalyticsCalculator.serializePersonalToJson(parsedP).toString()
                        )
                    )
                }
                if (gObj != null) {
                    val parsedG = WrappedAnalyticsCalculator.parseGlobalSnapshotJson(
                        snapshotObj = gObj,
                        artistImageLookup = artistImgLookup,
                        catalogSongLookup = songLookup
                    )
                    cloudGlobal = parsedG
                    musicDao.upsertWrappedSnapshotCache(
                        WrappedSnapshotCacheEntity(
                            cacheKey = globalCacheKey,
                            userId = "all",
                            scope = "global",
                            periodType = parsedG.periodType.wireValue,
                            periodKey = parsedG.periodKey,
                            periodYear = parsedG.periodYear,
                            periodMonth = parsedG.periodQuarter ?: parsedG.periodMonth,
                            isArchived = false,
                            isImmutable = false,
                            linkedPlaylistId = null,
                            payloadJson = WrappedAnalyticsCalculator.serializeGlobalToJson(parsedG).toString()
                        )
                    )
                }
            } else {
                val err = res.exceptionOrNull()
                if (err is WrappedUnavailableException) {
                    serverRejectedError = err
                }
            }
        }

        if (serverRejectedError != null) {
            musicDao.deleteWrappedSnapshotCacheByKey(personalCacheKey)
            musicDao.deleteWrappedSnapshotCacheByKey(globalCacheKey)
            evictExpiredWrappedSnapshotsCache()
            throw serverRejectedError
        }

        if (cloudGlobal == null) {
            val gRes = postWrappedApi(
                payload = JSONObject().apply {
                    put("action", "get_global_wrapped")
                    put("period_type", window.periodType.wireValue)
                    put("period_year", window.periodYear)
                    if (window.periodQuarter != null) {
                        put("period_quarter", window.periodQuarter)
                        put("period_month", window.periodQuarter)
                    } else if (window.periodMonth != null) {
                        put("period_month", window.periodMonth)
                    }
                },
                requireFirebaseAuth = false
            )
            if (gRes.isFailure) {
                val gErr = gRes.exceptionOrNull()
                if (gErr is WrappedUnavailableException) {
                    musicDao.deleteWrappedSnapshotCacheByKey(personalCacheKey)
                    musicDao.deleteWrappedSnapshotCacheByKey(globalCacheKey)
                    evictExpiredWrappedSnapshotsCache()
                    throw gErr
                }
            } else {
                if (!WrappedScheduleManager.isWindowAccessibleNow(window)) {
                    musicDao.deleteWrappedSnapshotCacheByKey(personalCacheKey)
                    musicDao.deleteWrappedSnapshotCacheByKey(globalCacheKey)
                    evictExpiredWrappedSnapshotsCache()
                    throw buildUnavailableException(window)
                }
                gRes.getOrNull()?.optJSONObject("snapshot")?.let { gObj ->
                    val parsedG = WrappedAnalyticsCalculator.parseGlobalSnapshotJson(
                        snapshotObj = gObj,
                        artistImageLookup = artistImgLookup,
                        catalogSongLookup = songLookup
                    )
                    cloudGlobal = parsedG
                    musicDao.upsertWrappedSnapshotCache(
                        WrappedSnapshotCacheEntity(
                            cacheKey = globalCacheKey,
                            userId = "all",
                            scope = "global",
                            periodType = parsedG.periodType.wireValue,
                            periodKey = parsedG.periodKey,
                            periodYear = parsedG.periodYear,
                            periodMonth = parsedG.periodQuarter ?: parsedG.periodMonth,
                            isArchived = false,
                            isImmutable = false,
                            linkedPlaylistId = null,
                            payloadJson = WrappedAnalyticsCalculator.serializeGlobalToJson(parsedG).toString()
                        )
                    )
                }
            }
            if (cloudGlobal == null && !forceRefresh && cachedGlobalRow != null && WrappedScheduleManager.isWindowAccessibleNow(window)) {
                cloudGlobal = runCatching {
                    WrappedAnalyticsCalculator.parseGlobalSnapshotJson(
                        snapshotObj = JSONObject(cachedGlobalRow.payloadJson),
                        artistImageLookup = artistImgLookup,
                        catalogSongLookup = songLookup
                    )
                }.getOrNull()
            }
        }

        // Active-window offline/guest fallback ONLY when window is verified active right now
        if (!WrappedScheduleManager.isWindowAccessibleNow(window)) {
            musicDao.deleteWrappedSnapshotCacheByKey(personalCacheKey)
            musicDao.deleteWrappedSnapshotCacheByKey(globalCacheKey)
            evictExpiredWrappedSnapshotsCache()
            throw buildUnavailableException(window)
        }

        if (cloudPersonal == null && !forceRefresh && cachedPersonalRow != null) {
            cloudPersonal = runCatching {
                WrappedAnalyticsCalculator.parsePersonalSnapshotJson(
                    snapshotObj = JSONObject(cachedPersonalRow.payloadJson),
                    displayNameFallback = displayName,
                    linkedPlaylistId = cachedPersonalRow.linkedPlaylistId,
                    artistImageLookup = artistImgLookup,
                    catalogSongLookup = songLookup
                )
            }.getOrNull()
        }

        var finalPersonal = cloudPersonal?.let { WrappedDataValidator.validatePersonalWrapped(it) }
        val localCount = countEventsForActor(effectiveUid)
        if (finalPersonal == null || (finalPersonal.isEmpty && localCount > 0)) {
            val prevWindow = previousWindowFor(window)
            val eventsInWindow = queryEventsInRangeForActor(
                effectiveUid, window.windowStartEpochMs, window.windowEndEpochMs
            )
            val prevEvents = queryEventsInRangeForActor(
                effectiveUid, prevWindow.windowStartEpochMs, prevWindow.windowEndEpochMs
            )
            val priorEvents = queryEventsInRangeForActor(
                effectiveUid, 0L, window.windowStartEpochMs
            ).filter { it.isQualifiedPlay }
            val priorIds = priorEvents.mapTo(hashSetOf()) { it.songId }
            val priorPaths = priorEvents.mapTo(hashSetOf()) { it.songPath }
            val priorArtists = priorEvents.mapTo(hashSetOf()) { it.artistName.trim().lowercase(Locale.ROOT) }
            val priorAlbums = priorEvents.mapTo(hashSetOf()) { it.albumName.trim().lowercase(Locale.ROOT) }
            val priorGenres = priorEvents.mapTo(hashSetOf()) { it.genre.trim().lowercase(Locale.ROOT) }

            val localPersonal = WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
                userId = effectiveUid,
                displayName = displayName,
                window = window,
                eventsInWindow = eventsInWindow,
                previousWindowEvents = prevEvents,
                priorHeardSongIds = priorIds,
                priorHeardSongPaths = priorPaths,
                artistImageLookup = artistImgLookup,
                catalogSongLookup = songLookup,
                priorArtists = priorArtists,
                priorAlbums = priorAlbums,
                priorGenres = priorGenres
            )
            if (finalPersonal == null || (!localPersonal.isEmpty && finalPersonal.isEmpty)) {
                finalPersonal = localPersonal.copy(
                    linkedPlaylistId = cachedPersonalRow?.linkedPlaylistId ?: finalPersonal?.linkedPlaylistId,
                    linkedPlaylistName = finalPersonal?.linkedPlaylistName
                )
                musicDao.upsertWrappedSnapshotCache(
                    WrappedSnapshotCacheEntity(
                        cacheKey = personalCacheKey,
                        userId = effectiveUid,
                        scope = "personal",
                        periodType = finalPersonal.periodType.wireValue,
                        periodKey = finalPersonal.periodKey,
                        periodYear = finalPersonal.periodYear,
                        periodMonth = finalPersonal.periodQuarter ?: finalPersonal.periodMonth,
                        isArchived = false,
                        isImmutable = false,
                        linkedPlaylistId = finalPersonal.linkedPlaylistId,
                        payloadJson = WrappedAnalyticsCalculator.serializePersonalToJson(finalPersonal).toString()
                    )
                )
            }
        }

        // Auto-create / update Wrapped playlist non-destructively with Top 20 tracks
        if (finalPersonal != null && !finalPersonal.isEmpty && finalPersonal.topSongs.isNotEmpty()) {
            val syncedPlaylist = ensureWrappedPlaylistForSnapshot(finalPersonal, songLookup)
            if (syncedPlaylist != null) {
                finalPersonal = finalPersonal.copy(
                    linkedPlaylistId = syncedPlaylist.first,
                    linkedPlaylistName = syncedPlaylist.second
                )
                musicDao.updateWrappedLinkedPlaylist(personalCacheKey, syncedPlaylist.first)
            }
        }

        val resolvedPersonal = WrappedDataValidator.validatePersonalWrapped(
            finalPersonal ?: WrappedAnalyticsCalculator.computePersonalFromLocalEvents(
                userId = effectiveUid,
                displayName = displayName,
                window = window,
                eventsInWindow = emptyList(),
                previousWindowEvents = emptyList(),
                priorHeardSongIds = emptySet(),
                priorHeardSongPaths = emptySet()
            )
        )
        val comparison = WrappedAnalyticsCalculator.computePersonalVsGlobalComparison(resolvedPersonal, cloudGlobal)
        Log.i(
            TAG,
            "Wrapped snapshot ready: period=${resolvedPersonal.periodType.wireValue}/${resolvedPersonal.periodKey}, fromCloud=$isFromCloud, plays=${resolvedPersonal.totalQualifiedPlays}, listenMs=${resolvedPersonal.totalListenMs}, topSongs=${resolvedPersonal.topSongs.size}"
        )

        WrappedCombinedRecap(
            personal = resolvedPersonal,
            global = cloudGlobal,
            personalVsGlobal = comparison,
            isFromCloud = isFromCloud
        )
    }

    suspend fun ensureWrappedPlaylistForSnapshot(
        personal: PersonalWrappedData,
        catalogSongLookup: Map<String, Song>
    ): Pair<Long, String>? = withContext(Dispatchers.IO) {
        if (personal.topSongs.isEmpty()) return@withContext null
        val playlistName = if (personal.periodType == WrappedPeriodType.YEARLY) {
            "Your Top Songs ${personal.periodYear}"
        } else {
            val shortTitle = personal.displayTitle.removeSuffix(" Wrapped")
            "Your Top Songs ($shortTitle)"
        }

        val heroCover = personal.topSongs.firstNotNullOfOrNull { it.artworkUri?.takeIf(String::isNotBlank) }
        val existing = musicRepository.getPlaylistByName(playlistName)
        val playlistId = if (existing != null) {
            if (existing.coverPath.isNullOrBlank() && !heroCover.isNullOrBlank()) {
                musicRepository.updatePlaylistCover(existing.id, heroCover)
            }
            existing.id
        } else {
            val createdId = musicRepository.createPlaylist(playlistName, heroCover)
            if (createdId <= 0L) return@withContext null
            createdId
        }

        personal.topSongs.take(20).forEach { topSong ->
            val resolvedSong = catalogSongLookup[topSong.songId] ?: catalogSongLookup[topSong.songPath] ?: Song(
                path = topSong.songPath.ifBlank { topSong.audioUrl ?: topSong.songId },
                title = topSong.title,
                artist = topSong.artistName,
                duration = topSong.trackDurationMs,
                album = topSong.albumName,
                year = personal.periodYear,
                genre = topSong.genre,
                artworkUri = topSong.artworkUri,
                sourceType = if (topSong.isOnline) SongSourceType.ONLINE else SongSourceType.LOCAL,
                id = topSong.songId,
                audioUrl = topSong.audioUrl,
                isPublished = true,
                artistId = topSong.artistId
            )
            musicRepository.addSongToPlaylist(playlistId, resolvedSong, allowDuplicate = false)
        }

        playlistId to playlistName
    }

    /**
     * Zero-archive policy: returns ONLY currently active Wrapped items (empty outside active windows).
     */
    suspend fun loadWrappedHistory(
        userId: String?,
        displayName: String,
        onlineArtists: List<OnlineArtist>,
        knownSongs: List<Song>
    ): List<WrappedHistoryItem> = withContext(Dispatchers.IO) {
        evictExpiredWrappedSnapshotsCache()
        val initialStatus = WrappedScheduleManager.getPublicationStatus()
        if (!initialStatus.isAnyWrappedAvailable) {
            return@withContext emptyList()
        }

        val effectiveUid = resolveEffectiveUserId(userId)
        val isGuest = GuestDataMigrationManager.isGuestId(effectiveUid)
        val artistImgLookup = buildArtistImageLookup(onlineArtists)
        val songLookup = buildCatalogSongLookup(knownSongs)

        if (!isGuest) {
            val cloudRes = postWrappedApi(
                payload = JSONObject().put("action", "get_wrapped_history"),
                requireFirebaseAuth = true
            )
            val err = cloudRes.exceptionOrNull()
            if (err is WrappedUnavailableException) {
                evictExpiredWrappedSnapshotsCache()
                return@withContext emptyList()
            }
            cloudRes.getOrNull()?.let { root ->
                if (!root.optBoolean("available", true)) {
                    musicDao.deleteAllWrappedSnapshotsCache()
                    return@withContext emptyList()
                }

                val pArr = root.optJSONArray("personal_snapshots") ?: JSONArray()
                for (i in 0 until pArr.length()) {
                    val obj = pArr.optJSONObject(i) ?: continue
                    val parsed = WrappedAnalyticsCalculator.parsePersonalSnapshotJson(
                        snapshotObj = obj,
                        displayNameFallback = displayName,
                        artistImageLookup = artistImgLookup,
                        catalogSongLookup = songLookup
                    )
                    val w = windowFromPersonal(parsed) ?: continue
                    if (!WrappedScheduleManager.isWindowAccessibleNow(w)) continue
                    val cacheKey = "personal|$effectiveUid|${parsed.periodType.wireValue}|${parsed.periodKey}"
                    val prevCache = musicDao.getWrappedSnapshotCache(cacheKey)
                    musicDao.upsertWrappedSnapshotCache(
                        WrappedSnapshotCacheEntity(
                            cacheKey = cacheKey,
                            userId = effectiveUid,
                            scope = "personal",
                            periodType = parsed.periodType.wireValue,
                            periodKey = parsed.periodKey,
                            periodYear = parsed.periodYear,
                            periodMonth = parsed.periodQuarter ?: parsed.periodMonth,
                            isArchived = false,
                            isImmutable = false,
                            linkedPlaylistId = prevCache?.linkedPlaylistId,
                            payloadJson = WrappedAnalyticsCalculator.serializePersonalToJson(parsed).toString()
                        )
                    )
                }

                val gArr = root.optJSONArray("global_snapshots") ?: JSONArray()
                for (i in 0 until gArr.length()) {
                    val obj = gArr.optJSONObject(i) ?: continue
                    val parsed = WrappedAnalyticsCalculator.parseGlobalSnapshotJson(
                        snapshotObj = obj,
                        artistImageLookup = artistImgLookup,
                        catalogSongLookup = songLookup
                    )
                    val w = windowFromGlobal(parsed) ?: continue
                    if (!WrappedScheduleManager.isWindowAccessibleNow(w)) continue
                    val cacheKey = "global|all|${parsed.periodType.wireValue}|${parsed.periodKey}"
                    musicDao.upsertWrappedSnapshotCache(
                        WrappedSnapshotCacheEntity(
                            cacheKey = cacheKey,
                            userId = "all",
                            scope = "global",
                            periodType = parsed.periodType.wireValue,
                            periodKey = parsed.periodKey,
                            periodYear = parsed.periodYear,
                            periodMonth = parsed.periodQuarter ?: parsed.periodMonth,
                            isArchived = false,
                            isImmutable = false,
                            linkedPlaylistId = null,
                            payloadJson = WrappedAnalyticsCalculator.serializeGlobalToJson(parsed).toString()
                        )
                    )
                }
            }
        }

        evictExpiredWrappedSnapshotsCache()
        val cachedRows = musicDao.getWrappedSnapshotsHistoryCache(effectiveUid)
        cachedRows.mapNotNull { row ->
            runCatching {
                val obj = JSONObject(row.payloadJson)
                if (row.scope == "personal") {
                    val parsed = WrappedAnalyticsCalculator.parsePersonalSnapshotJson(
                        snapshotObj = obj,
                        displayNameFallback = displayName,
                        linkedPlaylistId = row.linkedPlaylistId,
                        artistImageLookup = artistImgLookup,
                        catalogSongLookup = songLookup
                    )
                    val w = windowFromPersonal(parsed) ?: return@mapNotNull null
                    if (!WrappedScheduleManager.isWindowAccessibleNow(w)) return@mapNotNull null
                    WrappedHistoryItem(
                        id = row.cacheKey,
                        scope = "personal",
                        periodType = parsed.periodType,
                        periodKey = parsed.periodKey,
                        periodYear = parsed.periodYear,
                        periodMonth = parsed.periodQuarter ?: parsed.periodMonth,
                        displayTitle = parsed.displayTitle,
                        subtitle = "Active Personal Wrapped",
                        totalListenMs = parsed.totalListenMs,
                        totalPlays = parsed.totalQualifiedPlays,
                        topTitle = parsed.topSongs.firstOrNull()?.title,
                        topArtist = parsed.topArtists.firstOrNull()?.artistName,
                        heroArtworkUri = parsed.topSongs.firstOrNull()?.artworkUri ?: parsed.topArtists.firstOrNull()?.imageUrl,
                        isArchived = false,
                        isSufficientData = !parsed.isEmpty,
                        linkedPlaylistId = parsed.linkedPlaylistId,
                        periodQuarter = parsed.periodQuarter
                    )
                } else {
                    val parsed = WrappedAnalyticsCalculator.parseGlobalSnapshotJson(
                        snapshotObj = obj,
                        artistImageLookup = artistImgLookup,
                        catalogSongLookup = songLookup
                    )
                    val w = windowFromGlobal(parsed) ?: return@mapNotNull null
                    if (!WrappedScheduleManager.isWindowAccessibleNow(w)) return@mapNotNull null
                    WrappedHistoryItem(
                        id = row.cacheKey,
                        scope = "global",
                        periodType = parsed.periodType,
                        periodKey = parsed.periodKey,
                        periodYear = parsed.periodYear,
                        periodMonth = parsed.periodQuarter ?: parsed.periodMonth,
                        displayTitle = parsed.displayTitle,
                        subtitle = "Active Global Wrapped",
                        totalListenMs = parsed.totalListenMs,
                        totalPlays = parsed.totalQualifiedPlays,
                        topTitle = parsed.topSongs.firstOrNull()?.title,
                        topArtist = parsed.topArtists.firstOrNull()?.artistName,
                        heroArtworkUri = parsed.topSongs.firstOrNull()?.artworkUri ?: parsed.topArtists.firstOrNull()?.imageUrl,
                        isArchived = false,
                        isSufficientData = parsed.isSufficientData,
                        linkedPlaylistId = null,
                        periodQuarter = parsed.periodQuarter
                    )
                }
            }.getOrNull()
        }
    }

    private fun windowFromPersonal(p: PersonalWrappedData): WrappedWindowInfo? = when (p.periodType) {
        WrappedPeriodType.YEARLY -> WrappedScheduleManager.yearlyWindowForYear(p.periodYear)
        WrappedPeriodType.QUARTERLY -> {
            val q = (p.periodQuarter ?: p.periodMonth ?: return null)
            if (q !in 1..3) null else WrappedScheduleManager.quarterlyWindowForQuarter(p.periodYear, q)
        }
        @Suppress("DEPRECATION")
        WrappedPeriodType.MONTHLY -> null
    }

    private fun windowFromGlobal(g: GlobalWrappedData): WrappedWindowInfo? = when (g.periodType) {
        WrappedPeriodType.YEARLY -> WrappedScheduleManager.yearlyWindowForYear(g.periodYear)
        WrappedPeriodType.QUARTERLY -> {
            val q = (g.periodQuarter ?: g.periodMonth ?: return null)
            if (q !in 1..3) null else WrappedScheduleManager.quarterlyWindowForQuarter(g.periodYear, q)
        }
        @Suppress("DEPRECATION")
        WrappedPeriodType.MONTHLY -> null
    }

    suspend fun loadAdminSettings(): Result<WrappedAdminSettings> = withContext(Dispatchers.IO) {
        postWrappedApi(
            payload = JSONObject().put("action", "admin_settings").put("mode", "get"),
            requireFirebaseAuth = true
        ).map { json ->
            val s = json.optJSONObject("settings") ?: JSONObject()
            WrappedAdminSettings(
                excludeAdminFromGlobal = s.optBoolean("exclude_admin_from_global", true),
                minGlobalListeners = s.optInt("min_global_listeners", 3)
            )
        }
    }

    suspend fun updateAdminSettings(
        excludeAdminFromGlobal: Boolean,
        minGlobalListeners: Int
    ): Result<WrappedAdminSettings> = withContext(Dispatchers.IO) {
        postWrappedApi(
            payload = JSONObject()
                .put("action", "admin_settings")
                .put("mode", "update")
                .put("exclude_admin_from_global", excludeAdminFromGlobal)
                .put("min_global_listeners", minGlobalListeners.coerceAtLeast(1)),
            requireFirebaseAuth = true
        ).map { json ->
            val s = json.optJSONObject("settings") ?: JSONObject()
            WrappedAdminSettings(
                excludeAdminFromGlobal = s.optBoolean("exclude_admin_from_global", excludeAdminFromGlobal),
                minGlobalListeners = s.optInt("min_global_listeners", minGlobalListeners)
            )
        }
    }

    suspend fun triggerDueWrappedJobs(): Result<JSONObject> = withContext(Dispatchers.IO) {
        postWrappedApi(
            payload = JSONObject().put("action", "ensure_due_wrapped"),
            requireFirebaseAuth = true
        )
    }

    suspend fun loadDiagnostics(
        userId: String?,
        isAdmin: Boolean
    ): WrappedDiagnosticsSummary = withContext(Dispatchers.IO) {
        val resolvedUid = resolveEffectiveUserId(userId)
        val local = analyticsRepository.getLocalDiagnostics(resolvedUid)
        val effectiveUid = resolvedUid.takeIf { !GuestDataMigrationManager.isGuestId(it) }

        var cloudSessions: Int? = null
        var cloudEvents: Int? = null
        var cloudPersonalSnapshots: Int? = null
        var cloudActiveDays: Int? = null
        var cloudSongStats: Int? = null
        var cloudArtistStats: Int? = null
        var cloudAlbumStats: Int? = null
        var cloudGenreStats: Int? = null
        var cloudHourlyStats: Int? = null
        var adminItems: Int? = null
        var adminGlobal: Int? = null
        var recentJobs: List<String> = emptyList()

        if (effectiveUid != null) {
            postWrappedApi(
                payload = JSONObject().put("action", "get_my_sync_diagnostics"),
                requireFirebaseAuth = true
            ).getOrNull()?.optJSONObject("user_counts")?.let { uc ->
                cloudSessions = uc.optInt("listening_sessions", 0)
                cloudEvents = uc.optInt("listening_events", 0)
                cloudPersonalSnapshots = uc.optInt("personal_wrapped_snapshots", 0)
                cloudActiveDays = uc.optInt("active_days", 0)
                cloudSongStats = if (uc.has("user_song_statistics")) uc.optInt("user_song_statistics", 0) else null
                cloudArtistStats = if (uc.has("user_artist_statistics")) uc.optInt("user_artist_statistics", 0) else null
                cloudAlbumStats = if (uc.has("user_album_statistics")) uc.optInt("user_album_statistics", 0) else null
                cloudGenreStats = if (uc.has("user_genre_statistics")) uc.optInt("user_genre_statistics", 0) else null
                cloudHourlyStats = if (uc.has("user_hourly_statistics")) uc.optInt("user_hourly_statistics", 0) else null
                Log.i(
                    TAG,
                    "Cloud diagnostics: sessions=$cloudSessions events=$cloudEvents snapshots=$cloudPersonalSnapshots days=$cloudActiveDays songs=$cloudSongStats artists=$cloudArtistStats albums=$cloudAlbumStats genres=$cloudGenreStats hours=$cloudHourlyStats"
                )
            }

            if (isAdmin) {
                postWrappedApi(
                    payload = JSONObject().put("action", "admin_wrapped_diagnostics"),
                    requireFirebaseAuth = true
                ).getOrNull()?.let { adminJson ->
                    val counts = adminJson.optJSONObject("counts")
                    if (counts != null) {
                        adminItems = counts.optInt("personal_wrapped_items", 0)
                        adminGlobal = counts.optInt("global_wrapped_snapshots", 0)
                    }
                    val jobsArr = adminJson.optJSONArray("recent_jobs")
                    if (jobsArr != null) {
                        recentJobs = buildList {
                            for (i in 0 until jobsArr.length()) {
                                val j = jobsArr.optJSONObject(i) ?: continue
                                val name = j.optString("job_name", "job")
                                val period = j.optString("period_key", "")
                                val status = j.optString("status", "")
                                add("$name ($period): $status")
                            }
                        }
                    }
                }
            }
        }

        WrappedDiagnosticsSummary(
            pendingRoomEvents = local.pendingEvents,
            syncedRoomEvents = local.syncedEvents,
            totalRoomEvents = local.totalEvents,
            totalRoomSessions = local.totalSessions,
            lastSyncAtMs = local.lastSyncAtMs,
            lastSyncStatus = local.lastSyncStatus,
            cloudSessionsCount = cloudSessions,
            cloudEventsCount = cloudEvents,
            cloudPersonalSnapshotsCount = cloudPersonalSnapshots,
            cloudActiveDaysCount = cloudActiveDays,
            cloudSongStatsCount = cloudSongStats,
            cloudArtistStatsCount = cloudArtistStats,
            cloudAlbumStatsCount = cloudAlbumStats,
            cloudGenreStatsCount = cloudGenreStats,
            cloudHourlyStatsCount = cloudHourlyStats,
            adminCloudItemsCount = adminItems,
            adminCloudGlobalSnapshotsCount = adminGlobal,
            recentJobs = recentJobs,
            isRefreshing = false
        )
    }

    private fun previousWindowFor(window: WrappedWindowInfo): WrappedWindowInfo {
        return when (window.periodType) {
            WrappedPeriodType.YEARLY -> WrappedScheduleManager.yearlyWindowForYear(window.periodYear - 1)
            WrappedPeriodType.QUARTERLY -> {
                val q = (window.periodQuarter ?: window.periodMonth ?: 1).coerceIn(1, 3)
                if (q <= 1) {
                    WrappedScheduleManager.quarterlyWindowForQuarter(window.periodYear - 1, 3)
                } else {
                    WrappedScheduleManager.quarterlyWindowForQuarter(window.periodYear, q - 1)
                }
            }
            @Suppress("DEPRECATION")
            WrappedPeriodType.MONTHLY -> WrappedScheduleManager.quarterlyWindowForQuarter(window.periodYear, 1)
        }
    }

    private fun buildArtistImageLookup(artists: List<OnlineArtist>): Map<String, String> {
        val map = HashMap<String, String>(artists.size * 2)
        artists.forEach { a ->
            val url = a.imageUrl?.takeIf(String::isNotBlank) ?: return@forEach
            if (a.id.isNotBlank()) map[a.id] = url
            map[a.name.trim().lowercase(Locale.ROOT)] = url
        }
        return map
    }

    private fun buildCatalogSongLookup(songs: List<Song>): Map<String, Song> {
        val map = HashMap<String, Song>(songs.size * 2)
        songs.forEach { s ->
            if (s.id.isNotBlank()) map[s.id] = s
            if (s.path.isNotBlank()) map[s.path] = s
        }
        return map
    }
}
