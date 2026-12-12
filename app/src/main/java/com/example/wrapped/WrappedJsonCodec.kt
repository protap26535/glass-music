package com.example.wrapped

import com.example.data.Song
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/**
 * Serialization and deserialization codec between Supabase snapshot/RPC JSON
 * (plus local Room JSON cache) and immutable [PersonalWrappedData],
 * [GlobalWrappedData], and [WrappedAudioTwin] models.
 */
object WrappedJsonCodec {

    fun parsePersonalSnapshotJson(
        snapshotObj: JSONObject,
        displayNameFallback: String = "Glass Listener",
        linkedPlaylistId: Long? = null,
        artistImageLookup: Map<String, String> = emptyMap(),
        catalogSongLookup: Map<String, Song> = emptyMap(),
        audioTwinOverride: JSONObject? = null
    ): PersonalWrappedData {
        val periodType = WrappedPeriodType.fromWire(snapshotObj.optString("period_type"))
        val periodYear = snapshotObj.optInt("period_year", 2026)
        val periodMonth = if (snapshotObj.isNull("period_month")) null else snapshotObj.optInt("period_month")
        val rawQuarter = if (snapshotObj.isNull("period_quarter")) null else snapshotObj.optInt("period_quarter")
        val periodQuarter = when (periodType) {
            WrappedPeriodType.QUARTERLY -> (rawQuarter ?: periodMonth ?: 1).coerceIn(1, 3)
            else -> null
        }
        val window = resolveWindowForJson(periodType, periodYear, periodMonth, periodQuarter)

        val payload = snapshotObj.optJSONObject("payload") ?: snapshotObj
        val totals = payload.optJSONObject("totals") ?: JSONObject()
        val compObj = payload.optJSONObject("comparison") ?: JSONObject()
        val habitsObj = payload.optJSONObject("habits") ?: JSONObject()
        val personalityObj = payload.optJSONObject("personality") ?: JSONObject()

        val topSongs = parseTopSongsArray(payload.optJSONArray("top_songs"), catalogSongLookup)
        val topArtists = parseTopArtistsArray(payload.optJSONArray("top_artists"), artistImageLookup)
        val topAlbums = parseTopAlbumsArray(payload.optJSONArray("top_albums"))
        val genres = parseGenresArray(payload.optJSONArray("genres"), catalogSongLookup)
        val discoveries = parseDiscoveriesArray(payload.optJSONArray("discoveries"), catalogSongLookup)
        val timeline = parseTimelineArray(payload.optJSONArray("timeline"))
        val hourlyBreakdown = parseHourlyBreakdownArray(payload.optJSONArray("hourly_breakdown"))
        val dailyHeatmap = parseDailyHeatmapArray(payload.optJSONArray("daily_heatmap"))

        val totalListenMs = totals.optLong("total_listen_ms", snapshotObj.optLong("total_listen_ms", 0L))
        val totalPlays = totals.optInt("total_qualified_plays", snapshotObj.optInt("total_qualified_plays", 0))
        val activeDays = habitsObj.optInt("active_days", 0)

        val firstSong = payload.optJSONObject("first_song")?.let { fs ->
            val sid = fs.optString("song_id")
            if (sid.isBlank()) null else {
                val cat = catalogSongLookup[sid] ?: catalogSongLookup[fs.optString("song_path")]
                WrappedFirstSong(
                    songId = sid,
                    songPath = cat?.path ?: fs.optString("song_path").ifBlank { sid },
                    title = cat?.title ?: fs.optString("title", "Untitled Track"),
                    artistName = cat?.artist ?: fs.optString("artist_name", "Unknown Artist"),
                    albumName = cat?.album ?: fs.optString("album_name", "Unknown Album"),
                    artworkUri = (cat?.coverUrl ?: cat?.artworkUri)?.takeIf { it.isNotBlank() }
                        ?: fs.optString("artwork_url").ifBlank { null },
                    playedAtEpochMs = parseIsoOrEpoch(fs.opt("played_at"))
                )
            }
        }

        val lastSong = payload.optJSONObject("last_song")?.let { ls ->
            val sid = ls.optString("song_id")
            if (sid.isBlank()) null else {
                val cat = catalogSongLookup[sid] ?: catalogSongLookup[ls.optString("song_path")]
                WrappedFirstSong(
                    songId = sid,
                    songPath = cat?.path ?: ls.optString("song_path").ifBlank { sid },
                    title = cat?.title ?: ls.optString("title", "Untitled Track"),
                    artistName = cat?.artist ?: ls.optString("artist_name", "Unknown Artist"),
                    albumName = cat?.album ?: ls.optString("album_name", "Unknown Album"),
                    artworkUri = (cat?.coverUrl ?: cat?.artworkUri)?.takeIf { it.isNotBlank() }
                        ?: ls.optString("artwork_url").ifBlank { null },
                    playedAtEpochMs = parseIsoOrEpoch(ls.opt("played_at"))
                )
            }
        }

        val mostReplayedSong = payload.optJSONObject("most_replayed_song")?.let { mr ->
            parseTopSongObject(mr, 1, catalogSongLookup)
        } ?: topSongs.firstOrNull()
        val mostCompletedSong = payload.optJSONObject("most_completed_song")?.let { mc ->
            parseTopSongObject(mc, 1, catalogSongLookup)
        }
        val mostSkippedSong = payload.optJSONObject("most_skipped_song")?.let { ms ->
            parseTopSongObject(ms, 1, catalogSongLookup)
        }
        val mostReplayedArtist = payload.optJSONObject("most_replayed_artist")?.let { mra ->
            parseTopArtistObject(mra, 1, artistImageLookup)
        }

        val topPlaylist = payload.optJSONObject("top_playlist")?.let { tp ->
            val pname = tp.optString("playlist_name").trim()
            if (pname.isBlank()) null else WrappedTopPlaylist(
                playlistId = tp.optString("playlist_id").ifBlank { null },
                playlistName = pname,
                playCount = tp.optInt("play_count", 0),
                listenMs = tp.optLong("listen_ms", 0L),
                artworkUri = tp.optString("artwork_url").ifBlank { null }
            )
        }

        val listeningAge = payload.optJSONObject("listening_age")?.let { la ->
            val age = la.optInt("age", 0)
            val year = la.optInt("weighted_release_year", 0)
            val sample = la.optInt("sample_tracks", 0)
            if (age <= 0 || year < 1940 || sample < 5) null else WrappedListeningAge(
                age = age,
                weightedReleaseYear = year,
                sampleTracks = sample,
                explanation = la.optString("explanation").ifBlank {
                    "Based on $sample qualified tracks centering around $year."
                }
            )
        }

        val twinObj = audioTwinOverride ?: payload.optJSONObject("audio_twin") ?: snapshotObj.optJSONObject("audio_twin")
        val audioTwin = twinObj?.let { parseAudioTwinJson(it, catalogSongLookup) }

        val uniqueSongs = totals.optInt("unique_songs", snapshotObj.optInt("unique_songs_count", topSongs.size))
        val discoveryCount = payload.optInt("discovery_count", discoveries.size)
        val topArtistShare = if (totals.has("artist_loyalty_percent")) {
            totals.optDouble("artist_loyalty_percent", 0.0).toFloat()
        } else if (totalListenMs > 0L && topArtists.isNotEmpty()) {
            ((topArtists.first().listenMs.toDouble() / totalListenMs.toDouble()) * 1000.0).toInt() / 10f
        } else 0f

        val distinctGenresCount = totals.optInt(
            "genre_diversity_count",
            genres.count { !it.genre.equals("Unknown", true) && !it.genre.equals("Other", true) }
        )

        return PersonalWrappedData(
            userId = snapshotObj.optString("user_id", "local_device"),
            displayName = snapshotObj.optString("display_name").ifBlank { displayNameFallback },
            periodType = periodType,
            periodKey = snapshotObj.optString("period_key").ifBlank { window.periodKey },
            periodYear = periodYear,
            periodMonth = periodMonth,
            displayTitle = window.displayTitle,
            windowStartEpochMs = window.windowStartEpochMs,
            windowEndEpochMs = window.windowEndEpochMs,
            publishedAtEpochMs = window.publishedAtEpochMs,
            expiresAtEpochMs = window.expiresAtEpochMs,
            isArchived = snapshotObj.optString("status") == "archived" || window.isArchivedNow,
            isImmutable = snapshotObj.optBoolean("is_immutable", true),
            isEmpty = payload.optBoolean("is_empty", totalPlays == 0 && totalListenMs == 0L),
            totalListenMs = totalListenMs,
            totalQualifiedPlays = totalPlays,
            uniqueSongs = uniqueSongs,
            uniqueArtists = totals.optInt("unique_artists", snapshotObj.optInt("unique_artists_count", topArtists.size)),
            uniqueAlbums = totals.optInt("unique_albums", topAlbums.size),
            topSongs = topSongs,
            topArtists = topArtists,
            topAlbums = topAlbums,
            genres = genres,
            discoveries = discoveries,
            discoveryCount = discoveryCount,
            habits = WrappedHabits(
                activeDays = activeDays,
                longestStreakDays = habitsObj.optInt("longest_streak_days", 0),
                nightRatioPercent = habitsObj.optDouble("night_ratio", 0.0).toFloat(),
                dayRatioPercent = habitsObj.optDouble("day_ratio", 0.0).toFloat(),
                peakHourDhaka = if (habitsObj.isNull("peak_hour_dhaka")) null else habitsObj.optInt("peak_hour_dhaka"),
                peakWeekdayIso = if (habitsObj.isNull("peak_weekday_iso")) null else habitsObj.optInt("peak_weekday_iso"),
                mostActiveDate = habitsObj.optString("most_active_date").ifBlank { null },
                mostActiveDateMs = habitsObj.optLong("most_active_date_ms", 0L),
                mostActiveMonth = if (habitsObj.isNull("most_active_month")) null else habitsObj.optInt("most_active_month"),
                mostActiveMonthMs = habitsObj.optLong("most_active_month_ms", 0L),
                currentStreakDays = habitsObj.optInt("current_streak_days", snapshotObj.optInt("current_streak", 0)),
                morningRatioPercent = habitsObj.optDouble("morning_ratio", 0.0).toFloat(),
                afternoonRatioPercent = habitsObj.optDouble("afternoon_ratio", 0.0).toFloat(),
                eveningRatioPercent = habitsObj.optDouble("evening_ratio", 0.0).toFloat(),
                weekendListenMs = habitsObj.optLong("weekend_listen_ms", 0L),
                weekdayListenMs = habitsObj.optLong("weekday_listen_ms", 0L),
                weekendRatioPercent = habitsObj.optDouble("weekend_ratio", 0.0).toFloat(),
                weekdayRatioPercent = habitsObj.optDouble("weekday_ratio", 0.0).toFloat()
            ),
            timeline = timeline,
            personality = WrappedPersonality(
                code = personalityObj.optString("code", snapshotObj.optString("listening_personality_code", "fresh_explorer")),
                title = personalityObj.optString("title", snapshotObj.optString("personality_title", "The Fresh Listener")),
                subtitle = personalityObj.optString("subtitle", "Every track shapes your personal soundprint."),
                reason = personalityObj.optString("reason", "")
            ),
            comparison = WrappedComparison(
                prevListenMs = compObj.optLong("prev_listen_ms", 0L),
                prevPlays = compObj.optInt("prev_plays", 0),
                listenDeltaMs = compObj.optLong("listen_delta_ms", 0L),
                playsDelta = compObj.optInt("plays_delta", 0),
                hasPreviousData = compObj.optBoolean("has_previous_data", false)
            ),
            linkedPlaylistId = linkedPlaylistId ?: snapshotObj.optLong("linked_playlist_id", -1L).takeIf { it > 0L },
            linkedPlaylistName = snapshotObj.optString("linked_playlist_name").ifBlank { null },
            longestSessionMs = totals.optLong("longest_session_ms", 0L),
            avgDailyListenMs = totals.optLong(
                "avg_daily_listen_ms",
                if (activeDays > 0) totalListenMs / activeDays else 0L
            ),
            artistLoyaltyPercent = topArtistShare,
            genreDiversityCount = distinctGenresCount,
            discoveryScorePercent = totals.optDouble(
                "discovery_score_percent",
                if (uniqueSongs > 0) (discoveryCount.toDouble() / uniqueSongs.toDouble()) * 100.0 else 0.0
            ).toFloat(),
            firstSong = firstSong,
            mostReplayedSong = mostReplayedSong,
            topPlaylist = topPlaylist,
            listeningAge = listeningAge,
            audioTwin = audioTwin,
            lastSong = lastSong,
            avgSessionDurationMs = totals.optLong("avg_session_duration_ms", 0L),
            newArtistsCount = totals.optInt("new_artists_count", 0),
            newAlbumsCount = totals.optInt("new_albums_count", 0),
            newGenresCount = totals.optInt("new_genres_count", 0),
            totalSkipCount = totals.optInt("total_skip_count", 0),
            totalReplayCount = totals.optInt("total_replay_count", 0),
            overallCompletionPercent = totals.optDouble("overall_completion_percent", 0.0).toFloat(),
            hourlyBreakdown = hourlyBreakdown,
            mostCompletedSong = mostCompletedSong,
            mostSkippedSong = mostSkippedSong,
            mostReplayedArtist = mostReplayedArtist,
            consecutiveSessionsMax = totals.optInt("consecutive_sessions_max", 0),
            dailyHeatmap = dailyHeatmap,
            calculationVersion = snapshotObj.optInt("calculation_version", payload.optInt("calculation_version", 4)),
            periodQuarter = periodQuarter
        )
    }

