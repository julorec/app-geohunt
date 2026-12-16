package com.example.data.remote

import com.example.domain.MatchConfig
import com.example.domain.PlayerRole

enum class ServerSyncState(val labelFr: String) {
    NOT_CONFIGURED("Serveur Supabase non configuré"),
    CONNECTING("Connexion au serveur..."),
    CONNECTED("Serveur Supabase connecté"),
    OFFLINE("Hors ligne · Connexion requise")
}

data class RemotePlayerProfile(
    val id: String,
    val callsign: String,
    val avatarData: String?,
    val favoriteRole: String,
    val totalPoints: Int,
    val wins: Int,
    val matchesPlayed: Int,
    val captures: Int,
    val evasions: Int
)

data class RemoteMatchPlayer(
    val playerId: String,
    val callsign: String,
    val avatarData: String? = null,
    val role: PlayerRole,
    val isHuman: Boolean,
    val isHost: Boolean,
    val isReady: Boolean = false,
    val secretCode: String,
    val captured: Boolean,
    val extracted: Boolean = false,
    val outOfZone: Boolean,
    val lat: Double,
    val lon: Double,
    val bearingDeg: Double,
    val accuracyMeters: Float,
    val lastPingLat: Double?,
    val lastPingLon: Double?,
    val lastPingAtSec: Int?
)

data class RemoteMatchSnapshot(
    val matchId: String,
    val sessionCode: String,
    val status: String,
    val outcome: String?,
    val serverElapsedSec: Int = 0,
    val lastCapturedPlayerId: String? = null,
    val isGrandHuntFinalLive: Boolean = false,
    val config: MatchConfig,
    val players: List<RemoteMatchPlayer>
)

data class RemoteActiveMatchTick(
    val matchId: String,
    val status: String,
    val outcome: String?,
    val serverElapsedSec: Int = 0,
    val lastCapturedPlayerId: String? = null,
    val isGrandHuntFinalLive: Boolean = false,
    val players: List<RemoteMatchPlayer>,
    val fullLobbySnapshot: RemoteMatchSnapshot? = null
)

data class RemoteCaptureResult(
    val ok: Boolean,
    val error: String?,
    val targetPlayerId: String?,
    val targetCallsign: String?,
    val convertedToHunter: Boolean,
    val matchFinished: Boolean
)

data class RemoteLeaveLobbyResult(
    val left: Boolean,
    val transferred: Boolean,
    val newHostId: String?,
    val newHostCallsign: String?,
    val aborted: Boolean,
    val closed: Boolean = false
)

sealed class RealtimeMatchEvent {
    data class Connected(val sessionCode: String) : RealtimeMatchEvent()
    data class MatchChanged(val source: String) : RealtimeMatchEvent()
    data object MatchStarted : RealtimeMatchEvent()
    data class PingWaveEmitted(val elapsedSec: Int) : RealtimeMatchEvent()
    data class RunnerCaptured(val targetCallsign: String, val convertedToHunter: Boolean) : RealtimeMatchEvent()
    data class MatchFinished(val outcome: String) : RealtimeMatchEvent()
    data object Disconnected : RealtimeMatchEvent()
}

data class AppReleaseInfo(
    val latestVersionCode: Int,
    val minSupportedVersionCode: Int,
    val latestVersionName: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val updatedAtEpochSec: Long = 0L
)

sealed interface AppUpdateStatus {
    data object UpToDate : AppUpdateStatus
    data class OptionalAvailable(val info: AppReleaseInfo) : AppUpdateStatus
    data class RequiredBlocked(val info: AppReleaseInfo) : AppUpdateStatus
}

data class AdminOverview(
    val totalUsers: Int,
    val confirmedUsers: Int,
    val guestUsers: Int,
    val adminCount: Int,
    val activeMatches: Int,
    val totalMatches: Int,
    val appRelease: AppReleaseInfo?
)

data class AdminUserRecord(
    val id: String,
    val email: String,
    val callsign: String,
    val isAnonymous: Boolean,
    val emailConfirmed: Boolean,
    val isAdmin: Boolean,
    val totalPoints: Int,
    val matchesPlayed: Int,
    val wins: Int,
    val totalCaptures: Int,
    val totalEscapes: Int,
    val createdAtIso: String,
    val lastSignInAtIso: String?
)

data class AdminMatchPlayerSummary(
    val playerId: String,
    val callsign: String,
    val role: String,
    val captured: Boolean,
    val extracted: Boolean,
    val isHost: Boolean
)

data class AdminMatchRecord(
    val id: String,
    val sessionCode: String,
    val arenaName: String,
    val status: String,
    val gameMode: String,
    val hostPlayerId: String,
    val hostCallsign: String,
    val updatedAtIso: String,
    val players: List<AdminMatchPlayerSummary>
)

data class AdminCleanupSummary(
    val matchesRemoved: Int,
    val guestsRemoved: Int
)

