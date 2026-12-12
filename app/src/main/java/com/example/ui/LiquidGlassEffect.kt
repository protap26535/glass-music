package com.example.ui

import android.graphics.RecordingCanvas
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireView
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.abs
import kotlin.math.roundToInt

enum class GlassLevel {
    PRIMARY,    // Large major cards & containers
    SECONDARY,  // Smaller controls, chips, secondary cards
    FLOATING    // Floating dock, mini player, search bars, modals
}

/**
 * Optical configuration resolved for each Liquid Glass level and platform capability.
 */
data class LiquidGlassConfig(
    val baseTintColor: Color,
    val fallbackTintColor: Color,
    val topHighlightAlpha: Float,
    val topBorderAlpha: Float,
    val sideBorderAlpha: Float,
    val bottomBorderAlpha: Float,
    val bottomShadowAlpha: Float,
    val shadowElevation: Dp,
    val ambientGlowAlpha: Float,
    val spotShadowAlpha: Float,
    val blurRadiusDp: Dp,
    val refractionStrengthDp: Dp,
    val rimWidthDp: Dp,
    val dispersion: Float,
    val specularIntensity: Float
)

internal fun resolveLiquidGlassConfig(
    level: GlassLevel,
    alpha: Float,
    tintColor: Color,
    isNestedGlass: Boolean,
    hasBackdropRefraction: Boolean
): LiquidGlassConfig {
    val safeAlpha = alpha.coerceIn(0f, 0.98f)
    // When real optical backdrop refraction is active on API 33+, disable Gaussian blur (0.dp)
    // and keep tint genuinely translucent so underlying album art and song cards undergo
    // pure coordinate-displacement refraction, magnification, and dispersion instead of blur.
    val effectiveAlpha = when {
        hasBackdropRefraction && level == GlassLevel.FLOATING -> safeAlpha.coerceIn(0.08f, 0.24f)
        hasBackdropRefraction && level == GlassLevel.PRIMARY -> safeAlpha.coerceIn(0.06f, 0.22f)
        hasBackdropRefraction && level == GlassLevel.SECONDARY -> safeAlpha.coerceIn(0.06f, 0.24f)
        !hasBackdropRefraction && level == GlassLevel.FLOATING -> safeAlpha.coerceAtLeast(0.56f)
        else -> safeAlpha
    }

    val defaultBase = when (level) {
        GlassLevel.PRIMARY -> Color(0xFF111425)
        GlassLevel.SECONDARY -> Color(0xFF13172B)
        GlassLevel.FLOATING -> Color(0xFF140A1E)
    }
    val resolvedBase = if (tintColor == Color.White) defaultBase else tintColor

    return when (level) {
        GlassLevel.PRIMARY -> LiquidGlassConfig(
            baseTintColor = resolvedBase.copy(alpha = effectiveAlpha),
            fallbackTintColor = resolvedBase.copy(alpha = safeAlpha),
            topHighlightAlpha = if (isNestedGlass) 0.09f else 0.08f,
            topBorderAlpha = if (isNestedGlass) 0.24f else 0.22f,
            sideBorderAlpha = 0.09f,
            bottomBorderAlpha = 0.03f,
            bottomShadowAlpha = 0.04f,
            shadowElevation = if (isNestedGlass) 2.dp else 8.dp,
            ambientGlowAlpha = 0.14f,
            spotShadowAlpha = 0.22f,
            blurRadiusDp = 0.dp,
            refractionStrengthDp = 18.dp,
            rimWidthDp = 22.dp,
            dispersion = 0.20f,
            specularIntensity = 0.38f
        )
        GlassLevel.SECONDARY -> LiquidGlassConfig(
            baseTintColor = resolvedBase.copy(alpha = effectiveAlpha),
            fallbackTintColor = resolvedBase.copy(alpha = safeAlpha),
            topHighlightAlpha = if (isNestedGlass) 0.12f else 0.10f,
            topBorderAlpha = if (isNestedGlass) 0.26f else 0.24f,
            sideBorderAlpha = 0.10f,
            bottomBorderAlpha = 0.03f,
            bottomShadowAlpha = 0.04f,
            shadowElevation = if (isNestedGlass) 0.dp else 5.dp,
            ambientGlowAlpha = 0.16f,
            spotShadowAlpha = 0.26f,
            blurRadiusDp = 0.dp,
            refractionStrengthDp = 15.dp,
            rimWidthDp = 18.dp,
            dispersion = 0.18f,
            specularIntensity = 0.36f
        )
        GlassLevel.FLOATING -> LiquidGlassConfig(
            baseTintColor = resolvedBase.copy(alpha = effectiveAlpha),
            fallbackTintColor = resolvedBase.copy(alpha = safeAlpha.coerceAtLeast(0.68f)),
            topHighlightAlpha = if (isNestedGlass) 0.16f else 0.14f,
            topBorderAlpha = 0.34f,
            sideBorderAlpha = 0.14f,
            bottomBorderAlpha = 0.05f,
            bottomShadowAlpha = 0.06f,
            shadowElevation = if (isNestedGlass) 4.dp else 16.dp,
            ambientGlowAlpha = 0.24f,
            spotShadowAlpha = 0.38f,
            blurRadiusDp = 0.dp,
            refractionStrengthDp = 24.dp,
            rimWidthDp = 26.dp,
            dispersion = 0.28f,
            specularIntensity = 0.50f
        )
    }
}

/**
 * API 29+ hardware [RenderNode] wrapper that captures live underlying UI drawing commands
 * as an offscreen GPU display list / texture source without CPU readbacks.
 */
