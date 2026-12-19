package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ExtractionPenaltyMode
import com.example.domain.ExtractionPlacementMode
import com.example.domain.GameMode
import com.example.domain.GeoUtils
import com.example.domain.LobbyPlayer
import com.example.domain.MatchConfig
import com.example.domain.MatchLimits
import com.example.domain.PlayBoundaryMode
import com.example.domain.PlayerRole
import com.example.domain.StormShrinkMode
import com.example.ui.components.PlayerAvatarCircle
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HunterCrimson
import com.example.ui.theme.HunterCrimsonContainer
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.RunnerEmeraldContainer
import com.example.ui.theme.SparkGold
import com.example.ui.theme.StormViolet
import com.example.ui.theme.StormVioletContainer
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalAmberContainer
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TelemetryCyanContainer
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
internal fun LobbyPlayerRow(
    player: LobbyPlayer,
    canHostEdit: Boolean,
    canRemove: Boolean,
    onToggleRole: () -> Unit,
    onRemove: () -> Unit
) {
    val roleAccent = if (player.role == PlayerRole.HUNTER) HunterCrimson else RunnerEmerald
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clickable(enabled = canHostEdit, onClick = onToggleRole)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .testTag("lobby_player_${player.id}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .padding(end = 6.dp)
        ) {
            PlayerAvatarCircle(
                callsign = player.callsign,
                avatarData = player.avatarData,
                borderColor = roleAccent,
                size = 36.dp
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = player.callsign,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (player.id == "human") {
                        Text(
                            text = "(toi)",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = RunnerEmerald,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (player.isHost) {
                        Surface(
                            color = TacticalAmberContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "Hôte",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = TacticalAmber,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                if (!player.isHost) {
                    val readyColor = if (player.isReady) RunnerEmerald else TacticalAmber
                    val readyBg = if (player.isReady) RunnerEmeraldContainer else TacticalAmberContainer
                    Surface(
                        color = readyBg,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.testTag("player_ready_badge_${player.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (player.isReady) Icons.Default.CheckCircle else Icons.Default.HourglassTop,
                                contentDescription = null,
                                tint = readyColor,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = if (player.isReady) "Prêt" else "En attente",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = readyColor,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Surface(
                color = if (player.role == PlayerRole.HUNTER) HunterCrimsonContainer else RunnerEmeraldContainer,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = player.role.labelFr,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = roleAccent,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            if (canHostEdit) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (canRemove) {
                IconButton(onClick = onRemove, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Retirer",
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun SalonSettingsCard(
    config: MatchConfig,
    onPingIntervalChange: (Int) -> Unit,
    onDurationChange: (Int) -> Unit,
    onHeadStartChange: (Int) -> Unit
) {
    val isGrandHunt = config.gameMode == GameMode.GRAND_HUNT
    val isExtraction = config.gameMode == GameMode.EXTRACTION
    val pingStops = MatchLimits.PING_INTERVAL_STOPS
    val pingIndex = MatchLimits.nearestIntStopIndex(pingStops, config.pingIntervalSeconds)

    val durationStops = if (isGrandHunt) {
        MatchLimits.GRAND_HUNT_DURATION_MINUTES_STOPS
    } else {
        MatchLimits.DURATION_MINUTES_STOPS
    }
    val durationMin = (config.durationSeconds / 60).coerceIn(durationStops.first(), durationStops.last())
    val durationIndex = MatchLimits.nearestIntStopIndex(durationStops, durationMin)

    val headStartStops = MatchLimits.HEAD_START_STOPS
    val headStartIndex = MatchLimits.nearestIntStopIndex(headStartStops, config.headStartSeconds)

    Surface(
        color = RadarSlate,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!isGrandHunt) {
                SalonSliderSetting(
                    icon = Icons.Default.Visibility,
                    iconTint = TacticalAmber,
                    iconBg = TacticalAmberContainer,
                    title = if (isExtraction) "Intervalle de ping (3 par zone)" else "Intervalle de révélation",
                    valueText = MatchLimits.formatIntervalShort(config.pingIntervalSeconds),
                    value = pingIndex.toFloat(),
                    range = 0f..(pingStops.lastIndex.toFloat()),
                    steps = (pingStops.size - 2).coerceAtLeast(0),
                    enabled = config.isHost,
                    onValueChange = { raw ->
                        val idx = raw.roundToInt().coerceIn(0, pingStops.lastIndex)
                        onPingIntervalChange(pingStops[idx])
                    }
                )

                HorizontalDivider(color = SurfaceBorder)
            }

            val durationDisplay = if (durationMin >= 60 && durationMin % 60 == 0) {
                "${durationMin / 60} h"
            } else if (durationMin > 60) {
                "${durationMin / 60}h${(durationMin % 60).toString().padStart(2, '0')}"
            } else {
                "$durationMin min"
            }
            SalonSliderSetting(
                icon = Icons.Default.Timer,
                iconTint = if (isGrandHunt) TacticalAmber else RunnerEmerald,
                iconBg = if (isGrandHunt) TacticalAmberContainer else RunnerEmeraldContainer,
                title = if (isGrandHunt) "Durée de la traque (1 h min)" else "Durée de la partie",
                valueText = durationDisplay,
                value = durationIndex.toFloat(),
                range = 0f..(durationStops.lastIndex.toFloat()),
                steps = (durationStops.size - 2).coerceAtLeast(0),
                enabled = config.isHost,
                onValueChange = { raw ->
                    val idx = raw.roundToInt().coerceIn(0, durationStops.lastIndex)
                    onDurationChange(durationStops[idx])
                }
            )

            HorizontalDivider(color = SurfaceBorder)

            SalonSliderSetting(
                icon = Icons.Default.DirectionsRun,
                iconTint = TelemetryCyan,
                iconBg = TelemetryCyanContainer,
                title = "Avance des fuyards",
                valueText = MatchLimits.formatIntervalShort(config.headStartSeconds),
                value = headStartIndex.toFloat(),
                range = 0f..(headStartStops.lastIndex.toFloat()),
                steps = (headStartStops.size - 2).coerceAtLeast(0),
                enabled = config.isHost,
                onValueChange = { raw ->
                    val idx = raw.roundToInt().coerceIn(0, headStartStops.lastIndex)
                    onHeadStartChange(headStartStops[idx])
                }
            )
        }
    }
}

@Composable
internal fun SalonGameModeCard(
    config: MatchConfig,
    isGeneratingExtractionZones: Boolean = false,
    extractionZoneGenStatus: String? = null,
    onGameModeChange: (GameMode) -> Unit,
    onStormShrinkModeChange: (StormShrinkMode) -> Unit,
    onStormWaveIntervalChange: (Int) -> Unit,
    onStormShrinkPercentChange: (Int) -> Unit,
    onStormMinRadiusChange: (Double) -> Unit,
    onExtractionPhaseCountChange: (Int) -> Unit = {},
    onExtractionZoneRadiusChange: (Double) -> Unit = {},
    onExtractionTransitionChange: (Int) -> Unit = {},
    onExtractionHoldChange: (Int) -> Unit = {},
    onExtractionPenaltyModeChange: (ExtractionPenaltyMode) -> Unit = {},
    onExtractionPlacementModeChange: (ExtractionPlacementMode) -> Unit = {},
    onExtractionInterZoneDistanceChange: (Double) -> Unit = {},
    onGenerateRandomizedExtractionZones: () -> Unit = {},
    onOpenBoundaryEditor: () -> Unit = {},
    onGrandHuntInitialBlurChange: (Double) -> Unit = {},
    onGrandHuntStartPingChange: (Int) -> Unit = {},
    onGrandHuntEndPingChange: (Int) -> Unit = {}
) {
    val activeGameMode = if (config.gameMode.isTemporarilyDisabled) GameMode.CLASSIC else config.gameMode
    val topModes = listOf(GameMode.CLASSIC, GameMode.ZOMBIE, GameMode.STORM)
    val bottomModes = listOf(GameMode.EXTRACTION, GameMode.GRAND_HUNT)

    Surface(
        color = RadarSlate,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    topModes.forEach { mode ->
                        GameModeTile(
                            mode = mode,
                            selected = activeGameMode == mode && mode.isEnabled,
                            enabled = config.isHost && mode.isEnabled,
                            isTemporarilyDisabled = mode.isTemporarilyDisabled,
                            onClick = { onGameModeChange(mode) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    bottomModes.forEach { mode ->
                        GameModeTile(
                            mode = mode,
                            selected = activeGameMode == mode && mode.isEnabled,
                            enabled = config.isHost && mode.isEnabled,
                            isTemporarilyDisabled = mode.isTemporarilyDisabled,
                            onClick = { onGameModeChange(mode) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            val (activeAccent, activeContainer) = when (activeGameMode) {
                GameMode.CLASSIC -> RunnerEmerald to RunnerEmeraldContainer
                GameMode.ZOMBIE -> HunterCrimson to HunterCrimsonContainer
                GameMode.STORM -> StormViolet to StormVioletContainer
                GameMode.EXTRACTION -> TelemetryCyan to TelemetryCyanContainer
                GameMode.GRAND_HUNT -> TacticalAmber to TacticalAmberContainer
            }
            Surface(
                color = activeContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, activeAccent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            ) {
                Text(
                    text = activeGameMode.descriptionFr,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }

            if (activeGameMode == GameMode.STORM) {
                HorizontalDivider(color = SurfaceBorder)

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Type de rétrécissement",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StormShrinkMode.entries.forEach { shrinkMode ->
                            val isSelected = config.stormShrinkMode == shrinkMode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 54.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSelected) StormVioletContainer else ElevatedSlate)
                                    .border(
                                        width = if (isSelected) 1.8.dp else 1.dp,
                                        color = if (isSelected) StormViolet else SurfaceBorder,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable(enabled = config.isHost) {
                                        onStormShrinkModeChange(shrinkMode)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("storm_mode_${shrinkMode.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = shrinkMode.labelFr,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isSelected) StormViolet else TextPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (config.stormShrinkMode == StormShrinkMode.WAVES) {
                        val waveStops = MatchLimits.STORM_WAVE_INTERVAL_STOPS
                        val waveIndex = MatchLimits.nearestIntStopIndex(waveStops, config.stormWaveIntervalSeconds)
                        SalonSliderSetting(
                            icon = Icons.Default.Timer,
                            iconTint = StormViolet,
                            iconBg = StormVioletContainer,
                            title = "Délai entre vagues",
                            valueText = MatchLimits.formatIntervalShort(config.stormWaveIntervalSeconds),
                            value = waveIndex.toFloat(),
                            range = 0f..(waveStops.lastIndex.toFloat()),
                            steps = (waveStops.size - 2).coerceAtLeast(0),
                            enabled = config.isHost,
                            onValueChange = { raw ->
                                val idx = raw.roundToInt().coerceIn(0, waveStops.lastIndex)
                                onStormWaveIntervalChange(waveStops[idx])
                            }
                        )
                        Text(
                            text = "Chaque vague rétrécit la zone pendant 1 min, puis attend ce délai avant la suivante (max 15 min).",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        HorizontalDivider(color = SurfaceBorder)

                        val pct = config.stormShrinkPercentPerWave.coerceIn(5, 30)
                        SalonSliderSetting(
                            icon = Icons.Default.Thunderstorm,
                            iconTint = StormViolet,
                            iconBg = StormVioletContainer,
                            title = "Réduction par vague",
                            valueText = "-$pct %",
                            value = pct.toFloat(),
                            range = 5f..30f,
                            steps = 24,
                            enabled = config.isHost,
                            onValueChange = { raw ->
                                onStormShrinkPercentChange(raw.roundToInt().coerceIn(5, 30))
                            }
                        )
                    }

                    HorizontalDivider(color = SurfaceBorder)

                    val maxAllowedMinRadius = (config.initialRadiusMeters - 50.0)
                        .coerceIn(MatchLimits.MIN_STORM_MIN_RADIUS_METERS, MatchLimits.MAX_STORM_MIN_RADIUS_METERS)
                    val availableMinStops = MatchLimits.STORM_MIN_RADIUS_STOPS_METERS
                        .filter { it <= maxAllowedMinRadius }
                        .ifEmpty { listOf(MatchLimits.MIN_STORM_MIN_RADIUS_METERS) }
                    val minRadiusIndex = MatchLimits.nearestDoubleStopIndex(
                        availableMinStops,
                        config.stormMinRadiusMeters.coerceIn(availableMinStops.first(), availableMinStops.last())
                    )
                    val currentMinRadius = availableMinStops[minRadiusIndex]

                    SalonSliderSetting(
                        icon = Icons.Default.MyLocation,
                        iconTint = StormViolet,
                        iconBg = StormVioletContainer,
                        title = "Taille minimale de zone",
                        valueText = GeoUtils.formatDistance(currentMinRadius),
                        value = minRadiusIndex.toFloat(),
                        range = 0f..(availableMinStops.lastIndex.coerceAtLeast(1).toFloat()),
                        steps = (availableMinStops.size - 2).coerceAtLeast(0),
                        enabled = config.isHost && availableMinStops.size > 1,
                        onValueChange = { raw ->
                            val idx = raw.roundToInt().coerceIn(0, availableMinStops.lastIndex)
                            onStormMinRadiusChange(availableMinStops[idx])
                        }
                    )
                }
            } else if (activeGameMode == GameMode.EXTRACTION) {
                HorizontalDivider(color = SurfaceBorder)
                ExtractionModeSettingsSection(
                    config = config,
                    isGeneratingExtractionZones = isGeneratingExtractionZones,
                    extractionZoneGenStatus = extractionZoneGenStatus,
                    onPhaseCountChange = onExtractionPhaseCountChange,
                    onZoneRadiusChange = onExtractionZoneRadiusChange,
                    onTransitionChange = onExtractionTransitionChange,
                    onHoldChange = onExtractionHoldChange,
                    onPenaltyModeChange = onExtractionPenaltyModeChange,
                    onPlacementModeChange = onExtractionPlacementModeChange,
                    onInterZoneDistanceChange = onExtractionInterZoneDistanceChange,
                    onGenerateRandomizedZones = onGenerateRandomizedExtractionZones,
                    onOpenMapPlacement = onOpenBoundaryEditor
                )
            } else if (activeGameMode == GameMode.GRAND_HUNT) {
                HorizontalDivider(color = SurfaceBorder)
                GrandHuntModeSettingsSection(
                    config = config,
                    onInitialBlurChange = onGrandHuntInitialBlurChange,
                    onStartPingChange = onGrandHuntStartPingChange,
                    onEndPingChange = onGrandHuntEndPingChange
                )
            }
        }
    }
}

@Composable
private fun GameModeTile(
    mode: GameMode,
    selected: Boolean,
    enabled: Boolean,
    isTemporarilyDisabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (modeIcon, modeAccent, modeContainer) = when (mode) {
        GameMode.CLASSIC -> Triple(Icons.Default.Shield, RunnerEmerald, RunnerEmeraldContainer)
        GameMode.ZOMBIE -> Triple(Icons.Default.SwapHoriz, HunterCrimson, HunterCrimsonContainer)
        GameMode.STORM -> Triple(Icons.Default.Thunderstorm, StormViolet, StormVioletContainer)
        GameMode.EXTRACTION -> Triple(Icons.Default.Flag, TelemetryCyan, TelemetryCyanContainer)
        GameMode.GRAND_HUNT -> Triple(Icons.Default.Radar, TacticalAmber, TacticalAmberContainer)
    }
    val tileBg = when {
        isTemporarilyDisabled -> ObsidianBg.copy(alpha = 0.65f)
        selected -> modeContainer
        else -> ElevatedSlate
    }
    val tileBorder = when {
        isTemporarilyDisabled -> SurfaceBorder.copy(alpha = 0.45f)
        selected -> modeAccent
        else -> SurfaceBorder
    }
    val iconTint = when {
        isTemporarilyDisabled -> TextMuted
        selected -> modeAccent
        else -> TextSecondary
    }
    val labelColor = when {
        isTemporarilyDisabled -> TextMuted
        selected -> modeAccent
        else -> TextPrimary
    }
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 58.dp)
            .alpha(if (isTemporarilyDisabled) 0.52f else 1f)
            .clip(RoundedCornerShape(12.dp))
            .background(tileBg)
            .border(
                width = if (selected && !isTemporarilyDisabled) 1.6.dp else 1.dp,
                color = tileBorder,
                shape = RoundedCornerShape(12.dp)
            )
            .semantics {
                if (isTemporarilyDisabled) {
                    disabled()
                    contentDescription = "${mode.labelFr} — bientôt disponible"
                }
            }
            .clickable(enabled = enabled && !isTemporarilyDisabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 7.dp)
            .testTag("salon_game_mode_${mode.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
    ) {
        Icon(
            imageVector = modeIcon,
            contentDescription = mode.labelFr,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = mode.labelFr,
            style = MaterialTheme.typography.labelLarge,
            fontSize = 12.5.sp,
            fontWeight = if (selected && !isTemporarilyDisabled) FontWeight.Bold else FontWeight.SemiBold,
            color = labelColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        if (isTemporarilyDisabled) {
            Text(
                text = "Bientôt",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.5.sp,
                color = TextMuted,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun ExtractionModeSettingsSection(
    config: MatchConfig,
    isGeneratingExtractionZones: Boolean,
    extractionZoneGenStatus: String?,
    onPhaseCountChange: (Int) -> Unit,
    onZoneRadiusChange: (Double) -> Unit,
    onTransitionChange: (Int) -> Unit,
    onHoldChange: (Int) -> Unit,
    onPenaltyModeChange: (ExtractionPenaltyMode) -> Unit,
    onPlacementModeChange: (ExtractionPlacementMode) -> Unit,
    onInterZoneDistanceChange: (Double) -> Unit,
    onGenerateRandomizedZones: () -> Unit,
    onOpenMapPlacement: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val phaseCount = config.extractionPhaseCount.coerceIn(
            MatchLimits.MIN_EXTRACTION_PHASES,
            MatchLimits.MAX_EXTRACTION_PHASES
        )
        SalonSliderSetting(
            icon = Icons.Default.Flag,
            iconTint = TelemetryCyan,
            iconBg = TelemetryCyanContainer,
            title = "Nombre de zones",
            valueText = "$phaseCount phases",
            value = phaseCount.toFloat(),
            range = MatchLimits.MIN_EXTRACTION_PHASES.toFloat()..MatchLimits.MAX_EXTRACTION_PHASES.toFloat(),
            steps = (MatchLimits.MAX_EXTRACTION_PHASES - MatchLimits.MIN_EXTRACTION_PHASES - 1).coerceAtLeast(0),
            enabled = config.isHost,
            onValueChange = { raw ->
                onPhaseCountChange(raw.roundToInt().coerceIn(MatchLimits.MIN_EXTRACTION_PHASES, MatchLimits.MAX_EXTRACTION_PHASES))
            }
        )

        val radiusStops = MatchLimits.EXTRACTION_ZONE_RADIUS_STOPS_METERS
        val radiusIdx = MatchLimits.nearestDoubleStopIndex(radiusStops, config.extractionZoneRadiusMeters)
        SalonSliderSetting(
            icon = Icons.Default.MyLocation,
            iconTint = TelemetryCyan,
            iconBg = TelemetryCyanContainer,
            title = "Taille uniforme des zones",
            valueText = GeoUtils.formatDistance(radiusStops[radiusIdx]),
            value = radiusIdx.toFloat(),
            range = 0f..radiusStops.lastIndex.toFloat(),
            steps = (radiusStops.size - 2).coerceAtLeast(0),
            enabled = config.isHost,
            onValueChange = { raw ->
                val idx = raw.roundToInt().coerceIn(0, radiusStops.lastIndex)
                onZoneRadiusChange(radiusStops[idx])
            }
        )
        Text(
            text = "Même rayon pour toutes les zones (y compris la zone finale) · 3 pings à survivre par zone avant chaque changement.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )

        HorizontalDivider(color = SurfaceBorder)

        val transStops = MatchLimits.EXTRACTION_TRANSITION_STOPS_SECONDS
        val transIdx = MatchLimits.nearestIntStopIndex(transStops, config.extractionTransitionSeconds)
        SalonSliderSetting(
            icon = Icons.Default.DirectionsRun,
            iconTint = TelemetryCyan,
            iconBg = TelemetryCyanContainer,
            title = "Temps de transition",
            valueText = MatchLimits.formatIntervalShort(transStops[transIdx]),
            value = transIdx.toFloat(),
            range = 0f..transStops.lastIndex.toFloat(),
            steps = (transStops.size - 2).coerceAtLeast(0),
            enabled = config.isHost,
            onValueChange = { raw ->
                val idx = raw.roundToInt().coerceIn(0, transStops.lastIndex)
                onTransitionChange(transStops[idx])
            }
        )

        val holdStops = MatchLimits.EXTRACTION_HOLD_STOPS_SECONDS
        val holdIdx = MatchLimits.nearestIntStopIndex(holdStops, config.extractionHoldSeconds)
        SalonSliderSetting(
            icon = Icons.Default.Timer,
            iconTint = SparkGold,
            iconBg = TacticalAmberContainer,
            title = "Maintien extraction finale",
            valueText = if (holdStops[holdIdx] == 0) "Instantané" else MatchLimits.formatIntervalShort(holdStops[holdIdx]),
            value = holdIdx.toFloat(),
            range = 0f..holdStops.lastIndex.toFloat(),
            steps = (holdStops.size - 2).coerceAtLeast(0),
            enabled = config.isHost,
            onValueChange = { raw ->
                val idx = raw.roundToInt().coerceIn(0, holdStops.lastIndex)
                onHoldChange(holdStops[idx])
            }
        )

        HorizontalDivider(color = SurfaceBorder)

        Text(
            text = "Sanction hors zone à la fin d'une transition",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExtractionPenaltyMode.entries.forEach { penalty ->
                val isSelected = config.extractionPenaltyMode == penalty
                val accent = if (penalty == ExtractionPenaltyMode.CONVERT_TO_HUNTER) TacticalAmber else HunterCrimson
                val container = if (penalty == ExtractionPenaltyMode.CONVERT_TO_HUNTER) TacticalAmberContainer else HunterCrimsonContainer
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) container else ElevatedSlate)
                        .border(
                            width = if (isSelected) 1.8.dp else 1.dp,
                            color = if (isSelected) accent else SurfaceBorder,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable(enabled = config.isHost) { onPenaltyModeChange(penalty) }
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .testTag("extraction_penalty_${penalty.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = penalty.labelFr,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSelected) accent else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        HorizontalDivider(color = SurfaceBorder)

        Text(
            text = "Placement des zones",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExtractionPlacementMode.entries.forEach { placement ->
                val isSelected = config.extractionPlacementMode == placement
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) TelemetryCyanContainer else ElevatedSlate)
                        .border(
                            width = if (isSelected) 1.8.dp else 1.dp,
                            color = if (isSelected) TelemetryCyan else SurfaceBorder,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable(enabled = config.isHost) { onPlacementModeChange(placement) }
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .testTag("extraction_placement_${placement.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = placement.labelFr,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSelected) TelemetryCyan else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (config.extractionPlacementMode == ExtractionPlacementMode.RANDOMIZED) {
            val distStops = MatchLimits.EXTRACTION_INTER_ZONE_DISTANCE_STOPS_METERS
            val distIdx = MatchLimits.nearestDoubleStopIndex(distStops, config.extractionInterZoneDistanceMeters)
            SalonSliderSetting(
                icon = Icons.Default.Route,
                iconTint = TelemetryCyan,
                iconBg = TelemetryCyanContainer,
                title = "Distance entre zones",
                valueText = GeoUtils.formatDistance(distStops[distIdx]),
                value = distIdx.toFloat(),
                range = 0f..distStops.lastIndex.toFloat(),
                steps = (distStops.size - 2).coerceAtLeast(0),
                enabled = config.isHost,
                onValueChange = { raw ->
                    val idx = raw.roundToInt().coerceIn(0, distStops.lastIndex)
                    onInterZoneDistanceChange(distStops[idx])
                }
            )
            if (config.isHost) {
                Button(
                    onClick = onGenerateRandomizedZones,
                    enabled = !isGeneratingExtractionZones,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TelemetryCyanContainer,
                        contentColor = TelemetryCyan
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .border(1.dp, TelemetryCyan.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .testTag("extraction_generate_osm_button")
                ) {
                    if (isGeneratingExtractionZones) {
                        CircularProgressIndicator(
                            color = TelemetryCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Analyse des espaces libres (OSM)...", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Icon(Icons.Default.Explore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (config.extractionZones.size >= phaseCount) {
                                "Régénérer zones accessibles (OSM)"
                            } else {
                                "Générer zones accessibles (OSM)"
                            },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            val statusText = extractionZoneGenStatus ?: if (config.extractionZones.size >= phaseCount) {
                "${config.extractionZones.size}/$phaseCount zones vérifiées (sans bâtiment bloquant ni zone inaccessible)."
            } else {
                "Vérifie automatiquement les rues/parcs circulables via OpenStreetMap."
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = if (config.extractionZones.size >= phaseCount) RunnerEmerald else TextSecondary
            )
        } else {
            val placed = config.extractionZones.size
            if (config.isHost) {
                OutlinedButton(
                    onClick = onOpenMapPlacement,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("extraction_open_map_placement")
                ) {
                    Icon(Icons.Default.Map, contentDescription = null, tint = TelemetryCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Placer les zones sur la carte ($placed/$phaseCount)",
                        color = TelemetryCyan,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = if (placed >= phaseCount) {
                    "$placed/$phaseCount zones placées manuellement."
                } else {
                    "Ouvrez la carte pour placer les $phaseCount zones dans l'ordre (la dernière est la zone d'extraction)."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (placed >= phaseCount) RunnerEmerald else TacticalAmber
            )
        }
    }
}

@Composable
private fun GrandHuntModeSettingsSection(
    config: MatchConfig,
    onInitialBlurChange: (Double) -> Unit,
    onStartPingChange: (Int) -> Unit,
    onEndPingChange: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = RunnerEmeraldContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, RunnerEmerald.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.BatterySaver, contentDescription = null, tint = RunnerEmerald, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Éco-batterie",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = RunnerEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                color = HunterCrimsonContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, HunterCrimson.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Radar, contentDescription = null, tint = HunterCrimson, modifier = Modifier.size(16.dp))
                    Text(
                        text = "5 min LIVE final",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = HunterCrimson,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        val blurStops = MatchLimits.GRAND_HUNT_BLUR_STOPS_METERS
        val blurIdx = MatchLimits.nearestDoubleStopIndex(blurStops, config.grandHuntInitialBlurMeters)
        SalonSliderSetting(
            icon = Icons.Default.Radar,
            iconTint = TacticalAmber,
            iconBg = TacticalAmberContainer,
            title = "Flou initial du ping",
            valueText = "±${GeoUtils.formatDistance(blurStops[blurIdx])}",
            value = blurIdx.toFloat(),
            range = 0f..blurStops.lastIndex.toFloat(),
            steps = (blurStops.size - 2).coerceAtLeast(0),
            enabled = config.isHost,
            onValueChange = { raw ->
                val idx = raw.roundToInt().coerceIn(0, blurStops.lastIndex)
                onInitialBlurChange(blurStops[idx])
            }
        )

        val startStops = MatchLimits.GRAND_HUNT_START_PING_STOPS_SECONDS
        val startIdx = MatchLimits.nearestIntStopIndex(startStops, config.grandHuntStartPingSeconds)
        SalonSliderSetting(
            icon = Icons.Default.Visibility,
            iconTint = TacticalAmber,
            iconBg = TacticalAmberContainer,
            title = "Ping au départ (lent)",
            valueText = MatchLimits.formatIntervalShort(startStops[startIdx]),
            value = startIdx.toFloat(),
            range = 0f..startStops.lastIndex.toFloat(),
            steps = (startStops.size - 2).coerceAtLeast(0),
            enabled = config.isHost,
            onValueChange = { raw ->
                val idx = raw.roundToInt().coerceIn(0, startStops.lastIndex)
                onStartPingChange(startStops[idx])
            }
        )

        val endStops = MatchLimits.GRAND_HUNT_END_PING_STOPS_SECONDS
        val endIdx = MatchLimits.nearestIntStopIndex(endStops, config.grandHuntEndPingSeconds)
        SalonSliderSetting(
            icon = Icons.Default.Timer,
            iconTint = HunterCrimson,
            iconBg = HunterCrimsonContainer,
            title = "Ping avant la finale",
            valueText = MatchLimits.formatIntervalShort(endStops[endIdx]),
            value = endIdx.toFloat(),
            range = 0f..endStops.lastIndex.toFloat(),
            steps = (endStops.size - 2).coerceAtLeast(0),
            enabled = config.isHost,
            onValueChange = { raw ->
                val idx = raw.roundToInt().coerceIn(0, endStops.lastIndex)
                onEndPingChange(endStops[idx])
            }
        )

        Text(
            text = "Le rayon de flou rétrécit et le ping s'accélère progressivement. Pendant les 5 dernières minutes, la position des fuyards passe en LIVE éco-batterie.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
    }
}

@Composable
internal fun SalonBoundaryCard(
    config: MatchConfig,
    onOpenEditor: () -> Unit
) {
    val isStormMode = config.gameMode == GameMode.STORM
    val isExtractionMode = config.gameMode == GameMode.EXTRACTION
    val isGrandHuntMode = config.gameMode == GameMode.GRAND_HUNT
    val borderColor = when {
        isStormMode -> StormViolet.copy(alpha = 0.45f)
        isExtractionMode -> TelemetryCyan.copy(alpha = 0.5f)
        isGrandHuntMode -> TacticalAmber.copy(alpha = 0.45f)
        else -> SurfaceBorder
    }

    Surface(
        color = RadarSlate,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(14.dp)
            )
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val boundarySummary = when {
                isExtractionMode -> "${config.extractionPhaseCount} × ${GeoUtils.formatDistance(config.extractionZoneRadiusMeters)}"
                isStormMode -> "Tempête · ${GeoUtils.formatDistance(config.initialRadiusMeters)}"
                config.boundaryMode == PlayBoundaryMode.NONE -> "Non définie"
                config.boundaryMode == PlayBoundaryMode.CIRCLE -> "Rond · ${GeoUtils.formatDistance(config.initialRadiusMeters)}"
                else -> "Polygone · ${config.boundaryPolygon.size} pts"
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = config.isHost, onClick = onOpenEditor)
                    .padding(vertical = 2.dp)
                    .testTag("salon_open_boundary_editor"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    SalonIconBadge(
                        icon = when {
                            isExtractionMode -> Icons.Default.Flag
                            isStormMode -> Icons.Default.Thunderstorm
                            else -> Icons.Default.AddLocationAlt
                        },
                        tint = when {
                            isExtractionMode -> TelemetryCyan
                            isStormMode -> StormViolet
                            isGrandHuntMode && config.boundaryMode != PlayBoundaryMode.NONE -> TacticalAmber
                            config.boundaryMode == PlayBoundaryMode.NONE -> TextSecondary
                            else -> RunnerEmerald
                        },
                        bg = when {
                            isExtractionMode -> TelemetryCyanContainer
                            isStormMode -> StormVioletContainer
                            isGrandHuntMode && config.boundaryMode != PlayBoundaryMode.NONE -> TacticalAmberContainer
                            config.boundaryMode == PlayBoundaryMode.NONE -> ElevatedSlate
                            else -> RunnerEmeraldContainer
                        }
                    )
                    Column {
                        Text(
                            text = when {
                                isExtractionMode -> "Zones d'extraction"
                                isStormMode -> "Cercle de tempête"
                                else -> "Limite de jeu"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = when {
                                isExtractionMode && config.extractionPlacementMode == ExtractionPlacementMode.MANUAL ->
                                    "Placement manuel · ${config.extractionZones.size}/${config.extractionPhaseCount} zones sur la carte"
                                isExtractionMode ->
                                    "Randomisé OSM · espacées de ${GeoUtils.formatDistance(config.extractionInterZoneDistanceMeters)}"
                                isStormMode -> "Cercle rétrécissant obligatoire · centre et rayon réglables"
                                isGrandHuntMode && config.boundaryMode == PlayBoundaryMode.NONE -> "Libre · ou rond jusqu'à 50 km / polygone"
                                config.boundaryMode == PlayBoundaryMode.NONE -> "Sans zone : déplacement libre"
                                else -> "Hors zone : seuls les fuyards sont révélés"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = when {
                            isExtractionMode -> TelemetryCyanContainer
                            isStormMode -> StormVioletContainer
                            isGrandHuntMode && config.boundaryMode != PlayBoundaryMode.NONE -> TacticalAmberContainer
                            else -> ElevatedSlate
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = boundarySummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                isExtractionMode -> TelemetryCyan
                                isStormMode -> StormViolet
                                isGrandHuntMode && config.boundaryMode != PlayBoundaryMode.NONE -> TacticalAmber
                                config.boundaryMode == PlayBoundaryMode.NONE -> TextSecondary
                                else -> RunnerEmerald
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    if (config.isHost) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(
            fontFamily = MonoFontFamily,
            letterSpacing = 0.9.sp,
            fontWeight = FontWeight.Bold
        ),
        color = TextMuted,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
internal fun SalonIconBadge(
    icon: ImageVector,
    tint: Color,
    @Suppress("UNUSED_PARAMETER") bg: Color
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(ElevatedSlate)
            .border(1.dp, SurfaceBorder, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
    }
}

@Composable
internal fun SalonCodePillButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = ElevatedSlate,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .border(1.dp, SurfaceBorder, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
internal fun SalonSliderSetting(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean,
    onValueChange: (Float) -> Unit
) {
    val safeValue = value.coerceIn(range.start, range.endInclusive)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                SalonIconBadge(icon = icon, tint = iconTint, bg = iconBg)
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = ElevatedSlate,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.border(1.dp, SurfaceBorder, RoundedCornerShape(8.dp))
            ) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = iconTint,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }
        Slider(
            value = safeValue,
            enabled = enabled,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps.coerceAtLeast(0),
            colors = SliderDefaults.colors(
                thumbColor = iconTint,
                activeTrackColor = iconTint,
                inactiveTrackColor = ElevatedSlate
            )
        )
    }
}
