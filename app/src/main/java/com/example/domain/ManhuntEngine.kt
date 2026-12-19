package com.example.domain

import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.random.Random

class ManhuntEngine {

    private val eventCounter = AtomicInteger(0)
    private val pingCounter = AtomicInteger(0)

    fun createInitialMatch(
        config: MatchConfig,
        random: Random = Random.Default
    ): LiveMatchState {
        eventCounter.set(0)
        pingCounter.set(0)

        val resolvedMode = config.gameMode
        val normalizedBoundaryMode = when (resolvedMode) {
            GameMode.STORM, GameMode.EXTRACTION -> PlayBoundaryMode.CIRCLE
            else -> config.boundaryMode
        }
        val resolvedExtractionZones = if (resolvedMode == GameMode.EXTRACTION) {
            ExtractionSolver.resolveZones(config)
        } else {
            config.extractionZones
        }
        val effectiveCenter = when {
            resolvedMode == GameMode.EXTRACTION && resolvedExtractionZones.isNotEmpty() -> resolvedExtractionZones.first()
            normalizedBoundaryMode == PlayBoundaryMode.POLYGON && config.boundaryPolygon.size >= 3 -> {
                GeoUtils.polygonCentroid(config.boundaryPolygon)
            }
            else -> config.center
        }
        val normalizedDuration = when (resolvedMode) {
            GameMode.GRAND_HUNT -> config.durationSeconds.coerceIn(
                MatchLimits.MIN_GRAND_HUNT_DURATION_SECONDS,
                MatchLimits.MAX_GRAND_HUNT_DURATION_SECONDS
            )
            else -> config.durationSeconds.coerceIn(
                MatchLimits.MIN_DURATION_SECONDS,
                MatchLimits.MAX_DURATION_SECONDS
            )
        }
        val normalizedInitialRadius = when (resolvedMode) {
            GameMode.EXTRACTION -> config.extractionZoneRadiusMeters.coerceIn(
                MatchLimits.MIN_EXTRACTION_ZONE_RADIUS_METERS,
                MatchLimits.MAX_EXTRACTION_ZONE_RADIUS_METERS
            )
            GameMode.GRAND_HUNT -> config.initialRadiusMeters.coerceIn(
                MatchLimits.MIN_ZONE_RADIUS_METERS,
                MatchLimits.MAX_GRAND_HUNT_ZONE_RADIUS_METERS
            )
            else -> config.initialRadiusMeters.coerceIn(
                MatchLimits.MIN_ZONE_RADIUS_METERS,
                MatchLimits.MAX_ZONE_RADIUS_METERS
            )
        }
        val normalizedConfig = config.copy(
            explicitGameMode = resolvedMode,
            center = effectiveCenter,
            boundaryMode = normalizedBoundaryMode,
            durationSeconds = normalizedDuration,
            initialRadiusMeters = normalizedInitialRadius,
            shrinkingZoneEnabled = resolvedMode == GameMode.STORM,
            capturedBecomesHunter = when (resolvedMode) {
                GameMode.ZOMBIE -> true
                GameMode.EXTRACTION -> config.extractionPenaltyMode == ExtractionPenaltyMode.CONVERT_TO_HUNTER
                else -> false
            },
            extractionZones = resolvedExtractionZones
        )

        val agents = mutableListOf<AgentState>()
        val usedSecretCodes = mutableSetOf<String>()

        normalizedConfig.lobbyPlayers.forEach { lp ->
            val code = if (lp.role == PlayerRole.RUNNER) nextSecretCode(usedSecretCodes, random) else ""
            val isLocalHuman = lp.id == "human" || (lp.isHuman && lp.isHost == normalizedConfig.isHost && !agents.any { it.isHuman })
            agents += AgentState(
                id = if (isLocalHuman) "human" else lp.id,
                callsign = if (isLocalHuman) normalizedConfig.playerCallsign.ifBlank { lp.callsign } else lp.callsign,
                role = lp.role,
                isHuman = isLocalHuman,
                position = effectiveCenter,
                bearingDeg = 0.0,
                trail = listOf(effectiveCenter),
                outOfZone = false,
                secretCode = code,
                avatarData = lp.avatarData,
                initialRole = lp.role
            )
        }

        if (agents.none { it.isHuman }) {
            val code = if (normalizedConfig.playerRole == PlayerRole.RUNNER) nextSecretCode(usedSecretCodes, random) else ""
            agents.add(
                0,
                AgentState(
                    id = "human",
                    callsign = normalizedConfig.playerCallsign.ifBlank { "Opérateur" },
                    role = normalizedConfig.playerRole,
                    isHuman = true,
                    position = effectiveCenter,
                    trail = listOf(effectiveCenter),
                    outOfZone = false,
                    secretCode = code,
                    initialRole = normalizedConfig.playerRole
                )
            )
        }

        val introMsg = when {
            normalizedConfig.headStartSeconds > 0 -> {
                val headStartLabel = if (normalizedConfig.headStartSeconds >= 60) {
                    GeoUtils.formatDuration(normalizedConfig.headStartSeconds)
                } else {
                    "${normalizedConfig.headStartSeconds}s"
                }
                "Départ : $headStartLabel d'avance pour les fuyards."
            }
            resolvedMode == GameMode.EXTRACTION -> {
                "Extraction : survivez ${normalizedConfig.extractionPingsPerPhase} pings dans chaque zone (${normalizedConfig.extractionPhaseCount} phases) !"
            }
            resolvedMode == GameMode.GRAND_HUNT -> {
                "Grande échelle : pings flous progressifs, finale LIVE pendant les 5 dernières minutes !"
            }
            else -> "La chasse commence !"
        }

        val initialEvents = mutableListOf(makeEvent(0, introMsg, EventSeverity.INFO))
        val initialHumanRole = agents.firstOrNull { it.isHuman }?.role ?: normalizedConfig.playerRole

        val initialStorm = computeStormZoneSnapshot(normalizedConfig, huntElapsedSeconds = 0)
        val initialExtraction = if (resolvedMode == GameMode.EXTRACTION) {
            ExtractionSolver.computeState(normalizedConfig, huntElapsedSeconds = 0)
        } else {
            null
        }
        val initialGrandHunt = if (resolvedMode == GameMode.GRAND_HUNT) {
            GrandHuntSolver.computeState(
                config = normalizedConfig,
                huntElapsedSeconds = 0,
                remainingSeconds = normalizedConfig.durationSeconds
            )
        } else {
            null
        }

        return LiveMatchState(
            config = normalizedConfig,
            phase = if (normalizedConfig.headStartSeconds > 0) MatchPhase.PREPARATION else MatchPhase.HUNTING,
            elapsedSeconds = 0,
            remainingSeconds = normalizedConfig.durationSeconds,
            headStartRemainingSeconds = normalizedConfig.headStartSeconds,
            nextPingInSeconds = initialGrandHunt?.currentPingIntervalSeconds ?: normalizedConfig.pingIntervalSeconds,
            currentZoneRadiusMeters = initialExtraction?.zoneRadiusMeters ?: initialStorm.currentRadiusMeters,
            nextZoneRadiusMeters = initialExtraction?.zoneRadiusMeters ?: initialStorm.nextTargetRadiusMeters,
            isStormWaveShrinking = initialStorm.isShrinkingNow,
            stormNextWaveInSeconds = initialStorm.nextWaveInSeconds,
            extractionState = initialExtraction,
            grandHuntState = initialGrandHunt,
            agents = agents,
            pings = emptyList(),
            events = initialEvents,
            initialHumanRole = initialHumanRole
        )
    }

