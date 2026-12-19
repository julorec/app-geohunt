package com.example

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.auth.AuthState
import com.example.data.remote.AppUpdateStatus
import com.example.ui.components.JoinViaQrFullScreen
import com.example.ui.screens.AccountManagerScreen
import com.example.ui.screens.ActiveMatchScreen
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.LeaderboardAndHistoryScreen
import com.example.ui.screens.LobbyScreen
import com.example.ui.screens.MandatoryUpdateFullScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SalonScreen
import com.example.ui.theme.ManhuntTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.OledDisplaySupport
import com.example.ui.theme.RadarSlate
import com.example.ui.theme.RunnerEmerald
import com.example.ui.theme.RunnerEmeraldContainer
import com.example.ui.theme.SurfaceBorder
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalAmberContainer
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.ManhuntViewModel

private const val ROUTE_LOBBY = "lobby"
private const val ROUTE_JOIN = "join"
private const val ROUTE_SALON = "salon"
private const val ROUTE_PROFILE = "profile"
private const val ROUTE_ACCOUNT_MANAGER = "account_manager"
private const val ROUTE_ADMIN_DASHBOARD = "admin_dashboard"
private const val ROUTE_RANKING = "ranking"

private data class NavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val TopTabs = listOf(
    NavTab(ROUTE_LOBBY, "Parties", Icons.Filled.SportsEsports, Icons.Outlined.SportsEsports),
    NavTab(ROUTE_RANKING, "Classement", Icons.Filled.EmojiEvents, Icons.Outlined.EmojiEvents),
    NavTab(ROUTE_PROFILE, "Profil", Icons.Filled.Person, Icons.Outlined.Person)
)

class MainActivity : ComponentActivity() {
    private lateinit var manhuntViewModel: ManhuntViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        manhuntViewModel = ViewModelProvider(this)[ManhuntViewModel::class.java]
        intent?.data?.let { manhuntViewModel.handleAuthDeepLink(it) }

        setContent {
            val preferences by manhuntViewModel.preferences.collectAsStateWithLifecycle()
            val deviceSupportsOled = remember { OledDisplaySupport.isOledSupported(this@MainActivity) }
            val isOledEnabled = OledDisplaySupport.resolveOledEnabled(
                mode = preferences.oledThemeMode,
                deviceSupportsOled = deviceSupportsOled
            )
            SideEffect {
                window.decorView.setBackgroundColor(
                    if (isOledEnabled) AndroidColor.BLACK else 0xFF0E1012.toInt()
                )
            }
            ManhuntTheme(isOled = isOledEnabled) {
                ManhuntApp(
                    viewModel = manhuntViewModel,
                    deviceSupportsOled = deviceSupportsOled
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (::manhuntViewModel.isInitialized) {
            intent.data?.let { manhuntViewModel.handleAuthDeepLink(it) }
        }
    }
}

@Composable
fun ManhuntApp(
    viewModel: ManhuntViewModel = viewModel(),
    deviceSupportsOled: Boolean = false
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val savedPlayZones by viewModel.savedPlayZones.collectAsStateWithLifecycle()
    val history by viewModel.matchHistory.collectAsStateWithLifecycle()
    val leaderboard by viewModel.leaderboard.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val hasPermission by viewModel.hasLocationPermission.collectAsStateWithLifecycle()
    val isSystemGpsEnabled by viewModel.isSystemGpsEnabled.collectAsStateWithLifecycle()
    val liveGps by viewModel.liveGps.collectAsStateWithLifecycle()
    val lobbyConfig by viewModel.lobbyConfig.collectAsStateWithLifecycle()
    val liveMatch by viewModel.liveMatch.collectAsStateWithLifecycle()
    val serverSyncState by viewModel.serverSyncState.collectAsStateWithLifecycle()
    val lobbySyncMessage by viewModel.lobbySyncMessage.collectAsStateWithLifecycle()
    val isGeneratingExtractionZones by viewModel.isGeneratingExtractionZones.collectAsStateWithLifecycle()
    val extractionZoneGenStatus by viewModel.extractionZoneGenStatus.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val authBusy by viewModel.authBusy.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()
    val authInfoMessage by viewModel.authInfoMessage.collectAsStateWithLifecycle()
    val pendingConfirmationEmail by viewModel.pendingConfirmationEmail.collectAsStateWithLifecycle()
    val appUpdateStatus by viewModel.appUpdateStatus.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
    val updateBannerDismissed by viewModel.updateBannerDismissed.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val adminOverview by viewModel.adminOverview.collectAsStateWithLifecycle()
    val adminUsers by viewModel.adminUsers.collectAsStateWithLifecycle()
    val adminMatches by viewModel.adminMatches.collectAsStateWithLifecycle()
    val adminBusy by viewModel.adminBusy.collectAsStateWithLifecycle()
    val adminError by viewModel.adminError.collectAsStateWithLifecycle()
    val adminInfoMessage by viewModel.adminInfoMessage.collectAsStateWithLifecycle()

    val openDownloadUrl: (String) -> Unit = { url ->
        // Sécurité : seuls les liens HTTPS sont ouverts pour le téléchargement d'APK
        if (url.startsWith("https://", ignoreCase = true)) {
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
    }

    val copyAppDownloadLink: ((Boolean) -> Unit) -> Unit = { onResult ->
        viewModel.resolveAppDownloadUrl { url ->
            if (!url.isNullOrBlank() && url.startsWith("https://", ignoreCase = true)) {
                val shareLaunched = runCatching {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Télécharger GeoHunt")
                        putExtra(Intent.EXTRA_TEXT, "Rejoins-moi sur GeoHunt : $url")
                    }
                    val chooser = Intent.createChooser(shareIntent, "Partager GeoHunt").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                }.isSuccess
                if (shareLaunched) {
                    onResult(true)
                } else {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("Lien GeoHunt", url))
                        onResult(true)
                    } else {
                        onResult(false)
                    }
                }
            } else {
                onResult(false)
            }
        }
    }

