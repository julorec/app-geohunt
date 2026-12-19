package com.example.domain

import java.util.Locale

enum class PlayerRole(val labelFr: String, val taglineFr: String) {
    RUNNER(
        labelFr = "Fuyard",
        taglineFr = "Évitez les chasseurs jusqu'à la fin du chrono."
    ),
    HUNTER(
        labelFr = "Chasseur",
        taglineFr = "Suivez les pings GPS et capturez tous les fuyards."
    )
}

enum class MatchPhase(val labelFr: String) {
    PREPARATION("AVANCE FUYARDS"),
    HUNTING("TRAQUE ACTIVE"),
    FINISHED("PARTIE TERMINÉE")
}

enum class PlayBoundaryMode(val labelFr: String) {
    NONE("Aucune limite"),
    CIRCLE("Rond"),
    POLYGON("Polygone")
}

data class SavedPlayZone(
    val id: Long = 0L,
    val name: String,
    val boundaryMode: PlayBoundaryMode,
    val center: GeoPoint,
    val radiusMeters: Double = 400.0,
    val vertices: List<GeoPoint> = emptyList()
)

data class LobbyPlayer(
    val id: String,
    val callsign: String,
    val role: PlayerRole,
    val isHuman: Boolean = true,
    val isHost: Boolean = false,
    val isReady: Boolean = false,
    val avatarData: String? = null
)

fun defaultLobbyRoster(
    hostCallsign: String,
    humanRole: PlayerRole = PlayerRole.HUNTER,
    hostAvatarData: String? = null
): List<LobbyPlayer> {
    val cleanHost = hostCallsign.ifBlank { "Agent" }
    return listOf(
        LobbyPlayer(
            id = "human",
            callsign = cleanHost,
            role = humanRole,
            isHuman = true,
            isHost = true,
            isReady = true,
            avatarData = hostAvatarData
        )
    )
}

enum class MatchOutcome(val labelFr: String) {
    HUNTERS_WIN("Victoire des Chasseurs"),
    RUNNERS_WIN("Victoire des Fuyards"),
    ABORTED("Traque interrompue")
}

enum class GameMode(
    val labelFr: String,
    val descriptionFr: String,
    val isTemporarilyDisabled: Boolean = false
) {
    CLASSIC(
        labelFr = "Classique",
        descriptionFr = "Un fuyard attrapé est éliminé jusqu'à la fin de la partie."
    ),
    ZOMBIE(
        labelFr = "Zombie",
        descriptionFr = "Chaque fuyard attrapé devient chasseur et traque les survivants."
    ),
    STORM(
        labelFr = "Tempête",
        descriptionFr = "Zone circulaire qui rétrécit au fil du temps (cercle obligatoire et réglable).",
        isTemporarilyDisabled = true
    ),
    EXTRACTION(
        labelFr = "Extraction",
        descriptionFr = "Enchaînez plusieurs zones de même taille (3 pings à survivre par zone) jusqu'à l'extraction finale.",
        isTemporarilyDisabled = true
    ),
    GRAND_HUNT(
        labelFr = "Grande échelle",
        descriptionFr = "Traque longue (1h à 6h) : pings flous et lents accélérant jusqu'à 5 min de position LIVE.",
        isTemporarilyDisabled = true
    );

    val isEnabled: Boolean
        get() = !isTemporarilyDisabled
}

enum class StormShrinkMode(val labelFr: String) {
    CONTINUOUS("Continu"),
    WAVES("Par vagues")
}

object MatchLimits {
    const val MIN_PING_INTERVAL_SECONDS = 10
    const val MAX_PING_INTERVAL_SECONDS = 900 // 15 min
    const val MIN_STORM_WAVE_INTERVAL_SECONDS = 30
    const val MAX_STORM_WAVE_INTERVAL_SECONDS = 900 // 15 min
    const val MIN_HEAD_START_SECONDS = 0
    const val MAX_HEAD_START_SECONDS = 900 // 15 min
    const val MIN_DURATION_MINUTES = 2
    const val MAX_DURATION_MINUTES = 120
    const val MIN_DURATION_SECONDS = MIN_DURATION_MINUTES * 60
    const val MAX_DURATION_SECONDS = MAX_DURATION_MINUTES * 60 // 120 min (2 h)
    const val MIN_GRAND_HUNT_DURATION_MINUTES = 60 // 1 h minimum
    const val MAX_GRAND_HUNT_DURATION_MINUTES = 360 // 6 h maximum
    const val MIN_GRAND_HUNT_DURATION_SECONDS = MIN_GRAND_HUNT_DURATION_MINUTES * 60
    const val MAX_GRAND_HUNT_DURATION_SECONDS = MAX_GRAND_HUNT_DURATION_MINUTES * 60
    const val MIN_ZONE_RADIUS_METERS = 50.0
    const val MAX_ZONE_RADIUS_METERS = 20_000.0 // 20 km
    const val MAX_GRAND_HUNT_ZONE_RADIUS_METERS = 50_000.0 // 50 km
    const val MIN_STORM_MIN_RADIUS_METERS = 50.0
    const val MAX_STORM_MIN_RADIUS_METERS = 10_000.0 // 10 km

    // Extraction limits
    const val MIN_EXTRACTION_PHASES = 2
    const val MAX_EXTRACTION_PHASES = 5
    const val MIN_EXTRACTION_ZONE_RADIUS_METERS = 50.0
    const val MAX_EXTRACTION_ZONE_RADIUS_METERS = 500.0
    const val MIN_EXTRACTION_TRANSITION_SECONDS = 60
    const val MAX_EXTRACTION_TRANSITION_SECONDS = 600
    const val MIN_EXTRACTION_HOLD_SECONDS = 0
    const val MAX_EXTRACTION_HOLD_SECONDS = 120
    const val MIN_EXTRACTION_INTER_ZONE_METERS = 200.0
    const val MAX_EXTRACTION_INTER_ZONE_METERS = 3_000.0