@RequiresApi(Build.VERSION_CODES.Q)
internal class BackdropRenderNodeCapture(
    name: String = "LiquidGlassBackdrop"
) {
    internal val renderNode: RenderNode = RenderNode(name)
    @Volatile
    private var hasRecordedFrame: Boolean = false

    fun hasDisplayList(): Boolean = hasRecordedFrame && renderNode.hasDisplayList()

    fun beginRecording(widthPx: Int, heightPx: Int): RecordingCanvas {
        renderNode.setPosition(0, 0, widthPx, heightPx)
        renderNode.clipToBounds = true
        return renderNode.beginRecording(widthPx, heightPx)
    }

    fun endRecording() {
        renderNode.endRecording()
        hasRecordedFrame = true
    }

    fun drawInto(canvas: android.graphics.Canvas) {
        if (hasDisplayList()) {
            canvas.drawRenderNode(renderNode)
        }
    }
}

/**
 * Shared backdrop capture host for real-time optical refraction.
 * Consumers register lightweight draw-invalidation callbacks so backdrop updates
 * propagate purely in the Draw phase without triggering recomposition or layout.
 */
@Stable
class LiquidGlassBackdropState(
    val graphicsLayer: GraphicsLayer
) {
    internal val renderNodeCapture: BackdropRenderNodeCapture? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            BackdropRenderNodeCapture("LiquidGlassBackdrop")
        } else {
            null
        }
    internal var hostCoords: LayoutCoordinates? = null
    internal var hostWindowOffset: Offset = Offset.Zero
    internal var contentSize: IntSize = IntSize.Zero
    @Volatile
    internal var isRecording: Boolean = false
    private val consumers = CopyOnWriteArraySet<() -> Unit>()

    internal fun hasConsumers(): Boolean = consumers.isNotEmpty()

    internal fun registerConsumer(onBackdropChanged: () -> Unit) {
        consumers.add(onBackdropChanged)
    }

    internal fun unregisterConsumer(onBackdropChanged: () -> Unit) {
        consumers.remove(onBackdropChanged)
    }

    internal fun notifyConsumers() {
        if (consumers.isEmpty()) return
        for (callback in consumers) {
            callback()
        }
    }
}

@Composable
fun rememberLiquidGlassBackdropState(): LiquidGlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiquidGlassBackdropState(layer) }
}

/**
 * Provides the full scrollable content + ambient backdrop for floating overlays
 * (FloatingNavigationBar, MiniPlayer, PullToRefresh pill, FullScreenPlayer controls).
 */
val LocalContentGlassBackdrop = compositionLocalOf<LiquidGlassBackdropState?> { null }

/**
 * Provides the pure animated ambient glow backdrop for header controls and non-nested primary cards.
 */
val LocalAmbientGlassBackdrop = compositionLocalOf<LiquidGlassBackdropState?> { null }

/**
 * Captures the subtree into [state] during the Draw phase and keeps downstream glass consumers
 * synchronized whenever child layers (LazyColumn, HorizontalPager, AsyncImage, Canvas) redraw.
 */
fun Modifier.liquidGlassBackdropSource(state: LiquidGlassBackdropState): Modifier =
    this
        .onGloballyPositioned { coords ->
            state.hostCoords = coords
            val pos = coords.positionInWindow()
            val sz = coords.size
            if (abs(pos.x - state.hostWindowOffset.x) > 0.5f ||
                abs(pos.y - state.hostWindowOffset.y) > 0.5f ||
                sz != state.contentSize
            ) {
                state.hostWindowOffset = pos
                state.contentSize = sz
            }
        }
        .then(LiquidGlassBackdropRecordElement(state))

private data class LiquidGlassBackdropRecordElement(
    val state: LiquidGlassBackdropState
) : ModifierNodeElement<LiquidGlassBackdropRecordNode>() {
    override fun create(): LiquidGlassBackdropRecordNode = LiquidGlassBackdropRecordNode(state)
    override fun update(node: LiquidGlassBackdropRecordNode) {
        node.state = state
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "liquidGlassBackdropSource"
    }
}

