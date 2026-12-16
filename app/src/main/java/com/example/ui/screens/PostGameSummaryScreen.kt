package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.Flag
import com.example.domain.AgentPostGameScore
import com.example.domain.GameMode
import com.example.domain.GeoUtils
import com.example.domain.LiveMatchState
import com.example.domain.ManhuntScoring
import com.example.domain.MatchOutcome
import com.example.domain.MatchScoreBreakdown
import com.example.domain.PlayerRole
import com.example.ui.components.PlayerAvatarCircle
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HunterCrimson
import com.example.ui.theme.HunterCrimsonContainer
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.RunnerEmeraldContainer
import com.example.ui.theme.SparkGold
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalAmberContainer
import com.example.ui.theme.TelemetryCyan
import com.example.ui.theme.TelemetryCyanContainer
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun PostGameSummaryScreen(
    state: LiveMatchState,
    onExitToHome: () -> Unit,
    onReturnToSalon: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onExitToHome)

    val humanRole = state.humanAgent?.role ?: state.config.playerRole
    val humanTeamRole = if (state.humanWasLastRunnerCaptured) PlayerRole.RUNNER else humanRole
    val won = state.didHumanWin
    val breakdown = state.scoreBreakdown
    val allSummaries = remember(state) { state.playerScoreSummaries }

    val myTeamSummaries = remember(allSummaries, humanTeamRole) {
        if (humanTeamRole == PlayerRole.RUNNER) {
            allSummaries.filter { summary ->
                summary.agent.role == PlayerRole.RUNNER || summary.wasLastRunnerCaptured
            }
        } else {
            allSummaries.filter { summary ->
                summary.agent.role == PlayerRole.HUNTER && !summary.wasLastRunnerCaptured
            }
        }
    }

    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { revealed = true }

    val animatedTotalScore by animateIntAsState(
        targetValue = if (revealed) breakdown.total else 0,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "post_game_score_counter"
    )

    val accent = when {
        state.outcome == MatchOutcome.ABORTED -> TacticalAmber
        won -> RunnerEmerald
        else -> HunterCrimson
    }
    val heroContainer = when {
        state.outcome == MatchOutcome.ABORTED -> TacticalAmberContainer
        won -> RunnerEmeraldContainer
        else -> HunterCrimsonContainer
    }
    val headline = when {
        state.outcome == MatchOutcome.ABORTED -> "Partie interrompue"
        won -> "Victoire !"
        else -> "Défaite"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("match_debrief_fullscreen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. Atmospheric Hero Verdict & Animated Score Readout
            AnimatedVisibility(
                visible = revealed,
                enter = fadeIn(tween(260)) + slideInVertically(tween(280)) { -24 }
            ) {
                PostGameHeroBanner(
                    headline = headline,
                    outcomeLabel = state.outcome?.labelFr ?: "Partie terminée",
                    roleLabel = "${state.config.gameMode.labelFr} · ${humanRole.labelFr}",
                    arenaName = state.config.arenaName,
                    animatedTotalScore = animatedTotalScore,
                    breakdown = breakdown,
                    outcome = state.outcome,
                    won = won,
                    accent = accent,
                    heroContainer = heroContainer
                )
            }

            // 2. Itemized Personal Score Calculation Card
            PersonalScoreBreakdownCard(
                state = state,
                humanRole = humanRole,
                breakdown = breakdown
            )

            // 3. Compact Match Telemetry Strip (tailored to player's team)
            MatchTelemetryStrip(state = state, teamRole = humanTeamRole)

            // 4. Own Team Calculated Scoreboard
            if (myTeamSummaries.isNotEmpty()) {
                MyTeamScoreboardSection(
                    teamRole = humanTeamRole,
                    outcome = state.outcome,
                    teamSummaries = myTeamSummaries
                )
            }

            // 5. Scoring Rules Recap Card (Own Team)
            ScoringRulesReferenceCard(
                teamRole = humanTeamRole,
                isExtractionMode = state.config.gameMode == GameMode.EXTRACTION
            )

            Spacer(Modifier.height(4.dp))
        }

        // Fixed Bottom Action Bar
        Surface(
            color = ObsidianBg,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .border(1.dp, SurfaceBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onExitToHome,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 52.dp)
                        .testTag("debrief_lobby_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Home,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = TextPrimary
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Accueil",
                        color = TextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Button(
                    onClick = onReturnToSalon,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = ObsidianBg
                    ),
                    modifier = Modifier
                        .weight(1.25f)
                        .defaultMinSize(minHeight = 52.dp)
                        .testTag("debrief_replay_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Retour au salon",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PostGameHeroBanner(
    headline: String,
    outcomeLabel: String,
    roleLabel: String,
    arenaName: String,
    animatedTotalScore: Int,
    breakdown: MatchScoreBreakdown,
    outcome: MatchOutcome?,
    won: Boolean,
    accent: Color,
    heroContainer: Color
) {
    val heroIcon = when {
        outcome == MatchOutcome.ABORTED -> Icons.Default.Warning
        won -> Icons.Default.EmojiEvents
        else -> Icons.Default.Shield
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(heroContainer, RadarSlate)
                )
            )
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.22f),
                        radius = size.width * 0.65f
                    ),
                    radius = size.width * 0.65f,
                    center = Offset(size.width * 0.5f, size.height * 0.22f)
                )
            }
            .border(1.5.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
            .padding(vertical = 24.dp, horizontal = 20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .background(ObsidianBg.copy(alpha = 0.55f), CircleShape)
                    .border(1.5.dp, accent.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = heroIcon,
                    contentDescription = headline,
                    tint = if (won) TacticalAmber else accent,
                    modifier = Modifier.size(36.dp)
                )
            }

            Text(
                text = headline,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                textAlign = TextAlign.Center
            )

            Text(
                text = outcomeLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )

            // Prominent Animated Total Score Pill
            Surface(
                color = ObsidianBg.copy(alpha = 0.72f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .padding(top = 4.dp)
                    .border(1.dp, TacticalAmber.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                    .testTag("post_game_total_score")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = TacticalAmber,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "+$animatedTotalScore",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = TacticalAmber
                    )
                    Text(
                        text = "PTS",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        letterSpacing = 1.sp
                    )
                }
            }

            // Highlighted Multiplier / Role / Arena Chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                SummaryChip(
                    label = "$roleLabel · $arenaName",
                    bg = ObsidianBg.copy(alpha = 0.55f),
                    fg = TextSecondary,
                    border = SurfaceBorder
                )
                if (breakdown.uncapturedRunnerWinMultiplierApplied) {
                    SummaryChip(
                        label = "×2 NON ATTRAPÉ",
                        bg = RunnerEmeraldContainer,
                        fg = RunnerEmerald,
                        border = RunnerEmerald.copy(alpha = 0.65f)
                    )
                } else if (breakdown.victoryBonus > 0 && outcome == MatchOutcome.HUNTERS_WIN) {
                    SummaryChip(
                        label = "PRIME CHASSEURS +${ManhuntScoring.POINTS_HUNTER_WIN}",
                        bg = HunterCrimsonContainer,
                        fg = HunterCrimson,
                        border = HunterCrimson.copy(alpha = 0.65f)
                    )
                } else if (breakdown.victoryBonus > 0 && outcome == MatchOutcome.RUNNERS_WIN) {
                    SummaryChip(
                        label = "VICTOIRE FUYARDS +${ManhuntScoring.POINTS_RUNNER_WIN_BASE}",
                        bg = RunnerEmeraldContainer,
                        fg = RunnerEmerald,
                        border = RunnerEmerald.copy(alpha = 0.55f)
                    )
                }
                if (breakdown.lastRunnerCapturedBonus > 0) {
                    SummaryChip(
                        label = "DERNIER FUYARD +${ManhuntScoring.POINTS_LAST_RUNNER_CAPTURED}",
                        bg = TelemetryCyanContainer,
                        fg = TelemetryCyan,
                        border = TelemetryCyan.copy(alpha = 0.65f)
                    )
                }
                if (breakdown.extractionBonus > 0) {
                    SummaryChip(
                        label = "EXTRAIT +${ManhuntScoring.POINTS_EXTRACTION_SUCCESS}",
                        bg = TacticalAmberContainer,
                        fg = SparkGold,
                        border = SparkGold.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonalScoreBreakdownCard(
    state: LiveMatchState,
    humanRole: PlayerRole,
    breakdown: MatchScoreBreakdown
) {
    val startedOrEndedAsRunner = state.initialHumanRole == PlayerRole.RUNNER || humanRole == PlayerRole.RUNNER
    val startedOrEndedAsHunter = state.initialHumanRole == PlayerRole.HUNTER || humanRole == PlayerRole.HUNTER

    Surface(
        color = RadarSlate,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SurfaceBorder, RoundedCornerShape(22.dp))
            .testTag("post_game_breakdown_card")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MilitaryTech,
                        contentDescription = null,
                        tint = TacticalAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Détail de ton score",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
                SummaryChip(
                    label = humanRole.labelFr,
                    bg = if (humanRole == PlayerRole.HUNTER) HunterCrimsonContainer else RunnerEmeraldContainer,
                    fg = if (humanRole == PlayerRole.HUNTER) HunterCrimson else RunnerEmerald,
                    border = if (humanRole == PlayerRole.HUNTER) HunterCrimson.copy(alpha = 0.45f) else RunnerEmerald.copy(alpha = 0.45f)
                )
            }

            HorizontalDivider(color = SurfaceBorder)

            // 1. Runner survival minutes (+5 pts/min)
            if (startedOrEndedAsRunner || breakdown.survivalPoints > 0) {
                ScoreFormulaRow(
                    icon = Icons.Default.Timer,
                    iconTint = RunnerEmerald,
                    title = "Survie Fuyard",
                    formula = "${breakdown.survivalMinutes} min complète(s) × ${ManhuntScoring.POINTS_PER_SURVIVED_MINUTE} pts",
                    pointsText = "+${breakdown.survivalPoints} pts",
                    pointsColor = if (breakdown.survivalPoints > 0) RunnerEmerald else TextMuted
                )
            }

            // 2. Catch bonus (+25 pts/catch)
            if (startedOrEndedAsHunter || breakdown.capturesCount > 0) {
                ScoreFormulaRow(
                    icon = Icons.Default.GpsFixed,
                    iconTint = HunterCrimson,
                    title = "Bonus captures",
                    formula = "${breakdown.capturesCount} joueur(s) attrapé(s) × ${ManhuntScoring.POINTS_PER_CAPTURE} pts",
                    pointsText = "+${breakdown.capturePoints} pts",
                    pointsColor = if (breakdown.capturePoints > 0) HunterCrimson else TextMuted
                )
            }

            // 3. Last runner captured bonus (+100 pts)
            if (breakdown.lastRunnerCapturedBonus > 0) {
                ScoreFormulaRow(
                    icon = Icons.Default.DirectionsRun,
                    iconTint = TelemetryCyan,
                    title = "Dernier fuyard attrapé",
                    formula = "Ultime survivant avant la fin de chasse",
                    badgeText = "BONUS",
                    badgeColor = TelemetryCyan,
                    pointsText = "+${breakdown.lastRunnerCapturedBonus} pts",
                    pointsColor = TelemetryCyan
                )
            }

            // 3b. Extraction success bonus (+200 pts)
            if (breakdown.extractionBonus > 0) {
                ScoreFormulaRow(
                    icon = Icons.Default.Flag,
                    iconTint = SparkGold,
                    title = "Extraction réussie",
                    formula = "Zone finale maintenue jusqu'au bout",
                    badgeText = "EXTRAIT",
                    badgeColor = SparkGold,
                    pointsText = "+${breakdown.extractionBonus} pts",
                    pointsColor = SparkGold
                )
            }

            // 4. Win bonus & multiplier
            if (state.outcome != MatchOutcome.ABORTED) {
                val (winTitle, winFormula, winBadge, winBadgeColor, winPointsColor) = when {
                    breakdown.uncapturedRunnerWinMultiplierApplied -> {
                        Quintet(
                            "Victoire Fuyards",
                            "${ManhuntScoring.POINTS_RUNNER_WIN_BASE} pts × ${ManhuntScoring.RUNNER_UNCAPTURED_MULTIPLIER} (jamais attrapé)",
                            "×2",
                            RunnerEmerald,
                            TacticalAmber
                        )
                    }
                    breakdown.victoryBonus > 0 && state.outcome == MatchOutcome.RUNNERS_WIN -> {
                        Quintet(
                            "Victoire Fuyards",
                            "Prime de victoire (attrapé en partie)",
                            "×1",
                            TacticalAmber,
                            TacticalAmber
                        )
                    }
                    breakdown.victoryBonus > 0 && state.outcome == MatchOutcome.HUNTERS_WIN -> {
                        Quintet(
                            "Victoire Chasseurs",
                            "Prime fixe par chasseur vainqueur",
                            "+300",
                            HunterCrimson,
                            TacticalAmber
                        )
                    }
                    else -> {
                        Quintet(
                            "Bonus de victoire",
                            "Aucune prime (camp vaincu)",
                            null,
                            TextMuted,
                            TextMuted
                        )
                    }
                }
                ScoreFormulaRow(
                    icon = Icons.Default.EmojiEvents,
                    iconTint = if (breakdown.victoryBonus > 0) TacticalAmber else TextMuted,
                    title = winTitle,
                    formula = winFormula,
                    badgeText = winBadge,
                    badgeColor = winBadgeColor,
                    pointsText = "+${breakdown.victoryBonus} pts",
                    pointsColor = winPointsColor
                )
            }

            HorizontalDivider(color = SurfaceBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Total crédité au profil",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "+${breakdown.total} pts",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = TacticalAmber
                )
            }
        }
    }
}

