package com.example.ui

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Locked primary drag axis determined after crossing touch slop.
 */
enum class SwipeAxis {
    NONE,
    HORIZONTAL,
    VERTICAL
}

/**
 * Resolved discrete swipe direction after release / threshold evaluation.
 */
enum class SwipeDirection {
    NONE,
    LEFT,
    RIGHT,
    UP,
    DOWN
}

/**
 * Logical back-navigation priority layers from highest precedence (dialogs/sheets)
 * down to root exit confirmation.
 */
enum class BackOverlayLayer {
    DIALOG_OR_SHEET,
    FULL_PLAYER_LYRICS,
    FULL_PLAYER,
    ARTIST_PROFILE,
    PLAYLIST_REORDER,
    PLAYLIST_DETAIL,
    COMMUNITY_MIX_DETAIL,
    SEARCH,
    SECONDARY_SCREEN,
    HOME_EXIT
}

/**
 * Density-independent thresholds (in dp and dp/sec) calibrated to feel responsive
 * on high-refresh-rate displays without triggering accidental gestures.
 */
data class GestureThresholds(
    val artworkSwipeDistanceDp: Float = 64f,
    val artworkSwipeVelocityDpPerSec: Float = 420f,
    val artworkMinDragForVelocityDp: Float = 24f,
    val lyricsSwipeDistanceDp: Float = 56f,
    val lyricsSwipeVelocityDpPerSec: Float = 400f,
    val playerExpandDistanceDp: Float = 36f,
    val playerExpandVelocityDpPerSec: Float = 380f,
    val playerCollapseMinDistanceDp: Float = 110f,
    val playerCollapseHeightFraction: Float = 0.22f,
    val playerCollapseVelocityDpPerSec: Float = 650f,
    val tabSwipeMaxDistanceDp: Float = 84f,
    val tabSwipeWidthFraction: Float = 0.20f,
    val tabSwipeVelocityDpPerSec: Float = 500f,
    val tabMinDragForVelocityDp: Float = 26f,
    val systemBackEdgeGuardDp: Float = 28f,
    val axisLockRatio: Float = 1.35f
)

/**
 * Pure, testable gesture physics, conflict-prevention, and navigation-resolution utilities.
 */
object GesturePhysics {

    val TOP_LEVEL_TAB_ROUTES: List<String> = listOf(
        "home",
        "songs",
        "albums",
        "artists",
        "playlists"
    )

    val DEFAULT_THRESHOLDS = GestureThresholds()

    /**
     * Returns true when the initial pointer down X coordinate is safely outside the
     * left/right Android system edge-back gesture zones.
     */
    fun isOutsideSystemBackEdge(
        startX: Float,
        containerWidthPx: Float,
        edgeGuardPx: Float
    ): Boolean {
        if (containerWidthPx <= 0f) return false
        val safeGuard = edgeGuardPx.coerceAtLeast(0f)
        if (safeGuard * 2f >= containerWidthPx) return false
        return startX >= safeGuard && startX <= (containerWidthPx - safeGuard)
    }

    /**
     * Determines the dominant drag axis once total travel crosses [touchSlopPx].
     * Uses [biasRatio] hysteresis so diagonal movements stay unlocked until user intent is clear.
     */
    fun detectLockedAxis(
        totalDx: Float,
        totalDy: Float,
        touchSlopPx: Float,
        biasRatio: Float = DEFAULT_THRESHOLDS.axisLockRatio
    ): SwipeAxis {
        val distance = hypot(totalDx.toDouble(), totalDy.toDouble()).toFloat()
        if (distance < touchSlopPx.coerceAtLeast(1f)) return SwipeAxis.NONE

        val absX = abs(totalDx)
        val absY = abs(totalDy)
        return when {
            absX >= absY * biasRatio -> SwipeAxis.HORIZONTAL
            absY >= absX * biasRatio -> SwipeAxis.VERTICAL
            else -> SwipeAxis.NONE
        }
    }

