package com.example

import com.example.ui.BackOverlayLayer
import com.example.ui.GestureDetentTracker
import com.example.ui.GesturePhysics
import com.example.ui.NavigationBackStack
import com.example.ui.SwipeAxis
import com.example.ui.SwipeCooldownGuard
import com.example.ui.SwipeDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturePhysicsTest {

    @Test
    fun edgeGuard_blocksLeftAndRightSystemBackZonesAndAllowsCenter() {
        val density = 3.0f
        val widthPx = 1080f
        val guardPx = GesturePhysics.DEFAULT_THRESHOLDS.systemBackEdgeGuardDp * density // 84px

        // Inside left system edge zone
        assertFalse(GesturePhysics.isOutsideSystemBackEdge(12f, widthPx, guardPx))
        assertFalse(GesturePhysics.isOutsideSystemBackEdge(83.9f, widthPx, guardPx))

        // Inside right system edge zone
        assertFalse(GesturePhysics.isOutsideSystemBackEdge(1080f, widthPx, guardPx))
        assertFalse(GesturePhysics.isOutsideSystemBackEdge(997f, widthPx, guardPx))

        // Inside safe interactive area
        assertTrue(GesturePhysics.isOutsideSystemBackEdge(84f, widthPx, guardPx))
        assertTrue(GesturePhysics.isOutsideSystemBackEdge(540f, widthPx, guardPx))
        assertTrue(GesturePhysics.isOutsideSystemBackEdge(996f, widthPx, guardPx))

        // Degenerate zero or overly narrow containers safely return false
        assertFalse(GesturePhysics.isOutsideSystemBackEdge(10f, 0f, guardPx))
        assertFalse(GesturePhysics.isOutsideSystemBackEdge(50f, 100f, guardPx))
    }

    @Test
    fun axisLock_respectsTouchSlopAndDiagonalHysteresis() {
        val touchSlop = 24f

        // Small jitter below touchSlop stays unlocked
        assertEquals(
            SwipeAxis.NONE,
            GesturePhysics.detectLockedAxis(totalDx = 15f, totalDy = 4f, touchSlopPx = touchSlop)
        )

        // Ambiguous 45-degree diagonal stays unlocked until one axis dominates by 1.35x
        assertEquals(
            SwipeAxis.NONE,
            GesturePhysics.detectLockedAxis(totalDx = 30f, totalDy = 28f, touchSlopPx = touchSlop)
        )

        // Clear horizontal movement locks HORIZONTAL
        assertEquals(
            SwipeAxis.HORIZONTAL,
            GesturePhysics.detectLockedAxis(totalDx = -48f, totalDy = 12f, touchSlopPx = touchSlop)
        )

        // Clear vertical movement locks VERTICAL
        assertEquals(
            SwipeAxis.VERTICAL,
            GesturePhysics.detectLockedAxis(totalDx = 10f, totalDy = 44f, touchSlopPx = touchSlop)
        )
    }

    @Test
    fun signedSwipe_preventsMicroTwitchesOnHighDensityDisplays() {
        // On a 3.5x high-DPI screen, an accidental 55px twitch is ~15.7dp (previously triggered raw 55px bug!)
        val density = 3.5f
        val t = GesturePhysics.DEFAULT_THRESHOLDS
        val distanceThresholdPx = t.artworkSwipeDistanceDp * density // 224px
        val velocityThresholdPx = t.artworkSwipeVelocityDpPerSec * density // 1470px/s
        val minDragPx = t.artworkMinDragForVelocityDp * density // 84px

        // Micro-twitch of 55px even with momentary spike velocity must NOT switch song
        assertFalse(
            GesturePhysics.shouldTriggerSignedSwipe(
                offsetPx = -55f,
                velocityPxPerSec = -1800f,
                distanceThresholdPx = distanceThresholdPx,
                velocityThresholdPxPerSec = velocityThresholdPx,
                minDragForVelocityPx = minDragPx,
                expectPositive = false
            )
        )

        // Intentional quick flick (>= minDragPx AND >= velocityThresholdPx) triggers cleanly
        assertTrue(
            GesturePhysics.shouldTriggerSignedSwipe(
                offsetPx = -105f,
                velocityPxPerSec = -1650f,
                distanceThresholdPx = distanceThresholdPx,
                velocityThresholdPxPerSec = velocityThresholdPx,
                minDragForVelocityPx = minDragPx,
                expectPositive = false
            )
        )

        // Slow intentional drag past distance threshold triggers cleanly
        assertTrue(
            GesturePhysics.shouldTriggerSignedSwipe(
                offsetPx = 240f,
                velocityPxPerSec = 120f,
                distanceThresholdPx = distanceThresholdPx,
                velocityThresholdPxPerSec = velocityThresholdPx,
                minDragForVelocityPx = minDragPx,
                expectPositive = true
            )
        )

        // Cancelled drag: dragged far right then quickly pulled back left before release -> cancels!
        assertFalse(
            GesturePhysics.shouldTriggerSignedSwipe(
                offsetPx = 240f,
                velocityPxPerSec = -900f,
                distanceThresholdPx = distanceThresholdPx,
                velocityThresholdPxPerSec = velocityThresholdPx,
                minDragForVelocityPx = minDragPx,
                expectPositive = true
            )
        )
    }

    @Test
    fun horizontalTabNavigation_synchronizesTopLevelOrderAndClampsBoundaries() {
        // Forward swipes (LEFT): home -> songs -> albums -> artists -> playlists
        assertEquals("songs", GesturePhysics.resolveHorizontalTabTarget("home", SwipeDirection.LEFT))
        assertEquals("albums", GesturePhysics.resolveHorizontalTabTarget("songs", SwipeDirection.LEFT))
        assertEquals("artists", GesturePhysics.resolveHorizontalTabTarget("albums", SwipeDirection.LEFT))
        assertEquals("playlists", GesturePhysics.resolveHorizontalTabTarget("artists", SwipeDirection.LEFT))
        assertNull(GesturePhysics.resolveHorizontalTabTarget("playlists", SwipeDirection.LEFT))

        // Backward swipes (RIGHT): playlists -> artists -> albums -> songs -> home
        assertEquals("artists", GesturePhysics.resolveHorizontalTabTarget("playlists", SwipeDirection.RIGHT))
        assertEquals("albums", GesturePhysics.resolveHorizontalTabTarget("artists", SwipeDirection.RIGHT))
        assertEquals("songs", GesturePhysics.resolveHorizontalTabTarget("albums", SwipeDirection.RIGHT))
        assertEquals("home", GesturePhysics.resolveHorizontalTabTarget("songs", SwipeDirection.RIGHT))
        assertNull(GesturePhysics.resolveHorizontalTabTarget("home", SwipeDirection.RIGHT))

        // Secondary routes & vertical directions never perform tab swipe
        assertNull(GesturePhysics.resolveHorizontalTabTarget("settings", SwipeDirection.LEFT))
        assertNull(GesturePhysics.resolveHorizontalTabTarget("hidden_songs", SwipeDirection.RIGHT))
        assertNull(GesturePhysics.resolveHorizontalTabTarget("home", SwipeDirection.UP))
        assertNull(GesturePhysics.resolveHorizontalTabTarget("songs", SwipeDirection.DOWN))
    }

    @Test
    fun playerCollapseThreshold_scalesProportionallyAndComputesSmoothAlpha() {
        val minDpPx = 110f * 3f // 330px on phone
        val compactHeightPx = 1400f
        val phoneHeightPx = 2340f

        val compactThreshold = GesturePhysics.computePlayerCollapseThresholdPx(compactHeightPx, minDpPx)
        val phoneThreshold = GesturePhysics.computePlayerCollapseThresholdPx(phoneHeightPx, minDpPx)

        // Compact screens require proportionally less vertical travel; large screens cap at minDpPx
        assertTrue(compactThreshold <= minDpPx)
        assertTrue(compactThreshold >= minDpPx * 0.65f)
        assertEquals(minDpPx, phoneThreshold, 0.01f)

        // Alpha stays crisp at 1f at rest and gradually fades toward 0.78f on full dismiss
        assertEquals(1f, GesturePhysics.computePlayerCollapseAlpha(0f, phoneHeightPx), 0.001f)
        val midAlpha = GesturePhysics.computePlayerCollapseAlpha(phoneHeightPx * 0.5f, phoneHeightPx)
        assertTrue(midAlpha in 0.85f..0.95f)
        assertEquals(0.78f, GesturePhysics.computePlayerCollapseAlpha(phoneHeightPx, phoneHeightPx), 0.001f)
    }

    @Test
    fun rubberBandOffset_appliesSmoothResistancePastBounds() {
        assertEquals(40f, GesturePhysics.computeRubberBandOffset(40f, 100f), 0.001f)
        assertEquals(-40f, GesturePhysics.computeRubberBandOffset(-40f, 100f), 0.001f)

        val overRight = GesturePhysics.computeRubberBandOffset(200f, 100f, resistance = 0.25f)
        assertTrue(overRight > 100f && overRight <= 135f)

        val extremeLeft = GesturePhysics.computeRubberBandOffset(-900f, 100f, resistance = 0.25f)
        assertEquals(-135f, extremeLeft, 0.001f)
    }

    @Test
    fun swipeCooldownGuard_blocksRapidDuplicateFiringWithoutDroppingDeliberateSwipes() {
        var clockMs = 1000L
        val guard = SwipeCooldownGuard(cooldownMs = 220L, nowMs = { clockMs })

        assertTrue(guard.tryConsume())
        clockMs += 50L
        assertFalse(guard.tryConsume()) // bounced micro-event within cooldown
        clockMs += 150L // total +200ms
        assertFalse(guard.tryConsume())
        clockMs += 25L // total +225ms >= 220ms
        assertTrue(guard.tryConsume())
    }

    @Test
    fun overlayBackPriority_closesTopMostLayerFirstBeforeSecondaryNavigationOrExit() {
        assertEquals(
            BackOverlayLayer.DIALOG_OR_SHEET,
            GesturePhysics.resolveBackAction(
                hasModalDialogOrSheet = true,
                isPlayerExpanded = true,
                isLyricsOpen = true,
                hasOnlineArtistOverlay = true,
                isSearchOpen = true,
                currentRoute = "artists"
            )
        )
        assertEquals(
            BackOverlayLayer.FULL_PLAYER_LYRICS,
            GesturePhysics.resolveBackAction(
                isPlayerExpanded = true,
                isLyricsOpen = true,
                currentRoute = "songs"
            )
        )
        assertEquals(
            BackOverlayLayer.FULL_PLAYER,
            GesturePhysics.resolveBackAction(
                isPlayerExpanded = true,
                isLyricsOpen = false,
                currentRoute = "songs"
            )
        )
        assertEquals(
            BackOverlayLayer.ARTIST_PROFILE,
            GesturePhysics.resolveBackAction(
                hasOnlineArtistOverlay = true,
                isSearchOpen = true,
                currentRoute = "artists"
            )
        )
        assertEquals(
            BackOverlayLayer.PLAYLIST_REORDER,
            GesturePhysics.resolveBackAction(
                isPlaylistReorderMode = true,
                isSearchOpen = true,
                currentRoute = "playlists"
            )
        )
        assertEquals(
            BackOverlayLayer.PLAYLIST_DETAIL,
            GesturePhysics.resolveBackAction(
                isPlaylistDetailOpen = true,
                currentRoute = "playlists"
            )
        )
        assertEquals(
            BackOverlayLayer.SEARCH,
            GesturePhysics.resolveBackAction(
                isSearchOpen = true,
                currentRoute = "songs"
            )
        )
        assertEquals(
            BackOverlayLayer.SECONDARY_SCREEN,
            GesturePhysics.resolveBackAction(currentRoute = "albums")
        )
        assertEquals(
            BackOverlayLayer.HOME_EXIT,
            GesturePhysics.resolveBackAction(currentRoute = NavigationBackStack.ROOT_ROUTE)
        )
    }

    @Test
    fun artworkDirectionEvaluation_separatesHorizontalTrackSwitchFromVerticalLyricsOpen() {
        val t = GesturePhysics.DEFAULT_THRESHOLDS
        val distPx = t.artworkSwipeDistanceDp * 3f
        val velPx = t.artworkSwipeVelocityDpPerSec * 3f
        val minDragPx = t.artworkMinDragForVelocityDp * 3f

        // Swipe left -> Next track
        assertEquals(
            SwipeDirection.LEFT,
            GesturePhysics.evaluateSwipeDirection(
                totalDx = -220f,
                totalDy = 15f,
                vx = -600f,
                vy = 10f,
                distanceThresholdPx = distPx,
                velocityThresholdPxPerSec = velPx,
                minDragForVelocityPx = minDragPx,
                allowDown = false
            )
        )

        // Swipe right -> Previous track
        assertEquals(
            SwipeDirection.RIGHT,
            GesturePhysics.evaluateSwipeDirection(
                totalDx = 220f,
                totalDy = -12f,
                vx = 600f,
                vy = 0f,
                distanceThresholdPx = distPx,
                velocityThresholdPxPerSec = velPx,
                minDragForVelocityPx = minDragPx,
                allowDown = false
            )
        )

        // Swipe up -> Lyrics panel
        assertEquals(
            SwipeDirection.UP,
            GesturePhysics.evaluateSwipeDirection(
                totalDx = 10f,
                totalDy = -210f,
                vx = 0f,
                vy = -800f,
                distanceThresholdPx = distPx,
                velocityThresholdPxPerSec = velPx,
                minDragForVelocityPx = minDragPx,
                allowDown = false
            )
        )

        // Downward drag ignored by artwork detector (delegated to FullScreenPlayerScreen collapse)
        assertEquals(
            SwipeDirection.NONE,
            GesturePhysics.evaluateSwipeDirection(
                totalDx = 8f,
                totalDy = 240f,
                vx = 0f,
                vy = 900f,
                distanceThresholdPx = distPx,
                velocityThresholdPxPerSec = velPx,
                minDragForVelocityPx = minDragPx,
                allowDown = false
            )
        )
    }

    @Test
    fun elasticDragOffset_tracksOneToOneInitiallyAndAsymptoticallyCapsOverflow() {
        val freeTravel = 50f
        val maxOverflow = 80f

        // Inside free travel: strict 1:1 tracking with sign symmetry
        assertEquals(25f, GesturePhysics.computeElasticDragOffset(25f, freeTravel, maxOverflow), 0.001f)
        assertEquals(-50f, GesturePhysics.computeElasticDragOffset(-50f, freeTravel, maxOverflow), 0.001f)

        // Smooth progression beyond free travel, strictly monotonic and bounded below freeTravel + maxOverflow
        val at100 = GesturePhysics.computeElasticDragOffset(100f, freeTravel, maxOverflow, tightness = 1.0f)
        val at300 = GesturePhysics.computeElasticDragOffset(300f, freeTravel, maxOverflow, tightness = 1.0f)
        val at5000 = GesturePhysics.computeElasticDragOffset(5000f, freeTravel, maxOverflow, tightness = 1.0f)

        assertTrue(at100 > 50f && at100 < at300)
        assertTrue(at300 < at5000)
        assertTrue(at5000 < freeTravel + maxOverflow)
        assertEquals(-at300, GesturePhysics.computeElasticDragOffset(-300f, freeTravel, maxOverflow, tightness = 1.0f), 0.001f)
    }

    @Test
    fun releaseVelocityClamp_capsHardwareSpikesWhilePreservingFlicks() {
        assertEquals(1800f, GesturePhysics.clampReleaseVelocity(1800f, 4200f), 0.001f)
        assertEquals(-2100f, GesturePhysics.clampReleaseVelocity(-2100f, 4200f), 0.001f)
        assertEquals(4200f, GesturePhysics.clampReleaseVelocity(19500f, 4200f), 0.001f)
        assertEquals(-4200f, GesturePhysics.clampReleaseVelocity(-22000f, 4200f), 0.001f)
    }

    @Test
    fun normalizedProgress_clampsCleanlyAcrossExtents() {
        assertEquals(0f, GesturePhysics.computeNormalizedProgress(0f, 100f), 0.001f)
        assertEquals(0.5f, GesturePhysics.computeNormalizedProgress(-50f, 100f), 0.001f)
        assertEquals(1f, GesturePhysics.computeNormalizedProgress(250f, 100f), 0.001f)
        assertEquals(0f, GesturePhysics.computeNormalizedProgress(40f, 0f), 0.001f)
    }

    @Test
    fun gestureDetentTracker_firesOnceOnThresholdCrossAndUsesHysteresis() {
        val tracker = GestureDetentTracker(engageThresholdPx = 100f, disarmFraction = 0.78f)

        // Approaching threshold does not trigger
        assertFalse(tracker.update(40f))
        assertFalse(tracker.update(99.5f))
        assertFalse(tracker.isEngaged)

        // Crossing 100f triggers once
        assertTrue(tracker.update(101f))
        assertTrue(tracker.isEngaged)

        // Hovering slightly below 100f (above 78f disarm band) does NOT disarm or re-fire
        assertFalse(tracker.update(95f))
        assertTrue(tracker.isEngaged)
        assertFalse(tracker.update(104f))

        // Dropping well below disarm band resets cleanly so subsequent cross fires again
        assertFalse(tracker.update(70f))
        assertFalse(tracker.isEngaged)
        assertTrue(tracker.update(102f))
    }
}
