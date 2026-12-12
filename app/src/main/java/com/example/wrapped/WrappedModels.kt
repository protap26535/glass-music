package com.example.wrapped

import androidx.compose.runtime.Immutable

enum class WrappedPeriodType(val wireValue: String) {
    QUARTERLY("quarterly"),
    @Deprecated("Monthly Wrapped has been replaced by Quarterly Wrapped")
    MONTHLY("monthly"),
    YEARLY("yearly");

    companion object {
        fun fromWire(value: String?): WrappedPeriodType = when {
            value.equals("yearly", ignoreCase = true) -> YEARLY
            value.equals("quarterly", ignoreCase = true) -> QUARTERLY
            value.equals("monthly", ignoreCase = true) -> MONTHLY
            else -> QUARTERLY
        }
    }
}

enum class WrappedPosterType(val label: String) {
    YEAR_SUMMARY("Year Summary"),
    TOP_SONGS("Top Songs"),
    TOP_ARTISTS("Top Artists"),
    PERSONALITY("Music Personality"),
    QUARTERLY_SUMMARY("Quarterly Summary"),
    @Deprecated("Monthly Wrapped has been replaced by Quarterly Wrapped")
    MONTHLY_SUMMARY("Monthly Summary"),
    PERSONAL_VS_GLOBAL("You vs. Glass Music")
}

enum class WrappedPosterTheme(val label: String) {
    AURORA("Aurora"),
    NOIR_NEON("Noir Neon"),
    SOLAR_CORAL("Solar Coral"),
    CRYSTAL_CYAN("Crystal Cyan")
}

enum class Top20SheetMode {
    SONGS,
    ARTISTS
}

@Immutable
data class WrappedWindowInfo(
    val periodType: WrappedPeriodType,
    val periodKey: String,
    val periodYear: Int,
    val periodMonth: Int?,
    val displayTitle: String,
    val subtitle: String,
    val windowStartEpochMs: Long,
    val windowEndEpochMs: Long,
    val publishedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val isActiveNow: Boolean,
    val isArchivedNow: Boolean,
    val daysRemaining: Int,
    val periodQuarter: Int? = null
)

typealias WrappedPeriod = WrappedWindowInfo

@Immutable
data class WrappedPublicationStatus(
    val activeQuarterly: WrappedWindowInfo?,
    val activeYearly: WrappedWindowInfo?,
    val latestDueQuarterly: WrappedWindowInfo,
    val latestDueYearly: WrappedWindowInfo,
    val dhakaNowDisplay: String,
    val serverNowEpochMs: Long = 0L,
    val isServerTimeVerified: Boolean = false
) {
    val activeWindow: WrappedWindowInfo?
        get() = activeYearly ?: activeQuarterly

    val isAnyWrappedAvailable: Boolean
        get() = activeYearly != null || activeQuarterly != null
}

@Immutable
data class WrappedTopSong(
    val rank: Int,
    val songId: String,
    val songPath: String,
    val title: String,
    val artistId: String?,
    val artistName: String,
    val albumName: String,
    val genre: String,
    val artworkUri: String?,
    val audioUrl: String?,
    val isOnline: Boolean,
    val trackDurationMs: Long,
    val playCount: Int,
    val listenMs: Long,
    val uniqueListeners: Int = 0,
    val firstHeardEpochMs: Long = 0L,
    val skipCount: Int = 0,
    val replayCount: Int = 0,
    val averageListenMs: Long = 0L,
    val completionPercentage: Float = 0f
)

@Immutable
data class WrappedTopArtist(
    val rank: Int,
    val artistId: String?,
    val artistName: String,
    val imageUrl: String?,
    val playCount: Int,
    val listenMs: Long,
    val distinctSongs: Int = 0,
    val uniqueListeners: Int = 0,
    val firstHeardEpochMs: Long = 0L,
    val daysListened: Int = 0,
    val topSongId: String? = null,
    val topSongTitle: String? = null,
    val topFanPercent: Float? = null,
    val globalFanRank: Int? = null
)

@Immutable
data class WrappedTopAlbum(
    val rank: Int,
    val albumName: String,
    val artistName: String,
    val artworkUri: String?,
    val playCount: Int,
    val listenMs: Long
)

@Immutable
data class WrappedGenreStat(
    val genre: String,
    val listenMs: Long,
    val playCount: Int,
    val percentage: Float,
    val topSong: WrappedTopSong? = null
)