    fun parseAudioTwinJson(obj: JSONObject, catalogSongLookup: Map<String, Song> = emptyMap()): WrappedAudioTwin {
        val hasMatch = obj.optBoolean("has_match", false)
        if (!hasMatch) {
            return WrappedAudioTwin(
                hasMatch = false,
                reason = obj.optString("reason").ifBlank { null }
            )
        }
        val sharedArtists = buildList {
            val arr = obj.optJSONArray("shared_artists") ?: JSONArray()
            for (i in 0 until arr.length()) {
                arr.optString(i).trim().takeIf { it.isNotBlank() }?.let(::add)
            }
        }
        val sharedGenres = buildList {
            val arr = obj.optJSONArray("shared_genres") ?: JSONArray()
            for (i in 0 until arr.length()) {
                arr.optString(i).trim().takeIf { it.isNotBlank() }?.let(::add)
            }
        }
        val sharedSongs = parseTopSongsArray(obj.optJSONArray("shared_songs"), catalogSongLookup)
        val recommended = obj.optJSONObject("recommended_song")?.let {
            parseTopSongObject(it, 1, catalogSongLookup)
        }
        return WrappedAudioTwin(
            hasMatch = true,
            matchScorePercent = obj.optInt("match_score_percent", 0).coerceIn(0, 100),
            sharedArtists = sharedArtists,
            sharedGenres = sharedGenres,
            sharedSongs = sharedSongs,
            recommendedSong = recommended,
            reason = null
        )
    }