    /**
     * Evaluates whether a signed 1D drag should commit on release.
     *
     * Supports both:
     * - Distance commit (when drag exceeds [distanceThresholdPx] and user has NOT reversed direction strongly)
     * - Velocity commit (intentional quick flick exceeding [velocityThresholdPxPerSec] after minimum travel)
     */
    fun shouldTriggerSignedSwipe(
        offsetPx: Float,
        velocityPxPerSec: Float,
        distanceThresholdPx: Float,
        velocityThresholdPxPerSec: Float,
        minDragForVelocityPx: Float,
        expectPositive: Boolean
    ): Boolean {
        val cancelReverseThreshold = velocityThresholdPxPerSec * 0.35f
        return if (expectPositive) {
            val passedDistance = offsetPx >= distanceThresholdPx && velocityPxPerSec >= -cancelReverseThreshold
            val passedVelocity = offsetPx >= minDragForVelocityPx && velocityPxPerSec >= velocityThresholdPxPerSec
            passedDistance || passedVelocity
        } else {
            val passedDistance = offsetPx <= -distanceThresholdPx && velocityPxPerSec <= cancelReverseThreshold
            val passedVelocity = offsetPx <= -minDragForVelocityPx && velocityPxPerSec <= -velocityThresholdPxPerSec
            passedDistance || passedVelocity
        }
    }

    /**
     * Evaluates 2D release displacement + velocity into a discrete [SwipeDirection].
     */
    fun evaluateSwipeDirection(
        totalDx: Float,
        totalDy: Float,
        vx: Float,
        vy: Float,
        distanceThresholdPx: Float,
        velocityThresholdPxPerSec: Float,
        minDragForVelocityPx: Float,
        allowLeft: Boolean = true,
        allowRight: Boolean = true,
        allowUp: Boolean = true,
        allowDown: Boolean = true,
        biasRatio: Float = DEFAULT_THRESHOLDS.axisLockRatio
    ): SwipeDirection {
        val absX = abs(totalDx)
        val absY = abs(totalDy)

        if (absX > absY * biasRatio) {
            if (totalDx < 0f && allowLeft && shouldTriggerSignedSwipe(
                    offsetPx = totalDx,
                    velocityPxPerSec = vx,
                    distanceThresholdPx = distanceThresholdPx,
                    velocityThresholdPxPerSec = velocityThresholdPxPerSec,
                    minDragForVelocityPx = minDragForVelocityPx,
                    expectPositive = false
                )
            ) {
                return SwipeDirection.LEFT
            }
            if (totalDx > 0f && allowRight && shouldTriggerSignedSwipe(
                    offsetPx = totalDx,
                    velocityPxPerSec = vx,
                    distanceThresholdPx = distanceThresholdPx,
                    velocityThresholdPxPerSec = velocityThresholdPxPerSec,
                    minDragForVelocityPx = minDragForVelocityPx,
                    expectPositive = true
                )
            ) {
                return SwipeDirection.RIGHT
            }
        } else if (absY > absX * biasRatio) {
            if (totalDy < 0f && allowUp && shouldTriggerSignedSwipe(
                    offsetPx = totalDy,
                    velocityPxPerSec = vy,
                    distanceThresholdPx = distanceThresholdPx,
                    velocityThresholdPxPerSec = velocityThresholdPxPerSec,
                    minDragForVelocityPx = minDragForVelocityPx,
                    expectPositive = false
                )
            ) {
                return SwipeDirection.UP
            }
            if (totalDy > 0f && allowDown && shouldTriggerSignedSwipe(
                    offsetPx = totalDy,
                    velocityPxPerSec = vy,
                    distanceThresholdPx = distanceThresholdPx,
                    velocityThresholdPxPerSec = velocityThresholdPxPerSec,
                    minDragForVelocityPx = minDragForVelocityPx,
                    expectPositive = true
                )
            ) {
                return SwipeDirection.DOWN
            }
        }
        return SwipeDirection.NONE
    }