@Immutable
data class WrappedDiscoveryItem(
    val songId: String,
    val songPath: String,
    val title: String,
    val artistName: String,
    val artworkUri: String?,
    val firstHeardEpochMs: Long,
    val playCount: Int
)

@Immutable
data class WrappedFirstSong(
    val songId: String,
    val songPath: String,
    val title: String,
    val artistName: String,
    val albumName: String,
    val artworkUri: String?,
    val playedAtEpochMs: Long
)

@Immutable
data class WrappedTopPlaylist(
    val playlistId: String?,
    val playlistName: String,
    val playCount: Int,
    val listenMs: Long,
    val artworkUri: String?
)

@Immutable
data class WrappedListeningAge(
    val age: Int,
    val weightedReleaseYear: Int,
    val sampleTracks: Int,
    val explanation: String
)

@Immutable
data class WrappedAudioTwin(
    val hasMatch: Boolean,
    val matchScorePercent: Int = 0,
    val sharedArtists: List<String> = emptyList(),
    val sharedGenres: List<String> = emptyList(),
    val sharedSongs: List<WrappedTopSong> = emptyList(),
    val recommendedSong: WrappedTopSong? = null,
    val reason: String? = null
)

@Immutable
data class WrappedHabits(
    val activeDays: Int,
    val longestStreakDays: Int,
    val nightRatioPercent: Float,
    val dayRatioPercent: Float,
    val peakHourDhaka: Int?,
    val peakWeekdayIso: Int?,
    val mostActiveDate: String?,
    val mostActiveDateMs: Long,
    val mostActiveMonth: Int?,
    val mostActiveMonthMs: Long,
    val currentStreakDays: Int = 0,
    val morningRatioPercent: Float = 0f,
    val afternoonRatioPercent: Float = 0f,
    val eveningRatioPercent: Float = 0f,
    val weekendListenMs: Long = 0L,
    val weekdayListenMs: Long = 0L,
    val weekendRatioPercent: Float = 0f,
    val weekdayRatioPercent: Float = 0f
)

@Immutable
data class WrappedDailyHeatmapPoint(
    val date: String,
    val listenMs: Long,
    val qualifiedPlays: Int,
    val sessionsCount: Int
)

@Immutable
data class WrappedPersonality(
    val code: String,
    val title: String,
    val subtitle: String,
    val reason: String
)

@Immutable
data class WrappedMonthPoint(
    val month: Int,
    val label: String,
    val listenMs: Long,
    val plays: Int
)

@Immutable
data class WrappedHourPoint(
    val hour: Int,
    val listenMs: Long,
    val plays: Int
)

@Immutable
data class WrappedComparison(
    val prevListenMs: Long,
    val prevPlays: Int,
    val listenDeltaMs: Long,
    val playsDelta: Int,
    val hasPreviousData: Boolean
)

@Immutable
data class PersonalVsGlobalComparison(
    val sharedTopSongsCount: Int,
    val sharedTopArtistName: String?,
    val sharedTopGenre: String?,
    val userVsCommunityAverageMultiplier: Float?,
    val summaryLine: String
)

@Immutable
data class PersonalWrappedData(
    val userId: String,
    val displayName: String,
    val periodType: WrappedPeriodType,
    val periodKey: String,
    val periodYear: Int,
    val periodMonth: Int?,
    val displayTitle: String,
    val windowStartEpochMs: Long,
    val windowEndEpochMs: Long,
    val publishedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val isArchived: Boolean,
    val isImmutable: Boolean,
    val isEmpty: Boolean,
    val totalListenMs: Long,
    val totalQualifiedPlays: Int,
    val uniqueSongs: Int,
    val uniqueArtists: Int,
    val uniqueAlbums: Int,
    val topSongs: List<WrappedTopSong>,
    val topArtists: List<WrappedTopArtist>,
    val topAlbums: List<WrappedTopAlbum>,
    val genres: List<WrappedGenreStat>,
    val discoveries: List<WrappedDiscoveryItem>,
    val discoveryCount: Int,
    val habits: WrappedHabits,
    val timeline: List<WrappedMonthPoint>,
    val personality: WrappedPersonality,
    val comparison: WrappedComparison,
    val linkedPlaylistId: Long? = null,
    val linkedPlaylistName: String? = null,
    val longestSessionMs: Long = 0L,
    val avgDailyListenMs: Long = 0L,
    val artistLoyaltyPercent: Float = 0f,
    val genreDiversityCount: Int = 0,
    val discoveryScorePercent: Float = 0f,
    val firstSong: WrappedFirstSong? = null,
    val mostReplayedSong: WrappedTopSong? = null,
    val topPlaylist: WrappedTopPlaylist? = null,
    val listeningAge: WrappedListeningAge? = null,
    val audioTwin: WrappedAudioTwin? = null,
    val lastSong: WrappedFirstSong? = null,
    val avgSessionDurationMs: Long = 0L,
    val newArtistsCount: Int = 0,
    val newAlbumsCount: Int = 0,
    val newGenresCount: Int = 0,
    val totalSkipCount: Int = 0,
    val totalReplayCount: Int = 0,
    val overallCompletionPercent: Float = 0f,
    val hourlyBreakdown: List<WrappedHourPoint> = emptyList(),
    val mostCompletedSong: WrappedTopSong? = null,
    val mostSkippedSong: WrappedTopSong? = null,
    val mostReplayedArtist: WrappedTopArtist? = null,
    val consecutiveSessionsMax: Int = 0,
    val dailyHeatmap: List<WrappedDailyHeatmapPoint> = emptyList(),
    val calculationVersion: Int = 4,
    val periodQuarter: Int? = null
)

