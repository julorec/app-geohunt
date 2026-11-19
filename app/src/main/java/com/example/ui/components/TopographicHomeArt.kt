package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.hardware.GpsReading
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.abs

/**
 * Subtle full-screen topographic backdrop with ultra-fine procedural elevation contour arcs
 * and a calm ambient radial glow that anchors the minimalist cartographic atmosphere.
 */
@Composable
fun TopographicScreenBackdrop(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        // Soft ambient top-right emerald atmosphere
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    RunnerEmerald.copy(alpha = 0.06f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.88f, size.height * 0.08f),
                radius = size.width * 0.85f
            )
        )

        // Subtle warm bottom-left depth balance
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    TacticalAmber.copy(alpha = 0.03f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.12f, size.height * 0.92f),
                radius = size.width * 0.7f
            )
        )

        // Hairline topographic contour curves along top-right & bottom-left
        val contourStroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
        for (i in 0 until 4) {
            val offsetY = size.height * (0.04f + i * 0.035f)
            val path = Path().apply {
                moveTo(size.width * 0.35f, -20f + offsetY * 0.3f)
                cubicTo(
                    size.width * 0.56f, offsetY * 1.15f,
                    size.width * 0.78f, offsetY * 0.55f,
                    size.width * 1.05f, offsetY * 1.45f
                )
            }
            drawPath(
                path = path,
                color = SurfaceBorder.copy(alpha = 0.24f - i * 0.04f),
                style = contourStroke
            )
        }

        for (i in 0 until 3) {
            val baseY = size.height * (0.80f + i * 0.055f)
            val path = Path().apply {
                moveTo(-20f, baseY)
                cubicTo(
                    size.width * 0.28f, baseY - size.height * 0.04f,
                    size.width * 0.52f, baseY + size.height * 0.05f,
                    size.width * 0.82f, size.height + 24f
                )
            }
            drawPath(
                path = path,
                color = SurfaceBorder.copy(alpha = 0.16f - i * 0.03f),
                style = contourStroke
            )
        }
    }
}

/**
 * Editorial minimalist topographic hero banner with the bespoke matte map illustration
 * and a refined low-opacity animated radar sweep + expanding sonar pulse overlay.
 */
@Composable
fun ManhuntTopoHeroBanner(
    isOnline: Boolean,
    liveGps: GpsReading?,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "home_topo_radar")
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_sweep_angle"
    )
    val sonarProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_sonar_pulse"
    )
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sector_dot_alpha"
    )

    val sectorPrefix = if (isOnline) {
        stringResource(R.string.home_sector_active)
    } else {
        stringResource(R.string.home_sector_offline)
    }
    val sectorDetail = liveGps?.let { formatCompactCoords(it.point.latitude, it.point.longitude) }
        ?: if (isOnline) "EN LIGNE" else "SYNCHRO"
    val accent = if (isOnline) RunnerEmerald else TacticalAmber

    val shape = RoundedCornerShape(24.dp)
    Surface(
        color = ObsidianBg,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .height(192.dp)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.35f),
                        SurfaceBorder.copy(alpha = 0.85f),
                        SurfaceBorder.copy(alpha = 0.45f)
                    )
                ),
                shape = shape
            )
            .clip(shape)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 1. Bespoke matte topographic map artwork
            Image(
                painter = painterResource(id = R.drawable.img_home_topo_hero),
                contentDescription = stringResource(R.string.home_hero_description),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // 2. Smooth directional scrim for crisp foreground legibility on the left & bottom
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to ObsidianBg.copy(alpha = 0.90f),
                            0.48f to ObsidianBg.copy(alpha = 0.62f),
                            1.0f to ObsidianBg.copy(alpha = 0.20f)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.55f to ObsidianBg.copy(alpha = 0.25f),
                            1.0f to ObsidianBg.copy(alpha = 0.86f)
                        )
                    )
            )

            // 3. Subtle animated precision radar overlay anchored on the right third
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width * 0.79f, size.height * 0.48f)
                val maxRadius = size.height * 0.44f
                val hairline = 1.dp.toPx()

                // Concentric precision rings
                val dashedStroke = Stroke(
                    width = hairline,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                )
                drawCircle(
                    color = accent.copy(alpha = 0.14f),
                    radius = maxRadius,
                    center = center,
                    style = Stroke(width = hairline)
                )
                drawCircle(
                    color = accent.copy(alpha = 0.18f),
                    radius = maxRadius * 0.64f,
                    center = center,
                    style = dashedStroke
                )
                drawCircle(
                    color = accent.copy(alpha = 0.22f),
                    radius = maxRadius * 0.30f,
                    center = center,
                    style = Stroke(width = hairline)
                )

                // Hairline crosshair axes
                val axisReach = maxRadius * 1.12f
                drawLine(
                    color = accent.copy(alpha = 0.12f),
                    start = Offset(center.x - axisReach, center.y),
                    end = Offset(center.x + axisReach, center.y),
                    strokeWidth = hairline
                )
                drawLine(
                    color = accent.copy(alpha = 0.12f),
                    start = Offset(center.x, center.y - axisReach),
                    end = Offset(center.x, center.y + axisReach),
                    strokeWidth = hairline
                )

                // Expanding gentle sonar ripple
                val rippleRadius = maxRadius * (0.14f + sonarProgress * 0.86f)
                val rippleAlpha = (1f - sonarProgress) * 0.30f
                drawCircle(
                    color = accent.copy(alpha = rippleAlpha),
                    radius = rippleRadius,
                    center = center,
                    style = Stroke(width = 1.4.dp.toPx())
                )

                // Slow rotating radar sweep sector
                rotate(degrees = sweepAngle, pivot = center) {
                    val topLeft = Offset(center.x - maxRadius, center.y - maxRadius)
                    val arcSize = Size(maxRadius * 2f, maxRadius * 2f)
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.0f to Color.Transparent,
                            0.82f to Color.Transparent,
                            0.96f to accent.copy(alpha = 0.14f),
                            1.0f to accent.copy(alpha = 0.34f),
                            center = center
                        ),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = true,
                        topLeft = topLeft,
                        size = arcSize
                    )
                    // Leading crisp sweep needle
                    drawLine(
                        color = accent.copy(alpha = 0.48f),
                        start = center,
                        end = Offset(center.x + maxRadius, center.y),
                        strokeWidth = 1.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Center target node
                drawCircle(
                    color = accent.copy(alpha = 0.28f),
                    radius = 6.dp.toPx(),
                    center = center
                )
                drawCircle(
                    color = accent,
                    radius = 2.8.dp.toPx(),
                    center = center
                )
            }

            // 4. Editorial foreground brand anchor (bottom-left)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.74f)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = ObsidianBg.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.border(
                        width = 1.dp,
                        color = accent.copy(alpha = 0.32f),
                        shape = RoundedCornerShape(10.dp)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = dotAlpha))
                        )
                        Text(
                            text = "$sectorPrefix • $sectorDetail",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                letterSpacing = 0.6.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = accent,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.home_brand_title),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.6).sp
                    ),
                    color = TextPrimary,
                    maxLines = 1
                )

                Text(
                    text = stringResource(R.string.home_brand_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun formatCompactCoords(lat: Double, lon: Double): String {
    val latDir = if (lat >= 0.0) "N" else "S"
    val lonDir = if (lon >= 0.0) "E" else "O"
    return String.format(
        Locale.US,
        "%.2f°%s %.2f°%s",
        abs(lat),
        latDir,
        abs(lon),
        lonDir
    )
}
