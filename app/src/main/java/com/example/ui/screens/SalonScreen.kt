package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.domain.ExtractionPenaltyMode
import com.example.domain.ExtractionPlacementMode
import com.example.domain.GameMode
import com.example.domain.GeoPoint
import com.example.domain.GeoUtils
import com.example.domain.MatchConfig
import com.example.domain.MatchLimits
import com.example.domain.PlayBoundaryMode
import com.example.domain.PlayerRole
import com.example.domain.SavedPlayZone
import com.example.domain.StormShrinkMode
import com.example.hardware.GpsReading
import com.example.hardware.OsmTileManager
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HunterCrimson
import com.example.ui.theme.HunterCrimsonContainer
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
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
import kotlinx.coroutines.delay

@Composable
fun SalonScreen(
    config: MatchConfig,
    savedPlayZones: List<SavedPlayZone>,
    liveGps: GpsReading?,
    tileManager: OsmTileManager,
    osmTilesEnabled: Boolean,
    syncStatusMessage: String? = null,
    isServerConnected: Boolean = true,
    isGeneratingExtractionZones: Boolean = false,
    extractionZoneGenStatus: String? = null,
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
    onExtractionPhaseCountChange: (Int) -> Unit = {},
    onExtractionZoneRadiusChange: (Double) -> Unit = {},
    onExtractionTransitionChange: (Int) -> Unit = {},
    onExtractionHoldChange: (Int) -> Unit = {},
    onExtractionPenaltyModeChange: (ExtractionPenaltyMode) -> Unit = {},
    onExtractionPlacementModeChange: (ExtractionPlacementMode) -> Unit = {},
    onExtractionInterZoneDistanceChange: (Double) -> Unit = {},
    onAddManualExtractionZone: (GeoPoint) -> Unit = {},
    onUndoManualExtractionZone: () -> Unit = {},
    onClearManualExtractionZones: () -> Unit = {},
    onGenerateRandomizedExtractionZones: () -> Unit = {},
    onGrandHuntInitialBlurChange: (Double) -> Unit = {},
    onGrandHuntStartPingChange: (Int) -> Unit = {},
    onGrandHuntEndPingChange: (Int) -> Unit = {},
    onBoundaryModeChange: (PlayBoundaryMode) -> Unit,
    onBoundaryCenterChange: (GeoPoint) -> Unit,
    onRadiusChange: (Double) -> Unit,
    onAddPolygonVertex: (GeoPoint) -> Unit,
    onUndoPolygonVertex: () -> Unit,
    onClearPolygon: () -> Unit,
    onApplySavedPlayZone: (SavedPlayZone) -> Unit,
    onGenerateNewSessionCode: () -> Unit,
    onLaunchMatch: () -> Unit,
    onRetrySync: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Salon (Code + Joueurs), 1 = Réglages
    var showQrScreen by rememberSaveable { mutableStateOf(false) }
    var showBoundaryScreen by rememberSaveable { mutableStateOf(false) }
    var showLeaveConfirmDialog by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(2_500L)
            copiedFeedback = false
        }
    }

    val copySessionCode = remember(context, config.sessionCode) {
        {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("Code Manhunt", config.sessionCode))
                copiedFeedback = true
            }
        }
    }

    val formattedCode = remember(config.sessionCode) {
        config.sessionCode.toCharArray().joinToString(" ")
    }
    val polygonIncomplete = config.boundaryMode == PlayBoundaryMode.POLYGON && config.boundaryPolygon.size < 3
    val manualExtractionIncomplete = config.gameMode == GameMode.EXTRACTION &&
        config.extractionPlacementMode == ExtractionPlacementMode.MANUAL &&
        config.extractionZones.size < config.extractionPhaseCount
    val canHostStart = isServerConnected &&
        config.hasValidTeams &&
        config.allGuestsReady &&
        !polygonIncomplete &&
        !manualExtractionIncomplete
    val hunterCount = remember(config.lobbyPlayers) { config.lobbyPlayers.count { it.role == PlayerRole.HUNTER } }
    val runnerCount = remember(config.lobbyPlayers) { config.lobbyPlayers.count { it.role == PlayerRole.RUNNER } }

    val requestLeaveSalon = {
        if (config.lobbyPlayers.size >= 2) {
            showLeaveConfirmDialog = true
        } else {
            onBack()
        }
    }

    BackHandler {
        when {
            showLeaveConfirmDialog -> showLeaveConfirmDialog = false
            showBoundaryScreen -> showBoundaryScreen = false
            showQrScreen -> showQrScreen = false
            selectedTab != 0 -> selectedTab = 0
            else -> requestLeaveSalon()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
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
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    IconButton(onClick = requestLeaveSalon, modifier = Modifier.size(48.dp).testTag("salon_back_button")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour",
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Column {
                        Text(
                            text = if (config.isHost) "Salon" else "Salon de ${config.hostCallsign}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!config.isHost) {
                            Text(
                                text = "Rôle : ${config.playerRole.labelFr}",
                                style = MaterialTheme.typography.bodySmall,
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
                        modifier = Modifier.padding(end = 8.dp)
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

            // Segmented Switcher: Salon (Code & Joueurs) | Réglages (Mode, Timers, Zone)
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .padding(horizontal = 14.dp, vertical = 2.dp)
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SalonSegmentTab(
                        icon = Icons.Default.Groups,
                        label = "Salon (${config.lobbyPlayers.size})",
                        selected = selectedTab == 0,
                        badgeDotColor = if (!config.hasValidTeams) TacticalAmber else null,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("salon_tab_roster")
                    )
                    SalonSegmentTab(
                        icon = Icons.Default.Tune,
                        label = "Réglages",
                        selected = selectedTab == 1,
                        badgeDotColor = if (polygonIncomplete || manualExtractionIncomplete) HunterCrimson else null,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("salon_tab_settings")
                    )
                }
            }

            if (!syncStatusMessage.isNullOrBlank()) {
                val isSyncError = !isServerConnected
                Surface(
                    color = if (isSyncError) HunterCrimsonContainer.copy(alpha = 0.65f) else ElevatedSlate,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 620.dp)
                        .padding(horizontal = 14.dp, vertical = 2.dp)
                        .border(
                            1.dp,
                            if (isSyncError) HunterCrimson.copy(alpha = 0.55f) else SurfaceBorder,
                            RoundedCornerShape(10.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = if (isSyncError && config.isHost) 4.dp else 10.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = syncStatusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSyncError) TextPrimary else TelemetryCyan,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 2.dp)
                        )
                        if (isSyncError && config.isHost) {
                            TextButton(
                                onClick = onRetrySync,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("salon_retry_sync_button")
                            ) {
                                Text(
                                    text = "Réessayer",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TacticalAmber,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selectedTab == 0) {
                    // 1. Code de la partie (compact & lisible)
                    item(key = "session_code") {
                        Surface(
                            color = RadarSlate,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "CODE SALON",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = TextMuted,
                                        letterSpacing = 0.9.sp
                                    )
                                    Text(
                                        text = formattedCode,
                                        fontFamily = MonoFontFamily,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = TextPrimary,
                                        letterSpacing = 2.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    SalonCodePillButton(
                                        icon = Icons.Default.QrCode2,
                                        label = "QR",
                                        onClick = { showQrScreen = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("salon_open_qr_button")
                                    )
                                    SalonCodePillButton(
                                        icon = Icons.Default.ContentCopy,
                                        label = if (copiedFeedback) "Copié !" else "Copier",
                                        onClick = copySessionCode,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("salon_copy_code_button")
                                    )
                                    if (config.isHost) {
                                        SalonCodePillButton(
                                            icon = Icons.Default.Refresh,
                                            label = "Nouveau",
                                            onClick = {
                                                copiedFeedback = false
                                                onGenerateNewSessionCode()
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("refresh_qr_code")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2. Résumé tactique cliquable (accès 1 tap aux réglages)
                    item(key = "quick_rules_summary") {
                        SalonQuickRulesSummaryCard(
                            config = config,
                            onOpenSettings = { selectedTab = 1 },
                            modifier = Modifier.testTag("salon_quick_rules_summary")
                        )
                    }

                    // 3. Joueurs
                    item(key = "roster") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                SectionLabel("Équipes · $hunterCount Chasseur · $runnerCount Fuyard")
                                Text(
                                    text = if (config.isHost) {
                                        "Touchez un joueur pour inverser son rôle"
                                    } else {
                                        "L'hôte lance quand tout le monde est prêt"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }
                            if (config.isHost) {
                                val canShuffle = config.lobbyPlayers.size >= 2
                                Surface(
                                    color = if (canShuffle) ElevatedSlate else ElevatedSlate.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .border(1.dp, SurfaceBorder, RoundedCornerShape(10.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = canShuffle, onClick = onShuffleRoles)
                                        .testTag("salon_shuffle_roles_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Shuffle,
                                            contentDescription = null,
                                            tint = if (canShuffle) TextPrimary else TextMuted,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            "Mélanger",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (canShuffle) TextPrimary else TextMuted,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(6.dp))

                        Surface(
                            color = RadarSlate,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(vertical = 2.dp)) {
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
                                            modifier = Modifier.padding(horizontal = 12.dp)
                                        )
                                    }
                                }

                                if (config.lobbyPlayers.size < 2) {
                                    HorizontalDivider(
                                        color = SurfaceBorder,
                                        modifier = Modifier.padding(horizontal = 12.dp)
                                    )
                                    Text(
                                        text = "Partagez le code ou le QR code pour inviter d'autres joueurs réels.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    if (!config.isHost) {
                        item(key = "guest_readonly_notice") {
                            Surface(
                                color = ElevatedSlate,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, SurfaceBorder, RoundedCornerShape(10.dp))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = "Paramètres définis par ${config.hostCallsign} (lecture seule).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    // 1. Mode de jeu
                    item(key = "game_mode") {
                        SectionLabel("Mode de jeu")
                        Spacer(Modifier.height(4.dp))
                        SalonGameModeCard(
                            config = config,
                            isGeneratingExtractionZones = isGeneratingExtractionZones,
                            extractionZoneGenStatus = extractionZoneGenStatus,
                            onGameModeChange = onGameModeChange,
                            onStormShrinkModeChange = onStormShrinkModeChange,
                            onStormWaveIntervalChange = onStormWaveIntervalChange,
                            onStormShrinkPercentChange = onStormShrinkPercentChange,
                            onStormMinRadiusChange = onStormMinRadiusChange,
                            onExtractionPhaseCountChange = onExtractionPhaseCountChange,
                            onExtractionZoneRadiusChange = onExtractionZoneRadiusChange,
                            onExtractionTransitionChange = onExtractionTransitionChange,
                            onExtractionHoldChange = onExtractionHoldChange,
                            onExtractionPenaltyModeChange = onExtractionPenaltyModeChange,
                            onExtractionPlacementModeChange = onExtractionPlacementModeChange,
                            onExtractionInterZoneDistanceChange = onExtractionInterZoneDistanceChange,
                            onGenerateRandomizedExtractionZones = onGenerateRandomizedExtractionZones,
                            onOpenBoundaryEditor = { showBoundaryScreen = true },
                            onGrandHuntInitialBlurChange = onGrandHuntInitialBlurChange,
                            onGrandHuntStartPingChange = onGrandHuntStartPingChange,
                            onGrandHuntEndPingChange = onGrandHuntEndPingChange
                        )
                    }

                    // 2. Zone de jeu
                    item(key = "boundary") {
                        SectionLabel("Zone de jeu")
                        Spacer(Modifier.height(4.dp))
                        SalonBoundaryCard(
                            config = config,
                            onOpenEditor = { showBoundaryScreen = true }
                        )
                    }

                    // 3. Réglages de la partie (timers)
                    item(key = "settings") {
                        SectionLabel("Chronomètres & révélation")
                        Spacer(Modifier.height(4.dp))
                        SalonSettingsCard(
                            config = config,
                            onPingIntervalChange = onPingIntervalChange,
                            onDurationChange = onDurationChange,
                            onHeadStartChange = onHeadStartChange
                        )
                    }
                }
            }

            // Sticky Bottom CTA
            Surface(
                color = ObsidianBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .border(1.dp, SurfaceBorder)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (config.isHost) {
                        val guestsCount = config.nonHostPlayers.size
                        val readyCount = config.nonHostPlayers.count { it.isReady }
                        val hostNotice = when {
                            !isServerConnected -> "Connexion au serveur Supabase requise pour jouer en ligne."
                            !config.hasValidTeams -> "Il faut au moins 1 chasseur et 1 fuyard réels dans le salon."
                            !config.allGuestsReady -> "En attente que tous les joueurs soient prêts ($readyCount/$guestsCount)."
                            polygonIncomplete -> "Ajoutez au moins 3 sommets dans Limite de jeu pour le polygone."
                            manualExtractionIncomplete -> "Placez les ${config.extractionPhaseCount} zones d'extraction sur la carte (${config.extractionZones.size}/${config.extractionPhaseCount})."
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
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RunnerEmerald,
                                contentColor = ObsidianBg,
                                disabledContainerColor = ElevatedSlate,
                                disabledContentColor = TextMuted
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 50.dp)
                                .testTag("launch_hunt_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Lancer la partie",
                                style = MaterialTheme.typography.titleMedium,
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
                            style = MaterialTheme.typography.bodySmall,
                            color = if (amIReady) RunnerEmerald else TextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = onToggleReady,
                            enabled = isServerConnected,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (amIReady) ElevatedSlate else RunnerEmerald,
                                contentColor = if (amIReady) RunnerEmerald else ObsidianBg,
                                disabledContainerColor = ElevatedSlate,
                                disabledContentColor = TextMuted
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 50.dp)
                                .testTag("guest_ready_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (amIReady) Icons.Default.CheckCircle else Icons.Default.HourglassTop,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (amIReady) "Prêt · Annuler" else "Je suis prêt",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        if (showQrScreen) {
            SalonQrFullScreen(
                config = config,
                copiedFeedback = copiedFeedback,
                onCopyCode = copySessionCode,
                onClose = { showQrScreen = false }
            )
        }

        if (showBoundaryScreen) {
            FullScreenPlayBoundaryEditor(
                config = config,
                savedPlayZones = savedPlayZones,
                liveGps = liveGps,
                tileManager = tileManager,
                osmTilesEnabled = osmTilesEnabled,
                isGeneratingExtractionZones = isGeneratingExtractionZones,
                extractionZoneGenStatus = extractionZoneGenStatus,
                onModeSelected = onBoundaryModeChange,
                onCenterSelected = onBoundaryCenterChange,
                onRadiusChanged = onRadiusChange,
                onAddPolygonVertex = onAddPolygonVertex,
                onUndoPolygonVertex = onUndoPolygonVertex,
                onClearPolygon = onClearPolygon,
                onApplySavedZone = onApplySavedPlayZone,
                onExtractionZoneRadiusChanged = onExtractionZoneRadiusChange,
                onExtractionPlacementModeChanged = onExtractionPlacementModeChange,
                onAddManualExtractionZone = onAddManualExtractionZone,
                onUndoManualExtractionZone = onUndoManualExtractionZone,
                onClearManualExtractionZones = onClearManualExtractionZones,
                onGenerateRandomizedExtractionZones = onGenerateRandomizedExtractionZones,
                onDone = { showBoundaryScreen = false }
            )
        }

        if (showLeaveConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showLeaveConfirmDialog = false },
                containerColor = RadarSlate,
                title = {
                    Text(
                        text = "Quitter le salon ?",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = if (config.isHost) {
                            "D'autres joueurs sont dans le salon. Si vous quittez, l'hôte sera transféré à un autre joueur."
                        } else {
                            "Voulez-vous vraiment quitter ce salon et retourner à l'accueil ?"
                        },
                        color = TextSecondary
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showLeaveConfirmDialog = false
                            onBack()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HunterCrimson,
                            contentColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("salon_leave_confirm_button")
                    ) {
                        Text("Quitter", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showLeaveConfirmDialog = false },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Rester", color = TextSecondary)
                    }
                }
            )
        }
    }
}

@Composable
private fun SalonSegmentTab(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    badgeDotColor: Color?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) ElevatedSlate else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .border(
                width = 1.dp,
                color = if (selected) RunnerEmerald.copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) RunnerEmerald else TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) RunnerEmerald else TextSecondary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (badgeDotColor != null) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(badgeDotColor)
                )
            }
        }
    }
}

@Composable
private fun SalonQuickRulesSummaryCard(
    config: MatchConfig,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isStorm = config.gameMode == GameMode.STORM
    val modeColor = when (config.gameMode) {
        GameMode.CLASSIC -> RunnerEmerald
        GameMode.ZOMBIE -> HunterCrimson
        GameMode.STORM -> StormViolet
        GameMode.EXTRACTION -> TelemetryCyan
        GameMode.GRAND_HUNT -> TacticalAmber
    }
    val modeBg = when (config.gameMode) {
        GameMode.CLASSIC -> RunnerEmeraldContainer
        GameMode.ZOMBIE -> HunterCrimsonContainer
        GameMode.STORM -> StormVioletContainer
        GameMode.EXTRACTION -> TelemetryCyanContainer
        GameMode.GRAND_HUNT -> TacticalAmberContainer
    }
    val durationMin = (config.durationSeconds / 60).coerceAtLeast(1)
    val durationText = when {
        durationMin >= 60 && durationMin % 60 == 0 -> "${durationMin / 60} h"
        durationMin > 60 -> "${durationMin / 60}h${(durationMin % 60).toString().padStart(2, '0')}"
        else -> "$durationMin min"
    }
    val pingText = MatchLimits.formatIntervalShort(config.pingIntervalSeconds)
    val summaryDetail = when (config.gameMode) {
        GameMode.EXTRACTION -> {
            "${config.extractionPhaseCount} zones · ${GeoUtils.formatDistance(config.extractionZoneRadiusMeters)} · Ping $pingText"
        }
        GameMode.GRAND_HUNT -> {
            "$durationText · Flou ±${GeoUtils.formatDistance(config.grandHuntInitialBlurMeters)} · 5m LIVE"
        }
        else -> {
            val zoneText = when {
                isStorm -> "Tempête ${GeoUtils.formatDistance(config.initialRadiusMeters)}"
                config.boundaryMode == PlayBoundaryMode.NONE -> "Zone libre"
                config.boundaryMode == PlayBoundaryMode.CIRCLE -> "Rond ${GeoUtils.formatDistance(config.initialRadiusMeters)}"
                else -> "Polygone (${config.boundaryPolygon.size} pts)"
            }
            "$durationText · Ping $pingText · $zoneText"
        }
    }
    val shape = RoundedCornerShape(14.dp)

    Surface(
        color = RadarSlate,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .border(1.dp, SurfaceBorder, shape)
            .clip(shape)
            .clickable(onClick = onOpenSettings)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Surface(color = modeBg, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = config.gameMode.labelFr,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = modeColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = summaryDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = if (config.isHost) "Modifier" else "Voir",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = RunnerEmerald,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Ouvrir les réglages",
                    tint = RunnerEmerald,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

