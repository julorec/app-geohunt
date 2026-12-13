package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

val LocalIsOledTheme = staticCompositionLocalOf { false }

private val ManhuntDarkColorScheme = darkColorScheme(
    primary = RunnerEmerald,
    onPrimary = StandardObsidianBg,
    primaryContainer = StandardRunnerEmeraldContainer,
    onPrimaryContainer = RunnerEmerald,
    secondary = TelemetryCyan,
    onSecondary = StandardObsidianBg,
    secondaryContainer = StandardTelemetryCyanContainer,
    onSecondaryContainer = TelemetryCyan,
    tertiary = TacticalAmber,
    onTertiary = StandardObsidianBg,
    tertiaryContainer = StandardTacticalAmberContainer,
    onTertiaryContainer = TacticalAmber,
    error = HunterCrimson,
    onError = TextPrimary,
    errorContainer = StandardHunterCrimsonContainer,
    onErrorContainer = HunterCrimson,
    background = StandardObsidianBg,
    onBackground = TextPrimary,
    surface = StandardRadarSlate,
    onSurface = TextPrimary,
    surfaceVariant = StandardElevatedSlate,
    onSurfaceVariant = TextSecondary,
    outline = StandardSurfaceBorder,
    outlineVariant = StandardSurfaceBorder.copy(alpha = 0.55f)
)

private val ManhuntOledColorScheme = darkColorScheme(
    primary = RunnerEmerald,
    onPrimary = OledObsidianBg,
    primaryContainer = OledRunnerEmeraldContainer,
    onPrimaryContainer = RunnerEmerald,
    secondary = TelemetryCyan,
    onSecondary = OledObsidianBg,
    secondaryContainer = OledTelemetryCyanContainer,
    onSecondaryContainer = TelemetryCyan,
    tertiary = TacticalAmber,
    onTertiary = OledObsidianBg,
    tertiaryContainer = OledTacticalAmberContainer,
    onTertiaryContainer = TacticalAmber,
    error = HunterCrimson,
    onError = TextPrimary,
    errorContainer = OledHunterCrimsonContainer,
    onErrorContainer = HunterCrimson,
    background = OledObsidianBg,
    onBackground = TextPrimary,
    surface = OledRadarSlate,
    onSurface = TextPrimary,
    surfaceVariant = OledElevatedSlate,
    onSurfaceVariant = TextSecondary,
    outline = OledSurfaceBorder,
    outlineVariant = OledSurfaceBorder.copy(alpha = 0.72f)
)

val ManhuntShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ManhuntTheme(
    isOled: Boolean = false,
    content: @Composable () -> Unit
) {
    ThemePaletteState.isOledActive = isOled
    val colorScheme = if (isOled) ManhuntOledColorScheme else ManhuntDarkColorScheme
    CompositionLocalProvider(LocalIsOledTheme provides isOled) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ManhuntTypography,
            shapes = ManhuntShapes,
            content = content
        )
    }
}
