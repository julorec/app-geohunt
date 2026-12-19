package com.example.domain

import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

enum class ExtractionPenaltyMode(
    val labelFr: String,
    val descriptionFr: String
) {
    ELIMINATE(
        labelFr = "Éliminé",
        descriptionFr = "Un fuyard hors de la nouvelle zone à la fin du chrono est éliminé."
    ),
    CONVERT_TO_HUNTER(
        labelFr = "Devient chasseur",
        descriptionFr = "Un fuyard en retard est converti en chasseur pour le reste de la partie."
    )
}

enum class ExtractionPlacementMode(
    val labelFr: String,
    val descriptionFr: String
) {
    RANDOMIZED(
        labelFr = "Randomisé",
        descriptionFr = "Zones générées automatiquement à la distance choisie sur des espaces circulables."
    ),
    MANUAL(
        labelFr = "Manuel",
        descriptionFr = "Placez vous-même chaque zone sur la carte avant le lancement."
    )
}

enum class ExtractionSubPhase(val labelFr: String) {
    HOLDING_PINGS("ATTENTE PINGS"),
    TRANSITION("TRANSITION"),
    FINAL_HOLD("EXTRACTION FINALE")
}

data class ExtractionRuntimeState(
    val currentPhaseIndex: Int = 0,
    val totalPhases: Int = 3,
    val subPhase: ExtractionSubPhase = ExtractionSubPhase.HOLDING_PINGS,
    val pingsSurvivedInPhase: Int = 0,
    val pingsRequiredPerPhase: Int = 3,
    val activeZoneCenter: GeoPoint = GeoPoint(48.8566, 2.3522),
    val nextZoneCenter: GeoPoint? = null,
    val zoneRadiusMeters: Double = 120.0,
    val transitionRemainingSeconds: Int = 0,
    val finalHoldProgressSeconds: Int = 0,
    val finalHoldTargetSeconds: Int = 30,
    val finalHoldGraceSeconds: Int = 0,
    val isFinalZone: Boolean = false,
    val justLockedTransition: Boolean = false,
    val lockedPhaseIndex: Int = 0
)

enum class GrandHuntEcoTier(
    val labelFr: String,
    val gpsIntervalMs: Long,
    val highAccuracyGps: Boolean,
    val minGpsMoveMeters: Double,
    val gpsPushMovingMs: Long,
    val gpsPushHeartbeatMs: Long,
    val remoteSyncIntervalMs: Long
) {
    CRUISE(
        labelFr = "Éco croisière",
        gpsIntervalMs = 15_000L,
        highAccuracyGps = false,
        minGpsMoveMeters = 15.0,
        gpsPushMovingMs = 25_000L,
        gpsPushHeartbeatMs = 30_000L,
        remoteSyncIntervalMs = 12_000L
    ),
    APPROACH(
        labelFr = "Approche",
        gpsIntervalMs = 5_000L,
        highAccuracyGps = true,
        minGpsMoveMeters = 6.0,
        gpsPushMovingMs = 8_000L,
        gpsPushHeartbeatMs = 18_000L,
        remoteSyncIntervalMs = 6_000L
    ),
    FINAL_LIVE_ECO(
        labelFr = "Finale LIVE éco",
        gpsIntervalMs = 3_000L,
        highAccuracyGps = true,
        minGpsMoveMeters = 3.5,
        gpsPushMovingMs = 3_000L,
        gpsPushHeartbeatMs = 10_000L,
        remoteSyncIntervalMs = 3_000L
    )
}

data class GrandHuntRuntimeState(
    val currentBlurRadiusMeters: Double = 1_000.0,
    val currentPingIntervalSeconds: Int = 600,
    val isFinalLivePhase: Boolean = false,
    val finalLiveRemainingSeconds: Int = 300,
    val ecoBatteryTier: GrandHuntEcoTier = GrandHuntEcoTier.CRUISE,
    val progressFraction: Double = 0.0
)

object ExtractionSolver {
    const val DEFAULT_PINGS_PER_PHASE = 3
    const val FINAL_HOLD_GRACE_SECONDS = 4