    // Grand Hunt limits
    const val MIN_GRAND_HUNT_BLUR_METERS = 300.0
    const val MAX_GRAND_HUNT_BLUR_METERS = 5_000.0
    const val MIN_GRAND_HUNT_START_PING_SECONDS = 180 // 3 min
    const val MAX_GRAND_HUNT_START_PING_SECONDS = 900 // 15 min
    const val MIN_GRAND_HUNT_END_PING_SECONDS = 30
    const val MAX_GRAND_HUNT_END_PING_SECONDS = 120
    const val DEFAULT_GRAND_HUNT_FINAL_LIVE_SECONDS = 300 // 5 dernières minutes en LIVE

    val PING_INTERVAL_STOPS = listOf(15, 30, 45, 60, 90, 120, 180, 240, 300, 360, 420, 480, 540, 600, 720, 900)
    val STORM_WAVE_INTERVAL_STOPS = listOf(30, 45, 60, 90, 120, 180, 240, 300, 360, 420, 480, 540, 600, 720, 900)
    val HEAD_START_STOPS = listOf(0, 15, 30, 45, 60, 90, 120, 180, 240, 300, 420, 600, 720, 900)
    val DURATION_MINUTES_STOPS = listOf(5, 10, 15, 20, 30, 45, 60, 75, 90, 120)
    val GRAND_HUNT_DURATION_MINUTES_STOPS = listOf(60, 90, 120, 180, 240, 300, 360)
    val ZONE_RADIUS_STOPS_METERS = listOf(
        100.0, 150.0, 200.0, 300.0, 400.0, 500.0, 750.0,
        1_000.0, 1_500.0, 2_000.0, 3_000.0, 4_000.0, 5_000.0,
        7_500.0, 10_000.0, 15_000.0, 20_000.0
    )
    val GRAND_HUNT_ZONE_RADIUS_STOPS_METERS = listOf(
        500.0, 1_000.0, 2_000.0, 3_000.0, 5_000.0, 7_500.0,
        10_000.0, 15_000.0, 20_000.0, 30_000.0, 40_000.0, 50_000.0
    )
    val STORM_MIN_RADIUS_STOPS_METERS = listOf(
        50.0, 75.0, 100.0, 150.0, 200.0, 300.0, 500.0, 750.0,
        1_000.0, 1_500.0, 2_000.0, 3_000.0, 5_000.0, 7_500.0, 10_000.0
    )
    val EXTRACTION_ZONE_RADIUS_STOPS_METERS = listOf(50.0, 75.0, 100.0, 120.0, 150.0, 200.0, 250.0, 300.0, 400.0, 500.0)
    val EXTRACTION_TRANSITION_STOPS_SECONDS = listOf(60, 90, 120, 180, 240, 300, 420, 600)
    val EXTRACTION_HOLD_STOPS_SECONDS = listOf(0, 15, 30, 45, 60, 90, 120)
    val EXTRACTION_INTER_ZONE_DISTANCE_STOPS_METERS = listOf(200.0, 300.0, 400.0, 500.0, 750.0, 1_000.0, 1_500.0, 2_000.0, 3_000.0)
    val GRAND_HUNT_BLUR_STOPS_METERS = listOf(300.0, 500.0, 750.0, 1_000.0, 1_500.0, 2_000.0, 3_000.0, 5_000.0)
    val GRAND_HUNT_START_PING_STOPS_SECONDS = listOf(180, 240, 300, 420, 600, 720, 900)
    val GRAND_HUNT_END_PING_STOPS_SECONDS = listOf(30, 45, 60, 90, 120)

    fun nearestIntStopIndex(stops: List<Int>, value: Int): Int {
        if (stops.isEmpty()) return 0
        var bestIdx = 0
        var bestDiff = kotlin.math.abs(stops[0] - value)
        for (i in 1 until stops.size) {
            val diff = kotlin.math.abs(stops[i] - value)
            if (diff < bestDiff) {
                bestDiff = diff
                bestIdx = i
            }
        }
        return bestIdx
    }

    fun nearestDoubleStopIndex(stops: List<Double>, value: Double): Int {
        if (stops.isEmpty()) return 0
        var bestIdx = 0
        var bestDiff = kotlin.math.abs(stops[0] - value)
        for (i in 1 until stops.size) {
            val diff = kotlin.math.abs(stops[i] - value)
            if (diff < bestDiff) {
                bestDiff = diff
                bestIdx = i
            }
        }
        return bestIdx
    }

    fun formatIntervalShort(seconds: Int): String = when {
        seconds <= 0 -> "0s"
        seconds < 60 -> "${seconds}s"
        seconds >= 3600 && seconds % 3600 == 0 -> "${seconds / 3600} h"
        seconds >= 3600 -> "${seconds / 3600}h ${(seconds % 3600) / 60}m"
        seconds % 60 == 0 -> "${seconds / 60} min"
        else -> "${seconds / 60}m ${seconds % 60}s"
    }
}