    fun serializePersonalToJson(data: PersonalWrappedData): JSONObject {
        val payload = JSONObject().apply {
            put("period_type", data.periodType.wireValue)
            put("period_key", data.periodKey)
            put("period_year", data.periodYear)
            put("period_month", data.periodMonth ?: JSONObject.NULL)
            put("period_quarter", data.periodQuarter ?: JSONObject.NULL)
            put("is_empty", data.isEmpty)
            put("totals", JSONObject().apply {
                put("total_listen_ms", data.totalListenMs)
                put("total_qualified_plays", data.totalQualifiedPlays)
                put("unique_songs", data.uniqueSongs)
                put("unique_artists", data.uniqueArtists)
                put("unique_albums", data.uniqueAlbums)
                put("longest_session_ms", data.longestSessionMs)
                put("avg_session_duration_ms", data.avgSessionDurationMs)
                put("avg_daily_listen_ms", data.avgDailyListenMs)
                put("artist_loyalty_percent", data.artistLoyaltyPercent)
                put("genre_diversity_count", data.genreDiversityCount)
                put("discovery_score_percent", data.discoveryScorePercent)
                put("new_artists_count", data.newArtistsCount)
                put("new_albums_count", data.newAlbumsCount)
                put("new_genres_count", data.newGenresCount)
                put("total_skip_count", data.totalSkipCount)
                put("total_replay_count", data.totalReplayCount)
                put("overall_completion_percent", data.overallCompletionPercent)
                put("consecutive_sessions_max", data.consecutiveSessionsMax)
            })
            put("calculation_version", data.calculationVersion)
            put("comparison", JSONObject().apply {
                put("prev_listen_ms", data.comparison.prevListenMs)
                put("prev_plays", data.comparison.prevPlays)
                put("listen_delta_ms", data.comparison.listenDeltaMs)
                put("plays_delta", data.comparison.playsDelta)
                put("has_previous_data", data.comparison.hasPreviousData)
            })
            put("first_song", data.firstSong?.let { fs ->
                JSONObject().apply {
                    put("song_id", fs.songId)
                    put("song_path", fs.songPath)
                    put("title", fs.title)
                    put("artist_name", fs.artistName)
                    put("album_name", fs.albumName)
                    put("artwork_url", fs.artworkUri ?: "")
                    put("played_at", fs.playedAtEpochMs)
                }
            } ?: JSONObject.NULL)
            put("last_song", data.lastSong?.let { ls ->
                JSONObject().apply {
                    put("song_id", ls.songId)
                    put("song_path", ls.songPath)
                    put("title", ls.title)
                    put("artist_name", ls.artistName)
                    put("album_name", ls.albumName)
                    put("artwork_url", ls.artworkUri ?: "")
                    put("played_at", ls.playedAtEpochMs)
                }
            } ?: JSONObject.NULL)
            put("most_replayed_song", data.mostReplayedSong?.let { serializeTopSongObject(it) } ?: JSONObject.NULL)
            put("most_completed_song", data.mostCompletedSong?.let { serializeTopSongObject(it) } ?: JSONObject.NULL)
            put("most_skipped_song", data.mostSkippedSong?.let { serializeTopSongObject(it) } ?: JSONObject.NULL)
            put("most_replayed_artist", data.mostReplayedArtist?.let { a ->
                JSONObject().apply {
                    put("rank", a.rank)
                    put("artist_id", a.artistId ?: "")
                    put("artist_name", a.artistName)
                    put("image_url", a.imageUrl ?: "")
                    put("play_count", a.playCount)
                    put("listen_ms", a.listenMs)
                    put("distinct_songs", a.distinctSongs)
                    put("days_listened", a.daysListened)
                    put("top_song_id", a.topSongId ?: "")
                    put("top_song_title", a.topSongTitle ?: "")
                }
            } ?: JSONObject.NULL)
            put("top_playlist", data.topPlaylist?.let { tp ->
                JSONObject().apply {
                    put("playlist_id", tp.playlistId ?: "")
                    put("playlist_name", tp.playlistName)
                    put("play_count", tp.playCount)
                    put("listen_ms", tp.listenMs)
                    put("artwork_url", tp.artworkUri ?: "")
                }
            } ?: JSONObject.NULL)
            put("listening_age", data.listeningAge?.let { la ->
                JSONObject().apply {
                    put("age", la.age)
                    put("weighted_release_year", la.weightedReleaseYear)
                    put("sample_tracks", la.sampleTracks)
                    put("explanation", la.explanation)
                }
            } ?: JSONObject.NULL)
            put("audio_twin", data.audioTwin?.let { serializeAudioTwin(it) } ?: JSONObject.NULL)
            put("top_songs", JSONArray().apply { data.topSongs.forEach { put(serializeTopSongObject(it)) } })
            put("top_artists", JSONArray().apply {
                data.topArtists.forEach { a ->
                    put(JSONObject().apply {
                        put("rank", a.rank)
                        put("artist_id", a.artistId ?: "")
                        put("artist_name", a.artistName)
                        put("image_url", a.imageUrl ?: "")
                        put("play_count", a.playCount)
                        put("listen_ms", a.listenMs)
                        put("distinct_songs", a.distinctSongs)
                        put("unique_listeners", a.uniqueListeners)
                        put("first_heard_at", a.firstHeardEpochMs)
                        put("days_listened", a.daysListened)
                        put("top_song_id", a.topSongId ?: "")
                        put("top_song_title", a.topSongTitle ?: "")
                        if (a.topFanPercent != null) put("top_fan_percent", a.topFanPercent)
                        if (a.globalFanRank != null) put("global_fan_rank", a.globalFanRank)
                    })
                }
            })
            put("top_albums", JSONArray().apply {
                data.topAlbums.forEach { al ->
                    put(JSONObject().apply {
                        put("rank", al.rank)
                        put("album_name", al.albumName)
                        put("artist_name", al.artistName)
                        put("artwork_url", al.artworkUri ?: "")
                        put("play_count", al.playCount)
                        put("listen_ms", al.listenMs)
                    })
                }
            })
            put("genres", JSONArray().apply {
                data.genres.forEach { g ->
                    put(JSONObject().apply {
                        put("genre", g.genre)
                        put("listen_ms", g.listenMs)
                        put("play_count", g.playCount)
                        put("percentage", g.percentage)
                        if (g.topSong != null) put("top_song", serializeTopSongObject(g.topSong))
                    })
                }
            })
            put("discoveries", JSONArray().apply {
                data.discoveries.forEach { d ->
                    put(JSONObject().apply {
                        put("song_id", d.songId)
                        put("song_path", d.songPath)
                        put("title", d.title)
                        put("artist_name", d.artistName)
                        put("artwork_url", d.artworkUri ?: "")
                        put("first_heard_at", d.firstHeardEpochMs)
                        put("play_count", d.playCount)
                    })
                }
            })
            put("discovery_count", data.discoveryCount)
            put("habits", JSONObject().apply {
                put("active_days", data.habits.activeDays)
                put("longest_streak_days", data.habits.longestStreakDays)
                put("current_streak_days", data.habits.currentStreakDays)
                put("night_ratio", data.habits.nightRatioPercent)
                put("day_ratio", data.habits.dayRatioPercent)
                put("morning_ratio", data.habits.morningRatioPercent)
                put("afternoon_ratio", data.habits.afternoonRatioPercent)
                put("evening_ratio", data.habits.eveningRatioPercent)
                put("weekend_listen_ms", data.habits.weekendListenMs)
                put("weekday_listen_ms", data.habits.weekdayListenMs)
                put("weekend_ratio", data.habits.weekendRatioPercent)
                put("weekday_ratio", data.habits.weekdayRatioPercent)
                put("peak_hour_dhaka", data.habits.peakHourDhaka ?: JSONObject.NULL)
                put("peak_weekday_iso", data.habits.peakWeekdayIso ?: JSONObject.NULL)
                put("most_active_date", data.habits.mostActiveDate ?: "")
                put("most_active_date_ms", data.habits.mostActiveDateMs)
                put("most_active_month", data.habits.mostActiveMonth ?: JSONObject.NULL)
                put("most_active_month_ms", data.habits.mostActiveMonthMs)
            })
            put("timeline", JSONArray().apply {
                data.timeline.forEach { pt ->
                    put(JSONObject().apply {
                        put("month", pt.month)
                        put("listen_ms", pt.listenMs)
                        put("plays", pt.plays)
                    })
                }
            })
            put("hourly_breakdown", JSONArray().apply {
                data.hourlyBreakdown.forEach { pt ->
                    put(JSONObject().apply {
                        put("hour", pt.hour)
                        put("listen_ms", pt.listenMs)
                        put("plays", pt.plays)
                    })
                }
            })
            put("daily_heatmap", JSONArray().apply {
                data.dailyHeatmap.forEach { pt ->
                    put(JSONObject().apply {
                        put("date", pt.date)
                        put("listen_ms", pt.listenMs)
                        put("qualified_plays", pt.qualifiedPlays)
                        put("sessions_count", pt.sessionsCount)
                    })
                }
            })
            put("personality", JSONObject().apply {
                put("code", data.personality.code)
                put("title", data.personality.title)
                put("subtitle", data.personality.subtitle)
                put("reason", data.personality.reason)
            })
        }

        return JSONObject().apply {
            put("user_id", data.userId)
            put("display_name", data.displayName)
            put("period_type", data.periodType.wireValue)
            put("period_key", data.periodKey)
            put("period_year", data.periodYear)
            put("period_month", data.periodMonth ?: JSONObject.NULL)
            put("period_quarter", data.periodQuarter ?: JSONObject.NULL)
            put("status", if (data.isArchived) "archived" else "published")
            put("is_immutable", data.isImmutable)
            put("linked_playlist_id", data.linkedPlaylistId ?: -1L)
            put("linked_playlist_name", data.linkedPlaylistName ?: "")
            put("payload", payload)
        }
    }

