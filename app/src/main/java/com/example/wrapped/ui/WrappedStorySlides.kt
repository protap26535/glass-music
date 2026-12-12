package com.example.wrapped.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.wrapped.GlobalWrappedData
import com.example.wrapped.PersonalVsGlobalComparison
import com.example.wrapped.PersonalWrappedData
import com.example.wrapped.Top20SheetMode
import com.example.wrapped.WrappedGenreStat
import com.example.wrapped.WrappedPeriodType
import com.example.wrapped.WrappedPosterTheme
import com.example.wrapped.WrappedPosterType
import com.example.wrapped.WrappedTopArtist
import com.example.wrapped.WrappedTopSong
import com.example.wrapped.WrappedUiState
import java.util.Locale

internal sealed interface WrappedStorySlide {
    // Empty & Global
    data class PersonalEmpty(val personal: PersonalWrappedData) : WrappedStorySlide
    data class GlobalInsufficient(val global: GlobalWrappedData) : WrappedStorySlide
    data class GlobalCover(val global: GlobalWrappedData) : WrappedStorySlide
    data class GlobalTotals(val global: GlobalWrappedData) : WrappedStorySlide
    data class GlobalTopSongs(val global: GlobalWrappedData) : WrappedStorySlide
    data class GlobalTopArtistsAndAlbums(val global: GlobalWrappedData) : WrappedStorySlide
    data class GlobalGenresAndHabits(val global: GlobalWrappedData) : WrappedStorySlide

    // 35-Slide Yearly / 19-Slide Monthly Personal Sequence
    data class OpeningIntro(val personal: PersonalWrappedData) : WrappedStorySlide
    data class FirstSongSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class ListeningTimeReveal(val personal: PersonalWrappedData) : WrappedStorySlide
    data class SoundStreakSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class DayVsNightSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class TopGenreHeroSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class GenreEvolutionSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class TopAlbumsSpotlight(val personal: PersonalWrappedData) : WrappedStorySlide
    data class GenreDiversitySlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class InteractiveGenreLeaderboardSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class PersonalSoundProfileSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class TopPlaylistSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class ListeningAgeIntroSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class ListeningAgeRevealSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class TopSongCountdownIntro(val personal: PersonalWrappedData) : WrappedStorySlide
    data class TopSongHeroSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class Top5SongsLeaderboard(val personal: PersonalWrappedData) : WrappedStorySlide
    data class MostReplayedSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class PeakListeningDaySlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class MonthlyTimelinePeakSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class DiscoveryCounterSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class DiscoverySpotlightSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class ArtistEraIntroSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class FoilPackSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class ArtistTradingCardsSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class TopArtistsSummarySlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class ArtistLoyaltySlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class MusicPersonalitySlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class ListeningChemistrySlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class AudioTwinOrSignatureSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class PersonalVsGlobalCompareSlide(
        val personal: PersonalWrappedData,
        val global: GlobalWrappedData,
        val comp: PersonalVsGlobalComparison
    ) : WrappedStorySlide
    data class SavedWrappedPlaylistSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class SharePosterStudioSlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class WrappedPartySlide(val personal: PersonalWrappedData) : WrappedStorySlide
    data class EndScreenHubSlide(val personal: PersonalWrappedData) : WrappedStorySlide
}

