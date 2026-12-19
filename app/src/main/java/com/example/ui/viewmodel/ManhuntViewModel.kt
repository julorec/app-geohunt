package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.auth.AuthCallbackResult
import com.example.data.auth.AuthSession
import com.example.data.auth.AuthSessionStore
import com.example.data.auth.AuthSignUpOutcome
import com.example.data.auth.AuthState
import com.example.data.auth.AuthValidator
import com.example.data.auth.SupabaseAuthService
import com.example.data.local.ArenaEntity
import com.example.data.local.LeaderboardEntryEntity
import com.example.data.local.ManhuntDatabase
import com.example.data.local.ManhuntRepository
import com.example.data.local.MatchHistoryEntity
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.remote.AdminCleanupSummary
import com.example.data.remote.AdminMatchRecord
import com.example.data.remote.AdminOverview
import com.example.data.remote.AdminUserRecord
import com.example.data.remote.AppReleaseInfo
import com.example.data.remote.AppUpdateStatus
import com.example.data.remote.OverpassZoneGenerator
import com.example.data.remote.RealtimeMatchEvent
import com.example.data.remote.RemoteMatchSnapshot
import com.example.data.remote.ServerSyncState
import com.example.data.remote.SupabaseCodec
import com.example.data.remote.SupabaseRealtimeSocket
import com.example.data.remote.SupabaseService
import com.example.domain.ExtractionPenaltyMode
import com.example.domain.ExtractionPlacementMode
import com.example.domain.ExtractionSolver
import com.example.domain.ExtractionSubPhase
import com.example.domain.GameMode
import com.example.domain.GeoPoint
import com.example.domain.GeoUtils
import com.example.domain.GrandHuntEcoTier
import com.example.domain.LiveMatchState
import com.example.domain.LobbyPlayer
import com.example.domain.ManhuntEngine
import com.example.domain.MatchConfig
import com.example.domain.MatchLimits
import com.example.domain.MatchOutcome
import com.example.domain.MatchPhase
import com.example.domain.MatchQrCodec
import com.example.domain.PlayBoundaryMode
import com.example.domain.PlayerRole
import com.example.domain.RemoteAgentSync
import com.example.domain.SavedPlayZone
import com.example.domain.StormShrinkMode
import com.example.ui.theme.OledThemeMode
import com.example.domain.defaultLobbyRoster
import com.example.hardware.CompassTracker
import com.example.hardware.GpsReading
import com.example.hardware.HapticManager
import com.example.hardware.LocationTracker
import com.example.hardware.MatchAlertNotifier
import com.example.hardware.MatchLocationForegroundService
import com.example.hardware.OsmTileManager
import com.example.ui.components.AvatarCodec
import java.io.File
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

class ManhuntViewModel(application: Application) : AndroidViewModel(application) {

    private val database = ManhuntDatabase.getInstance(application)
    private val prefsRepo = PreferencesRepository(application)
    private val repository = ManhuntRepository(database.manhuntDao(), prefsRepo)
    private val authSessionStore = AuthSessionStore(application)
    private val authService = SupabaseAuthService()
    private val tokenRefreshMutex = Mutex()
    @Volatile
    private var currentAuthSession: AuthSession? = null

    private val supabaseService = SupabaseService(
        accessTokenProvider = { currentAuthSession?.accessToken },
        refreshAccessToken = { force -> refreshAccessTokenIfPossible(forceRefresh = force) }
    )

    val isSupabaseConfigured: Boolean
        get() = supabaseService.isConfigured

    private val locationTracker = LocationTracker(application)
    private val compassTracker = CompassTracker(application)
    private val hapticManager = HapticManager(application)
    private val alertNotifier = MatchAlertNotifier(application)
    private val overpassZoneGenerator = OverpassZoneGenerator()
    val tileManager = OsmTileManager(cacheDir = File(application.cacheDir, "osm_tiles"))

    private val engine = ManhuntEngine()
    private var tickJob: Job? = null
    private var gpsJob: Job? = null
    private var lobbySyncJob: Job? = null
    private var hostLobbyDebounceJob: Job? = null
    private var remoteMatchSyncJob: Job? = null
    private var realtimeEventJob: Job? = null
    private var extractionZoneGenJob: Job? = null
    private var adminSearchJob: Job? = null
    @Volatile
    private var realtimeSocket: SupabaseRealtimeSocket? = null

    @Volatile
    private var myPlayerId: String = ""
    @Volatile
    private var activeRemoteMatchId: String? = null
    @Volatile
    private var lastGpsPushEpochMs: Long = 0L
    @Volatile
    private var lastPushedPoint: GeoPoint? = null
    @Volatile
    private var lastPushedOutOfZone: Boolean = false
    private val matchSavedForCurrentSession = AtomicBoolean(false)
    @Volatile
    private var wasLocalRunnerOutOfZone = false
    @Volatile
    private var lastOutOfZoneVibrationMs: Long = 0L
    @Volatile
    private var isAppInForeground = true
    @Volatile
    private var isGpsHighAccuracyActive = false
    @Volatile
    private var activeGpsIntervalMs: Long = 0L
    @Volatile
    private var lastExtractionPenaltyPhaseSent: Int = -1
    @Volatile
    private var extractionCompleteSent: Boolean = false
    @Volatile
    private var lastHostPingWaveTriggeredAtSec: Int = 0

    // Bandwidth optimization caches & single-flight guards
    private val cachedAvatarsByPlayerId = ConcurrentHashMap<String, String>()
    private val avatarFetchedPlayerIds = ConcurrentHashMap.newKeySet<String>()
    private val isRealtimeConnected = AtomicBoolean(false)
    private val activeSyncInFlight = AtomicBoolean(false)
    private val lobbySyncInFlight = AtomicBoolean(false)
    @Volatile
    private var lastActiveSyncCompletedMs: Long = 0L