    fun updateHumanPosition(
        state: LiveMatchState,
        newPosition: GeoPoint,
        bearingDeg: Double? = null,
        accuracyMeters: Float = 0f
    ): LiveMatchState {
        if (state.phase == MatchPhase.FINISHED || !GeoUtils.isValidPoint(newPosition)) return state
        val human = state.humanAgent ?: return state
        val rawMovedDist = GeoUtils.distanceMeters(human.position, newPosition)

        val isInitialGpsSnap = !state.hasReceivedHumanGpsFix

        val stabilizedPos = when {
            isInitialGpsSnap -> newPosition
            accuracyMeters > 30f && rawMovedDist < accuracyMeters * 0.45 && rawMovedDist < 35.0 -> {
                GeoUtils.lerpPoint(human.position, newPosition, 0.25)
            }
            accuracyMeters > 30f -> {
                val alpha = (35.0 / accuracyMeters.toDouble()).coerceIn(0.35, 1.0)
                GeoUtils.lerpPoint(human.position, newPosition, alpha)
            }
            else -> newPosition
        }

        val movedDist = if (isInitialGpsSnap) 0.0 else GeoUtils.distanceMeters(human.position, stabilizedPos)
        val computedBearing = bearingDeg ?: if (movedDist > 1.5) {
            GeoUtils.bearingDegrees(human.position, stabilizedPos)
        } else {
            human.bearingDeg
        }

        val updatedTrail = when {
            isInitialGpsSnap -> listOf(stabilizedPos)
            movedDist >= if (accuracyMeters > 30f) 5.0 else 2.0 -> (human.trail + stabilizedPos).takeLast(50)
            else -> human.trail
        }

        val gpsTolerance = accuracyMeters.toDouble().coerceIn(0.0, 50.0)
        // Seuls les fuyards actifs (non capturés, non extraits) peuvent être hors zone.
        // En mode Extraction pendant une TRANSITION, le fuyard se déplace vers la zone suivante (pas d'alerte hors zone).
        val isExtractionTransition = state.config.gameMode == GameMode.EXTRACTION &&
            state.extractionState?.subPhase == ExtractionSubPhase.TRANSITION
        val isActiveRunner = human.role == PlayerRole.RUNNER && !human.captured && !human.extracted
        val oob = isActiveRunner && !isExtractionTransition && !state.config.isInsidePlayBoundary(
            point = stabilizedPos,
            activeCircleRadiusMeters = state.currentZoneRadiusMeters,
            gpsToleranceMeters = gpsTolerance,
            activeCircleCenter = state.activeZoneCenter
        )
        val newEvents = state.events.toMutableList()
        if (oob && !human.outOfZone) {
            newEvents.add(0, makeEvent(state.elapsedSeconds, "Hors zone ! Position révélée aux chasseurs.", EventSeverity.CRITICAL))
        }

        val updatedAgents = state.agents.map { agent ->
            if (agent.isHuman) {
                agent.copy(
                    position = stabilizedPos,
                    bearingDeg = computedBearing,
                    trail = updatedTrail,
                    outOfZone = oob
                )
            } else {
                agent
            }
        }

        val effectiveDistDelta = if (accuracyMeters > 30f && movedDist < 4.5) 0.0 else movedDist.coerceAtMost(80.0)
        return state.copy(
            agents = updatedAgents,
            humanDistanceMeters = state.humanDistanceMeters + effectiveDistDelta,
            hasReceivedHumanGpsFix = true,
            lastHumanGpsAccuracyMeters = accuracyMeters,
            events = newEvents.take(20)
        )
    }

    fun captureRunnerByCode(state: LiveMatchState, enteredCode: String): Pair<LiveMatchState, String?> {
        if (state.phase == MatchPhase.FINISHED) {
            return state to "La partie est déjà terminée."
        }
        if (state.phase == MatchPhase.PREPARATION) {
            return state to "Attendez la fin du temps d'avance pour attraper un fuyard."
        }
        val human = state.humanAgent ?: return state to "Joueur introuvable."
        if (human.role != PlayerRole.HUNTER) {
            return state to "Seuls les chasseurs peuvent attraper un fuyard."
        }
        val cleanCode = enteredCode.filter { it.isDigit() }
        if (cleanCode.length != 4) {
            return state to "Entrez un code secret à 4 chiffres."
        }
        val targetRunner = state.agents.firstOrNull {
            it.role == PlayerRole.RUNNER && !it.captured && !it.extracted && it.secretCode == cleanCode
        } ?: return state to "Code secret incorrect ou fuyard déjà attrapé/extrait."

        val capturePts = ManhuntScoring.POINTS_PER_CAPTURE
        val converted = state.config.capturedBecomesHunter

        val updatedAgents = state.agents.map { agent ->
            when {
                agent.id == targetRunner.id && !agent.captured && !agent.extracted -> {
                    if (converted) {
                        agent.copy(
                            role = PlayerRole.HUNTER,
                            captured = false,
                            wasCaptured = true,
                            outOfZone = false,
                            secretCode = ""
                        )
                    } else {
                        agent.copy(
                            captured = true,
                            wasCaptured = true,
                            outOfZone = false
                        )
                    }
                }
                agent.isHuman -> agent.copy(capturesCount = agent.capturesCount + 1)
                else -> agent
            }
        }

        val msg = if (converted) {
            "${targetRunner.callsign} attrapé (+$capturePts pts) et devient Chasseur !"
        } else {
            "${targetRunner.callsign} attrapé par code (+$capturePts pts) !"
        }
        val ev = makeEvent(state.elapsedSeconds, msg, EventSeverity.SUCCESS)
        val updatedState = recomputeScore(
            state.copy(
                agents = updatedAgents,
                pings = state.pings.filterNot { it.agentId == targetRunner.id },
                humanCapturesCount = state.humanCapturesCount + 1,
                lastCapturedAgentId = targetRunner.id,
                events = (listOf(ev) + state.events).take(20)
            )
        )
        return checkWinConditions(updatedState) to null
    }

    fun applyLocalExtractionSuccess(state: LiveMatchState): LiveMatchState {
        if (state.phase == MatchPhase.FINISHED) return state
        val human = state.humanAgent ?: return state
        if (human.role != PlayerRole.RUNNER || human.captured || human.extracted) return state

        val updatedAgents = state.agents.map { agent ->
            if (agent.isHuman) {
                agent.copy(extracted = true, outOfZone = false)
            } else {
                agent
            }
        }
        val ev = makeEvent(
            state.elapsedSeconds,
            "Extraction réussie (+${ManhuntScoring.POINTS_EXTRACTION_SUCCESS} pts) !",
            EventSeverity.SUCCESS
        )
        val updated = recomputeScore(
            state.copy(
                agents = updatedAgents,
                pings = state.pings.filterNot { it.agentId == "human" },
                events = (listOf(ev) + state.events).take(20)
            )
        )
        return checkWinConditions(updated)
    }