internal fun buildPersonalSlides(
    personal: PersonalWrappedData,
    global: GlobalWrappedData?,
    comp: PersonalVsGlobalComparison?
): List<WrappedStorySlide> {
    if (personal.isEmpty) {
        return listOf(WrappedStorySlide.PersonalEmpty(personal))
    }

    if (personal.periodType == WrappedPeriodType.QUARTERLY || @Suppress("DEPRECATION") (personal.periodType == WrappedPeriodType.MONTHLY)) {
        return buildList {
            add(WrappedStorySlide.OpeningIntro(personal))
            if (personal.firstSong != null) add(WrappedStorySlide.FirstSongSlide(personal))
            add(WrappedStorySlide.ListeningTimeReveal(personal))
            if (personal.habits.activeDays > 0) add(WrappedStorySlide.SoundStreakSlide(personal))
            add(WrappedStorySlide.DayVsNightSlide(personal))
            if (personal.genres.isNotEmpty()) add(WrappedStorySlide.TopGenreHeroSlide(personal))
            if (personal.timeline.count { it.listenMs > 0L } >= 2) add(WrappedStorySlide.GenreEvolutionSlide(personal))
            if (personal.topSongs.isNotEmpty()) add(WrappedStorySlide.TopSongHeroSlide(personal))
            if (personal.topSongs.size > 1) add(WrappedStorySlide.Top5SongsLeaderboard(personal))
            if (personal.genres.isNotEmpty()) add(WrappedStorySlide.InteractiveGenreLeaderboardSlide(personal))
            if (personal.topArtists.isNotEmpty()) add(WrappedStorySlide.FoilPackSlide(personal))
            if (personal.topArtists.isNotEmpty()) add(WrappedStorySlide.ArtistTradingCardsSlide(personal))
            if (personal.topArtists.size > 1) add(WrappedStorySlide.TopArtistsSummarySlide(personal))
            if (personal.habits.mostActiveDate != null) add(WrappedStorySlide.PeakListeningDaySlide(personal))
            if (personal.discoveryCount > 0) add(WrappedStorySlide.DiscoveryCounterSlide(personal))
            add(WrappedStorySlide.MusicPersonalitySlide(personal))
            if (global != null && global.isSufficientData && comp != null) {
                add(WrappedStorySlide.PersonalVsGlobalCompareSlide(personal, global, comp))
            }
            if (personal.topSongs.isNotEmpty()) add(WrappedStorySlide.SavedWrappedPlaylistSlide(personal))
            add(WrappedStorySlide.SharePosterStudioSlide(personal))
            add(WrappedStorySlide.EndScreenHubSlide(personal))
        }
    }

    return buildList {
        add(WrappedStorySlide.OpeningIntro(personal)) // 1
        if (personal.firstSong != null) add(WrappedStorySlide.FirstSongSlide(personal)) // 2
        add(WrappedStorySlide.ListeningTimeReveal(personal)) // 3
        if (personal.habits.activeDays > 0) add(WrappedStorySlide.SoundStreakSlide(personal)) // 4
        add(WrappedStorySlide.DayVsNightSlide(personal)) // 5
        if (personal.genres.isNotEmpty()) add(WrappedStorySlide.TopGenreHeroSlide(personal)) // 6
        if (personal.timeline.any { it.listenMs > 0L }) add(WrappedStorySlide.GenreEvolutionSlide(personal)) // 7
        if (personal.topAlbums.isNotEmpty()) add(WrappedStorySlide.TopAlbumsSpotlight(personal)) // 8
        if (personal.genres.size >= 2) add(WrappedStorySlide.GenreDiversitySlide(personal)) // 9
        if (personal.genres.isNotEmpty()) add(WrappedStorySlide.InteractiveGenreLeaderboardSlide(personal)) // 10
        add(WrappedStorySlide.PersonalSoundProfileSlide(personal)) // 11
        if (personal.topPlaylist != null) add(WrappedStorySlide.TopPlaylistSlide(personal)) // 12
        if (personal.listeningAge != null) add(WrappedStorySlide.ListeningAgeIntroSlide(personal)) // 13
        if (personal.listeningAge != null) add(WrappedStorySlide.ListeningAgeRevealSlide(personal)) // 14
        if (personal.topSongs.isNotEmpty()) add(WrappedStorySlide.TopSongCountdownIntro(personal)) // 15
        if (personal.topSongs.isNotEmpty()) add(WrappedStorySlide.TopSongHeroSlide(personal)) // 16
        if (personal.topSongs.size > 1) add(WrappedStorySlide.Top5SongsLeaderboard(personal)) // 17
        if (personal.mostReplayedSong != null) add(WrappedStorySlide.MostReplayedSlide(personal)) // 18
        if (personal.habits.mostActiveDate != null) add(WrappedStorySlide.PeakListeningDaySlide(personal)) // 19
        if (personal.habits.mostActiveMonth != null) add(WrappedStorySlide.MonthlyTimelinePeakSlide(personal)) // 20
        if (personal.discoveryCount > 0) add(WrappedStorySlide.DiscoveryCounterSlide(personal)) // 21
        if (personal.discoveries.isNotEmpty()) add(WrappedStorySlide.DiscoverySpotlightSlide(personal)) // 22
        if (personal.topArtists.isNotEmpty()) add(WrappedStorySlide.ArtistEraIntroSlide(personal)) // 23
        if (personal.topArtists.isNotEmpty()) add(WrappedStorySlide.FoilPackSlide(personal)) // 24
        if (personal.topArtists.isNotEmpty()) add(WrappedStorySlide.ArtistTradingCardsSlide(personal)) // 25
        if (personal.topArtists.size > 1) add(WrappedStorySlide.TopArtistsSummarySlide(personal)) // 26
        if (personal.topArtists.isNotEmpty() && personal.artistLoyaltyPercent > 0f) {
            add(WrappedStorySlide.ArtistLoyaltySlide(personal)) // 27
        }
        add(WrappedStorySlide.MusicPersonalitySlide(personal)) // 28
        add(WrappedStorySlide.ListeningChemistrySlide(personal)) // 29
        add(WrappedStorySlide.AudioTwinOrSignatureSlide(personal)) // 30
        if (global != null && global.isSufficientData && comp != null) {
            add(WrappedStorySlide.PersonalVsGlobalCompareSlide(personal, global, comp)) // 31
        }
        if (personal.topSongs.isNotEmpty()) add(WrappedStorySlide.SavedWrappedPlaylistSlide(personal)) // 32
        add(WrappedStorySlide.SharePosterStudioSlide(personal)) // 33
        add(WrappedStorySlide.WrappedPartySlide(personal)) // 34
        add(WrappedStorySlide.EndScreenHubSlide(personal)) // 35
    }
}