    fun parseGlobalSnapshotJson(
        snapshotObj: JSONObject,
        artistImageLookup: Map<String, String> = emptyMap(),
        catalogSongLookup: Map<String, Song> = emptyMap()
    ): GlobalWrappedData {
        val periodType = WrappedPeriodType.fromWire(snapshotObj.optString("period_type"))
        val periodYear = snapshotObj.optInt("period_year", 2026)
        val periodMonth = if (snapshotObj.isNull("period_month")) null else snapshotObj.optInt("period_month")
        val rawQuarter = if (snapshotObj.isNull("period_quarter")) null else snapshotObj.optInt("period_quarter")
        val periodQuarter = when (periodType) {
            WrappedPeriodType.QUARTERLY -> (rawQuarter ?: periodMonth ?: 1).coerceIn(1, 3)
            else -> null
        }
        val window = resolveWindowForJson(periodType, periodYear, periodMonth, periodQuarter)
        val payload = snapshotObj.optJSONObject("payload") ?: snapshotObj
        val totals = payload.optJSONObject("totals") ?: JSONObject()
        val compObj = payload.optJSONObject("comparison") ?: JSONObject()

        val topSongs = parseTopSongsArray(payload.optJSONArray("top_songs"), catalogSongLookup)
        val topArtists = parseTopArtistsArray(payload.optJSONArray("top_artists"), artistImageLookup)
        val topAlbums = parseTopAlbumsArray(payload.optJSONArray("top_albums"))
        val genres = parseGenresArray(payload.optJSONArray("genres"), catalogSongLookup)

        val isSufficient = snapshotObj.optBoolean("is_sufficient_data", payload.optBoolean("is_sufficient_data", false))
        return GlobalWrappedData(
            periodType = periodType,
            periodKey = snapshotObj.optString("period_key").ifBlank { window.periodKey },
            periodYear = periodYear,
            periodMonth = periodMonth,
            displayTitle = "Global ${window.displayTitle}",
            windowStartEpochMs = window.windowStartEpochMs,
            windowEndEpochMs = window.windowEndEpochMs,
            publishedAtEpochMs = window.publishedAtEpochMs,
            expiresAtEpochMs = window.expiresAtEpochMs,
            isArchived = snapshotObj.optString("status") == "archived" || window.isArchivedNow,
            isSufficientData = isSufficient,
            minListenersRequired = payload.optInt("min_listeners_required", 3),
            eligibleListenersCount = snapshotObj.optInt("eligible_listeners_count", payload.optInt("eligible_listeners", 0)),
            excludedAdminEvents = snapshotObj.optBoolean("excluded_admin_events", payload.optBoolean("excluded_admin_events", true)),
            totalListenMs = totals.optLong("total_listen_ms", snapshotObj.optLong("total_listen_ms", 0L)),
            totalQualifiedPlays = totals.optInt("total_qualified_plays", snapshotObj.optInt("total_qualified_plays", 0)),
            avgListenMsPerListener = totals.optLong("avg_listen_ms_per_listener", 0L),
            topSongs = topSongs,
            topArtists = topArtists,
            genres = genres,
            peakHourDhaka = if (payload.isNull("peak_hour_dhaka")) null else payload.optInt("peak_hour_dhaka"),
            peakWeekdayIso = if (payload.isNull("peak_weekday_iso")) null else payload.optInt("peak_weekday_iso"),
            comparison = WrappedComparison(
                prevListenMs = compObj.optLong("prev_listen_ms", 0L),
                prevPlays = compObj.optInt("prev_plays", 0),
                listenDeltaMs = compObj.optLong("listen_delta_ms", 0L),
                playsDelta = compObj.optInt("plays_delta", 0),
                hasPreviousData = compObj.optBoolean("has_previous_data", false)
            ),
            topAlbums = topAlbums,
            mostActiveDate = payload.optString("most_active_date").ifBlank { null },
            periodQuarter = periodQuarter
        )
    }