    fun requiredMinimumDurationSeconds(config: MatchConfig): Int {
        val phases = config.extractionPhaseCount.coerceIn(
            MatchLimits.MIN_EXTRACTION_PHASES,
            MatchLimits.MAX_EXTRACTION_PHASES
        )
        val pingsPerPhase = config.extractionPingsPerPhase.coerceIn(1, 6)
        val pingSec = config.pingIntervalSeconds.coerceAtLeast(MatchLimits.MIN_PING_INTERVAL_SECONDS)
        val transitionSec = config.extractionTransitionSeconds.coerceIn(
            MatchLimits.MIN_EXTRACTION_TRANSITION_SECONDS,
            MatchLimits.MAX_EXTRACTION_TRANSITION_SECONDS
        )
        val holdSec = config.extractionHoldSeconds.coerceIn(
            MatchLimits.MIN_EXTRACTION_HOLD_SECONDS,
            MatchLimits.MAX_EXTRACTION_HOLD_SECONDS
        )
        val totalHuntNeed = (phases * pingsPerPhase * pingSec) +
            ((phases - 1) * transitionSec) +
            holdSec +
            120
        return (config.headStartSeconds + totalHuntNeed)
            .coerceIn(MatchLimits.MIN_DURATION_SECONDS, MatchLimits.MAX_DURATION_SECONDS)
    }

    /**
     * Ensures there are always exactly [MatchConfig.extractionPhaseCount] synchronized zone centers.
     * Uses host-provided (manual or Overpass-verified) centers when available, otherwise generates
     * a deterministic geometric chain spaced by [MatchConfig.extractionInterZoneDistanceMeters].
     */
    fun resolveZones(config: MatchConfig): List<GeoPoint> {
        val count = config.extractionPhaseCount.coerceIn(
            MatchLimits.MIN_EXTRACTION_PHASES,
            MatchLimits.MAX_EXTRACTION_PHASES
        )
        val validExisting = config.extractionZones.filter { GeoUtils.isValidPoint(it) }
        if (validExisting.size >= count) {
            return validExisting.take(count)
        }
        val rng = Random(config.modeSeed.toLong() * 31L + count * 97L)
        val stepDist = config.extractionInterZoneDistanceMeters.coerceIn(
            MatchLimits.MIN_EXTRACTION_INTER_ZONE_METERS,
            MatchLimits.MAX_EXTRACTION_INTER_ZONE_METERS
        )
        val result = mutableListOf<GeoPoint>()
        if (validExisting.isNotEmpty()) {
            result.addAll(validExisting)
        } else {
            result.add(config.center)
        }
        var prevBearing = rng.nextDouble(0.0, 360.0)
        while (result.size < count) {
            val anchor = result.last()
            val deltaBearing = rng.nextDouble(-75.0, 75.0)
            prevBearing = ((prevBearing + deltaBearing) % 360.0 + 360.0) % 360.0
            val dist = stepDist * rng.nextDouble(0.92, 1.08)
            result.add(GeoUtils.offsetPoint(anchor, dist, prevBearing))
        }
        return result
    }