internal fun buildGlobalSlides(global: GlobalWrappedData?): List<WrappedStorySlide> {
    if (global == null) return emptyList()
    if (!global.isSufficientData) return listOf(WrappedStorySlide.GlobalInsufficient(global))
    return buildList {
        add(WrappedStorySlide.GlobalCover(global))
        add(WrappedStorySlide.GlobalTotals(global))
        if (global.topSongs.isNotEmpty()) add(WrappedStorySlide.GlobalTopSongs(global))
        if (global.topArtists.isNotEmpty() || global.topAlbums.isNotEmpty()) {
            add(WrappedStorySlide.GlobalTopArtistsAndAlbums(global))
        }
        add(WrappedStorySlide.GlobalGenresAndHabits(global))
    }
}

internal fun backdropConfigFor(
    slide: WrappedStorySlide?,
    heroAmbientColors: Triple<Color, Color, Color>
): Triple<WrappedBackdropStyle, Color, Color> {
    val p = heroAmbientColors.first
    val s = heroAmbientColors.second
    return when (slide) {
        is WrappedStorySlide.OpeningIntro,
        is WrappedStorySlide.PersonalEmpty,
        is WrappedStorySlide.SavedWrappedPlaylistSlide ->
            Triple(WrappedBackdropStyle.THERMAL_INTRO, WrappedPalette.LimeElectric, WrappedPalette.CyberCyan)

        is WrappedStorySlide.GlobalCover,
        is WrappedStorySlide.GlobalTotals,
        is WrappedStorySlide.GlobalInsufficient,
        is WrappedStorySlide.PersonalVsGlobalCompareSlide ->
            Triple(WrappedBackdropStyle.GLOBAL_AURORA_ORB, WrappedPalette.PeriwinkleViolet, WrappedPalette.ElectricViolet)

        is WrappedStorySlide.ListeningTimeReveal,
        is WrappedStorySlide.GenreEvolutionSlide,
        is WrappedStorySlide.PersonalSoundProfileSlide,
        is WrappedStorySlide.Top5SongsLeaderboard,
        is WrappedStorySlide.DiscoveryCounterSlide,
        is WrappedStorySlide.ListeningChemistrySlide ->
            Triple(WrappedBackdropStyle.CYAN_LIQUID_FLOW, WrappedPalette.AquaCyan, WrappedPalette.LiquidGreen)

        is WrappedStorySlide.TopGenreHeroSlide,
        is WrappedStorySlide.InteractiveGenreLeaderboardSlide,
        is WrappedStorySlide.TopArtistsSummarySlide,
        is WrappedStorySlide.WrappedPartySlide ->
            Triple(WrappedBackdropStyle.VORTEX_CORAL_GENRE, WrappedPalette.CoralPink, WrappedPalette.CyberCyan)

        is WrappedStorySlide.SoundStreakSlide,
        is WrappedStorySlide.GenreDiversitySlide,
        is WrappedStorySlide.ListeningAgeIntroSlide,
        is WrappedStorySlide.TopSongCountdownIntro,
        is WrappedStorySlide.PeakListeningDaySlide,
        is WrappedStorySlide.AudioTwinOrSignatureSlide ->
            Triple(WrappedBackdropStyle.LIME_ELECTRIC_WAVE, WrappedPalette.LimeElectric, WrappedPalette.CyberCyan)

        is WrappedStorySlide.DayVsNightSlide,
        is WrappedStorySlide.TopPlaylistSlide,
        is WrappedStorySlide.ListeningAgeRevealSlide,
        is WrappedStorySlide.MonthlyTimelinePeakSlide,
        is WrappedStorySlide.FoilPackSlide,
        is WrappedStorySlide.MusicPersonalitySlide,
        is WrappedStorySlide.SharePosterStudioSlide ->
            Triple(WrappedBackdropStyle.VIOLET_COSMOS_RINGS, WrappedPalette.PeriwinkleViolet, WrappedPalette.DeepMagenta)

        is WrappedStorySlide.FirstSongSlide,
        is WrappedStorySlide.TopAlbumsSpotlight,
        is WrappedStorySlide.MostReplayedSlide,
        is WrappedStorySlide.DiscoverySpotlightSlide ->
            Triple(WrappedBackdropStyle.CORAL_SUNSET_GLOW, WrappedPalette.CoralPink, WrappedPalette.SunsetOrange)

        is WrappedStorySlide.ArtistEraIntroSlide,
        is WrappedStorySlide.ArtistTradingCardsSlide,
        is WrappedStorySlide.ArtistLoyaltySlide ->
            Triple(WrappedBackdropStyle.CRIMSON_AMBER_ARTIST, WrappedPalette.WarmAmber, WrappedPalette.CrimsonGlow)

        is WrappedStorySlide.TopSongHeroSlide,
        is WrappedStorySlide.GlobalTopSongs,
        is WrappedStorySlide.GlobalTopArtistsAndAlbums,
        is WrappedStorySlide.GlobalGenresAndHabits,
        is WrappedStorySlide.EndScreenHubSlide,
        null ->
            Triple(WrappedBackdropStyle.FULL_SPECTRUM_FINALE, p, s)
    }
}

