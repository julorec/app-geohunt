package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import java.util.Calendar
import kotlin.math.roundToInt

enum class MapThemeOverride {
    AUTO,
    DAY,
    NIGHT
}

/**
 * Automatic Day / Night cartography palettes computed as pure GPU ColorMatrix filters.
 *
 * - Day (07:00–19:59): Soft warm-paper low-contrast filter that eliminates white glare while
 *   keeping parks, water, buildings, and street names effortless to scan while running.
 * - Night (20:00–06:59): Hue-preserving luminance inversion (Invert -> HueRotate 180° ->
 *   Gentle Desaturation -> Matte Dark Slate Lift) so pale ground becomes comfortable dark slate,
 *   parks remain deep forest green, rivers remain deep midnight blue, and labels render as crisp
 *   soft off-white across all zoom levels (z=2..19).
 */
internal object MapColorThemes {
    val MapPaperFallbackDay = Color(0xFFECEBE6)
    val MapPaperFallbackNight = Color(0xFF1D232A)

    val MapZoneEmeraldDay = Color(0xFF16A34A)
    val MapZoneEmeraldNight = Color(0xFF22C55E)

    val MapStormAmberDay = Color(0xFFD97706)
    val MapStormAmberNight = Color(0xFFF59E0B)

    fun isNightHour(hourOfDay: Int): Boolean {
        val h = ((hourOfDay % 24) + 24) % 24
        return h >= 20 || h < 7
    }

    fun nextOverride(current: MapThemeOverride, isAutoNight: Boolean): MapThemeOverride {
        return when (current) {
            MapThemeOverride.AUTO -> if (isAutoNight) MapThemeOverride.DAY else MapThemeOverride.NIGHT
            MapThemeOverride.NIGHT -> if (isAutoNight) MapThemeOverride.AUTO else MapThemeOverride.DAY
            MapThemeOverride.DAY -> if (isAutoNight) MapThemeOverride.NIGHT else MapThemeOverride.AUTO
        }
    }