data class MatchConfig(
    val arenaId: Long = 0L,
    val arenaName: String = "Secteur libre",
    val sessionCode: String = "433454",
    val center: GeoPoint = GeoPoint(48.8566, 2.3522),
    val isHost: Boolean = true,
    val hostCallsign: String = "Agent",
    val guestAssignedRole: PlayerRole = PlayerRole.RUNNER,
    val playerRole: PlayerRole = PlayerRole.HUNTER,
    val playerCallsign: String = "Agent",
    val lobbyPlayers: List<LobbyPlayer> = defaultLobbyRoster(playerCallsign, playerRole),
    val durationSeconds: Int = 600,
    val headStartSeconds: Int = 20,
    val pingIntervalSeconds: Int = 30,
    val boundaryMode: PlayBoundaryMode = PlayBoundaryMode.NONE,
    val initialRadiusMeters: Double = 500.0,
    val boundaryPolygon: List<GeoPoint> = emptyList(),
    val shrinkingZoneEnabled: Boolean = false,
    val stormShrinkMode: StormShrinkMode = StormShrinkMode.WAVES,
    val stormWaveIntervalSeconds: Int = 120,
    val stormShrinkPercentPerWave: Int = 15,
    val stormMinRadiusMeters: Double = 100.0,
    val capturedBecomesHunter: Boolean = false,
    val explicitGameMode: GameMode? = null,
    val modeSeed: Int = 433454,
    // Extraction mode configuration
    val extractionPhaseCount: Int = 3,
    val extractionZoneRadiusMeters: Double = 120.0,
    val extractionPingsPerPhase: Int = ExtractionSolver.DEFAULT_PINGS_PER_PHASE,
    val extractionTransitionSeconds: Int = 120,
    val extractionHoldSeconds: Int = 30,
    val extractionPenaltyMode: ExtractionPenaltyMode = ExtractionPenaltyMode.ELIMINATE,
    val extractionPlacementMode: ExtractionPlacementMode = ExtractionPlacementMode.RANDOMIZED,
    val extractionInterZoneDistanceMeters: Double = 500.0,
    val extractionZones: List<GeoPoint> = emptyList(),
    val extractionZonesOsmVerified: Boolean = false,
    // Grand Hunt mode configuration
    val grandHuntInitialBlurMeters: Double = 1_000.0,
    val grandHuntStartPingSeconds: Int = 600,
    val grandHuntEndPingSeconds: Int = 45,
    val grandHuntFinalLiveSeconds: Int = MatchLimits.DEFAULT_GRAND_HUNT_FINAL_LIVE_SECONDS,
    val hunterCount: Int = 1,
    val runnerCount: Int = 0
) {
    val effectiveStormMinRadiusMeters: Double
        get() {
            val maxAllowed = (initialRadiusMeters - 25.0).coerceAtLeast(30.0)
            return stormMinRadiusMeters.coerceIn(30.0, maxAllowed)
        }

    val gameMode: GameMode
        get() = when {
            explicitGameMode == GameMode.EXTRACTION -> GameMode.EXTRACTION
            explicitGameMode == GameMode.GRAND_HUNT -> GameMode.GRAND_HUNT
            shrinkingZoneEnabled -> GameMode.STORM
            capturedBecomesHunter -> GameMode.ZOMBIE
            else -> explicitGameMode ?: GameMode.CLASSIC
        }

    fun withGameMode(
        mode: GameMode,
        fallbackCenter: GeoPoint = center
    ): MatchConfig = when (mode) {
        GameMode.CLASSIC -> copy(
            explicitGameMode = GameMode.CLASSIC,
            capturedBecomesHunter = false,
            shrinkingZoneEnabled = false,
            durationSeconds = durationSeconds.coerceIn(MatchLimits.MIN_DURATION_SECONDS, MatchLimits.MAX_DURATION_SECONDS),
            initialRadiusMeters = initialRadiusMeters.coerceIn(MatchLimits.MIN_ZONE_RADIUS_METERS, MatchLimits.MAX_ZONE_RADIUS_METERS)
        )
        GameMode.ZOMBIE -> copy(
            explicitGameMode = GameMode.ZOMBIE,
            capturedBecomesHunter = true,
            shrinkingZoneEnabled = false,
            durationSeconds = durationSeconds.coerceIn(MatchLimits.MIN_DURATION_SECONDS, MatchLimits.MAX_DURATION_SECONDS),
            initialRadiusMeters = initialRadiusMeters.coerceIn(MatchLimits.MIN_ZONE_RADIUS_METERS, MatchLimits.MAX_ZONE_RADIUS_METERS)
        )
        GameMode.STORM -> copy(
            explicitGameMode = GameMode.STORM,
            capturedBecomesHunter = false,
            shrinkingZoneEnabled = true,
            boundaryMode = PlayBoundaryMode.CIRCLE,
            center = fallbackCenter,
            durationSeconds = durationSeconds.coerceIn(MatchLimits.MIN_DURATION_SECONDS, MatchLimits.MAX_DURATION_SECONDS),
            initialRadiusMeters = initialRadiusMeters.coerceIn(100.0, MatchLimits.MAX_ZONE_RADIUS_METERS)
        )
        GameMode.EXTRACTION -> {
            val base = copy(
                explicitGameMode = GameMode.EXTRACTION,
                capturedBecomesHunter = extractionPenaltyMode == ExtractionPenaltyMode.CONVERT_TO_HUNTER,
                shrinkingZoneEnabled = false,
                boundaryMode = PlayBoundaryMode.CIRCLE,
                center = fallbackCenter,
                initialRadiusMeters = extractionZoneRadiusMeters.coerceIn(
                    MatchLimits.MIN_EXTRACTION_ZONE_RADIUS_METERS,
                    MatchLimits.MAX_EXTRACTION_ZONE_RADIUS_METERS
                )
            )
            val minDuration = ExtractionSolver.requiredMinimumDurationSeconds(base)
            base.copy(
                durationSeconds = maxOf(base.durationSeconds, minDuration)
                    .coerceIn(MatchLimits.MIN_DURATION_SECONDS, MatchLimits.MAX_DURATION_SECONDS)
            )
        }
        GameMode.GRAND_HUNT -> copy(
            explicitGameMode = GameMode.GRAND_HUNT,
            capturedBecomesHunter = false,
            shrinkingZoneEnabled = false,
            center = fallbackCenter,
            durationSeconds = durationSeconds
                .coerceAtLeast(MatchLimits.MIN_GRAND_HUNT_DURATION_SECONDS)
                .coerceAtMost(MatchLimits.MAX_GRAND_HUNT_DURATION_SECONDS),
            initialRadiusMeters = if (initialRadiusMeters < 500.0) 2_000.0 else initialRadiusMeters.coerceAtMost(
                MatchLimits.MAX_GRAND_HUNT_ZONE_RADIUS_METERS
            )
        )
    }

    val hasValidTeams: Boolean
        get() = lobbyPlayers.any { it.role == PlayerRole.HUNTER } &&
            lobbyPlayers.any { it.role == PlayerRole.RUNNER }

    val nonHostPlayers: List<LobbyPlayer>
        get() = lobbyPlayers.filter { !it.isHost }

    val allGuestsReady: Boolean
        get() = nonHostPlayers.isNotEmpty() && nonHostPlayers.all { it.isReady }

    val myLobbyPlayer: LobbyPlayer?
        get() = lobbyPlayers.firstOrNull { it.id == "human" || (it.isHuman && it.isHost == isHost) }

    val amIReady: Boolean
        get() = isHost || (myLobbyPlayer?.isReady == true)

    fun isInsidePlayBoundary(
        point: GeoPoint,
        activeCircleRadiusMeters: Double = initialRadiusMeters,
        gpsToleranceMeters: Double = 0.0,
        activeCircleCenter: GeoPoint = center
    ): Boolean {
        val safeTolerance = gpsToleranceMeters.coerceIn(0.0, 50.0)
        return when (boundaryMode) {
            PlayBoundaryMode.NONE -> true
            PlayBoundaryMode.CIRCLE -> {
                GeoUtils.distanceMeters(activeCircleCenter, point) <= activeCircleRadiusMeters + safeTolerance
            }
            PlayBoundaryMode.POLYGON -> {
                if (boundaryPolygon.size < 3) true
                else GeoUtils.isPointInPolygon(point, boundaryPolygon) ||
                    (safeTolerance > 0.0 && GeoUtils.distanceToPolygonBoundaryMeters(point, boundaryPolygon) <= safeTolerance)
            }
        }
    }
}