    fun applyLocalExtractionPenalty(state: LiveMatchState): LiveMatchState {
        if (state.phase == MatchPhase.FINISHED) return state
        val human = state.humanAgent ?: return state
        if (human.role != PlayerRole.RUNNER || human.captured || human.extracted) return state

        val convert = state.config.extractionPenaltyMode == ExtractionPenaltyMode.CONVERT_TO_HUNTER
        val updatedAgents = state.agents.map { agent ->
            if (agent.isHuman) {
                if (convert) {
                    agent.copy(
                        role = PlayerRole.HUNTER,
                        captured = false,
                        wasCaptured = true,
                        outOfZone = false,
                        secretCode = ""
                    )
                } else {
                    agent.copy(
                        captured = true,
                        wasCaptured = true,
                        outOfZone = false
                    )
                }
            } else {
                agent
            }
        }
        val msg = if (convert) {
            "Hors zone à la fin de la transition : vous devenez Chasseur !"
        } else {
            "Hors zone à la fin de la transition : vous êtes éliminé !"
        }
        val ev = makeEvent(state.elapsedSeconds, msg, EventSeverity.CRITICAL)
        val updated = recomputeScore(
            state.copy(
                agents = updatedAgents,
                pings = state.pings.filterNot { it.agentId == "human" },
                humanWasCaptured = true,
                lastCapturedAgentId = "human",
                events = (listOf(ev) + state.events).take(20)
            )
        )
        return checkWinConditions(updated)
    }

    fun recordRemoteCaptureSuccess(state: LiveMatchState): LiveMatchState {
        val updatedAgents = state.agents.map { agent ->
            if (agent.isHuman) agent.copy(capturesCount = agent.capturesCount + 1) else agent
        }
        return recomputeScore(
            state.copy(
                agents = updatedAgents,
                humanCapturesCount = state.humanCapturesCount + 1
            )
        )
    }

    fun recomputeScore(state: LiveMatchState): LiveMatchState {
        return state.copy(scoreEarned = state.scoreBreakdown.total)
    }

    private fun nextSecretCode(used: MutableSet<String>, random: Random): String {
        var attempts = 0
        while (attempts < 5000) {
            val code = random.nextInt(1000, 10000).toString()
            if (used.add(code)) return code
            attempts++
        }
        for (candidate in 1000..9999) {
            val code = candidate.toString()
            if (used.add(code)) return code
        }
        return random.nextInt(1000, 10000).toString()
    }

