package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.auth.AuthSession
import com.example.data.local.LeaderboardEntryEntity
import com.example.data.local.PlayerPreferences
import com.example.data.remote.AppUpdateStatus
import com.example.data.remote.ServerSyncState
import com.example.ui.components.PlayerAvatarCircle
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.OledThemeMode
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
fun ProfileScreen(
    preferences: PlayerPreferences,
    userLeaderboardEntry: LeaderboardEntryEntity?,
    serverSyncState: ServerSyncState,
    onSaveCallsign: (String) -> Unit,
    onPickProfilePhoto: (Uri) -> Unit,
    onResetProfilePhoto: () -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleOsmTiles: (Boolean) -> Unit,
    deviceSupportsOled: Boolean = false,
    onSelectOledThemeMode: (OledThemeMode) -> Unit = {},
    onRefreshServerSync: () -> Unit,
    onOpenLeaderboard: () -> Unit,
    appUpdateStatus: AppUpdateStatus = AppUpdateStatus.UpToDate,
    isCheckingUpdate: Boolean = false,
    onCheckForUpdate: () -> Unit = {},
    onDownloadUpdate: (String) -> Unit = {},
    onShareAppClick: ((Boolean) -> Unit) -> Unit = { it(false) },
    isAdmin: Boolean = false,
    onOpenAdminDashboard: () -> Unit = {},
    authSession: AuthSession? = null,
    onOpenAccountManager: () -> Unit = {},
    onSignOut: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var callsignDraft by remember { mutableStateOf(preferences.callsign) }
    var callsignSavedFeedback by remember { mutableStateOf(false) }
    var rulesExpanded by remember { mutableStateOf(false) }
    // 0 = idle, 1 = loading, 2 = copied, 3 = unavailable
    var shareCopyState by remember { mutableStateOf(0) }

    LaunchedEffect(preferences.callsign) {
        callsignDraft = preferences.callsign
    }
    LaunchedEffect(callsignSavedFeedback) {
        if (callsignSavedFeedback) {
            delay(2_200L)
            callsignSavedFeedback = false
        }
    }
    LaunchedEffect(shareCopyState) {
        if (shareCopyState == 2 || shareCopyState == 3) {
            delay(2_600L)
            shareCopyState = 0
        }
    }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickProfilePhoto(uri)
        }
    }

    val totalPts = userLeaderboardEntry?.totalPoints ?: 0
    val level = (totalPts / 100) + 1
    val xpInLevel = totalPts % 100
    val rankTitle = when {
        totalPts >= 5000 -> "Légende"
        totalPts >= 3000 -> "Ombre Élite"
        totalPts >= 1500 -> "Traqueur"
        totalPts >= 500 -> "Éclaireur"
        else -> "Recrue"
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Profil",
                        style = MaterialTheme.typography.displaySmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "$rankTitle · $totalPts pts",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            // Level & Leaderboard access card
            item {
                Surface(
                    color = RadarSlate,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenLeaderboard() }
                        .testTag("profile_open_leaderboard")
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = RunnerEmeraldContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.border(
                                    1.dp,
                                    RunnerEmerald.copy(alpha = 0.5f),
                                    RoundedCornerShape(8.dp)
                                )
                            ) {
                                Text(
                                    text = "NIV $level · ${rankTitle.uppercase()}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = RunnerEmerald,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("Classement", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Classement",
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

                        Text(
                            text = "$xpInLevel / 100 XP vers le niveau ${level + 1}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                            color = TextSecondary
                        )
                    }
                }
            }

            // Account & Security Manager card
            if (authSession != null) {
                item {
                    val isGuest = !authSession.hasLinkedEmail
                    Text(
                        text = if (isGuest) "SAUVEGARDE DU COMPTE" else "COMPTE & SÉCURITÉ",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoFontFamily,
                            letterSpacing = 0.9.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = TextMuted,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = RadarSlate,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                if (isGuest) TacticalAmber.copy(alpha = 0.45f) else SurfaceBorder,
                                RoundedCornerShape(14.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ProfileIconBadge(
                                    icon = Icons.Default.Security,
                                    tint = if (isGuest) TacticalAmber else RunnerEmerald,
                                    bg = ElevatedSlate
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = when {
                                            authSession.hasLinkedEmail -> authSession.email
                                            !authSession.pendingEmail.isNullOrBlank() -> "En attente : ${authSession.pendingEmail}"
                                            else -> "Compte invité · Non sauvegardé"
                                        },
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when {
                                            authSession.hasLinkedEmail && authSession.emailConfirmed ->
                                                "Email vérifié · Récupération active"
                                            authSession.hasLinkedEmail ->
                                                "Compte connecté · Email de récupération"
                                            !authSession.pendingEmail.isNullOrBlank() ->
                                                "Cliquez sur le lien reçu par email pour activer la sauvegarde"
                                            else ->
                                                "Ajoutez un email pour conserver votre compte et vos scores"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onOpenAccountManager,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = RunnerEmerald,
                                        contentColor = ObsidianBg
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("profile_manage_account_button")
                                ) {
                                    Icon(Icons.Default.ManageAccounts, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isGuest) "Ajouter un email" else "Gérer le compte",
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }

                                if (!isGuest) {
                                    OutlinedButton(
                                        onClick = onSignOut,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            .testTag("profile_sign_out_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Logout,
                                            contentDescription = "Se déconnecter",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Admin Console card (visible uniquement pour les comptes vérifiés dans public.app_admins)
            if (isAdmin) {
                item {
                    Text(
                        text = "ADMINISTRATION",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoFontFamily,
                            letterSpacing = 0.9.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = StormViolet,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = RadarSlate,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, StormViolet.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ProfileIconBadge(
                                    icon = Icons.Default.AdminPanelSettings,
                                    tint = StormViolet,
                                    bg = StormVioletContainer
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "Console Admin Supabase",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "Ajouter/supprimer des utilisateurs, gérer les parties et les données",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }

                            Button(
                                onClick = onOpenAdminDashboard,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StormViolet,
                                    contentColor = ObsidianBg
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("profile_open_admin_button")
                            ) {
                                Icon(Icons.Default.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Ouvrir la console admin", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Callsign card
            item {
                Text(
                    text = "IDENTITÉ",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoFontFamily,
                        letterSpacing = 0.9.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = TextMuted,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = RadarSlate,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            PlayerAvatarCircle(
                                callsign = preferences.callsign,
                                avatarData = preferences.avatarData,
                                borderColor = RunnerEmerald,
                                size = 64.dp,
                                borderWidth = 2.5.dp
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Photo de profil", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("choose_avatar_button")
                                    ) {
                                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (preferences.avatarData == null) "Choisir" else "Changer",
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    if (preferences.avatarData != null) {
                                        OutlinedButton(
                                            onClick = onResetProfilePhoto,
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                            modifier = Modifier
                                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                                .testTag("reset_avatar_button")
                                        ) {
                                            Icon(Icons.Default.RestartAlt, contentDescription = "Avatar par défaut", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = SurfaceBorder)

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ProfileIconBadge(
                                icon = Icons.Default.Badge,
                                tint = TelemetryCyan,
                                bg = TelemetryCyanContainer
                            )
                            Text("Pseudo en partie", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        }
                        val trimmedDraft = callsignDraft.trim()
                        val canSaveCallsign = trimmedDraft.length >= 2 && trimmedDraft != preferences.callsign
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = callsignDraft,
                                onValueChange = {
                                    callsignDraft = it.take(20)
                                    callsignSavedFeedback = false
                                },
                                label = { Text("Nom de joueur") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).testTag("callsign_input")
                            )
                            Button(
                                onClick = {
                                    onSaveCallsign(trimmedDraft)
                                    callsignSavedFeedback = true
                                },
                                enabled = canSaveCallsign,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = RunnerEmerald,
                                    contentColor = ObsidianBg,
                                    disabledContainerColor = ElevatedSlate,
                                    disabledContentColor = TextSecondary
                                ),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 54.dp, minHeight = 54.dp)
                                    .testTag("save_callsign_button")
                            ) {
                                Icon(
                                    imageVector = if (callsignSavedFeedback) Icons.Default.Check else Icons.Default.Save,
                                    contentDescription = "Sauvegarder"
                                )
                            }
                        }
                        if (callsignSavedFeedback) {
                            Text(
                                text = "Pseudo enregistré",
                                style = MaterialTheme.typography.labelMedium,
                                color = RunnerEmerald,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        val connected = serverSyncState == ServerSyncState.CONNECTED
                        Surface(
                            color = ElevatedSlate,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onRefreshServerSync)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = serverSyncState.labelFr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (connected) RunnerEmerald else TacticalAmber
                                )
                                Text(
                                    text = if (preferences.playerId.isNotBlank()) "ID ${preferences.playerId.take(8)}" else "ID --",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Preferences card
            item {
                Text(
                    text = "PRÉFÉRENCES",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoFontFamily,
                        letterSpacing = 0.9.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = TextMuted,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = RadarSlate,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SurfaceBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        PrefSwitchRow(
                            icon = Icons.Default.Vibration,
                            iconTint = TacticalAmber,
                            iconBg = TacticalAmberContainer,
                            title = "Vibrations",
                            subtitle = "Vibre lors des pings, captures et alertes",
                            checked = preferences.hapticsEnabled,
                            onCheckedChange = onToggleHaptics
                        )
                        HorizontalDivider(color = SurfaceBorder)
                        PrefSwitchRow(
                            icon = Icons.Default.Map,
                            iconTint = TelemetryCyan,
                            iconBg = TelemetryCyanContainer,
                            title = "Carte OpenStreetMap",
                            subtitle = "Affiche les rues réelles sous le radar",
                            checked = preferences.osmTilesEnabled,
                            onCheckedChange = onToggleOsmTiles
                        )
                        HorizontalDivider(color = SurfaceBorder)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ProfileIconBadge(
                                    icon = Icons.Default.Contrast,
                                    tint = StormViolet,
                                    bg = StormVioletContainer
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = "Affichage OLED (Noir pur)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = if (deviceSupportsOled) {
                                            "Écran OLED/HDR détecté · actif par défaut"
                                        } else {
                                            "Écran standard détecté · forçable manuellement"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OledThemeMode.entries.forEach { mode ->
                                    val selected = preferences.oledThemeMode == mode
                                    val pillShape = RoundedCornerShape(12.dp)
                                    Surface(
                                        color = if (selected) RunnerEmeraldContainer else ElevatedSlate,
                                        shape = pillShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .border(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) RunnerEmerald else SurfaceBorder,
                                                shape = pillShape
                                            )
                                            .clip(pillShape)
                                            .clickable { onSelectOledThemeMode(mode) }
                                            .testTag("oled_mode_${mode.storageValue}")
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = mode.labelFr,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) RunnerEmerald else TextPrimary,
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
            }

            // Collapsible Rules accordion card
            item {
                val rulesShape = RoundedCornerShape(14.dp)
                Surface(
                    color = RadarSlate,
                    shape = rulesShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SurfaceBorder, rulesShape)
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .clip(rulesShape)
                                .clickable { rulesExpanded = !rulesExpanded }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("profile_rules_toggle"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                ProfileIconBadge(
                                    icon = Icons.AutoMirrored.Filled.MenuBook,
                                    tint = RunnerEmerald,
                                    bg = RunnerEmeraldContainer
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text("Règles du jeu", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                    Text(
                                        text = if (rulesExpanded) "Masquer le guide" else "5 modes & règles clés",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (rulesExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (rulesExpanded) "Réduire les règles" else "Afficher les règles",
                                tint = TextSecondary
                            )
                        }

                        AnimatedVisibility(visible = rulesExpanded) {
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                HorizontalDivider(color = SurfaceBorder)
                                ManualItem(
                                    number = "1",
                                    title = "Salon en ligne & vrais joueurs",
                                    body = "L'hôte crée un salon en ligne, partage le QR code ou code, puis attribue le rôle Chasseur ou Fuyard à chaque joueur avant de lancer."
                                )
                                HorizontalDivider(color = SurfaceBorder)
                                ManualItem(
                                    number = "2",
                                    title = "Révélation périodique des fuyards",
                                    body = "La position des fuyards reste affichée de manière fixe avec leur photo et pseudo jusqu'à l'actualisation suivante (jusqu'à 15 min d'intervalle)."
                                )
                                HorizontalDivider(color = SurfaceBorder)
                                ManualItem(
                                    number = "3",
                                    title = "Capture à tout moment par code",
                                    body = "Sans détection de proximité : appuyez sur Attraper à n'importe quel moment et saisissez le code secret à 4 chiffres du fuyard."
                                )
                                HorizontalDivider(color = SurfaceBorder)
                                ManualItem(
                                    number = "4",
                                    title = "5 modes de jeu",
                                    body = "Classique (traque libre ou en zone), Zombie (fuyards capturés convertis en chasseurs), Tempête (zone qui rétrécit), Extraction (rejoindre les zones successives jusqu'à la finale) et Traque / Grande échelle (longue durée avec flou progressif et final en direct)."
                                )
                            }
                        }
                    }
                }
            }

            // Application version & Supabase update status card
            item {
                Text(
                    text = "APPLICATION",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = MonoFontFamily,
                        letterSpacing = 0.9.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = TextMuted,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(Modifier.height(8.dp))
                val availableInfo = when (appUpdateStatus) {
                    is AppUpdateStatus.OptionalAvailable -> appUpdateStatus.info
                    is AppUpdateStatus.RequiredBlocked -> appUpdateStatus.info
                    AppUpdateStatus.UpToDate -> null
                }
                Surface(
                    color = RadarSlate,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (availableInfo != null) RunnerEmerald.copy(alpha = 0.5f) else SurfaceBorder,
                            RoundedCornerShape(14.dp)
                        )
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                ProfileIconBadge(
                                    icon = Icons.Default.SystemUpdate,
                                    tint = if (availableInfo != null) RunnerEmerald else TelemetryCyan,
                                    bg = if (availableInfo != null) RunnerEmeraldContainer else TelemetryCyanContainer
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.APP_VERSION_CODE})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = if (availableInfo != null) {
                                            "Version v${availableInfo.latestVersionName} disponible sur Supabase"
                                        } else {
                                            "Application à jour"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (availableInfo != null) RunnerEmerald else TextSecondary
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onCheckForUpdate,
                                enabled = !isCheckingUpdate,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("profile_check_update_button")
                            ) {
                                if (isCheckingUpdate) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TextSecondary)
                                } else {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text("Vérifier", maxLines = 1, softWrap = false)
                            }

                            if (availableInfo != null && availableInfo.downloadUrl.isNotBlank()) {
                                Button(
                                    onClick = { onDownloadUpdate(availableInfo.downloadUrl) },
                                    colors = ButtonDefaults.buttonColors(containerColor = RunnerEmerald, contentColor = ObsidianBg),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("profile_download_update_button")
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Mettre à jour", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                shareCopyState = 1
                                onShareAppClick { success ->
                                    shareCopyState = if (success) 2 else 3
                                }
                            },
                            enabled = shareCopyState != 1,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("profile_share_app_button")
                        ) {
                            when (shareCopyState) {
                                1 -> CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = TelemetryCyan
                                )
                                2 -> Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = RunnerEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                else -> Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = stringResource(R.string.share_app_icon_desc),
                                    tint = if (shareCopyState == 3) TacticalAmber else TelemetryCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = when (shareCopyState) {
                                    1 -> stringResource(R.string.share_app_loading)
                                    2 -> stringResource(R.string.share_app_copied_title)
                                    3 -> stringResource(R.string.share_app_unavailable)
                                    else -> stringResource(R.string.share_app_profile_button)
                                },
                                color = when (shareCopyState) {
                                    2 -> RunnerEmerald
                                    3 -> TacticalAmber
                                    else -> TextPrimary
                                },
                                fontWeight = if (shareCopyState == 2) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileIconBadge(
    icon: ImageVector,
    tint: Color,
    @Suppress("UNUSED_PARAMETER") bg: Color
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ElevatedSlate)
            .border(1.dp, SurfaceBorder, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun PrefSwitchRow(
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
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
            ProfileIconBadge(icon = icon, tint = iconTint, bg = iconBg)
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBg,
                checkedTrackColor = RunnerEmerald
            )
        )
    }
}

@Composable
private fun ManualItem(number: String, title: String, body: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            color = ElevatedSlate,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.size(26.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(number, style = MaterialTheme.typography.labelLarge, color = RunnerEmerald, fontWeight = FontWeight.Bold)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(body, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
    }
}
