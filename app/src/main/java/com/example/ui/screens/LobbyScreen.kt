package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.LeaderboardEntryEntity
import com.example.data.local.PlayerPreferences
import com.example.data.remote.AppReleaseInfo
import com.example.data.remote.ServerSyncState
import com.example.hardware.GpsReading
import com.example.ui.components.PlayerAvatarCircle
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.RunnerEmeraldContainer
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalAmberContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun LobbyScreen(
    preferences: PlayerPreferences,
    userLeaderboardEntry: LeaderboardEntryEntity?,
    userRank: Int?,
    serverSyncState: ServerSyncState,
    hasLocationPermission: Boolean,
    liveGps: GpsReading?,
    onPermissionResult: (Boolean) -> Unit,
    onCenterOnGps: () -> Unit,
    onRefreshServerSync: () -> Unit,
    onOpenHostSalon: () -> Unit,
    onOpenJoinScreen: () -> Unit,
    onOpenLeaderboard: () -> Unit,
    optionalUpdate: AppReleaseInfo? = null,
    onDownloadUpdate: (String) -> Unit = {},
    onDismissUpdateBanner: () -> Unit = {},
    modifier: Modifier = Modifier
) {

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        onPermissionResult(granted)
    }

    val totalPts = userLeaderboardEntry?.totalPoints ?: 0
    val level = (totalPts / 100) + 1
    val xpInLevel = totalPts % 100
    val xpRemaining = 100 - xpInLevel
    val matchesPlayed = userLeaderboardEntry?.matchesPlayed ?: 0
    val matchesWon = userLeaderboardEntry?.wins ?: 0

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Header
            item {
                val isConnected = serverSyncState == ServerSyncState.CONNECTED
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        PlayerAvatarCircle(
                            callsign = preferences.callsign,
                            avatarData = preferences.avatarData,
                            borderColor = RunnerEmerald,
                            size = 48.dp
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Manhunt",
                                style = MaterialTheme.typography.displaySmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "Bienvenue, ${preferences.callsign}",
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onRefreshServerSync)
                                .testTag("supabase_status_badge")
                        ) {
                            Icon(
                                imageVector = if (isConnected) Icons.Default.CloudDone else Icons.Default.CloudOff,
                                contentDescription = serverSyncState.labelFr,
                                tint = if (isConnected) RunnerEmerald else TacticalAmber,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = serverSyncState.labelFr,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isConnected) RunnerEmerald else TacticalAmber
                            )
                        }
                        }
                    }

                    Surface(
                        color = if (liveGps != null) RunnerEmeraldContainer else RadarSlate,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .border(
                                1.dp,
                                if (liveGps != null) RunnerEmerald.copy(alpha = 0.5f) else SurfaceBorder,
                                RoundedCornerShape(20.dp)
                            )
                            .clip(RoundedCornerShape(20.dp))
                            .clickable {
                                if (!hasLocationPermission) {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                } else {
                                    onCenterOnGps()
                                }
                            }
                            .testTag("grant_gps_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (liveGps != null) Icons.Default.GpsFixed else Icons.Default.GpsNotFixed,
                                contentDescription = "Statut GPS",
                                tint = if (liveGps != null) RunnerEmerald else TacticalAmber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = when {
                                    !hasLocationPermission -> "Activer GPS"
                                    liveGps != null -> "GPS ±${liveGps.accuracyMeters.roundToInt()}m"
                                    else -> "GPS..."
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (liveGps != null) RunnerEmerald else TextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Optional update banner when a newer version is available on Supabase
            if (optionalUpdate != null) {
                item {
                    OptionalUpdateBanner(
                        info = optionalUpdate,
                        onDownloadClick = onDownloadUpdate,
                        onDismiss = onDismissUpdateBanner
                    )
                }
            }

            // Online-only notice if Supabase is not connected
            if (serverSyncState != ServerSyncState.CONNECTED) {
                item {
                    Surface(
                        color = TacticalAmberContainer,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, TacticalAmber.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                            .testTag("online_required_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = serverSyncState.labelFr,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TacticalAmber
                                )
                                Text(
                                    text = "Connexion en ligne obligatoire (tous les joueurs sont réels).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                            if (serverSyncState != ServerSyncState.CONNECTING) {
                                Surface(
                                    color = TacticalAmber,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(onClick = onRefreshServerSync)
                                        .testTag("retry_server_sync_button")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Réessayer",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = ObsidianBg,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Host Action Card
            item {
                val isOnline = serverSyncState == ServerSyncState.CONNECTED
                HomeActionCard(
                    title = "Héberger une partie",
                    subtitle = if (isOnline) "Lance une nouvelle chasse en ligne" else "Connexion serveur requise",
                    icon = Icons.Default.AddCircleOutline,
                    accentColor = RunnerEmerald,
                    containerColor = RunnerEmeraldContainer,
                    iconBoxColor = Color(0xFF1C3D28),
                    enabled = isOnline,
                    onClick = onOpenHostSalon,
                    modifier = Modifier.testTag("host_match_card")
                )
            }

            // 3. Join Action Card (No role selection on join — goes straight to Salon)
            item {
                val isOnline = serverSyncState == ServerSyncState.CONNECTED
                HomeActionCard(
                    title = "Rejoindre une partie",
                    subtitle = if (isOnline) "Scanne un QR code ou saisis un code" else "Connexion serveur requise",
                    icon = Icons.AutoMirrored.Filled.Login,
                    accentColor = TacticalAmber,
                    containerColor = TacticalAmberContainer,
                    iconBoxColor = Color(0xFF422814),
                    enabled = isOnline,
                    onClick = onOpenJoinScreen,
                    modifier = Modifier.testTag("join_match_card")
                )
            }

            // 4. Progression & Stats Card
            item {
                Surface(
                    color = RadarSlate,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SurfaceBorder, RoundedCornerShape(22.dp))
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onOpenLeaderboard() }
                        .testTag("home_stats_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = RunnerEmeraldContainer,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.border(
                                    1.dp,
                                    RunnerEmerald.copy(alpha = 0.55f),
                                    RoundedCornerShape(20.dp)
                                )
                            ) {
                                Text(
                                    text = "Niveau $level",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = RunnerEmerald,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "$xpInLevel / 100 XP",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Voir le classement",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { (xpInLevel / 100f).coerceIn(0.03f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = RunnerEmerald,
                            trackColor = ElevatedSlate
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatColumn(
                                value = matchesPlayed.toString(),
                                label = "Parties jouées",
                                modifier = Modifier.weight(1f)
                            )
                            VerticalDivider(
                                modifier = Modifier.height(38.dp),
                                color = SurfaceBorder
                            )
                            StatColumn(
                                value = matchesWon.toString(),
                                label = "Parties gagnées",
                                modifier = Modifier.weight(1f)
                            )
                            VerticalDivider(
                                modifier = Modifier.height(38.dp),
                                color = SurfaceBorder
                            )
                            StatColumn(
                                value = if (userRank != null) "#$userRank" else "#-",
                                label = "Classement",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Text(
                            text = "Encore $xpRemaining XP pour atteindre le niveau ${level + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TacticalAmber,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    containerColor: Color,
    iconBoxColor: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveAccent = if (enabled) accentColor else TextSecondary
    val effectiveContainer = if (enabled) containerColor else RadarSlate
    val effectiveIconBox = if (enabled) iconBoxColor else ElevatedSlate
    Surface(
        color = effectiveContainer,
        shape = RoundedCornerShape(22.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, effectiveAccent.copy(alpha = 0.25f), RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(effectiveIconBox),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = effectiveAccent,
                    modifier = Modifier.size(30.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = effectiveAccent
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = TextSecondary
            )
        }
    }
}

@Composable
private fun StatColumn(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            color = TextPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