    private fun saturationMatrix(sat: Float): FloatArray {
        val invSat = 1f - sat
        val r = 0.213f * invSat
        val g = 0.715f * invSat
        val b = 0.072f * invSat
        return floatArrayOf(
            r + sat, g, b, 0f, 0f,
            r, g + sat, b, 0f, 0f,
            r, g, b + sat, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    }

    /**
     * Composes two 4x5 color matrices so [first] is applied to the input pixel before [second].
     */
    internal fun composeMatrices(second: FloatArray, first: FloatArray): FloatArray {
        val out = FloatArray(20)
        for (row in 0 until 4) {
            val rowOff = row * 5
            for (col in 0 until 4) {
                var sum = 0f
                for (k in 0 until 4) {
                    sum += second[rowOff + k] * first[k * 5 + col]
                }
                out[rowOff + col] = sum
            }
            var offsetSum = second[rowOff + 4]
            for (k in 0 until 4) {
                offsetSum += second[rowOff + k] * first[k * 5 + 4]
            }
            out[rowOff + 4] = offsetSum
        }
        return out
    }

    internal val dayColorMatrixValues: FloatArray = run {
        val desat = saturationMatrix(0.86f)
        val warmPaperTone = floatArrayOf(
            0.93f, 0f, 0f, 0f, 6f,
            0f, 0.93f, 0f, 0f, 6f,
            0f, 0f, 0.91f, 0f, 5f,
            0f, 0f, 0f, 1f, 0f
        )
        composeMatrices(second = warmPaperTone, first = desat)
    }

    internal val nightColorMatrixValues: FloatArray = run {
        val invert = floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f
        )
        // Standard W3C SVG hueRotate(180°) matrix: restores green parks & blue rivers after inversion
        val hueRotate180 = floatArrayOf(
            -0.574f, 1.430f, 0.144f, 0f, 0f,
            0.426f, 0.430f, 0.144f, 0f, 0f,
            0.426f, 1.430f, -0.856f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
        val desat = saturationMatrix(0.78f)
        val darkSlateTone = floatArrayOf(
            0.84f, 0f, 0f, 0f, 24f,
            0f, 0.87f, 0f, 0f, 28f,
            0f, 0f, 0.92f, 0f, 34f,
            0f, 0f, 0f, 1f, 0f
        )
        val step1 = composeMatrices(second = hueRotate180, first = invert)
        val step2 = composeMatrices(second = desat, first = step1)
        composeMatrices(second = darkSlateTone, first = step2)
    }

    val dayColorFilter: ColorFilter = ColorFilter.colorMatrix(ColorMatrix(dayColorMatrixValues))
    val nightColorFilter: ColorFilter = ColorFilter.colorMatrix(ColorMatrix(nightColorMatrixValues))

    fun colorFilterFor(isNightMode: Boolean): ColorFilter {
        return if (isNightMode) nightColorFilter else dayColorFilter
    }

    fun canvasFallbackFor(isNightMode: Boolean): Color {
        return if (isNightMode) MapPaperFallbackNight else MapPaperFallbackDay
    }

    fun zoneStrokeColorFor(isNightMode: Boolean): Color {
        return if (isNightMode) MapZoneEmeraldNight else MapZoneEmeraldDay
    }

    fun stormStrokeColorFor(isNightMode: Boolean): Color {
        return if (isNightMode) MapStormAmberNight else MapStormAmberDay
    }

    fun outlineHaloColorFor(isNightMode: Boolean): Color {
        return if (isNightMode) Color(0xFF101418).copy(alpha = 0.86f) else Color.White.copy(alpha = 0.80f)
    }

    internal fun applyMatrixToRgb(matrix: FloatArray, r: Int, g: Int, b: Int): Triple<Int, Int, Int> {
        val nr = (matrix[0] * r + matrix[1] * g + matrix[2] * b + matrix[3] * 255f + matrix[4])
            .roundToInt().coerceIn(0, 255)
        val ng = (matrix[5] * r + matrix[6] * g + matrix[7] * b + matrix[8] * 255f + matrix[9])
            .roundToInt().coerceIn(0, 255)
        val nb = (matrix[10] * r + matrix[11] * g + matrix[12] * b + matrix[13] * 255f + matrix[14])
            .roundToInt().coerceIn(0, 255)
        return Triple(nr, ng, nb)
    }
}

/**
 * Observes the local device hour (refreshed every minute) and resolves whether the map should
 * display its Night or Day theme. Returns Pair(isNightEffective, isAutoNight).
 */
@Composable
internal fun rememberMapNightState(overrideMode: MapThemeOverride): Pair<Boolean, Boolean> {
    var currentHour by remember {
        mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
    }

    LaunchedEffect(overrideMode) {
        if (overrideMode == MapThemeOverride.AUTO) {
            while (true) {
                currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                delay(60_000L)
            }
        }
    }

    val isAutoNight = MapColorThemes.isNightHour(currentHour)
    val isNightEffective = when (overrideMode) {
        MapThemeOverride.AUTO -> isAutoNight
        MapThemeOverride.DAY -> false
        MapThemeOverride.NIGHT -> true
    }
    return isNightEffective to isAutoNight
}

/**
 * Discreet, accessible 48dp map theme pill (Auto · Jour / Auto · Nuit / Jour / Nuit).
 * Defaults to automatic hour-based switching while allowing instant manual preview/override.
 */
@Composable
internal fun MapDayNightModePill(
    overrideMode: MapThemeOverride,
    isNightEffective: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = when (overrideMode) {
        MapThemeOverride.AUTO -> if (isNightEffective) {
            stringResource(R.string.map_theme_auto_night)
        } else {
            stringResource(R.string.map_theme_auto_day)
        }
        MapThemeOverride.DAY -> stringResource(R.string.map_theme_day)
        MapThemeOverride.NIGHT -> stringResource(R.string.map_theme_night)
    }
    val icon = when (overrideMode) {
        MapThemeOverride.AUTO -> Icons.Default.BrightnessAuto
        MapThemeOverride.DAY -> Icons.Default.LightMode
        MapThemeOverride.NIGHT -> Icons.Default.DarkMode
    }
    val iconTint = when {
        overrideMode == MapThemeOverride.AUTO -> RunnerEmerald
        isNightEffective -> Color(0xFF93C5FD)
        else -> TacticalAmber
    }
    val shape = RoundedCornerShape(12.dp)

    Surface(
        color = ObsidianBg.copy(alpha = 0.86f),
        shape = shape,
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .border(1.dp, SurfaceBorder.copy(alpha = 0.82f), shape)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = stringResource(R.string.map_theme_toggle_desc),
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        }
    }
}