    fun tick(
        state: LiveMatchState,
        random: Random = Random.Default,
        remoteGuestMode: Boolean = false,
        multiplayerAuthoritative: Boolean = false
    ): LiveMatchState {
        if (state.phase == MatchPhase.FINISHED) return state

        val nextElapsed = state.elapsedSeconds + 1
        val nextRemaining = (state.remainingSeconds - 1).coerceAtLeast(0)
        val events = state.events.toMutableList()
        val pings = state.pings.toMutableList()
        var nextSurvivalSeconds = state.humanSurvivalSeconds
        var evasions = state.humanEvasionsCount
        var wasInDanger = state.wasInProximityDanger
        var humanWasCapturedNow = state.humanWasCaptured
        var lastCapturedIdNow = state.lastCapturedAgentId

        var nextPhase = state.phase
        var headStartRem = state.headStartRemainingSeconds

        if (state.phase == MatchPhase.PREPARATION) {
            headStartRem = (headStartRem - 1).coerceAtLeast(0)
            if (headStartRem == 0) {
                nextPhase = MatchPhase.HUNTING
                events.add(0, makeEvent(nextElapsed, "Les chasseurs sont libérés !", EventSeverity.CRITICAL))
            }
        }

        val huntElapsed = (nextElapsed - state.config.headStartSeconds).coerceAtLeast(0)
        val humanGpsTolerance = state.lastHumanGpsAccuracyMeters.toDouble().coerceIn(0.0, 50.0)
        val currentHuman = state.humanAgent

        // --- Mode Tempête ---
        val stormSnapshot = if (state.config.gameMode == GameMode.STORM &&
            state.config.boundaryMode == PlayBoundaryMode.CIRCLE &&
            state.config.shrinkingZoneEnabled &&
            nextPhase != MatchPhase.PREPARATION
        ) {
            computeStormZoneSnapshot(state.config, huntElapsed)
        } else {
            computeStormZoneSnapshot(state.config, 0)
        }

        if (state.config.gameMode == GameMode.STORM &&
            state.config.shrinkingZoneEnabled &&
            state.config.stormShrinkMode == StormShrinkMode.WAVES &&
            nextPhase != MatchPhase.PREPARATION &&
            stormSnapshot.isShrinkingNow &&
            !state.isStormWaveShrinking
        ) {
            events.add(
                0,
                makeEvent(
                    nextElapsed,
                    "Tempête (vague ${stormSnapshot.activeWaveIndex}) : réduction de -${state.config.stormShrinkPercentPerWave}% sur 1 min !",
                    EventSeverity.WARNING
                )
            )
        }

        // --- Mode Extraction ---
        val prevExtraction = state.extractionState
        val nextExtraction: ExtractionRuntimeState? = if (state.config.gameMode == GameMode.EXTRACTION) {
            if (nextPhase == MatchPhase.PREPARATION) {
                ExtractionSolver.computeState(state.config, huntElapsedSeconds = 0, previousState = prevExtraction)
            } else {
                val resolvedZones = ExtractionSolver.resolveZones(state.config)
                val finalZoneCenter = resolvedZones.lastOrNull() ?: state.config.center
                val isHumanActiveRunner = currentHuman != null &&
                    currentHuman.role == PlayerRole.RUNNER &&
                    !currentHuman.captured &&
                    !currentHuman.extracted
                val isHumanInFinal = isHumanActiveRunner && GeoUtils.distanceMeters(
                    currentHuman!!.position,
                    finalZoneCenter
                ) <= state.config.extractionZoneRadiusMeters + humanGpsTolerance

                ExtractionSolver.computeState(
                    config = state.config,
                    huntElapsedSeconds = huntElapsed,
                    previousState = prevExtraction,
                    isHumanInsideFinalZone = isHumanInFinal,
                    incrementFinalHold = isHumanActiveRunner
                )
            }
        } else {
            null
        }

        if (nextExtraction != null && prevExtraction != null && nextPhase != MatchPhase.PREPARATION) {
            if (nextExtraction.subPhase == ExtractionSubPhase.TRANSITION &&
                prevExtraction.subPhase != ExtractionSubPhase.TRANSITION
            ) {
                events.add(
                    0,
                    makeEvent(
                        nextElapsed,
                        "3 pings survécus ! Rejoignez la zone ${nextExtraction.currentPhaseIndex + 2}/${nextExtraction.totalPhases} avant ${GeoUtils.formatDuration(nextExtraction.transitionRemainingSeconds)}.",
                        EventSeverity.WARNING
                    )
                )
            }
            if (nextExtraction.justLockedTransition) {
                events.add(
                    0,
                    makeEvent(
                        nextElapsed,
                        "Zone ${nextExtraction.currentPhaseIndex + 1}/${nextExtraction.totalPhases} verrouillée !",
                        EventSeverity.CRITICAL
                    )
                )
            }
            if (nextExtraction.subPhase == ExtractionSubPhase.FINAL_HOLD &&
                prevExtraction.subPhase != ExtractionSubPhase.FINAL_HOLD
            ) {
                val holdMsg = if (nextExtraction.finalHoldTargetSeconds > 0) {
                    "Zone finale : tenez ${nextExtraction.finalHoldTargetSeconds}s pour valider l'extraction !"
                } else {
                    "Zone finale prête : entrez pour valider l'extraction !"
                }
                events.add(0, makeEvent(nextElapsed, holdMsg, EventSeverity.SUCCESS))
            }
        }

        val activeCenter = nextExtraction?.activeZoneCenter ?: state.config.center
        val newRadius = nextExtraction?.zoneRadiusMeters ?: stormSnapshot.currentRadiusMeters
        val nextTargetRadius = nextExtraction?.zoneRadiusMeters ?: stormSnapshot.nextTargetRadiusMeters

        // --- Mode Traque grande échelle ---
        val prevGrandHunt = state.grandHuntState
        val distToBoundaryEdge: Double? = if (state.config.gameMode == GameMode.GRAND_HUNT && currentHuman != null) {
            when (state.config.boundaryMode) {
                PlayBoundaryMode.NONE -> null
                PlayBoundaryMode.CIRCLE -> {
                    (newRadius - GeoUtils.distanceMeters(activeCenter, currentHuman.position)).coerceAtLeast(0.0)
                }
                PlayBoundaryMode.POLYGON -> {
                    if (state.config.boundaryPolygon.size >= 3) {
                        GeoUtils.distanceToPolygonBoundaryMeters(currentHuman.position, state.config.boundaryPolygon)
                    } else null
                }
            }
        } else {
            null
        }
        val nextGrandHunt: GrandHuntRuntimeState? = if (state.config.gameMode == GameMode.GRAND_HUNT) {
            GrandHuntSolver.computeState(
                config = state.config,
                huntElapsedSeconds = if (nextPhase == MatchPhase.PREPARATION) 0 else huntElapsed,
                remainingSeconds = nextRemaining,
                nextPingInSeconds = state.nextPingInSeconds,
                distanceToBoundaryEdgeMeters = distToBoundaryEdge
            )
        } else {
            null
        }
        if (nextGrandHunt != null &&
            nextPhase != MatchPhase.PREPARATION &&
            nextGrandHunt.isFinalLivePhase &&
            prevGrandHunt?.isFinalLivePhase != true
        ) {
            pings.removeAll { !it.isOutOfZoneAlert }
            events.add(
                0,
                makeEvent(
                    nextElapsed,
                    "FINALE LIVE (${MatchLimits.formatIntervalShort(nextGrandHunt.finalLiveRemainingSeconds)}) : positions des fuyards révélées en direct !",
                    EventSeverity.CRITICAL
                )
            )
        }

        // --- Pings ---
        var nextPing = state.nextPingInSeconds
        var nextPingWaveTriggeredAtSec = state.lastPingWaveTriggeredAtSec
        val isGrandHuntFinalLiveNow = nextGrandHunt?.isFinalLivePhase == true
        if (nextPhase != MatchPhase.PREPARATION) {
            if (isGrandHuntFinalLiveNow) {
                nextPing = 0
            } else {
                nextPing -= 1
                if (nextPing <= 0) {
                    nextPing = nextGrandHunt?.currentPingIntervalSeconds ?: state.config.pingIntervalSeconds
                    nextPingWaveTriggeredAtSec = nextElapsed
                    if (!remoteGuestMode) {
                        pings.removeAll { !it.isOutOfZoneAlert }
                        val activeRunners = state.agents.filter {
                            it.role == PlayerRole.RUNNER && !it.captured && !it.extracted &&
                                (it.position.latitude != 0.0 || it.position.longitude != 0.0)
                        }
                        val blurMeters = nextGrandHunt?.currentBlurRadiusMeters ?: 0.0
                        var emittedCount = 0
                        activeRunners.forEach { runner ->
                            emittedCount++
                            val pingPos = if (blurMeters >= 5.0) {
                                GrandHuntSolver.computeBlurredPingCenter(
                                    truePosition = runner.position,
                                    blurRadiusMeters = blurMeters,
                                    modeSeed = state.config.modeSeed,
                                    runnerId = runner.id,
                                    waveTimestampSec = nextElapsed
                                )
                            } else {
                                runner.position
                            }
                            pings.add(
                                PingMarker(
                                    id = "ping_${pingCounter.incrementAndGet()}",
                                    agentId = runner.id,
                                    callsign = runner.callsign,
                                    position = pingPos,
                                    emittedAtSecond = nextElapsed,
                                    avatarData = runner.avatarData,
                                    blurRadiusMeters = blurMeters
                                )
                            )
                        }
                        if (emittedCount > 0) {
                            val pingMsg = if (blurMeters >= 5.0) {
                                "Ping flou (±${GeoUtils.formatDistance(blurMeters)}) : $emittedCount fuyard(s) dans le secteur."
                            } else {
                                "Ping GPS : $emittedCount fuyard(s) localisé(s)."
                            }
                            events.add(0, makeEvent(nextElapsed, pingMsg, EventSeverity.WARNING))
                        }
                    }
                }
            }
        }

        // --- Mise à jour des agents (limites de zone, pénalité transition Extraction, validation Extraction) ---
        val isExtractionTransition = nextExtraction?.subPhase == ExtractionSubPhase.TRANSITION
        val applyTransitionPenaltyLocally = !remoteGuestMode &&
            !multiplayerAuthoritative &&
            nextExtraction != null &&
            nextExtraction.justLockedTransition &&
            nextPhase != MatchPhase.PREPARATION

        val zonedAgents = state.agents.map { agent ->
            val survivalInc = if (nextPhase == MatchPhase.HUNTING && agent.role == PlayerRole.RUNNER && !agent.captured && !agent.extracted) 1 else 0
            var updatedAgent = agent

            // Pénalité de transition Extraction en mode local/solo (en multi, le ViewModel appelle la RPC serveur).
            if (applyTransitionPenaltyLocally &&
                updatedAgent.role == PlayerRole.RUNNER &&
                !updatedAgent.captured &&
                !updatedAgent.extracted
            ) {
                val tol = if (updatedAgent.isHuman) humanGpsTolerance else 15.0
                val inNewZone = GeoUtils.distanceMeters(
                    nextExtraction!!.activeZoneCenter,
                    updatedAgent.position
                ) <= nextExtraction.zoneRadiusMeters + tol
                if (!inNewZone) {
                    val convert = state.config.extractionPenaltyMode == ExtractionPenaltyMode.CONVERT_TO_HUNTER
                    updatedAgent = if (convert) {
                        updatedAgent.copy(
                            role = PlayerRole.HUNTER,
                            captured = false,
                            wasCaptured = true,
                            outOfZone = false,
                            secretCode = ""
                        )
                    } else {
                        updatedAgent.copy(
                            captured = true,
                            wasCaptured = true,
                            outOfZone = false
                        )
                    }
                    pings.removeAll { it.agentId == updatedAgent.id }
                    if (updatedAgent.isHuman) {
                        humanWasCapturedNow = true
                        lastCapturedIdNow = "human"
                    } else {
                        lastCapturedIdNow = updatedAgent.id
                    }
                    val pMsg = if (convert) {
                        "${updatedAgent.callsign} hors zone à temps : converti en Chasseur !"
                    } else {
                        "${updatedAgent.callsign} hors zone à temps : éliminé !"
                    }
                    events.add(0, makeEvent(nextElapsed, pMsg, EventSeverity.CRITICAL))
                }
            }

            // Validation d'extraction finale en mode local/solo (en multi, le ViewModel appelle la RPC avant mutation).
            if (!remoteGuestMode &&
                !multiplayerAuthoritative &&
                nextExtraction != null &&
                nextExtraction.subPhase == ExtractionSubPhase.FINAL_HOLD &&
                updatedAgent.isHuman &&
                updatedAgent.role == PlayerRole.RUNNER &&
                !updatedAgent.captured &&
                !updatedAgent.extracted
            ) {
                val inFinal = GeoUtils.distanceMeters(
                    nextExtraction.activeZoneCenter,
                    updatedAgent.position
                ) <= nextExtraction.zoneRadiusMeters + humanGpsTolerance
                if (inFinal && nextExtraction.finalHoldProgressSeconds >= nextExtraction.finalHoldTargetSeconds) {
                    updatedAgent = updatedAgent.copy(extracted = true, outOfZone = false)
                    pings.removeAll { it.agentId == updatedAgent.id }
                    events.add(
                        0,
                        makeEvent(
                            nextElapsed,
                            "${updatedAgent.callsign} extrait (+${ManhuntScoring.POINTS_EXTRACTION_SUCCESS} pts) !",
                            EventSeverity.SUCCESS
                        )
                    )
                }
            }

            if (!updatedAgent.isHuman) {
                if (updatedAgent.role == PlayerRole.HUNTER || updatedAgent.captured || updatedAgent.extracted) {
                    pings.removeAll { it.agentId == updatedAgent.id && it.isOutOfZoneAlert }
                    updatedAgent.copy(outOfZone = false)
                } else {
                    updatedAgent.copy(survivalSeconds = updatedAgent.survivalSeconds + survivalInc)
                }
            } else {
                val isActiveRunner = updatedAgent.role == PlayerRole.RUNNER && !updatedAgent.captured && !updatedAgent.extracted
                val oob = isActiveRunner && !isExtractionTransition && !state.config.isInsidePlayBoundary(
                    point = updatedAgent.position,
                    activeCircleRadiusMeters = newRadius,
                    gpsToleranceMeters = humanGpsTolerance,
                    activeCircleCenter = activeCenter
                )
                if (oob && !updatedAgent.outOfZone) {
                    events.add(0, makeEvent(nextElapsed, "Hors zone ! Position révélée aux chasseurs.", EventSeverity.CRITICAL))
                }
                if (oob && nextPhase != MatchPhase.PREPARATION && nextElapsed % 2 == 0) {
                    pings.removeAll { it.agentId == updatedAgent.id && it.isOutOfZoneAlert }
                    pings.add(
                        0,
                        PingMarker(
                            id = "ping_${pingCounter.incrementAndGet()}",
                            agentId = updatedAgent.id,
                            callsign = updatedAgent.callsign,
                            position = updatedAgent.position,
                            emittedAtSecond = nextElapsed,
                            isOutOfZoneAlert = true,
                            avatarData = updatedAgent.avatarData
                        )
                    )
                } else if (!oob) {
                    pings.removeAll { it.agentId == updatedAgent.id && it.isOutOfZoneAlert }
                }
                updatedAgent.copy(
                    outOfZone = oob,
                    survivalSeconds = updatedAgent.survivalSeconds + survivalInc
                )
            }
        }

        val updatedHuman = zonedAgents.firstOrNull { it.isHuman }
        var nearestDist: Double? = null
        var nearestBearing: Double? = null

        if (updatedHuman != null) {
            val oppositeCandidates = if (updatedHuman.role == PlayerRole.RUNNER) {
                zonedAgents.filter { it.role == PlayerRole.HUNTER && (it.position.latitude != 0.0 || it.position.longitude != 0.0) }
            } else {
                zonedAgents.filter { it.role == PlayerRole.RUNNER && !it.captured && !it.extracted && (it.position.latitude != 0.0 || it.position.longitude != 0.0) }
            }
            val closest = oppositeCandidates.minByOrNull { GeoUtils.distanceMeters(updatedHuman.position, it.position) }
            if (closest != null) {
                nearestDist = GeoUtils.distanceMeters(updatedHuman.position, closest.position)
                nearestBearing = GeoUtils.bearingDegrees(updatedHuman.position, closest.position)
            }

            if (nextPhase == MatchPhase.HUNTING && updatedHuman.role == PlayerRole.RUNNER && !updatedHuman.captured && !updatedHuman.extracted) {
                nextSurvivalSeconds += 1
            }

            if (updatedHuman.role == PlayerRole.RUNNER && !updatedHuman.captured && !updatedHuman.extracted && nearestDist != null) {
                if (nearestDist < 55.0) {
                    wasInDanger = true
                } else if (wasInDanger && nearestDist > 100.0) {
                    wasInDanger = false
                    evasions += 1
                    events.add(0, makeEvent(nextElapsed, "Évasion réussie", EventSeverity.SUCCESS))
                }
            }
        }

        val nextState = recomputeScore(
            state.copy(
                phase = nextPhase,
                elapsedSeconds = nextElapsed,
                remainingSeconds = nextRemaining,
                headStartRemainingSeconds = headStartRem,
                nextPingInSeconds = nextPing,
                lastPingWaveTriggeredAtSec = nextPingWaveTriggeredAtSec,
                currentZoneRadiusMeters = newRadius,
                nextZoneRadiusMeters = nextTargetRadius,
                isStormWaveShrinking = stormSnapshot.isShrinkingNow,
                stormNextWaveInSeconds = stormSnapshot.nextWaveInSeconds,
                extractionState = nextExtraction,
                grandHuntState = nextGrandHunt,
                agents = zonedAgents,
                pings = pings.take(16),
                events = events.take(20),
                humanCapturesCount = state.humanCapturesCount,
                humanEvasionsCount = evasions,
                humanSurvivalSeconds = nextSurvivalSeconds,
                humanWasCaptured = humanWasCapturedNow,
                lastCapturedAgentId = lastCapturedIdNow,
                wasInProximityDanger = wasInDanger,
                nearestThreatOrTargetMeters = nearestDist,
                nearestThreatOrTargetBearingDeg = nearestBearing
            )
        )

        return checkWinConditions(nextState)
    }

