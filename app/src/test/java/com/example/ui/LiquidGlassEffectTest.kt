package com.example.ui

import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiquidGlassEffectTest {

    @Test
    fun floatingGlass_withBackdropRefraction_keepsHighClarityAndCrispDiffusion() {
        val config = resolveLiquidGlassConfig(
            level = GlassLevel.FLOATING,
            alpha = 0.98f,
            tintColor = Color(0xFF140A1E),
            isNestedGlass = false,
            hasBackdropRefraction = true
        )

        assertTrue(
            "Floating glass with backdrop refraction should stay highly transparent (~<= 0.24f) so refracted content shows clearly",
            config.baseTintColor.alpha <= 0.25f
        )
        assertEquals(0.dp, config.blurRadiusDp)
        assertTrue(
            "Floating glass should apply strong optical coordinate displacement instead of blur",
            config.refractionStrengthDp >= 22.dp
        )
        assertTrue(config.dispersion >= 0.24f && config.specularIntensity >= 0.45f)
    }

    @Test
    fun floatingGlass_withoutBackdropRefraction_preservesReadableOpaqueFallback() {
        val config = resolveLiquidGlassConfig(
            level = GlassLevel.FLOATING,
            alpha = 0.20f,
            tintColor = Color(0xFF140A1E),
            isNestedGlass = false,
            hasBackdropRefraction = false
        )

        assertTrue(
            "Floating fallback without real backdrop refraction must remain readable (~>= 0.68f)",
            config.fallbackTintColor.alpha >= 0.67f
        )
        assertTrue(config.baseTintColor.alpha >= 0.55f)
    }

    @Test
    fun nestedGlass_suppressesHeavyElevationShadowsToAvoidGlassStacking() {
        val standalone = resolveLiquidGlassConfig(
            level = GlassLevel.SECONDARY,
            alpha = 0.14f,
            tintColor = Color(0xFFC084FC),
            isNestedGlass = false,
            hasBackdropRefraction = false
        )
        val nested = resolveLiquidGlassConfig(
            level = GlassLevel.SECONDARY,
            alpha = 0.14f,
            tintColor = Color(0xFFC084FC),
            isNestedGlass = true,
            hasBackdropRefraction = false
        )

        assertTrue(standalone.shadowElevation > 0.dp)
        assertEquals(0.dp, nested.shadowElevation)
        assertTrue(nested.topHighlightAlpha >= standalone.topHighlightAlpha)
    }

    @Test
    fun primaryGlass_scalesOpticalParametersBetweenSecondaryAndFloating() {
        val primary = resolveLiquidGlassConfig(
            level = GlassLevel.PRIMARY,
            alpha = 0.12f,
            tintColor = Color.White,
            isNestedGlass = false,
            hasBackdropRefraction = true
        )
        val floating = resolveLiquidGlassConfig(
            level = GlassLevel.FLOATING,
            alpha = 0.18f,
            tintColor = Color.White,
            isNestedGlass = false,
            hasBackdropRefraction = true
        )

        assertTrue(primary.refractionStrengthDp < floating.refractionStrengthDp)
        assertTrue(primary.baseTintColor.alpha in 0.06f..0.23f)
    }

    @Test
    fun composeBackdropPipeline_registersFloatingConsumersAndCapturesDetailedBackground() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        lateinit var capturedBackdrop: LiquidGlassBackdropState
        val extraConsumerCalls = AtomicInteger(0)

        val composeView = ComposeView(activity).apply {
            setContent {
                val backdrop = rememberLiquidGlassBackdropState()
                capturedBackdrop = backdrop

                Box(modifier = Modifier.fillMaxSize()) {
                    // Detailed colorful background (stripes/artwork colors)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .liquidGlassBackdropSource(backdrop)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF7C3AED), Color(0xFF06B6D4), Color(0xFFEC4899))
                                )
                            )
                    ) {
                        Text("Background Track Row 1", color = Color.White)
                        Text("Background Track Row 2", color = Color.Yellow)
                    }

                    // Floating glass MiniPlayer & NavBar consumers
                    CompositionLocalProvider(LocalContentGlassBackdrop provides backdrop) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(68.dp)
                                    .liquidGlass(
                                        cornerRadius = 26.dp,
                                        alpha = 0.18f,
                                        level = GlassLevel.FLOATING,
                                        tintColor = Color(0xFF140A1E)
                                    )
                            ) {
                                Text("Mini Player Crisp Title", color = Color.White)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(76.dp)
                                    .liquidGlass(
                                        cornerRadius = 38.dp,
                                        alpha = 0.16f,
                                        level = GlassLevel.FLOATING,
                                        tintColor = Color(0xFF110A1C)
                                    )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .liquidGlassCapsuleLens(cornerRadius = 28.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        activity.setContentView(composeView)
        val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY)
        composeView.measure(widthSpec, heightSpec)
        composeView.layout(0, 0, 1080, 2200)
        composeView.draw(Canvas())

        assertTrue("Floating MiniPlayer and NavBar should register as backdrop consumers", capturedBackdrop.hasConsumers())
        assertTrue("Backdrop RenderNode capture should be initialized on API 29+", capturedBackdrop.renderNodeCapture != null)
        assertTrue("Backdrop source must capture non-zero dimensions", capturedBackdrop.contentSize.width == 1080 && capturedBackdrop.contentSize.height == 2200)
        assertFalse("Recording flag must cleanly reset after draw", capturedBackdrop.isRecording)

        val callback: () -> Unit = { extraConsumerCalls.incrementAndGet() }
        capturedBackdrop.registerConsumer(callback)
        composeView.viewTreeObserver.dispatchOnPreDraw()
        composeView.draw(Canvas())
        capturedBackdrop.unregisterConsumer(callback)
        assertTrue("OnPreDraw + redrawing backdrop must notify consumers", extraConsumerCalls.get() > 0)
    }

    @Test
    fun renderNodeBackdropCapture_recordsUnderlyingContentDisplayList() {
        val capture = BackdropRenderNodeCapture("TestBackdrop")
        assertFalse(capture.hasDisplayList())

        val recordingCanvas = capture.beginRecording(400, 200)
        recordingCanvas.drawColor(android.graphics.Color.MAGENTA)
        capture.endRecording()

        assertTrue("RenderNode should hold a valid recorded display list after endRecording", capture.hasDisplayList())
    }
}