    fun serializeGlobalToJson(data: GlobalWrappedData): JSONObject {
        val payload = JSONObject().apply {
            put("period_type", data.periodType.wireValue)
            put("period_key", data.periodKey)
            put("period_year", data.periodYear)
            put("period_month", data.periodMonth ?: JSONObject.NULL)
            put("period_quarter", data.periodQuarter ?: JSONObject.NULL)
            put("is_sufficient_data", data.isSufficientData)
            put("min_listeners_required", data.minListenersRequired)
            put("eligible_listeners", data.eligibleListenersCount)
            put("excluded_admin_events", data.excludedAdminEvents)
            put("totals", JSONObject().apply {
                put("total_listen_ms", data.totalListenMs)
                put("total_qualified_plays", data.totalQualifiedPlays)
                put("avg_listen_ms_per_listener", data.avgListenMsPerListener)
            })
            put("comparison", JSONObject().apply {
                put("prev_listen_ms", data.comparison.prevListenMs)
                put("prev_plays", data.comparison.prevPlays)
                put("listen_delta_ms", data.comparison.listenDeltaMs)
                put("plays_delta", data.comparison.playsDelta)
                put("has_previous_data", data.comparison.hasPreviousData)
            })
            put("top_songs", JSONArray().apply { data.topSongs.forEach { put(serializeTopSongObject(it)) } })
            put("top_artists", JSONArray().apply {
                data.topArtists.forEach { a ->
                    put(JSONObject().apply {
                        put("rank", a.rank)
                        put("artist_id", a.artistId ?: "")
                        put("artist_name", a.artistName)
                        put("image_url", a.imageUrl ?: "")
                        put("play_count", a.playCount)
                        put("unique_listeners", a.uniqueListeners)
                        put("listen_ms", a.listenMs)
                    })
                }
            })
            put("top_albums", JSONArray().apply {
                data.topAlbums.forEach { al ->
                    put(JSONObject().apply {
                        put("rank", al.rank)
                        put("album_name", al.albumName)
                        put("artist_name", al.artistName)
                        put("artwork_url", al.artworkUri ?: "")
                        put("play_count", al.playCount)
                        put("listen_ms", al.listenMs)
                    })
                }
            })
            put("genres", JSONArray().apply {
                data.genres.forEach { g ->
                    put(JSONObject().apply {
                        put("genre", g.genre)
                        put("listen_ms", g.listenMs)
                        put("play_count", g.playCount)
                        put("percentage", g.percentage)
                    })
                }
            })
            put("peak_hour_dhaka", data.peakHourDhaka ?: JSONObject.NULL)
            put("peak_weekday_iso", data.peakWeekdayIso ?: JSONObject.NULL)
            put("most_active_date", data.mostActiveDate ?: "")
        }
        return JSONObject().apply {
            put("period_type", data.periodType.wireValue)
            put("period_key", data.periodKey)
            put("period_year", data.periodYear)
            put("period_month", data.periodMonth ?: JSONObject.NULL)
            put("period_quarter", data.periodQuarter ?: JSONObject.NULL)
            put("status", if (data.isArchived) "archived" else "published")
            put("is_sufficient_data", data.isSufficientData)
            put("eligible_listeners_count", data.eligibleListenersCount)
            put("excluded_admin_events", data.excludedAdminEvents)
            put("payload", payload)
        }
    }