private class LiquidGlassBackdropRecordNode(
    var state: LiquidGlassBackdropState
) : Modifier.Node(), DrawModifierNode {

    private var attachedView: View? = null
    private var snapshotObserverHandle: ObserverHandle? = null
    @Volatile
    private var hasSnapshotMutation: Boolean = true
    private var selfInvalidated: Boolean = false

    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        if (!isAttached || !state.hasConsumers()) {
            return@OnPreDrawListener true
        }
        if (hasSnapshotMutation || !selfInvalidated) {
            hasSnapshotMutation = false
            selfInvalidated = true
            invalidateDraw()
        } else {
            // Extra vsync triggered solely by our own previous invalidateDraw(): stop cleanly when idle.
            selfInvalidated = false
        }
        true
    }

    override fun onAttach() {
        super.onAttach()
        hasSnapshotMutation = true
        selfInvalidated = false
        snapshotObserverHandle = Snapshot.registerApplyObserver { _, _ ->
            hasSnapshotMutation = true
        }
        val view = try {
            requireView()
        } catch (_: Throwable) {
            null
        }
        if (view != null) {
            attachedView = view
            val vto = view.viewTreeObserver
            if (vto.isAlive) {
                vto.addOnPreDrawListener(preDrawListener)
            }
        }
    }

    override fun onDetach() {
        snapshotObserverHandle?.dispose()
        snapshotObserverHandle = null
        val vto = attachedView?.viewTreeObserver
        if (vto != null && vto.isAlive) {
            vto.removeOnPreDrawListener(preDrawListener)
        }
        attachedView = null
        super.onDetach()
    }

    override fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.draw() {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) {
            drawContent()
            return
        }
        val hc = state.hostCoords
        if (hc != null && hc.isAttached) {
            state.hostWindowOffset = hc.positionInWindow()
            state.contentSize = hc.size
        }
        if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            drawContent()
            state.notifyConsumers()
            return
        }
        val capture = state.renderNodeCapture
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && capture != null) {
            val wPx = w.roundToInt().coerceAtLeast(1)
            val hPx = h.roundToInt().coerceAtLeast(1)
            val prevCanvas = drawContext.canvas
            val prevSize = drawContext.size
            val prevLayer = drawContext.graphicsLayer
            val recordingCanvas = capture.beginRecording(wPx, hPx)
            state.isRecording = true
            try {
                drawContext.canvas = androidx.compose.ui.graphics.Canvas(recordingCanvas)
                drawContext.size = Size(wPx.toFloat(), hPx.toFloat())
                drawContext.graphicsLayer = null
                this@draw.drawContent()
            } finally {
                capture.endRecording()
                drawContext.canvas = prevCanvas
                drawContext.size = prevSize
                drawContext.graphicsLayer = prevLayer
                state.isRecording = false
            }
            capture.drawInto(drawContext.canvas.nativeCanvas)
        } else {
            state.isRecording = true
            try {
                state.graphicsLayer.clip = true
                state.graphicsLayer.record {
                    this@draw.drawContent()
                }
            } finally {
                state.isRecording = false
            }
            drawLayer(state.graphicsLayer)
        }
        state.notifyConsumers()
    }
}

/**
 * Lightweight DrawModifierNode that allows a backdrop source to invalidate a glass consumer's
 * draw pass without Snapshot writes or recomposition.
 */
private class BackdropInvalidationHolder {
    var invalidateCallback: (() -> Unit)? = null
}

private data class LiquidGlassConsumerInvalidatorElement(
    val holder: BackdropInvalidationHolder
) : ModifierNodeElement<LiquidGlassConsumerInvalidatorNode>() {
    override fun create(): LiquidGlassConsumerInvalidatorNode = LiquidGlassConsumerInvalidatorNode(holder)
    override fun update(node: LiquidGlassConsumerInvalidatorNode) {
        node.holder = holder
        node.bind()
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "liquidGlassConsumerInvalidator"
    }
}

private class LiquidGlassConsumerInvalidatorNode(
    var holder: BackdropInvalidationHolder
) : Modifier.Node(), DrawModifierNode {
    fun bind() {
        holder.invalidateCallback = {
            if (isAttached) invalidateDraw()
        }
    }

    override fun onAttach() {
        super.onAttach()
        bind()
    }

    override fun onDetach() {
        if (holder.invalidateCallback != null) {
            holder.invalidateCallback = null
        }
        super.onDetach()
    }

    override fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.draw() {
        drawContent()
    }
}

/**
 * AGSL Shader 1 (API 33+): Real Optical Liquid Glass Refraction over live backdrop pixels.
 * Models a thick curved-meniscus SDF lens:
 * - Steep meniscus refraction along curved edges & rounded corners (bending background details inward)
 * - Smooth convex magnification in the optical center
 * - Wavelength-dependent RGB chromatic dispersion along the steep glass rim
 * - Total-internal-reflection dark meniscus band + directional top-left/bottom-right Fresnel caustics
 * - High-clarity translucent absorption so album artwork & lists visibly refract while foreground text stays crisp
 */
