package com.example.data

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.random.Random

/**
 * Intelligent Recommendation Engine for Online Streaming Songs.
 *
 * Implements a lightweight, privacy-friendly learning system that tracks:
 * 1. User listening history & recent plays (via Room & local signals)
 * 2. Frequently played songs & play counts
 * 3. User genre affinities (e.g. Lo-Fi, Ambient, Synthwave, Chill)
 * 4. User artist affinities
 * 5. Track skips (penalizes frequently skipped songs)
 * 6. Track completions (boosts completed songs)
 * 7. Favorited songs (positive affinity signal)
 * 8. New releases & discovery tracks (unheard songs receive a discovery boost)
 * 9. Featured songs (spotlight bonus)
 * 10. Recency fatigue (avoids immediately recommending tracks just played)
 * 11. Recommendation history fatigue (rotates fresh songs across Home visits)
 *
 * Preserves 100% of existing UI, cards, layout, and styling.
 */
class OnlineSongRecommender(private val context: Context) {
    private val TAG = "OnlineSongRecommender"
    private val prefs = context.getSharedPreferences("online_song_recommender_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_HISTORY = "history_song_ids"
        private const val MAX_HISTORY_SIZE = 60
        const val DEFAULT_RECOMMEND_COUNT = 15

        // Standard canonical categories matching the Home screen chips
        val CANONICAL_GENRES = listOf("Ambient", "Lo-Fi", "Synthwave", "Chill")
    }

    private fun normalizeKey(title: String, artist: String): String {
        return "${title.trim().lowercase()}|${artist.trim().lowercase()}"
    }

