package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.AdminMatchRecord
import com.example.data.remote.AdminOverview
import com.example.data.remote.AdminUserRecord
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
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private enum class AdminTab(val label: String) {
    USERS("Utilisateurs"),
    MATCHES("Parties"),
    SYSTEM("Système")
}

@Composable
fun AdminDashboardScreen(
    currentUserId: String,
    overview: AdminOverview?,
    users: List<AdminUserRecord>,
    matches: List<AdminMatchRecord>,
    isBusy: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onBack: () -> Unit,
    onRefresh: (String) -> Unit,
    onSearchUsers: (String) -> Unit,
    onCreateUser: (email: String, password: String, callsign: String, autoConfirm: Boolean, searchQuery: String, onSuccess: () -> Unit) -> Unit,
    onUpdateUser: (
        targetUserId: String,
        callsign: String,
        totalPoints: Int,
        matchesPlayed: Int,
        wins: Int,
        totalCaptures: Int,
        totalEscapes: Int,
        newPassword: String?,
        isAdmin: Boolean?,
        searchQuery: String,
        onSuccess: () -> Unit
    ) -> Unit,
    onDeleteUser: (targetUserId: String, searchQuery: String) -> Unit,
    onCloseMatch: (matchId: String, deleteRow: Boolean) -> Unit,
    onKickMatchPlayer: (matchId: String, playerId: String) -> Unit,
    onCleanupDatabase: (deleteStaleMatches: Boolean, deleteOrphanGuests: Boolean, searchQuery: String) -> Unit,
    onUpdateAppRelease: (latestVersionCode: Int, minSupportedCode: Int, versionName: String, releaseNotes: String, downloadUrl: String?) -> Unit,
    onClearFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf(AdminTab.USERS) }
    var searchQuery by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingUser by remember { mutableStateOf<AdminUserRecord?>(null) }
    var deletingUser by remember { mutableStateOf<AdminUserRecord?>(null) }
    var showPurgeGuestsConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefresh("")
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("admin_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Retour",
                        tint = TextPrimary
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AdminPanelSettings,
                            contentDescription = null,
                            tint = StormViolet,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Console Admin",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                    Text(
                        text = "Base Supabase · Accès vérifié serveur",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                IconButton(
                    onClick = { onRefresh(searchQuery) },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("admin_refresh_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = TelemetryCyan)
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Actualiser",
                            tint = TelemetryCyan
                        )
                    }
                }
            }

            // Feedback banners
            if (errorMessage != null) {
                AdminFeedbackBanner(
                    text = errorMessage,
                    isError = true,
                    onDismiss = onClearFeedback
                )
            } else if (infoMessage != null) {
                AdminFeedbackBanner(
                    text = infoMessage,
                    isError = false,
                    onDismiss = onClearFeedback
                )
            }

            // Segmented Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(RadarSlate)
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AdminTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    val countSuffix = when (tab) {
                        AdminTab.USERS -> overview?.let { " (${it.totalUsers})" }.orEmpty()
                        AdminTab.MATCHES -> overview?.let { " (${it.activeMatches})" }.orEmpty()
                        AdminTab.SYSTEM -> ""
                    }
                    Surface(
                        color = if (selected) StormVioletContainer else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selectedTab = tab }
                            .testTag("admin_tab_${tab.name.lowercase()}")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                            Text(
                                text = "${tab.label}$countSuffix",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) StormViolet else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Tab content
            when (selectedTab) {
                AdminTab.USERS -> AdminUsersTab(
                    currentUserId = currentUserId,
                    overview = overview,
                    users = users,
                    searchQuery = searchQuery,
                    isBusy = isBusy,
                    onSearchQueryChange = { searchQuery = it },
                    onSubmitSearch = { onSearchUsers(searchQuery) },
                    onOpenCreateUser = { showCreateDialog = true },
                    onEditUser = { editingUser = it },
                    onDeleteUser = { deletingUser = it },
                    modifier = Modifier.weight(1f)
                )

                AdminTab.MATCHES -> AdminMatchesTab(
                    matches = matches,
                    isBusy = isBusy,
                    onCloseMatch = onCloseMatch,
                    onKickPlayer = onKickMatchPlayer,
                    onCleanupStale = { onCleanupDatabase(true, false, searchQuery) },
                    modifier = Modifier.weight(1f)
                )

                AdminTab.SYSTEM -> AdminSystemTab(
                    overview = overview,
                    isBusy = isBusy,
                    onSaveRelease = onUpdateAppRelease,
                    onCleanupStaleMatches = { onCleanupDatabase(true, false, searchQuery) },
                    onRequestPurgeGuests = { showPurgeGuestsConfirm = true },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showCreateDialog) {
        AdminCreateUserDialog(
            isBusy = isBusy,
            onDismiss = { showCreateDialog = false },
            onCreate = { email, password, callsign, autoConfirm ->
                onCreateUser(email, password, callsign, autoConfirm, searchQuery) {
                    showCreateDialog = false
                }
            }
        )
    }

    editingUser?.let { target ->
        AdminEditUserDialog(
            user = target,
            currentUserId = currentUserId,
            isBusy = isBusy,
            onDismiss = { editingUser = null },
            onSave = { callsign, pts, played, wins, caps, escs, newPwd, isAdmin ->
                onUpdateUser(target.id, callsign, pts, played, wins, caps, escs, newPwd, isAdmin, searchQuery) {
                    editingUser = null
                }
            }
        )
    }

    deletingUser?.let { target ->
        AdminConfirmDeleteUserDialog(
            user = target,
            isBusy = isBusy,
            onDismiss = { deletingUser = null },
            onConfirmDelete = {
                onDeleteUser(target.id, searchQuery)
                deletingUser = null
            }
        )
    }

    if (showPurgeGuestsConfirm) {
        AlertDialog(
            onDismissRequest = { showPurgeGuestsConfirm = false },
            containerColor = RadarSlate,
            shape = RoundedCornerShape(18.dp),
            title = { Text("Purger les invités inactifs ?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Supprime uniquement les comptes invités sans email, avec 0 partie jouée et inactifs depuis plus de 30 jours (par lot de 100).",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPurgeGuestsConfirm = false
                        onCleanupDatabase(true, true, searchQuery)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TacticalAmber, contentColor = ObsidianBg),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Purger", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showPurgeGuestsConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Annuler", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun AdminFeedbackBanner(
    text: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val bg = if (isError) HunterCrimsonContainer else RunnerEmeraldContainer
    val fg = if (isError) HunterCrimson else RunnerEmerald
    Surface(
        color = bg,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = fg,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "Fermer le message", tint = fg, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun AdminUsersTab(
    currentUserId: String,
    overview: AdminOverview?,
    users: List<AdminUserRecord>,
    searchQuery: String,
    isBusy: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onOpenCreateUser: () -> Unit,
    onEditUser: (AdminUserRecord) -> Unit,
    onDeleteUser: (AdminUserRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (overview != null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AdminStatTile("Total", overview.totalUsers.toString(), TextPrimary, Modifier.weight(1f))
                    AdminStatTile("Comptes", overview.confirmedUsers.toString(), RunnerEmerald, Modifier.weight(1f))
                    AdminStatTile("Invités", overview.guestUsers.toString(), TacticalAmber, Modifier.weight(1f))
                    AdminStatTile("Admins", overview.adminCount.toString(), StormViolet, Modifier.weight(1f))
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Email, pseudo ou ID…", maxLines = 1) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
                    trailingIcon = {
                        IconButton(onClick = onSubmitSearch) {
                            Icon(Icons.Default.Search, contentDescription = "Rechercher", tint = TelemetryCyan)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("admin_user_search_input")
                )
                Button(
                    onClick = onOpenCreateUser,
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = RunnerEmerald, contentColor = ObsidianBg),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 52.dp)
                        .testTag("admin_add_user_button")
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ajouter", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }

        if (users.isEmpty() && !isBusy) {
            item {
                Surface(
                    color = RadarSlate,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
                ) {
                    Text(
                        text = "Aucun utilisateur trouvé.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        }

        items(users, key = { it.id }) { user ->
            val isSelf = user.id == currentUserId
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        if (user.isAdmin) StormViolet.copy(alpha = 0.5f) else SurfaceBorder,
                        RoundedCornerShape(14.dp)
                    )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = user.callsign + if (isSelf) " (Vous)" else "",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = user.email.ifBlank { "Compte invité · ${user.id.take(8)}…" },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (user.isAdmin) {
                                AdminPill("ADMIN", StormViolet, StormVioletContainer)
                            }
                            if (user.isAnonymous || user.email.isBlank()) {
                                AdminPill("INVITÉ", TacticalAmber, TacticalAmberContainer)
                            } else if (user.emailConfirmed) {
                                AdminPill("VÉRIFIÉ", RunnerEmerald, RunnerEmeraldContainer)
                            }
                        }
                    }

                    Text(
                        text = "${user.totalPoints} pts · ${user.matchesPlayed} parties · ${user.wins} victoires · ${user.totalCaptures} captures",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                        color = TextMuted
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onEditUser(user) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = TelemetryCyan)
                            Spacer(Modifier.width(6.dp))
                            Text("Modifier", color = TextPrimary, maxLines = 1, softWrap = false)
                        }

                        if (!isSelf) {
                            OutlinedButton(
                                onClick = { onDeleteUser(user) },
                                enabled = !isBusy,
                                border = BorderStroke(1.dp, HunterCrimson.copy(alpha = 0.55f)),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp), tint = HunterCrimson)
                                Spacer(Modifier.width(6.dp))
                                Text("Supprimer", color = HunterCrimson, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminMatchesTab(
    matches: List<AdminMatchRecord>,
    isBusy: Boolean,
    onCloseMatch: (matchId: String, deleteRow: Boolean) -> Unit,
    onKickPlayer: (matchId: String, playerId: String) -> Unit,
    onCleanupStale: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedButton(
                onClick = onCleanupStale,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("admin_cleanup_matches_button")
            ) {
                Icon(Icons.Default.CleaningServices, contentDescription = null, tint = TacticalAmber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Nettoyer les parties expirées", color = TextPrimary, fontWeight = FontWeight.SemiBold)
            }
        }

        if (matches.isEmpty() && !isBusy) {
            item {
                Surface(
                    color = RadarSlate,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
                ) {
                    Text(
                        text = "Aucune partie enregistrée sur le serveur.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        }

        items(matches, key = { it.id }) { match ->
            val isFinished = match.status.equals("FINISHED", ignoreCase = true)
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        if (!isFinished) RunnerEmerald.copy(alpha = 0.4f) else SurfaceBorder,
                        RoundedCornerShape(14.dp)
                    )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "#${match.sessionCode} · ${match.arenaName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Hôte : ${match.hostCallsign} · Mode ${match.gameMode} · ${match.players.size} joueur(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        AdminPill(
                            label = match.status,
                            fg = if (isFinished) TextMuted else RunnerEmerald,
                            bg = if (isFinished) ElevatedSlate else RunnerEmeraldContainer
                        )
                    }

                    if (match.players.isNotEmpty()) {
                        HorizontalDivider(color = SurfaceBorder)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            match.players.forEach { player ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${player.callsign} (${player.role})" +
                                            when {
                                                player.extracted -> " · Extrait"
                                                player.captured -> " · Capturé"
                                                else -> ""
                                            },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!isFinished) {
                                        IconButton(
                                            onClick = { onKickPlayer(match.id, player.playerId) },
                                            enabled = !isBusy
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Expulser ${player.callsign}",
                                                tint = HunterCrimson,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isFinished) {
                            OutlinedButton(
                                onClick = { onCloseMatch(match.id, false) },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.StopCircle, contentDescription = null, tint = TacticalAmber, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Clôturer", color = TacticalAmber)
                            }
                        }
                        OutlinedButton(
                            onClick = { onCloseMatch(match.id, true) },
                            enabled = !isBusy,
                            border = BorderStroke(1.dp, HunterCrimson.copy(alpha = 0.55f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = HunterCrimson, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Supprimer", color = HunterCrimson)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminSystemTab(
    overview: AdminOverview?,
    isBusy: Boolean,
    onSaveRelease: (latestVersionCode: Int, minSupportedCode: Int, versionName: String, releaseNotes: String, downloadUrl: String?) -> Unit,
    onCleanupStaleMatches: () -> Unit,
    onRequestPurgeGuests: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rel = overview?.appRelease
    var versionName by remember(rel?.latestVersionName) { mutableStateOf(rel?.latestVersionName ?: "1.0") }
    var versionCode by remember(rel?.latestVersionCode) { mutableStateOf((rel?.latestVersionCode ?: 1).toString()) }
    var minCode by remember(rel?.minSupportedVersionCode) { mutableStateOf((rel?.minSupportedVersionCode ?: 1).toString()) }
    var releaseNotes by remember(rel?.releaseNotes) { mutableStateOf(rel?.releaseNotes ?: "") }
    var downloadUrl by remember(rel?.downloadUrl) { mutableStateOf(rel?.downloadUrl ?: "") }
    var releaseError by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "RELEASE APK (app_releases)",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, letterSpacing = 0.8.sp),
                        color = TelemetryCyan,
                        fontWeight = FontWeight.Bold
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = versionName,
                            onValueChange = { versionName = it.take(24) },
                            label = { Text("Nom (ex: 1.8)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = versionCode,
                            onValueChange = { versionCode = it.filter(Char::isDigit).take(6) },
                            label = { Text("Build") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.8f)
                        )
                        OutlinedTextField(
                            value = minCode,
                            onValueChange = { minCode = it.filter { ch -> ch.isDigit() || ch == '-' }.take(6) },
                            label = { Text("Min") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.8f)
                        )
                    }

                    OutlinedTextField(
                        value = releaseNotes,
                        onValueChange = { releaseNotes = it.take(500) },
                        label = { Text("Notes de mise à jour") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = downloadUrl,
                        onValueChange = { downloadUrl = it.take(500) },
                        label = { Text("URL APK directe (https://…)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (releaseError != null) {
                        Text(
                            text = releaseError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = HunterCrimson
                        )
                    }

                    Button(
                        onClick = {
                            val latestCodeInt = versionCode.toIntOrNull() ?: 1
                            val minCodeInt = minCode.toIntOrNull() ?: -1
                            if (minCodeInt > latestCodeInt) {
                                releaseError = "La version minimale ($minCodeInt) ne peut pas dépasser la dernière build ($latestCodeInt)."
                            } else {
                                releaseError = null
                                onSaveRelease(
                                    latestCodeInt,
                                    minCodeInt,
                                    versionName.trim().ifBlank { "1.0" },
                                    releaseNotes.trim(),
                                    downloadUrl.trim().ifBlank { null }
                                )
                            }
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = RunnerEmerald, contentColor = ObsidianBg),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("admin_save_release_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Enregistrer la release", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "MAINTENANCE BASE DE DONNÉES",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, letterSpacing = 0.8.sp),
                        color = TacticalAmber,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedButton(
                        onClick = onCleanupStaleMatches,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, tint = TelemetryCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Supprimer les parties obsolètes", color = TextPrimary)
                    }
                    OutlinedButton(
                        onClick = onRequestPurgeGuests,
                        enabled = !isBusy,
                        border = BorderStroke(1.dp, TacticalAmber.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, tint = TacticalAmber, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Purger invités inactifs (> 30j, 0 partie)", color = TacticalAmber)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminStatTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = RadarSlate,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.border(1.dp, SurfaceBorder, RoundedCornerShape(12.dp))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                color = valueColor,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AdminPill(label: String, fg: Color, bg: Color) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.4f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
            color = fg,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}
