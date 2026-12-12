package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/**
 * Thread-safe, persistent round-robin router for distributing uploads across Supabase Projects 2, 3, 4, and 5,
 * equipped with structured, non-persistent in-memory logging for tracking routing decisions and debugging.
 */
object UploadRoundRobinRouter {
    private const val TAG = "UploadRoundRobinRouter"
    private const val PREFS_NAME = "glass_music_upload_round_robin"
    private const val KEY_AUDIO_INDEX = "round_robin_audio_index"
    private const val KEY_COVER_INDEX = "round_robin_cover_index"
    private const val KEY_LYRICS_INDEX = "round_robin_lyrics_index"
    private const val KEY_ARTIST_INDEX = "round_robin_artist_index"

    /**
     * Structured log entry representing a routing decision or upload event.
     */
    data class RoutingLogEntry(
        val timestamp: Long = System.currentTimeMillis(),
        val action: String, // "RESERVE", "SUCCESS", "FAILURE", "PEEK", "INIT", "RESET"
        val mediaType: String,
        val sequenceNumber: Int,
        val slotIndex: Int,
        val projectId: Int,
        val projectName: String,
        val details: String
    )

    private val _routingLogs = Collections.synchronizedList(mutableListOf<RoutingLogEntry>())

    /**
     * Returns a snapshot of recent non-persistent routing decisions for debugging.
     */
    fun getRoutingLogs(): List<RoutingLogEntry> {
        synchronized(_routingLogs) {
            return _routingLogs.toList()
        }
    }

    /**
     * Clears non-persistent routing logs.
     */
    fun clearRoutingLogs() {
        synchronized(_routingLogs) {
            _routingLogs.clear()
        }
        logInfo("[LOGS CLEARED] Routing logs cleared.")
    }

    private fun recordLog(action: String, type: MediaType, seq: Int, slot: Int, project: SupabaseMediaProject, details: String) {
        val entry = RoutingLogEntry(
            timestamp = System.currentTimeMillis(),
            action = action,
            mediaType = type.name,
            sequenceNumber = seq,
            slotIndex = slot,
            projectId = project.id,
            projectName = project.name,
            details = details
        )
        synchronized(_routingLogs) {
            _routingLogs.add(entry)
            if (_routingLogs.size > 200) {
                _routingLogs.removeAt(0)
            }
        }
    }

    val STORAGE_PROJECTS = listOf(
        SupabaseStorageRouter.PROJECT_2, // Slot 0
        SupabaseStorageRouter.PROJECT_3, // Slot 1
        SupabaseStorageRouter.PROJECT_4, // Slot 2
        SupabaseStorageRouter.PROJECT_5  // Slot 3
    )

    private val audioCounter = AtomicInteger(0)
    private val coverCounter = AtomicInteger(0)
    private val lyricsCounter = AtomicInteger(0)
    private val artistCounter = AtomicInteger(0)

    @Volatile
    private var isInitialized = false
    private var prefs: SharedPreferences? = null
    private val lock = Any()

    fun init(context: Context) {
        if (!isInitialized) {
            synchronized(lock) {
                if (!isInitialized) {
                    val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs = sp
                    val savedAudio = sp.getInt(KEY_AUDIO_INDEX, 0).coerceAtLeast(0)
                    val savedCover = sp.getInt(KEY_COVER_INDEX, 0).coerceAtLeast(0)
                    val savedLyrics = sp.getInt(KEY_LYRICS_INDEX, 0).coerceAtLeast(0)
                    val savedArtist = sp.getInt(KEY_ARTIST_INDEX, 0).coerceAtLeast(0)
                    audioCounter.set(savedAudio)
                    coverCounter.set(savedCover)
                    lyricsCounter.set(savedLyrics)
                    artistCounter.set(savedArtist)
                    isInitialized = true
                    val audioProj = STORAGE_PROJECTS[savedAudio % STORAGE_PROJECTS.size]
                    val coverProj = STORAGE_PROJECTS[savedCover % STORAGE_PROJECTS.size]
                    val lyricsProj = STORAGE_PROJECTS[savedLyrics % STORAGE_PROJECTS.size]
                    val artistProj = STORAGE_PROJECTS[savedArtist % STORAGE_PROJECTS.size]
                    recordLog("INIT", MediaType.SONG_AUDIO, savedAudio, savedAudio % STORAGE_PROJECTS.size, audioProj, "Router initialized from persistent store")
                    logInfo("[INIT] UploadRoundRobinRouter initialized. AudioSlot=${savedAudio % STORAGE_PROJECTS.size} (Project ${audioProj.id}), CoverSlot=${savedCover % STORAGE_PROJECTS.size} (Project ${coverProj.id}), LyricsSlot=${savedLyrics % STORAGE_PROJECTS.size} (Project ${lyricsProj.id}), ArtistSlot=${savedArtist % STORAGE_PROJECTS.size} (Project ${artistProj.id})")
                }
            }
        }
    }