    private fun checkWinConditions(state: LiveMatchState): LiveMatchState {
        if (state.phase == MatchPhase.FINISHED) return state

        val runners = state.agents.filter { it.role == PlayerRole.RUNNER }
        val activeRunners = runners.filter { !it.captured && !it.extracted }
        val extractedRunnersCount = state.agents.count { it.extracted }
        val hadRunners = runners.isNotEmpty() ||
            state.config.runnerCount > 0 ||
            state.config.lobbyPlayers.any { it.role == PlayerRole.RUNNER } ||
            state.humanCapturesCount > 0

        val outcome: MatchOutcome? = when {
            hadRunners && activeRunners.isEmpty() && extractedRunnersCount > 0 -> MatchOutcome.RUNNERS_WIN
            hadRunners && activeRunners.isEmpty() -> MatchOutcome.HUNTERS_WIN
            state.remainingSeconds <= 0 -> {
                if (state.config.gameMode == GameMode.EXTRACTION) {
                    if (extractedRunnersCount > 0) MatchOutcome.RUNNERS_WIN else MatchOutcome.HUNTERS_WIN
                } else {
                    MatchOutcome.RUNNERS_WIN
                }
            }
            else -> null
        }

        if (outcome == null) return state

        val wasLastRunnerCaptured = state.humanWasLastRunnerCaptured ||
            (outcome == MatchOutcome.HUNTERS_WIN &&
                state.lastCapturedAgentId == "human" &&
                state.initialHumanRole == PlayerRole.RUNNER)

        val finishedBase = state.copy(
            phase = MatchPhase.FINISHED,
            outcome = outcome,
            humanWasLastRunnerCaptured = wasLastRunnerCaptured
        )
        val breakdown = finishedBase.scoreBreakdown
        val bonusParts = buildList {
            if (breakdown.extractionBonus > 0) {
                add("+${breakdown.extractionBonus} pts extraction")
            }
            if (breakdown.victoryBonus > 0) {
                val x2Label = if (breakdown.uncapturedRunnerWinMultiplierApplied) " (×2)" else ""
                add("+${breakdown.victoryBonus} pts victoire$x2Label")
            }
            if (breakdown.lastRunnerCapturedBonus > 0) {
                add("+${breakdown.lastRunnerCapturedBonus} pts dernier fuyard")
            }
        }
        val suffix = if (bonusParts.isNotEmpty()) " (${bonusParts.joinToString(" · ")})" else ""
        val finalEvent = makeEvent(
            state.elapsedSeconds,
            "${outcome.labelFr}$suffix",
            if (finishedBase.didHumanWin) EventSeverity.SUCCESS else EventSeverity.WARNING
        )

        return finishedBase.copy(
            scoreEarned = breakdown.total,
            events = (listOf(finalEvent) + state.events).take(20)
        )
    }