    private fun resolveWindowForJson(
        periodType: WrappedPeriodType,
        periodYear: Int,
        periodMonth: Int?,
        periodQuarter: Int?
    ): WrappedWindowInfo {
        return when (periodType) {
            WrappedPeriodType.YEARLY -> WrappedScheduleManager.yearlyWindowForYear(periodYear)
            WrappedPeriodType.QUARTERLY -> WrappedScheduleManager.quarterlyWindowForQuarter(
                dataYear = periodYear,
                quarter = (periodQuarter ?: periodMonth ?: 1).coerceIn(1, 3)
            )
            @Suppress("DEPRECATION")
            WrappedPeriodType.MONTHLY -> WrappedWindowInfo(
                periodType = WrappedPeriodType.MONTHLY,
                periodKey = "%04d-%02d".format(Locale.US, periodYear, (periodMonth ?: 1).coerceIn(1, 12)),
                periodYear = periodYear,
                periodMonth = periodMonth,
                displayTitle = "Legacy Recap",
                subtitle = "",
                windowStartEpochMs = 0L,
                windowEndEpochMs = 0L,
                publishedAtEpochMs = 0L,
                expiresAtEpochMs = 0L,
                isActiveNow = false,
                isArchivedNow = true,
                daysRemaining = 0,
                periodQuarter = null
            )
        }
    }