object MatchQrCodec {
    private const val PREFIX = "MANHUNT3"
    private const val LEGACY_PREFIX = "MANHUNT2"

    fun encode(config: MatchConfig): String {
        val safeArena = config.arenaName.replace("|", " ").take(32)
        val safeHost = config.hostCallsign.replace("|", " ").take(20)
        val polyStr = if (config.boundaryMode == PlayBoundaryMode.POLYGON && config.boundaryPolygon.size >= 3) {
            config.boundaryPolygon.take(12).joinToString(";") {
                String.format(Locale.US, "%.5f,%.5f", it.latitude, it.longitude)
            }
        } else {
            ""
        }
        val assignedForGuest = config.lobbyPlayers
            .firstOrNull { !it.isHost }?.role ?: config.guestAssignedRole
        val hostRole = config.lobbyPlayers.firstOrNull { it.isHost }?.role ?: config.playerRole
        val extZonesStr = if (config.gameMode == GameMode.EXTRACTION && config.extractionZones.isNotEmpty()) {
            config.extractionZones.take(MatchLimits.MAX_EXTRACTION_PHASES).joinToString(";") {
                String.format(Locale.US, "%.5f,%.5f", it.latitude, it.longitude)
            }
        } else {
            ""
        }
        return listOf(
            PREFIX,
            config.sessionCode,
            safeArena,
            String.format(Locale.US, "%.5f", config.center.latitude),
            String.format(Locale.US, "%.5f", config.center.longitude),
            config.boundaryMode.name,
            config.initialRadiusMeters.toInt().toString(),
            config.durationSeconds.toString(),
            config.pingIntervalSeconds.toString(),
            config.headStartSeconds.toString(),
            if (config.shrinkingZoneEnabled) "1" else "0",
            if (config.capturedBecomesHunter) "1" else "0",
            polyStr,
            safeHost,
            assignedForGuest.name,
            hostRole.name,
            config.stormShrinkMode.name,
            config.stormWaveIntervalSeconds.toString(),
            config.stormShrinkPercentPerWave.toString(),
            config.stormMinRadiusMeters.toInt().toString(),
            config.gameMode.name,
            config.modeSeed.toString(),
            config.extractionPhaseCount.toString(),
            config.extractionZoneRadiusMeters.toInt().toString(),
            config.extractionTransitionSeconds.toString(),
            config.extractionHoldSeconds.toString(),
            config.extractionPenaltyMode.name,
            config.extractionPlacementMode.name,
            config.extractionInterZoneDistanceMeters.toInt().toString(),
            extZonesStr,
            config.grandHuntInitialBlurMeters.toInt().toString(),
            config.grandHuntStartPingSeconds.toString(),
            config.grandHuntEndPingSeconds.toString()
        ).joinToString("|")
    }

    private val sessionCodeRegex = Regex("^[A-Z0-9-]{4,12}$")
    private const val MAX_QR_PAYLOAD_LENGTH = 4096
    private const val MAX_POLYGON_VERTICES = 24