    fun computeStormZoneSnapshot(config: MatchConfig, huntElapsedSeconds: Int): StormZoneSnapshot {
        if (config.boundaryMode != PlayBoundaryMode.CIRCLE || !config.shrinkingZoneEnabled) {
            return StormZoneSnapshot(
                currentRadiusMeters = config.initialRadiusMeters,
                nextTargetRadiusMeters = config.initialRadiusMeters,
                isShrinkingNow = false,
                nextWaveInSeconds = null,
                activeWaveIndex = 0
            )
        }

        val initialR = config.initialRadiusMeters.coerceAtLeast(50.0)
        val minR = config.effectiveStormMinRadiusMeters
        val t = huntElapsedSeconds.coerceAtLeast(0)

        if (initialR <= minR + 0.01) {
            return StormZoneSnapshot(
                currentRadiusMeters = minR,
                nextTargetRadiusMeters = minR,
                isShrinkingNow = false,
                nextWaveInSeconds = null,
                activeWaveIndex = 0
            )
        }

        return when (config.stormShrinkMode) {
            StormShrinkMode.CONTINUOUS -> {
                val huntDuration = (config.durationSeconds - config.headStartSeconds).coerceAtLeast(60)
                val progress = (t.toDouble() / huntDuration.toDouble()).coerceIn(0.0, 1.0)
                val currentR = (initialR - (initialR - minR) * progress).coerceAtLeast(minR)
                val futureProgress = ((t + STORM_WAVE_SHRINK_DURATION_SECONDS).toDouble() / huntDuration.toDouble())
                    .coerceIn(0.0, 1.0)
                val nextTargetR = (initialR - (initialR - minR) * futureProgress).coerceAtLeast(minR)
                StormZoneSnapshot(
                    currentRadiusMeters = currentR,
                    nextTargetRadiusMeters = nextTargetR,
                    isShrinkingNow = t > 0 && currentR > minR + 0.5,
                    nextWaveInSeconds = null,
                    activeWaveIndex = if (t > 0) 1 else 0
                )
            }

            StormShrinkMode.WAVES -> {
                val waitDuration = config.stormWaveIntervalSeconds.coerceAtLeast(30)
                val cycleDuration = waitDuration + STORM_WAVE_SHRINK_DURATION_SECONDS
                val shrinkFraction = config.stormShrinkPercentPerWave.coerceIn(5, 30) / 100.0

                fun radiusAfterWaves(waveCount: Int): Double {
                    var r = initialR
                    repeat(waveCount.coerceAtLeast(0)) {
                        r = max(minR, r * (1.0 - shrinkFraction))
                    }
                    return r
                }

                val completedWaves = t / cycleDuration
                val offsetInCycle = t % cycleDuration
                val radiusAtCycleStart = radiusAfterWaves(completedWaves)
                val nextWaveTargetRadius = radiusAfterWaves(completedWaves + 1)

                if (radiusAtCycleStart <= minR + 0.01) {
                    StormZoneSnapshot(
                        currentRadiusMeters = minR,
                        nextTargetRadiusMeters = minR,
                        isShrinkingNow = false,
                        nextWaveInSeconds = null,
                        activeWaveIndex = completedWaves
                    )
                } else if (offsetInCycle < waitDuration) {
                    StormZoneSnapshot(
                        currentRadiusMeters = radiusAtCycleStart,
                        nextTargetRadiusMeters = nextWaveTargetRadius,
                        isShrinkingNow = false,
                        nextWaveInSeconds = if (nextWaveTargetRadius < radiusAtCycleStart - 0.5) {
                            waitDuration - offsetInCycle
                        } else {
                            null
                        },
                        activeWaveIndex = completedWaves
                    )
                } else {
                    val shrinkElapsed = offsetInCycle - waitDuration
                    val shrinkProgress = shrinkElapsed.toDouble() / STORM_WAVE_SHRINK_DURATION_SECONDS.toDouble()
                    val currentR = (radiusAtCycleStart + (nextWaveTargetRadius - radiusAtCycleStart) * shrinkProgress)
                        .coerceAtLeast(minR)
                    StormZoneSnapshot(
                        currentRadiusMeters = currentR,
                        nextTargetRadiusMeters = nextWaveTargetRadius,
                        isShrinkingNow = true,
                        nextWaveInSeconds = STORM_WAVE_SHRINK_DURATION_SECONDS - shrinkElapsed,
                        activeWaveIndex = completedWaves + 1
                    )
                }
            }
        }
    }

    companion object {
        const val STORM_WAVE_SHRINK_DURATION_SECONDS = 60
    }