    private fun normalizeGenre(genre: String): String {
        val g = genre.lowercase().trim()
        return when {
            g.contains("lo-fi") || g.contains("lofi") || g.contains("chillhop") -> "Lo-Fi"
            g.contains("ambient") || g.contains("atmosphere") || g.contains("drone") || g.contains("meditation") -> "Ambient"
            g.contains("synthwave") || g.contains("synth") || g.contains("retrowave") || g.contains("cyberpunk") || g.contains("electronic") -> "Synthwave"
            g.contains("chill") || g.contains("relax") || g.contains("acoustic") || g.contains("downtempo") || g.contains("lounge") -> "Chill"
            else -> genre.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
    }

    private fun getUserScopeKey(userId: String?, prefix: String): String {
        val scope = if (!userId.isNullOrBlank() && userId != "anonymous-guest-user") {
            "user_${userId.trim()}"
        } else {
            "guest"
        }
        return "${prefix}_$scope"
    }

    // --- Signal Tracking ---

    /**
     * Records a song play event. Increases play count and adds positive affinity to genre and artist.
     */
    fun recordSongPlayed(song: Song, userId: String? = null) {
        try {
            val scopeKey = getUserScopeKey(userId, "signals")
            val rawJson = prefs.getString(scopeKey, "{}") ?: "{}"
            val root = JSONObject(rawJson)

            // Play counts
            val plays = root.optJSONObject("plays") ?: JSONObject()
            val songKey = normalizeKey(song.title, song.artist)
            val currentPlays = plays.optInt(songKey, 0)
            plays.put(songKey, currentPlays + 1)
            root.put("plays", plays)

            // Last played timestamp
            val lastPlayed = root.optJSONObject("last_played") ?: JSONObject()
            lastPlayed.put(songKey, System.currentTimeMillis())
            root.put("last_played", lastPlayed)

            // Genre affinity (+3 points)
            val genre = normalizeGenre(song.genre)
            if (genre.isNotBlank()) {
                val genres = root.optJSONObject("genres") ?: JSONObject()
                val currentScore = genres.optDouble(genre, 0.0)
                genres.put(genre, (currentScore + 3.0).coerceAtMost(100.0))
                root.put("genres", genres)
            }

            // Artist affinity (+3 points)
            val artist = song.artist.trim().lowercase()
            if (artist.isNotBlank() && artist != "unknown" && artist != "unknown artist") {
                val artists = root.optJSONObject("artists") ?: JSONObject()
                val currentScore = artists.optDouble(artist, 0.0)
                artists.put(artist, (currentScore + 3.0).coerceAtMost(100.0))
                root.put("artists", artists)
            }

            prefs.edit().putString(scopeKey, root.toString()).apply()
            Log.d(TAG, "Recorded play for '${song.title}' (genre: $genre, artist: ${song.artist})")
        } catch (e: Exception) {
            Log.w(TAG, "recordSongPlayed failed: ${e.message}")
        }
    }

    /**
     * Records a song completion event (listened through to the end).
     */
    fun recordSongCompleted(song: Song, userId: String? = null) {
        try {
            val scopeKey = getUserScopeKey(userId, "signals")
            val rawJson = prefs.getString(scopeKey, "{}") ?: "{}"
            val root = JSONObject(rawJson)

            val completions = root.optJSONObject("completions") ?: JSONObject()
            val songKey = normalizeKey(song.title, song.artist)
            completions.put(songKey, completions.optInt(songKey, 0) + 1)
            root.put("completions", completions)

            // Completion reinforces genre (+4 points) and artist (+4 points)
            val genre = normalizeGenre(song.genre)
            if (genre.isNotBlank()) {
                val genres = root.optJSONObject("genres") ?: JSONObject()
                val current = genres.optDouble(genre, 0.0)
                genres.put(genre, (current + 4.0).coerceAtMost(100.0))
                root.put("genres", genres)
            }

            val artist = song.artist.trim().lowercase()
            if (artist.isNotBlank()) {
                val artists = root.optJSONObject("artists") ?: JSONObject()
                val current = artists.optDouble(artist, 0.0)
                artists.put(artist, (current + 4.0).coerceAtMost(100.0))
                root.put("artists", artists)
            }

            prefs.edit().putString(scopeKey, root.toString()).apply()
            Log.d(TAG, "Recorded completion for '${song.title}'")
        } catch (e: Exception) {
            Log.w(TAG, "recordSongCompleted failed: ${e.message}")
        }
    }

    /**
     * Records a skip event. Penalizes this track and slightly decreases genre weight.
     */
    fun recordSongSkipped(song: Song, userId: String? = null) {
        try {
            val scopeKey = getUserScopeKey(userId, "signals")
            val rawJson = prefs.getString(scopeKey, "{}") ?: "{}"
            val root = JSONObject(rawJson)

            val skips = root.optJSONObject("skips") ?: JSONObject()
            val songKey = normalizeKey(song.title, song.artist)
            val count = skips.optInt(songKey, 0) + 1
            skips.put(songKey, count)
            root.put("skips", skips)

            // If skipped multiple times, slightly dampen genre affinity (-1.5 points)
            if (count >= 2) {
                val genre = normalizeGenre(song.genre)
                val genres = root.optJSONObject("genres") ?: JSONObject()
                val current = genres.optDouble(genre, 0.0)
                if (current > 0.0) {
                    genres.put(genre, (current - 1.5).coerceAtLeast(0.0))
                    root.put("genres", genres)
                }
            }

            prefs.edit().putString(scopeKey, root.toString()).apply()
            Log.d(TAG, "Recorded skip #$count for '${song.title}'")
        } catch (e: Exception) {
            Log.w(TAG, "recordSongSkipped failed: ${e.message}")
        }
    }

    /**
     * Records when a user favorites or unfavorites a song.
     */
    fun recordSongFavorited(song: Song, isFav: Boolean, userId: String? = null) {
        try {
            val scopeKey = getUserScopeKey(userId, "signals")
            val rawJson = prefs.getString(scopeKey, "{}") ?: "{}"
            val root = JSONObject(rawJson)

            val favorites = root.optJSONObject("favorites") ?: JSONObject()
            val songKey = normalizeKey(song.title, song.artist)
            if (isFav) {
                favorites.put(songKey, true)
            } else {
                favorites.remove(songKey)
            }
            root.put("favorites", favorites)

            // Favoriting gives strong boost to genre (+6 points) and artist (+6 points)
            val genre = normalizeGenre(song.genre)
            val genres = root.optJSONObject("genres") ?: JSONObject()
            val gScore = genres.optDouble(genre, 0.0)
            genres.put(genre, if (isFav) (gScore + 6.0).coerceAtMost(100.0) else (gScore - 4.0).coerceAtLeast(0.0))
            root.put("genres", genres)

            val artist = song.artist.trim().lowercase()
            if (artist.isNotBlank()) {
                val artists = root.optJSONObject("artists") ?: JSONObject()
                val aScore = artists.optDouble(artist, 0.0)
                artists.put(artist, if (isFav) (aScore + 6.0).coerceAtMost(100.0) else (aScore - 4.0).coerceAtLeast(0.0))
                root.put("artists", artists)
            }

            prefs.edit().putString(scopeKey, root.toString()).apply()
            Log.d(TAG, "Recorded favorite ($isFav) for '${song.title}'")
        } catch (e: Exception) {
            Log.w(TAG, "recordSongFavorited failed: ${e.message}")
        }
    }

    // --- Recommendation Display History (Anti-Repetition) ---

    fun getRecentHistory(): List<String> {
        return try {
            val jsonStr = prefs.getString(KEY_HISTORY, "[]") ?: "[]"
            val array = JSONArray(jsonStr)
            val list = mutableListOf<String>()
            for (i in 0 until array.length()) {
                val id = array.optString(i)
                if (id.isNotBlank()) list.add(id)
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun recordDisplayedSongIds(newSongIds: List<String>) {
        if (newSongIds.isEmpty()) return
        try {
            val current = getRecentHistory().toMutableList()
            newSongIds.forEach { id -> current.remove(id) }
            current.addAll(newSongIds)
            while (current.size > MAX_HISTORY_SIZE) {
                current.removeAt(0)
            }
            val array = JSONArray()
            current.forEach { array.put(it) }
            prefs.edit().putString(KEY_HISTORY, array.toString()).apply()
        } catch (e: Exception) {
            Log.e(TAG, "recordDisplayedSongIds failed: ${e.message}")
        }
    }

    // --- Interaction Profile Loader ---

    private data class UserProfile(
        val playCounts: Map<String, Int>,
        val skipCounts: Map<String, Int>,
        val lastPlayedTimes: Map<String, Long>,
        val favoritedKeys: Set<String>,
        val genreAffinities: Map<String, Double>,
        val artistAffinities: Map<String, Double>
    )

    private fun loadUserProfile(
        userId: String?,
        roomRecentlyPlayed: List<PlaybackHistoryEntity>,
        roomFavorites: List<FavoriteEntity>
    ): UserProfile {
        val playCounts = mutableMapOf<String, Int>()
        val skipCounts = mutableMapOf<String, Int>()
        val lastPlayedTimes = mutableMapOf<String, Long>()
        val favoritedKeys = mutableSetOf<String>()
        val genreAffinities = mutableMapOf<String, Double>()
        val artistAffinities = mutableMapOf<String, Double>()

        // 1. Load from SharedPreferences signals
        try {
            val scopeKey = getUserScopeKey(userId, "signals")
            val rawJson = prefs.getString(scopeKey, "{}") ?: "{}"
            val root = JSONObject(rawJson)

            val plays = root.optJSONObject("plays")
            plays?.keys()?.forEach { k -> playCounts[k] = plays.optInt(k, 0) }

            val skips = root.optJSONObject("skips")
            skips?.keys()?.forEach { k -> skipCounts[k] = skips.optInt(k, 0) }

            val lastPlayed = root.optJSONObject("last_played")
            lastPlayed?.keys()?.forEach { k -> lastPlayedTimes[k] = lastPlayed.optLong(k, 0L) }

            val favs = root.optJSONObject("favorites")
            favs?.keys()?.forEach { k -> if (favs.optBoolean(k, false)) favoritedKeys.add(k) }

            val genres = root.optJSONObject("genres")
            genres?.keys()?.forEach { k -> genreAffinities[k] = genres.optDouble(k, 0.0) }

            val artists = root.optJSONObject("artists")
            artists?.keys()?.forEach { k -> artistAffinities[k] = artists.optDouble(k, 0.0) }
        } catch (e: Exception) {
            Log.w(TAG, "loadUserProfile prefs read error: ${e.message}")
        }

        // 2. Augment with Room DB recentlyPlayed
        for (item in roomRecentlyPlayed) {
            val key = normalizeKey(item.title, item.artist)
            val existingPlays = playCounts[key] ?: 0
            playCounts[key] = maxOf(existingPlays, item.playCount)
            val existingTime = lastPlayedTimes[key] ?: 0L
            lastPlayedTimes[key] = maxOf(existingTime, item.lastPlayed)

            // Reinforce artist affinity from Room history
            val artist = item.artist.trim().lowercase()
            if (artist.isNotBlank() && artist != "unknown" && artist != "unknown artist") {
                val current = artistAffinities[artist] ?: 0.0
                artistAffinities[artist] = (current + item.playCount.coerceAtMost(10) * 1.5).coerceAtMost(100.0)
            }
        }

        // 3. Augment with Room DB favorites
        for (fav in roomFavorites) {
            val key = normalizeKey(fav.title, fav.artist)
            favoritedKeys.add(key)
            val artist = fav.artist.trim().lowercase()
            if (artist.isNotBlank()) {
                val current = artistAffinities[artist] ?: 0.0
                artistAffinities[artist] = (current + 5.0).coerceAtMost(100.0)
            }
        }

        return UserProfile(
            playCounts = playCounts,
            skipCounts = skipCounts,
            lastPlayedTimes = lastPlayedTimes,
            favoritedKeys = favoritedKeys,
            genreAffinities = genreAffinities,
            artistAffinities = artistAffinities
        )
    }

    // --- Core Recommendation Function ---

    /**
     * Generates an intelligent, balanced mix of online song recommendations.
     *
     * @param availableSongs Catalog of published online songs.
     * @param category Selected category chip ("All", "Ambient", "Lo-Fi", "Synthwave", "Chill").
     * @param limit Target number of songs (default 15).
     * @param userId Current user ID or null for guest.
     * @param roomRecentlyPlayed User's Room DB listening history.
     * @param roomFavorites User's Room DB favorites.
     * @param recordHistory Whether to record output IDs in recent display history.
     */
    fun recommendSongs(
        availableSongs: List<Song>,
        category: String = "All",
        limit: Int = DEFAULT_RECOMMEND_COUNT,
        userId: String? = null,
        roomRecentlyPlayed: List<PlaybackHistoryEntity> = emptyList(),
        roomFavorites: List<FavoriteEntity> = emptyList(),
        recordHistory: Boolean = true
    ): List<Song> {
        val validSongs = availableSongs.filter {
            it.isPublished && (it.audioUrl?.isNotBlank() == true || it.path.isNotBlank())
        }
        if (validSongs.isEmpty()) return emptyList()

        val profile = loadUserProfile(userId, roomRecentlyPlayed, roomFavorites)
        val displayHistory = getRecentHistory()
        val displayHistoryMap = displayHistory.withIndex().associate { (idx, id) -> id to idx }
        val now = System.currentTimeMillis()

        // 1. Partition / filter candidate pool according to selected category
        val isAllCategory = category.equals("All", ignoreCase = true)
        val candidatePool: List<Song>
        if (isAllCategory) {
            candidatePool = validSongs
        } else {
            // Find matches for category
            val directMatches = validSongs.filter { song ->
                song.genre.contains(category, ignoreCase = true) ||
                normalizeGenre(song.genre).equals(category, ignoreCase = true) ||
                song.title.contains(category, ignoreCase = true) ||
                song.album.contains(category, ignoreCase = true) ||
                song.description?.contains(category, ignoreCase = true) == true
            }

            if (directMatches.size >= 6) {
                candidatePool = directMatches
            } else {
                // Graceful fallback: seed-hash partition ensures that Ambient, Lo-Fi, Synthwave, Chill
                // each display a distinct, curated variety and are never blank.
                val categorySeed = category.lowercase().hashCode()
                val complementary = validSongs
                    .filter { it !in directMatches }
                    .sortedByDescending { song ->
                        abs(song.id.hashCode() xor categorySeed) % 100
                    }
                candidatePool = (directMatches + complementary).distinctBy { it.id }
            }
        }

        val totalCandidates = candidatePool.size

        // 2. Score each candidate song
        data class CandidateScore(
            val song: Song,
            val totalScore: Double,
            val isDiscovery: Boolean,
            val isPersonalized: Boolean
        )

        val scoredCandidates = candidatePool.mapIndexed { indexInPool, song ->
            val songKey = normalizeKey(song.title, song.artist)
            val normalizedSongGenre = normalizeGenre(song.genre)
            val artistKey = song.artist.trim().lowercase()

            val playCount = profile.playCounts[songKey] ?: 0
            val skipCount = profile.skipCounts[songKey] ?: 0
            val lastPlayed = profile.lastPlayedTimes[songKey] ?: 0L
            val isFavorited = profile.favoritedKeys.contains(songKey)

            var score = 0.0
            var hasPersonalAffinity = false

            // A. Genre Affinity (+0 to +30 points)
            val genreAffinity = profile.genreAffinities[normalizedSongGenre] ?: 0.0
            if (genreAffinity > 0.0) {
                val genreBoost = (genreAffinity / 100.0) * 30.0
                score += genreBoost
                hasPersonalAffinity = true
            }

            // B. Artist Affinity (+0 to +25 points)
            val artistAffinity = profile.artistAffinities[artistKey] ?: 0.0
            if (artistAffinity > 0.0) {
                val artistBoost = (artistAffinity / 100.0) * 25.0
                score += artistBoost
                hasPersonalAffinity = true
            }

            // C. Favorite Status (+18 points)
            if (isFavorited) {
                score += 18.0
                hasPersonalAffinity = true
            }

            // D. Featured Boost (+38 points)
            if (song.isFeatured) {
                score += 38.0
            }

            // E. Recency / New Release Boost (+0 to +25 points)
            // Songs at the beginning of the pool are newer in Supabase
            val recencyFraction = 1.0 - (indexInPool.toDouble() / totalCandidates.coerceAtLeast(1).toDouble())
            score += recencyFraction * 25.0

            // F. Discovery Boost (+28 points for unheard tracks)
            val isDiscoveryTrack = (playCount == 0 && lastPlayed == 0L && skipCount == 0)
            if (isDiscoveryTrack) {
                score += 28.0
            } else if (playCount > 0) {
                // Familiarity bonus if played before (+3 to +12 points)
                score += minOf(playCount * 3.0, 12.0)
            }

            // G. Skip Penalty (-(skipCount * 22) up to -66 points)
            if (skipCount > 0) {
                val skipPenalty = (skipCount * 22.0).coerceAtMost(66.0)
                score -= skipPenalty
            }

            // H. Recent Play Fatigue (-45 points if played within last 2 hours)
            if (lastPlayed > 0L) {
                val timeSincePlay = now - lastPlayed
                if (timeSincePlay < 2 * 60 * 60 * 1000L) { // 2 hours
                    score -= 45.0
                } else if (timeSincePlay < 12 * 60 * 60 * 1000L) {
                    score -= 20.0
                }
            }

            // I. Display History Fatigue (-25 to -55 points if recently shown on Home)
            val historyIdx = displayHistoryMap[song.id]
            if (historyIdx != null) {
                val recencyFractionInHistory = (historyIdx + 1).toDouble() / displayHistory.size.coerceAtLeast(1).toDouble()
                score -= (25.0 + recencyFractionInHistory * 30.0)
            }

            // J. Controlled Variety Jitter (+0 to +16 points)
            score += Random.nextDouble(0.0, 16.0)

            CandidateScore(
                song = song,
                totalScore = score,
                isDiscovery = isDiscoveryTrack,
                isPersonalized = hasPersonalAffinity
            )
        }

        // 3. Assemble Balanced Mix
        val selectedSongs: List<Song>
        if (isAllCategory && candidatePool.size >= limit) {
            // Balanced Mix composition:
            // - Top personalized songs (matching user's preferred genres/artists)
            // - Top discovery songs (unheard tracks with strong quality)
            // - Top featured / new release songs
            // - Diverse genre representation
            val resultList = mutableListOf<Song>()
            val usedIds = mutableSetOf<String>()

            // A. Top Personalized (up to 4 songs)
            val personalizedSorted = scoredCandidates
                .filter { it.isPersonalized && !usedIds.contains(it.song.id) }
                .sortedByDescending { it.totalScore }
            for (item in personalizedSorted.take(4)) {
                resultList.add(item.song)
                usedIds.add(item.song.id)
            }

            // B. Top Discovery Tracks (up to 4 songs)
            val discoverySorted = scoredCandidates
                .filter { it.isDiscovery && !usedIds.contains(it.song.id) }
                .sortedByDescending { it.totalScore }
            for (item in discoverySorted.take(4)) {
                resultList.add(item.song)
                usedIds.add(item.song.id)
            }

            // C. Top Featured & New Releases (up to 3 songs)
            val featuredSorted = scoredCandidates
                .filter { (it.song.isFeatured || it.song.year >= 2024) && !usedIds.contains(it.song.id) }
                .sortedByDescending { it.totalScore }
            for (item in featuredSorted.take(3)) {
                resultList.add(item.song)
                usedIds.add(item.song.id)
            }

            // D. Genre Diversity Fill (ensure each canonical genre has presence)
            for (g in CANONICAL_GENRES) {
                if (resultList.size >= limit) break
                val genreCandidate = scoredCandidates
                    .filter { !usedIds.contains(it.song.id) && normalizeGenre(it.song.genre).equals(g, ignoreCase = true) }
                    .maxByOrNull { it.totalScore }
                if (genreCandidate != null) {
                    resultList.add(genreCandidate.song)
                    usedIds.add(genreCandidate.song.id)
                }
            }

            // E. Fill remainder with highest overall scored candidates
            val remainderSorted = scoredCandidates
                .filter { !usedIds.contains(it.song.id) }
                .sortedByDescending { it.totalScore }
            for (item in remainderSorted) {
                if (resultList.size >= limit) break
                resultList.add(item.song)
                usedIds.add(item.song.id)
            }

            selectedSongs = resultList.take(limit)
        } else {
            // For a specific genre chip (e.g. "Lo-Fi"):
            // Rank directly by score within the category
            selectedSongs = scoredCandidates
                .sortedByDescending { it.totalScore }
                .take(limit)
                .map { it.song }
        }

        // 4. Record display history for Home screen freshness
        if (recordHistory && selectedSongs.isNotEmpty()) {
            recordDisplayedSongIds(selectedSongs.map { it.id })
        }

        return selectedSongs
    }
}
