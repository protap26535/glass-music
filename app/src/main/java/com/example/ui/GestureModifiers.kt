package com.example.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationEndReason
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

/**
 * Calibrated spring parameters inspired by iOS / Apple Music motion physics.
 * Provides velocity-preserving, critically-tuned settling curves across all display refresh rates.
 */
object GestureSprings {
    val PlayerSheetExpand: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.88f,
        stiffness = 390f
    )

    val PlayerSheetInteractiveDismiss: SpringSpec<Float> = spring(
        dampingRatio = 0.96f,
        stiffness = 460f
    )

    val PlayerSheetCancel: SpringSpec<Float> = spring(
        dampingRatio = 0.86f,
        stiffness = 360f
    )

    val MiniPlayerSnapBack: SpringSpec<Float> = spring(
        dampingRatio = 0.84f,
        stiffness = 420f
    )

    val ArtworkReturn: SpringSpec<Float> = spring(
        dampingRatio = 0.85f,
        stiffness = 380f
    )

    val ArtworkContentSlide: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.90f,
        stiffness = 410f
    )

    val ArtworkContentFade: SpringSpec<Float> = spring(
        dampingRatio = 0.92f,
        stiffness = 410f
    )

    val ArtworkContentScale: SpringSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 410f
    )

    val TabNavigationSlide: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.90f,
        stiffness = 420f
    )

    val TabNavigationScale: SpringSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 420f
    )

    val TabPreviewSnapBack: SpringSpec<Float> = spring(
        dampingRatio = 0.86f,
        stiffness = 400f
    )

    val NavPillGlide: SpringSpec<Dp> = spring(
        dampingRatio = 0.84f,
        stiffness = 460f
    )

    val PredictiveBackRecover: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 420f
    )

    val TactilePressIn: SpringSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 900f
    )

    val TactilePressOut: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 520f
    )
}

/**
 * Refined haptic feedback helpers that respect user system vibration settings.
 */
object GestureHaptics {
    fun performThresholdDetent(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(code)
    }

    fun performConfirm(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(code)
    }
}

/**
 * Zero-allocation, interruptible 1D drag & spring channel.
 *
 * Reads inside `graphicsLayer { ... }` update cleanly at display refresh rate (60/90/120/144Hz)
 * with zero per-frame coroutine allocations during active drags and full velocity carry-over on release.
 */
@Stable
class FluidDragChannel(initialValue: Float = 0f) {
    private val animatable = Animatable(initialValue)
    private val liveOffset = mutableFloatStateOf(initialValue)
    private val isDragging = mutableStateOf(false)
    private var settleJob: Job? = null

    val value: Float
        get() = if (isDragging.value) liveOffset.floatValue else animatable.value

    fun beginDrag(): Float {
        val current = value
        settleJob?.cancel()
        settleJob = null
        liveOffset.floatValue = current
        isDragging.value = true
        return current
    }

    fun updateDrag(offsetPx: Float) {
        if (!isDragging.value) {
            isDragging.value = true
        }
        liveOffset.floatValue = offsetPx
    }

    fun settleTo(
        scope: CoroutineScope,
        targetPx: Float,
        velocityPxPerSec: Float = 0f,
        animationSpec: AnimationSpec<Float>,
        onFinished: (() -> Unit)? = null
    ) {
        val startOffset = value
        settleJob?.cancel()
        liveOffset.floatValue = startOffset
        isDragging.value = true
        settleJob = scope.launch {
            animatable.snapTo(startOffset)
            isDragging.value = false
            val result = animatable.animateTo(
                targetValue = targetPx,
                initialVelocity = velocityPxPerSec,
                animationSpec = animationSpec
            )
            if (result.endReason == AnimationEndReason.Finished) {
                onFinished?.invoke()
            }
        }
    }

    fun snapImmediate(scope: CoroutineScope, targetPx: Float = 0f) {
        settleJob?.cancel()
        liveOffset.floatValue = targetPx
        isDragging.value = true
        settleJob = scope.launch {
            animatable.snapTo(targetPx)
            isDragging.value = false
        }
    }
}

/**
 * Attaches an axis-locked vertical swipe-up gesture on a stationary outer container
 * to expand [MiniPlayer], driving [dragChannel] inside an inner `graphicsLayer`
 * without interfering with horizontal button taps or inner controls.
 */