    fun computeState(
        config: MatchConfig,
        huntElapsedSeconds: Int,
        previousState: ExtractionRuntimeState? = null,
        isHumanInsideFinalZone: Boolean = false,
        incrementFinalHold: Boolean = false
    ): ExtractionRuntimeState {
        val zones = resolveZones(config)
        val totalPhases = zones.size
        val zoneRadius = config.extractionZoneRadiusMeters.coerceIn(
            MatchLimits.MIN_EXTRACTION_ZONE_RADIUS_METERS,
            MatchLimits.MAX_EXTRACTION_ZONE_RADIUS_METERS
        )
        val pingsReq = config.extractionPingsPerPhase.coerceIn(1, 6)
        val pingSec = config.pingIntervalSeconds.coerceAtLeast(MatchLimits.MIN_PING_INTERVAL_SECONDS)
        val holdPhaseSec = pingsReq * pingSec
        val transitionSec = config.extractionTransitionSeconds.coerceIn(
            MatchLimits.MIN_EXTRACTION_TRANSITION_SECONDS,
            MatchLimits.MAX_EXTRACTION_TRANSITION_SECONDS
        )
        val stageSec = holdPhaseSec + transitionSec
        val finalHoldTarget = config.extractionHoldSeconds.coerceIn(
            MatchLimits.MIN_EXTRACTION_HOLD_SECONDS,
            MatchLimits.MAX_EXTRACTION_HOLD_SECONDS
        )

        val t = huntElapsedSeconds.coerceAtLeast(0)
        val intermediateTotalSec = (totalPhases - 1) * stageSec

        val prevPhase = previousState?.currentPhaseIndex ?: 0
        val prevSubPhase = previousState?.subPhase ?: ExtractionSubPhase.HOLDING_PINGS

        return if (t < intermediateTotalSec) {
            val phaseIdx = (t / stageSec).coerceIn(0, totalPhases - 2)
            val offset = t % stageSec
            if (offset < holdPhaseSec) {
                val justLocked = phaseIdx > prevPhase ||
                    (phaseIdx == prevPhase && prevSubPhase == ExtractionSubPhase.TRANSITION && offset == 0)
                ExtractionRuntimeState(
                    currentPhaseIndex = phaseIdx,
                    totalPhases = totalPhases,
                    subPhase = ExtractionSubPhase.HOLDING_PINGS,
                    pingsSurvivedInPhase = (offset / pingSec).coerceIn(0, pingsReq),
                    pingsRequiredPerPhase = pingsReq,
                    activeZoneCenter = zones[phaseIdx],
                    nextZoneCenter = null,
                    zoneRadiusMeters = zoneRadius,
                    transitionRemainingSeconds = 0,
                    finalHoldProgressSeconds = 0,
                    finalHoldTargetSeconds = finalHoldTarget,
                    isFinalZone = false,
                    justLockedTransition = justLocked,
                    lockedPhaseIndex = phaseIdx
                )
            } else {
                val remTrans = (stageSec - offset).coerceAtLeast(0)
                ExtractionRuntimeState(
                    currentPhaseIndex = phaseIdx,
                    totalPhases = totalPhases,
                    subPhase = ExtractionSubPhase.TRANSITION,
                    pingsSurvivedInPhase = pingsReq,
                    pingsRequiredPerPhase = pingsReq,
                    activeZoneCenter = zones[phaseIdx],
                    nextZoneCenter = zones[phaseIdx + 1],
                    zoneRadiusMeters = zoneRadius,
                    transitionRemainingSeconds = remTrans,
                    finalHoldProgressSeconds = 0,
                    finalHoldTargetSeconds = finalHoldTarget,
                    isFinalZone = false,
                    justLockedTransition = false,
                    lockedPhaseIndex = phaseIdx
                )
            }
        } else {
            val finalPhaseIdx = totalPhases - 1
            val finalOffset = (t - intermediateTotalSec).coerceAtLeast(0)
            val justLockedFinal = prevPhase < finalPhaseIdx ||
                (prevPhase == finalPhaseIdx && prevSubPhase == ExtractionSubPhase.TRANSITION && finalOffset == 0)
            if (finalOffset < holdPhaseSec) {
                ExtractionRuntimeState(
                    currentPhaseIndex = finalPhaseIdx,
                    totalPhases = totalPhases,
                    subPhase = ExtractionSubPhase.HOLDING_PINGS,
                    pingsSurvivedInPhase = (finalOffset / pingSec).coerceIn(0, pingsReq),
                    pingsRequiredPerPhase = pingsReq,
                    activeZoneCenter = zones[finalPhaseIdx],
                    nextZoneCenter = null,
                    zoneRadiusMeters = zoneRadius,
                    transitionRemainingSeconds = 0,
                    finalHoldProgressSeconds = 0,
                    finalHoldTargetSeconds = finalHoldTarget,
                    isFinalZone = true,
                    justLockedTransition = justLockedFinal,
                    lockedPhaseIndex = finalPhaseIdx
                )
            } else {
                val prevHold = previousState?.finalHoldProgressSeconds ?: 0
                val prevGrace = previousState?.finalHoldGraceSeconds ?: 0
                val nextGrace: Int
                val nextHold: Int
                if (isHumanInsideFinalZone) {
                    nextGrace = 0
                    nextHold = if (incrementFinalHold) {
                        (prevHold + 1).coerceAtMost(finalHoldTarget)
                    } else {
                        prevHold.coerceAtMost(finalHoldTarget)
                    }
                } else {
                    if (incrementFinalHold) {
                        val updatedGrace = prevGrace + 1
                        if (updatedGrace > FINAL_HOLD_GRACE_SECONDS) {
                            nextGrace = 0
                            nextHold = 0
                        } else {
                            nextGrace = updatedGrace
                            nextHold = prevHold.coerceAtMost(finalHoldTarget)
                        }
                    } else {
                        // Sync tick: preserve hold progress while inside the grace window
                        if (prevGrace > FINAL_HOLD_GRACE_SECONDS) {
                            nextGrace = 0
                            nextHold = 0
                        } else {
                            nextGrace = prevGrace
                            nextHold = prevHold.coerceAtMost(finalHoldTarget)
                        }
                    }
                }
                ExtractionRuntimeState(
                    currentPhaseIndex = finalPhaseIdx,
                    totalPhases = totalPhases,
                    subPhase = ExtractionSubPhase.FINAL_HOLD,
                    pingsSurvivedInPhase = pingsReq,
                    pingsRequiredPerPhase = pingsReq,
                    activeZoneCenter = zones[finalPhaseIdx],
                    nextZoneCenter = null,
                    zoneRadiusMeters = zoneRadius,
                    transitionRemainingSeconds = 0,
                    finalHoldProgressSeconds = nextHold,
                    finalHoldTargetSeconds = finalHoldTarget,
                    finalHoldGraceSeconds = nextGrace,
                    isFinalZone = true,
                    justLockedTransition = false,
                    lockedPhaseIndex = finalPhaseIdx
                )
            }
        }
    }
}