    // 1. Bloque l'application en plein écran si la version locale est inférieure au minimum requis sur Supabase
    val blockedUpdate = appUpdateStatus as? AppUpdateStatus.RequiredBlocked
    if (blockedUpdate != null) {
        MandatoryUpdateFullScreen(
            info = blockedUpdate.info,
            currentVersionName = BuildConfig.VERSION_NAME,
            currentVersionCode = BuildConfig.APP_VERSION_CODE,
            isChecking = isCheckingUpdate,
            onDownloadClick = openDownloadUrl,
            onRecheckClick = viewModel::checkForAppUpdate
        )
        return
    }

    // 2. Authentification sécurisée (accessible même en intérieur avant le verrouillage GPS)
    when (val currentAuth = authState) {
        AuthState.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBg),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = RunnerEmerald, strokeWidth = 2.5.dp)
            }
            return
        }
        AuthState.Unauthenticated,
        is AuthState.RecoveryPending -> {
            AuthScreen(
                authState = currentAuth,
                isSupabaseConfigured = viewModel.isSupabaseConfigured,
                isBusy = authBusy,
                errorMessage = authError,
                infoMessage = authInfoMessage,
                pendingConfirmationEmail = pendingConfirmationEmail,
                onQuickStart = viewModel::startQuickAccount,
                onSignIn = viewModel::signInWithEmail,
                onSignUp = viewModel::signUpWithEmail,
                onSendRecoveryEmail = viewModel::sendPasswordRecoveryEmail,
                onVerifyRecoveryCode = viewModel::verifyRecoveryCode,
                onCompletePasswordRecovery = viewModel::completePasswordRecovery,
                onCancelRecovery = viewModel::cancelPasswordRecovery,
                onResendConfirmation = viewModel::resendSignupConfirmation,
                onClearMessages = viewModel::clearAuthFeedback
            )
            return
        }
        is AuthState.Authenticated -> Unit
    }

    val authenticatedSession = (authState as AuthState.Authenticated).session

    val startupPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onLocationPermissionResult(granted)
    }

    // Demande automatiquement la permission GPS une fois authentifié
    LaunchedEffect(authenticatedSession.userId) {
        viewModel.refreshGpsStatus()
        if (!hasPermission) {
            startupPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    // Rafraîchit le GPS au retour premier plan et coupe le capteur en arrière-plan hors partie
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onAppForegroundChanged(true)
                Lifecycle.Event.ON_RESUME -> viewModel.refreshGpsStatus()
                Lifecycle.Event.ON_STOP -> viewModel.onAppForegroundChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 3. Le GPS est obligatoire pour accéder au terrain et jouer
    if (!hasPermission || !isSystemGpsEnabled) {
        GpsRequiredGateScreen(
            hasPermission = hasPermission,
            isSystemGpsEnabled = isSystemGpsEnabled,
            onRequestPermission = {
                startupPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            },
            onOpenLocationSettings = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }
            },
            onOpenAppSettings = {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                    )
                }
            }
        )
        return
    }

    // Demande non bloquante de la permission de notifications (Android 13+) pour les alertes hors zone
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(hasPermission, isSystemGpsEnabled) {
        if (hasPermission && isSystemGpsEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val activeMatch = liveMatch
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val currentRoute = currentDestination?.route
    val userEntry = leaderboard.firstOrNull { it.isCurrentUser }
    val userRank = leaderboard.indexOfFirst { it.isCurrentUser }.let { if (it >= 0) it + 1 else null }

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(ObsidianBg)) {
        val useRail = maxWidth >= 600.dp
        val showNavChrome = currentRoute != ROUTE_SALON &&
            currentRoute != ROUTE_JOIN &&
            currentRoute != ROUTE_ACCOUNT_MANAGER &&
            currentRoute != ROUTE_ADMIN_DASHBOARD

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail && showNavChrome) {
                    Column {
                        HorizontalDivider(thickness = 1.dp, color = SurfaceBorder.copy(alpha = 0.85f))
                        NavigationBar(
                            containerColor = RadarSlate,
                            tonalElevation = 0.dp
                        ) {
                            TopTabs.forEach { tab ->
                                val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = RunnerEmerald,
                                        selectedTextColor = RunnerEmerald,
                                        indicatorColor = RunnerEmeraldContainer,
                                        unselectedIconColor = TextMuted,
                                        unselectedTextColor = TextMuted
                                    ),
                                    modifier = Modifier.testTag("nav_${tab.route}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && showNavChrome) {
                    NavigationRail(
                        containerColor = RadarSlate,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        TopTabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = RunnerEmerald,
                                    selectedTextColor = RunnerEmerald,
                                    indicatorColor = RunnerEmeraldContainer,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                ),
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                    VerticalDivider(thickness = 1.dp, color = SurfaceBorder.copy(alpha = 0.7f))
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_LOBBY,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(ROUTE_LOBBY) {
                            LobbyScreen(
                                preferences = preferences,
                                userLeaderboardEntry = userEntry,
                                userRank = userRank,
                                serverSyncState = serverSyncState,
                                hasLocationPermission = hasPermission,
                                liveGps = liveGps,
                                onPermissionResult = viewModel::onLocationPermissionResult,
                                onCenterOnGps = viewModel::centerLobbyOnCurrentGps,
                                onRefreshServerSync = viewModel::refreshServerSync,
                                onOpenHostSalon = {
                                    viewModel.openNewHostSalon()
                                    navController.navigate(ROUTE_SALON)
                                },
                                onOpenJoinScreen = { navController.navigate(ROUTE_JOIN) },
                                onOpenLeaderboard = { navigateToTab(ROUTE_RANKING) },
                                optionalUpdate = (appUpdateStatus as? AppUpdateStatus.OptionalAvailable)
                                    ?.info
                                    ?.takeUnless { updateBannerDismissed },
                                onDownloadUpdate = openDownloadUrl,
                                onDismissUpdateBanner = viewModel::dismissOptionalUpdateBanner,
                                onShareAppClick = copyAppDownloadLink
                            )
                        }
                        composable(ROUTE_JOIN) {
                            JoinViaQrFullScreen(
                                onQrOrCodeSubmitted = viewModel::joinMatchFromQrOrCode,
                                onJoinedSalon = {
                                    navController.navigate(ROUTE_SALON) {
                                        popUpTo(ROUTE_JOIN) { inclusive = true }
                                    }
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(ROUTE_SALON) {
                            SalonScreen(
                                config = lobbyConfig,
                                savedPlayZones = savedPlayZones,
                                liveGps = liveGps,
                                tileManager = viewModel.tileManager,
                                osmTilesEnabled = preferences.osmTilesEnabled,
                                syncStatusMessage = lobbySyncMessage,
                                isServerConnected = serverSyncState == com.example.data.remote.ServerSyncState.CONNECTED,
                                isGeneratingExtractionZones = isGeneratingExtractionZones,
                                extractionZoneGenStatus = extractionZoneGenStatus,
                                onBack = {
                                    viewModel.leaveSalon()
                                    navController.popBackStack()
                                },
                                onTogglePlayerRole = viewModel::toggleLobbyPlayerRole,
                                onToggleReady = viewModel::toggleMyReadyState,
                                onShuffleRoles = viewModel::shuffleLobbyRoles,
                                onRemovePlayer = viewModel::removeLobbyPlayer,
                                onPingIntervalChange = viewModel::updateLobbyPingInterval,
                                onDurationChange = viewModel::updateLobbyDuration,
                                onHeadStartChange = viewModel::updateLobbyHeadStart,
                                onGameModeChange = viewModel::updateLobbyGameMode,
                                onStormShrinkModeChange = viewModel::updateLobbyStormShrinkMode,
                                onStormWaveIntervalChange = viewModel::updateLobbyStormWaveInterval,
                                onStormShrinkPercentChange = viewModel::updateLobbyStormShrinkPercent,
                                onStormMinRadiusChange = viewModel::updateLobbyStormMinRadius,
                                onExtractionPhaseCountChange = viewModel::updateExtractionPhaseCount,
                                onExtractionZoneRadiusChange = viewModel::updateExtractionZoneRadius,
                                onExtractionTransitionChange = viewModel::updateExtractionTransitionSeconds,
                                onExtractionHoldChange = viewModel::updateExtractionHoldSeconds,
                                onExtractionPenaltyModeChange = viewModel::updateExtractionPenaltyMode,
                                onExtractionPlacementModeChange = viewModel::updateExtractionPlacementMode,
                                onExtractionInterZoneDistanceChange = viewModel::updateExtractionInterZoneDistance,
                                onAddManualExtractionZone = viewModel::addManualExtractionZone,
                                onUndoManualExtractionZone = viewModel::undoManualExtractionZone,
                                onClearManualExtractionZones = viewModel::clearManualExtractionZones,
                                onGenerateRandomizedExtractionZones = viewModel::generateRandomizedExtractionZones,
                                onGrandHuntInitialBlurChange = viewModel::updateGrandHuntInitialBlur,
                                onGrandHuntStartPingChange = viewModel::updateGrandHuntStartPing,
                                onGrandHuntEndPingChange = viewModel::updateGrandHuntEndPing,
                                onBoundaryModeChange = viewModel::updateLobbyBoundaryMode,
                                onBoundaryCenterChange = viewModel::updateLobbyBoundaryCenter,
                                onRadiusChange = viewModel::updateLobbyRadius,
                                onAddPolygonVertex = viewModel::addLobbyPolygonVertex,
                                onUndoPolygonVertex = viewModel::undoLobbyPolygonVertex,
                                onClearPolygon = viewModel::clearLobbyPolygon,
                                onApplySavedPlayZone = viewModel::applySavedPlayZone,
                                onGenerateNewSessionCode = viewModel::generateNewSessionCode,
                                onLaunchMatch = { viewModel.startMatch() },
                                onRetrySync = viewModel::retryHostLobbySync
                            )
                        }
                        composable(ROUTE_PROFILE) {
                            LaunchedEffect(authenticatedSession.userId, authenticatedSession.email) {
                                viewModel.refreshAdminStatus()
                            }
                            ProfileScreen(
                                preferences = preferences,
                                userLeaderboardEntry = userEntry,
                                serverSyncState = serverSyncState,
                                onSaveCallsign = viewModel::updateCallsign,
                                onPickProfilePhoto = viewModel::updateProfilePhotoFromUri,
                                onResetProfilePhoto = viewModel::resetProfilePhotoToDefault,
                                onToggleHaptics = viewModel::updateHaptics,
                                onToggleOsmTiles = viewModel::updateOsmTiles,
                                deviceSupportsOled = deviceSupportsOled,
                                onSelectOledThemeMode = viewModel::updateOledThemeMode,
                                onRefreshServerSync = viewModel::refreshServerSync,
                                onOpenLeaderboard = { navigateToTab(ROUTE_RANKING) },
                                appUpdateStatus = appUpdateStatus,
                                isCheckingUpdate = isCheckingUpdate,
                                onCheckForUpdate = viewModel::checkForAppUpdate,
                                onDownloadUpdate = openDownloadUrl,
                                onShareAppClick = copyAppDownloadLink,
                                isAdmin = isAdmin,
                                onOpenAdminDashboard = {
                                    viewModel.clearAdminFeedback()
                                    navController.navigate(ROUTE_ADMIN_DASHBOARD)
                                },
                                authSession = authenticatedSession,
                                onOpenAccountManager = {
                                    viewModel.clearAuthFeedback()
                                    navController.navigate(ROUTE_ACCOUNT_MANAGER)
                                },
                                onSignOut = viewModel::signOut
                            )
                        }
                        composable(ROUTE_ADMIN_DASHBOARD) {
                            if (!isAdmin) {
                                LaunchedEffect(Unit) {
                                    navController.popBackStack()
                                }
                            } else {
                                AdminDashboardScreen(
                                    currentUserId = authenticatedSession.userId,
                                    overview = adminOverview,
                                    users = adminUsers,
                                    matches = adminMatches,
                                    isBusy = adminBusy,
                                    errorMessage = adminError,
                                    infoMessage = adminInfoMessage,
                                    onBack = {
                                        viewModel.clearAdminFeedback()
                                        navController.popBackStack()
                                    },
                                    onRefresh = viewModel::refreshAdminDashboard,
                                    onSearchUsers = viewModel::adminSearchUsers,
                                    onCreateUser = viewModel::adminCreateUser,
                                    onUpdateUser = viewModel::adminUpdateUser,
                                    onDeleteUser = viewModel::adminDeleteUser,
                                    onCloseMatch = viewModel::adminCloseMatch,
                                    onKickMatchPlayer = viewModel::adminKickMatchPlayer,
                                    onCleanupDatabase = viewModel::adminCleanupDatabase,
                                    onUpdateAppRelease = viewModel::adminUpdateAppRelease,
                                    onClearFeedback = viewModel::clearAdminFeedback
                                )
                            }
                        }
                        composable(ROUTE_ACCOUNT_MANAGER) {
                            AccountManagerScreen(
                                session = authenticatedSession,
                                isBusy = authBusy,
                                errorMessage = authError,
                                infoMessage = authInfoMessage,
                                onBack = {
                                    viewModel.clearAuthFeedback()
                                    navController.popBackStack()
                                },
                                onLinkEmailAndPassword = viewModel::linkEmailAndPassword,
                                onRefreshAccountStatus = viewModel::refreshAuthAccountStatus,
                                onChangePassword = viewModel::changePassword,
                                onSendRecoveryEmail = viewModel::sendPasswordRecoveryEmail,
                                onChangeEmail = viewModel::changeAccountEmail,
                                onSignOut = viewModel::signOut,
                                onDeleteAccount = viewModel::deleteAccount,
                                onClearMessages = viewModel::clearAuthFeedback
                            )
                        }
                        composable(ROUTE_RANKING) {
                            LeaderboardAndHistoryScreen(
                                leaderboard = leaderboard,
                                history = history,
                                onClearHistory = viewModel::clearHistory,
                                onBack = null
                            )
                        }
                    }
                }
            }
        }

        if (activeMatch != null) {
            ActiveMatchScreen(
                state = activeMatch,
                tileManager = viewModel.tileManager,
                osmTilesEnabled = preferences.osmTilesEnabled,
                compassHeadingFlow = viewModel.compassHeadingDeg,
                liveGps = liveGps,
                onSubmitCaptureCode = viewModel::submitCaptureCode,
                onAbortMatch = viewModel::abortMatch,
                onReturnToSalon = {
                    if (navController.currentDestination?.route != ROUTE_SALON) {
                        navController.navigate(ROUTE_SALON) {
                            launchSingleTop = true
                        }
                    }
                    viewModel.returnToSalonFromMatch()
                },
                onExitToHome = {
                    navController.popBackStack(ROUTE_LOBBY, inclusive = false)
                    viewModel.exitMatchToHome()
                }
            )
        }
    }
}

@Composable
private fun GpsRequiredGateScreen(
    hasPermission: Boolean,
    isSystemGpsEnabled: Boolean,
    onRequestPermission: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp)
                .testTag("gps_required_gate"),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = RadarSlate,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .border(1.dp, SurfaceBorder, RoundedCornerShape(22.dp))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (!hasPermission) RunnerEmeraldContainer else TacticalAmberContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (!hasPermission) Icons.Default.MyLocation else Icons.Default.LocationOff,
                            contentDescription = "GPS requis",
                            tint = if (!hasPermission) RunnerEmerald else TacticalAmber,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Text(
                        text = "GPS obligatoire",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )

                    Text(
                        text = if (!hasPermission) {
                            "Manhunt nécessite l'accès à votre position GPS dès le lancement pour afficher la carte et localiser les joueurs."
                        } else {
                            "Le GPS du téléphone est désactivé. Activez la localisation dans les paramètres pour pouvoir jouer."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    if (!hasPermission) {
                        Button(
                            onClick = onRequestPermission,
                            colors = ButtonDefaults.buttonColors(containerColor = RunnerEmerald, contentColor = ObsidianBg),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .testTag("gps_gate_request_permission_button")
                        ) {
                            Text("Activer le GPS", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onOpenAppSettings,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp), tint = TextSecondary)
                            Spacer(Modifier.size(8.dp))
                            Text("Paramètres de l'application", color = TextSecondary)
                        }
                    } else if (!isSystemGpsEnabled) {
                        Button(
                            onClick = onOpenLocationSettings,
                            colors = ButtonDefaults.buttonColors(containerColor = TacticalAmber, contentColor = ObsidianBg),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .testTag("gps_gate_open_location_settings_button")
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("Activer la localisation", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