fun Modifier.miniPlayerSwipeToExpand(
    dragChannel: FluidDragChannel,
    onExpand: () -> Unit
): Modifier = composed {
    val density = LocalDensity.current
    val view = LocalView.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val scope = rememberCoroutineScope()
    val latestOnExpand by rememberUpdatedState(onExpand)

    val thresholds = GesturePhysics.DEFAULT_THRESHOLDS
    val expandDistancePx = with(density) { thresholds.playerExpandDistanceDp.dp.toPx() }
    val expandVelocityPx = with(density) { thresholds.playerExpandVelocityDpPerSec.dp.toPx() }
    val minDragForVelocityPx = with(density) { 14.dp.toPx() }
    val maxPullUpPx = with(density) { 44.dp.toPx() }
    val freePullUpPx = with(density) { 26.dp.toPx() }
    val maxVelocityPx = with(density) { 3600.dp.toPx() }

    pointerInput(touchSlop) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val pointerId = down.id
            val velocityTracker = VelocityTracker()
            velocityTracker.addPosition(down.uptimeMillis, down.position)
            val detentTracker = GestureDetentTracker(engageThresholdPx = expandDistancePx)

            var totalDx = 0f
            var totalDy = 0f
            var rawOffsetY = 0f
            var baseOffsetY = 0f
            var lockedAxis = SwipeAxis.NONE
            var cancelled = false

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull()
                if (change == null) {
                    cancelled = true
                    break
                }
                if (!change.pressed) {
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    break
                }

                val delta = change.positionChange()
                totalDx += delta.x
                totalDy += delta.y

                if (lockedAxis == SwipeAxis.NONE) {
                    if (change.isConsumed) {
                        cancelled = true
                        break
                    }
                    val detected = GesturePhysics.detectLockedAxis(
                        totalDx = totalDx,
                        totalDy = totalDy,
                        touchSlopPx = touchSlop,
                        biasRatio = thresholds.axisLockRatio
                    )
                    if (detected == SwipeAxis.HORIZONTAL || (detected == SwipeAxis.VERTICAL && totalDy > 0f)) {
                        cancelled = true
                        break
                    } else if (detected == SwipeAxis.VERTICAL && totalDy < 0f) {
                        lockedAxis = SwipeAxis.VERTICAL
                        baseOffsetY = dragChannel.beginDrag().coerceAtMost(0f)
                        rawOffsetY = totalDy
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val visualY = computeMiniElasticPull(baseOffsetY + rawOffsetY, freePullUpPx, maxPullUpPx - freePullUpPx)
                        dragChannel.updateDrag(visualY)
                        if (detentTracker.update(abs(rawOffsetY))) {
                            GestureHaptics.performThresholdDetent(view)
                        }
                    }
                } else {
                    change.consume()
                    rawOffsetY += delta.y
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    val visualY = computeMiniElasticPull(baseOffsetY + rawOffsetY, freePullUpPx, maxPullUpPx - freePullUpPx)
                    dragChannel.updateDrag(visualY)
                    if (detentTracker.update(abs(rawOffsetY))) {
                        GestureHaptics.performThresholdDetent(view)
                    }
                }
            }

            if (lockedAxis == SwipeAxis.VERTICAL && !cancelled) {
                val vy = GesturePhysics.clampReleaseVelocity(velocityTracker.calculateVelocity().y, maxVelocityPx)
                val shouldExpand = GesturePhysics.shouldTriggerSignedSwipe(
                    offsetPx = rawOffsetY,
                    velocityPxPerSec = vy,
                    distanceThresholdPx = expandDistancePx,
                    velocityThresholdPxPerSec = expandVelocityPx,
                    minDragForVelocityPx = minDragForVelocityPx,
                    expectPositive = false
                )
                if (shouldExpand) {
                    if (!detentTracker.isEngaged) {
                        GestureHaptics.performConfirm(view)
                    }
                    dragChannel.snapImmediate(scope, 0f)
                    latestOnExpand()
                } else {
                    dragChannel.settleTo(
                        scope = scope,
                        targetPx = 0f,
                        velocityPxPerSec = vy * 0.45f,
                        animationSpec = GestureSprings.MiniPlayerSnapBack
                    )
                }
            } else if (dragChannel.value != 0f) {
                dragChannel.settleTo(
                    scope = scope,
                    targetPx = 0f,
                    animationSpec = GestureSprings.MiniPlayerSnapBack
                )
            }
        }
    }
}