internal fun nextArtworkUrlFor(slides: List<WrappedStorySlide>, index: Int): String? {
    val slide = slides.getOrNull(index) ?: return null
    return when (slide) {
        is WrappedStorySlide.FirstSongSlide -> slide.personal.firstSong?.artworkUri
        is WrappedStorySlide.TopSongHeroSlide -> slide.personal.topSongs.firstOrNull()?.artworkUri
        is WrappedStorySlide.MostReplayedSlide -> slide.personal.mostReplayedSong?.artworkUri
        is WrappedStorySlide.TopAlbumsSpotlight -> slide.personal.topAlbums.firstOrNull()?.artworkUri
        is WrappedStorySlide.ArtistTradingCardsSlide -> slide.personal.topArtists.firstOrNull()?.imageUrl
        is WrappedStorySlide.DiscoverySpotlightSlide -> slide.personal.discoveries.firstOrNull()?.artworkUri
        is WrappedStorySlide.GlobalTopSongs -> slide.global.topSongs.firstOrNull()?.artworkUri
        else -> null
    }?.takeIf { it.isNotBlank() }
}

internal fun isInteractivePauseSlide(slide: WrappedStorySlide?, state: WrappedUiState): Boolean {
    return when (slide) {
        is WrappedStorySlide.FoilPackSlide -> !state.artistPackOpened
        is WrappedStorySlide.SharePosterStudioSlide,
        is WrappedStorySlide.EndScreenHubSlide,
        is WrappedStorySlide.WrappedPartySlide -> true
        else -> false
    }
}