@Immutable
data class GlobalWrappedData(
    val periodType: WrappedPeriodType,
    val periodKey: String,
    val periodYear: Int,
    val periodMonth: Int?,
    val displayTitle: String,
    val windowStartEpochMs: Long,
    val windowEndEpochMs: Long,
    val publishedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val isArchived: Boolean,
    val isSufficientData: Boolean,
    val minListenersRequired: Int,
    val eligibleListenersCount: Int,
    val excludedAdminEvents: Boolean,
    val totalListenMs: Long,
    val totalQualifiedPlays: Int,
    val avgListenMsPerListener: Long,
    val topSongs: List<WrappedTopSong>,
    val topArtists: List<WrappedTopArtist>,
    val genres: List<WrappedGenreStat>,
    val peakHourDhaka: Int?,
    val peakWeekdayIso: Int?,
    val comparison: WrappedComparison,
    val topAlbums: List<WrappedTopAlbum> = emptyList(),
    val mostActiveDate: String? = null,
    val periodQuarter: Int? = null
)

@Immutable
data class WrappedCombinedRecap(
    val personal: PersonalWrappedData,
    val global: GlobalWrappedData?,
    val personalVsGlobal: PersonalVsGlobalComparison?,
    val isFromCloud: Boolean
)

typealias WrappedStory = WrappedCombinedRecap

@Immutable
data class WrappedShareCard(
    val posterType: WrappedPosterType,
    val theme: WrappedPosterTheme,
    val title: String,
    val subtitle: String,
    val caption: String
)

@Immutable
data class WrappedAdminSettings(
    val excludeAdminFromGlobal: Boolean = true,
    val minGlobalListeners: Int = 3
)

@Immutable
data class WrappedHistoryItem(
    val id: String,
    val scope: String, // "personal" or "global"
    val periodType: WrappedPeriodType,
    val periodKey: String,
    val periodYear: Int,
    val periodMonth: Int?,
    val displayTitle: String,
    val subtitle: String,
    val totalListenMs: Long,
    val totalPlays: Int,
    val topTitle: String?,
    val topArtist: String?,
    val heroArtworkUri: String?,
    val isArchived: Boolean,
    val isSufficientData: Boolean = true,
    val linkedPlaylistId: Long? = null,
    val periodQuarter: Int? = null
)

@Immutable
data class WrappedDiagnosticsSummary(
    val pendingRoomEvents: Int = 0,
    val syncedRoomEvents: Int = 0,
    val totalRoomEvents: Int = 0,
    val totalRoomSessions: Int = 0,
    val lastSyncAtMs: Long = 0L,
    val lastSyncStatus: String = "Idle",
    val cloudSessionsCount: Int? = null,
    val cloudEventsCount: Int? = null,
    val cloudPersonalSnapshotsCount: Int? = null,
    val cloudActiveDaysCount: Int? = null,
    val cloudSongStatsCount: Int? = null,
    val cloudArtistStatsCount: Int? = null,
    val cloudAlbumStatsCount: Int? = null,
    val cloudGenreStatsCount: Int? = null,
    val cloudHourlyStatsCount: Int? = null,
    val adminCloudItemsCount: Int? = null,
    val adminCloudGlobalSnapshotsCount: Int? = null,
    val recentJobs: List<String> = emptyList(),
    val isRefreshing: Boolean = false
)
