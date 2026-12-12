package com.example.wrapped

import com.example.data.ListeningEventEntity

/**
 * Pure consistency & sanity validator for Glass Music listening telemetry and Wrapped reports.
 * Guards against corrupted timestamps, inflated seek durations, or mismatched qualification rules.
 */
object WrappedDataValidator {

    fun sanitizeEvent(event: ListeningEventEntity): ListeningEventEntity {
        val safeDuration = event.trackDurationMs.coerceAtLeast(0L)
        val safeListened = event.listenedMs.coerceIn(0L, ListeningSessionAccumulator.MAX_EVENT_LISTEN_MS)
        val safePlayedAt = event.playedAtMs.coerceAtLeast(0L)
        val safeEndedAt = event.endedAtMs.coerceAtLeast(safePlayedAt + safeListened)
        val safeQualified = ListeningSessionAccumulator.computeQualifiedPlay(
            listenedMs = safeListened,
            trackDurationMs = safeDuration,
            completed = event.completed
        )
        return event.copy(
            songTitle = event.songTitle.ifBlank { "Untitled Track" },
            artistName = event.artistName.ifBlank { "Unknown Artist" },
            albumName = event.albumName.ifBlank { "Unknown Album" },
            genre = event.genre.ifBlank { "Unknown" },
            playbackContext = event.playbackContext.ifBlank { "library" },
            trackDurationMs = safeDuration,
            listenedMs = safeListened,
            listenedDeltaMs = event.listenedDeltaMs.coerceIn(0L, safeListened).let {
                if (it == 0L && safeListened > 0L) safeListened else it
            },
            isQualifiedPlay = safeQualified,
            playedAtMs = safePlayedAt,
            endedAtMs = safeEndedAt,
            pauseCount = event.pauseCount.coerceAtLeast(0),
            seekCount = event.seekCount.coerceAtLeast(0),
            bufferCount = event.bufferCount.coerceAtLeast(0),
            lastPositionMs = event.lastPositionMs.coerceAtLeast(0L),
            playbackPositionMs = event.playbackPositionMs.coerceAtLeast(0L)
        )
    }

    fun deduplicateAndValidateEvents(events: List<ListeningEventEntity>): List<ListeningEventEntity> {
        if (events.isEmpty()) return emptyList()
        val seen = LinkedHashMap<String, ListeningEventEntity>(events.size)
        events.forEach { raw ->
            val sanitized = sanitizeEvent(raw)
            if (sanitized.eventId.isNotBlank() && sanitized.songId.isNotBlank() && sanitized.listenedMs > 0L) {
                seen[sanitized.eventId] = sanitized
            }
        }
        return seen.values.sortedBy { it.playedAtMs }
    }

    fun validatePersonalWrapped(data: PersonalWrappedData): PersonalWrappedData {
        val totalMs = data.totalListenMs.coerceAtLeast(0L)
        val totalPlays = data.totalQualifiedPlays.coerceAtLeast(0)
        val maxLongest = data.habits.longestStreakDays.coerceAtLeast(0)
        val sanitizedHabits = data.habits.copy(
            activeDays = data.habits.activeDays.coerceAtLeast(0),
            longestStreakDays = maxLongest,
            currentStreakDays = data.habits.currentStreakDays.coerceIn(0, maxLongest.coerceAtLeast(data.habits.currentStreakDays)),
            dayRatioPercent = data.habits.dayRatioPercent.coerceIn(0f, 100f),
            nightRatioPercent = data.habits.nightRatioPercent.coerceIn(0f, 100f),
            morningRatioPercent = data.habits.morningRatioPercent.coerceIn(0f, 100f),
            afternoonRatioPercent = data.habits.afternoonRatioPercent.coerceIn(0f, 100f),
            eveningRatioPercent = data.habits.eveningRatioPercent.coerceIn(0f, 100f),
            weekendListenMs = data.habits.weekendListenMs.coerceAtLeast(0L),
            weekdayListenMs = data.habits.weekdayListenMs.coerceAtLeast(0L),
            weekendRatioPercent = data.habits.weekendRatioPercent.coerceIn(0f, 100f),
            weekdayRatioPercent = data.habits.weekdayRatioPercent.coerceIn(0f, 100f)
        )
        val sanitizedTopSongs = data.topSongs.map { s ->
            s.copy(
                playCount = s.playCount.coerceAtLeast(0),
                listenMs = s.listenMs.coerceAtLeast(0L),
                skipCount = s.skipCount.coerceAtLeast(0),
                replayCount = s.replayCount.coerceAtLeast(0),
                averageListenMs = s.averageListenMs.coerceAtLeast(0L),
                completionPercentage = s.completionPercentage.coerceIn(0f, 100f)
            )
        }
        val sanitizedHours = data.hourlyBreakdown.map { h ->
            h.copy(
                hour = h.hour.coerceIn(0, 23),
                listenMs = h.listenMs.coerceAtLeast(0L),
                plays = h.plays.coerceAtLeast(0)
            )
        }.sortedBy { it.hour }
        val sanitizedHeatmap = data.dailyHeatmap.map { d ->
            d.copy(
                listenMs = d.listenMs.coerceAtLeast(0L),
                qualifiedPlays = d.qualifiedPlays.coerceAtLeast(0),
                sessionsCount = d.sessionsCount.coerceAtLeast(0)
            )
        }.sortedBy { it.date }
        return data.copy(
            totalListenMs = totalMs,
            totalQualifiedPlays = totalPlays,
            uniqueSongs = data.uniqueSongs.coerceAtLeast(0),
            uniqueArtists = data.uniqueArtists.coerceAtLeast(0),
            uniqueAlbums = data.uniqueAlbums.coerceAtLeast(0),
            topSongs = sanitizedTopSongs,
            genreDiversityCount = data.genreDiversityCount.coerceAtLeast(0),
            newArtistsCount = data.newArtistsCount.coerceAtLeast(0),
            newAlbumsCount = data.newAlbumsCount.coerceAtLeast(0),
            newGenresCount = data.newGenresCount.coerceAtLeast(0),
            avgSessionDurationMs = data.avgSessionDurationMs.coerceAtLeast(0L),
            totalSkipCount = data.totalSkipCount.coerceAtLeast(0),
            totalReplayCount = data.totalReplayCount.coerceAtLeast(0),
            overallCompletionPercent = data.overallCompletionPercent.coerceIn(0f, 100f),
            hourlyBreakdown = sanitizedHours,
            consecutiveSessionsMax = data.consecutiveSessionsMax.coerceAtLeast(0),
            dailyHeatmap = sanitizedHeatmap,
            habits = sanitizedHabits
        )
    }
}