@Composable
internal fun WrappedStorySlideContent(
    slide: WrappedStorySlide,
    state: WrappedUiState,
    reducedMotion: Boolean = false,
    onSelectGenre: (String?) -> Unit,
    onRipOpenPack: () -> Unit,
    onProceedToArtistCards: () -> Unit,
    onToggleArtistFlip: (Int) -> Unit,
    onOpenTop20: (Top20SheetMode) -> Unit,
    onSelectThemeIndex: (Int) -> Unit,
    onSelectPosterType: (WrappedPosterType) -> Unit,
    onSharePoster: (WrappedPosterType, WrappedPosterTheme) -> Unit,
    onPlayTopSong: (WrappedTopSong) -> Unit,
    onPlayGenre: ((WrappedGenreStat) -> Unit)? = null,
    onPlayArtist: ((WrappedTopArtist) -> Unit)? = null,
    onReplay: () -> Unit,
    onOpenOverview: () -> Unit,
    onOpenHistory: () -> Unit,
    onClose: () -> Unit
) {
    when (slide) {
        is WrappedStorySlide.PersonalEmpty -> SlidePersonalEmpty(slide.personal, onClose, onOpenHistory)
        is WrappedStorySlide.GlobalInsufficient -> SlideGlobalInsufficient(slide.global, onOpenOverview)
        is WrappedStorySlide.GlobalCover -> SlideGlobalCover(slide.global, reducedMotion)
        is WrappedStorySlide.GlobalTotals -> SlideGlobalTotals(slide.global, reducedMotion)
        is WrappedStorySlide.GlobalTopSongs -> SlideGlobalTopSongs(slide.global, onPlayTopSong)
        is WrappedStorySlide.GlobalTopArtistsAndAlbums -> SlideGlobalArtistsAndAlbums(slide.global)
        is WrappedStorySlide.GlobalGenresAndHabits -> SlideGlobalGenresAndHabits(slide.global, onOpenOverview)

        is WrappedStorySlide.OpeningIntro -> SlideOpeningIntro(slide.personal, reducedMotion)
        is WrappedStorySlide.FirstSongSlide -> SlideFirstSong(slide.personal, reducedMotion, onPlayTopSong)
        is WrappedStorySlide.ListeningTimeReveal -> SlideListeningTime(slide.personal, reducedMotion)
        is WrappedStorySlide.SoundStreakSlide -> SlideSoundStreak(slide.personal, reducedMotion)
        is WrappedStorySlide.DayVsNightSlide -> SlideDayVsNight(slide.personal, reducedMotion)
        is WrappedStorySlide.TopGenreHeroSlide -> SlideTopGenreHero(slide.personal)
        is WrappedStorySlide.GenreEvolutionSlide -> SlideGenreEvolution(slide.personal, reducedMotion)
        is WrappedStorySlide.TopAlbumsSpotlight -> SlideTopAlbumsSpotlight(slide.personal, reducedMotion)
        is WrappedStorySlide.GenreDiversitySlide -> SlideGenreDiversity(slide.personal, reducedMotion)
        is WrappedStorySlide.InteractiveGenreLeaderboardSlide -> SlideInteractiveGenreLeaderboard(
            personal = slide.personal,
            selectedGenre = state.selectedGenre,
            reducedMotion = reducedMotion,
            onSelectGenre = onSelectGenre,
            onPlaySong = onPlayTopSong,
            onPlayGenre = onPlayGenre
        )
        is WrappedStorySlide.PersonalSoundProfileSlide -> SlidePersonalSoundProfile(slide.personal, reducedMotion)
        is WrappedStorySlide.TopPlaylistSlide -> SlideTopPlaylist(slide.personal, reducedMotion)
        is WrappedStorySlide.ListeningAgeIntroSlide -> SlideListeningAgeIntro(slide.personal, reducedMotion)
        is WrappedStorySlide.ListeningAgeRevealSlide -> SlideListeningAgeReveal(slide.personal, reducedMotion)
        is WrappedStorySlide.TopSongCountdownIntro -> SlideTopSongCountdownIntro(slide.personal)
        is WrappedStorySlide.TopSongHeroSlide -> SlideTopSongHero(slide.personal, reducedMotion, onPlayTopSong)
        is WrappedStorySlide.Top5SongsLeaderboard -> SlideTop5SongsLeaderboard(slide.personal, onPlayTopSong) { onOpenTop20(Top20SheetMode.SONGS) }
        is WrappedStorySlide.MostReplayedSlide -> SlideMostReplayed(slide.personal, reducedMotion, onPlayTopSong)
        is WrappedStorySlide.PeakListeningDaySlide -> SlidePeakListeningDay(slide.personal, reducedMotion)
        is WrappedStorySlide.MonthlyTimelinePeakSlide -> SlideMonthlyTimelinePeak(slide.personal, reducedMotion)
        is WrappedStorySlide.DiscoveryCounterSlide -> SlideDiscoveryCounter(slide.personal, reducedMotion)
        is WrappedStorySlide.DiscoverySpotlightSlide -> SlideDiscoverySpotlight(slide.personal, reducedMotion)
        is WrappedStorySlide.ArtistEraIntroSlide -> SlideArtistEraIntro(slide.personal)
        is WrappedStorySlide.FoilPackSlide -> FoilCardPackSlide(
            topArtistCount = slide.personal.topArtists.size,
            isOpened = state.artistPackOpened,
            onRipOpenPack = onRipOpenPack,
            onProceedToCards = onProceedToArtistCards,
            reducedMotion = reducedMotion
        )
        is WrappedStorySlide.ArtistTradingCardsSlide -> ArtistTradingCardsSlide(
            topArtists = slide.personal.topArtists,
            topSongs = slide.personal.topSongs,
            totalListenMs = slide.personal.totalListenMs,
            flippedRanks = state.flippedArtistRanks,
            onToggleFlip = onToggleArtistFlip,
            onPlaySong = onPlayTopSong,
            onPlayArtist = onPlayArtist,
            reducedMotion = reducedMotion
        )
        is WrappedStorySlide.TopArtistsSummarySlide -> SlideTopArtistsSummary(
            personal = slide.personal,
            topSongs = slide.personal.topSongs,
            onPlaySong = onPlayTopSong,
            onPlayArtist = onPlayArtist,
            onSeeTop20 = { onOpenTop20(Top20SheetMode.ARTISTS) }
        )
        is WrappedStorySlide.ArtistLoyaltySlide -> SlideArtistLoyalty(slide.personal, reducedMotion)
        is WrappedStorySlide.MusicPersonalitySlide -> SlideMusicPersonality(slide.personal)
        is WrappedStorySlide.ListeningChemistrySlide -> SlideListeningChemistry(slide.personal, reducedMotion)
        is WrappedStorySlide.AudioTwinOrSignatureSlide -> SlideAudioTwinOrSignature(slide.personal, onPlayTopSong)
        is WrappedStorySlide.PersonalVsGlobalCompareSlide -> SlidePersonalVsGlobalCompare(slide.personal, slide.global, slide.comp, reducedMotion)
        is WrappedStorySlide.SavedWrappedPlaylistSlide -> SlideSavedWrappedPlaylist(slide.personal, onPlayTopSong, reducedMotion)
        is WrappedStorySlide.SharePosterStudioSlide -> SlideSharePosterStudio(
            personal = slide.personal,
            selectedThemeIndex = state.posterThemeIndex,
            selectedPosterType = state.posterType,
            onSelectThemeIndex = onSelectThemeIndex,
            onSelectPosterType = onSelectPosterType,
            onSharePoster = onSharePoster,
            reducedMotion = reducedMotion
        )
        is WrappedStorySlide.WrappedPartySlide -> SlideWrappedPartyEntry(
            personal = slide.personal,
            onSharePartyCard = {
                onSharePoster(
                    WrappedPosterType.PERSONAL_VS_GLOBAL,
                    WrappedPosterTheme.entries[state.posterThemeIndex.coerceIn(0, WrappedPosterTheme.entries.lastIndex)]
                )
            },
            reducedMotion = reducedMotion
        )
        is WrappedStorySlide.EndScreenHubSlide -> SlideWrappedEndHub(
            personal = slide.personal,
            onReplay = onReplay,
            onOpenOverview = onOpenOverview,
            onOpenHistory = onOpenHistory,
            reducedMotion = reducedMotion
        )
    }
}