object GrandHuntSolver {
    fun computeState(
        config: MatchConfig,
        huntElapsedSeconds: Int,
        remainingSeconds: Int,
        nextPingInSeconds: Int = config.grandHuntStartPingSeconds,
        distanceToBoundaryEdgeMeters: Double? = null
    ): GrandHuntRuntimeState {
        val totalHuntDuration = (config.durationSeconds - config.headStartSeconds).coerceAtLeast(600)
        val finalLiveWindow = config.grandHuntFinalLiveSeconds
            .coerceIn(60, (totalHuntDuration / 3).coerceAtLeast(60))
        val funnelDuration = (totalHuntDuration - finalLiveWindow).coerceAtLeast(60)
        val t = huntElapsedSeconds.coerceAtLeast(0)
        val isFinalLive = remainingSeconds <= finalLiveWindow || t >= funnelDuration
        val progress = if (isFinalLive) {
            1.0
        } else {
            (t.toDouble() / funnelDuration.toDouble()).coerceIn(0.0, 1.0)
        }

        val initialBlur = config.grandHuntInitialBlurMeters.coerceIn(
            MatchLimits.MIN_GRAND_HUNT_BLUR_METERS,
            MatchLimits.MAX_GRAND_HUNT_BLUR_METERS
        )
        val currentBlur = if (isFinalLive) {
            0.0
        } else {
            (initialBlur * (1.0 - progress).pow(1.35)).coerceAtLeast(0.0)
        }

        val startPing = config.grandHuntStartPingSeconds.coerceIn(
            MatchLimits.MIN_GRAND_HUNT_START_PING_SECONDS,
            MatchLimits.MAX_GRAND_HUNT_START_PING_SECONDS
        )
        val endPing = config.grandHuntEndPingSeconds.coerceIn(
            MatchLimits.MIN_GRAND_HUNT_END_PING_SECONDS,
            MatchLimits.MAX_GRAND_HUNT_END_PING_SECONDS
        ).coerceAtMost(startPing)

        val currentPingInterval = if (isFinalLive) {
            endPing
        } else {
            val raw = startPing + (endPing - startPing) * progress.pow(1.2)
            ((raw / 5.0).roundToInt() * 5).coerceIn(endPing, startPing)
        }

        val ecoTier = when {
            isFinalLive -> GrandHuntEcoTier.FINAL_LIVE_ECO
            progress >= 0.70 ||
                nextPingInSeconds <= 20 ||
                (distanceToBoundaryEdgeMeters != null && distanceToBoundaryEdgeMeters < 150.0) -> {
                GrandHuntEcoTier.APPROACH
            }
            else -> GrandHuntEcoTier.CRUISE
        }

        return GrandHuntRuntimeState(
            currentBlurRadiusMeters = currentBlur,
            currentPingIntervalSeconds = currentPingInterval,
            isFinalLivePhase = isFinalLive,
            finalLiveRemainingSeconds = if (isFinalLive) remainingSeconds.coerceAtLeast(0) else finalLiveWindow,
            ecoBatteryTier = ecoTier,
            progressFraction = progress
        )
    }

    /**
     * Offsets the displayed blur disk center deterministically by 15%..75% of [blurRadiusMeters]
     * so the runner is guaranteed to be inside the disk, never predictably at its center.
     */
    fun computeBlurredPingCenter(
        truePosition: GeoPoint,
        blurRadiusMeters: Double,
        modeSeed: Int,
        runnerId: String,
        waveTimestampSec: Int
    ): GeoPoint {
        if (blurRadiusMeters < 5.0 || !GeoUtils.isValidPoint(truePosition)) return truePosition
        val seed = (modeSeed.toLong() * 1_000_003L) xor
            (runnerId.hashCode().toLong() * 31_337L) xor
            (waveTimestampSec.toLong() * 997L)
        val rng = Random(seed)
        val bearingDeg = rng.nextDouble(0.0, 360.0)
        val offsetDist = blurRadiusMeters * rng.nextDouble(0.15, 0.75)
        return GeoUtils.offsetPoint(truePosition, offsetDist, bearingDeg)
    }
}
