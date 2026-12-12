package com.example.wrapped.ui

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MusicViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Liquid Storytelling Home Wrapped Banner Card ("Explore Your Wrapped"),
 * with matte charcoal base, flowing thermal edge aurora, and bold LimeElectric accent.
 */
@Composable
fun WrappedHomeBannerCard(
    viewModel: MusicViewModel,
    onOpenHistory: () -> Unit
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }

    val coordinator = viewModel.wrappedCoordinator
    val status by coordinator.publicationStatus.collectAsStateWithLifecycle()
    val activeWindow = status.activeWindow
    if (!status.isAnyWrappedAvailable || activeWindow == null) return
    val targetWindow = activeWindow

    val infinite = rememberInfiniteTransition(label = "home_wrapped_liquid")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(14000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "home_wrapped_drift"
    )
    val effectiveDrift = if (reducedMotion) 0.5f else drift

    val cardShape = RoundedCornerShape(26.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(WrappedPalette.BgSurface)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        WrappedPalette.LimeElectric.copy(alpha = 0.52f),
                        WrappedPalette.BorderHairline,
                        WrappedPalette.AquaCyan.copy(alpha = 0.45f)
                    )
                ),
                shape = cardShape
            )
            .clickable {
                coordinator.openWrappedWindow(targetWindow, scopeMode = "personal", startInOverview = true)
            }
            .testTag("home_wrapped_card")
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val shiftX = 0.05f * cos(effectiveDrift)
            val shiftY = 0.05f * sin(effectiveDrift)

            val topWave = Path().apply {
                moveTo(w * (0.28f + shiftX), -h * 0.05f)
                cubicTo(w * 0.56f, h * (0.22f + shiftY), w * 0.84f, h * 0.04f, w * 1.08f, h * 0.34f)
            }
            drawPath(
                path = topWave,
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, WrappedPalette.CyberCyan.copy(alpha = 0.26f), WrappedPalette.LiquidGreen.copy(alpha = 0.22f))
                ),
                style = Stroke(width = h * 0.34f, cap = StrokeCap.Round)
            )

            val bottomWave = Path().apply {
                moveTo(-w * 0.08f, h * (0.82f - shiftY))
                cubicTo(w * 0.22f, h * 1.05f, w * 0.54f, h * (0.76f + shiftY), w * 0.78f, h * 1.08f)
            }
            drawPath(
                path = bottomWave,
                brush = Brush.horizontalGradient(
                    listOf(WrappedPalette.ElectricViolet.copy(alpha = 0.26f), WrappedPalette.VibrantPink.copy(alpha = 0.20f), Color.Transparent)
                ),
                style = Stroke(width = h * 0.30f, cap = StrokeCap.Round)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(WrappedLuxuryPalette.SurfaceSecondary)
                            .border(1.dp, WrappedPalette.LimeElectric.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Explore Your Wrapped",
                            tint = WrappedPalette.LimeElectric,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "${activeWindow.displayTitle} • ${activeWindow.daysRemaining}d left",
                            style = WrappedTypography.micro,
                            color = WrappedPalette.AquaCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildAnnotatedString {
                                withStyle(
                                    SpanStyle(
                                        fontFamily = WrappedDisplayFontFamily,
                                        fontWeight = FontWeight.Black,
                                        color = WrappedPalette.PureWhite
                                    )
                                ) {
                                    append("Explore Your ")
                                }
                                withStyle(
                                    SpanStyle(
                                        fontFamily = WrappedDisplayFontFamily,
                                        fontWeight = FontWeight.Black,
                                        color = WrappedPalette.LimeElectric
                                    )
                                ) {
                                    append("Wrapped")
                                }
                            },
                            fontSize = 20.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(WrappedPalette.GlassControl)
                        .border(0.8.dp, WrappedPalette.BorderHairline, RoundedCornerShape(999.dp))
                        .clickable { onOpenHistory() }
                        .padding(horizontal = 11.dp, vertical = 7.dp)
                        .testTag("home_wrapped_history_chip"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = "Open Wrapped History",
                        tint = WrappedPalette.AquaCyan,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "History",
                        style = WrappedTypography.caption,
                        color = WrappedPalette.PureWhite,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Text(
                text = "Your music. Your memories. Your year.",
                style = WrappedTypography.bodyMedium,
                color = WrappedPalette.MutedSilver
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                Button(
                    onClick = {
                        coordinator.openWrappedWindow(targetWindow, scopeMode = "personal", startInOverview = true)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WrappedPalette.PureWhite,
                        contentColor = WrappedPalette.BgDeep
                    ),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("home_explore_wrapped_cta")
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Explore Wrapped",
                        style = WrappedTypography.bodyMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Tap to see your music journey",
                    style = WrappedTypography.caption,
                    color = WrappedPalette.MutedSilver.copy(alpha = 0.85f),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }
    }
}