    data class Reservation(
        val type: MediaType,
        val sequenceNumber: Int,
        val slotIndex: Int,
        val targetProject: SupabaseMediaProject
    )

    enum class MediaType {
        SONG_AUDIO,
        COVER_ARTWORK,
        LYRICS,
        ARTIST_IMAGE
    }

    fun peekNextAudioProject(): SupabaseMediaProject {
        val current = audioCounter.get()
        val slot = (current % STORAGE_PROJECTS.size).let { if (it < 0) it + STORAGE_PROJECTS.size else it }
        val proj = STORAGE_PROJECTS[slot]
        recordLog("PEEK", MediaType.SONG_AUDIO, current, slot, proj, "Peeked next audio project slot $slot")
        return proj
    }

    fun peekNextCoverProject(): SupabaseMediaProject {
        val current = coverCounter.get()
        val slot = (current % STORAGE_PROJECTS.size).let { if (it < 0) it + STORAGE_PROJECTS.size else it }
        val proj = STORAGE_PROJECTS[slot]
        recordLog("PEEK", MediaType.COVER_ARTWORK, current, slot, proj, "Peeked next cover project slot $slot")
        return proj
    }

    fun peekNextLyricsProject(): SupabaseMediaProject {
        val current = lyricsCounter.get()
        val slot = (current % STORAGE_PROJECTS.size).let { if (it < 0) it + STORAGE_PROJECTS.size else it }
        val proj = STORAGE_PROJECTS[slot]
        recordLog("PEEK", MediaType.LYRICS, current, slot, proj, "Peeked next lyrics project slot $slot")
        return proj
    }

    fun peekNextArtistProject(): SupabaseMediaProject {
        val current = artistCounter.get()
        val slot = (current % STORAGE_PROJECTS.size).let { if (it < 0) it + STORAGE_PROJECTS.size else it }
        val proj = STORAGE_PROJECTS[slot]
        recordLog("PEEK", MediaType.ARTIST_IMAGE, current, slot, proj, "Peeked next artist image project slot $slot")
        return proj
    }

    fun reserveAudioSlot(): Reservation {
        val seq = audioCounter.get()
        val slot = (seq % STORAGE_PROJECTS.size).let { if (it < 0) it + STORAGE_PROJECTS.size else it }
        val project = STORAGE_PROJECTS[slot]
        recordLog("RESERVE", MediaType.SONG_AUDIO, seq, slot, project, "Reserved slot $slot (Project ${project.id}) for audio upload (seq=$seq)")
        logInfo("[RESERVE AUDIO] Sequence=$seq -> Slot=$slot -> ${project.name} (${project.baseUrl})")
        return Reservation(MediaType.SONG_AUDIO, seq, slot, project)
    }

    fun reserveCoverSlot(): Reservation {
        val seq = coverCounter.get()
        val slot = (seq % STORAGE_PROJECTS.size).let { if (it < 0) it + STORAGE_PROJECTS.size else it }
        val project = STORAGE_PROJECTS[slot]
        recordLog("RESERVE", MediaType.COVER_ARTWORK, seq, slot, project, "Reserved slot $slot (Project ${project.id}) for cover upload (seq=$seq)")
        logInfo("[RESERVE COVER] Sequence=$seq -> Slot=$slot -> ${project.name} (${project.baseUrl})")
        return Reservation(MediaType.COVER_ARTWORK, seq, slot, project)
    }

