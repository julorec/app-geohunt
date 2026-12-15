package com.example.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

// Standard Charcoal Dark Palette (LCD / Non-OLED displays — matte graphite instrument surfaces)
internal val StandardObsidianBg = Color(0xFF0E1012)
internal val StandardRadarSlate = Color(0xFF16191D)
internal val StandardElevatedSlate = Color(0xFF1F2329)
internal val StandardSurfaceBorder = Color(0xFF2C323B)

internal val StandardRunnerEmeraldContainer = Color(0xFF10241A)
internal val StandardHunterCrimsonContainer = Color(0xFF2E1316)
internal val StandardTacticalAmberContainer = Color(0xFF291B0E)
internal val StandardTelemetryCyanContainer = Color(0xFF0E2532)
internal val StandardStormVioletContainer = Color(0xFF241636)

// True-Black OLED Palette (calibrated with crisp elevated button surfaces & bright hairline borders)
internal val OledObsidianBg = Color(0xFF000000)
internal val OledRadarSlate = Color(0xFF090B0E)
internal val OledElevatedSlate = Color(0xFF171B21)
internal val OledSurfaceBorder = Color(0xFF38404B)

internal val OledRunnerEmeraldContainer = Color(0xFF092215)
internal val OledHunterCrimsonContainer = Color(0xFF2B0C0F)
internal val OledTacticalAmberContainer = Color(0xFF271507)
internal val OledTelemetryCyanContainer = Color(0xFF071F2D)
internal val OledStormVioletContainer = Color(0xFF1D0D32)

/**
 * Snapshot-backed theme palette switch so all screens, overlays, and Canvas DrawScopes react
 * immediately when OLED true-black mode is enabled or toggled.
 */
internal object ThemePaletteState {
    var isOledActive by mutableStateOf(false)
}

// Reactive Surface & Outline Tokens
val ObsidianBg: Color
    get() = if (ThemePaletteState.isOledActive) OledObsidianBg else StandardObsidianBg

val RadarSlate: Color
    get() = if (ThemePaletteState.isOledActive) OledRadarSlate else StandardRadarSlate

val ElevatedSlate: Color
    get() = if (ThemePaletteState.isOledActive) OledElevatedSlate else StandardElevatedSlate

val SurfaceBorder: Color
    get() = if (ThemePaletteState.isOledActive) OledSurfaceBorder else StandardSurfaceBorder

// Clean Precision Signal Tokens
val RunnerEmerald = Color(0xFF22C96B)
val RunnerEmeraldContainer: Color
    get() = if (ThemePaletteState.isOledActive) OledRunnerEmeraldContainer else StandardRunnerEmeraldContainer

val HunterCrimson = Color(0xFFEF4444)
val HunterCrimsonContainer: Color
    get() = if (ThemePaletteState.isOledActive) OledHunterCrimsonContainer else StandardHunterCrimsonContainer

val TacticalAmber = Color(0xFFF09436)
val TacticalAmberContainer: Color
    get() = if (ThemePaletteState.isOledActive) OledTacticalAmberContainer else StandardTacticalAmberContainer

val TelemetryCyan = Color(0xFF38BDF8)
val TelemetryCyanContainer: Color
    get() = if (ThemePaletteState.isOledActive) OledTelemetryCyanContainer else StandardTelemetryCyanContainer

val StormViolet = Color(0xFFA855F7)
val StormVioletContainer: Color
    get() = if (ThemePaletteState.isOledActive) OledStormVioletContainer else StandardStormVioletContainer

// Text Neutrals (calibrated for >= 4.5:1 contrast outdoors on both RadarSlate & OLED Black)
val TextPrimary = Color(0xFFF5F6F7)
val TextSecondary = Color(0xFFA8B0B8)
val TextMuted = Color(0xFF8C949E)

// Semantic Leaderboard & Alert Tokens
val RankSilver = Color(0xFFCBD5E1)
val RankBronze = Color(0xFFD97706)
val EmberOrange = Color(0xFFFF7A1A)
val SparkGold = Color(0xFFFFC857)
val EmberCoreDark = Color(0xFF1A0808)
