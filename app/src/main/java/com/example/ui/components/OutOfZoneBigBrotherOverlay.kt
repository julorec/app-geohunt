package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.EmberCoreDark
import com.example.ui.theme.EmberOrange
import com.example.ui.theme.HunterCrimson
import com.example.ui.theme.SparkGold
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class PerimeterEdge { LEFT, RIGHT, BOTTOM, TOP }

private data class WatchfulEmberParticle(
    val edge: PerimeterEdge,
    val anchorFraction: Float,
    val insetFraction: Float,
    val phaseOffset: Float,
    val speedMultiplier: Float,
    val sizeDp: Float,
    val riseDp: Float,
    val swayAmplitudeDp: Float,
    val swayFreq: Float,
    val isEyeSymbol: Boolean,
    val hotTone: Float
)

private fun buildWatchfulEmberParticles(): List<WatchfulEmberParticle> {
    return listOf(
        // Left edge discreet eyes & sparks
        WatchfulEmberParticle(PerimeterEdge.LEFT, 0.24f, 0.032f, 0.05f, 1.0f, 10.5f, 44f, 5.5f, 2.2f, true, 0.25f),
        WatchfulEmberParticle(PerimeterEdge.LEFT, 0.48f, 0.045f, 0.34f, 1.2f, 9.5f, 52f, 6.5f, 2.7f, true, 0.65f),
        WatchfulEmberParticle(PerimeterEdge.LEFT, 0.70f, 0.028f, 0.62f, 0.9f, 11.0f, 48f, 5.0f, 2.0f, true, 0.15f),
        WatchfulEmberParticle(PerimeterEdge.LEFT, 0.84f, 0.048f, 0.82f, 1.35f, 8.8f, 58f, 7.0f, 3.1f, true, 0.85f),
        WatchfulEmberParticle(PerimeterEdge.LEFT, 0.36f, 0.022f, 0.19f, 1.5f, 2.4f, 62f, 8.0f, 3.6f, false, 0.90f),
        WatchfulEmberParticle(PerimeterEdge.LEFT, 0.61f, 0.038f, 0.51f, 1.4f, 2.1f, 54f, 6.5f, 3.2f, false, 0.50f),
        WatchfulEmberParticle(PerimeterEdge.LEFT, 0.78f, 0.018f, 0.73f, 1.6f, 2.6f, 68f, 7.5f, 4.0f, false, 1.0f),

        // Right edge discreet eyes & sparks
        WatchfulEmberParticle(PerimeterEdge.RIGHT, 0.28f, 0.034f, 0.18f, 1.05f, 10.0f, 46f, 5.5f, 2.3f, true, 0.40f),
        WatchfulEmberParticle(PerimeterEdge.RIGHT, 0.52f, 0.042f, 0.47f, 0.95f, 11.0f, 50f, 6.0f, 2.1f, true, 0.20f),
        WatchfulEmberParticle(PerimeterEdge.RIGHT, 0.74f, 0.030f, 0.76f, 1.25f, 9.2f, 56f, 6.5f, 2.8f, true, 0.75f),
        WatchfulEmberParticle(PerimeterEdge.RIGHT, 0.86f, 0.046f, 0.08f, 1.15f, 9.8f, 48f, 5.0f, 2.5f, true, 0.55f),
        WatchfulEmberParticle(PerimeterEdge.RIGHT, 0.41f, 0.024f, 0.29f, 1.55f, 2.3f, 64f, 7.0f, 3.5f, false, 0.95f),
        WatchfulEmberParticle(PerimeterEdge.RIGHT, 0.65f, 0.036f, 0.64f, 1.45f, 2.0f, 58f, 6.0f, 3.1f, false, 0.70f),
        WatchfulEmberParticle(PerimeterEdge.RIGHT, 0.82f, 0.020f, 0.91f, 1.65f, 2.5f, 70f, 8.0f, 3.9f, false, 0.85f),

        // Bottom edge discreet eyes & sparks rising softly along lower margin
        WatchfulEmberParticle(PerimeterEdge.BOTTOM, 0.22f, 0.028f, 0.22f, 1.1f, 9.5f, 42f, 6.0f, 2.6f, true, 0.60f),
        WatchfulEmberParticle(PerimeterEdge.BOTTOM, 0.50f, 0.024f, 0.56f, 1.0f, 10.2f, 40f, 5.0f, 2.2f, true, 0.30f),
        WatchfulEmberParticle(PerimeterEdge.BOTTOM, 0.78f, 0.030f, 0.88f, 1.2f, 9.2f, 44f, 6.5f, 2.9f, true, 0.80f),
        WatchfulEmberParticle(PerimeterEdge.BOTTOM, 0.36f, 0.018f, 0.41f, 1.5f, 2.4f, 52f, 7.5f, 3.7f, false, 0.95f),
        WatchfulEmberParticle(PerimeterEdge.BOTTOM, 0.66f, 0.020f, 0.71f, 1.45f, 2.2f, 50f, 7.0f, 3.4f, false, 0.85f),

        // Top edge subtle sparks & watching eyes near upper corners
        WatchfulEmberParticle(PerimeterEdge.TOP, 0.16f, 0.026f, 0.37f, 0.95f, 9.0f, 24f, 5.0f, 2.4f, true, 0.45f),
        WatchfulEmberParticle(PerimeterEdge.TOP, 0.84f, 0.026f, 0.69f, 1.05f, 9.0f, 24f, 5.0f, 2.5f, true, 0.55f),
        WatchfulEmberParticle(PerimeterEdge.TOP, 0.50f, 0.016f, 0.12f, 1.4f, 2.1f, 26f, 6.0f, 3.2f, false, 0.90f)
    )
}