    fun mergeRemotePlayers(
        state: LiveMatchState,
        localPlayerId: String,
        remotePlayers: List<RemoteAgentSync>,
        serverLastCapturedPlayerId: String? = null
    ): LiveMatchState {
        if (state.phase == MatchPhase.FINISHED || remotePlayers.isEmpty()) return state

        val currentById = state.agents.associateBy { it.id }
        val mergedAgents = mutableListOf<AgentState>()
        val myRemote = remotePlayers.firstOrNull { it.id == localPlayerId }

        val existingHuman = state.humanAgent
        val humanWasActiveRunnerBefore = existingHuman != null &&
            existingHuman.role == PlayerRole.RUNNER && !existingHuman.captured && !existingHuman.extracted
        var humanJustCaptured = false

        if (existingHuman != null) {
            val updatedHuman = if (myRemote != null) {
                val nowCapturedOrConverted = myRemote.captured ||
                    (humanWasActiveRunnerBefore && myRemote.role == PlayerRole.HUNTER)
                if (humanWasActiveRunnerBefore && nowCapturedOrConverted) {
                    humanJustCaptured = true
                }
                val isExtractedNow = existingHuman.extracted || myRemote.extracted
                existingHuman.copy(
                    role = myRemote.role,
                    captured = myRemote.captured,
                    extracted = isExtractedNow,
                    wasCaptured = existingHuman.wasCaptured || myRemote.captured || nowCapturedOrConverted,
                    outOfZone = if (myRemote.role == PlayerRole.RUNNER && !myRemote.captured && !isExtractedNow) existingHuman.outOfZone else false,
                    secretCode = myRemote.secretCode.ifBlank { existingHuman.secretCode },
                    avatarData = myRemote.avatarData ?: existingHuman.avatarData
                )
            } else {
                existingHuman
            }
            mergedAgents += updatedHuman
        }

        val currentHuntElapsed = (state.elapsedSeconds - state.config.headStartSeconds).coerceAtLeast(0)
        remotePlayers.filter { it.id != localPlayerId }.forEach { rp ->
            val prev = currentById[rp.id]
            val trail = if (prev != null && GeoUtils.distanceMeters(prev.position, rp.position) >= 2.0) {
                (prev.trail + rp.position).takeLast(35)
            } else {
                prev?.trail ?: listOf(rp.position)
            }
            val resolvedInitialRole = prev?.initialRole
                ?: state.config.lobbyPlayers.firstOrNull { it.id == rp.id }?.role
                ?: rp.role
            val convertedToHunter = resolvedInitialRole == PlayerRole.RUNNER && rp.role == PlayerRole.HUNTER
            val wasCapturedFlag = (prev?.wasCaptured == true) || rp.captured || convertedToHunter
            val isExtractedNow = (prev?.extracted == true) || rp.extracted
            val survivalSec = if (rp.role == PlayerRole.RUNNER && !rp.captured && !isExtractedNow) {
                maxOf(prev?.survivalSeconds ?: 0, currentHuntElapsed)
            } else {
                prev?.survivalSeconds ?: 0
            }
            mergedAgents += AgentState(
                id = rp.id,
                callsign = rp.callsign,
                role = rp.role,
                isHuman = false,
                position = rp.position,
                bearingDeg = rp.bearingDeg,
                captured = rp.captured,
                extracted = isExtractedNow,
                outOfZone = rp.role == PlayerRole.RUNNER && !rp.captured && !isExtractedNow && rp.outOfZone,
                trail = trail,
                secretCode = rp.secretCode,
                avatarData = rp.avatarData ?: prev?.avatarData,
                initialRole = resolvedInitialRole,
                survivalSeconds = survivalSec,
                capturesCount = prev?.capturesCount ?: 0,
                wasCaptured = wasCapturedFlag
            )
        }

        val mergedAvatarById = mergedAgents.associate { it.id to it.avatarData }
        val updatedPings = mutableListOf<PingMarker>()
        val isGrandHunt = state.config.gameMode == GameMode.GRAND_HUNT
        val isGrandHuntFinalLive = state.isGrandHuntFinalLive
        val activeBlurMeters = if (isGrandHunt && !isGrandHuntFinalLive) {
            state.grandHuntState?.currentBlurRadiusMeters ?: 0.0
        } else {
            0.0
        }

        remotePlayers.forEach { rp ->
            val agentId = if (rp.id == localPlayerId) "human" else rp.id
            val resolvedAvatar = rp.avatarData ?: mergedAvatarById[agentId]
            if (rp.role == PlayerRole.RUNNER && !rp.captured && !rp.extracted) {
                val pingPos = rp.lastPingPosition
                val pingSec = rp.lastPingAtSec
                if (pingPos != null && pingSec != null && !isGrandHuntFinalLive) {
                    val displayedPingPos = if (activeBlurMeters >= 5.0) {
                        GrandHuntSolver.computeBlurredPingCenter(
                            truePosition = pingPos,
                            blurRadiusMeters = activeBlurMeters,
                            modeSeed = state.config.modeSeed,
                            runnerId = rp.id,
                            waveTimestampSec = pingSec
                        )
                    } else {
                        pingPos
                    }
                    updatedPings += PingMarker(
                        id = "ping_remote_${agentId}_$pingSec",
                        agentId = agentId,
                        callsign = rp.callsign,
                        position = displayedPingPos,
                        emittedAtSecond = pingSec,
                        isOutOfZoneAlert = false,
                        avatarData = resolvedAvatar,
                        blurRadiusMeters = activeBlurMeters
                    )
                }
                if (rp.outOfZone && state.phase != MatchPhase.PREPARATION) {
                    updatedPings += PingMarker(
                        id = "oob_remote_$agentId",
                        agentId = agentId,
                        callsign = rp.callsign,
                        position = rp.position,
                        emittedAtSecond = state.elapsedSeconds,
                        isOutOfZoneAlert = true,
                        avatarData = resolvedAvatar
                    )
                }
            }
        }

        val remainingActiveRunners = mergedAgents.count { it.role == PlayerRole.RUNNER && !it.captured && !it.extracted }
        val normalizedServerLastCaptured = serverLastCapturedPlayerId?.takeIf { it.isNotBlank() }?.let {
            if (it == localPlayerId) "human" else it
        }
        val resolvedLastCapturedId = when {
            normalizedServerLastCaptured != null -> normalizedServerLastCaptured
            humanJustCaptured -> "human"
            else -> state.lastCapturedAgentId
        }
        val humanWasCapturedNow = state.humanWasCaptured || humanJustCaptured || (myRemote?.captured == true)
        val humanWasLastRunnerCapturedNow = state.humanWasLastRunnerCaptured ||
            (remainingActiveRunners == 0 &&
                mergedAgents.none { it.extracted } &&
                resolvedLastCapturedId == "human" &&
                state.initialHumanRole == PlayerRole.RUNNER)

        val merged = recomputeScore(
            state.copy(
                agents = mergedAgents,
                pings = if (updatedPings.isNotEmpty() || !state.config.isHost || isGrandHuntFinalLive) updatedPings else state.pings,
                humanWasCaptured = humanWasCapturedNow,
                lastCapturedAgentId = resolvedLastCapturedId,
                humanWasLastRunnerCaptured = humanWasLastRunnerCapturedNow
            )
        )
        return checkWinConditions(merged)
    }

