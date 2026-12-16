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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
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
    onShareAppClick: ((Boolean) -> Unit) -> Unit = { it(false) },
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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // 1. Clean Identity & GPS Top Bar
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

            // 2. Compact Matte Topographic Hero Banner
            ManhuntTopoHeroBanner(
                isOnline = isOnline,
                liveGps = liveGps,
                modifier = Modifier.testTag("home_hero_banner")
            )

            // 3. Optional Supabase APK Update Banner
            if (optionalUpdate != null) {
                OptionalUpdateBanner(
                    info = optionalUpdate,
                    onDownloadClick = onDownloadUpdate,
                    onDismiss = onDismissUpdateBanner
                )
            }

            // 4. Offline Sync Notice (only when disconnected)
            if (!isOnline) {
                OfflineSyncNoticeBanner(
                    serverSyncState = serverSyncState,
                    onRetry = onRefreshServerSync
                )
            }

            // 5. Clean Action Hierarchy: Primary Host Card + Secondary Join Button below
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

            // 6. Clean Progression & Ranking Card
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

            // 7. Share App (copy APK download link)
            ShareAppMenuCard(
                onShareAppClick = onShareAppClick,
                modifier = Modifier.testTag("lobby_share_app_button")
            )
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
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onRefreshServerSync)
                .padding(vertical = 2.dp, horizontal = 2.dp)
                .testTag("supabase_status_badge"),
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
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (isConnected) Icons.Default.CloudDone else Icons.Default.CloudOff,
                        contentDescription = serverSyncState.labelFr,
                        tint = if (isConnected) RunnerEmerald else TacticalAmber,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = serverSyncState.labelFr,
                        style = MaterialTheme.typography.labelMedium,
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
        val pillShape = RoundedCornerShape(10.dp)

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
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = gpsText,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.SemiBold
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
    val shape = RoundedCornerShape(14.dp)
    Surface(
        color = TacticalAmberContainer.copy(alpha = 0.72f),
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, TacticalAmber.copy(alpha = 0.35f), shape)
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
    val borderColor = if (enabled) RunnerEmerald.copy(alpha = 0.55f) else SurfaceBorder
    val shape = RoundedCornerShape(14.dp)

    Surface(
        color = container,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 76.dp)
            .border(1.dp, borderColor, shape)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (enabled) RunnerEmerald else ElevatedSlate),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AddCircleOutline,
                    contentDescription = stringResource(R.string.home_host_title),
                    tint = if (enabled) ObsidianBg else TextMuted,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.home_host_title),
                    style = MaterialTheme.typography.titleMedium,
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
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun JoinMatchSecondaryButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (enabled) TextPrimary else TextMuted
    val shape = RoundedCornerShape(14.dp)

    Surface(
        color = RadarSlate,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .border(width = 1.dp, color = SurfaceBorder, shape = shape)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ElevatedSlate)
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = stringResource(R.string.home_join_title),
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = stringResource(R.string.home_join_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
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
    val shape = RoundedCornerShape(14.dp)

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
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = ElevatedSlate,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.border(
                        width = 1.dp,
                        color = SurfaceBorder,
                        shape = RoundedCornerShape(10.dp)
                    )
                ) {
                    Text(
                        text = "Niveau $level",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = TextPrimary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "$xpInLevel / 100 XP",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.home_view_leaderboard_desc),
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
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
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatColumn(
                    value = matchesPlayed.toString(),
                    label = stringResource(R.string.home_stat_matches),
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    modifier = Modifier.height(28.dp),
                    color = SurfaceBorder
                )
                StatColumn(
                    value = matchesWon.toString(),
                    label = stringResource(R.string.home_stat_wins),
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    modifier = Modifier.height(28.dp),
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
                style = MaterialTheme.typography.bodySmall,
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
        verticalArrangement = Arrangement.spacedBy(1.dp)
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
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private enum class ShareCopyFeedback {
    IDLE,
    LOADING,
    COPIED,
    UNAVAILABLE
}

@Composable
private fun ShareAppMenuCard(
    onShareAppClick: ((Boolean) -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    var feedback by remember { mutableStateOf(ShareCopyFeedback.IDLE) }

    LaunchedEffect(feedback) {
        if (feedback == ShareCopyFeedback.COPIED || feedback == ShareCopyFeedback.UNAVAILABLE) {
            delay(2_600L)
            feedback = ShareCopyFeedback.IDLE
        }
    }

    val shape = RoundedCornerShape(14.dp)
    val borderColor = when (feedback) {
        ShareCopyFeedback.COPIED -> RunnerEmerald.copy(alpha = 0.6f)
        ShareCopyFeedback.UNAVAILABLE -> TacticalAmber.copy(alpha = 0.55f)
        else -> SurfaceBorder
    }
    val iconTint = when (feedback) {
        ShareCopyFeedback.COPIED -> RunnerEmerald
        ShareCopyFeedback.UNAVAILABLE -> TacticalAmber
        else -> TelemetryCyan
    }

    Surface(
        color = RadarSlate,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .border(1.dp, borderColor, shape)
            .clip(shape)
            .clickable(enabled = feedback != ShareCopyFeedback.LOADING) {
                feedback = ShareCopyFeedback.LOADING
                onShareAppClick { success ->
                    feedback = if (success) ShareCopyFeedback.COPIED else ShareCopyFeedback.UNAVAILABLE
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ElevatedSlate)
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (feedback == ShareCopyFeedback.COPIED) Icons.Default.Check else Icons.Default.Share,
                    contentDescription = stringResource(R.string.share_app_icon_desc),
                    tint = iconTint,
                    modifier = Modifier.size(19.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = when (feedback) {
                        ShareCopyFeedback.COPIED -> stringResource(R.string.share_app_copied_title)
                        ShareCopyFeedback.LOADING -> stringResource(R.string.share_app_loading)
                        else -> stringResource(R.string.share_app_title)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = when (feedback) {
                        ShareCopyFeedback.COPIED -> RunnerEmerald
                        ShareCopyFeedback.UNAVAILABLE -> TacticalAmber
                        else -> TextPrimary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when (feedback) {
                        ShareCopyFeedback.COPIED -> stringResource(R.string.share_app_copied_subtitle)
                        ShareCopyFeedback.UNAVAILABLE -> stringResource(R.string.share_app_unavailable)
                        else -> stringResource(R.string.share_app_subtitle)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (feedback == ShareCopyFeedback.LOADING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = TelemetryCyan
                )
            } else {
                Icon(
                    imageVector = if (feedback == ShareCopyFeedback.COPIED) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = null,
                    tint = if (feedback == ShareCopyFeedback.COPIED) RunnerEmerald else TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