    /**
     * Resolves the dismiss threshold for a full-screen vertical sheet proportionally to container height,
     * clamped by a comfortable dp minimum/maximum so phones and tablets both feel natural.
     */
    fun computePlayerCollapseThresholdPx(
        containerHeightPx: Float,
        minDistancePx: Float,
        heightFraction: Float = DEFAULT_THRESHOLDS.playerCollapseHeightFraction
    ): Float {
        if (containerHeightPx <= 0f) return minDistancePx
        return min(minDistancePx, containerHeightPx * heightFraction).coerceAtLeast(minDistancePx * 0.65f)
    }

    /**
     * Applies smooth rubber-band damping past valid drag extents.
     */
    fun computeRubberBandOffset(
        rawOffsetPx: Float,
        maxExtentPx: Float,
        resistance: Float = 0.35f
    ): Float {
        if (maxExtentPx <= 0f) return 0f
        return if (abs(rawOffsetPx) <= maxExtentPx) {
            rawOffsetPx
        } else {
            val sign = if (rawOffsetPx >= 0f) 1f else -1f
            val overflow = abs(rawOffsetPx) - maxExtentPx
            sign * (maxExtentPx + overflow * resistance.coerceIn(0.05f, 1f)).coerceAtMost(maxExtentPx * 1.35f)
        }
    }

    /**
     * C1-continuous hyperbolic rubber-band curve inspired by iOS elastic scroll physics.
     *
     * Inside [freeTravelPx], displacement tracks 1:1 with the finger. Beyond [freeTravelPx],
     * overflow transitions smoothly with initial unit slope (`f'(0) = 1`) and asymptotically
     * approaches `freeTravelPx + maxOverflowPx` without any hard stop or derivative kink.
     */
    fun computeElasticDragOffset(
        rawOffsetPx: Float,
        freeTravelPx: Float,
        maxOverflowPx: Float,
        tightness: Float = 1.0f
    ): Float {
        val absRaw = abs(rawOffsetPx)
        val safeFree = freeTravelPx.coerceAtLeast(0f)
        if (absRaw <= safeFree) return rawOffsetPx
        if (maxOverflowPx <= 0f) return if (rawOffsetPx >= 0f) safeFree else -safeFree

        val overflow = absRaw - safeFree
        val sign = if (rawOffsetPx >= 0f) 1f else -1f
        val effectiveFactor = tightness.coerceIn(0.2f, 4.0f)
        val dampedOverflow = (overflow * maxOverflowPx) / (maxOverflowPx + overflow * effectiveFactor)
        return sign * (safeFree + dampedOverflow)
    }

    /**
     * Clamps extreme digitizer velocity spikes while preserving real user flick momentum.
     */
    fun clampReleaseVelocity(
        velocityPxPerSec: Float,
        maxAbsVelocityPxPerSec: Float
    ): Float {
        val safeMax = maxAbsVelocityPxPerSec.coerceAtLeast(1f)
        return velocityPxPerSec.coerceIn(-safeMax, safeMax)
    }

    /**
     * Computes a gentle normalized drag progress in `[0f, 1f]` for depth/scale/alpha coupling.
     */
    fun computeNormalizedProgress(
        dragOffsetPx: Float,
        targetExtentPx: Float
    ): Float {
        if (targetExtentPx <= 0f) return 0f
        return (abs(dragOffsetPx) / targetExtentPx).coerceIn(0f, 1f)
    }