    fun syncClockWithServer(
        state: LiveMatchState,
        serverStatus: String,
        serverOutcome: MatchOutcome?,
        serverElapsedSeconds: Int,
        localPlayerId: String? = null,
        serverLastCapturedPlayerId: String? = null
    ): LiveMatchState {
        val clampedElapsed = serverElapsedSeconds.coerceIn(0, state.config.durationSeconds)
        val remaining = (state.config.durationSeconds - clampedElapsed).coerceAtLeast(0)
        val normalizedServerLastCaptured = serverLastCapturedPlayerId?.takeIf { it.isNotBlank() }?.let {
            if (localPlayerId != null && it == localPlayerId) "human" else it
        } ?: state.lastCapturedAgentId

        val human = state.humanAgent
        val isActiveRunnerNow = human != null && human.role == PlayerRole.RUNNER && !human.captured && !human.extracted
        val huntElapsed = (clampedElapsed - state.config.headStartSeconds).coerceAtLeast(0)

        if (serverStatus == "FINISHED" || serverStatus == "ABORTED") {
            val resolvedOutcome = serverOutcome ?: state.outcome ?: MatchOutcome.ABORTED
            val finalRemaining = if (resolvedOutcome == MatchOutcome.RUNNERS_WIN || clampedElapsed >= state.config.durationSeconds) {
                0
            } else {
                remaining
            }
            val finalElapsed = maxOf(state.elapsedSeconds, clampedElapsed).coerceAtMost(state.config.durationSeconds)
            val targetHuntElapsed = if (resolvedOutcome == MatchOutcome.RUNNERS_WIN && state.config.gameMode != GameMode.EXTRACTION) {
                (state.config.durationSeconds - state.config.headStartSeconds).coerceAtLeast(0)
            } else {
                (finalElapsed - state.config.headStartSeconds).coerceAtLeast(0)
            }
            val finalSurvivalSeconds = if (isActiveRunnerNow) {
                maxOf(state.humanSurvivalSeconds, targetHuntElapsed)
            } else {
                state.humanSurvivalSeconds
            }
            val syncedFinalAgents = state.agents.map { agent ->
                if (agent.role == PlayerRole.RUNNER && !agent.captured && !agent.extracted) {
                    agent.copy(survivalSeconds = maxOf(agent.survivalSeconds, targetHuntElapsed))
                } else {
                    agent
                }
            }
            val wasLastCaptured = state.humanWasLastRunnerCaptured ||
                (resolvedOutcome == MatchOutcome.HUNTERS_WIN &&
                    normalizedServerLastCaptured == "human" &&
                    state.initialHumanRole == PlayerRole.RUNNER)
            val finishedBase = state.copy(
                phase = MatchPhase.FINISHED,
                outcome = resolvedOutcome,
                elapsedSeconds = finalElapsed,
                remainingSeconds = finalRemaining,
                headStartRemainingSeconds = 0,
                agents = syncedFinalAgents,
                humanSurvivalSeconds = finalSurvivalSeconds,
                lastCapturedAgentId = normalizedServerLastCaptured,
                humanWasLastRunnerCaptured = wasLastCaptured
            )
            return recomputeScore(finishedBase)
        }
        if (state.phase == MatchPhase.FINISHED || serverStatus == "LOBBY") return state
        val headStartRemaining = if (serverStatus == "HUNTING") {
            0
        } else {
            (state.config.headStartSeconds - clampedElapsed).coerceAtLeast(0)
        }
        val syncedPhase = if (headStartRemaining > 0 && serverStatus == "PREPARATION") {
            MatchPhase.PREPARATION
        } else {
            MatchPhase.HUNTING
        }

        val stormSnapshot = if (state.config.gameMode == GameMode.STORM &&
            state.config.boundaryMode == PlayBoundaryMode.CIRCLE &&
            state.config.shrinkingZoneEnabled &&
            syncedPhase != MatchPhase.PREPARATION
        ) {
            computeStormZoneSnapshot(state.config, huntElapsed)
        } else {
            computeStormZoneSnapshot(state.config, 0)
        }
        val humanGpsTolerance = state.lastHumanGpsAccuracyMeters.toDouble().coerceIn(0.0, 50.0)
        val syncedExtraction = if (state.config.gameMode == GameMode.EXTRACTION) {
            val resolvedZones = ExtractionSolver.resolveZones(state.config)
            val finalCenter = resolvedZones.lastOrNull() ?: state.config.center
            val inFinal = isActiveRunnerNow && human != null &&
                GeoUtils.distanceMeters(human.position, finalCenter) <= state.config.extractionZoneRadiusMeters + humanGpsTolerance
            ExtractionSolver.computeState(
                config = state.config,
                huntElapsedSeconds = if (syncedPhase == MatchPhase.PREPARATION) 0 else huntElapsed,
                previousState = state.extractionState,
                isHumanInsideFinalZone = inFinal,
                incrementFinalHold = false
            )
        } else {
            null
        }
        val syncedGrandHunt = if (state.config.gameMode == GameMode.GRAND_HUNT) {
            GrandHuntSolver.computeState(
                config = state.config,
                huntElapsedSeconds = if (syncedPhase == MatchPhase.PREPARATION) 0 else huntElapsed,
                remainingSeconds = remaining,
                nextPingInSeconds = state.nextPingInSeconds
            )
        } else {
            null
        }

        val pingInterval = (syncedGrandHunt?.currentPingIntervalSeconds ?: state.config.pingIntervalSeconds).coerceAtLeast(1)
        val syncedNextPing = when {
            syncedGrandHunt?.isFinalLivePhase == true -> 0
            syncedPhase == MatchPhase.PREPARATION -> pingInterval
            syncedGrandHunt != null -> {
                if (state.phase == MatchPhase.PREPARATION) {
                    pingInterval
                } else {
                    val elapsedDelta = (clampedElapsed - state.elapsedSeconds).coerceAtLeast(0)
                    (state.nextPingInSeconds - elapsedDelta).coerceIn(1, pingInterval)
                }
            }
            else -> {
                val mod = huntElapsed % pingInterval
                if (mod == 0 && huntElapsed > 0) pingInterval else pingInterval - mod
            }
        }

        val activeCenter = syncedExtraction?.activeZoneCenter ?: state.config.center
        val updatedRadius = syncedExtraction?.zoneRadiusMeters ?: stormSnapshot.currentRadiusMeters
        val updatedNextRadius = syncedExtraction?.zoneRadiusMeters ?: stormSnapshot.nextTargetRadiusMeters
        val isExtractionTransition = syncedExtraction?.subPhase == ExtractionSubPhase.TRANSITION

        val syncedSurvivalSeconds = if (syncedPhase == MatchPhase.HUNTING && isActiveRunnerNow) {
            maxOf(state.humanSurvivalSeconds, huntElapsed)
        } else {
            state.humanSurvivalSeconds
        }
        val syncedAgents = state.agents.map { agent ->
            val updatedSurvival = if (syncedPhase == MatchPhase.HUNTING && agent.role == PlayerRole.RUNNER && !agent.captured && !agent.extracted) {
                maxOf(agent.survivalSeconds, huntElapsed)
            } else {
                agent.survivalSeconds
            }
            if (agent.isHuman) {
                val oob = agent.role == PlayerRole.RUNNER && !agent.captured && !agent.extracted &&
                    !isExtractionTransition &&
                    !state.config.isInsidePlayBoundary(
                        point = agent.position,
                        activeCircleRadiusMeters = updatedRadius,
                        gpsToleranceMeters = humanGpsTolerance,
                        activeCircleCenter = activeCenter
                    )
                agent.copy(survivalSeconds = updatedSurvival, outOfZone = oob)
            } else {
                agent.copy(survivalSeconds = updatedSurvival)
            }
        }

        val updated = recomputeScore(
            state.copy(
                phase = syncedPhase,
                elapsedSeconds = clampedElapsed,
                remainingSeconds = remaining,
                headStartRemainingSeconds = headStartRemaining,
                nextPingInSeconds = syncedNextPing,
                currentZoneRadiusMeters = updatedRadius,
                nextZoneRadiusMeters = updatedNextRadius,
                isStormWaveShrinking = stormSnapshot.isShrinkingNow,
                stormNextWaveInSeconds = stormSnapshot.nextWaveInSeconds,
                extractionState = syncedExtraction,
                grandHuntState = syncedGrandHunt,
                agents = syncedAgents,
                humanSurvivalSeconds = syncedSurvivalSeconds,
                lastCapturedAgentId = normalizedServerLastCaptured
            )
        )
        return checkWinConditions(updated)
    }

    private fun makeEvent(sec: Int, msg: String, severity: EventSeverity): TacticalEvent {
        return TacticalEvent(
            id = "ev_${eventCounter.incrementAndGet()}",
            timestampSec = sec,
            messageFr = msg,
            severity = severity
        )
    }
}

data class StormZoneSnapshot(
    val currentRadiusMeters: Double,
    val nextTargetRadiusMeters: Double,
    val isShrinkingNow: Boolean,
    val nextWaveInSeconds: Int?,
    val activeWaveIndex: Int
)

data class RemoteAgentSync(
    val id: String,
    val callsign: String,
    val role: PlayerRole,
    val position: GeoPoint,
    val bearingDeg: Double,
    val captured: Boolean,
    val outOfZone: Boolean,
    val lastPingPosition: GeoPoint? = null,
    val lastPingAtSec: Int? = null,
    val secretCode: String = "",
    val avatarData: String? = null,
    val extracted: Boolean = false
)
