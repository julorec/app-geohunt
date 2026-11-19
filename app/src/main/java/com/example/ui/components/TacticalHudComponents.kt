package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.example.domain.GeoUtils
import com.example.domain.LiveMatchState
import com.example.domain.MatchPhase
import com.example.domain.PlayerRole
import com.example.domain.StormShrinkMode
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HunterCrimson
import com.example.ui.theme.HunterCrimsonContainer
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun TopTacticalHud(
    state: LiveMatchState,
    onQuit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val human = state.humanAgent
    val humanRole = human?.role ?: state.config.playerRole
    val roleColor = if (humanRole == PlayerRole.HUNTER) HunterCrimson else RunnerEmerald

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            color = RadarSlate.copy(alpha = 0.94f),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SurfaceBorder, RoundedCornerShape(18.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(roleColor)
                        )
                        Text(
                            text = humanRole.labelFr,
                            style = MaterialTheme.typography.labelMedium,
                            color = roleColor,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Text(
                        text = if (state.phase == MatchPhase.PREPARATION) {
                            GeoUtils.formatDuration(state.headStartRemainingSeconds)
                        } else {
                            GeoUtils.formatDuration(state.remainingSeconds)
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                if (state.phase == MatchPhase.HUNTING) {
                    Surface(
                        color = ElevatedSlate,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("hud_next_ping_badge")
                    ) {
                        Text(
                            text = "Ping ${state.nextPingInSeconds}s",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (state.nextPingInSeconds <= 5) TacticalAmber else TelemetryCyan,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                } else if (state.phase == MatchPhase.PREPARATION) {
                    Surface(
                        color = ElevatedSlate,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "Avance fuyards",
                            style = MaterialTheme.typography.labelMedium,
                            color = TacticalAmber,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                FilledTonalIconButton(
                    onClick = onQuit,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = ElevatedSlate,
                        contentColor = HunterCrimson
                    ),
                    modifier = Modifier.size(48.dp).testTag("quit_match_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Quitter la partie")
                }
            }
        }

        if (state.config.shrinkingZoneEnabled && state.phase == MatchPhase.HUNTING) {
            val stormAccent = Color(0xFFA855F7)
            val stormBg = Color(0xFF28193B).copy(alpha = 0.94f)
            val stormText = when {
                state.config.stormShrinkMode == StormShrinkMode.CONTINUOUS -> {
                    "Tempête continue · Zone ${GeoUtils.formatDistance(state.currentZoneRadiusMeters)}"
                }
                state.isStormWaveShrinking -> {
                    val left = state.stormNextWaveInSeconds ?: 0
                    "Tempête en réduction (${left}s) · ${GeoUtils.formatDistance(state.currentZoneRadiusMeters)}"
                }
                state.stormNextWaveInSeconds != null -> {
                    "Zone ${GeoUtils.formatDistance(state.currentZoneRadiusMeters)} · Vague dans ${GeoUtils.formatDuration(state.stormNextWaveInSeconds)}"
                }
                else -> {
                    "Zone minimale · ${GeoUtils.formatDistance(state.currentZoneRadiusMeters)}"
                }
            }
            Surface(
                color = stormBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .border(1.dp, stormAccent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                    .testTag("hud_storm_status_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Thunderstorm,
                        contentDescription = null,
                        tint = stormAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stormText,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (human?.role == PlayerRole.RUNNER && !human.captured && human.outOfZone) {
            Surface(
                color = HunterCrimsonContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .border(1.5.dp, HunterCrimson.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                    .testTag("hud_out_of_zone_warning")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = HunterCrimson,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Hors zone ! Visible par tous les chasseurs",
                        style = MaterialTheme.typography.labelMedium,
                        color = HunterCrimson,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun ProximityRadarBanner(
    state: LiveMatchState,
    onOpenCaptureCodeDialog: () -> Unit,
    onOpenRunnerCodeDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val human = state.humanAgent ?: return
    val isHunter = human.role == PlayerRole.HUNTER

    Surface(
        color = RadarSlate.copy(alpha = 0.95f),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, SurfaceBorder, RoundedCornerShape(18.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isHunter) "Fuyards restants" else "En jeu",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${state.activeRunnersCount} fuyard(s)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isHunter) TextPrimary else RunnerEmerald,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isHunter) {
                if (state.phase == MatchPhase.HUNTING) {
                    Button(
                        onClick = onOpenCaptureCodeDialog,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HunterCrimson,
                            contentColor = TextPrimary
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("open_capture_code_button")
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = "Attraper",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    Surface(
                        color = ElevatedSlate,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Timer, contentDescription = null, tint = TacticalAmber, modifier = Modifier.size(16.dp))
                            val headStartText = if (state.headStartRemainingSeconds >= 60) {
                                GeoUtils.formatDuration(state.headStartRemainingSeconds)
                            } else {
                                "${state.headStartRemainingSeconds}s"
                            }
                            Text(
                                text = "Avance $headStartText",
                                style = MaterialTheme.typography.labelMedium,
                                color = TacticalAmber,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            } else {
                Button(
                    onClick = onOpenRunnerCodeDialog,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RunnerEmerald,
                        contentColor = ObsidianBg
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("runner_secret_code_button")
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "Mon code",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