    private fun serializeAudioTwin(twin: WrappedAudioTwin): JSONObject = JSONObject().apply {
        put("has_match", twin.hasMatch)
        put("match_score_percent", twin.matchScorePercent)
        put("shared_artists", JSONArray(twin.sharedArtists))
        put("shared_genres", JSONArray(twin.sharedGenres))
        put("shared_songs", JSONArray().apply { twin.sharedSongs.forEach { put(serializeTopSongObject(it)) } })
        put("recommended_song", twin.recommendedSong?.let { serializeTopSongObject(it) } ?: JSONObject.NULL)
        if (twin.reason != null) put("reason", twin.reason)
    }

    private fun serializeTopSongObject(s: WrappedTopSong): JSONObject = JSONObject().apply {
        put("rank", s.rank)
        put("song_id", s.songId)
        put("song_path", s.songPath)
        put("title", s.title)
        put("artist_id", s.artistId ?: "")
        put("artist_name", s.artistName)
        put("album_name", s.albumName)
        put("genre", s.genre)
        put("artwork_url", s.artworkUri ?: "")
        put("audio_url", s.audioUrl ?: "")
        put("is_online", s.isOnline)
        put("track_duration_ms", s.trackDurationMs)
        put("play_count", s.playCount)
        put("listen_ms", s.listenMs)
        put("unique_listeners", s.uniqueListeners)
        put("first_heard_at", s.firstHeardEpochMs)
        put("skip_count", s.skipCount)
        put("replay_count", s.replayCount)
        put("average_listen_ms", s.averageListenMs)
        put("completion_percentage", s.completionPercentage)
    }

    private fun parseTopSongObject(
        o: JSONObject,
        defaultRank: Int,
        catalogSongLookup: Map<String, Song>
    ): WrappedTopSong {
        val sid = o.optString("song_id")
        val spath = o.optString("song_path")
        val cat = catalogSongLookup[sid] ?: catalogSongLookup[spath]
        val plays = o.optInt("play_count", 0)
        return WrappedTopSong(
            rank = o.optInt("rank", defaultRank),
            songId = sid,
            songPath = cat?.path ?: spath.ifBlank { o.optString("audio_url").ifBlank { sid } },
            title = cat?.title ?: o.optString("title", "Untitled Track"),
            artistId = cat?.artistId ?: o.optString("artist_id").ifBlank { null },
            artistName = cat?.artist ?: o.optString("artist_name", "Unknown Artist"),
            albumName = cat?.album ?: o.optString("album_name", "Unknown Album"),
            genre = cat?.genre ?: o.optString("genre", "Unknown"),
            artworkUri = (cat?.coverUrl ?: cat?.artworkUri)?.takeIf { it.isNotBlank() }
                ?: o.optString("artwork_url").ifBlank { null },
            audioUrl = cat?.audioUrl?.takeIf { it.isNotBlank() } ?: o.optString("audio_url").ifBlank { null },
            isOnline = cat?.isOnline ?: o.optBoolean("is_online", false),
            trackDurationMs = cat?.duration ?: o.optLong("track_duration_ms", 0L),
            playCount = plays,
            listenMs = o.optLong("listen_ms", 0L),
            uniqueListeners = o.optInt("unique_listeners", 0),
            firstHeardEpochMs = parseIsoOrEpoch(o.opt("first_heard_at")),
            skipCount = o.optInt("skip_count", 0),
            replayCount = o.optInt("replay_count", (plays - 1).coerceAtLeast(0)),
            averageListenMs = o.optLong("average_listen_ms", 0L),
            completionPercentage = o.optDouble("completion_percentage", 0.0).toFloat()
        )
    }

