package com.example.wrapped

import com.example.data.ListeningEventEntity
import com.example.data.Song
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.Year
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Deterministic Wrapped aggregation, personality classifier, Personal-vs-Global
 * comparison calculator, and JSON codec delegates.
 */
object WrappedAnalyticsCalculator {

    fun computePersonality(
        totalPlays: Int,
        uniqueSongs: Int,
        nightRatio: Double,
        dayRatio: Double,
        repeatConcentration: Double,
        discoveryRatio: Double,
        genreCount: Int
    ): WrappedPersonality {
        if (totalPlays < 3) {
            return WrappedPersonality(
                code = "fresh_explorer",
                title = "The Fresh Listener",
                subtitle = "Your Wrapped journey is just getting started—every track shapes your soundprint.",
                reason = "$totalPlays qualified plays recorded so far."
            )
        }
        return when {
            nightRatio >= 0.58 -> WrappedPersonality(
                code = "midnight_dreamer",
                title = "The Midnight Listener",
                subtitle = "When the city quiets down, your headphones come alive.",
                reason = "${(nightRatio * 100).roundToInt()}% of your listening happened at night."
            )
            repeatConcentration >= 0.42 -> WrappedPersonality(
                code = "loop_devotee",
                title = "The Loop Devotee",
                subtitle = "When a song captures your mood, you keep it on repeat until you know every note.",
                reason = "${(repeatConcentration * 100).roundToInt()}% of your listening went to your top favorites."
            )
            discoveryRatio >= 0.50 && uniqueSongs >= 8 -> WrappedPersonality(
                code = "sound_explorer",
                title = "The Sound Explorer",
                subtitle = "Always chasing what is next—you constantly welcome new artists and tracks.",
                reason = "${(discoveryRatio * 100).roundToInt()}% of your songs were brand new discoveries."
            )
            genreCount >= 4 && uniqueSongs >= 10 -> WrappedPersonality(
                code = "genre_voyager",
                title = "The Genre Voyager",
                subtitle = "Your queue shifts seamlessly across moods, tempos, and musical worlds.",
                reason = "You explored $genreCount distinct genres."
            )
            dayRatio >= 0.62 -> WrappedPersonality(
                code = "daylight_groove",
                title = "The Daylight Companion",
                subtitle = "Music powers your mornings, commutes, and afternoons from sunrise onward.",
                reason = "${(dayRatio * 100).roundToInt()}% of your listening happened during daytime hours."
            )
            else -> WrappedPersonality(
                code = "melody_architect",
                title = "The Melody Architect",
                subtitle = "Thoughtful, consistent, and deeply connected to the songs that define your moments.",
                reason = "$uniqueSongs songs across $totalPlays qualified plays."
            )
        }
    }