/**
 * Full-screen pointer-transparent alert border for a runner who left the play zone:
 * - Soft crimson/ember glowing perimeter frame (never obstructs central map readability).
 * - Discreet animated "Big Brother" watching eye symbols & fiery ember sparks drifting along the margins.
 */
@Composable
fun OutOfZoneBigBrotherOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(durationMillis = 280)),
        exit = fadeOut(animationSpec = tween(durationMillis = 360)),
        modifier = modifier
    ) {
        val particles = remember { buildWatchfulEmberParticles() }
        val reusableEyePath = remember { Path() }
        val infiniteTransition = rememberInfiniteTransition(label = "big_brother_alert_overlay")

        val emberClock by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ember_clock"
        )
        val borderPulse by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1650, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "border_glow_pulse"
        )
        val flickerPhase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 920, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ember_flicker"
        )

        val density = LocalDensity.current
        val edgeBandPx = remember(density) { with(density) { 26.dp.toPx() } }
        val innerInsetPx = remember(density) { with(density) { 1.dp.toPx() } }
        val sideClampMinPx = remember(density) { with(density) { 6.dp.toPx() } }
        val tbClampMinPx = remember(density) { with(density) { 14.dp.toPx() } }
        val outerBloomStroke = remember(density) { Stroke(width = with(density) { 7.dp.toPx() }) }
        val innerRimStroke = remember(density) { Stroke(width = with(density) { 2.dp.toPx() }) }

        val crimsonGlow = HunterCrimson
        val emberOrange = EmberOrange
        val sparkGold = SparkGold

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("out_of_zone_big_brother_overlay")
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val glowStrength = 0.34f + 0.24f * borderPulse
            val edgeBand = edgeBandPx

            // 1. Soft inward glowing perimeter gradients (crimson -> ember -> transparent)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        crimsonGlow.copy(alpha = glowStrength),
                        emberOrange.copy(alpha = glowStrength * 0.38f),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = edgeBand
                ),
                topLeft = Offset.Zero,
                size = Size(w, edgeBand)
            )
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        emberOrange.copy(alpha = glowStrength * 0.38f),
                        crimsonGlow.copy(alpha = glowStrength)
                    ),
                    startY = h - edgeBand,
                    endY = h
                ),
                topLeft = Offset(0f, h - edgeBand),
                size = Size(w, edgeBand)
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        crimsonGlow.copy(alpha = glowStrength),
                        emberOrange.copy(alpha = glowStrength * 0.35f),
                        Color.Transparent
                    ),
                    startX = 0f,
                    endX = edgeBand
                ),
                topLeft = Offset.Zero,
                size = Size(edgeBand, h)
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        emberOrange.copy(alpha = glowStrength * 0.35f),
                        crimsonGlow.copy(alpha = glowStrength)
                    ),
                    startX = w - edgeBand,
                    endX = w
                ),
                topLeft = Offset(w - edgeBand, 0f),
                size = Size(edgeBand, h)
            )

            // Crisp luminous border bloom along viewport rim
            drawRect(
                color = emberOrange.copy(alpha = 0.22f + 0.16f * borderPulse),
                topLeft = Offset.Zero,
                size = size,
                style = outerBloomStroke
            )
            drawRect(
                color = crimsonGlow.copy(alpha = 0.72f + 0.24f * borderPulse),
                topLeft = Offset(innerInsetPx, innerInsetPx),
                size = Size(w - innerInsetPx * 2f, h - innerInsetPx * 2f),
                style = innerRimStroke
            )

            // 2. Discreet animated "Big Brother" eyes & fire embers floating along screen edges
            val screenCenter = Offset(w * 0.5f, h * 0.5f)
            val densityScale = density.density
            particles.forEach { p ->
                val life = (emberClock * p.speedMultiplier + p.phaseOffset) % 1f
                // Fire-ember alpha envelope: quick ignition -> flickering burn -> gentle fade out
                val envelope = when {
                    life < 0.14f -> life / 0.14f
                    life < 0.68f -> 1f
                    else -> ((1f - life) / 0.32f).coerceIn(0f, 1f)
                }
                val flicker = 0.78f + 0.22f * sin(flickerPhase + p.phaseOffset * 17f)
                val alpha = (envelope * flicker).coerceIn(0f, 1f)
                if (alpha <= 0.03f) return@forEach

                val swayPx = sin((life * p.swayFreq * 2f * PI).toFloat() + p.phaseOffset * 11f) *
                    (p.swayAmplitudeDp * densityScale)
                val risePx = life * (p.riseDp * densityScale)

                val pos = when (p.edge) {
                    PerimeterEdge.LEFT -> Offset(
                        x = (w * p.insetFraction + swayPx).coerceIn(sideClampMinPx, w * 0.085f),
                        y = h * p.anchorFraction - risePx
                    )
                    PerimeterEdge.RIGHT -> Offset(
                        x = (w * (1f - p.insetFraction) + swayPx).coerceIn(w * 0.915f, w - sideClampMinPx),
                        y = h * p.anchorFraction - risePx
                    )
                    PerimeterEdge.BOTTOM -> Offset(
                        x = (w * p.anchorFraction + swayPx).coerceIn(tbClampMinPx, w - tbClampMinPx),
                        y = h * (1f - p.insetFraction) - risePx
                    )
                    PerimeterEdge.TOP -> Offset(
                        x = (w * p.anchorFraction + swayPx).coerceIn(tbClampMinPx, w - tbClampMinPx),
                        y = h * p.insetFraction + risePx * 0.55f
                    )
                }

                // Scale slightly shrinks as the ember rises and cools
                val scale = 0.85f + 0.25f * (1f - life)
                val primaryColor = lerpColor(crimsonGlow, emberOrange, p.hotTone)

                if (p.isEyeSymbol) {
                    drawDiscreetWatchingEye(
                        center = pos,
                        widthPx = p.sizeDp.dp.toPx() * scale,
                        alpha = alpha * 0.88f,
                        outerGlowColor = primaryColor,
                        coreSparkColor = sparkGold,
                        lookTarget = screenCenter,
                        eyePath = reusableEyePath
                    )
                } else {
                    val r = p.sizeDp.dp.toPx() * scale
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                sparkGold.copy(alpha = alpha * 0.9f),
                                primaryColor.copy(alpha = alpha * 0.45f),
                                Color.Transparent
                            ),
                            center = pos,
                            radius = r * 3.0f
                        ),
                        radius = r * 3.0f,
                        center = pos
                    )
                    drawCircle(
                        color = sparkGold.copy(alpha = alpha * 0.95f),
                        radius = r * 0.72f,
                        center = pos
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawDiscreetWatchingEye(
    center: Offset,
    widthPx: Float,
    alpha: Float,
    outerGlowColor: Color,
    coreSparkColor: Color,
    lookTarget: Offset,
    eyePath: Path
) {
    val halfW = widthPx * 0.62f
    val halfH = widthPx * 0.34f
    val strokeW = (widthPx * 0.13f).coerceAtLeast(1.1.dp.toPx())

    // Soft ember halo behind the eye
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                outerGlowColor.copy(alpha = alpha * 0.42f),
                Color.Transparent
            ),
            center = center,
            radius = widthPx * 1.15f
        ),
        radius = widthPx * 1.15f,
        center = center
    )

    // Almond eye silhouette (reusing Path instance across frames)
    eyePath.reset()
    eyePath.moveTo(center.x - halfW, center.y)
    eyePath.quadraticTo(center.x, center.y - halfH * 1.65f, center.x + halfW, center.y)
    eyePath.quadraticTo(center.x, center.y + halfH * 1.65f, center.x - halfW, center.y)
    eyePath.close()

    drawPath(
        path = eyePath,
        color = EmberCoreDark.copy(alpha = alpha * 0.55f)
    )
    drawPath(
        path = eyePath,
        color = outerGlowColor.copy(alpha = alpha),
        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    // Iris & pupil subtly angled toward the center of the screen ("watching you")
    val dx = lookTarget.x - center.x
    val dy = lookTarget.y - center.y
    val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
    val lookShift = widthPx * 0.08f
    val irisCenter = Offset(
        x = center.x + (dx / dist) * lookShift,
        y = center.y + (dy / dist) * lookShift
    )

    val irisRadius = widthPx * 0.21f
    drawCircle(
        color = coreSparkColor.copy(alpha = alpha * 0.92f),
        radius = irisRadius,
        center = irisCenter,
        style = Stroke(width = strokeW * 0.85f)
    )
    drawCircle(
        color = coreSparkColor.copy(alpha = alpha),
        radius = irisRadius * 0.48f,
        center = irisCenter
    )
}

private fun lerpColor(start: Color, end: Color, t: Float): Color {
    val f = t.coerceIn(0f, 1f)
    return Color(
        red = start.red + (end.red - start.red) * f,
        green = start.green + (end.green - start.green) * f,
        blue = start.blue + (end.blue - start.blue) * f,
        alpha = start.alpha + (end.alpha - start.alpha) * f
    )
}