    /**
     * Resolves the adjacent top-level destination for horizontal navigation swipes.
     * Swiping LEFT moves forward (+1); swiping RIGHT moves backward (-1).
     * Returns null at tab boundaries or when [currentRoute] is not a top-level tab.
     */
    fun resolveHorizontalTabTarget(
        currentRoute: String,
        direction: SwipeDirection,
        tabs: List<String> = TOP_LEVEL_TAB_ROUTES
    ): String? {
        val idx = tabs.indexOf(currentRoute)
        if (idx < 0) return null
        val nextIdx = when (direction) {
            SwipeDirection.LEFT -> idx + 1
            SwipeDirection.RIGHT -> idx - 1
            else -> return null
        }
        return tabs.getOrNull(nextIdx)
    }

    /**
     * Computes backdrop/container alpha during interactive full-player vertical collapse.
     */
    fun computePlayerCollapseAlpha(dragY: Float, containerHeightPx: Float): Float {
        if (dragY <= 0f || containerHeightPx <= 0f) return 1f
        val fraction = (dragY / containerHeightPx).coerceIn(0f, 1f)
        return (1f - (fraction * 0.22f)).coerceIn(0.78f, 1f)
    }

    /**
     * Deterministic overlay back-navigation priority resolver.
     */
    fun resolveBackAction(
        hasModalDialogOrSheet: Boolean = false,
        isPlayerExpanded: Boolean = false,
        isLyricsOpen: Boolean = false,
        hasOnlineArtistOverlay: Boolean = false,
        isPlaylistReorderMode: Boolean = false,
        isPlaylistDetailOpen: Boolean = false,
        isCommunityMixDetailOpen: Boolean = false,
        isSearchOpen: Boolean = false,
        currentRoute: String = NavigationBackStack.ROOT_ROUTE
    ): BackOverlayLayer = when {
        hasModalDialogOrSheet -> BackOverlayLayer.DIALOG_OR_SHEET
        isPlayerExpanded && isLyricsOpen -> BackOverlayLayer.FULL_PLAYER_LYRICS
        isPlayerExpanded -> BackOverlayLayer.FULL_PLAYER
        hasOnlineArtistOverlay -> BackOverlayLayer.ARTIST_PROFILE
        isPlaylistReorderMode -> BackOverlayLayer.PLAYLIST_REORDER
        isPlaylistDetailOpen -> BackOverlayLayer.PLAYLIST_DETAIL
        isCommunityMixDetailOpen -> BackOverlayLayer.COMMUNITY_MIX_DETAIL
        isSearchOpen -> BackOverlayLayer.SEARCH
        currentRoute != NavigationBackStack.ROOT_ROUTE -> BackOverlayLayer.SECONDARY_SCREEN
        else -> BackOverlayLayer.HOME_EXIT
    }
}

/**
 * Tracks whether a continuous drag has crossed its commit detent, using a hysteresis
 * disarm ratio so hovering near the threshold never causes repeated haptic ticks.
 */
class GestureDetentTracker(
    private val engageThresholdPx: Float,
    private val disarmFraction: Float = 0.78f
) {
    var isEngaged: Boolean = false
        private set

    fun update(absDisplacementPx: Float): Boolean {
        val engage = engageThresholdPx.coerceAtLeast(1f)
        val disarm = engage * disarmFraction.coerceIn(0.4f, 0.95f)
        return if (!isEngaged && absDisplacementPx >= engage) {
            isEngaged = true
            true
        } else {
            if (isEngaged && absDisplacementPx < disarm) {
                isEngaged = false
            }
            false
        }
    }

    fun reset() {
        isEngaged = false
    }
}

/**
 * Cooldown guard preventing rapid/bounced swipes from firing duplicate track changes.
 */
class SwipeCooldownGuard(
    private val cooldownMs: Long = 220L,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private var lastTriggerAtMs: Long = Long.MIN_VALUE

    fun tryConsume(): Boolean {
        val now = nowMs()
        if (lastTriggerAtMs != Long.MIN_VALUE && (now - lastTriggerAtMs) in 0L until cooldownMs) {
            return false
        }
        lastTriggerAtMs = now
        return true
    }

    fun reset() {
        lastTriggerAtMs = Long.MIN_VALUE
    }
}