    val arenas: StateFlow<List<ArenaEntity>> = repository.arenas
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val savedPlayZones: StateFlow<List<SavedPlayZone>> = repository.savedPlayZones
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val matchHistory: StateFlow<List<MatchHistoryEntity>> = repository.matchHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val leaderboard: StateFlow<List<LeaderboardEntryEntity>> = repository.leaderboard
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val preferences: StateFlow<PlayerPreferences> = repository.playerPreferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), PlayerPreferences())

    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _authBusy = MutableStateFlow(false)
    val authBusy: StateFlow<Boolean> = _authBusy.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _authInfoMessage = MutableStateFlow<String?>(null)
    val authInfoMessage: StateFlow<String?> = _authInfoMessage.asStateFlow()

    private val _pendingConfirmationEmail = MutableStateFlow<String?>(null)
    val pendingConfirmationEmail: StateFlow<String?> = _pendingConfirmationEmail.asStateFlow()

    private val _serverSyncState = MutableStateFlow(
        if (supabaseService.isConfigured) ServerSyncState.CONNECTING else ServerSyncState.NOT_CONFIGURED
    )
    val serverSyncState: StateFlow<ServerSyncState> = _serverSyncState.asStateFlow()

    private val _lobbySyncMessage = MutableStateFlow<String?>(null)
    val lobbySyncMessage: StateFlow<String?> = _lobbySyncMessage.asStateFlow()

    private val _appUpdateStatus = MutableStateFlow<AppUpdateStatus>(AppUpdateStatus.UpToDate)
    val appUpdateStatus: StateFlow<AppUpdateStatus> = _appUpdateStatus.asStateFlow()

    private val _latestAppRelease = MutableStateFlow<AppReleaseInfo?>(null)
    val latestAppRelease: StateFlow<AppReleaseInfo?> = _latestAppRelease.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _updateBannerDismissed = MutableStateFlow(false)
    val updateBannerDismissed: StateFlow<Boolean> = _updateBannerDismissed.asStateFlow()

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _adminOverview = MutableStateFlow<AdminOverview?>(null)
    val adminOverview: StateFlow<AdminOverview?> = _adminOverview.asStateFlow()

    private val _adminUsers = MutableStateFlow<List<AdminUserRecord>>(emptyList())
    val adminUsers: StateFlow<List<AdminUserRecord>> = _adminUsers.asStateFlow()

    private val _adminMatches = MutableStateFlow<List<AdminMatchRecord>>(emptyList())
    val adminMatches: StateFlow<List<AdminMatchRecord>> = _adminMatches.asStateFlow()

    private val _adminBusy = MutableStateFlow(false)
    val adminBusy: StateFlow<Boolean> = _adminBusy.asStateFlow()

    private val _adminError = MutableStateFlow<String?>(null)
    val adminError: StateFlow<String?> = _adminError.asStateFlow()

    private val _adminInfoMessage = MutableStateFlow<String?>(null)
    val adminInfoMessage: StateFlow<String?> = _adminInfoMessage.asStateFlow()

    private val _hasLocationPermission = MutableStateFlow(locationTracker.hasLocationPermission())
    val hasLocationPermission: StateFlow<Boolean> = _hasLocationPermission.asStateFlow()

    private val _isSystemGpsEnabled = MutableStateFlow(locationTracker.isSystemLocationEnabled())
    val isSystemGpsEnabled: StateFlow<Boolean> = _isSystemGpsEnabled.asStateFlow()

    private val _liveGps = MutableStateFlow<GpsReading?>(null)
    val liveGps: StateFlow<GpsReading?> = _liveGps.asStateFlow()

    val compassHeadingDeg: StateFlow<Double> = compassTracker.observeHeadingDegrees()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), 0.0)

    private val _lobbyConfig = MutableStateFlow(MatchConfig())
    val lobbyConfig: StateFlow<MatchConfig> = _lobbyConfig.asStateFlow()

    private val _isGeneratingExtractionZones = MutableStateFlow(false)
    val isGeneratingExtractionZones: StateFlow<Boolean> = _isGeneratingExtractionZones.asStateFlow()

    private val _extractionZoneGenStatus = MutableStateFlow<String?>(null)
    val extractionZoneGenStatus: StateFlow<String?> = _extractionZoneGenStatus.asStateFlow()

    private val _liveMatch = MutableStateFlow<LiveMatchState?>(null)
    val liveMatch: StateFlow<LiveMatchState?> = _liveMatch.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            checkForAppUpdateInternal()
            restoreSavedAuthSession()
        }
        if (_hasLocationPermission.value && _isSystemGpsEnabled.value) {
            startGpsUpdates()
        }
    }

    private suspend fun restoreSavedAuthSession() {
        val stored = authSessionStore.loadSession()
        if (stored == null) {
            currentAuthSession = null
            _authState.value = AuthState.Unauthenticated
            return
        }
        val activeSession = if (stored.isExpired()) {
            authService.refreshSession(stored.refreshToken).getOrNull()
        } else {
            val verified = authService.fetchCurrentUser(stored.accessToken).getOrNull()
            if (verified != null) {
                stored.copy(
                    email = verified.email.ifBlank { stored.email },
                    emailConfirmed = verified.emailConfirmed,
                    callsign = verified.callsign ?: stored.callsign
                )
            } else {
                // Tentative de rafraîchissement si le jeton n'est plus accepté, sinon session locale si hors ligne
                authService.refreshSession(stored.refreshToken).getOrNull()
                    ?: if (!stored.isExpired(leewaySec = 0L)) stored else null
            }
        }
        if (activeSession == null) {
            authSessionStore.clearSession()
            currentAuthSession = null
            _authState.value = AuthState.Unauthenticated
            return
        }
        onSessionEstablished(activeSession)
    }

    private suspend fun refreshAccessTokenIfPossible(forceRefresh: Boolean = false): String? = tokenRefreshMutex.withLock {
        val existing = currentAuthSession ?: authSessionStore.loadSession() ?: return null
        if (!forceRefresh && !existing.isExpired(leewaySec = 30L)) {
            return existing.accessToken
        }
        val refreshed = authService.refreshSession(existing.refreshToken).getOrNull()
        if (refreshed != null) {
            currentAuthSession = refreshed
            authSessionStore.saveSession(refreshed)
            realtimeSocket?.sendAccessToken(refreshed.accessToken)
            if (_authState.value is AuthState.Authenticated) {
                _authState.value = AuthState.Authenticated(refreshed)
            }
            return refreshed.accessToken
        }
        // Refresh token révoqué ou expiré : force une reconnexion propre
        authSessionStore.clearSession()
        currentAuthSession = null
        _authState.value = AuthState.Unauthenticated
        _authError.value = "Votre session a expiré. Veuillez vous reconnecter."
        return null
    }

    private suspend fun onSessionEstablished(session: AuthSession, preferredCallsign: String? = null) {
        currentAuthSession = session
        authSessionStore.saveSession(session)
        _authState.value = AuthState.Authenticated(session)
        _pendingConfirmationEmail.value = null

        myPlayerId = session.userId
        repository.setAuthenticatedPlayerId(session.userId)

        val metaCallsign = preferredCallsign?.trim()?.ifBlank { null }
            ?: session.callsign?.trim()?.ifBlank { null }
        val resolvedCallsign = if (metaCallsign != null) {
            repository.updateCallsign(myPlayerId, metaCallsign, customized = true)
            metaCallsign
        } else {
            repository.getOrCreateCallsign()
        }
        val isCustomized = metaCallsign != null || repository.isCallsignCustomized()
        val prefs = repository.playerPreferences.first()
        repository.ensureDefaultsSeeded(myPlayerId, resolvedCallsign)
        _lobbyConfig.update { current ->
            current.copy(
                hostCallsign = resolvedCallsign,
                playerCallsign = resolvedCallsign,
                lobbyPlayers = current.lobbyPlayers.map { lp ->
                    if (lp.isHuman) lp.copy(callsign = resolvedCallsign, avatarData = prefs.avatarData) else lp
                }
            )
        }
        syncPlayerAndStatsWithServer(
            callsign = resolvedCallsign,
            avatarData = prefs.avatarData,
            isDefaultCallsign = !isCustomized
        )
        refreshAdminStatusInternal()
    }

    fun clearAuthFeedback() {
        _authError.value = null
        _authInfoMessage.value = null
    }

    fun startQuickAccount(callsign: String) {
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            _authInfoMessage.value = null
            try {
                val cleanCallsign = AuthValidator.sanitizeCallsign(callsign)
                    .ifBlank { com.example.data.local.CallsignGenerator.generate() }
                authService.signInAnonymously(cleanCallsign)
                    .onSuccess { session ->
                        onSessionEstablished(session, preferredCallsign = cleanCallsign)
                    }
                    .onFailure { err ->
                        _authError.value = err.message ?: "Impossible de démarrer votre session."
                    }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun signInWithEmail(email: String, password: String) {
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            _authInfoMessage.value = null
            try {
                val res = authService.signIn(email, password)
                res.onSuccess { session ->
                    onSessionEstablished(session)
                }.onFailure { err ->
                    _authError.value = err.message ?: "Connexion impossible."
                }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun signUpWithEmail(email: String, password: String, callsign: String) {
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            _authInfoMessage.value = null
            try {
                val cleanCallsign = AuthValidator.sanitizeCallsign(callsign)
                val res = authService.signUp(email, password, cleanCallsign)
                res.onSuccess { outcome ->
                    when (outcome) {
                        is AuthSignUpOutcome.SignedIn -> {
                            onSessionEstablished(outcome.session, preferredCallsign = cleanCallsign)
                        }
                        is AuthSignUpOutcome.ConfirmationRequired -> {
                            _pendingConfirmationEmail.value = outcome.email
                            _authInfoMessage.value = "Compte créé ! Vérifiez votre boîte mail pour l'activer."
                        }
                    }
                }.onFailure { err ->
                    _authError.value = err.message ?: "Création du compte impossible."
                }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun sendPasswordRecoveryEmail(email: String) {
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            _authInfoMessage.value = null
            try {
                val res = authService.sendPasswordRecoveryEmail(email)
                res.onSuccess {
                    _authInfoMessage.value = "Si un compte correspond à cette adresse, un email de réinitialisation vient d'être envoyé."
                }.onFailure { err ->
                    _authError.value = err.message ?: "Impossible d'envoyer l'email de récupération."
                }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun verifyRecoveryCode(email: String, code: String) {
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            _authInfoMessage.value = null
            try {
                val res = authService.verifyRecoveryOtp(email, code)
                res.onSuccess { session ->
                    _authState.value = AuthState.RecoveryPending(
                        accessToken = session.accessToken,
                        refreshToken = session.refreshToken,
                        email = session.email
                    )
                    _authInfoMessage.value = "Code vérifié. Choisissez votre nouveau mot de passe."
                }.onFailure { err ->
                    _authError.value = err.message ?: "Code invalide ou expiré."
                }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun completePasswordRecovery(newPassword: String) {
        val pending = _authState.value as? AuthState.RecoveryPending ?: return
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            _authInfoMessage.value = null
            try {
                val updateRes = authService.updatePassword(pending.accessToken, newPassword)
                updateRes.onSuccess { userInfo ->
                    val refreshed = pending.refreshToken?.let { rt ->
                        authService.refreshSession(rt).getOrNull()
                    }
                    if (refreshed != null) {
                        onSessionEstablished(refreshed)
                    } else if (!pending.refreshToken.isNullOrBlank()) {
                        val session = AuthSession(
                            accessToken = pending.accessToken,
                            refreshToken = pending.refreshToken,
                            expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + 3600L,
                            userId = userInfo.userId,
                            email = userInfo.email.ifBlank { pending.email.orEmpty() },
                            emailConfirmed = userInfo.emailConfirmed,
                            callsign = userInfo.callsign
                        )
                        onSessionEstablished(session)
                    } else {
                        _authState.value = AuthState.Unauthenticated
                        _authInfoMessage.value = "Mot de passe mis à jour. Connectez-vous avec votre nouveau mot de passe."
                    }
                }.onFailure { err ->
                    _authError.value = err.message ?: "Impossible de modifier le mot de passe."
                }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun cancelPasswordRecovery() {
        _authError.value = null
        _authInfoMessage.value = null
        val saved = currentAuthSession
        _authState.value = if (saved != null) AuthState.Authenticated(saved) else AuthState.Unauthenticated
    }

    fun resendSignupConfirmation(email: String) {
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            _authInfoMessage.value = null
            try {
                authService.resendSignupConfirmation(email).onSuccess {
                    _authInfoMessage.value = "Email de confirmation renvoyé."
                }.onFailure { err ->
                    _authError.value = err.message ?: "Impossible de renvoyer l'email."
                }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun handleAuthDeepLink(uri: Uri?) {
        val parsed = AuthValidator.parseAuthCallbackUri(uri?.toString()) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            _authInfoMessage.value = null
            try {
                when (parsed) {
                    is AuthCallbackResult.Error -> {
                        _authError.value = parsed.messageFr
                    }
                    is AuthCallbackResult.RecoverySession -> {
                        val user = authService.fetchCurrentUser(parsed.accessToken).getOrNull()
                        _authState.value = AuthState.RecoveryPending(
                            accessToken = parsed.accessToken,
                            refreshToken = parsed.refreshToken,
                            email = user?.email
                        )
                        _authInfoMessage.value = "Lien vérifié. Définissez votre nouveau mot de passe."
                    }
                    is AuthCallbackResult.SignedInSession -> {
                        val user = authService.fetchCurrentUser(parsed.accessToken).getOrNull()
                        if (user != null) {
                            val session = AuthSession(
                                accessToken = parsed.accessToken,
                                refreshToken = parsed.refreshToken,
                                expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + parsed.expiresInSec,
                                userId = user.userId,
                                email = user.email,
                                emailConfirmed = user.emailConfirmed,
                                callsign = user.callsign,
                                isAnonymous = user.isAnonymous,
                                pendingEmail = user.pendingEmail
                            )
                            onSessionEstablished(session)
                        } else {
                            _authError.value = "Lien expiré ou invalide. Reconnectez-vous."
                        }
                    }
                    is AuthCallbackResult.TokenHashFlow -> {
                        authService.verifyTokenHash(parsed.tokenHash, parsed.type)
                            .onSuccess { session ->
                                if (parsed.type == "recovery") {
                                    _authState.value = AuthState.RecoveryPending(
                                        accessToken = session.accessToken,
                                        refreshToken = session.refreshToken,
                                        email = session.email
                                    )
                                    _authInfoMessage.value = "Lien vérifié. Définissez votre nouveau mot de passe."
                                } else {
                                    onSessionEstablished(session)
                                }
                            }
                            .onFailure { err ->
                                _authError.value = err.message ?: "Lien de vérification invalide ou expiré."
                            }
                    }
                }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun changePassword(currentPassword: String, newPassword: String) {
        val activeSession = currentAuthSession ?: return
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            _authInfoMessage.value = null
            try {
                // Ré-authentification obligatoire avec le mot de passe actuel avant toute modification sensible
                val verifyRes = authService.signIn(activeSession.email, currentPassword)
                val verifiedSession = verifyRes.getOrElse {
                    _authError.value = "Mot de passe actuel incorrect."
                    return@launch
                }
                currentAuthSession = verifiedSession
                authSessionStore.saveSession(verifiedSession)

                authService.updatePassword(verifiedSession.accessToken, newPassword)
                    .onSuccess {
                        _authInfoMessage.value = "Mot de passe mis à jour avec succès."
                    }
                    .onFailure { err ->
                        _authError.value = err.message ?: "Impossible de modifier le mot de passe."
                    }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun changeAccountEmail(currentPassword: String, newEmail: String) {
        val activeSession = currentAuthSession ?: return
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            _authInfoMessage.value = null
            try {
                val verifyRes = authService.signIn(activeSession.email, currentPassword)
                val verifiedSession = verifyRes.getOrElse {
                    _authError.value = "Mot de passe actuel incorrect."
                    return@launch
                }
                currentAuthSession = verifiedSession
                authSessionStore.saveSession(verifiedSession)

                authService.updateEmail(verifiedSession.accessToken, newEmail)
                    .onSuccess { updatedUser ->
                        val refreshedSession = verifiedSession.copy(
                            email = updatedUser.email.ifBlank { verifiedSession.email },
                            emailConfirmed = updatedUser.emailConfirmed,
                            isAnonymous = updatedUser.isAnonymous,
                            pendingEmail = updatedUser.pendingEmail
                        )
                        currentAuthSession = refreshedSession
                        authSessionStore.saveSession(refreshedSession)
                        _authState.value = AuthState.Authenticated(refreshedSession)
                        _authInfoMessage.value = "Demande envoyée : confirmez le changement via le lien reçu par email."
                    }
                    .onFailure { err ->
                        _authError.value = err.message ?: "Impossible de modifier l'adresse email."
                    }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun linkEmailAndPassword(email: String, password: String) {
        val activeSession = currentAuthSession ?: return
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            _authInfoMessage.value = null
            try {
                val freshToken = if (activeSession.isExpired()) {
                    refreshAccessTokenIfPossible() ?: activeSession.accessToken
                } else {
                    activeSession.accessToken
                }
                val normalized = AuthValidator.normalizeEmail(email)
                authService.linkEmailAndPassword(freshToken, normalized, password)
                    .onSuccess { updatedUser ->
                        val refreshed = authService.refreshSession(activeSession.refreshToken).getOrNull()
                        val updatedSession = (refreshed ?: activeSession).copy(
                            email = updatedUser.email.ifBlank { refreshed?.email.orEmpty() },
                            emailConfirmed = updatedUser.emailConfirmed,
                            isAnonymous = updatedUser.isAnonymous && updatedUser.email.isBlank(),
                            pendingEmail = updatedUser.pendingEmail ?: if (updatedUser.email.isBlank()) normalized else null
                        )
                        currentAuthSession = updatedSession
                        authSessionStore.saveSession(updatedSession)
                        _authState.value = AuthState.Authenticated(updatedSession)
                        _authInfoMessage.value = if (updatedSession.hasLinkedEmail && updatedSession.emailConfirmed) {
                            "Compte sauvegardé et sécurisé avec $normalized !"
                        } else {
                            "Email de confirmation envoyé à $normalized. Cliquez sur le lien reçu pour finaliser la sauvegarde de votre compte."
                        }
                        refreshAdminStatusInternal()
                    }
                    .onFailure { err ->
                        _authError.value = err.message ?: "Impossible d'associer cette adresse email."
                    }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun refreshAuthAccountStatus() {
        val activeSession = currentAuthSession ?: return
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            try {
                val refreshed = authService.refreshSession(activeSession.refreshToken).getOrNull()
                val base = refreshed ?: activeSession
                val user = authService.fetchCurrentUser(base.accessToken).getOrNull()
                if (user != null) {
                    val updated = base.copy(
                        email = user.email,
                        emailConfirmed = user.emailConfirmed,
                        callsign = user.callsign ?: base.callsign,
                        isAnonymous = user.isAnonymous,
                        pendingEmail = user.pendingEmail
                    )
                    currentAuthSession = updated
                    authSessionStore.saveSession(updated)
                    _authState.value = AuthState.Authenticated(updated)
                    refreshAdminStatusInternal()
                    if (updated.hasLinkedEmail && updated.emailConfirmed) {
                        _authInfoMessage.value = "Compte vérifié et sauvegardé (${updated.email})."
                    } else if (!updated.pendingEmail.isNullOrBlank()) {
                        _authInfoMessage.value = "En attente de validation du lien envoyé à ${updated.pendingEmail}."
                    }
                }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun signOut() {
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            try {
                if (_liveMatch.value != null) {
                    abortMatchAwait()
                } else if (activeRemoteMatchId != null) {
                    leaveSalonAwait()
                }
                val token = currentAuthSession?.accessToken
                if (!token.isNullOrBlank()) {
                    runCatching { authService.signOut(token) }
                }
                authSessionStore.clearSession()
                repository.clearAuthenticatedPlayerId()
                currentAuthSession = null
                myPlayerId = ""
                _liveMatch.value = null
                _authError.value = null
                _authInfoMessage.value = null
                _pendingConfirmationEmail.value = null
                clearAdminSessionState()
                _authState.value = AuthState.Unauthenticated
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun deleteAccount(currentPassword: String?) {
        val activeSession = currentAuthSession ?: return
        if (_authBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _authBusy.value = true
            _authError.value = null
            _authInfoMessage.value = null
            try {
                val verifiedSession = if (activeSession.hasLinkedEmail) {
                    val pwd = currentPassword.orEmpty()
                    if (pwd.isBlank()) {
                        _authError.value = "Saisissez votre mot de passe actuel pour confirmer."
                        return@launch
                    }
                    val verifyRes = authService.signIn(activeSession.email, pwd)
                    verifyRes.getOrElse {
                        _authError.value = "Mot de passe actuel incorrect."
                        return@launch
                    }.also { fresh ->
                        currentAuthSession = fresh
                        authSessionStore.saveSession(fresh)
                    }
                } else {
                    activeSession
                }

                if (_liveMatch.value != null) {
                    abortMatchAwait()
                } else if (activeRemoteMatchId != null) {
                    leaveSalonAwait()
                }

                supabaseService.deleteMyAccount().onSuccess {
                    runCatching { authService.signOut(verifiedSession.accessToken) }
                    authSessionStore.clearSession()
                    repository.clearAuthenticatedPlayerId()
                    repository.clearHistory()
                    currentAuthSession = null
                    myPlayerId = ""
                    _liveMatch.value = null
                    clearAdminSessionState()
                    _authState.value = AuthState.Unauthenticated
                    _authInfoMessage.value = "Votre compte a été supprimé."
                }.onFailure { err ->
                    val raw = err.message.orEmpty()
                    val parsedMsg = runCatching {
                        val jsonStart = raw.indexOf('{')
                        if (jsonStart >= 0) {
                            org.json.JSONObject(raw.substring(jsonStart)).optString("message", "")
                        } else {
                            ""
                        }
                    }.getOrDefault("")
                    _authError.value = when {
                        raw.contains("PGRST202", ignoreCase = true) ||
                            raw.contains("Could not find the function", ignoreCase = true) ->
                            "La fonction serveur delete_my_account n'est pas encore installée sur votre base Supabase. Exécutez supabase/schema.sql dans le SQL Editor de Supabase."
                        raw.contains("HTTP 401") || raw.contains("42501") ->
                            "Autorisation refusée ou session expirée. Reconnectez-vous puis réessayez."
                        parsedMsg.isNotBlank() ->
                            "Suppression impossible : $parsedMsg"
                        else -> "Impossible de supprimer le compte. Vérifiez votre connexion et réessayez."
                    }
                }
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun checkForAppUpdate() {
        viewModelScope.launch(Dispatchers.IO) {
            _updateBannerDismissed.value = false
            checkForAppUpdateInternal()
        }
    }

    fun dismissOptionalUpdateBanner() {
        _updateBannerDismissed.value = true
    }

    fun resolveAppDownloadUrl(onResult: (String?) -> Unit) {
        val cached = _latestAppRelease.value?.downloadUrl?.trim().orEmpty()
        if (cached.startsWith("https://", ignoreCase = true)) {
            onResult(cached)
            return
        }
        if (!supabaseService.isConfigured) {
            onResult(null)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val release = supabaseService.fetchLatestAppRelease().getOrNull()
            if (release != null) {
                _latestAppRelease.value = release
                _appUpdateStatus.value = SupabaseCodec.evaluateAppUpdateStatus(
                    currentVersionCode = BuildConfig.APP_VERSION_CODE,
                    release = release,
                    currentReleaseTimestampSec = BuildConfig.RELEASE_TIMESTAMP_SEC
                )
            }
            val url = release?.downloadUrl?.trim()
                ?.takeIf { it.startsWith("https://", ignoreCase = true) }
            withContext(Dispatchers.Main) {
                onResult(url)
            }
        }
    }

    private suspend fun checkForAppUpdateInternal() {
        if (!supabaseService.isConfigured) return
        _isCheckingUpdate.value = true
        try {
            val release = supabaseService.fetchLatestAppRelease().getOrNull()
            if (release != null) {
                _latestAppRelease.value = release
            }
            _appUpdateStatus.value = SupabaseCodec.evaluateAppUpdateStatus(
                currentVersionCode = BuildConfig.APP_VERSION_CODE,
                release = release,
                currentReleaseTimestampSec = BuildConfig.RELEASE_TIMESTAMP_SEC
            )
        } finally {
            _isCheckingUpdate.value = false
        }
    }

    fun refreshServerSync() {
        viewModelScope.launch(Dispatchers.IO) {
            val prefs = preferences.value
            syncPlayerAndStatsWithServer(
                callsign = prefs.callsign,
                avatarData = prefs.avatarData,
                isDefaultCallsign = !prefs.isCallsignCustomized
            )
            checkForAppUpdateInternal()
            refreshAdminStatusInternal()
        }
    }

    // ==================== CONSOLE ADMIN (SÉCURISÉE SERVEUR) ====================

    private fun clearAdminSessionState() {
        _isAdmin.value = false
        _adminOverview.value = null
        _adminUsers.value = emptyList()
        _adminMatches.value = emptyList()
        _adminError.value = null
        _adminInfoMessage.value = null
    }

    fun clearAdminFeedback() {
        _adminError.value = null
        _adminInfoMessage.value = null
    }

    fun refreshAdminStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshAdminStatusInternal()
        }
    }

    private suspend fun refreshAdminStatusInternal() {
        if (!supabaseService.isConfigured || currentAuthSession == null) {
            _isAdmin.value = false
            return
        }
        val checked = supabaseService.adminCheckStatus().getOrDefault(false)
        _isAdmin.value = checked
        if (!checked) {
            _adminOverview.value = null
            _adminUsers.value = emptyList()
            _adminMatches.value = emptyList()
        }
    }

    fun refreshAdminDashboard(searchQuery: String = "") {
        if (!_isAdmin.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _adminBusy.value = true
            _adminError.value = null
            try {
                val overviewRes = supabaseService.adminGetOverview()
                overviewRes.onSuccess { _adminOverview.value = it }
                    .onFailure { _adminError.value = it.message }

                val usersRes = supabaseService.adminListUsers(search = searchQuery)
                usersRes.onSuccess { _adminUsers.value = it }
                    .onFailure { if (_adminError.value == null) _adminError.value = it.message }

                val matchesRes = supabaseService.adminListMatches()
                matchesRes.onSuccess { _adminMatches.value = it }
                    .onFailure { if (_adminError.value == null) _adminError.value = it.message }
            } finally {
                _adminBusy.value = false
            }
        }
    }

    fun adminSearchUsers(searchQuery: String) {
        if (!_isAdmin.value) return
        adminSearchJob?.cancel()
        adminSearchJob = viewModelScope.launch(Dispatchers.IO) {
            _adminBusy.value = true
            _adminError.value = null
            try {
                supabaseService.adminListUsers(search = searchQuery)
                    .onSuccess { _adminUsers.value = it }
                    .onFailure { _adminError.value = it.message }
            } finally {
                _adminBusy.value = false
            }
        }
    }

    fun adminCreateUser(
        email: String,
        password: String,
        callsign: String,
        autoConfirm: Boolean = true,
        currentSearchQuery: String = "",
        onSuccess: () -> Unit = {}
    ) {
        if (!_isAdmin.value || _adminBusy.value) return
        if (!AuthValidator.isValidEmail(email)) {
            _adminError.value = "Adresse email invalide."
            return
        }
        val pwdErr = AuthValidator.passwordValidationErrorFr(password)
        if (pwdErr != null) {
            _adminError.value = pwdErr
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _adminBusy.value = true
            _adminError.value = null
            _adminInfoMessage.value = null
            try {
                supabaseService.adminCreateUser(
                    email = email,
                    password = password,
                    callsign = callsign,
                    autoConfirm = autoConfirm
                ).onSuccess {
                    _adminInfoMessage.value = "Compte créé pour ${email.trim().lowercase()}."
                    supabaseService.adminGetOverview().onSuccess { _adminOverview.value = it }
                    supabaseService.adminListUsers(search = currentSearchQuery).onSuccess { _adminUsers.value = it }
                    withContext(Dispatchers.Main) { onSuccess() }
                }.onFailure {
                    _adminError.value = it.message ?: "Impossible de créer l'utilisateur."
                }
            } finally {
                _adminBusy.value = false
            }
        }
    }

    fun adminUpdateUser(
        targetUserId: String,
        callsign: String,
        totalPoints: Int,
        matchesPlayed: Int,
        wins: Int,
        totalCaptures: Int,
        totalEscapes: Int,
        newPassword: String?,
        isAdmin: Boolean?,
        currentSearchQuery: String = "",
        onSuccess: () -> Unit = {}
    ) {
        if (!_isAdmin.value || _adminBusy.value) return
        val cleanPwd = newPassword?.trim().orEmpty()
        if (cleanPwd.isNotEmpty() && cleanPwd.length < 8) {
            _adminError.value = "Le nouveau mot de passe doit contenir au moins 8 caractères."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _adminBusy.value = true
            _adminError.value = null
            _adminInfoMessage.value = null
            try {
                supabaseService.adminUpdateUser(
                    targetUserId = targetUserId,
                    callsign = callsign,
                    totalPoints = totalPoints,
                    matchesPlayed = matchesPlayed,
                    wins = wins,
                    totalCaptures = totalCaptures,
                    totalEscapes = totalEscapes,
                    newPassword = cleanPwd.ifEmpty { null },
                    isAdmin = isAdmin
                ).onSuccess {
                    _adminInfoMessage.value = "Utilisateur mis à jour."
                    supabaseService.adminGetOverview().onSuccess { _adminOverview.value = it }
                    supabaseService.adminListUsers(search = currentSearchQuery).onSuccess { _adminUsers.value = it }
                    withContext(Dispatchers.Main) { onSuccess() }
                }.onFailure {
                    _adminError.value = it.message ?: "Échec de la mise à jour."
                }
            } finally {
                _adminBusy.value = false
            }
        }
    }

    fun adminDeleteUser(targetUserId: String, currentSearchQuery: String = "") {
        if (!_isAdmin.value || _adminBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _adminBusy.value = true
            _adminError.value = null
            _adminInfoMessage.value = null
            try {
                supabaseService.adminDeleteUser(targetUserId)
                    .onSuccess {
                        _adminInfoMessage.value = "Utilisateur et ses données supprimés définitivement."
                        supabaseService.adminGetOverview().onSuccess { _adminOverview.value = it }
                        supabaseService.adminListUsers(search = currentSearchQuery).onSuccess { _adminUsers.value = it }
                        supabaseService.adminListMatches().onSuccess { _adminMatches.value = it }
                    }
                    .onFailure {
                        _adminError.value = it.message ?: "Impossible de supprimer cet utilisateur."
                    }
            } finally {
                _adminBusy.value = false
            }
        }
    }

    fun adminCloseMatch(matchId: String, deleteRow: Boolean) {
        if (!_isAdmin.value || _adminBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _adminBusy.value = true
            _adminError.value = null
            _adminInfoMessage.value = null
            try {
                supabaseService.adminCloseMatch(matchId, deleteRow)
                    .onSuccess {
                        _adminInfoMessage.value = if (deleteRow) "Partie supprimée." else "Partie clôturée."
                        supabaseService.adminGetOverview().onSuccess { _adminOverview.value = it }
                        supabaseService.adminListMatches().onSuccess { _adminMatches.value = it }
                    }
                    .onFailure { _adminError.value = it.message ?: "Impossible de modifier cette partie." }
            } finally {
                _adminBusy.value = false
            }
        }
    }

    fun adminKickMatchPlayer(matchId: String, playerId: String) {
        if (!_isAdmin.value || _adminBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _adminBusy.value = true
            _adminError.value = null
            _adminInfoMessage.value = null
            try {
                supabaseService.adminKickMatchPlayer(matchId, playerId)
                    .onSuccess {
                        _adminInfoMessage.value = "Joueur retiré de la partie."
                        supabaseService.adminListMatches().onSuccess { _adminMatches.value = it }
                        supabaseService.adminGetOverview().onSuccess { _adminOverview.value = it }
                    }
                    .onFailure { _adminError.value = it.message ?: "Impossible d'expulser ce joueur." }
            } finally {
                _adminBusy.value = false
            }
        }
    }

    fun adminCleanupDatabase(
        deleteStaleMatches: Boolean,
        deleteOrphanGuests: Boolean,
        currentSearchQuery: String = ""
    ) {
        if (!_isAdmin.value || _adminBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _adminBusy.value = true
            _adminError.value = null
            _adminInfoMessage.value = null
            try {
                supabaseService.adminCleanupDatabase(deleteStaleMatches, deleteOrphanGuests)
                    .onSuccess { summary: AdminCleanupSummary ->
                        _adminInfoMessage.value =
                            "Nettoyage terminé : ${summary.matchesRemoved} partie(s) et ${summary.guestsRemoved} invité(s) supprimé(s)."
                        supabaseService.adminGetOverview().onSuccess { _adminOverview.value = it }
                        supabaseService.adminListUsers(search = currentSearchQuery).onSuccess { _adminUsers.value = it }
                        supabaseService.adminListMatches().onSuccess { _adminMatches.value = it }
                    }
                    .onFailure { _adminError.value = it.message ?: "Échec du nettoyage." }
            } finally {
                _adminBusy.value = false
            }
        }
    }

    fun adminUpdateAppRelease(
        latestVersionCode: Int,
        minSupportedVersionCode: Int,
        latestVersionName: String,
        releaseNotes: String,
        downloadUrl: String?
    ) {
        if (!_isAdmin.value || _adminBusy.value) return
        val cleanUrl = downloadUrl?.trim().orEmpty()
        if (cleanUrl.isNotEmpty() && !cleanUrl.startsWith("https://", ignoreCase = true)) {
            _adminError.value = "L'URL de téléchargement doit commencer par https://"
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _adminBusy.value = true
            _adminError.value = null
            _adminInfoMessage.value = null
            try {
                supabaseService.adminUpdateAppRelease(
                    latestVersionCode = latestVersionCode,
                    minSupportedVersionCode = minSupportedVersionCode,
                    latestVersionName = latestVersionName,
                    releaseNotes = releaseNotes,
                    downloadUrl = cleanUrl.ifEmpty { null }
                ).onSuccess { updated ->
                    if (updated != null) {
                        _latestAppRelease.value = updated
                    }
                    _adminInfoMessage.value = "Métadonnées APK enregistrées sur Supabase."
                    supabaseService.adminGetOverview().onSuccess { _adminOverview.value = it }
                }.onFailure {
                    _adminError.value = it.message ?: "Échec de la mise à jour APK."
                }
            } finally {
                _adminBusy.value = false
            }
        }
    }

    private suspend fun syncPlayerAndStatsWithServer(
        callsign: String,
        avatarData: String? = preferences.value.avatarData,
        isDefaultCallsign: Boolean = false
    ) {
        if (!supabaseService.isConfigured) {
            _serverSyncState.value = ServerSyncState.NOT_CONFIGURED
            return
        }
        if (myPlayerId.isBlank()) {
            myPlayerId = repository.getOrCreatePlayerId()
        }
        _serverSyncState.value = ServerSyncState.CONNECTING
        val syncRes = supabaseService.registerOrSyncPlayer(
            playerId = myPlayerId,
            callsign = callsign,
            avatarData = avatarData,
            isDefaultCallsign = isDefaultCallsign
        )
        if (syncRes.isSuccess) {
            val remoteProfile = syncRes.getOrNull()
            if (remoteProfile != null && isDefaultCallsign) {
                if (remoteProfile.callsign.isNotBlank() && remoteProfile.callsign != callsign) {
                    repository.updateCallsign(myPlayerId, remoteProfile.callsign, customized = true)
                    _lobbyConfig.update { current ->
                        current.copy(
                            hostCallsign = if (current.isHost) remoteProfile.callsign else current.hostCallsign,
                            playerCallsign = remoteProfile.callsign,
                            lobbyPlayers = current.lobbyPlayers.map { lp ->
                                if (lp.id == "human") lp.copy(callsign = remoteProfile.callsign) else lp
                            }
                        )
                    }
                }
                if (avatarData == null && !remoteProfile.avatarData.isNullOrBlank()) {
                    repository.updateAvatarData(remoteProfile.avatarData)
                }
            }
            _serverSyncState.value = ServerSyncState.CONNECTED
            supabaseService.fetchLeaderboard(myPlayerId).onSuccess { entries ->
                repository.replaceLeaderboardFromServer(entries)
            }
        } else {
            _serverSyncState.value = ServerSyncState.OFFLINE
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _hasLocationPermission.value = granted || locationTracker.hasLocationPermission()
        _isSystemGpsEnabled.value = locationTracker.isSystemLocationEnabled()
        if (_hasLocationPermission.value && _isSystemGpsEnabled.value && (isAppInForeground || _liveMatch.value != null)) {
            startGpsUpdates(highAccuracy = _liveMatch.value != null)
        }
    }

    fun refreshGpsStatus() {
        _hasLocationPermission.value = locationTracker.hasLocationPermission()
        _isSystemGpsEnabled.value = locationTracker.isSystemLocationEnabled()
        if (_hasLocationPermission.value && _isSystemGpsEnabled.value && (isAppInForeground || _liveMatch.value != null)) {
            startGpsUpdates(highAccuracy = _liveMatch.value != null)
        } else if (!_hasLocationPermission.value || !_isSystemGpsEnabled.value) {
            gpsJob?.cancel()
            gpsJob = null
        }
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        isAppInForeground = inForeground
        if (!inForeground) {
            if (_liveMatch.value == null) {
                gpsJob?.cancel()
                gpsJob = null
            }
        } else {
            refreshGpsStatus()
            val matchId = activeRemoteMatchId
            if (matchId != null && supabaseService.isConfigured) {
                if (!isRealtimeConnected.get()) {
                    startRealtimeAndLobbyWatcher(matchId, _lobbyConfig.value.sessionCode)
                }
                viewModelScope.launch(Dispatchers.IO) {
                    if (_liveMatch.value == null) {
                        refreshLobbyFromServer(matchId)
                    } else {
                        syncActiveRemotePlayersOnce(matchId, force = true)
                    }
                }
            }
        }
    }

    private fun desiredGpsProfile(state: LiveMatchState?): Pair<Boolean, Long> {
        if (state == null || state.phase == MatchPhase.FINISHED) return false to 5_000L
        if (state.config.gameMode == GameMode.GRAND_HUNT) {
            val tier = state.grandHuntState?.ecoBatteryTier ?: GrandHuntEcoTier.CRUISE
            return tier.highAccuracyGps to tier.gpsIntervalMs
        }
        return true to 1_500L
    }

    private fun startGpsUpdates(
        highAccuracy: Boolean = desiredGpsProfile(_liveMatch.value).first,
        intervalMsOverride: Long? = null
    ) {
        val targetIntervalMs = intervalMsOverride ?: if (highAccuracy) 1_500L else 5_000L
        if (gpsJob?.isActive == true &&
            isGpsHighAccuracyActive == highAccuracy &&
            activeGpsIntervalMs == targetIntervalMs
        ) return
        gpsJob?.cancel()
        isGpsHighAccuracyActive = highAccuracy
        activeGpsIntervalMs = targetIntervalMs
        gpsJob = viewModelScope.launch {
            locationTracker.observeLocationUpdates(
                intervalMs = targetIntervalMs,
                highAccuracy = highAccuracy
            ).collectLatest { reading ->
                _liveGps.value = reading
                var updatedSnapshot: LiveMatchState? = null
                _liveMatch.update { currentMatch ->
                    if (currentMatch == null || currentMatch.phase == MatchPhase.FINISHED) {
                        currentMatch
                    } else {
                        val bearing = if (reading.hasBearing && reading.speedMetersPerSec > 0.8f) {
                            reading.bearingDeg.toDouble()
                        } else {
                            compassHeadingDeg.value
                        }
                        val next = engine.updateHumanPosition(
                            state = currentMatch,
                            newPosition = reading.point,
                            bearingDeg = bearing,
                            accuracyMeters = reading.accuracyMeters
                        )
                        updatedSnapshot = next
                        next
                    }
                }
                val updated = updatedSnapshot ?: return@collectLatest
                handleOutOfZoneAlertTransition(updated)

                val remoteMatchId = activeRemoteMatchId
                val human = updated.humanAgent
                val now = System.currentTimeMillis()
                if (remoteMatchId != null &&
                    supabaseService.isConfigured &&
                    human != null &&
                    !human.captured &&
                    !human.extracted
                ) {
                    val elapsedMs = now - lastGpsPushEpochMs
                    val movedMeters = lastPushedPoint?.let { GeoUtils.distanceMeters(it, human.position) } ?: Double.MAX_VALUE
                    val currentOutOfZone = human.role == PlayerRole.RUNNER && human.outOfZone
                    val outOfZoneChanged = currentOutOfZone != lastPushedOutOfZone
                    val ecoTier = if (updated.config.gameMode == GameMode.GRAND_HUNT) {
                        updated.grandHuntState?.ecoBatteryTier ?: GrandHuntEcoTier.CRUISE
                    } else {
                        null
                    }
                    val minMove = ecoTier?.minGpsMoveMeters ?: 3.5
                    val movingMs = ecoTier?.gpsPushMovingMs ?: 3_000L
                    val heartbeatMs = ecoTier?.gpsPushHeartbeatMs ?: 12_000L
                    val shouldPush = when {
                        outOfZoneChanged && elapsedMs >= 1_200L -> true
                        (movedMeters >= minMove || currentOutOfZone) && elapsedMs >= movingMs -> true
                        elapsedMs >= heartbeatMs -> true
                        else -> false
                    }
                    if (shouldPush) {
                        lastGpsPushEpochMs = now
                        lastPushedPoint = human.position
                        lastPushedOutOfZone = currentOutOfZone
                        viewModelScope.launch(Dispatchers.IO) {
                            supabaseService.pushHumanPosition(
                                matchId = remoteMatchId,
                                playerId = myPlayerId,
                                position = human.position,
                                bearingDeg = human.bearingDeg,
                                accuracyMeters = reading.accuracyMeters,
                                outOfZone = currentOutOfZone
                            )
                        }
                    }
                }
            }
        }
    }

    fun openNewHostSalon() {
        if (activeRemoteMatchId != null) {
            leaveSalon()
        } else {
            closeRealtimeAndLobbySync()
        }
        val prefs = preferences.value
        val gpsPoint = _liveGps.value?.point
        val freshCode = Random.nextInt(100000, 999999).toString()
        _lobbyConfig.update { current ->
            val sanitizedCurrent = if (current.gameMode.isTemporarilyDisabled) {
                current.withGameMode(GameMode.CLASSIC)
            } else {
                current
            }
            val resetRoster = defaultLobbyRoster(
                hostCallsign = prefs.callsign,
                humanRole = sanitizedCurrent.playerRole,
                hostAvatarData = prefs.avatarData
            )
            syncCounts(
                sanitizedCurrent.copy(
                    sessionCode = freshCode,
                    isHost = true,
                    hostCallsign = prefs.callsign,
                    playerCallsign = prefs.callsign,
                    center = if (sanitizedCurrent.boundaryMode == PlayBoundaryMode.NONE && gpsPoint != null) gpsPoint else sanitizedCurrent.center,
                    lobbyPlayers = resetRoster
                )
            )
        }
        scheduleHostLobbySync(immediate = true)
    }

    fun leaveSalon(fromOnCleared: Boolean = false) {
        val matchIdToLeave = activeRemoteMatchId
        val socketToNotify = realtimeSocket
        val playerId = myPlayerId
        realtimeSocket = null
        closeRealtimeAndLobbySync()
        if (matchIdToLeave != null && playerId.isNotBlank() && supabaseService.isConfigured) {
            val targetScope = if (fromOnCleared) {
                CoroutineScope(SupervisorJob() + Dispatchers.IO)
            } else {
                viewModelScope
            }
            targetScope.launch(Dispatchers.IO) {
                runCatching {
                    supabaseService.leaveLobbyAndTransferHost(matchIdToLeave, playerId)
                    socketToNotify?.sendBroadcast("lobby_updated")
                    delay(180L)
                }
                socketToNotify?.close()
            }
        } else {
            socketToNotify?.close()
        }
    }

    private suspend fun leaveSalonAwait() {
        val matchIdToLeave = activeRemoteMatchId
        val socketToNotify = realtimeSocket
        val playerId = myPlayerId
        realtimeSocket = null
        closeRealtimeAndLobbySync()
        if (matchIdToLeave != null && playerId.isNotBlank() && supabaseService.isConfigured) {
            runCatching {
                supabaseService.leaveLobbyAndTransferHost(matchIdToLeave, playerId)
                socketToNotify?.sendBroadcast("lobby_updated")
                delay(120L)
            }
        }
        socketToNotify?.close()
    }

    fun toggleMyReadyState() {
        val current = _lobbyConfig.value
        if (current.isHost) return
        val nextReady = !current.amIReady
        _lobbyConfig.update { cfg ->
            val updatedPlayers = cfg.lobbyPlayers.map { lp ->
                if (lp.id == "human" || (lp.isHuman && !lp.isHost)) {
                    lp.copy(isReady = nextReady)
                } else {
                    lp
                }
            }
            syncCounts(cfg.copy(lobbyPlayers = updatedPlayers))
        }
        val remoteMatchId = activeRemoteMatchId
        if (remoteMatchId != null && myPlayerId.isNotBlank() && supabaseService.isConfigured) {
            viewModelScope.launch(Dispatchers.IO) {
                supabaseService.updatePlayerReady(remoteMatchId, myPlayerId, nextReady)
                realtimeSocket?.sendBroadcast("lobby_updated")
            }
        }
    }

    fun generateNewSessionCode() {
        val previousMatchId = activeRemoteMatchId
        val playerId = myPlayerId
        val code = Random.nextInt(100000, 999999).toString()
        closeRealtimeAndLobbySync()
        if (previousMatchId != null && playerId.isNotBlank() && supabaseService.isConfigured) {
            viewModelScope.launch(Dispatchers.IO) {
                supabaseService.leaveLobbyAndTransferHost(previousMatchId, playerId)
            }
        }
        _lobbyConfig.update { it.copy(sessionCode = code) }
        scheduleHostLobbySync(immediate = true)
    }

    fun toggleLobbyPlayerRole(playerId: String) {
        var toggledRole: PlayerRole? = null
        _lobbyConfig.update { current ->
            if (!current.isHost) return@update current
            val updated = current.lobbyPlayers.map { lp ->
                if (lp.id == playerId) {
                    val nextRole = if (lp.role == PlayerRole.HUNTER) PlayerRole.RUNNER else PlayerRole.HUNTER
                    toggledRole = nextRole
                    lp.copy(role = nextRole)
                } else {
                    lp
                }
            }
            syncCounts(current.copy(lobbyPlayers = updated))
        }
        val remoteMatchId = activeRemoteMatchId
        val nextRole = toggledRole
        if (remoteMatchId != null && nextRole != null && supabaseService.isConfigured) {
            val targetRemoteId = if (playerId == "human") myPlayerId else playerId
            viewModelScope.launch(Dispatchers.IO) {
                supabaseService.updateRosterPlayerRole(
                    matchId = remoteMatchId,
                    playerId = targetRemoteId,
                    role = nextRole,
                    actorPlayerId = myPlayerId
                )
                realtimeSocket?.sendBroadcast("lobby_updated")
            }
        } else {
            scheduleHostLobbySync()
        }
    }

    fun shuffleLobbyRoles() {
        _lobbyConfig.update { current ->
            if (!current.isHost || current.lobbyPlayers.size < 2) return@update current
            val shuffledIds = current.lobbyPlayers.map { it.id }.shuffled()
            val hunterCount = (shuffledIds.size / 2).coerceAtLeast(1)
            val hunterIds = shuffledIds.take(hunterCount).toSet()
            val updated = current.lobbyPlayers.map { lp ->
                lp.copy(role = if (lp.id in hunterIds) PlayerRole.HUNTER else PlayerRole.RUNNER)
            }
            syncCounts(current.copy(lobbyPlayers = updated))
        }
        val remoteMatchId = activeRemoteMatchId
        if (remoteMatchId != null && supabaseService.isConfigured) {
            val playersSnapshot = _lobbyConfig.value.lobbyPlayers
            viewModelScope.launch(Dispatchers.IO) {
                playersSnapshot.forEach { lp ->
                    val targetId = if (lp.id == "human") myPlayerId else lp.id
                    supabaseService.updateRosterPlayerRole(
                        matchId = remoteMatchId,
                        playerId = targetId,
                        role = lp.role,
                        actorPlayerId = myPlayerId
                    )
                }
                realtimeSocket?.sendBroadcast("lobby_updated")
            }
        } else {
            scheduleHostLobbySync(immediate = true)
        }
    }

    fun removeLobbyPlayer(playerId: String) {
        _lobbyConfig.update { current ->
            if (!current.isHost || current.lobbyPlayers.size <= 1) return@update current
            val target = current.lobbyPlayers.firstOrNull { it.id == playerId } ?: return@update current
            if (target.isHost) return@update current
            syncCounts(current.copy(lobbyPlayers = current.lobbyPlayers.filterNot { it.id == playerId }))
        }
        val remoteMatchId = activeRemoteMatchId
        if (remoteMatchId != null && supabaseService.isConfigured) {
            viewModelScope.launch(Dispatchers.IO) {
                supabaseService.removeMatchPlayer(remoteMatchId, playerId, actorPlayerId = myPlayerId)
                realtimeSocket?.sendBroadcast("lobby_updated")
            }
        }
    }

    private fun syncCounts(config: MatchConfig): MatchConfig {
        val humanRole = config.lobbyPlayers.firstOrNull { it.id == "human" || (it.isHuman && it.isHost == config.isHost) }?.role
            ?: config.playerRole
        val guestRole = config.lobbyPlayers.firstOrNull { !it.isHost }?.role ?: config.guestAssignedRole
        return config.copy(
            playerRole = humanRole,
            guestAssignedRole = guestRole,
            hunterCount = config.lobbyPlayers.count { it.role == PlayerRole.HUNTER },
            runnerCount = config.lobbyPlayers.count { it.role == PlayerRole.RUNNER }
        )
    }

    fun updateLobbyDuration(minutes: Int) {
        _lobbyConfig.update { current ->
            val clamped = if (current.gameMode == GameMode.GRAND_HUNT) {
                minutes.coerceIn(MatchLimits.MIN_GRAND_HUNT_DURATION_MINUTES, MatchLimits.MAX_GRAND_HUNT_DURATION_MINUTES)
            } else {
                minutes.coerceIn(MatchLimits.MIN_DURATION_MINUTES, MatchLimits.MAX_DURATION_MINUTES)
            }
            current.copy(durationSeconds = clamped * 60)
        }
        scheduleHostLobbySync()
    }

    fun updateLobbyPingInterval(seconds: Int) {
        val clamped = seconds.coerceIn(MatchLimits.MIN_PING_INTERVAL_SECONDS, MatchLimits.MAX_PING_INTERVAL_SECONDS)
        _lobbyConfig.update { current ->
            val updated = current.copy(pingIntervalSeconds = clamped)
            if (updated.gameMode == GameMode.EXTRACTION) {
                val minDur = ExtractionSolver.requiredMinimumDurationSeconds(updated)
                updated.copy(durationSeconds = maxOf(updated.durationSeconds, minDur))
            } else {
                updated
            }
        }
        scheduleHostLobbySync()
    }

    fun updateLobbyHeadStart(seconds: Int) {
        val clamped = seconds.coerceIn(MatchLimits.MIN_HEAD_START_SECONDS, MatchLimits.MAX_HEAD_START_SECONDS)
        _lobbyConfig.update { it.copy(headStartSeconds = clamped) }
        scheduleHostLobbySync()
    }

    fun updateLobbyBoundaryMode(mode: PlayBoundaryMode) {
        _lobbyConfig.update { current ->
            val fallbackCenter = _liveGps.value?.point ?: current.center
            when (current.gameMode) {
                GameMode.STORM -> current.copy(
                    boundaryMode = PlayBoundaryMode.CIRCLE,
                    center = fallbackCenter,
                    shrinkingZoneEnabled = true
                )
                GameMode.EXTRACTION -> current.copy(
                    boundaryMode = PlayBoundaryMode.CIRCLE,
                    center = fallbackCenter,
                    shrinkingZoneEnabled = false
                )
                else -> current.copy(
                    boundaryMode = mode,
                    center = fallbackCenter,
                    shrinkingZoneEnabled = false
                )
            }
        }
        scheduleHostLobbySync()
    }

    fun updateLobbyBoundaryCenter(point: GeoPoint) {
        _lobbyConfig.update { it.copy(center = point) }
        scheduleHostLobbySync()
    }

    fun updateLobbyRadius(meters: Double) {
        _lobbyConfig.update { current ->
            val maxR = if (current.gameMode == GameMode.GRAND_HUNT) {
                MatchLimits.MAX_GRAND_HUNT_ZONE_RADIUS_METERS
            } else {
                MatchLimits.MAX_ZONE_RADIUS_METERS
            }
            val clampedRadius = meters.coerceIn(MatchLimits.MIN_ZONE_RADIUS_METERS, maxR)
            val maxMin = (clampedRadius - 50.0)
                .coerceIn(MatchLimits.MIN_STORM_MIN_RADIUS_METERS, MatchLimits.MAX_STORM_MIN_RADIUS_METERS)
            current.copy(
                initialRadiusMeters = clampedRadius,
                stormMinRadiusMeters = current.stormMinRadiusMeters.coerceIn(MatchLimits.MIN_STORM_MIN_RADIUS_METERS, maxMin)
            )
        }
        scheduleHostLobbySync()
    }

    fun updateLobbyStormShrinkMode(mode: StormShrinkMode) {
        _lobbyConfig.update { it.copy(stormShrinkMode = mode) }
        scheduleHostLobbySync()
    }

    fun updateLobbyStormWaveInterval(seconds: Int) {
        val clamped = seconds.coerceIn(MatchLimits.MIN_STORM_WAVE_INTERVAL_SECONDS, MatchLimits.MAX_STORM_WAVE_INTERVAL_SECONDS)
        _lobbyConfig.update { it.copy(stormWaveIntervalSeconds = clamped) }
        scheduleHostLobbySync()
    }

    fun updateLobbyStormShrinkPercent(percent: Int) {
        _lobbyConfig.update { it.copy(stormShrinkPercentPerWave = percent.coerceIn(5, 30)) }
        scheduleHostLobbySync()
    }

    fun updateLobbyStormMinRadius(meters: Double) {
        _lobbyConfig.update { current ->
            val maxMin = (current.initialRadiusMeters - 50.0)
                .coerceIn(MatchLimits.MIN_STORM_MIN_RADIUS_METERS, MatchLimits.MAX_STORM_MIN_RADIUS_METERS)
            current.copy(stormMinRadiusMeters = meters.coerceIn(MatchLimits.MIN_STORM_MIN_RADIUS_METERS, maxMin))
        }
        scheduleHostLobbySync()
    }

    // --- Extraction mode configuration ---

    fun updateExtractionPhaseCount(phases: Int) {
        val clamped = phases.coerceIn(MatchLimits.MIN_EXTRACTION_PHASES, MatchLimits.MAX_EXTRACTION_PHASES)
        _lobbyConfig.update { current ->
            val trimmedZones = current.extractionZones.take(clamped)
            val updated = current.copy(
                extractionPhaseCount = clamped,
                extractionZones = trimmedZones,
                extractionZonesOsmVerified = if (trimmedZones.size < clamped) false else current.extractionZonesOsmVerified
            )
            val minDur = ExtractionSolver.requiredMinimumDurationSeconds(updated)
            updated.copy(durationSeconds = maxOf(updated.durationSeconds, minDur))
        }
        scheduleHostLobbySync()
    }

    fun updateExtractionZoneRadius(radiusMeters: Double) {
        val clamped = radiusMeters.coerceIn(
            MatchLimits.MIN_EXTRACTION_ZONE_RADIUS_METERS,
            MatchLimits.MAX_EXTRACTION_ZONE_RADIUS_METERS
        )
        _lobbyConfig.update { current ->
            current.copy(
                extractionZoneRadiusMeters = clamped,
                initialRadiusMeters = clamped
            )
        }
        scheduleHostLobbySync()
    }

    fun updateExtractionTransitionSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(
            MatchLimits.MIN_EXTRACTION_TRANSITION_SECONDS,
            MatchLimits.MAX_EXTRACTION_TRANSITION_SECONDS
        )
        _lobbyConfig.update { current ->
            val updated = current.copy(extractionTransitionSeconds = clamped)
            val minDur = ExtractionSolver.requiredMinimumDurationSeconds(updated)
            updated.copy(durationSeconds = maxOf(updated.durationSeconds, minDur))
        }
        scheduleHostLobbySync()
    }

    fun updateExtractionHoldSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(
            MatchLimits.MIN_EXTRACTION_HOLD_SECONDS,
            MatchLimits.MAX_EXTRACTION_HOLD_SECONDS
        )
        _lobbyConfig.update { current ->
            val updated = current.copy(extractionHoldSeconds = clamped)
            val minDur = ExtractionSolver.requiredMinimumDurationSeconds(updated)
            updated.copy(durationSeconds = maxOf(updated.durationSeconds, minDur))
        }
        scheduleHostLobbySync()
    }

    fun updateExtractionPenaltyMode(mode: ExtractionPenaltyMode) {
        _lobbyConfig.update { current ->
            current.copy(
                extractionPenaltyMode = mode,
                capturedBecomesHunter = if (current.gameMode == GameMode.EXTRACTION) {
                    mode == ExtractionPenaltyMode.CONVERT_TO_HUNTER
                } else {
                    current.capturedBecomesHunter
                }
            )
        }
        scheduleHostLobbySync()
    }

    fun updateExtractionPlacementMode(mode: ExtractionPlacementMode) {
        _lobbyConfig.update { current ->
            current.copy(extractionPlacementMode = mode)
        }
        scheduleHostLobbySync()
        if (mode == ExtractionPlacementMode.RANDOMIZED &&
            _lobbyConfig.value.extractionZones.size < _lobbyConfig.value.extractionPhaseCount
        ) {
            generateRandomizedExtractionZones()
        }
    }

    fun updateExtractionInterZoneDistance(meters: Double) {
        val clamped = meters.coerceIn(
            MatchLimits.MIN_EXTRACTION_INTER_ZONE_METERS,
            MatchLimits.MAX_EXTRACTION_INTER_ZONE_METERS
        )
        _lobbyConfig.update { it.copy(extractionInterZoneDistanceMeters = clamped) }
        scheduleHostLobbySync()
    }

    fun addManualExtractionZone(point: GeoPoint) {
        _lobbyConfig.update { current ->
            val maxPhases = current.extractionPhaseCount.coerceIn(
                MatchLimits.MIN_EXTRACTION_PHASES,
                MatchLimits.MAX_EXTRACTION_PHASES
            )
            val base = if (current.extractionZones.size >= maxPhases) {
                current.extractionZones.dropLast(1)
            } else {
                current.extractionZones
            }
            val updated = base + point
            current.copy(
                extractionPlacementMode = ExtractionPlacementMode.MANUAL,
                extractionZones = updated,
                extractionZonesOsmVerified = false,
                center = updated.firstOrNull() ?: current.center
            )
        }
        _extractionZoneGenStatus.value = "Zones placées manuellement (${_lobbyConfig.value.extractionZones.size}/${_lobbyConfig.value.extractionPhaseCount})"
        scheduleHostLobbySync()
    }

    fun undoManualExtractionZone() {
        _lobbyConfig.update { current ->
            if (current.extractionZones.isEmpty()) current
            else {
                val updated = current.extractionZones.dropLast(1)
                current.copy(
                    extractionZones = updated,
                    extractionZonesOsmVerified = false,
                    center = updated.firstOrNull() ?: current.center
                )
            }
        }
        scheduleHostLobbySync()
    }

    fun clearManualExtractionZones() {
        _lobbyConfig.update { current ->
            current.copy(
                extractionZones = emptyList(),
                extractionZonesOsmVerified = false
            )
        }
        _extractionZoneGenStatus.value = null
        scheduleHostLobbySync()
    }

    fun generateRandomizedExtractionZones() {
        val current = _lobbyConfig.value
        if (!current.isHost) return
        extractionZoneGenJob?.cancel()
        extractionZoneGenJob = viewModelScope.launch {
            _isGeneratingExtractionZones.value = true
            _extractionZoneGenStatus.value = "Analyse des zones accessibles (OpenStreetMap)..."
            try {
                val baseCenter = _liveGps.value?.point ?: current.center
                val freshSeed = Random.nextInt(100_000, 999_999)
                val genResult = overpassZoneGenerator.generateWalkableZones(
                    config = current.copy(center = baseCenter),
                    seed = freshSeed
                )
                _lobbyConfig.update { cfg ->
                    cfg.copy(
                        extractionPlacementMode = ExtractionPlacementMode.RANDOMIZED,
                        modeSeed = freshSeed,
                        extractionZones = genResult.zones,
                        extractionZonesOsmVerified = genResult.osmVerified,
                        center = genResult.zones.firstOrNull() ?: cfg.center
                    )
                }
                _extractionZoneGenStatus.value = genResult.statusMessageFr
                scheduleHostLobbySync(immediate = true)
            } finally {
                _isGeneratingExtractionZones.value = false
            }
        }
    }

    // --- Grand Hunt mode configuration ---

    fun updateGrandHuntInitialBlur(meters: Double) {
        val clamped = meters.coerceIn(
            MatchLimits.MIN_GRAND_HUNT_BLUR_METERS,
            MatchLimits.MAX_GRAND_HUNT_BLUR_METERS
        )
        _lobbyConfig.update { it.copy(grandHuntInitialBlurMeters = clamped) }
        scheduleHostLobbySync()
    }

    fun updateGrandHuntStartPing(seconds: Int) {
        val clamped = seconds.coerceIn(
            MatchLimits.MIN_GRAND_HUNT_START_PING_SECONDS,
            MatchLimits.MAX_GRAND_HUNT_START_PING_SECONDS
        )
        _lobbyConfig.update { current ->
            current.copy(
                grandHuntStartPingSeconds = clamped,
                grandHuntEndPingSeconds = current.grandHuntEndPingSeconds.coerceAtMost(clamped)
            )
        }
        scheduleHostLobbySync()
    }

    fun updateGrandHuntEndPing(seconds: Int) {
        _lobbyConfig.update { current ->
            val clamped = seconds.coerceIn(
                MatchLimits.MIN_GRAND_HUNT_END_PING_SECONDS,
                MatchLimits.MAX_GRAND_HUNT_END_PING_SECONDS
            ).coerceAtMost(current.grandHuntStartPingSeconds)
            current.copy(grandHuntEndPingSeconds = clamped)
        }
        scheduleHostLobbySync()
    }

    fun addLobbyPolygonVertex(point: GeoPoint) {
        _lobbyConfig.update { current ->
            if (current.gameMode == GameMode.STORM || current.gameMode == GameMode.EXTRACTION) return@update current
            val updated = current.boundaryPolygon + point
            current.copy(
                boundaryMode = PlayBoundaryMode.POLYGON,
                boundaryPolygon = updated,
                center = if (updated.size >= 3) GeoUtils.polygonCentroid(updated) else current.center
            )
        }
        scheduleHostLobbySync()
    }

    fun undoLobbyPolygonVertex() {
        _lobbyConfig.update { current ->
            if (current.boundaryPolygon.isEmpty()) current
            else {
                val updated = current.boundaryPolygon.dropLast(1)
                current.copy(
                    boundaryPolygon = updated,
                    center = if (updated.size >= 3) GeoUtils.polygonCentroid(updated) else current.center
                )
            }
        }
        scheduleHostLobbySync()
    }

    fun clearLobbyPolygon() {
        _lobbyConfig.update { it.copy(boundaryPolygon = emptyList()) }
        scheduleHostLobbySync()
    }

    fun applySavedPlayZone(zone: SavedPlayZone) {
        _lobbyConfig.update { current ->
            when (current.gameMode) {
                GameMode.STORM -> current.copy(
                    arenaName = zone.name,
                    boundaryMode = PlayBoundaryMode.CIRCLE,
                    center = zone.center,
                    initialRadiusMeters = zone.radiusMeters,
                    shrinkingZoneEnabled = true
                )
                GameMode.EXTRACTION -> current.copy(
                    arenaName = zone.name,
                    boundaryMode = PlayBoundaryMode.CIRCLE,
                    center = zone.center,
                    shrinkingZoneEnabled = false
                )
                else -> current.copy(
                    arenaName = zone.name,
                    boundaryMode = zone.boundaryMode,
                    center = zone.center,
                    initialRadiusMeters = zone.radiusMeters,
                    boundaryPolygon = zone.vertices,
                    shrinkingZoneEnabled = false
                )
            }
        }
        scheduleHostLobbySync()
    }

    fun updateLobbyGameMode(mode: GameMode) {
        if (mode.isTemporarilyDisabled) return
        _lobbyConfig.update { current ->
            val fallbackCenter = if (current.boundaryMode == PlayBoundaryMode.NONE) {
                _liveGps.value?.point ?: current.center
            } else {
                current.center
            }
            current.withGameMode(mode, fallbackCenter = fallbackCenter)
        }
        scheduleHostLobbySync()
    }

    fun updateLobbyShrinkingZone(enabled: Boolean) {
        if (enabled) return
        updateLobbyGameMode(GameMode.CLASSIC)
    }

    fun updateLobbyCapturedBecomesHunter(enabled: Boolean) {
        updateLobbyGameMode(
            if (enabled) GameMode.ZOMBIE else GameMode.CLASSIC
        )
    }

    fun centerLobbyOnCurrentGps() {
        val gps = _liveGps.value ?: return
        _lobbyConfig.update {
            it.copy(
                arenaId = 0L,
                arenaName = "Ma position GPS",
                center = gps.point
            )
        }
        scheduleHostLobbySync()
    }

    /**
     * Join an online Supabase salon via QR code or session code (NO offline mode).
     */
    fun joinMatchFromQrOrCode(rawInput: String, onResult: (String?) -> Unit) {
        val cleaned = rawInput.trim()
        if (cleaned.isEmpty()) {
            onResult("Veuillez scanner un QR code ou saisir un code.")
            return
        }
        if (!supabaseService.isConfigured || _serverSyncState.value != ServerSyncState.CONNECTED) {
            onResult("Connexion au serveur Supabase requise pour rejoindre une partie.")
            return
        }
        closeRealtimeAndLobbySync()

        val prefs = preferences.value
        val decodedConfig = MatchQrCodec.decode(cleaned, prefs.callsign)?.let { decoded ->
            if (decoded.gameMode.isTemporarilyDisabled) decoded.withGameMode(GameMode.CLASSIC) else decoded
        }
        val sessionCodeToJoin: String
        if (decodedConfig != null) {
            _lobbyConfig.value = decodedConfig
            sessionCodeToJoin = decodedConfig.sessionCode
        } else {
            val normalized = cleaned.replace(" ", "").uppercase()
            val codePattern = Regex("^([0-9]{4,8}|MH-[A-Z0-9]{3,8})$")
            if (!codePattern.matches(normalized)) {
                onResult("QR code ou code de partie invalide.")
                return
            }
            val roster = listOf(
                LobbyPlayer(id = "host_remote", callsign = "Hôte", role = PlayerRole.HUNTER, isHuman = true, isHost = true, isReady = true),
                LobbyPlayer(id = "human", callsign = prefs.callsign, role = PlayerRole.RUNNER, isHuman = true, isHost = false, isReady = false, avatarData = prefs.avatarData)
            )
            _lobbyConfig.value = _lobbyConfig.value.copy(
                sessionCode = normalized,
                isHost = false,
                hostCallsign = "Hôte",
                guestAssignedRole = PlayerRole.RUNNER,
                playerRole = PlayerRole.RUNNER,
                playerCallsign = prefs.callsign,
                lobbyPlayers = roster,
                hunterCount = 1,
                runnerCount = 1,
                arenaName = "Salon $normalized"
            )
            sessionCodeToJoin = normalized
        }

        _lobbySyncMessage.value = "Connexion au salon $sessionCodeToJoin..."
        viewModelScope.launch(Dispatchers.IO) {
            if (myPlayerId.isBlank()) myPlayerId = repository.getOrCreatePlayerId()
            supabaseService.joinMatchBySessionCode(
                sessionCode = sessionCodeToJoin,
                playerId = myPlayerId,
                callsign = prefs.callsign,
                avatarData = prefs.avatarData
            ).onSuccess { snapshot ->
                _serverSyncState.value = ServerSyncState.CONNECTED
                rememberAvatarsFromSnapshot(snapshot, avatarsIncluded = true)
                applyRemoteLobbySnapshot(snapshot)
                if (snapshot.status == "PREPARATION" || snapshot.status == "HUNTING") {
                    startRealtimeAndLobbyWatcher(snapshot.matchId, snapshot.sessionCode)
                    withContext(Dispatchers.Main) {
                        onResult(null)
                        launchMatchFromSnapshot(snapshot)
                    }
                } else if (snapshot.status == "LOBBY") {
                    _lobbySyncMessage.value = "Connecté au salon de ${snapshot.config.hostCallsign}"
                    startRealtimeAndLobbyWatcher(snapshot.matchId, snapshot.sessionCode)
                    realtimeSocket?.sendBroadcast("lobby_updated")
                    withContext(Dispatchers.Main) { onResult(null) }
                } else {
                    val closedMsg = "Cette partie est déjà terminée."
                    _lobbySyncMessage.value = closedMsg
                    withContext(Dispatchers.Main) { onResult(closedMsg) }
                }
            }.onFailure { err ->
                val msg = err.message ?: "Salon introuvable ou hors ligne."
                _lobbySyncMessage.value = msg
                withContext(Dispatchers.Main) { onResult(msg) }
            }
        }
    }

    private fun scheduleHostLobbySync(immediate: Boolean = false) {
        if (!_lobbyConfig.value.isHost || _liveMatch.value != null) return
        if (!supabaseService.isConfigured) {
            _lobbySyncMessage.value = "Connexion Supabase requise pour créer un salon."
            return
        }
        hostLobbyDebounceJob?.cancel()
        hostLobbyDebounceJob = viewModelScope.launch(Dispatchers.IO) {
            if (!immediate) delay(350L)
            if (_liveMatch.value != null) return@launch
            if (myPlayerId.isBlank()) myPlayerId = repository.getOrCreatePlayerId()
            val prefs = preferences.value
            val current = _lobbyConfig.value
            if (!current.isHost || _liveMatch.value != null) return@launch
            supabaseService.createOrUpdateHostMatch(myPlayerId, current, hostAvatarData = prefs.avatarData).onSuccess { snapshot ->
                _serverSyncState.value = ServerSyncState.CONNECTED
                activeRemoteMatchId = snapshot.matchId
                rememberAvatarsFromSnapshot(snapshot, avatarsIncluded = true)
                mergeRemoteHumansIntoHostLobby(snapshot)
                _lobbySyncMessage.value = "En ligne · En attente des joueurs (${snapshot.config.lobbyPlayers.size})"
                if (realtimeSocket == null) {
                    startRealtimeAndLobbyWatcher(snapshot.matchId, snapshot.sessionCode)
                } else {
                    realtimeSocket?.sendBroadcast("lobby_updated")
                }
            }.onFailure { err ->
                _serverSyncState.value = ServerSyncState.OFFLINE
                val msg = err.message?.trim().orEmpty()
                _lobbySyncMessage.value = if (msg.isNotBlank()) msg else "Erreur serveur : vérifiez votre connexion."
            }
        }
    }

    fun retryHostLobbySync() {
        scheduleHostLobbySync(immediate = true)
    }

    private fun rememberAvatarsFromSnapshot(snapshot: RemoteMatchSnapshot, avatarsIncluded: Boolean) {
        snapshot.players.forEach { rp ->
            val data = rp.avatarData
            if (!data.isNullOrBlank()) {
                cachedAvatarsByPlayerId[rp.playerId] = data
            }
            if (avatarsIncluded) {
                avatarFetchedPlayerIds.add(rp.playerId)
            }
        }
    }

    private fun mergeRemoteHumansIntoHostLobby(snapshot: RemoteMatchSnapshot) {
        _lobbyConfig.update { current ->
            if (!current.isHost || current.sessionCode != snapshot.sessionCode) return@update current
            val myPrefs = preferences.value
            val remoteById = snapshot.config.lobbyPlayers.associateBy { it.id }
            val updatedExisting = current.lobbyPlayers.mapNotNull { lp ->
                if (lp.id == "human") {
                    lp.copy(
                        callsign = myPrefs.callsign,
                        avatarData = myPrefs.avatarData ?: lp.avatarData,
                        isHost = true
                    )
                } else {
                    val rp = remoteById[lp.id]
                    rp?.copy(
                        callsign = rp.callsign,
                        avatarData = rp.avatarData ?: cachedAvatarsByPlayerId[lp.id] ?: lp.avatarData,
                        role = lp.role
                    )
                }
            }
            val existingIds = updatedExisting.map { it.id }.toSet()
            val newHumanGuests = snapshot.config.lobbyPlayers.filter { remotePlayer ->
                remotePlayer.id != "human" &&
                    remotePlayer.id != myPlayerId &&
                    !remotePlayer.isHost &&
                    remotePlayer.id !in existingIds
            }.map { rp ->
                rp.copy(avatarData = rp.avatarData ?: cachedAvatarsByPlayerId[rp.id])
            }
            syncCounts(current.copy(lobbyPlayers = updatedExisting + newHumanGuests))
        }
    }

    private fun applyRemoteLobbySnapshot(snapshot: RemoteMatchSnapshot) {
        activeRemoteMatchId = snapshot.matchId
        val myAvatar = preferences.value.avatarData
        val hydratedPlayers = snapshot.config.lobbyPlayers.map { lp ->
            val hydratedAvatar = when {
                lp.id == "human" -> lp.avatarData ?: myAvatar
                else -> lp.avatarData ?: cachedAvatarsByPlayerId[lp.id]
            }
            if (hydratedAvatar != lp.avatarData) lp.copy(avatarData = hydratedAvatar) else lp
        }
        _lobbyConfig.value = syncCounts(snapshot.config.copy(lobbyPlayers = hydratedPlayers))
    }

    private fun startRealtimeAndLobbyWatcher(matchId: String, sessionCode: String) {
        activeRemoteMatchId = matchId
        isRealtimeConnected.set(false)
        realtimeEventJob?.cancel()
        realtimeSocket?.close()

        val socket = supabaseService.openRealtimeSession(viewModelScope, sessionCode, matchId)
        realtimeSocket = socket

        realtimeEventJob = viewModelScope.launch(Dispatchers.IO) {
            var hasConnectedBefore = false
            socket.events.collect { event ->
                when (event) {
                    is RealtimeMatchEvent.Connected -> {
                        isRealtimeConnected.set(true)
                        if (hasConnectedBefore) {
                            if (_liveMatch.value == null) {
                                refreshLobbyFromServer(matchId)
                            } else {
                                syncActiveRemotePlayersOnce(matchId, force = true)
                            }
                        }
                        hasConnectedBefore = true
                    }
                    is RealtimeMatchEvent.MatchStarted -> {
                        if (_liveMatch.value == null) {
                            val needAvatars = avatarFetchedPlayerIds.isEmpty()
                            var snap = supabaseService.fetchMatchSnapshot(
                                matchId = matchId,
                                viewerPlayerId = myPlayerId,
                                viewerCallsign = preferences.value.callsign,
                                includeAvatars = needAvatars
                            ).getOrNull()
                            if (snap != null && snap.status == "LOBBY") {
                                delay(350L)
                                snap = supabaseService.fetchMatchSnapshot(
                                    matchId = matchId,
                                    viewerPlayerId = myPlayerId,
                                    viewerCallsign = preferences.value.callsign,
                                    includeAvatars = false
                                ).getOrNull() ?: snap
                            }
                            if (snap != null) {
                                rememberAvatarsFromSnapshot(snap, avatarsIncluded = needAvatars)
                                withContext(Dispatchers.Main) { launchMatchFromSnapshot(snap) }
                            }
                        }
                    }
                    is RealtimeMatchEvent.MatchChanged -> {
                        if (_liveMatch.value == null) {
                            refreshLobbyFromServer(matchId)
                        } else {
                            syncActiveRemotePlayersOnce(matchId, force = false)
                        }
                    }
                    is RealtimeMatchEvent.PingWaveEmitted,
                    is RealtimeMatchEvent.RunnerCaptured,
                    is RealtimeMatchEvent.MatchFinished -> {
                        syncActiveRemotePlayersOnce(matchId, force = true)
                    }
                    is RealtimeMatchEvent.Disconnected -> {
                        isRealtimeConnected.set(false)
                    }
                }
            }
        }

        lobbySyncJob?.cancel()
        lobbySyncJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive && _liveMatch.value == null) {
                val pollMs = if (isRealtimeConnected.get()) 8_000L else 2_500L
                delay(pollMs)
                if (_liveMatch.value == null) {
                    refreshLobbyFromServer(matchId)
                }
            }
        }
    }

    private suspend fun refreshLobbyFromServer(matchId: String) {
        if (!lobbySyncInFlight.compareAndSet(false, true)) return
        try {
            val wasHost = _lobbyConfig.value.isHost
            val initialIncludeAvatars = avatarFetchedPlayerIds.isEmpty()
            var fetchedWithAvatars = initialIncludeAvatars
            var snap = supabaseService.fetchMatchSnapshot(
                matchId = matchId,
                viewerPlayerId = myPlayerId,
                viewerCallsign = preferences.value.callsign,
                includeAvatars = initialIncludeAvatars
            ).getOrNull() ?: return

            if (!fetchedWithAvatars &&
                snap.status == "LOBBY" &&
                snap.players.any { it.playerId != myPlayerId && it.playerId !in avatarFetchedPlayerIds }
            ) {
                val hydrated = supabaseService.fetchMatchSnapshot(
                    matchId = matchId,
                    viewerPlayerId = myPlayerId,
                    viewerCallsign = preferences.value.callsign,
                    includeAvatars = true
                ).getOrNull()
                if (hydrated != null) {
                    snap = hydrated
                    fetchedWithAvatars = true
                }
            }
            rememberAvatarsFromSnapshot(snap, avatarsIncluded = fetchedWithAvatars)

            if (snap.status == "ABORTED") {
                _lobbySyncMessage.value = "Salon fermé."
                return
            }
            if (snap.status == "FINISHED") {
                _lobbySyncMessage.value = "En attente de réouverture du salon par l'hôte..."
                return
            }

            if (snap.status == "PREPARATION" || snap.status == "HUNTING") {
                if (_liveMatch.value == null) {
                    withContext(Dispatchers.Main) {
                        launchMatchFromSnapshot(snap)
                    }
                }
                return
            }

            val isNowHost = snap.config.isHost
            if (isNowHost && !wasHost) {
                applyRemoteLobbySnapshot(snap)
                _lobbySyncMessage.value = "L'hôte a quitté · Vous êtes maintenant l'hôte !"
            } else if (isNowHost) {
                mergeRemoteHumansIntoHostLobby(snap)
                val guestsCount = _lobbyConfig.value.nonHostPlayers.size
                val readyCount = _lobbyConfig.value.nonHostPlayers.count { it.isReady }
                _lobbySyncMessage.value = if (guestsCount > 0) {
                    "En ligne · $readyCount/$guestsCount joueur(s) prêt(s)"
                } else {
                    "En ligne · En attente d'autres joueurs..."
                }
            } else {
                applyRemoteLobbySnapshot(snap)
                _lobbySyncMessage.value = if (snap.config.amIReady) {
                    "Prêt · En attente du lancement par ${snap.config.hostCallsign}"
                } else {
                    "Appuyez sur Je suis prêt pour démarrer"
                }
            }
        } finally {
            lobbySyncInFlight.set(false)
        }
    }

    private fun launchMatchFromSnapshot(snapshot: RemoteMatchSnapshot) {
        if (_liveMatch.value != null) return
        applyRemoteLobbySnapshot(snapshot)
        startMatch(
            overrideConfig = snapshot.config,
            initiatedByRemoteStart = true,
            initialServerStatus = snapshot.status,
            initialServerElapsedSec = snapshot.serverElapsedSec
        )
    }

    fun startMatch(
        overridePlayZone: SavedPlayZone? = null,
        overrideConfig: MatchConfig? = null,
        initiatedByRemoteStart: Boolean = false,
        initialServerStatus: String? = null,
        initialServerElapsedSec: Int = 0
    ) {
        refreshGpsStatus()
        if (!_hasLocationPermission.value || !_isSystemGpsEnabled.value) {
            return
        }
        val remoteMatchId = activeRemoteMatchId
        if (!supabaseService.isConfigured || remoteMatchId == null) {
            _lobbySyncMessage.value = "Connexion serveur requise pour lancer la partie."
            return
        }
        val baseConfig = overrideConfig ?: _lobbyConfig.value
        if (!initiatedByRemoteStart) {
            if (!baseConfig.isHost) {
                _lobbySyncMessage.value = "Seul l'hôte peut lancer la partie."
                return
            }
            if (!baseConfig.hasValidTeams) {
                _lobbySyncMessage.value = "Il faut au moins 1 chasseur et 1 fuyard réels."
                return
            }
            if (!baseConfig.allGuestsReady) {
                _lobbySyncMessage.value = "Tous les joueurs doivent être prêts avant de lancer."
                return
            }
        }

        if (overridePlayZone != null) {
            applySavedPlayZone(overridePlayZone)
        }
        hostLobbyDebounceJob?.cancel()
        tickJob?.cancel()
        lobbySyncJob?.cancel()
        remoteMatchSyncJob?.cancel()
        matchSavedForCurrentSession.set(false)
        lastGpsPushEpochMs = 0L
        lastPushedPoint = null
        lastPushedOutOfZone = false
        lastActiveSyncCompletedMs = 0L
        lastExtractionPenaltyPhaseSent = -1
        extractionCompleteSent = false
        lastHostPingWaveTriggeredAtSec = 0

        val prefs = preferences.value
        val gpsCenter = _liveGps.value?.point
        val finalCenter = if (overrideConfig == null &&
            overridePlayZone == null &&
            baseConfig.boundaryMode == PlayBoundaryMode.NONE &&
            gpsCenter != null
        ) {
            gpsCenter
        } else {
            baseConfig.center
        }

        val sanitizedBaseConfig = if (!initiatedByRemoteStart && baseConfig.gameMode.isTemporarilyDisabled) {
            baseConfig.withGameMode(GameMode.CLASSIC)
        } else {
            baseConfig
        }
        val matchConfig = sanitizedBaseConfig.copy(
            center = finalCenter,
            playerCallsign = prefs.callsign
        )

        var initial = engine.createInitialMatch(config = matchConfig)
        val currentReading = _liveGps.value
        if (currentReading != null) {
            initial = engine.updateHumanPosition(
                state = initial,
                newPosition = currentReading.point,
                bearingDeg = compassHeadingDeg.value,
                accuracyMeters = currentReading.accuracyMeters
            )
        }
        if (initiatedByRemoteStart && initialServerStatus != null) {
            initial = engine.syncClockWithServer(
                state = initial,
                serverStatus = initialServerStatus,
                serverOutcome = null,
                serverElapsedSeconds = initialServerElapsedSec
            )
        }
        _liveMatch.value = initial
        MatchLocationForegroundService.start(
            getApplication(),
            title = "Traque GPS active",
            body = "Partie ${initial.config.sessionCode} · Suivi de position actif."
        )
        val (initHighAcc, initIntervalMs) = desiredGpsProfile(initial)
        startGpsUpdates(highAccuracy = initHighAcc, intervalMsOverride = initIntervalMs)
        handleOutOfZoneAlertTransition(initial)

        val isRemoteGuest = !matchConfig.isHost || initiatedByRemoteStart

        if (matchConfig.isHost && !initiatedByRemoteStart) {
            viewModelScope.launch(Dispatchers.IO) {
                var startResult = supabaseService.startMatchOnServer(
                    matchId = remoteMatchId,
                    hostPlayerId = myPlayerId,
                    config = initial.config,
                    hasHeadStart = initial.phase == MatchPhase.PREPARATION,
                    agents = initial.agents
                )
                if (startResult.isFailure) {
                    delay(400L)
                    startResult = supabaseService.startMatchOnServer(
                        matchId = remoteMatchId,
                        hostPlayerId = myPlayerId,
                        config = initial.config,
                        hasHeadStart = initial.phase == MatchPhase.PREPARATION,
                        agents = initial.agents
                    )
                }
                startResult.onSuccess {
                    realtimeSocket?.sendBroadcast("match_started")
                }
            }
        }
        startActiveMatchRemoteSync(remoteMatchId)

        tickJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                var prevPhase: MatchPhase? = null
                var prevPingSec: Int? = null
                var prevPingWaveSec = 0
                var prevCaptures = 0
                var tickedState: LiveMatchState? = null

                _liveMatch.update { current ->
                    if (current == null || current.phase == MatchPhase.FINISHED) {
                        current
                    } else {
                        prevPhase = current.phase
                        prevPingSec = current.pings.firstOrNull { !it.isOutOfZoneAlert }?.emittedAtSecond
                        prevPingWaveSec = current.lastPingWaveTriggeredAtSec
                        prevCaptures = current.humanCapturesCount
                        val next = engine.tick(
                            current,
                            remoteGuestMode = isRemoteGuest,
                            multiplayerAuthoritative = true
                        )
                        tickedState = next
                        next
                    }
                }
                val updated = tickedState ?: break
                handleOutOfZoneAlertTransition(updated)

                // Adaptation éco-batterie GPS en mode Traque grande échelle
                val (nextHighAcc, nextIntervalMs) = desiredGpsProfile(updated)
                if (nextHighAcc != isGpsHighAccuracyActive || nextIntervalMs != activeGpsIntervalMs) {
                    startGpsUpdates(highAccuracy = nextHighAcc, intervalMsOverride = nextIntervalMs)
                }

                // Mode Extraction : pénalité de transition & validation d'extraction finale côté serveur
                if (updated.config.gameMode == GameMode.EXTRACTION && updated.phase == MatchPhase.HUNTING) {
                    val ext = updated.extractionState
                    val human = updated.humanAgent
                    val humanTol = updated.lastHumanGpsAccuracyMeters.toDouble().coerceIn(0.0, 50.0)
                    val isActiveHumanRunner = human != null &&
                        human.role == PlayerRole.RUNNER &&
                        !human.captured &&
                        !human.extracted

                    if (ext != null &&
                        ext.subPhase == ExtractionSubPhase.HOLDING_PINGS &&
                        ext.currentPhaseIndex > 0 &&
                        ext.currentPhaseIndex > lastExtractionPenaltyPhaseSent
                    ) {
                        if (isActiveHumanRunner && human != null) {
                            val insideNew = GeoUtils.distanceMeters(ext.activeZoneCenter, human.position) <= ext.zoneRadiusMeters + humanTol
                            val penaltyPhaseIndex = ext.currentPhaseIndex
                            if (!insideNew) {
                                lastExtractionPenaltyPhaseSent = penaltyPhaseIndex
                                viewModelScope.launch(Dispatchers.IO) {
                                    supabaseService.applyExtractionPhasePenalty(remoteMatchId, myPlayerId)
                                        .onSuccess {
                                            withContext(Dispatchers.Main) {
                                                hapticManager.pulseDanger(preferences.value.hapticsEnabled)
                                                _liveMatch.update { st -> st?.let { engine.applyLocalExtractionPenalty(it) } }
                                            }
                                            realtimeSocket?.sendBroadcast("match_changed")
                                            syncActiveRemotePlayersOnce(remoteMatchId, force = true)
                                        }
                                        .onFailure {
                                            if (lastExtractionPenaltyPhaseSent == penaltyPhaseIndex) {
                                                lastExtractionPenaltyPhaseSent = penaltyPhaseIndex - 1
                                            }
                                        }
                                }
                            } else {
                                lastExtractionPenaltyPhaseSent = penaltyPhaseIndex
                            }
                        }
                    }

                    if (ext != null &&
                        ext.subPhase == ExtractionSubPhase.FINAL_HOLD &&
                        !extractionCompleteSent &&
                        isActiveHumanRunner &&
                        human != null
                    ) {
                        val insideFinal = GeoUtils.distanceMeters(ext.activeZoneCenter, human.position) <= ext.zoneRadiusMeters + humanTol
                        if (insideFinal && ext.finalHoldProgressSeconds >= ext.finalHoldTargetSeconds) {
                            extractionCompleteSent = true
                            viewModelScope.launch(Dispatchers.IO) {
                                supabaseService.completeRunnerExtraction(remoteMatchId, myPlayerId)
                                    .onSuccess {
                                        withContext(Dispatchers.Main) {
                                            hapticManager.pulseSuccess(preferences.value.hapticsEnabled)
                                            _liveMatch.update { st -> st?.let { engine.applyLocalExtractionSuccess(it) } }
                                        }
                                        realtimeSocket?.sendBroadcast("match_changed")
                                        syncActiveRemotePlayersOnce(remoteMatchId, force = true)
                                    }
                                    .onFailure {
                                        extractionCompleteSent = false
                                    }
                            }
                        }
                    }
                }

                if (matchConfig.isHost) {
                    if (prevPhase == MatchPhase.PREPARATION && updated.phase == MatchPhase.HUNTING) {
                        viewModelScope.launch(Dispatchers.IO) {
                            supabaseService.updateMatchPhaseOnServer(
                                matchId = remoteMatchId,
                                status = "HUNTING",
                                actorPlayerId = myPlayerId
                            )
                        }
                    }
                    if (updated.lastPingWaveTriggeredAtSec > lastHostPingWaveTriggeredAtSec && !updated.isGrandHuntFinalLive) {
                        val waveSec = updated.lastPingWaveTriggeredAtSec
                        lastHostPingWaveTriggeredAtSec = waveSec
                        viewModelScope.launch(Dispatchers.IO) {
                            supabaseService.refreshRunnerPingsOnServer(remoteMatchId, waveSec)
                            realtimeSocket?.sendBroadcast(
                                "ping_wave",
                                JSONObject().apply { put("elapsed_sec", waveSec) }
                            )
                        }
                    }
                }

                val hapticsOn = preferences.value.hapticsEnabled
                val newPingSec = updated.pings.firstOrNull { !it.isOutOfZoneAlert }?.emittedAtSecond
                if ((newPingSec != null && newPingSec != prevPingSec) || updated.lastPingWaveTriggeredAtSec > prevPingWaveSec) {
                    hapticManager.pulsePing(hapticsOn)
                }
                if (updated.humanCapturesCount > prevCaptures) {
                    hapticManager.pulseSuccess(hapticsOn)
                }

                val latestState = _liveMatch.value ?: updated
                if (latestState.phase == MatchPhase.FINISHED) {
                    MatchLocationForegroundService.stop(getApplication())
                    persistFinishedMatch(latestState)
                    break
                }
            }
        }
    }

    private fun computeActiveSyncIntervalMs(state: LiveMatchState): Long {
        if (state.config.gameMode == GameMode.GRAND_HUNT && state.phase == MatchPhase.HUNTING) {
            val tierMs = state.grandHuntState?.ecoBatteryTier?.remoteSyncIntervalMs ?: GrandHuntEcoTier.CRUISE.remoteSyncIntervalMs
            return if (isRealtimeConnected.get()) tierMs else tierMs.coerceAtMost(6_000L)
        }
        val human = state.humanAgent
        val baseMs = when {
            state.phase == MatchPhase.PREPARATION -> 4_000L
            human == null || human.captured || human.extracted -> 5_000L
            human.role == PlayerRole.HUNTER -> 3_000L
            else -> {
                val activeFellowRunners = state.agents.count {
                    !it.isHuman && it.role == PlayerRole.RUNNER && !it.captured && !it.extracted
                }
                if (activeFellowRunners > 0) 3_500L else 6_000L
            }
        }
        return if (isRealtimeConnected.get()) baseMs else baseMs.coerceAtMost(3_500L)
    }

    private fun startActiveMatchRemoteSync(matchId: String) {
        remoteMatchSyncJob?.cancel()
        remoteMatchSyncJob = viewModelScope.launch(Dispatchers.IO) {
            syncActiveRemotePlayersOnce(matchId, force = true)
            while (isActive) {
                val state = _liveMatch.value ?: break
                if (state.phase == MatchPhase.FINISHED) break
                delay(computeActiveSyncIntervalMs(state))
                syncActiveRemotePlayersOnce(matchId, force = false)
            }
        }
    }

    private suspend fun syncActiveRemotePlayersOnce(matchId: String, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastActiveSyncCompletedMs < 900L) return
        if (!activeSyncInFlight.compareAndSet(false, true)) return
        try {
            val tick = supabaseService.fetchActiveMatchTick(
                matchId = matchId,
                viewerPlayerId = myPlayerId,
                viewerCallsign = preferences.value.callsign
            ).getOrNull() ?: return

            val remoteSyncList = tick.players.map { rp ->
                val resolvedAvatar = rp.avatarData ?: cachedAvatarsByPlayerId[rp.playerId]
                RemoteAgentSync(
                    id = rp.playerId,
                    callsign = rp.callsign,
                    role = rp.role,
                    position = GeoPoint(rp.lat, rp.lon),
                    bearingDeg = rp.bearingDeg,
                    captured = rp.captured,
                    outOfZone = rp.outOfZone,
                    lastPingPosition = if (rp.lastPingLat != null && rp.lastPingLon != null) {
                        GeoPoint(rp.lastPingLat, rp.lastPingLon)
                    } else {
                        null
                    },
                    lastPingAtSec = rp.lastPingAtSec,
                    secretCode = rp.secretCode,
                    avatarData = resolvedAvatar,
                    extracted = rp.extracted
                )
            }
            val parsedOutcome = tick.outcome?.let { name -> MatchOutcome.entries.firstOrNull { it.name == name } }

            withContext(Dispatchers.Main) {
                var prevPingSec: Int? = null
                var shouldApplyLobbySnap = false
                var mergedResult: LiveMatchState? = null

                _liveMatch.update { current ->
                    if (current == null) return@update null
                    prevPingSec = current.pings.firstOrNull { !it.isOutOfZoneAlert }?.emittedAtSecond
                    var merged = engine.mergeRemotePlayers(
                        state = current,
                        localPlayerId = myPlayerId,
                        remotePlayers = remoteSyncList,
                        serverLastCapturedPlayerId = tick.lastCapturedPlayerId
                    )
                    if (tick.serverElapsedSec > 0 || tick.status == "FINISHED" || tick.status == "ABORTED" || tick.status == "HUNTING") {
                        merged = engine.syncClockWithServer(
                            state = merged,
                            serverStatus = tick.status,
                            serverOutcome = parsedOutcome,
                            serverElapsedSeconds = tick.serverElapsedSec,
                            localPlayerId = myPlayerId,
                            serverLastCapturedPlayerId = tick.lastCapturedPlayerId
                        )
                    }
                    if (tick.status == "LOBBY" && current.phase == MatchPhase.FINISHED) {
                        shouldApplyLobbySnap = true
                    }
                    mergedResult = merged
                    merged
                }

                if (shouldApplyLobbySnap && tick.fullLobbySnapshot != null) {
                    applyRemoteLobbySnapshot(tick.fullLobbySnapshot)
                }
                val merged = mergedResult ?: return@withContext
                handleOutOfZoneAlertTransition(merged)
                val newPingSec = merged.pings.firstOrNull { !it.isOutOfZoneAlert }?.emittedAtSecond
                if (newPingSec != null && newPingSec != prevPingSec) {
                    hapticManager.pulsePing(preferences.value.hapticsEnabled)
                }
                if (merged.phase == MatchPhase.FINISHED) {
                    MatchLocationForegroundService.stop(getApplication())
                    persistFinishedMatch(merged)
                }
            }
        } finally {
            lastActiveSyncCompletedMs = System.currentTimeMillis()
            activeSyncInFlight.set(false)
        }
    }

    fun submitCaptureCode(code: String, onResult: (String?) -> Unit) {
        val current = _liveMatch.value
        if (current == null) {
            onResult("Aucune partie en cours.")
            return
        }
        if (current.phase == MatchPhase.PREPARATION) {
            onResult("Attendez la fin du temps d'avance pour attraper un fuyard.")
            return
        }
        if (current.phase == MatchPhase.FINISHED) {
            onResult("La partie est déjà terminée.")
            return
        }
        val cleanCode = code.filter { it.isDigit() }
        if (cleanCode.length != 4) {
            onResult("Entrez un code secret à 4 chiffres.")
            return
        }
        val remoteMatchId = activeRemoteMatchId
        if (remoteMatchId == null || !supabaseService.isConfigured) {
            onResult("Connexion serveur requise.")
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            val res = supabaseService.submitCaptureByCode(remoteMatchId, myPlayerId, cleanCode)
            withContext(Dispatchers.Main) {
                res.onSuccess { captureRes ->
                    if (captureRes.ok) {
                        hapticManager.pulseSuccess(preferences.value.hapticsEnabled)
                        _liveMatch.update { state ->
                            state?.let { engine.recordRemoteCaptureSuccess(it) }
                        }
                        viewModelScope.launch(Dispatchers.IO) {
                            realtimeSocket?.sendBroadcast(
                                "capture",
                                JSONObject().apply {
                                    put("target_callsign", captureRes.targetCallsign ?: "Fuyard")
                                    put("converted_to_hunter", captureRes.convertedToHunter)
                                }
                            )
                            syncActiveRemotePlayersOnce(remoteMatchId, force = true)
                        }
                        onResult(null)
                    } else {
                        onResult(captureRes.error ?: "Code secret incorrect.")
                    }
                }.onFailure { err ->
                    onResult("Erreur serveur : ${err.message ?: "vérification impossible"}")
                }
            }
        }
    }

    fun abortMatch() {
        tickJob?.cancel()
        remoteMatchSyncJob?.cancel()
        var abortedState: LiveMatchState? = null
        _liveMatch.update { current ->
            if (current == null || current.phase == MatchPhase.FINISHED) {
                current
            } else {
                val aborted = current.copy(
                    phase = MatchPhase.FINISHED,
                    outcome = MatchOutcome.ABORTED
                )
                abortedState = aborted
                aborted
            }
        }
        val aborted = abortedState ?: return
        MatchLocationForegroundService.stop(getApplication())
        handleOutOfZoneAlertTransition(null)
        val remoteMatchId = activeRemoteMatchId
        if (remoteMatchId != null && supabaseService.isConfigured) {
            viewModelScope.launch(Dispatchers.IO) {
                if (aborted.config.isHost) {
                    supabaseService.finishMatchOnServer(remoteMatchId, MatchOutcome.ABORTED, actorPlayerId = myPlayerId)
                    realtimeSocket?.sendBroadcast(
                        "match_finished",
                        JSONObject().apply { put("outcome", MatchOutcome.ABORTED.name) }
                    )
                } else {
                    supabaseService.leaveActiveMatch(remoteMatchId, myPlayerId)
                    realtimeSocket?.sendBroadcast("match_changed")
                }
            }
        }
        persistFinishedMatch(aborted)
    }

    private suspend fun abortMatchAwait() {
        tickJob?.cancel()
        remoteMatchSyncJob?.cancel()
        var abortedState: LiveMatchState? = null
        _liveMatch.update { current ->
            if (current == null || current.phase == MatchPhase.FINISHED) {
                current
            } else {
                val aborted = current.copy(
                    phase = MatchPhase.FINISHED,
                    outcome = MatchOutcome.ABORTED
                )
                abortedState = aborted
                aborted
            }
        }
        MatchLocationForegroundService.stop(getApplication())
        handleOutOfZoneAlertTransition(null)
        val aborted = abortedState ?: return
        val remoteMatchId = activeRemoteMatchId
        if (remoteMatchId != null && supabaseService.isConfigured) {
            runCatching {
                if (aborted.config.isHost) {
                    supabaseService.finishMatchOnServer(remoteMatchId, MatchOutcome.ABORTED, actorPlayerId = myPlayerId)
                    realtimeSocket?.sendBroadcast(
                        "match_finished",
                        JSONObject().apply { put("outcome", MatchOutcome.ABORTED.name) }
                    )
                } else {
                    supabaseService.leaveActiveMatch(remoteMatchId, myPlayerId)
                    realtimeSocket?.sendBroadcast("match_changed")
                }
            }
        }
        persistFinishedMatch(aborted)
    }

    fun returnToSalonFromMatch() {
        tickJob?.cancel()
        remoteMatchSyncJob?.cancel()
        MatchLocationForegroundService.stop(getApplication())
        val finishedState = _liveMatch.value
        _liveMatch.value = null
        if (isAppInForeground && _hasLocationPermission.value && _isSystemGpsEnabled.value) {
            startGpsUpdates(highAccuracy = false)
        }
        handleOutOfZoneAlertTransition(null)
        val remoteMatchId = activeRemoteMatchId ?: return
        val sessionCode = finishedState?.config?.sessionCode ?: _lobbyConfig.value.sessionCode
        val isHost = finishedState?.config?.isHost ?: _lobbyConfig.value.isHost

        _lobbyConfig.update { cfg ->
            val resetPlayers = cfg.lobbyPlayers.map { lp ->
                lp.copy(isReady = lp.isHost)
            }
            syncCounts(cfg.copy(lobbyPlayers = resetPlayers))
        }

        if (supabaseService.isConfigured) {
            viewModelScope.launch(Dispatchers.IO) {
                if (isHost) {
                    supabaseService.reopenMatchLobby(remoteMatchId, actorPlayerId = myPlayerId)
                } else if (myPlayerId.isNotBlank()) {
                    if (finishedState?.outcome == MatchOutcome.ABORTED) {
                        val prefs = preferences.value
                        supabaseService.joinMatchBySessionCode(
                            sessionCode = sessionCode,
                            playerId = myPlayerId,
                            callsign = prefs.callsign,
                            avatarData = prefs.avatarData
                        )
                    } else {
                        supabaseService.updatePlayerReady(remoteMatchId, myPlayerId, false)
                    }
                }
                withContext(Dispatchers.Main) {
                    startRealtimeAndLobbyWatcher(remoteMatchId, sessionCode)
                }
                delay(150L)
                realtimeSocket?.sendBroadcast("lobby_updated")
            }
        }
    }

    fun exitMatchToHome() {
        tickJob?.cancel()
        remoteMatchSyncJob?.cancel()
        MatchLocationForegroundService.stop(getApplication())
        _liveMatch.value = null
        if (isAppInForeground && _hasLocationPermission.value && _isSystemGpsEnabled.value) {
            startGpsUpdates(highAccuracy = false)
        }
        handleOutOfZoneAlertTransition(null)
        leaveSalon()
    }

    private fun handleOutOfZoneAlertTransition(state: LiveMatchState?) {
        val human = state?.humanAgent
        val isNowOutOfZone = state != null &&
            state.phase != MatchPhase.FINISHED &&
            human != null &&
            human.role == PlayerRole.RUNNER &&
            !human.captured &&
            !human.extracted &&
            human.outOfZone

        val now = System.currentTimeMillis()
        if (isNowOutOfZone) {
            if (!wasLocalRunnerOutOfZone) {
                wasLocalRunnerOutOfZone = true
                lastOutOfZoneVibrationMs = now
                hapticManager.pulseOutOfZoneAlert(preferences.value.hapticsEnabled)
                alertNotifier.showOutOfZoneRunnerAlert()
            } else if (now - lastOutOfZoneVibrationMs >= 15_000L) {
                lastOutOfZoneVibrationMs = now
                hapticManager.pulseDanger(preferences.value.hapticsEnabled)
            }
        } else if (wasLocalRunnerOutOfZone) {
            wasLocalRunnerOutOfZone = false
            lastOutOfZoneVibrationMs = 0L
            alertNotifier.clearOutOfZoneAlert()
        }
    }

    private fun persistFinishedMatch(state: LiveMatchState) {
        if (!matchSavedForCurrentSession.compareAndSet(false, true)) return

        val humanRole = state.humanAgent?.role ?: state.config.playerRole
        val won = state.didHumanWin
        val finalScore = state.scoreBreakdown.total
        val entry = MatchHistoryEntity(
            arenaName = state.config.arenaName,
            playerRole = humanRole.labelFr,
            outcome = state.outcome?.labelFr ?: MatchOutcome.ABORTED.labelFr,
            playerWon = won,
            durationElapsedSeconds = state.elapsedSeconds,
            distanceMeters = state.humanDistanceMeters,
            capturesCount = state.humanCapturesCount,
            evasionsCount = state.humanEvasionsCount,
            scoreEarned = finalScore,
            pingIntervalSeconds = state.config.pingIntervalSeconds,
            zoneRadiusMeters = state.config.initialRadiusMeters
        )
        val remoteMatchId = activeRemoteMatchId
        MatchLocationForegroundService.stop(getApplication())
        val isAborted = state.outcome == MatchOutcome.ABORTED
        viewModelScope.launch(Dispatchers.IO) {
            if (myPlayerId.isBlank()) myPlayerId = repository.getOrCreatePlayerId()
            if (!isAborted) {
                repository.recordMatch(myPlayerId, entry, state.config.playerCallsign)
            }
            if (supabaseService.isConfigured && !isAborted) {
                if (remoteMatchId != null && state.config.isHost && state.outcome != null) {
                    supabaseService.finishMatchOnServer(remoteMatchId, state.outcome, actorPlayerId = myPlayerId)
                }
                supabaseService.recordMatchResult(
                    playerId = myPlayerId,
                    callsign = state.config.playerCallsign,
                    entry = entry,
                    matchId = remoteMatchId
                ).onSuccess {
                    syncPlayerAndStatsWithServer(
                        callsign = state.config.playerCallsign,
                        avatarData = preferences.value.avatarData,
                        isDefaultCallsign = false
                    )
                }
            }
        }
    }

    fun savePlayZone(zone: SavedPlayZone) {
        viewModelScope.launch(Dispatchers.IO) { repository.savePlayZone(zone) }
    }

    fun deletePlayZone(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { repository.deletePlayZone(id) }
    }

    fun updateCallsign(callsign: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (myPlayerId.isBlank()) myPlayerId = repository.getOrCreatePlayerId()
            val clean = callsign.trim().take(20).ifBlank { repository.getOrCreateCallsign() }
            repository.updateCallsign(myPlayerId, clean, customized = true)
            _lobbyConfig.update { current ->
                current.copy(
                    playerCallsign = clean,
                    hostCallsign = if (current.isHost) clean else current.hostCallsign,
                    lobbyPlayers = current.lobbyPlayers.map { lp ->
                        if (lp.isHuman && lp.id == "human") lp.copy(callsign = clean) else lp
                    }
                )
            }
            if (supabaseService.isConfigured) {
                currentAuthSession?.accessToken?.let { token ->
                    authService.updateUserCallsignMetadata(token, clean)
                }
                supabaseService.upsertPlayerProfile(myPlayerId, clean, avatarData = preferences.value.avatarData).onSuccess {
                    syncPlayerAndStatsWithServer(clean, preferences.value.avatarData, isDefaultCallsign = false)
                }
            }
        }
    }

    fun updateProfilePhotoFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val encoded = AvatarCodec.encodeUriToBase64(getApplication(), uri) ?: return@launch
            saveAvatarData(encoded)
        }
    }

    fun resetProfilePhotoToDefault() {
        viewModelScope.launch(Dispatchers.IO) {
            saveAvatarData(null)
        }
    }

    private suspend fun saveAvatarData(avatarData: String?) {
        if (myPlayerId.isBlank()) myPlayerId = repository.getOrCreatePlayerId()
        repository.updateAvatarData(avatarData)
        val callsign = preferences.value.callsign
        _lobbyConfig.update { current ->
            current.copy(
                lobbyPlayers = current.lobbyPlayers.map { lp ->
                    if (lp.id == "human") lp.copy(avatarData = avatarData) else lp
                }
            )
        }
        if (supabaseService.isConfigured) {
            supabaseService.upsertPlayerProfile(myPlayerId, callsign, avatarData = avatarData)
        }
    }

    fun updateHaptics(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { repository.updateHaptics(enabled) }
    }

    fun updateOsmTiles(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { repository.updateOsmTiles(enabled) }
    }

    fun updateOledThemeMode(mode: OledThemeMode) {
        viewModelScope.launch(Dispatchers.IO) { repository.updateOledThemeMode(mode) }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) { repository.clearHistory() }
    }

    private fun closeRealtimeAndLobbySync() {
        hostLobbyDebounceJob?.cancel()
        lobbySyncJob?.cancel()
        remoteMatchSyncJob?.cancel()
        realtimeEventJob?.cancel()
        realtimeSocket?.close()
        realtimeSocket = null
        activeRemoteMatchId = null
        isRealtimeConnected.set(false)
        activeSyncInFlight.set(false)
        lobbySyncInFlight.set(false)
        lastActiveSyncCompletedMs = 0L
        lastGpsPushEpochMs = 0L
        lastPushedPoint = null
        lastPushedOutOfZone = false
        cachedAvatarsByPlayerId.clear()
        avatarFetchedPlayerIds.clear()
        _lobbySyncMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        tickJob?.cancel()
        gpsJob?.cancel()
        adminSearchJob?.cancel()
        MatchLocationForegroundService.stop(getApplication())
        handleOutOfZoneAlertTransition(null)
        if (_liveMatch.value == null && activeRemoteMatchId != null) {
            leaveSalon(fromOnCleared = true)
        } else {
            closeRealtimeAndLobbySync()
        }
    }
}