    fun reserveLyricsSlot(): Reservation {
        val seq = lyricsCounter.get()
        val slot = (seq % STORAGE_PROJECTS.size).let { if (it < 0) it + STORAGE_PROJECTS.size else it }
        val project = STORAGE_PROJECTS[slot]
        recordLog("RESERVE", MediaType.LYRICS, seq, slot, project, "Reserved slot $slot (Project ${project.id}) for lyrics upload (seq=$seq)")
        logInfo("[RESERVE LYRICS] Sequence=$seq -> Slot=$slot -> ${project.name} (${project.baseUrl})")
        return Reservation(MediaType.LYRICS, seq, slot, project)
    }

    fun reserveArtistSlot(): Reservation {
        val seq = artistCounter.get()
        val slot = (seq % STORAGE_PROJECTS.size).let { if (it < 0) it + STORAGE_PROJECTS.size else it }
        val project = STORAGE_PROJECTS[slot]
        recordLog("RESERVE", MediaType.ARTIST_IMAGE, seq, slot, project, "Reserved slot $slot (Project ${project.id}) for artist image upload (seq=$seq)")
        logInfo("[RESERVE ARTIST] Sequence=$seq -> Slot=$slot -> ${project.name} (${project.baseUrl})")
        return Reservation(MediaType.ARTIST_IMAGE, seq, slot, project)
    }

    fun commitSuccess(reservation: Reservation) {
        synchronized(lock) {
            when (reservation.type) {
                MediaType.SONG_AUDIO -> {
                    val current = audioCounter.get()
                    val next = if (current == reservation.sequenceNumber) current + 1 else current.coerceAtLeast(reservation.sequenceNumber + 1)
                    audioCounter.set(next)
                    try {
                        prefs?.edit()?.putInt(KEY_AUDIO_INDEX, next)?.apply()
                    } catch (_: Throwable) {}
                    val nextSlot = next % STORAGE_PROJECTS.size
                    val nextProj = STORAGE_PROJECTS[nextSlot]
                    recordLog("SUCCESS", MediaType.SONG_AUDIO, reservation.sequenceNumber, reservation.slotIndex, reservation.targetProject, "Audio upload succeeded. Sequence advanced ${reservation.sequenceNumber} -> $next. Next destination: Project ${nextProj.id}")
                    logInfo("[SUCCESS AUDIO] Sequence advanced: ${reservation.sequenceNumber} -> $next. Next audio destination will be Project ${nextProj.id} (${nextProj.name})")
                }
                MediaType.COVER_ARTWORK -> {
                    val current = coverCounter.get()
                    val next = if (current == reservation.sequenceNumber) current + 1 else current.coerceAtLeast(reservation.sequenceNumber + 1)
                    coverCounter.set(next)
                    try {
                        prefs?.edit()?.putInt(KEY_COVER_INDEX, next)?.apply()
                    } catch (_: Throwable) {}
                    val nextSlot = next % STORAGE_PROJECTS.size
                    val nextProj = STORAGE_PROJECTS[nextSlot]
                    recordLog("SUCCESS", MediaType.COVER_ARTWORK, reservation.sequenceNumber, reservation.slotIndex, reservation.targetProject, "Cover upload succeeded. Sequence advanced ${reservation.sequenceNumber} -> $next. Next destination: Project ${nextProj.id}")
                    logInfo("[SUCCESS COVER] Sequence advanced: ${reservation.sequenceNumber} -> $next. Next cover destination will be Project ${nextProj.id} (${nextProj.name})")
                }
                MediaType.LYRICS -> {
                    val current = lyricsCounter.get()
                    val next = if (current == reservation.sequenceNumber) current + 1 else current.coerceAtLeast(reservation.sequenceNumber + 1)
                    lyricsCounter.set(next)
                    try {
                        prefs?.edit()?.putInt(KEY_LYRICS_INDEX, next)?.apply()
                    } catch (_: Throwable) {}
                    val nextSlot = next % STORAGE_PROJECTS.size
                    val nextProj = STORAGE_PROJECTS[nextSlot]
                    recordLog("SUCCESS", MediaType.LYRICS, reservation.sequenceNumber, reservation.slotIndex, reservation.targetProject, "Lyrics upload succeeded. Sequence advanced ${reservation.sequenceNumber} -> $next. Next destination: Project ${nextProj.id}")
                    logInfo("[SUCCESS LYRICS] Sequence advanced: ${reservation.sequenceNumber} -> $next. Next lyrics destination will be Project ${nextProj.id} (${nextProj.name})")
                }
                MediaType.ARTIST_IMAGE -> {
                    val current = artistCounter.get()
                    val next = if (current == reservation.sequenceNumber) current + 1 else current.coerceAtLeast(reservation.sequenceNumber + 1)
                    artistCounter.set(next)
                    try {
                        prefs?.edit()?.putInt(KEY_ARTIST_INDEX, next)?.apply()
                    } catch (_: Throwable) {}
                    val nextSlot = next % STORAGE_PROJECTS.size
                    val nextProj = STORAGE_PROJECTS[nextSlot]
                    recordLog("SUCCESS", MediaType.ARTIST_IMAGE, reservation.sequenceNumber, reservation.slotIndex, reservation.targetProject, "Artist image upload succeeded. Sequence advanced ${reservation.sequenceNumber} -> $next. Next destination: Project ${nextProj.id}")
                    logInfo("[SUCCESS ARTIST] Sequence advanced: ${reservation.sequenceNumber} -> $next. Next artist destination will be Project ${nextProj.id} (${nextProj.name})")
                }
            }
        }
    }

