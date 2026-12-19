package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.GeoUtils
import kotlinx.coroutines.flow.StateFlow
import com.example.domain.LiveMatchState
import com.example.domain.MatchOutcome
import com.example.domain.MatchPhase
import com.example.domain.PlayBoundaryMode
import com.example.domain.PlayerRole
import com.example.hardware.GpsReading
import com.example.hardware.OsmTileManager
import com.example.ui.components.OutOfZoneBigBrotherOverlay
import com.example.ui.components.ProximityRadarBanner
import com.example.ui.components.TacticalMatchMap
import com.example.ui.components.TopTacticalHud
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HunterCrimson
import com.example.ui.theme.HunterCrimsonContainer
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.RunnerEmeraldContainer
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ActiveMatchScreen(
    state: LiveMatchState,
    tileManager: OsmTileManager,
    osmTilesEnabled: Boolean,
    compassHeadingFlow: StateFlow<Double>,
    liveGps: GpsReading?,
    onSubmitCaptureCode: (String, (String?) -> Unit) -> Unit,
    onAbortMatch: () -> Unit,
    onReturnToSalon: () -> Unit,
    onExitToHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showQuitScreen by remember { mutableStateOf(false) }
    var showCaptureCodeScreen by remember { mutableStateOf(false) }
    var showRunnerCodeScreen by remember { mutableStateOf(false) }

    val human = state.humanAgent
    val humanRole = human?.role ?: state.config.playerRole
    val hideMapForHunterHeadStart = humanRole == PlayerRole.HUNTER && state.phase == MatchPhase.PREPARATION

    BackHandler {
        when {
            showCaptureCodeScreen -> showCaptureCodeScreen = false
            showRunnerCodeScreen -> showRunnerCodeScreen = false
            showQuitScreen -> showQuitScreen = false
            state.phase == MatchPhase.FINISHED -> onExitToHome()
            else -> showQuitScreen = true
        }
    }

    Box(modifier = modifier.fillMaxSize().background(ObsidianBg)) {
        if (hideMapForHunterHeadStart) {
            HunterHeadStartOverlay(
                remainingSeconds = state.headStartRemainingSeconds,
                onQuit = { showQuitScreen = true }
            )
        } else if (state.phase != MatchPhase.FINISHED) {
            val density = LocalDensity.current
            var bottomBannerHeightPx by remember { mutableIntStateOf(0) }
            val bottomControlsPadding = remember(bottomBannerHeightPx, density) {
                if (bottomBannerHeightPx <= 0) {
                    108.dp
                } else {
                    (with(density) { bottomBannerHeightPx.toDp() } + 16.dp).coerceAtLeast(108.dp)
                }
            }

            CompassDrivenTacticalMap(
                matchState = state,
                tileManager = tileManager,
                osmTilesEnabled = osmTilesEnabled,
                compassHeadingFlow = compassHeadingFlow,
                gpsAccuracyMeters = liveGps?.accuracyMeters,
                bottomControlsPadding = bottomControlsPadding,
                modifier = Modifier.fillMaxSize()
            )

            CompassDrivenTopHud(
                state = state,
                compassHeadingFlow = compassHeadingFlow,
                onQuit = { showQuitScreen = true },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )

            ProximityRadarBanner(
                state = state,
                onOpenCaptureCodeDialog = {
                    if (state.phase == MatchPhase.HUNTING) {
                        showCaptureCodeScreen = true
                    }
                },
                onOpenRunnerCodeDialog = { showRunnerCodeScreen = true },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .onSizeChanged { size ->
                        if (size.height != bottomBannerHeightPx) {
                            bottomBannerHeightPx = size.height
                        }
                    }
            )

            val showBigBrotherOutOfZone = human?.role == PlayerRole.RUNNER &&
                !human.captured &&
                !human.extracted &&
                human.outOfZone &&
                state.phase != MatchPhase.FINISHED
            OutOfZoneBigBrotherOverlay(
                visible = showBigBrotherOutOfZone,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (showCaptureCodeScreen && state.phase == MatchPhase.HUNTING) {
            CaptureCodeFullScreen(
                onSubmit = { code, cb ->
                    onSubmitCaptureCode(code) { err ->
                        cb(err)
                        if (err == null) showCaptureCodeScreen = false
                    }
                },
                onCancel = { showCaptureCodeScreen = false }
            )
        }

        if (showRunnerCodeScreen && state.phase != MatchPhase.FINISHED) {
            RunnerSecretCodeFullScreen(
                code = human?.secretCode?.ifBlank { "----" } ?: "----",
                onClose = { showRunnerCodeScreen = false }
            )
        }

        if (showQuitScreen && state.phase != MatchPhase.FINISHED) {
            QuitMatchConfirmFullScreen(
                scoreEarned = state.scoreEarned,
                isHost = state.config.isHost,
                onConfirmQuit = {
                    showQuitScreen = false
                    onAbortMatch()
                },
                onContinue = { showQuitScreen = false }
            )
        }

        if (state.phase == MatchPhase.FINISHED) {
            PostGameSummaryScreen(
                state = state,
                onExitToHome = onExitToHome,
                onReturnToSalon = onReturnToSalon
            )
        }
    }
}

@Composable
private fun CaptureCodeFullScreen(
    onSubmit: (String, (String?) -> Unit) -> Unit,
    onCancel: () -> Unit
) {
    var codeInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isValidating by remember { mutableStateOf(false) }

    BackHandler(enabled = !isValidating, onBack = onCancel)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { if (!isValidating) onCancel() },
                enabled = !isValidating,
                modifier = Modifier.size(52.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Retour",
                    tint = TextPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Attraper un fuyard",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 580.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, HunterCrimson.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .background(HunterCrimsonContainer, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Key,
                                contentDescription = null,
                                tint = HunterCrimson,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Text(
                            text = "Validation par code secret",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                    Text(
                        text = "Entrez le code secret à 4 chiffres affiché sur le téléphone du fuyard.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary
                    )

                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { raw ->
                            codeInput = raw.filter { it.isDigit() }.take(4)
                            errorMessage = null
                        },
                        label = {
                            Text(
                                "Code secret (4 chiffres)",
                                style = MaterialTheme.typography.titleSmall
                            )
                        },
                        textStyle = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 10.sp,
                            textAlign = TextAlign.Center,
                            color = TextPrimary
                        ),
                        singleLine = true,
                        enabled = !isValidating,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("capture_code_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        repeat(4) { idx ->
                            val digit = codeInput.getOrNull(idx)?.toString() ?: "•"
                            val filled = idx < codeInput.length
                            Surface(
                                color = ElevatedSlate,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .border(
                                        width = 1.5.dp,
                                        color = if (filled) HunterCrimson else SurfaceBorder,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                            ) {
                                Text(
                                    text = digit,
                                    fontFamily = MonoFontFamily,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (filled) TextPrimary else TextMuted,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 10.dp)
                                )
                            }
                        }
                    }

                    if (errorMessage != null) {
                        Surface(
                            color = HunterCrimsonContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage ?: "",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = HunterCrimson,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
            }
        }

        Surface(
            color = ObsidianBg,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
                .border(1.dp, SurfaceBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    enabled = !isValidating,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 58.dp)
                ) {
                    Text(
                        "Annuler",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Button(
                    onClick = {
                        isValidating = true
                        onSubmit(codeInput) { err ->
                            isValidating = false
                            if (err != null) {
                                errorMessage = err
                            }
                        }
                    },
                    enabled = codeInput.length == 4 && !isValidating,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = HunterCrimson, contentColor = TextPrimary),
                    modifier = Modifier
                        .weight(1.3f)
                        .defaultMinSize(minHeight = 58.dp)
                        .testTag("confirm_capture_code_button")
                ) {
                    Text(
                        text = if (isValidating) "Validation..." else "Valider",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun RunnerSecretCodeFullScreen(
    code: String,
    onClose: () -> Unit
) {
    val spacedCode = code.toCharArray().joinToString(" ")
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
                .widthIn(max = 580.dp)
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.size(52.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Fermer",
                    tint = TextPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Mon code secret",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 580.dp)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(2.dp, RunnerEmerald.copy(alpha = 0.7f), RoundedCornerShape(26.dp))
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, tint = RunnerEmerald, modifier = Modifier.size(44.dp))
                    Surface(
                        color = ElevatedSlate,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = spacedCode,
                            fontFamily = MonoFontFamily,
                            fontSize = 54.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = RunnerEmerald,
                            textAlign = TextAlign.Center,
                            letterSpacing = 5.sp,
                            modifier = Modifier.padding(vertical = 26.dp).testTag("runner_secret_code_value")
                        )
                    }
                    Text(
                        text = "Montrez ou dictez ce code au chasseur uniquement s'il vous attrape.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Surface(
            color = ObsidianBg,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Button(
                onClick = onClose,
                shape = RoundedCornerShape(18.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RunnerEmerald, contentColor = ObsidianBg),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 58.dp)
            ) {
                Text(
                    "Retour à la carte",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun QuitMatchConfirmFullScreen(
    scoreEarned: Int,
    isHost: Boolean,
    onConfirmQuit: () -> Unit,
    onContinue: () -> Unit
) {
    BackHandler(onBack = onContinue)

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
                .widthIn(max = 580.dp)
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onContinue, modifier = Modifier.size(52.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Continuer",
                    tint = TextPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Quitter la partie",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 580.dp)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, HunterCrimson.copy(alpha = 0.55f), RoundedCornerShape(26.dp))
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = HunterCrimson, modifier = Modifier.size(46.dp))
                    Text(
                        text = if (isHost) "Interrompre la partie pour tout le monde ?" else "Quitter la traque en cours ?",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Votre score accumulé ($scoreEarned pts) sera enregistré.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 580.dp)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OutlinedButton(
                onClick = onContinue,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 58.dp)
            ) {
                Text(
                    "Continuer",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Button(
                onClick = onConfirmQuit,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = HunterCrimson, contentColor = TextPrimary),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 58.dp).testTag("confirm_quit_match_button")
            ) {
                Text(
                    "Terminer",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun HunterHeadStartOverlay(
    remainingSeconds: Int,
    onQuit: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
            .testTag("hunter_headstart_countdown_screen")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = HunterCrimsonContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.border(1.5.dp, HunterCrimson.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            ) {
                Text(
                    text = "Chasseur · Avance fuyards",
                    style = MaterialTheme.typography.titleSmall,
                    color = HunterCrimson,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                )
            }

            FilledTonalIconButton(
                onClick = onQuit,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = RadarSlate,
                    contentColor = HunterCrimson
                ),
                modifier = Modifier.size(54.dp).testTag("quit_match_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ExitToApp,
                    contentDescription = "Quitter la partie",
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Surface(
                color = RadarSlate,
                shape = CircleShape,
                modifier = Modifier
                    .size(236.dp)
                    .border(3.5.dp, HunterCrimson.copy(alpha = 0.85f), CircleShape)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = if (remainingSeconds >= 60) {
                            GeoUtils.formatDuration(remainingSeconds)
                        } else {
                            "${remainingSeconds}s"
                        },
                        fontFamily = MonoFontFamily,
                        fontSize = 68.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary,
                        modifier = Modifier.testTag("hunter_headstart_big_timer")
                    )
                    Text(
                        text = "AVANT LA TRAQUE",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = HunterCrimson
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(22.dp))
                Text(
                    text = "Carte masquée pendant l'avance",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
            }
        }

        Surface(
            color = RadarSlate,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .border(1.dp, SurfaceBorder, RoundedCornerShape(18.dp))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.LockClock, contentDescription = null, tint = TacticalAmber, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "La capture par code démarre à la fin de l'avance.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun CompassDrivenTacticalMap(
    matchState: LiveMatchState,
    tileManager: OsmTileManager,
    osmTilesEnabled: Boolean,
    compassHeadingFlow: StateFlow<Double>,
    gpsAccuracyMeters: Float?,
    bottomControlsPadding: Dp,
    modifier: Modifier = Modifier
) {
    val compassHeadingDeg by compassHeadingFlow.collectAsStateWithLifecycle()
    TacticalMatchMap(
        matchState = matchState,
        tileManager = tileManager,
        osmTilesEnabled = osmTilesEnabled,
        compassHeadingDeg = compassHeadingDeg,
        gpsAccuracyMeters = gpsAccuracyMeters,
        bottomControlsPadding = bottomControlsPadding,
        modifier = modifier
    )
}

@Composable
private fun CompassDrivenTopHud(
    state: LiveMatchState,
    compassHeadingFlow: StateFlow<Double>,
    onQuit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val compassHeadingDeg by compassHeadingFlow.collectAsStateWithLifecycle()
    val human = state.humanAgent

    val (outOfZoneDistMeters, returnBearingRelDeg) = remember(
        human?.position,
        human?.outOfZone,
        human?.role,
        human?.extracted,
        state.config.boundaryMode,
        state.activeZoneCenter,
        state.currentZoneRadiusMeters,
        state.config.boundaryPolygon,
        compassHeadingDeg
    ) {
        if (human != null && human.role == PlayerRole.RUNNER && !human.captured && !human.extracted && human.outOfZone) {
            when (state.config.boundaryMode) {
                PlayBoundaryMode.CIRCLE -> {
                    val distFromCenter = GeoUtils.distanceMeters(human.position, state.activeZoneCenter)
                    val outside = (distFromCenter - state.currentZoneRadiusMeters).coerceAtLeast(0.0)
                    val bearingToZone = GeoUtils.bearingDegrees(human.position, state.activeZoneCenter)
                    val rel = (((bearingToZone - compassHeadingDeg) % 360.0) + 360.0) % 360.0
                    outside to rel.toFloat()
                }
                PlayBoundaryMode.POLYGON -> {
                    val poly = state.config.boundaryPolygon
                    if (poly.size >= 3) {
                        val outside = GeoUtils.distanceToPolygonBoundaryMeters(human.position, poly)
                            .takeIf { it.isFinite() } ?: 0.0
                        val centroid = GeoUtils.polygonCentroid(poly)
                        val bearingToZone = GeoUtils.bearingDegrees(human.position, centroid)
                        val rel = (((bearingToZone - compassHeadingDeg) % 360.0) + 360.0) % 360.0
                        outside to rel.toFloat()
                    } else {
                        null to null
                    }
                }
                PlayBoundaryMode.NONE -> null to null
            }
        } else {
            null to null
        }
    }

    val (nextExtDistMeters, nextExtBearingRelDeg) = remember(
        human?.position,
        state.extractionState?.nextZoneCenter,
        state.extractionState?.zoneRadiusMeters,
        compassHeadingDeg
    ) {
        val targetCenter = state.extractionState?.nextZoneCenter
        if (human != null && targetCenter != null) {
            val distToCenter = GeoUtils.distanceMeters(human.position, targetCenter)
            val radius = state.extractionState?.zoneRadiusMeters ?: 120.0
            val distToEdge = (distToCenter - radius).coerceAtLeast(0.0)
            val bearing = GeoUtils.bearingDegrees(human.position, targetCenter)
            val rel = (((bearing - compassHeadingDeg) % 360.0) + 360.0) % 360.0
            distToEdge to rel.toFloat()
        } else {
            null to null
        }
    }

    TopTacticalHud(
        state = state,
        onQuit = onQuit,
        outOfZoneDistanceMeters = outOfZoneDistMeters,
        returnBearingRelativeDeg = returnBearingRelDeg,
        nextExtractionZoneDistanceMeters = nextExtDistMeters,
        nextExtractionZoneBearingRelativeDeg = nextExtBearingRelDeg,
        modifier = modifier
    )
}
