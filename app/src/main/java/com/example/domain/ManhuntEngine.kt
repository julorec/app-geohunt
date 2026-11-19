package com.example.domain

import kotlin.math.max
import kotlin.random.Random

class ManhuntEngine {

    private var eventCounter = 0
    private var pingCounter = 0

    fun createInitialMatch(
        config: MatchConfig,
        random: Random = Random.Default
    ): LiveMatchState {
        eventCounter = 0
        pingCounter = 0

        val normalizedBoundaryMode = if (config.shrinkingZoneEnabled) PlayBoundaryMode.CIRCLE else config.boundaryMode
        val effectiveCenter = if (normalizedBoundaryMode == PlayBoundaryMode.POLYGON && config.boundaryPolygon.size >= 3) {
            GeoUtils.polygonCentroid(config.boundaryPolygon)
        } else {
            config.center
        }
        val normalizedConfig = config.copy(
            center = effectiveCenter,
            boundaryMode = normalizedBoundaryMode,
            shrinkingZoneEnabled = config.shrinkingZoneEnabled,
            capturedBecomesHunter = if (config.shrinkingZoneEnabled) false else config.capturedBecomesHunter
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

        val introMsg = if (normalizedConfig.headStartSeconds > 0) {
            val headStartLabel = if (normalizedConfig.headStartSeconds >= 60) {
                GeoUtils.formatDuration(normalizedConfig.headStartSeconds)
            } else {
                "${normalizedConfig.headStartSeconds}s"
            }
            "Départ : $headStartLabel d'avance pour les fuyards."
        } else {
            "La chasse commence !"
        }

        val initialEvents = mutableListOf(makeEvent(0, introMsg, EventSeverity.INFO))
        val initialHumanRole = agents.firstOrNull { it.isHuman }?.role ?: normalizedConfig.playerRole

        return LiveMatchState(
            config = normalizedConfig,
            phase = if (normalizedConfig.headStartSeconds > 0) MatchPhase.PREPARATION else MatchPhase.HUNTING,
            elapsedSeconds = 0,
            remainingSeconds = normalizedConfig.durationSeconds,
            headStartRemainingSeconds = normalizedConfig.headStartSeconds,
            nextPingInSeconds = normalizedConfig.pingIntervalSeconds,
            currentZoneRadiusMeters = normalizedConfig.initialRadiusMeters,
            nextZoneRadiusMeters = computeTargetZoneRadius(normalizedConfig, normalizedConfig.durationSeconds),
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
        if (state.phase == MatchPhase.FINISHED) return state
        val human = state.humanAgent ?: return state
        val rawMovedDist = GeoUtils.distanceMeters(human.position, newPosition)

        val isInitialGpsSnap = human.trail.size <= 1 && state.humanDistanceMeters == 0.0 && rawMovedDist > 250.0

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
        // Seuls les fuyards actifs peuvent être révélés hors zone (jamais les chasseurs).
        val isActiveRunner = human.role == PlayerRole.RUNNER && !human.captured
        val oob = isActiveRunner && !state.config.isInsidePlayBoundary(
            point = stabilizedPos,
            activeCircleRadiusMeters = state.currentZoneRadiusMeters,
            gpsToleranceMeters = gpsTolerance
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
            it.role == PlayerRole.RUNNER && !it.captured && it.secretCode == cleanCode
        } ?: return state to "Code secret incorrect ou fuyard déjà attrapé."

        val capturePts = ManhuntScoring.POINTS_PER_CAPTURE
        val converted = state.config.capturedBecomesHunter

        val updatedAgents = state.agents.map { agent ->
            when {
                agent.id == targetRunner.id && !agent.captured -> {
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
        var code: String
        do {
            code = random.nextInt(1000, 10000).toString()
        } while (!used.add(code))
        return code
    }

    fun tick(
        state: LiveMatchState,
        random: Random = Random.Default,
        remoteGuestMode: Boolean = false
    ): LiveMatchState {
        if (state.phase == MatchPhase.FINISHED) return state

        val nextElapsed = state.elapsedSeconds + 1
        val nextRemaining = (state.remainingSeconds - 1).coerceAtLeast(0)
        val events = state.events.toMutableList()
        val pings = state.pings.toMutableList()
        var nextSurvivalSeconds = state.humanSurvivalSeconds
        var evasions = state.humanEvasionsCount
        var wasInDanger = state.wasInProximityDanger

        var nextPhase = state.phase
        var headStartRem = state.headStartRemainingSeconds

        if (state.phase == MatchPhase.PREPARATION) {
            headStartRem = (headStartRem - 1).coerceAtLeast(0)
            if (headStartRem == 0) {
                nextPhase = MatchPhase.HUNTING
                events.add(0, makeEvent(nextElapsed, "Les chasseurs sont libérés !", EventSeverity.CRITICAL))
            }
        }

        val newRadius = if (state.config.boundaryMode == PlayBoundaryMode.CIRCLE &&
            state.config.shrinkingZoneEnabled &&
            nextPhase != MatchPhase.PREPARATION
        ) {
            computeTargetZoneRadius(state.config, nextRemaining)
        } else {
            state.currentZoneRadiusMeters
        }
        val nextTargetRadius = if (state.config.boundaryMode == PlayBoundaryMode.CIRCLE &&
            state.config.shrinkingZoneEnabled
        ) {
            computeTargetZoneRadius(state.config, (nextRemaining - 60).coerceAtLeast(0))
        } else {
            state.config.initialRadiusMeters
        }

        var nextPing = state.nextPingInSeconds
        if (nextPhase != MatchPhase.PREPARATION) {
            nextPing -= 1
            if (nextPing <= 0) {
                nextPing = state.config.pingIntervalSeconds
                if (!remoteGuestMode) {
                    pings.removeAll { !it.isOutOfZoneAlert }
                    val activeRunners = state.agents.filter {
                        it.role == PlayerRole.RUNNER && !it.captured &&
                            (it.position.latitude != 0.0 || it.position.longitude != 0.0)
                    }
                    var emittedCount = 0
                    activeRunners.forEach { runner ->
                        emittedCount++
                        pings.add(
                            PingMarker(
                                id = "ping_${++pingCounter}",
                                agentId = runner.id,
                                callsign = runner.callsign,
                                position = runner.position,
                                emittedAtSecond = nextElapsed,
                                avatarData = runner.avatarData
                            )
                        )
                    }
                    if (emittedCount > 0) {
                        events.add(0, makeEvent(nextElapsed, "Ping GPS : $emittedCount fuyard(s) localisé(s).", EventSeverity.WARNING))
                    }
                }
            }
        }

        val humanGpsTolerance = state.lastHumanGpsAccuracyMeters.toDouble().coerceIn(0.0, 50.0)
        val zonedAgents = state.agents.map { agent ->
            val survivalInc = if (nextPhase == MatchPhase.HUNTING && agent.role == PlayerRole.RUNNER && !agent.captured) 1 else 0
            if (!agent.isHuman) {
                if (agent.role == PlayerRole.HUNTER || agent.captured) {
                    pings.removeAll { it.agentId == agent.id && it.isOutOfZoneAlert }
                    agent.copy(outOfZone = false)
                } else {
                    agent.copy(survivalSeconds = agent.survivalSeconds + survivalInc)
                }
            } else {
                // Les chasseurs ne sont jamais révélés lorsqu'ils sortent de la zone.
                val isActiveRunner = agent.role == PlayerRole.RUNNER && !agent.captured
                val oob = isActiveRunner && !state.config.isInsidePlayBoundary(agent.position, newRadius, humanGpsTolerance)
                if (oob && !agent.outOfZone) {
                    events.add(0, makeEvent(nextElapsed, "Hors zone ! Position révélée aux chasseurs.", EventSeverity.CRITICAL))
                }
                if (oob && nextPhase != MatchPhase.PREPARATION && nextElapsed % 2 == 0) {
                    pings.removeAll { it.agentId == agent.id && it.isOutOfZoneAlert }
                    pings.add(
                        0,
                        PingMarker(
                            id = "ping_${++pingCounter}",
                            agentId = agent.id,
                            callsign = agent.callsign,
                            position = agent.position,
                            emittedAtSecond = nextElapsed,
                            isOutOfZoneAlert = true,
                            avatarData = agent.avatarData
                        )
                    )
                } else if (!oob) {
                    pings.removeAll { it.agentId == agent.id && it.isOutOfZoneAlert }
                }
                agent.copy(
                    outOfZone = oob,
                    survivalSeconds = agent.survivalSeconds + survivalInc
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
                zonedAgents.filter { it.role == PlayerRole.RUNNER && !it.captured && (it.position.latitude != 0.0 || it.position.longitude != 0.0) }
            }
            val closest = oppositeCandidates.minByOrNull { GeoUtils.distanceMeters(updatedHuman.position, it.position) }
            if (closest != null) {
                nearestDist = GeoUtils.distanceMeters(updatedHuman.position, closest.position)
                nearestBearing = GeoUtils.bearingDegrees(updatedHuman.position, closest.position)
            }

            if (nextPhase == MatchPhase.HUNTING && updatedHuman.role == PlayerRole.RUNNER && !updatedHuman.captured) {
                nextSurvivalSeconds += 1
            }

            if (updatedHuman.role == PlayerRole.RUNNER && !updatedHuman.captured && nearestDist != null) {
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
                currentZoneRadiusMeters = newRadius,
                nextZoneRadiusMeters = nextTargetRadius,
                agents = zonedAgents,
                pings = pings.take(16),
                events = events.take(20),
                humanCapturesCount = state.humanCapturesCount,
                humanEvasionsCount = evasions,
                humanSurvivalSeconds = nextSurvivalSeconds,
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
        val activeRunners = runners.filter { !it.captured }
        val hadRunners = runners.isNotEmpty() ||
            state.config.runnerCount > 0 ||
            state.config.lobbyPlayers.any { it.role == PlayerRole.RUNNER } ||
            state.humanCapturesCount > 0

        val outcome: MatchOutcome? = when {
            hadRunners && activeRunners.isEmpty() -> MatchOutcome.HUNTERS_WIN
            state.remainingSeconds <= 0 -> MatchOutcome.RUNNERS_WIN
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

    private fun computeTargetZoneRadius(config: MatchConfig, remainingSeconds: Int): Double {
        if (config.boundaryMode != PlayBoundaryMode.CIRCLE || !config.shrinkingZoneEnabled || config.durationSeconds <= 0) {
            return config.initialRadiusMeters
        }
        val progress = 1.0 - (remainingSeconds.toDouble() / config.durationSeconds.toDouble()).coerceIn(0.0, 1.0)
        val minRadius = max(110.0, config.initialRadiusMeters * 0.22)
        val factor = when {
            progress < 0.25 -> 1.0
            progress < 0.50 -> 1.0 - ((progress - 0.25) / 0.25) * 0.30
            progress < 0.75 -> 0.70 - ((progress - 0.50) / 0.25) * 0.30
            else -> 0.40 - ((progress - 0.75) / 0.25) * (0.40 - (minRadius / config.initialRadiusMeters))
        }
        return (config.initialRadiusMeters * factor).coerceAtLeast(minRadius)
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
            existingHuman.role == PlayerRole.RUNNER && !existingHuman.captured
        var humanJustCaptured = false

        if (existingHuman != null) {
            val updatedHuman = if (myRemote != null) {
                val nowCapturedOrConverted = myRemote.captured ||
                    (humanWasActiveRunnerBefore && myRemote.role == PlayerRole.HUNTER)
                if (humanWasActiveRunnerBefore && nowCapturedOrConverted) {
                    humanJustCaptured = true
                }
                existingHuman.copy(
                    role = myRemote.role,
                    captured = myRemote.captured,
                    wasCaptured = existingHuman.wasCaptured || myRemote.captured || nowCapturedOrConverted,
                    outOfZone = if (myRemote.role == PlayerRole.RUNNER && !myRemote.captured) existingHuman.outOfZone else false,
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
            val survivalSec = if (rp.role == PlayerRole.RUNNER && !rp.captured) {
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
                outOfZone = rp.role == PlayerRole.RUNNER && !rp.captured && rp.outOfZone,
                trail = trail,
                secretCode = rp.secretCode,
                avatarData = rp.avatarData ?: prev?.avatarData,
                initialRole = resolvedInitialRole,
                survivalSeconds = survivalSec,
                capturesCount = prev?.capturesCount ?: 0,
                wasCaptured = wasCapturedFlag
            )
        }

        val updatedPings = mutableListOf<PingMarker>()
        remotePlayers.forEach { rp ->
            val agentId = if (rp.id == localPlayerId) "human" else rp.id
            if (rp.role == PlayerRole.RUNNER && !rp.captured) {
                val pingPos = rp.lastPingPosition
                val pingSec = rp.lastPingAtSec
                if (pingPos != null && pingSec != null) {
                    updatedPings += PingMarker(
                        id = "ping_remote_${agentId}_$pingSec",
                        agentId = agentId,
                        callsign = rp.callsign,
                        position = pingPos,
                        emittedAtSecond = pingSec,
                        isOutOfZoneAlert = false,
                        avatarData = rp.avatarData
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
                        avatarData = rp.avatarData
                    )
                }
            }
        }

        val remainingActiveRunners = mergedAgents.count { it.role == PlayerRole.RUNNER && !it.captured }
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
                resolvedLastCapturedId == "human" &&
                state.initialHumanRole == PlayerRole.RUNNER)

        val merged = recomputeScore(
            state.copy(
                agents = mergedAgents,
                pings = if (updatedPings.isNotEmpty() || !state.config.isHost) updatedPings else state.pings,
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
        val isActiveRunnerNow = human != null && human.role == PlayerRole.RUNNER && !human.captured
        val huntElapsed = (clampedElapsed - state.config.headStartSeconds).coerceAtLeast(0)

        if (serverStatus == "FINISHED" || serverStatus == "ABORTED") {
            val resolvedOutcome = serverOutcome ?: state.outcome ?: MatchOutcome.ABORTED
            val finalRemaining = if (resolvedOutcome == MatchOutcome.RUNNERS_WIN || clampedElapsed >= state.config.durationSeconds) {
                0
            } else {
                remaining
            }
            val finalElapsed = maxOf(state.elapsedSeconds, clampedElapsed).coerceAtMost(state.config.durationSeconds)
            val targetHuntElapsed = if (resolvedOutcome == MatchOutcome.RUNNERS_WIN) {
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
                if (agent.role == PlayerRole.RUNNER && !agent.captured) {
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
        val pingInterval = state.config.pingIntervalSeconds.coerceAtLeast(1)
        val syncedNextPing = if (syncedPhase == MatchPhase.PREPARATION) {
            pingInterval
        } else {
            val mod = huntElapsed % pingInterval
            if (mod == 0 && huntElapsed > 0) pingInterval else pingInterval - mod
        }

        val updatedRadius = if (state.config.boundaryMode == PlayBoundaryMode.CIRCLE &&
            state.config.shrinkingZoneEnabled &&
            syncedPhase != MatchPhase.PREPARATION
        ) {
            computeTargetZoneRadius(state.config, remaining)
        } else {
            state.currentZoneRadiusMeters
        }
        val updatedNextRadius = if (state.config.boundaryMode == PlayBoundaryMode.CIRCLE &&
            state.config.shrinkingZoneEnabled
        ) {
            computeTargetZoneRadius(state.config, (remaining - 60).coerceAtLeast(0))
        } else {
            state.config.initialRadiusMeters
        }

        val syncedSurvivalSeconds = if (syncedPhase == MatchPhase.HUNTING && isActiveRunnerNow) {
            maxOf(state.humanSurvivalSeconds, huntElapsed)
        } else {
            state.humanSurvivalSeconds
        }
        val syncedAgents = if (syncedPhase == MatchPhase.HUNTING) {
            state.agents.map { agent ->
                if (agent.role == PlayerRole.RUNNER && !agent.captured) {
                    agent.copy(survivalSeconds = maxOf(agent.survivalSeconds, huntElapsed))
                } else {
                    agent
                }
            }
        } else {
            state.agents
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
                agents = syncedAgents,
                humanSurvivalSeconds = syncedSurvivalSeconds,
                lastCapturedAgentId = normalizedServerLastCaptured
            )
        )
        return checkWinConditions(updated)
    }

    private fun makeEvent(sec: Int, msg: String, severity: EventSeverity): TacticalEvent {
        return TacticalEvent(
            id = "ev_${++eventCounter}",
            timestampSec = sec,
            messageFr = msg,
            severity = severity
        )
    }
}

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
    val avatarData: String? = null
)
