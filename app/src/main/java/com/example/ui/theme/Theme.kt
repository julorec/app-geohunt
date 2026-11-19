package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ManhuntDarkColorScheme = darkColorScheme(
    primary = RunnerEmerald,
    onPrimary = ObsidianBg,
    primaryContainer = RunnerEmeraldContainer,
    onPrimaryContainer = RunnerEmerald,
    secondary = TelemetryCyan,
    onSecondary = ObsidianBg,
    secondaryContainer = TelemetryCyanContainer,
    onSecondaryContainer = TelemetryCyan,
    tertiary = TacticalAmber,
    onTertiary = ObsidianBg,
    tertiaryContainer = TacticalAmberContainer,
    onTertiaryContainer = TacticalAmber,
    error = HunterCrimson,
    onError = TextPrimary,
    errorContainer = HunterCrimsonContainer,
    onErrorContainer = HunterCrimson,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = RadarSlate,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = TextSecondary,
    outline = SurfaceBorder,
    outlineVariant = ColorBorderMuted
)

private val ColorBorderMuted get() = SurfaceBorder.copy(alpha = 0.5f)

val ManhuntShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ManhuntTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ManhuntDarkColorScheme,
        typography = ManhuntTypography,
        shapes = ManhuntShapes,
        content = content
    )
}