    fun computePersonalFromLocalEvents(
        userId: String,
        displayName: String,
        window: WrappedWindowInfo,
        eventsInWindow: List<ListeningEventEntity>,
        previousWindowEvents: List<ListeningEventEntity>,
        priorHeardSongIds: Set<String>,
        priorHeardSongPaths: Set<String>,
        artistImageLookup: Map<String, String> = emptyMap(),
        catalogSongLookup: Map<String, Song> = emptyMap(),
        priorArtists: Set<String> = emptySet(),
        priorAlbums: Set<String> = emptySet(),
        priorGenres: Set<String> = emptySet()
    ): PersonalWrappedData {
        val uniqueEvents = WrappedDataValidator.deduplicateAndValidateEvents(eventsInWindow)
            .filter { it.playedAtMs in window.windowStartEpochMs until window.windowEndEpochMs }

        val totalListenMs = uniqueEvents.sumOf { it.listenedMs }
        val qualifiedEvents = uniqueEvents.filter { it.isQualifiedPlay }
        val totalPlays = qualifiedEvents.size

        val prevUnique = previousWindowEvents.distinctBy { it.eventId }
        val prevListenMs = prevUnique.sumOf { it.listenedMs }
        val prevPlays = prevUnique.count { it.isQualifiedPlay }

        // Group songs cleanly by stable songId
        data class SongAgg(
            val songId: String,
            var songPath: String,
            var title: String,
            var artistId: String?,
            var artistName: String,
            var albumName: String,
            var genre: String,
            var artworkUri: String?,
            var audioUrl: String?,
            var isOnline: Boolean,
            var trackDurationMs: Long,
            var playCount: Int = 0,
            var attemptCount: Int = 0,
            var completedCount: Int = 0,
            var skipCount: Int = 0,
            var explicitReplayCount: Int = 0,
            var durationSampleCount: Int = 0,
            var completionRatioSum: Double = 0.0,
            var listenMs: Long = 0L,
            var firstHeardMs: Long = Long.MAX_VALUE
        )

        val songMap = linkedMapOf<String, SongAgg>()
        var overallDurationSamples = 0
        var overallCompletionRatioSum = 0.0
        var overallCompletedCount = 0
        var totalSkipCount = 0

        for (ev in uniqueEvents) {
            val catalog = catalogSongLookup[ev.songId] ?: catalogSongLookup[ev.songPath]
            val agg = songMap.getOrPut(ev.songId) {
                SongAgg(
                    songId = ev.songId,
                    songPath = catalog?.path ?: ev.songPath,
                    title = catalog?.title ?: ev.songTitle,
                    artistId = catalog?.artistId ?: ev.artistId,
                    artistName = catalog?.artist ?: ev.artistName,
                    albumName = catalog?.album ?: ev.albumName,
                    genre = catalog?.genre ?: ev.genre,
                    artworkUri = catalog?.coverUrl ?: catalog?.artworkUri ?: ev.artworkUri,
                    audioUrl = catalog?.audioUrl ?: ev.audioUrl,
                    isOnline = catalog?.isOnline ?: ev.isOnlineTrack,
                    trackDurationMs = (catalog?.duration ?: ev.trackDurationMs).coerceAtLeast(ev.trackDurationMs)
                )
            }
            agg.attemptCount += 1
            agg.listenMs += ev.listenedMs
            if (ev.completed) {
                agg.completedCount += 1
                overallCompletedCount += 1
            }
            if (ev.eventType.equals("skip", ignoreCase = true)) {
                agg.skipCount += 1
                totalSkipCount += 1
            }
            if (ev.eventType.equals("replay", ignoreCase = true) || ev.lifecycleMetadataJson.contains("\"replay\"")) {
                agg.explicitReplayCount += 1
            }
            if (ev.trackDurationMs > 0L) {
                val ratio = (ev.listenedMs.coerceAtMost(ev.trackDurationMs).toDouble() / ev.trackDurationMs.toDouble()) * 100.0
                agg.durationSampleCount += 1
                agg.completionRatioSum += ratio
                overallDurationSamples += 1
                overallCompletionRatioSum += ratio
            }
            if (ev.isQualifiedPlay) {
                agg.playCount += 1
                if (ev.playedAtMs < agg.firstHeardMs) agg.firstHeardMs = ev.playedAtMs
            }
            val refreshedArt = (catalog?.coverUrl ?: catalog?.artworkUri)?.takeIf { it.isNotBlank() }
            if (refreshedArt != null) {
                agg.artworkUri = refreshedArt
            } else if (agg.artworkUri.isNullOrBlank()) {
                agg.artworkUri = ev.artworkUri
            }
        }

        fun SongAgg.toTopSong(rank: Int): WrappedTopSong {
            val avgListen = if (attemptCount > 0) listenMs / attemptCount else 0L
            val completionPct = if (durationSampleCount > 0) {
                ((completionRatioSum / durationSampleCount) * 10.0).roundToInt() / 10f
            } else if (attemptCount > 0) {
                (((completedCount.toDouble() / attemptCount.toDouble()) * 1000.0).roundToInt() / 10f)
            } else 0f
            return WrappedTopSong(
                rank = rank,
                songId = songId,
                songPath = songPath,
                title = title,
                artistId = artistId,
                artistName = artistName,
                albumName = albumName,
                genre = genre,
                artworkUri = artworkUri,
                audioUrl = audioUrl,
                isOnline = isOnline,
                trackDurationMs = trackDurationMs,
                playCount = playCount,
                listenMs = listenMs,
                firstHeardEpochMs = if (firstHeardMs == Long.MAX_VALUE) 0L else firstHeardMs,
                skipCount = skipCount,
                replayCount = maxOf(explicitReplayCount, (playCount - 1).coerceAtLeast(0)),
                averageListenMs = avgListen,
                completionPercentage = completionPct.coerceIn(0f, 100f)
            )
        }

        val topSongs = songMap.values
            .filter { it.playCount > 0 }
            .sortedWith(
                compareByDescending<SongAgg> { it.playCount }
                    .thenByDescending { it.listenMs }
                    .thenBy { it.title }
            )
            .take(20)
            .mapIndexed { idx, agg -> agg.toTopSong(idx + 1) }

        val mostCompletedSong = songMap.values
            .filter { it.completedCount > 0 }
            .maxWithOrNull(
                compareBy<SongAgg> { it.completedCount }
                    .thenBy { it.listenMs }
                    .thenBy { it.playCount }
            )
            ?.toTopSong(1)

        val mostSkippedSong = songMap.values
            .filter { it.skipCount > 0 }
            .maxWithOrNull(
                compareBy<SongAgg> { it.skipCount }
                    .thenBy { it.attemptCount }
                    .thenBy { it.title }
            )
            ?.toTopSong(1)

        // First and last songs heard in period (strictly qualified plays)
        val firstSong = qualifiedEvents
            .minByOrNull { it.playedAtMs }
            ?.let { ev ->
                val cat = catalogSongLookup[ev.songId] ?: catalogSongLookup[ev.songPath]
                WrappedFirstSong(
                    songId = ev.songId,
                    songPath = cat?.path ?: ev.songPath,
                    title = cat?.title ?: ev.songTitle,
                    artistName = cat?.artist ?: ev.artistName,
                    albumName = cat?.album ?: ev.albumName,
                    artworkUri = cat?.coverUrl ?: cat?.artworkUri ?: ev.artworkUri,
                    playedAtEpochMs = ev.playedAtMs
                )
            }

        val lastSong = qualifiedEvents
            .maxByOrNull { it.playedAtMs }
            ?.let { ev ->
                val cat = catalogSongLookup[ev.songId] ?: catalogSongLookup[ev.songPath]
                WrappedFirstSong(
                    songId = ev.songId,
                    songPath = cat?.path ?: ev.songPath,
                    title = cat?.title ?: ev.songTitle,
                    artistName = cat?.artist ?: ev.artistName,
                    albumName = cat?.album ?: ev.albumName,
                    artworkUri = cat?.coverUrl ?: cat?.artworkUri ?: ev.artworkUri,
                    playedAtEpochMs = ev.playedAtMs
                )
            }

        // Top Artists (Top 20 with daysListened, firstHeard, replayCount, and artist's #1 song)
        data class ArtistAgg(
            val key: String,
            var artistId: String?,
            var artistName: String,
            var imageUrl: String?,
            var playCount: Int = 0,
            var explicitReplayCount: Int = 0,
            var listenMs: Long = 0L,
            var firstHeardMs: Long = Long.MAX_VALUE,
            val songKeys: MutableSet<String> = hashSetOf(),
            val datesListened: MutableSet<LocalDate> = hashSetOf(),
            val songListenMs: MutableMap<String, Pair<String, Long>> = linkedMapOf()
        )
        val artistMap = linkedMapOf<String, ArtistAgg>()
        for (ev in uniqueEvents) {
            val normalizedName = ev.artistName.trim().ifBlank { "Unknown Artist" }
            val key = normalizedName.lowercase(Locale.ROOT)
            val artistImg = artistImageLookup[ev.artistId ?: ""] ?: artistImageLookup[key]
            val agg = artistMap.getOrPut(key) {
                ArtistAgg(
                    key = key,
                    artistId = ev.artistId,
                    artistName = normalizedName,
                    imageUrl = artistImg ?: ev.artworkUri
                )
            }
            if (!artistImg.isNullOrBlank()) {
                agg.imageUrl = artistImg
            } else if (agg.imageUrl.isNullOrBlank()) {
                agg.imageUrl = ev.artworkUri
            }
            agg.listenMs += ev.listenedMs
            if (ev.eventType.equals("replay", ignoreCase = true) || ev.lifecycleMetadataJson.contains("\"replay\"")) {
                agg.explicitReplayCount += 1
            }
            if (ev.isQualifiedPlay) {
                agg.playCount += 1
                agg.songKeys += ev.songId
                if (ev.playedAtMs < agg.firstHeardMs) agg.firstHeardMs = ev.playedAtMs
                val zdtDate = Instant.ofEpochMilli(ev.playedAtMs).atZone(WrappedScheduleManager.DHAKA_ZONE).toLocalDate()
                agg.datesListened += zdtDate
                val prevSong = agg.songListenMs[ev.songId]
                val nextTitle = catalogSongLookup[ev.songId]?.title ?: ev.songTitle
                agg.songListenMs[ev.songId] = nextTitle to ((prevSong?.second ?: 0L) + ev.listenedMs)
            }
        }

        fun ArtistAgg.toTopArtist(rank: Int): WrappedTopArtist {
            val bestSong = songListenMs.entries.maxByOrNull { it.value.second }
            return WrappedTopArtist(
                rank = rank,
                artistId = artistId,
                artistName = artistName,
                imageUrl = imageUrl,
                playCount = playCount,
                listenMs = listenMs,
                distinctSongs = songKeys.size,
                firstHeardEpochMs = if (firstHeardMs == Long.MAX_VALUE) 0L else firstHeardMs,
                daysListened = datesListened.size,
                topSongId = bestSong?.key,
                topSongTitle = bestSong?.value?.first
            )
        }

        val topArtists = artistMap.values
            .filter { it.playCount > 0 }
            .sortedWith(compareByDescending<ArtistAgg> { it.listenMs }.thenByDescending { it.playCount })
            .take(20)
            .mapIndexed { idx, a -> a.toTopArtist(idx + 1) }

        val mostReplayedArtist = artistMap.values
            .filter { it.playCount > 1 || it.explicitReplayCount > 0 }
            .maxWithOrNull(
                compareBy<ArtistAgg> { maxOf(it.explicitReplayCount, (it.playCount - it.songKeys.size).coerceAtLeast(0)) }
                    .thenBy { it.playCount }
                    .thenBy { it.listenMs }
            )
            ?.toTopArtist(1)

        // Top Albums (up to 10)
        data class AlbumAgg(
            var albumName: String,
            var artistName: String,
            var artworkUri: String?,
            var playCount: Int = 0,
            var listenMs: Long = 0L
        )
        val albumMap = linkedMapOf<String, AlbumAgg>()
        for (ev in uniqueEvents) {
            val album = ev.albumName.trim()
            if (album.isBlank()) continue
            val key = album.lowercase(Locale.ROOT)
            val agg = albumMap.getOrPut(key) { AlbumAgg(album, ev.artistName, ev.artworkUri) }
            if (agg.artworkUri.isNullOrBlank()) agg.artworkUri = ev.artworkUri
            agg.listenMs += ev.listenedMs
            if (ev.isQualifiedPlay) agg.playCount += 1
        }
        val topAlbums = albumMap.values
            .filter { it.playCount > 0 }
            .sortedWith(compareByDescending<AlbumAgg> { it.listenMs }.thenByDescending { it.playCount })
            .take(10)
            .mapIndexed { idx, a ->
                WrappedTopAlbum(
                    rank = idx + 1,
                    albumName = a.albumName,
                    artistName = a.artistName,
                    artworkUri = a.artworkUri,
                    playCount = a.playCount,
                    listenMs = a.listenMs
                )
            }

        // Top Genres + representative #1 song per genre
        data class GenreAgg(
            var genre: String,
            var listenMs: Long = 0L,
            var playCount: Int = 0,
            val songTotals: MutableMap<String, Long> = hashMapOf()
        )
        val genreMap = linkedMapOf<String, GenreAgg>()
        for (ev in uniqueEvents) {
            val g = ev.genre.trim().ifBlank { "Other" }
            val agg = genreMap.getOrPut(g.lowercase(Locale.ROOT)) { GenreAgg(g) }
            agg.listenMs += ev.listenedMs
            if (ev.isQualifiedPlay) {
                agg.playCount += 1
                agg.songTotals[ev.songId] = (agg.songTotals[ev.songId] ?: 0L) + ev.listenedMs
            }
        }
        val genres = genreMap.values
            .sortedByDescending { it.listenMs }
            .take(10)
            .map { g ->
                val pct = if (totalListenMs > 0L) ((g.listenMs.toDouble() / totalListenMs.toDouble()) * 1000.0).roundToInt() / 10f else 0f
                val bestSongId = g.songTotals.maxByOrNull { it.value }?.key
                val bestTopSong = bestSongId?.let { id ->
                    songMap[id]?.let { agg ->
                        WrappedTopSong(
                            rank = 1,
                            songId = agg.songId,
                            songPath = agg.songPath,
                            title = agg.title,
                            artistId = agg.artistId,
                            artistName = agg.artistName,
                            albumName = agg.albumName,
                            genre = agg.genre,
                            artworkUri = agg.artworkUri,
                            audioUrl = agg.audioUrl,
                            isOnline = agg.isOnline,
                            trackDurationMs = agg.trackDurationMs,
                            playCount = agg.playCount,
                            listenMs = agg.listenMs
                        )
                    }
                }
                WrappedGenreStat(
                    genre = g.genre,
                    listenMs = g.listenMs,
                    playCount = g.playCount,
                    percentage = pct,
                    topSong = bestTopSong
                )
            }

        // Genuine Discoveries
        val discoveries = songMap.values
            .filter { it.playCount > 0 && it.songId !in priorHeardSongIds && it.songPath !in priorHeardSongPaths }
            .sortedWith(compareByDescending<SongAgg> { it.playCount }.thenBy { it.firstHeardMs })
            .take(15)
            .map {
                WrappedDiscoveryItem(
                    songId = it.songId,
                    songPath = it.songPath,
                    title = it.title,
                    artistName = it.artistName,
                    artworkUri = it.artworkUri,
                    firstHeardEpochMs = it.firstHeardMs,
                    playCount = it.playCount
                )
            }

        // Top Playlist (strictly from real recorded playlist context events)
        val topPlaylist = uniqueEvents
            .filter { it.playbackContext.equals("playlist", true) && !it.contextPlaylistName.isNullOrBlank() }
            .groupBy { (it.contextPlaylistId ?: it.contextPlaylistName!!.trim().lowercase(Locale.ROOT)) }
            .values
            .mapNotNull { group ->
                val qCount = group.count { it.isQualifiedPlay }
                if (qCount <= 0) null else {
                    val sample = group.first()
                    WrappedTopPlaylist(
                        playlistId = sample.contextPlaylistId,
                        playlistName = sample.contextPlaylistName!!,
                        playCount = qCount,
                        listenMs = group.sumOf { it.listenedMs },
                        artworkUri = group.firstNotNullOfOrNull { it.artworkUri?.takeIf(String::isNotBlank) }
                    )
                }
            }
            .maxByOrNull { it.listenMs }

        // Data-gated Listening Age (requires >= 5 qualified plays with real release year > 1940)
        val currentYear = Year.now(WrappedScheduleManager.DHAKA_ZONE).value
        var yearSampleCount = 0
        var weightedYearSum = 0.0
        var weightedMsSum = 0.0
        for (ev in qualifiedEvents) {
            val catalogYear = catalogSongLookup[ev.songId]?.year ?: catalogSongLookup[ev.songPath]?.year ?: 0
            val y = if (ev.trackReleaseYear in 1940..(currentYear + 1)) ev.trackReleaseYear
            else if (catalogYear in 1940..(currentYear + 1)) catalogYear
            else 0
            if (y > 0) {
                yearSampleCount++
                val w = ev.listenedMs.coerceAtLeast(1L).toDouble()
                weightedYearSum += y * w
                weightedMsSum += w
            }
        }
        val listeningAge = if (yearSampleCount >= 5 && weightedMsSum > 0.0) {
            val avgReleaseYear = (weightedYearSum / weightedMsSum).roundToInt()
            val computedAge = ((currentYear - avgReleaseYear) + 18).coerceIn(16, 85)
            WrappedListeningAge(
                age = computedAge,
                weightedReleaseYear = avgReleaseYear,
                sampleTracks = yearSampleCount,
                explanation = "Based on $yearSampleCount qualified tracks whose weighted release era centers around $avgReleaseYear."
            )
        } else null

        // Longest, average, and consecutive chained listening sessions
        val sessionGroups = uniqueEvents.groupBy { it.sessionId }.values
        val longestSessionMs = sessionGroups.maxOfOrNull { grp -> grp.sumOf { it.listenedMs } } ?: 0L
        val avgSessionDurationMs = if (sessionGroups.isNotEmpty()) {
            sessionGroups.sumOf { grp -> grp.sumOf { it.listenedMs } } / sessionGroups.size
        } else 0L
        val sortedSessionBounds = sessionGroups
            .map { grp ->
                (grp.minOfOrNull { it.playedAtMs } ?: 0L) to (grp.maxOfOrNull { it.endedAtMs } ?: 0L)
            }
            .sortedBy { it.first }
        var consecutiveSessionsMax = if (sortedSessionBounds.isNotEmpty()) 1 else 0
        var currentChain = if (sortedSessionBounds.isNotEmpty()) 1 else 0
        var prevSessionEndMs = sortedSessionBounds.firstOrNull()?.second ?: 0L
        for (i in 1 until sortedSessionBounds.size) {
            val (startMs, endMs) = sortedSessionBounds[i]
            if (startMs - prevSessionEndMs <= 15L * 60L * 1000L) {
                currentChain += 1
            } else {
                currentChain = 1
            }
            if (currentChain > consecutiveSessionsMax) consecutiveSessionsMax = currentChain
            prevSessionEndMs = maxOf(prevSessionEndMs, endMs)
        }

        // Habits (Asia/Dhaka timezone breakdown + Weekend vs Weekday + Daily Heatmap)
        var nightMs = 0L
        var dayMs = 0L
        var morningMs = 0L
        var afternoonMs = 0L
        var eveningMs = 0L
        var weekendMs = 0L
        var weekdayMs = 0L
        val hourListen = LongArray(24)
        val hourPlays = IntArray(24)
        val weekdayListen = LongArray(8)
        val dateListen = linkedMapOf<LocalDate, Long>()
        val datePlays = linkedMapOf<LocalDate, Int>()
        val dateSessions = linkedMapOf<LocalDate, MutableSet<String>>()
        val activeDates = hashSetOf<LocalDate>()
        val monthListen = LongArray(13)
        val monthPlays = IntArray(13)

        for (ev in uniqueEvents) {
            val zdt = Instant.ofEpochMilli(ev.playedAtMs).atZone(WrappedScheduleManager.DHAKA_ZONE)
            val hour = zdt.hour
            val weekday = zdt.dayOfWeek.value
            val date = zdt.toLocalDate()
            val month = zdt.monthValue

            if (hour >= 21 || hour < 5) nightMs += ev.listenedMs
            if (hour in 6..17) dayMs += ev.listenedMs
            when (hour) {
                in 5..11 -> morningMs += ev.listenedMs
                in 12..16 -> afternoonMs += ev.listenedMs
                in 17..20 -> eveningMs += ev.listenedMs
            }
            if (weekday == 6 || weekday == 7) {
                weekendMs += ev.listenedMs
            } else {
                weekdayMs += ev.listenedMs
            }
            hourListen[hour] += ev.listenedMs
            if (ev.isQualifiedPlay) hourPlays[hour] += 1
            weekdayListen[weekday] += ev.listenedMs
            dateListen[date] = (dateListen[date] ?: 0L) + ev.listenedMs
            if (ev.isQualifiedPlay) {
                activeDates += date
                datePlays[date] = (datePlays[date] ?: 0) + 1
            }
            dateSessions.getOrPut(date) { hashSetOf() }.add(ev.sessionId)
            monthListen[month] += ev.listenedMs
            if (ev.isQualifiedPlay) monthPlays[month] += 1
        }

        val sortedActiveDates = activeDates.sorted()
        var longestStreak = 0
        var runningStreak = 0
        var prevDate: LocalDate? = null
        for (d in sortedActiveDates) {
            runningStreak = if (prevDate != null && prevDate.plusDays(1) == d) runningStreak + 1 else 1
            if (runningStreak > longestStreak) longestStreak = runningStreak
            prevDate = d
        }
        val currentStreak = if (sortedActiveDates.isEmpty()) 0 else runningStreak

        val peakHour = if (uniqueEvents.isEmpty()) null else hourListen.indices.maxByOrNull { hourListen[it] }
        val peakWeekday = if (uniqueEvents.isEmpty()) null else (1..7).maxByOrNull { weekdayListen[it] }
        val mostActiveDateEntry = dateListen.maxByOrNull { it.value }
        val mostActiveMonth = if (uniqueEvents.isEmpty()) null else (1..12).maxByOrNull { monthListen[it] }

        val nightRatio = if (totalListenMs > 0L) nightMs.toDouble() / totalListenMs.toDouble() else 0.0
        val dayRatio = if (totalListenMs > 0L) dayMs.toDouble() / totalListenMs.toDouble() else 0.0
        val morningRatio = if (totalListenMs > 0L) morningMs.toDouble() / totalListenMs.toDouble() else 0.0
        val afternoonRatio = if (totalListenMs > 0L) afternoonMs.toDouble() / totalListenMs.toDouble() else 0.0
        val eveningRatio = if (totalListenMs > 0L) eveningMs.toDouble() / totalListenMs.toDouble() else 0.0
        val weekendRatio = if (totalListenMs > 0L) weekendMs.toDouble() / totalListenMs.toDouble() else 0.0
        val weekdayRatio = if (totalListenMs > 0L) weekdayMs.toDouble() / totalListenMs.toDouble() else 0.0
        val dailyHeatmap = dateListen.entries
            .sortedBy { it.key }
            .map { (date, ms) ->
                WrappedDailyHeatmapPoint(
                    date = date.toString(),
                    listenMs = ms,
                    qualifiedPlays = datePlays[date] ?: 0,
                    sessionsCount = dateSessions[date]?.size ?: 0
                )
            }
        val top3Ms = topSongs.take(3).sumOf { it.listenMs }
        val repeatConc = if (totalListenMs > 0L) top3Ms.toDouble() / totalListenMs.toDouble() else 0.0
        val uniqueQualifiedSongs = songMap.values.count { it.playCount > 0 }
        val uniqueQualifiedArtists = artistMap.values.count { it.playCount > 0 }
        val uniqueQualifiedAlbums = albumMap.values.count { it.playCount > 0 }
        val newArtistsCount = artistMap.values.count {
            it.playCount > 0 && it.artistName.lowercase(Locale.ROOT) !in priorArtists
        }
        val newAlbumsCount = albumMap.values.count {
            it.playCount > 0 && it.albumName.lowercase(Locale.ROOT) !in priorAlbums
        }
        val newGenresCount = genreMap.values.count {
            it.playCount > 0 &&
                !it.genre.equals("Unknown", true) &&
                !it.genre.equals("Other", true) &&
                it.genre.lowercase(Locale.ROOT) !in priorGenres
        }
        val distinctMeaningfulGenres = genres.count { !it.genre.equals("Unknown", true) && !it.genre.equals("Other", true) }
        val allDiscoveriesCount = songMap.values.count { it.playCount > 0 && it.songId !in priorHeardSongIds && it.songPath !in priorHeardSongPaths }
        val discoveryRatio = if (uniqueQualifiedSongs > 0) allDiscoveriesCount.toDouble() / uniqueQualifiedSongs.toDouble() else 0.0

        val personality = computePersonality(
            totalPlays = totalPlays,
            uniqueSongs = uniqueQualifiedSongs,
            nightRatio = nightRatio,
            dayRatio = dayRatio,
            repeatConcentration = repeatConc,
            discoveryRatio = discoveryRatio,
            genreCount = distinctMeaningfulGenres
        )

        val timeline = when (window.periodType) {
            WrappedPeriodType.YEARLY -> (1..12).map { m ->
                WrappedMonthPoint(
                    month = m,
                    label = Month.of(m).getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                    listenMs = monthListen[m],
                    plays = monthPlays[m]
                )
            }
            WrappedPeriodType.QUARTERLY -> {
                val q = (window.periodQuarter ?: window.periodMonth ?: 1).coerceIn(1, 3)
                val startM = (q - 1) * 3 + 1
                (startM..(startM + 2)).map { m ->
                    WrappedMonthPoint(
                        month = m,
                        label = Month.of(m).getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                        listenMs = monthListen[m],
                        plays = monthPlays[m]
                    )
                }
            }
            @Suppress("DEPRECATION")
            WrappedPeriodType.MONTHLY -> {
                val m = window.periodMonth ?: 1
                listOf(
                    WrappedMonthPoint(
                        month = m,
                        label = Month.of(m).getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                        listenMs = monthListen[m],
                        plays = monthPlays[m]
                    )
                )
            }
        }

        val topArtistShare = if (totalListenMs > 0L && topArtists.isNotEmpty()) {
            ((topArtists.first().listenMs.toDouble() / totalListenMs.toDouble()) * 1000.0).roundToInt() / 10f
        } else 0f

        val hourlyBreakdown = (0..23).map { h ->
            WrappedHourPoint(hour = h, listenMs = hourListen[h], plays = hourPlays[h])
        }
        val totalReplayCount = topSongs.sumOf { it.replayCount }
        val overallCompletionPct = if (overallDurationSamples > 0) {
            ((overallCompletionRatioSum / overallDurationSamples) * 10.0).roundToInt() / 10f
        } else if (uniqueEvents.isNotEmpty()) {
            (((overallCompletedCount.toDouble() / uniqueEvents.size.toDouble()) * 1000.0).roundToInt() / 10f)
        } else 0f

        return WrappedDataValidator.validatePersonalWrapped(
            PersonalWrappedData(
                userId = userId,
                displayName = displayName,
                periodType = window.periodType,
                periodKey = window.periodKey,
                periodYear = window.periodYear,
                periodMonth = window.periodMonth,
                displayTitle = window.displayTitle,
                windowStartEpochMs = window.windowStartEpochMs,
                windowEndEpochMs = window.windowEndEpochMs,
                publishedAtEpochMs = window.publishedAtEpochMs,
                expiresAtEpochMs = window.expiresAtEpochMs,
                isArchived = window.isArchivedNow,
                isImmutable = window.isArchivedNow,
                isEmpty = totalPlays == 0 && totalListenMs == 0L,
                totalListenMs = totalListenMs,
                totalQualifiedPlays = totalPlays,
                uniqueSongs = uniqueQualifiedSongs,
                uniqueArtists = uniqueQualifiedArtists,
                uniqueAlbums = uniqueQualifiedAlbums,
                topSongs = topSongs,
                topArtists = topArtists,
                topAlbums = topAlbums,
                genres = genres,
                discoveries = discoveries,
                discoveryCount = allDiscoveriesCount,
                habits = WrappedHabits(
                    activeDays = activeDates.size,
                    longestStreakDays = longestStreak,
                    nightRatioPercent = ((nightRatio * 1000.0).roundToInt() / 10f),
                    dayRatioPercent = ((dayRatio * 1000.0).roundToInt() / 10f),
                    peakHourDhaka = peakHour,
                    peakWeekdayIso = peakWeekday,
                    mostActiveDate = mostActiveDateEntry?.key?.toString(),
                    mostActiveDateMs = mostActiveDateEntry?.value ?: 0L,
                    mostActiveMonth = mostActiveMonth,
                    mostActiveMonthMs = mostActiveMonth?.let { monthListen[it] } ?: 0L,
                    currentStreakDays = currentStreak,
                    morningRatioPercent = ((morningRatio * 1000.0).roundToInt() / 10f),
                    afternoonRatioPercent = ((afternoonRatio * 1000.0).roundToInt() / 10f),
                    eveningRatioPercent = ((eveningRatio * 1000.0).roundToInt() / 10f),
                    weekendListenMs = weekendMs,
                    weekdayListenMs = weekdayMs,
                    weekendRatioPercent = ((weekendRatio * 1000.0).roundToInt() / 10f),
                    weekdayRatioPercent = ((weekdayRatio * 1000.0).roundToInt() / 10f)
                ),
                timeline = timeline,
                personality = personality,
                comparison = WrappedComparison(
                    prevListenMs = prevListenMs,
                    prevPlays = prevPlays,
                    listenDeltaMs = totalListenMs - prevListenMs,
                    playsDelta = totalPlays - prevPlays,
                    hasPreviousData = prevPlays > 0 || prevListenMs > 0L
                ),
                longestSessionMs = longestSessionMs,
                avgDailyListenMs = if (activeDates.isNotEmpty()) totalListenMs / activeDates.size else 0L,
                artistLoyaltyPercent = topArtistShare,
                genreDiversityCount = distinctMeaningfulGenres,
                discoveryScorePercent = ((discoveryRatio * 1000.0).roundToInt() / 10f),
                firstSong = firstSong,
                mostReplayedSong = topSongs.firstOrNull(),
                topPlaylist = topPlaylist,
                listeningAge = listeningAge,
                audioTwin = WrappedAudioTwin(hasMatch = false, reason = "requires_community_sync"),
                lastSong = lastSong,
                avgSessionDurationMs = avgSessionDurationMs,
                newArtistsCount = newArtistsCount,
                newAlbumsCount = newAlbumsCount,
                newGenresCount = newGenresCount,
                totalSkipCount = totalSkipCount,
                totalReplayCount = totalReplayCount,
                overallCompletionPercent = overallCompletionPct.coerceIn(0f, 100f),
                hourlyBreakdown = hourlyBreakdown,
                mostCompletedSong = mostCompletedSong,
                mostSkippedSong = mostSkippedSong,
                mostReplayedArtist = mostReplayedArtist,
                consecutiveSessionsMax = consecutiveSessionsMax,
                dailyHeatmap = dailyHeatmap,
                calculationVersion = 5,
                periodQuarter = window.periodQuarter
            )
        )
    }