    fun decode(raw: String, joinerCallsign: String): MatchConfig? {
        if (raw.length > MAX_QR_PAYLOAD_LENGTH) return null
        val trimmed = raw.trim()
        val parts = trimmed.split("|")
        if (parts.size >= 12 && (parts[0] == PREFIX || parts[0] == LEGACY_PREFIX)) {
            val rawSessionCode = parts[1].trim().uppercase(Locale.US)
            if (!sessionCodeRegex.matches(rawSessionCode)) return null

            val lat = parts[3].toDoubleOrNull()?.takeIf { it.isFinite() && it in -90.0..90.0 } ?: return null
            val lon = parts[4].toDoubleOrNull()?.takeIf { it.isFinite() && it in -180.0..180.0 } ?: return null
            val mode = PlayBoundaryMode.entries.firstOrNull { it.name == parts[5] } ?: PlayBoundaryMode.NONE
            val explicitMode = parts.getOrNull(20)?.let { m -> GameMode.entries.firstOrNull { it.name == m } }
            val maxAllowedRadius = if (explicitMode == GameMode.GRAND_HUNT) {
                MatchLimits.MAX_GRAND_HUNT_ZONE_RADIUS_METERS
            } else {
                MatchLimits.MAX_ZONE_RADIUS_METERS
            }
            val minAllowedDuration = if (explicitMode == GameMode.GRAND_HUNT) {
                MatchLimits.MIN_GRAND_HUNT_DURATION_SECONDS
            } else {
                MatchLimits.MIN_DURATION_SECONDS
            }
            val maxAllowedDuration = if (explicitMode == GameMode.GRAND_HUNT) {
                MatchLimits.MAX_GRAND_HUNT_DURATION_SECONDS
            } else {
                MatchLimits.MAX_DURATION_SECONDS
            }
            val radius = parts[6].toDoubleOrNull()?.takeIf { it.isFinite() }
                ?.coerceIn(MatchLimits.MIN_ZONE_RADIUS_METERS, maxAllowedRadius) ?: 500.0
            val duration = parts[7].toIntOrNull()
                ?.coerceIn(minAllowedDuration, maxAllowedDuration)
                ?: if (explicitMode == GameMode.GRAND_HUNT) 7200 else 600
            val ping = parts[8].toIntOrNull()
                ?.coerceIn(MatchLimits.MIN_PING_INTERVAL_SECONDS, MatchLimits.MAX_PING_INTERVAL_SECONDS) ?: 30
            val headStart = parts[9].toIntOrNull()
                ?.coerceIn(MatchLimits.MIN_HEAD_START_SECONDS, MatchLimits.MAX_HEAD_START_SECONDS) ?: 20
            val shrink = parts[10] == "1"
            val convert = parts[11] == "1"
            val poly = if (parts.size >= 13 && parts[12].isNotBlank()) {
                parts[12].split(";").take(MAX_POLYGON_VERTICES).mapNotNull { pair ->
                    val coords = pair.split(",")
                    val pLat = coords.getOrNull(0)?.toDoubleOrNull()
                    val pLon = coords.getOrNull(1)?.toDoubleOrNull()
                    if (pLat != null && pLon != null &&
                        pLat.isFinite() && pLon.isFinite() &&
                        pLat in -90.0..90.0 && pLon in -180.0..180.0
                    ) {
                        GeoPoint(pLat, pLon)
                    } else {
                        null
                    }
                }
            } else {
                emptyList()
            }
            val hostName = parts.getOrNull(13)?.trim()?.take(24)?.takeIf { it.isNotBlank() } ?: "Hôte"
            val assignedRole = parts.getOrNull(14)?.let { r ->
                PlayerRole.entries.firstOrNull { it.name == r }
            } ?: PlayerRole.RUNNER
            val hostRole = parts.getOrNull(15)?.let { r ->
                PlayerRole.entries.firstOrNull { it.name == r }
            } ?: if (assignedRole == PlayerRole.RUNNER) PlayerRole.HUNTER else PlayerRole.RUNNER
            val stormMode = parts.getOrNull(16)?.let { s ->
                StormShrinkMode.entries.firstOrNull { it.name == s }
            } ?: StormShrinkMode.WAVES
            val stormWaveInterval = parts.getOrNull(17)?.toIntOrNull()
                ?.coerceIn(MatchLimits.MIN_STORM_WAVE_INTERVAL_SECONDS, MatchLimits.MAX_STORM_WAVE_INTERVAL_SECONDS) ?: 120
            val stormShrinkPercent = parts.getOrNull(18)?.toIntOrNull()?.coerceIn(5, 30) ?: 15
            val stormMinRadius = parts.getOrNull(19)?.toDoubleOrNull()
                ?.takeIf { it.isFinite() }
                ?.coerceIn(30.0, (radius - 25.0).coerceAtLeast(30.0)) ?: 100.0

            val modeSeed = parts.getOrNull(21)?.toIntOrNull() ?: rawSessionCode.hashCode()
            val extPhases = parts.getOrNull(22)?.toIntOrNull()
                ?.coerceIn(MatchLimits.MIN_EXTRACTION_PHASES, MatchLimits.MAX_EXTRACTION_PHASES) ?: 3
            val extRadius = parts.getOrNull(23)?.toDoubleOrNull()?.takeIf { it.isFinite() }
                ?.coerceIn(MatchLimits.MIN_EXTRACTION_ZONE_RADIUS_METERS, MatchLimits.MAX_EXTRACTION_ZONE_RADIUS_METERS) ?: 120.0
            val extTransition = parts.getOrNull(24)?.toIntOrNull()
                ?.coerceIn(MatchLimits.MIN_EXTRACTION_TRANSITION_SECONDS, MatchLimits.MAX_EXTRACTION_TRANSITION_SECONDS) ?: 120
            val extHold = parts.getOrNull(25)?.toIntOrNull()
                ?.coerceIn(MatchLimits.MIN_EXTRACTION_HOLD_SECONDS, MatchLimits.MAX_EXTRACTION_HOLD_SECONDS) ?: 30
            val extPenalty = parts.getOrNull(26)?.let { p ->
                ExtractionPenaltyMode.entries.firstOrNull { it.name == p }
            } ?: ExtractionPenaltyMode.ELIMINATE
            val extPlacement = parts.getOrNull(27)?.let { p ->
                ExtractionPlacementMode.entries.firstOrNull { it.name == p }
            } ?: ExtractionPlacementMode.RANDOMIZED
            val extInterDist = parts.getOrNull(28)?.toDoubleOrNull()?.takeIf { it.isFinite() }
                ?.coerceIn(MatchLimits.MIN_EXTRACTION_INTER_ZONE_METERS, MatchLimits.MAX_EXTRACTION_INTER_ZONE_METERS) ?: 500.0
            val extZones = parts.getOrNull(29)?.takeIf { it.isNotBlank() }?.split(";")
                ?.take(MatchLimits.MAX_EXTRACTION_PHASES)
                ?.mapNotNull { pair ->
                    val coords = pair.split(",")
                    val zLat = coords.getOrNull(0)?.toDoubleOrNull()
                    val zLon = coords.getOrNull(1)?.toDoubleOrNull()
                    if (zLat != null && zLon != null && zLat.isFinite() && zLon.isFinite() && zLat in -90.0..90.0 && zLon in -180.0..180.0) {
                        GeoPoint(zLat, zLon)
                    } else null
                } ?: emptyList()
            val ghBlur = parts.getOrNull(30)?.toDoubleOrNull()?.takeIf { it.isFinite() }
                ?.coerceIn(MatchLimits.MIN_GRAND_HUNT_BLUR_METERS, MatchLimits.MAX_GRAND_HUNT_BLUR_METERS) ?: 1_000.0
            val ghStartPing = parts.getOrNull(31)?.toIntOrNull()
                ?.coerceIn(MatchLimits.MIN_GRAND_HUNT_START_PING_SECONDS, MatchLimits.MAX_GRAND_HUNT_START_PING_SECONDS) ?: 600
            val ghEndPing = parts.getOrNull(32)?.toIntOrNull()
                ?.coerceIn(MatchLimits.MIN_GRAND_HUNT_END_PING_SECONDS, MatchLimits.MAX_GRAND_HUNT_END_PING_SECONDS) ?: 45

            val finalCenter = if (mode == PlayBoundaryMode.POLYGON && poly.size >= 3) {
                GeoUtils.polygonCentroid(poly)
            } else {
                GeoPoint(lat, lon)
            }
            val roster = listOf(
                LobbyPlayer(id = "host_remote", callsign = hostName, role = hostRole, isHuman = true, isHost = true),
                LobbyPlayer(id = "human", callsign = joinerCallsign, role = assignedRole, isHuman = true, isHost = false)
            )
            val resolvedMode = explicitMode ?: when {
                shrink -> GameMode.STORM
                convert -> GameMode.ZOMBIE
                else -> GameMode.CLASSIC
            }
            val normalizedBoundaryMode = if (resolvedMode == GameMode.STORM || resolvedMode == GameMode.EXTRACTION) {
                PlayBoundaryMode.CIRCLE
            } else {
                mode
            }
            val normalizedConvert = when (resolvedMode) {
                GameMode.ZOMBIE -> true
                GameMode.EXTRACTION -> extPenalty == ExtractionPenaltyMode.CONVERT_TO_HUNTER
                else -> false
            }
            return MatchConfig(
                sessionCode = rawSessionCode,
                arenaName = parts[2].trim().take(32).ifBlank { "Salon QR" },
                center = finalCenter,
                isHost = false,
                hostCallsign = hostName,
                guestAssignedRole = assignedRole,
                playerRole = assignedRole,
                playerCallsign = joinerCallsign,
                lobbyPlayers = roster,
                hunterCount = roster.count { it.role == PlayerRole.HUNTER },
                runnerCount = roster.count { it.role == PlayerRole.RUNNER },
                boundaryMode = normalizedBoundaryMode,
                initialRadiusMeters = radius,
                boundaryPolygon = poly,
                durationSeconds = duration,
                pingIntervalSeconds = ping,
                headStartSeconds = headStart,
                shrinkingZoneEnabled = resolvedMode == GameMode.STORM,
                stormShrinkMode = stormMode,
                stormWaveIntervalSeconds = stormWaveInterval,
                stormShrinkPercentPerWave = stormShrinkPercent,
                stormMinRadiusMeters = stormMinRadius,
                capturedBecomesHunter = normalizedConvert,
                explicitGameMode = resolvedMode,
                modeSeed = modeSeed,
                extractionPhaseCount = extPhases,
                extractionZoneRadiusMeters = extRadius,
                extractionTransitionSeconds = extTransition,
                extractionHoldSeconds = extHold,
                extractionPenaltyMode = extPenalty,
                extractionPlacementMode = extPlacement,
                extractionInterZoneDistanceMeters = extInterDist,
                extractionZones = extZones,
                grandHuntInitialBlurMeters = ghBlur,
                grandHuntStartPingSeconds = ghStartPing,
                grandHuntEndPingSeconds = ghEndPing
            )
        }
        return null
    }
}

