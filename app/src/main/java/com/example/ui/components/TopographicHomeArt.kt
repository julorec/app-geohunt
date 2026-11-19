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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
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
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.abs

// Softens and desaturates the topographic illustration into a calm, matte non-neon tone
private val MatteTopoFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply { setToSaturation(0.38f) }
)

/**
 * Clean matte charcoal backdrop with ultra-subtle neutral topographic hairlines
 * (no neon halos or saturated background glows).
 */
@Composable
fun TopographicScreenBackdrop(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val contourStroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
        for (i in 0 until 3) {
            val offsetY = size.height * (0.05f + i * 0.04f)
            val path = Path().apply {
                moveTo(size.width * 0.42f, -20f + offsetY * 0.25f)
                cubicTo(
                    size.width * 0.62f, offsetY * 1.1f,
                    size.width * 0.80f, offsetY * 0.55f,
                    size.width * 1.05f, offsetY * 1.35f
                )
            }
            drawPath(
                path = path,
                color = SurfaceBorder.copy(alpha = 0.18f - i * 0.04f),
                style = contourStroke
            )
        }
    }
}

/**
 * Understated minimalist topographic hero banner with desaturated matte map art
 * and a subtle, low-contrast radar sweep overlay.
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
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_sweep_angle"
    )
    val sonarProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_sonar_pulse"
    )

    val sectorPrefix = if (isOnline) {
        stringResource(R.string.home_sector_active)
    } else {
        stringResource(R.string.home_sector_offline)
    }
    val sectorDetail = liveGps?.let { formatCompactCoords(it.point.latitude, it.point.longitude) }
        ?: if (isOnline) "EN LIGNE" else "SYNCHRO"
    val statusDotColor = if (isOnline) RunnerEmerald else TacticalAmber
    val radarInk = Color(0xFF8FA69A)

    val shape = RoundedCornerShape(22.dp)
    Surface(
        color = RadarSlate,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .height(176.dp)
            .border(width = 1.dp, color = SurfaceBorder, shape = shape)
            .clip(shape)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 1. Desaturated matte topographic map illustration
            Image(
                painter = painterResource(id = R.drawable.img_home_topo_hero),
                contentDescription = stringResource(R.string.home_hero_description),
                contentScale = ContentScale.Crop,
                colorFilter = MatteTopoFilter,
                alpha = 0.72f,
                modifier = Modifier.fillMaxSize()
            )

            // 2. Calm charcoal readability scrim
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to ObsidianBg.copy(alpha = 0.92f),
                            0.55f to ObsidianBg.copy(alpha = 0.68f),
                            1.0f to ObsidianBg.copy(alpha = 0.30f)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.60f to ObsidianBg.copy(alpha = 0.25f),
                            1.0f to ObsidianBg.copy(alpha = 0.85f)
                        )
                    )
            )

            // 3. Subtle low-contrast cartographic radar sweep on the right
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width * 0.80f, size.height * 0.50f)
                val maxRadius = size.height * 0.42f
                val hairline = 1.dp.toPx()

                val dashedStroke = Stroke(
                    width = hairline,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 6f), 0f)
                )
                drawCircle(
                    color = radarInk.copy(alpha = 0.14f),
                    radius = maxRadius,
                    center = center,
                    style = Stroke(width = hairline)
                )
                drawCircle(
                    color = radarInk.copy(alpha = 0.16f),
                    radius = maxRadius * 0.62f,
                    center = center,
                    style = dashedStroke
                )
                drawCircle(
                    color = radarInk.copy(alpha = 0.18f),
                    radius = maxRadius * 0.28f,
                    center = center,
                    style = Stroke(width = hairline)
                )

                val axisReach = maxRadius * 1.10f
                drawLine(
                    color = radarInk.copy(alpha = 0.10f),
                    start = Offset(center.x - axisReach, center.y),
                    end = Offset(center.x + axisReach, center.y),
                    strokeWidth = hairline
                )
                drawLine(
                    color = radarInk.copy(alpha = 0.10f),
                    start = Offset(center.x, center.y - axisReach),
                    end = Offset(center.x, center.y + axisReach),
                    strokeWidth = hairline
                )

                // Soft muted ripple
                val rippleRadius = maxRadius * (0.14f + sonarProgress * 0.86f)
                val rippleAlpha = (1f - sonarProgress) * 0.18f
                drawCircle(
                    color = radarInk.copy(alpha = rippleAlpha),
                    radius = rippleRadius,
                    center = center,
                    style = Stroke(width = 1.1.dp.toPx())
                )

                // Restrained slow sweep
                rotate(degrees = sweepAngle, pivot = center) {
                    val topLeft = Offset(center.x - maxRadius, center.y - maxRadius)
                    val arcSize = Size(maxRadius * 2f, maxRadius * 2f)
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.0f to Color.Transparent,
                            0.84f to Color.Transparent,
                            0.96f to radarInk.copy(alpha = 0.08f),
                            1.0f to radarInk.copy(alpha = 0.18f),
                            center = center
                        ),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = true,
                        topLeft = topLeft,
                        size = arcSize
                    )
                    drawLine(
                        color = radarInk.copy(alpha = 0.26f),
                        start = center,
                        end = Offset(center.x + maxRadius, center.y),
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Minimalist center pin
                drawCircle(
                    color = statusDotColor.copy(alpha = 0.78f),
                    radius = 2.6.dp.toPx(),
                    center = center
                )
            }

            // 4. Clean editorial brand block (bottom-left)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.76f)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Surface(
                    color = ObsidianBg.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.border(
                        width = 1.dp,
                        color = SurfaceBorder.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(8.dp)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Text(
                            text = "$sectorPrefix • $sectorDetail",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                letterSpacing = 0.4.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = TextSecondary,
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
                        letterSpacing = (-0.5).sp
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