    fun computePersonalVsGlobalComparison(
        personal: PersonalWrappedData,
        global: GlobalWrappedData?
    ): PersonalVsGlobalComparison? {
        if (personal.isEmpty || global == null || !global.isSufficientData) return null

        val personalSongIds = personal.topSongs.mapTo(hashSetOf()) { it.songId }
        val sharedSongs = global.topSongs.count { it.songId in personalSongIds }

        val personalArtists = personal.topArtists.map { it.artistName.lowercase(Locale.ROOT) }.toSet()
        val sharedArtist = global.topArtists.firstOrNull {
            it.artistName.lowercase(Locale.ROOT) in personalArtists
        }?.artistName

        val personalGenres = personal.genres.map { it.genre.lowercase(Locale.ROOT) }.toSet()
        val sharedGenre = global.genres.firstOrNull {
            it.genre.lowercase(Locale.ROOT) in personalGenres
        }?.genre

        val multiplier = if (global.avgListenMsPerListener > 0L && personal.totalListenMs > 0L) {
            ((personal.totalListenMs.toDouble() / global.avgListenMsPerListener.toDouble()) * 10.0).roundToInt() / 10f
        } else null

        val summary = when {
            sharedArtist != null -> "You and the Glass Music community both had $sharedArtist in your top rotation."
            sharedSongs > 0 -> "You shared $sharedSongs of the community's Top 10 songs this period."
            multiplier != null && multiplier >= 1.2f -> "You listened ${multiplier}x more than the average Glass Music listener."
            sharedGenre != null -> "Your taste aligned with the community around $sharedGenre."
            else -> "Your soundprint stood apart from the mainstream community charts."
        }

        return PersonalVsGlobalComparison(
            sharedTopSongsCount = sharedSongs,
            sharedTopArtistName = sharedArtist,
            sharedTopGenre = sharedGenre,
            userVsCommunityAverageMultiplier = multiplier,
            summaryLine = summary
        )
    }

