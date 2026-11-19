package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.GameMode
import com.example.domain.GeoPoint
import com.example.domain.GeoUtils
import com.example.domain.LobbyPlayer
import com.example.domain.MatchConfig
import com.example.domain.MatchQrCodec
import com.example.domain.PlayBoundaryMode
import com.example.domain.PlayerRole
import com.example.domain.SavedPlayZone
import com.example.domain.StormShrinkMode
import com.example.hardware.GpsReading
import com.example.hardware.OsmTileManager
import com.example.hardware.QrCodeUtils
import com.example.ui.components.PlayBoundaryEditorMap
import com.example.ui.components.PlayerAvatarCircle
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HunterCrimson
import com.example.ui.theme.HunterCrimsonContainer
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.RunnerEmeraldContainer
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
fun SalonScreen(
    config: MatchConfig,
    savedPlayZones: List<SavedPlayZone>,
    liveGps: GpsReading?,
    tileManager: OsmTileManager,
    osmTilesEnabled: Boolean,
    syncStatusMessage: String? = null,
    isServerConnected: Boolean = true,
    onBack: () -> Unit,
    onTogglePlayerRole: (String) -> Unit,
    onToggleReady: () -> Unit,
    onShuffleRoles: () -> Unit,
    onRemovePlayer: (String) -> Unit,
    onPingIntervalChange: (Int) -> Unit,
    onDurationChange: (Int) -> Unit,
    onHeadStartChange: (Int) -> Unit,
    onGameModeChange: (GameMode) -> Unit,
    onStormShrinkModeChange: (StormShrinkMode) -> Unit = {},
    onStormWaveIntervalChange: (Int) -> Unit = {},
    onStormShrinkPercentChange: (Int) -> Unit = {},
    onStormMinRadiusChange: (Double) -> Unit = {},
    onBoundaryModeChange: (PlayBoundaryMode) -> Unit,
    onBoundaryCenterChange: (GeoPoint) -> Unit,
    onRadiusChange: (Double) -> Unit,
    onAddPolygonVertex: (GeoPoint) -> Unit,
    onUndoPolygonVertex: () -> Unit,
    onClearPolygon: () -> Unit,
    onApplySavedPlayZone: (SavedPlayZone) -> Unit,
    onGenerateNewSessionCode: () -> Unit,
    onLaunchMatch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showQrScreen by remember { mutableStateOf(false) }
    var showBoundaryScreen by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }

    val formattedCode = config.sessionCode.toCharArray().joinToString(" ")
    val polygonIncomplete = config.boundaryMode == PlayBoundaryMode.POLYGON && config.boundaryPolygon.size < 3
    val canHostStart = isServerConnected && config.hasValidTeams && config.allGuestsReady && !polygonIncomplete

    BackHandler {
        when {
            showBoundaryScreen -> showBoundaryScreen = false
            showQrScreen -> showQrScreen = false
            else -> onBack()
        }
    }

    Box(modifier = modifier.fillMaxSize().background(ObsidianBg)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBg),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Header: <- Salon
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(52.dp).testTag("salon_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour",
                            tint = TextPrimary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Column {
                        Text(
                            text = if (config.isHost) "Salon" else "Salon de ${config.hostCallsign}",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!config.isHost) {
                            Text(
                                text = "Rôle : ${config.playerRole.labelFr}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (config.playerRole == PlayerRole.HUNTER) HunterCrimson else RunnerEmerald,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (!config.isHost) {
                    Surface(
                        color = ElevatedSlate,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                            Text(
                                text = "Invité",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            if (!syncStatusMessage.isNullOrBlank()) {
                Surface(
                    color = ElevatedSlate,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 620.dp)
                        .padding(horizontal = 16.dp, vertical = 2.dp)
                        .border(1.dp, SurfaceBorder, RoundedCornerShape(12.dp))
                ) {
                    Text(
                        text = syncStatusMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = TelemetryCyan,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Code de la partie
                item {
                    SectionLabel("Code de la partie")
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = RadarSlate,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, SurfaceBorder, RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = formattedCode,
                                fontSize = 34.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary,
                                letterSpacing = 2.5.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SalonCodePillButton(
                                    icon = Icons.Default.QrCode2,
                                    label = "QR",
                                    onClick = { showQrScreen = true },
                                    modifier = Modifier.weight(1f).testTag("salon_open_qr_button")
                                )
                                SalonCodePillButton(
                                    icon = Icons.Default.ContentCopy,
                                    label = if (copiedFeedback) "Copié !" else "Copier",
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("Code Manhunt", config.sessionCode))
                                        copiedFeedback = true
                                    },
                                    modifier = Modifier.weight(1f).testTag("salon_copy_code_button")
                                )
                                if (config.isHost) {
                                    SalonCodePillButton(
                                        icon = Icons.Default.Refresh,
                                        label = "Nouveau",
                                        onClick = {
                                            copiedFeedback = false
                                            onGenerateNewSessionCode()
                                        },
                                        modifier = Modifier.weight(1f).testTag("refresh_qr_code")
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Joueurs (Attribution des rôles par l'hôte + Statut Prêt + Mélanger)
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            SectionLabel("Joueurs (${config.lobbyPlayers.size})")
                            Text(
                                text = if (config.isHost) {
                                    "Appuyez sur un joueur pour changer son rôle"
                                } else {
                                    "L'hôte lance quand tout le monde est prêt"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                        if (config.isHost) {
                            Surface(
                                color = ElevatedSlate,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onShuffleRoles)
                                    .testTag("salon_shuffle_roles_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.Shuffle, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                                    Text("Mélanger", style = MaterialTheme.typography.labelLarge, color = TextPrimary, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    Surface(
                        color = RadarSlate,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, SurfaceBorder, RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            config.lobbyPlayers.forEachIndexed { index, player ->
                                LobbyPlayerRow(
                                    player = player,
                                    canHostEdit = config.isHost,
                                    canRemove = config.isHost && !player.isHost && config.lobbyPlayers.size > 1,
                                    onToggleRole = { onTogglePlayerRole(player.id) },
                                    onRemove = { onRemovePlayer(player.id) }
                                )
                                if (index < config.lobbyPlayers.lastIndex) {
                                    HorizontalDivider(
                                        color = SurfaceBorder,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    )
                                }
                            }

                            if (config.lobbyPlayers.size < 2) {
                                HorizontalDivider(
                                    color = SurfaceBorder,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                                Text(
                                    text = "Partagez le code ou le QR code pour inviter d'autres joueurs réels.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                }

                // 3. Réglages de la partie
                item {
                    SectionLabel("Réglages de la partie")
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = RadarSlate,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, SurfaceBorder, RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            SalonSliderSetting(
                                icon = Icons.Default.Visibility,
                                iconTint = TacticalAmber,
                                iconBg = TacticalAmberContainer,
                                title = "Intervalle de révélation",
                                valueText = if (config.pingIntervalSeconds >= 60 && config.pingIntervalSeconds % 60 == 0) {
                                    "${config.pingIntervalSeconds / 60}m"
                                } else {
                                    "${config.pingIntervalSeconds}s"
                                },
                                value = config.pingIntervalSeconds.toFloat(),
                                range = 15f..120f,
                                steps = 6,
                                enabled = config.isHost,
                                onValueChange = { onPingIntervalChange(((it / 15f).roundToInt() * 15).coerceIn(15, 120)) }
                            )

                            HorizontalDivider(color = SurfaceBorder)

                            SalonSliderSetting(
                                icon = Icons.Default.Timer,
                                iconTint = RunnerEmerald,
                                iconBg = RunnerEmeraldContainer,
                                title = "Durée de la partie",
                                valueText = "${config.durationSeconds / 60} min",
                                value = (config.durationSeconds / 60).toFloat(),
                                range = 5f..30f,
                                steps = 4,
                                enabled = config.isHost,
                                onValueChange = { onDurationChange(((it / 5f).roundToInt() * 5).coerceIn(5, 30)) }
                            )

                            HorizontalDivider(color = SurfaceBorder)

                            val headStartDisplay = when {
                                config.headStartSeconds == 0 -> "0s"
                                config.headStartSeconds < 60 -> "${config.headStartSeconds}s"
                                config.headStartSeconds % 60 == 0 -> "${config.headStartSeconds / 60} min"
                                else -> "${config.headStartSeconds / 60}m ${config.headStartSeconds % 60}s"
                            }
                            SalonSliderSetting(
                                icon = Icons.Default.DirectionsRun,
                                iconTint = TelemetryCyan,
                                iconBg = TelemetryCyanContainer,
                                title = "Avance",
                                valueText = headStartDisplay,
                                value = config.headStartSeconds.coerceIn(0, 180).toFloat(),
                                range = 0f..180f,
                                steps = 17,
                                enabled = config.isHost,
                                onValueChange = { onHeadStartChange(((it / 10f).roundToInt() * 10).coerceIn(0, 180)) }
                            )
                        }
                    }
                }

                // 4. Mode de jeu (Classique, Zombie, Tempête)
                item {
                    val activeGameMode = config.gameMode
                    val stormAccent = Color(0xFFA855F7)
                    val stormContainer = Color(0xFF28193B)

                    SectionLabel("Mode de jeu")
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = RadarSlate,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, SurfaceBorder, RoundedCornerShape(20.dp))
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
                                        GameMode.STORM -> Triple(Icons.Default.Thunderstorm, stormAccent, stormContainer)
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
                                GameMode.STORM -> stormAccent to stormContainer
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
                                                    .background(if (isSelected) stormContainer else ElevatedSlate)
                                                    .border(
                                                        width = if (isSelected) 1.8.dp else 1.dp,
                                                        color = if (isSelected) stormAccent else SurfaceBorder,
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
                                                    color = if (isSelected) stormAccent else TextPrimary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }

                                    if (config.stormShrinkMode == StormShrinkMode.WAVES) {
                                        val waveSec = config.stormWaveIntervalSeconds.coerceIn(30, 300)
                                        val waveLabel = when {
                                            waveSec < 60 -> "${waveSec}s"
                                            waveSec % 60 == 0 -> "${waveSec / 60} min"
                                            else -> "${waveSec / 60}m ${waveSec % 60}s"
                                        }
                                        SalonSliderSetting(
                                            icon = Icons.Default.Timer,
                                            iconTint = stormAccent,
                                            iconBg = stormContainer,
                                            title = "Délai entre vagues",
                                            valueText = waveLabel,
                                            value = waveSec.toFloat(),
                                            range = 30f..300f,
                                            steps = 17,
                                            enabled = config.isHost,
                                            onValueChange = { raw ->
                                                val snapped = ((raw / 15f).roundToInt() * 15).coerceIn(30, 300)
                                                onStormWaveIntervalChange(snapped)
                                            }
                                        )
                                        Text(
                                            text = "Chaque vague rétrécit la zone pendant 1 min, puis attend ce délai avant la suivante.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary
                                        )

                                        HorizontalDivider(color = SurfaceBorder)

                                        val pct = config.stormShrinkPercentPerWave.coerceIn(5, 30)
                                        SalonSliderSetting(
                                            icon = Icons.Default.Thunderstorm,
                                            iconTint = stormAccent,
                                            iconBg = stormContainer,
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

                                    val maxMinRadius = (config.initialRadiusMeters - 50.0)
                                        .coerceIn(75.0, 1000.0)
                                    val snappedMaxMin = ((maxMinRadius / 25.0).toInt() * 25.0).coerceAtLeast(75.0)
                                    val currentMinRadius = config.stormMinRadiusMeters.coerceIn(50.0, snappedMaxMin)
                                    val minRadiusSteps = (((snappedMaxMin - 50.0) / 25.0).roundToInt() - 1).coerceAtLeast(0)

                                    SalonSliderSetting(
                                        icon = Icons.Default.MyLocation,
                                        iconTint = stormAccent,
                                        iconBg = stormContainer,
                                        title = "Taille minimale de zone",
                                        valueText = GeoUtils.formatDistance(currentMinRadius),
                                        value = currentMinRadius.toFloat(),
                                        range = 50f..snappedMaxMin.toFloat(),
                                        steps = minRadiusSteps,
                                        enabled = config.isHost,
                                        onValueChange = { raw ->
                                            val snapped = ((raw / 25f).roundToInt() * 25.0).coerceIn(50.0, snappedMaxMin)
                                            onStormMinRadiusChange(snapped)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Zone de jeu
                item {
                    val isStormMode = config.gameMode == GameMode.STORM
                    val stormAccent = Color(0xFFA855F7)
                    val stormContainer = Color(0xFF28193B)

                    SectionLabel("Zone de jeu")
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = RadarSlate,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (isStormMode) 1.dp else 1.dp,
                                color = if (isStormMode) stormAccent.copy(alpha = 0.45f) else SurfaceBorder,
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
                                    .clickable(enabled = config.isHost) { showBoundaryScreen = true }
                                    .padding(vertical = 4.dp)
                                    .testTag("salon_open_boundary_editor"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                ) {
                                    SalonIconBadge(
                                        icon = if (isStormMode) Icons.Default.Thunderstorm else Icons.Default.AddLocationAlt,
                                        tint = when {
                                            isStormMode -> stormAccent
                                            config.boundaryMode == PlayBoundaryMode.NONE -> TextSecondary
                                            else -> RunnerEmerald
                                        },
                                        bg = when {
                                            isStormMode -> stormContainer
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
                                        color = if (isStormMode) stormContainer else ElevatedSlate,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            text = boundarySummary,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = when {
                                                isStormMode -> stormAccent
                                                config.boundaryMode == PlayBoundaryMode.NONE -> TextSecondary
                                                else -> RunnerEmerald
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                    if (config.isHost) {
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TextSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Sticky Bottom CTA: Hôte -> Lancer la partie (uniquement quand tout le monde est prêt), Invité -> Je suis prêt
            Surface(
                color = ObsidianBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .border(1.dp, SurfaceBorder)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (config.isHost) {
                        val guestsCount = config.nonHostPlayers.size
                        val readyCount = config.nonHostPlayers.count { it.isReady }
                        val hostNotice = when {
                            !isServerConnected -> "Connexion au serveur Supabase requise pour jouer en ligne."
                            !config.hasValidTeams -> "Il faut au moins 1 chasseur et 1 fuyard réels dans le salon."
                            !config.allGuestsReady -> "En attente que tous les joueurs soient prêts ($readyCount/$guestsCount)."
                            polygonIncomplete -> "Ajoutez au moins 3 sommets dans Limite de jeu pour le polygone."
                            else -> null
                        }
                        if (hostNotice != null) {
                            Text(
                                text = hostNotice,
                                style = MaterialTheme.typography.bodySmall,
                                color = TacticalAmber,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Button(
                            onClick = onLaunchMatch,
                            enabled = canHostStart,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RunnerEmerald,
                                contentColor = ObsidianBg,
                                disabledContainerColor = ElevatedSlate,
                                disabledContentColor = TextMuted
                            ),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 60.dp)
                                .testTag("launch_hunt_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Lancer la partie",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    } else {
                        val amIReady = config.amIReady
                        Text(
                            text = if (amIReady) {
                                "Vous êtes prêt · En attente du lancement par ${config.hostCallsign}."
                            } else {
                                "Confirmez lorsque vous êtes prêt à commencer."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (amIReady) RunnerEmerald else TextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = onToggleReady,
                            enabled = isServerConnected,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (amIReady) ElevatedSlate else RunnerEmerald,
                                contentColor = if (amIReady) RunnerEmerald else ObsidianBg,
                                disabledContainerColor = ElevatedSlate,
                                disabledContentColor = TextMuted
                            ),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 60.dp)
                                .testTag("guest_ready_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (amIReady) Icons.Default.CheckCircle else Icons.Default.HourglassTop,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (amIReady) "Prêt · Annuler" else "Je suis prêt",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        // Full-Screen QR Code Overlay (No Popup Dialog)
        if (showQrScreen) {
            SalonQrFullScreen(
                config = config,
                onCopyCode = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Code Manhunt", config.sessionCode))
                    copiedFeedback = true
                },
                copiedFeedback = copiedFeedback,
                onClose = { showQrScreen = false }
            )
        }

        // Full-Screen Zone Editor (No Tiny Bottom Sheet)
        if (showBoundaryScreen) {
            FullScreenPlayBoundaryEditor(
                config = config,
                savedPlayZones = savedPlayZones,
                liveGps = liveGps,
                tileManager = tileManager,
                osmTilesEnabled = osmTilesEnabled,
                onModeSelected = onBoundaryModeChange,
                onCenterSelected = onBoundaryCenterChange,
                onRadiusChanged = onRadiusChange,
                onAddPolygonVertex = onAddPolygonVertex,
                onUndoPolygonVertex = onUndoPolygonVertex,
                onClearPolygon = onClearPolygon,
                onApplySavedZone = onApplySavedPlayZone,
                onDone = { showBoundaryScreen = false }
            )
        }
    }
}

@Composable
private fun LobbyPlayerRow(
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
            modifier = Modifier.weight(1f).padding(end = 8.dp)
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
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(22.dp))
            }
            if (canRemove) {
                IconButton(onClick = onRemove, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Retirer", tint = TextMuted, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun SalonQrFullScreen(
    config: MatchConfig,
    copiedFeedback: Boolean,
    onCopyCode: () -> Unit,
    onClose: () -> Unit
) {
    val qrPayload = remember(config) { MatchQrCodec.encode(config) }
    val qrBitmap = remember(qrPayload) { QrCodeUtils.generateQrBitmap(qrPayload, 540) }

    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Fermer", tint = TextPrimary)
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "QR Code du salon",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(24.dp))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    if (qrBitmap != null) {
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.size(240.dp)
                        ) {
                            Image(
                                bitmap = qrBitmap,
                                contentDescription = "QR Code du salon ${config.sessionCode}",
                                modifier = Modifier.fillMaxSize().padding(14.dp)
                            )
                        }
                    }
                    Text(
                        text = config.sessionCode.toCharArray().joinToString(" "),
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = RunnerEmerald,
                        letterSpacing = 3.sp
                    )
                    Text(
                        text = "Un ami qui scanne ce QR code ou saisit le code rejoint immédiatement ce salon.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    OutlinedButton(
                        onClick = onCopyCode,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp), tint = TextPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (copiedFeedback) "Code copié !" else "Copier le code",
                            color = TextPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        Surface(
            color = ObsidianBg,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Button(
                onClick = onClose,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RunnerEmerald, contentColor = ObsidianBg),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp)
            ) {
                Text("Fermer", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun FullScreenPlayBoundaryEditor(
    config: MatchConfig,
    savedPlayZones: List<SavedPlayZone>,
    liveGps: GpsReading?,
    tileManager: OsmTileManager,
    osmTilesEnabled: Boolean,
    onModeSelected: (PlayBoundaryMode) -> Unit,
    onCenterSelected: (GeoPoint) -> Unit,
    onRadiusChanged: (Double) -> Unit,
    onAddPolygonVertex: (GeoPoint) -> Unit,
    onUndoPolygonVertex: () -> Unit,
    onClearPolygon: () -> Unit,
    onApplySavedZone: (SavedPlayZone) -> Unit,
    onDone: () -> Unit
) {
    BackHandler(onBack = onDone)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("fullscreen_boundary_editor")
    ) {
        // Top Header & Mode Selector
        Surface(
            color = RadarSlate,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SurfaceBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDone) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Fermer", tint = TextPrimary)
                        }
                        Text(
                            text = "Zone de jeu",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }

                    if (liveGps != null && config.boundaryMode != PlayBoundaryMode.NONE) {
                        OutlinedButton(
                            onClick = { onCenterSelected(liveGps.point) },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 42.dp)
                        ) {
                            Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp), tint = TelemetryCyan)
                            Spacer(Modifier.width(6.dp))
                            Text("Mon GPS", style = MaterialTheme.typography.labelLarge, color = TextPrimary, maxLines = 1, softWrap = false)
                        }
                    }
                }

                val isStormMode = config.gameMode == GameMode.STORM
                val availableBoundaryModes = if (isStormMode) {
                    listOf(PlayBoundaryMode.CIRCLE)
                } else {
                    PlayBoundaryMode.entries
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    availableBoundaryModes.forEach { mode ->
                        FilterChip(
                            selected = config.boundaryMode == mode,
                            onClick = { onModeSelected(mode) },
                            label = {
                                Text(
                                    text = if (isStormMode) "Rond (Tempête)" else mode.labelFr,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = if (isStormMode) Color(0xFF28193B) else RunnerEmeraldContainer,
                                selectedLabelColor = if (isStormMode) Color(0xFFA855F7) else RunnerEmerald
                            ),
                            modifier = Modifier.testTag("boundary_mode_${mode.name.lowercase()}")
                        )
                    }
                    if (isStormMode) {
                        Text(
                            text = "Zone circulaire obligatoire · rayon réglable",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val filteredSavedZones = if (isStormMode) {
                    savedPlayZones.filter { it.boundaryMode == PlayBoundaryMode.CIRCLE }
                } else {
                    savedPlayZones
                }
                if (filteredSavedZones.isNotEmpty() && config.boundaryMode != PlayBoundaryMode.NONE) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        items(filteredSavedZones, key = { it.id }) { zone ->
                            FilterChip(
                                selected = config.arenaName == zone.name,
                                onClick = { onApplySavedZone(zone) },
                                label = { Text(zone.name, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }
            }
        }

        // Full-Screen Map Workspace
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            PlayBoundaryEditorMap(
                boundaryMode = config.boundaryMode,
                center = config.center,
                radiusMeters = config.initialRadiusMeters,
                polygonVertices = config.boundaryPolygon,
                tileManager = tileManager,
                osmTilesEnabled = osmTilesEnabled,
                onMapTap = { pt ->
                    if (config.boundaryMode == PlayBoundaryMode.CIRCLE) {
                        onCenterSelected(pt)
                    } else if (config.boundaryMode == PlayBoundaryMode.POLYGON) {
                        onAddPolygonVertex(pt)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Subtle floating instruction banner at top of map
            Surface(
                color = ObsidianBg.copy(alpha = 0.88f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(12.dp))
            ) {
                val hint = when (config.boundaryMode) {
                    PlayBoundaryMode.NONE -> "Mode libre : aucune zone définie sur la carte."
                    PlayBoundaryMode.CIRCLE -> "Tapez sur la carte pour placer le centre du rond."
                    PlayBoundaryMode.POLYGON -> "Tapez pour ajouter les sommets (${config.boundaryPolygon.size}/3 min)."
                }
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (config.boundaryMode == PlayBoundaryMode.NONE) TextSecondary else TelemetryCyan,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        // Bottom Controls Bar
        Surface(
            color = RadarSlate,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SurfaceBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (config.boundaryMode == PlayBoundaryMode.CIRCLE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Rayon de la zone", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Text(
                            text = GeoUtils.formatDistance(config.initialRadiusMeters),
                            style = MaterialTheme.typography.titleMedium,
                            color = RunnerEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = config.initialRadiusMeters.toFloat(),
                        onValueChange = { onRadiusChanged(((it / 25f).roundToInt() * 25.0).coerceIn(100.0, 2000.0)) },
                        valueRange = 100f..2000f,
                        colors = SliderDefaults.colors(
                            thumbColor = RunnerEmerald,
                            activeTrackColor = RunnerEmerald
                        ),
                        modifier = Modifier.testTag("custom_circle_radius_slider")
                    )
                } else if (config.boundaryMode == PlayBoundaryMode.POLYGON) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onUndoPolygonVertex,
                            enabled = config.boundaryPolygon.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Annuler point", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onClearPolygon,
                            enabled = config.boundaryPolygon.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Effacer tracé", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                Button(
                    onClick = onDone,
                    colors = ButtonDefaults.buttonColors(containerColor = RunnerEmerald, contentColor = ObsidianBg),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 58.dp)
                        .testTag("confirm_boundary_button")
                ) {
                    Text(
                        text = "Valider la limite",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = TextSecondary,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun SalonIconBadge(
    icon: ImageVector,
    tint: Color,
    bg: Color
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun SalonCodePillButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = ElevatedSlate,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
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
private fun SalonSliderSetting(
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
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                SalonIconBadge(icon = icon, tint = iconTint, bg = iconBg)
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
            }
            Surface(
                color = ElevatedSlate,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.titleSmall,
                    color = iconTint,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
        Slider(
            value = value,
            enabled = enabled,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = iconTint,
                activeTrackColor = iconTint,
                inactiveTrackColor = ElevatedSlate
            )
        )
    }
}