    private fun parseTopSongsArray(arr: JSONArray?, catalogSongLookup: Map<String, Song>): List<WrappedTopSong> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(parseTopSongObject(o, i + 1, catalogSongLookup))
            }
        }
    }

    private fun parseTopArtistObject(
        o: JSONObject,
        defaultRank: Int,
        artistImageLookup: Map<String, String>
    ): WrappedTopArtist {
        val aId = o.optString("artist_id").ifBlank { null }
        val aName = o.optString("artist_name", "Unknown Artist")
        val catalogImg = artistImageLookup[aId ?: ""] ?: artistImageLookup[aName.lowercase(Locale.ROOT)]
        val img = catalogImg?.takeIf { it.isNotBlank() } ?: o.optString("image_url").ifBlank { null }
        return WrappedTopArtist(
            rank = o.optInt("rank", defaultRank),
            artistId = aId,
            artistName = aName,
            imageUrl = img,
            playCount = o.optInt("play_count", 0),
            listenMs = o.optLong("listen_ms", 0L),
            distinctSongs = o.optInt("distinct_songs", 0),
            uniqueListeners = o.optInt("unique_listeners", 0),
            firstHeardEpochMs = parseIsoOrEpoch(o.opt("first_heard_at")),
            daysListened = o.optInt("days_listened", 0),
            topSongId = o.optString("top_song_id").ifBlank { null },
            topSongTitle = o.optString("top_song_title").ifBlank { null },
            topFanPercent = if (o.has("top_fan_percent") && !o.isNull("top_fan_percent")) o.optDouble("top_fan_percent").toFloat() else null,
            globalFanRank = if (o.has("global_fan_rank") && !o.isNull("global_fan_rank")) o.optInt("global_fan_rank") else null
        )
    }

    private fun parseTopArtistsArray(arr: JSONArray?, artistImageLookup: Map<String, String>): List<WrappedTopArtist> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(parseTopArtistObject(o, i + 1, artistImageLookup))
            }
        }
    }

    private fun parseTopAlbumsArray(arr: JSONArray?): List<WrappedTopAlbum> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    WrappedTopAlbum(
                        rank = o.optInt("rank", i + 1),
                        albumName = o.optString("album_name", "Unknown Album"),
                        artistName = o.optString("artist_name", "Unknown Artist"),
                        artworkUri = o.optString("artwork_url").ifBlank { null },
                        playCount = o.optInt("play_count", 0),
                        listenMs = o.optLong("listen_ms", 0L)
                    )
                )
            }
        }
    }

    private fun parseGenresArray(arr: JSONArray?, catalogSongLookup: Map<String, Song>): List<WrappedGenreStat> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    WrappedGenreStat(
                        genre = o.optString("genre", "Other"),
                        listenMs = o.optLong("listen_ms", 0L),
                        playCount = o.optInt("play_count", 0),
                        percentage = o.optDouble("percentage", 0.0).toFloat(),
                        topSong = o.optJSONObject("top_song")?.let { parseTopSongObject(it, 1, catalogSongLookup) }
                    )
                )
            }
        }
    }

    private fun parseDiscoveriesArray(arr: JSONArray?, catalogSongLookup: Map<String, Song>): List<WrappedDiscoveryItem> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val sid = o.optString("song_id")
                val cat = catalogSongLookup[sid]
                add(
                    WrappedDiscoveryItem(
                        songId = sid,
                        songPath = cat?.path ?: o.optString("song_path").ifBlank { sid },
                        title = o.optString("title", "Untitled"),
                        artistName = o.optString("artist_name", "Unknown Artist"),
                        artworkUri = (cat?.coverUrl ?: cat?.artworkUri)?.takeIf { it.isNotBlank() }
                            ?: o.optString("artwork_url").ifBlank { null },
                        firstHeardEpochMs = parseIsoOrEpoch(o.opt("first_heard_at")),
                        playCount = o.optInt("play_count", 0)
                    )
                )
            }
        }
    }

    private fun parseTimelineArray(arr: JSONArray?): List<WrappedMonthPoint> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val m = o.optInt("month", i + 1).coerceIn(1, 12)
                add(
                    WrappedMonthPoint(
                        month = m,
                        label = Month.of(m).getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                        listenMs = o.optLong("listen_ms", 0L),
                        plays = o.optInt("plays", 0)
                    )
                )
            }
        }
    }

    private fun parseHourlyBreakdownArray(arr: JSONArray?): List<WrappedHourPoint> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    WrappedHourPoint(
                        hour = o.optInt("hour", i).coerceIn(0, 23),
                        listenMs = o.optLong("listen_ms", 0L).coerceAtLeast(0L),
                        plays = o.optInt("plays", 0).coerceAtLeast(0)
                    )
                )
            }
        }.sortedBy { it.hour }
    }

    private fun parseDailyHeatmapArray(arr: JSONArray?): List<WrappedDailyHeatmapPoint> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val dateStr = o.optString("date").trim()
                if (dateStr.isBlank()) continue
                add(
                    WrappedDailyHeatmapPoint(
                        date = dateStr,
                        listenMs = o.optLong("listen_ms", 0L).coerceAtLeast(0L),
                        qualifiedPlays = o.optInt("qualified_plays", 0).coerceAtLeast(0),
                        sessionsCount = o.optInt("sessions_count", 0).coerceAtLeast(0)
                    )
                )
            }
        }.sortedBy { it.date }
    }

    private fun parseIsoOrEpoch(raw: Any?): Long {
        if (raw == null || raw == JSONObject.NULL) return 0L
        if (raw is Number) return raw.toLong()
        val str = raw.toString().trim()
        if (str.isBlank() || str.equals("null", ignoreCase = true)) return 0L
        str.toLongOrNull()?.let { return it }
        return try {
            Instant.parse(str).toEpochMilli()
        } catch (_: Throwable) {
            0L
        }
    }
}