@Composable
internal fun SlideEyebrow(
    text: String,
    accent: Color = WrappedPalette.LimeElectric,
    textAlign: TextAlign = TextAlign.Center
) {
    Text(
        text = text.uppercase(Locale.US),
        style = WrappedTypography.eyebrow,
        color = accent,
        textAlign = textAlign
    )
}

@Composable
internal fun StaggeredSlideEntrance(
    key: Any?,
    delayMs: Int = 0,
    reducedMotion: Boolean = false,
    offsetYPx: Float = 26f,
    content: @Composable () -> Unit
) {
    val progress = remember(key, delayMs) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(key, delayMs, reducedMotion) {
        if (reducedMotion) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = WrappedMotion.staggeredEntranceTween(durationMs = 460, delayMs = delayMs)
            )
        }
    }
    Box(
        modifier = Modifier.graphicsLayer {
            alpha = progress.value
            translationY = if (reducedMotion) 0f else (1f - progress.value) * offsetYPx
        }
    ) {
        content()
    }
}

@Composable
internal fun ArtworkHeroBox(
    url: String?,
    title: String,
    sizeDp: Int = 188,
    round: Boolean = false,
    glowAccent: Color = WrappedPalette.AquaCyan,
    reducedMotion: Boolean = false
) {
    val scaleAnim = remember(url, title) { Animatable(if (reducedMotion) 1f else 0.93f) }
    LaunchedEffect(url, title, reducedMotion) {
        if (reducedMotion) {
            scaleAnim.snapTo(1f)
        } else {
            scaleAnim.animateTo(1f, WrappedMotion.subtlePopSpring())
        }
    }
    val shape = RectangleShape
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .graphicsLayer {
                scaleX = scaleAnim.value
                scaleY = scaleAnim.value
            }
            .shadow(
                elevation = 22.dp,
                shape = shape,
                ambientColor = glowAccent.copy(alpha = 0.35f),
                spotColor = glowAccent.copy(alpha = 0.45f)
            )
            .clip(shape)
            .background(WrappedPalette.StoryCharcoalSurface)
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    listOf(
                        glowAccent.copy(alpha = 0.78f),
                        WrappedPalette.BorderHairline,
                        glowAccent.copy(alpha = 0.30f)
                    )
                ),
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = glowAccent.copy(alpha = 0.85f),
                modifier = Modifier.size((sizeDp / 3).dp)
            )
        }
    }
}

@Composable
internal fun OpenStatStrip(
    items: List<Pair<String, String>>,
    valueColor: Color = WrappedPalette.PureWhite,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(WrappedPalette.BorderHairline)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { idx, (label, value) ->
                if (idx > 0) {
                    Box(
                        modifier = Modifier
                            .width(0.8.dp)
                            .fillMaxHeight(0.75f)
                            .background(WrappedPalette.BorderHairline)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = value,
                        style = WrappedTypography.headline,
                        color = valueColor,
                        fontSize = 20.sp
                    )
                    Text(
                        text = label,
                        style = WrappedTypography.caption,
                        color = WrappedPalette.MutedSilver
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.8.dp)
                .background(WrappedPalette.BorderHairline)
        )
    }
}

internal fun formatHour(hour24: Int): String {
    val normalized = ((hour24 % 24) + 24) % 24
    val suffix = if (normalized < 12) "AM" else "PM"
    val h12 = when {
        normalized == 0 -> 12
        normalized > 12 -> normalized - 12
        else -> normalized
    }
    return "$h12:00 $suffix"
}
