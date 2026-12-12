package com.example.ui

import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LyricsRevealEffectTest {

    @Test
    fun computeRevealProgress_mapsTimestampSmoothlyWithinLineBounds() {
        assertEquals(0f, LyricRevealMath.computeRevealProgress(500L, 1000L, 5000L), 0.0001f)
        assertEquals(0f, LyricRevealMath.computeRevealProgress(1000L, 1000L, 5000L), 0.0001f)
        assertEquals(0.25f, LyricRevealMath.computeRevealProgress(2000L, 1000L, 5000L), 0.0001f)
        assertEquals(0.50f, LyricRevealMath.computeRevealProgress(3000L, 1000L, 5000L), 0.0001f)
        assertEquals(1.0f, LyricRevealMath.computeRevealProgress(5000L, 1000L, 5000L), 0.0001f)
        assertEquals(1.0f, LyricRevealMath.computeRevealProgress(7000L, 1000L, 5000L), 0.0001f)
    }

    @Test
    fun computeInterpolatedTimestampMs_respectsPlayStateSpeedAndLookaheadCap() {
        // Paused: stays locked at anchor timestamp
        assertEquals(
            12000L,
            LyricRevealMath.computeInterpolatedTimestampMs(
                anchorTimestampMs = 12000L,
                elapsedSinceAnchorNanos = 32_000_000L,
                isPlaying = false,
                playbackSpeed = 1.0f
            )
        )

        // Playing at 1.0x: 32ms later -> 12032ms
        assertEquals(
            12032L,
            LyricRevealMath.computeInterpolatedTimestampMs(
                anchorTimestampMs = 12000L,
                elapsedSinceAnchorNanos = 32_000_000L,
                isPlaying = true,
                playbackSpeed = 1.0f
            )
        )

        // Playing at 1.5x: 20ms later -> +30ms
        assertEquals(
            12030L,
            LyricRevealMath.computeInterpolatedTimestampMs(
                anchorTimestampMs = 12000L,
                elapsedSinceAnchorNanos = 20_000_000L,
                isPlaying = true,
                playbackSpeed = 1.5f
            )
        )

        // Buffering stall: clamped cleanly at maxLookaheadMs
        assertEquals(
            12090L,
            LyricRevealMath.computeInterpolatedTimestampMs(
                anchorTimestampMs = 12000L,
                elapsedSinceAnchorNanos = 500_000_000L,
                isPlaying = true,
                playbackSpeed = 1.0f,
                maxLookaheadMs = 90L
            )
        )
    }

    @Test
    fun computeWrappedLineFraction_sweepsAcrossMultiLineTextSequentially() {
        // Two wrapped lines of widths 300px and 100px (total 400px)
        val total = 400f
        // At overallProgress = 0.375f -> 150px revealed -> line 0 is 50%, line 1 is 0%
        assertEquals(0.5f, LyricRevealMath.computeWrappedLineFraction(0f, 300f, total, 0.375f), 0.001f)
        assertEquals(0.0f, LyricRevealMath.computeWrappedLineFraction(300f, 100f, total, 0.375f), 0.001f)

        // At overallProgress = 0.875f -> 350px revealed -> line 0 is 100%, line 1 is 50%
        assertEquals(1.0f, LyricRevealMath.computeWrappedLineFraction(0f, 300f, total, 0.875f), 0.001f)
        assertEquals(0.5f, LyricRevealMath.computeWrappedLineFraction(300f, 100f, total, 0.875f), 0.001f)
    }

    @Test
    fun resolveRevealAccentColor_ensuresHighContrastForDarkArtworkHues() {
        val darkNavy = Color(0xFF0A0E2A)
        val resolved = LyricRevealMath.resolveRevealAccentColor(darkNavy)
        assertTrue("Dark accent color should be lifted toward white for legibility", resolved.luminance() > 0.30f)
    }

    @Test
    fun composeSynchronizedLyricRevealText_rendersAcrossTimestampUpdatesWithoutErrors() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        val progressFlow = MutableStateFlow(1000L)
        val playingFlow = MutableStateFlow(true)
        val speedFlow = MutableStateFlow(1.0f)

        val composeView = ComposeView(activity).apply {
            setContent {
                val syncedTs = rememberSynchronizedLyricTimestampState(
                    progressFlow = progressFlow,
                    isPlayingFlow = playingFlow,
                    playbackSpeedFlow = speedFlow,
                    offsetMs = 0L
                )
                Box(modifier = Modifier.width(240.dp)) {
                    SynchronizedLyricRevealText(
                        text = "Neon lights shimmer across the glass midnight skyline",
                        lineStartMs = 1000L,
                        lineEndMs = 5000L,
                        timestampProvider = { syncedTs.value },
                        artworkColor = Color(0xFFA855F7)
                    )
                }
            }
        }

        activity.setContentView(composeView)
        val wSpec = View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)

        // Draw at start, mid-line sweep, and end of line + paused
        val checkpoints = listOf(1000L, 2600L, 5000L)
        for (ts in checkpoints) {
            progressFlow.value = ts
            composeView.measure(wSpec, hSpec)
            composeView.layout(0, 0, 720, 400)
            composeView.draw(Canvas())
        }
        playingFlow.value = false
        composeView.draw(Canvas())
    }
}
