package com.example

import com.example.domain.GeoPoint
import com.example.domain.GeoUtils
import com.example.domain.LobbyPlayer
import com.example.domain.ManhuntEngine
import com.example.domain.MatchConfig
import com.example.domain.MatchPhase
import com.example.domain.MatchQrCodec
import com.example.domain.MatchOutcome
import com.example.domain.PlayBoundaryMode
import com.example.domain.PlayerRole
import com.example.domain.StormShrinkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ManhuntEngineTest {

    private fun twoPlayerRoster(humanRole: PlayerRole): List<LobbyPlayer> {
        val otherRole = if (humanRole == PlayerRole.RUNNER) PlayerRole.HUNTER else PlayerRole.RUNNER
        return listOf(
            LobbyPlayer(id = "human", callsign = "Moi", role = humanRole, isHuman = true, isHost = true),
            LobbyPlayer(id = "peer_1", callsign = "Joueur-2", role = otherRole, isHuman = true, isHost = false)
        )
    }

    @Test
    fun noZoneModeNeverTriggersOutOfZoneReveal() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val config = MatchConfig(
            center = center,
            playerRole = PlayerRole.RUNNER,
            lobbyPlayers = twoPlayerRoster(PlayerRole.RUNNER),
            boundaryMode = PlayBoundaryMode.NONE,
            headStartSeconds = 0,
            pingIntervalSeconds = 60,
            hunterCount = 1,
            runnerCount = 1
        )
        var state = engine.createInitialMatch(config, random = Random(42))
        assertEquals(2, state.agents.size)
        val farPoint = GeoUtils.offsetPoint(center, 2500.0, 90.0)
        state = engine.updateHumanPosition(state, farPoint)
        repeat(4) {
            state = engine.tick(state, Random(42))
        }
        assertFalse("In NONE mode, runner must never be marked outOfZone", state.humanAgent?.outOfZone == true)
        assertTrue("In NONE mode, no out-of-zone alert ping should emit", state.pings.none { it.isOutOfZoneAlert })
    }

    @Test
    fun circleBoundaryRevealsRunnerWhenExceeded() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val config = MatchConfig(
            center = center,
            playerRole = PlayerRole.RUNNER,
            lobbyPlayers = twoPlayerRoster(PlayerRole.RUNNER),
            boundaryMode = PlayBoundaryMode.CIRCLE,
            initialRadiusMeters = 200.0,
            headStartSeconds = 0,
            pingIntervalSeconds = 120,
            hunterCount = 1,
            runnerCount = 1
        )
        var state = engine.createInitialMatch(config, random = Random(7))
        state = engine.updateHumanPosition(state, GeoUtils.offsetPoint(center, 80.0, 0.0))
        assertFalse("Inside 200m radius should not be outOfZone", state.humanAgent?.outOfZone == true)

        state = engine.updateHumanPosition(state, GeoUtils.offsetPoint(center, 350.0, 0.0))
        assertTrue("Outside 200m radius should be outOfZone", state.humanAgent?.outOfZone == true)

        repeat(2) {
            state = engine.tick(state, Random(7))
        }
        assertTrue(
            "Crossing circle boundary must reveal runner position via out-of-zone ping",
            state.pings.any { it.isOutOfZoneAlert && it.agentId == "human" }
        )
    }

    @Test
    fun polygonBoundaryContainsInsideAndRevealsOutside() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val triangle = listOf(
            GeoUtils.offsetPoint(center, 150.0, 0.0),
            GeoUtils.offsetPoint(center, 150.0, 120.0),
            GeoUtils.offsetPoint(center, 150.0, 240.0)
        )
        val config = MatchConfig(
            center = center,
            playerRole = PlayerRole.RUNNER,
            lobbyPlayers = twoPlayerRoster(PlayerRole.RUNNER),
            boundaryMode = PlayBoundaryMode.POLYGON,
            boundaryPolygon = triangle,
            headStartSeconds = 0,
            pingIntervalSeconds = 120,
            hunterCount = 1,
            runnerCount = 1
        )
        var state = engine.createInitialMatch(config, random = Random(11))
        state = engine.updateHumanPosition(state, center)
        assertFalse("Inside polygon must not be outOfZone", state.humanAgent?.outOfZone == true)

        state = engine.updateHumanPosition(state, GeoUtils.offsetPoint(center, 280.0, 45.0))
        assertTrue("Outside polygon must be marked outOfZone", state.humanAgent?.outOfZone == true)

        repeat(2) {
            state = engine.tick(state, Random(11))
        }
        assertTrue(
            "Crossing polygon boundary must emit out-of-zone reveal ping",
            state.pings.any { it.isOutOfZoneAlert && it.agentId == "human" }
        )
    }

    @Test
    fun captureRequiresRunnerSecretCodeOnlyAfterHeadStartWithoutProximity() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val roster = listOf(
            LobbyPlayer(id = "human", callsign = "ChasseurMoi", role = PlayerRole.HUNTER, isHuman = true, isHost = true, isReady = true),
            LobbyPlayer(id = "runner_1", callsign = "Fuyard-1", role = PlayerRole.RUNNER, isHuman = true, isHost = false, isReady = true),
            LobbyPlayer(id = "runner_2", callsign = "Fuyard-2", role = PlayerRole.RUNNER, isHuman = true, isHost = false, isReady = true)
        )
        val config = MatchConfig(
            center = center,
            playerRole = PlayerRole.HUNTER,
            lobbyPlayers = roster,
            boundaryMode = PlayBoundaryMode.NONE,
            headStartSeconds = 30,
            hunterCount = 1,
            runnerCount = 2,
            capturedBecomesHunter = true
        )
        var state = engine.createInitialMatch(config, random = Random(3))
        assertEquals(MatchPhase.PREPARATION, state.phase)
        val targetRunners = state.agents.filter { it.role == PlayerRole.RUNNER }
        val firstRunner = targetRunners[0]
        val secondRunner = targetRunners[1]
        assertEquals(4, firstRunner.secretCode.length)

        // Proximity alone must NEVER auto-capture (even after several ticks right next to a runner)
        state = engine.updateHumanPosition(state, firstRunner.position)
        repeat(4) {
            state = engine.tick(state, Random(3))
        }
        assertEquals(PlayerRole.RUNNER, state.agents.first { it.id == firstRunner.id }.role)

        // Catching by secret code is blocked during MatchPhase.PREPARATION (head-start)
        val (blockedState, blockedErr) = engine.captureRunnerByCode(state, firstRunner.secretCode)
        assertTrue("Capture must be rejected during head-start", blockedErr != null)
        assertEquals(PlayerRole.RUNNER, blockedState.agents.first { it.id == firstRunner.id }.role)

        // Advance into HUNTING and verify catching by secret code works regardless of distance
        var huntingState = blockedState
        repeat(26) {
            huntingState = engine.tick(huntingState, Random(3))
        }
        assertEquals(MatchPhase.HUNTING, huntingState.phase)

        val (_, wrongCodeErr) = engine.captureRunnerByCode(huntingState, "0000")
        assertTrue(wrongCodeErr != null)

        val (firstCapturedState, firstErr) = engine.captureRunnerByCode(huntingState, firstRunner.secretCode)
        assertTrue(firstErr == null)
        val afterFirst = firstCapturedState.agents.first { it.id == firstRunner.id }
        assertEquals(PlayerRole.HUNTER, afterFirst.role)
        assertFalse(afterFirst.captured)
        assertEquals(1, firstCapturedState.humanCapturesCount)

        val (finalState, secondErr) = engine.captureRunnerByCode(firstCapturedState, secondRunner.secretCode)
        assertTrue(secondErr == null)
        assertEquals(MatchPhase.FINISHED, finalState.phase)
    }

    @Test
    fun syncClockWithServerKeepsPhasesAndPingCountdownsAligned() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val config = MatchConfig(
            center = center,
            playerRole = PlayerRole.RUNNER,
            lobbyPlayers = twoPlayerRoster(PlayerRole.RUNNER),
            boundaryMode = PlayBoundaryMode.NONE,
            durationSeconds = 300,
            headStartSeconds = 30,
            pingIntervalSeconds = 30
        )
        val initial = engine.createInitialMatch(config, random = Random(99))
        assertEquals(MatchPhase.PREPARATION, initial.phase)
        assertEquals(30, initial.headStartRemainingSeconds)

        // Server at t=12 -> still PREPARATION, 18s head-start remaining
        val prepSynced = engine.syncClockWithServer(
            state = initial,
            serverStatus = "PREPARATION",
            serverOutcome = null,
            serverElapsedSeconds = 12
        )
        assertEquals(MatchPhase.PREPARATION, prepSynced.phase)
        assertEquals(12, prepSynced.elapsedSeconds)
        assertEquals(18, prepSynced.headStartRemainingSeconds)
        assertEquals(288, prepSynced.remainingSeconds)

        // Server at t=40 (10s into HUNTING) -> next ping in 20s for both Runners and Hunters
        val huntSynced = engine.syncClockWithServer(
            state = prepSynced,
            serverStatus = "HUNTING",
            serverOutcome = null,
            serverElapsedSeconds = 40
        )
        assertEquals(MatchPhase.HUNTING, huntSynced.phase)
        assertEquals(0, huntSynced.headStartRemainingSeconds)
        assertEquals(20, huntSynced.nextPingInSeconds)
        assertEquals(260, huntSynced.remainingSeconds)

        // Server finishes match -> client immediately switches to FINISHED
        val finishedSynced = engine.syncClockWithServer(
            state = huntSynced,
            serverStatus = "FINISHED",
            serverOutcome = MatchOutcome.RUNNERS_WIN,
            serverElapsedSeconds = 300
        )
        assertEquals(MatchPhase.FINISHED, finishedSynced.phase)
        assertEquals(MatchOutcome.RUNNERS_WIN, finishedSynced.outcome)
        assertEquals(0, finishedSynced.remainingSeconds)
    }

    @Test
    fun runnersAlwaysEmitPeriodicPingsAtDefinedInterval() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val config = MatchConfig(
            center = center,
            playerRole = PlayerRole.RUNNER,
            lobbyPlayers = listOf(
                com.example.domain.LobbyPlayer(id = "human", callsign = "Fuyard", role = PlayerRole.RUNNER, isHuman = true, isHost = true),
                com.example.domain.LobbyPlayer(id = "bot_1", callsign = "Chasseur", role = PlayerRole.HUNTER)
            ),
            boundaryMode = PlayBoundaryMode.NONE,
            headStartSeconds = 0,
            pingIntervalSeconds = 5
        )
        var state = engine.createInitialMatch(config, random = Random(7))
        assertEquals(MatchPhase.HUNTING, state.phase)
        repeat(5) {
            state = engine.tick(state, Random(7))
        }
        assertTrue("Runners must always emit GPS pings at the configured interval", state.pings.any { it.agentId == "human" })
    }

    @Test
    fun qrCodecRoundTripPreservesPolygonBoundaryAndHostAssignedRole() {
        val center = GeoPoint(48.8222, 2.3383)
        val poly = listOf(
            GeoUtils.offsetPoint(center, 180.0, 0.0),
            GeoUtils.offsetPoint(center, 180.0, 90.0),
            GeoUtils.offsetPoint(center, 180.0, 180.0),
            GeoUtils.offsetPoint(center, 180.0, 270.0)
        )
        val hostRoster = listOf(
            com.example.domain.LobbyPlayer(id = "human", callsign = "HôteAlpha", role = PlayerRole.HUNTER, isHuman = true, isHost = true),
            com.example.domain.LobbyPlayer(id = "guest_slot", callsign = "Viper-1", role = PlayerRole.RUNNER)
        )
        val original = MatchConfig(
            sessionCode = "433454",
            arenaName = "Parc Montsouris",
            center = center,
            isHost = true,
            hostCallsign = "HôteAlpha",
            guestAssignedRole = PlayerRole.RUNNER,
            playerRole = PlayerRole.HUNTER,
            lobbyPlayers = hostRoster,
            boundaryMode = PlayBoundaryMode.POLYGON,
            initialRadiusMeters = 750.0,
            boundaryPolygon = poly,
            durationSeconds = 900,
            pingIntervalSeconds = 45,
            headStartSeconds = 30,
            capturedBecomesHunter = true
        )
        val payload = MatchQrCodec.encode(original)
        val decoded = MatchQrCodec.decode(
            raw = payload,
            joinerCallsign = "Faucon"
        )
        assertTrue("Decoded QR config should not be null", decoded != null)
        assertFalse("Joiner config must not be host", decoded?.isHost == true)
        assertEquals("433454", decoded?.sessionCode)
        assertEquals("HôteAlpha", decoded?.hostCallsign)
        assertEquals(PlayBoundaryMode.POLYGON, decoded?.boundaryMode)
        assertEquals(4, decoded?.boundaryPolygon?.size)
        assertTrue(decoded?.capturedBecomesHunter == true)
        assertEquals(900, decoded?.durationSeconds)
        assertEquals(45, decoded?.pingIntervalSeconds)
        assertEquals(PlayerRole.RUNNER, decoded?.playerRole)
        assertEquals("Faucon", decoded?.playerCallsign)
    }

    @Test
    fun engineSpawnsAgentsMatchingHostAssignedLobbyRoles() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val roster = listOf(
            com.example.domain.LobbyPlayer(id = "human", callsign = "Moi", role = PlayerRole.RUNNER, isHuman = true, isHost = true),
            com.example.domain.LobbyPlayer(id = "bot_1", callsign = "Chasseur-A", role = PlayerRole.HUNTER),
            com.example.domain.LobbyPlayer(id = "bot_2", callsign = "Chasseur-B", role = PlayerRole.HUNTER),
            com.example.domain.LobbyPlayer(id = "bot_3", callsign = "Fuyard-C", role = PlayerRole.RUNNER)
        )
        val config = MatchConfig(
            center = center,
            playerRole = PlayerRole.RUNNER,
            playerCallsign = "Moi",
            lobbyPlayers = roster,
            boundaryMode = PlayBoundaryMode.NONE
        )
        val state = engine.createInitialMatch(config, random = Random(9))
        assertEquals(4, state.agents.size)
        assertEquals(PlayerRole.RUNNER, state.humanAgent?.role)
        assertEquals(2, state.agents.count { it.role == PlayerRole.HUNTER })
        assertEquals(2, state.agents.count { it.role == PlayerRole.RUNNER })
        assertTrue(state.agents.any { it.callsign == "Chasseur-B" && it.role == PlayerRole.HUNTER })
    }

    @Test
    fun mapVisibilityShowsOnlyRunnersToRunnersAndNoProximityRevealForHunters() {
        val center = GeoPoint(48.8566, 2.3522)
        val runnerHuman = com.example.domain.AgentState(
            id = "human",
            callsign = "FuyardMoi",
            role = PlayerRole.RUNNER,
            isHuman = true,
            position = center
        )
        val runnerAlly = com.example.domain.AgentState(
            id = "r2",
            callsign = "FuyardAllié",
            role = PlayerRole.RUNNER,
            isHuman = false,
            position = GeoUtils.offsetPoint(center, 15.0, 90.0)
        )
        val hunterEnemy = com.example.domain.AgentState(
            id = "h1",
            callsign = "ChasseurEnnemi",
            role = PlayerRole.HUNTER,
            isHuman = false,
            position = GeoUtils.offsetPoint(center, 10.0, 0.0)
        )
        val hunterHuman = runnerHuman.copy(role = PlayerRole.HUNTER)

        assertFalse(com.example.domain.MapVisibilityPolicy.areRunnerPingsVisible(PlayerRole.RUNNER))
        assertTrue(com.example.domain.MapVisibilityPolicy.areRunnerPingsVisible(PlayerRole.HUNTER))

        // Runner sees ONLY other runners, never hunters (even at 10m)
        assertTrue(com.example.domain.MapVisibilityPolicy.isAgentVisibleToViewer(runnerHuman, runnerAlly))
        assertFalse(com.example.domain.MapVisibilityPolicy.isAgentVisibleToViewer(runnerHuman, hunterEnemy))

        // Hunter sees allied hunters and out-of-zone runners, never in-zone runners by proximity
        assertTrue(com.example.domain.MapVisibilityPolicy.isAgentVisibleToViewer(hunterHuman, hunterEnemy))
        assertFalse(com.example.domain.MapVisibilityPolicy.isAgentVisibleToViewer(hunterHuman, runnerAlly))
        assertTrue(com.example.domain.MapVisibilityPolicy.isAgentVisibleToViewer(hunterHuman, runnerAlly.copy(outOfZone = true)))
    }

    @Test
    fun newPingWaveRemovesOldPingsAndPoorGpsToleratesZoneJitter() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val config = MatchConfig(
            center = center,
            playerRole = PlayerRole.RUNNER,
            lobbyPlayers = twoPlayerRoster(PlayerRole.RUNNER),
            boundaryMode = PlayBoundaryMode.CIRCLE,
            initialRadiusMeters = 200.0,
            headStartSeconds = 0,
            pingIntervalSeconds = 30,
            hunterCount = 1,
            runnerCount = 1
        )
        var state = engine.createInitialMatch(config, random = Random(12))

        // Poor GPS (accuracy 60m) jittering slightly outside 200m (e.g. 225m) must NOT falsely reveal runner
        state = engine.updateHumanPosition(
            state = state,
            newPosition = GeoUtils.offsetPoint(center, 225.0, 0.0),
            accuracyMeters = 60f
        )
        assertFalse("Poor GPS jitter within accuracy tolerance should stay in-zone", state.humanAgent?.outOfZone == true)

        val expectedPingCount = state.activeRunnersCount
        // Advance 30s -> first ping wave emitted
        repeat(30) { state = engine.tick(state, Random(12)) }
        val firstWaveIds = state.pings.filterNot { it.isOutOfZoneAlert }.map { it.id }.toSet()
        assertEquals(expectedPingCount, firstWaveIds.size)

        // Advance 25s -> pings must remain fixed (never cleared or faded out before next wave)
        repeat(25) { state = engine.tick(state, Random(12)) }
        assertEquals(firstWaveIds, state.pings.filterNot { it.isOutOfZoneAlert }.map { it.id }.toSet())

        // Advance remaining 5s (total 60s) -> second wave replaces old pings
        repeat(5) { state = engine.tick(state, Random(12)) }
        val secondWaveIds = state.pings.filterNot { it.isOutOfZoneAlert }.map { it.id }.toSet()
        assertEquals(expectedPingCount, secondWaveIds.size)
        assertTrue("Old pings must be removed when the new 30s ping arrives", (firstWaveIds intersect secondWaveIds).isEmpty())
    }

    @Test
    fun hunterLeavingZoneIsNeverMarkedOutOfZoneOrRevealed() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)

        // 1. Circle boundary: Hunter moves 400m outside 200m radius
        val circleConfig = MatchConfig(
            center = center,
            playerRole = PlayerRole.HUNTER,
            lobbyPlayers = twoPlayerRoster(PlayerRole.HUNTER),
            boundaryMode = PlayBoundaryMode.CIRCLE,
            initialRadiusMeters = 200.0,
            headStartSeconds = 0,
            pingIntervalSeconds = 60
        )
        var circleState = engine.createInitialMatch(circleConfig, random = Random(17))
        circleState = engine.updateHumanPosition(circleState, GeoUtils.offsetPoint(center, 400.0, 45.0))
        repeat(4) { circleState = engine.tick(circleState, Random(17)) }
        assertFalse("Hunter outside circle must NEVER be marked outOfZone", circleState.humanAgent?.outOfZone == true)
        assertTrue("Hunter outside circle must NEVER emit an out-of-zone reveal ping", circleState.pings.none { it.isOutOfZoneAlert })

        // 2. Polygon boundary: Hunter moves well outside triangle
        val triangle = listOf(
            GeoUtils.offsetPoint(center, 150.0, 0.0),
            GeoUtils.offsetPoint(center, 150.0, 120.0),
            GeoUtils.offsetPoint(center, 150.0, 240.0)
        )
        val polyConfig = circleConfig.copy(
            boundaryMode = PlayBoundaryMode.POLYGON,
            boundaryPolygon = triangle
        )
        var polyState = engine.createInitialMatch(polyConfig, random = Random(19))
        polyState = engine.updateHumanPosition(polyState, GeoUtils.offsetPoint(center, 350.0, 90.0))
        repeat(4) { polyState = engine.tick(polyState, Random(19)) }
        assertFalse("Hunter outside polygon must NEVER be marked outOfZone", polyState.humanAgent?.outOfZone == true)
        assertTrue("Hunter outside polygon must NEVER emit an out-of-zone reveal ping", polyState.pings.none { it.isOutOfZoneAlert })
    }

    @Test
    fun newScoringSystemCalculatesAllCasesAccurately() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)

        // Case 1: Runner survives 3 min (180s) during HUNTING and wins uncaptured -> 15 + (150 * 2) = 315 pts
        val runnerWinConfig = MatchConfig(
            center = center,
            playerRole = PlayerRole.RUNNER,
            lobbyPlayers = twoPlayerRoster(PlayerRole.RUNNER),
            boundaryMode = PlayBoundaryMode.NONE,
            durationSeconds = 180,
            headStartSeconds = 0,
            pingIntervalSeconds = 60
        )
        var runnerWinState = engine.createInitialMatch(runnerWinConfig, random = Random(1))
        repeat(180) { runnerWinState = engine.tick(runnerWinState, Random(1)) }
        assertEquals(MatchPhase.FINISHED, runnerWinState.phase)
        assertEquals(MatchOutcome.RUNNERS_WIN, runnerWinState.outcome)
        assertTrue(runnerWinState.didHumanWin)
        assertEquals(15, runnerWinState.scoreBreakdown.survivalPoints)
        assertEquals(300, runnerWinState.scoreBreakdown.victoryBonus)
        assertTrue(runnerWinState.scoreBreakdown.uncapturedRunnerWinMultiplierApplied)
        assertEquals(315, runnerWinState.scoreEarned)

        // Case 2: Runner survives 2 min (120s), gets captured while another runner survives -> Runners win -> 10 + 150 = 160 pts
        val capturedRunnerWinBreakdown = com.example.domain.ManhuntScoring.calculateBreakdown(
            initialRole = PlayerRole.RUNNER,
            currentRole = PlayerRole.RUNNER,
            outcome = MatchOutcome.RUNNERS_WIN,
            humanSurvivalSeconds = 120,
            humanCapturesCount = 0,
            humanWasCaptured = true,
            humanWasLastRunnerCaptured = false
        )
        assertEquals(10, capturedRunnerWinBreakdown.survivalPoints)
        assertEquals(150, capturedRunnerWinBreakdown.victoryBonus)
        assertFalse(capturedRunnerWinBreakdown.uncapturedRunnerWinMultiplierApplied)
        assertEquals(160, capturedRunnerWinBreakdown.total)

        // Case 3: Runner survives 4 min (240s) and is captured as the LAST runner (even with capturedBecomesHunter = true)
        val lastRunnerStandard = com.example.domain.ManhuntScoring.calculateBreakdown(
            initialRole = PlayerRole.RUNNER,
            currentRole = PlayerRole.RUNNER,
            outcome = MatchOutcome.HUNTERS_WIN,
            humanSurvivalSeconds = 240,
            humanCapturesCount = 0,
            humanWasCaptured = true,
            humanWasLastRunnerCaptured = true
        )
        assertEquals(20, lastRunnerStandard.survivalPoints)
        assertEquals(100, lastRunnerStandard.lastRunnerCapturedBonus)
        assertEquals(0, lastRunnerStandard.victoryBonus)
        assertEquals(120, lastRunnerStandard.total)

        val lastRunnerConverted = com.example.domain.ManhuntScoring.calculateBreakdown(
            initialRole = PlayerRole.RUNNER,
            currentRole = PlayerRole.HUNTER,
            outcome = MatchOutcome.HUNTERS_WIN,
            humanSurvivalSeconds = 240,
            humanCapturesCount = 0,
            humanWasCaptured = true,
            humanWasLastRunnerCaptured = true
        )
        assertEquals(100, lastRunnerConverted.lastRunnerCapturedBonus)
        assertEquals(0, lastRunnerConverted.victoryBonus)
        assertEquals(120, lastRunnerConverted.total)

        // Case 4: Hunter captures 2 runners and wins -> 2 * 25 + 300 = 350 pts
        val hunterRoster = listOf(
            LobbyPlayer(id = "human", callsign = "ChasseurMoi", role = PlayerRole.HUNTER, isHuman = true, isHost = true, isReady = true),
            LobbyPlayer(id = "r1", callsign = "Fuyard-1", role = PlayerRole.RUNNER, isHuman = true, isHost = false, isReady = true),
            LobbyPlayer(id = "r2", callsign = "Fuyard-2", role = PlayerRole.RUNNER, isHuman = true, isHost = false, isReady = true)
        )
        val hunterConfig = MatchConfig(
            center = center,
            playerRole = PlayerRole.HUNTER,
            lobbyPlayers = hunterRoster,
            boundaryMode = PlayBoundaryMode.NONE,
            durationSeconds = 300,
            headStartSeconds = 0
        )
        var hunterState = engine.createInitialMatch(hunterConfig, random = Random(5))
        val runners = hunterState.agents.filter { it.role == PlayerRole.RUNNER }
        hunterState = engine.captureRunnerByCode(hunterState, runners[0].secretCode).first
        assertEquals(25, hunterState.scoreEarned)
        hunterState = engine.captureRunnerByCode(hunterState, runners[1].secretCode).first
        assertEquals(MatchPhase.FINISHED, hunterState.phase)
        assertEquals(MatchOutcome.HUNTERS_WIN, hunterState.outcome)
        assertTrue(hunterState.didHumanWin)
        assertEquals(50, hunterState.scoreBreakdown.capturePoints)
        assertEquals(300, hunterState.scoreBreakdown.victoryBonus)
        assertEquals(350, hunterState.scoreEarned)

        // Case 5: Hunter captures 1 runner and loses (RUNNERS_WIN) -> 25 pts only
        val hunterLossBreakdown = com.example.domain.ManhuntScoring.calculateBreakdown(
            initialRole = PlayerRole.HUNTER,
            currentRole = PlayerRole.HUNTER,
            outcome = MatchOutcome.RUNNERS_WIN,
            humanSurvivalSeconds = 0,
            humanCapturesCount = 1,
            humanWasCaptured = false,
            humanWasLastRunnerCaptured = false
        )
        assertEquals(25, hunterLossBreakdown.capturePoints)
        assertEquals(0, hunterLossBreakdown.victoryBonus)
        assertEquals(25, hunterLossBreakdown.total)
    }

    @Test
    fun qrCodecSupportsThreeMinuteHeadStart() {
        val center = GeoPoint(48.8566, 2.3522)
        val config = MatchConfig(
            sessionCode = "556677",
            arenaName = "Parc 3min",
            center = center,
            isHost = true,
            hostCallsign = "Hôte",
            playerRole = PlayerRole.HUNTER,
            lobbyPlayers = twoPlayerRoster(PlayerRole.HUNTER),
            headStartSeconds = 180
        )
        val encoded = MatchQrCodec.encode(config)
        val decoded = MatchQrCodec.decode(encoded, joinerCallsign = "Invité")
        assertEquals(180, decoded?.headStartSeconds)
    }

    @Test
    fun postGamePlayerScoreSummariesComputeBothSidesAccurately() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val roster = listOf(
            LobbyPlayer(id = "human", callsign = "ChasseurChef", role = PlayerRole.HUNTER, isHuman = true, isHost = true, isReady = true),
            LobbyPlayer(id = "r1", callsign = "FuyardA", role = PlayerRole.RUNNER, isHuman = true, isHost = false, isReady = true),
            LobbyPlayer(id = "r2", callsign = "FuyardB", role = PlayerRole.RUNNER, isHuman = true, isHost = false, isReady = true)
        )
        val config = MatchConfig(
            center = center,
            playerRole = PlayerRole.HUNTER,
            lobbyPlayers = roster,
            boundaryMode = PlayBoundaryMode.NONE,
            durationSeconds = 300,
            headStartSeconds = 0
        )
        var state = engine.createInitialMatch(config, random = Random(42))
        // 120 seconds of HUNTING (2 full minutes survived by both runners)
        repeat(120) { state = engine.tick(state, Random(42)) }
        val r1Code = state.agents.first { it.id == "r1" }.secretCode
        state = engine.captureRunnerByCode(state, r1Code).first

        // Another 60 seconds (FuyardB now has 3 full minutes survived)
        repeat(60) { state = engine.tick(state, Random(42)) }
        val r2Code = state.agents.first { it.id == "r2" }.secretCode
        state = engine.captureRunnerByCode(state, r2Code).first

        assertEquals(MatchPhase.FINISHED, state.phase)
        assertEquals(MatchOutcome.HUNTERS_WIN, state.outcome)

        val summaries = state.playerScoreSummaries.associateBy { it.agent.id }
        val hunterSummary = summaries.getValue("human")
        assertTrue(hunterSummary.won)
        assertEquals(50, hunterSummary.breakdown.capturePoints)
        assertEquals(300, hunterSummary.breakdown.victoryBonus)
        assertEquals(350, hunterSummary.breakdown.total)

        val firstRunnerSummary = summaries.getValue("r1")
        assertFalse(firstRunnerSummary.won)
        assertFalse(firstRunnerSummary.wasLastRunnerCaptured)
        assertEquals(2, firstRunnerSummary.breakdown.survivalMinutes)
        assertEquals(10, firstRunnerSummary.breakdown.survivalPoints)
        assertEquals(0, firstRunnerSummary.breakdown.lastRunnerCapturedBonus)
        assertEquals(10, firstRunnerSummary.breakdown.total)

        val lastRunnerSummary = summaries.getValue("r2")
        assertFalse(lastRunnerSummary.won)
        assertTrue(lastRunnerSummary.wasLastRunnerCaptured)
        assertEquals(3, lastRunnerSummary.breakdown.survivalMinutes)
        assertEquals(15, lastRunnerSummary.breakdown.survivalPoints)
        assertEquals(100, lastRunnerSummary.breakdown.lastRunnerCapturedBonus)
        assertEquals(115, lastRunnerSummary.breakdown.total)
    }

    @Test
    fun gameModeSelectionEnforcesStormCircleAndAllowsRadiusAdjustment() {
        val center = GeoPoint(48.8566, 2.3522)
        val base = MatchConfig(
            center = center,
            boundaryMode = PlayBoundaryMode.NONE,
            initialRadiusMeters = 600.0
        )
        assertEquals(com.example.domain.GameMode.CLASSIC, base.gameMode)
        assertFalse(base.capturedBecomesHunter)
        assertFalse(base.shrinkingZoneEnabled)

        val zombie = base.withGameMode(com.example.domain.GameMode.ZOMBIE)
        assertEquals(com.example.domain.GameMode.ZOMBIE, zombie.gameMode)
        assertTrue(zombie.capturedBecomesHunter)
        assertFalse(zombie.shrinkingZoneEnabled)
        assertEquals(PlayBoundaryMode.NONE, zombie.boundaryMode)

        val storm = zombie.withGameMode(com.example.domain.GameMode.STORM)
        assertEquals(com.example.domain.GameMode.STORM, storm.gameMode)
        assertTrue(storm.shrinkingZoneEnabled)
        assertFalse(storm.capturedBecomesHunter)
        assertEquals(PlayBoundaryMode.CIRCLE, storm.boundaryMode)
        assertEquals(600.0, storm.initialRadiusMeters, 0.01)

        // Circle radius stays fully adjustable in Storm mode
        val resizedStorm = storm.copy(initialRadiusMeters = 950.0)
        assertEquals(com.example.domain.GameMode.STORM, resizedStorm.gameMode)
        assertEquals(950.0, resizedStorm.initialRadiusMeters, 0.01)

        // Engine enforces CIRCLE even if Storm is instantiated with POLYGON
        val engine = ManhuntEngine()
        val matchState = engine.createInitialMatch(
            resizedStorm.copy(
                boundaryMode = PlayBoundaryMode.POLYGON,
                lobbyPlayers = twoPlayerRoster(PlayerRole.HUNTER),
                headStartSeconds = 0
            ),
            random = Random(8)
        )
        assertEquals(PlayBoundaryMode.CIRCLE, matchState.config.boundaryMode)
        assertTrue(matchState.config.shrinkingZoneEnabled)
        assertFalse(matchState.config.capturedBecomesHunter)
        assertEquals(950.0, matchState.currentZoneRadiusMeters, 0.01)
    }

    @Test
    fun stormWaveShrinkReducesProgressivelyOverOneMinuteAndClampsToMinRadius() {
        val engine = ManhuntEngine()
        val config = MatchConfig(
            boundaryMode = PlayBoundaryMode.CIRCLE,
            shrinkingZoneEnabled = true,
            stormShrinkMode = StormShrinkMode.WAVES,
            stormWaveIntervalSeconds = 120,
            stormShrinkPercentPerWave = 20,
            initialRadiusMeters = 1000.0,
            stormMinRadiusMeters = 600.0,
            durationSeconds = 900,
            headStartSeconds = 0
        )

        // Before wave 1 (0..119s): constant at 1000m, previewing 800m target
        val beforeWave = engine.computeStormZoneSnapshot(config, huntElapsedSeconds = 60)
        assertEquals(1000.0, beforeWave.currentRadiusMeters, 0.01)
        assertEquals(800.0, beforeWave.nextTargetRadiusMeters, 0.01)
        assertFalse(beforeWave.isShrinkingNow)
        assertEquals(60, beforeWave.nextWaveInSeconds)

        // Halfway through wave 1 (120s + 30s = 150s): progressively at 900m
        val midWave1 = engine.computeStormZoneSnapshot(config, huntElapsedSeconds = 150)
        assertEquals(900.0, midWave1.currentRadiusMeters, 0.01)
        assertEquals(800.0, midWave1.nextTargetRadiusMeters, 0.01)
        assertTrue(midWave1.isShrinkingNow)
        assertEquals(30, midWave1.nextWaveInSeconds)

        // Immediately after wave 1 finishes (180s): settled at 800m and waits FULL 120s delay before wave 2
        val afterWave1 = engine.computeStormZoneSnapshot(config, huntElapsedSeconds = 180)
        assertEquals(800.0, afterWave1.currentRadiusMeters, 0.01)
        assertEquals(640.0, afterWave1.nextTargetRadiusMeters, 0.01)
        assertFalse(afterWave1.isShrinkingNow)
        assertEquals(120, afterWave1.nextWaveInSeconds)

        // Still waiting at 240s (60s into full post-wave delay): still 800m, 60s left before wave 2
        val waitingBeforeWave2 = engine.computeStormZoneSnapshot(config, huntElapsedSeconds = 240)
        assertEquals(800.0, waitingBeforeWave2.currentRadiusMeters, 0.01)
        assertFalse(waitingBeforeWave2.isShrinkingNow)
        assertEquals(60, waitingBeforeWave2.nextWaveInSeconds)

        // Halfway through wave 2 (300s + 30s = 330s): progressively at 720m
        val midWave2 = engine.computeStormZoneSnapshot(config, huntElapsedSeconds = 330)
        assertEquals(720.0, midWave2.currentRadiusMeters, 0.01)
        assertEquals(640.0, midWave2.nextTargetRadiusMeters, 0.01)
        assertTrue(midWave2.isShrinkingNow)
        assertEquals(30, midWave2.nextWaveInSeconds)

        // After wave 3 completes (3 * 180s = 540s): clamped to minRadius = 600m
        val clamped = engine.computeStormZoneSnapshot(config, huntElapsedSeconds = 540)
        assertEquals(600.0, clamped.currentRadiusMeters, 0.01)
        assertEquals(600.0, clamped.nextTargetRadiusMeters, 0.01)
        assertFalse(clamped.isShrinkingNow)

        // Verify short 30s delay also waits full 30s after 60s shrink (cycle = 90s)
        val fastConfig = config.copy(stormWaveIntervalSeconds = 30)
        val afterFastWave1 = engine.computeStormZoneSnapshot(fastConfig, huntElapsedSeconds = 90)
        assertEquals(800.0, afterFastWave1.currentRadiusMeters, 0.01)
        assertFalse(afterFastWave1.isShrinkingNow)
        assertEquals(30, afterFastWave1.nextWaveInSeconds)
    }

    @Test
    fun stormContinuousShrinkReducesLinearlyToMinRadius() {
        val engine = ManhuntEngine()
        val config = MatchConfig(
            boundaryMode = PlayBoundaryMode.CIRCLE,
            shrinkingZoneEnabled = true,
            stormShrinkMode = StormShrinkMode.CONTINUOUS,
            initialRadiusMeters = 1000.0,
            stormMinRadiusMeters = 200.0,
            durationSeconds = 600,
            headStartSeconds = 0
        )

        assertEquals(1000.0, engine.computeStormZoneSnapshot(config, 0).currentRadiusMeters, 0.01)
        assertEquals(600.0, engine.computeStormZoneSnapshot(config, 300).currentRadiusMeters, 0.01)
        assertEquals(200.0, engine.computeStormZoneSnapshot(config, 600).currentRadiusMeters, 0.01)
        assertEquals(200.0, engine.computeStormZoneSnapshot(config, 900).currentRadiusMeters, 0.01)
    }

    @Test
    fun stormWaveShrinkMarksRunnerOutOfZoneAndQrPreservesStormSettings() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val config = MatchConfig(
            sessionCode = "991122",
            center = center,
            playerRole = PlayerRole.RUNNER,
            lobbyPlayers = twoPlayerRoster(PlayerRole.RUNNER),
            boundaryMode = PlayBoundaryMode.CIRCLE,
            shrinkingZoneEnabled = true,
            stormShrinkMode = StormShrinkMode.WAVES,
            stormWaveIntervalSeconds = 60,
            stormShrinkPercentPerWave = 25,
            initialRadiusMeters = 500.0,
            stormMinRadiusMeters = 125.0,
            durationSeconds = 600,
            headStartSeconds = 0,
            pingIntervalSeconds = 120
        )

        // Verify QR codec round-trip for storm settings
        val encoded = MatchQrCodec.encode(config)
        val decoded = MatchQrCodec.decode(encoded, joinerCallsign = "Guest")
        assertEquals(StormShrinkMode.WAVES, decoded?.stormShrinkMode)
        assertEquals(60, decoded?.stormWaveIntervalSeconds)
        assertEquals(25, decoded?.stormShrinkPercentPerWave)
        assertEquals(125.0, decoded?.stormMinRadiusMeters ?: 0.0, 0.01)

        // Runner at 440m is initially inside 500m circle
        var state = engine.createInitialMatch(config, random = Random(15))
        state = engine.updateHumanPosition(state, GeoUtils.offsetPoint(center, 440.0, 90.0))
        assertFalse(state.humanAgent?.outOfZone == true)

        // Advance 120s (60s wait + 60s progressive wave shrink from 500m -> 375m)
        repeat(120) { state = engine.tick(state, Random(15)) }
        assertEquals(375.0, state.currentZoneRadiusMeters, 0.5)
        assertTrue("Runner at 440m must be marked outOfZone after wave shrinks zone to 375m", state.humanAgent?.outOfZone == true)
        assertTrue(state.pings.any { it.isOutOfZoneAlert && it.agentId == "human" })
    }

    @Test
    fun geoUtilsHandlesAntipodalPolarAntimeridianAndNaNInputsSafely() {
        // Antipodal points must produce finite distance ~20015km (no NaN from sqrt of negative)
        val antipodalDist = GeoUtils.distanceMeters(GeoPoint(0.0, 0.0), GeoPoint(0.0, 180.0))
        assertTrue(antipodalDist.isFinite() && antipodalDist > 20_000_000.0)

        // Polar latitude must never divide by zero in metersPerPixel
        val polarMpp = GeoUtils.metersPerPixel(90.0, 15.0)
        assertTrue(polarMpp.isFinite() && polarMpp > 0.0)

        // Offset crossing antimeridian wraps longitude cleanly into [-180, 180]
        val wrapped = GeoUtils.offsetPoint(GeoPoint(0.0, 179.99), 5_000.0, 90.0)
        assertTrue(GeoUtils.isValidPoint(wrapped))
        assertTrue(wrapped.longitude in -180.0..180.0)

        // Invalid coordinates are rejected by isValidPoint and distanceMeters returns 0.0
        assertFalse(GeoUtils.isValidPoint(GeoPoint(Double.NaN, 2.35)))
        assertFalse(GeoUtils.isValidPoint(GeoPoint(95.0, 2.35)))
        assertEquals(0.0, GeoUtils.distanceMeters(GeoPoint(Double.NaN, 0.0), GeoPoint(48.8, 2.3)), 0.0001)
    }

    @Test
    fun qrCodecRejectsMalformedOversizedAndOutOfBoundsPayloads() {
        val oversized = "MHG1|code=123456|arena=" + "A".repeat(4200)
        assertEquals(null, MatchQrCodec.decode(oversized, "Tester"))

        val invalidCode = "MHG1|code=DROP TABLE;--|lat=48.85|lon=2.35"
        assertEquals(null, MatchQrCodec.decode(invalidCode, "Tester"))

        val outOfBoundsCoords = "MHG1|code=123456|lat=120.0|lon=2.35"
        assertEquals(null, MatchQrCodec.decode(outOfBoundsCoords, "Tester"))

        val nanCoords = "MHG1|code=123456|lat=NaN|lon=2.35"
        assertEquals(null, MatchQrCodec.decode(nanCoords, "Tester"))

        // Invalid GPS coordinates passed to engine must not corrupt agent position
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val state = engine.createInitialMatch(
            MatchConfig(center = center, lobbyPlayers = twoPlayerRoster(PlayerRole.RUNNER)),
            random = Random(2)
        )
        val afterInvalid = engine.updateHumanPosition(state, GeoPoint(Double.NaN, Double.POSITIVE_INFINITY))
        assertEquals(state.humanAgent?.position, afterInvalid.humanAgent?.position)
    }

    @Test
    fun compactMergePreservesCachedAvatarsWhenServerOmitsAvatarData() {
        val engine = ManhuntEngine()
        val center = GeoPoint(48.8566, 2.3522)
        val hostAvatar = "webp_host_avatar_b64"
        val runnerAvatar = "webp_runner_avatar_b64"
        val config = MatchConfig(
            center = center,
            playerRole = PlayerRole.HUNTER,
            lobbyPlayers = listOf(
                LobbyPlayer(id = "human", callsign = "Hôte", role = PlayerRole.HUNTER, isHuman = true, isHost = true, avatarData = hostAvatar),
                LobbyPlayer(id = "runner-1", callsign = "Fuyard", role = PlayerRole.RUNNER, isHuman = true, isHost = false, avatarData = runnerAvatar)
            ),
            headStartSeconds = 0
        )
        val initial = engine.createInitialMatch(config, random = Random(4))

        // Compact active-match server tick sends avatarData = null to save bandwidth
        val merged = engine.mergeRemotePlayers(
            state = initial,
            localPlayerId = "host-uuid",
            remotePlayers = listOf(
                com.example.domain.RemoteAgentSync(
                    id = "host-uuid",
                    callsign = "Hôte",
                    role = PlayerRole.HUNTER,
                    position = center,
                    bearingDeg = 10.0,
                    captured = false,
                    outOfZone = false,
                    avatarData = null
                ),
                com.example.domain.RemoteAgentSync(
                    id = "runner-1",
                    callsign = "Fuyard",
                    role = PlayerRole.RUNNER,
                    position = GeoPoint(0.0, 0.0),
                    bearingDeg = 0.0,
                    captured = false,
                    outOfZone = false,
                    lastPingPosition = GeoPoint(48.8580, 2.3530),
                    lastPingAtSec = 30,
                    avatarData = null
                )
            )
        )

        assertEquals(hostAvatar, merged.humanAgent?.avatarData)
        assertEquals(runnerAvatar, merged.agents.first { it.id == "runner-1" }.avatarData)
        assertEquals(runnerAvatar, merged.pings.first().avatarData)
    }
}



