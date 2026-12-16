package com.example

import com.example.data.remote.OsmBlockedArea
import com.example.data.remote.OsmBuildingFootprint
import com.example.data.remote.OsmEnvironmentData
import com.example.data.remote.OsmWalkableFeature
import com.example.data.remote.OverpassZoneGenerator
import com.example.data.remote.RemoteMatchPlayer
import com.example.data.remote.SupabaseCodec
import com.example.domain.ExtractionPenaltyMode
import com.example.domain.ExtractionPlacementMode
import com.example.domain.ExtractionSolver
import com.example.domain.ExtractionSubPhase
import com.example.domain.GameMode
import com.example.domain.GeoPoint
import com.example.domain.GeoUtils
import com.example.domain.GrandHuntEcoTier
import com.example.domain.GrandHuntSolver
import com.example.domain.LobbyPlayer
import com.example.domain.ManhuntEngine
import com.example.domain.ManhuntScoring
import com.example.domain.MapVisibilityPolicy
import com.example.domain.MatchConfig
import com.example.domain.MatchLimits
import com.example.domain.MatchOutcome
import com.example.domain.MatchPhase
import com.example.domain.MatchQrCodec
import com.example.domain.PlayBoundaryMode
import com.example.domain.PlayerRole
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GameModesMechanicsTest {

    private fun twoPlayerRoster(humanRole: PlayerRole): List<LobbyPlayer> {
        val otherRole = if (humanRole == PlayerRole.RUNNER) PlayerRole.HUNTER else PlayerRole.RUNNER
        return listOf(
            LobbyPlayer(id = "human", callsign = "Moi", role = humanRole, isHuman = true, isHost = true),
            LobbyPlayer(id = "peer_1", callsign = "Adversaire", role = otherRole, isHuman = true, isHost = false)
        )
    }

    @Test
    fun extractionZonesHaveUniformRadiusAndRequire3PingsBeforeTransitionAndFinalExtraction() {
        val engine = ManhuntEngine()
        val z1 = GeoPoint(48.8566, 2.3522)
        val z2 = GeoUtils.offsetPoint(z1, 450.0, 90.0)
        val config = MatchConfig(
            center = z1,
            playerRole = PlayerRole.RUNNER,
            lobbyPlayers = twoPlayerRoster(PlayerRole.RUNNER),
            boundaryMode = PlayBoundaryMode.CIRCLE,
            initialRadiusMeters = 150.0,
            durationSeconds = 900,
            headStartSeconds = 0,
            pingIntervalSeconds = 15,
            explicitGameMode = GameMode.EXTRACTION,
            extractionPhaseCount = 2,
            extractionZoneRadiusMeters = 150.0,
            extractionTransitionSeconds = 60,
            extractionHoldSeconds = 10,
            extractionPenaltyMode = ExtractionPenaltyMode.ELIMINATE,
            extractionPlacementMode = ExtractionPlacementMode.MANUAL,
            extractionZones = listOf(z1, z2)
        )

        var state = engine.createInitialMatch(config, random = Random(10))
        state = engine.updateHumanPosition(state, z1)

        // Phase 0: uniform radius 150 m, HOLDING_PINGS for 3 * 15s = 45s
        assertEquals(150.0, state.currentZoneRadiusMeters, 0.01)
        assertEquals(ExtractionSubPhase.HOLDING_PINGS, state.extractionState?.subPhase)
        assertEquals(0, state.extractionState?.currentPhaseIndex)

        repeat(44) { state = engine.tick(state, Random(10)) }
        assertEquals(ExtractionSubPhase.HOLDING_PINGS, state.extractionState?.subPhase)
        assertEquals(2, state.extractionState?.pingsSurvivedInPhase)

        // At t = 45s (3rd ping survived), enters TRANSITION toward z2 (same radius 150 m)
        state = engine.tick(state, Random(10))
        assertEquals(ExtractionSubPhase.TRANSITION, state.extractionState?.subPhase)
        assertEquals(z2, state.extractionState?.nextZoneCenter)
        assertEquals(150.0, state.extractionState?.zoneRadiusMeters ?: 0.0, 0.01)

        // During transition, moving between z1 and z2 must NOT mark runner out of zone
        val midpoint = GeoUtils.offsetPoint(z1, 225.0, 90.0)
        state = engine.updateHumanPosition(state, midpoint)
        assertFalse("Runner transiting between zones must not be flagged outOfZone", state.humanAgent?.outOfZone == true)

        // Move inside final zone z2 before transition ends (60s)
        state = engine.updateHumanPosition(state, z2)
        repeat(60) { state = engine.tick(state, Random(10)) }

        // Now in final zone (same 150 m radius!), must survive 3 pings (45s) before FINAL_HOLD
        assertEquals(1, state.extractionState?.currentPhaseIndex)
        assertTrue(state.extractionState?.isFinalZone == true)
        assertEquals(150.0, state.currentZoneRadiusMeters, 0.01)
        assertEquals(ExtractionSubPhase.HOLDING_PINGS, state.extractionState?.subPhase)

        repeat(45) { state = engine.tick(state, Random(10)) }
        assertEquals(ExtractionSubPhase.FINAL_HOLD, state.extractionState?.subPhase)

        // Hold for 10s inside final zone -> runner extracted (+200 pts) & RUNNERS_WIN!
        repeat(10) { state = engine.tick(state, Random(10)) }
        assertTrue("Runner should be extracted after holding final zone", state.humanAgent?.extracted == true)
        assertEquals(MatchPhase.FINISHED, state.phase)
        assertEquals(MatchOutcome.RUNNERS_WIN, state.outcome)
        assertEquals(ManhuntScoring.POINTS_EXTRACTION_SUCCESS, state.scoreBreakdown.extractionBonus)
    }

    @Test
    fun extractionLateRunnerAfterTransitionGetsEliminatedOrConvertedAccordingToHostChoice() {
        val engine = ManhuntEngine()
        val z1 = GeoPoint(48.8566, 2.3522)
        val z2 = GeoUtils.offsetPoint(z1, 500.0, 45.0)

        fun runToTransitionLock(penalty: ExtractionPenaltyMode) = run {
            val config = MatchConfig(
                center = z1,
                playerRole = PlayerRole.RUNNER,
                lobbyPlayers = twoPlayerRoster(PlayerRole.RUNNER),
                boundaryMode = PlayBoundaryMode.CIRCLE,
                initialRadiusMeters = 100.0,
                durationSeconds = 900,
                headStartSeconds = 0,
                pingIntervalSeconds = 15,
                explicitGameMode = GameMode.EXTRACTION,
                extractionPhaseCount = 2,
                extractionZoneRadiusMeters = 100.0,
                extractionTransitionSeconds = 60,
                extractionHoldSeconds = 15,
                extractionPenaltyMode = penalty,
                extractionPlacementMode = ExtractionPlacementMode.MANUAL,
                extractionZones = listOf(z1, z2)
            )
            var state = engine.createInitialMatch(config, random = Random(5))
            // Runner stays at z1 (500 m away from z2!) when transition ends at t = 45 + 60 = 105s
            state = engine.updateHumanPosition(state, z1)
            repeat(105) { state = engine.tick(state, Random(5)) }
            state
        }

        val elimState = runToTransitionLock(ExtractionPenaltyMode.ELIMINATE)
        assertTrue("Late runner must be eliminated in ELIMINATE mode", elimState.humanAgent?.captured == true)
        assertEquals(PlayerRole.RUNNER, elimState.humanAgent?.role)
        assertEquals(MatchOutcome.HUNTERS_WIN, elimState.outcome)

        val convertState = runToTransitionLock(ExtractionPenaltyMode.CONVERT_TO_HUNTER)
        assertEquals("Late runner must be converted to HUNTER in CONVERT_TO_HUNTER mode", PlayerRole.HUNTER, convertState.humanAgent?.role)
        assertEquals(MatchOutcome.HUNTERS_WIN, convertState.outcome)
    }

    @Test
    fun overpassGeneratorRejectsLargeBuildingAndWaterAndSelectsWalkablePark() {
        val start = GeoPoint(48.8566, 2.3522)
        val zoneRadius = 100.0
        val interDist = 400.0

        // East candidate (bearing 90): huge building covering > 55% of zone
        val eastBlocked = GeoUtils.offsetPoint(start, interDist, 90.0)
        // North candidate (bearing 0): water/lake blocked area
        val northWater = GeoUtils.offsetPoint(start, interDist, 0.0)
        // West candidate (bearing 270): open walkable park + footpaths, no obstacles
        val westPark = GeoUtils.offsetPoint(start, interDist, 270.0)

        val env = OsmEnvironmentData(
            walkable = listOf(
                OsmWalkableFeature(start, isOpenLeisure = true),
                OsmWalkableFeature(westPark, isOpenLeisure = true),
                OsmWalkableFeature(GeoUtils.offsetPoint(westPark, 25.0, 0.0), isOpenLeisure = false),
                OsmWalkableFeature(GeoUtils.offsetPoint(westPark, 25.0, 180.0), isOpenLeisure = true),
                OsmWalkableFeature(eastBlocked, isOpenLeisure = false)
            ),
            blocked = listOf(
                OsmBlockedArea(center = northWater, radiusMeters = 80.0)
            ),
            buildings = listOf(
                OsmBuildingFootprint(center = eastBlocked, approxAreaSqm = 22_000.0, halfSpanMeters = 75.0)
            )
        )

        val parkScore = OverpassZoneGenerator.scoreCandidateZone(westPark, zoneRadius, env, emptyList())
        val buildingScore = OverpassZoneGenerator.scoreCandidateZone(eastBlocked, zoneRadius, env, emptyList())
        val waterScore = OverpassZoneGenerator.scoreCandidateZone(northWater, zoneRadius, env, emptyList())

        assertTrue("Open walkable park must score positively ($parkScore)", parkScore > 100.0)
        assertTrue("Zone dominated by giant building must be rejected ($buildingScore)", buildingScore <= -500.0)
        assertTrue("Zone overlapping water must be rejected ($waterScore)", waterScore <= -900.0)

        val selected = OverpassZoneGenerator.selectBestZonesFromFeatures(
            startCenter = start,
            phaseCount = 2,
            zoneRadiusMeters = zoneRadius,
            interZoneDistanceMeters = interDist,
            env = env,
            seed = 12345
        )
        assertEquals(2, selected.size)
        val distToPark = GeoUtils.distanceMeters(selected[1], westPark)
        assertTrue("Selected next zone should choose walkable park (dist=$distToPark m)", distToPark < 120.0)
    }

    @Test
    fun grandHuntEnforcesOneHourMinimumFunnelBlurOffCenterAndFinal5MinLiveWithEcoTiers() {
        val base = MatchConfig(durationSeconds = 600).withGameMode(GameMode.GRAND_HUNT)
        assertTrue(
            "Grand Hunt must enforce >= 1h minimum duration",
            base.durationSeconds >= MatchLimits.MIN_GRAND_HUNT_DURATION_SECONDS
        )
        assertEquals(GameMode.GRAND_HUNT, base.gameMode)

        val startState = GrandHuntSolver.computeState(
            config = base,
            huntElapsedSeconds = 0,
            remainingSeconds = base.durationSeconds
        )
        val midState = GrandHuntSolver.computeState(
            config = base,
            huntElapsedSeconds = base.durationSeconds / 2,
            remainingSeconds = base.durationSeconds / 2
        )
        val approachState = GrandHuntSolver.computeState(
            config = base,
            huntElapsedSeconds = (base.durationSeconds * 0.85).toInt(),
            remainingSeconds = (base.durationSeconds * 0.15).toInt()
        )
        val finalLiveState = GrandHuntSolver.computeState(
            config = base,
            huntElapsedSeconds = base.durationSeconds - 240,
            remainingSeconds = 240
        )

        assertEquals(GrandHuntEcoTier.CRUISE, startState.ecoBatteryTier)
        assertFalse(startState.isFinalLivePhase)
        assertTrue("Blur must shrink over time", midState.currentBlurRadiusMeters < startState.currentBlurRadiusMeters)
        assertTrue("Ping interval must accelerate over time", midState.currentPingIntervalSeconds < startState.currentPingIntervalSeconds)
        assertEquals(GrandHuntEcoTier.APPROACH, approachState.ecoBatteryTier)

        assertTrue("Last 5 minutes must activate LIVE finale", finalLiveState.isFinalLivePhase)
        assertEquals(0.0, finalLiveState.currentBlurRadiusMeters, 0.01)
        assertEquals(GrandHuntEcoTier.FINAL_LIVE_ECO, finalLiveState.ecoBatteryTier)

        // Anti-cheat off-center blur disk: runner always inside disk (15%..75% offset), never dead center
        val truePos = GeoPoint(48.8566, 2.3522)
        val blur = 1_000.0
        val diskCenter = GrandHuntSolver.computeBlurredPingCenter(
            truePosition = truePos,
            blurRadiusMeters = blur,
            modeSeed = 777,
            runnerId = "runner_1",
            waveTimestampSec = 600
        )
        val offsetDist = GeoUtils.distanceMeters(truePos, diskCenter)
        assertTrue("Blur disk center must not be dead-center (offset=$offsetDist)", offsetDist >= blur * 0.14)
        assertTrue("Runner must stay well inside blur disk (offset=$offsetDist)", offsetDist <= blur * 0.76)

        // Visibility policy during final 5-minute LIVE reveal
        val engine = ManhuntEngine()
        val match = engine.createInitialMatch(
            base.copy(
                playerRole = PlayerRole.HUNTER,
                lobbyPlayers = twoPlayerRoster(PlayerRole.HUNTER),
                headStartSeconds = 0
            ),
            random = Random(3)
        )
        val hunter = match.agents.first { it.role == PlayerRole.HUNTER }
        val runner = match.agents.first { it.role == PlayerRole.RUNNER }
        assertFalse("Runner hidden from hunter before LIVE finale", MapVisibilityPolicy.isAgentVisibleToViewer(hunter, runner, isGrandHuntFinalLive = false))
        assertTrue("Runner visible LIVE to hunter during final 5 min", MapVisibilityPolicy.isAgentVisibleToViewer(hunter, runner, isGrandHuntFinalLive = true))
        assertFalse("Hunter ALWAYS hidden from runner even during LIVE finale", MapVisibilityPolicy.isAgentVisibleToViewer(runner, hunter, isGrandHuntFinalLive = true))

        // SupabaseCodec visibility filter matches LIVE finale rules
        val remoteHunter = RemoteMatchPlayer(
            playerId = "h1", callsign = "Hunter", role = PlayerRole.HUNTER,
            isHuman = true, isHost = true, isReady = true, secretCode = "1111",
            captured = false, outOfZone = false,
            lat = 48.85, lon = 2.35, bearingDeg = 0.0, accuracyMeters = 5f,
            lastPingLat = null, lastPingLon = null, lastPingAtSec = null
        )
        val remoteRunner = RemoteMatchPlayer(
            playerId = "r1", callsign = "Runner", role = PlayerRole.RUNNER,
            isHuman = true, isHost = false, isReady = true, secretCode = "9999",
            captured = false, outOfZone = false,
            lat = 48.86, lon = 2.36, bearingDeg = 0.0, accuracyMeters = 5f,
            lastPingLat = null, lastPingLon = null, lastPingAtSec = null
        )
        val hiddenList = SupabaseCodec.filterVisiblePlayersForViewer(
            viewerPlayerId = "h1",
            players = listOf(remoteHunter, remoteRunner),
            allowLiveRunnersForHunters = false
        )
        assertEquals(0.0, hiddenList.first { it.playerId == "r1" }.lat, 0.0001)

        val liveList = SupabaseCodec.filterVisiblePlayersForViewer(
            viewerPlayerId = "h1",
            players = listOf(remoteHunter, remoteRunner),
            allowLiveRunnersForHunters = true
        )
        val liveRunner = liveList.first { it.playerId == "r1" }
        assertEquals(48.86, liveRunner.lat, 0.0001)
        assertEquals("", liveRunner.secretCode) // secret code must remain redacted!
    }

    @Test
    fun qrCodecAndSupabaseCodecRoundTripExtractionAndGrandHunt() {
        val z1 = GeoPoint(48.8566, 2.3522)
        val z2 = GeoPoint(48.8610, 2.3580)
        val z3 = GeoPoint(48.8655, 2.3640)

        val extConfig = MatchConfig(
            sessionCode = "774411",
            arenaName = "Paris Nord",
            center = z1,
            boundaryMode = PlayBoundaryMode.CIRCLE,
            initialRadiusMeters = 180.0,
            durationSeconds = 1800,
            pingIntervalSeconds = 45,
            headStartSeconds = 30,
            explicitGameMode = GameMode.EXTRACTION,
            modeSeed = 882211,
            extractionPhaseCount = 3,
            extractionZoneRadiusMeters = 180.0,
            extractionTransitionSeconds = 180,
            extractionHoldSeconds = 45,
            extractionPenaltyMode = ExtractionPenaltyMode.CONVERT_TO_HUNTER,
            extractionPlacementMode = ExtractionPlacementMode.MANUAL,
            extractionInterZoneDistanceMeters = 750.0,
            extractionZones = listOf(z1, z2, z3)
        )

        val qrEncoded = MatchQrCodec.encode(extConfig)
        val qrDecoded = MatchQrCodec.decode(qrEncoded, joinerCallsign = "Invité")
        assertNotNull(qrDecoded)
        assertEquals(GameMode.EXTRACTION, qrDecoded!!.gameMode)
        assertEquals(3, qrDecoded.extractionPhaseCount)
        assertEquals(180.0, qrDecoded.extractionZoneRadiusMeters, 0.1)
        assertEquals(180, qrDecoded.extractionTransitionSeconds)
        assertEquals(45, qrDecoded.extractionHoldSeconds)
        assertEquals(ExtractionPenaltyMode.CONVERT_TO_HUNTER, qrDecoded.extractionPenaltyMode)
        assertEquals(ExtractionPlacementMode.MANUAL, qrDecoded.extractionPlacementMode)
        assertEquals(3, qrDecoded.extractionZones.size)
        assertEquals(z3.latitude, qrDecoded.extractionZones[2].latitude, 0.0001)

        val rowJson = SupabaseCodec.encodeMatchUpsert(hostPlayerId = "host_1", config = extConfig)
        val decodedFromRow = SupabaseCodec.decodeMatchConfigFromRow(
            row = rowJson,
            players = emptyList(),
            localPlayerId = "guest_1",
            localCallsign = "Guest"
        )
        assertEquals(GameMode.EXTRACTION, decodedFromRow.gameMode)
        assertEquals(882211, decodedFromRow.modeSeed)
        assertEquals(3, decodedFromRow.extractionZones.size)
        assertEquals(ExtractionPenaltyMode.CONVERT_TO_HUNTER, decodedFromRow.extractionPenaltyMode)

        // Grand Hunt round-trip (50 km circle, 3h duration)
        val ghConfig = MatchConfig(
            sessionCode = "552299",
            arenaName = "Île-de-France",
            center = z1,
            boundaryMode = PlayBoundaryMode.CIRCLE,
            initialRadiusMeters = 35_000.0,
            durationSeconds = 10_800, // 3 h
            headStartSeconds = 300,
            explicitGameMode = GameMode.GRAND_HUNT,
            modeSeed = 991100,
            grandHuntInitialBlurMeters = 2_000.0,
            grandHuntStartPingSeconds = 720,
            grandHuntEndPingSeconds = 60
        )
        val ghQrDecoded = MatchQrCodec.decode(MatchQrCodec.encode(ghConfig), joinerCallsign = "Invité")
        assertNotNull(ghQrDecoded)
        assertEquals(GameMode.GRAND_HUNT, ghQrDecoded!!.gameMode)
        assertEquals(35_000.0, ghQrDecoded.initialRadiusMeters, 1.0)
        assertEquals(10_800, ghQrDecoded.durationSeconds)
        assertEquals(2_000.0, ghQrDecoded.grandHuntInitialBlurMeters, 0.1)
        assertEquals(720, ghQrDecoded.grandHuntStartPingSeconds)
        assertEquals(60, ghQrDecoded.grandHuntEndPingSeconds)

        val ghRow = SupabaseCodec.encodeMatchUpsert(hostPlayerId = "host_1", config = ghConfig)
        val ghFromRow = SupabaseCodec.decodeMatchConfigFromRow(
            row = ghRow,
            players = emptyList(),
            localPlayerId = "guest_1",
            localCallsign = "Guest"
        )
        assertEquals(GameMode.GRAND_HUNT, ghFromRow.gameMode)
        assertEquals(35_000.0, ghFromRow.initialRadiusMeters, 1.0)
        assertEquals(10_800, ghFromRow.durationSeconds)
        assertEquals(2_000.0, ghFromRow.grandHuntInitialBlurMeters, 0.1)
        assertEquals(720, ghFromRow.grandHuntStartPingSeconds)
        assertEquals(60, ghFromRow.grandHuntEndPingSeconds)
    }

    @Test
    fun adminCodecDecodesOverviewUsersMatchesAndCleanup() {
        val overviewJson = """
            {
              "total_users": 14,
              "confirmed_users": 9,
              "guest_users": 5,
              "admin_count": 1,
              "active_matches": 2,
              "total_matches": 8,
              "app_release": {
                "latest_version_code": 12,
                "min_supported_version_code": 10,
                "latest_version_name": "1.12",
                "release_notes": "Admin console",
                "storage_bucket": "app-releases",
                "storage_path": "android/manhunt.apk",
                "download_url": null
              }
            }
        """.trimIndent()
        val overview = SupabaseCodec.decodeAdminOverview(overviewJson, "https://demo.supabase.co")
        assertEquals(14, overview.totalUsers)
        assertEquals(9, overview.confirmedUsers)
        assertEquals(5, overview.guestUsers)
        assertEquals(1, overview.adminCount)
        assertEquals(2, overview.activeMatches)
        assertEquals(8, overview.totalMatches)
        assertNotNull(overview.appRelease)
        assertEquals("https://demo.supabase.co/storage/v1/object/public/app-releases/android/manhunt.apk", overview.appRelease!!.downloadUrl)

        val usersJson = """
            [
              {
                "id": "u-admin-1",
                "email": "juleslecouster@gmail.com",
                "callsign": "Jules",
                "is_anonymous": false,
                "email_confirmed": true,
                "is_admin": true,
                "total_points": 420,
                "matches_played": 6,
                "wins": 4,
                "total_captures": 7,
                "total_escapes": 3,
                "created_at": "2026-01-01T10:00:00Z"
              }
            ]
        """.trimIndent()
        val users = SupabaseCodec.decodeAdminUsers(usersJson)
        assertEquals(1, users.size)
        assertTrue(users.first().isAdmin)
        assertEquals("Jules", users.first().callsign)
        assertEquals(420, users.first().totalPoints)

        val matchesJson = """
            [
              {
                "id": "m-1",
                "session_code": "123456",
                "arena_name": "Parc Central",
                "status": "ACTIVE",
                "game_mode": "EXTRACTION",
                "host_player_id": "u-admin-1",
                "host_callsign": "Jules",
                "updated_at": "2026-01-02T12:00:00Z",
                "players": [
                  { "player_id": "u-admin-1", "callsign": "Jules", "role": "HUNTER", "captured": false, "extracted": false, "is_host": true }
                ]
              }
            ]
        """.trimIndent()
        val matches = SupabaseCodec.decodeAdminMatches(matchesJson)
        assertEquals(1, matches.size)
        assertEquals("EXTRACTION", matches.first().gameMode)
        assertEquals(1, matches.first().players.size)

        val cleanup = SupabaseCodec.decodeAdminCleanupSummary("""{"matches_removed":3,"guests_removed":2}""")
        assertEquals(3, cleanup.matchesRemoved)
        assertEquals(2, cleanup.guestsRemoved)
    }
}

