package com.example.wrapped

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.MusicApplication
import com.example.data.ListeningEventEntity
import com.example.data.MusicDao
import com.example.data.Song
import com.example.data.SongSourceType
import com.example.player.MusicPlaybackManager
import com.example.player.PlaybackState
import com.example.player.PlaybackTrigger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.util.UUID

/**
 * Pure, testable playback session accumulator that measures REAL active playback time only.
 *
 * Rules:
 * - Only accumulates elapsed monotonic time while [PlaybackState.PLAYING] is active.
 * - Pause, buffering, audio focus loss, idle, error, and stopped states NEVER accumulate time.
 * - Seek jumps (seekTo forward/backward) NEVER fabricate or inflate listening duration.
 * - Qualified Play rule:
 *     standard (>30s): listenedMs >= 30_000L
 *     short (6s..30s): listenedMs >= max(3_000L, duration / 2)
 *     ultra-short (1s..5.999s): completed && listenedMs >= max(1_000L, duration / 2)
 */
class ListeningSessionAccumulator(
    private val deviceId: String = "android",
    private val elapsedClockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val wallClockMs: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() }
) {
    companion object {
        const val STANDARD_QUALIFY_MS = 30_000L
        const val MIN_NOISE_FLOOR_MS = 3_000L
        const val MIN_COMPLETED_TRACK_MS = 1_000L
        const val MAX_EVENT_LISTEN_MS = 86_400_000L

        fun computeQualifiedPlay(listenedMs: Long, trackDurationMs: Long, completed: Boolean): Boolean {
            if (listenedMs <= 0L) return false
            if (trackDurationMs > STANDARD_QUALIFY_MS) {
                return listenedMs >= STANDARD_QUALIFY_MS
            }
            if (trackDurationMs in 6_000L..STANDARD_QUALIFY_MS) {
                val threshold = (trackDurationMs / 2L).coerceAtLeast(MIN_NOISE_FLOOR_MS)
                return listenedMs >= threshold
            }
            if (trackDurationMs in 1_000L..5_999L) {
                val threshold = (trackDurationMs / 2L).coerceAtLeast(MIN_COMPLETED_TRACK_MS)
                return completed && listenedMs >= threshold
            }
            return listenedMs >= STANDARD_QUALIFY_MS || (completed && listenedMs >= MIN_NOISE_FLOOR_MS)
        }

        fun resolvePlaybackSource(song: Song): String {
            val isOnline = song.isOnline || song.sourceType == SongSourceType.ONLINE ||
                (!song.audioUrl.isNullOrBlank() && song.audioUrl.startsWith("http", ignoreCase = true))
            return if (isOnline) "online" else "local"
        }
    }

    data class LifecycleLogPoint(
        val logId: String,
        val eventType: String,
        val positionMs: Long,
        val deltaMs: Long,
        val occurredAtMs: Long
    )

    data class ActiveSessionSnapshot(
        val sessionId: String,
        val recoveryEventId: String,
        val userId: String,
        val song: Song,
        val trackDurationMs: Long,
        val startedAtWallMs: Long,
        val accumulatedMs: Long,
        val isCurrentlyPlaying: Boolean,
        val playbackContext: String = "library",
        val contextPlaylistId: String? = null,
        val contextPlaylistName: String? = null,
        val lastPositionMs: Long = 0L,
        val pauseCount: Int = 0,
        val seekCount: Int = 0,
        val bufferCount: Int = 0,
        val playbackSource: String = "online",
        val isBackground: Boolean = false,
        val interruptionCount: Int = 0,
        val errorCount: Int = 0,
        val errorReason: String? = null
    )

    private var activeSession: MutableSession? = null

    private class MutableSession(
        val sessionId: String,
        val recoveryEventId: String,
        var userId: String,
        var song: Song,
        var trackDurationMs: Long,
        val startedAtWallMs: Long,
        var playbackContext: String = "library",
        var contextPlaylistId: String? = null,
        var contextPlaylistName: String? = null,
        var playbackSource: String = "online",
        var isBackground: Boolean = false,
        var accumulatedMs: Long = 0L,
        var activePlayStartElapsedMs: Long? = null,
        var completed: Boolean = false,
        var wasSkipped: Boolean = false,
        var hadError: Boolean = false,
        var wasInterrupted: Boolean = false,
        var lastPositionMs: Long = 0L,
        var pauseCount: Int = 0,
        var seekCount: Int = 0,
        var bufferCount: Int = 0,
        var interruptionCount: Int = 0,
        var errorCount: Int = 0,
        var errorReason: String? = null,
        var replayCount: Int = 0,
        var lastObservedState: PlaybackState = PlaybackState.IDLE,
        val lifecycleLogs: MutableList<LifecycleLogPoint> = mutableListOf()
    )

    @Synchronized
    fun onTrackStarted(
        song: Song,
        userId: String,
        trackDurationMs: Long,
        isPlaying: Boolean,
        playbackContext: String = "library",
        contextPlaylistId: String? = null,
        contextPlaylistName: String? = null,
        isBackground: Boolean = false
    ): ListeningEventEntity? {
        val nowWall = wallClockMs()
        activeSession?.let { existing ->
            appendLifecycleLogLocked(
                session = existing,
                eventType = "track_change",
                positionMs = existing.lastPositionMs,
                deltaMs = 0L,
                occurredAtMs = nowWall
            )
        }
        val flushed = flushActiveSessionLocked(markCompleted = false)
        val nowElapsed = elapsedClockMs()
        val sid = idGenerator()
        val source = resolvePlaybackSource(song)
        val session = MutableSession(
            sessionId = sid,
            recoveryEventId = "${sid}_recovered",
            userId = userId,
            song = song,
            trackDurationMs = trackDurationMs.coerceAtLeast(song.duration.coerceAtLeast(0L)),
            startedAtWallMs = nowWall,
            playbackContext = playbackContext.trim().ifBlank { "library" },
            contextPlaylistId = contextPlaylistId?.takeIf { it.isNotBlank() },
            contextPlaylistName = contextPlaylistName?.takeIf { it.isNotBlank() },
            playbackSource = source,
            isBackground = isBackground,
            accumulatedMs = 0L,
            activePlayStartElapsedMs = if (isPlaying) nowElapsed else null,
            completed = false,
            lastObservedState = if (isPlaying) PlaybackState.PLAYING else PlaybackState.PAUSED
        )
        appendLifecycleLogLocked(session, "start", positionMs = 0L, deltaMs = 0L, occurredAtMs = nowWall)
        activeSession = session
        return flushed
    }

    @Synchronized
    fun onPlaybackStateChanged(
        state: PlaybackState,
        isPlaying: Boolean,
        trackDurationMs: Long,
        currentSong: Song? = null,
        userId: String? = null,
        playbackContext: String = "library",
        contextPlaylistId: String? = null,
        contextPlaylistName: String? = null,
        playbackPositionMs: Long? = null,
        trigger: PlaybackTrigger = PlaybackTrigger.UNKNOWN,
        isBackground: Boolean = false
    ) {
        val nowElapsed = elapsedClockMs()
        val nowWall = wallClockMs()
        var session = activeSession

        if (session == null && currentSong != null && userId != null && (state == PlaybackState.PLAYING || isPlaying)) {
            val sid = idGenerator()
            session = MutableSession(
                sessionId = sid,
                recoveryEventId = "${sid}_recovered",
                userId = userId,
                song = currentSong,
                trackDurationMs = trackDurationMs.coerceAtLeast(currentSong.duration.coerceAtLeast(0L)),
                startedAtWallMs = nowWall,
                playbackContext = playbackContext.trim().ifBlank { "library" },
                contextPlaylistId = contextPlaylistId?.takeIf { it.isNotBlank() },
                contextPlaylistName = contextPlaylistName?.takeIf { it.isNotBlank() },
                playbackSource = resolvePlaybackSource(currentSong),
                isBackground = isBackground,
                accumulatedMs = 0L,
                activePlayStartElapsedMs = nowElapsed,
                lastPositionMs = playbackPositionMs?.coerceAtLeast(0L) ?: 0L,
                lastObservedState = PlaybackState.PLAYING
            )
            appendLifecycleLogLocked(session, "start", positionMs = session.lastPositionMs, deltaMs = 0L, occurredAtMs = nowWall)
            activeSession = session
            return
        }

        val current = session ?: return
        if (isBackground) {
            current.isBackground = true
        }
        if (trackDurationMs > current.trackDurationMs) {
            current.trackDurationMs = trackDurationMs
        }
        if (currentSong != null && stableSongKey(currentSong) == stableSongKey(current.song)) {
            current.song = currentSong
            current.playbackSource = resolvePlaybackSource(currentSong)
        }
        if (playbackPositionMs != null && playbackPositionMs >= 0L) {
            current.lastPositionMs = playbackPositionMs
        }

        val previousState = current.lastObservedState
        val actuallyPlaying = state == PlaybackState.PLAYING && isPlaying
        if (actuallyPlaying) {
            if (current.activePlayStartElapsedMs == null) {
                current.activePlayStartElapsedMs = nowElapsed
                if (previousState == PlaybackState.BUFFERING) {
                    appendLifecycleLogLocked(current, "buffer_end", current.lastPositionMs, 0L, nowWall)
                } else if (previousState == PlaybackState.PAUSED) {
                    val resumeEventType = if (trigger == PlaybackTrigger.AUDIO_FOCUS_GAIN || current.wasInterrupted) {
                        current.wasInterrupted = false
                        "resume_after_interruption"
                    } else {
                        "resume"
                    }
                    appendLifecycleLogLocked(current, resumeEventType, current.lastPositionMs, 0L, nowWall)
                }
            }
        } else {
            val closedDelta = closeActiveSegmentLocked(current, nowElapsed)
            if (state == PlaybackState.PAUSED && previousState != PlaybackState.PAUSED) {
                current.pauseCount += 1
                if (trigger == PlaybackTrigger.AUDIO_FOCUS_LOSS) {
                    current.interruptionCount += 1
                    current.wasInterrupted = true
                    appendLifecycleLogLocked(current, "interrupted", current.lastPositionMs, closedDelta, nowWall)
                } else {
                    appendLifecycleLogLocked(current, "pause", current.lastPositionMs, closedDelta, nowWall)
                }
            } else if (state == PlaybackState.BUFFERING && previousState != PlaybackState.BUFFERING) {
                current.bufferCount += 1
                appendLifecycleLogLocked(current, "buffer_start", current.lastPositionMs, closedDelta, nowWall)
            }
        }
        current.lastObservedState = state
    }

    /**
     * Seek jumps do not modify accumulated real listening time because tracking relies
     * exclusively on active PlaybackState.PLAYING monotonic wall-elapsed intervals.
     */
    @Synchronized
    fun onSeekPerformed(positionMs: Long = 0L) {
        val current = activeSession ?: return
        current.seekCount += 1
        if (positionMs >= 0L) {
            current.lastPositionMs = positionMs
        }
        appendLifecycleLogLocked(current, "seek", current.lastPositionMs, 0L, wallClockMs())
    }

    @Synchronized
    fun onTrackReplayed(positionMs: Long = 0L) {
        val current = activeSession ?: return
        current.replayCount += 1
        if (positionMs >= 0L) {
            current.lastPositionMs = positionMs
        }
        appendLifecycleLogLocked(current, "replay", current.lastPositionMs, 0L, wallClockMs())
    }

    @Synchronized
    fun onQueueAction(actionType: String, positionMs: Long = 0L) {
        val current = activeSession ?: return
        val normalized = when (actionType.trim().lowercase()) {
            "queue_next", "next" -> "queue_next"
            "queue_previous", "previous" -> "queue_previous"
            "replay" -> {
                current.replayCount += 1
                "replay"
            }
            else -> actionType.trim().lowercase().ifBlank { "queue_next" }
        }
        if (positionMs >= 0L) {
            current.lastPositionMs = positionMs
        }
        appendLifecycleLogLocked(current, normalized, current.lastPositionMs, 0L, wallClockMs())
    }

    @Synchronized
    fun onTrackSkipped(positionMs: Long = 0L): ListeningEventEntity? {
        val current = activeSession ?: return null
        if (positionMs >= 0L) {
            current.lastPositionMs = positionMs
        }
        current.wasSkipped = true
        appendLifecycleLogLocked(current, "skip", current.lastPositionMs, 0L, wallClockMs())
        return flushActiveSessionLocked(markCompleted = false)
    }

    @Synchronized
    fun onTrackCompleted(): ListeningEventEntity? {
        val current = activeSession
        if (current != null) {
            current.lastPositionMs = current.trackDurationMs.coerceAtLeast(current.lastPositionMs)
            appendLifecycleLogLocked(current, "complete", current.lastPositionMs, 0L, wallClockMs())
        }
        return flushActiveSessionLocked(markCompleted = true)
    }

    @Synchronized
    fun onPlaybackError(reason: String, positionMs: Long = 0L): ListeningEventEntity? {
        val current = activeSession ?: return null
        if (positionMs >= 0L) {
            current.lastPositionMs = positionMs
        }
        current.errorCount += 1
        current.errorReason = reason.trim().take(240).ifBlank { "Playback error" }
        current.hadError = true
        appendLifecycleLogLocked(current, "error", current.lastPositionMs, 0L, wallClockMs())
        return flushActiveSessionLocked(markCompleted = false)
    }

    @Synchronized
    fun onPlaybackStopped(): ListeningEventEntity? {
        val current = activeSession
        if (current != null) {
            appendLifecycleLogLocked(current, "stop", current.lastPositionMs, 0L, wallClockMs())
        }
        return flushActiveSessionLocked(markCompleted = false)
    }

    @Synchronized
    fun onUserAccountChanged(newUserId: String): ListeningEventEntity? {
        val current = activeSession ?: return null
        if (current.userId == newUserId) return null
        val song = current.song
        val dur = current.trackDurationMs
        val wasPlaying = current.activePlayStartElapsedMs != null
        val ctx = current.playbackContext
        val pid = current.contextPlaylistId
        val pname = current.contextPlaylistName
        val isBg = current.isBackground
        val flushed = flushActiveSessionLocked(markCompleted = false)
        onTrackStarted(
            song = song,
            userId = newUserId,
            trackDurationMs = dur,
            isPlaying = wasPlaying,
            playbackContext = ctx,
            contextPlaylistId = pid,
            contextPlaylistName = pname,
            isBackground = isBg
        )
        return flushed
    }

    @Synchronized
    fun snapshotActiveProgress(): ActiveSessionSnapshot? {
        val current = activeSession ?: return null
        val nowElapsed = elapsedClockMs()
        val liveDelta = current.activePlayStartElapsedMs?.let { (nowElapsed - it).coerceAtLeast(0L) } ?: 0L
        val total = (current.accumulatedMs + liveDelta).coerceIn(0L, MAX_EVENT_LISTEN_MS)
        return ActiveSessionSnapshot(
            sessionId = current.sessionId,
            recoveryEventId = current.recoveryEventId,
            userId = current.userId,
            song = current.song,
            trackDurationMs = current.trackDurationMs,
            startedAtWallMs = current.startedAtWallMs,
            accumulatedMs = total,
            isCurrentlyPlaying = current.activePlayStartElapsedMs != null,
            playbackContext = current.playbackContext,
            contextPlaylistId = current.contextPlaylistId,
            contextPlaylistName = current.contextPlaylistName,
            lastPositionMs = current.lastPositionMs,
            pauseCount = current.pauseCount,
            seekCount = current.seekCount,
            bufferCount = current.bufferCount,
            playbackSource = current.playbackSource,
            isBackground = current.isBackground,
            interruptionCount = current.interruptionCount,
            errorCount = current.errorCount,
            errorReason = current.errorReason
        )
    }

    private fun appendLifecycleLogLocked(
        session: MutableSession,
        eventType: String,
        positionMs: Long,
        deltaMs: Long,
        occurredAtMs: Long
    ) {
        if (session.lifecycleLogs.size >= 30) {
            session.lifecycleLogs.removeAt(0)
        }
        session.lifecycleLogs.add(
            LifecycleLogPoint(
                logId = idGenerator(),
                eventType = eventType,
                positionMs = positionMs.coerceAtLeast(0L),
                deltaMs = deltaMs.coerceAtLeast(0L),
                occurredAtMs = occurredAtMs
            )
        )
    }

    private fun closeActiveSegmentLocked(session: MutableSession, nowElapsed: Long): Long {
        val start = session.activePlayStartElapsedMs ?: return 0L
        val delta = (nowElapsed - start).coerceIn(0L, MAX_EVENT_LISTEN_MS)
        session.accumulatedMs = (session.accumulatedMs + delta).coerceIn(0L, MAX_EVENT_LISTEN_MS)
        session.activePlayStartElapsedMs = null
        return delta
    }

    private fun serializeLifecycleJson(logs: List<LifecycleLogPoint>): String {
        if (logs.isEmpty()) return "{}"
        return buildString {
            append("{\"lifecycle\":[")
            logs.forEachIndexed { idx, entry ->
                if (idx > 0) append(',')
                val safeId = entry.logId.replace("\"", "")
                val safeType = entry.eventType.replace("\"", "")
                val occurredIso = Instant.ofEpochMilli(entry.occurredAtMs).toString()
                append("{\"log_id\":\"").append(safeId).append('"')
                append(",\"event_type\":\"").append(safeType).append('"')
                append(",\"playback_position_ms\":").append(entry.positionMs)
                append(",\"listened_delta_ms\":").append(entry.deltaMs)
                append(",\"occurred_at\":\"").append(occurredIso).append('"')
                append(",\"position_ms\":").append(entry.positionMs)
                append(",\"delta_ms\":").append(entry.deltaMs)
                append(",\"occurred_at_ms\":").append(entry.occurredAtMs)
                append('}')
            }
            append("]}")
        }
    }

    private fun flushActiveSessionLocked(markCompleted: Boolean): ListeningEventEntity? {
        val current = activeSession ?: return null
        closeActiveSegmentLocked(current, elapsedClockMs())
        activeSession = null

        if (markCompleted) {
            current.completed = true
        }
        val listenedMs = current.accumulatedMs
        val minKeep = if (current.completed) MIN_COMPLETED_TRACK_MS else MIN_NOISE_FLOOR_MS
        if (listenedMs < minKeep) {
            return null
        }

        val effectiveDuration = current.trackDurationMs.coerceAtLeast(current.song.duration.coerceAtLeast(0L))
        val qualified = computeQualifiedPlay(listenedMs, effectiveDuration, current.completed)
        val song = current.song
        val stableId = stableSongKey(song)
        val isOnline = current.playbackSource == "online" ||
            song.isOnline || song.sourceType == SongSourceType.ONLINE ||
            (!song.audioUrl.isNullOrBlank() && song.audioUrl.startsWith("http", ignoreCase = true))
        val eventType = when {
            current.completed -> "complete"
            current.hadError -> "error"
            current.wasSkipped -> "skip"
            current.replayCount > 0 -> "replay"
            else -> "session_summary"
        }

        return ListeningEventEntity(
            eventId = idGenerator(),
            sessionId = current.sessionId,
            userId = current.userId,
            deviceId = deviceId,
            songId = stableId,
            songPath = song.path,
            songTitle = song.title.ifBlank { "Untitled Track" },
            artistId = song.artistId,
            artistName = song.artist.ifBlank { "Unknown Artist" },
            albumId = song.albumId,
            albumName = song.album.ifBlank { "Unknown Album" },
            genre = song.genre.ifBlank { "Unknown" },
            artworkUri = song.coverUrl ?: song.artworkUri,
            audioUrl = song.audioUrl,
            isOnlineTrack = isOnline,
            trackReleaseYear = song.year.coerceAtLeast(0),
            trackDurationMs = effectiveDuration,
            listenedMs = listenedMs,
            isQualifiedPlay = qualified,
            completed = current.completed,
            playbackContext = current.playbackContext,
            contextPlaylistId = current.contextPlaylistId,
            contextPlaylistName = current.contextPlaylistName,
            playedAtMs = current.startedAtWallMs,
            endedAtMs = wallClockMs().coerceAtLeast(current.startedAtWallMs + listenedMs),
            syncedToCloud = false,
            eventType = eventType,
            playbackPositionMs = current.lastPositionMs.coerceAtLeast(listenedMs),
            listenedDeltaMs = listenedMs,
            lastPositionMs = current.lastPositionMs.coerceAtLeast(listenedMs),
            pauseCount = current.pauseCount,
            seekCount = current.seekCount,
            bufferCount = current.bufferCount,
            playbackSource = if (isOnline) "online" else "local",
            isBackground = current.isBackground,
            interruptionCount = current.interruptionCount,
            errorCount = current.errorCount,
            errorReason = current.errorReason,
            syncStatus = "pending",
            lifecycleMetadataJson = serializeLifecycleJson(current.lifecycleLogs)
        )
    }
}