/**
 * Interactive downward drag-to-collapse gesture for a stationary outer player wrapper box.
 * Carries release velocity seamlessly all the way off-screen when dismissing, or springs back smoothly on cancel.
 * Interruptible mid-flight if the user grabs the sheet while it is sliding back or settling.
 */
fun Modifier.playerVerticalDismissGesture(
    enabled: Boolean,
    dragChannel: FluidDragChannel,
    containerHeightPx: () -> Float,
    onInteractiveDismissComplete: () -> Unit
): Modifier = composed {
    val density = LocalDensity.current
    val view = LocalView.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val scope = rememberCoroutineScope()
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnComplete by rememberUpdatedState(onInteractiveDismissComplete)

    val thresholds = GesturePhysics.DEFAULT_THRESHOLDS
    val minDismissDistancePx = with(density) { thresholds.playerCollapseMinDistanceDp.dp.toPx() }
    val dismissVelocityPx = with(density) { thresholds.playerCollapseVelocityDpPerSec.dp.toPx() }
    val minDragForVelocityPx = with(density) { 28.dp.toPx() }
    val edgeGuardPx = with(density) { thresholds.systemBackEdgeGuardDp.dp.toPx() }
    val maxVelocityPx = with(density) { 4600.dp.toPx() }
    val minLaunchVelocityPx = with(density) { 1150.dp.toPx() }
    val fallbackHeightPx = with(density) { 780.dp.toPx() }

    pointerInput(touchSlop) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!latestEnabled) return@awaitEachGesture

            val widthPx = size.width.toFloat()
            if (!GesturePhysics.isOutsideSystemBackEdge(down.position.x, widthPx, edgeGuardPx)) {
                return@awaitEachGesture
            }

            val pointerId = down.id
            val velocityTracker = VelocityTracker()
            velocityTracker.addPosition(down.uptimeMillis, down.position)

            val heightPx = containerHeightPx().let { if (it > 0f) it else fallbackHeightPx }
            val thresholdPx = GesturePhysics.computePlayerCollapseThresholdPx(
                containerHeightPx = heightPx,
                minDistancePx = minDismissDistancePx,
                heightFraction = thresholds.playerCollapseHeightFraction
            )
            val detentTracker = GestureDetentTracker(engageThresholdPx = thresholdPx)

            var totalDx = 0f
            var totalDy = 0f
            var currentGestureDy = 0f
            var baseOffsetY = 0f
            var lockedAxis = SwipeAxis.NONE
            var cancelled = false

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull()
                if (change == null) {
                    cancelled = true
                    break
                }
                if (!change.pressed) {
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    break
                }

                val delta = change.positionChange()
                totalDx += delta.x
                totalDy += delta.y

                if (lockedAxis == SwipeAxis.NONE) {
                    if (change.isConsumed) {
                        cancelled = true
                        break
                    }
                    val detected = GesturePhysics.detectLockedAxis(
                        totalDx = totalDx,
                        totalDy = totalDy,
                        touchSlopPx = touchSlop,
                        biasRatio = thresholds.axisLockRatio
                    )
                    if (detected == SwipeAxis.HORIZONTAL || (detected == SwipeAxis.VERTICAL && totalDy < 0f && dragChannel.value <= 0f)) {
                        cancelled = true
                        break
                    } else if (detected == SwipeAxis.VERTICAL) {
                        lockedAxis = SwipeAxis.VERTICAL
                        baseOffsetY = dragChannel.beginDrag().coerceAtLeast(0f)
                        currentGestureDy = totalDy
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val clamped = (baseOffsetY + currentGestureDy).coerceAtLeast(0f)
                        dragChannel.updateDrag(clamped)
                        if (detentTracker.update(clamped)) {
                            GestureHaptics.performThresholdDetent(view)
                        }
                    }
                } else {
                    change.consume()
                    currentGestureDy += delta.y
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    val clamped = (baseOffsetY + currentGestureDy).coerceAtLeast(0f)
                    dragChannel.updateDrag(clamped)
                    if (detentTracker.update(clamped)) {
                        GestureHaptics.performThresholdDetent(view)
                    }
                }
            }

            if (lockedAxis == SwipeAxis.VERTICAL && !cancelled) {
                val vy = GesturePhysics.clampReleaseVelocity(velocityTracker.calculateVelocity().y, maxVelocityPx)
                val visualY = (baseOffsetY + currentGestureDy).coerceAtLeast(0f)
                val shouldCollapse = GesturePhysics.shouldTriggerSignedSwipe(
                    offsetPx = visualY,
                    velocityPxPerSec = vy,
                    distanceThresholdPx = thresholdPx,
                    velocityThresholdPxPerSec = dismissVelocityPx,
                    minDragForVelocityPx = minDragForVelocityPx,
                    expectPositive = true
                )
                if (shouldCollapse) {
                    if (!detentTracker.isEngaged) {
                        GestureHaptics.performConfirm(view)
                    }
                    val targetBottomPx = containerHeightPx().let { if (it > 0f) it else fallbackHeightPx }
                    val launchVy = vy.coerceAtLeast(minLaunchVelocityPx)
                    dragChannel.settleTo(
                        scope = scope,
                        targetPx = targetBottomPx,
                        velocityPxPerSec = launchVy,
                        animationSpec = GestureSprings.PlayerSheetInteractiveDismiss,
                        onFinished = { latestOnComplete() }
                    )
                } else {
                    dragChannel.settleTo(
                        scope = scope,
                        targetPx = 0f,
                        velocityPxPerSec = vy,
                        animationSpec = GestureSprings.PlayerSheetCancel
                    )
                }
            } else if (dragChannel.value != 0f) {
                dragChannel.settleTo(
                    scope = scope,
                    targetPx = 0f,
                    animationSpec = GestureSprings.PlayerSheetCancel
                )
            }
        }
    }
}

