package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.LeaderboardEntryEntity
import com.example.data.local.PlayerPreferences
import com.example.data.remote.AppReleaseInfo
import com.example.data.remote.ServerSyncState
import com.example.hardware.GpsReading
import com.example.ui.components.ManhuntTopoHeroBanner
import com.example.ui.components.PlayerAvatarCircle
import com.example.ui.components.TopographicScreenBackdrop
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.RunnerEmeraldContainer
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalAmberContainer
import com.example.ui.theme.TextMuted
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

    val isOnline = serverSyncState == ServerSyncState.CONNECTED
    val totalPts = userLeaderboardEntry?.totalPoints ?: 0
    val level = (totalPts / 100) + 1
    val xpInLevel = totalPts % 100
    val xpRemaining = 100 - xpInLevel
    val matchesPlayed = userLeaderboardEntry?.matchesPlayed ?: 0
    val matchesWon = userLeaderboardEntry?.wins ?: 0

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentAlignment = Alignment.TopCenter
    ) {
        TopographicScreenBackdrop()

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Clean Identity & GPS Top Bar
            item {
                HomeIdentityTopBar(
                    callsign = preferences.callsign,
                    avatarData = preferences.avatarData,
                    serverSyncState = serverSyncState,
                    hasLocationPermission = hasLocationPermission,
                    liveGps = liveGps,
                    onRefreshServerSync = onRefreshServerSync,
                    onGpsClick = {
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
                )
            }

            // 2. Matte Topographic Hero Banner
            item {
                ManhuntTopoHeroBanner(
                    isOnline = isOnline,
                    liveGps = liveGps,
                    modifier = Modifier.testTag("home_hero_banner")
                )
            }

            // 3. Optional Supabase APK Update Banner
            if (optionalUpdate != null) {
                item {
                    OptionalUpdateBanner(
                        info = optionalUpdate,
                        onDownloadClick = onDownloadUpdate,
                        onDismiss = onDismissUpdateBanner
                    )
                }
            }

            // 4. Offline Sync Notice (only when disconnected)
            if (!isOnline) {
                item {
                    OfflineSyncNoticeBanner(
                        serverSyncState = serverSyncState,
                        onRetry = onRefreshServerSync
                    )
                }
            }

            // 5. Clean Action Hierarchy: Primary Host Card + Secondary Join Button below
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HostMatchHeroCard(
                        enabled = isOnline,
                        onClick = onOpenHostSalon,
                        modifier = Modifier.testTag("host_match_card")
                    )

                    JoinMatchSecondaryButton(
                        enabled = isOnline,
                        onClick = onOpenJoinScreen,
                        modifier = Modifier.testTag("join_match_card")
                    )
                }
            }

            // 6. Clean Progression & Ranking Card
            item {
                AgentProgressionCard(
                    level = level,
                    xpInLevel = xpInLevel,
                    xpRemaining = xpRemaining,
                    matchesPlayed = matchesPlayed,
                    matchesWon = matchesWon,
                    userRank = userRank,
                    onClick = onOpenLeaderboard,
                    modifier = Modifier.testTag("home_stats_card")
                )
            }
        }
    }
}