data class AgentState(
    val id: String,
    val callsign: String,
    val role: PlayerRole,
    val isHuman: Boolean,
    val position: GeoPoint,
    val bearingDeg: Double = 0.0,
    val captured: Boolean = false,
    val extracted: Boolean = false,
    val outOfZone: Boolean = false,
    val trail: List<GeoPoint> = emptyList(),
    val secretCode: String = "",
    val avatarData: String? = null,
    val initialRole: PlayerRole = role,
    val survivalSeconds: Int = 0,
    val capturesCount: Int = 0,
    val wasCaptured: Boolean = captured
)

data class PingMarker(
    val id: String,
    val agentId: String,
    val callsign: String,
    val position: GeoPoint,
    val emittedAtSecond: Int,
    val isOutOfZoneAlert: Boolean = false,
    val avatarData: String? = null,
    val blurRadiusMeters: Double = 0.0
)

data class TacticalEvent(
    val id: String,
    val timestampSec: Int,
    val messageFr: String,
    val severity: EventSeverity = EventSeverity.INFO
)

enum class EventSeverity {
    INFO,
    WARNING,
    CRITICAL,
    SUCCESS
}

data class MatchScoreBreakdown(
    val survivalMinutes: Int = 0,
    val survivalPoints: Int = 0,
    val capturesCount: Int = 0,
    val capturePoints: Int = 0,
    val lastRunnerCapturedBonus: Int = 0,
    val extractionBonus: Int = 0,
    val victoryBonus: Int = 0,
    val uncapturedRunnerWinMultiplierApplied: Boolean = false
) {
    val total: Int
        get() = survivalPoints + capturePoints + lastRunnerCapturedBonus + extractionBonus + victoryBonus
}

