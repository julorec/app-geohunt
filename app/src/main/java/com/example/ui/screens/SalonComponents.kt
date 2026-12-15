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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.RunnerEmeraldContainer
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
            .defaultMinSize(minHeight = 64.dp)
            .clickable(enabled = canHostEdit, onClick = onToggleRole)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("lobby_player_${player.id}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        ) {
            PlayerAvatarCircle(
                callsign = player.callsign,
                avatarData = player.avatarData,
                borderColor = roleAccent,
                size = 46.dp
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = player.callsign,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (player.id == "human") {
                        Text(
                            text = "(toi)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = RunnerEmerald,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (player.isHost) {
                        Surface(
                            color = TacticalAmberContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "Hôte",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = TacticalAmber,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                if (!player.isHost) {
                    val readyColor = if (player.isReady) RunnerEmerald else TacticalAmber
                    val readyBg = if (player.isReady) RunnerEmeraldContainer else TacticalAmberContainer
                    Surface(
                        color = readyBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("player_ready_badge_${player.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (player.isReady) Icons.Default.CheckCircle else Icons.Default.HourglassTop,
                                contentDescription = null,
                                tint = readyColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (player.isReady) "Prêt" else "En attente",
                                style = MaterialTheme.typography.labelMedium,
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

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(
                color = if (player.role == PlayerRole.HUNTER) HunterCrimsonContainer else RunnerEmeraldContainer,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = player.role.labelFr,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = roleAccent,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
            if (canHostEdit) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
            if (canRemove) {
                IconButton(onClick = onRemove, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Retirer",
                        tint = TextMuted,
                        modifier = Modifier.size(20.dp)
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
    val pingStops = MatchLimits.PING_INTERVAL_STOPS
    val pingIndex = MatchLimits.nearestIntStopIndex(pingStops, config.pingIntervalSeconds)

    val durationStops = MatchLimits.DURATION_MINUTES_STOPS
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
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SalonSliderSetting(
                icon = Icons.Default.Visibility,
                iconTint = TacticalAmber,
                iconBg = TacticalAmberContainer,
                title = "Intervalle de révélation",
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

            val durationDisplay = if (durationMin >= 60 && durationMin % 60 == 0) {
                "${durationMin / 60} h"
            } else if (durationMin > 60) {
                "${durationMin / 60}h${(durationMin % 60).toString().padStart(2, '0')}"
            } else {
                "$durationMin min"
            }
            SalonSliderSetting(
                icon = Icons.Default.Timer,
                iconTint = RunnerEmerald,
                iconBg = RunnerEmeraldContainer,
                title = "Durée de la partie",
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
    onGameModeChange: (GameMode) -> Unit,
    onStormShrinkModeChange: (StormShrinkMode) -> Unit,
    onStormWaveIntervalChange: (Int) -> Unit,
    onStormShrinkPercentChange: (Int) -> Unit,
    onStormMinRadiusChange: (Double) -> Unit
) {
    val activeGameMode = config.gameMode
    Surface(
        color = RadarSlate,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GameMode.entries.forEach { mode ->
                    val selected = activeGameMode == mode
                    val (modeIcon, modeAccent, modeContainer) = when (mode) {
                        GameMode.CLASSIC -> Triple(Icons.Default.Shield, RunnerEmerald, RunnerEmeraldContainer)
                        GameMode.ZOMBIE -> Triple(Icons.Default.SwapHoriz, HunterCrimson, HunterCrimsonContainer)
                        GameMode.STORM -> Triple(Icons.Default.Thunderstorm, StormViolet, StormVioletContainer)
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 92.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) modeContainer else ElevatedSlate)
                            .border(
                                width = if (selected) 1.8.dp else 1.dp,
                                color = if (selected) modeAccent else SurfaceBorder,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable(enabled = config.isHost) { onGameModeChange(mode) }
                            .padding(horizontal = 8.dp, vertical = 14.dp)
                            .testTag("salon_game_mode_${mode.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = modeIcon,
                            contentDescription = mode.labelFr,
                            tint = if (selected) modeAccent else TextSecondary,
                            modifier = Modifier.size(26.dp)
                        )
                        Text(
                            text = mode.labelFr,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (selected) modeAccent else TextPrimary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val (activeAccent, activeContainer) = when (activeGameMode) {
                GameMode.CLASSIC -> RunnerEmerald to RunnerEmeraldContainer
                GameMode.ZOMBIE -> HunterCrimson to HunterCrimsonContainer
                GameMode.STORM -> StormViolet to StormVioletContainer
            }
            Surface(
                color = activeContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, activeAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            ) {
                Text(
                    text = activeGameMode.descriptionFr,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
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
            }
        }
    }
}

@Composable
internal fun SalonBoundaryCard(
    config: MatchConfig,
    onOpenEditor: () -> Unit
) {
    val isStormMode = config.gameMode == GameMode.STORM
    Surface(
        color = RadarSlate,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (isStormMode) StormViolet.copy(alpha = 0.45f) else SurfaceBorder,
                shape = RoundedCornerShape(20.dp)
            )
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val boundarySummary = when {
                isStormMode -> "Tempête · ${GeoUtils.formatDistance(config.initialRadiusMeters)}"
                config.boundaryMode == PlayBoundaryMode.NONE -> "Non définie"
                config.boundaryMode == PlayBoundaryMode.CIRCLE -> "Rond · ${GeoUtils.formatDistance(config.initialRadiusMeters)}"
                else -> "Polygone · ${config.boundaryPolygon.size} pts"
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = config.isHost, onClick = onOpenEditor)
                    .padding(vertical = 4.dp)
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
                        icon = if (isStormMode) Icons.Default.Thunderstorm else Icons.Default.AddLocationAlt,
                        tint = when {
                            isStormMode -> StormViolet
                            config.boundaryMode == PlayBoundaryMode.NONE -> TextSecondary
                            else -> RunnerEmerald
                        },
                        bg = when {
                            isStormMode -> StormVioletContainer
                            config.boundaryMode == PlayBoundaryMode.NONE -> ElevatedSlate
                            else -> RunnerEmeraldContainer
                        }
                    )
                    Column {
                        Text(
                            text = if (isStormMode) "Cercle de tempête" else "Limite de jeu",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = when {
                                isStormMode -> "Cercle rétrécissant obligatoire · centre et rayon réglables"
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
                        color = if (isStormMode) StormVioletContainer else ElevatedSlate,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = boundarySummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                isStormMode -> StormViolet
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
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ElevatedSlate)
            .border(1.dp, SurfaceBorder, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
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
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .defaultMinSize(minHeight = 50.dp)
            .border(1.dp, SurfaceBorder, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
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
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = iconTint,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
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