private const val LIQUID_GLASS_REFRACTION_AGSL = """
    uniform shader content;
    uniform float2 resolution;
    uniform float cornerRadius;
    uniform float rimWidth;
    uniform float refractionStrength;
    uniform float dispersion;
    uniform float4 tintColor;
    uniform float4 accentColor;
    uniform float specularIntensity;

    float roundedBoxSDF(float2 p, float2 halfSize, float r) {
        float2 q = abs(p) - halfSize + r;
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = resolution * 0.5;
        float r = clamp(cornerRadius, 1.0, min(halfSize.x, halfSize.y));
        float2 p = fragCoord - halfSize;

        float d = roundedBoxSDF(p, halfSize, r);
        float alphaMask = 1.0 - smoothstep(-0.9, 0.65, d);
        if (alphaMask <= 0.001) {
            return half4(0.0);
        }

        // Outward surface normal via SDF gradient
        float2 eps = float2(1.0, 0.0);
        float gx = roundedBoxSDF(p + eps.xy, halfSize, r) - roundedBoxSDF(p - eps.xy, halfSize, r);
        float gy = roundedBoxSDF(p + eps.yx, halfSize, r) - roundedBoxSDF(p - eps.yx, halfSize, r);
        float2 normal2D = normalize(float2(gx, gy) + float2(1e-5));

        float edgeDist = max(-d, 0.0);
        float effRim = min(max(rimWidth, 2.0), min(halfSize.x, halfSize.y) * 0.92);
        float t = clamp(edgeDist / effRim, 0.0, 1.0);

        // Spherical meniscus slope: steep ray bending near rim (t -> 0), smooth convex dome inward (t -> 1)
        float meniscus = (1.0 - t) / sqrt(max(t * (2.0 - t), 0.055));
        float rimCurve = clamp(meniscus * 0.44, 0.0, 1.45);
        float maxSafeBend = min(halfSize.x, halfSize.y) * 0.72;
        float bendPx = min(rimCurve * refractionStrength, maxSafeBend);

        // Convex lens interior magnification (stronger vertically across pill cross-section)
        float2 lensZoom = float2(0.042, 0.135) * (0.25 + 0.75 * t);
        float2 centerMagnify = -p * lensZoom;
        float2 refractOffset = -normal2D * bendPx + centerMagnify;

        float2 minCoord = float2(0.5, 0.5);
        float2 maxCoord = max(resolution - float2(0.5, 0.5), minCoord);
        float2 baseCoord = clamp(fragCoord + refractOffset, minCoord, maxCoord);
        half4 centerSample = content.eval(baseCoord);

        // Prismatic RGB chromatic dispersion concentrated on the curved glass bevel
        half3 bgRgb = centerSample.rgb;
        float rimDisp = clamp(rimCurve, 0.0, 1.0) * dispersion;
        if (rimDisp > 0.002) {
            float2 rCoord = clamp(fragCoord + refractOffset * (1.0 + rimDisp), minCoord, maxCoord);
            float2 bCoord = clamp(fragCoord + refractOffset * (1.0 - rimDisp), minCoord, maxCoord);
            half rCh = content.eval(rCoord).r;
            half bCh = content.eval(bCoord).b;
            bgRgb = half3(rCh, centerSample.g, bCh);
        }

        // Preserve vibrant artwork color refraction while gently compressing extreme whites so UI text stays sharp
        half3 safeBg = max(bgRgb, half3(0.0));
        half3 tonedBg = safeBg / (half3(1.0) + safeBg * half3(0.22));
        half3 glassRgb = mix(tonedBg, half3(tintColor.rgb), half(tintColor.a));

        // Total-internal-reflection dark meniscus band just inside the bright rim for physical 3D glass thickness
        float tirBand = smoothstep(1.2, 3.8, edgeDist) * (1.0 - smoothstep(3.8, 9.5, edgeDist));
        glassRgb *= half(1.0 - 0.14 * tirBand);

        // Directional Fresnel catchlights & upper curved dome sheen
        float topLeftCatch = clamp(dot(normal2D, float2(-0.36, -0.93)) * 0.5 + 0.5, 0.0001, 1.0);
        float bottomRightBounce = pow(clamp(dot(normal2D, float2(0.36, 0.93)), 0.0001, 1.0), 2.6);

        float outerRim = 1.0 - smoothstep(0.0, 2.4, edgeDist);
        float bevelSheen = (1.0 - smoothstep(0.0, effRim * 0.62, edgeDist)) * clamp(rimCurve, 0.0, 1.0);
        float yNorm = clamp(fragCoord.y / max(resolution.y, 1.0), 0.0, 1.0);
        float domeHighlight = pow(max(1.0 - yNorm, 0.0001), 3.0) * 0.075;

        float specAmount = outerRim * specularIntensity * (0.34 + 0.76 * pow(topLeftCatch, 1.35))
                         + outerRim * specularIntensity * 0.46 * bottomRightBounce
                         + bevelSheen * specularIntensity * 0.22 * topLeftCatch
                         + domeHighlight;

        half3 specColor = mix(half3(1.0, 1.0, 1.0), half3(accentColor.rgb), half(0.18));
        glassRgb += specColor * half(specAmount);

        // Subtle luminous internal caustic tint along the curved bevel
        glassRgb += half3(accentColor.rgb) * half(bevelSheen * 0.07);

        return half4(clamp(glassRgb, half3(0.0), half3(1.0)) * half(alphaMask), half(alphaMask));
    }
"""

/**
 * AGSL Shader 2 (API 33+): Pure-GPU Optical Surface Shader for inline / nested / dialog glass
 * where offscreen backdrop capture is skipped to protect 120fps scrolling and avoid glass-on-glass nesting.
 */
private const val LIQUID_GLASS_SURFACE_AGSL = """
    uniform float2 resolution;
    uniform float cornerRadius;
    uniform float rimWidth;
    uniform float4 baseColor;
    uniform float4 accentColor;
    uniform float topHighlightAlpha;
    uniform float specularIntensity;

    float roundedBoxSDF(float2 p, float2 halfSize, float r) {
        float2 q = abs(p) - halfSize + r;
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = resolution * 0.5;
        float r = clamp(cornerRadius, 1.0, min(halfSize.x, halfSize.y));
        float2 p = fragCoord - halfSize;

        float d = roundedBoxSDF(p, halfSize, r);
        float alphaMask = 1.0 - smoothstep(-0.85, 0.65, d);
        if (alphaMask <= 0.001) {
            return half4(0.0);
        }

        float2 eps = float2(1.0, 0.0);
        float gx = roundedBoxSDF(p + eps.xy, halfSize, r) - roundedBoxSDF(p - eps.xy, halfSize, r);
        float gy = roundedBoxSDF(p + eps.yx, halfSize, r) - roundedBoxSDF(p - eps.yx, halfSize, r);
        float2 normal2D = normalize(float2(gx, gy) + float2(1e-5));

        float edgeDist = max(-d, 0.0);
        float t = clamp(edgeDist / max(rimWidth, 1.0), 0.0, 1.0);
        float bezel = pow(max(1.0 - t, 0.0001), 2.0);

        float topLeftCatch = clamp(dot(normal2D, float2(-0.42, -0.90)) * 0.5 + 0.5, 0.0001, 1.0);
        float bottomRightBounce = pow(clamp(dot(normal2D, float2(0.42, 0.90)), 0.0001, 1.0), 3.0);

        // Top-to-bottom internal glass dome depth
        float yNorm = clamp(fragCoord.y / max(resolution.y, 1.0), 0.0, 1.0);
        float topDome = pow(max(1.0 - yNorm, 0.0001), 2.2) * topHighlightAlpha;

        float outerRim = 1.0 - smoothstep(0.0, 1.8, edgeDist);
        float bevelGlow = (1.0 - smoothstep(0.0, rimWidth * 0.8, edgeDist)) * bezel;

        float specAlpha = outerRim * specularIntensity * (0.28 + 0.72 * pow(topLeftCatch, 1.35))
                        + outerRim * specularIntensity * 0.34 * bottomRightBounce
                        + bevelGlow * specularIntensity * 0.22 * topLeftCatch;

        half3 tint = mix(half3(baseColor.rgb), half3(accentColor.rgb), half(bezel * 0.16));
        half3 specColor = mix(half3(1.0), half3(accentColor.rgb), half(0.24));

        half outAlpha = clamp(half(baseColor.a) + half(topDome * 0.75) + half(specAlpha * 0.65), half(0.0), half(0.98));
        half3 outRgb = tint + specColor * half(specAlpha + topDome);

        outAlpha *= half(alphaMask);
        return half4(outRgb * outAlpha, outAlpha);
    }
"""