    fun reportFailure(reservation: Reservation, error: Throwable?) {
        val errMessage = error?.message ?: "Unknown error"
        recordLog("FAILURE", reservation.type, reservation.sequenceNumber, reservation.slotIndex, reservation.targetProject, "Upload failed on slot ${reservation.slotIndex} (Project ${reservation.targetProject.id}). Slot NOT advanced. Error: $errMessage")
        logWarn("[FAILED UPLOAD] ${reservation.type} upload failed on ${reservation.targetProject.name} (Sequence=${reservation.sequenceNumber}). Slot NOT advanced. Error: $errMessage")
    }

    private fun logInfo(msg: String) {
        try {
            android.util.Log.i(TAG, msg)
        } catch (_: Throwable) {
            println("[$TAG] $msg")
        }
    }

    private fun logWarn(msg: String) {
        try {
            android.util.Log.w(TAG, msg)
        } catch (_: Throwable) {
            System.err.println("[$TAG] $msg")
        }
    }

    fun resetForTesting() {
        synchronized(lock) {
            audioCounter.set(0)
            coverCounter.set(0)
            lyricsCounter.set(0)
            artistCounter.set(0)
            try {
                prefs?.edit()?.putInt(KEY_AUDIO_INDEX, 0)?.putInt(KEY_COVER_INDEX, 0)?.putInt(KEY_LYRICS_INDEX, 0)?.putInt(KEY_ARTIST_INDEX, 0)?.apply()
            } catch (_: Throwable) {}
            val p2 = STORAGE_PROJECTS[0]
            recordLog("RESET", MediaType.SONG_AUDIO, 0, 0, p2, "Reset counters to 0 for testing")
            logInfo("[RESET] Counters reset to 0 (Project 2).")
        }
    }

    fun getStatusSummary(): String {
        val audioSeq = audioCounter.get()
        val coverSeq = coverCounter.get()
        val lyricsSeq = lyricsCounter.get()
        val artistSeq = artistCounter.get()
        val audioProj = STORAGE_PROJECTS[audioSeq % STORAGE_PROJECTS.size]
        val coverProj = STORAGE_PROJECTS[coverSeq % STORAGE_PROJECTS.size]
        val lyricsProj = STORAGE_PROJECTS[lyricsSeq % STORAGE_PROJECTS.size]
        val artistProj = STORAGE_PROJECTS[artistSeq % STORAGE_PROJECTS.size]
        return "Audio Seq: $audioSeq (Project ${audioProj.id}), Cover Seq: $coverSeq (Project ${coverProj.id}), Lyrics Seq: $lyricsSeq (Project ${lyricsProj.id}), Artist Seq: $artistSeq (Project ${artistProj.id})"
    }
}