@Composable
private fun HomeIdentityTopBar(
    callsign: String,
    avatarData: String?,
    serverSyncState: ServerSyncState,
    hasLocationPermission: Boolean,
    liveGps: GpsReading?,
    onRefreshServerSync: () -> Unit,
    onGpsClick: () -> Unit
) {
    val isConnected = serverSyncState == ServerSyncState.CONNECTED

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PlayerAvatarCircle(
                callsign = callsign,
                avatarData = avatarData,
                borderColor = SurfaceBorder,
                size = 44.dp
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = callsign,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onRefreshServerSync)
                        .padding(vertical = 2.dp, horizontal = 2.dp)
                        .testTag("supabase_status_badge")
                ) {
                    Icon(
                        imageVector = if (isConnected) Icons.Default.CloudDone else Icons.Default.CloudOff,
                        contentDescription = serverSyncState.labelFr,
                        tint = if (isConnected) RunnerEmerald else TacticalAmber,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = serverSyncState.labelFr,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        val hasLock = liveGps != null
        val gpsText = when {
            !hasLocationPermission -> stringResource(R.string.home_gps_enable)
            hasLock -> "GPS ±${liveGps.accuracyMeters.roundToInt()}m"
            else -> stringResource(R.string.home_gps_searching)
        }
        val pillShape = RoundedCornerShape(22.dp)

        Surface(
            color = RadarSlate,
            shape = pillShape,
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .border(width = 1.dp, color = SurfaceBorder, shape = pillShape)
                .clip(pillShape)
                .clickable(onClick = onGpsClick)
                .testTag("grant_gps_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (hasLock) Icons.Default.GpsFixed else Icons.Default.GpsNotFixed,
                    contentDescription = stringResource(R.string.home_gps_status_desc),
                    tint = if (hasLock) RunnerEmerald else TacticalAmber,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = gpsText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Medium
                    ),
                    color = TextPrimary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun OfflineSyncNoticeBanner(
    serverSyncState: ServerSyncState,
    onRetry: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        color = TacticalAmberContainer.copy(alpha = 0.72f),
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, TacticalAmber.copy(alpha = 0.30f), shape)
            .testTag("online_required_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = serverSyncState.labelFr,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TacticalAmber
                )
                Text(
                    text = stringResource(R.string.home_offline_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            if (serverSyncState != ServerSyncState.CONNECTING) {
                val buttonShape = RoundedCornerShape(12.dp)
                Surface(
                    color = TacticalAmber,
                    shape = buttonShape,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(buttonShape)
                        .clickable(onClick = onRetry)
                        .testTag("retry_server_sync_button")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.home_retry_button),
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

@Composable
private fun HostMatchHeroCard(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (enabled) RunnerEmerald else TextMuted
    val container = if (enabled) RunnerEmeraldContainer else RadarSlate
    val borderColor = if (enabled) RunnerEmerald.copy(alpha = 0.22f) else SurfaceBorder
    val shape = RoundedCornerShape(22.dp)

    Surface(
        color = container,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, shape)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (enabled) RunnerEmerald.copy(alpha = 0.14f) else ElevatedSlate),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AddCircleOutline,
                    contentDescription = stringResource(R.string.home_host_title),
                    tint = accent,
                    modifier = Modifier.size(28.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = stringResource(R.string.home_host_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) TextPrimary else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (enabled) {
                        stringResource(R.string.home_host_subtitle)
                    } else {
                        stringResource(R.string.home_server_required)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (enabled) RunnerEmerald.copy(alpha = 0.16f) else ElevatedSlate),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun JoinMatchSecondaryButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (enabled) TacticalAmber else TextMuted
    val shape = RoundedCornerShape(18.dp)

    Surface(
        color = RadarSlate,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 62.dp)
            .border(width = 1.dp, color = SurfaceBorder, shape = shape)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (enabled) TacticalAmberContainer else ElevatedSlate),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = stringResource(R.string.home_join_title),
                    tint = accent,
                    modifier = Modifier.size(21.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.home_join_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) TextPrimary else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (enabled) {
                        stringResource(R.string.home_join_subtitle)
                    } else {
                        stringResource(R.string.home_server_required)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun AgentProgressionCard(
    level: Int,
    xpInLevel: Int,
    xpRemaining: Int,
    matchesPlayed: Int,
    matchesWon: Int,
    userRank: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = (xpInLevel / 100f).coerceIn(0.03f, 1f),
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "xp_progress"
    )
    val shape = RoundedCornerShape(22.dp)

    Surface(
        color = RadarSlate,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, SurfaceBorder, shape)
            .clip(shape)
            .clickable(onClick = onClick)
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
                    color = ElevatedSlate,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.border(
                        width = 1.dp,
                        color = SurfaceBorder,
                        shape = RoundedCornerShape(12.dp)
                    )
                ) {
                    Text(
                        text = "Niveau $level",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = TextPrimary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "$xpInLevel / 100 XP",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoFontFamily
                        ),
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.home_view_leaderboard_desc),
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape),
                color = RunnerEmerald.copy(alpha = 0.85f),
                trackColor = ElevatedSlate
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatColumn(
                    value = matchesPlayed.toString(),
                    label = stringResource(R.string.home_stat_matches),
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    modifier = Modifier.height(34.dp),
                    color = SurfaceBorder
                )
                StatColumn(
                    value = matchesWon.toString(),
                    label = stringResource(R.string.home_stat_wins),
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    modifier = Modifier.height(34.dp),
                    color = SurfaceBorder
                )
                StatColumn(
                    value = if (userRank != null) "#$userRank" else "#-",
                    label = stringResource(R.string.home_stat_rank),
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "Encore $xpRemaining XP avant le niveau ${level + 1}",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun StatColumn(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    valueColor: Color = TextPrimary
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = valueColor,
            maxLines = 1,
            softWrap = false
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