    fun parsePersonalSnapshotJson(
        snapshotObj: JSONObject,
        displayNameFallback: String = "Glass Listener",
        linkedPlaylistId: Long? = null,
        artistImageLookup: Map<String, String> = emptyMap(),
        catalogSongLookup: Map<String, Song> = emptyMap(),
        audioTwinOverride: JSONObject? = null
    ): PersonalWrappedData = WrappedJsonCodec.parsePersonalSnapshotJson(
        snapshotObj = snapshotObj,
        displayNameFallback = displayNameFallback,
        linkedPlaylistId = linkedPlaylistId,
        artistImageLookup = artistImageLookup,
        catalogSongLookup = catalogSongLookup,
        audioTwinOverride = audioTwinOverride
    )

    fun serializePersonalToJson(data: PersonalWrappedData): JSONObject =
        WrappedJsonCodec.serializePersonalToJson(data)

    fun parseGlobalSnapshotJson(
        snapshotObj: JSONObject,
        artistImageLookup: Map<String, String> = emptyMap(),
        catalogSongLookup: Map<String, Song> = emptyMap()
    ): GlobalWrappedData = WrappedJsonCodec.parseGlobalSnapshotJson(
        snapshotObj = snapshotObj,
        artistImageLookup = artistImageLookup,
        catalogSongLookup = catalogSongLookup
    )

    fun serializeGlobalToJson(data: GlobalWrappedData): JSONObject =
        WrappedJsonCodec.serializeGlobalToJson(data)
}
