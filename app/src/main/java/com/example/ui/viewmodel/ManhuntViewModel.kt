package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.local.ArenaEntity
import com.example.data.local.LeaderboardEntryEntity
import com.example.data.local.ManhuntDatabase
import com.example.data.local.ManhuntRepository
import com.example.data.local.MatchHistoryEntity
import com.example.data.local.PlayerPreferences
import com.example.data.local.PreferencesRepository
import com.example.data.remote.AppUpdateStatus
import com.example.data.remote.RealtimeMatchEvent
import com.example.data.remote.RemoteMatchSnapshot
import com.example.data.remote.ServerSyncState
import com.example.data.remote.SupabaseCodec
import com.example.data.remote.SupabaseRealtimeSocket
import com.example.data.remote.SupabaseService
import com.example.domain.GeoPoint
import com.example.domain.GeoUtils
import com.example.domain.LiveMatchState
import com.example.domain.LobbyPlayer
import com.example.domain.ManhuntEngine
import com.example.domain.MatchConfig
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
import com.example.hardware.OsmTileManager
import com.example.ui.components.AvatarCodec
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
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

class ManhuntViewModel(application: Application) : AndroidViewModel(application) {

    private val database = ManhuntDatabase.getInstance(application)
    private val prefsRepo = PreferencesRepository(application)
    private val repository = ManhuntRepository(database.manhuntDao(), prefsRepo)
    private val supabaseService = SupabaseService()

    private val locationTracker = LocationTracker(application)
    private val compassTracker = CompassTracker(application)
    private val hapticManager = HapticManager(application)
    private val alertNotifier = MatchAlertNotifier(application)
    val tileManager = OsmTileManager()

    private val engine = ManhuntEngine()
    private var tickJob: Job? = null
    private var gpsJob: Job? = null
    private var lobbySyncJob: Job? = null
    private var hostLobbyDebounceJob: Job? = null
    private var remoteMatchSyncJob: Job? = null
    private var realtimeEventJob: Job? = null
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
    private val matchSavedForCurrentSession = AtomicBoolean(false)
    @Volatile
    private var wasLocalRunnerOutOfZone = false
    @Volatile
    private var lastOutOfZoneVibrationMs: Long = 0L
    @Volatile
    private var isAppInForeground = true
    @Volatile
    private var isGpsHighAccuracyActive = false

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

    private val _serverSyncState = MutableStateFlow(
        if (supabaseService.isConfigured) ServerSyncState.CONNECTING else ServerSyncState.NOT_CONFIGURED
    )
    val serverSyncState: StateFlow<ServerSyncState> = _serverSyncState.asStateFlow()

    private val _lobbySyncMessage = MutableStateFlow<String?>(null)
    val lobbySyncMessage: StateFlow<String?> = _lobbySyncMessage.asStateFlow()

    private val _appUpdateStatus = MutableStateFlow<AppUpdateStatus>(AppUpdateStatus.UpToDate)
    val appUpdateStatus: StateFlow<AppUpdateStatus> = _appUpdateStatus.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _updateBannerDismissed = MutableStateFlow(false)
    val updateBannerDismissed: StateFlow<Boolean> = _updateBannerDismissed.asStateFlow()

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

