package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.LeaderboardEntryEntity
import com.example.data.local.MatchHistoryEntity
import com.example.domain.GeoUtils
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.HunterCrimson
import com.example.ui.theme.HunterCrimsonContainer
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RankBronze
import com.example.ui.theme.RankSilver
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.RunnerEmeraldContainer
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalAmberContainer
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LeaderboardAndHistoryScreen(
    leaderboard: List<LeaderboardEntryEntity>,
    history: List<MatchHistoryEntity>,
    onClearHistory: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Classement, 1 = Historique

    Box(modifier = modifier.fillMaxSize().background(ObsidianBg), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.fillMaxSize().widthIn(max = 620.dp)) {
            // Top bar consistent with SalonScreen
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (onBack != null) 8.dp else 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) {
                        IconButton(onClick = onBack, modifier = Modifier.size(48.dp).testTag("ranking_back_button")) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Retour",
                                tint = TextPrimary
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = "Classement",
                        style = if (onBack == null) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }

                if (selectedTab == 1 && history.isNotEmpty()) {
                    IconButton(onClick = onClearHistory, modifier = Modifier.size(48.dp).testTag("clear_history_button")) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Effacer l'historique", tint = TextMuted)
                    }
                }
            }

            // Rounded pill segmented switcher
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(16.dp))
            ) {
                Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RankingSegmentPill(
                        label = "Classement",
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f).testTag("tab_leaderboard")
                    )
                    RankingSegmentPill(
                        label = "Historique (${history.size}/10)",
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.weight(1f).testTag("tab_history")
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            if (selectedTab == 0) {
                LeaderboardTabContent(leaderboard = leaderboard, modifier = Modifier.weight(1f))
            } else {
                HistoryTabContent(history = history, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RankingSegmentPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) ElevatedSlate else Color.Transparent,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .border(
                width = 1.dp,
                color = if (selected) RunnerEmerald.copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) RunnerEmerald else TextSecondary,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LeaderboardTabContent(
    leaderboard: List<LeaderboardEntryEntity>,
    modifier: Modifier = Modifier
) {
    val currentUserRank = leaderboard.indexOfFirst { it.isCurrentUser }.let { if (it >= 0) it + 1 else null }
    val currentUserEntry = leaderboard.firstOrNull { it.isCurrentUser }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (currentUserEntry != null && currentUserRank != null) {
            val userLevel = (currentUserEntry.totalPoints / 100) + 1
            val userWinRate = if (currentUserEntry.matchesPlayed > 0) {
                (currentUserEntry.wins * 100) / currentUserEntry.matchesPlayed
            } else {
                0
            }
            item {
                Surface(
                    color = RunnerEmeraldContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, RunnerEmerald.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f).padding(end = 10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(RunnerEmerald),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "#$currentUserRank",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ObsidianBg,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("Votre position", style = MaterialTheme.typography.labelSmall, color = RunnerEmerald)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = currentUserEntry.callsign,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Surface(
                                        color = ObsidianBg.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "Niv. $userLevel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = RunnerEmerald,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${currentUserEntry.wins}/${currentUserEntry.matchesPlayed} victoires · $userWinRate%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = "${currentUserEntry.totalPoints} pts",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TacticalAmber,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Scoring guide summary
        item {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(20.dp))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TacticalAmberContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.MilitaryTech, contentDescription = null, tint = TacticalAmber, modifier = Modifier.size(20.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Barème des points", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text(
                            text = "Fuyard : +5 pts/min survécue · +100 pts dernier attrapé · +150 pts victoire (×2 si non attrapé)\nChasseur : +25 pts/joueur attrapé · +300 pts victoire",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        if (leaderboard.isEmpty()) {
            item {
                Surface(
                    color = RadarSlate,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SurfaceBorder, RoundedCornerShape(20.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = TextMuted, modifier = Modifier.size(38.dp))
                        Text("Classement en attente", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text(
                            "Terminez une partie en ligne pour apparaître dans le classement global.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        itemsIndexed(leaderboard, key = { _, item -> item.playerId }) { index, entry ->
            val rank = index + 1
            val rankColor = when (rank) {
                1 -> TacticalAmber
                2 -> RankSilver
                3 -> RankBronze
                else -> TextSecondary
            }
            val playerLevel = (entry.totalPoints / 100) + 1
            val winRate = if (entry.matchesPlayed > 0) {
                (entry.wins * 100) / entry.matchesPlayed
            } else {
                0
            }

            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        if (entry.isCurrentUser) RunnerEmerald.copy(alpha = 0.65f) else SurfaceBorder,
                        RoundedCornerShape(18.dp)
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f).padding(end = 10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(rankColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (rank == 1) {
                                Icon(Icons.Default.EmojiEvents, contentDescription = "1er", tint = TacticalAmber, modifier = Modifier.size(20.dp))
                            } else {
                                Text("#$rank", style = MaterialTheme.typography.labelLarge, color = rankColor)
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = entry.callsign,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (entry.isCurrentUser) RunnerEmerald else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    color = if (entry.isCurrentUser) RunnerEmeraldContainer else ElevatedSlate,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "Niv. $playerLevel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (entry.isCurrentUser) RunnerEmerald else TextSecondary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${entry.wins}/${entry.matchesPlayed} victoires · $winRate%",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Text(
                        text = "${entry.totalPoints} pts",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (rank <= 3) TacticalAmber else TextPrimary,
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
private fun HistoryTabContent(
    history: List<MatchHistoryEntity>,
    modifier: Modifier = Modifier
) {
    val totalMatches = history.size
    val wins = history.count { it.playerWon }
    val winRate = if (totalMatches > 0) (wins * 100) / totalMatches else 0
    val totalCaptures = history.sumOf { it.capturesCount }
    val totalEvasions = history.sumOf { it.evasionsCount }
    val totalDistance = history.sumOf { it.distanceMeters }
    val dateFormatter = remember { SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(20.dp))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SummaryStatCol("$totalMatches ($winRate%)", "Parties", Modifier.weight(1f))
                    VerticalDivider(modifier = Modifier.height(34.dp), color = SurfaceBorder)
                    SummaryStatCol("$totalCaptures / $totalEvasions", "Capt. / Évas.", Modifier.weight(1f))
                    VerticalDivider(modifier = Modifier.height(34.dp), color = SurfaceBorder)
                    SummaryStatCol(GeoUtils.formatDistance(totalDistance), "Distance", Modifier.weight(1f))
                }
            }
        }

        if (history.isEmpty()) {
            item {
                Surface(
                    color = RadarSlate,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SurfaceBorder, RoundedCornerShape(20.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, tint = TextMuted, modifier = Modifier.size(38.dp))
                        Text("Aucune partie enregistrée", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text(
                            "Lancez une partie depuis l'accueil pour cumuler des points.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        } else {
            items(history, key = { it.id }) { entry ->
                val resultColor = if (entry.playerWon) RunnerEmerald else HunterCrimson
                val resultBg = if (entry.playerWon) RunnerEmeraldContainer else HunterCrimsonContainer
                Surface(
                    color = RadarSlate,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SurfaceBorder, RoundedCornerShape(20.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(color = resultBg, shape = RoundedCornerShape(8.dp)) {
                                    Text(
                                        text = if (entry.playerWon) "Victoire" else "Défaite",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = resultColor,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(entry.playerRole, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            }
                            Text("+${entry.scoreEarned} pts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = TacticalAmber)
                        }
                        HorizontalDivider(color = SurfaceBorder)
                        Text(entry.arenaName, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Text(
                            text = "${GeoUtils.formatDuration(entry.durationElapsedSeconds)} · ${GeoUtils.formatDistance(entry.distanceMeters)} · ${entry.capturesCount} capt. · ${entry.evasionsCount} évas. · ${dateFormatter.format(Date(entry.playedAtEpochMs))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStatCol(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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