/**
 * AGSL Shader 3 (API 33+): Curved Liquid Lens Capsule for FloatingNavigationBar active tab pill.
 * Keeps center luminous and translucent so the dock's refracted backdrop glows through the pill.
 */
private const val LIQUID_CAPSULE_LENS_AGSL = """
    uniform float2 resolution;
    uniform float cornerRadius;
    uniform float4 topTint;
    uniform float4 bottomTint;
    uniform float4 rimTint;

    float roundedBoxSDF(float2 p, float2 halfSize, float r) {
        float2 q = abs(p) - halfSize + r;
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = resolution * 0.5;
        float r = clamp(cornerRadius, 1.0, min(halfSize.x, halfSize.y));
        float2 p = fragCoord - halfSize;

        float d = roundedBoxSDF(p, halfSize, r);
        float alphaMask = 1.0 - smoothstep(-0.85, 0.65, d);
        if (alphaMask <= 0.001) {
            return half4(0.0);
        }

        float2 eps = float2(1.0, 0.0);
        float gx = roundedBoxSDF(p + eps.xy, halfSize, r) - roundedBoxSDF(p - eps.xy, halfSize, r);
        float gy = roundedBoxSDF(p + eps.yx, halfSize, r) - roundedBoxSDF(p - eps.yx, halfSize, r);
        float2 normal2D = normalize(float2(gx, gy) + float2(1e-5));

        float edgeDist = max(-d, 0.0);
        float yNorm = clamp(fragCoord.y / max(resolution.y, 1.0), 0.0, 1.0);
        float bezel = pow(max(1.0 - clamp(edgeDist / 16.0, 0.0, 1.0), 0.0001), 1.8);

        float topCatch = clamp(dot(normal2D, float2(-0.32, -0.95)) * 0.5 + 0.5, 0.0001, 1.0);
        float bottomBounce = pow(clamp(dot(normal2D, float2(0.32, 0.95)), 0.0001, 1.0), 2.8);

        half4 body = mix(topTint, bottomTint, half(yNorm));
        float domeGlow = pow(max(1.0 - yNorm, 0.0001), 2.8) * 0.16;
        float rimLine = (1.0 - smoothstep(0.0, 2.1, edgeDist)) * (0.30 + 0.70 * pow(topCatch, 1.35));
        float innerCaustic = bezel * 0.14 * topCatch + bottomBounce * (1.0 - smoothstep(0.0, 2.4, edgeDist)) * 0.28;

        half3 rgb = body.rgb + half3(1.0, 0.96, 1.0) * half(domeGlow + rimLine * 0.50) + rimTint.rgb * half(innerCaustic + rimLine * 0.30);
        half a = clamp(body.a + half(rimLine * 0.32) + half(domeGlow * 0.45), half(0.0), half(0.92)) * half(alphaMask);
        return half4(rgb * a, a);
    }
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildRefractionRenderEffect(
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    rimWidthPx: Float,
    refractionStrengthPx: Float,
    blurRadiusPx: Float,
    dispersion: Float,
    tintColor: Color,
    accentColor: Color,
    specularIntensity: Float
): RenderEffect? {
    return try {
        val shader = RuntimeShader(LIQUID_GLASS_REFRACTION_AGSL).apply {
            setFloatUniform("resolution", widthPx, heightPx)
            setFloatUniform("cornerRadius", cornerRadiusPx)
            setFloatUniform("rimWidth", rimWidthPx)
            setFloatUniform("refractionStrength", refractionStrengthPx)
            setFloatUniform("dispersion", dispersion)
            setFloatUniform(
                "tintColor",
                tintColor.red,
                tintColor.green,
                tintColor.blue,
                tintColor.alpha
            )
            setFloatUniform(
                "accentColor",
                accentColor.red,
                accentColor.green,
                accentColor.blue,
                accentColor.alpha
            )
            setFloatUniform("specularIntensity", specularIntensity)
        }
        val refractionEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content")
        val finalEffect = if (blurRadiusPx > 0.75f) {
            val blurEffect = android.graphics.RenderEffect.createBlurEffect(
                blurRadiusPx,
                blurRadiusPx,
                android.graphics.Shader.TileMode.CLAMP
            )
            android.graphics.RenderEffect.createChainEffect(refractionEffect, blurEffect)
        } else {
            refractionEffect
        }
        finalEffect.asComposeRenderEffect()
    } catch (_: Throwable) {
        null
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun buildBlurFallbackRenderEffect(blurRadiusPx: Float): RenderEffect? {
    if (blurRadiusPx <= 0.75f) return null
    return try {
        android.graphics.RenderEffect.createBlurEffect(
            blurRadiusPx,
            blurRadiusPx,
            android.graphics.Shader.TileMode.CLAMP
        ).asComposeRenderEffect()
    } catch (_: Throwable) {
        null
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildSurfaceShaderBrush(
    widthPx: Float,
    heightPx: Float,
    cornerRadiusPx: Float,
    rimWidthPx: Float,
    baseColor: Color,
    accentColor: Color,
    topHighlightAlpha: Float,
    specularIntensity: Float
): ShaderBrush? {
    return try {
        val shader = RuntimeShader(LIQUID_GLASS_SURFACE_AGSL).apply {
            setFloatUniform("resolution", widthPx, heightPx)
            setFloatUniform("cornerRadius", cornerRadiusPx)
            setFloatUniform("rimWidth", rimWidthPx)
            setFloatUniform("baseColor", baseColor.red, baseColor.green, baseColor.blue, baseColor.alpha)
            setFloatUniform("accentColor", accentColor.red, accentColor.green, accentColor.blue, accentColor.alpha)
            setFloatUniform("topHighlightAlpha", topHighlightAlpha)
            setFloatUniform("specularIntensity", specularIntensity)
        }
        ShaderBrush(shader)
    } catch (_: Throwable) {
        null
    }
}

/**
 * Upgraded Apple-inspired Real Liquid Glass modifier.
 *
 * - For floating/overlay glass and non-nested primary surfaces with an active backdrop host:
 *   captures live underlying pixels via [GraphicsLayer], applies light optical diffusion (2-3dp),
 *   and runs an API 33+ AGSL [RuntimeShader] optical refraction pass (curved meniscus ray bending,
 *   interior magnification, RGB chromatic dispersion, TIR dark rim band, and Fresnel caustics),
 *   with API 31-32 RenderEffect blur + optical rim fallback and API <31 depth gradient fallback.
 * - For inline scrolling list rows, nested glass children, and separate-window modals/dialogs:
 *   skips offscreen backdrop capture to maintain 60/120fps scrolling and zero glass-on-glass
 *   recursion, applying an API 33+ GPU SDF Fresnel surface shader + specular edge reflections.
 */
fun Modifier.liquidGlass(
    cornerRadius: Dp = 24.dp,
    borderWidth: Dp = 0.75.dp,
    alpha: Float = 0.08f,
    level: GlassLevel = GlassLevel.PRIMARY,
    tintColor: Color = Color.White,
    isNestedGlass: Boolean = false,
    refractBackdrop: Boolean = (level == GlassLevel.FLOATING || level == GlassLevel.PRIMARY)
): Modifier = composed {
    val contentBackdrop = LocalContentGlassBackdrop.current
    val ambientBackdrop = LocalAmbientGlassBackdrop.current

    val targetBackdrop: LiquidGlassBackdropState? = when {
        isNestedGlass || !refractBackdrop -> null
        level == GlassLevel.FLOATING -> contentBackdrop ?: ambientBackdrop
        level == GlassLevel.PRIMARY -> ambientBackdrop
        else -> contentBackdrop ?: ambientBackdrop
    }

    val canUseHardwareBackdrop = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && targetBackdrop != null
    val config = resolveLiquidGlassConfig(
        level = level,
        alpha = alpha,
        tintColor = tintColor,
        isNestedGlass = isNestedGlass,
        hasBackdropRefraction = canUseHardwareBackdrop
    )

    val ambientAccent = LocalAmbientAccentColor.current
    val resolvedAccent = if (tintColor != Color.White) tintColor else ambientAccent
    val dynamicAmbientShadow = resolvedAccent.copy(alpha = config.ambientGlowAlpha)

    val shape = remember(cornerRadius) { androidx.compose.foundation.shape.RoundedCornerShape(cornerRadius) }

    val fallbackBgBrush = remember(config.fallbackTintColor, config.topHighlightAlpha) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = config.topHighlightAlpha),
                config.fallbackTintColor,
                config.fallbackTintColor
            )
        )
    }
    val borderBrush = remember(config.topBorderAlpha, config.sideBorderAlpha, config.bottomBorderAlpha, resolvedAccent) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = config.topBorderAlpha),
                resolvedAccent.copy(alpha = config.sideBorderAlpha * 1.15f),
                Color.White.copy(alpha = config.bottomBorderAlpha)
            ),
            start = Offset(0f, 0f),
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        )
    }

    if (canUseHardwareBackdrop) {
        val backdrop = targetBackdrop!!
        val refractLayer = rememberGraphicsLayer()
        val invalidatorHolder = remember { BackdropInvalidationHolder() }
        val posHolder = remember {
            object {
                var coords: LayoutCoordinates? = null
                var windowOffset: Offset = Offset.Zero
            }
        }

        DisposableEffect(backdrop, invalidatorHolder) {
            val cb: () -> Unit = { invalidatorHolder.invalidateCallback?.invoke() }
            backdrop.registerConsumer(cb)
            onDispose {
                backdrop.unregisterConsumer(cb)
            }
        }

        val shadowModifier = if (config.shadowElevation > 0.dp) {
            Modifier.shadow(
                elevation = config.shadowElevation,
                shape = shape,
                ambientColor = dynamicAmbientShadow,
                spotColor = Color.Black.copy(alpha = config.spotShadowAlpha)
            )
        } else {
            Modifier
        }

        // On API 33+, AGSL draws the physical 3D Fresnel specular rim directly along the SDF contour,
        // so suppress redundant flat borders except a subtle 0.5dp definition on non-TIRAMISU devices.
        val hardwareBorderModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Modifier
        } else {
            Modifier.border(width = borderWidth, brush = borderBrush, shape = shape)
        }

        this
            .then(shadowModifier)
            .onGloballyPositioned { coords ->
                posHolder.coords = coords
                val newPos = coords.positionInWindow()
                if (abs(newPos.x - posHolder.windowOffset.x) > 0.5f ||
                    abs(newPos.y - posHolder.windowOffset.y) > 0.5f
                ) {
                    posHolder.windowOffset = newPos
                    invalidatorHolder.invalidateCallback?.invoke()
                }
            }
            .then(LiquidGlassConsumerInvalidatorElement(invalidatorHolder))
            .drawWithCache {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) {
                    onDrawWithContent { drawContent() }
                } else {
                    val cornerPx = cornerRadius.toPx().coerceAtMost(minOf(w, h) * 0.5f)
                    val rimWidthPx = config.rimWidthDp.toPx().coerceAtMost(minOf(w, h) * 0.48f)
                    val refractPx = config.refractionStrengthDp.toPx()
                    val blurPx = config.blurRadiusDp.toPx()
                    val api31BlurPx = 10.dp.toPx()

                    val clipShapePath = Path().apply {
                        addRoundRect(
                            RoundRect(
                                rect = Rect(0f, 0f, w, h),
                                cornerRadius = CornerRadius(cornerPx, cornerPx)
                            )
                        )
                    }

                    val cachedEffect: RenderEffect? = when {
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                            buildRefractionRenderEffect(
                                widthPx = w,
                                heightPx = h,
                                cornerRadiusPx = cornerPx,
                                rimWidthPx = rimWidthPx,
                                refractionStrengthPx = refractPx,
                                blurRadiusPx = blurPx,
                                dispersion = config.dispersion,
                                tintColor = config.baseTintColor,
                                accentColor = resolvedAccent,
                                specularIntensity = config.specularIntensity
                            ) ?: buildBlurFallbackRenderEffect(api31BlurPx)
                        }
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> buildBlurFallbackRenderEffect(api31BlurPx)
                        else -> null
                    }

                    val isAgslActive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && cachedEffect != null
                    val topEdgePath = if (!isAgslActive) {
                        Path().apply {
                            val inset = 1f
                            val c = cornerPx.coerceAtLeast(1f)
                            moveTo(inset, c)
                            quadraticTo(inset, inset, c, inset)
                            lineTo(w - c, inset)
                            quadraticTo(w - inset, inset, w - inset, c)
                        }
                    } else null
                    val topEdgeBrush = if (!isAgslActive) {
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = config.topBorderAlpha * 0.25f),
                                Color.White.copy(alpha = config.topBorderAlpha * 0.90f),
                                Color.White.copy(alpha = config.topBorderAlpha * 0.90f),
                                Color.White.copy(alpha = config.topBorderAlpha * 0.20f)
                            ),
                            startX = 0f,
                            endX = w
                        )
                    } else null
                    val topStroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)

                    val highlightHeight = (h * 0.34f).coerceAtMost(48.dp.toPx())
                    val highlightBrush = if (!isAgslActive && highlightHeight > 0f) {
                        Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = config.topHighlightAlpha),
                                Color.White.copy(alpha = config.topHighlightAlpha * 0.28f),
                                Color.Transparent
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(w * 0.5f, highlightHeight)
                        )
                    } else null
                    val highlightSize = Size(w, highlightHeight)

                    onDrawWithContent {
                        val capture = backdrop.renderNodeCapture
                        val hasRecordedRenderNode = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                            (capture != null && capture.hasDisplayList())
                        val backdropValid = drawContext.canvas.nativeCanvas.isHardwareAccelerated &&
                            !backdrop.isRecording &&
                            backdrop.contentSize.width > 0 &&
                            backdrop.contentSize.height > 0 &&
                            hasRecordedRenderNode

                        if (backdropValid) {
                            val c = posHolder.coords
                            if (c != null && c.isAttached) {
                                posHolder.windowOffset = c.positionInWindow()
                            }
                            val dx = posHolder.windowOffset.x - backdrop.hostWindowOffset.x
                            val dy = posHolder.windowOffset.y - backdrop.hostWindowOffset.y

                            refractLayer.clip = true
                            refractLayer.alpha = 1f
                            refractLayer.renderEffect = cachedEffect
                            refractLayer.record {
                                translate(left = -dx, top = -dy) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && capture != null) {
                                        drawIntoCanvas { canvas ->
                                            capture.drawInto(canvas.nativeCanvas)
                                        }
                                    } else {
                                        drawLayer(backdrop.graphicsLayer)
                                    }
                                }
                            }
                            clipPath(clipShapePath) {
                                drawLayer(refractLayer)
                                if (!isAgslActive) {
                                    drawRect(color = config.baseTintColor)
                                }
                            }
                        } else {
                            clipPath(clipShapePath) {
                                drawRect(brush = fallbackBgBrush)
                            }
                        }

                        drawContent()

                        if (!isAgslActive && topEdgePath != null && topEdgeBrush != null) {
                            drawPath(path = topEdgePath, brush = topEdgeBrush, style = topStroke)
                            if (highlightBrush != null) {
                                drawRect(brush = highlightBrush, size = highlightSize)
                            }
                        }
                    }
                }
            }
            .then(hardwareBorderModifier)
    } else {
        // Inline scrolling list items, nested glass controls, separate-window dialogs/sheets, or API < 31
        val shadowModifier = if (config.shadowElevation > 0.dp) {
            Modifier.shadow(
                elevation = config.shadowElevation,
                shape = shape,
                ambientColor = dynamicAmbientShadow,
                spotColor = Color.Black.copy(alpha = config.spotShadowAlpha)
            )
        } else {
            Modifier
        }

        val baseSurfaceModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            this.then(shadowModifier)
        } else {
            this.then(shadowModifier).background(brush = fallbackBgBrush, shape = shape)
        }

        baseSurfaceModifier
            .border(
                width = borderWidth,
                brush = borderBrush,
                shape = shape
            )
            .drawWithCache {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) {
                    onDrawWithContent { drawContent() }
                } else {
                    val cornerPx = cornerRadius.toPx().coerceAtMost(minOf(w, h) * 0.5f)
                    val rimWidthPx = config.rimWidthDp.toPx().coerceAtMost(minOf(w, h) * 0.45f)

                    val surfaceBrush = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        buildSurfaceShaderBrush(
                            widthPx = w,
                            heightPx = h,
                            cornerRadiusPx = cornerPx,
                            rimWidthPx = rimWidthPx,
                            baseColor = config.fallbackTintColor,
                            accentColor = resolvedAccent,
                            topHighlightAlpha = config.topHighlightAlpha,
                            specularIntensity = config.specularIntensity
                        )
                    } else null

                    val topEdgePath = Path().apply {
                        val inset = 1f
                        val c = cornerPx.coerceAtLeast(1f)
                        moveTo(inset, c)
                        quadraticTo(inset, inset, c, inset)
                        lineTo(w - c, inset)
                        quadraticTo(w - inset, inset, w - inset, c)
                    }
                    val topEdgeBrush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = config.topBorderAlpha * 0.25f),
                            Color.White.copy(alpha = config.topBorderAlpha * 0.85f),
                            Color.White.copy(alpha = config.topBorderAlpha * 0.85f),
                            Color.White.copy(alpha = config.topBorderAlpha * 0.20f)
                        ),
                        startX = 0f,
                        endX = w
                    )
                    val topStroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)

                    val highlightHeight = (h * 0.38f).coerceAtMost(52.dp.toPx())
                    val highlightBrush = if (surfaceBrush == null && highlightHeight > 0f) {
                        Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = config.topHighlightAlpha),
                                Color.White.copy(alpha = config.topHighlightAlpha * 0.30f),
                                Color.Transparent
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(w * 0.5f, highlightHeight)
                        )
                    } else null
                    val highlightSize = Size(w, highlightHeight)

                    val bottomDepthHeight = (h * 0.18f).coerceAtMost(22.dp.toPx())
                    val bottomShadowBrush = if (bottomDepthHeight > 0f) {
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = config.bottomShadowAlpha)
                            ),
                            startY = h - bottomDepthHeight,
                            endY = h
                        )
                    } else null
                    val bottomTopLeft = Offset(0f, h - bottomDepthHeight)
                    val bottomSize = Size(w, bottomDepthHeight)

                    onDrawWithContent {
                        val canUseAgslBrush = surfaceBrush != null &&
                            drawContext.canvas.nativeCanvas.isHardwareAccelerated
                        if (canUseAgslBrush) {
                            drawRoundRect(
                                brush = surfaceBrush!!,
                                cornerRadius = CornerRadius(cornerPx, cornerPx)
                            )
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            drawRoundRect(
                                brush = fallbackBgBrush,
                                cornerRadius = CornerRadius(cornerPx, cornerPx)
                            )
                        }
                        drawContent()
                        drawPath(path = topEdgePath, brush = topEdgeBrush, style = topStroke)
                        if (highlightBrush != null) {
                            drawRect(brush = highlightBrush, size = highlightSize)
                        }
                        if (bottomShadowBrush != null) {
                            drawRect(
                                brush = bottomShadowBrush,
                                topLeft = bottomTopLeft,
                                size = bottomSize
                            )
                        }
                    }
                }
            }
    }
}

/**
 * Specialized optical Liquid Lens surface for the FloatingNavigationBar's active sliding pill.
 * Uses an API 33+ AGSL dome-lens shader with zero per-frame shader allocations during 120fps swipes.
 */
fun Modifier.liquidGlassCapsuleLens(
    cornerRadius: Dp = 28.dp,
    topTint: Color = Color(0xFFA855F7).copy(alpha = 0.26f),
    bottomTint: Color = Color(0xFF5B21B6).copy(alpha = 0.34f),
    rimTint: Color = Color(0xFFE9D5FF)
): Modifier = this.drawWithCache {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) {
        onDrawBehind { }
    } else {
        val cornerPx = cornerRadius.toPx().coerceAtMost(minOf(w, h) * 0.5f)
        val agslBrush: ShaderBrush? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val shader = RuntimeShader(LIQUID_CAPSULE_LENS_AGSL).apply {
                    setFloatUniform("resolution", w, h)
                    setFloatUniform("cornerRadius", cornerPx)
                    setFloatUniform("topTint", topTint.red, topTint.green, topTint.blue, topTint.alpha)
                    setFloatUniform("bottomTint", bottomTint.red, bottomTint.green, bottomTint.blue, bottomTint.alpha)
                    setFloatUniform("rimTint", rimTint.red, rimTint.green, rimTint.blue, rimTint.alpha)
                }
                ShaderBrush(shader)
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }

        val fallbackBrush = Brush.verticalGradient(colors = listOf(topTint, bottomTint))

        onDrawBehind {
            if (agslBrush != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                drawRoundRect(
                    brush = agslBrush,
                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                )
            } else {
                drawRoundRect(
                    brush = fallbackBrush,
                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                )
            }
        }
    }
}