data class AgentPostGameScore(
    val agent: AgentState,
    val wasCaptured: Boolean,
    val wasLastRunnerCaptured: Boolean,
    val wasExtracted: Boolean = false,
    val won: Boolean,
    val breakdown: MatchScoreBreakdown
)

object ManhuntScoring {
    const val POINTS_PER_SURVIVED_MINUTE = 5
    const val POINTS_PER_CAPTURE = 25
    const val POINTS_LAST_RUNNER_CAPTURED = 100
    const val POINTS_EXTRACTION_SUCCESS = 200
    const val POINTS_RUNNER_WIN_BASE = 150
    const val RUNNER_UNCAPTURED_MULTIPLIER = 2
    const val POINTS_HUNTER_WIN = 300

    fun calculateBreakdown(
        currentRole: PlayerRole,
        initialRole: PlayerRole,
        outcome: MatchOutcome?,
        humanSurvivalSeconds: Int,
        humanCapturesCount: Int,
        humanWasCaptured: Boolean,
        humanWasLastRunnerCaptured: Boolean,
        humanExtracted: Boolean = false
    ): MatchScoreBreakdown {
        val survivalMinutes = (humanSurvivalSeconds.coerceAtLeast(0)) / 60
        val survivalPoints = if (initialRole == PlayerRole.RUNNER || currentRole == PlayerRole.RUNNER) {
            survivalMinutes * POINTS_PER_SURVIVED_MINUTE
        } else {
            0
        }
        val capturePoints = humanCapturesCount.coerceAtLeast(0) * POINTS_PER_CAPTURE
        val lastRunnerBonus = if (outcome == MatchOutcome.HUNTERS_WIN && humanWasLastRunnerCaptured) {
            POINTS_LAST_RUNNER_CAPTURED
        } else {
            0
        }
        val extractionBonus = if (humanExtracted) POINTS_EXTRACTION_SUCCESS else 0
        var uncapturedX2 = false
        val victoryBonus = when (outcome) {
            MatchOutcome.HUNTERS_WIN -> {
                if (currentRole == PlayerRole.HUNTER && !humanWasLastRunnerCaptured) {
                    POINTS_HUNTER_WIN
                } else {
                    0
                }
            }
            MatchOutcome.RUNNERS_WIN -> {
                if (currentRole == PlayerRole.RUNNER) {
                    if (!humanWasCaptured) {
                        uncapturedX2 = true
                        POINTS_RUNNER_WIN_BASE * RUNNER_UNCAPTURED_MULTIPLIER
                    } else {
                        POINTS_RUNNER_WIN_BASE
                    }
                } else {
                    0
                }
            }
            MatchOutcome.ABORTED, null -> 0
        }
        return MatchScoreBreakdown(
            survivalMinutes = survivalMinutes,
            survivalPoints = survivalPoints,
            capturesCount = humanCapturesCount.coerceAtLeast(0),
            capturePoints = capturePoints,
            lastRunnerCapturedBonus = lastRunnerBonus,
            extractionBonus = extractionBonus,
            victoryBonus = victoryBonus,
            uncapturedRunnerWinMultiplierApplied = uncapturedX2
        )
    }
}