    private val _liveMatch = MutableStateFlow<LiveMatchState?>(null)
    val liveMatch: StateFlow<LiveMatchState?> = _liveMatch.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            myPlayerId = repository.getOrCreatePlayerId()
            val resolvedCallsign = repository.getOrCreateCallsign()
            val isCustomized = repository.isCallsignCustomized()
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
            checkForAppUpdateInternal()
        }
        if (_hasLocationPermission.value && _isSystemGpsEnabled.value) {
            startGpsUpdates()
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

    private suspend fun checkForAppUpdateInternal() {
        if (!supabaseService.isConfigured) return
        _isCheckingUpdate.value = true
        try {
            val release = supabaseService.fetchLatestAppRelease().getOrNull()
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
        }
    }

    private fun startGpsUpdates(highAccuracy: Boolean = _liveMatch.value != null) {
        if (gpsJob?.isActive == true && isGpsHighAccuracyActive == highAccuracy) return
        gpsJob?.cancel()
        isGpsHighAccuracyActive = highAccuracy
        val intervalMs = if (highAccuracy) 1500L else 5000L
        gpsJob = viewModelScope.launch {
            locationTracker.observeLocationUpdates(
                intervalMs = intervalMs,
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
                    human != null
                ) {
                    val elapsedMs = now - lastGpsPushEpochMs
                    val movedMeters = lastPushedPoint?.let { GeoUtils.distanceMeters(it, human.position) } ?: Double.MAX_VALUE
                    val shouldPush = elapsedMs >= 2500L && (movedMeters >= 2.0 || elapsedMs >= 6000L)
                    if (shouldPush) {
                        lastGpsPushEpochMs = now
                        lastPushedPoint = human.position
                        viewModelScope.launch(Dispatchers.IO) {
                            supabaseService.pushHumanPosition(
                                matchId = remoteMatchId,
                                playerId = myPlayerId,
                                position = human.position,
                                bearingDeg = human.bearingDeg,
                                accuracyMeters = reading.accuracyMeters,
                                outOfZone = human.role == PlayerRole.RUNNER && !human.captured && human.outOfZone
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
            val resetRoster = defaultLobbyRoster(
                hostCallsign = prefs.callsign,
                humanRole = current.playerRole,
                hostAvatarData = prefs.avatarData
            )
            syncCounts(
                current.copy(
                    sessionCode = freshCode,
                    isHost = true,
                    hostCallsign = prefs.callsign,
                    playerCallsign = prefs.callsign,
                    center = if (current.boundaryMode == PlayBoundaryMode.NONE && gpsPoint != null) gpsPoint else current.center,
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
        _lobbyConfig.update { it.copy(durationSeconds = minutes * 60) }
        scheduleHostLobbySync()
    }

    fun updateLobbyPingInterval(seconds: Int) {
        _lobbyConfig.update { it.copy(pingIntervalSeconds = seconds) }
        scheduleHostLobbySync()
    }

    fun updateLobbyHeadStart(seconds: Int) {
        _lobbyConfig.update { it.copy(headStartSeconds = seconds.coerceIn(0, 180)) }
        scheduleHostLobbySync()
    }

    fun updateLobbyBoundaryMode(mode: PlayBoundaryMode) {
        _lobbyConfig.update { current ->
            val fallbackCenter = _liveGps.value?.point ?: current.center
            if (current.gameMode == com.example.domain.GameMode.STORM) {
                current.copy(
                    boundaryMode = PlayBoundaryMode.CIRCLE,
                    center = fallbackCenter,
                    shrinkingZoneEnabled = true
                )
            } else {
                current.copy(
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
            val clampedRadius = meters.coerceIn(100.0, 3000.0)
            val maxMin = (clampedRadius - 50.0).coerceAtLeast(50.0)
            current.copy(
                initialRadiusMeters = clampedRadius,
                stormMinRadiusMeters = current.stormMinRadiusMeters.coerceIn(50.0, maxMin)
            )
        }
        scheduleHostLobbySync()
    }

    fun updateLobbyStormShrinkMode(mode: StormShrinkMode) {
        _lobbyConfig.update { it.copy(stormShrinkMode = mode) }
        scheduleHostLobbySync()
    }

    fun updateLobbyStormWaveInterval(seconds: Int) {
        _lobbyConfig.update { it.copy(stormWaveIntervalSeconds = seconds.coerceIn(30, 300)) }
        scheduleHostLobbySync()
    }

    fun updateLobbyStormShrinkPercent(percent: Int) {
        _lobbyConfig.update { it.copy(stormShrinkPercentPerWave = percent.coerceIn(5, 30)) }
        scheduleHostLobbySync()
    }

    fun updateLobbyStormMinRadius(meters: Double) {
        _lobbyConfig.update { current ->
            val maxMin = (current.initialRadiusMeters - 50.0).coerceAtLeast(50.0)
            current.copy(stormMinRadiusMeters = meters.coerceIn(50.0, maxMin))
        }
        scheduleHostLobbySync()
    }

    fun addLobbyPolygonVertex(point: GeoPoint) {
        _lobbyConfig.update { current ->
            if (current.gameMode == com.example.domain.GameMode.STORM) return@update current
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
            if (current.gameMode == com.example.domain.GameMode.STORM) {
                current.copy(
                    arenaName = zone.name,
                    boundaryMode = PlayBoundaryMode.CIRCLE,
                    center = zone.center,
                    initialRadiusMeters = zone.radiusMeters,
                    shrinkingZoneEnabled = true
                )
            } else {
                current.copy(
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

    fun updateLobbyGameMode(mode: com.example.domain.GameMode) {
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
        updateLobbyGameMode(
            if (enabled) com.example.domain.GameMode.STORM else com.example.domain.GameMode.CLASSIC
        )
    }

    fun updateLobbyCapturedBecomesHunter(enabled: Boolean) {
        updateLobbyGameMode(
            if (enabled) com.example.domain.GameMode.ZOMBIE else com.example.domain.GameMode.CLASSIC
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
        val decodedConfig = MatchQrCodec.decode(cleaned, prefs.callsign)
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
                mergeRemoteHumansIntoHostLobby(snapshot)
                _lobbySyncMessage.value = "En ligne · En attente des joueurs (${snapshot.config.lobbyPlayers.size})"
                if (realtimeSocket == null) {
                    startRealtimeAndLobbyWatcher(snapshot.matchId, snapshot.sessionCode)
                } else {
                    realtimeSocket?.sendBroadcast("lobby_updated")
                }
            }.onFailure { err ->
                _serverSyncState.value = ServerSyncState.OFFLINE
                _lobbySyncMessage.value = "Erreur serveur : ${err.message ?: "vérifiez votre connexion"}"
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
                        avatarData = rp.avatarData ?: lp.avatarData,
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
            }
            syncCounts(current.copy(lobbyPlayers = updatedExisting + newHumanGuests))
        }
    }

    private fun applyRemoteLobbySnapshot(snapshot: RemoteMatchSnapshot) {
        activeRemoteMatchId = snapshot.matchId
        _lobbyConfig.value = syncCounts(snapshot.config)
    }

    private fun startRealtimeAndLobbyWatcher(matchId: String, sessionCode: String) {
        activeRemoteMatchId = matchId
        realtimeEventJob?.cancel()
        realtimeSocket?.close()

        val socket = supabaseService.openRealtimeSession(viewModelScope, sessionCode, matchId)
        realtimeSocket = socket

        realtimeEventJob = viewModelScope.launch(Dispatchers.IO) {
            var hasConnectedBefore = false
            socket.events.collect { event ->
                when (event) {
                    is RealtimeMatchEvent.Connected -> {
                        if (hasConnectedBefore) {
                            if (_liveMatch.value == null) {
                                refreshLobbyFromServer(matchId)
                            } else {
                                syncActiveRemotePlayersOnce(matchId)
                            }
                        }
                        hasConnectedBefore = true
                    }
                    is RealtimeMatchEvent.MatchStarted -> {
                        if (_liveMatch.value == null) {
                            var snap = supabaseService.fetchMatchSnapshot(
                                matchId,
                                myPlayerId,
                                preferences.value.callsign
                            ).getOrNull()
                            if (snap != null && snap.status == "LOBBY") {
                                delay(350L)
                                snap = supabaseService.fetchMatchSnapshot(
                                    matchId,
                                    myPlayerId,
                                    preferences.value.callsign
                                ).getOrNull() ?: snap
                            }
                            if (snap != null) {
                                withContext(Dispatchers.Main) { launchMatchFromSnapshot(snap) }
                            }
                        }
                    }
                    is RealtimeMatchEvent.MatchChanged -> {
                        if (_liveMatch.value == null) {
                            refreshLobbyFromServer(matchId)
                        } else {
                            syncActiveRemotePlayersOnce(matchId)
                        }
                    }
                    is RealtimeMatchEvent.PingWaveEmitted,
                    is RealtimeMatchEvent.RunnerCaptured,
                    is RealtimeMatchEvent.MatchFinished -> {
                        syncActiveRemotePlayersOnce(matchId)
                    }
                    is RealtimeMatchEvent.Disconnected -> Unit
                }
            }
        }

        lobbySyncJob?.cancel()
        lobbySyncJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive && _liveMatch.value == null) {
                delay(2500L)
                refreshLobbyFromServer(matchId)
            }
        }
    }

    private suspend fun refreshLobbyFromServer(matchId: String) {
        val wasHost = _lobbyConfig.value.isHost
        val snap = supabaseService.fetchMatchSnapshot(
            matchId = matchId,
            viewerPlayerId = myPlayerId,
            viewerCallsign = preferences.value.callsign
        ).getOrNull() ?: return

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

        val matchConfig = baseConfig.copy(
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
        startGpsUpdates(highAccuracy = true)
        handleOutOfZoneAlertTransition(initial)

        val isRemoteGuest = !matchConfig.isHost || initiatedByRemoteStart

        if (matchConfig.isHost && !initiatedByRemoteStart) {
            viewModelScope.launch(Dispatchers.IO) {
                var startResult = supabaseService.startMatchOnServer(
                    matchId = remoteMatchId,
                    hostPlayerId = myPlayerId,
                    config = matchConfig,
                    hasHeadStart = initial.phase == MatchPhase.PREPARATION,
                    agents = initial.agents
                )
                if (startResult.isFailure) {
                    delay(400L)
                    startResult = supabaseService.startMatchOnServer(
                        matchId = remoteMatchId,
                        hostPlayerId = myPlayerId,
                        config = matchConfig,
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
                var prevCaptures = 0
                var tickedState: LiveMatchState? = null

                _liveMatch.update { current ->
                    if (current == null || current.phase == MatchPhase.FINISHED) {
                        current
                    } else {
                        prevPhase = current.phase
                        prevPingSec = current.pings.firstOrNull { !it.isOutOfZoneAlert }?.emittedAtSecond
                        prevCaptures = current.humanCapturesCount
                        val next = engine.tick(current, remoteGuestMode = isRemoteGuest)
                        tickedState = next
                        next
                    }
                }
                val updated = tickedState ?: break
                handleOutOfZoneAlertTransition(updated)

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
                    val emittedSec = updated.pings.firstOrNull { !it.isOutOfZoneAlert }?.emittedAtSecond
                    if (emittedSec != null && emittedSec != prevPingSec) {
                        viewModelScope.launch(Dispatchers.IO) {
                            supabaseService.refreshRunnerPingsOnServer(remoteMatchId, updated.elapsedSeconds)
                            realtimeSocket?.sendBroadcast(
                                "ping_wave",
                                JSONObject().apply { put("elapsed_sec", updated.elapsedSeconds) }
                            )
                        }
                    }
                }

                val hapticsOn = preferences.value.hapticsEnabled
                val newPingSec = updated.pings.firstOrNull { !it.isOutOfZoneAlert }?.emittedAtSecond
                if (newPingSec != null && newPingSec != prevPingSec) {
                    hapticManager.pulsePing(hapticsOn)
                }
                if (updated.humanCapturesCount > prevCaptures) {
                    hapticManager.pulseSuccess(hapticsOn)
                }

                if (updated.phase == MatchPhase.FINISHED) {
                    persistFinishedMatch(updated)
                    break
                }
            }
        }
    }

    private fun startActiveMatchRemoteSync(matchId: String) {
        remoteMatchSyncJob?.cancel()
        remoteMatchSyncJob = viewModelScope.launch(Dispatchers.IO) {
            syncActiveRemotePlayersOnce(matchId)
            while (isActive) {
                val state = _liveMatch.value ?: break
                if (state.phase == MatchPhase.FINISHED) break
                delay(2500L)
                syncActiveRemotePlayersOnce(matchId)
            }
        }
    }

    private suspend fun syncActiveRemotePlayersOnce(matchId: String) {
        val snap = supabaseService.fetchMatchSnapshot(
            matchId = matchId,
            viewerPlayerId = myPlayerId,
            viewerCallsign = preferences.value.callsign
        ).getOrNull() ?: return

        val remoteSyncList = snap.players.map { rp ->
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
                avatarData = rp.avatarData
            )
        }
        val parsedOutcome = snap.outcome?.let { name -> MatchOutcome.entries.firstOrNull { it.name == name } }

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
                    serverLastCapturedPlayerId = snap.lastCapturedPlayerId
                )
                if (snap.serverElapsedSec > 0 || snap.status == "FINISHED" || snap.status == "ABORTED" || snap.status == "HUNTING") {
                    merged = engine.syncClockWithServer(
                        state = merged,
                        serverStatus = snap.status,
                        serverOutcome = parsedOutcome,
                        serverElapsedSeconds = snap.serverElapsedSec,
                        localPlayerId = myPlayerId,
                        serverLastCapturedPlayerId = snap.lastCapturedPlayerId
                    )
                }
                if (snap.status == "LOBBY" && current.phase == MatchPhase.FINISHED) {
                    shouldApplyLobbySnap = true
                }
                mergedResult = merged
                merged
            }

            if (shouldApplyLobbySnap) {
                applyRemoteLobbySnapshot(snap)
            }
            val merged = mergedResult ?: return@withContext
            handleOutOfZoneAlertTransition(merged)
            val newPingSec = merged.pings.firstOrNull { !it.isOutOfZoneAlert }?.emittedAtSecond
            if (newPingSec != null && newPingSec != prevPingSec) {
                hapticManager.pulsePing(preferences.value.hapticsEnabled)
            }
            if (merged.phase == MatchPhase.FINISHED) {
                persistFinishedMatch(merged)
            }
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
                            syncActiveRemotePlayersOnce(remoteMatchId)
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

    fun returnToSalonFromMatch() {
        tickJob?.cancel()
        remoteMatchSyncJob?.cancel()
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
        viewModelScope.launch(Dispatchers.IO) {
            if (myPlayerId.isBlank()) myPlayerId = repository.getOrCreatePlayerId()
            repository.recordMatch(myPlayerId, entry, state.config.playerCallsign)
            if (supabaseService.isConfigured) {
                if (remoteMatchId != null && state.config.isHost && state.outcome != null) {
                    supabaseService.finishMatchOnServer(remoteMatchId, state.outcome, actorPlayerId = myPlayerId)
                }
                supabaseService.recordMatchResult(
                    playerId = myPlayerId,
                    callsign = state.config.playerCallsign,
                    entry = entry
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
        _lobbySyncMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        tickJob?.cancel()
        gpsJob?.cancel()
        handleOutOfZoneAlertTransition(null)
        if (_liveMatch.value == null && activeRemoteMatchId != null) {
            leaveSalon(fromOnCleared = true)
        } else {
            closeRealtimeAndLobbySync()
        }
    }
}