private data class Quintet<A, B, C, D, E>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
    val fifth: E
)

@Composable
private fun ScoreFormulaRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    formula: String,
    pointsText: String,
    pointsColor: Color,
    badgeText: String? = null,
    badgeColor: Color = TacticalAmber
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(iconTint.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                .border(1.dp, iconTint.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (badgeText != null) {
                    Surface(
                        color = badgeColor.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.border(1.dp, badgeColor.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = formula,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = pointsText,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = pointsColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun MatchTelemetryStrip(
    state: LiveMatchState,
    teamRole: PlayerRole
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TelemetryMetricTile(
            icon = Icons.Default.Timer,
            iconTint = TacticalAmber,
            label = "Durée",
            value = GeoUtils.formatDuration(state.elapsedSeconds),
            modifier = Modifier.weight(1f)
        )
        TelemetryMetricTile(
            icon = Icons.Default.Route,
            iconTint = TelemetryCyan,
            label = "Distance",
            value = GeoUtils.formatDistance(state.humanDistanceMeters),
            modifier = Modifier.weight(1f)
        )
        if (teamRole == PlayerRole.HUNTER) {
            TelemetryMetricTile(
                icon = Icons.Default.GpsFixed,
                iconTint = HunterCrimson,
                label = "Captures",
                value = "${state.humanCapturesCount}",
                modifier = Modifier.weight(1f)
            )
        } else {
            TelemetryMetricTile(
                icon = Icons.Default.DirectionsRun,
                iconTint = RunnerEmerald,
                label = "Survivants",
                value = "${state.activeRunnersCount}",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TelemetryMetricTile(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = RadarSlate,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.border(1.dp, SurfaceBorder, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MyTeamScoreboardSection(
    teamRole: PlayerRole,
    outcome: MatchOutcome?,
    teamSummaries: List<AgentPostGameScore>
) {
    val isHunterTeam = teamRole == PlayerRole.HUNTER
    val teamAccent = if (isHunterTeam) HunterCrimson else RunnerEmerald
    val teamContainer = if (isHunterTeam) HunterCrimsonContainer else RunnerEmeraldContainer
    val teamTitle = if (isHunterTeam) "Camp Chasseurs" else "Camp Fuyards"
    val teamIcon = if (isHunterTeam) Icons.Default.GpsFixed else Icons.Default.DirectionsRun
    val isWinningTeam = (isHunterTeam && outcome == MatchOutcome.HUNTERS_WIN) ||
        (!isHunterTeam && outcome == MatchOutcome.RUNNERS_WIN)
    val teamRuleSummary = if (isHunterTeam) {
        "+25 pts/capture · +300 pts victoire"
    } else {
        "+5 pts/min · +100 dernier · +150 (×2 non attrapé)"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("post_game_teams_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Groups,
                    contentDescription = null,
                    tint = teamAccent,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Stats de ton équipe",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
            Text(
                text = "${teamSummaries.size} joueur${if (teamSummaries.size > 1) "s" else ""}",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
        }

        TeamScoreboardCard(
            teamTitle = teamTitle,
            teamIcon = teamIcon,
            teamAccent = teamAccent,
            teamContainer = teamContainer,
            isWinningTeam = isWinningTeam,
            teamRuleSummary = teamRuleSummary,
            players = teamSummaries
        )
    }
}

@Composable
private fun TeamScoreboardCard(
    teamTitle: String,
    teamIcon: ImageVector,
    teamAccent: Color,
    teamContainer: Color,
    isWinningTeam: Boolean,
    teamRuleSummary: String,
    players: List<AgentPostGameScore>
) {
    val teamTotalPoints = players.sumOf { it.breakdown.total }

    Surface(
        color = RadarSlate,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isWinningTeam) 1.5.dp else 1.dp,
                color = if (isWinningTeam) teamAccent.copy(alpha = 0.6f) else SurfaceBorder,
                shape = RoundedCornerShape(22.dp)
            )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(teamContainer, RoundedCornerShape(10.dp))
                            .border(1.dp, teamAccent.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = teamIcon,
                            contentDescription = null,
                            tint = teamAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = teamTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            if (isWinningTeam) {
                                SummaryChip(
                                    label = "VAINQUEURS",
                                    bg = TacticalAmberContainer,
                                    fg = TacticalAmber,
                                    border = TacticalAmber.copy(alpha = 0.55f)
                                )
                            }
                        }
                        Text(
                            text = teamRuleSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "+$teamTotalPoints",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = teamAccent
                    )
                    Text(
                        text = "pts camp",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }

            HorizontalDivider(color = SurfaceBorder)

            players.forEachIndexed { index, summary ->
                if (index > 0) {
                    HorizontalDivider(color = SurfaceBorder.copy(alpha = 0.6f))
                }
                PlayerScoreBreakdownRow(summary = summary, teamAccent = teamAccent)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerScoreBreakdownRow(
    summary: AgentPostGameScore,
    teamAccent: Color
) {
    val agent = summary.agent
    val b = summary.breakdown
    val borderColor = if (agent.isHuman) TacticalAmber else teamAccent

    val statusBadge: Pair<String, Color> = when {
        summary.wasExtracted -> "Extrait" to SparkGold
        summary.wasLastRunnerCaptured -> "Dernier attrapé" to TelemetryCyan
        b.uncapturedRunnerWinMultiplierApplied -> "Survivant ×2" to RunnerEmerald
        agent.initialRole == PlayerRole.RUNNER && agent.role == PlayerRole.HUNTER -> "Converti" to TacticalAmber
        summary.wasCaptured -> "Attrapé" to TacticalAmber
        agent.role == PlayerRole.HUNTER -> "Chasseur" to HunterCrimson
        else -> "Fuyard" to RunnerEmerald
    }

    val componentPills = buildList {
        if (b.survivalPoints > 0 || agent.initialRole == PlayerRole.RUNNER) {
            add("${b.survivalMinutes} min (+${b.survivalPoints})" to RunnerEmerald)
        }
        if (b.capturesCount > 0) {
            add("${b.capturesCount} capt. (+${b.capturePoints})" to HunterCrimson)
        }
        if (b.extractionBonus > 0) {
            add("Extrait (+${b.extractionBonus})" to SparkGold)
        }
        if (b.lastRunnerCapturedBonus > 0) {
            add("Dernier (+${b.lastRunnerCapturedBonus})" to TelemetryCyan)
        }
        if (b.victoryBonus > 0) {
            val label = if (b.uncapturedRunnerWinMultiplierApplied) {
                "Victoire ×2 (+${b.victoryBonus})"
            } else {
                "Victoire (+${b.victoryBonus})"
            }
            add(label to TacticalAmber)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PlayerAvatarCircle(
            callsign = agent.callsign,
            avatarData = agent.avatarData,
            borderColor = borderColor,
            size = 42.dp,
            borderWidth = if (agent.isHuman) 2.5.dp else 1.5.dp
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (agent.isHuman) "${agent.callsign} (toi)" else agent.callsign,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (agent.isHuman) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (agent.isHuman) TacticalAmber else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                SummaryChip(
                    label = statusBadge.first,
                    bg = statusBadge.second.copy(alpha = 0.16f),
                    fg = statusBadge.second,
                    border = statusBadge.second.copy(alpha = 0.45f)
                )
            }

            if (componentPills.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    componentPills.forEach { (text, color) ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelSmall,
                            color = color,
                            modifier = Modifier
                                .background(ElevatedSlate, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        Text(
            text = "+${b.total} pts",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = if (b.total > 0) TacticalAmber else TextMuted,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun ScoringRulesReferenceCard(
    teamRole: PlayerRole,
    isExtractionMode: Boolean = false
) {
    val isHunter = teamRole == PlayerRole.HUNTER
    val accent = if (isHunter) HunterCrimson else RunnerEmerald
    val container = if (isHunter) HunterCrimsonContainer else RunnerEmeraldContainer

    Surface(
        color = RadarSlate,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SurfaceBorder, RoundedCornerShape(20.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Barème appliqué · ${if (isHunter) "Chasseurs" else "Fuyards"}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Surface(
                color = container.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            ) {
                Text(
                    text = if (isHunter) {
                        "• +25 pts par joueur attrapé\n• +300 pts par chasseur en cas de victoire"
                    } else if (isExtractionMode) {
                        "• +5 pts par minute complète survécue\n• +200 pts d'extraction réussie en zone finale\n• +150 pts en cas de victoire (×2 si non attrapé)"
                    } else {
                        "• +5 pts par minute complète survécue\n• +100 pts si dernier fuyard attrapé\n• +150 pts en cas de victoire (×2 si non attrapé)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

@Composable
private fun SummaryChip(
    label: String,
    bg: Color,
    fg: Color,
    border: Color
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.border(1.dp, border, RoundedCornerShape(8.dp))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