data class LiveMatchState(
    val config: MatchConfig,
    val phase: MatchPhase = MatchPhase.PREPARATION,
    val elapsedSeconds: Int = 0,
    val remainingSeconds: Int = config.durationSeconds,
    val headStartRemainingSeconds: Int = config.headStartSeconds,
    val nextPingInSeconds: Int = config.pingIntervalSeconds,
    val lastPingWaveTriggeredAtSec: Int = 0,
    val currentZoneRadiusMeters: Double = config.initialRadiusMeters,
    val nextZoneRadiusMeters: Double = config.initialRadiusMeters,
    val isStormWaveShrinking: Boolean = false,
    val stormNextWaveInSeconds: Int? = null,
    val extractionState: ExtractionRuntimeState? = null,
    val grandHuntState: GrandHuntRuntimeState? = null,
    val agents: List<AgentState> = emptyList(),
    val pings: List<PingMarker> = emptyList(),
    val events: List<TacticalEvent> = emptyList(),
    val humanDistanceMeters: Double = 0.0,
    val hasReceivedHumanGpsFix: Boolean = false,
    val humanCapturesCount: Int = 0,
    val humanEvasionsCount: Int = 0,
    val initialHumanRole: PlayerRole = config.playerRole,
    val humanSurvivalSeconds: Int = 0,
    val humanWasCaptured: Boolean = false,
    val humanWasLastRunnerCaptured: Boolean = false,
    val lastCapturedAgentId: String? = null,
    val wasInProximityDanger: Boolean = false,
    val nearestThreatOrTargetMeters: Double? = null,
    val nearestThreatOrTargetBearingDeg: Double? = null,
    val lastHumanGpsAccuracyMeters: Float = 0f,
    val outcome: MatchOutcome? = null,
    val scoreEarned: Int = 0
) {
    val humanAgent: AgentState? get() = agents.firstOrNull { it.isHuman }
    val activeRunnersCount: Int get() = agents.count { it.role == PlayerRole.RUNNER && !it.captured && !it.extracted }
    val extractedRunnersCount: Int get() = agents.count { it.extracted }
    val activeZoneCenter: GeoPoint get() = extractionState?.activeZoneCenter ?: config.center
    val isGrandHuntFinalLive: Boolean get() = config.gameMode == GameMode.GRAND_HUNT && (grandHuntState?.isFinalLivePhase == true)

    val didHumanWin: Boolean
        get() {
            val roleNow = humanAgent?.role ?: config.playerRole
            return when (outcome) {
                MatchOutcome.HUNTERS_WIN -> roleNow == PlayerRole.HUNTER && !humanWasLastRunnerCaptured
                MatchOutcome.RUNNERS_WIN -> roleNow == PlayerRole.RUNNER
                else -> false
            }
        }

    val scoreBreakdown: MatchScoreBreakdown
        get() = ManhuntScoring.calculateBreakdown(
            currentRole = humanAgent?.role ?: config.playerRole,
            initialRole = initialHumanRole,
            outcome = outcome,
            humanSurvivalSeconds = humanSurvivalSeconds,
            humanCapturesCount = humanCapturesCount,
            humanWasCaptured = humanWasCaptured || (humanAgent?.captured == true),
            humanWasLastRunnerCaptured = humanWasLastRunnerCaptured,
            humanExtracted = humanAgent?.extracted == true
        )

    val playerScoreSummaries: List<AgentPostGameScore>
        get() = agents.map { agent ->
            if (agent.isHuman) {
                val capturedFlag = humanWasCaptured || agent.captured || agent.wasCaptured
                val breakdown = scoreBreakdown
                AgentPostGameScore(
                    agent = agent,
                    wasCaptured = capturedFlag,
                    wasLastRunnerCaptured = humanWasLastRunnerCaptured,
                    wasExtracted = agent.extracted,
                    won = didHumanWin,
                    breakdown = breakdown
                )
            } else {
                val capturedFlag = agent.wasCaptured || agent.captured ||
                    (agent.initialRole == PlayerRole.RUNNER && agent.role == PlayerRole.HUNTER)
                val isLastCaptured = outcome == MatchOutcome.HUNTERS_WIN &&
                    lastCapturedAgentId == agent.id &&
                    agent.initialRole == PlayerRole.RUNNER
                val breakdown = ManhuntScoring.calculateBreakdown(
                    currentRole = agent.role,
                    initialRole = agent.initialRole,
                    outcome = outcome,
                    humanSurvivalSeconds = agent.survivalSeconds,
                    humanCapturesCount = agent.capturesCount,
                    humanWasCaptured = capturedFlag,
                    humanWasLastRunnerCaptured = isLastCaptured,
                    humanExtracted = agent.extracted
                )
                val agentWon = when (outcome) {
                    MatchOutcome.HUNTERS_WIN -> agent.role == PlayerRole.HUNTER && !isLastCaptured
                    MatchOutcome.RUNNERS_WIN -> agent.role == PlayerRole.RUNNER
                    else -> false
                }
                AgentPostGameScore(
                    agent = agent,
                    wasCaptured = capturedFlag,
                    wasLastRunnerCaptured = isLastCaptured,
                    wasExtracted = agent.extracted,
                    won = agentWon,
                    breakdown = breakdown
                )
            }
        }.sortedWith(
            compareByDescending<AgentPostGameScore> { it.breakdown.total }
                .thenByDescending { it.agent.isHuman }
                .thenBy { it.agent.callsign.lowercase() }
        )
}

object MapVisibilityPolicy {
    fun areRunnerPingsVisible(viewerRole: PlayerRole?): Boolean {
        return viewerRole == PlayerRole.HUNTER
    }

    fun isAgentVisibleToViewer(
        viewer: AgentState?,
        target: AgentState,
        isGrandHuntFinalLive: Boolean = false
    ): Boolean {
        if (target.isHuman || target.captured || target.extracted) return false
        val viewerRole = viewer?.role ?: return false
        return when (viewerRole) {
            PlayerRole.RUNNER -> {
                // Les fuyards ne voient que les autres fuyards (les chasseurs ne sont jamais révélés, même hors zone).
                target.role == PlayerRole.RUNNER
            }
            PlayerRole.HUNTER -> {
                // Les chasseurs voient leurs alliés chasseurs, les fuyards hors zone révélés,
                // et les fuyards en LIVE pendant les 5 dernières minutes de Traque grande échelle.
                if (target.role == PlayerRole.HUNTER) {
                    true
                } else {
                    target.outOfZone || isGrandHuntFinalLive
                }
            }
        }
    }
}