fun stableSongKey(song: Song): String {
    val cleanId = song.id.trim()
    if (cleanId.isNotBlank() && !cleanId.equals("null", ignoreCase = true)) {
        return cleanId
    }
    val cleanPath = song.path.trim()
    if (cleanPath.isNotBlank()) {
        return cleanPath
    }
    return "${song.title}|${song.artist}".lowercase()
}

/**
 * Coordinates lifecycle-safe listening tracking passively atop [MusicPlaybackManager]
 * without modifying playback queue or ExoPlayer behavior, delegating persistence and
 * cloud sync to [ListeningAnalyticsRepository].
 */
class ListeningAnalyticsTracker(
    context: Context,
    musicDao: MusicDao,
    private val playbackManager: MusicPlaybackManager,
    private val currentUserIdProvider: () -> String?,
    private val analyticsRepository: ListeningAnalyticsRepository = ListeningAnalyticsRepository(context, musicDao),
    private val isBackgroundProvider: () -> Boolean = { MusicApplication.isInBackgroundNow() },
    private val onEventsCommitted: () -> Unit = {},
    private val guestIdProvider: () -> String = { LOCAL_GUEST_USER_ID }
) {
    companion object {
        private const val TAG = "WRAPPED_PIPELINE"
        const val LOCAL_GUEST_USER_ID = "local_device"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val accumulator = ListeningSessionAccumulator(deviceId = analyticsRepository.deviceId)
    private var checkpointJob: Job? = null
    private var observerJob: Job? = null
    private var started = false
    @Volatile
    private var pendingReplaySongKey: String? = null

    fun resolveUserId(): String =
        currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: guestIdProvider().ifBlank { LOCAL_GUEST_USER_ID }

    fun start() {
        if (started) return
        started = true
        Log.i(TAG, "ListeningAnalyticsTracker started (guestId=${guestIdProvider()})")

        scope.launch {
            if (analyticsRepository.recoverDraftIfAny(resolveUserId())) {
                Log.i(TAG, "Recovered interrupted listening session draft into Room outbox")
                onEventsCommitted()
            }
        }

        playbackManager.onAnalyticsSessionFlush = {
            flushBlocking()
        }

        playbackManager.onAnalyticsTrackStarted = { song, autoPlay ->
            val userId = resolveUserId()
            val origin = playbackManager.playbackOriginContext.value
            val isBg = isBackgroundProvider()
            val flushed = accumulator.onTrackStarted(
                song = song,
                userId = userId,
                trackDurationMs = song.duration,
                isPlaying = autoPlay,
                playbackContext = origin.contextType,
                contextPlaylistId = origin.playlistId,
                contextPlaylistName = origin.playlistName,
                isBackground = isBg
            )
            val activeSnap = accumulator.snapshotActiveProgress()
            Log.d(
                TAG,
                "Track started: sessionId=${activeSnap?.sessionId}, song='${song.title}', autoPlay=$autoPlay, src=${activeSnap?.playbackSource}, bg=$isBg"
            )
            persistAndClearDraft(flushed)
            if (pendingReplaySongKey != null && pendingReplaySongKey == stableSongKey(song)) {
                pendingReplaySongKey = null
                accumulator.onTrackReplayed(0L)
            }
            updateRecoveryDraft()
        }

        playbackManager.onAnalyticsTrackCompleted = { song ->
            val flushed = accumulator.onTrackCompleted()
            Log.d(
                TAG,
                "Track completed callback: song='${song.title}', generatedEvent=${flushed != null}, listenedMs=${flushed?.listenedMs ?: 0L}, qualified=${flushed?.isQualifiedPlay ?: false}"
            )
            persistAndClearDraft(flushed)
        }

        playbackManager.onAnalyticsSeekPerformed = { _, _, targetPosMs ->
            accumulator.onSeekPerformed(targetPosMs)
            updateRecoveryDraft()
        }

        playbackManager.onAnalyticsQueueAction = { actionType, _, _ ->
            accumulator.onQueueAction(actionType, playbackManager.currentProgress.value)
            updateRecoveryDraft()
        }

        playbackManager.onAnalyticsTrackReplayed = { song ->
            pendingReplaySongKey = stableSongKey(song)
            accumulator.onTrackReplayed(playbackManager.currentProgress.value)
        }

        playbackManager.onAnalyticsTrackSkipped = { song, posMs, _ ->
            val flushed = accumulator.onTrackSkipped(posMs)
            Log.d(
                TAG,
                "Track skipped callback: song='${song.title}', posMs=$posMs, generatedEvent=${flushed != null}, listenedMs=${flushed?.listenedMs ?: 0L}"
            )
            persistAndClearDraft(flushed)
        }

        playbackManager.onAnalyticsPlaybackError = { song, reason ->
            val flushed = accumulator.onPlaybackError(reason, playbackManager.currentProgress.value)
            Log.w(
                TAG,
                "Playback error callback: song='${song?.title}', reason='$reason', savedPartial=${flushed != null}"
            )
            persistAndClearDraft(flushed)
        }

        observerJob = scope.launch {
            combine(
                playbackManager.playerState,
                playbackManager.isPlaying,
                playbackManager.duration,
                playbackManager.currentSong,
                playbackManager.lastTrigger
            ) { state, playing, duration, song, trigger ->
                Quintuple(state, playing, duration, song, trigger)
            }
                .distinctUntilChanged()
                .collectLatest { (state, playing, duration, song, trigger) ->
                    val origin = playbackManager.playbackOriginContext.value
                    accumulator.onPlaybackStateChanged(
                        state = state,
                        isPlaying = playing,
                        trackDurationMs = duration,
                        currentSong = song,
                        userId = resolveUserId(),
                        playbackContext = origin.contextType,
                        contextPlaylistId = origin.playlistId,
                        contextPlaylistName = origin.playlistName,
                        playbackPositionMs = playbackManager.currentProgress.value,
                        trigger = trigger,
                        isBackground = isBackgroundProvider()
                    )
                    if (state == PlaybackState.IDLE && song == null) {
                        val flushed = accumulator.onPlaybackStopped()
                        persistAndClearDraft(flushed)
                    } else {
                        updateRecoveryDraft()
                    }
                }
        }

        checkpointJob = scope.launch {
            while (isActive) {
                delay(20_000L)
                val snap = accumulator.snapshotActiveProgress()
                if (snap != null && snap.isCurrentlyPlaying && snap.accumulatedMs >= ListeningSessionAccumulator.MIN_NOISE_FLOOR_MS) {
                    analyticsRepository.writeDraftSnapshot(snap)
                }
            }
        }
    }

    fun onAuthUserChanged(newUserId: String?) {
        val targetId = newUserId?.takeIf { it.isNotBlank() } ?: guestIdProvider().ifBlank { LOCAL_GUEST_USER_ID }
        val flushed = accumulator.onUserAccountChanged(targetId)
        persistAndClearDraft(flushed)
    }

    fun flushNow() {
        val flushed = accumulator.onPlaybackStopped()
        persistAndClearDraft(flushed)
    }

    suspend fun recoverOrphanDraftIfAny(): Boolean {
        if (accumulator.snapshotActiveProgress() != null) return false
        val recovered = analyticsRepository.recoverDraftIfAny(resolveUserId())
        if (recovered) {
            onEventsCommitted()
        }
        return recovered
    }

    suspend fun flushNowSuspend(): Boolean {
        val flushed = accumulator.onPlaybackStopped()
        return persistEventAndClearDraftSuspend(flushed)
    }

    fun flushBlocking(timeoutMs: Long = 1_500L) {
        val flushed = accumulator.onPlaybackStopped()
        if (flushed == null) {
            analyticsRepository.clearDraft()
            return
        }
        try {
            runBlocking {
                withTimeoutOrNull(timeoutMs) {
                    withContext(Dispatchers.IO) {
                        val saved = analyticsRepository.saveListeningEvent(flushed)
                        if (saved) {
                            analyticsRepository.clearDraftIfSession(flushed.sessionId)
                            onEventsCommitted()
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "flushBlocking warning: ${t.message}")
        }
    }

    private suspend fun persistEventAndClearDraftSuspend(event: ListeningEventEntity?): Boolean {
        if (event == null) {
            analyticsRepository.clearDraft()
            return false
        }
        Log.i(
            TAG,
            "Playback event created: eventId=${event.eventId}, sessionId=${event.sessionId}, type=${event.eventType}, listenedMs=${event.listenedMs}, qualified=${event.isQualifiedPlay}"
        )
        val saved = analyticsRepository.saveListeningEvent(event)
        if (saved) {
            analyticsRepository.clearDraftIfSession(event.sessionId)
            onEventsCommitted()
        }
        return saved
    }

    private fun persistAndClearDraft(event: ListeningEventEntity?) {
        if (event == null) {
            analyticsRepository.clearDraft()
            return
        }
        scope.launch {
            persistEventAndClearDraftSuspend(event)
        }
    }

    private fun updateRecoveryDraft() {
        val snap = accumulator.snapshotActiveProgress()
        if (snap == null || snap.accumulatedMs < ListeningSessionAccumulator.MIN_NOISE_FLOOR_MS) {
            analyticsRepository.clearDraft()
            return
        }
        analyticsRepository.writeDraftSnapshot(snap)
    }

    private data class Quintuple<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )
}