/**
 * Horizontal navigation swipe across top-level tabs (`home`, `songs`, `albums`, `artists`, `playlists`).
 * Uses [FluidDragChannel] for zero-recomposition frame tracking, C1-continuous elastic rubber-banding
 * past boundaries, threshold detent ticks, and velocity-injected spring snap-back.
 */
fun Modifier.horizontalTabSwipeNavigation(
    enabled: Boolean,
    currentRoute: String,
    dragChannel: FluidDragChannel,
    onNavigateToRoute: (String) -> Unit
): Modifier = composed {
    val density = LocalDensity.current
    val view = LocalView.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val scope = rememberCoroutineScope()
    val cooldownGuard = remember { SwipeCooldownGuard(cooldownMs = 200L) }

    val latestEnabled by rememberUpdatedState(enabled)
    val latestRoute by rememberUpdatedState(currentRoute)
    val latestOnNavigate by rememberUpdatedState(onNavigateToRoute)

    val thresholds = GesturePhysics.DEFAULT_THRESHOLDS
    val maxDistanceDpPx = with(density) { thresholds.tabSwipeMaxDistanceDp.dp.toPx() }
    val velocityThresholdPx = with(density) { thresholds.tabSwipeVelocityDpPerSec.dp.toPx() }
    val minDragForVelocityPx = with(density) { thresholds.tabMinDragForVelocityDp.dp.toPx() }
    val edgeGuardPx = with(density) { thresholds.systemBackEdgeGuardDp.dp.toPx() }
    val maxVisualSlidePx = with(density) { 64.dp.toPx() }
    val maxVelocityPx = with(density) { 4200.dp.toPx() }

    pointerInput(touchSlop) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!latestEnabled) return@awaitEachGesture

            val widthPx = size.width.toFloat()
            if (!GesturePhysics.isOutsideSystemBackEdge(down.position.x, widthPx, edgeGuardPx)) {
                return@awaitEachGesture
            }

            val distanceThresholdPx = min(
                maxDistanceDpPx,
                (widthPx * thresholds.tabSwipeWidthFraction).coerceAtLeast(minDragForVelocityPx * 2f)
            )
            val detentTracker = GestureDetentTracker(engageThresholdPx = distanceThresholdPx)

            val pointerId = down.id
            val velocityTracker = VelocityTracker()
            velocityTracker.addPosition(down.uptimeMillis, down.position)

            var totalDx = 0f
            var totalDy = 0f
            var rawDragX = 0f
            var baseOffsetX = 0f
            var lockedAxis = SwipeAxis.NONE
            var cancelled = false

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull()
                if (change == null) {
                    cancelled = true
                    break
                }
                if (!change.pressed) {
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    break
                }

                val delta = change.positionChange()
                totalDx += delta.x
                totalDy += delta.y

                if (lockedAxis == SwipeAxis.NONE) {
                    if (change.isConsumed) {
                        cancelled = true
                        break
                    }
                    val detected = GesturePhysics.detectLockedAxis(
                        totalDx = totalDx,
                        totalDy = totalDy,
                        touchSlopPx = touchSlop,
                        biasRatio = thresholds.axisLockRatio
                    )
                    if (detected == SwipeAxis.VERTICAL) {
                        cancelled = true
                        break
                    } else if (detected == SwipeAxis.HORIZONTAL) {
                        lockedAxis = SwipeAxis.HORIZONTAL
                        baseOffsetX = dragChannel.beginDrag()
                        rawDragX = totalDx
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val visual = computeTabPreviewOffset(latestRoute, baseOffsetX + rawDragX, maxVisualSlidePx)
                        dragChannel.updateDrag(visual)
                        val peekDirection = if (rawDragX < 0f) SwipeDirection.LEFT else SwipeDirection.RIGHT
                        if (GesturePhysics.resolveHorizontalTabTarget(latestRoute, peekDirection) != null) {
                            if (detentTracker.update(abs(rawDragX))) {
                                GestureHaptics.performThresholdDetent(view)
                            }
                        }
                    }
                } else {
                    change.consume()
                    rawDragX += delta.x
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    val visual = computeTabPreviewOffset(latestRoute, baseOffsetX + rawDragX, maxVisualSlidePx)
                    dragChannel.updateDrag(visual)
                    val peekDirection = if (rawDragX < 0f) SwipeDirection.LEFT else SwipeDirection.RIGHT
                    if (GesturePhysics.resolveHorizontalTabTarget(latestRoute, peekDirection) != null) {
                        if (detentTracker.update(abs(rawDragX))) {
                            GestureHaptics.performThresholdDetent(view)
                        }
                    }
                }
            }

            if (lockedAxis == SwipeAxis.HORIZONTAL && !cancelled) {
                val vx = GesturePhysics.clampReleaseVelocity(velocityTracker.calculateVelocity().x, maxVelocityPx)
                val direction = GesturePhysics.evaluateSwipeDirection(
                    totalDx = rawDragX,
                    totalDy = 0f,
                    vx = vx,
                    vy = 0f,
                    distanceThresholdPx = distanceThresholdPx,
                    velocityThresholdPxPerSec = velocityThresholdPx,
                    minDragForVelocityPx = minDragForVelocityPx,
                    allowLeft = true,
                    allowRight = true,
                    allowUp = false,
                    allowDown = false,
                    biasRatio = 1.0f
                )
                val targetRoute = GesturePhysics.resolveHorizontalTabTarget(latestRoute, direction)
                if (targetRoute != null && cooldownGuard.tryConsume()) {
                    if (!detentTracker.isEngaged) {
                        GestureHaptics.performConfirm(view)
                    }
                    dragChannel.snapImmediate(scope, 0f)
                    latestOnNavigate(targetRoute)
                } else {
                    dragChannel.settleTo(
                        scope = scope,
                        targetPx = 0f,
                        velocityPxPerSec = vx * 0.35f,
                        animationSpec = GestureSprings.TabPreviewSnapBack
                    )
                }
            } else if (dragChannel.value != 0f) {
                dragChannel.settleTo(
                    scope = scope,
                    targetPx = 0f,
                    animationSpec = GestureSprings.TabPreviewSnapBack
                )
            }
        }
    }
}

