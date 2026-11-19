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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.GeoUtils
import com.example.domain.LiveMatchState
import com.example.domain.MatchOutcome
import com.example.domain.MatchPhase
import com.example.domain.PlayerRole
import com.example.hardware.GpsReading
import com.example.hardware.OsmTileManager
import com.example.ui.components.ProximityRadarBanner
import com.example.ui.components.TacticalMatchMap
import com.example.ui.components.TopTacticalHud
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HunterCrimson
import com.example.ui.theme.HunterCrimsonContainer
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
    compassHeadingDeg: Double,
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
        } else {
            TacticalMatchMap(
                matchState = state,
                tileManager = tileManager,
                osmTilesEnabled = osmTilesEnabled,
                compassHeadingDeg = compassHeadingDeg,
                gpsAccuracyMeters = liveGps?.accuracyMeters,
                modifier = Modifier.fillMaxSize()
            )

            TopTacticalHud(
                state = state,
                onQuit = { showQuitScreen = true },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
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
                .widthIn(max = 560.dp)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { if (!isValidating) onCancel() },
                enabled = !isValidating
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = TextPrimary)
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "Attraper un fuyard",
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
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, HunterCrimson.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(HunterCrimsonContainer, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Key, contentDescription = null, tint = HunterCrimson)
                        }
                        Text(
                            text = "Validation par code secret",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                    Text(
                        text = "Entrez le code secret à 4 chiffres affiché sur le téléphone du fuyard.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )

                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { raw ->
                            codeInput = raw.filter { it.isDigit() }.take(4)
                            errorMessage = null
                        },
                        label = { Text("Code secret (4 chiffres)") },
                        singleLine = true,
                        enabled = !isValidating,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("capture_code_input")
                    )

                    if (errorMessage != null) {
                        Surface(
                            color = HunterCrimsonContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = HunterCrimson,
                                modifier = Modifier.padding(12.dp)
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
                .widthIn(max = 560.dp)
                .border(1.dp, SurfaceBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    enabled = !isValidating,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 50.dp)
                ) {
                    Text("Annuler", color = TextSecondary, maxLines = 1, softWrap = false)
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
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = HunterCrimson, contentColor = TextPrimary),
                    modifier = Modifier
                        .weight(1.3f)
                        .defaultMinSize(minHeight = 50.dp)
                        .testTag("confirm_capture_code_button")
                ) {
                    Text(
                        text = if (isValidating) "Validation..." else "Valider",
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
                .widthIn(max = 560.dp)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Fermer", tint = TextPrimary)
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "Mon code secret",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, RunnerEmerald.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, tint = RunnerEmerald, modifier = Modifier.size(36.dp))
                    Surface(
                        color = ElevatedSlate,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = spacedCode,
                            fontSize = 44.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = RunnerEmerald,
                            textAlign = TextAlign.Center,
                            letterSpacing = 4.sp,
                            modifier = Modifier.padding(vertical = 22.dp).testTag("runner_secret_code_value")
                        )
                    }
                    Text(
                        text = "Montrez ou dictez ce code au chasseur uniquement s'il vous attrape.",
                        style = MaterialTheme.typography.bodyMedium,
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
                .widthIn(max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Button(
                onClick = onClose,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RunnerEmerald, contentColor = ObsidianBg),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp)
            ) {
                Text("Retour à la carte", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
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
                .widthIn(max = 560.dp)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onContinue) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Continuer", tint = TextPrimary)
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "Quitter la partie",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, HunterCrimson.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = HunterCrimson, modifier = Modifier.size(40.dp))
                    Text(
                        text = if (isHost) "Interrompre la partie pour tout le monde ?" else "Quitter la traque en cours ?",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Votre score accumulé ($scoreEarned pts) sera enregistré.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onContinue,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp)
            ) {
                Text("Continuer", color = TextPrimary, maxLines = 1, softWrap = false)
            }
            Button(
                onClick = onConfirmQuit,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = HunterCrimson, contentColor = TextPrimary),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp).testTag("confirm_quit_match_button")
            ) {
                Text("Terminer", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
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
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.border(1.dp, HunterCrimson.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            ) {
                Text(
                    text = "Chasseur · Avance fuyards",
                    style = MaterialTheme.typography.labelLarge,
                    color = HunterCrimson,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }

            FilledTonalIconButton(
                onClick = onQuit,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = RadarSlate,
                    contentColor = HunterCrimson
                ),
                modifier = Modifier.size(48.dp).testTag("quit_match_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Quitter la partie")
            }
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Surface(
                color = RadarSlate,
                shape = CircleShape,
                modifier = Modifier
                    .size(210.dp)
                    .border(3.dp, HunterCrimson.copy(alpha = 0.8f), CircleShape)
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
                        fontSize = 60.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary,
                        modifier = Modifier.testTag("hunter_headstart_big_timer")
                    )
                    Text(
                        text = "AVANT LA TRAQUE",
                        style = MaterialTheme.typography.labelMedium,
                        color = HunterCrimson
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                Text(
                    text = "Carte masquée pendant l'avance",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
            }
        }

        Surface(
            color = RadarSlate,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .border(1.dp, SurfaceBorder, RoundedCornerShape(16.dp))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.LockClock, contentDescription = null, tint = TacticalAmber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "La capture par code démarre à la fin de l'avance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