private fun computeMiniElasticPull(
    rawDragY: Float,
    freeTravelPx: Float,
    maxOverflowPx: Float
): Float {
    val clamped = rawDragY.coerceAtMost(0f)
    return GesturePhysics.computeElasticDragOffset(
        rawOffsetPx = clamped,
        freeTravelPx = freeTravelPx,
        maxOverflowPx = maxOverflowPx,
        tightness = 1.15f
    )
}

private fun computeTabPreviewOffset(
    currentRoute: String,
    rawDragX: Float,
    maxVisualSlidePx: Float
): Float {
    val direction = if (rawDragX < 0f) SwipeDirection.LEFT else SwipeDirection.RIGHT
    val hasTarget = GesturePhysics.resolveHorizontalTabTarget(currentRoute, direction) != null
    return if (hasTarget) {
        GesturePhysics.computeElasticDragOffset(
            rawOffsetPx = rawDragX * 0.34f,
            freeTravelPx = maxVisualSlidePx * 0.60f,
            maxOverflowPx = maxVisualSlidePx * 0.45f,
            tightness = 1.0f
        )
    } else {
        GesturePhysics.computeElasticDragOffset(
            rawOffsetPx = rawDragX * 0.18f,
            freeTravelPx = 0f,
            maxOverflowPx = maxVisualSlidePx * 0.36f,
            tightness = 1.6f
        )
    }
}
